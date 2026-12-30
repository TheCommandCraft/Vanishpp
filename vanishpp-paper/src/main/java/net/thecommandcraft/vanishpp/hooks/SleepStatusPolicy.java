package net.thecommandcraft.vanishpp.hooks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.List;

/**
 * Corrects the vanilla "X/Y players are sleeping" action bar, for either packet library.
 *
 * <p>{@code setSleepingIgnored(true)} marks a vanished player as sleeping, so the server counts them in both numbers:
 * "2/3" for a world with one vanished player and one real sleeper among three online, instead of "1/2".
 */
final class SleepStatusPolicy {
    private static final String KEY = "sleep.players_sleeping";

    private SleepStatusPolicy() {}

    /** The message with the vanished players taken out of both counts, or null when it stays as it is. */
    static Component rewrite(Component message, int vanishedCount) {
        if (!(message instanceof TranslatableComponent bar) || !KEY.equals(bar.key()) || bar.arguments().size() < 2) return null;
        int[] counts;
        try {
            counts = rewriteArgs(count(bar, 0), count(bar, 1), vanishedCount);
        } catch (NumberFormatException notNumbers) {
            return null;
        }
        return counts == null ? null
                : Component.translatable(KEY, bar.style(), List.of(Component.text(counts[0]), Component.text(counts[1])));
    }

    /** Uses arguments(), because newer Adventure versions no longer have args(). */
    private static int count(TranslatableComponent bar, int argument) {
        return Integer.parseInt(PlainTextComponentSerializer.plainText().serialize(bar.arguments().get(argument).asComponent()));
    }

    /** Both counts without the vanished players, never below 1; null when nothing changes. */
    static int[] rewriteArgs(int numerator, int denominator, int vanishedCount) {
        if (vanishedCount <= 0)
            return null;
        int newNum = Math.max(1, numerator - vanishedCount);
        int newDen = Math.max(1, denominator - vanishedCount);
        if (newNum == numerator && newDen == denominator)
            return null;
        return new int[]{newNum, newDen};
    }
}
