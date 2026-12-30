# Vanish++
<div align="center">

## 👻 The Absolute Standard for Modern Admin Stealth.

**Stop getting caught. Start watching.**

</div>

---

Are you tired of "vanish" plugins that leave traces? Players tab-completing your name? Arrows bouncing off your invisible body? Mobs looking strangely at "empty" air?

**Vanish++** renders other vanish plugins obsolete. Built for modern **Paper**, **Folia**, **Purpur**, **Spigot**, and **Bukkit** servers, it uses advanced packet interception, native physics manipulation, and deep API hooks to ensure you are **mathematically undetectable**.

It works perfectly out of the box with zero configuration required, but offers granular control for those who need it.

---

## 🚀 Why Vanish++ is Unrivaled

<details>
<summary><b>🛡️ The "Matrix" Physics Engine (True Intangibility)</b></summary>
<br>

Most plugins just hide you visually. **Vanish++ removes you physically.**

*   **Titan God Mode:** While vanished, you are strictly invincible. You take no damage, are immune to all potion effects, and cannot burn. You are a spectator in survival mode.
*   **Smart Mob AI (True Sight):** New targeting of vanished players is cancelled via `EntityTargetEvent`. Mobs already targeting you are detached through a bounded queue over subsequent ticks. A separate Paper Mob Goal replaces vanilla look-at-player behavior so mobs do not stare at vanished players. (Paper/Purpur/Folia; requires Paper's Mob Goal API.)
*   **Projectile Pass-Through:** We don't use "teleport hacks." Using native Paper events, arrows, tridents, and snowballs fly **physically through** your body. It is impossible to hit a vanished player.
*   **Zero Collision:** You cannot push players, mobs, or boats, and they cannot push you. You are a ghost.
*   **No Physical Triggers:** You can walk over Turtle Eggs, Crops, Pressure Plates, Tripwires, and Sculk Sensors without triggering a single vibration or block update.
*   **Raid Prevention:** You won't trigger Bad Omen raids while watching a village.

</details>

<details>
<summary><b>📶 Deep Protocol Invisibility (Packet-Level Hiding)</b></summary>
<br>

We hook directly into the server protocol to scrub your existence from clients. *(Requires ProtocolLib or PacketEvents)*

*   **Nuclear Tab-Completion Scrubbing:** If a normal player tries to Tab-Complete your name in Chat, Vanilla Commands, or Plugin Commands, **you are not there**. Your name is stripped from the packet sent to the client.
*   **Server List Hiding:** The player count in the multiplayer server list is mathematically adjusted. If you are the only one online, the server says "0/20".
*   **Ghost View for Staff:** While normal players see nothing, Staff (with permission) see vanished players in the Tab List as **Gray, Italicized Spectators**, making it easy to coordinate.
*   **Optional: Stay in Tab:** Want vanished players to still show up in the Tab List? Set `vanish-effects.hide-from-tab-list: false`. Everyone keeps seeing their normal name and team prefix in tab, while the body stays hidden.
*   **Staff Glow Indicator:** Vanished players render with a glowing outline for staff — a clear visual indicator injected at the packet level. Non-staff never see it. Configurable via `vanish-appearance.staff-glow`.
*   **Dynmap & EssentialsX Hooks:** Automatically hides you from dynamic web maps and `/who`, `/list`, or `/online` commands.

</details>

<details>
<summary><b>👁️ Immersion & Compatibility</b></summary>
<br>

*   **Native Language Fake Messages:** When you vanish, the fake "Player left the game" message isn't just text—it uses the **server's native translation packet**. This means a German player sees the message in German, and a US player sees it in English. It is indistinguishable from a real disconnect.
*   **Native TAB Plugin Support:** If you use **TAB (by NEZNAMY)**, Vanish++ hooks directly into it to display your vanish prefix automatically. No manual Placeholder configuration required.
*   **Legacy Plugin Support:** Even without specific hooks, Vanish++ sets standard Bukkit Metadata (`"vanished"`). This means plugins like **CMI**, **TAB**, or custom skripts automatically respect your vanished status.
*   **Silent Chests:** Open Chests, Shulker Boxes, Barrels, and Ender Chests silently. The container opens directly against the real inventory — no animation, no sound, no item duplication.
*   **DiscordSRV Integration:** Registers as a native vanish hook in DiscordSRV. Join, quit, advancement, and death announcements are all suppressed on Discord — even if you reconnect while already vanished. Fake join/leave messages honour DiscordSRV's full embed, colour, avatar, and webhook configuration from `messages.yml`. Staff notifications appear in console and for players whose see permission and level authorize the subject.
*   **Simple Voice Chat Integration:** Filters proximity, group, and entity voice packets using visibility permissions and levels. Unauthorized players cannot hear vanished speakers; isolated staff can still talk to authorized seers.
*   **Lunar Client Team View:** If your server runs **Apollo**, vanished teammates disappear from Lunar Client's Team View for players who can't see them. Staff keep their markers. Works with any team plugin.
*   **Smart Item Pickup:** Toggle item pickup with `/vanishpickup`. Don't accidentally steal the diamonds you are watching a player mine.
*   **`/msg` / `/tell` Detection Prevention:** Non-staff can no longer `/msg` or `/tell` a vanished player — they receive a vanilla-style "player not found" error. `/r` uses EssentialsX's resolved recipient, or observed conversations for other messaging plugins. Conversations are tracked before vanishing and repeated replies remain protected. Unresolved replies from unsupported plugins pass; their hidden recipients cannot be guaranteed protected. `/me` from a vanished player is restricted to staff-only audience. Configurable message text.

</details>

<details>
<summary><b>🔧 Granular Control & Safety</b></summary>
<br>

*   **Spectator Quick-Switch:** Double-tap Shift while vanished to enter Spectator mode instantly. Double-tap again to return to your previous gamemode. Unvanishing forces you back automatically. Requires `vanishpp.spectator`. (`vanishpp.spectator.bypass` lets you stay in Spectator after unvanishing.)
*   **`/vspec` Quick-Spectate:** Instantly enter spectator mode locked to any player with `/vspec <player>`. Use `/vspec stop` to return to your previous location and gamemode. Requires `vanishpp.spec`.
*   **`/vfollow` Camera Tracking:** Lock your camera to silently follow any player with `/vfollow <player>`. A HUD indicator shows the active target. Stops automatically if the target disconnects. Requires `vanishpp.follow`.
*   **`/vhistory` Audit Log:** Vanish/unvanish history with timestamps and reasons, honoring the recording and retention settings. Offline names resolve from saved history. Requires `vanishpp.history`.
*   **`/vstats` Vanish Time Statistics:** View total vanish time, session count, and longest session per player. Requires `vanishpp.stats`.
*   **`/vadmin` Dashboard GUI:** In-game GUI overview of all vanished players, active rules, and quick actions. Requires `vanishpp.admin`.
*   **`/vincognito` Fake Name Mode:** Replace your display name and tab entry with a configurable fake name until disabled. Vanish refreshes preserve the alias; disabling restores the previous display identity. This changes displayed text, not the authenticated profile or skin. Requires `vanishpp.incognito`.
*   **`/vwand` Toggle Wand:** Grants a Blaze Rod vanish wand — right-click to toggle vanish state. Configurable in `config.yml`. Requires `vanishpp.wand`.
*   **`/vzone` No-Vanish Zones:** Define radius-based zones where vanishing/unvanishing is blocked or forced. Manage with `/vzone create|delete|list|reload`. Requires `vanishpp.zone`.
*   **`/vautovanish` Auto-Join Vanish:** Players opt into automatic vanish on join. Loaded before the initial join announcement and visibility setup. Persisted per UUID — survives restarts and server switches. Requires `vanishpp.autovanish`.
*   **Bulk Vanish:** `/vanish all` vanishes every eligible online player at once. `/vanish world <world>` targets all players in a specific world. Vanish reason tracking: `/vanish <player> [reason]` records a reason visible to staff via `/vhistory`.
*   **Bossbar Vanish Indicator:** Optional persistent bossbar shown to vanished players as a stealth reminder. Configurable colour, style, and text in `config.yml`.
*   **Live Config Editor (`/vconfig`):** Edit settings in `config.yml` (Messages, Rules, Boolean toggles) directly in-game. Command completion requires `vanishpp.config` and excludes database passwords, webhook authorization values, and webhook URLs. `/vack apply_proxy` requires the same permission to apply local settings network-wide; other acknowledgements keep their existing permissions. Proxy connection settings require a Paper restart.
*   **Interactive Help (`/vhelp`):** Forget the wiki. The plugin includes a clickable, interactive guide explaining every command and feature.
*   **Smart-Merge Migration:** Updates are stress-free. The plugin automatically detects old configs and migrates your custom messages/settings to the new version structure safely. Missing message keys are auto-written to `messages.yml` on load — upgrading never leaves a key undefined.
*   **Personal Rules System (`/vrules`):** Decide exactly what you want to do while vanished. Supports named presets — save, load, list, and delete rule configurations with `/vrules preset <save|load|list|delete> <name>`.
    *   *Want to break blocks?* Toggle it.
    *   *Want absolute peace?* Disable "Can Hit Entities".
    *   *Afraid of leaking info?* Enable "Chat Confirmation".
    *   *Need to drop items?* Enable "Can Drop Items".
*   **Vanish Scoreboard (`/vscoreboard`):** A fully configurable sidebar scoreboard shown automatically when you vanish. Displays world, TPS, player counts, real-time coordinates and direction, biome, ping, health, food, armor, time (24h or 12h, with optional AM/PM), and more. Coordinates refresh the instant you move via packet-level ProtocolLib or PacketEvents listening — no tick lag. Supports all built-in placeholders plus full PlaceholderAPI. Column separators (`|`) are auto-aligned regardless of label length. Configured in `scoreboards.yml`, reloads with `/vreload`.
*   **Heartbeat Synchronization:** Changed a permission in LuckPerms? Promoted someone via Console? The **Heartbeat Task** refreshes visuals instantly. No relogging required.
*   **Setup Advisor:** On every startup, the plugin scans the active config and warns you if a hook is enabled but its dependency is missing, or if a PlaceholderAPI placeholder is used without PlaceholderAPI installed. Warnings are printed to the console *and* shown in-chat to all staff with `vanishpp.see` — so you always know when your setup is incomplete.
*   **Dependency Warnings:** The plugin intelligently warns admins if both ProtocolLib and PacketEvents are missing, but allows you to silence these warnings permanently with `/vignore`.
*   **Accidental Chat Prevention:** If enabled, typing in chat blocks the message and asks you to confirm with `/vchat confirm`. Never leak your presence by accident again. Compatible with chat formatting plugins like LuckPerms Chat and HoverChat — their prefixes, hover text, and click events are preserved on both the seer-only relay and the confirmed send.
*   **Async Data Persistence:** State writes run asynchronously in acceptance order and are drained during clean shutdown. Completed writes survive restarts; failed reads never become authoritative unvanish decisions.
*   **Native Velocity Proxy Plugin:** The companion `vanishpp-velocity` plugin provides a dedicated real-time messaging channel between all Paper servers and Velocity. Vanish state, config changes, and `/vanishreload` propagate network-wide instantly. Timed rule expiry notifications are delivered to the server the player is currently on — no reconnect required. Enable `proxy.enabled` only on secured Velocity backends with the companion installed, then restart Paper. Upgrade both jars together. Standalone servers leave this disabled and do not register the proxy control channel.
*   **Database Connection Monitoring:** When database connectivity fails, staff are notified in-game so infrastructure issues don't go unnoticed. Includes graceful error handling and connection pooling.

</details>

<details>
<summary><b>🔌 Developer & Integration APIs</b></summary>
<br>

*   **Public VanishAPI:** A clean developer API (`VanishAPI`) exposes vanish state queries, vanish/unvanish calls, event hooks, and rule reads for third-party plugin integration. No internals required.
*   **LuckPerms Context Integration:** Registers a `vanished` context node in LuckPerms so permissions can be conditionally granted or revoked while a player is vanished.
*   **WorldGuard Region Flags:** Three WorldGuard feature flags: `vanishpp-force-vanish`, `vanishpp-deny-vanish`, and `vanishpp-deny-unvanish`. Set a flag to `allow` to activate it. Deny flags guard every local transition, including API calls.
*   **Webhook Support:** Configurable HTTP webhooks fire on vanish/unvanish events for external integrations — Discord bots, dashboards, audit systems, anything.
*   **Shift-Right-Click Invsee:** Shift-right-clicking a player while vanished opens their inventory via OpenInv or InvSee++ if installed, falling back to the built-in viewer. Permissions are granted for the duration and revoked on close. Can be disabled server-wide via `invisibility-features.invsee-shift-click: false` in `config.yml`.

</details>

---

## 📋 Commands

Most commands support an optional `[player]` argument, allowing admins to modify the state/rules of other staff members.

| Command | Alias | Description | Permission |
| :--- | :--- | :--- | :--- |
| `/vhelp [command]` | `/vanishhelp` | Interactive help menu & guide. | `no permission` |
| `/vanish [player] [reason]` | `/v`, `/sv` | Toggle vanish state. Supports `/vanish all` and `/vanish world <w>`. | `vanishpp.vanish` |
| `/vrules [player] <rule> [val] [seconds]` | `/vanishrules` | Configure physics/interaction rules. Supports presets. | `vanishpp.rules` |
| `/vconfig <key> [val]` | `/vanishconfig` | Edit config settings live. | `vanishpp.config` |
| `/vperms` | - | Manage permissions without a perm plugin. | `vanishpp.manageperms` |
| `/vlist` | `/vanishlist` | Interactive list of vanished players. Click a name to unvanish instantly. | `vanishpp.list` |
| `/vignore [player]` | `/vanishignore` | Toggle start-up warnings. | `vanishpp.ignorewarning` |
| `/vchat confirm` | `/vanishchat` | Confirm a chat message (if safety is on). | `vanishpp.chat` |
| `/vreload` | `/vanishreload` | Reload config and resync all vanish effects. | `vanishpp.reload` |
| `/vscoreboard` | `/vsb` | Toggle the vanish sidebar scoreboard. | `vanishpp.scoreboard` |
| `/vspec <player\|stop>` | - | Quick-spectate a player. `/vspec stop` to return. | `vanishpp.spec` |
| `/vfollow <player\|stop>` | - | Lock camera to silently follow a player. | `vanishpp.follow` |
| `/vhistory [player]` | - | View vanish/unvanish audit log. | `vanishpp.history` |
| `/vautovanish [player]` | - | Toggle auto-vanish on join for a player. | `vanishpp.autovanish` |
| `/vstats [player]` | - | View vanish time statistics. | `vanishpp.stats` |
| `/vadmin` | - | In-game dashboard GUI for vanish overview. | `vanishpp.admin` |
| `/vwand` | - | Give the vanish wand (Blaze Rod toggle item). | `vanishpp.wand` |
| `/vzone <create\|delete\|list\|reload>` | - | Manage no-vanish zones. | `vanishpp.zone` |
| `/vincognito [player] [fakename]` | - | Enable/disable fake name mode. | `vanishpp.incognito` |

---

## 🧩 Placeholders (PlaceholderAPI)

Only needed if you are building custom HUDs or Scoreboards. (TAB Plugin works automatically without these).

| Placeholder | Output Example | Description |
| :--- | :--- | :--- |
| `%vanishpp_is_vanished%` | `Yes` / `No` | Current status text. |
| `%vanishpp_is_vanished_bool%` | `true` / `false` | Boolean status for logic/conditions. |
| `%vanishpp_vanished_count%` | `3` | Number of online vanished players this viewer may see. |
| `%vanishpp_visible_online%` | `15` | Total players minus vanished players (Fake count). |
| `%vanishpp_prefix%` | `[VANISHED]` | Configured prefix (empty if visible). |
| `%vanishpp_pickup%` | `Enabled` | Current item pickup status. |
| `%vanishpp_vanished_list%` | `Notch, Herobrine` | Online vanished names this viewer may see; anonymous requests return an empty list. |
| `%vanishpp_visible_player_list%` | `Steve, Alex` | Comma-separated list of online non-vanished (visible) player names. |

---

## 🔒 Personal Rules (`/vrules`)

Customize your ghost experience. Default behavior can be tweaked per player.

*   `can_break_blocks` (Default: `false` - Cannot break blocks)
*   `can_place_blocks` (Default: `false` - Cannot place blocks)
*   `can_interact` (Default: `false` - Chests, Buttons)
*   `can_hit_entities` (Default: `false` - Prevents hitting players/mobs)
*   `can_pickup_items` (Default: `false` - Cannot pick up items)
*   `can_drop_items` (Default: `false` - Cannot drop items from inventory)
*   `can_chat` (Default: `false` - Requires confirmation to speak)
*   `can_trigger_physical` (Default: `false` - Pressure plates, crops, etc.)
*   `can_throw` (Default: `false` - Cannot throw items like eggs, snowballs, ender pearls, or shoot bows)
*   `mob_targeting` (Default: `false` - Mobs ignore you)
*   `spectator_gamemode` (Default: `true` - Double-tap Shift to toggle Spectator mode while vanished)
*   `show_notifications` (Default: `true` - Receive action-blocked warnings in chat)

---

## ⚙️ Compatibility & Requirements

Vanish++ is built for modern ecosystems.

### Supported Versions
| Minecraft Version      | Status               | Notes                                                              |
| :--------------------- | :------------------- | :----------------------------------------------------------------- |
| **26.2**              | ✅ Supported         | Tested on Paper 26.2 (2026 year-based versioning).                |
| **1.21 — 1.21.11**    | ✅ Supported         | Tested on Paper 1.21.11. Built against Paper 1.21 API.            |
| **1.20.6**            | ✅ Supported         | Minimum supported version.                                         |
| **1.20.5 and older**  | ❌ Unsupported       | Incompatible API changes. Use older Vanish++ versions.             |

### Supported Platforms
| Platform            | Status               | Notes                                                              |
| :------------------ | :------------------- | :----------------------------------------------------------------- |
| **Paper**           | ✅ Recommended       | Best performance. Required for full physics/projectile support.    |
| **Purpur**          | ✅ Supported         | Fully compatible (Paper fork).                                     |
| **Folia**           | ✅ Supported         | Entity work uses owning schedulers. Scoreboard-backed overlays and the info scoreboard are disabled; entity hiding and supported packet filtering remain active. |
| **Spigot**          | ⚠️ Compatible        | Works, but Paper-specific features (projectile passthrough) degrade. |
| **Bukkit**          | ⚠️ Compatible        | Same limitations as Spigot.                                        |

**Requirements:**
*   **Java 21**
*   **ProtocolLib 5.3.0+** or **PacketEvents 2.15.1+** (Highly Recommended for Stealth)

**Storage (Optional):**
*   **YAML** (Default) - File-based storage, built-in
*   **MySQL 5.7+** - Network database support
*   **PostgreSQL 12+** - Network database support
*   **Redis** (Optional) - For cross-server vanish state synchronization

Vanish state writes are ordered and drained before storage closes. Failed writes retry the latest accepted decision with backoff; superseded retries cannot overwrite newer toggles. A failed database read retains known hidden state and retries. Failed SQL initialization retains that provider for recovery rather than falling back to unrelated YAML; SQL stays unavailable until migration, deadline recovery, and acknowledgements have finished; a login with no safe cached state must reconnect after storage recovers. Reload keeps following, mob checks, bridge retries, and other feature timers running. Equipped armour is never removed when unvanishing.

Original gamemodes are saved with player data before plugin-entered spectator changes, so restoring them needs no database read. Temporary-rule deadlines and warning acknowledgements survive reconnects and restarts. A newer rule decision cancels an older expiry, including shared SQL changes. Automatic migration to an empty backend copies preferences, presets, history, statistics, rules, levels, acknowledgements, and vanish state in either direction. YAML reload reuses its existing file owner. Acknowledgements, preferences, presets and state mutations share the ordered worker with storage migration; the previous provider stays open until migration completes. History is copied from one stable snapshot, including rows with identical timestamps. SQL destination copies commit as one transaction, so an interrupted copy rolls back and retries without duplicated history. YAML migration writes every category, including history, to one temporary snapshot beside data.yml, then replaces data.yml with an atomic rename. A failed copy or destination write leaves the previous snapshot untouched. Failed deadline scans retain the previous schedules and retry; replaced timers are cancelled.

The Velocity companion persists vanish and explicit unvanish decisions in `state.yml`, including with default YAML storage. During bootstrap it imports unknown vanished players from backends without overriding known proxy decisions. Proxy state takes precedence over backend YAML on login. With `proxy.enabled`, joins remain hidden until a targeted state reply arrives; a five-second timeout requires reconnecting instead of revealing unknown state. Server switches wait up to five seconds for the source backend to settle its accepted toggle before the destination can query state. An unanswered transfer is denied, and new source-side toggles are held until confirmed detach or cancellation, including when the connection takes longer than ten seconds. Ordinary visible joins preserve spectator mode and flight. Queued local toggles are protected until the proxy acknowledges them; unacknowledged updates are retried and older revisions are ignored. Network configuration patches are saved to proxy `config.yml`. Override order is global defaults, `all`, matching comma-separated groups (alphabetical key order), then an exact server name; Velocity resolves these once. Redis subscriptions reconnect with backoff from 250 ms to 30 seconds and close their connection on shutdown. Shared SQL state is reconciled behind queued writes when a subscription recovers; unsettled local decisions are preserved. Shutdown attempts every final session save and closes resources even if one save fails, logging each failure.


**Optional Hooks:**
*   **TAB (NEZNAMY)** (Native Support)
*   PlaceholderAPI, Dynmap, EssentialsX, Simple Voice Chat, Apollo (Lunar Client), DiscordSRV, LuckPerms, WorldGuard, OpenInv / InvSee++

**Just drop the JAR in your plugins folder.** No complex setup required. It works securely out of the box.

---

<div align="center">

### 📄 License & Support

This project is open-source under the GNU GPL v3.
Report bugs via the **Issues** tab.

**[ Download Now ]**
*And become truly invisible.*

</div>

Local API transitions fire cancellable events before side effects. Authoritative proxy/Redis updates and persisted login restoration are not vetoable; post-events fire only when state changes. Flight grants require `vanishpp.fly`, built-in permissions authorize commands consistently, and rules-GUI edits recheck the others permission. Read-only invsee blocks cross-inventory collection and other target mutations. GUI redraws retain their sessions and display current values in either bundled language.

Webhook substitutions are JSON-escaped and `webhook.auth-header` supplies the Authorization header. Gameplay SQL reads use prepared snapshots, while refreshes and history retention run asynchronously. Mob targeting no longer performs an every-tick player-by-mob sweep. The configuration no longer advertises unimplemented anti-combat, rate-limit, timed-vanish, AFK, per-world-rule or staff-sound controls. See the README for master-switch behavior and Folia's scoreboard limitation.
