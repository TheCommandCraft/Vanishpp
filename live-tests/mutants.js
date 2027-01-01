'use strict';
// Mutants: each one breaks exactly one feature. mutate.js copies the plugin source, applies every edit below
// and builds ONE test jar in which all mutants exist but are switched off. The runner switches them on one at
// a time (through livetest-mutant.txt in the server folder) and runs the tests listed in `tests`; at least one
// of them must fail, otherwise the mutant "survived" and those tests do not really check the feature.
// Each edit's `find` must occur exactly once in the current code, so an outdated edit fails the build loudly.
const P = 'vanishpp-paper/src/main/java/net/thecommandcraft/vanishpp/';
const MAIN = P + 'Vanishpp.java';
const LISTENER = P + 'listeners/PlayerListener.java';
const PLM = P + 'hooks/ProtocolLibManager.java';
const SLEEP = P + 'hooks/SleepStatusPolicy.java';
const HIDER = P + 'utils/PluginHider.java';
const PERMS = P + 'config/PermissionManager.java';
const VCONFIG = P + 'commands/VanishConfigCommand.java';
const HELP = P + 'commands/VanishHelpCommand.java';
const DECOR = P + 'decor/StaffDecorations.java';
const DMODEL = P + 'decor/DecorationModel.java';
const DNMS = P + 'decor/NmsPackets.java';
const VSB = P + 'scoreboard/VanishScoreboard.java';
const MIRROR = P + 'scoreboard/ScoreboardMirror.java';
const MOVES = P + 'scoreboard/ScoreboardMovementListener.java';
const on = id => `net.thecommandcraft.vanishpp.LiveTestMutant.on("${id}")`;

