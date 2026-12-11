package net.thecommandcraft.vanishpp.hooks;

import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Keeps vanished players out of Lunar Client's Team View (the teammate markers Apollo shows).
 *
 * <p>Apollo doesn't fill Team View itself: a team plugin sends every viewer the list of their teammates
 * ({@code TeamModule.updateTeamMembers}), usually every tick. Whichever plugin does it, every packet goes through
 * Apollo's {@code ApolloSendPacketEvent}. A team update that names a vanished player the viewer can't see is
 * cancelled and sent again without them. Apollo has no API for this, so it is done by reflection (tested with
 * Apollo 1.3.0); if Apollo changes, the hook is not loaded and logs one line.
 */
public final class ApolloHook {
    private static final String APOLLO = "com.lunarclient.apollo.";

    private final Vanishpp plugin;
    private final Plugin apollo;
    private final AtomicBoolean warned = new AtomicBoolean();
    private final Consumer<Object> listener = this::onSend;

    private Object bus;
    private Method unregister, getPacket, getPlayer, setCancelled, playerId, anyIs, unpack, pack, members, memberUuid,
            fromProtobuf, newBuilder, addAll, build, networkManager, sendPacket;
    private Class<?> sendEvent, updateMembers;

    public ApolloHook(Vanishpp plugin, Plugin apollo) {
        this.plugin = plugin;
        this.apollo = apollo;
    }

    public void register() throws ReflectiveOperationException {
        ClassLoader cl = apollo.getClass().getClassLoader();
        Class<?> busClass = Class.forName(APOLLO + "event.EventBus", true, cl);
        sendEvent = Class.forName(APOLLO + "event.ApolloSendPacketEvent", true, cl);
        updateMembers = Class.forName(APOLLO + "team.v1.UpdateTeamMembersMessage", true, cl);
        Class<?> any = Class.forName(APOLLO + "libs.protobuf.Any", true, cl);
        Class<?> message = Class.forName(APOLLO + "libs.protobuf.Message", true, cl);
        Class<?> member = Class.forName(APOLLO + "team.v1.TeamMember", true, cl);
        Class<?> uuid = Class.forName(APOLLO + "common.v1.Uuid", true, cl);
        Class<?> apolloPlayer = Class.forName(APOLLO + "player.ApolloPlayer", true, cl);
        Class<?> manager = Class.forName(APOLLO + "ApolloManager", true, cl);
        Class<?> network = Class.forName(APOLLO + "network.ApolloNetworkManager", true, cl);

        getPacket = sendEvent.getMethod("getPacket");
        getPlayer = sendEvent.getMethod("getPlayer");
        setCancelled = sendEvent.getMethod("setCancelled", boolean.class);
        playerId = apolloPlayer.getMethod("getUniqueId");
        anyIs = any.getMethod("is", Class.class);
        unpack = any.getMethod("unpack", Class.class);
        pack = any.getMethod("pack", message);
        members = updateMembers.getMethod("getMembersList");
        memberUuid = member.getMethod("getPlayerUuid");
        fromProtobuf = Class.forName(APOLLO + "network.NetworkTypes", true, cl).getMethod("fromProtobuf", uuid);
        newBuilder = updateMembers.getMethod("newBuilder");
        addAll = newBuilder.getReturnType().getMethod("addAllMembers", Iterable.class);
        build = newBuilder.getReturnType().getMethod("build");
        networkManager = manager.getMethod("getNetworkManager");
        sendPacket = network.getMethod("sendPacket", apolloPlayer, any);

        bus = busClass.getMethod("getBus").invoke(null);
        unregister = busClass.getMethod("unregister", Class.class, Consumer.class);
        busClass.getMethod("register", Class.class, Consumer.class).invoke(bus, sendEvent, listener);
    }

    public void unregister() {
        try {
            if (bus != null) unregister.invoke(bus, sendEvent, listener);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private void onSend(Object event) {
        try {
            Object packet = getPacket.invoke(event);
            if (!(boolean) anyIs.invoke(packet, updateMembers)) return;
            Object viewer = getPlayer.invoke(event);
            UUID viewerId = (UUID) playerId.invoke(viewer);
            List<?> all = (List<?>) members.invoke(unpack.invoke(packet, updateMembers));
            List<Object> kept = new ArrayList<>(all.size());
            for (Object m : all) {
                UUID id = (UUID) fromProtobuf.invoke(null, memberUuid.invoke(m));
                if (!hiddenFrom(viewerId, id)) kept.add(m);
            }
            if (kept.size() == all.size()) return;
            setCancelled.invoke(event, true);
            Object builder = newBuilder.invoke(null);
            addAll.invoke(builder, kept);
            // Goes through this listener again; nobody hidden is left in it, so it passes.
            sendPacket.invoke(networkManager.invoke(null), viewer, pack.invoke(null, build.invoke(builder)));
        } catch (Throwable t) {
            if (warned.compareAndSet(false, true))
                plugin.getLogger().log(Level.WARNING, "Apollo Team View: a team update could not be checked, it was sent unchanged.", t);
        }
    }

    private boolean hiddenFrom(UUID viewer, UUID subject) {
        return subject != null && !subject.equals(viewer) && plugin.isVanished(subject)
                && !plugin.voiceAudience.canSee(viewer, subject);
    }
}
