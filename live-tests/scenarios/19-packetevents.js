'use strict';
// PacketEvents instead of ProtocolLib: the server restarts without ProtocolLib and with PacketEvents, every test about
// something Vanish++ does through a packet library runs again, and ProtocolLib comes back for later tests.
const path = require('path');
const PE_JAR = path.join(__dirname, '..', '.cache', 'packetevents-spigot-2.15.1.jar');
const tab = require('./12-tab-plugin.js');
const { namesAfterReload } = require('./13-uninstall.js');
const HOOKED = /\[Vanishpp\] Hooked into PacketEvents/;

/** What a staff member is told about a missing packet library when they join: the chat lines and the subtitle. */
async function staffWarning(t) {
  let [s] = await t.bots(1);
  await t.op(s);
  s = await t.rejoin(s);
  await t.wait(3000); // the join notices come in stages
  return { chat: s.chatLog.filter(m => /ProtocolLib|PacketEvents/i.test(m)).join(' | '), subtitle: s.subtitles.join(' | ') };
}

const again = ['01-core', '02-sleep-nightvision', '03-chests-pickup', '07-old-clients', '10-teams', '14-scoreboard', '16-appearance-edges', '17-keep-in-tab']
  .flatMap(file => require(`./${file}.js`));

/** The copied tests only count with PacketEvents in use. */
const withPacketEvents = test => ({
  ...test,
  guard: true, // the mutants patch the ProtocolLib code and the code both share, and are checked once, on the originals
  name: 'PacketEvents: ' + test.name,
  async run(t) {
    t.check(t.server.lines.slice(t.server.startedAt).some(l => HOOKED.test(l)), 'the server runs without PacketEvents');
    await test.run(t);
  },
});

module.exports = [
  {
    name: 'PacketEvents: the server restarts with PacketEvents and without ProtocolLib',
    setup: true,
    guard: true, // its control is the check that Vanish++ hooked into PacketEvents and not ProtocolLib
    timeout: 300000,
    async run(t) {
      await t.restartServer({ without: ['ProtocolLib'], extra: [PE_JAR] });
      const since = t.server.lines.slice(t.server.startedAt);
      t.check(since.some(l => HOOKED.test(l)), 'Vanish++ did not hook into PacketEvents');
      t.check(!since.some(l => /\[Vanishpp\] Hooked into ProtocolLib/.test(l)), 'ProtocolLib is still loaded');
    },
  },
  {
    name: 'PacketEvents: staff who join get no warning about a missing packet library',
    guard: true, // its control is the same check in 11-without-protocollib, which finds the warning
    async run(t) {
      const warning = await staffWarning(t);
      t.check(!warning.chat && !warning.subtitle, `staff were warned with PacketEvents installed: ${JSON.stringify(warning)}`);
    },
  },
  ...again.map(withPacketEvents),
  {
    // PacketEvents 2.15.1 itself fails to start again while players are online.
    name: 'PacketEvents: reload: after /reload a vanished name stays out of other plugins\' commands',
    guard: true, // like the copied tests
    timeout: 300000,
    run: namesAfterReload(HOOKED, { without: ['ProtocolLib'], extra: [PE_JAR] }, { online: false }),
  },
  {
    name: 'PacketEvents: the server restarts with PacketEvents and TAB',
    setup: true,
    guard: true,
    timeout: 300000,
    run: t => tab.startWithTab(t, { without: ['ProtocolLib'], extra: [PE_JAR] }),
  },
  ...tab.slice(1, -1).map(withPacketEvents).map(test => ({ ...test, run: async t => { tab.needsTab(t); await test.run(t); } })),
  {
    name: 'PacketEvents: with both installed Vanish++ uses ProtocolLib only',
    guard: true,
    timeout: 300000,
    async run(t) {
      await t.restartServer({ extra: [PE_JAR] });
      const since = t.server.lines.slice(t.server.startedAt);
      t.check(since.some(l => /\[Vanishpp\] Hooked into ProtocolLib/.test(l)), 'Vanish++ did not hook into ProtocolLib');
      t.check(since.some(l => /\[packetevents\] Enabling packetevents/.test(l)), 'control: PacketEvents is not running');
      t.check(!since.some(l => HOOKED.test(l)), 'Vanish++ hooked into PacketEvents too');
    },
  },
  {
    name: 'PacketEvents: the server restarts without PacketEvents',
    setup: true,
    guard: true,
    timeout: 300000,
    async run(t) {
      await t.restartServer();
    },
  },
];
module.exports.staffWarning = staffWarning;
