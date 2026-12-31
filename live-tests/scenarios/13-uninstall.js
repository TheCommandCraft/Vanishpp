'use strict';
// Removing Vanish++ from a running server must leave every client exactly as it would be without Vanish++: no [V] or
// [VANISHED] left behind, the real team and tab name back, also for team changes made while hidden.
// 13: disabling the plugin (what plugin managers do first). Paper can't enable a disabled plugin instance again, so
//     the server restarts afterwards.
// 14: /reload, where a fresh Vanish++ comes back on a running server and must decorate players already online.

const { clientTeams } = require('./10-teams.js');
const RED = 'ltred', BLUE = 'ltblue';

/** Team red (prefix R-) with the player on it, a tab name set by another plugin, and the player vanished. */
async function vanishedOnTeam(t, v, staff, shown) {
  if (await t.isVanished(v)) await t.vanish(v, false); // still vanished from before a restart (the state is saved)
  t.cmd(`team add ${RED}`);
  t.cmd(`team add ${BLUE}`);
  await t.ask(`team modify ${RED} prefix "R-"`, /prefix set|nothing changed/i, 3000);
  await t.ask(`team join ${RED} ${v.username}`, /Added .* to team/i, 3000);
  await t.ask(`ltprobe listname ${v.username} &cCustom ${v.username}`, /LTPROBE listname/, 3000);
  await t.vanish(v);
  await t.until(() => staff.tagged(v.username) && /^\[VANISHED\] ?Custom /.test(shown()), 5000,
    `control: staff see [V] and [VANISHED] (team ${staff.teamOf[v.username]}, tab "${shown()}")`);
}

function cleanUp(t, v) {
  t.cmd(`team remove ${RED}`);
  t.cmd(`team remove ${BLUE}`);
  t.cmd(`ltprobe listname ${v.username} reset`);
}

const noErrors = (t, ...models) => {
  for (const [who, m] of models)
    t.check(m.errors.length === 0, `${who}'s client got team packets a real client cannot handle:\n      ${m.errors.join('\n      ')}`);
};

/**
 * /reload starts the packet library and Vanish++ again: names must stay hidden with it. `online: false` lets the players
 * leave before it and join after it, for a library that can't start again under connected players.
 */
const namesAfterReload = (hooked, plugins = {}, { online = true } = {}) => async t => {
  if (t.botsNeedVia) t.skip(`the bots need ViaVersion to join ${t.mc}, and ViaVersion kicks everyone on a reload`);
  await t.restartServer({ ...plugins, without: ['ViaVersion', 'ViaBackwards', ...(plugins.without || [])] });
  try {
    let [v, o] = await t.bots(2);
    t.cmd(`deop ${o.username}`); // an operator from an earlier test sees every name
    const suggested = async () => {
      const names = JSON.stringify(await o.tabComplete('/ltnames LtBot'));
      t.check(names.includes(`"${o.username}"`), `control: the visible player should always be suggested, got ${names}`);
      return names.includes(`"${v.username}"`);
    };
    t.check(await suggested(), 'control: the name should be suggested before vanishing');
    await t.vanish(v);
    t.check(!(await suggested()), 'control: the name should be hidden before the reload');
    const from = t.server.lines.length;
    if (!online) for (const bot of [v, o]) {
      const left = t.server.waitFor(new RegExp(`${bot.username} (left the game|lost connection)`), 10000);
      bot.quit();
      await left;
    }
    await t.ask('bukkit:reload confirm', /Reload complete/i, 60000);
    t.check(t.server.lines.slice(from).some(l => hooked.test(l)), `Vanish++ did not log ${hooked} after the reload`);
    if (!online) [v, o] = await t.bots(2);
    await t.until(async () => t.isVanished(v), 10000, 'the player to still be vanished after the reload');
    await t.wait(1000);
    t.check(!(await suggested()), 'the vanished name is suggested after the reload');
    t.check(!o.players[v.username], 'the vanished player is in the player list after the reload');
    await t.vanish(v, false);
    await t.until(suggested, 5000, 'the name to be suggested again after unvanishing');
  } finally {
    await t.restartServer(); // ViaVersion back for the following tests
    const [back] = await t.bots(1); // still vanished when the test stopped early
    if (await t.isVanished(back)) await t.vanish(back, false);
  }
};

