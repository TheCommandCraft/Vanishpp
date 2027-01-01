package net.thecommandcraft.vanishpp.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.thecommandcraft.vanishpp.Vanishpp;
import net.thecommandcraft.vanishpp.common.config.ProxyConfigSnapshot;
import net.thecommandcraft.vanishpp.utils.LanguageManager;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.*;

public class ConfigManager {
    private final Vanishpp plugin;
    private FileConfiguration config;
    private final int LATEST_CONFIG_VERSION = 10;
    private final LanguageManager languageManager;

    private boolean migratedThisBoot = false;
    private final List<String> migrationNotes = new ArrayList<>();

    // Messages
    public String vanishMessage, unvanishMessage, noPermissionMessage, playerNotFoundMessage;
    public String vanishedOtherMessage, unvanishedOtherMessage, silentChestBlocked;
    public String chatLockedMessage, chatSentMessage, noChatPendingMessage;
    public String vpermsReload, vpermsInvalidUsage, vpermsInvalidPermission, vpermsPermSet, vpermsPermRemoved,
            vpermsPermGetHas, vpermsPermGetDoesNotHave;
    public String silentJoinMessage, silentQuitMessage, staffVanishMessage, staffUnvanishMessage;
    public String fakeJoinMessage, fakeQuitMessage;
    public String consoleSpecify;
    public String configReloaded;

    // Appearance
    public String vanishTabPrefix, vanishNametagPrefix, actionBarText, vanishedPlayerFormat;
    public volatile boolean actionBarEnabled, adjustServerListCount, hideFromServerList, hideFromTabList;

    // Effects
    public boolean hideRealQuit, hideRealJoin, broadcastFakeQuit, broadcastFakeJoin, disableBlockTriggering;
    public boolean hideDeathMessages, hideAdvancements, hideFromPluginList;

    // Invisibility Features
    public boolean enableNightVision, enableFly, disableMobTarget, disableHunger, silentChests, ignoreProjectiles;
    public boolean preventRaid, preventSculk, preventTrample, hideTabComplete, preventSleeping, preventEntityInteract;
    public boolean preventAccidentalChat, godMode, preventPotions, disableFlyOnUnvanish, invseeShiftClick;

    // Appearance extras
    public volatile boolean staffGlowEnabled;

    // Spectator mode
    public boolean vanishGamemodesEnabled;
    public boolean defaultSpectatorOnVanish;

    // Hooks & System
    /** hooks.simple-voice-chat.enabled is "auto": admins get a one-time notice once Simple Voice Chat is found. */
    public boolean voiceChatAuto;
    public volatile boolean voiceChatEnabled, voiceChatVanishedHearOthers, layeredPermsEnabled, updateCheckerEnabled;
    public boolean updateCheckerShowBeta, updateCheckerShowAlpha;
    /** Lowest update priority that is announced in game and loudly in the console. */
    public net.thecommandcraft.vanishpp.common.update.UpdatePriority updateNotifyLevel =
            net.thecommandcraft.vanishpp.common.update.UpdatePriority.FEATURE;
    public boolean simulateEssentialsMessages;
    public boolean staffNotifyEnabled;
    public boolean scoreboardEnabled, scoreboardAutoShow;
    public int defaultVanishLevel, defaultSeeLevel, maxLevel;
    public String updateCheckerMode, updateCheckerId, language;
    public List<String> updateCheckerList;
    public Map<String, Boolean> defaultRules = new HashMap<>();

    // Vanish Wand
    public boolean wandEnabled;
    public String wandMaterial, wandDisplayName;

    // Incognito
    public List<String> incognitoFakeNames;

    // Webhooks
    public boolean webhookEnabled;
    public List<String> webhookUrls;
    public String webhookPayloadTemplate, webhookAuthHeader;

    // Bossbar
    public boolean bossbarEnabled;
    public String bossbarTitle, bossbarColor, bossbarStyle;

    public ConfigManager(Vanishpp plugin) {
        this.plugin = plugin;
        this.languageManager = new LanguageManager(plugin);
    }

    public FileConfiguration getConfig() {
        return config;
    }

