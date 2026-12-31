package net.thecommandcraft.vanishpp.listeners;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.thecommandcraft.vanishpp.Vanishpp;
import net.thecommandcraft.vanishpp.config.ConfigManager;
import net.thecommandcraft.vanishpp.config.RuleManager;
import net.thecommandcraft.vanishpp.utils.LanguageManager;
import net.thecommandcraft.vanishpp.utils.StartupChecker;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.raid.RaidTriggerEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.Event;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerListener implements Listener {

    private final Vanishpp plugin;
    private final ConfigManager config;
    private final RuleManager rules;
    private final Map<UUID, GameMode> silentChestViewers = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> ruleNotificationCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> invseeHintCooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> hasSeenDisableTip = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastSneakTime = new ConcurrentHashMap<>();

    // Pre-fetched DB vanish state: populated on AsyncPlayerPreLoginEvent so
    // PlayerJoinEvent can apply vanish instantly without an async round-trip.
    private record JoinState(boolean vanished, boolean autoVanish, boolean warningIgnored, long version) {}
    private final Map<UUID, JoinState> preFetchedVanishState = new ConcurrentHashMap<>();

    // Private-message detection prevention
    private static final Set<String> MSG_COMMANDS = Set.of(
            "msg", "tell", "w", "whisper",
            "emsg", "etell", "ewhisper",
            "pm", "dm", "message");
    private static final Set<String> REPLY_COMMANDS = Set.of("r", "reply", "er", "ereply");
    // Holds permission attachments for OpenInv/InvSee++ sessions — removed on inventory close
    private final Map<UUID, org.bukkit.permissions.PermissionAttachment> invseeAttachments = new ConcurrentHashMap<>();

    public PlayerListener(Vanishpp plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.rules = plugin.getRuleManager();
    }

    // The newest login of each player that has not joined yet. A join goes straight through only when its attempt
    // is still recorded with a successful read in preFetchedVanishState; a failed, expired or missing read joins
    // hidden until a retried read answers. An attempt's read result and its retirement apply only while it is
    // still the newest, so a replacement login never loses its state to an older one.
    private record LoginAttempt(long startedAt) {}
    private final Map<UUID, LoginAttempt> loginAttempts = new ConcurrentHashMap<>();
    // Covers the configuration phase (resource packs) between pre-login and join; denied or abandoned logins expire.
    private static final long ABANDONED_LOGIN_NANOS = java.util.concurrent.TimeUnit.MINUTES.toNanos(10);

    /** The proxy's channel only counts for a player once their connection registers it (see ProxyBridge). */
    @EventHandler
    public void onRegisterChannel(PlayerRegisterChannelEvent event) {
        if (plugin.getProxyBridge() != null
                && net.thecommandcraft.vanishpp.common.protocol.VppChannel.CHANNEL.equals(event.getChannel()))
            plugin.getProxyBridge().onChannelRegistered(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAsyncPreLogin(AsyncPlayerPreLoginEvent event) {
        long now = System.nanoTime();
        loginAttempts.forEach((player, attempt) -> {
            if (now - attempt.startedAt() > ABANDONED_LOGIN_NANOS) loginAttempts.computeIfPresent(player, (key, newest) -> {
                if (newest != attempt) return newest;
                preFetchedVanishState.remove(key);
                return null;
            });
        });
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        UUID uuid = event.getUniqueId();
        LoginAttempt attempt = new LoginAttempt(now);
        loginAttempts.put(uuid, attempt);
        JoinState read;
        try {
            read = readJoinState(uuid);
        } catch (Exception e) {
            read = null;
            plugin.getLogger().warning("Vanish state for " + event.getName()
                    + " is unavailable; they join hidden until it can be read: " + e.getMessage());
        }
        JoinState state = read;
        loginAttempts.computeIfPresent(uuid, (key, newest) -> {
            if (newest != attempt) return newest;
            if (state != null) preFetchedVanishState.put(key, state);
            else preFetchedVanishState.remove(key);
            return newest;
        });
    }

    private JoinState readJoinState(UUID uuid) {
        plugin.getPlayerData().load(uuid);
        long version = plugin.stateVersion(uuid);
        boolean proxy = plugin.isProxyAuthoritative();
        boolean vanished = proxy ? plugin.isVanished(uuid) : plugin.getStorageProvider().isVanished(uuid);
        return new JoinState(vanished, plugin.getStorageProvider().getAutoVanishOnJoin(uuid),
                plugin.getPlayerData().acknowledged(uuid, "protocol-lib-warning"), version);
    }

    private void retryJoinState(Player player) {
        UUID uuid = player.getUniqueId();
        awaitJoinState(player, state -> {
            if (state.warningIgnored()) plugin.getIgnoredWarningPlayers().add(uuid);
            else plugin.getIgnoredWarningPlayers().remove(uuid);
            if (state.version() == plugin.stateVersion(uuid))
                applyJoinState(player, state);
        });
    }

    /** Reads the player's join state off the main thread, retrying every five seconds until storage answers. */
    private void awaitJoinState(Player player, java.util.function.Consumer<JoinState> ready) {
        UUID uuid = player.getUniqueId();
        plugin.getVanishScheduler().runAsync(() -> {
            JoinState state;
            try { state = readJoinState(uuid); }
            catch (RuntimeException e) {
                plugin.getLogger().warning("Vanish state read for " + player.getName() + " will retry: " + e.getMessage());
                plugin.getVanishScheduler().runLaterEntity(player, () -> {
                    if (player.isOnline() && plugin.isEnabled()) awaitJoinState(player, ready);
                }, 100L);
                return;
            }
            plugin.getVanishScheduler().runEntityNow(player, () -> {
                if (player.isOnline()) ready.accept(state);
            });
        });
    }

    private boolean autoVanishes(Player player, JoinState state) {
        return state.autoVanish() && plugin.getPermissionManager().hasPermission(player, "vanishpp.vanish");
    }

    /**
     * Tells a player who left visible that auto-vanish put them back in vanish, with buttons to dismiss the notice
     * for good, turn auto-vanish off, or unvanish now. Sent after the join messages so it is not buried.
     */
    private void sendAutoVanishNotice(Player player) {
        if (plugin.getPlayerData().acknowledged(player.getUniqueId(), AUTO_VANISH_NOTICE)) return;
        plugin.getVanishScheduler().runLaterEntity(player, () -> {
            if (!player.isOnline() || !plugin.isVanished(player)
                    || plugin.getPlayerData().acknowledged(player.getUniqueId(), AUTO_VANISH_NOTICE)) return;
            LanguageManager lm = config.getLanguageManager();
            var mm = plugin.getMessageManager();
            player.sendMessage(Component.text(" "));
            mm.sendMessage(player, lm.getMessage("auto-vanish.notice"));
            player.sendMessage(Component.text("   ")
                    .append(button(player, lm, "auto-vanish.button-unvanish", "/vanish"))
                    .append(Component.text("  "))
                    .append(button(player, lm, "auto-vanish.button-off", "/vautovanish off"))
                    .append(Component.text("  "))
                    .append(button(player, lm, "auto-vanish.button-dismiss", "/vack auto_vanish")));
            player.sendMessage(Component.text(" "));
        }, 40L);
    }

    /** A chat button in the plugin's usual style: label key, a "-hover" key, and a command it runs. */
    private Component button(Player player, LanguageManager lm, String key, String command) {
        var mm = plugin.getMessageManager();
        return mm.parse(lm.getMessage(key), player)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(mm.parse(lm.getMessage(key + "-hover"), player)));
    }

    /** Acknowledgement key for the auto-vanish join notice ({@code /vack auto_vanish}). */
    public static final String AUTO_VANISH_NOTICE = "auto-vanish-notice";

    private void applyJoinState(Player player, JoinState state) {
        if (plugin.isProxyJoinPending(player.getUniqueId())) return;
        if (autoVanishes(player, state) && !state.vanished() && !plugin.isVanished(player)) {
            plugin.applyVanishEffects(player);
            sendAutoVanishNotice(player);
        } else plugin.reconcileVanishState(player, state.vanished());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        boolean[] confirmed = new boolean[1];
        loginAttempts.compute(uuid, (key, newest) -> {
            confirmed[0] = newest != null && preFetchedVanishState.containsKey(key);
            return null;
        });
        boolean unread = !confirmed[0];
        boolean proxy = plugin.getProxyBridge() != null && plugin.getProxyBridge().isConfigured();
        if (!proxy && !unread) {
            finishJoin(event);
            return;
        }
        Component originalMessage = event.joinMessage();
        event.joinMessage(null);
        plugin.resumeVisibility(player);
        plugin.holdProxyJoin(player);
        Runnable abort = () -> plugin.abortProxyJoin(uuid);
        if (!proxy) {
            awaitJoinState(player, state -> plugin.getVanishScheduler().runEntity(player,
                    () -> releaseJoin(player, state.vanished(), false, state, originalMessage), abort));
            return;
        }
        plugin.getProxyBridge().requestJoinState(player, hidden -> {
            // Recorded with the reply itself, so a snapshot handled before the release cannot lift the hold.
            plugin.answerProxyJoin(uuid, hidden);
            plugin.getVanishScheduler().runEntity(player, () -> {
                if (!unread) releaseJoin(player, hidden, true, preFetchedVanishState.get(uuid), originalMessage);
                else awaitJoinState(player, state -> plugin.getVanishScheduler().runEntity(player,
                        () -> releaseJoin(player, hidden, true, state, originalMessage), abort));
            }, abort);
        });
    }

    /** Lifts a join hold once both the proxy (if any) and storage have answered, then finishes the join. */
    private void releaseJoin(Player player, boolean hidden, boolean persist, JoinState read, Component originalMessage) {
        if (!player.isOnline() || !plugin.isEnabled()) return;
        UUID uuid = player.getUniqueId();
        // Auto-vanish supersedes a still-current hold before it lifts, so the player is never shown in between.
        // A choice made during the hold has already superseded it and outranks the preference.
        if (Boolean.FALSE.equals(plugin.heldJoinDecision(uuid, hidden)) && read != null && autoVanishes(player, read)) {
            plugin.applyVanishEffects(player);
            if (!read.vanished()) sendAutoVanishNotice(player);
        }
        plugin.completeProxyJoin(player, hidden, persist);
        if (read != null) preFetchedVanishState.put(uuid, new JoinState(plugin.isVanished(player),
                false, read.warningIgnored(), plugin.stateVersion(uuid)));
        finishJoin(new PlayerJoinEvent(player, (Component) null));
        if (originalMessage != null && (!plugin.isVanished(player) || !config.hideRealJoin)) {
            for (Player observer : Bukkit.getOnlinePlayers()) observer.sendMessage(originalMessage);
            Bukkit.getConsoleSender().sendMessage(originalMessage);
        }
    }

    private void finishJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        final UUID joinUuid = player.getUniqueId();
        plugin.resumeVisibility(player);

        plugin.playerNameCache.put(player.getName().toLowerCase(), joinUuid);

        // Apply pre-fetched DB vanish state immediately (no async round-trip needed).
        // preFetchedVanishState is populated by AsyncPlayerPreLoginEvent before this fires.
        JoinState prefetched = preFetchedVanishState.remove(joinUuid);
        if (prefetched != null) {
            if (prefetched.warningIgnored()) plugin.getIgnoredWarningPlayers().add(joinUuid);
            else plugin.getIgnoredWarningPlayers().remove(joinUuid);
        }
        if (prefetched != null && prefetched.version() == plugin.stateVersion(joinUuid)) {
            applyJoinState(player, prefetched);
        }

        // Immediate Vanish Logic
        if (plugin.isVanished(player)) {
            plugin.restoreVanishEffects(player);
            plugin.updateVanishVisibility(player);
            if (config.hideRealJoin)
                event.joinMessage(null);
            // Notify staff that a vanished player silently joined
            String joinMsg = config.getLanguageManager().getMessage("staff.silent-join")
                    .replace("%player%", player.getName());
            Component joinComp = plugin.getMessageManager().parse(joinMsg, player);
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (!staff.equals(player) && plugin.getPermissionManager().canReceiveStaffNotice(staff, player))
                    staff.sendMessage(joinComp);
            }
            Bukkit.getConsoleSender().sendMessage(joinComp);

            // Multi-stage reapply to catch TAB plugin overrides at different stages of its async pipeline.
            // Stage 1 (2 ticks / ~100ms): catches most cases instantly
            // Stage 2 (20 ticks / 1s): catches delayed TAB processing
            // Stage 3 (60 ticks / 3s): final safety net for heavily loaded servers
            for (long delay : new long[]{2L, 20L, 60L}) {
                plugin.getVanishScheduler().runLaterEntity(player, () -> {
                    if (player.isOnline() && plugin.isVanished(player)) {
                        plugin.refreshDecorations();
                        plugin.getIntegrationManager().updateHooks(player, true);
                        if (plugin.getTabPluginHook() != null)
                            plugin.getTabPluginHook().update(player, true);
                        // Rebuild the scoreboard from scratch at the final stage only, so TAB has
                        // settled: a player restored as vanished via reconciliation (not just
                        // auto-vanish) is equally exposed to TAB overwriting the sidebar after join.
                        // Rebuilding at every stage races TAB's async pipeline and causes the
                        // sidebar to flicker or get re-overwritten.
                        if (delay == 60L && plugin.getVanishScoreboard() != null)
                            plugin.getVanishScoreboard().forceReshow(player);
                    }
                }, delay);
            }
        }

        for (UUID uuid : plugin.getRawVanishedPlayers()) {
            Player v = plugin.getServer().getPlayer(uuid);
            if (v == null) continue;
            if (plugin.getPermissionManager().canSee(player, v)) {
                plugin.showTo(player, v);
            } else {
                plugin.hideFrom(player, v);
            }
        }

        // If AsyncPlayerPreLoginEvent didn't pre-fetch (e.g. storage not ready yet),
        // fall back to an async reconciliation to avoid missing cross-server state.
        if (prefetched == null) retryJoinState(player);

        // DELAYED NOTIFICATIONS (250ms / 5 Ticks)
        plugin.getVanishScheduler().runLaterEntity(player, () -> {
            if (!player.isOnline())
                return;

            // 1. Migration Report
            if (player.hasPermission("vanishpp.update") || player.isOp()) {
                config.sendMigrationReport(player);
            }


            // 3. Flush any queued proxy packets now that we have a carrier
            if (plugin.getProxyBridge() != null) {
                plugin.getProxyBridge().flushPendingPackets(player);
            }

            // 3b. Deliver any pending cross-server rule-expiry notifications stored in the DB.
            // These are written when the rule expired on another server while no carrier was available.
            java.util.Map<String, Object> allRules = plugin.getPlayerData().rules(player.getUniqueId());
            for (java.util.Map.Entry<String, Object> entry : allRules.entrySet()) {
                if (!entry.getKey().startsWith(net.thecommandcraft.vanishpp.Vanishpp.PENDING_NOTIFY_PREFIX)) continue;
                Object val = entry.getValue();
                boolean pending = (val instanceof Boolean) ? (Boolean) val : Boolean.parseBoolean(String.valueOf(val));
                if (!pending) continue;
                String expiredRule = entry.getKey().substring(net.thecommandcraft.vanishpp.Vanishpp.PENDING_NOTIFY_PREFIX.length());
                String expMsg = config.getLanguageManager().getMessage("rules.expired")
                        .replace("%rule%", expiredRule).replace("%player%", player.getName());
                plugin.getMessageManager().sendMessage(player, expMsg);
                // Clear the flag so it is not delivered again
                plugin.submitStorageWork(() -> plugin.getStorageProvider().setRule(player.getUniqueId(), entry.getKey(), false));
            }

            // 4. Update Check
            if (plugin.getUpdateChecker() != null) {
                plugin.getUpdateChecker().notifyPlayer(player);
                plugin.getUpdateChecker().notifyPlayerProxyUpdate(player);
            }

            // 5. Proxy config mismatch warning (ackable)
            if (plugin.getProxyBridge() != null && plugin.getProxyBridge().isProxyDetected()
                    && player.hasPermission("vanishpp.admin")) {
                String notifId = "proxy_config_v" + config.getLatestVersion();
                if (!plugin.getPlayerData().acknowledged(player.getUniqueId(), notifId)) {
                    java.util.Map<String, String> nonDefaults = config.getProxyMismatches();
                    if (!nonDefaults.isEmpty()) {
                        LanguageManager lm = config.getLanguageManager();
                        player.sendMessage(Component.text(" "));
                        player.sendMessage(
                                Component.text("⚠ ", NamedTextColor.GOLD)
                                        .append(Component.text(lm.getMessage("config.proxy-mismatch-title"),
                                                NamedTextColor.GOLD, TextDecoration.BOLD)));
                        player.sendMessage(Component.text(
                                lm.getMessage("config.proxy-mismatch-line1"), NamedTextColor.YELLOW));
                        player.sendMessage(Component.text(
                                lm.getMessage("config.proxy-mismatch-line2"), NamedTextColor.GRAY));
                        player.sendMessage(Component.text(
                                lm.getMessage("config.proxy-mismatch-line3"), NamedTextColor.GRAY));
                        // Show up to 5 changed keys
                        int shown = 0;
                        StringBuilder changed = new StringBuilder();
                        for (java.util.Map.Entry<String, String> e : nonDefaults.entrySet()) {
                            if (shown++ > 0) changed.append(", ");
                            changed.append(e.getKey()).append("=").append(e.getValue());
                            if (shown >= 5 && nonDefaults.size() > 5) {
                                changed.append(" (+").append(nonDefaults.size() - 5).append(" more)");
                                break;
                            }
                        }
                        player.sendMessage(
                                Component.text(" • ", NamedTextColor.DARK_GRAY)
                                        .append(Component.text(changed.toString(), NamedTextColor.WHITE)));
                        player.sendMessage(
                                Component.text("   ")
                                        .append(plugin.getMessageManager().parse(
                                                lm.getMessage("warnings.button-apply-proxy"), player)
                                                .clickEvent(ClickEvent.runCommand("/vack apply_proxy"))
                                                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                        lm.getMessage("warnings.button-apply-proxy-hover")
                                                                .replace("%count%", String.valueOf(nonDefaults.size())),
                                                        player))))
                                        .append(Component.text("  "))
                                        .append(plugin.getMessageManager().parse(
                                                lm.getMessage("warnings.button-dismiss"), player)
                                                .clickEvent(ClickEvent.runCommand("/vack proxy_config"))
                                                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                        lm.getMessage("warnings.button-dismiss-hover"), player)))));
                        player.sendMessage(Component.text(" "));
                    }
                }
            }

            // 5b. The voice chat hook is on "auto" and Simple Voice Chat is installed: say once what it does, with a
            // way to turn it off. Shown once per admin and never again (no repeats, nothing to dismiss).
            if (config.voiceChatAuto && player.hasPermission("vanishpp.config")
                    && (Bukkit.getPluginManager().getPlugin("voicechat") != null || Bukkit.getPluginManager().getPlugin("SimpleVoiceChat") != null)
                    && !plugin.getPlayerData().acknowledged(player.getUniqueId(), "voice-chat-found")) {
                plugin.acknowledge(player.getUniqueId(), "voice-chat-found");
                LanguageManager lm = config.getLanguageManager();
                player.sendMessage(plugin.getMessageManager().parse(lm.getMessage("warnings.voice-chat-found"), player)
                        .append(Component.text(" "))
                        .append(plugin.getMessageManager().parse(lm.getMessage("warnings.button-voice-chat-off"), player)
                                .clickEvent(ClickEvent.runCommand("/vconfig hooks simple-voice-chat enabled false"))
                                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                        lm.getMessage("warnings.button-voice-chat-off-hover"), player)))));
            }

            // 6. Setup / Config Sanity Warnings
            if (plugin.getPermissionManager().hasPermission(player, "vanishpp.see")) {
                java.util.List<StartupChecker.Warning> warnings = plugin.getStartupWarnings();
                if (!warnings.isEmpty()) {
                    LanguageManager lm2 = config.getLanguageManager();
                    boolean shownSetupHeader = false;
                    for (StartupChecker.Warning w : warnings) {
                        if (w.featureList != null) {
                            // Critical dependency warning (ProtocolLib or PacketEvents): box format with dismiss support
                            if (plugin.isWarningIgnored(player)) continue;
                            plugin.getMessageManager().sendMessage(player, lm2.getMessage("warnings.box-top"));
                            plugin.getMessageManager().sendMessage(player, lm2.getMessage("warnings.header"));
                            plugin.getMessageManager().sendMessage(player, lm2.getMessage("warnings.packet-library-missing-line"));
                            plugin.getMessageManager().sendMessage(player, lm2.getMessage("warnings.sub"));
                            plugin.getMessageManager().sendMessage(player, lm2.getMessage("warnings.box-bottom"));
                            player.sendMessage(
                                    Component.text("  ")
                                    .append(plugin.getMessageManager().parse(
                                            lm2.getMessage("warnings.button-download-protocollib"), player)
                                            .clickEvent(ClickEvent.openUrl(w.installUrl))
                                            .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                    lm2.getMessage("warnings.button-download-protocollib-hover"),
                                                    player))))
                                    .append(Component.text("  "))
                                    .append(plugin.getMessageManager().parse(
                                            lm2.getMessage("warnings.button-download-packetevents"), player)
                                            .clickEvent(ClickEvent.openUrl(StartupChecker.PACKETEVENTS_URL))
                                            .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                    lm2.getMessage("warnings.button-download-packetevents-hover"),
                                                    player))))
                                    .append(Component.text("  "))
                                    .append(plugin.getMessageManager().parse(
                                            lm2.getMessage("warnings.button-disabled-features"), player)
                                            .hoverEvent(HoverEvent.showText(
                                                    plugin.getMessageManager().parse(
                                                            lm2.getMessage("warnings.button-disabled-features-hover"),
                                                            player)
                                                    .append(Component.text("\n")
                                                            .append(Component.text(w.featureList,
                                                                    NamedTextColor.WHITE)))))));
                            Title title = Title.title(
                                    plugin.getMessageManager().parse(
                                            lm2.getMessage("warnings.protocollib-missing-title"), player),
                                    plugin.getMessageManager().parse(
                                            lm2.getMessage("warnings.packet-library-missing-subtitle"), player));
                            player.showTitle(title);
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 2.0f, 0.5f);
                        } else {
                            // Config/other warnings: bullet-point format under setup-header
                            if (!shownSetupHeader) {
                                plugin.getMessageManager().sendMessage(player,
                                        lm2.getMessage("warnings.setup-header"));
                                shownSetupHeader = true;
                            }
                            player.sendMessage(Component.text(" • ", NamedTextColor.GOLD)
                                    .append(Component.text(w.message, NamedTextColor.YELLOW)));
                            boolean hasButtons = false;
                            Component buttons = Component.text("   ");
                            if (w.configPath != null) {
                                hasButtons = true;
                                buttons = buttons
                                        .append(plugin.getMessageManager().parse(
                                                lm2.getMessage("warnings.button-set-to")
                                                        .replace("%value%", w.fixValue), player)
                                                .clickEvent(ClickEvent.runCommand(
                                                        "/vconfig " + w.configPath + " " + w.fixValue))
                                                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                        lm2.getMessage("warnings.button-set-to-hover")
                                                                .replace("%path%", w.configPath)
                                                                .replace("%value%", w.fixValue), player))))
                                        .append(Component.text("  "))
                                        .append(plugin.getMessageManager().parse(
                                                lm2.getMessage("warnings.button-reload"), player)
                                                .clickEvent(ClickEvent.runCommand("/vreload"))
                                                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                        lm2.getMessage("warnings.button-reload-hover"), player))));
                            }
                            if (w.installUrl != null) {
                                hasButtons = true;
                                buttons = buttons
                                        .append(plugin.getMessageManager().parse(
                                                lm2.getMessage("warnings.button-install-plugin"), player)
                                                .clickEvent(ClickEvent.openUrl(w.installUrl))
                                                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                                        lm2.getMessage("warnings.button-install-plugin-hover"),
                                                        player))));
                            }
                            if (hasButtons) {
                                player.sendMessage(buttons);
                            }
                        }
                    }
                }
            }

            // 7. Downgrade guard alert (non-dismissable)
            if (plugin.downgradeDetected && (player.isOp() || player.hasPermission("vanishpp.admin"))) {
                plugin.sendDowngradeWarning(player);
            }
        }, 5L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanishDamage(EntityDamageEvent event) {
        if (config.godMode && event.getEntity() instanceof Player player) {
            if (plugin.isVanished(player))
                event.setCancelled(true);
        }
    }

    /** Prevent external velocity (knockback, explosions) from pushing vanished players when god mode is on. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        if (config.godMode && plugin.isVanished(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanishPotion(EntityPotionEffectEvent event) {
        if (config.preventPotions && event.getEntity() instanceof Player player) {
            if (plugin.isVanished(player) && event.getCause() != EntityPotionEffectEvent.Cause.PLUGIN) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        plugin.retireVisibility(player);
        plugin.getTabListKeeper().quit(player);
        if (plugin.isProxyJoinPending(uuid)) event.quitMessage(null);
        if (plugin.isVanished(player) && !plugin.isProxyJoinPending(uuid)) {
            if (config.hideRealQuit)
                event.quitMessage(null);
            plugin.pendingChatMessages.remove(uuid);
            // Notify staff that a vanished player silently left
            String quitMsg = config.getLanguageManager().getMessage("staff.silent-quit")
                    .replace("%player%", player.getName());
            Component quitComp = plugin.getMessageManager().parse(quitMsg, player);
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (!staff.equals(player) && plugin.getPermissionManager().canReceiveStaffNotice(staff, player))
                    staff.sendMessage(quitComp);
            }
            Bukkit.getConsoleSender().sendMessage(quitComp);
        }
        var closing = plugin.silentContainers.close(uuid);
        if (closing != null) plugin.getVanishScheduler().runLaterGlobal(() -> plugin.silentContainers.retire(closing), 60L);
        silentChestViewers.remove(uuid);
        ruleNotificationCooldowns.remove(uuid);
        invseeHintCooldowns.remove(uuid);
        hasSeenDisableTip.remove(uuid);
        lastSneakTime.remove(uuid);
        preFetchedVanishState.remove(uuid);
        plugin.messageRecipients.forget(uuid);
        org.bukkit.permissions.PermissionAttachment att = invseeAttachments.remove(uuid);
        if (att != null) att.remove();
        plugin.cleanupPlayerCache(uuid);
        if (plugin.getPacketHook() != null) {
            plugin.getPacketHook().uncachePlayer(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (plugin.isVanished(player)) {
            if (player.hasMetadata("vanishpp_chat_bypass")) {
                player.removeMetadata("vanishpp_chat_bypass", plugin);
                // Still allow, but restrict to seers with prefix
                applyVanishChatFilter(event, player);
                return;
            }
            if (config.preventAccidentalChat && !rules.getRule(player, RuleManager.CAN_CHAT)) {
                event.setCancelled(true);
                String msgContent = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                        .serialize(event.message());
                plugin.pendingChatMessages.put(player.getUniqueId(), msgContent);

                String message = config.getLanguageManager().getMessage("chat.locked");
                plugin.getMessageManager().sendMessage(player, message);
                return;
            }
            // CAN_CHAT is true — show only to seers with [Vanished] prefix
            applyVanishChatFilter(event, player);
        }
    }

    private void applyVanishChatFilter(AsyncChatEvent event, Player player) {
        // Remove non-seers from audience
        event.viewers().removeIf(viewer ->
            viewer instanceof Player obs && !plugin.getPermissionManager().canSee(obs, player)
        );
        // Wrap whatever renderer is already installed (e.g. by LuckPerms Chat, HoverChat, or
        // another formatter that ran at a lower priority) instead of replacing it outright.
        // This keeps their prefixes/suffixes, hover text, and click events intact for the
        // seer-only / confirmed message, and only adds the [Vanished] tag in front of it.
        ChatRenderer previousRenderer = event.renderer();
        Component prefix = plugin.getMessageManager().parse(config.vanishTabPrefix, player);
        event.renderer((source, displayName, message, audience) ->
            prefix.append(previousRenderer.render(source, displayName, message, audience))
        );
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPrivateMessageCommand(PlayerCommandPreprocessEvent event) {
        Player sender = event.getPlayer();
        String raw = event.getMessage();
        String[] parts = raw.split("\\s+", 3);
        String cmdRaw = parts[0].substring(1).toLowerCase();
        int colon = cmdRaw.indexOf(':');
        String cmd = colon >= 0 ? cmdRaw.substring(colon + 1) : cmdRaw;

        boolean senderVanished = plugin.isVanished(sender);

        // ── /me — vanished player action broadcast ───────────────────────────
        if ("me".equals(cmd) && senderVanished) {
            if (config.preventAccidentalChat && !rules.getRule(sender, RuleManager.CAN_CHAT)) {
                event.setCancelled(true);
                sendRuleDeny(sender, RuleManager.CAN_CHAT, "/me");
                return;
            }
            // Relay to seers only with [Vanished] prefix
            event.setCancelled(true);
            String actionText = raw.length() > parts[0].length() + 1
                    ? raw.substring(parts[0].length() + 1) : "";
            Component prefix = plugin.getMessageManager().parse(config.vanishTabPrefix, sender);
            Component meMsg = prefix.append(Component.text("* " + sender.getName() + " " + actionText));
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (plugin.getPermissionManager().canSee(p, sender))
                    p.sendMessage(meMsg);
            }
            return;
        }

        // ── /msg, /tell, /w, /whisper, etc. ─────────────────────────────────
        var registered = Bukkit.getPluginCommand(cmdRaw);
        if (registered != null && registered.getPlugin().getName().equalsIgnoreCase("Essentials")) return;

        if (MSG_COMMANDS.contains(cmd) && parts.length >= 3) {
            List<Player> recipients = new ArrayList<>();
            String token = parts[1];
            if (token.startsWith("@")) {
                try {
                    for (var entity : Bukkit.selectEntities(sender, token))
                        if (entity instanceof Player player) recipients.add(player);
                } catch (IllegalArgumentException ignored) { return; }
            } else {
                Player target = Bukkit.getPlayerExact(token);
                if (target == null) {
                    try { target = Bukkit.getPlayer(UUID.fromString(token)); }
                    catch (IllegalArgumentException ignored) {}
                }
                if (target != null) recipients.add(target);
            }
            if (recipients.stream().anyMatch(target -> !plugin.getPermissionManager().canSee(sender, target))) {
                denyPrivateMessage(event);
                return;
            }
            for (Player recipient : recipients)
                plugin.messageRecipients.record(sender.getUniqueId(), recipient.getUniqueId());
            return;
        }

        if (REPLY_COMMANDS.contains(cmd)) {
            UUID reply = plugin.messageRecipients.reply(sender.getUniqueId());
            if (reply != null && !plugin.getPermissionManager().canSee(sender, reply)) denyPrivateMessage(event);
        }
    }

    private void denyPrivateMessage(PlayerCommandPreprocessEvent event) {
        event.setCancelled(true);
        plugin.getMessageManager().sendMessage(event.getPlayer(),
                config.getLanguageManager().getMessage("commands.msg-player-not-found"));
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (plugin.isVanished(event.getPlayer()) && !rules.getRule(event.getPlayer(), RuleManager.CAN_DROP_ITEMS)) {
            event.setCancelled(true);
            sendRuleDeny(event.getPlayer(), RuleManager.CAN_DROP_ITEMS, "warnings.action-drop-items");
        }
    }

    // Block throwable items (projectiles create visible entities that reveal position)
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player p)) return;
        if (!plugin.isVanished(p)) return;
        if (!rules.getRule(p, RuleManager.CAN_THROW)) {
            event.setCancelled(true);
            sendRuleDeny(p, RuleManager.CAN_THROW, "warnings.action-throw-items");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onShootBow(org.bukkit.event.entity.EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        if (!plugin.isVanished(p)) return;
        if (!rules.getRule(p, RuleManager.CAN_THROW)) {
            event.setCancelled(true);
            sendRuleDeny(p, RuleManager.CAN_THROW, "warnings.action-shooting");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!config.ignoreProjectiles)
            return;
        if (event.getHitEntity() instanceof Player target && plugin.isVanished(target)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (plugin.isVanished(event.getPlayer()) && !rules.getRule(event.getPlayer(), RuleManager.CAN_BREAK_BLOCKS)) {
            event.setCancelled(true);
            sendRuleDeny(event.getPlayer(), RuleManager.CAN_BREAK_BLOCKS, "warnings.action-break-blocks");
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        if (plugin.isVanished(event.getPlayer()) && !rules.getRule(event.getPlayer(), RuleManager.CAN_PLACE_BLOCKS)) {
            event.setCancelled(true);
            sendRuleDeny(event.getPlayer(), RuleManager.CAN_PLACE_BLOCKS, "warnings.action-place-blocks");
        }
    }

    @EventHandler
    public void onAttack(EntityDamageByEntityEvent event) {
        // Prevent vanished player from attacking
        if (event.getDamager() instanceof Player player && plugin.isVanished(player)
                && !rules.getRule(player, RuleManager.CAN_HIT_ENTITIES)) {
            event.setCancelled(true);
            sendRuleDeny(player, RuleManager.CAN_HIT_ENTITIES, "warnings.action-attacking");
        }

        // Prevent mobs/entities from attacking vanished players
        if (event.getEntity() instanceof Player p && plugin.isVanished(p)
                && !rules.getRule(p, RuleManager.MOB_TARGETING)) {
            event.setCancelled(true);
            plugin.getLogger().fine("Blocked " + event.getDamager().getType() + " damage to vanished " + p.getName());
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && plugin.isVanished(player)
                && !rules.getRule(player, RuleManager.CAN_PICKUP_ITEMS)) {
            event.setCancelled(true);
            sendRuleDeny(player, RuleManager.CAN_PICKUP_ITEMS, "warnings.action-pickup-items");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExperiencePickup(com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent event) {
        if (plugin.isVanished(event.getPlayer()) && !rules.getRule(event.getPlayer(), RuleManager.CAN_PICKUP_ITEMS))
            event.setCancelled(true);
    }

    @EventHandler
    public void onArrowPickup(PlayerPickupArrowEvent event) {
        if (plugin.isVanished(event.getPlayer()) && !rules.getRule(event.getPlayer(), RuleManager.CAN_PICKUP_ITEMS)) {
            event.setCancelled(true);
            plugin.triggerActionBarWarning(event.getPlayer(),
                    plugin.getMessageManager().parse(config.getLanguageManager().getMessage("pickup.blocked-actionbar"),
                            event.getPlayer()));
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player p = event.getPlayer();
        if (!plugin.isVanished(p))
            return;
        if (event.getAction() == Action.PHYSICAL) {
            if (!rules.getRule(p, RuleManager.CAN_TRIGGER_PHYSICAL))
                event.setCancelled(true);
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.RIGHT_CLICK_AIR) {
            boolean isSpawnEgg = event.hasItem() && event.getItem() != null
                    && event.getItem().getType().name().endsWith("_SPAWN_EGG");
            boolean isThrowable = event.hasItem() && event.getItem() != null
                    && isThrowableItem(event.getItem().getType());

            if (!rules.getRule(p, RuleManager.CAN_INTERACT)) {
                // If can_throw is enabled, allow throwables/bows/spawn eggs to pass through
                if (isThrowable && rules.getRule(p, RuleManager.CAN_THROW)) {
                    // fall through to throw handling below
                } else {
                    event.setCancelled(true);
                    event.setUseItemInHand(Event.Result.DENY);
                    if (event.getAction() == Action.RIGHT_CLICK_BLOCK || event.hasItem())
                        sendRuleDeny(p, RuleManager.CAN_INTERACT, isSpawnEgg ? "warnings.action-using-spawn-eggs" : "warnings.action-interaction");
                    return;
                }
            }

            // Spawn eggs blocked unless can_throw is enabled
            if (isSpawnEgg && !rules.getRule(p, RuleManager.CAN_THROW)) {
                event.setCancelled(true);
                event.setUseItemInHand(Event.Result.DENY);
                sendRuleDeny(p, RuleManager.CAN_THROW, "warnings.action-using-spawn-eggs");
                return;
            }

            if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
                Block clickedBlock = event.getClickedBlock();
                if (clickedBlock != null) {
                    Material blockType = clickedBlock.getType();
                    // Only block containers if CAN_INTERACT rule is OFF
                    boolean isContainer = blockType == Material.CHEST ||
                            blockType == Material.TRAPPED_CHEST ||
                            blockType == Material.ENDER_CHEST ||
                            blockType == Material.BARREL ||
                            blockType == Material.HOPPER ||
                            blockType == Material.DISPENSER ||
                            blockType == Material.DROPPER ||
                            blockType.name().endsWith("SHULKER_BOX") ||
                            // Copper chests (all oxidation + waxed variants), 1.21+
                            blockType.name().endsWith("COPPER_CHEST");
                    if (isContainer && !rules.getRule(p, RuleManager.CAN_INTERACT)) {
                        event.setCancelled(true);
                        event.setUseItemInHand(Event.Result.DENY);
                        sendRuleDeny(p, RuleManager.CAN_INTERACT, "warnings.action-container-access");
                        return;
                    }
                }
                handleSilentChest(event);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMobTarget(EntityTargetEvent event) {
        if (config.disableMobTarget && event.getTarget() instanceof Player p && plugin.isVanished(p)) {
            if (!rules.getRule(p, RuleManager.MOB_TARGETING)) {
                // Cancelling alone is sufficient to prevent the goal from acquiring the target.
                // Do NOT also call mob.setTarget(null)/stopPathfinding() here - doing so fires a
                // secondary FORGOT_TARGET EntityTargetEvent, which puts NearestAttackableTargetGoal
                // on cooldown and starves nearby non-vanished players of legitimate targeting.
                // (Regressed twice before by re-adding this exact call; see commits c0c4722/7fdcaef.)
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isVanished(player)) return;

        // Always block horse/donkey/mule/llama interaction (mounting, feeding, etc.)
        if (event.getRightClicked() instanceof org.bukkit.entity.AbstractHorse) {
            event.setCancelled(true);
            sendRuleDeny(player, RuleManager.CAN_INTERACT, "warnings.action-horse-interaction");
            return;
        }

        // Block other entity interactions if CAN_INTERACT rule is OFF
        if (config.preventEntityInteract || !rules.getRule(player, RuleManager.CAN_INTERACT)) {
            event.setCancelled(true);
            sendRuleDeny(player, RuleManager.CAN_INTERACT, "warnings.action-entity-interaction");
        }
    }

    @EventHandler
    public void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!plugin.isVanished(player)) return;
        if (!rules.getRule(player, RuleManager.CAN_INTERACT)) {
            // Allow clicking in the player's own inventory, block external containers
            if (event.getClickedInventory() != null
                    && event.getClickedInventory().getType() != org.bukkit.event.inventory.InventoryType.PLAYER) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onServerListPing(PaperServerListPingEvent event) {
        if (config.adjustServerListCount) {
            event.setNumPlayers(plugin.getPermissionManager().publicOnlineCount());
        }
        if (config.hideFromServerList) event.getListedPlayers().removeIf(profile -> plugin.isVanished(profile.id()));
    }

    @EventHandler
    public void onTabComplete(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        event.getCommands().removeIf(command -> !plugin.canAdvertiseCommand(player, command));
        if (!plugin.getPermissionManager().hasPermission(player, "vanishpp.vanish")) {
            // Hide ALL vanish++ commands from non-staff to keep the plugin undetectable
            Set<String> vanishCmds = Set.of("vanish", "v", "sv", "vperms", "vanishrules", "vrules",
                    "vsettings", "vanishchat", "vchat", "vanishignore", "vignore", "vanishlist", "vlist",
                    "vanishhelp", "vhelp", "vanishconfig", "vconfig", "vack", "vanishreload", "vreload");
            event.getCommands().removeIf(cmd -> vanishCmds.contains(cmd) || cmd.startsWith("vanishpp:"));
        }
        if (config.hideTabComplete && !plugin.getPermissionManager().hasPermission(player, "vanishpp.see")) {
            event.getCommands().removeIf(cmd -> cmd.contains(":"));
        }
    }

    @EventHandler
    public void onSculkSensor(BlockReceiveGameEvent event) {
        if (config.preventSculk && event.getEntity() instanceof Player player && plugin.isVanished(player)
                && !rules.getRule(player, RuleManager.CAN_TRIGGER_PHYSICAL))
            event.setCancelled(true);
    }

    @EventHandler
    public void onRaidTrigger(RaidTriggerEvent event) {
        if (config.preventRaid && plugin.isVanished(event.getPlayer()))
            event.setCancelled(true);
    }

    @EventHandler
    public void onBedEnter(PlayerBedEnterEvent event) {
        Player p = event.getPlayer();
        if (!plugin.isVanished(p)) return;
        if (!rules.getRule(p, RuleManager.CAN_INTERACT)) {
            event.setCancelled(true);
            sendRuleDeny(p, RuleManager.CAN_INTERACT, "warnings.action-sleeping");
        } else if (config.preventSleeping) {
            event.setCancelled(true);
            sendConfigDeny(p, "invisibility-features.prevent-sleeping", "warnings.action-sleeping");
        }
    }

    @EventHandler
    public void onMount(org.bukkit.event.entity.EntityMountEvent event) {
        if (event.getEntity() instanceof Player p && plugin.isVanished(p)
                && !rules.getRule(p, RuleManager.CAN_INTERACT)) {
            event.setCancelled(true);
            sendRuleDeny(p, RuleManager.CAN_INTERACT, "warnings.action-mounting");
        }
    }

    @EventHandler
    public void onAdvancement(org.bukkit.event.player.PlayerAdvancementDoneEvent event) {
        if (config.hideAdvancements && plugin.isVanished(event.getPlayer()))
            event.message(null);
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent event) {
        if (config.disableHunger && event.getEntity() instanceof Player p && plugin.isVanished(p)) {
            // Only prevent hunger from decreasing (decay), allow it to increase (eating)
            if (event.getFoodLevel() < p.getFoodLevel()) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (config.hideDeathMessages && plugin.isVanished(event.getEntity()))
            event.deathMessage(null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        // The respawned player may carry a new entity id; refresh the packet-listener cache.
        plugin.getVanishScheduler().runLaterEntity(player, () -> {
            if (player.isOnline() && plugin.getPacketHook() != null)
                plugin.getPacketHook().cachePlayer(player);
        }, 1L);
        if (!plugin.isVanished(player)) return;
        plugin.getVanishScheduler().runLaterEntity(player, () -> {
            if (player.isOnline() && plugin.isVanished(player))
                plugin.resyncVanishEffects(player);
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (plugin.getPacketHook() != null) plugin.getPacketHook().cachePlayer(player);
        if (!plugin.isVanished(player)) return;
        plugin.getVanishScheduler().runLaterEntity(player, () -> {
            if (player.isOnline() && plugin.isVanished(player))
                plugin.resyncVanishEffects(player);
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (!plugin.isVanished(player)) return;
        plugin.getVanishScheduler().runLaterEntity(player, () -> {
            if (player.isOnline() && plugin.isVanished(player)) {
                plugin.refreshVanishFlight(player);
            }
        }, 1L);
    }

    /** Double-tap shift while vanished → toggle spectator mode. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return; // only on press, not release
        Player p = event.getPlayer();
        if (!plugin.isVanished(p)) return;
        if (!config.vanishGamemodesEnabled) return;
        if (!plugin.getPermissionManager().hasPermission(p, "vanishpp.spectator")) return;
        if (!rules.getRule(p, RuleManager.SPECTATOR_GAMEMODE)) return;

        UUID uuid = p.getUniqueId();
        long now = System.currentTimeMillis();
        long last = lastSneakTime.getOrDefault(uuid, 0L);
        lastSneakTime.put(uuid, now);

        if (now - last > 400) return; // not a double-tap

        if (p.getGameMode() != GameMode.SPECTATOR) {
            plugin.saveGamemodeForRestore(p);
            p.setGameMode(GameMode.SPECTATOR);
            plugin.triggerActionBarWarning(p, plugin.getMessageManager().parse(
                    config.getLanguageManager().getMessage("spectator.entered"), p), 3000);
        } else {
            plugin.restoreSavedGamemode(p);
            plugin.triggerActionBarWarning(p, plugin.getMessageManager().parse(
                    config.getLanguageManager().getMessage("spectator.exited")
                            .replace("%gamemode%", p.getGameMode().name().toLowerCase()), p), 3000);
        }
    }

    private void handleSilentChest(PlayerInteractEvent event) {
        if (!config.silentChests)
            return;
        Player player = event.getPlayer();
        if (!plugin.isVanished(player) || !plugin.getPermissionManager().hasPermission(player, "vanishpp.silentchest")
                || player.isSneaking())
            return;
        Block block = event.getClickedBlock();
        if (block == null)
            return;
        Material type = block.getType();
        boolean isContainer = type == Material.CHEST || type == Material.TRAPPED_CHEST || type == Material.BARREL
                || type.name().endsWith("SHULKER_BOX") || type == Material.ENDER_CHEST
                // Copper chests (all oxidation + waxed variants), 1.21+
                || type.name().endsWith("COPPER_CHEST");
        if (!isContainer) return;

        event.setCancelled(true);

        if (plugin.hasPacketHook()) {
            // Register the block key(s) BEFORE opening so packet suppression is already
            // active when Container.startOpen() fires its BLOCK_ACTION and sound packets.
            // A double chest is two independent tile entities (one per half), each firing its
            // own block_action broadcast — both halves' positions must be registered, not just
            // the one actually clicked, or the other half's animation/sound leaks to observers.
            Set<String> blockKeys = new java.util.HashSet<>();
            blockKeys.add(net.thecommandcraft.vanishpp.utils.SilentContainerSessions.key(block));
            if (block.getState() instanceof Chest chestState
                    && chestState.getInventory().getHolder() instanceof DoubleChest doubleChest) {
                for (InventoryHolder half : new InventoryHolder[]{doubleChest.getLeftSide(), doubleChest.getRightSide()}) {
                    if (half instanceof Chest halfChest) {
                        org.bukkit.Location loc = halfChest.getLocation();
                        blockKeys.add(net.thecommandcraft.vanishpp.utils.SilentContainerSessions.key(loc.getWorld().getUID(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
                    }
                }
            }
            player.closeInventory();
            var session = plugin.silentContainers.open(player.getUniqueId(), blockKeys, block);
            silentChestViewers.put(player.getUniqueId(), player.getGameMode());

            if (type == Material.ENDER_CHEST) {
                // Each player has their own ender chest inventory — open it directly.
                if (player.openInventory(player.getEnderChest()) == null) {
                    plugin.silentContainers.retire(session);
                    silentChestViewers.remove(player.getUniqueId());
                }
            } else if (block.getState() instanceof Container c) {
                // Open the real container inventory directly.
                // Session suppression applies to other viewers, including unrelated vanished staff.
                // This is vanilla-correct: no snapshot, no sync-back race, hoppers/plugins see
                // live changes immediately as they happen.
                if (player.openInventory(c.getInventory()) == null) {
                    plugin.silentContainers.retire(session);
                    silentChestViewers.remove(player.getUniqueId());
                }
            } else {
                // Not a recognised container state — roll back registration
                plugin.silentContainers.retire(session);
                silentChestViewers.remove(player.getUniqueId());
            }
        } else {
            // No packet library: use spectator mode fallback, warn player
            GameMode original = player.getGameMode();
            if (original != GameMode.SPECTATOR) {
                silentChestViewers.put(player.getUniqueId(), original);
                player.setGameMode(GameMode.SPECTATOR);
            }
            Inventory inv = (type == Material.ENDER_CHEST) ? player.getEnderChest()
                    : (block.getState() instanceof Container c ? c.getInventory() : null);
            if (inv != null) {
                player.openInventory(inv);
                // Show install link for better experience
                net.kyori.adventure.text.Component msg = net.kyori.adventure.text.Component
                        .text("⚠ Install ", NamedTextColor.YELLOW)
                        .append(net.kyori.adventure.text.Component.text("[ProtocolLib]", NamedTextColor.AQUA,
                                TextDecoration.UNDERLINED)
                                .clickEvent(ClickEvent.openUrl("https://github.com/dmulloy2/ProtocolLib/releases/"))
                                .hoverEvent(HoverEvent.showText(net.kyori.adventure.text.Component.text(
                                        "Click to open its GitHub download page", NamedTextColor.GRAY))))
                        .append(net.kyori.adventure.text.Component.text(" or ", NamedTextColor.YELLOW))
                        .append(net.kyori.adventure.text.Component.text("[PacketEvents]", NamedTextColor.AQUA,
                                TextDecoration.UNDERLINED)
                                .clickEvent(ClickEvent.openUrl(StartupChecker.PACKETEVENTS_URL))
                                .hoverEvent(HoverEvent.showText(net.kyori.adventure.text.Component.text(
                                        "Click to open its GitHub download page", NamedTextColor.GRAY))))
                        .append(net.kyori.adventure.text.Component.text(" to move items in silent chests.", NamedTextColor.YELLOW));
                player.sendMessage(msg);
            } else {
                if (original != GameMode.SPECTATOR) player.setGameMode(original);
                silentChestViewers.remove(player.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!silentChestViewers.containsKey(uuid)) return;

        Player p = (Player) event.getPlayer();
        GameMode gm = silentChestViewers.remove(uuid);
        var closing = plugin.silentContainers.close(uuid);

        // No sync-back needed: with a packet library we open the real inventory directly,
        // so all changes are already live. With the spectator fallback we also open
        // the real inventory, so no copy is required in either path.

        if (p.isOnline()) {
            // Restore game mode only if we switched to spectator (fallback path without a packet library).
            // Fly is restored unconditionally when the stored mode requires it — do NOT gate
            // on isVanished() here because the player may have unvanished while the chest was open.
            if (gm != GameMode.SPECTATOR && p.getGameMode() == GameMode.SPECTATOR) {
                p.setGameMode(gm);
                plugin.refreshVanishFlight(p);
            }
        }

        // Delay removal so the packet library still suppresses close animation + sound packets
        // that fire AFTER InventoryCloseEvent. This has to be generous, not just a couple
        // of ticks: the immediate close triggers one block_action broadcast, but vanilla's
        // periodic per-tick opener-count recheck (ContainerOpenersCounter) independently
        // re-broadcasts the same state change on a later tick too. Verified against a real
        // server that a 3-tick window (the original value) reliably misses that second
        // broadcast and leaks it; 60 ticks (3s) reliably covers it.
        if (closing != null)
            plugin.getVanishScheduler().runLaterGlobal(() -> plugin.silentContainers.retire(closing), 60L);
    }

    private static final long RULE_NOTIFY_COOLDOWN_MS = 60000;

    private static boolean isThrowableItem(org.bukkit.Material mat) {
        return switch (mat) {
            case SNOWBALL, EGG, ENDER_PEARL, EXPERIENCE_BOTTLE, SPLASH_POTION,
                 LINGERING_POTION, TRIDENT, BOW, CROSSBOW -> true;
            default -> mat.name().endsWith("_SPAWN_EGG");
        };
    }

    private void sendRuleDeny(Player p, String ruleName, String actionName) {
        LanguageManager lm = config.getLanguageManager();
        // Resolve the action description — if it looks like a language key, translate it
        String actionDisplay = actionName.startsWith("warnings.") ? lm.getMessage(actionName) : actionName;
        plugin.triggerActionBarWarning(p,
                plugin.getMessageManager()
                        .parse(lm.getMessage("warnings.action-blocked-actionbar").replace("%action%", actionDisplay), p));
        if (!rules.getRule(p, RuleManager.SHOW_NOTIFICATIONS))
            return;
        UUID uuid = p.getUniqueId();
        long now = System.currentTimeMillis();
        Map<String, Long> playerCooldowns = ruleNotificationCooldowns.computeIfAbsent(uuid, k -> new HashMap<>());
        // Enforce cooldown — don't spam the same message more than once per 3 seconds
        if (now - playerCooldowns.getOrDefault(ruleName, 0L) < RULE_NOTIFY_COOLDOWN_MS)
            return;
        playerCooldowns.put(ruleName, now);

        String message = lm.getMessage("warnings.vanish-blocked")
                .replace("%action%", actionDisplay)
                .replace("%rule%", ruleName);
        plugin.getMessageManager().sendMessage(p, message);

        // Interactive buttons: [Allow 1m], [Allow permanently], [Unvanish], [Hide notifications]
        Component allow1m = plugin.getMessageManager().parse(lm.getMessage("warnings.button-allow-1m"), p)
                .clickEvent(ClickEvent.runCommand("/vrules " + ruleName + " true 60"))
                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                        lm.getMessage("warnings.button-allow-1m-hover").replace("%rule%", ruleName), p)));
        Component allowPerm = plugin.getMessageManager().parse(lm.getMessage("warnings.button-allow-perm"), p)
                .clickEvent(ClickEvent.runCommand("/vrules " + ruleName + " true"))
                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                        lm.getMessage("warnings.button-allow-perm-hover").replace("%rule%", ruleName), p)));
        Component unvanish = plugin.getMessageManager().parse(lm.getMessage("warnings.button-unvanish"), p)
                .clickEvent(ClickEvent.runCommand("/vanish"))
                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                        lm.getMessage("warnings.button-unvanish-hover").replace("%action%", actionDisplay), p)));
        Component hideNotifs = plugin.getMessageManager().parse(lm.getMessage("warnings.button-hide-notifs"), p)
                .clickEvent(ClickEvent.runCommand("/vrules show_notifications false"))
                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                        lm.getMessage("warnings.button-hide-notifs-hover"), p)));
        p.sendMessage(allow1m.append(Component.text("  ")).append(allowPerm).append(Component.text("  "))
                .append(unvanish).append(Component.text("  ")).append(hideNotifs));
    }

    /** Notify player that a config-level setting blocked their action, with a button to change it. */
    private void sendConfigDeny(Player p, String configPath, String actionName) {
        LanguageManager lm = config.getLanguageManager();
        String actionDisplay = actionName.startsWith("warnings.") ? lm.getMessage(actionName) : actionName;
        plugin.triggerActionBarWarning(p,
                plugin.getMessageManager()
                        .parse(lm.getMessage("warnings.action-blocked-actionbar").replace("%action%", actionDisplay), p));
        UUID uuid = p.getUniqueId();
        long now = System.currentTimeMillis();
        Map<String, Long> playerCooldowns = ruleNotificationCooldowns.computeIfAbsent(uuid, k -> new HashMap<>());
        if (now - playerCooldowns.getOrDefault(configPath, 0L) < RULE_NOTIFY_COOLDOWN_MS)
            return;
        playerCooldowns.put(configPath, now);

        String message = lm.getMessage("warnings.config-blocked")
                .replace("%action%", actionDisplay)
                .replace("%path%", configPath);
        plugin.getMessageManager().sendMessage(p, message);

        Component unvanish = plugin.getMessageManager().parse(lm.getMessage("warnings.button-unvanish"), p)
                .clickEvent(ClickEvent.runCommand("/vanish"))
                .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                        lm.getMessage("warnings.button-unvanish-hover").replace("%action%", actionDisplay), p)));
        if (p.hasPermission("vanishpp.config")) {
            Component changeBtn = plugin.getMessageManager().parse(lm.getMessage("warnings.button-disable-config"), p)
                    .clickEvent(ClickEvent.runCommand("/vconfig " + configPath + " false"))
                    .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                            lm.getMessage("warnings.button-disable-config-hover").replace("%path%", configPath), p)));
            p.sendMessage(changeBtn.append(Component.text("  ")).append(unvanish));
        } else {
            p.sendMessage(unvanish);
        }
    }

    // ── Invsee: shift-right-click a player to view their inventory ─────────────
    //
    // Delegates to OpenInv or InvSee++ (soft-dep) for full inventory access
    // (armor, offhand, crafting). Falls back to opening target.getInventory()
    // directly (main 36 slots only) when neither is installed.
    //
    // Delegation uses a temporary PermissionAttachment so the viewer needs no
    // OpenInv/InvSee++ permissions of their own — only vanishpp.invsee.

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInvsee(PlayerInteractEntityEvent event) {
        Player viewer = event.getPlayer();
        if (!viewer.isSneaking()) return;
        if (!(event.getRightClicked() instanceof Player target)) return;
        if (!config.invseeShiftClick) return;
        if (!viewer.hasPermission("vanishpp.invsee")) return;

        event.setCancelled(true);
        boolean canModify = viewer.hasPermission("vanishpp.invsee.modify");

        // ── OpenInv ──────────────────────────────────────────────────────────
        if (Bukkit.getPluginManager().isPluginEnabled("OpenInv")) {
            org.bukkit.permissions.PermissionAttachment att = viewer.addAttachment(plugin);
            att.setPermission("openinv.openinv", true);
            att.setPermission("openinv.modify", canModify);
            invseeAttachments.put(viewer.getUniqueId(), att);
            viewer.performCommand("openinv " + target.getName());
            return;
        }

        // ── InvSee++ ─────────────────────────────────────────────────────────
        if (Bukkit.getPluginManager().isPluginEnabled("InvSeePlusPlus")) {
            org.bukkit.permissions.PermissionAttachment att = viewer.addAttachment(plugin);
            att.setPermission("invseeplusplus.invsee.view", true);
            att.setPermission("invseeplusplus.invsee.edit", canModify);
            invseeAttachments.put(viewer.getUniqueId(), att);
            viewer.performCommand("invsee " + target.getName());
            return;
        }

        // ── Fallback: direct pointer (no armor/offhand) ───────────────────────
        plugin.invseeTargets.put(viewer.getUniqueId(), target);
        if (!canModify) plugin.invseeViewOnly.add(viewer.getUniqueId());
        viewer.openInventory(target.getInventory());

        long now = System.currentTimeMillis();
        if (!plugin.getPlayerData().acknowledged(viewer.getUniqueId(), "invsee-hint")
                && now - invseeHintCooldowns.getOrDefault(viewer.getUniqueId(), 0L) >= 60_000L) {
            invseeHintCooldowns.put(viewer.getUniqueId(), now);
            LanguageManager lm = config.getLanguageManager();
            viewer.sendMessage(Component.text(" "));
            viewer.sendMessage(plugin.getMessageManager().parse(lm.getMessage("warnings.invsee-hint-header"), viewer));
            viewer.sendMessage(plugin.getMessageManager().parse(lm.getMessage("warnings.invsee-hint-line"), viewer));
            viewer.sendMessage(plugin.getMessageManager().parse(lm.getMessage("warnings.invsee-hint-sub"), viewer));
            viewer.sendMessage(
                    Component.text("   ").append(
                    Component.text("[ OpenInv ]", NamedTextColor.AQUA, TextDecoration.BOLD)
                            .clickEvent(ClickEvent.openUrl("https://github.com/Jikoo/OpenInv/releases"))
                            .hoverEvent(HoverEvent.showText(Component.text(
                                    "Download OpenInv — full inventory access (GitHub)", NamedTextColor.GRAY))))
                    .append(Component.text("  "))
                    .append(Component.text("[ InvSee++ ]", NamedTextColor.AQUA, TextDecoration.BOLD)
                            .clickEvent(ClickEvent.openUrl("https://modrinth.com/plugin/invsee++"))
                            .hoverEvent(HoverEvent.showText(Component.text(
                                    "Download InvSee++ — full inventory access (Modrinth)", NamedTextColor.GRAY))))
                    .append(Component.text("  "))
                    .append(plugin.getMessageManager().parse(lm.getMessage("warnings.button-dismiss"), viewer)
                            .clickEvent(ClickEvent.runCommand("/vack invsee_hint"))
                            .hoverEvent(HoverEvent.showText(plugin.getMessageManager().parse(
                                    lm.getMessage("warnings.button-dismiss-hover"), viewer)))));
            viewer.sendMessage(Component.text(" "));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvseeClickLock(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        if (!plugin.invseeViewOnly.contains(viewer.getUniqueId())) return;
        int raw = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (raw >= 0 && raw < topSize) {
            event.setCancelled(true);
        } else if (event.getAction() == org.bukkit.event.inventory.InventoryAction.MOVE_TO_OTHER_INVENTORY
                || event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvseeDragLock(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        if (!plugin.invseeViewOnly.contains(viewer.getUniqueId())) return;
        int topSize = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < topSize) { event.setCancelled(true); return; }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInvseeClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player viewer)) return;
        plugin.invseeTargets.remove(viewer.getUniqueId());
        plugin.invseeViewOnly.remove(viewer.getUniqueId());
        org.bukkit.permissions.PermissionAttachment att = invseeAttachments.remove(viewer.getUniqueId());
        if (att != null) att.remove();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInvseeTargetQuit(PlayerQuitEvent event) {
        UUID targetId = event.getPlayer().getUniqueId();
        plugin.invseeTargets.entrySet().removeIf(e -> {
            if (!e.getValue().getUniqueId().equals(targetId)) return false;
            Player viewer = Bukkit.getPlayer(e.getKey());
            if (viewer != null) {
                plugin.invseeViewOnly.remove(e.getKey());
                viewer.closeInventory();
            }
            return true;
        });
    }

}
