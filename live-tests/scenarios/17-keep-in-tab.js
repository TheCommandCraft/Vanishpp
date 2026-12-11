'use strict';
// vanish-effects.hide-from-tab-list: false (BramvanZijp). Vanished players stay in the tab list of players who can't
// see them, with their normal name and team; only their body is hidden. Default (true) is covered by 01-core.
const KEY = 'vanish-effects.hide-from-tab-list';

const playerEntity = (bot, name) => Object.values(bot.entities).find(e => e.type === 'player' && e.username === name);
const inTab = (bot, name) => Boolean(bot.players[name]?.listed);

async function keepInTab(t) { await t.config(KEY, false, true); }

module.exports = [
  {
    name: 'hide-from-tab-list false: a vanished player stays in tab while their body is hidden',
    async run(t) {
      const [v, o] = await t.bots(2);
      await keepInTab(t);
      await t.place(v, 0, 0); await t.place(o, 3, 0);
      await t.until(() => playerEntity(o, v.username) && inTab(o, v.username), 5000, 'control: observer sees the player and has them in tab');
      await t.vanish(v);
      await t.until(() => !playerEntity(o, v.username), 5000, 'vanished body to disappear for the observer');
      await t.until(() => inTab(o, v.username), 5000, 'vanished player to be back in the observer tab list');
      await t.wait(1500);
      t.check(inTab(o, v.username), 'the vanished player dropped out of tab again');
      t.check(!playerEntity(o, v.username), 'the vanished body came back for the observer');
      t.check(!String(o.players[v.username]?.displayName ?? '').includes('VANISHED'), 'a normal player sees the staff tab prefix');
      await t.vanish(v, false);
      await t.until(() => playerEntity(o, v.username) && inTab(o, v.username), 5000, 'player to reappear in the world and tab after unvanish');
    },
  },
  {
    name: 'hide-from-tab-list false: the kept tab entry goes away when the vanished player leaves, and comes back on rejoin',
    async run(t) {
      let [v, o] = await t.bots(2);
      await keepInTab(t);
      await t.vanish(v);
      await t.until(() => inTab(o, v.username), 5000, 'control: the vanished player is in the observer tab list');
      v = await t.rejoin(v);
      // the rejoined bot may be the same object; wait for the server to have it vanished again
      await t.until(async () => await t.isVanished(v), 5000, 'the player to rejoin vanished');
      await t.until(() => inTab(o, v.username), 5000, 'the rejoined vanished player to be in the observer tab list');
      t.check(!playerEntity(o, v.username), 'the rejoined vanished body is visible to the observer');
      v.quit();
      await t.until(() => !o.players[v.username], 5000, 'the kept entry to be removed when the vanished player left (no ghost in tab)');
      // it left vanished, so it would rejoin vanished: bring it back and unvanish it for the next tests
      const [back] = await t.bots(1);
      if (await t.isVanished(back)) await t.vanish(back, false);
    },
  },
  {
    name: 'hide-from-tab-list false: a player who joins later also has the vanished player in tab',
    async run(t) {
      let [v, o] = await t.bots(2);
      await keepInTab(t);
      await t.place(v, 0, 0);
      await t.vanish(v);
      o = await t.rejoin(o);
      await t.place(o, 3, 0);
      await t.until(() => inTab(o, v.username), 5000, 'the new observer to have the vanished player in tab');
      await t.wait(1500);
      t.check(!playerEntity(o, v.username), 'the new observer sees the vanished body');
    },
  },
  {
    name: 'hide-from-tab-list switched back to true removes the kept entries',
    async run(t) {
      const [v, o] = await t.bots(2);
      await keepInTab(t);
      await t.vanish(v);
      await t.until(() => inTab(o, v.username), 5000, 'control: the vanished player is in the observer tab list');
      await t.config(KEY, true, true);
      await t.until(() => !o.players[v.username], 5000, 'the vanished player to leave the observer player list once the option is back on');
    },
  },
  {
    name: 'hide-from-tab-list false: a team a vanished player joins still shows in tab for normal players',
    async run(t) {
      const [v, o] = await t.bots(2);
      await keepInTab(t);
      t.cmd('team add ltkeep');
      try {
        await t.ask('team modify ltkeep prefix "K-"', /prefix set|nothing changed/i, 3000);
        await t.vanish(v);
        await t.until(() => inTab(o, v.username), 5000, 'control: the vanished player is in the observer tab list');
        await t.ask(`team join ltkeep ${v.username}`, /Added .* to team/i, 3000);
        await t.until(() => o.teamMap?.[v.username]?.team === 'ltkeep', 5000, 'the observer client to have the vanished player on their team');
      } finally {
        t.cmd('team remove ltkeep');
      }
    },
  },
];
