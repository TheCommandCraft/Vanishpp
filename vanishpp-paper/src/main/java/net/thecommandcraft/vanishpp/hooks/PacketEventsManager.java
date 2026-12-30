package net.thecommandcraft.vanishpp.hooks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import com.github.retrooper.packetevents.wrapper.status.server.WrapperStatusServerResponse;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import net.kyori.adventure.text.Component;
import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;

/**
 * The PacketEvents counterpart of {@link ProtocolLibManager}: filters the same packets, used when ProtocolLib is not
 * installed.
 *
 * <p>Everything here runs on network threads. It reads only concurrent state and the published permission facts, and
 * never the world. PacketEvents gives every viewer their own copy of a packet, so changing one never affects others.
 */
public class PacketEventsManager extends PacketListenerAbstract implements PacketHook {
    private static final long WARNING_INTERVAL_MS = 600_000L;
    private static final int FLAGS_INDEX = 0, SILENT_INDEX = 4;
    private static final byte INVISIBLE = 0x20, GLOWING = 0x40;

    private record Pair(UUID viewer, UUID subject) {}

    private final Vanishpp plugin;
    /** Player entity id -> player UUID, for online players only (never NPCs). */
    private final Map<Integer, UUID> playerEntityIds = new ConcurrentHashMap<>();
    private final Map<String, Long> lastFailures = new ConcurrentHashMap<>();
    private final Set<Pair> showingAgain = ConcurrentHashMap.newKeySet();

    public PacketEventsManager(Vanishpp plugin) {
        super(PacketListenerPriority.HIGHEST);
        this.plugin = plugin;
    }

    @Override
    public void load() {
        if (!Bukkit.getPluginManager().isPluginEnabled("packetevents"))
            throw new IllegalStateException("PacketEvents is installed but disabled");
        for (Player online : Bukkit.getOnlinePlayers()) cachePlayer(online);
        PacketEvents.getAPI().getEventManager().registerListener(this);
        plugin.getLogger().info("Hooked into PacketEvents.");
    }

    /** PacketEvents keeps the listeners of a disabled plugin, so a reload would leave the old one running. */
    @Override
    public void unload() {
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
    }

    @Override
    public void cachePlayer(Player player) {
        if (player != null) playerEntityIds.put(player.getEntityId(), player.getUniqueId());
    }

