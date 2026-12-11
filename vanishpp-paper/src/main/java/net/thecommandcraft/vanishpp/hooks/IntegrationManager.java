package net.thecommandcraft.vanishpp.hooks;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.thecommandcraft.vanishpp.Vanishpp;
import net.thecommandcraft.vanishpp.config.RuleManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.dynmap.DynmapAPI;
import org.jetbrains.annotations.NotNull;

import java.util.stream.Collectors;

public class IntegrationManager {

    private final Vanishpp plugin;
    private Essentials essentials;
    private DynmapAPI dynmap;
    private DiscordSRVHook discordSRV;
    private StatusbotHook statusbot;
    private ApolloHook apollo;

    public IntegrationManager(Vanishpp plugin) {
        this.plugin = plugin;
    }

    public void load() {
        Plugin ess = Bukkit.getPluginManager().getPlugin("Essentials");
        if (ess instanceof Essentials) {
            this.essentials = (Essentials) ess;
            Bukkit.getPluginManager().registerEvents(new EssentialsMessageListener(plugin), plugin);
            plugin.getLogger().info("Hooked into EssentialsX.");
        }

        try {
            Plugin dmap = Bukkit.getPluginManager().getPlugin("dynmap");
            if (dmap instanceof DynmapAPI) {
                this.dynmap = (DynmapAPI) dmap;
                plugin.getLogger().info("Hooked into Dynmap.");
            }
        } catch (Throwable ignored) {
            plugin.getLogger().warning("Dynmap found but hook failed to load.");
        }

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new VanishExpansion(plugin).register();
            plugin.getLogger().info("Hooked into PlaceholderAPI.");
        }

        if (Bukkit.getPluginManager().getPlugin("DiscordSRV") != null) {
            try {
                this.discordSRV = new DiscordSRVHook(plugin);
                this.discordSRV.register();
                plugin.getLogger().info("Hooked into DiscordSRV.");
            } catch (Throwable e) {
                plugin.getLogger().warning("DiscordSRV found but hook failed to load: " + e.getMessage());
            }
        }

        Plugin sb = Bukkit.getPluginManager().getPlugin("Statusbot");
        if (sb != null && sb.isEnabled()) {
            try {
                this.statusbot = new StatusbotHook(plugin, sb);
                this.statusbot.register();
                plugin.getLogger().info("Hooked into Statusbot.");
            } catch (Throwable e) {
                this.statusbot = null;
                plugin.getLogger().warning("Statusbot found but hook failed to load (unsupported version?): " + e);
            }
        }

        Plugin ap = Bukkit.getPluginManager().getPlugin("Apollo-Bukkit");
        if (ap == null) ap = Bukkit.getPluginManager().getPlugin("Apollo-Folia");
        if (ap != null && ap.isEnabled()) {
            try {
                this.apollo = new ApolloHook(plugin, ap);
                this.apollo.register();
                plugin.getLogger().info("Hooked into Apollo: vanished players are kept out of Lunar Client Team View.");
            } catch (Throwable e) {
                this.apollo = null;
                plugin.getLogger().warning("Apollo found but the Team View hook failed to load (unsupported version?): " + e);
            }
        }
    }

    public void unregister() {
        if (discordSRV != null) {
            discordSRV.unregister();
        }
        if (statusbot != null) {
            statusbot.unregister();
        }
        if (apollo != null) {
            apollo.unregister();
            apollo = null;
        }
    }

    public void updateHooks(Player player, boolean isVanished) {
        if (essentials != null) {
            User user = essentials.getUser(player);
            if (user != null) {
                user.setHidden(isVanished);
            }
        }

        if (dynmap != null) {
            dynmap.assertPlayerInvisibility(player, isVanished, plugin);
        }
    }

    public String getEssentialsJoinMessage() {
        if (essentials == null)
            return null;
        try {
            String m = essentials.getSettings().getCustomJoinMessage();
            return (m != null && !m.equals("none")) ? m.replace("&", "§") : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public String getEssentialsQuitMessage() {
        if (essentials == null)
            return null;
        try {
            String m = essentials.getSettings().getCustomQuitMessage();
            return (m != null && !m.equals("none")) ? m.replace("&", "§") : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public DiscordSRVHook getDiscordSRV() {
        return discordSRV;
    }

    public StatusbotHook getStatusbot() {
        return statusbot;
    }

    private static class VanishExpansion extends PlaceholderExpansion {
        private final Vanishpp plugin;

        public VanishExpansion(Vanishpp plugin) {
            this.plugin = plugin;
        }

        @Override
        public @NotNull String getIdentifier() {
            return "vanishpp";
        }

        @Override
        public @NotNull String getAuthor() {
            return "tcc";
        }

        @Override
        public @NotNull String getVersion() {
            return plugin.getDescription().getVersion();
        }

        @Override
        public boolean persist() {
            return true;
        }

        @Override
        public boolean canRegister() {
            return true;
        }

        @Override
        public String onPlaceholderRequest(Player player, @NotNull String identifier) {
            if (identifier.equalsIgnoreCase("is_vanished")) {
                if (player == null)
                    return "";
                return plugin.isVanished(player) ? "Yes" : "No";
            }
            if (identifier.equalsIgnoreCase("is_vanished_bool")) {
                if (player == null)
                    return "false";
                return String.valueOf(plugin.isVanished(player));
            }
            if (identifier.equalsIgnoreCase("vanished_count")) {
                long onlineVanished = Bukkit.getOnlinePlayers().stream().filter(plugin::isVanished)
                        .filter(target -> plugin.getPermissionManager().canSee(player, target)).count();
                return String.valueOf(onlineVanished);
            }
            if (identifier.equalsIgnoreCase("visible_online")) {
                return String.valueOf(plugin.getPermissionManager().publicOnlineCount());
            }
            if (identifier.equalsIgnoreCase("pickup")) {
                if (player == null)
                    return "";
                boolean canPickup = plugin.getRuleManager().getRule(player, RuleManager.CAN_PICKUP_ITEMS);
                return canPickup ? "Enabled" : "Disabled";
            }
            if (identifier.equalsIgnoreCase("prefix")) {
                if (player == null)
                    return "";
                if (plugin.isVanished(player)) {
                    return plugin.getConfigManager().vanishTabPrefix;
                }
                return "";
            }
            if (identifier.equalsIgnoreCase("vanished_list")) {
                return Bukkit.getOnlinePlayers().stream()
                        .filter(plugin::isVanished)
                        .filter(target -> plugin.getPermissionManager().canSee(player, target))
                        .map(Player::getName)
                        .collect(Collectors.joining(", "));
            }
            if (identifier.equalsIgnoreCase("visible_player_list")) {
                return Bukkit.getOnlinePlayers().stream()
                        .filter(p -> !plugin.isVanished(p))
                        .map(Player::getName)
                        .collect(Collectors.joining(", "));
            }
            return null;
        }
    }
}