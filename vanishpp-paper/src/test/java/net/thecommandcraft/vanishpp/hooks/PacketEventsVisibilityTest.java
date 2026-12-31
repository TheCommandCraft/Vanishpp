package net.thecommandcraft.vanishpp.hooks;

import be.seeseemelk.mockbukkit.MockBukkit;
import be.seeseemelk.mockbukkit.ServerMock;
import be.seeseemelk.mockbukkit.entity.PlayerMock;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.nbt.NBT;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTIntArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.entity.EntityPositionData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.particle.Particle;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.protocol.sound.SoundCategory;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTabComplete.CommandMatch;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTabComplete.CommandRange;
import com.github.retrooper.packetevents.wrapper.status.server.WrapperStatusServerResponse;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.thecommandcraft.vanishpp.Vanishpp;
import net.thecommandcraft.vanishpp.utils.BukkitSchedulerBridge;
import net.thecommandcraft.vanishpp.utils.SilentContainerSessions;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Barrel;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.*;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** What a viewer's client gets with PacketEvents; {@link PacketVisibilityTest} is the same for ProtocolLib. */
class PacketEventsVisibilityTest {
    private ServerMock server;
    private Vanishpp plugin;
    private PlayerMock subject, viewer;
    private PacketEventsFixture packets;
    private PacketEventsManager manager;