    public LanguageManager getLanguageManager() {
        return languageManager;
    }

    public String getLanguage() {
        return config.getString("language", "en-us");
    }

    public void load() {
        File configFile = new File(plugin.getDataFolder(), "config.yml");
        if (!configFile.exists())
            plugin.saveDefaultConfig();

        YamlConfiguration initialLoad = YamlConfiguration.loadConfiguration(configFile);
        int currentVersion = initialLoad.getInt("config-version", 1);

        if (currentVersion < LATEST_CONFIG_VERSION) {
            new MigrationManager(plugin, this).runMigration(configFile, currentVersion, LATEST_CONFIG_VERSION);
            this.migratedThisBoot = true;
            this.config = YamlConfiguration.loadConfiguration(configFile);
        } else {
            this.config = initialLoad;
        }

        new ConfigUpdater(plugin).update(configFile, "config.yml");
        this.config = YamlConfiguration.loadConfiguration(configFile);
        loadValues();
    }

    public void setAndSave(String path, Object value) {
        config.set(path, value);
        try {
            config.save(new File(plugin.getDataFolder(), "config.yml"));
            loadValues();
        } catch (Exception e) {
            plugin.getLogger().severe("Could not save config after live edit!");
        }
    }

    /** Values shown by the editor follow the active proxy settings when present. */
    public Object currentValue(String path, Object fallback) {
        if (plugin.getProxyConfigCache() == null || !plugin.getProxyConfigCache().isReady()) return config.get(path, fallback);
        return switch (path) {
            case "vanish-appearance.action-bar.enabled" -> actionBarEnabled;
            case "vanish-gamemodes.enabled" -> vanishGamemodesEnabled;
            case "vanish-gamemodes.default-spectator" -> defaultSpectatorOnVanish;
            case "permissions.default-vanish-level" -> defaultVanishLevel;
            case "permissions.default-see-level" -> defaultSeeLevel;
            case "permissions.max-level" -> maxLevel;
            case "flight-control.vanish-enable-fly" -> enableFly;
            case "flight-control.unvanish-disable-fly" -> disableFlyOnUnvanish;
            case "invisibility-features.prevent-sleeping" -> preventSleeping;
            default -> config.get(path, fallback);
        };
    }

    public void logMigrationChange(String note) {
        this.migrationNotes.add(note);
    }

    public void sendMigrationReport(Player player) {
        if (!migratedThisBoot)
            return;
        if (plugin.getPlayerData().acknowledged(player.getUniqueId(), "migration_v" + LATEST_CONFIG_VERSION))
            return;

        player.sendMessage(Component.text(" "));
        player.sendMessage(plugin.getMessageManager().parse(
                languageManager.getMessage("config.migration-title"), player));
        player.sendMessage(plugin.getMessageManager().parse(
                languageManager.getMessage("config.migration-line")
                        .replace("%version%", String.valueOf(LATEST_CONFIG_VERSION)), player));
        for (String note : migrationNotes) {
            player.sendMessage(
                    Component.text(" • ", NamedTextColor.GOLD).append(Component.text(note, NamedTextColor.WHITE)));
        }
        player.sendMessage(plugin.getMessageManager().parse(
                languageManager.getMessage("config.button-hide-permanently"), player)
                .clickEvent(ClickEvent.runCommand("/vack migration"))
                .hoverEvent(
                        HoverEvent.showText(plugin.getMessageManager().parse(
                                languageManager.getMessage("config.button-hide-permanently-hover"), player))));
        player.sendMessage(Component.text(" "));
    }

