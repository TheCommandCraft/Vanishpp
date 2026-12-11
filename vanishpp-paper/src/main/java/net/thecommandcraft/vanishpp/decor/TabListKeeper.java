package net.thecommandcraft.vanishpp.decor;

import net.thecommandcraft.vanishpp.Vanishpp;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/**
 * {@code vanish-effects.hide-from-tab-list: false}: a vanished player's body is hidden as usual
 * ({@code hidePlayer}), but players who can't see them keep their tab-list entry.
 *
 * <p>{@code hidePlayer} always removes the tab entry, so this sends it back right after, with the server's own
 * packet ({@code ClientboundPlayerInfoUpdatePacket.createPlayerInitializing}). It remembers who got an entry this
 * way, so it can take it away again when the option is turned back on, and when the vanished player quits (the
 * server only tells players who could see them).
 */
public final class TabListKeeper {
    private final Vanishpp plugin;
    /** observer -> vanished players whose tab entry this class sent to that observer */
    private final Map<UUID, Set<UUID>> kept = new ConcurrentHashMap<>();
    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile boolean broken;

    private Method getHandle, initializing, send;
    private Field connection;
    private Constructor<?> remove;

    public TabListKeeper(Vanishpp plugin) {
        this.plugin = plugin;
    }

    private boolean keepEntries() {
        return !plugin.getConfigManager().hideFromTabList;
    }

    /** Call right after {@code observer.hidePlayer(subject)}; {@code wasVisible}: the observer could see them before. */
    public void afterHide(Player observer, Player subject, boolean wasVisible) {
        Set<UUID> entries = kept.computeIfAbsent(observer.getUniqueId(), k -> ConcurrentHashMap.newKeySet());
        if (wasVisible) entries.remove(subject.getUniqueId()); // hidePlayer just removed the entry
        if (keepEntries()) {
            if (entries.add(subject.getUniqueId()) && !sendAdd(observer, subject)) entries.remove(subject.getUniqueId());
        } else if (entries.remove(subject.getUniqueId())) {
            sendRemove(observer, subject.getUniqueId());
        }
    }

    /** The observer sees the subject normally again: the server sent the entry itself. */
    public void afterShow(Player observer, Player subject) {
        Set<UUID> entries = kept.get(observer.getUniqueId());
        if (entries != null) entries.remove(subject.getUniqueId());
    }

    /** A player quits: take their kept entry away from everyone who has it, and forget what they were sent. */
    public void quit(Player player) {
        UUID id = player.getUniqueId();
        kept.remove(id);
        for (Map.Entry<UUID, Set<UUID>> e : kept.entrySet()) {
            if (!e.getValue().remove(id)) continue;
            Player observer = Bukkit.getPlayer(e.getKey());
            if (observer != null) sendRemove(observer, id);
        }
    }

    public void clear() {
        kept.clear();
    }

    // ── packets ──

    private boolean sendAdd(Player observer, Player subject) {
        try {
            resolve(observer);
            Object packet = initializing.invoke(null, List.of(getHandle.invoke(subject)));
            send.invoke(connection.get(getHandle.invoke(observer)), packet);
            return true;
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    private void sendRemove(Player observer, UUID subject) {
        try {
            resolve(observer);
            send.invoke(connection.get(getHandle.invoke(observer)), remove.newInstance(List.of(subject)));
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void resolve(Player sample) throws ReflectiveOperationException {
        if (broken) throw new IllegalStateException("unsupported server");
        if (send != null) return;
        try {
            lookUp(sample);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            throw e;
        }
    }

    private void lookUp(Player sample) throws ReflectiveOperationException {
        ClassLoader cl = Bukkit.getServer().getClass().getClassLoader();
        String game = "net.minecraft.network.protocol.game.";
        Class<?> update = Class.forName(game + "ClientboundPlayerInfoUpdatePacket", false, cl);
        Method init = null;
        for (Method m : update.getMethods())
            if (m.getName().equals("createPlayerInitializing") && m.getParameterCount() == 1) init = m;
        if (init == null) throw new NoSuchMethodException("createPlayerInitializing");
        Class<?> packet = Class.forName("net.minecraft.network.protocol.Packet", false, cl);
        Method handle = sample.getClass().getMethod("getHandle");
        Field conn = Class.forName("net.minecraft.server.level.ServerPlayer", false, cl).getField("connection");
        Method sender = conn.getType().getMethod("send", packet);
        remove = Class.forName(game + "ClientboundPlayerInfoRemovePacket", false, cl).getConstructor(List.class);
        initializing = init;
        getHandle = handle;
        connection = conn;
        send = sender;
    }

    private void fail(Throwable t) {
        if (warned.compareAndSet(false, true))
            plugin.getLogger().log(Level.WARNING, broken
                    ? "hide-from-tab-list: false is not supported on this server, vanished players are removed from the tab list as usual."
                    : "hide-from-tab-list: a tab entry could not be sent.", t);
    }
}
