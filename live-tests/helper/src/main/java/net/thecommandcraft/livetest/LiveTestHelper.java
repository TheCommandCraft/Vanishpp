package net.thecommandcraft.livetest;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.stream.Collectors;

/** Test-only plugin used by the live bot tests. */
public final class LiveTestHelper extends JavaPlugin {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("ltnames")) return true;
        // ltprobe targets: prints every mob's current target, one line each.
        if (args.length == 1 && args[0].equals("targets")) {
            for (var world : Bukkit.getWorlds()) {
                for (Mob mob : world.getEntitiesByClass(Mob.class)) {
                    var target = mob.getTarget();
                    getLogger().info("LTPROBE target " + mob.getType().name().toLowerCase() + " " + mob.getUniqueId()
                            + " -> " + (target instanceof Player p ? p.getName() : target == null ? "none" : target.getType().name().toLowerCase()));
                }
            }
            getLogger().info("LTPROBE end");
            return true;
        }
        // ltprobe uuid <player>: the player's UUID (bots are offline-mode players).
        if (args.length == 2 && args[0].equals("uuid")) {
            Player p = Bukkit.getPlayerExact(args[1]);
            getLogger().info("LTPROBE uuid " + args[1] + " " + (p == null ? "offline" : p.getUniqueId()));
            return true;
        }
        // ltprobe apollo <viewer> <member,member|none>: sends the viewer a Lunar Client Team View update through
        // Apollo's TeamModule, like a team plugin does every tick. Prints whether the viewer is an Apollo player.
        if (args.length == 3 && args[0].equals("apollo")) {
            try {
                getLogger().info("LTPROBE apollo " + apolloTeam(args[1], args[2]));
            } catch (Throwable t) {
                getLogger().info("LTPROBE apollo error " + t);
            }
            return true;
        }
        // ltprobe state <player>: one line with everything the bot reset must restore.
        if (args.length == 2 && args[0].equals("state")) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) { getLogger().info("LTPROBE state " + args[1] + " offline"); return true; }
            boolean vanished = p.getMetadata("vanished").stream().anyMatch(v -> v.asBoolean());
            int items = 0;
            for (var stack : p.getInventory().getContents()) if (stack != null && !stack.getType().isAir()) items++;
            getLogger().info("LTPROBE state " + p.getName() + " vanished=" + vanished + " op=" + p.isOp()
                    + " health=" + (int) Math.ceil(p.getHealth()) + " effects=" + p.getActivePotionEffects().size()
                    + " items=" + items + " gamemode=" + p.getGameMode().name().toLowerCase()
                    + " sleepingIgnored=" + p.isSleepingIgnored());
            return true;
        }
        // ltprobe plugin <disable|enable> <name>: what /reload and plugin managers do to one plugin at runtime.
        if (args.length == 3 && args[0].equals("plugin")) {
            var target = Bukkit.getPluginManager().getPlugin(args[2]);
            if (target == null) { getLogger().info("LTPROBE plugin " + args[2] + " missing"); return true; }
            if (args[1].equals("disable")) Bukkit.getPluginManager().disablePlugin(target);
            else Bukkit.getPluginManager().enablePlugin(target);
            getLogger().info("LTPROBE plugin " + args[2] + " enabled=" + target.isEnabled());
            return true;
        }
        // ltprobe listname <player> [text|reset]: sets the tab-list name like another plugin would (EssentialsX
        // nicknames, tab plugins), or prints the server's current one.
        if (args.length >= 2 && args[0].equals("listname")) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) { getLogger().info("LTPROBE listname " + args[1] + " offline"); return true; }
            if (args.length >= 3) {
                String text = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
                p.playerListName(text.equals("reset") ? null
                        : net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(text));
            }
            getLogger().info("LTPROBE listname " + p.getName() + " = "
                    + net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(p.playerListName()));
            return true;
        }
        // ltprobe board <player>: gives the player their own scoreboard with a sidebar, like DeluxeHub or other
        // hub plugins do (a per-player Bukkit scoreboard, set once on join).
        if (args.length == 2 && args[0].equals("board")) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) { getLogger().info("LTPROBE board " + args[1] + " offline"); return true; }
            org.bukkit.scoreboard.Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
            org.bukkit.scoreboard.Objective objective = board.registerNewObjective("ltboard",
                    org.bukkit.scoreboard.Criteria.DUMMY, net.kyori.adventure.text.Component.text("Hub board"));
            objective.setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.SIDEBAR);
            objective.getScore("hub line").setScore(1);
            p.setScoreboard(board);
            getLogger().info("LTPROBE board " + p.getName() + " set");
            return true;
        }
        // ltprobe perm <player> <node> <true|false>: sets a permission like a permissions plugin would.
        if (args.length == 4 && args[0].equals("perm")) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) { getLogger().info("LTPROBE perm " + args[1] + " offline"); return true; }
            p.addAttachment(this, args[2], Boolean.parseBoolean(args[3]));
            p.recalculatePermissions();
            getLogger().info("LTPROBE perm " + p.getName() + " " + args[2] + "=" + p.hasPermission(args[2]));
            return true;
        }
        // ltprobe unack <player> <id>: removes a stored Vanish++ acknowledgement so a test can be repeated.
        // Reaches into Vanish++ by reflection on purpose: this is test-only and never shipped.
        if (args.length == 3 && args[0].equals("unack")) {
            try {
                var vanishpp = Bukkit.getPluginManager().getPlugin("Vanishpp");
                Object storage = vanishpp.getClass().getMethod("getStorageProvider").invoke(vanishpp);
                var remove = Class.forName("net.thecommandcraft.vanishpp.storage.StorageProvider", true, vanishpp.getClass().getClassLoader())
                        .getMethod("removeAcknowledgement", java.util.UUID.class, String.class);
                remove.invoke(storage, Bukkit.getOfflinePlayer(args[1]).getUniqueId(), args[2]);
                getLogger().info("LTPROBE unack " + args[1] + " " + args[2] + " done");
            } catch (ReflectiveOperationException e) {
                getLogger().warning("LTPROBE unack " + args[1] + " " + args[2] + " failed: " + e);
            }
            return true;
        }
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equals("ltnames") || args.length != 1) return List.of();
        // Deliberately ignores Player#canSee: this is what many plugins do.
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase().startsWith(args[0].toLowerCase())).collect(Collectors.toList());
    }

    private String apolloTeam(String viewerName, String memberNames) throws ReflectiveOperationException {
        var apollo = Bukkit.getPluginManager().getPlugin("Apollo-Bukkit");
        if (apollo == null) return "missing";
        Player viewer = Bukkit.getPlayerExact(viewerName);
        if (viewer == null) return "offline";
        ClassLoader cl = apollo.getClass().getClassLoader();
        String a = "com.lunarclient.apollo.";
        Class<?> api = Class.forName(a + "Apollo", true, cl);
        Object players = api.getMethod("getPlayerManager").invoke(null);
        var found = (java.util.Optional<?>) players.getClass().getMethod("getPlayer", java.util.UUID.class).invoke(players, viewer.getUniqueId());
        if (found.isEmpty()) return "not-apollo " + viewerName;
        Class<?> teamModule = Class.forName(a + "module.team.TeamModule", true, cl);
        Object modules = api.getMethod("getModuleManager").invoke(null);
        Object team = modules.getClass().getMethod("getModule", Class.class).invoke(modules, teamModule);
        Class<?> memberClass = Class.forName(a + "module.team.TeamMember", true, cl);
        Class<?> locationClass = Class.forName(a + "common.location.ApolloLocation", true, cl);
        List<Object> members = new java.util.ArrayList<>();
        if (!memberNames.equals("none")) for (String name : memberNames.split(",")) {
            Player m = Bukkit.getPlayerExact(name);
            if (m == null) continue;
            Object lb = locationClass.getMethod("builder").invoke(null);
            lb.getClass().getMethod("world", String.class).invoke(lb, m.getWorld().getName());
            lb.getClass().getMethod("x", double.class).invoke(lb, m.getLocation().getX());
            lb.getClass().getMethod("y", double.class).invoke(lb, m.getLocation().getY());
            lb.getClass().getMethod("z", double.class).invoke(lb, m.getLocation().getZ());
            Object location = lb.getClass().getMethod("build").invoke(lb);
            Object b = memberClass.getMethod("builder").invoke(null);
            b.getClass().getMethod("playerUuid", java.util.UUID.class).invoke(b, m.getUniqueId());
            b.getClass().getMethod("displayName", net.kyori.adventure.text.Component.class).invoke(b, net.kyori.adventure.text.Component.text(m.getName()));
            b.getClass().getMethod("markerColor", java.awt.Color.class).invoke(b, java.awt.Color.RED);
            b.getClass().getMethod("location", locationClass).invoke(b, location);
            members.add(b.getClass().getMethod("build").invoke(b));
        }
        Class<?> recipients = Class.forName(a + "recipients.Recipients", true, cl);
        teamModule.getMethod("updateTeamMembers", recipients, List.class).invoke(team, found.get(), members);
        return "sent " + viewerName + " " + members.size();
    }
}