    private void loadValues() {
        languageManager.load();

        // All keys are prefixed with messages.
        vanishMessage = languageManager.getMessage("messages.vanish.self");
        unvanishMessage = languageManager.getMessage("messages.vanish.unvanish-self");
        noPermissionMessage = languageManager.getMessage("messages.no-permission");
        playerNotFoundMessage = languageManager.getMessage("messages.player-not-found");
        vanishedOtherMessage = languageManager.getMessage("messages.vanish.others");
        unvanishedOtherMessage = languageManager.getMessage("messages.vanish.unvanish-others");
        silentChestBlocked = languageManager.getMessage("messages.silent-chest.blocked");
        chatLockedMessage = languageManager.getMessage("messages.chat.locked");
        chatSentMessage = languageManager.getMessage("messages.chat.sent");
        noChatPendingMessage = languageManager.getMessage("messages.chat.no-pending");
        vpermsReload = languageManager.getMessage("messages.vperms.reload");
        vpermsInvalidUsage = languageManager.getMessage("messages.vperms.invalid-usage");
        vpermsInvalidPermission = languageManager.getMessage("messages.vperms.invalid-permission");
        vpermsPermSet = languageManager.getMessage("messages.vperms.perm-set");
        vpermsPermRemoved = languageManager.getMessage("messages.vperms.perm-removed");
        vpermsPermGetHas = languageManager.getMessage("messages.vperms.perm-get-has");
        vpermsPermGetDoesNotHave = languageManager.getMessage("messages.vperms.perm-get-does-not-have");
        silentJoinMessage = languageManager.getMessage("messages.staff.silent-join");
        silentQuitMessage = languageManager.getMessage("messages.staff.silent-quit");
        staffVanishMessage = languageManager.getMessage("messages.staff.notify-vanish");
        staffUnvanishMessage = languageManager.getMessage("messages.staff.notify-unvanish");
        consoleSpecify = languageManager.getMessage("messages.console-specify");
        configReloaded = languageManager.getMessage("messages.config.reloaded");

        fakeJoinMessage = config.getString("messages.fake-join", "");
        fakeQuitMessage = config.getString("messages.fake-quit", "");

        staffNotifyEnabled = config.getBoolean("messages.staff-notify.enabled", true);

        // Tab prefix: use the language-file value when the admin left the built-in default
        vanishTabPrefix = config.getString("vanish-appearance.tab-prefix", "&7[VANISHED] ");
        if ("&7[VANISHED] ".equals(vanishTabPrefix)) {
            vanishTabPrefix = languageManager.getMessage("vanish-appearance.tab-prefix");
        }
        vanishNametagPrefix = config.getString("vanish-appearance.nametag-prefix", "");
        staffGlowEnabled = config.getBoolean("vanish-appearance.staff-glow", true);
        actionBarEnabled = config.getBoolean("vanish-appearance.action-bar.enabled", true);
        actionBarText = languageManager.getMessage("messages.appearance.action-bar");
        adjustServerListCount = config.contains("vanish-appearance.adjust-server-list")
                ? config.getBoolean("vanish-appearance.adjust-server-list")
                : config.getBoolean("vanish-appearance.adjust-server-list-count", true);
        vanishedPlayerFormat = languageManager.getMessage("messages.appearance.vanished-player-format");
        hideFromServerList = config.getBoolean("vanish-effects.hide-from-server-list", true);
        hideFromTabList = config.getBoolean("vanish-effects.hide-from-tab-list", true);
        hideRealQuit = config.getBoolean("vanish-effects.hide-real-quit-messages", true);
        hideRealJoin = config.getBoolean("vanish-effects.hide-real-join-messages", true);
        broadcastFakeQuit = config.getBoolean("vanish-effects.broadcast-fake-quit", true);
        broadcastFakeJoin = config.getBoolean("vanish-effects.broadcast-fake-join", true);
        disableBlockTriggering = config.getBoolean("vanish-effects.disable-block-triggering", true);
        hideDeathMessages = config.getBoolean("hide-announcements.death-messages", true);
        hideAdvancements = config.getBoolean("hide-announcements.advancements", true);
        hideFromPluginList = config.getBoolean("hide-announcements.hide-from-plugin-list", true);
        enableNightVision = config.getBoolean("invisibility-features.night-vision", true);
        vanishGamemodesEnabled = config.getBoolean("vanish-gamemodes.enabled", true);
        defaultSpectatorOnVanish = config.getBoolean("vanish-gamemodes.default-spectator", true);
        enableFly = config.getBoolean("flight-control.vanish-enable-fly", true);
        disableFlyOnUnvanish = config.getBoolean("flight-control.unvanish-disable-fly", true);
        disableMobTarget = config.getBoolean("invisibility-features.disable-mob-targeting", true);
        disableHunger = config.getBoolean("invisibility-features.disable-hunger", true);
        silentChests = config.getBoolean("invisibility-features.silent-chests", true);
        ignoreProjectiles = config.getBoolean("invisibility-features.ignore-projectiles", true);
        preventRaid = config.getBoolean("invisibility-features.prevent-raid-trigger", true);
        preventSculk = config.getBoolean("invisibility-features.prevent-sculk-sensors", true);
        preventTrample = config.getBoolean("invisibility-features.prevent-trample", true);
        hideTabComplete = config.getBoolean("invisibility-features.hide-from-tab-complete", true);
        preventSleeping = config.getBoolean("invisibility-features.prevent-sleeping", true);
        preventEntityInteract = config.getBoolean("invisibility-features.prevent-entity-interact", true);
        preventAccidentalChat = config.getBoolean("invisibility-features.prevent-accidental-chat", true);
        godMode = config.getBoolean("invisibility-features.god-mode", true);
        preventPotions = config.getBoolean("invisibility-features.prevent-potion-effects", false);
        invseeShiftClick = config.getBoolean("invisibility-features.invsee-shift-click", true);
        // auto (default) and true both mean "on when Simple Voice Chat is installed"; only false turns it off.
        Object voiceChat = config.get("hooks.simple-voice-chat.enabled", "auto");
        voiceChatEnabled = !"false".equalsIgnoreCase(String.valueOf(voiceChat));
        voiceChatAuto = "auto".equalsIgnoreCase(String.valueOf(voiceChat));
        voiceChatVanishedHearOthers = config.getBoolean("hooks.simple-voice-chat.vanished-can-hear-others", false);
        simulateEssentialsMessages = config.getBoolean("hooks.essentials.simulate-join-leave", false);
        layeredPermsEnabled = config.getBoolean("permissions.layered-permissions-enabled", true);
        defaultVanishLevel = config.getInt("permissions.default-vanish-level", 1);
        defaultSeeLevel = config.getInt("permissions.default-see-level", 1);
        maxLevel = config.getInt("permissions.max-level", 100);
        updateCheckerEnabled = config.getBoolean("update-checker.enabled", true);
        updateCheckerId = config.getString("update-checker.modrinth-id", "vanish++");
        updateCheckerMode = config.getString("update-checker.notify-mode", "PERMISSION");
        updateCheckerList = config.getStringList("update-checker.notify-list");
        updateCheckerShowBeta  = config.getBoolean("update-checker.show-beta",  true);
        updateCheckerShowAlpha = config.getBoolean("update-checker.show-alpha", true);
        updateNotifyLevel = net.thecommandcraft.vanishpp.common.update.UpdatePriority.fromConfig(
                config.getString("update-checker.notify-level", "feature"));

        scoreboardEnabled = config.getBoolean("scoreboard.enabled", true);
        scoreboardAutoShow = config.getBoolean("scoreboard.auto-show-on-vanish", true);

        ConfigurationSection rulesSection = config.getConfigurationSection("default-rules");
        if (rulesSection != null) {
            defaultRules.clear();
            for (String key : rulesSection.getKeys(false)) {
                defaultRules.put(key, rulesSection.getBoolean(key));
            }
        }

        wandEnabled = config.getBoolean("vanish-wand.enabled", true);
        wandMaterial = config.getString("vanish-wand.material", "BLAZE_ROD");
        wandDisplayName = config.getString("vanish-wand.display-name", "<gold><bold>Vanish Wand</bold></gold>");

        incognitoFakeNames = config.getStringList("incognito.fake-names");
        if (incognitoFakeNames.isEmpty()) {
            incognitoFakeNames = List.of("Steve", "Alex", "Notch", "Herobrine", "Player");
        }

        webhookEnabled = config.getBoolean("webhook.enabled", false);
        webhookUrls = config.getStringList("webhook.urls");
        webhookPayloadTemplate = config.getString("webhook.payload-template",
            "{\"player\":\"{player}\",\"action\":\"{action}\",\"reason\":\"{reason}\",\"server\":\"{server}\",\"timestamp\":\"{timestamp}\"}");
        webhookAuthHeader = config.getString("webhook.auth-header", config.getString("webhook.authorization", ""));

        bossbarEnabled = config.getBoolean("bossbar.enabled", false);
        // Bossbar title: use the language-file value when the admin left the built-in default
        bossbarTitle = config.getString("bossbar.title", "<gold>✦ You are <red>Vanished</red></gold>");
        if ("<gold>✦ You are <red>Vanished</red></gold>".equals(bossbarTitle) || "&7[Vanished]".equals(bossbarTitle)) {
            bossbarTitle = languageManager.getMessage("bossbar.title");
        }
        bossbarColor = config.getString("bossbar.color", "GOLD");
        bossbarStyle = config.getString("bossbar.style", "PROGRESS");
    }

