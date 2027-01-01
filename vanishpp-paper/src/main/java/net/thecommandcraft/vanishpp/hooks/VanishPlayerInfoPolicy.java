package net.thecommandcraft.vanishpp.hooks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Pure decision logic for scrubbing {@code PLAYER_INFO}/{@code PLAYER_INFO_UPDATE} packets,
 * shared by {@link ProtocolLibManager} and {@link PacketEventsManager} and unit-tested without
 * either library's packet types.
 *
 * <p>This is a backstop against Bukkit's {@code hidePlayer()} being a one-shot removal at the
 * moment visibility changes: it does not stop a later {@code PLAYER_INFO} packet - from
 * another plugin re-syncing its own tab entries, or from any packet path that bypasses
 * Bukkit's per-viewer entity tracking entirely - from re-including a vanished player's
 * tab-list entry for a non-seer observer.
 */
final class VanishPlayerInfoPolicy {

    /** Result of filtering one packet's entry list for one observer. */
    record FilterResult<T>(List<T> kept, boolean changed) {
        /** Non-staff clients must never learn a vanished player's entry exists at all - if
         *  every entry was removed, the whole packet should be cancelled rather than sent
         *  with an empty list. */
        boolean cancel() {
            return changed && kept.isEmpty();
        }
    }

    private VanishPlayerInfoPolicy() {
    }

    /**
     * @param entries           the packet's entries, in order (never null)
     * @param idExtractor       extracts the profile UUID from one entry (may return null for
     *                          an entry with no identifiable profile - such entries are kept)
     * @param currentlyVanished predicate: is this UUID currently vanished?
     */
    static <T> FilterResult<T> filter(List<T> entries, Function<T, UUID> idExtractor,
                                       Predicate<UUID> currentlyVanished) {
        List<T> kept = new ArrayList<>();
        boolean changed = false;
        for (T entry : entries) {
            UUID id = idExtractor.apply(entry);
            if (id != null && currentlyVanished.test(id)) {
                changed = true;
            } else {
                kept.add(entry);
            }
        }
        return new FilterResult<>(kept, changed);
    }
}