    @Override
    public void uncachePlayer(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        playerEntityIds.values().removeIf(uuid::equals);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.isCancelled()) return;
        if (event.getPacketType() == PacketType.Status.Server.RESPONSE) {
            filter(event, "server list", false, this::filterServerList);
            return;
        }
        if (!(event.getPacketType() instanceof PacketType.Play.Server type)) return;
        switch (type) {
            case SPAWN_ENTITY -> filter(event, "spawn", false, this::filterSpawn);
            case ENTITY_METADATA, ENTITY_EQUIPMENT, ENTITY_ANIMATION, ENTITY_EFFECT, ENTITY_VELOCITY, ENTITY_RELATIVE_MOVE,
                 ENTITY_RELATIVE_MOVE_AND_ROTATION, ENTITY_ROTATION, ENTITY_TELEPORT, ENTITY_POSITION_SYNC,
                 ENTITY_HEAD_LOOK, ENTITY_STATUS, COLLECT_ITEM, SET_PASSENGERS ->
                    filter(event, "entity", false, e -> filterEntity(e, type));
            case PLAYER_INFO_UPDATE -> filter(event, "player info", false, this::filterPlayerInfo);
            case TAB_COMPLETE -> filter(event, "suggestions", true, this::filterSuggestions);
            case SYSTEM_CHAT_MESSAGE -> filter(event, "sleep status", false, this::filterSleepStatus);
            case BLOCK_CHANGE, MULTI_BLOCK_CHANGE -> filter(event, "barrel", true, e -> filterBlocks(e, type));
            case BLOCK_ACTION, SOUND_EFFECT -> filter(event, "container", false, e -> filterContainer(e, type));
            default -> { }
        }
    }

    /** Edits a packet, or cancels it. Returns whether its content changed. */
    private interface Filter { boolean apply(PacketSendEvent event); }

    /**
     * Runs one filter. PacketEvents writes a packet again as soon as anyone has read it through a wrapper, so the
     * wrapper of an unchanged packet is dropped: the client then gets the server's own bytes.
     */
    private void filter(PacketSendEvent event, String operation, boolean cancelOnFailure, Filter filter) {
        PacketWrapper<?> previous = event.getLastUsedWrapper();
        try {
            if (filter.apply(event)) event.markForReEncode(true);
            else event.setLastUsedWrapper(previous);
        } catch (Exception | LinkageError error) {
            event.setLastUsedWrapper(previous);
            if (cancelOnFailure) event.setCancelled(true);
            logFailure(operation, event, cancelOnFailure, error);
        }
    }

    /** Reads the start of a packet without a wrapper, so movement packets are not decoded in full. */
    private static <T> T peek(PacketSendEvent event, Function<PacketWrapper<?>, T> reader) {
        Object buffer = event.getByteBuf();
        int start = ByteBufHelper.readerIndex(buffer);
        try {
            return reader.apply(PacketWrapper.createUniversalPacketWrapper(buffer, event.getServerVersion()));
        } finally {
            ByteBufHelper.readerIndex(buffer, start);
        }
    }

    // ── Who may see whom ──

    /** True when the subject is vanished and this viewer may not see them. Unknown permission facts hide. */
    private boolean mustHide(PacketSendEvent event, UUID subject) {
        return subject != null && !plugin.voiceAudience.canSee(event.getUser().getUUID(), subject);
    }

    private boolean mustHide(PacketSendEvent event, int entityId) {
        return mustHide(event, playerEntityIds.get(entityId));
    }

    /**
     * Permission facts are unknown for a moment after a permission change. The server sends a tab entry or a spawn only
     * once, so when one was dropped for that reason, the player is shown again after a live permission check.
     */
    private void showAgainIfUnknown(PacketSendEvent event, UUID subject) {
        Player viewer = event.getPlayer();
        if (viewer == null) return;
        UUID viewerId = viewer.getUniqueId();
        if (plugin.voiceAudience.facts(viewerId) != null && plugin.voiceAudience.facts(subject) != null) return;
        Pair pair = new Pair(viewerId, subject);
        if (!showingAgain.add(pair)) return;
        plugin.getVanishScheduler().runEntity(viewer, () -> {
            showingAgain.remove(pair);
            Player target = Bukkit.getPlayer(subject);
            if (target == null || !viewer.isOnline() || !plugin.getPermissionManager().canSee(viewer, target)) return;
            plugin.voiceAudience.publish(viewer);
            plugin.voiceAudience.publish(target);
            viewer.hidePlayer(plugin, target);
            plugin.showTo(viewer, target);
        }, () -> showingAgain.remove(pair));
    }

    // ── Entities ──

    private boolean filterSpawn(PacketSendEvent event) {
        UUID subject = peek(event, packet -> {
            int entityId = packet.readVarInt();
            UUID uuid = packet.readUUID();
            if (EntityTypes.getById(event.getServerVersion().toClientVersion(), packet.readVarInt()) != EntityTypes.PLAYER) return null;
            // Learned here as well as at join, because this packet can go out first. NPCs are not online players.
            if (Bukkit.getPlayer(uuid) != null) playerEntityIds.put(entityId, uuid);
            return uuid;
        });
        if (mustHide(event, subject)) {
            event.setCancelled(true);
            showAgainIfUnknown(event, subject);
        }
        return false;
    }

    private boolean filterEntity(PacketSendEvent event, PacketType.Play.Server type) {
        if (plugin.getRawVanishedPlayers().isEmpty()) return false;
        int entityId = peek(event, packet -> type == PacketType.Play.Server.ENTITY_STATUS ? packet.readInt() : packet.readVarInt());
        if (mustHide(event, entityId)) {
            event.setCancelled(true);
            return false;
        }
        switch (type) {
            case COLLECT_ITEM -> {
                if (mustHide(event, new WrapperPlayServerCollectItem(event).getCollectorEntityId())) event.setCancelled(true);
                return false;
            }
            case SET_PASSENGERS -> {
                var packet = new WrapperPlayServerSetPassengers(event);
                int[] kept = Arrays.stream(packet.getPassengers()).filter(id -> !mustHide(event, id)).toArray();
                if (kept.length == packet.getPassengers().length) return false;
                if (kept.length == 0) event.setCancelled(true);
                packet.setPassengers(kept);
                return true;
            }
            case ENTITY_METADATA -> {
                UUID subject = playerEntityIds.get(entityId);
                return subject != null && plugin.isVanished(subject) && !subject.equals(event.getUser().getUUID())
                        && revealToStaff(new WrapperPlayServerEntityMetadata(event));
            }
            default -> { return false; }
        }
    }

    /** Staff see a vanished player's body: not invisible, glowing if that is on, and not silent. */
    @SuppressWarnings("unchecked")
    private boolean revealToStaff(WrapperPlayServerEntityMetadata packet) {
        boolean changed = false;
        for (EntityData<?> data : packet.getEntityMetadata()) {
            if (data.getIndex() == FLAGS_INDEX && data.getValue() instanceof Byte flags) {
                byte shown = (byte) (flags & ~INVISIBLE);
                if (plugin.getConfigManager().staffGlowEnabled) shown |= GLOWING;
                ((EntityData<Byte>) data).setValue(shown);
                changed |= shown != flags;
            } else if (data.getIndex() == SILENT_INDEX && Boolean.TRUE.equals(data.getValue())) {
                ((EntityData<Boolean>) data).setValue(false);
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public void sendGlowMetadata(Player vanished) {
        if (!plugin.getConfigManager().staffGlowEnabled) return;
        for (Player observer : Bukkit.getOnlinePlayers()) {
            if (observer.equals(vanished) || !plugin.getPermissionManager().canSee(observer, vanished)) continue;
            if (!observer.canSee(vanished)) continue; // not yet shown
            var players = PacketEvents.getAPI().getPlayerManager();
            if (players.getChannel(observer) == null) continue; // another plugin's fake player
            players.sendPacket(observer, new WrapperPlayServerEntityMetadata(
                    vanished.getEntityId(), List.of(new EntityData<>(FLAGS_INDEX, EntityDataTypes.BYTE, GLOWING))));
        }
    }

    // ── Names ──

    private boolean filterPlayerInfo(PacketSendEvent event) {
        if (!plugin.getConfigManager().hideFromTabList || plugin.getRawVanishedPlayers().isEmpty()) return false;
        var packet = new WrapperPlayServerPlayerInfoUpdate(event);
        var result = VanishPlayerInfoPolicy.filter(packet.getEntries(),
                WrapperPlayServerPlayerInfoUpdate.PlayerInfo::getProfileId, id -> mustHide(event, id));
        if (!result.changed()) return false;
        if (packet.getActions().contains(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER))
            for (var entry : packet.getEntries())
                if (mustHide(event, entry.getProfileId())) showAgainIfUnknown(event, entry.getProfileId());
        if (result.cancel()) event.setCancelled(true);
        packet.setEntries(result.kept());
        return true;
    }

    private boolean filterSuggestions(PacketSendEvent event) {
        if (plugin.getRawVanishedPlayers().isEmpty()) return false;
        var packet = new WrapperPlayServerTabComplete(event);
        var kept = packet.getCommandMatches().stream().filter(match -> {
            Player named = Bukkit.getPlayerExact(match.getText());
            return named == null || !mustHide(event, named.getUniqueId());
        }).toList();
        if (kept.size() == packet.getCommandMatches().size()) return false;
        packet.setCommandMatches(kept);
        return true;
    }

    /** A fallback, like in {@link ProtocolLibManager}: PaperServerListPingEvent already adjusts the list. */
    private boolean filterServerList(PacketSendEvent event) {
        if (!plugin.getConfigManager().adjustServerListCount) return false;
        var packet = new WrapperStatusServerResponse(event);
        JsonObject status = packet.getComponent();
        if (!(status.get("players") instanceof JsonObject players)) return false;
        if (players.get("sample") instanceof JsonArray sample) {
            JsonArray kept = new JsonArray();
            for (JsonElement player : sample)
                if (!plugin.isVanished(UUID.fromString(player.getAsJsonObject().get("id").getAsString()))) kept.add(player);
            players.add("sample", kept);
        }
        players.addProperty("online", plugin.getPermissionManager().publicOnlineCount());
        packet.setComponent(status);
        return true;
    }

    private boolean filterSleepStatus(PacketSendEvent event) {
        Player viewer = event.getPlayer();
        if (viewer == null) return false;
        int vanished = 0;
        for (UUID uuid : plugin.getRawVanishedPlayers()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.getWorld().equals(viewer.getWorld())) vanished++;
        }
        if (vanished == 0) return false;
        var packet = new WrapperPlayServerSystemChatMessage(event);
        Component fixed = SleepStatusPolicy.rewrite(packet.getMessage(), vanished);
        if (fixed == null) return false;
        packet.setMessage(fixed);
        return true;
    }

    // ── Silent containers ──

    private boolean suppressed(Player viewer, int x, int y, int z) {
        return plugin.silentContainers.suppress(viewer.getUniqueId(), viewer.getWorld().getUID(), x, y, z);
    }

    /** Lid animations and sounds at a container that is open silently. */
    private boolean filterContainer(PacketSendEvent event, PacketType.Play.Server type) {
        Player viewer = event.getPlayer();
        if (viewer == null || plugin.silentlyOpenedBlocks.isEmpty()) return false;
        Vector3i at;
        if (type == PacketType.Play.Server.BLOCK_ACTION) at = peek(event, PacketWrapper::readBlockPosition);
        else {
            Vector3d sound = new WrapperPlayServerSoundEffect(event).getPosition();
            at = new Vector3i((int) Math.floor(sound.x), (int) Math.floor(sound.y), (int) Math.floor(sound.z));
        }
        if (suppressed(viewer, at.x, at.y, at.z)) event.setCancelled(true);
        return false;
    }

    /** Barrels show whether they are open in their block state: others keep the closed one. */
    private boolean filterBlocks(PacketSendEvent event, PacketType.Play.Server type) {
        Player viewer = event.getPlayer();
        if (viewer == null || plugin.silentlyOpenedBlocks.isEmpty()) return false;
        var version = event.getServerVersion().toClientVersion();
        if (type == PacketType.Play.Server.BLOCK_CHANGE) {
            var packet = new WrapperPlayServerBlockChange(event);
            Vector3i at = packet.getBlockPosition();
            BlockData closed = closedBarrel(viewer, at.x, at.y, at.z);
            if (closed == null || packet.getBlockState().getType() != StateTypes.BARREL) return false;
            packet.setBlockState(SpigotConversionUtil.fromBukkitBlockData(closed));
            return true;
        }
        boolean changed = false;
        for (var block : new WrapperPlayServerMultiBlockChange(event).getBlocks()) {
            BlockData closed = closedBarrel(viewer, block.getX(), block.getY(), block.getZ());
            if (closed == null || block.getBlockState(version).getType() != StateTypes.BARREL) continue;
            block.setBlockState(SpigotConversionUtil.fromBukkitBlockData(closed));
            changed = true;
        }
        return changed;
    }

    private BlockData closedBarrel(Player viewer, int x, int y, int z) {
        return suppressed(viewer, x, y, z) ? plugin.silentContainers.closedBarrel(viewer.getWorld().getUID(), x, y, z) : null;
    }

    /** One warning with a stack trace every 10 minutes per kind: this runs per packet, so it must not spam the log. */
    private void logFailure(String operation, PacketSendEvent event, boolean cancelled, Throwable error) {
        long now = System.currentTimeMillis();
        Long previous = lastFailures.get(operation);
        if (previous != null && now - previous < WARNING_INTERVAL_MS) return;
        lastFailures.put(operation, now);
        plugin.getLogger().log(Level.WARNING, "Failed to filter " + operation + " packet " + event.getPacketType().getName()
                + (cancelled ? "; cancelled to protect hidden identities." : "; sent it unchanged (the server itself still hides vanished players).")
                + " Further failures are hidden for 10 minutes.", error);
    }
}
