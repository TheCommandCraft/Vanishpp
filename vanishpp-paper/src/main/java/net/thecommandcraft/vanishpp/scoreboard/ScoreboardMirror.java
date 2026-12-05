package net.thecommandcraft.vanishpp.scoreboard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Keeps the vanish sidebar board looking like the board the player had before.
 *
 * <p>A client shows the teams and objectives of exactly one scoreboard. The vanish sidebar needs a board of its own
 * (a sidebar is per board), so without this a vanished player lost every team prefix, color and suffix (in tab and
 * above heads) and the health in tab or below names while the sidebar was open. The mirror copies the real board's
 * teams and its tab and below-name objectives onto the sidebar board, and only writes what changed, because every
 * write sends a packet.
 */
final class ScoreboardMirror {

    /** Teams of our own on the sidebar board, never touched by the mirror. */
    static final String OWN_TEAM_PREFIX = "vpp_";
    private static final String OBJECTIVE_PREFIX = "vppm_";
    private static final DisplaySlot[] SLOTS = {DisplaySlot.PLAYER_LIST, DisplaySlot.BELOW_NAME};
    private static final Team.Option[] OPTIONS = Team.Option.values();

    private ScoreboardMirror() {}

    static void sync(Scoreboard source, Scoreboard target) {
        if (source == null || source == target) return;
        syncTeams(source, target);
        syncObjectives(source, target);
    }

    private static void syncTeams(Scoreboard source, Scoreboard target) {
        Set<String> names = new HashSet<>();
        for (Team real : source.getTeams()) {
            String name = real.getName();
            if (name.startsWith(OWN_TEAM_PREFIX)) continue; // would clash with the sidebar lines
            names.add(name);
            Team copy = target.getTeam(name);
            if (copy == null) copy = target.registerNewTeam(name);
            if (!Objects.equals(copy.displayName(), real.displayName())) copy.displayName(real.displayName());
            if (!Objects.equals(copy.prefix(), real.prefix())) copy.prefix(real.prefix());
            if (!Objects.equals(copy.suffix(), real.suffix())) copy.suffix(real.suffix());
            if (real.hasColor()) {
                if (!copy.hasColor() || !Objects.equals(copy.color(), real.color())) copy.color(net.kyori.adventure.text.format.NamedTextColor.nearestTo(real.color()));
            } else if (copy.hasColor()) copy.color(null);
            if (copy.allowFriendlyFire() != real.allowFriendlyFire()) copy.setAllowFriendlyFire(real.allowFriendlyFire());
            if (copy.canSeeFriendlyInvisibles() != real.canSeeFriendlyInvisibles())
                copy.setCanSeeFriendlyInvisibles(real.canSeeFriendlyInvisibles());
            for (Team.Option option : OPTIONS) {
                Team.OptionStatus status = real.getOption(option);
                if (copy.getOption(option) != status) copy.setOption(option, status);
            }
            Set<String> want = real.getEntries();
            for (String entry : copy.getEntries()) if (!want.contains(entry)) copy.removeEntry(entry);
            Set<String> has = copy.getEntries();
            for (String entry : want) if (!has.contains(entry)) copy.addEntry(entry);
        }
        for (Team copy : target.getTeams())
            if (!copy.getName().startsWith(OWN_TEAM_PREFIX) && !names.contains(copy.getName())) copy.unregister();
    }

    /** The tab-list and below-name objectives, with the scores of online players (the only ones a client shows). */
    private static void syncObjectives(Scoreboard source, Scoreboard target) {
        for (DisplaySlot slot : SLOTS) {
            String name = OBJECTIVE_PREFIX + (slot == DisplaySlot.PLAYER_LIST ? "list" : "below");
            Objective real = source.getObjective(slot);
            Objective copy = target.getObjective(name);
            if (real == null) {
                if (copy != null) copy.unregister();
                continue;
            }
            if (copy == null) {
                copy = target.registerNewObjective(name, Criteria.DUMMY, real.displayName(), real.getRenderType());
                copy.setDisplaySlot(slot);
            }
            if (!Objects.equals(copy.displayName(), real.displayName())) copy.displayName(real.displayName());
            if (copy.getRenderType() != real.getRenderType()) copy.setRenderType(real.getRenderType());
            if (!Objects.equals(copy.numberFormat(), real.numberFormat())) copy.numberFormat(real.numberFormat());
            for (Player online : Bukkit.getOnlinePlayers()) {
                String entry = online.getName();
                Score from = real.getScore(entry), to = copy.getScore(entry);
                if (!from.isScoreSet()) {
                    if (to.isScoreSet()) to.resetScore();
                } else if (!to.isScoreSet() || to.getScore() != from.getScore()) to.setScore(from.getScore());
            }
        }
    }
}
