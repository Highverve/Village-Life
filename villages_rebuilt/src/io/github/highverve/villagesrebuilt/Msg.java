package io.github.highverve.villagesrebuilt;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * How the village's messages look: white text, with a little markup for the parts worth picking out.
 * <ul>
 * <li>{@code [[Oakvale]]}: gold accent, for names (villages, villagers, buildings, designs, items) and amounts that
 * matter (emeralds, blocks short, days).</li>
 * <li>{@code **Palisade finished**}: bold, for the headline of a big moment. Sparingly.</li>
 * <li>{@code ~~Rename it at the bell.~~}: gray italic, for hints and how-tos.</li>
 * <li>{@code !!12 blocks short!!}: yellow, for the part of a message that is a problem.</li>
 * </ul>
 * Markers can nest ({@code **[[Oakvale]] is founded**}). Names put into a message go through {@link #g} and the
 * others, which strip markers out of the name itself. The same markup works in chat, the action bar and Ledger
 * notices (the client reads it too).
 */
public final class Msg {
    public static final int WHITE = 0xFFFFFF;
    public static final int GOLD = 0xFFAA00;
    public static final int HINT = 0xAAAAAA;
    public static final int WARN = 0xFFFF55;

    private Msg() {
    }

    /** A message in white with its markup applied. */
    public static MutableComponent of(String s) {
        return of(s, WHITE);
    }

    /** A message whose plain parts are {@code base} (for one that is all a warning, say), with its markup applied. */
    public static MutableComponent of(String s, int base) {
        MutableComponent out = Component.empty();
        boolean gold = false, bold = false, hint = false, warn = false;
        StringBuilder buf = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            String two = i + 1 < s.length() ? s.substring(i, i + 2) : "";
            boolean mark = true;
            switch (two) {
                case "[[" -> {
                    flush(out, buf, base, gold, bold, hint, warn);
                    gold = true;
                }
                case "]]" -> {
                    flush(out, buf, base, gold, bold, hint, warn);
                    gold = false;
                }
                case "**" -> {
                    flush(out, buf, base, gold, bold, hint, warn);
                    bold = !bold;
                }
                case "~~" -> {
                    flush(out, buf, base, gold, bold, hint, warn);
                    hint = !hint;
                }
                case "!!" -> {
                    flush(out, buf, base, gold, bold, hint, warn);
                    warn = !warn;
                }
                default -> mark = false;
            }
            if (mark) {
                i += 2;
            } else {
                buf.append(s.charAt(i++));
            }
        }
        flush(out, buf, base, gold, bold, hint, warn);
        return out;
    }

    private static void flush(MutableComponent out, StringBuilder buf, int base, boolean gold, boolean bold,
            boolean hint, boolean warn) {
        if (buf.isEmpty()) {
            return;
        }
        int c = warn ? WARN : gold ? GOLD : hint ? HINT : base;
        out.append(Component.literal(buf.toString()).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(c))
                .withBold(bold).withItalic(hint)));
        buf.setLength(0);
    }

    /** {@code s} as a gold accent. */
    public static String g(Object s) {
        return "[[" + clean(s) + "]]";
    }

    /** {@code s} in bold. */
    public static String b(Object s) {
        return "**" + clean(s) + "**";
    }

    /** {@code s} as a gray italic hint. */
    public static String hint(Object s) {
        return "~~" + clean(s) + "~~";
    }

    /** {@code s} in warning yellow. */
    public static String warn(Object s) {
        return "!!" + clean(s) + "!!";
    }

    /** The text without its markup (for logs). */
    public static String plain(String s) {
        return s.replace("[[", "").replace("]]", "").replace("**", "").replace("~~", "").replace("!!", "");
    }

    /** A name with any marker characters in it broken up, so it can't change the message's styling. */
    private static String clean(Object o) {
        String s = String.valueOf(o);
        return s.replace("[[", "[").replace("]]", "]").replace("**", "*").replace("~~", "~").replace("!!", "!");
    }
}
