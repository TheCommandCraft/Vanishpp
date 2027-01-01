'use strict';
// Silent containers and item pickup.
// A real client animates a chest lid from block_action (ClientPacketListener#handleBlockEvent) and plays
// sounds from sound_effect (positions are block coordinates * 8) and entity_sound_effect (at an entity).

function watchChest(t, bot, pos, vanishedEntityId) {
  const seen = { lid: 0, sounds: [] };
  const near = p => p && Math.abs(p.x - pos.x) <= 1 && Math.abs(p.y - pos.y) <= 1 && Math.abs(p.z - pos.z) <= 1;
  t.listen(bot, 'block_action', p => { if (near(p.location)) seen.lid++; });
  t.listen(bot, 'sound_effect', p => {
    if (near({ x: Math.floor(p.x / 8), y: Math.floor(p.y / 8), z: Math.floor(p.z / 8) })) seen.sounds.push(JSON.stringify(p.sound));
  });
  t.listen(bot, 'entity_sound_effect', p => { if (p.entityId === vanishedEntityId) seen.sounds.push('entity ' + JSON.stringify(p.sound)); });
  return seen;
}

async function chestAt(t, bot, dx, dz) {
  const x = t.area.x + dx, y = t.ground, z = t.area.z + dz;
  t.cmd(`setblock ${x} ${y} ${z} minecraft:chest`);
  t.cmd(`item replace block ${x} ${y} ${z} container.0 with minecraft:diamond 3`);
  const block = await t.until(() => { const b = bot.blockAt(bot.entity.position.offset(dx, 0, dz).floored()); return b && b.name === 'chest' && b; },
    5000, 'chest to appear');
  return { block, pos: { x, y, z } };
}

/** Other containers: their blocks from the clicked one on, along x. A barrel has no lid packet, its block state opens. */
const CONTAINERS = [
  { what: 'a double chest', blocks: ['chest[facing=north,type=left]', 'chest[facing=north,type=right]'], slots: 54 },
  { what: 'a trapped chest', blocks: ['trapped_chest'], slots: 27 },
  { what: 'a barrel', blocks: ['barrel[facing=up]'], slots: 27 },
  { what: 'a shulker box', blocks: ['shulker_box'], slots: 27 },
  { what: 'an ender chest', blocks: ['ender_chest'], slots: 27 },
];

/** Places a container at 2,0 with 3 diamonds in the first slot of every block of it. */
async function containerAt(t, bot, { blocks }) {
  const spots = blocks.map((state, i) => ({ x: t.area.x + 2 + i, y: t.ground, z: t.area.z, name: state.split('[')[0], state }));
  const blockAt = s => bot.blockAt(bot.entity.position.offset(0, 0, 0).set(s.x, s.y, s.z));
  for (const s of spots) t.cmd(`setblock ${s.x} ${s.y} ${s.z} minecraft:${s.state}`);
  for (const s of spots) t.cmd(s.name === 'ender_chest' ? `item replace entity ${bot.username} enderchest.0 with minecraft:diamond 3`
    : `item replace block ${s.x} ${s.y} ${s.z} container.0 with minecraft:diamond 3`);
  await t.until(() => spots.every(s => blockAt(s)?.name === s.name), 5000, `${blocks} to appear`);
  return { spots, block: blockAt(spots[0]) };
}

/** What a client sees and hears of a container: which of its blocks moved, and the sounds next to it. */
function watchContainer(t, bot, spots, vanishedEntityId) {
  const seen = { moved: new Set(), sounds: [] };
  t.listen(bot, 'block_action', p => { for (const s of spots) if (p.location.x === s.x && p.location.y === s.y && p.location.z === s.z) seen.moved.add(s.x); });
  const barrel = () => {
    for (const s of spots) if (String(bot.blockAt(bot.entity.position.offset(0, 0, 0).set(s.x, s.y, s.z))?.getProperties().open) === 'true') seen.moved.add(s.x);
  };
  t.listen(bot, 'block_change', barrel);
  t.listen(bot, 'multi_block_change', barrel);
  t.listen(bot, 'sound_effect', p => {
    if (spots.some(s => Math.abs(p.x / 8 - s.x - 0.5) <= 1 && Math.abs(p.y / 8 - s.y - 0.5) <= 1 && Math.abs(p.z / 8 - s.z - 0.5) <= 1)) seen.sounds.push(JSON.stringify(p.sound));
  });
  t.listen(bot, 'entity_sound_effect', p => { if (p.entityId === vanishedEntityId) seen.sounds.push('entity ' + JSON.stringify(p.sound)); });
  return seen;
}

const isDiamonds = slot => slot && slot.name === 'diamond' && slot.count === 3;
const quiet = (t, seen) => {
  t.check(seen.moved.size === 0, `observer saw the container move at x ${[...seen.moved].join(', ')} while the player was vanished`);
  t.check(seen.sounds.length === 0, 'observer heard sounds from the container or the vanished player: ' + seen.sounds.join(', '));
};