module.exports = [
  {
    name: 'uninstall: disabling Vanish++ while a player is vanished leaves every client as it would be without it',
    timeout: 300000,
    async run(t) {
      const [v, s, n] = await t.bots(3);
      await t.op(s);
      const staff = clientTeams(t, s), normal = clientTeams(t, n);
      const shown = () => (s.players[v.username]?.displayName?.toString() ?? '');
      try {
        await vanishedOnTeam(t, v, staff, shown);
        await t.ask(`team join ${BLUE} ${v.username}`, /Added .* to team/i, 3000); // a change normal players don't learn yet
        await t.wait(500);
        t.check(normal.teamOf[v.username] === RED, `control: the normal client must not learn the team change yet (has ${normal.teamOf[v.username]})`);

        const line = await t.ask('ltprobe plugin disable Vanishpp', /LTPROBE plugin Vanishpp enabled=/, 10000);
        t.check(line.includes('enabled=false'), 'Vanish++ did not disable');
        await t.until(() => staff.teamOf[v.username] === BLUE && !staff.tagged(v.username) && shown() === `Custom ${v.username}`, 5000,
          `staff to see the real team and tab name after Vanish++ is gone (team ${staff.teamOf[v.username]}, tab "${shown()}")`);
        await t.until(() => normal.teamOf[v.username] === BLUE, 5000,
          `the normal client to get the team change made while hidden (has ${normal.teamOf[v.username]})`);
        noErrors(t, ['staff', staff], ['normal', normal]);
      } finally {
        cleanUp(t, v);
        await t.restartServer(); // brings Vanish++ back for the following tests
        const [back] = await t.bots(1); // still vanished: Vanish++ was off when the test could have shown them again
        if (await t.isVanished(back)) await t.vanish(back, false);
      }
    },
  },
  {
    name: 'reload: after /reload the new Vanish++ gives staff the prefixes back for players who stayed online',
    timeout: 300000,
    async run(t) {
      // ViaVersion kicks every player on a reload, so nobody would stay online: this test runs without it, which
      // only works where the bots join with the server's own version.
      if (t.botsNeedVia) t.skip(`the bots need ViaVersion to join ${t.mc}, and ViaVersion kicks everyone on a reload`);
      await t.restartServer({ without: ['ViaVersion', 'ViaBackwards'] });
      const [v, s] = await t.bots(2);
      await t.op(s);
      const staff = clientTeams(t, s);
      const shown = () => (s.players[v.username]?.displayName?.toString() ?? '');
      try {
        await vanishedOnTeam(t, v, staff, shown);
        await t.ask('bukkit:reload confirm', /Reload complete/i, 60000);
        await t.until(async () => t.isVanished(v), 10000, 'the player to still be vanished after the reload');
        await t.until(() => staff.tagged(v.username) && /^\[VANISHED\] ?Custom /.test(shown()), 10000,
          `staff to have [V] and [VANISHED] after the reload (team ${staff.teamOf[v.username]}, tab "${shown()}")`);
        await t.vanish(v, false);
        await t.until(() => staff.teamOf[v.username] === RED && shown() === `Custom ${v.username}`, 5000,
          `staff to see the real team and tab name after unvanishing (team ${staff.teamOf[v.username]}, tab "${shown()}")`);
        noErrors(t, ['staff', staff]);
      } finally {
        cleanUp(t, v);
        await t.restartServer(); // ViaVersion back for the following tests
      }
    },
  },
  {
    name: 'reload: after /reload a vanished name stays out of other plugins\' commands',
    timeout: 300000,
    run: namesAfterReload(/\[Vanishpp\] Hooked into ProtocolLib/),
  },
];
module.exports.namesAfterReload = namesAfterReload;
