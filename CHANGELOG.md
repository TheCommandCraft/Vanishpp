# Vanish++ Changelog

All notable changes to this project will be documented in this file.

## [Unreleased]

**Priority:** feature

### Added
- **PacketEvents works in place of ProtocolLib.** Everything Vanish++ does through ProtocolLib now also works with the PacketEvents plugin (2.15.1 or newer): name completion in other plugins' commands, the staff glow, silent containers, the sleep count and the rest. Install either one. With both, Vanish++ keeps using ProtocolLib, and nothing changes for servers that already have it.

### Changed
- **The missing-dependency warning only shows when neither ProtocolLib nor PacketEvents is installed**, and it names and links both.

### Fixed
- **A barrel opened silently could still be heard.** Barrels sound from their open side, so facing up, south or east the sound counted as coming from the next block.
- **Closing a silent container could hold back a sound or lid movement from the player who had it open.**
- **Every click in an inventory logged an error on Paper 1.20.6**, and the `/vconfig` and rules menus did not react.

## [1.2.4] - 2026-12-13

**Priority:** feature

Lunar Client Team View support and a new tab list option. Thanks to GBCH and BramvanZijp for the reports.

### Added
- **Vanished players can stay in the tab list.** Set `vanish-effects.hide-from-tab-list` to `false` and players who can't see a vanished player still find them in tab with their normal name and team prefix, while the body stays hidden. The default `true` keeps the current behavior. The option can be changed live with `/vconfig`.

### Fixed
- **Lunar Client Team View no longer shows vanished teammates.** With Apollo installed, players who can't see a vanished player no longer get a Team View marker for them, whichever team plugin fills Team View. Staff and the vanished player still see it.

## [1.2.3] - 2026-12-06

**Priority:** feature

Fixes for team prefixes in tab and above heads. Thanks to BramvanZijp for the report.

### Fixed
- **A blank `tab-prefix` no longer shows the `[V]` nametag prefix in tab.** Staff now see the vanished player's normal team name in tab, and `[V]` stays above the head only.
- **The team prefix stays in tab when `tab-prefix` is set.** Staff now see `[VANISHED] ` in front of the full team name, for example `[VANISHED] Red-Steve` instead of `[VANISHED] Steve`.
- **Team prefixes, colors and suffixes stay visible while the vanish scoreboard is open.** A vanished staff member used to lose them for every player, in tab and above heads, together with objectives such as health in tab.
- **The "ProtocolLib is not installed" warning no longer lists staff nametag prefixes.** They work without ProtocolLib.

## [1.2.2] - 2026-11-27

**Priority:** feature

Fixes for networks and hub servers, from RFer's report. Thanks to RFer for the detailed feedback.

### Changed
- **Turning the vanish scoreboard off with `/vsb` is remembered.** It stays off on later vanishes, after rejoining, and on other servers with MySQL storage, until `/vsb` turns it on again. This replaces the `vanishpp.scoreboard.bypass` permission. That permission was included in `*` (for example in LuckPerms), so admins with `*` never saw the scoreboard when they vanished.
- **The voice chat hook is set to `auto`.** It is on when Simple Voice Chat is installed and does nothing without it, so servers without Simple Voice Chat no longer get a warning to turn it off. When Simple Voice Chat is found, admins see a one-time notice with a **[Turn off]** button. `true` and `false` still work. Configs that still have the old default `true` are changed to `auto` once.
- **Vanish++ takes back `/vanish` and its other commands** when another plugin registered them first, such as DeluxeHub, EssentialsX or CMI. The console says which plugin had them, and the other plugin's command stays reachable as `/<plugin>:<command>`. `commands.take-over-conflicts: false` turns this off.

### Fixed
- **Your own scoreboard comes back after the vanish scoreboard.** Turning `/vsb` off or unvanishing used to switch players to the server's main scoreboard, so boards from hub plugins such as DeluxeHub were gone until that plugin reloaded.
- **Changing a setting in game no longer removes the help comments from the proxy's config.yml.** The proxy now changes only the edited values and keeps the rest of the file as written.
- **The "Proxy Config Mismatch" warning only lists settings that really differ from the proxy.** It used to compare with the defaults, so it came back on every server even after **Apply to Proxy**.

## [1.2.1.1] - 2026-11-25

**Priority:** critical

This update fixes a bug that kicked players from proxy networks. Please update both the Paper and the Velocity jar. Thanks to RFer for the report and the logs.

### Fixed
- **Players behind Velocity were kicked with "Proxy vanish state is unavailable"** when they joined or switched to a backend with nobody else on it. Paper only sends Vanish++ messages to the proxy once Velocity has registered the channel for that player, which happens just after the join. Vanish++ now waits for that registration before it asks the proxy for the player's vanish state, so the answer arrives in time.
- **Proxy replies always go to the right backend.** Velocity could pick a player who was still listed on a server while switching away from it, and the reply was then lost.
- **The Velocity startup message shows the Vanish++ version** instead of the Velocity version.

## [1.2.1] - 2026-11-22

**Priority:** feature

Vanish++ no longer touches your scoreboard teams or tab names, and staff prefixes now sit in front of the prefixes from your other plugins. This release also brings a few small features, fixes from the community, and automated testing on every Paper version from 1.20.6 to 26.2. 26.3 was checked by hand. Thanks to @Bastion-F for #46 and #48, and to BramvanZijp for the team report.

### Added
- **Vanished players can hear everyone nearby in Simple Voice Chat.** Set `hooks.simple-voice-chat.vanished-can-hear-others` to `true` to let vanished players hear visible players. Visible players still cannot hear vanished ones. The default is `false`, which keeps vanished players isolated as before.
- **`/vconfig` can be browsed level by level.** Each argument is one level of the config, for example `/vconfig hooks simple-voice-chat enabled false`, and tab completion only offers the options of the current level. A section on its own lists its options. Dotted paths still work.
- **`/vhelp` links to the wiki.** The help list has a [Wiki] button, and each command's help page opens that command's wiki page.

### Changed
- **`/vconfig` text values may contain spaces.** Everything after the option is the value, and surrounding quotes are dropped, so `/vconfig vanish-appearance tab-prefix "&c[ADMIN] "` works.
- **Permissions that never did anything are removed:** `vanishpp.pickup`, `vanishpp.pickup.others`, `vanishpp.nohunger`, `vanishpp.notarget`, `vanishpp.no-raid`, `vanishpp.no-sculk`, `vanishpp.no-trample` and `vanishpp.join-vanished`. Nothing checked them. These behaviours are set with the `invisibility-features` options and the personal rules, and vanished players always rejoin vanished.
- **Voice chat isolation is always on while the Simple Voice Chat hook is enabled.** The `isolate-vanished-players` setting is removed, and Vanish++ removes it from existing configs. Turning it off could only reveal vanished players in voice chat groups. `hooks.simple-voice-chat.enabled: false` still turns the hook off, and now takes effect immediately.