module.exports = [
  {
    name: 'opening a chest while vanished makes no lid animation or sound for others, and shows the real contents',
    async run(t) {
      const [v, o] = await t.bots(2);
      await t.op(v);
      await t.place(v, 0, 0); await t.place(o, 0, 3);
      const { block, pos } = await chestAt(t, v, 2, 0);
      const vEntity = Object.values(o.entities).find(e => e.username === v.username);

      // Control: a visible player opening it must be seen and heard, or the checks below prove nothing.
      const control = watchChest(t, o, pos, vEntity && vEntity.id);
      let win = await v.openContainer(block);
      await t.until(() => control.lid > 0 && control.sounds.length > 0, 3000, 'control: observer sees the lid and hears the chest');
      win.close();
      await t.wait(800);

      await t.vanish(v);
      const seen = watchChest(t, o, pos, vEntity && vEntity.id);
      win = await v.openContainer(block);
      await t.wait(1200);
      const slot0 = win.slots[0];
      t.check(slot0 && slot0.name === 'diamond' && slot0.count === 3,
        'silent chest should show the real contents, slot 0 = ' + JSON.stringify(slot0 && { name: slot0.name, count: slot0.count }));
      win.close();
      await t.wait(1200);
      t.check(seen.lid === 0, `observer saw the lid move ${seen.lid} time(s) while the player was vanished`);
      t.check(seen.sounds.length === 0, 'observer heard sounds from the chest or the vanished player: ' + seen.sounds.join(', '));
    },
  },
  ...CONTAINERS.map(container => ({
    name: `opening ${container.what} while vanished makes no lid animation or sound for others, and shows the real contents`,
    async run(t) {
      const [v, o] = await t.bots(2);
      await t.op(v);
      await t.place(v, 0, 0); await t.place(o, 0, 3);
      const { spots, block } = await containerAt(t, v, container);
      try {
        const entity = Object.values(o.entities).find(e => e.username === v.username)?.id;
        const control = watchContainer(t, o, spots, entity);
        let win = await v.openContainer(block);
        await t.until(() => control.moved.size === spots.length && control.sounds.length > 0, 3000, 'control: observer sees every part move and hears it');
        win.close();
        await t.wait(1200);

        await t.vanish(v);
        const seen = watchContainer(t, o, spots, entity);
        win = await v.openContainer(block);
        await t.wait(1200);
        t.check(win.inventoryStart === container.slots, `the window should have ${container.slots} slots, has ${win.inventoryStart}`);
        for (let first = 0; first < container.slots; first += 27) t.check(isDiamonds(win.slots[first]), `slot ${first} should show the real contents, has ${JSON.stringify(win.slots[first])}`);
        win.close();
        await t.wait(1200);
        quiet(t, seen);
      } finally {
        t.cmd(`item replace entity ${v.username} enderchest.0 with minecraft:air`);
      }
    },
  })),
  {
    name: 'a vanished player moves items in and out of a silent chest in their own game mode, unseen and unheard',
    async run(t) {
      const [v, o] = await t.bots(2);
      await t.op(v);
      await t.place(v, 0, 0); await t.place(o, 0, 3);
      const { spots: [chest], block } = await containerAt(t, v, { blocks: ['chest'] });
      const has = async (where, item, count) =>
        new RegExp(`count: ${count}$`, 'i').test((await t.ask(`execute if items ${where} container.* minecraft:${item}`, /Test (passed|failed)/)).trim());
      const none = async (where, item) => /Test failed/.test(await t.ask(`execute if items ${where} container.* minecraft:${item}`, /Test (passed|failed)/));
      const inChest = `block ${chest.x} ${chest.y} ${chest.z}`, onPlayer = `entity ${v.username}`;
      t.cmd(`give ${v.username} minecraft:emerald 5`);
      await t.until(() => v.inventory.items().some(i => i.name === 'emerald'), 3000, 'control: the player has the emeralds');
      t.check(await has(inChest, 'diamond', 3) && await has(onPlayer, 'emerald', 5), 'control: diamonds in the chest, emeralds on the player');

      const entity = Object.values(o.entities).find(e => e.username === v.username)?.id;
      t.check(entity, 'control: the observer sees the player before the vanish');
      await t.vanish(v);
      const seen = watchContainer(t, o, [chest], entity);
      const win = await v.openContainer(block);
      const id = name => v.registry.itemsByName[name].id;
      await win.deposit(id('emerald'), null, 5);
      await win.withdraw(id('diamond'), null, 3);
      await t.wait(500);
      t.check(v.game.gameMode === 'survival', `the player was put in ${v.game.gameMode} to look into the chest`);
      t.check(await has(inChest, 'emerald', 5) && await none(inChest, 'diamond'), 'the chest should hold the emeralds and no diamonds');
      t.check(await has(onPlayer, 'diamond', 3) && await none(onPlayer, 'emerald'), 'the player should hold the diamonds and no emeralds');
      win.close();
      await t.wait(1200);
      quiet(t, seen);
    },
  },
  {
    name: 'vanished players do not pick up items unless can_pickup_items is on',
    async run(t) {
      const [v] = await t.bots(1);
      await t.place(v);
      await t.vanish(v);
      const count = () => v.inventory.items().filter(i => i.name === 'emerald').reduce((n, i) => n + i.count, 0);
      t.cmd(`summon minecraft:item ${t.area.x + 0.5} ${t.ground} ${t.area.z + 0.5} {Item:{id:"minecraft:emerald",count:1},PickupDelay:0}`);
      await t.until(() => Object.values(v.entities).some(e => e.name === 'item'), 3000, 'control: the item lies next to the player');
      await t.wait(2000);
      t.check(count() === 0, 'vanished player picked up an item with can_pickup_items off');
      t.cmd(`vrules ${v.username} can_pickup_items true`);
      await t.until(() => count() === 1, 5000, 'item pickup once can_pickup_items is on');
    },
  },
];
