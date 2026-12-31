package net.thecommandcraft.vanishpp.hooks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.dialog.DialogTypes;
import com.github.retrooper.packetevents.protocol.dialog.action.ActionTypes;
import com.github.retrooper.packetevents.protocol.dialog.body.DialogBodyTypes;
import com.github.retrooper.packetevents.protocol.dialog.input.InputControlTypes;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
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

import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * The PacketEvents counterpart of {@link ProtocolLibManager}: does the same, used when ProtocolLib is not installed.
 *
 * <p>The packet filters run on network threads. They read only state that the server's own threads publish (who is
 * online and in which world, the permission facts, the silent containers), never a player or the world.
 * PacketEvents gives every viewer their own copy of a packet, so changing one never affects others.
 */
public class PacketEventsManager extends PacketListenerAbstract implements PacketHook {
    private static final long WARNING_INTERVAL_MS = 600_000L;
    /** How often showing a player again is tried, one tick apart, while permission facts are missing. */
    private static final int SHOW_AGAIN_TRIES = 40;
    private static final int FLAGS_INDEX = 0, SILENT_INDEX = 4;
    private static final byte INVISIBLE = 0x20, GLOWING = 0x40;

    /** Volume, pitch and seed: what follows the position in a sound packet. */
    private static final int SOUND_TAIL = 4 + 4 + 8, SOUND_POSITION = 3 * 4;

    private record Online(String name, UUID world) {}
    private record Pair(UUID viewer, UUID subject) {}

    private final Vanishpp plugin;
    /** The online players, updated when they join, respawn, change world or leave. */
    private final Map<UUID, Online> online = new ConcurrentHashMap<>();
    /** Player entity id -> player UUID, for online players only (never NPCs). */
    private final Map<Integer, UUID> playerEntityIds = new ConcurrentHashMap<>();
    private final Map<String, Long> lastFailures = new ConcurrentHashMap<>();
    /** The attempts to show a player again; one that is no longer in here has ended. */
    private final Map<Pair, Object> showingAgain = new ConcurrentHashMap<>();

    public PacketEventsManager(Vanishpp plugin) {
        super(PacketListenerPriority.HIGHEST);
        this.plugin = plugin;
    }

    @Override
    public void load() {
        if (!Bukkit.getPluginManager().isPluginEnabled("packetevents"))
            throw new IllegalStateException("PacketEvents is installed but disabled");
        for (Player player : Bukkit.getOnlinePlayers()) cachePlayer(player);
        // PacketEvents reads each of these tables from a file at the first use: here, not on a network thread.
        ClientVersion version = PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        WrappedBlockState.getDefaultState(version, StateTypes.BARREL);
        EntityTypes.getById(version, 0);
        EntityDataTypes.getById(version, 0);
        ParticleTypes.getById(version, 0); // potion effects in a player's metadata
        // What a dialog in a tooltip or a display name needs.
        DialogTypes.getRegistry();
        DialogBodyTypes.getRegistry();
        InputControlTypes.getRegistry();
        ActionTypes.getRegistry();
        ItemTypes.getRegistry();
        ComponentTypes.getRegistry();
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
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        Online known = online.put(uuid, new Online(player.getName().toLowerCase(Locale.ROOT), player.getWorld().getUID()));
        if (known == null) endShowingAgain(uuid); // what is left from the player's last visit
        playerEntityIds.put(player.getEntityId(), uuid);
    }

    @Override
    public void uncachePlayer(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        online.remove(uuid);
        playerEntityIds.values().removeIf(uuid::equals);
        endShowingAgain(uuid);
    }

