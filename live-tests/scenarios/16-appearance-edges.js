'use strict';
// Edge cases of what staff see for vanished players (tab name and nametag), checked as the vanilla client draws them:
// - tab (PlayerTabOverlay#getNameForDisplay): the display name if one was sent, else team prefix + name + suffix;
// - nametag: team prefix + name + suffix.
// Each setting blank once, settings that share a spot together, and the viewer's own state (vanished, with the
// vanish sidebar) because that switches the viewer's scoreboard.

const RED = 'ltred';

/** What one bot's client draws for other players, from the raw team and player_info packets. */
function screen(t, bot) {
  const chat = require('prismarine-chat')(bot.registry);
  const text = c => (c == null || c === '' ? '' : chat.fromNotch(c).toString());
  const s = { teamOf: {}, prefix: {}, suffix: {}, color: {}, display: {}, displayRaw: {} };
  for (const [name, team] of Object.entries(bot.teams || {})) {
    s.prefix[name] = team.prefix ? team.prefix.toString() : '';
    s.suffix[name] = team.suffix ? team.suffix.toString() : '';
  }
  for (const [player, team] of Object.entries(bot.teamMap || {})) s.teamOf[player] = team.team;
  // Tab names sent before this listener existed (a bot that just joined). mineflayer fills in the plain name when
  // none was sent, so only a different text counts as a display name.
  for (const p of Object.values(bot.players || {})) {
    const d = p.displayName?.toString();
    if (d && d !== p.username) { s.display[p.uuid] = d; s.displayRaw[p.uuid] = p.displayName.json ?? null; }
  }
  const MODES = ['add', 'remove', 'change', 'join', 'leave'];
  t.listen(bot, 'teams', p => {
    const mode = typeof p.mode === 'number' ? MODES[p.mode] : p.mode;
    if (mode === 'add' || mode === 'change') {
      s.prefix[p.team] = text(p.prefix); s.suffix[p.team] = text(p.suffix); s.color[p.team] = p.formatting;
    }
    if (mode === 'add' || mode === 'join') for (const n of p.players || []) s.teamOf[n] = p.team;
    if (mode === 'leave') for (const n of p.players || []) if (s.teamOf[n] === p.team) delete s.teamOf[n];
    if (mode === 'remove') {
      for (const [n, team] of Object.entries(s.teamOf)) if (team === p.team) delete s.teamOf[n];
      delete s.prefix[p.team]; delete s.suffix[p.team];
    }
  });
  t.listen(bot, 'player_info', p => {
    if (!p.action?.update_display_name && !p.action?.add_player) return;
    for (const e of p.data || []) if ('displayName' in e || p.action?.update_display_name) {
      s.displayRaw[e.uuid] = e.displayName ?? null;
      s.display[e.uuid] = e.displayName == null ? null : text(e.displayName);
    }
  });
  s.nametag = name => {
    const team = s.teamOf[name];
    return team ? `${s.prefix[team] || ''}${name}${s.suffix[team] || ''}` : name;
  };
  s.tab = other => {
    const d = s.display[other.player?.uuid ?? other.uuid];
    return d != null ? d : s.nametag(other.username);
  };
  return s;
}

async function team(t, members, { prefix = 'R-', suffix, color = 'red' } = {}) {
  t.cmd(`team add ${RED}`);
  await t.ask(`team modify ${RED} color ${color}`, /Updated|nothing changed/i, 3000);
  await t.ask(`team modify ${RED} prefix "${prefix}"`, /prefix set|nothing changed/i, 3000);
  if (suffix) await t.ask(`team modify ${RED} suffix "${suffix}"`, /suffix set|nothing changed/i, 3000);
  for (const name of members) await t.ask(`team join ${RED} ${name}`, /Added .* to team|nothing changed/i, 3000);
}
const noTeam = t => t.cmd(`team remove ${RED}`);

/** Sets a vanish-appearance value and waits for the confirmation; returns a function that puts the default back. */
async function appearance(t, key, value) {
  const set = v => t.ask(`vconfig vanish-appearance ${key} ${v} --confirm`, new RegExp(`updated vanish-appearance\\.${key} to`), 5000);
  await set(value);
  return () => set(key === 'tab-prefix' ? '"&7[VANISHED] "' : '"&7[V] "');
}