    public int getLatestVersion() {
        return LATEST_CONFIG_VERSION;
    }

    public Map<String, String> getNonDefaultValues() {
        Map<String, String> result = new java.util.LinkedHashMap<>();
        try (java.io.InputStream in = plugin.getResource("config.yml")) {
            if (in == null) return result;
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(in));
            for (String key : config.getKeys(true)) {
                if (config.isConfigurationSection(key)) continue;
                if (key.startsWith("storage.") || key.startsWith("proxy.")
                        || key.startsWith("redis.") || key.equals("config-version")) continue;
                Object current = config.get(key);
                Object def = defaults.get(key);
                if (def != null && !Objects.equals(current, def)) {
                    result.put(key, current != null ? current.toString() : "null");
                }
            }
        } catch (Exception ignored) {}
        return result;
    }

    /**
     * This server's settings that differ from what the proxy uses (the "Proxy Config Mismatch" warning and
     * /vack apply_proxy). Compared with the proxy's real config, not with the defaults: a setting that was applied
     * to the proxy, or that the proxy doesn't manage, is not a mismatch.
     */
    public Map<String, String> getProxyMismatches() {
        ProxyConfigSnapshot proxy = plugin.getProxyConfigCache() == null ? null : plugin.getProxyConfigCache().get();
        if (proxy == null) return getNonDefaultValues(); // the proxy's config hasn't arrived yet: compare with the defaults
        Map<String, String> result = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, String> e : getNonDefaultValues().entrySet())
            if (!proxy.agreesWith(e.getKey(), config.get(e.getKey()))) result.put(e.getKey(), e.getValue());
        return result;
    }

    public void loadFromProxySnapshot(ProxyConfigSnapshot s) {
        // Appearance
        vanishTabPrefix      = s.vanishTabPrefix;
        vanishNametagPrefix  = s.vanishNametagPrefix;
        actionBarEnabled     = s.actionBarEnabled;
        adjustServerListCount= s.adjustServerListCount;
        staffGlowEnabled     = s.staffGlowEnabled;
        hideFromServerList   = s.hideFromServerList;
        hideFromTabList      = s.hideFromTabList;

        // Vanish Effects
        hideRealQuit         = s.hideRealQuit;
        hideRealJoin         = s.hideRealJoin;
        broadcastFakeQuit    = s.broadcastFakeQuit;
        broadcastFakeJoin    = s.broadcastFakeJoin;
        disableBlockTriggering = s.disableBlockTriggering;

        // Announcements
        hideDeathMessages    = s.hideDeathMessages;
        hideAdvancements     = s.hideAdvancements;
        hideFromPluginList   = s.hideFromPluginList;

        // Messages
        fakeJoinMessage      = s.fakeJoinMessage;
        fakeQuitMessage      = s.fakeQuitMessage;
        staffNotifyEnabled   = s.staffNotifyEnabled;
        simulateEssentialsMessages = s.simulateEssentialsMessages;

        // Invisibility Features
        enableNightVision    = s.enableNightVision;
        disableMobTarget     = s.disableMobTarget;
        disableHunger        = s.disableHunger;
        silentChests         = s.silentChests;
        ignoreProjectiles    = s.ignoreProjectiles;
        preventRaid          = s.preventRaid;
        preventSculk         = s.preventSculk;
        preventTrample       = s.preventTrample;
        hideTabComplete      = s.hideTabComplete;
        preventSleeping      = s.preventSleeping;
        preventEntityInteract= s.preventEntityInteract;
        preventAccidentalChat= s.preventAccidentalChat;
        godMode              = s.godMode;
        preventPotions       = s.preventPotions;
        invseeShiftClick     = s.invseeShiftClick;

        // Gamemodes / Flight
        vanishGamemodesEnabled = s.vanishGamemodesEnabled;
        defaultSpectatorOnVanish = s.defaultSpectatorOnVanish;
        enableFly            = s.enableFly;
        disableFlyOnUnvanish = s.disableFlyOnUnvanish;

        // Hooks
        voiceChatEnabled     = s.voiceChatEnabled;
        voiceChatVanishedHearOthers = s.voiceChatVanishedHearOthers;

        // Permissions / Layered
        layeredPermsEnabled  = s.layeredPermsEnabled;
        defaultVanishLevel   = s.defaultVanishLevel;
        defaultSeeLevel      = s.defaultSeeLevel;
        maxLevel             = s.maxLevel;

        // Update Checker
        updateCheckerEnabled  = s.updateCheckerEnabled;
        updateCheckerMode     = s.updateCheckerMode;
        updateCheckerId       = s.updateCheckerId;
        updateCheckerList     = s.updateCheckerList != null ? s.updateCheckerList : new java.util.ArrayList<>();
        updateCheckerShowBeta  = s.updateCheckerShowBeta;
        updateCheckerShowAlpha = s.updateCheckerShowAlpha;

        // Scoreboard
        scoreboardEnabled    = s.scoreboardEnabled;
        scoreboardAutoShow   = s.scoreboardAutoShow;

        // Default Rules
        if (s.defaultRules != null) {
            defaultRules.clear();
            defaultRules.putAll(s.defaultRules);
        }

        // Reload language strings (all keys use the messages. prefix)
        languageManager.load();
        vanishMessage        = languageManager.getMessage("messages.vanish.self");
        unvanishMessage      = languageManager.getMessage("messages.vanish.unvanish-self");
        noPermissionMessage  = languageManager.getMessage("messages.no-permission");
        playerNotFoundMessage= languageManager.getMessage("messages.player-not-found");
        vanishedOtherMessage = languageManager.getMessage("messages.vanish.others");
        unvanishedOtherMessage = languageManager.getMessage("messages.vanish.unvanish-others");
        silentChestBlocked   = languageManager.getMessage("messages.silent-chest.blocked");
        chatLockedMessage    = languageManager.getMessage("messages.chat.locked");
        chatSentMessage      = languageManager.getMessage("messages.chat.sent");
        noChatPendingMessage = languageManager.getMessage("messages.chat.no-pending");
        vpermsReload         = languageManager.getMessage("messages.vperms.reload");
        vpermsInvalidUsage   = languageManager.getMessage("messages.vperms.invalid-usage");
        vpermsInvalidPermission = languageManager.getMessage("messages.vperms.invalid-permission");
        vpermsPermSet        = languageManager.getMessage("messages.vperms.perm-set");
        vpermsPermRemoved    = languageManager.getMessage("messages.vperms.perm-removed");
        vpermsPermGetHas     = languageManager.getMessage("messages.vperms.perm-get-has");
        vpermsPermGetDoesNotHave = languageManager.getMessage("messages.vperms.perm-get-does-not-have");
        silentJoinMessage    = languageManager.getMessage("messages.staff.silent-join");
        silentQuitMessage    = languageManager.getMessage("messages.staff.silent-quit");
        staffVanishMessage   = languageManager.getMessage("messages.staff.notify-vanish");
        staffUnvanishMessage = languageManager.getMessage("messages.staff.notify-unvanish");
        actionBarText        = languageManager.getMessage("messages.appearance.action-bar");
        vanishedPlayerFormat = languageManager.getMessage("messages.appearance.vanished-player-format");
        consoleSpecify       = languageManager.getMessage("messages.console-specify");
        configReloaded       = languageManager.getMessage("messages.config.reloaded");

        plugin.getLogger().info("[Proxy] ConfigManager updated from proxy snapshot.");
    }
}
