package net.thecommandcraft.vanishpp.scoreboard;

import be.seeseemelk.mockbukkit.MockBukkit;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerPosition;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerPositionAndRotation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerRotation;
import net.thecommandcraft.vanishpp.hooks.PacketEventsFixture;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.*;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PacketEventsMovementListenerTest {
    private PacketEventsFixture packets;

    @AfterEach
    void tearDown() {
        if (packets != null) packets.close();
        MockBukkit.unmock();
    }

    @Test
    void reportsEachMoveUntilItIsUnregistered() throws Exception {
        Player player = MockBukkit.mock().addPlayer("Vanished");
        packets = new PacketEventsFixture();
        List<Player> moves = new ArrayList<>();
        PacketEventsMovementListener listener = new PacketEventsMovementListener(moves::add);
        packets.receive(player, new WrapperPlayClientPlayerRotation(10f, 0f, true));
        assertEquals(List.of(), moves, "turning is not moving");
        packets.receive(player, new WrapperPlayClientPlayerPosition(new Vector3d(1, 64, 1), true));
        packets.receive(player, new WrapperPlayClientPlayerPositionAndRotation(new Vector3d(2, 64, 1), 10f, 0f, true));
        assertEquals(List.of(player, player), moves);
        listener.unregister();
        packets.receive(player, new WrapperPlayClientPlayerPosition(new Vector3d(3, 64, 1), true));
        assertEquals(2, moves.size());
    }
}
