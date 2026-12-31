'use strict';
// Teams and tab names must work exactly the same without ProtocolLib: Vanish++ edits those packets itself. The server
// restarts without ProtocolLib, the team tests from 10-teams run again, and ProtocolLib comes back for later tests.

const teams = require('./10-teams.js');
const core = require('./01-core.js');
const { staffWarning } = require('./19-packetevents.js');

const restartedWithout = {
  name: 'without ProtocolLib: the server restarts without ProtocolLib',
  setup: true,
  guard: true, // its control is the check that ProtocolLib really is gone
  timeout: 300000,
  async run(t) {
    await t.restartServer({ without: ['ProtocolLib'] });
    const since = t.server.lines.slice(t.server.startedAt);
    t.check(!since.some(l => /\[Vanishpp\] Hooked into ProtocolLib/.test(l)), 'ProtocolLib is still loaded');
    t.check(since.some(l => /Vanish\+\+ .* enabled/.test(l)), 'Vanish++ did not start without ProtocolLib');
  },
};

const restoredWith = {
  name: 'without ProtocolLib: ProtocolLib is back for the rest of the run',
  setup: true,
  guard: true,
  timeout: 300000,
  async run(t) {
    await t.restartServer();
    const since = t.server.lines.slice(t.server.startedAt);
    t.check(since.some(l => /\[Vanishpp\] Hooked into ProtocolLib/.test(l)), 'ProtocolLib did not come back');
  },
};

module.exports = [
  restartedWithout,
  {
    name: 'without ProtocolLib: staff who join are told that ProtocolLib or PacketEvents is missing',
    guard: true, // its control is the same check with PacketEvents (19-packetevents), which finds no warning
    async run(t) {
      const warning = await staffWarning(t);
      t.check(/ProtocolLib or PacketEvents is NOT installed/.test(warning.chat), `the chat warning should name both, got "${warning.chat}"`);
      t.check(/ProtocolLib or PacketEvents Missing/.test(warning.subtitle), `the title should name both, got "${warning.subtitle}"`);
    },
  },
  // Hiding itself never needs a packet library; only name completion in other plugins' commands and the glow do.
  ...core.filter(test => !/tab-complete|glow/.test(test.name)).map(test => ({ ...test, guard: true, name: 'without ProtocolLib: ' + test.name })),
  // Same code path as with ProtocolLib, so the mutants are checked once, on the 10-teams originals.
  ...teams.map(test => ({ ...test, guard: true, name: 'without ProtocolLib: ' + test.name })),
  restoredWith,
];
