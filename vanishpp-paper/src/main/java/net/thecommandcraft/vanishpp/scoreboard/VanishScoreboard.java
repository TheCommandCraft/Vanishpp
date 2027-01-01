package net.thecommandcraft.vanishpp.scoreboard;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

public class VanishScoreboard {

    // 16 unique dummy entries — one per line slot.
    // Actual text lives in team prefix so updating a line only sends UpdateTeams packet (no flicker).
    private static final String[] ENTRIES = {
        "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7",
        "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };

    private final Vanishpp plugin;
    private final Map<UUID, Scoreboard> boards = new ConcurrentHashMap<>();
    // A player's /vsb choice (true = off). Saved as an acknowledgement so it survives rejoins and, with SQL storage,
    // follows the player across servers. Replaces the old vanishpp.scoreboard.bypass permission, which a "*"
    // permission (LuckPerms) granted to every admin, so they never got the board automatically.
    static final String OFF_ID = "scoreboard-off";
    private final Map<UUID, Boolean> offChoice = new ConcurrentHashMap<>();
    // The scoreboard each player had before the vanish board, given back when it closes. Hub plugins (DeluxeHub and
    // others) set a per-player board once on join and never again, so falling back to the main board would lose it.
    private final Map<UUID, Scoreboard> previousBoards = new ConcurrentHashMap<>();

    // Movement-triggered update state
    private final Map<UUID, Long> movementCooldowns = new ConcurrentHashMap<>();
    /** Takes the movement packet listener out again; null when there is none. */
    private Runnable stopMovementListener;
    // Epoch-based cancellation: incrementing taskEpoch makes the previous timer runnable a no-op.
    private volatile int taskEpoch = 0;
    private boolean timerRunning = false;
    private Runnable cancelTimer = () -> {};
    private boolean mirrorWarned;

    public VanishScoreboard(Vanishpp plugin) {
        this.plugin = plugin;
    }

    // -------------------------------------------------------------------------
    // Lifecycle
    // -------------------------------------------------------------------------

    public void onVanish(Player player) {
        if (!plugin.getConfigManager().scoreboardEnabled) return;
        if (!plugin.getConfigManager().scoreboardAutoShow) return;
        if (!player.hasPermission("vanishpp.scoreboard")) return;
        if (isTurnedOff(player.getUniqueId())) return;
        show(player);
    }

    public void onUnvanish(Player player) {
        hide(player);
    }

    public boolean toggle(Player player) {
        boolean off = boards.containsKey(player.getUniqueId());
        rememberChoice(player.getUniqueId(), off);
        if (off) hide(player); else show(player);
        return !off;
    }

    private boolean isTurnedOff(UUID uuid) {
        Boolean off = offChoice.get(uuid);
        return off != null ? off : plugin.getPlayerData().acknowledged(uuid, OFF_ID);
    }

    private void rememberChoice(UUID uuid, boolean off) {
        offChoice.put(uuid, off);
        plugin.submitStorageWork(() -> {
            if (off) plugin.getStorageProvider().addAcknowledgement(uuid, OFF_ID);
            else plugin.getStorageProvider().removeAcknowledgement(uuid, OFF_ID);
        });
    }

    public boolean isVisible(Player player) {
        return boards.containsKey(player.getUniqueId());
    }

    public void show(Player player) {
        if (!plugin.getVanishScheduler().supportsScoreboards()) return;
        if (boards.containsKey(player.getUniqueId())) return;
        boolean wasEmpty = boards.isEmpty();

        ScoreboardManager sm = Bukkit.getScoreboardManager();
        Scoreboard sb = sm.getNewScoreboard();

        // Read the title from the language file
        String title = plugin.getLanguageManager().getMessage("scoreboards.title");
        Objective obj = sb.registerNewObjective("vanishpp", Criteria.DUMMY, parse(title));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        for (String entry : ENTRIES) {
            Team team = sb.registerNewTeam("vpp_" + entry.charAt(1));
            team.addEntry(entry);
        }

        Scoreboard current = player.getScoreboard();
        if (current.getObjective("vanishpp") == null) previousBoards.put(player.getUniqueId(), current); // not ours (forceReshow)
        boards.put(player.getUniqueId(), sb);
        mirror(player, sb);
        update(player, sb, obj);
        player.setScoreboard(sb);
        if (wasEmpty) startTimerTask(); // first board opened — start the timer
    }

    /**
     * Force-rebuild this player's board from scratch: drops the tracked board and
     * shows a brand-new one. Unlike merely re-setting the same Scoreboard object,
     * this re-sends a full scoreboard so it replaces whatever another plugin
     * (e.g. TAB via packet injection) put on the client after PlayerJoinEvent.
     */
    public void forceReshow(Player player) {
        if (!plugin.getConfigManager().scoreboardEnabled) return;
        if (!plugin.isVanished(player)) return;
        if (isTurnedOff(player.getUniqueId())) return;
        if (!player.hasPermission("vanishpp.scoreboard")) return;
        boards.remove(player.getUniqueId());
        show(player);
    }

    public void hide(Player player) {
        if (!boards.containsKey(player.getUniqueId())) return;
        Scoreboard ours = boards.remove(player.getUniqueId());
        movementCooldowns.remove(player.getUniqueId());
        restorePrevious(player, ours);
        if (boards.isEmpty()) { cancelTimer.run(); taskEpoch++; timerRunning = false; }
    }

    /** Gives the player the board they had before, unless something else replaced the vanish board meanwhile. */
    private void restorePrevious(Player player, Scoreboard ours) {
        Scoreboard previous = previousBoards.remove(player.getUniqueId());
        if (ours != null && player.getScoreboard() != ours) return;
        player.setScoreboard(previous != null ? previous : Bukkit.getScoreboardManager().getMainScoreboard());
    }

    public void cleanup(UUID uuid) {
        previousBoards.remove(uuid);
        boards.remove(uuid);
        offChoice.remove(uuid); // stored; read again on the next join
        movementCooldowns.remove(uuid);
        if (boards.isEmpty()) { cancelTimer.run(); taskEpoch++; timerRunning = false; }
    }

    // -------------------------------------------------------------------------
    // Task management (called from Vanishpp.reloadPluginConfig / onEnable)
    // -------------------------------------------------------------------------

    /** Re-register the movement listener (called on reload). Timer starts on demand via show(). */
    public void reload() {
        registerMovementListener();
        // Restart timer only if the scoreboard is already active for someone
        if (!boards.isEmpty()) startTimerTask();
    }

    private void startTimerTask() {
        cancelTimer.run();
        timerRunning = true;
        final int myEpoch = ++taskEpoch; // invalidate any previously scheduled task
        int interval = Math.max(1, plugin.getScoreboardConfig().getInt("update-interval", 1));
        cancelTimer = plugin.getVanishScheduler().startTimer(() -> {
            if (taskEpoch != myEpoch) return;
            for (UUID uuid : new ArrayList<>(boards.keySet())) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) plugin.getVanishScheduler().runEntityNow(p, () -> { if (p.isOnline()) tick(p); });
            }
        }, interval, interval);
    }

    private void registerMovementListener() {
        if (!plugin.getVanishScheduler().supportsScoreboards()) return;
        // Remove stale listener before re-adding
        if (stopMovementListener != null) {
            stopMovementListener.run();
            stopMovementListener = null;
        }
        if (!plugin.hasPacketHook()) return;
        if (!plugin.getScoreboardConfig().getBoolean("movement-update", true)) return;

        long cooldownMs = plugin.getScoreboardConfig().getLong("movement-cooldown", 100);
        if (plugin.hasProtocolLib())
            stopMovementListener = new ScoreboardMovementListener(plugin, boards, movementCooldowns, cooldownMs, this::tick)::unregister;
        else
            stopMovementListener = new PacketEventsMovementListener(player -> onMove(player, cooldownMs))::unregister;
    }

    /** Called on a network thread for every movement packet; the board itself is updated on the player's own thread. */
    private void onMove(Player player, long cooldownMs) {
        UUID uuid = player.getUniqueId();
        if (!boards.containsKey(uuid)) return;
        long now = System.currentTimeMillis();
        Long last = movementCooldowns.get(uuid);
        if (last != null && now - last < cooldownMs) return;
        movementCooldowns.put(uuid, now);
        plugin.getVanishScheduler().runEntityNow(player, () -> { if (player.isOnline()) tick(player); });
    }

    public void shutdown() {
        cancelTimer.run();
        taskEpoch++; // invalidate running timer task
        timerRunning = false;
        if (stopMovementListener != null) {
            stopMovementListener.run();
            stopMovementListener = null;
        }
        for (UUID uuid : new ArrayList<>(boards.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) restorePrevious(p, boards.get(uuid));
        }
        boards.clear();
        previousBoards.clear();
        offChoice.clear();
        movementCooldowns.clear();
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    private void tick(Player player) {
        Scoreboard sb = boards.get(player.getUniqueId());
        if (sb == null) return;
        Objective obj = sb.getObjective("vanishpp");
        if (obj != null) update(player, sb, obj);
        mirror(player, sb);
    }

    /** Copies the teams and tab/below-name objectives of the player's real board onto the vanish board. */
    private void mirror(Player player, Scoreboard sb) {
        try {
            Scoreboard real = previousBoards.get(player.getUniqueId());
            ScoreboardMirror.sync(real != null ? real : Bukkit.getScoreboardManager().getMainScoreboard(), sb);
        } catch (RuntimeException | LinkageError e) {
            if (!mirrorWarned) {
                mirrorWarned = true;
                plugin.getLogger().warning("Vanish scoreboard: could not copy the teams of the player's own board: " + e);
            }
        }
    }

    private void update(Player player, Scoreboard sb, Objective obj) {
        // Read title and line content from the language file
        String title = plugin.getLanguageManager().getMessage("scoreboards.title");
        List<String> rawLines = plugin.getLanguageManager().getStringList("scoreboards.lines");
        // Fall back to an empty list if the language file lacks the lines key (avoids NPE)
        if (rawLines == null) rawLines = Collections.emptyList();

        obj.displayName(parse(title));

        List<String> lines = padColumns(rawLines); // align | separators automatically
        int maxLines = Math.min(lines.size(), ENTRIES.length);

        for (int i = 0; i < ENTRIES.length; i++) {
            String entry = ENTRIES[i];
            Team team = sb.getTeam("vpp_" + entry.charAt(1));
            if (team == null) continue;

            if (i < maxLines) {
                Component resolved = applyPlaceholders(player, lines.get(i));
                team.prefix(resolved);
                team.suffix(Component.empty());

                Score score = obj.getScore(entry);
                score.setScore(maxLines - i);
                try {
                    score.numberFormat(NumberFormat.blank()); // hide the score numbers entirely
                } catch (Exception ignored) {
                    // MockBukkit doesn't implement numberFormat() — gracefully degrade
                }
            } else {
                sb.resetScores(entry);
            }
        }
    }

    /**
     * Scans all lines for a {@code |} column separator, measures each label's
     * visible character count (after stripping &amp;X color codes), and pads
     * shorter labels with spaces so every {@code |} lands at the same column.
     *
     * <p>Lines without a {@code |} are returned unchanged. Because Minecraft uses
     * a proportional font this gives near-perfect visual alignment for typical
     * label words; it cannot be pixel-perfect without a resource pack.</p>
     */
    private static List<String> padColumns(List<String> lines) {
        int maxLen = 0;
        int[] lens = new int[lines.size()];
        int[] pipes = new int[lines.size()];
        Arrays.fill(pipes, -1);

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int p = line.indexOf('|');
            if (p > 0) {
                pipes[i] = p;
                String vis = stripColors(line.substring(0, p)).stripTrailing();
                lens[i] = vis.length();
                if (lens[i] > maxLen) maxLen = lens[i];
            }
        }

        if (maxLen == 0) return lines; // no | found — return as-is

        List<String> out = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            if (pipes[i] < 0) {
                out.add(lines.get(i));
            } else {
                int pad = maxLen - lens[i];
                // Insert spaces just before the | so padding appears in the
                // label's current color (invisible against the scoreboard bg).
                String before = lines.get(i).substring(0, pipes[i]);
                String from   = lines.get(i).substring(pipes[i]);
                out.add(before + " ".repeat(pad) + from);
            }
        }
        return out;
    }

    /** Strip {@code &X} and {@code §X} legacy color/format codes from a string. */
    private static String stripColors(String s) {
        return s.replaceAll("[&§][0-9a-fk-orxA-FK-ORX]", "");
    }

    private Component parse(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    // -------------------------------------------------------------------------
    // Placeholders
    // -------------------------------------------------------------------------

    private Component applyPlaceholders(Player player, String text) {
        if (!text.contains("%")) return parse(text); // fast path

        // --- Server stats (cheap) ---
        double tps = 20.0;
        String tpsColor = "&a";
        try {
            tps = Math.min(20.0, Bukkit.getServer().getTPS()[0]);
            tpsColor = tps >= 18 ? "&a" : tps >= 15 ? "&e" : "&c";
        } catch (Exception ignored) {
            // MockBukkit or other test frameworks may not support getTPS()
        }

        long memUsed = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1024 / 1024;
        long memMax  = Runtime.getRuntime().maxMemory() / 1024 / 1024;

        // --- Time with configured timezone + optional offset ---
        String tzId = plugin.getScoreboardConfig().getString("timezone", "default");
        TimeZone tz = "default".equalsIgnoreCase(tzId)
                ? TimeZone.getDefault()
                : TimeZone.getTimeZone(tzId);
        double offsetHours = plugin.getScoreboardConfig().getDouble("timezone-offset-hours", 0.0);
        long offsetMillis  = (long) (offsetHours * 3600_000L);
        Date now = new Date(System.currentTimeMillis() + offsetMillis);
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm");
        timeFmt.setTimeZone(tz);
        SimpleDateFormat dateFmt = new SimpleDateFormat("dd/MM/yyyy");
        dateFmt.setTimeZone(tz);
        SimpleDateFormat time12Fmt = new SimpleDateFormat("h:mm");
        time12Fmt.setTimeZone(tz);
        SimpleDateFormat time12PaddedFmt = new SimpleDateFormat("hh:mm");
        time12PaddedFmt.setTimeZone(tz);
        SimpleDateFormat time12AmpmFmt = new SimpleDateFormat("h:mm a");
        time12AmpmFmt.setTimeZone(tz);
        SimpleDateFormat time12AmpmPaddedFmt = new SimpleDateFormat("hh:mm a");
        time12AmpmPaddedFmt.setTimeZone(tz);

        // --- Player position & direction ---
        org.bukkit.Location loc = player.getLocation();
        double yaw = loc.getYaw();
        if (yaw < 0) yaw += 360;
        String direction;
        if      (yaw >= 337.5 || yaw < 22.5)  direction = plugin.getLanguageManager().getMessage("scoreboards.direction-s");
        else if (yaw < 67.5)                   direction = plugin.getLanguageManager().getMessage("scoreboards.direction-sw");
        else if (yaw < 112.5)                  direction = plugin.getLanguageManager().getMessage("scoreboards.direction-w");
        else if (yaw < 157.5)                  direction = plugin.getLanguageManager().getMessage("scoreboards.direction-nw");
        else if (yaw < 202.5)                  direction = plugin.getLanguageManager().getMessage("scoreboards.direction-n");
        else if (yaw < 247.5)                  direction = plugin.getLanguageManager().getMessage("scoreboards.direction-ne");
        else if (yaw < 292.5)                  direction = plugin.getLanguageManager().getMessage("scoreboards.direction-e");
        else                                    direction = plugin.getLanguageManager().getMessage("scoreboards.direction-se");

        // --- Biome translation key (client-side translatable) ---
        NamespacedKey biomeKey = loc.getBlock().getBiome().getKey();
        String biomeTransKey = "biome." + biomeKey.getNamespace() + "." + biomeKey.getKey();

        // --- Gamemode ---
        String gm = switch (player.getGameMode()) {
            case SURVIVAL  -> "Survival";
            case CREATIVE  -> "Creative";
            case ADVENTURE -> "Adventure";
            case SPECTATOR -> "Spectator";
        };

        // --- Attributes ---
        double maxHp = 20.0;
        try { maxHp = player.getAttribute(Attribute.GENERIC_MAX_HEALTH).getValue(); } catch (Exception ignored) {}
        double armorVal = 0.0;
        try { armorVal = player.getAttribute(Attribute.GENERIC_ARMOR).getValue(); } catch (Exception ignored) {}

        // --- Handle %biome% as a TranslatableComponent (client-side i18n) ---
        if (text.contains("%biome%")) {
            int idx = text.indexOf("%biome%");
            String prefix = text.substring(0, idx);
            String suffix = text.substring(idx + 7); // skip "%biome%"

            prefix = applyStringReplacements(prefix, player, loc, direction, gm, maxHp, armorVal,
                    tps, tpsColor, memUsed, memMax, now, timeFmt, dateFmt,
                    time12Fmt, time12PaddedFmt, time12AmpmFmt, time12AmpmPaddedFmt);
            suffix = applyStringReplacements(suffix, player, loc, direction, gm, maxHp, armorVal,
                    tps, tpsColor, memUsed, memMax, now, timeFmt, dateFmt,
                    time12Fmt, time12PaddedFmt, time12AmpmFmt, time12AmpmPaddedFmt);

            // PlaceholderAPI on both parts
            try {
                if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                    prefix = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, prefix);
                    suffix = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, suffix);
                }
            } catch (Throwable ignored) {}

            return parse(prefix)
                    .append(net.kyori.adventure.text.Component.translatable(biomeTransKey))
                    .append(parse(suffix));
        }

        // --- No %biome%: normal string replacement path ---
        text = applyStringReplacements(text, player, loc, direction, gm, maxHp, armorVal,
                tps, tpsColor, memUsed, memMax, now, timeFmt, dateFmt,
                time12Fmt, time12PaddedFmt, time12AmpmFmt, time12AmpmPaddedFmt);

        try {
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null)
                text = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
        } catch (Throwable ignored) {}

        return parse(text);
    }

    /**
     * Apply all standard string replacements (except %biome%, handled separately).
     */
    private String applyStringReplacements(String text, Player player, org.bukkit.Location loc,
            String direction, String gm, double maxHp, double armorVal,
            double tps, String tpsColor, long memUsed, long memMax,
            Date now, SimpleDateFormat timeFmt, SimpleDateFormat dateFmt,
            SimpleDateFormat time12Fmt, SimpleDateFormat time12PaddedFmt,
            SimpleDateFormat time12AmpmFmt, SimpleDateFormat time12AmpmPaddedFmt) {
        return text
            // Coords & movement
            .replace("%x%",          String.valueOf(loc.getBlockX()))
            .replace("%y%",          String.valueOf(loc.getBlockY()))
            .replace("%z%",          String.valueOf(loc.getBlockZ()))
            .replace("%direction%",  direction)
            // Player info
            .replace("%player%",     player.getName())
            .replace("%displayname%", PlainTextComponentSerializer.plainText().serialize(player.displayName()))
            .replace("%ping%",       String.valueOf(player.getPing()))
            .replace("%gamemode%",   gm)
            .replace("%health%",     String.format("%.1f", player.getHealth()))
            .replace("%max_health%", String.format("%.1f", maxHp))
            .replace("%food%",       String.valueOf(player.getFoodLevel()))
            .replace("%armor%",      String.valueOf((int) armorVal))
            .replace("%level%",      String.valueOf(plugin.getPlayerData().level(player.getUniqueId())))
            .replace("%vanish_level%", String.valueOf(plugin.getPlayerData().level(player.getUniqueId())))
            .replace("%world%",      player.getWorld().getName())
            // Server stats
            .replace("%tps%",        tpsColor + String.format("%.1f", tps))
            .replace("%tps_raw%",    String.format("%.1f", tps))
            .replace("%online%",     String.valueOf(Bukkit.getOnlinePlayers().size()))
            .replace("%max_players%", String.valueOf(Bukkit.getMaxPlayers()))
            .replace("%vanished_count%", String.valueOf(plugin.getRawVanishedPlayers().size()))
            .replace("%memory_used%", memUsed + "MB")
            .replace("%memory_max%", memMax  + "MB")
            .replace("%entities%",   String.valueOf(player.getWorld().getEntityCount()))
            .replace("%chunks%",     String.valueOf(player.getWorld().getChunkCount()))
            // Time
            .replace("%time%",       timeFmt.format(now))
            .replace("%date%",       dateFmt.format(now))
            .replace("%time_12%",              time12Fmt.format(now))
            .replace("%time_12_padded%",       time12PaddedFmt.format(now))
            .replace("%time_12_ampm%",         time12AmpmFmt.format(now))
            .replace("%time_12_ampm_padded%",  time12AmpmPaddedFmt.format(now));
    }

}
