package io.github.highverve.actiontext;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Light markup for bubble text: {@code *italic*}, {@code **bold**}, and colour as {@code {gold}text{/}} (any
 * Minecraft colour name, or {@code {#ff8800}}). Unclosed markers are shown as they are; {@code \*} is a plain asterisk.
 */
public final class Markup {
    private Markup() {
    }

    /** Styled text. {@code colour} false leaves colours out (for drop shadows), keeping widths the same. */
    public static Component parse(String text, boolean colour) {
        MutableComponent out = Component.empty();
        if (text == null) {
            return out;
        }
        boolean italic = false, bold = false;
        TextColor color = null;
        StringBuilder run = new StringBuilder();
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < n && text.charAt(i + 1) == '*') {
                run.append('*');
                i++;
                continue;
            }
            if (c == '*') {
                boolean dbl = i + 1 < n && text.charAt(i + 1) == '*';
                String mark = dbl ? "**" : "*";
                boolean on = dbl ? bold : italic;
                // only a marker if it opens before a non-space and has a partner, or closes an open run
                if (on || closes(text, i + mark.length(), mark)) {
                    flush(out, run, italic, bold, colour ? color : null);
                    if (dbl) {
                        bold = !bold;
                    } else {
                        italic = !italic;
                    }
                    i += mark.length() - 1;
                    continue;
                }
            } else if (c == '{') {
                int end = text.indexOf('}', i);
                if (end > i && end - i <= 16) {
                    String name = text.substring(i + 1, end).trim();
                    TextColor tc = name.equals("/") ? null : color(name);
                    if (name.equals("/") || tc != null) {
                        flush(out, run, italic, bold, colour ? color : null);
                        color = tc;
                        i = end;
                        continue;
                    }
                }
            }
            run.append(c);
        }
        flush(out, run, italic, bold, colour ? color : null);
        return out;
    }

    /** The text with all markup removed. */
    public static String plain(String text) {
        return text == null ? null : parse(text, false).getString();
    }

    private static boolean closes(String text, int from, String mark) {
        if (from >= text.length() || Character.isWhitespace(text.charAt(from))) {
            return false;
        }
        int j = text.indexOf(mark, from);
        while (j > 0 && text.charAt(j - 1) == '\\') {
            j = text.indexOf(mark, j + 1); // an escaped asterisk doesn't close
        }
        if (mark.equals("*")) {
            // skip a "**" pair when looking for a single closer
            while (j >= 0 && j + 1 < text.length() && text.charAt(j + 1) == '*') {
                j = text.indexOf('*', j + 2);
            }
        }
        return j > from;
    }

    private static TextColor color(String name) {
        if (name.startsWith("#")) {
            return TextColor.parseColor(name).result().orElse(null);
        }
        ChatFormatting f = ChatFormatting.getByName(name.toLowerCase(java.util.Locale.ROOT));
        return f != null && f.isColor() ? TextColor.fromLegacyFormat(f) : null;
    }

    private static void flush(MutableComponent out, StringBuilder run, boolean italic, boolean bold, TextColor color) {
        if (run.length() == 0) {
            return;
        }
        Style st = Style.EMPTY.withItalic(italic).withBold(bold);
        if (color != null) {
            st = st.withColor(color);
        }
        out.append(Component.literal(run.toString()).setStyle(st));
        run.setLength(0);
    }
}