    private static int state(String name) {
        return WrappedBlockState.getByString(PacketEventsFixture.VERSION.toClientVersion(), name).getGlobalId();
    }

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(Vanishpp.class);
        subject = server.addPlayer("HiddenStaff");
        viewer = server.addPlayer("Observer");
        plugin.applyVanishEffects(subject);
        packets = new PacketEventsFixture();
        MockBukkit.createMockPlugin("packetevents");
        manager = new PacketEventsManager(plugin);
        manager.load();
        plugin.voiceAudience.refresh();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
        if (packets != null) packets.close();
    }

    private void viewerMaySee(boolean allowed) {
        viewer.setOp(allowed);
        plugin.voiceAudience.refresh();
    }

    private PacketSendEvent send(PacketWrapper<?> packet) throws Exception { return packets.send(viewer, packet); }

    @Test
    void suggestionsLoseHiddenNamesAndKeepRangeAndTooltips() throws Exception {
        var suggestions = new WrapperPlayServerTabComplete(4, new CommandRange(5, 8), List.of(
                new CommandMatch(subject.getName()), new CommandMatch(viewer.getName(), Component.text("tip"))));
        var got = new WrapperPlayServerTabComplete(send(suggestions));
        assertEquals(List.of(viewer.getName()), got.getCommandMatches().stream().map(CommandMatch::getText).toList(),
                "suggestions must leave out hidden names");
        assertEquals(Component.text("tip"), got.getCommandMatches().get(0).getTooltip().orElseThrow());
        assertEquals(4, got.getTransactionId().orElseThrow());
        assertEquals(5, got.getCommandRange().orElseThrow().getBegin());
        assertEquals(8, got.getCommandRange().orElseThrow().getEnd());

        viewerMaySee(true);
        assertEquals(2, new WrapperPlayServerTabComplete(send(suggestions)).getCommandMatches().size());
    }

    /**
     * Vanish++ has no use for the text in a packet it changes, and PacketEvents can't read every text or write all of it
     * again. So the others' texts have to come through byte for byte.
     */
    @Test
    void textsInAChangedPacketStayAsTheServerWroteThem() throws Exception {
        PlayerInfo visible = entry(viewer);
        visible.setDisplayName(Component.text("rich"));
        var actions = EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED, Action.UPDATE_DISPLAY_NAME);
        assertNotNull(send(richInfo(actions, List.of(visible))));
        byte[] onlyVisible = packets.before;
        assertNotNull(send(richInfo(actions, List.of(entry(subject), visible))));
        assertArrayEquals(onlyVisible, packets.after, "the hidden player's tab entry must go, the other must stay as it is");

        CommandMatch other = new CommandMatch(viewer.getName(), Component.text("rich"));
        assertNotNull(send(richSuggestions(List.of(other))));
        onlyVisible = packets.before;
        assertNotNull(send(richSuggestions(List.of(new CommandMatch(subject.getName()), other))));
        assertArrayEquals(onlyVisible, packets.after, "the hidden name must go, the other suggestion must stay as it is");

        viewerMaySee(true);
        assertNotNull(send(richMetadata((byte) 0x20)));
        String sent = new String(packets.before, StandardCharsets.ISO_8859_1), got = new String(packets.after, StandardCharsets.ISO_8859_1);
        int name = sent.indexOf(new String(new byte[]{0, 0, 0x20}, StandardCharsets.ISO_8859_1)) + 3;
        assertTrue(got.contains(sent.substring(name, sent.length() - 1)), "all but the flags and the end mark stays as it is");
        assertTrue(got.contains(new String(new byte[]{0, 0, 0x40}, StandardCharsets.ISO_8859_1)), "staff see the player glow");
    }

    @Test
    void laterListenersCanChangeTheFilteredSuggestions() throws Exception {
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                new WrapperPlayServerTabComplete(event).getCommandMatches().removeIf(match -> match.getText().equals("other"));
                event.markForReEncode(true);
            }
        });
        var got = new WrapperPlayServerTabComplete(send(new WrapperPlayServerTabComplete(4, new CommandRange(5, 8), List.of(
                new CommandMatch(subject.getName()), new CommandMatch(viewer.getName()), new CommandMatch("other")))));
        assertEquals(List.of(viewer.getName()), got.getCommandMatches().stream().map(CommandMatch::getText).toList());
    }

    @Test
    void playerInfoFollowsLayeredVisibility() throws Exception {
        plugin.getConfigManager().layeredPermsEnabled = true;
        viewer.addAttachment(plugin, "vanishpp.see", true);
        var level = viewer.addAttachment(plugin, "vanishpp.see.level.1", true);
        subject.addAttachment(plugin, "vanishpp.vanish.level.10", true);
        plugin.voiceAudience.refresh();
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject), entry(viewer));
        assertEquals(List.of(viewer.getUniqueId()), listed(send(info)), "players above the viewer's level must not reach their tab list");
        assertNull(send(new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject))),
                "a packet with only hidden players must not be sent");

        level.setPermission("vanishpp.see.level.10", true);
        plugin.voiceAudience.refresh();
        assertEquals(List.of(subject.getUniqueId(), viewer.getUniqueId()), listed(send(info)));
    }

    @Test
    void hideFromTabListOffKeepsTabEntries() throws Exception {
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject), entry(viewer));
        assertEquals(1, listed(send(info)).size(), "control: the entry is hidden by default");
        plugin.getConfigManager().hideFromTabList = false;
        assertEquals(2, listed(send(info)).size());
    }

    @Test
    void entityPacketsAboutAHiddenPlayerReachOnlyThoseWhoMaySeeThem() throws Exception {
        int id = subject.getEntityId(), other = 90_000;
        List<java.util.function.IntFunction<PacketWrapper<?>>> kinds = List.of(
                e -> new WrapperPlayServerEntityHeadLook(e, 10f),
                e -> new WrapperPlayServerEntityVelocity(e, new Vector3d(0, 0, 0)),
                e -> new WrapperPlayServerEntityStatus(e, 2),
                e -> new WrapperPlayServerEntityEquipment(e, List.of(new Equipment(EquipmentSlot.HELMET, ItemStack.EMPTY))),
                e -> new WrapperPlayServerEntityAnimation(e, WrapperPlayServerEntityAnimation.EntityAnimationType.SWING_MAIN_ARM),
                e -> new WrapperPlayServerEntityEffect(e, PotionTypes.SPEED, 0, 20, (byte) 0),
                e -> new WrapperPlayServerEntityRelativeMove(e, 1, 0, 0, true),
                e -> new WrapperPlayServerEntityRelativeMoveAndRotation(e, 1, 0, 0, 0f, 0f, true),
                e -> new WrapperPlayServerEntityRotation(e, 0f, 0f, true),
                e -> new WrapperPlayServerEntityTeleport(e, new Vector3d(0, 64, 0), 0f, 0f, true),
                e -> new WrapperPlayServerEntityPositionSync(e, new EntityPositionData(new Vector3d(0, 64, 0), new Vector3d(0, 0, 0), 0f, 0f), true),
                e -> new WrapperPlayServerCollectItem(77, e, 1),
                e -> new WrapperPlayServerSetPassengers(e, new int[]{77}),
                e -> new WrapperPlayServerSetPassengers(77, new int[]{e}),
                e -> new WrapperPlayServerEntityMetadata(e, List.of(new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0))),
                e -> spawn(e, e == id ? subject.getUniqueId() : viewer.getUniqueId()));
        for (var kind : kinds) {
            String name = kind.apply(id).getClass().getSimpleName();
            assertNull(send(kind.apply(id)), name + " about a hidden player reached a viewer who may not see them");
            assertNotNull(send(kind.apply(other)), name + " about another entity must pass");
        }
        assertArrayEquals(new int[]{other}, new WrapperPlayServerSetPassengers(
                send(new WrapperPlayServerSetPassengers(77, new int[]{id, other}))).getPassengers());
        viewerMaySee(true);
        for (var kind : kinds) assertNotNull(send(kind.apply(id)), "staff must get packets about the vanished player");
        assertNotNull(packets.send(subject, new WrapperPlayServerEntityStatus(id, 28)), "the vanished player needs packets about themselves");
    }

    /** PacketEvents writes another plugin's changes into the packet only after all listeners ran. */
    @Test
    void whatAnEarlierListenerChangedIsWhatCounts() throws Exception {
        int id = subject.getEntityId(), other = 90_000;
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.LOWEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                if (event.getPacketType() != PacketType.Play.Server.ENTITY_HEAD_LOOK) return;
                var packet = new WrapperPlayServerEntityHeadLook(event);
                packet.setEntityId(packet.getEntityId() == id ? other : id);
            }
        });
        assertNull(send(new WrapperPlayServerEntityHeadLook(other, 10f)), "the packet is about the hidden player by now");
        assertEquals(other, new WrapperPlayServerEntityHeadLook(send(new WrapperPlayServerEntityHeadLook(id, 10f))).getEntityId(),
                "the packet is not about the hidden player any more, and the other plugin's change must stay");
    }

    /** A later listener that only reads the packet would bring back the original, with everything others took out of it. */
    @Test
    void whatAnEarlierListenerTookOutStaysOut() throws Exception {
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.LOWEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                if (event.getPacketType() == PacketType.Play.Server.PLAYER_INFO_UPDATE)
                    new WrapperPlayServerPlayerInfoUpdate(event).getEntries().removeIf(entry -> entry.getProfileId().equals(subject.getUniqueId()));
            }
        });
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                new WrapperPlayServerPlayerInfoUpdate(event);
                event.markForReEncode(false);
            }
        });
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject), entry(viewer));
        assertEquals(List.of(viewer.getUniqueId()), new WrapperPlayServerPlayerInfoUpdate(send(info)).getEntries().stream()
                .map(PlayerInfo::getProfileId).toList());
    }

    /** Whoever only reads a packet can tell PacketEvents not to write it again; the client then gets the original. */
    @Test
    void aPacketAnEarlierListenerOnlyReadStaysAsTheServerWroteIt() throws Exception {
        int id = subject.getEntityId(), other = 90_000;
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.LOWEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                if (event.getPacketType() == PacketType.Play.Server.ENTITY_HEAD_LOOK) {
                    var packet = new WrapperPlayServerEntityHeadLook(event);
                    packet.setEntityId(packet.getEntityId() == id ? other : id);
                } else if (event.getPacketType() == PacketType.Play.Server.SOUND_EFFECT) new WrapperPlayServerSoundEffect(event);
                else return;
                event.markForReEncode(false);
            }
        });
        assertNotNull(send(new WrapperPlayServerEntityHeadLook(other, 10f)), "the discarded change must not count");
        assertArrayEquals(packets.before, packets.after, "the discarded change must not be sent");
        assertNull(send(new WrapperPlayServerEntityHeadLook(id, 10f)), "the client would get the packet about the hidden player");
        openBarrel(8_388_609, 64, 7);
        assertNull(send(chestSound(new Vector3d(8_388_609.5, 64.5, 7.5))), "the wrapper rounds this position, the packet does not");
        assertNotNull(send(chestSound(new Vector3d(8_388_617.5, 64.5, 7.5))));
        assertArrayEquals(packets.before, packets.after, "a sound that may pass must keep its exact position");
    }

    /** PacketEvents forgets a discarded change only after every listener, so the next one would send it after all. */
    @Test
    void aDiscardedChangeStaysDiscardedForLaterListeners() throws Exception {
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.LOWEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                new WrapperPlayServerEntityHeadLook(event).setEntityId(subject.getEntityId());
                event.markForReEncode(false);
            }
        });
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override public void onPacketSend(PacketSendEvent event) {
                new WrapperPlayServerEntityHeadLook(event).setHeadYaw(90f);
                event.markForReEncode(true);
            }
        });
        var sent = new WrapperPlayServerEntityHeadLook(send(new WrapperPlayServerEntityHeadLook(90_000, 10f)));
        assertEquals(90_000, sent.getEntityId(), "the client would get a packet about the hidden player");
        assertEquals(90f, sent.getHeadYaw(), 2f, "control: the later listener's own change is sent");
    }

    @Test
    void aSpawnPacketTeachesTheEntityIdOfAnOnlinePlayer() throws Exception {
        int newId = 91_000;
        assertNotNull(send(new WrapperPlayServerEntityHeadLook(newId, 10f)), "control: the id is unknown at first");
        assertNull(send(spawn(newId, subject.getUniqueId())));
        assertNull(send(new WrapperPlayServerEntityHeadLook(newId, 10f)), "packets about the new entity id must be hidden too");
        manager.uncachePlayer(subject);
        assertNotNull(send(new WrapperPlayServerEntityHeadLook(newId, 10f)), "a player who left must be forgotten");
    }

    @Test
    void staffSeeAVanishedPlayerGlowInsteadOfInvisible() throws Exception {
        viewerMaySee(true);
        var metadata = new WrapperPlayServerEntityMetadata(subject.getEntityId(), List.of(
                new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x22), new EntityData<>(4, EntityDataTypes.BOOLEAN, true)));
        var got = new WrapperPlayServerEntityMetadata(send(metadata)).getEntityMetadata();
        assertEquals((byte) 0x42, got.get(0).getValue(), "invisible off, glowing on, the other flags kept");
        assertEquals(false, got.get(1).getValue());

        viewer.showPlayer(plugin, subject); // the glow only goes to a client that has the body
        manager.sendGlowMetadata(subject);
        verify(packets.players).sendPacket(same(viewer), (PacketWrapper<?>) argThat(packet ->
                packet instanceof WrapperPlayServerEntityMetadata glow && glow.getEntityId() == subject.getEntityId()
                        && glow.getEntityMetadata().get(0).getValue().equals((byte) 0x40)));
        viewerMaySee(false);
        manager.sendGlowMetadata(subject);
        verify(packets.players, times(1)).sendPacket(any(), any(PacketWrapper.class));
    }

    /** Other plugins may put the flags anywhere. Without the glow, nothing sends them again. The client takes the last value. */
    @Test
    void staffSeeAVanishedPlayerWhateverTheOrderOfTheMetadata() throws Exception {
        plugin.getConfigManager().staffGlowEnabled = false;
        PlayerMock otherStaff = server.addPlayer("OtherStaff");
        otherStaff.setOp(true);
        viewerMaySee(true);
        var flags = new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x22);
        var silent = new EntityData<>(4, EntityDataTypes.BOOLEAN, true);
        var particles = new EntityData<>(10, EntityDataTypes.PARTICLES, List.<Particle<?>>of());
        var gravity = new EntityData<>(5, EntityDataTypes.BOOLEAN, true);
        send(new WrapperPlayServerEntityMetadata(subject.getEntityId(), List.of(flags, silent)));
        packets.send(otherStaff, new WrapperPlayServerEntityMetadata(subject.getEntityId(), List.of(new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x28))));
        for (List<EntityData<?>> sent : List.<List<EntityData<?>>>of(List.of(gravity, flags, silent), List.of(particles, flags, silent),
                List.of(flags, particles, silent), List.of(flags, particles, flags, silent), List.of(particles))) {
            Map<Integer, Object> expected = new HashMap<>(), seen = new HashMap<>();
            for (var data : sent) expected.put(data.getIndex(), data.getValue());
            expected.put(0, (byte) 0x02);
            expected.put(4, false);
            for (var data : new WrapperPlayServerEntityMetadata(send(new WrapperPlayServerEntityMetadata(subject.getEntityId(), sent)))
                    .getEntityMetadata()) seen.put(data.getIndex(), data.getValue());
            assertEquals(expected, seen, "invisible and silent off, the rest kept, also in " + expected.keySet());
        }
    }

    @Test
    void silentContainersStayStillAndQuietForOthers() throws Exception {
        openBarrel(3, 64, 7);
        int openBarrel = state("minecraft:barrel[facing=up,open=true]"), closedBarrel = state("minecraft:barrel[facing=up,open=false]");
        Vector3i at = new Vector3i(3, 64, 7), elsewhere = new Vector3i(9, 64, 7);
        assertNull(send(new WrapperPlayServerBlockAction(at, 1, 1, 1)), "the lid must not move for others");
        assertNotNull(send(new WrapperPlayServerBlockAction(elsewhere, 1, 1, 1)));
        assertNull(send(chestSound(new Vector3d(3.5, 64.5, 7.5))), "the container must be silent for others");
        assertNotNull(send(chestSound(new Vector3d(9.5, 64.5, 7.5))));
        assertNull(send(chestSound(new Vector3d(3.5, 65, 7.5))), "a barrel sounds from its open side, here its top");
        assertNotNull(send(chestSound(new Vector3d(3.25, 65, 7.5))), "steps on top of it stay");
        assertNotNull(send(chestSound(new Vector3d(9.5, 65, 7.5))));
        assertNotNull(send(chestSound(new Vector3d(4, 64.5, 7.5))), "that is a barrel next to it");
        assertNotNull(packets.send(subject, new WrapperPlayServerBlockAction(at, 1, 1, 1)), "the player who opened it sees it move");
        openBarrel(8_388_609, 64, 7);
        assertNull(send(chestSound(new Vector3d(8_388_609.5, 64.5, 7.5))), "also far away from the world's center");

        assertEquals(closedBarrel, new WrapperPlayServerBlockChange(
                send(new WrapperPlayServerBlockChange(at, openBarrel))).getBlockId(), "others must see the barrel closed");
        assertEquals(openBarrel, new WrapperPlayServerBlockChange(
                send(new WrapperPlayServerBlockChange(elsewhere, openBarrel))).getBlockId());
        int stone = state("minecraft:stone");
        var section = new WrapperPlayServerMultiBlockChange(send(new WrapperPlayServerMultiBlockChange(new Vector3i(0, 4, 0), true,
                new WrapperPlayServerMultiBlockChange.EncodedBlock[]{
                        new WrapperPlayServerMultiBlockChange.EncodedBlock(openBarrel, 3, 64, 7),
                        new WrapperPlayServerMultiBlockChange.EncodedBlock(stone, 9, 64, 7)})));
        assertEquals(List.of(closedBarrel, stone),
                Arrays.stream(section.getBlocks()).map(WrapperPlayServerMultiBlockChange.EncodedBlock::getBlockId).toList());
    }

    @Test
    void sleepBarLeavesOutVanishedPlayers() throws Exception {
        var bar = new WrapperPlayServerSystemChatMessage(true, Component.translatable("sleep.players_sleeping", Component.text(2), Component.text(3)));
        var got = (TranslatableComponent) new WrapperPlayServerSystemChatMessage(send(bar)).getMessage();
        assertEquals(List.of("1", "2"), got.arguments().stream().map(a -> plain(a.asComponent())).toList(), "2/3 with one vanished player is 1/2");
        NBTCompound fromServer = richText();
        fromServer.setTag("translate", new NBTString("sleep.players_sleeping"));
        fromServer.setTag("with", new NBTIntArray(new int[]{1, 2}));
        assertNotNull(send(new RawChat(fromServer)));
        byte[] right = packets.before;
        fromServer.setTag("with", new NBTIntArray(new int[]{2, 3}));
        assertNotNull(send(new RawChat(fromServer)));
        assertArrayEquals(right, packets.after, "the server sends numbers; everything else in the message stays");

        NBTList<NBTCompound> parts = NBTList.createCompoundList();
        for (String digit : List.of("2", "3")) {
            NBTCompound number = new NBTCompound(), last = new NBTCompound();
            NBTList<NBTCompound> extra = NBTList.createCompoundList();
            last.setTag("text", new NBTString(digit));
            extra.addTag(last);
            number.setTag("text", new NBTString("1"));
            number.setTag("extra", extra);
            parts.addTag(number);
        }
        assertEquals(List.of("11", "12"), sleepCounts(parts), "a plugin's 12/13, each number in two parts");
        send(new WrapperPlayServerSystemChatMessage(false, Component.text("hello")));
        assertArrayEquals(packets.before, packets.after, "other messages must pass unchanged");
    }

    private List<String> sleepCounts(NBT arguments) throws Exception {
        NBTCompound bar = new NBTCompound();
        bar.setTag("translate", new NBTString("sleep.players_sleeping"));
        bar.setTag("with", arguments);
        var got = (TranslatableComponent) new WrapperPlayServerSystemChatMessage(send(new RawChat(bar))).getMessage();
        return got.arguments().stream().map(argument -> plain(argument.asComponent())).toList();
    }

    /** Plugins can send a packet in a buffer that has no room for more, or that nobody may write to. */
    @Test
    void aPacketThatCannotBeChangedIsNeverSentInPieces() throws Exception {
        packets.sentIn = sent -> Unpooled.wrappedBuffer(packets.before.clone());
        NBTList<NBTString> texts = NBTList.createStringList();
        texts.addTag(new NBTString("2"));
        texts.addTag(new NBTString("3"));
        assertEquals(List.of("1", "2"), sleepCounts(texts));

        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject), entry(viewer));
        assertEquals(1, new WrapperPlayServerPlayerInfoUpdate(send(info)).getEntries().size(), "control: there is room for less");
        packets.sentIn = ByteBuf::asReadOnly;
        assertNull(send(info), "without the hidden player it can't be sent, so it must not be sent at all");

        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.LOWEST) {
            @Override public void onPacketSend(PacketSendEvent event) { new WrapperPlayServerPlayerInfoUpdate(event); }
        });
        packets.events.registerListener(new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override public void onPacketSend(PacketSendEvent event) { event.markForReEncode(false); }
        });
        assertNotNull(send(new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(viewer))),
                "a packet that others only read needs no writing");
    }

    /** What chat text holds can need tables PacketEvents loads from files, so the text of a message is never decoded. */
    @Test
    void otherChatMessagesPassUnchanged() throws Exception {
        NBTCompound dialog = new NBTCompound(), click = new NBTCompound(), message = new NBTCompound();
        dialog.setTag("type", new NBTString("minecraft:unknown_to_packetevents"));
        click.setTag("action", new NBTString("show_dialog"));
        click.setTag("dialog", dialog);
        message.setTag("text", new NBTString("Read the rules"));
        message.setTag("click_event", click);
        List<String> warnings = new ArrayList<>();
        plugin.getLogger().addHandler(new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        assertNotNull(send(new RawChat(message)));
        assertArrayEquals(packets.before, packets.after);
        assertEquals(List.of(), warnings, "reading this message fails");
    }

    @Test
    void serverListLeavesOutVanishedPlayers() throws Exception {
        String sample = "{\"name\":\"%s\",\"id\":\"%s\"}";
        String status = "{\"version\":{\"name\":\"x\",\"protocol\":1},\"players\":{\"max\":20,\"online\":2,\"sample\":["
                + sample.formatted(subject.getName(), subject.getUniqueId()) + "," + sample.formatted(viewer.getName(), viewer.getUniqueId())
                + "]},\"description\":\"hi\"}";
        plugin.getConfigManager().adjustServerListCount = true;
        String got = new WrapperStatusServerResponse(packets.send(null, new WrapperStatusServerResponse(status))).getComponentJson();
        assertTrue(got.contains("\"online\":1"), got);
        assertFalse(got.contains(subject.getName()), got);
        assertTrue(got.contains(viewer.getName()) && got.contains("\"description\":\"hi\"") && got.contains("\"max\":20"), got);
        String correct = "{ \"players\": {\"max\": 20, \"online\": 1, \"sample\": [" + sample.formatted(viewer.getName(), viewer.getUniqueId()) + "]}}";
        packets.send(null, new WrapperStatusServerResponse(correct));
        assertArrayEquals(packets.before, packets.after, "a list that is already right must pass unchanged");
        plugin.getConfigManager().adjustServerListCount = false;
        packets.send(null, new WrapperStatusServerResponse(status));
        assertArrayEquals(packets.before, packets.after);
    }

    /** Permission facts are unknown or old for a moment after a permission change. A tab entry dropped then would never come back by itself. */
    @Test
    void staffWithUnknownOrOldFactsAreShownThePlayerAgain() throws Exception {
        viewerMaySee(true);
        PlayerMock staff = spy(viewer);
        plugin.voiceAudience.invalidate(viewer.getUniqueId());
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject));
        assertNull(packets.send(staff, info), "unknown facts must hide");
        server.getScheduler().performTicks(3);
        verify(staff).showPlayer(plugin, subject);
        assertNotNull(packets.send(staff, info), "the entry the server sends again must arrive");

        viewerMaySee(false);
        viewer.setOp(true);
        PlayerMock promoted = spy(viewer);
        assertNull(packets.send(promoted, info), "control: the published facts are old");
        server.getScheduler().performTicks(3);
        verify(promoted).showPlayer(plugin, subject);
        assertNotNull(packets.send(promoted, info), "the entry the server sends again must arrive");

        viewerMaySee(false);
        PlayerMock normal = spy(viewer);
        plugin.voiceAudience.invalidate(viewer.getUniqueId());
        assertNull(packets.send(normal, info));
        server.getScheduler().performTicks(3);
        verify(normal, never()).showPlayer(plugin, subject);
    }

    /** The right to see a player can go, and the facts can be cleared, while the player is being shown again. */
    @Test
    void showingAgainFollowsWhatHoldsAtThatMoment() throws Exception {
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject));
        viewerMaySee(true);
        PlayerMock demoted = spy(viewer);
        plugin.voiceAudience.invalidate(viewer.getUniqueId());
        assertNull(packets.send(demoted, info));
        server.getScheduler().performTicks(1);
        viewer.setOp(false);
        server.getScheduler().performTicks(6);
        verify(demoted, never()).showPlayer(plugin, subject);
        assertNull(packets.send(demoted, info), "a viewer who lost the right in between must not get the player");
        server.getScheduler().performTicks(6); // that packet started another attempt

        viewerMaySee(true);
        PlayerMock staff = spy(viewer);
        plugin.voiceAudience.invalidate(viewer.getUniqueId());
        assertNull(packets.send(staff, info));
        server.getScheduler().performTicks(1);
        plugin.voiceAudience.invalidate(viewer.getUniqueId());
        server.getScheduler().performTicks(6);
        verify(staff).showPlayer(plugin, subject);
        assertNotNull(packets.send(staff, info), "facts cleared in between must not end the attempt");
    }

    /** On Folia the vanished player belongs to another thread, which publishes their level later. */
    @Test
    void showingAgainWaitsForTheOtherPlayersThread() throws Exception {
        plugin.getConfigManager().layeredPermsEnabled = true;
        viewer.addAttachment(plugin, "vanishpp.see", true);
        viewer.addAttachment(plugin, "vanishpp.see.level.5", true);
        subject.addAttachment(plugin, "vanishpp.vanish.level.1", true);
        PlayerMock staff = spy(viewer);
        useRegions();
        plugin.voiceAudience.invalidateAll();
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject));
        assertNull(packets.send(staff, info), "unknown facts must hide");
        server.getScheduler().performTicks(12);
        verify(staff).showPlayer(plugin, subject);
        assertNotNull(packets.send(staff, info));
    }

    /** On Folia the published level of the vanished player can be old when a packet about them is dropped. */
    @Test
    void showingAgainUsesTheCurrentLevelOfThePlayer() throws Exception {
        plugin.getConfigManager().layeredPermsEnabled = true;
        viewer.addAttachment(plugin, "vanishpp.see", true);
        viewer.addAttachment(plugin, "vanishpp.see.level.5", true);
        var low = subject.addAttachment(plugin, "vanishpp.vanish.level.1", true);
        var high = subject.addAttachment(plugin, "vanishpp.vanish.level.9", false);
        plugin.voiceAudience.refresh();
        assertEquals(1, plugin.voiceAudience.facts(subject.getUniqueId()).vanishLevel(), "control: the published level");
        var info = new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject));
        var field = Vanishpp.class.getDeclaredField("vanishScheduler");
        field.setAccessible(true);
        var scheduler = field.get(plugin);

        PlayerMock tooLow = spy(viewer);
        high.setPermission("vanishpp.vanish.level.9", true);
        plugin.voiceAudience.invalidate(viewer.getUniqueId());
        field.set(plugin, new Regions());
        assertNull(packets.send(tooLow, info));
        server.getScheduler().performTicks(12);
        verify(tooLow, never()).showPlayer(plugin, subject);

        field.set(plugin, scheduler);
        plugin.voiceAudience.refresh();
        assertEquals(9, plugin.voiceAudience.facts(subject.getUniqueId()).vanishLevel(), "control: the published level");
        PlayerMock allowed = spy(viewer);
        high.setPermission("vanishpp.vanish.level.9", false);
        low.setPermission("vanishpp.vanish.level.1", true);
        field.set(plugin, new Regions());
        assertNull(packets.send(allowed, info));
        server.getScheduler().performTicks(12);
        verify(allowed).showPlayer(plugin, subject);
        assertNotNull(packets.send(allowed, info));
    }

    /**
     * On Folia a player can leave between publishing their level and the decision on the viewer's thread. One whose join
     * still waits for the proxy's answer then stops counting as vanished, so everybody could "see" them.
     */
    @Test
    void aPlayerWhoLeftIsNotShownAgain() throws Exception {
        plugin.removeVanishEffects(subject);
        plugin.holdProxyJoin(subject);
        viewerMaySee(false);
        PlayerMock normal = spy(viewer);
        var hook = Vanishpp.class.getDeclaredField("packetHook");
        hook.setAccessible(true);
        hook.set(plugin, manager); // the plugin tells it who leaves
        useRegions();
        plugin.voiceAudience.invalidateAll();
        assertNull(packets.send(normal, new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject))));
        server.getScheduler().performTicks(6);
        assertNotNull(plugin.voiceAudience.facts(subject.getUniqueId()), "control: the level is published");
        subject.disconnect();
        assertFalse(plugin.isVanished(subject), "control: the interrupted join leaves nothing behind");
        server.getScheduler().performTicks(12);
        verify(normal, never()).showPlayer(plugin, subject);
    }

    @Test
    void otherPlayersPermissionChangesDoNotEndTheAttempt() throws Exception {
        viewerMaySee(true);
        PlayerMock staff = spy(viewer);
        useRegions();
        plugin.voiceAudience.invalidateAll();
        assertNull(packets.send(staff, new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED), entry(subject))));
        for (int tick = 0; tick < 20; tick++) {
            plugin.voiceAudience.invalidate(UUID.randomUUID());
            server.getScheduler().performTicks(1);
        }
        verify(staff).showPlayer(plugin, subject);
    }

    @Test
    void staffWhoAreShownAPlayerOnVanishHaveTheirPermissionPublishedFirst() {
        viewerMaySee(false);
        viewer.setOp(true);
        assertFalse(plugin.voiceAudience.canSee(viewer.getUniqueId(), subject.getUniqueId()), "control: the published permission is old");
        plugin.refreshVisibilityWithGlow(subject);
        assertTrue(plugin.voiceAudience.canSee(viewer.getUniqueId(), subject.getUniqueId()), "the packets that show the player would be dropped");
    }

    @Test
    void unloadTakesTheListenerOut() throws Exception {
        assertNull(send(new WrapperPlayServerEntityHeadLook(subject.getEntityId(), 10f)), "control: loaded");
        manager.unload();
        assertNotNull(send(new WrapperPlayServerEntityHeadLook(subject.getEntityId(), 10f)));
    }

    /** A chat message as the server writes it, without PacketEvents knowing what is in it. */
    private static final class RawChat extends PacketWrapper<RawChat> {
        private final NBTCompound message;
        RawChat(NBTCompound message) {
            super(PacketType.Play.Server.SYSTEM_CHAT_MESSAGE);
            this.message = message;
        }
        @Override public void write() {
            writeNBTRaw(message);
            writeBoolean(false);
        }
    }

    /** A text that opens a dialog about an item. PacketEvents can't read the description, and would drop the item's name. */
    private static NBTCompound richText() {
        NBTCompound components = new NBTCompound(), item = new NBTCompound(), body = new NBTCompound(),
                dialog = new NBTCompound(), click = new NBTCompound(), text = new NBTCompound();
        components.setTag("minecraft:custom_name", new NBTString("Prize"));
        item.setTag("id", new NBTString("minecraft:stone"));
        item.setTag("components", components);
        body.setTag("type", new NBTString("minecraft:item"));
        body.setTag("item", item);
        body.setTag("description", new NBTString("Win this"));
        dialog.setTag("type", new NBTString("minecraft:notice"));
        dialog.setTag("title", new NBTString("Prizes"));
        dialog.setTag("body", body);
        click.setTag("action", new NBTString("show_dialog"));
        click.setTag("dialog", dialog);
        text.setTag("text", new NBTString("rich"));
        text.setTag("click_event", click);
        return text;
    }

    private static PacketWrapper<?> richInfo(EnumSet<Action> actions, List<PlayerInfo> entries) {
        return new WrapperPlayServerPlayerInfoUpdate(actions, entries) {
            @Override public void writeComponent(Component text) { writeNBTRaw(richText()); }
        };
    }

    private static PacketWrapper<?> richSuggestions(List<CommandMatch> matches) {
        return new WrapperPlayServerTabComplete(4, new CommandRange(5, 8), matches) {
            @Override public void writeComponent(Component text) { writeNBTRaw(richText()); }
        };
    }

    /** After the name follows something PacketEvents can't read. It opens files for some of what can be there. */
    private PacketWrapper<?> richMetadata(byte flags) {
        return new WrapperPlayServerEntityMetadata(subject.getEntityId(), List.of(new EntityData<>(0, EntityDataTypes.BYTE, flags),
                new EntityData<>(2, EntityDataTypes.OPTIONAL_ADV_COMPONENT, Optional.of(Component.text("rich"))))) {
            @Override public void writeComponent(Component text) { writeNBTRaw(richText()); }
            @Override public void write() {
                super.write();
                ByteBufHelper.writerIndex(getBuffer(), ByteBufHelper.writerIndex(getBuffer()) - 1); // the end mark
                writeByte(10);
                writeVarInt(9_999);
                writeByte(1);
                writeByte(255);
            }
        };
    }

    private void useRegions() throws Exception {
        var field = Vanishpp.class.getDeclaredField("vanishScheduler");
        field.setAccessible(true);
        field.set(plugin, new Regions());
    }

    /** Every player has a thread of their own, and the vanished player's is slow. */
    private final class Regions extends BukkitSchedulerBridge {
        private UUID current;
        Regions() { super(plugin); }
        @Override public boolean owns(Entity entity) { return entity.getUniqueId().equals(current); }
        @Override public void runEntityNow(Entity entity, Runnable task) { if (owns(entity)) task.run(); else runEntity(entity, task, null); }
        @Override public void runEntity(Entity entity, Runnable task, Runnable retired) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                current = entity.getUniqueId();
                try { task.run(); } finally { current = null; }
            }, entity.getUniqueId().equals(subject.getUniqueId()) ? 3L : 1L);
        }
    }

    private static PlayerInfo entry(PlayerMock player) { return new PlayerInfo(new UserProfile(player.getUniqueId(), player.getName())); }

    private static List<UUID> listed(PacketSendEvent event) {
        return new WrapperPlayServerPlayerInfoUpdate(event).getEntries().stream().map(PlayerInfo::getProfileId).toList();
    }

    private static PacketWrapper<?> spawn(int id, UUID uuid) {
        return new WrapperPlayServerSpawnEntity(id, uuid, EntityTypes.PLAYER, new Location(0, 64, 0, 0f, 0f), 0f, 0, new Vector3d(0, 0, 0));
    }

    private static PacketWrapper<?> chestSound(Vector3d at) {
        return new WrapperPlayServerSoundEffect(Sounds.BLOCK_CHEST_OPEN, SoundCategory.BLOCK, at, 1f, 1f, 0L);
    }

    private static String plain(Component text) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(text);
    }

    /** The vanished player opens a barrel; the container session remembers its closed state for everyone else. */
    private void openBarrel(int x, int y, int z) {
        var block = spy(subject.getWorld().getBlockAt(x, y, z));
        block.setType(Material.BARREL);
        Barrel closed = mock(Barrel.class), open = mock(Barrel.class);
        when(open.clone()).thenReturn(closed);
        when(closed.clone()).thenReturn(closed);
        when(closed.getFacing()).thenReturn(BlockFace.UP);
        when(closed.getAsString(anyBoolean())).thenReturn("minecraft:barrel[facing=up,open=false]");
        doReturn(open).when(block).getBlockData();
        plugin.silentContainers.open(subject.getUniqueId(), Set.of(SilentContainerSessions.key(block)), block);
    }
}
