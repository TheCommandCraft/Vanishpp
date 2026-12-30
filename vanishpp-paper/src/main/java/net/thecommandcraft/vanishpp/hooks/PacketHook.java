package net.thecommandcraft.vanishpp.hooks;

import org.bukkit.entity.Player;

/**
 * What Vanish++ needs from a packet library. {@link ProtocolLibManager} and {@link PacketEventsManager} filter the same
 * packets; only one of them is ever loaded. This type names no library class, so it loads without either installed.
 */
public interface PacketHook {
    void load();

    /** Takes the packet listeners out again (plugin disable). */
    void unload();

    /** Records a player's current entity id, and what else the filters need to know. Safe to call repeatedly. */
    void cachePlayer(Player player);

    /** Forgets every entity id ever recorded for a quitting player. */
    void uncachePlayer(Player player);

    /** Sends the glow flag of a vanished player to everyone who may see them. */
    void sendGlowMetadata(Player vanished);
}
