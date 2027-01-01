package net.thecommandcraft.vanishpp.hooks;

import be.seeseemelk.mockbukkit.MockBukkit;
import be.seeseemelk.mockbukkit.ServerMock;
import be.seeseemelk.mockbukkit.entity.PlayerMock;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.injector.packet.PacketRegistry;
import com.comphenix.protocol.utility.MinecraftReflection;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import net.kyori.adventure.text.Component;
import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Which packet library Vanish++ uses at startup, and what staff are told when there is none. */
class PacketLibraryChoiceTest {
    private ServerMock server;
    private PacketEventsFixture packets;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        packets = new PacketEventsFixture();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
        packets.close();
    }

    /** True when PacketEvents hides a vanished player from a normal player. */
    private boolean packetEventsHides(Vanishpp plugin) throws Exception {
        PlayerMock subject = server.addPlayer("HiddenStaff"), viewer = server.addPlayer("Observer");
        plugin.applyVanishEffects(subject);
        plugin.voiceAudience.refresh();
        return packets.send(viewer, new WrapperPlayServerEntityHeadLook(subject.getEntityId(), 10f)) == null;
    }

    private String joinAsAdmin() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true); // before the delayed join notices run
        server.getScheduler().performTicks(120);
        StringBuilder messages = new StringBuilder();
        for (String line; (line = admin.nextMessage()) != null; ) messages.append(line).append('\n');
        return messages.toString();
    }

    @Test
    void withNeitherStaffAreToldAboutBoth() {
        Vanishpp plugin = MockBukkit.load(Vanishpp.class);
        assertEquals(1, plugin.getStartupWarnings().stream()
                .filter(w -> w.message.contains("ProtocolLib") && w.message.contains("PacketEvents")).count(), "the setup check must name both");
        String messages = joinAsAdmin();
        assertTrue(messages.lines().anyMatch(l -> l.contains("NOT installed") && l.contains("ProtocolLib") && l.contains("PacketEvents")),
                "the join warning must name both:\n" + messages);
    }

    @Test
    void packetEventsAloneIsUsedAndNothingIsMissing() throws Exception {
        MockBukkit.createMockPlugin("packetevents");
        Vanishpp plugin = MockBukkit.load(Vanishpp.class);
        assertTrue(plugin.getStartupWarnings().stream().noneMatch(w -> w.message.contains("ProtocolLib") || w.message.contains("PacketEvents")), "nothing is missing with PacketEvents");
        String messages = joinAsAdmin();
        assertFalse(messages.contains("ProtocolLib") || messages.contains("PacketEvents"), messages);
        assertTrue(packetEventsHides(plugin), "PacketEvents must filter packets when it is the only library");
        PlayerMock subject = (PlayerMock) server.getPlayer("HiddenStaff"), viewer = (PlayerMock) server.getPlayer("Observer");
        server.getPluginManager().disablePlugin(plugin);
        assertNotNull(packets.send(viewer, new WrapperPlayServerEntityHeadLook(subject.getEntityId(), 10f)), "a disabled Vanish++ must not filter any more");
    }

    /** PacketEvents reads its table of block states from a file at the first use, which must not be on a network thread. */
    @Test
    void theBlockTableIsLoadedAtStartup() {
        packets.close();
        packets = new PacketEventsFixture(ServerVersion.V_1_21_4); // no other test loads this version's table
        MockBukkit.createMockPlugin("packetevents");
        MockBukkit.load(Vanishpp.class);
        verify(PacketEvents.getAPI().getLogManager()).info(startsWith("Finished loading block mappings for V_1_21_4"));
    }

    @Test
    void theFiltersKnowWhichWorldAViewerIsIn() throws Exception {
        MockBukkit.createMockPlugin("packetevents");
        Vanishpp plugin = MockBukkit.load(Vanishpp.class);
        assertTrue(packetEventsHides(plugin));
        PlayerMock viewer = (PlayerMock) server.getPlayer("Observer");
        var bar = new WrapperPlayServerSystemChatMessage(true, Component.translatable("sleep.players_sleeping", Component.text(2), Component.text(3)));
        packets.send(viewer, bar);
        assertFalse(java.util.Arrays.equals(packets.before, packets.after), "control: the vanished player sleeps in the same world");
        var old = viewer.getWorld();
        viewer.setLocation(server.addSimpleWorld("elsewhere").getSpawnLocation());
        server.getPluginManager().callEvent(new PlayerChangedWorldEvent(viewer, old));
        packets.send(viewer, bar);
        assertArrayEquals(packets.before, packets.after, "nobody is vanished in the viewer's new world");
    }

    @Test
    void protocolLibIsUsedWhenBothAreInstalled() throws Exception {
        MockBukkit.createMockPlugin("packetevents");
        MockBukkit.createMockPlugin("ProtocolLib");
        ProtocolManager protocolLib = mock(ProtocolManager.class);
        try (var reflection = mockStatic(MinecraftReflection.class); var registry = mockStatic(PacketRegistry.class);
             var library = mockStatic(ProtocolLibrary.class)) {
            reflection.when(MinecraftReflection::getGameProfileClass).thenReturn(PacketVisibilityTest.Profile.class);
            reflection.when(MinecraftReflection::getEntityPlayerClass).thenReturn(PacketVisibilityTest.NativePlayer.class);
            reflection.when(() -> MinecraftReflection.getCraftBukkitClass("util.CraftMagicNumbers")).thenReturn(Object.class);
            reflection.when(MinecraftReflection::getIBlockDataClass).thenReturn(Object.class);
            library.when(ProtocolLibrary::getProtocolManager).thenReturn(protocolLib);
            registry.when(() -> PacketRegistry.isSupported(any())).thenReturn(true);
            Vanishpp plugin = MockBukkit.load(Vanishpp.class);
            verify(protocolLib, atLeastOnce()).addPacketListener(any());
            assertFalse(packetEventsHides(plugin), "PacketEvents must stay unused next to ProtocolLib");
        }
    }
}
