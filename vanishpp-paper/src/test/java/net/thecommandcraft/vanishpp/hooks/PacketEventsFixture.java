package net.thecommandcraft.vanishpp.hooks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.settings.PacketEventsSettings;
import com.github.retrooper.packetevents.util.EventCreationUtil;
import com.github.retrooper.packetevents.util.LogManager;
import com.github.retrooper.packetevents.util.PacketEventsImplHelper;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import io.github.retrooper.packetevents.manager.server.ServerManagerImpl;
import io.github.retrooper.packetevents.netty.NettyManagerImpl;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.mockito.Mockito.*;

/** Runs packets through PacketEvents' own event manager, readers and writers, without a server. */
public final class PacketEventsFixture implements AutoCloseable {
    public static final ServerVersion VERSION = ServerVersion.V_1_21_11;
    final EventManager events = new EventManager();
    final PlayerManager players = mock(PlayerManager.class);
    /** The bytes of the last packet as they went in and as they came out. */
    byte[] before, after;
    /** The buffer the server or another plugin sends the packet in. Not each one can grow, or be written at all. */
    UnaryOperator<ByteBuf> sentIn = UnaryOperator.identity();
    private final ServerVersion version;
    /** The files PacketEvents read, each once per JVM at the first use of what is in it. */
    private final List<String> filesRead = new ArrayList<>();

    public PacketEventsFixture() { this(VERSION); }

    public PacketEventsFixture(ServerVersion version) {
        this.version = version;
        PacketEventsAPI<?> api = mock(PacketEventsAPI.class);
        when(api.getEventManager()).thenReturn(events);
        when(api.getSettings()).thenReturn(new PacketEventsSettings().customResourceProvider(path -> {
            filesRead.add(path);
            return PacketEventsSettings.class.getClassLoader().getResourceAsStream(path);
        }));
        when(api.getLogManager()).thenReturn(mock(LogManager.class));
        when(api.getNettyManager()).thenReturn(new NettyManagerImpl());
        when(api.getPlayerManager()).thenReturn(players);
        when(players.getChannel(any())).thenReturn(new EmbeddedChannel());
        when(api.isInitialized()).thenReturn(true);
        when(api.getServerManager()).thenReturn(new ServerManagerImpl() {
            @Override public ServerVersion getVersion() { return version; }
        });
        PacketEvents.setAPI(api);
        PacketType.prepare();
    }

    /** Sends one packet to the viewer. Returns what their client gets, ready for a wrapper to read, or null when nothing. */
    PacketSendEvent send(Player viewer, PacketWrapper<?> packet) throws Exception {
        ConnectionState state = packet.getPacketTypeData().getPacketType() instanceof PacketType.Status.Server
                ? ConnectionState.STATUS : ConnectionState.PLAY;
        User user = new User(new EmbeddedChannel(), state, version.toClientVersion(),
                viewer == null ? new UserProfile(null, null) : new UserProfile(viewer.getUniqueId(), viewer.getName()));
        ByteBuf buffer = Unpooled.buffer();
        packet.setBuffer(buffer);
        packet.writeVarInt(packet.getNativePacketId());
        packet.write();
        before = bytes(buffer);
        buffer = sentIn.apply(buffer);
        filesRead.clear();
        PacketEventsImplHelper.handleClientBoundPacket(user.getChannel(), user, viewer, buffer, true, state);
        after = bytes(buffer);
        if (!filesRead.isEmpty()) throw new AssertionError("files read on a network thread: " + filesRead);
        return buffer.isReadable() ? EventCreationUtil.createSendEvent(user.getChannel(), user, viewer, buffer, true, state) : null;
    }

    /** Hands one packet from the player's client to the listeners. */
    public void receive(Player player, PacketWrapper<?> packet) throws Exception {
        User user = new User(new EmbeddedChannel(), ConnectionState.PLAY, version.toClientVersion(),
                new UserProfile(player.getUniqueId(), player.getName()));
        ByteBuf buffer = Unpooled.buffer();
        packet.setBuffer(buffer);
        packet.writeVarInt(packet.getNativePacketId());
        packet.write();
        PacketEventsImplHelper.handleServerBoundPacket(user.getChannel(), user, player, buffer, true, ConnectionState.PLAY);
    }

    private static byte[] bytes(ByteBuf buffer) {
        byte[] out = new byte[buffer.readableBytes()];
        buffer.getBytes(buffer.readerIndex(), out);
        return out;
    }

    /** Call it after MockBukkit.unmock(): the plugin takes its listeners out when it is disabled. */
    @Override
    public void close() { PacketEvents.setAPI(null); }
}
