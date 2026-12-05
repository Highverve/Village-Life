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
            int end = two.equals("{{") ? s.indexOf("}}", i + 2) : -1;
            if (end > 0) {
                // a name the player's own game supplies (their language, their resource packs)
                flush(out, buf, base, gold, bold, hint, warn);
                int c = warn ? WARN : gold ? GOLD : hint ? HINT : base;
                out.append(Component.translatable(s.substring(i + 2, end)).setStyle(Style.EMPTY
                        .withColor(TextColor.fromRgb(c)).withBold(bold).withItalic(hint)));
                i = end + 2;
                continue;
            }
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

    /**
     * A name as each player's game has it (a translation key: "entity.minecraft.villager.cleric" is "Cleric", or
     * whatever a resource pack renames it), put in text as a token the client fills in.
     */
    public static String tr(String key) {
        return "{{" + key + "}}";
    }

    /** The cleric profession, as each player's game names it. */
    public static final String CLERIC = tr("entity.minecraft.villager.cleric");

    /** The text with its name tokens filled in from this side's language (the client's, with its resource packs). */
    public static String local(String s) {
        if (s == null || !s.contains("{{")) {
            return s;
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int a = s.indexOf("{{", i), z = a < 0 ? -1 : s.indexOf("}}", a + 2);
            if (a < 0 || z < 0) {
                sb.append(s, i, s.length());
                break;
            }
            sb.append(s, i, a).append(net.minecraft.locale.Language.getInstance().getOrDefault(s.substring(a + 2, z)));
            i = z + 2;
        }
        return sb.toString();
    }

    /** The text without its markup (for logs). */
    public static String plain(String s) {
        s = local(s);
        return s.replace("[[", "").replace("]]", "").replace("**", "").replace("~~", "").replace("!!", "");
    }

    /** A name with any marker characters in it broken up, so it can't change the message's styling. */
    private static String clean(Object o) {
        String s = String.valueOf(o);
        return s.replace("[[", "[").replace("]]", "]").replace("**", "*").replace("~~", "~").replace("!!", "!");
    }
}