const mutants = [
  { id: 'command-not-claimed', what: "another plugin's /vanish stays in charge", tests: ['command conflict: /vanish runs Vanish++'] },
  { id: 'scoreboard-bypass-perm', what: 'the old opt-out permission (which "*" grants) stops the board again', tests: ['scoreboard: a player with every permission'] },
  { id: 'scoreboard-forget-off', what: 'the /vsb off choice is forgotten', tests: ['scoreboard: turning it off'] },
  { id: 'scoreboard-main-board', what: "closing the vanish scoreboard switches to the server's main board instead of the player's own", tests: ['scoreboard:'] },
  { id: 'blank-tab-shows-team-tag', what: 'with tab-prefix blank, tab falls back to the [V] nametag team', tests: ['tab-prefix blank'] },
  { id: 'tab-name-plain', what: 'the tab name of a vanished player drops their team prefix', tests: ['tab-prefix blank', 'both prefixes blank', 'only a color code', 'staff who join after'] },
  { id: 'tab-name-no-suffix', what: 'the tab name of a vanished player drops their team suffix', tests: ['suffix and color'] },
  { id: 'tab-name-no-color', what: 'the tab name of a vanished player drops their team color', tests: ['suffix and color'] },
  { id: 'sidebar-no-mirror', what: "the vanish sidebar board has none of the real board's teams", tests: ['vanish sidebar on', 'own tab entry'] },
  { id: 'mirror-once', what: 'the sidebar board copies the real teams only when it opens', tests: ['vanish sidebar on'] },
  { id: 'mirror-no-objectives', what: 'the sidebar board drops the tab-list objective', tests: ['vanish sidebar on'] },
  { id: 'mirror-no-entries', what: 'the copied teams on the sidebar board have no members', tests: ['vanish sidebar on'] },
  { id: 'everyone-sees', what: 'every player is allowed to see vanished players', tests: ['disappears from the world', 'does not see a vanished player'] },
  { id: 'staff-blind', what: 'staff can no longer see vanished players', tests: ['staff with vanishpp.see'] },
  { id: 'fake-messages', what: 'fake join/quit messages are never sent', tests: ['fake quit and fake join'] },
  { id: 'tab-complete-scrub', what: "the tab-complete scrubber keeps every name, also in other plugins' commands", tests: ['tab-complete', '13-uninstall: reload: after /reload a vanished name'] },
  { id: 'server-list-count', what: 'the server list count includes vanished players', tests: ['server list'] },
  { id: 'server-list-sample', what: 'the server list sample keeps vanished players', tests: ['server list'] },
  { id: 'night-vision-removal', what: 'unvanish goes back to the old 1-tick night vision trick', tests: ['night vision:'] },
  { id: 'night-vision-restore', what: "the player's own night vision is not given back after unvanish", tests: ['night vision:'] },
  { id: 'sleep-bar', what: 'the sleep action bar is no longer corrected', tests: ['sleep bar'] },
  { id: 'sleep-ignored', what: 'vanished players are not marked sleeping-ignored, so they block the night skip', tests: ['sleep bar'] },
  { id: 'chest-vanilla-open', what: 'containers open the vanilla way while vanished', tests: ['03-chests-pickup: opening a'] },
  { id: 'chest-lid', what: 'chest lid animations are not suppressed', tests: ['03-chests-pickup: opening a'] },
  { id: 'chest-sound', what: 'chest sounds are not suppressed', tests: ['03-chests-pickup: opening a'] },
  { id: 'chest-other-half', what: 'only the clicked half of a double chest is silent', tests: ['03-chests-pickup: opening a double chest'] },
  { id: 'barrel-state', what: 'others see the barrel open', tests: ['03-chests-pickup: opening a barrel'] },
  { id: 'chest-snapshot', what: 'silent chests open a copy, so moved items stay where they were', tests: ['03-chests-pickup: a vanished player moves items'] },
  { id: 'staff-no-glow', what: 'vanished players do not glow for staff', tests: ['01-core: staff see a vanished player glow'] },
  { id: 'glow-stays-invisible', what: 'staff get the invisible flag of a vanished player', tests: ['01-core: staff see a vanished player glow'] },
  { id: 'board-ignores-moves', what: 'the scoreboard coordinates wait for the timer', tests: ['14-scoreboard: scoreboard: the coordinates'] },
  { id: 'pickup-allowed', what: 'vanished players pick up items with can_pickup_items off', tests: ['pick up items'] },
  { id: 'pickup-rule-ignored', what: 'can_pickup_items on still blocks pickup', tests: ['pick up items'] },
  { id: 'mob-targeting', what: 'mobs may target vanished players (damage is still cancelled)', tests: ['hostile mobs never target'] },
  { id: 'mob-damage', what: 'mob damage to vanished players is not cancelled (targeting is still blocked)', tests: ['damage a mob deals'] },
  { id: 'join-always-vanished', what: 'a player who left visible rejoins vanished (the saved state is ignored)', tests: ['unvanished before leaving'] },
  { id: 'join-forgets-vanish', what: 'a player who left vanished rejoins visible', tests: ['who leaves rejoins vanished'] },
  { id: 'auto-vanish-ignored', what: 'the auto-vanish preference has no effect on join', tests: ['auto-vanish:'] },
  { id: 'unvanish-not-saved', what: 'unvanishing is not saved, so the old vanished state comes back after a restart', tests: ['server restart'] },
  { id: 'auto-vanish-no-notice', what: 'the auto-vanish join notice is never sent', tests: ['auto-vanish notice on join'] },
  { id: 'auto-vanish-notice-always', what: 'the auto-vanish notice is sent on every vanished join, ignoring [Got it] and why the player is vanished', tests: ['no auto-vanish notice', 'auto-vanish notice on join'] },
  { id: 'plugin-list-old-format', what: 'the hidden /plugins goes back to the old one-line list', tests: ['/plugins with Vanish++ hidden'] },
  { id: 'plugin-list-no-hover', what: 'the hidden /plugins loses the hover text on its info icon', tests: ['/plugins with Vanish++ hidden'] },
  { id: 'plugin-list-wrong-layout', what: "the hidden /plugins uses the other Paper version's layout", tests: ['/plugins with Vanish++ hidden'] },
  { id: 'plugin-list-shows-vanishpp', what: 'the hidden /plugins still lists Vanish++', tests: ['/plugins with Vanish++ hidden'] },
  { id: 'plugin-list-no-paper-group', what: 'Paper plugins are listed as Bukkit plugins', tests: ['/plugins with Vanish++ hidden'] },
  { id: 'god-mode', what: 'god mode no longer cancels damage to vanished players', tests: ['god mode:'] },
  { id: 'break-allowed', what: 'vanished players break blocks with can_break_blocks off', tests: ['can_break_blocks'] },
  { id: 'break-rule-ignored', what: 'can_break_blocks on still blocks breaking', tests: ['can_break_blocks'] },
  { id: 'chat-not-held', what: 'chat is not held when can_chat is off', tests: ['can_chat'] },
  { id: 'chat-everyone', what: 'chat from a vanished player reaches everyone, not only staff', tests: ['can_chat'] },
  { id: 'chat-no-prefix', what: 'the vanished prefix is missing from chat that staff see', tests: ['can_chat'] },
  { id: 'vconfig-flat-tab', what: '/vconfig tab-complete lists every dotted path at once again', tests: ['/vconfig:'] },
  { id: 'vconfig-tree-ignored', what: '/vconfig only accepts dotted paths, not one argument per level', tests: ['/vconfig:'] },
  { id: 'team-server-change', what: 'vanishing takes the player off their own team on the server', tests: ['10-teams: /team: vanishing never changes'] },
  { id: 'tab-server-change', what: 'vanishing overwrites the server tab name', tests: ['10-teams: tab list:', 'nametag-prefix blank'] },
  { id: 'team-no-tag', what: 'staff never get the [V] nametag', tests: ['10-teams: /team: staff see the [V]', '10-teams: /team: staff who lose', 'staff who join after'] },
  { id: 'team-tag-replaces-prefix', what: "the [V] nametag replaces the team's own prefix instead of going in front of it", tests: ['10-teams: /team: staff see the [V]', '07-old-clients: a 1.16.5 client (through ViaBackwards) sees teams'] },
  { id: 'team-no-restore', what: 'clients never get the real team back after a vanished or hidden period', tests: ['10-teams: /team: staff see the [V]', '10-teams: /team: players who cannot see'] },
  { id: 'team-leak-hidden', what: "team changes of a vanished player reach players who can't see them", tests: ['10-teams: /team: players who cannot see', '07-old-clients: a 1.20.4 client (through ViaBackwards) sees teams'] },
  { id: 'team-unsafe-leave', what: 'leave packets reach clients that have the player on another team (a real client crashes)', tests: ['10-teams: /team: players who cannot see'] },
  { id: 'team-tag-ignores-permission', what: 'the [V] nametag ignores who may see the vanished player', tests: ['10-teams: /team: staff who lose'] },
  { id: 'tab-no-prefix', what: 'staff never get the [VANISHED] tab prefix', tests: ['10-teams: tab list:'] },
  { id: 'tab-prefix-replaces-name', what: "the [VANISHED] tab prefix replaces another plugin's tab name", tests: ['10-teams: tab list:'] },
  { id: 'uninstall-leaves-prefixes', what: 'disabling Vanish++ leaves [V] and [VANISHED] on staff clients', tests: ['13-uninstall: uninstall:'] },
  { id: 'reload-forgets-teams', what: "a reloaded Vanish++ doesn't know the teams clients already have", tests: ['13-uninstall: reload:'] },
  { id: 'reenable-skips-online', what: 'a reloaded Vanish++ skips players who are already online', tests: ['13-uninstall: reload:'] },
  { id: 'help-no-wiki', what: '/vhelp has no [Wiki] button', tests: ['/vhelp:'] },
  { id: 'help-wiki-root', what: "a command's /vhelp page links to the wiki home instead of its own page", tests: ['/vhelp:'] },
  { id: 'vconfig-tab-deeper', what: '/vconfig tab-complete skips a level and lists the options below it', tests: ['/vconfig:'] },
  { id: 'keep-tab-no-add', what: 'hide-from-tab-list false: the tab entry is not sent back after hiding', tests: ['stays in tab while', 'joins later', 'switched back to true', 'team a vanished'] },
  { id: 'keep-tab-quit-ghost', what: 'hide-from-tab-list false: a vanished player who quits stays in tab as a ghost', tests: ['kept tab entry goes away'] },
  { id: 'keep-tab-no-toggle-remove', what: 'turning hide-from-tab-list back on leaves the kept entries', tests: ['switched back to true'] },
  { id: 'keep-tab-scrubbed', what: 'the ProtocolLib tab scrub strips kept entries anyway', tests: ['stays in tab while'] },
  { id: 'apollo-team-view-leak', what: 'Lunar Team View keeps vanished teammates for players who cannot see them', tests: ['Apollo'] },
  { id: 'keep-tab-team-hidden', what: 'hide-from-tab-list false: team packets naming the vanished player are still stripped', tests: ['team a vanished'] },
];

