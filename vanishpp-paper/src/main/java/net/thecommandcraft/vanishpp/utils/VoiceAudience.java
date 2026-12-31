package net.thecommandcraft.vanishpp.utils;

import net.thecommandcraft.vanishpp.Vanishpp;
import net.thecommandcraft.vanishpp.common.visibility.AudiencePolicy;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Async and cross-region callbacks read immutable facts published from player-owned tasks. */
public final class VoiceAudience {
    public record Facts(boolean permission, int seeLevel, int vanishLevel) {}
    private record Settings(boolean enabled, boolean layered, boolean vanishedHearOthers) {}
    private final Vanishpp plugin;
    private final Map<UUID, Facts> players = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> departing = ConcurrentHashMap.newKeySet();
    private volatile Settings settings = new Settings(false, true, false);
    /** Counts every change; what is captured before a change that concerns the player is not published. */
    private long changes, lastChangeForAll;
    private final Map<UUID, Long> lastChange = new HashMap<>();

    public VoiceAudience(Vanishpp plugin) { this.plugin = plugin; }

    public void refresh() {
        var config = plugin.getConfigManager();
        settings = new Settings(config.voiceChatEnabled, config.layeredPermsEnabled, config.voiceChatVanishedHearOthers);
        java.util.Set<UUID> online = new java.util.HashSet<>();
        synchronized (this) { // or it could forget the change of a player who joins meanwhile
            plugin.getServer().getOnlinePlayers().forEach(player -> online.add(player.getUniqueId()));
            departing.removeIf(uuid -> !online.contains(uuid));
            lastChange.keySet().retainAll(online);
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            publish(player);
        }
    }

    public void publish(Player player) { publish(player, published -> {}); }

    /** @param done gets, on the player's thread, whether the facts were published; not if something cleared them meanwhile */
    public void publish(Player player, Consumer<Boolean> done) {
        long ticket = lastChange(player.getUniqueId());
        plugin.getVanishScheduler().runEntityNow(player, () -> {
            boolean published = false;
            if (player.isOnline() && !departing.contains(player.getUniqueId())) {
                Facts facts = plugin.getPermissionManager().voiceFacts(player);
                synchronized (this) {
                    published = ticket == lastChange(player.getUniqueId());
                    if (published) players.put(player.getUniqueId(), facts);
                }
            }
            done.accept(published);
        });
    }

    public Facts facts(UUID player) { return players.get(player); }

    private synchronized long lastChange(UUID player) { return Math.max(lastChangeForAll, lastChange.getOrDefault(player, 0L)); }

    public synchronized void invalidate(UUID player) { lastChange.put(player, ++changes); players.remove(player); }
    public synchronized void invalidateAll() { lastChangeForAll = ++changes; players.clear(); }
    public synchronized void retire(UUID player) { departing.add(player); invalidate(player); }
    public synchronized void joined(UUID player) { departing.remove(player); invalidate(player); }

    public synchronized void close() {
        invalidateAll();
        settings = new Settings(false, true, false);
        departing.clear();
    }

    /**
     * The listener must be allowed to see the speaker. Unless vanished-can-hear-others is on, the speaker must also be
     * allowed to see the listener, so vanished players only hear players who can see them.
     */
    public boolean canHear(UUID receiver, UUID sender) {
        Settings current = settings;
        return !current.enabled() || (canSee(receiver, sender, current.layered())
                && (receiver == null || current.vanishedHearOthers() || canSee(sender, receiver, current.layered())));
    }

    /**
     * Whether the viewer may see the subject, from the published permission facts. Safe on any thread; used where a
     * live permission check is not allowed (audio and network threads).
     */
    public boolean canSee(UUID viewer, UUID subject) {
        return canSee(viewer, subject, plugin.getConfigManager().layeredPermsEnabled);
    }

    private boolean canSee(UUID viewer, UUID subject, boolean layered) {
        if (!plugin.isVanished(subject)) return true;
        Facts observer = viewer == null ? null : players.get(viewer);
        Facts target = players.get(subject);
        return AudiencePolicy.canSee(viewer, subject, true,
                observer != null && target != null && observer.permission(), layered,
                observer == null ? 0 : observer.seeLevel(), target == null ? Integer.MAX_VALUE : target.vanishLevel());
    }
}
