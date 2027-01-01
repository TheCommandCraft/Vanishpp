package net.thecommandcraft.vanishpp.scoreboard;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/**
 * The PacketEvents counterpart of {@link ScoreboardMovementListener}.
 * Kept in a separate class so VanishScoreboard can load without PacketEvents on the classpath.
 */
class PacketEventsMovementListener extends PacketListenerAbstract {
    private final Consumer<Player> moved;

    /** @param moved called on a network thread for every movement packet */
    PacketEventsMovementListener(Consumer<Player> moved) {
        this.moved = moved;
        PacketEvents.getAPI().getEventManager().registerListener(this);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.PLAYER_POSITION
                && event.getPacketType() != PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION) return;
        Player player = event.getPlayer();
        if (player != null) moved.accept(player);
    }

    void unregister() {
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
    }
}