module.exports = [
  {
    name: 'appearance: a vanished staff member (vanish sidebar on) still sees everyone\'s team prefixes in tab and above heads',
    async run(t) {
      const [v, n, s] = await t.bots(3);
      await t.op(s);
      const view = screen(t, s);
      await team(t, [v.username, n.username]);
      try {
        await t.until(() => view.nametag(n.username) === `R-${n.username}`, 3000, `control: staff see R-${n.username} (has ${view.nametag(n.username)})`);
        await t.vanish(v);
        await t.until(() => view.nametag(v.username).includes(`R-${v.username}`), 3000, `control: staff see R- on the vanished player (has ${view.nametag(v.username)})`);
        await t.vanish(s);
        await t.until(() => s.scoreboard?.sidebar?.name === 'vanishpp', 5000, 'control: the vanish sidebar shows');
        await t.wait(800);
        t.check(view.nametag(n.username) === `R-${n.username}`, `a visible teammate lost the team prefix for a vanished staff member: "${view.nametag(n.username)}"`);
        t.check(view.tab(n) === `R-${n.username}`, `tab lost the team prefix of a visible player for a vanished staff member: "${view.tab(n)}"`);
        t.check(view.nametag(v.username).includes(`R-${v.username}`), `the vanished player's nametag lost R- for a vanished staff member: "${view.nametag(v.username)}"`);
        t.check(view.tab(v).includes(`R-${v.username}`), `the vanished player's tab name lost R- for a vanished staff member: "${view.tab(v)}"`);
        // A tab-list objective (health or kills in tab) stays too, and follows score changes.
        // From the raw packets: mineflayer ignores score packets since 1.20.3 (they no longer carry an action).
        const scores = {}; let listObjective = s.scoreboard?.list?.name;
        t.listen(s, 'scoreboard_score', p => { (scores[p.scoreName] ||= {})[p.itemName] = p.value; });
        t.listen(s, 'reset_score', p => { if (p.objective_name) delete scores[p.objective_name]?.[p.entity_name]; else for (const o of Object.values(scores)) delete o[p.entity_name]; });
        t.listen(s, 'scoreboard_display_objective', p => { if (p.position === 0) listObjective = p.name; });
        const listScore = () => scores[listObjective]?.[n.username];
        t.cmd('scoreboard objectives add lthp dummy');
        t.cmd('scoreboard objectives setdisplay list lthp');
        t.cmd(`scoreboard players set ${n.username} lthp 7`);
        await t.until(() => listScore() === 7, 3000, `the tab-list score for a vanished staff member (has ${listScore()})`);
        t.cmd(`scoreboard players set ${n.username} lthp 9`);
        await t.until(() => listScore() === 9, 3000, `the tab-list score to follow a change (has ${listScore()})`);
        // A team change on the real board reaches the vanished staff member.
        await t.ask(`team modify ${RED} prefix "Q-"`, /prefix set/i, 3000);
        await t.until(() => view.nametag(n.username) === `Q-${n.username}`, 3000, `a team prefix change to reach a vanished staff member (has "${view.nametag(n.username)}")`);
        await t.vanish(s, false);
        await t.until(() => view.nametag(n.username) === `Q-${n.username}` && listScore() === 9, 3000,
          `team and tab score after the staff member unvanishes: "${view.nametag(n.username)}", ${listScore()}`);
      } finally {
        t.cmd('scoreboard objectives remove lthp');
        if (await t.isVanished(s)) await t.vanish(s, false);
        if (await t.isVanished(v)) await t.vanish(v, false);
        noTeam(t);
      }
    },
  },
  {
    name: 'appearance: nametag-prefix blank: no [V] above the head, the team prefix stays; tab still gets [VANISHED]',
    async run(t) {
      const [v, s] = await t.bots(2);
      await t.op(s);
      const view = screen(t, s);
      await team(t, [v.username]);
      const restore = await appearance(t, 'nametag-prefix', '""');
      try {
        await t.vanish(v);
        await t.until(() => /^\[VANISHED\] ?R-/.test(view.tab(v)), 3000, `tab to show "[VANISHED] R-${v.username}" (has "${view.tab(v)}")`);
        await t.wait(500);
        t.check(view.nametag(v.username) === `R-${v.username}`, `nametag with blank nametag-prefix: "${view.nametag(v.username)}"`);
        await t.vanish(v, false);
        await t.until(() => view.tab(v) === `R-${v.username}`, 3000, `tab after unvanishing: "${view.tab(v)}"`);
      } finally { await restore(); noTeam(t); }
    },
  },
  {
    name: 'appearance: both prefixes blank: staff see exactly the real team name in tab and above the head',
    async run(t) {
      const [v, s] = await t.bots(2);
      await t.op(s);
      const view = screen(t, s);
      await team(t, [v.username]);
      const r1 = await appearance(t, 'nametag-prefix', '""');
      const r2 = await appearance(t, 'tab-prefix', '""');
      try {
        await t.vanish(v);
        await t.wait(800);
        t.check(view.nametag(v.username) === `R-${v.username}`, `nametag: "${view.nametag(v.username)}"`);
        t.check(view.tab(v) === `R-${v.username}`, `tab: "${view.tab(v)}"`);
        await t.vanish(v, false);
        await t.wait(500);
        t.check(view.tab(v) === `R-${v.username}` && view.nametag(v.username) === `R-${v.username}`, `after unvanishing: tab "${view.tab(v)}", nametag "${view.nametag(v.username)}"`);
      } finally { await r1(); await r2(); noTeam(t); }
    },
  },
  {
    name: 'appearance: the team suffix and color stay in tab, with tab-prefix set and blank',
    async run(t) {
      const [v, s] = await t.bots(2);
      await t.op(s);
      const view = screen(t, s);
      const id = v.player.uuid;
      await team(t, [v.username], { suffix: '-S' });
      const colorOfName = () => JSON.stringify(view.displayRaw[id] ?? null).includes('red');
      try {
        await t.vanish(v);
        await t.until(() => view.tab(v) === `[VANISHED] R-${v.username}-S`, 3000, `tab with suffix: "${view.tab(v)}"`);
        t.check(colorOfName(), `the team color is missing from the tab name: ${JSON.stringify(view.displayRaw[id])}`);
        const restore = await appearance(t, 'tab-prefix', '""');
        try {
          await t.until(() => view.tab(v) === `R-${v.username}-S`, 3000, `tab with suffix, blank tab-prefix: "${view.tab(v)}"`);
          t.check(view.displayRaw[id] == null || colorOfName(), `the team color is missing from the tab name: ${JSON.stringify(view.displayRaw[id])}`);
        } finally { await restore(); }
      } finally { if (await t.isVanished(v)) await t.vanish(v, false); noTeam(t); }
    },
  },
  {
    name: 'appearance: tab-prefix with only a color code ("&7") shows no prefix text in tab',
    async run(t) {
      const [v, s] = await t.bots(2);
      await t.op(s);
      const view = screen(t, s);
      await team(t, [v.username]);
      const restore = await appearance(t, 'tab-prefix', '"&7"');
      try {
        await t.vanish(v);
        await t.wait(800);
        t.check(view.tab(v) === `R-${v.username}`, `tab: "${view.tab(v)}"`);
      } finally { if (await t.isVanished(v)) await t.vanish(v, false); await restore(); noTeam(t); }
    },
  },
  {
    name: 'appearance: with tab-prefix blank, a team prefix change or leaving the team while vanished shows in tab',
    async run(t) {
      const [v, s] = await t.bots(2);
      await t.op(s);
      const view = screen(t, s);
      await team(t, [v.username]);
      const restore = await appearance(t, 'tab-prefix', '""');
      try {
        await t.vanish(v);
        await t.until(() => view.tab(v) === `R-${v.username}`, 3000, `control: tab "${view.tab(v)}"`);
        await t.ask(`team modify ${RED} prefix "Q-"`, /prefix set/i, 3000);
        await t.until(() => view.tab(v) === `Q-${v.username}`, 3000, `tab to follow the prefix change (has "${view.tab(v)}")`);
        await t.ask(`team leave ${v.username}`, /Removed .* from any team/i, 3000);
        await t.until(() => view.tab(v) === v.username, 3000, `tab to show the plain name after leaving the team (has "${view.tab(v)}")`);
        t.check(!/\[V/.test(view.tab(v)), `tab shows a [V] prefix: "${view.tab(v)}"`);
        await t.vanish(v, false);
        await t.until(() => view.tab(v) === v.username && view.nametag(v.username) === v.username, 3000,
          `plain name after unvanishing: tab "${view.tab(v)}", nametag "${view.nametag(v.username)}"`);
      } finally { await restore(); noTeam(t); }
    },
  },
  {
    name: 'appearance: staff who join after the player vanished see the same tab name and nametag',
    async run(t) {
      let [v, s] = await t.bots(2);
      await t.op(s);
      await team(t, [v.username]);
      try {
        await t.vanish(v);
        s = await t.rejoin(s);
        const view = screen(t, s);
        await t.until(() => view.tab(v) === `[VANISHED] R-${v.username}`, 4000, `tab for staff who joined later: "${view.tab(v)}"`);
        await t.until(() => /\[V\] ?R-/.test(view.nametag(v.username)), 3000, `nametag for staff who joined later: "${view.nametag(v.username)}"`);
        await t.vanish(v, false);
        await t.until(() => view.tab(v) === `R-${v.username}` && view.nametag(v.username) === `R-${v.username}`, 3000,
          `after unvanishing: tab "${view.tab(v)}", nametag "${view.nametag(v.username)}"`);
      } finally { if (await t.isVanished(v)) await t.vanish(v, false); noTeam(t); }
    },
  },
  {
    name: 'appearance: a vanished player sees their own team prefix in their own tab entry',
    async run(t) {
      const [v] = await t.bots(1);
      await t.op(v);
      const view = screen(t, v);
      await team(t, [v.username]);
      try {
        await t.vanish(v);
        await t.wait(800);
        t.check(view.tab(v).includes(`R-${v.username}`), `own tab entry lost the team prefix: "${view.tab(v)}"`);
        await t.vanish(v, false);
        await t.until(() => view.tab(v) === `R-${v.username}`, 3000, `own tab entry after unvanishing: "${view.tab(v)}"`);
      } finally { if (await t.isVanished(v)) await t.vanish(v, false); noTeam(t); }
    },
  },
];
