package net.thecommandcraft.vanishpp.hooks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataType;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.nbt.*;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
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
import net.kyori.adventure.text.TextComponent;
import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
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
    private static final int FLAGS_INDEX = 0, SILENT_INDEX = 4, METADATA_END = 255;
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
    /** The flags last sent to a staff member about a vanished player, before the change for staff. */
    private final Map<Pair, Byte> lastFlags = new ConcurrentHashMap<>();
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
        if (known == null) forgetPairs(uuid); // what is left from the player's last visit
        playerEntityIds.put(player.getEntityId(), uuid);
    }

    @Override
    public void uncachePlayer(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        online.remove(uuid);
        playerEntityIds.values().removeIf(uuid::equals);
        forgetPairs(uuid);
    }

    private void forgetPairs(UUID uuid) {
        Predicate<Pair> hasPlayer = pair -> pair.viewer().equals(uuid) || pair.subject().equals(uuid);
        showingAgain.keySet().removeIf(hasPlayer);
        lastFlags.keySet().removeIf(hasPlayer);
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
     * filter's own wrapper is always dropped: an unchanged packet keeps the server's own bytes, a changed one is written
     * here, and later listeners read it from there. A wrapper another plugin used before may hold changes that are not in
     * the packet yet. They are what the filter reads, and they are written here too, or a later listener that only reads
     * the packet would bring back what they took out. If that plugin told PacketEvents to discard them, its wrapper is
     * dropped, or a later listener would send them after all.
     */
    private void filter(PacketSendEvent event, String operation, boolean cancelOnFailure, Filter filter) {
        PacketWrapper<?> previous = event.needsReEncode() ? event.getLastUsedWrapper() : null;
        Object packet = event.getByteBuf(), copy = null;
        int start = ByteBufHelper.readerIndex(packet), end = ByteBufHelper.writerIndex(packet);
        boolean writing = false;
        try {
            byte[] changed = previous == null ? null : content(previous);
            if (changed != null) event.setByteBuf(copy = UnpooledByteBufAllocationHelper.wrappedBuffer(changed));
            event.setLastUsedWrapper(null);
            if (filter.apply(event)) changed = content(event.getLastUsedWrapper());
            event.setLastUsedWrapper(null);
            ByteBufHelper.readerIndex(packet, start);
            if (changed != null && !Arrays.equals(changed, ByteBufHelper.copyBytes(packet))) {
                writing = true;
                ByteBufHelper.writerIndex(packet, start);
                ByteBufHelper.writeBytes(packet, changed);
            }
        } catch (Exception | LinkageError error) {
            ByteBufHelper.writerIndex(packet, end);
            event.setLastUsedWrapper(previous);
            boolean cancel = cancelOnFailure || writing; // the packet still has what the change takes out, or is half written
            if (cancel) event.setCancelled(true);
            logFailure(operation, event, cancel, error);
        } finally {
            event.setByteBuf(packet);
            if (copy != null) ByteBufHelper.release(copy);
        }
    }

    /** What the wrapper would write into the packet. */
    private static byte[] content(PacketWrapper<?> wrapper) {
        Object own = wrapper.getBuffer(), buffer = UnpooledByteBufAllocationHelper.buffer();
        wrapper.setBuffer(buffer);
        try {
            wrapper.write();
            return ByteBufHelper.copyBytes(buffer);
        } finally {
            wrapper.setBuffer(own);
            ByteBufHelper.release(buffer);
        }
    }

    /**
     * Skips a chat text and returns its bytes, for {@link #writeText}. PacketEvents can't decode every text, loses parts
     * of some, and may open files to decode one. The filters don't need any.
     */
    private static Component readText(PacketWrapper<?> packet) {
        int start = ByteBufHelper.readerIndex(packet.getBuffer());
        packet.readNBTRaw();
        byte[] text = new byte[ByteBufHelper.readerIndex(packet.getBuffer()) - start];
        ByteBufHelper.getBytes(packet.getBuffer(), start, text);
        return Component.text(new String(text, StandardCharsets.ISO_8859_1));
    }

    private static void writeText(PacketWrapper<?> packet, Component text) {
        ByteBufHelper.writeBytes(packet.getBuffer(), ((TextComponent) text).content().getBytes(StandardCharsets.ISO_8859_1));
    }

    private static final class PlayerInfoPacket extends WrapperPlayServerPlayerInfoUpdate {
        private PlayerInfoPacket(PacketSendEvent event) { super(event); }
        @Override public Component readComponent() { return readText(this); }
        @Override public void writeComponent(Component text) { writeText(this, text); }
    }

    private static final class SuggestionsPacket extends WrapperPlayServerTabComplete {
        private SuggestionsPacket(PacketSendEvent event) { super(event); }
        @Override public Component readComponent() { return readText(this); }
        @Override public void writeComponent(Component text) { writeText(this, text); }
    }

    /**
     * A player's metadata up to the first value that is not of a {@link #SIMPLE} kind. From there on it is kept as it
     * came, for the same reasons as with texts.
     */
    private static final class MetadataPacket extends PacketWrapper<MetadataPacket> {
        private static final Set<EntityDataType<?>> SIMPLE = Set.of(EntityDataTypes.BYTE, EntityDataTypes.INT, EntityDataTypes.FLOAT,
                EntityDataTypes.BOOLEAN, EntityDataTypes.ENTITY_POSE, EntityDataTypes.OPTIONAL_ADV_COMPONENT);
        private int entityId; // no initial values: they would replace what the super constructor reads
        private List<EntityData<?>> data, added;
        private byte[] unread;
        private MetadataPacket(PacketSendEvent event) { super(event); }
        @Override public Component readComponent() { return readText(this); }
        @Override public void writeComponent(Component text) { writeText(this, text); }

        @Override
        @SuppressWarnings("unchecked")
        public void read() {
            entityId = readVarInt();
            data = new ArrayList<>();
            added = new ArrayList<>();
            unread = new byte[0];
            int start = ByteBufHelper.readerIndex(buffer);
            for (int index; (index = readUnsignedByte()) != METADATA_END; start = ByteBufHelper.readerIndex(buffer)) {
                var type = (EntityDataType<Object>) EntityDataTypes.getById(serverVersion.toClientVersion(), readVarInt());
                if (type == null || !SIMPLE.contains(type)) {
                    ByteBufHelper.readerIndex(buffer, start);
                    unread = Arrays.copyOf(ByteBufHelper.copyBytes(buffer), ByteBufHelper.readableBytes(buffer) - 1);
                    return;
                }
                data.add(new EntityData<>(index, type, type.read(this)));
            }
        }

        @Override
        public void write() {
            writeVarInt(entityId);
            data.forEach(this::write);
            ByteBufHelper.writeBytes(buffer, unread);
            added.forEach(this::write);
            writeByte(METADATA_END);
        }

        @SuppressWarnings("unchecked")
        private void write(EntityData<?> value) {
            writeByte(value.getIndex());
            writeVarInt(value.getType().getId(serverVersion.toClientVersion()));
            ((EntityDataType<Object>) value.getType()).write(this, value.getValue());
        }
    }

    private static final class ChatPacket extends WrapperPlayServerSystemChatMessage {
        private NBT text; // no initial value: it would replace what the super constructor reads
        private ChatPacket(PacketSendEvent event) { super(event); }
        @Override public Component readComponent() { text = readNBTRaw(); return Component.empty(); }
        @Override public void writeComponent(Component ignored) { writeNBTRaw(text); }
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
        if (current && allowed && plugin.voiceAudience.canSee(pair.viewer(), pair.subject()) && showingAgain.remove(pair, attempt)) {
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
                        && revealToStaff(new MetadataPacket(event), new Pair(event.getUser().getUUID(), subject));
            }
            default -> { return false; }
        }
    }

    /** Staff see a vanished player's body: not invisible, glowing if that is on, and not silent. */
    @SuppressWarnings("unchecked")
    private boolean revealToStaff(MetadataPacket packet, Pair pair) {
        boolean changed = false;
        for (EntityData<?> data : packet.data) {
            if (data.getIndex() == FLAGS_INDEX && data.getValue() instanceof Byte flags) {
                lastFlags.put(pair, flags);
                ((EntityData<Byte>) data).setValue(shownFlags(flags));
                changed |= shownFlags(flags) != flags;
            } else if (data.getIndex() == SILENT_INDEX && Boolean.TRUE.equals(data.getValue())) {
                ((EntityData<Boolean>) data).setValue(false);
                changed = true;
            }
        }
        if (packet.unread.length == 0) return changed;
        // Another plugin may have put them into what was not read. The client takes the last value, so they go to the end.
        packet.data.removeIf(data -> data.getIndex() == FLAGS_INDEX || data.getIndex() == SILENT_INDEX);
        packet.added.add(new EntityData<>(FLAGS_INDEX, EntityDataTypes.BYTE, shownFlags(lastFlags.getOrDefault(pair, (byte) 0))));
        packet.added.add(new EntityData<>(SILENT_INDEX, EntityDataTypes.BOOLEAN, false));
        return true;
    }

    private byte shownFlags(byte flags) {
        return (byte) (flags & ~INVISIBLE | (plugin.getConfigManager().staffGlowEnabled ? GLOWING : 0));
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
        var packet = new PlayerInfoPacket(event);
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
        var packet = new SuggestionsPacket(event);
        var kept = packet.getCommandMatches().stream()
                .filter(match -> !hidden.contains(match.getText().toLowerCase(Locale.ROOT)))
                .toList();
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
        if (vanished == 0) return false;
        if (!(new ChatPacket(event).text instanceof NBTCompound bar) || !SleepStatusPolicy.KEY.equals(bar.getStringTagValueOrNull("translate")))
            return false;
        NBT arguments = bar.getTagOrNull("with");
        List<String> numbers = arguments instanceof NBTIntArray ints ? Arrays.stream(ints.getValue()).mapToObj(String::valueOf).toList()
                : arguments instanceof NBTLongArray longs ? Arrays.stream(longs.getValue()).mapToObj(String::valueOf).toList()
                : arguments instanceof NBTList<?> list ? list.getTags().stream().map(PacketEventsManager::plain).toList() : List.of();
        int[] counts;
        try {
            counts = numbers.size() < 2 ? null
                    : SleepStatusPolicy.rewriteArgs(Integer.parseInt(numbers.get(0)), Integer.parseInt(numbers.get(1)), vanished);
        } catch (NumberFormatException notNumbers) {
            return false;
        }
        if (counts == null) return false;
        // Texts stay texts: numbers can take more room than there is.
        NBTList<NBTString> texts = NBTList.createStringList();
        for (int count : counts) texts.addTag(new NBTString(String.valueOf(count)));
        bar.setTag("with", arguments instanceof NBTList<?> ? texts : new NBTIntArray(counts));
        return true;
    }

    /** What a chat text without translations shows. In a list of different kinds, a part's own key can be empty. */
    private static String plain(NBT text) {
        if (text instanceof NBTNumber number) return number.getAsNumber().toString();
        if (text instanceof NBTString string) return string.getValue();
        if (text instanceof NBTList<?> parts) return parts.getTags().stream().map(PacketEventsManager::plain).collect(Collectors.joining());
        if (!(text instanceof NBTCompound part)) return "";
        return plain(part.getTagOrNull("")) + plain(part.getTagOrNull("text")) + plain(part.getTagOrNull("extra"));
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
