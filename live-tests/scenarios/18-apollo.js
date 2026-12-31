'use strict';
// Lunar Client Team View (GBCH): Apollo shows teammates as markers. A team plugin fills it by sending each viewer
// their teammates (TeamModule.updateTeamMembers), usually every tick; the helper does the same (ltprobe apollo).
// Vanished teammates must not be in what a viewer who can't see them receives. The bots register the lunar:apollo
// channel like Lunar Client does, so Apollo treats them as Lunar players. The server restarts with Apollo and
// without it again afterwards.
const path = require('path');
const APOLLO_JAR = path.join(__dirname, '..', '.cache', 'apollo-bukkit-1.3.0.jar');
// Apollo 1.3.0 runs on every version in versions.tsv as far as tested; skip if it didn't load.
let apolloUp = false;
const needsApollo = t => { if (!apolloUp) t.skip('Apollo did not load on this version'); };

// ── minimal protobuf reader: google.protobuf.Any -> UpdateTeamMembersMessage -> TeamMember.player_uuid ──
function fields(buf) {
  const out = [];
  let i = 0;
  const varint = () => { let r = 0n, s = 0n, b; do { b = buf[i++]; r |= BigInt(b & 0x7f) << s; s += 7n; } while (b & 0x80); return r; };
  while (i < buf.length) {
    const key = Number(varint()), no = key >> 3, wire = key & 7;
    if (wire === 0) out.push([no, varint()]);
    else if (wire === 2) { const len = Number(varint()); out.push([no, buf.subarray(i, i + len)]); i += len; }
    else if (wire === 1) { out.push([no, buf.subarray(i, i + 8)]); i += 8; }
    else if (wire === 5) { out.push([no, buf.subarray(i, i + 4)]); i += 4; }
    else throw new Error(`protobuf wire type ${wire}`);
  }
  return out;
}
// Uuid's high64/low64 are fixed64 on the wire (8 bytes, little endian); accept a varint too.
const hex = n => (Buffer.isBuffer(n) ? n.readBigUInt64LE(0) : n).toString(16).padStart(16, '0');
function teamUpdate(data) {
  const any = fields(data);
  const type = any.find(([n]) => n === 1)?.[1]?.toString();
  if (!type || !type.endsWith('lunarclient.apollo.team.v1.UpdateTeamMembersMessage')) return null;
  const value = any.find(([n]) => n === 2)?.[1] ?? Buffer.alloc(0);
  return fields(value).filter(([n]) => n === 1).map(([, member]) => {
    const uuid = fields(fields(member).find(([n]) => n === 1)[1]);
    const h = hex(uuid.find(([n]) => n === 1)?.[1] ?? 0n), l = hex(uuid.find(([n]) => n === 2)?.[1] ?? 0n);
    return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12)}-${l.slice(0, 4)}-${l.slice(4)}`;
  });
}

/** Registers lunar:apollo for a bot and records every Team View update it receives. */
async function lunar(t, bot) {
  const got = [];
  t.listen(bot, 'custom_payload', p => {
    if (p.channel !== 'lunar:apollo') return;
    const members = teamUpdate(p.data);
    if (members) got.push(members);
  });
  bot._client.write('custom_payload', { channel: 'minecraft:register', data: Buffer.from('lunar:apollo') });
  return got;
}

/** Sends viewer a Team View update naming `members` and returns the member UUIDs the viewer's client received. */
async function teamView(t, viewer, got, members) {
  const before = got.length;
  const line = await t.ask(`ltprobe apollo ${viewer.username} ${members.map(m => m.username).join(',') || 'none'}`, /LTPROBE apollo/, 3000);
  t.check(/LTPROBE apollo sent/.test(line), `the helper could not send a Team View update: ${line}`);
  await t.until(() => got.length > before, 3000, `${viewer.username} to receive the Team View update`);
  return got[got.length - 1];
}

const uuidOf = (t, bot) => t.ask(`ltprobe uuid ${bot.username}`, /LTPROBE uuid/, 3000).then(l => l.split(' ').pop().trim());

module.exports = [
  {
    name: 'Apollo: the server restarts with Apollo',
    setup: true,
    guard: true, // its control is the check that Apollo and the hook really loaded
    timeout: 300000,
    async run(t) {
      await t.restartServer({ extra: [APOLLO_JAR] });
      const since = t.server.lines.slice(t.server.startedAt);
      apolloUp = since.some(l => /Hooked into Apollo/.test(l));
      t.check(apolloUp, 'Vanish++ did not hook into Apollo');
    },
  },
  {
    name: 'Apollo Team View: a vanished teammate is left out for normal players, staff and the vanished player keep theirs',
    async run(t) {
      needsApollo(t);
      const [v, o, s] = await t.bots(3);
      await t.op(s);
      const og = await lunar(t, o), sg = await lunar(t, s), vg = await lunar(t, v);
      await t.wait(500); // the channel registration reaches the server
      const vid = await uuidOf(t, v), oid = await uuidOf(t, o);
      const control = await teamView(t, o, og, [v, s]);
      t.check(control.includes(vid), `control: the observer's Team View should list the visible teammate, got ${JSON.stringify(control)}`);
      await t.vanish(v);
      const normal = await teamView(t, o, og, [v, s]);
      t.check(!normal.includes(vid), `a normal player's Team View still lists the vanished teammate: ${JSON.stringify(normal)}`);
      t.check(normal.length === 1, `the other teammate must stay in Team View, got ${JSON.stringify(normal)}`);
      const staff = await teamView(t, s, sg, [v, o]);
      t.check(staff.includes(vid), `staff with vanishpp.see lost the vanished teammate in Team View: ${JSON.stringify(staff)}`);
      const self = await teamView(t, v, vg, [o]);
      t.check(self.includes(oid), `the vanished player lost their own teammates in Team View: ${JSON.stringify(self)}`);
      await t.vanish(v, false);
      const back = await teamView(t, o, og, [v, s]);
      t.check(back.includes(vid), `the teammate did not come back to Team View after unvanish: ${JSON.stringify(back)}`);
    },
  },
  {
    name: 'Apollo: the server restarts without Apollo',
    setup: true,
    guard: true,
    timeout: 300000,
    async run(t) {
      await t.restartServer();
    },
  },
];
