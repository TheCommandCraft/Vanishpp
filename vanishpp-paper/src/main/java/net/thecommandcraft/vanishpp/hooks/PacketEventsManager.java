package net.thecommandcraft.vanishpp.hooks;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.entity.Player;

/** The PacketEvents counterpart of {@link ProtocolLibManager}. */
public class PacketEventsManager extends PacketListenerAbstract implements PacketHook {
    public PacketEventsManager(Vanishpp plugin) {}

    @Override public void load() {}
    @Override public void unload() {}
    @Override public void cachePlayer(Player player) {}
    @Override public void uncachePlayer(Player player) {}
    @Override public void sendGlowMetadata(Player vanished) {}
}