const edits = [
  { file: MAIN, find: '                known.put(label, ours);', replace: `                if (!${on('command-not-claimed')}) known.put(label, ours);` },
  { file: VSB, find: '        if (isTurnedOff(player.getUniqueId())) return;\n        show(player);',
    replace: `        if (isTurnedOff(player.getUniqueId())) return;\n        if (${on('scoreboard-bypass-perm')} && player.hasPermission("vanishpp.scoreboard.bypass")) return;\n        show(player);` },
  { file: VSB, find: '        return off != null ? off : plugin.getPlayerData().acknowledged(uuid, OFF_ID);',
    replace: `        if (${on('scoreboard-forget-off')}) return false;\n        return off != null ? off : plugin.getPlayerData().acknowledged(uuid, OFF_ID);` },
  { file: VSB, find: '        player.setScoreboard(previous != null ? previous : Bukkit.getScoreboardManager().getMainScoreboard());',
    replace: `        player.setScoreboard(previous != null && !${on('scoreboard-main-board')} ? previous : Bukkit.getScoreboardManager().getMainScoreboard());` },
  { file: DECOR, find: '                        handler.model.seedTeam(team.getName(), nms.paramsOf(team), team.getEntries());',
    replace: `                        if (!${on('reload-forgets-teams')}) handler.model.seedTeam(team.getName(), nms.paramsOf(team), team.getEntries());` },
  { file: DECOR, find: '            h.send(h.model.clear());',
    replace: `            if (!${on('uninstall-leaves-prefixes')}) h.send(h.model.clear());` },
  { file: DECOR, find: '        for (Player player : Bukkit.getOnlinePlayers()) {\n            Channel channel = nms.channelOf(player);',
    replace: `        for (Player player : ${on('reenable-skips-online')} ? java.util.List.<Player>of() : Bukkit.getOnlinePlayers()) {\n            Channel channel = nms.channelOf(player);` },
  { file: MAIN, find: '        player.setMetadata("vanished", new FixedMetadataValue(this, true));\n        refreshDecorations();\n',
    replace: `        player.setMetadata("vanished", new FixedMetadataValue(this, true));\n        refreshDecorations();\n`
      + `        if (${on('team-server-change')}) { var lt = Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(player.getName()); if (lt != null) lt.removeEntry(player.getName()); }\n`
      + `        if (${on('tab-server-change')}) player.playerListName(Component.text("[VANISHED] " + player.getName()));\n` },
  { file: DMODEL, find: '        return display == null && entry != null && env.stateOf(entry) == State.TAGGED;',
    replace: `        return !${on('blank-tab-shows-team-tag')} && display == null && entry != null && env.stateOf(entry) == State.TAGGED;` },
  { file: VSB, find: '            ScoreboardMirror.sync(real != null ? real : Bukkit.getScoreboardManager().getMainScoreboard(), sb);',
    replace: `            if (!${on('sidebar-no-mirror')}) ScoreboardMirror.sync(real != null ? real : Bukkit.getScoreboardManager().getMainScoreboard(), sb);` },
  { file: VSB, find: '        if (obj != null) update(player, sb, obj);\n        mirror(player, sb);',
    replace: `        if (obj != null) update(player, sb, obj);\n        if (!${on('mirror-once')}) mirror(player, sb);` },
  { file: MIRROR, find: '        syncObjectives(source, target);',
    replace: `        if (!${on('mirror-no-objectives')}) syncObjectives(source, target);` },
  { file: MIRROR, find: '            for (String entry : want) if (!has.contains(entry)) copy.addEntry(entry);',
    replace: `            if (!${on('mirror-no-entries')}) for (String entry : want) if (!has.contains(entry)) copy.addEntry(entry);` },
  { file: DNMS, find: '        if (suffix != null) out.append(adventure(suffix));',
    replace: `        if (suffix != null && !${on('tab-name-no-suffix')}) out.append(adventure(suffix));` },
  { file: DNMS, find: '        if (named != null) out.color(named);',
    replace: `        if (named != null && !${on('tab-name-no-color')}) out.color(named);` },
  { file: DECOR, find: '                    base = nms.teamName(realTeam, name == null ? "" : name);',
    replace: `                    base = nms.teamName(${on('tab-name-plain')} ? null : realTeam, name == null ? "" : name);` },
  { file: DECOR, find: '            return Component.empty().equals(nametag) ? DecorationModel.State.NORMAL : DecorationModel.State.TAGGED;',
    replace: `            return ${on('team-no-tag')} || Component.empty().equals(nametag) ? DecorationModel.State.NORMAL : DecorationModel.State.TAGGED;` },
  { file: DECOR, find: '            if (!canSee(v, subject.getUniqueId()))\n',
    replace: `            if (!${on('team-tag-ignores-permission')} && !canSee(v, subject.getUniqueId()))\n` },
  { file: DECOR, find: '            if (v == null || Component.empty().equals(tab) || !plugin.isVanished(subject)) return false;',
    replace: `            if (${on('tab-no-prefix')} || v == null || Component.empty().equals(tab) || !plugin.isVanished(subject)) return false;` },
  { file: DECOR, find: '                if (display != null) base = nms.adventure(display);',
    replace: `                if (display != null && !${on('tab-prefix-replaces-name')}) base = nms.adventure(display);` },
  { file: DNMS, find: '            if (old != null) prefix = Component.text().append(tag).append(adventure(old)).build();',
    replace: `            if (old != null && !${on('team-tag-replaces-prefix')}) prefix = Component.text().append(tag).append(adventure(old)).build();` },
  { file: DMODEL, find: '                    if (!Objects.equals(want, has)) {',
    replace: `                    if (!${on('team-no-restore')} && !Objects.equals(want, has)) {` },
  { file: DMODEL, find: '                    intended.put(entry, team);\n                    State state = env.stateOf(entry);\n',
    replace: `                    intended.put(entry, team);\n                    State state = env.stateOf(entry);\n                    if (${on('team-leak-hidden')} && state == State.HIDDEN) state = State.NORMAL;\n` },
  { file: DMODEL, find: '                    if (state == State.NORMAL && team.equals(actual.get(entry))) { kept.add(entry); actual.remove(entry); }',
    replace: `                    if (state == State.NORMAL && (${on('team-unsafe-leave')} || team.equals(actual.get(entry)))) { kept.add(entry); actual.remove(entry); }` },
  { file: HELP, find: '        sender.sendMessage(Component.text(" ").append(wikiButton(null)));',
    replace: `        if (!${on('help-no-wiki')}) sender.sendMessage(Component.text(" ").append(wikiButton(null)));` },
  { file: HELP, find: '.append(wikiButton(WIKI_PAGES.get(cmdName)))',
    replace: `.append(wikiButton(${on('help-wiki-root')} ? null : WIKI_PAGES.get(cmdName)))` },
  { file: VCONFIG, find: '            List<String> options = children(cfg, target.path());',
    replace: `            List<String> options = ${on('vconfig-flat-tab')} ? new ArrayList<>(cfg.getKeys(true))\n                    : ${on('vconfig-tab-deeper')} ? children(cfg, target.path()).stream().flatMap(k -> cfg.isConfigurationSection((target.path().isEmpty() ? "" : target.path() + ".") + k) ? children(cfg, (target.path().isEmpty() ? "" : target.path() + ".") + k).stream() : java.util.stream.Stream.of(k)).collect(java.util.stream.Collectors.toCollection(ArrayList::new))\n                    : children(cfg, target.path());` },
  { file: VCONFIG, find: '        Target target = resolve(cfg, args, args.length);',
    replace: `        Target target = ${on('vconfig-tree-ignored')} && !args[0].contains(".") ? null : resolve(cfg, args, args.length);` },
  { file: HIDER, find: '            if (!p.getName().equalsIgnoreCase("Vanishpp"))',
    replace: `            if (${on('plugin-list-shows-vanishpp')} || !p.getName().equalsIgnoreCase("Vanishpp"))` },
  { file: HIDER, find: '        for (Component line : buildPluginList(filtered))\n            player.sendMessage(line);',
    replace: `        if (${on('plugin-list-old-format')}) player.sendMessage(Component.text("Plugins (" + filtered.size() + "): ", NamedTextColor.WHITE)\n                .append(Component.join(JoinConfiguration.separator(Component.text(", ", NamedTextColor.WHITE)),\n                        filtered.stream().map(x -> (Component) Component.text(x.getName(), NamedTextColor.GREEN)).toList())));\n        else for (Component line : buildPluginList(filtered))\n            player.sendMessage(line);` },
  { file: HIDER, find: '        lines.add(CURRENT_LAYOUT ? Component.text().append(INFO_ICON).append(title).build() : title);',
    replace: `        lines.add((CURRENT_LAYOUT != ${on('plugin-list-wrong-layout')}) ? Component.text().append(${on('plugin-list-no-hover')} ? INFO_ICON.hoverEvent(null) : INFO_ICON).append(title).build() : title);` },
  { file: HIDER, find: '        return cl != null && cl.getClass().getName().contains("PaperPluginClassLoader");',
    replace: `        return !${on('plugin-list-no-paper-group')} && cl != null && cl.getClass().getName().contains("PaperPluginClassLoader");` },
  { file: LISTENER, find: '        if (plugin.getPlayerData().acknowledged(player.getUniqueId(), AUTO_VANISH_NOTICE)) return;',
    replace: `        if (${on('auto-vanish-no-notice')}) return;\n        if (!${on('auto-vanish-notice-always')} && plugin.getPlayerData().acknowledged(player.getUniqueId(), AUTO_VANISH_NOTICE)) return;` },
  { file: LISTENER, find: '                    || plugin.getPlayerData().acknowledged(player.getUniqueId(), AUTO_VANISH_NOTICE)) return;',
    replace: `                    || (!${on('auto-vanish-notice-always')} && plugin.getPlayerData().acknowledged(player.getUniqueId(), AUTO_VANISH_NOTICE))) return;` },

  { file: MAIN, find: '            provider.setVanished(uuid, hidden);\n        } catch (RuntimeException failure) {',
    replace: `            if (hidden || !${on('unvanish-not-saved')}) provider.setVanished(uuid, hidden);\n        } catch (RuntimeException failure) {` },
  { file: LISTENER, find: '        } else plugin.reconcileVanishState(player, state.vanished());',
    replace: `        } else {\n            plugin.reconcileVanishState(player, ${on('join-always-vanished')} || (state.vanished() && !${on('join-forgets-vanish')}));\n            if (${on('auto-vanish-notice-always')} && plugin.isVanished(player)) sendAutoVanishNotice(player);\n        }` },
  { file: LISTENER, find: '        return state.autoVanish() && plugin.getPermissionManager().hasPermission(player, "vanishpp.vanish");',
    replace: `        return !${on('auto-vanish-ignored')} && state.autoVanish() && plugin.getPermissionManager().hasPermission(player, "vanishpp.vanish");` },
  { file: LISTENER, find: '        if (config.godMode && event.getEntity() instanceof Player player) {',
    replace: `        if (config.godMode && !${on('god-mode')} && event.getEntity() instanceof Player player) {` },
  { file: MAIN, find: '    public void onEnable() {\n', replace: '    public void onEnable() {\n        net.thecommandcraft.vanishpp.LiveTestMutant.start();\n' },
  { file: PERMS, find: '        if (!plugin.isVanished(target)) return true;\n        ConfigManager cm',
    replace: `        if (!plugin.isVanished(target)) return true;\n        if (${on('everyone-sees')}) return true;\n        if (${on('staff-blind')}) return observer.equals(target);\n        ConfigManager cm` },
  { file: MAIN, find: 'if (!(hidden ? configManager.broadcastFakeQuit : configManager.broadcastFakeJoin)) return;',
    replace: `if (${on('fake-messages')} || !(hidden ? configManager.broadcastFakeQuit : configManager.broadcastFakeJoin)) return;` },
  { file: PLM, find: '        Player target = Bukkit.getPlayerExact(name);\n        return target == null ||',
    replace: `        Player target = Bukkit.getPlayerExact(name);\n        if (${on('tab-complete-scrub')}) return true;\n        return target == null ||` },
  { file: LISTENER, find: 'event.setNumPlayers(plugin.getPermissionManager().publicOnlineCount());',
    replace: `event.setNumPlayers(${on('server-list-count')} ? event.getNumPlayers() : plugin.getPermissionManager().publicOnlineCount());` },
  { file: LISTENER, find: 'if (config.hideFromServerList) event.getListedPlayers().removeIf',
    replace: `if (config.hideFromServerList && !${on('server-list-sample')}) event.getListedPlayers().removeIf` },
  { file: MAIN, find: '            player.removePotionEffect(PotionEffectType.NIGHT_VISION);\n',
    replace: `            if (${on('night-vision-removal')}) player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 1, 0, false, false), true);\n            else player.removePotionEffect(PotionEffectType.NIGHT_VISION);\n` },
  { file: MAIN, find: '            if (restorePreNV) {', replace: `            if (restorePreNV && !${on('night-vision-restore')}) {` },
  { file: SLEEP, find: '        if (vanishedCount <= 0)\n            return null;', replace: `        if (vanishedCount <= 0 || ${on('sleep-bar')})\n            return null;` },
  { file: MAIN, find: '        try {\n            player.setSleepingIgnored(true);\n        } catch (Throwable ignored) {\n        }',
    replace: `        try {\n            if (!${on('sleep-ignored')}) player.setSleepingIgnored(true);\n        } catch (Throwable ignored) {\n        }` },
  { file: LISTENER, find: '        if (!isContainer) return;', replace: `        if (!isContainer || ${on('chest-vanilla-open')}) return;` },
  { file: LISTENER, find: '            if (block.getState() instanceof Chest chestState\n', replace: `            if (!${on('chest-other-half')} && block.getState() instanceof Chest chestState\n` },
  { file: LISTENER, find: 'if (player.openInventory(c.getInventory()) == null) {',
    replace: `if (player.openInventory(${on('chest-snapshot')} ? c.getSnapshotInventory() : c.getInventory()) == null) {` },
  { file: PLM, find: '                            if (closed != null && packet.getBlockData()',
    replace: `                            if (!${on('barrel-state')} && closed != null && packet.getBlockData()` },
  { file: PLM, find: '                                if (closed != null && data[i]',
    replace: `                                if (!${on('barrel-state')} && closed != null && data[i]` },
  { file: PLM, find: 'boolean staffGlow = ProtocolLibManager.this.plugin.getConfigManager().staffGlowEnabled;',
    replace: `boolean staffGlow = ProtocolLibManager.this.plugin.getConfigManager().staffGlowEnabled && !${on('staff-no-glow')};` },
  { file: PLM, find: '        if (!ProtocolLibManager.this.plugin.getConfigManager().staffGlowEnabled) return;',
    replace: `        if (!ProtocolLibManager.this.plugin.getConfigManager().staffGlowEnabled || ${on('staff-no-glow')}) return;` },
  { file: PLM, find: '                            b = (byte) (b & ~0x20);', replace: `                            b = (byte) (${on('glow-stays-invisible')} ? b | 0x20 : b & ~0x20);` },
  { file: MOVES, find: '                if (!boards.containsKey(uuid)) return;', replace: `                if (!boards.containsKey(uuid) || ${on('board-ignores-moves')}) return;` },
  { file: PLM, find: 'pos.getX(), pos.getY(), pos.getZ()))\n                        event.setCancelled(true);',
    replace: `pos.getX(), pos.getY(), pos.getZ()))\n                        if (!${on('chest-lid')}) event.setCancelled(true);` },
  { file: PLM, find: 'if (matchesSilentBlock(event.getPacket(), observer))\n                    event.setCancelled(true);',
    replace: `if (matchesSilentBlock(event.getPacket(), observer))\n                    if (!${on('chest-sound')}) event.setCancelled(true);` },
  { file: LISTENER, find: '                && !rules.getRule(player, RuleManager.CAN_PICKUP_ITEMS)) {\n            event.setCancelled(true);',
    replace: `                && (${on('pickup-rule-ignored')} || !rules.getRule(player, RuleManager.CAN_PICKUP_ITEMS))) {\n            if (!${on('pickup-allowed')}) event.setCancelled(true);` },
  { file: LISTENER, find: '                // Cancelling alone is sufficient to prevent the goal from acquiring the target.',
    replace: `                if (${on('mob-targeting')}) return;\n                // Cancelling alone is sufficient to prevent the goal from acquiring the target.` },
  { file: LISTENER, find: '                && !rules.getRule(p, RuleManager.MOB_TARGETING)) {\n            event.setCancelled(true);',
    replace: `                && !rules.getRule(p, RuleManager.MOB_TARGETING)) {\n            if (!${on('mob-damage')}) event.setCancelled(true);` },
  { file: LISTENER, find: '!rules.getRule(event.getPlayer(), RuleManager.CAN_BREAK_BLOCKS)) {\n            event.setCancelled(true);',
    replace: `(${on('break-rule-ignored')} || !rules.getRule(event.getPlayer(), RuleManager.CAN_BREAK_BLOCKS))) {\n            if (!${on('break-allowed')}) event.setCancelled(true);` },
  { file: LISTENER, find: '            if (config.preventAccidentalChat && !rules.getRule(player, RuleManager.CAN_CHAT)) {\n                event.setCancelled(true);',
    replace: `            if (config.preventAccidentalChat && !rules.getRule(player, RuleManager.CAN_CHAT) && !${on('chat-not-held')}) {\n                event.setCancelled(true);` },
  { file: LISTENER, find: '        event.viewers().removeIf(viewer ->', replace: `        if (!${on('chat-everyone')}) event.viewers().removeIf(viewer ->` },
  { file: LISTENER, find: '            prefix.append(previousRenderer.render(source, displayName, message, audience))',
    replace: `            ${on('chat-no-prefix')} ? previousRenderer.render(source, displayName, message, audience) : prefix.append(previousRenderer.render(source, displayName, message, audience))` },
  { file: P + 'decor/TabListKeeper.java', find: '            if (entries.add(subject.getUniqueId()) && !sendAdd(observer, subject)) entries.remove(subject.getUniqueId());',
    replace: `            if (!${on('keep-tab-no-add')} && entries.add(subject.getUniqueId()) && !sendAdd(observer, subject)) entries.remove(subject.getUniqueId());` },
  { file: P + 'decor/TabListKeeper.java', find: '            if (observer != null) sendRemove(observer, id);',
    replace: `            if (observer != null && !${on('keep-tab-quit-ghost')}) sendRemove(observer, id);` },
  { file: P + 'decor/TabListKeeper.java', find: '        } else if (entries.remove(subject.getUniqueId())) {',
    replace: `        } else if (!${on('keep-tab-no-toggle-remove')} && entries.remove(subject.getUniqueId())) {` },
  { file: PLM, find: 'if (event.isCancelled() || !ProtocolLibManager.this.plugin.getConfigManager().hideFromTabList)',
    replace: `if (event.isCancelled() || (!${on('keep-tab-scrubbed')} && !ProtocolLibManager.this.plugin.getConfigManager().hideFromTabList))` },
  { file: P + 'hooks/ApolloHook.java', find: '                if (!hiddenFrom(viewerId, id)) kept.add(m);',
    replace: `                if (${on('apollo-team-view-leak')} || !hiddenFrom(viewerId, id)) kept.add(m);` },
  { file: DECOR, find: 'return plugin.getConfigManager().hideFromTabList ? DecorationModel.State.HIDDEN',
    replace: `return plugin.getConfigManager().hideFromTabList || ${on('keep-tab-team-hidden')} ? DecorationModel.State.HIDDEN` },
];

// The switch class added to the test jar. It watches livetest-mutant.txt in the server folder and logs every
// change, so the runner knows when a mutant is really active.
const switchClass = `package net.thecommandcraft.vanishpp;

/** Test-only mutant switch, added by live-tests/mutate.js. Never part of a release. */
public final class LiveTestMutant {
    private static volatile String active = "";
    private static volatile boolean started;

    private LiveTestMutant() {}

    public static boolean on(String id) { return id.equals(active); }

    public static synchronized void start() {
        if (started) return;
        started = true;
        Thread t = new Thread(() -> {
            java.nio.file.Path file = java.nio.file.Path.of("livetest-mutant.txt");
            while (true) {
                try {
                    String now = java.nio.file.Files.exists(file) ? java.nio.file.Files.readString(file).trim() : "";
                    if (!now.equals(active)) {
                        active = now;
                        org.bukkit.Bukkit.getLogger().info("LTMUTANT active=" + (now.isEmpty() ? "none" : now));
                    }
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    return;
                } catch (Exception ignored) {
                }
            }
        }, "LiveTestMutant");
        t.setDaemon(true);
        t.start();
    }
}
`;

module.exports = { mutants, edits, switchClass };
