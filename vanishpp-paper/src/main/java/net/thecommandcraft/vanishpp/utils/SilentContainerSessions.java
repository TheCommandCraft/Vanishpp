package net.thecommandcraft.vanishpp.utils;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Openable;
import org.bukkit.Material;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Changed by one server thread at a time. Packet listeners read it on network threads without a lock, so everything they
 * need to know about a block is replaced as one value.
 */
public final class SilentContainerSessions {
    public record Session(UUID id, UUID viewer, Set<String> blocks) {}
    /** @param viewers who has the container open and must get its packets  @param closed the closed state of a barrel */
    private record Container(Set<UUID> viewers, BlockData closed) {}
    private final Map<UUID, Session> current = new HashMap<>();
    private final Map<UUID, Session> retained = new HashMap<>();
    private final Map<String, Container> containers = new ConcurrentHashMap<>();

    public Set<String> blocks() { return Collections.unmodifiableSet(containers.keySet()); }

    public static String key(UUID world, int x, int y, int z) { return world + ":" + x + "," + y + "," + z; }
    public static String key(Block block) { return key(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ()); }

    public synchronized Session open(UUID viewer, Set<String> keys, Block block) {
        Session session = new Session(UUID.randomUUID(), viewer, Set.copyOf(keys));
        current.put(viewer, session);
        retained.put(session.id(), session);
        BlockData closed = null;
        if (block.getType() == Material.BARREL) {
            closed = block.getBlockData().clone();
            if (closed instanceof Openable openable) openable.setOpen(false);
        }
        for (String key : session.blocks()) update(key, closed);
        return session;
    }

    public synchronized Session close(UUID viewer) { return current.remove(viewer); }

    public synchronized void retire(Session session) {
        if (session == null || retained.remove(session.id()) == null) return;
        current.remove(session.viewer(), session);
        for (String key : session.blocks()) update(key, null);
    }

    /** Publishes who has the block open now. Without a new closed state the known one stays. */
    private void update(String key, BlockData closed) {
        Set<UUID> viewers = new HashSet<>();
        for (Session session : retained.values()) if (session.blocks().contains(key)) viewers.add(session.viewer());
        if (viewers.isEmpty()) {
            containers.remove(key);
            return;
        }
        Container known = containers.get(key);
        containers.put(key, new Container(Set.copyOf(viewers), closed != null || known == null ? closed : known.closed()));
    }

    public boolean suppress(UUID viewer, UUID world, int x, int y, int z) {
        Container container = containers.get(key(world, x, y, z));
        return container != null && !container.viewers().contains(viewer);
    }

    /**
     * The same for a sound at this position, in eighths of a block as the packet has it. A barrel sounds from the middle
     * of its open side; facing east, up or south that is already the edge of the next block.
     */
    public boolean suppressSound(UUID viewer, UUID world, int x, int y, int z) {
        return suppress(viewer, world, x >> 3, y >> 3, z >> 3) || suppressSide(viewer, world, x, y, z, BlockFace.EAST)
                || suppressSide(viewer, world, x, y, z, BlockFace.UP) || suppressSide(viewer, world, x, y, z, BlockFace.SOUTH);
    }

    /** Whether the sound comes from the middle of this side of a silent barrel that opens there. */
    private boolean suppressSide(UUID viewer, UUID world, int x, int y, int z, BlockFace side) {
        int middleX = x - 4 * side.getModX(), middleY = y - 4 * side.getModY(), middleZ = z - 4 * side.getModZ();
        if ((middleX & 7) != 4 || (middleY & 7) != 4 || (middleZ & 7) != 4) return false;
        Container container = containers.get(key(world, middleX >> 3, middleY >> 3, middleZ >> 3));
        return container != null && !container.viewers().contains(viewer)
                && container.closed() instanceof Directional barrel && barrel.getFacing() == side;
    }

    public BlockData closedBarrel(UUID world, int x, int y, int z) {
        Container container = containers.get(key(world, x, y, z));
        return container == null || container.closed() == null ? null : container.closed().clone();
    }
}