    private void endShowingAgain(UUID uuid) {
        showingAgain.keySet().removeIf(pair -> pair.viewer().equals(uuid) || pair.subject().equals(uuid));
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
     * wrapper of an unchanged packet is dropped: the client then gets the server's own bytes. A wrapper another plugin
     * used before may hold changes that are not in those bytes yet. The filter then reads a copy with those changes.
     * If that plugin told PacketEvents to discard them, its wrapper is dropped, or a later listener would send them after
     * all. The packet itself is only written by PacketEvents.
     */
    private void filter(PacketSendEvent event, String operation, boolean cancelOnFailure, Filter filter) {
        PacketWrapper<?> previous = event.needsReEncode() ? event.getLastUsedWrapper() : null;
        Object packet = event.getByteBuf(), copy = null;
        try {
            if (previous != null) {
                copy = UnpooledByteBufAllocationHelper.buffer();
                writeTo(copy, previous);
                event.setByteBuf(copy);
            } else event.setLastUsedWrapper(null);
            if (filter.apply(event)) {
                event.getLastUsedWrapper().setBuffer(packet);
                event.markForReEncode(true);
            } else event.setLastUsedWrapper(previous);
        } catch (Exception | LinkageError error) {
            event.setLastUsedWrapper(previous);
            if (cancelOnFailure) event.setCancelled(true);
            logFailure(operation, event, cancelOnFailure, error);
        } finally {
            event.setByteBuf(packet);
            if (copy != null) ByteBufHelper.release(copy);
        }
    }

    private static void writeTo(Object buffer, PacketWrapper<?> wrapper) {
        Object own = wrapper.getBuffer();
        wrapper.setBuffer(buffer);
        try {
            wrapper.write();
        } finally {
            wrapper.setBuffer(own);
        }
    }

    /**
     * The whole packet as text, to look for something in it. Reading a packet with chat text through a wrapper builds all
     * of that text, so it only happens when the packet has what the filter looks for.
     */
    private static String content(PacketSendEvent event, Charset charset) {
        return new String(ByteBufHelper.copyBytes(event.getByteBuf()), charset);
    }

    private static String bytes(UUID uuid) {
        return new String(ByteBuffer.allocate(16).putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits()).array(),
                StandardCharsets.ISO_8859_1);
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
     * The published permission facts can be missing or old for a moment after a permission change. The server sends a tab
     * entry or a spawn only once, so after dropping one, the facts are published again and a live check follows on the
     * viewer's own thread. If the viewer may see the player after all, the server is made to send the player again.
     */
    private void showAgainIfAllowed(PacketSendEvent event, UUID subject) {
        Player viewer = event.getPlayer();
        if (viewer == null) return;
        Pair pair = new Pair(event.getUser().getUUID(), subject);
        Object attempt = new Object();
        if (showingAgain.putIfAbsent(pair, attempt) != null) return;
        plugin.getVanishScheduler().runEntity(viewer,
                () -> plugin.getVanishScheduler().runLaterEntity(viewer, () -> showAgain(viewer, pair, attempt, SHOW_AGAIN_TRIES), 1L),
                () -> showingAgain.remove(pair, attempt));
    }

    /** On Folia the subject's level comes from their own thread, so the decision waits until that has published it. */
    private void showAgain(Player viewer, Pair pair, Object attempt, int tries) {
        Player subject = Bukkit.getPlayer(pair.subject());
        if (subject == null || !viewer.isOnline()) showingAgain.remove(pair, attempt);
        else plugin.voiceAudience.publish(subject, published ->
                plugin.getVanishScheduler().runEntityNow(viewer, () -> showAgain(viewer, subject, pair, attempt, published, tries)));
    }

    /** Runs on the viewer's thread. */
    private void showAgain(Player viewer, Player subject, Pair pair, Object attempt, boolean published, int tries) {
        plugin.voiceAudience.publish(viewer);
        var facts = plugin.voiceAudience.facts(pair.subject());
        boolean allowed = published && plugin.getPermissionManager().canSee(viewer, subject);
        // Last: a player who leaves meanwhile ends the attempt before they stop being vanished.
        boolean current = showingAgain.get(pair) == attempt && viewer.isOnline() && subject.isOnline();
        if (current && allowed && plugin.voiceAudience.canSee(pair.viewer(), pair.subject())) {
            showingAgain.remove(pair, attempt);
            viewer.hidePlayer(plugin, subject);
            plugin.showTo(viewer, subject);
            return;
        }
        // A refusal only counts when the subject's facts were there and stayed the same meanwhile.
        boolean refused = published && !allowed && facts != null && facts == plugin.voiceAudience.facts(pair.subject());
        if (!current || refused || tries == 0) showingAgain.remove(pair, attempt);
        else plugin.getVanishScheduler().runLaterEntity(viewer, () -> showAgain(viewer, pair, attempt, tries - 1), 1L);
    }

    // ── Entities ──

    private boolean filterSpawn(PacketSendEvent event) {
        UUID subject = peek(event, packet -> {
            int entityId = packet.readVarInt();
            UUID uuid = packet.readUUID();
            if (EntityTypes.getById(event.getServerVersion().toClientVersion(), packet.readVarInt()) != EntityTypes.PLAYER) return null;
            // Learned here as well as at join, because this packet can go out first. NPCs are not online players.
            if (online.containsKey(uuid)) playerEntityIds.put(entityId, uuid);
            return uuid;
        });
        if (mustHide(event, subject)) {
            event.setCancelled(true);
            showAgainIfAllowed(event, subject);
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
        String content = content(event, StandardCharsets.ISO_8859_1);
        if (plugin.getRawVanishedPlayers().stream().noneMatch(id -> content.contains(bytes(id)) && mustHide(event, id))) return false;
        var packet = new WrapperPlayServerPlayerInfoUpdate(event);
        List<UUID> hidden = new ArrayList<>();
        var result = VanishPlayerInfoPolicy.filter(packet.getEntries(),
                WrapperPlayServerPlayerInfoUpdate.PlayerInfo::getProfileId, id -> mustHide(event, id) && hidden.add(id));
        if (!result.changed()) return false;
        if (packet.getActions().contains(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER))
            for (UUID subject : hidden) showAgainIfAllowed(event, subject);
        if (result.cancel()) event.setCancelled(true);
        packet.setEntries(result.kept());
        return true;
    }

    private boolean filterSuggestions(PacketSendEvent event) {
        if (plugin.getRawVanishedPlayers().isEmpty()) return false;
        Set<String> hidden = new HashSet<>();
        online.forEach((uuid, player) -> { if (mustHide(event, uuid)) hidden.add(player.name()); });
        if (hidden.isEmpty()) return false;
        String content = content(event, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        if (hidden.stream().noneMatch(content::contains)) return false;
        var packet = new WrapperPlayServerTabComplete(event);
        var kept = packet.getCommandMatches().stream()
                .filter(match -> !hidden.contains(match.getText().toLowerCase(Locale.ROOT)))
                .collect(Collectors.toCollection(ArrayList::new)); // later listeners may change the list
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
        boolean changed = false;
        if (players.get("sample") instanceof JsonArray sample) {
            JsonArray kept = new JsonArray();
            for (JsonElement player : sample)
                if (!plugin.isVanished(UUID.fromString(player.getAsJsonObject().get("id").getAsString()))) kept.add(player);
            changed = kept.size() != sample.size();
            players.add("sample", kept);
        }
        long visible = online.keySet().stream().filter(uuid -> !plugin.isVanished(uuid)).count();
        if (!changed && players.get("online") != null && players.get("online").getAsLong() == visible) return false;
        players.addProperty("online", visible);
        packet.setComponent(status);
        return true;
    }

    private boolean filterSleepStatus(PacketSendEvent event) {
        Online viewer = online.get(event.getUser().getUUID());
        if (viewer == null || plugin.getRawVanishedPlayers().isEmpty()) return false;
        int vanished = 0;
        for (var player : online.entrySet())
            if (player.getValue().world().equals(viewer.world()) && plugin.isVanished(player.getKey())) vanished++;
        if (vanished == 0 || !content(event, StandardCharsets.UTF_8).contains(SleepStatusPolicy.KEY)) return false;
        var packet = new WrapperPlayServerSystemChatMessage(event);
        Component fixed = SleepStatusPolicy.rewrite(packet.getMessage(), vanished);
        if (fixed == null) return false;
        packet.setMessage(fixed);
        return true;
    }

    // ── Silent containers ──

    private boolean suppressed(PacketSendEvent event, Online viewer, int x, int y, int z) {
        return plugin.silentContainers.suppress(event.getUser().getUUID(), viewer.world(), x, y, z);
    }

    /** Lid animations and sounds at a container that is open silently. */
    private boolean filterContainer(PacketSendEvent event, PacketType.Play.Server type) {
        Online viewer = online.get(event.getUser().getUUID());
        if (viewer == null || plugin.silentlyOpenedBlocks.isEmpty()) return false;
        boolean sound = type == PacketType.Play.Server.SOUND_EFFECT;
        Vector3i at = peek(event, !sound ? PacketWrapper::readBlockPosition : packet -> {
            // Eighths of a block as integers, counted from the end; the wrapper rounds them at large coordinates.
            ByteBufHelper.skipBytes(packet.buffer, ByteBufHelper.readableBytes(packet.buffer) - SOUND_TAIL - SOUND_POSITION);
            return new Vector3i(packet.readInt(), packet.readInt(), packet.readInt());
        });
        if (sound ? plugin.silentContainers.suppressSound(event.getUser().getUUID(), viewer.world(), at.x, at.y, at.z)
                : suppressed(event, viewer, at.x, at.y, at.z)) event.setCancelled(true);
        return false;
    }

    /** Barrels show whether they are open in their block state: others keep the closed one. */
    private boolean filterBlocks(PacketSendEvent event, PacketType.Play.Server type) {
        Online viewer = online.get(event.getUser().getUUID());
        if (viewer == null || plugin.silentlyOpenedBlocks.isEmpty()) return false;
        var version = event.getServerVersion().toClientVersion();
        if (type == PacketType.Play.Server.BLOCK_CHANGE) {
            var packet = new WrapperPlayServerBlockChange(event);
            Vector3i at = packet.getBlockPosition();
            BlockData closed = closedBarrel(event, viewer, at.x, at.y, at.z);
            if (closed == null || packet.getBlockState().getType() != StateTypes.BARREL) return false;
            packet.setBlockState(SpigotConversionUtil.fromBukkitBlockData(closed));
            return true;
        }
        boolean changed = false;
        for (var block : new WrapperPlayServerMultiBlockChange(event).getBlocks()) {
            BlockData closed = closedBarrel(event, viewer, block.getX(), block.getY(), block.getZ());
            if (closed == null || block.getBlockState(version).getType() != StateTypes.BARREL) continue;
            block.setBlockState(SpigotConversionUtil.fromBukkitBlockData(closed));
            changed = true;
        }
        return changed;
    }

    private BlockData closedBarrel(PacketSendEvent event, Online viewer, int x, int y, int z) {
        return suppressed(event, viewer, x, y, z) ? plugin.silentContainers.closedBarrel(viewer.world(), x, y, z) : null;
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