### Fixed
- **Vanishing no longer takes players off their scoreboard team** (`/team`, minigames, team chat). Vanish++ never changes the server's teams, scoreboards or tab names anymore. The old `Vanishpp_Vanished` team is removed automatically.
- **The `[V]` nametag and `[VANISHED]` tab prefix go in front of existing prefixes** instead of replacing them, also with TAB or LuckPerms-based formats. Only staff receive them, and they work the same with or without ProtocolLib. Players who can't see a vanished player learn nothing about them from team updates. Reloading or removing Vanish++ leaves every client clean.
- **Players could flicker or disappear for each other with ProtocolLib installed,** even with nobody vanished. Entity packets no longer look up the world on ProtocolLib's network threads; a cache of player entity ids is used instead. (#45, fixed by @Bastion-F in #46)
- **The sleep message no longer throws an error on newer servers** such as Purpur 26.2, so vanished players are left out of the count there again. (#47, fixed by @Bastion-F in #48)
- **Joining no longer logs an error on Paper 1.20.6** with ProtocolLib installed.
- **The hidden `/plugins` list matches older Paper versions too.** Paper 1.20.6 to 1.21.3 use a slightly different layout, which Vanish++ now copies.

## [1.2.0] - 2026-11-08

**Priority:** security

**This is a security update.** @Marzionz did a full security review of Vanish++, and this release fixes everything it found. Please update soon. It also makes vanish state more reliable and adds a few smaller features. Thanks to @Marzionz for the review and the hardening work (PRs #40-#44) and to @kanseijo for the night vision and sleep fixes (PR #34).

### Upgrade notes
- **Proxy networks must set `proxy.enabled: true`** on every Paper backend behind Velocity, then restart. Standalone servers leave it `false`. Only enable it on backends that players cannot reach without the proxy, and use Velocity modern forwarding.
- **Upgrade the Paper and Velocity jars together.** The proxy protocol changed and older companions are not compatible.
- **Vanish flight now needs `vanishpp.fly`.** Vanishing no longer grants flight to players without it. Flight granted by other plugins is left alone.
- **Options that never did anything were removed** from the config and the docs.

### Security
- **Clients can no longer forge proxy messages.** A normal client could send a plugin message that unvanished staff or replaced network settings. Velocity now drops these messages, and Paper only accepts them from a confirmed proxy.
- **`/vack apply_proxy` needs `vanishpp.config`.** Any player could push a server's settings to the whole network.
- **`/vconfig` completion needs `vanishpp.config`** and never suggests database passwords, webhook authorization values or webhook URLs.
- **Oversized plugin messages are rejected** before memory is allocated.
- **Lower-rank staff no longer learn about higher-rank vanished staff.** With layered permissions, join notices, vanished chat, tab-list and team packets, lists, history and placeholders now follow the same see-level rule.
- **Command completion and private messages respect vanish everywhere.** This covers completers, selectors, replies and EssentialsX nicknames.
- **Simple Voice Chat no longer leaks a vanished player's voice.**
- **Permissions are checked when they are used.** Commands follow `/vperms` grants, and the rules GUI and read-only invsee recheck permissions on every click.

### Added
- **Auto-vanish tells you why you joined vanished.** If you left visible and auto-vanish put you back in vanish, a short notice explains it. Its buttons let you unvanish, turn auto-vanish off, or hide the notice for good (`/vack auto_vanish`).
- **Update priorities.** A release can be marked as a feature, security or critical update. Set `update-checker.notify-level` to `security` or `critical` to be notified only about those. Security and critical updates are labeled in the notification. Skipped releases count too, so a security fix is announced even when a newer feature release followed it.

### Changed
- **Vanish state survives failures, reloads and server switches.** A failed database read no longer unvanishes anyone, the proxy state wins when switching servers, and rapid toggles are saved in order.
- **Folia: entity work runs on the entity's own region.**
- **The cancellable API events now fire** before every local vanish change, and cancelling them stops the change.
- **Mob checks do bounded work** instead of a task per mob every tick.
- **Vanished players always count as asleep,** so they never block the night from being skipped. The sleep message also leaves them out (2/3 becomes 1/2).

### Fixed
- **`/plugins` looked different while Vanish++ was hidden.** It lost the hover texts, the Paper plugins group, the order and the colours. It now matches the server's own list, minus Vanish++. (#38)
- **Night vision stayed after unvanishing.** Your own night vision potion is kept.
- **Barrels opened silently stay closed for others,** and a container shared by two staff members no longer closes for both when one leaves.
- **Projectiles pass through vanished players** without being replaced or slowed down.
- **Experience orbs follow `can_pickup_items`.**
- **The proxy's server list leaves out vanished players,** and offline vanished players no longer lower the player count.
- **Equipped armour is never removed on unvanish,** and a plugin-set spectator mode is restored after reconnecting.
- **Webhooks send the configured authorization and valid JSON.**
- **The config and rules GUIs work in every language** and show the current settings.
- **WorldGuard deny-vanish and deny-unvanish flags are enforced.**

## [1.1.11] - 2026-11-06

### Changed
- **Mobs look at players like in vanilla, but never at vanished players.** Each mob keeps its own look range and chance, for example 6 blocks for cows and 10 for cats. Like vanilla, mobs need line of sight, ignore spectators, and notice sneaking or invisible players from closer. Look goals aimed at other mobs are left untouched. (Thanks @Marzionz, PR #39)
- **No invisibility potion while vanished.** The invisible flag already keeps mobs from noticing vanished players. Unvanishing removes the hidden potion from older versions, but keeps an invisibility potion you drank yourself.

### Fixed
- **Vanish++ didn't load on Paper 1.20.6.** The plugin required API version 1.21, so Paper 1.20.6 rejected it even though 1.20.6 is supported. It now loads on 1.20.6.
- **Mobs looked at players for twice as long as in vanilla.** A look now lasts 2-4 seconds again.

### Performance
- **Less work per tick for mob AI.** The mob target check no longer schedules a task per mob every tick, and mobs scan their goals once instead of three times when they spawn or load.

## [1.1.10] - 2026-11-05

### Fixed
- **Players couldn't see each other with ProtocolLib 5.3.0/5.4.0 installed** (log spam `Failed to scrub PLAYER_INFO packet, cancelling for safety: null`): those ProtocolLib releases hand out the wrong field of the tab-list packet, Vanish++ failed on it and dropped the whole packet, so players never got added to each other's tab list and weren't shown. The tab-list scrub now reads the packet's raw entry list, which works the same on every ProtocolLib version, and if it ever fails it sends the packet unchanged instead of dropping it (vanished players are still hidden by the server itself), and the warning shows up at most once every 10 minutes with a stack trace instead of on every packet. Tested on Paper 1.20.6, 1.21.4, 1.21.8, 1.21.10, 1.21.11, 26.1.2, 26.2 and 26.3 with ProtocolLib 5.3.0, 5.4.0 and the current dev builds.

## [1.1.9.1] - 2026-10-23

### Added
- **`/vanish version`, `/vanish info` and `/vinfo`:** show the running version, whether an update is available (with a click-to-download link to the exact Modrinth version) and where to find help. `/vhelp` now shows the version at the top too. Needs `vanishpp.vanish`; everyone else gets the usual unknown-command message, so the plugin stays hidden.

### Fixed
- **Update checker now follows redirects:** Java's `HttpURLConnection` doesn't follow `307`/`308` redirects, which is how Modrinth answered after the project was renamed - so every version up to 1.1.8 silently stopped finding updates. 1.1.9 already switched to the project ID; the checker now also follows up to 5 HTTPS redirects, so a future rename or move on Modrinth's side can't break it the same way.
- **Velocity update checker never worked:** it looked up the project under `update-checker.modrinth-id`, whose default (`vanishpp`) never existed on Modrinth, so proxies were never told about updates. It now uses the project ID like the Paper side, and the misleading `modrinth-id` setting is gone from both default configs.
- **Update checks fall back to GitHub:** if Modrinth can't be reached or answers with an error, both checkers compare against the latest GitHub release instead (the download link still goes to Modrinth), so one side breaking can't silently stop update notifications again. A daily GitHub Action also checks the exact URL the plugins use and fails as soon as Modrinth stops answering it directly or a GitHub release is missing from Modrinth.
- **Update download link could open the Velocity build:** the link pointed at the version number, which the Paper and Velocity uploads share. It now uses the exact Modrinth version ID.

## [1.1.9] - 2026-10-23

### Added
- **Statusbot integration (#35):** [Statusbot](https://modrinth.com/plugin/discord-statusbot) reads `getOnlinePlayers()` directly and has no vanish support, so vanished players showed up in its Discord bot status, embeds (`$amount-of-players$`/`$player-list$`) and join/leave messages. Statusbot has no API, so the new `StatusbotHook` hooks its internals via reflection: Statusbot's own join/quit handlers are swapped for vanish-aware ones, the two embed variables are overridden with visible-only versions, the bot status is refreshed on every vanish change, and vanishing/unvanishing sends a fake leave/join (following `broadcast-fake-quit`/`broadcast-fake-join`). Tested against Statusbot 24.0 - if a different version doesn't match, the hook logs a warning and leaves Statusbot untouched, and a failure at runtime disables the hook and restores Statusbot's defaults. Covered by `StatusbotHookTest` against stand-ins mirroring Statusbot's classes, and verified on a real Paper 26.3 server with Statusbot 24.0 and a live Discord bot: vanishing/unvanishing posts the fake leave/join, and joining or leaving while vanished posts nothing.
- **Multi-language support (#29):** Every message, GUI text, action button, rule name, TAB prefix, bossbar title and scoreboard label now lives in per-language files (`languages/messages_<lang>.yml`, `languages/scoreboards_<lang>.yml`), picked with the `language` option in `config.yml`. Ships with English (`en-us`) and Simplified Chinese (`zh-cn`); missing keys in a translation fall back to English per key. (Thanks @kanseijo, PR #29)

### Fixed
- **Update checker never found new versions:** the Modrinth project slug was renamed, so the old slug in the API URL now only gets a `308` redirect (logged as `[UpdateChecker] Modrinth returned HTTP 308`), which Java's `HttpURLConnection` doesn't follow. The checker now uses the project ID, which never changes.
- **Periodic update check ran its HTTP request on the main thread:** a slow or unreachable Modrinth could freeze the server long enough to trip the Watchdog. It now runs async, like the startup check. (Thanks @kanseijo, PR #30)
- **"Could not save scoreboards.yml" warning on every startup:** the default `scoreboards.yml` is now only extracted when it doesn't exist yet.

## [1.1.9] - 2026-08-23

### Added
- **`vanishpp:vanished` LuckPerms context now works on the Velocity proxy, not just Paper:** Paper has had this context (usable in LuckPerms permission conditions) since earlier work, but the proxy side had no equivalent — a permission conditioned on it would only ever evaluate correctly at the backend, never at the proxy. Added a mirrored `LuckPermsHook` on `vanishpp-velocity`, sourced from the proxy's own cross-server vanish state (`ProxyStateManager`, already kept in sync via the existing plugin-messaging protocol) rather than a Paper plugin instance, which doesn't exist on that side. Registration is optional (only if LuckPerms is present on the proxy) and mirrors Paper's exact context key so one permission condition behaves consistently whether it's checked at the proxy or a backend server. Verified end-to-end on a real Velocity proxy + Paper backend + LuckPerms-Velocity: vanishing/unvanishing on the backend flips the proxy-side context value live (`false → true → false`), no reconnect needed.

### Fixed
- **`/vspec` action bar flickered between "you are vanished" and the spectate overlay:** `/vspec` shares its target-tracking with `/vfollow`, whose periodic task drives the spectate-info action bar — but that raced, uncoordinated, against a completely separate general "you are vanished" heartbeat that had no idea spectate/follow mode existed, so the two kept overwriting each other's action bar text. The generic heartbeat now skips any player currently in an active `/vspec`/`/vfollow` session.
- **`/vspec stop` could leave the player stuck in SPECTATOR gamemode:** unlike `/vfollow`, `/vspec` saved the player's gamemode *unconditionally* on every invocation — so switching `/vspec` targets twice, using `/vfollow` then `/vspec`, or double-shift-toggling into spectator before `/vspec`, would each re-save the already-current `SPECTATOR` gamemode over the real original, permanently losing it. The codebase actually had **four independent, uncoordinated places** tracking "gamemode to restore" (the shared `/vspec`+`/vfollow` map, plus two separate player-metadata keys for the double-shift toggle and the vanish/unvanish toggle) — consolidated into a single guarded store (`Vanishpp.saveGamemodeForRestore()`/`restoreSavedGamemode()`, save-if-absent semantics) used by all four. As part of this, unvanishing while still mid-`/vspec`/`/vfollow` now also cleanly drops the active follow/spectate session instead of leaving stale tracking state behind (which previously could cause the follower to keep getting silently re-teleported to the target after they'd already unvanished). Verified on a real server: `/vfollow` → `/vspec` → `/vspec stop`, two sequential `/vspec` calls, and unvanish-mid-spectate on a non-bypass account all correctly restore the real original gamemode.
- **Vanished player's nametag could leak through a third-party team plugin (e.g. BetterTeams) to a non-seer, as floating text with no player model:** a prior fix attempt (already shipped) scrubbed `SCOREBOARD_TEAM` packets but failed *open* on any exception — if a packet didn't match the expected shape (plausible for a different plugin's team packets), the original, unscrubbed packet was forwarded rather than dropped, which is the worst failure direction for a leak-class bug. That scrub (both the plugin's own team and the generic any-other-team path) now fails *closed*: cancel the packet rather than forward it if it can't be verified safe. Separately, `PLAYER_INFO`/`PLAYER_INFO_UPDATE` packets were never intercepted at all — `hidePlayer()` only sends a one-shot removal at the moment visibility changes, so a later tab-list re-sync from another plugin could still re-include a vanished player for a non-seer. Added a backstop listener (`VanishPlayerInfoPolicy`, unit-tested the same way as the existing `VanishTeamPacketPolicy`) that strips vanished-player entries from every such packet regardless of what caused it. **Known residual risk, not closed by this fix:** a client that already cached a third-party team/tab association for a player *before* they vanished won't have it retroactively retracted — both fixes only filter packets going forward from the moment of vanish. Closing that fully would require Vanish++ to proactively manage third-party team membership on vanish, which is separate, larger scope. Verified on a real server with raw packet capture: a vanished player joining a fresh vanilla team (standing in for a third-party team plugin, same underlying API) never leaks their name to a non-seer observer.

## [1.1.9] - 2026-08-21

### Fixed
- **Client crash "Player is not on any team" still reachable after the previous fix, when an observer was granted `vanishpp.see` live mid-vanish:** The `a5436a6` fix (thanks again to @quiquelhappy, PR #19, for the original diagnosis and fix this builds on) scrubbed ADD/REMOVE `Vanishpp_Vanished` team packets based on the observer's *current* permission at send time, but a client's actual scoreboard knowledge depends on what it was sent in the *past*. An observer promoted to staff (e.g. a live LuckPerms grant, no relog) after missing the original ADD would still receive an unfiltered REMOVE once the vanished player unvanished — the client crashed exactly as before, just from the opposite direction of a permission change. `ProtocolLibManager` now tracks, per observer, which team member names that specific client has actually been sent (`VanishTeamPacketPolicy`), and only forwards a REMOVE for names the client is known to have learned about — regardless of the observer's permission at that moment. As a side effect this also fixes a pre-existing (non-crashing) bug in the other direction: a staff member demoted mid-vanish used to have their REMOVE wrongly suppressed, leaving their client's nametag/team state stale forever; it's now correctly delivered since it no longer depends on current permission either. Covered by a new regression test, `VanishTeamPacketPolicyTest`, exercising both directions.
- **`ProtocolLibManager` listener registration was all-or-nothing:** All packet listeners were registered in one unguarded method body — a single unsupported `PacketType` on a given server/ProtocolLib version (or any other registration-time exception) silently aborted every listener registered after it, including the crash-preventing team-scrub listener above. Each listener is now registered in its own try/catch, logging a warning and continuing instead of taking down the rest of the hook.

## [1.1.9] - 2026-08-17

### Added
- **Copper chest support:** Silent-chest suppression and the `CAN_INTERACT` rule gate now recognize all 8 copper chest oxidation/waxed variants (1.21+), matching existing chest/barrel/shulker handling. (Thanks @kanseijo, PR #27)

### Fixed
- **Rules GUI and Admin Dashboard clicks broke under any non-English language:** Both GUIs identified which rule/target a click referred to by parsing it back out of the item's *display text* (the rule's translated name, or a `§8UUID: …` marker line) — which broke the moment GUI text became translatable the day before (`messages.yml` `gui:` section, above), since the parsed-back string was no longer the literal key it used to be. Both now store the rule id / target UUID in an invisible persistent-data (NBT) key set when the item is built, decoupled entirely from whatever text is displayed. (Thanks @kanseijo, PR #27)
- **Vanish scoreboard could disappear after rejoin with auto-vanish enabled:** TAB (or any other packet-modifying plugin) rebuilding the sidebar shortly after join could silently overwrite the vanish scoreboard the same tick it was shown, leaving vanished players without it until manually toggled. Added `VanishScoreboard.forceReshow()`, called from both the auto-vanish-on-join path and the multi-stage join reapply loop so every join-time vanish restore re-asserts the scoreboard, not just the auto-vanish-preference case. (Thanks @kanseijo, PR #28)

## [1.1.9] - 2026-08-16

### Added
- **GUI text is now translatable:** All in-game GUI text (Rules GUI, Admin Dashboard, Config GUI) was previously hardcoded in Java and is now externalized to a new `gui:` section in `messages.yml`, the same file chat messages already use — admins/translators can edit it and run `/vreload` to see changes instantly, no recompiling or restart needed. Fixes GitHub issue #23.

### Fixed
- **Silent chest animation leaked to observers on close, and double chests leaked entirely:** Two independent bugs in the silent-chest suppression system. (1) The delayed cleanup after closing a container only kept its block registered for 3 ticks, but vanilla's per-tick `ContainerOpenersCounter` recheck independently re-broadcasts the same open-count change on a later tick, arriving after the 3-tick window closed and leaking the close animation to nearby observers (sound suppression was unaffected — it's a separate packet type with no such duplicate rebroadcast). The window is now 60 ticks. (2) Double chests are two independent tile entities that each fire their own animation/sound packets, but only the clicked half's position was ever registered — the unclicked half's animation and sound always leaked, regardless of the close-timing fix. Both halves are now registered together. Verified against a real Purpur server with raw packet capture (issue #25).
- **Paper 26.2 always logged "this version has NOT been tested with Vanish++" despite being a documented-supported version:** `isVersionSupported()` parsed `major`, `minor`, *and* `patch` unconditionally before checking anything, but Paper 26.2 (a patch-less release) reports its runtime version as `26.2.build.112` — a non-numeric third segment — so parsing `patch` threw `NumberFormatException` and the whole check fell through to "unsupported," even though `major == 26` alone should have been enough. Paper 26.1.2 wasn't affected only because it happens to have a numeric third segment (`26.1.2.build.4`). The existing unit tests missed this because they only tested idealized version strings (`"26.2"`, `"26.2.0"`) that never exercised this path — not the real, `.build.N`-suffixed strings `Bukkit.getBukkitVersion()` actually returns. `patch` is now only parsed when the `1.20.x` branch specifically needs it; `major == 26` and `1.21.x` return immediately without touching it. Verified against real Paper 26.2 and 26.1.2 servers (booted under the Java 25 runtime both now require). Addresses GitHub issue #22.
- **`rules:` key collision in `messages.yml` silently broke `/vrules` messages:** The file had two separate top-level `rules:` sections (rule-command messages, and rule-preset messages) — YAML parses to a map, so the second silently overwrote the first, meaning `rules.status-on`/`status-off`/etc. resolved as "missing key" at runtime (visible as a `duplicate keys found: rules` warning in the server log). The rule-preset section is now `rules-preset:`.
- **`/vconfig gui` settings mostly did nothing:** 20 of the 23 settings exposed in the Config GUI wrote to config keys that either don't exist or were the wrong path — clicking played the success sound and showed "saved," but nothing ever read the value back, so it had zero effect on real plugin behavior (this is almost certainly what looked like "clicking does nothing" — reported separately). Phantom settings with no real backing config value were removed; wrong-path settings with a real underlying feature were corrected to their actual path (`vanish-appearance.action-bar.enabled`, `vanish-gamemodes.enabled`/`default-spectator`, `flight-control.vanish-enable-fly`, `invisibility-features.prevent-sleeping`, `permissions.default-vanish-level`/`default-see-level`/`max-level`). Settings whose real path is gated behind `/vconfig`'s `SENSITIVE_PREFIXES` + `--confirm` safety requirement (`storage.type`, `storage.redis.*`, `permissions.layered-permissions-enabled`) were removed from the GUI entirely rather than given a bypass — the GUI has no confirmation flow, so exposing them there would let a single accidental click do what the text command deliberately requires an extra confirmation step for. Edit those via the text command instead.
- **`/vconfig gui` pagination math was off by 4 per page (latent):** `ITEMS_PER_PAGE` was computed as `(rows*9)-2` = 25, but the actual per-page rendering capacity is `rows*7` = 21 (every wrapped row reserves its own indent, not just one indent total). No category has more than 21 settings today so this never surfaced, but a future 22-25-setting category would have silently dropped items off the end of the page with no error. Fixed the constant to match the real capacity.
- **Admin Dashboard's Close button did nothing:** The barrier item's click was cancelled (as intended, to block normal inventory interaction) but never actually closed the inventory — same "I clicked it and nothing happened" failure mode as the Config GUI bug above, just in the other admin GUI.
- **`/vhistory` called `Bukkit.getPlayer()` off the main thread:** `resolveUUID()` ran inside the command's async lookup task — unsafe on Bukkit/Paper (main-thread-only API) and would break outright on Folia's region-threading model. The online-player lookup now happens synchronously before the async task is dispatched; only the offline-player cache lookup (a plain thread-safe map read) happens inside the async block.
- **`/vfollow` didn't actually follow a moving target:** The camera-lock/re-teleport logic only ran off the *follower's own* movement — if the follower stood still while the target walked away, nothing re-synced them at all. Added a periodic Folia-safe sweep (dispatched per-follower through the entity's own region scheduler) that keeps the follower's camera glued to the target's current position regardless of whether the follower moves.
- **Verified, not changed: the silent-container mechanic doesn't have a duplication-risk bug.** Re-verified (after a specific concern was raised) that opening a container silently always references the real, live `Inventory` object directly — never a snapshot/copy that could be written back over concurrent changes from a real player on close. Confirmed with a real two-player concurrent-access test (an admin silently viewing a chest while a survival player removed/added items to the same chest) — the final state exactly matched the survival player's changes, item count conserved exactly, admin's close had zero effect. This class of bug *did* exist in a much older version of this codebase (pre-1.1.7) and was already fixed before this session; this just re-confirms it stayed fixed. Also broadened `vanishpp.silentchest`'s `plugin.yml` description, which still said "chests" only despite covering all container types (barrels, shulker boxes, ender chests too).

## [1.1.9] - 2026-08-15

### Fixed
- **Velocity proxy silently ignored MySQL/PostgreSQL storage config:** `VelocityConfigManager`'s storage accessors (`getDbHost`/`getDbPort`/`getDbName`/`getDbUser`/`getDbPass`/`getDbSsl`/`getPoolSize`) read `storage.*` instead of `storage.mysql.*`, so every DB connection field silently fell back to its hardcoded default (`localhost:3306`, db `vanishpp`, user `root`, no password, SSL off) regardless of what was actually configured — on Velocity only, Paper's `SqlStorage` already read the correct path. Verified against a real MariaDB + Velocity proxy setup. Fixes GitHub issue #21.

## [1.1.9] - 2026-07-30

### Fixed
- **Vanish chat filter discarded LuckPerms Chat / HoverChat formatting:** `applyVanishChatFilter()` (used both for the seer-only "vanished" chat relay and for the `/vanishchat confirm` bypass) unconditionally replaced the `AsyncChatEvent` renderer with a hardcoded `prefix + displayName + ": " + message`, throwing away any renderer already installed by a lower-priority chat formatter (prefixes/suffixes, hover text, click events). The renderer is now wrapped instead of replaced — VPP's `[VANISHED]` tag is prepended in front of whatever LuckPerms Chat, HoverChat, or any other formatter already produced.

## [1.1.9] - 2026-07-26

### Fixed
- **Client crash "Player is not on any team" on unvanish:** Non-staff clients never receive the packet that adds a vanished player to the internal `Vanishpp_Vanished` scoreboard team (it's scrubbed), but once the player unvanished they *did* receive the "Remove Members" packet for it — telling the client to remove an entry it never knew it had, crashing the client. `ProtocolLibManager` now unconditionally cancels both Add- and Remove-Members packets for that team for non-staff observers, regardless of the vanished player's current state at packet-send time.
- **Mob target clearing violated Folia's region-threading model:** Both the one-shot clear-on-vanish pass (`applyVanishEffects`) and the every-tick combat safety net (`MobAiManager.sweepMobTargets`) called `Mob#setTarget`/`getPathfinder().stopPathfinding()` directly from the caller's thread instead of the mob's owning region thread, and `sweepMobTargets` called `Player#getNearbyEntities` the same way. On Folia this either throws or silently corrupts state depending on the entity's region. Both call sites now dispatch through `VanishScheduler#runEntity`, with mob mutations dispatched individually per-mob (a mob near a region boundary can be owned by a different region than the player that triggered the sweep). Thanks to @quiquelhappy (PR #19) for tracking down the crash and the initial fix.

## [1.1.9] - 2026-07-14

### Changed
- **Extended supported Minecraft version range to 1.20.6 — 26.2:** `checkPlatformCompatibility()` now accepts `1.20.x` builds with patch `>= 6` in addition to `1.21.x` and `26.x.x`, matching what the docs already (inaccurately) claimed. Test docker environment bumped from Paper 26.1.2 to Paper 26.2, which currently ships only on Paper's `experimental` release channel (`PAPER_CHANNEL: experimental` added to the Paper services).

## [1.1.9] - 2026-07-11

### Fixed
- **Vanished players could get stuck visible ("Vanished Uninvisable"):** The join-time self-heal added in the previous release only corrected the *unvanished-but-invisible* direction (`forceEnsureVisible`) — if a player's `setInvisible` flag was ever cleared while the vanished-set and DB still agreed they were vanished (stale state from an old plugin version, a crash, or a plugin conflict), `reconcileVanishState()` saw "consistent" state and did nothing. `resyncVanishEffects()` — the method meant to reapply state to an already-vanished player — also never called `player.setInvisible(true)`, so even a manual resync couldn't fix it. Both are now fixed: `resyncVanishEffects()` reasserts the invisible flag, and `reconcileVanishState()` calls it whenever DB and memory agree a player is still vanished, making the self-heal symmetric in both directions. Fixes GitHub issue #20.

### Added
- **12-hour clock scoreboard placeholders:** Added four new built-in scoreboard placeholders alongside the existing 24-hour `%time%`: `%time_12%` (`h:mm`, e.g. `9:41`), `%time_12_padded%` (`hh:mm`, e.g. `09:41`), `%time_12_ampm%` (`h:mm a`, e.g. `9:41 PM`), and `%time_12_ampm_padded%` (`hh:mm a`, e.g. `09:41 PM`). All four respect the same `timezone` and `timezone-offset-hours` settings in `scoreboards.yml` as `%time%`.

## [1.1.9] - 2026-07-09

### Fixed
- **Mobs Still Looking At Vanished Players (for real this time):** Cancelling `EntityTargetEvent` only prevents mobs from *attacking* a vanished player — it never touches the vanilla `LookAtPlayerGoal`, which turns a mob's head/body toward nearby players independently of the target field. Previous attempts (v1.1.4-1.1.8) to fix this via a custom Paper `MobGoals` injection were all reverted because of two bugs: (1) the replacement goal was registered at a priority that collided with vanilla attack goals — which also require the `LOOK` flag — blocking mobs from attacking anyone; (2) the replacement goal's `shouldActivate()` conditionally returned `false` when only vanished players were nearby, "leaking" the `LOOK` slot back to the vanilla goal it was supposed to replace. This rewrite (`VanishLookGoal`, injected by `MobAiManager`) fixes both: it's registered at a fixed low-precedence priority (`10`, below all vanilla attack goals) so it can never block combat, and its activation condition mirrors vanilla exactly (any player in range, vanished or not) — only the actual look target excludes vanished players, so the goal slot is never freed. Injection now covers newly spawned mobs, mobs streamed in on chunk load, and mobs already loaded before the plugin started, closing the "partial injection" gap that caused past leaks. **Known limitation:** Brain-based mobs (Villagers, Piglins, Wardens, etc.) use a separate AI system (Sensors/Memory) not covered by `MobGoals` and are not addressed by this fix. Requires Paper/Purpur/Folia (Spigot/Bukkit only get the combat-target fix, as before).
- **Redundant mob target clear in `EntityTargetEvent` handler:** Removed a `mob.setTarget(null)`/`stopPathfinding()` call inside the cancelled event handler that had been fixed and reverted twice before (it fires a secondary `FORGOT_TARGET` event, putting `NearestAttackableTargetGoal` on cooldown and starving nearby non-vanished players of legitimate targeting). Cancelling the event alone is sufficient.
- **Regression guards added:** Both historical mistakes above (the redundant `setTarget(null)` call, and a `GoalType`/priority collision with attack goals) have each been reintroduced multiple times across releases. Added two permanent unit tests (`EventListenerTest`) that fail loudly if either regresses again: `mobTargeting_cancelled_doesNotClearMobTargetField` and `vanishLookGoal_onlyClaimsLookGoalType` (also asserts `MobAiManager.LOOK_GOAL_PRIORITY` stays at/above vanilla's own priority).

## [1.1.9] - 2026-07-08

### Added
- **DB Downgrade Guard:** When a downgraded plugin version connects to a database previously written by a newer version, all DB writes are suspended immediately to prevent data corruption. Admins are alerted in-game every 30 seconds and on join (title + styled chat box). New command `/vdowngrade info` shows exactly what data is at stake (row counts per table); `/vdowngrade allow` lifts the write-suspend (risky); `/vdowngrade reset [confirm]` wipes all Vanish++ data and starts fresh. A `vpp_plugin_version` table tracks the highest version that has ever written to the DB.
- **InvSee config toggle:** New `invisibility-features.invsee-shift-click` option (default `true`) lets admins disable the shift-right-click inventory inspection feature entirely. Addresses GitHub issue #20.
- **Self-healing visibility on join:** Players who are not vanished now have their visibility forcibly reset on join (`setInvisible(false)`, `setVisibleByDefault(true)`, `showPlayer` for any observer that can't see them). This self-corrects stale invisible state caused by server crashes, plugin downgrades, or other unexpected shutdowns.

## [1.1.9] - 2026-06-15

### Changed
- **Scoreboard config (`scoreboards.yml`):** Added comments clarifying that the update timer only runs while at least one player has the scoreboard open (zero overhead otherwise), and an admin note at the bottom on how to toggle it with `/vsb`.
- **ProtocolLib Missing Warning:** Merged the two separate ProtocolLib-missing warnings (duplicate on join for ops) into a single notice that uses the styled red box format and includes both the `[ Download ProtocolLib ]` and `[Disabled Features ▶]` buttons. The warning respects `/vignore` dismiss state as before.

### Fixed
- **InvSee++ Integration Broken:** The plugin name lookup used `"InvSee++"` but InvSee++ registers itself as `"InvSeePlusPlus"` — the soft-dependency never resolved and the integration check always fell through to the built-in fallback. Also corrected the permission nodes granted during a session (`invseeplusplus.invsee.view` / `invseeplusplus.invsee.edit` instead of the incorrect `invsee.inventory.see` / `invsee.inventory.edit`). Fixes GitHub issue #15.

## [1.1.9] - 2026-06-14

### Fixed
- **LPC/HoverChat Chat Leak:** Vanished players' chat messages were visible to all players when using chat plugins like LuckPerms Chat or HoverChat. The `AsyncChatEvent` handler was registered at `LOWEST` priority, allowing those plugins to process and broadcast the message before VPP could cancel it. Priority raised to `HIGH` so cancellation takes effect after third-party chat formatters run.

## [1.1.9] - 2026-06-13

### Fixed
- **WorldGuard Hook Fails on 7.0.12+:** Custom region flags (`vanishpp-deny-vanish`, `vanishpp-force-vanish`, `vanishpp-deny-unvanish`) are now registered in `JavaPlugin.onLoad()` instead of `onEnable()`. WorldGuard 7.0.12+ locks the flag registry before `onEnable()` runs, causing the previous "New flags cannot be registered at this time" error and disabling the WorldGuard integration entirely. Fixes GitHub issue #16.
- **PostgreSQL Schema Migration v3 Crash:** The v3 migration (`vpp_history`, `vpp_stats`, `vpp_rule_presets`, `vpp_preferences` tables) unconditionally ran the MySQL-syntax block first — `AUTO_INCREMENT` and inline `INDEX` are PostgreSQL syntax errors. Servers using PostgreSQL storage failed to initialize entirely. The migration now runs the correct dialect block exclusively based on the configured database type.

### Changed
- **Compile dependency WorldGuard:** `7.0.9` → `7.0.17`.
- **Test docker environment:** Updated all servers from Minecraft 1.21.11 to **26.1.2** (Paper, Purpur, Folia, Spigot, Bukkit).

## [1.1.9] - 2026-05-29

### Added
- **`/vconfig gui`:** A full in-game, category-based, paginated Config GUI (`ConfigGUI`/`ConfigRenderer`/`ConfigCategory`) for editing settings without touching YAML by hand — numerical controls with ±1/±10 buttons and min/max range enforcement, sound feedback, and multi-page navigation.

### Changed
*(The rest of this section and the Fixed section below are from @CreeperDisco, PR #14 — thanks for the contribution!)*
- **Non-destructive config updates:** Config updates previously overwrote the whole file via `YamlConfiguration.save()`, stripping user comments and formatting. A new `ConfigUpdater` now injects only missing keys line-by-line, preserving everything else.
- **Permission result caching:** High-frequency permission checks (especially `vanishpp.see`) during Tab list and action bar refreshes are now cached for 500ms, cutting down repetitive LuckPerms calls and verbose-log spam without hurting responsiveness.

### Fixed
- **F3+F4 gamemode switcher desynced:** ProtocolLib was blocking `ENTITY_STATUS` packets a player sent about themselves, breaking the client's own OP-status UI sync. Self-entity packets are now exempted from that filter.
- **Night vision wiped on unvanish:** Unvanishing unconditionally removed all `NIGHT_VISION` effects, stripping ones granted by equipment, beacons, or other plugins. Replaced with a soft 1-tick expiry plus a two-tick armor unequip/re-equip cycle so equipment-based effects are correctly re-detected instead of destroyed.
- **Flight auto-engaged unexpectedly on join:** Auto-vanish on join used to force `setFlying(true)` directly, taking players airborne the instant they spawned. Players are now just granted fly permission (`setAllowFlight(true)`) and take off with a normal double-jump.
- **Hunger regen blocked entirely while vanished:** `FoodLevelChangeEvent` was cancelled unconditionally, preventing vanished players from ever regaining hunger/saturation from eating. Now only cancelled when hunger is decreasing.
- **Container blocking ignored the `CAN_INTERACT` rule:** A regression from this same round of fixes briefly blocked *all* vanished players from opening any container (chests, barrels, shulkers, hoppers, dispensers, droppers) regardless of their rules. Container blocking now correctly only applies when `CAN_INTERACT` is off.
- Several smaller bugs from this batch: `/vfollow` left the follower stuck in Spectator if the target disconnected; `/vfollow`/`/vspec` teleports weren't Folia-safe; `/vstats`/`/vhistory` broke on async offline-player lookups; `LuckPermsHook` could register duplicate calculators across `/vanishreload`; `/vincognito off` was ambiguous if a player was literally named "off"; `/vzone` showed radius values incorrectly.

---

## [1.1.8] - 2026-04-19

### Added
- **`/vspec` Quick-Spectate Command:** Instantly enter spectator mode on a specific player with `/vspec <player>`. Use `/vspec stop` to return to your previous location and gamemode. Requires `vanishpp.spec`.
- **`/vfollow` Player Tracking HUD:** Lock your camera to follow any player silently with `/vfollow <player>`. A HUD indicator shows active follow target. Stops automatically if the target disconnects. Requires `vanishpp.follow`.
- **`/vhistory` Audit Log:** Full vanish/unvanish history with timestamps, executor, and reason. Stored in DB. Requires `vanishpp.history`.
- **`/vautovanish` Per-Player Auto-Join Preference:** Players can opt into automatic vanish on join. Persisted per UUID — survives restarts and server switches. Requires `vanishpp.autovanish`.
- **`/vstats` Vanish Time Statistics:** Shows total vanish time, session count, and longest session per player. Requires `vanishpp.stats`.
- **`/vadmin` Dashboard GUI:** In-game GUI overview of all vanished players, active rules, and quick actions. Requires `vanishpp.admin`.
- **`/vwand` Toggle Item:** Grants a Blaze Rod vanish wand. Right-clicking toggles vanish state. Configurable in `config.yml`. Requires `vanishpp.wand`.
- **`/vzone` No-Vanish Zones:** Define radius-based zones where vanishing/unvanishing is blocked or forced. Managed with `/vzone create|delete|list|reload`. Requires `vanishpp.zone`.
- **`/vincognito` Fake Name Mode:** Replace your display name and tab entry with a custom fake name while vanished. Requires `vanishpp.incognito`.
- **LuckPerms Context Integration:** Registers a `vanished` context node in LuckPerms so permissions can be conditionally granted while a player is vanished.
- **WorldGuard Force/Deny Vanish Flags:** Two new WorldGuard region flags: `vanishpp-force-vanish` (auto-vanishes players entering) and `vanishpp-deny-vanish` (blocks toggling vanish in the region).
- **Webhook Support:** Configurable HTTP webhook fired on vanish/unvanish events for external integrations (Discord bots, dashboards, audit systems).
- **Vanish Reason Tracking:** `/vanish <player> [reason]` records and displays a reason shown to staff via hover or `/vhistory`.
- **Bulk Vanish:** `/vanish all` and `/vanish world <world>` vanish all eligible online players or all players in a specific world at once.
- **Rule Presets:** Save, load, list, and delete named rule configurations with `/vrules preset <save|load|list|delete> <name>`. Requires `vanishpp.rules`.
- **Bossbar Vanish Status Indicator:** Optional persistent bossbar shown to vanished players as a stealth reminder. Configurable colour, style, and text. Toggle in `config.yml`.
- **Public VanishAPI:** Developer API (`VanishAPI`) exposing vanish state queries, vanish/unvanish calls, event hooks, and rule reads for third-party plugin integration.
- **Vanish History in Database:** Vanish events (time, executor, reason, duration) are now persisted in the SQL backend for audit and statistics use.
- **Shift-Right-Click Invsee:** Shift-right-clicking a player while vanished opens their inventory via OpenInv or InvSee++ if installed, falling back to built-in view. Permissions are granted for the duration of the open inventory and removed on close.
- **`/msg`/`/tell`/`/r`/`/me` Detection Prevention:** Non-seers can no longer `/msg`, `/tell`, or use any private-message command to reach a vanished player — they receive a vanilla-style fake error. `/r` reply is blocked when the last target was a vanished sender. `/me` from a vanished player is restricted to staff-only audience. Covers vanilla and EssentialsX aliases. Fake error text is configurable under `commands.msg-player-not-found` in `messages.yml`.
- **`messages.yml` Auto-Migration:** Missing message keys from the default file are automatically written back to the user's `messages.yml` on load, so upgrading never leaves a key undefined.

### Added
- **`%vanishpp_visible_player_list%` PAPI Placeholder:** New PlaceholderAPI placeholder that returns a comma-separated list of all online non-vanished (visible) players. Complements the existing `%vanishpp_vanished_list%` for HUDs and scoreboards that need to display who *is* online.

### Fixed
- **Mob AI Targeting Vanished Players:** `SafeLookAtPlayerGoal` (a custom Paper `MobGoals` injection) was causing `LookAtPlayerGoal` to leak into the LOOK goal slot on servers where the custom goal claimed the slot only conditionally. Removed entirely; mob targeting prevention now relies solely on `EntityTargetEvent` cancellation, which is reliable and cross-version.
- **Folia Scheduler Illegal Delay Crash:** `FoliaSchedulerBridge.runLaterGlobal()` passed caller-supplied tick values directly to Folia's `runDelayed`, which throws `IllegalArgumentException` for `<= 0`. Bridge now falls back to immediate `runGlobal` execution. (PR #11, reported by XChen446)
- **Mass Disconnect on Unvanish:** `refreshVisibilityWithGlow()` iterated the live `Bukkit.getOnlinePlayers()` collection while sending packets and forced a hide+show cycle on every observer — including non-seers. Under load this caused a packet burst that disconnected players. Fixed by snapshotting the player list before iteration and limiting the hide+show respawn cycle to seers only (who need it to flush glow metadata).
- **ProtocolLib `CUSTOM_SOUND_EFFECT` Boot Warning:** Registering a packet listener for `CUSTOM_SOUND_EFFECT` on Minecraft versions where that packet type is absent produced a `[ProtocolLib] Plugin Vanishpp tried to register listener for unknown packet CUSTOM_SOUND_EFFECT (unregistered)` WARN on every server start. The silent-chest sound suppression listener now checks `PacketType.Play.Server.CUSTOM_SOUND_EFFECT.isSupported()` before registering and skips it on unsupported versions. Reported by a community member.

---

## [1.1.7] - 2026-04-18

### Added
- **Cross-Server Vanish State Reconciliation:** When a player joins a server that shares a MySQL/PostgreSQL database with other servers, their vanish state from any other server is immediately applied — no manual `/vanish` needed after switching. Works on BungeeCord/Velocity networks with a shared database. Stale in-memory entries for offline players are also periodically purged so no server accumulates phantom vanished UUIDs.
- **Instant Proxy-Ready Vanish State on Join:** Vanish state is now pre-fetched from the database during `AsyncPlayerPreLoginEvent` (before the player fully connects), so it is applied on the very first tick of `PlayerJoinEvent` with zero additional delay. On a proxy network, players switching servers appear vanished or visible to staff immediately, with no visible flicker or catch-up period.
- **Native Velocity Proxy Plugin:** A companion Velocity plugin (`vanishpp-velocity`) provides a dedicated `vanishpp:proxy` plugin messaging channel for real-time cross-server state sync, config push, and network-wide `/vanishreload`. The proxy maintains an authoritative vanished-player list and broadcasts state changes to all connected Paper servers instantly. Automatically detected on startup — servers fall back to standalone mode if no Velocity proxy is found.
- **Scoreboard Timezone Offset (`timezone-offset-hours`):** The scoreboard's `%time%` and `%date%` placeholders now support a configurable hour offset applied on top of the base timezone. Set `timezone-offset-hours: 2` in `scoreboards.yml` to shift the displayed time forward by two hours from the base zone (supports decimals like `5.5` for IST). `timezone: "default"` already uses the server's system clock; the offset is applied on top of whichever zone is configured.
- **ProtocolLib Missing Warning — Disabled Features List:** The startup warning shown to staff when ProtocolLib is not installed now includes a `[Disabled Features ▶]` hover button listing all 7 features that require ProtocolLib (tab-complete scrubbing, entity packet filtering, ghost-proof spawning, scoreboard team scrubbing, server list count adjustment, silent chest animations/sounds, staff glow).

### Fixed
- **Mobs Looking at Vanished Players (Passive Head Tracking):** Re-introduced `MobAiManager` with a correct implementation. The root cause of the 1.1.5 regression was that `SafeLookAtPlayerGoal` returned `false` from `shouldActivate()` when only vanished players were nearby — this freed the `LOOK` goal slot, allowing the vanilla `LookAtPlayerGoal` to fill it (vanilla has no vanish awareness). `SafeLookAtPlayerGoal` now claims the `LOOK` slot whenever **any** player is in range (returning `true` with a null target when all nearby players are vanished), so the vanilla goal can never activate for vanished players. A periodic 20-tick sweep also force-clears any combat targets pointing at vanished players as a safety net.
- **Cross-Server Timed Rule Expiry Message Not Delivered:** When a timed rule (e.g. `/vrules <player> mob_targeting time 30`) expired on server A while the player was already connected to server B, the notification was never shown. The fix is three-layered: (1) a `PLAYER_MESSAGE` packet type routes the message through the Velocity proxy to wherever the player currently is; (2) if no carrier player is available to send the packet, a `__notify_expired__<rule>` flag is written to the shared database; (3) a 5-second async poll on every server checks online players for pending DB flags and delivers + clears them immediately — no reconnect required. The rule revert itself always completes successfully; only the notification delivery was affected.
- **ProtocolLib Async Entity Lookup Spam:** `getEntityFromID()` was being called from ProtocolLib packet listeners on async threads (e.g. triggered by Orebfuscator), causing console spam and unsafe cross-thread world access. Entity ID to UUID resolution is now handled via a local `ConcurrentHashMap` cache populated at join and cleared at quit, keeping all lookups off the world thread entirely. (Thanks SimplyRan, PR #5)
- **Folia Crash: Night Vision Applied from Global Scheduler:** When cross-server vanish sync (Redis) applied vanish effects from the global region scheduler, calling `player.addPotionEffect()` and `player.removePotionEffect()` directly caused an `UnsupportedOperationException` on Folia because the global scheduler does not own any player entity's region. Night vision potion calls in `applyVanishEffects`, `removeVanishEffects`, and `resyncVanishEffects` are now dispatched through `vanishScheduler.runEntity()`, which routes to the entity's own region scheduler on Folia and to the main thread on all other platforms. (Thanks SimplyRan, PR #1)
- **Silent Container Item Duplication:** Opening containers while vanished could cause items to duplicate or appear as wrong state. The root cause was a snapshot-copy approach — changes were written to a copy of the inventory and synced back on close, but the sync-back could overwrite concurrent item movements (hoppers, other players) and double-count items. Containers are now opened directly against the real inventory, matching vanilla behaviour exactly.
- **Storage Backend Not Applied After `/vanishreload`:** Changing `storage.type` in `config.yml` (e.g. from `YAML` to `POSTGRESQL`) had no effect until the server was fully restarted. `/vanishreload` now shuts down the active storage provider and reinitializes it from the current config, making storage type changes take effect immediately.
- **`/vanishscoreboard` Visible in Tab-Complete for All Players:** The command appeared in tab-complete for players who lacked `vanishpp.scoreboard`, revealing the feature's existence. The command entry in `plugin.yml` now declares `permission: vanishpp.scoreboard`, causing Bukkit to hide it from players without that node.
- **MobAiManager Crash on Spigot/Bukkit:** `MobAiManager` called `Bukkit.getMobGoals()` — a Paper-only API — unconditionally on startup, causing `NoSuchMethodError` crashes on Spigot and Bukkit when the listener was registered. The manager is now only registered when the Paper API surface is confirmed present (Paper, Purpur, Folia). Mob AI goal injection and the 20-tick sweep remain fully operational on all Paper-family servers; on Spigot/Bukkit mob targeting prevention continues to work via `EntityTargetEvent`.
- **Folia Startup Crash: `Delay ticks may not be <= 0`:** `FoliaSchedulerBridge.runLaterGlobal()` passed the caller-supplied tick value directly to Folia's `runDelayed`, which throws `IllegalArgumentException` for any value `<= 0`. The bridge now falls back to immediate `runGlobal` execution when `ticks <= 0`, matching the intent of the caller and preventing the plugin from failing to enable on Folia. (Thanks XChen446, PR #11)

---

## [1.1.6] - 2026-04-07

### Added
- **Vanish Scoreboard:** A configurable sidebar scoreboard shown automatically to vanished players (`vanishpp.scoreboard`). Displays world, TPS, online count, coordinates, direction, biome, ping, health, food, armor, time, date, vanish level, and more. Updates coordinates in real-time on movement via ProtocolLib packet listener (with configurable cooldown). Toggle manually with `/vscoreboard`. Auto-shows on vanish, hides on unvanish. Configured in `scoreboards.yml`. Reloads with `/vreload`.
- **`/vscoreboard` Command:** Toggle the vanish scoreboard on/off. Requires `vanishpp.scoreboard`.
- **Scoreboard Placeholders:** Full set of built-in placeholders: `%world%`, `%tps%`, `%tps_raw%`, `%online%`, `%max_players%`, `%vanished_count%`, `%x%`, `%y%`, `%z%`, `%direction%`, `%biome%`, `%ping%`, `%gamemode%`, `%health%`, `%max_health%`, `%food%`, `%armor%`, `%level%`/`%vanish_level%`, `%player%`, `%displayname%`, `%memory_used%`, `%memory_max%`, `%entities%`, `%chunks%`, `%time%`, `%date%`. PlaceholderAPI supported.
- **`/vlist` Interactive Player Names:** Each player name in `/vlist` output is now clickable. Hovering shows the player's vanish level and world; clicking runs `/vanish <player>` to unvanish them instantly.
- **Periodic Update Checker:** The update checker now re-runs every hour in the background — not just once on startup. Staff with `vanishpp.update` are notified without needing a server restart.
- **SQL Schema Versioning:** MySQL/PostgreSQL storage now tracks a schema version in `vpp_schema_version` and runs structured migrations on startup, allowing for future schema changes. Schema v2 adds `created_at`/`updated_at` columns for future audit trail features.
- **Real-Time Database Sync:** Vanish state changes (vanish/unvanish) are now persisted to the database asynchronously, so storage I/O never blocks the main thread on join or leave. Rules and vanish state are kept in a per-player in-memory cache — pre-populated async on join and cleared on quit — eliminating database round-trips on hot event paths (block breaks, entity damage, etc.).
- **Database Connection Error Notifications:** When database connectivity fails, staff with `vanishpp.admin` or OP status are notified in-game (throttled every 5 minutes to prevent spam). Helps identify infrastructure issues without requiring log file access.
- **Proxy Plugin Integration Documentation:** Complete guide for proxy plugins (BungeeCord/Velocity) to read vanish state directly from the database. Includes example adapters and security best practices.

### Changed
- **Spectator Quick-Switch Restores Exact Gamemode:** Double-shifting out of Spectator now returns the player to the gamemode they were in *before* entering Spectator (Creative, Adventure, Survival), not always Survival.
- **DiscordSRV Fake Join/Leave Use Embed Format:** Fake join and leave messages sent to Discord on vanish/unvanish now use DiscordSRV's own `sendJoinMessage()`/`sendLeaveMessage()` methods, honouring the embed, colour, avatar, and webhook settings configured in DiscordSRV's `messages.yml`. Previously they were always plain bold text regardless of configuration.
- **Scoreboard Column Auto-Alignment:** Lines containing a `|` separator are automatically padded so the separator lands at the same column on every line. Label widths are measured after stripping color codes. Works for any custom label length — no manual padding needed.
- **Scoreboard Hides Score Numbers:** Score numbers on the right side of the sidebar are hidden using Paper's `NumberFormat.blank()` API for a cleaner look.
- **Config Defaults Hardened:** All config reads now use explicit fallback defaults. Previously, deleted or missing keys would silently produce `false`/`0` — now the intended default is always applied even on a stripped config file.
- **Database Transaction Safety:** `removePlayerData()` now uses transactions to ensure all-or-nothing deletion. Connection errors during cleanup are logged but don't partially corrupt data.
- **Network Sync Idempotency:** Cross-server vanish sync (Redis) now ignores duplicate messages to prevent visibility state divergence if network flakiness causes message replays.

### Fixed
- **Folia Crash on Startup:** Folia 1.21.11 renamed the internal detection class used by the scheduler bridge, causing the plugin to load `BukkitSchedulerBridge` instead of `FoliaSchedulerBridge`. Added `Bukkit.getName()` as a fallback detection method. Additionally, Folia forbids `ScoreboardManager.registerNewTeam()` on the startup thread — team setup is now deferred to the global region scheduler, and `vanishTeam` usages are null-guarded for the brief window before it completes.
- **Action Bar Warning Overwritten:** Warning messages (e.g., "Action Blocked") shown in the action bar were immediately erased by the vanish status bar on the next scheduler tick. Warnings now display for their full intended duration before the status bar resumes.
- **`prevent-potion-effects` Wrong Default:** This setting defaulted to `true` in code, silently blocking all potion effects (including healing potions thrown by staff) on servers where the key was missing from `config.yml`. Corrected to `false`.
- **SQL Acknowledgements Not Persisted:** The `vpp_acknowledgements` table was missing from the MySQL/PostgreSQL schema. Persistent acknowledgements (ProtocolLib missing warning, config migration reports) were silently ignored for SQL storage users — they are now stored and respected correctly.
- **SQL `removePlayerData` Left Stale Acknowledgements:** Removing a player's data via SQL did not delete their acknowledgement rows. Stale entries could suppress future notifications for that UUID. Now cleared along with rules and level data in a single transaction.
- **SQL `getRules` Returned Strings Instead of Booleans:** `getRules()` returned raw SQL text values (`"true"`, `"false"`) instead of `Boolean` objects, breaking any code comparing rule values by type. Values are now parsed to `Boolean` before being returned.
- **PostgreSQL `addAcknowledgement()` Syntax Error:** PostgreSQL `ON CONFLICT` clause was incomplete, missing the constraint columns. Now correctly uses `ON CONFLICT (uuid, notification_id) DO NOTHING`.
- **Redis Subscriber Thread Leak:** The Redis subscriber thread was never gracefully shut down on plugin reload, causing lingering connections and resource exhaustion. Now properly interrupts the thread with timeout and closes Jedis resources.
- **Folia Visibility Sync Thread Safety:** Visibility sync task could cause `ConcurrentModificationException` in Folia's multi-region environment. Now uses immutable snapshots for safe iteration.
- **SQL Schema Migration Idempotency:** Calling `init()` multiple times (e.g., on reload) would fail with primary key violations. Now idempotent and safe to call repeatedly.
- **Database Error Visibility:** Silent database failures provided no feedback to admins. Connection errors are now logged to console and notified to staff in-game.
- **DiscordSRV Advancement Leak:** Vanished players completing advancements no longer trigger Discord announcements. Suppressed via `AchievementMessagePreProcessEvent` as a safety net in addition to DiscordSRV's native vanish check.
- **DiscordSRV Death Leak:** Vanished players dying no longer trigger Discord death announcements. Suppressed via `DeathMessagePreProcessEvent` as a safety net.

## [1.1.5] - 2026-03-28

### Added
- **Spectator Quick-Switch:** Vanished players with `vanishpp.spectator` can double-tap Shift to toggle Spectator mode instantly. Double-tap again to return to the previous gamemode. Unvanishing while in Spectator forces the player back automatically (bypassed by `vanishpp.spectator.bypass`).
- **`spectator_gamemode` VRule:** New per-player rule to enable or disable the Spectator quick-switch. Default: `true`. Configurable globally under `vanish-gamemodes.enabled`.

### Changed
- **Spectator Mode Feedback:** The action bar notification shown when entering or exiting Spectator mode is now displayed for 3 seconds and is no longer immediately overwritten by the vanish status indicator.
- **Unknown Command on Permission Denied:** Players without permission to use any Vanish++ command now receive a vanilla-style "Unknown command" response instead of a permission-denied message, preventing server staff plugin discovery.

### Fixed
- **Mob Despawning Near Vanished Players:** Mobs no longer despawn when chunks are reloaded near a vanished player. The previous `setAffectsSpawning(false)` call incorrectly caused the server to ignore vanished players for mob lifecycle calculations. Pressure plate suppression is now handled exclusively by the `CAN_TRIGGER_PHYSICAL` rule, which was already in place.
- **Mobs Not Attacking Non-Vanished Players:** Removed `MobAiManager`, which replaced the vanilla `LookAtPlayerGoal` for all mobs globally. The Paper `MobGoals` API used to inject the custom goal was causing mob attack AI to break for all players. Attack prevention for vanished players is now handled entirely through `EntityTargetEvent`.
- **`can_throw` Rule Had No Effect:** Throwing projectiles (snowballs, eggs, ender pearls, potions, bows, crossbows) while `can_throw` was enabled was still blocked because `PlayerInteractEvent` cancelled the right-click before `ProjectileLaunchEvent` could fire. The interact handler now permits throwable items through when `can_throw` is enabled, even if `can_interact` is disabled.
- **Spawn Eggs Always Blocked:** Spawn eggs were blocked unconditionally regardless of the `can_throw` rule state. They now respect the rule correctly.
- **Periodic Mob Pathfinding Interruption:** The background sync task was calling `stopPathfinding()` on all nearby mobs every 0.5 seconds. This caused mobs to appear passive and disrupted vanilla mob behaviour for all players. Mob targeting is now handled reactively via `EntityTargetEvent` only.

## [1.1.4] - 2026-03-18

### Added
- **`can_throw` VRule:** New personal rule controlling whether vanished players can throw items (eggs, snowballs, ender pearls, potions, bows, crossbows). Default: `false`. Fully integrated with interactive chat buttons (`[Allow 1m]`, `[Allow permanently]`, `[Hide notifications]`).
- **Staff Glow Indicator:** Vanished players now render with a glowing outline for staff with `vanishpp.see`. Uses packet-level metadata injection — non-staff never see it. Enabled by default (`vanish-appearance.staff-glow: true`).
- **Vanish State Resync Engine:** New `resyncVanishEffects()` system that reapplies all vanish state (team, prefix, metadata, fly, night vision, collision, mob targeting, visibility, glow) without touching storage. Triggered automatically on respawn, world change, and gamemode change.
- **Respawn Handler:** Vanish state (fly, invisibility, glow, collision) is now fully restored after death and respawn.
- **World Change Handler:** Nether/End portal transitions no longer break vanish state.
- **Gamemode Change Handler:** Changing gamemode (e.g., `/gamemode survival`) while vanished no longer disables flight.
- **[Unvanish] Button:** All blocked-action messages now include a convenient `[Unvanish]` button alongside `[Allow 1m]`, `[Allow permanently]`, and `[Hide notifications]`.
- **Fast Sync Loop:** Heartbeat task now runs every 10 ticks with visibility fix, team/prefix reapply, glow metadata resend, and mob targeting — ensuring all vanish features stay in sync continuously.
- **Explicit Glow Metadata Packets:** Staff glow is now sent via direct ProtocolLib `ENTITY_METADATA` packets rather than relying on entity respawn metadata, ensuring the glow appears instantly.
- **Multi-Stage Join Prefix:** Tab prefix is now reapplied at 2, 20, and 60 ticks after join — catches TAB plugin async overrides at different pipeline stages.
- **Snapshot Silent Chests:** Barrels and containers are now opened as inventory snapshots (copy of the real inventory). Changes sync back on close. This eliminates `Container.startOpen()` entirely, preventing animation and sound at the source.
- **Reload Resync:** `/vreload` now refreshes team prefix and resyncs all online vanished players' effects.
- **Setup Advisor (Config Sanity Checker):** On startup, Vanish++ now scans the active configuration and warns if:
    - `hooks.simple-voice-chat.enabled` is `true` but SimpleVoiceChat is not installed.
    - `hooks.essentials.simulate-join-leave` is `true` but EssentialsX is not installed.
    - Any message string contains a PlaceholderAPI placeholder (`%token%`) but PlaceholderAPI is not installed.
    - Warnings are printed to the console **and** shown in-chat to all players with `vanishpp.see` on their next login, making it easy to spot setup issues without reading logs.
- **Comprehensive Automated Test Suite:** 143 unit tests across 6 test classes covering every feature — commands, event listeners, storage, permissions, rules, and integration scenarios. All tests pass on clean build.
- **Full Localization (i18n):** Complete multi-language support.
    - All messages and system reports moved to `lang/en.yml`.
    - Automatic fallback system for missing keys.
    - Simplified `config.yml` with a new `language` toggle.
- **Rich Text Support:** Integrated **MiniMessage** for modern, easy-to-read chat formatting using tags (e.g., `<red>`, `<bold>`, `<click>`).
- **PlaceholderAPI Integration:** Full support for dynamic placeholders in all plugin messages and the Action Bar.
- **Folia Support:** Rewritten scheduler and event handling to support Folia's multi-threaded region architecture.
- **Config Reload:** Added `/vreload` command to apply configuration and language changes instantly without server restarts.
- **Interactive Reports:** Professional clickable components in all command outputs.
- **Titan Stealth Engine:** Absolute packet-level invisibility for vanished administrators. The server now acts as if the vanished player does not exist in the network data.
    - **Tab List & Info Filtering:** Blocked `PLAYER_INFO` and `PLAYER_INFO_UPDATE` packets to prevent any tab list flicker or presence detection.
    - **Ghost-Proof Spawning:** Intercepted `SPAWN_ENTITY` and `NAMED_ENTITY_SPAWN` to ensure vanished players are never spawned on unauthorized clients.
    - **Absolute Metadata & Update Blocking:** High-priority interceptors for `ENTITY_METADATA`, `ENTITY_EQUIPMENT`, `ANIMATION`, `ENTITY_EFFECT`, `ENTITY_STATUS`, and `ENTITY_SOUND_EFFECT` to ensure zero data leakage.
    - **Movement & Velocity Filtering:** Blocked `ENTITY_VELOCITY`, `REL_ENTITY_MOVE`, `ENTITY_LOOK`, `ENTITY_TELEPORT`, and `ENTITY_HEAD_ROTATION` to eliminate coordinate-level leaks.
    - **Action Scrubber:** Intercepted `COLLECT` (item pickups) and `SET_PASSENGERS` (mounting) to scrub vanished names even when they are not the primary entity.
    - **Team Scrubbing:** Intercepted `SCOREBOARD_TEAM` to remove vanished names from any raw team packets sent to non-staff.
- **Plugin Hiding:** "Vanishpp" is now hidden from `/plugins` (or `/pl`) for non-OPs. Administrators see a filtered list with a delayed interactive notification to temporarily unhide or acknowledge the feature.
- **Strict Command Permissions:** All commands now enforce strict permissions in `plugin.yml`. Unauthorized players cannot see commands in Tab-Complete.
- **Config Logic:** `vanishMessage`, `unvanishMessage`, `fakeJoinMessage`, and `fakeQuitMessage` logic updated. Setting these to `"false"`, `"none"`, or leaving them empty in `config.yml` now properly disables the message.
- **Persistence:** Acknowledging the plugin hiding warning now saves the preference to `data.yml` specifically for the current version.

### Changed
- **Silent Chest Architecture:** Replaced the spectator-mode workaround with a snapshot inventory system. Vanished players now open a copy of the container, and edits sync back on close — no animation, no sound, full item interaction.
- **Throwable Blocking:** Throwables (eggs, bows, ender pearls, etc.) are now governed by the `can_throw` VRule instead of being unconditionally blocked. Players can toggle this rule like any other.
- **Spawn Egg Messages:** Spawn eggs now use the standard `sendRuleDeny` system with `can_throw`, providing interactive buttons instead of a static message.
- **Sound Suppression:** Silent chest sound listener now covers both `NAMED_SOUND_EFFECT` and `CUSTOM_SOUND_EFFECT` packets with robust multi-offset coordinate detection.
- **Config Structure:** Significant cleanup of `config.yml`. Legacy message blocks removed in favor of `lang/*.yml`.
- **Performance:** Optimized visibility checks and metadata handling for better server performance.

### Fixed
- **DiscordSRV Join/Quit Suppression:** DiscordSRV now fully suppresses join and quit announcements on Discord for players who rejoin with persisted vanish state. Previously, only chat suppression worked — Discord join messages leaked through.
- **Barrel/Shulker Silent Opening:** Opening barrels and shulker boxes while vanished no longer leaks the open/close animation or sound to nearby players. Previously, the `Container.startOpen()` call triggered both.
- **Join Prefix Delay:** The vanish tab prefix (`[V]`) now appears within ~100ms of joining instead of taking 3+ seconds. Multi-stage reapplication handles TAB plugin async overrides.
- **Throwable Items Leaked Position:** Throwing eggs, snowballs, ender pearls, and shooting bows while vanished created visible projectile entities that revealed the player's position. Now blocked by default via the `can_throw` rule.
- **Spawn Egg Rule Bypass:** The `CAN_INTERACT` rule had no effect on spawn eggs due to incorrect check ordering. Spawn eggs are now properly governed by `can_throw`.
- **Vanish State Lost on Respawn:** Dying and respawning while vanished caused loss of fly, invisibility, glow, collision settings, and night vision.
- **Vanish State Lost on World Change:** Entering nether/end portals broke vanish state (visibility, fly, glow, prefix).
- **Flight Lost on Gamemode Change:** Running `/gamemode survival` while vanished disabled fly mode permanently until re-vanishing.
- **Reload Didn't Resync:** `/vreload` previously only reloaded config files without resyncing active vanish effects for online players.
- **Mob Targeting on Vanish:** Mobs that had already acquired a player as their target before `/vanish` was used would continue attacking. Fixed by explicitly clearing all matching mob targets within 64 blocks the moment a player vanishes.
- **Console Staff Notification:** Console was silently excluded from vanish/unvanish staff notifications. It now receives the same message as staff players with `vanishpp.see`.
- **Fly Mode Logic:** Improved flight persistence on unvanish when configured.
- **Dependency Resolution:** Fixed an issue where the ProtocolLib dependency was not correctly detected on first install.

## [1.1.3] - 2026-02-02

### Added
- **No-Delay Notifications:** Completely removed the 60-second cooldown for rule notification alerts. Players now receive immediate feedback every time an action is blocked while vanished.
- **Enhanced Splash Protection:** Vanished players are now strictly immune to **Splash Potions** and **Lingering Potion Clouds**. They are automatically removed from the list of affected entities.
- **Titan God Mode:** Vanished players are now strictly invincible. They take no damage and are immune to all external potion effects (splash potions, mob effects).
- **Interactive Help System:** Added `/vhelp` and `/vhelp <command>`. A professional, clickable chat menu that explains every command, usage, aliases, and permissions.
- **Smart-Merge Migration (v2):** Completely overhauled the configuration update system. Future config changes now recursively copy all user-customized values (messages, rules, prefixes) into new versions without loss. NOTE: Critical fix applied to prevent data loss on update failure.
- **Join Notification Delay:** All join notifications (warnings, updates, migrations) now wait 250ms to ensure they appear at the bottom of the chat, visible above other plugin spam.
- **Acknowledgement System:** Migration reports now stay visible on join until specifically hidden via the new **[HIDE]** button.

### Changed
- **Unified Rules:** `/vpickup` and other individual toggles now strictly sync with the RuleManager engine.
- **Config Cleanup:** Removed redundant `data` section from `config.yml` default template to prevent user confusion (uses `data.yml` exclusively).
- **Downgraded Requirement:** Reverted target Minecraft version to **1.21.11** (Paper) and ProtocolLib **5.4.0** for broader compatibility.

### Fixed
- **Critical Migration Bug:** Fixed a logic error where the migration manager would overwrite the configuration file with a default template *before* saving the merged data, leading to reset settings if the save failed.
- **Prefix Leakage:** Strictly decoupled Tab prefixes from Nametag prefixes. Prefix text will no longer "leak" into Scoreboards or the Social Interaction menu.
- **Persistence Fix:** Fixed an issue where manual config edits were overwritten by the plugin's automatic data saving.

## [1.1.2] - 2026-01-22

## Fixed
- **Config Bug:** The config now affects if the fake join and leave messages display when vanishing.

## [1.1.1] - 2026-01-17

### Added
- **Smart Mob AI (True Sight Engine):**
    - Vanish++ now injects custom AI goals into server mobs. Mobs will physically ignore vanished players—they will not look at you, track you, or turn their heads, even if you stand directly in front of them.
    - This replaces the old "Invisibility Potion" workaround, allowing Staff to see each other's armor/skins clearly while remaining invisible to mobs.
- **Modrinth Update Checker:**
    - Added an asynchronous update checker. OPs (or those with `vanishpp.update`) will receive a notification on join if a newer version is available on Modrinth.
    - Settings added to `config.yml` to toggle this feature or restrict it to a specific list of players.
- **Data Separation (Config Fix):**
    - Created `data.yml`. Dynamic data (vanished players, ignored warnings, custom rules) is now stored here.
    - **Fix:** This prevents `config.yml` from being overwritten on server restart, allowing you to edit settings safely while the server is running.
- **Temporary Rules:**
    - The `/vrules` command now accepts a duration.
    - Example: `/vrules can_break_blocks true 60` will allow breaking blocks for 60 seconds, then automatically disable it.
- **Visual Feedback:**
    - Added Action Bar alerts ("✖ Action Blocked") when a player attempts a prohibited action, providing immediate feedback without spamming chat.
    - Added an **[ENABLE 1m]** button to chat warnings for quick temporary overrides.

### Fixed
- **ProtocolLib Crashes:** Fixed critical `NullPointerException` and `FieldAccessException` crashes on 1.21+ servers caused by malformed packets from other plugins.
- **PlaceholderAPI Integration:** Restored PAPI support. Placeholders like `%vanishpp_visible_online%` now work correctly in Scoreboards and Tablists.
- **TAB Plugin Compatibility:** Fixed a crash with the TAB plugin hook by switching to the correct API method for prefix management.

## [1.1.0] - 2026-01-03

### Added
- **Java 21 / MC 1.21 Support:** Full compatibility with the latest Minecraft versions.
- **Legacy Plugin Compatibility:** Vanished players now automatically have the standard Bukkit `"vanished"` metadata set.
- **Dependency Warning System:** Added a chat/title/sound warning for OP players on join if **ProtocolLib** is missing.
- **Ignore Warning Command:** Added `/vanishignore` to permanently silence the ProtocolLib warning.
- **Universal Command Targets:** `/vrules`, `/vpickup`, and `/vignore` now accept an optional target player.
- **Heartbeat Synchronization:** Force-refreshes visibility every second to handle permission changes instantly.
- **ProtocolLib Tab Scrubbing:** Vanished players are removed from Tab-Complete packets.
- **Dropping Rule:** Added `can_drop_items` rule (Default: false).
- **TAB Plugin Hook:** Native integration with NEZNAMY's TAB plugin to set prefixes without placeholders.

### Changed
- **Visibility Logic:** Removed the Vanilla Invisibility Potion effect. This ensures that **Staff with permission** can see the vanished player's armor and skin, while normal players still see nothing (handled via packet hiding).
- **Mob AI:** Mobs are prevented from targeting vanished players via event cancellation, though head tracking may occur visually due to the removal of the invisibility potion.

### Fixed
- **Mob Gazing:** Fixed mobs looking at vanished players.
- **Join Visibility Flash:** Moved join event priority to `LOWEST`.
- **Server List Hover:** Fixed a bug where vanished players appeared in the sample list.
- **Chat Confirmation Loop:** Fixed logic so confirmed messages don't re-trigger the blocker.
## [1.0.4] - 2025-12-25

### Added
- **ProtocolLib Integration:**
    - **Ghost View:** Staff members see vanished players in the TabList as **Spectators** (gray/italic).
    - **True Invisibility:** Packet-level hiding from Server List counts.
- **Plugin Hooks:** EssentialsX, Dynmap, PlaceholderAPI.
- **Per-Player Rules:** Added `/vrules` configuration.
- **Chat Confirmation:** Added `/vanishchat`.

### Fixed
- **Projectile Physics:** Switched to Paper's `ProjectileCollideEvent`. Arrows physically pass through vanished players.
- **Entity Collision:** Disabled collision via Scoreboard Teams.

## [1.0.3] - 2025-12-25

### Added
- **ProtocolLib Integration:**
    - **Ghost View:** Staff members with permission (`vanishpp.see`) now see vanished players in the TabList as **Spectators** (gray and italicized), distinguishing them from normal players.
    - **True Invisibility:** Packet-level handling ensures vanished players are completely hidden from the Server List player count.
- **Plugin Hooks:**
    - **EssentialsX:** Vanished players are now hidden from `/who`, `/list`, and `/online`.
    - **Dynmap:** Vanished players are automatically hidden from the web map.
    - **PlaceholderAPI:** Added `%vanishpp_is_vanished%` and `%vanishpp_vanished_count%` placeholders.
- **Per-Player Rules System:** Added `/vanishrules` (alias `/vrules`) to configure personal restrictions (breaking blocks, hitting entities, etc.).
- **Chat Confirmation:** Added `/vanishchat`. If strict chat rules are enabled, players must confirm messages before sending them to prevent accidental leaks.

### Fixed
- **Projectile Physics (Native Pass-Through):**
    - Switched to Paper's `ProjectileCollideEvent` for absolute stability.
    - Arrows, tridents, and snowballs now natively pass through vanished players without any "teleporting" hacks or visual glitches. It is now physically impossible to hit a vanished player with a projectile.
- **Entity Collision:** Vanished players can no longer push or be pushed by other entities (players, mobs, boats) via Scoreboard Team collision rules.
- **Data Persistence:** Player rules and settings now save correctly to `config.yml` (under `data`).

### Changed
- **Dependencies:** Added `ProtocolLib`, `PlaceholderAPI`, `Dynmap`, and `EssentialsX` as soft dependencies.

All notable changes to this project will be documented in this file.

## [1.0.2] - 2025-012-25

### Added
- **Per-Player Rules System:** Introduced the `/vanishrules` (alias `/vrules`) command. Vanished players can now granulary configure what they can and cannot do while vanished.
    - **Usage:** `/vrules <rule> [true|false]`
    - **Available Rules:**
        - `can_break_blocks` (Default: true): Allow/disallow breaking blocks.
        - `can_place_blocks` (Default: true): Allow/disallow placing blocks.
        - `can_hit_entities` (Default: false): Prevents hitting players or mobs to ensure absolute stealth.
        - `can_pickup_items` (Default: false): Toggles item pickup (Replaces the old toggle command).
        - `can_trigger_physical` (Default: false): Prevents triggering pressure plates, tripwires, farmland, and turtle eggs.
        - `can_interact` (Default: true): Allow/disallow opening chests, using buttons, levers, etc.
        - `can_chat` (Default: false): If disabled, chat messages require manual confirmation.
        - `mob_targeting` (Default: false): If enabled, mobs will attack you even while vanished.
- **Accidental Chat Prevention:** If the `can_chat` rule is disabled, attempting to chat will now block the message and prompt you to run `/vanishchat confirm` to send it.
- **Command Feedback:** Added clear, color-coded chat feedback for all command interactions.

### Fixed
- **Projectile Phasing (The "Matrix" Fix):** Completely overhauled how arrows and projectiles interact with vanished players.
    - Previously, arrows would bounce off or drop at the player's feet, revealing their location.
    - **Now:** Projectiles detect the vanished player, are momentarily removed, and instantly re-spawned on the other side of the player with the exact same velocity and shooter data. To outside observers, arrows now fly perfectly straight through vanished players as if they were truly ghosts.
- **Entity Collision:** Fixed an issue where vanished players could push or be pushed by other entities (players, boats, mobs). Collision is now strictly disabled via Scoreboard Teams logic.
- **Data Persistence:** Player rules and settings are now saved reliably in the `data` section of the configuration, ensuring settings persist across server restarts.

## [1.0.1] - 2025-06-10

### Added
- **Silent Chests:** Opening Chests, Shulker Boxes, and Barrels while vanished is now silent (no animation/sound) and lets you view the inventory without alerting others.
- **Night Vision:** Vanished players automatically get Night Vision.
- **Flight Mode:** Vanished players can now fly automatically, even in Survival.
- **Mob Stealth:** Mobs will no longer target vanished players.
- **No Hunger:** Vanished players no longer lose hunger.
- **Configuration:** Added `invisibility-features` section to `config.yml` to toggle these new features.

### Fixed
- **Arrow Phasing:** Arrows and projectiles now pass through/ignore vanished players, preventing the "floating arrow" glitch and ensuring stealth.
- **Silent Chest Animation:** Utilized a temporary spectator-mode switch to ensure chest lid animations do not trigger for other players.