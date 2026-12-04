package io.github.highverve.actiontext;

/** One line of text currently shown above a mob. */
public final class Bubble {
    static final int IN_TICKS = 7;
    static final int OUT_TICKS = 6;

    final String text;
    final int lifetime;
    int age;
    /** Shows an animated "." / ".." / "..." instead of text while the AI is thinking. */
    boolean thinking;
    /** Pinned bubbles (AI replies, conversations) are not replaced by ambient chatter or sounds. */
    boolean pinned;
    /** Short "footstep" bubbles shown in a rhythm while the mob moves (quick bounce in and out). */
    boolean step;
    /** An idle sound (*rustle*): footsteps may cut it off. */
    boolean ambient;
    /** Shown over a block (doors, pressure plates...), not a mob: no panel. */
    boolean block;
    int in = IN_TICKS;
    int out = OUT_TICKS;
    private static long made;
    /** Order of making: the newest spoken line is the one in focus. */
    final long born = ++made;
    /** Eased 0..1: how much this bubble is the one in focus (hi), and how much it has stepped back for another (lo). */
    float hi, lo, prevHi, prevLo;

    void ease(boolean focused, boolean dimmed) {
        prevHi = hi;
        prevLo = lo;
        hi += ((focused ? 1f : 0f) - hi) * 0.35f;
        lo += ((dimmed ? 1f : 0f) - lo) * 0.35f;
    }

    float hi(float partial) {
        return prevHi + (hi - prevHi) * partial;
    }

    float lo(float partial) {
        return prevLo + (lo - prevLo) * partial;
    }

    Bubble(String text, boolean reaction) {
        this.text = text;
        // Longer lines stay up a little longer; reactions are snappier.
        int base = reaction ? 45 : 60;
        this.lifetime = Math.min(base + text.length() * 2, 160);
    }

    Bubble(String text, int lifetime, boolean pinned) {
        this.text = text;
        this.lifetime = lifetime;
        this.pinned = pinned;
    }

    /** A pinned "thinking" bubble that lasts until replaced (or a minute passes). */
    static Bubble thinking() {
        Bubble b = new Bubble("...", 1200, true);
        b.thinking = true;
        return b;
    }

    /** A pinned AI line; stays up long enough to read. */
    static Bubble spoken(String text) {
        return new Bubble(text, Math.min(70 + (int) (text.length() * 2.6), 300), true);
    }

    /** A quick bounce-in, bounce-out bubble (~0.5 s) for a mob's "moving" lines. */
    static Bubble step(String text) {
        Bubble b = new Bubble(text, 10, false);
        b.step = true;
        b.in = 3;
        b.out = 3;
        return b;
    }

    String text() {
        if (thinking) {
            return ".".repeat(1 + (age / 8) % 3);
        }
        return text;
    }

    /** Scale multiplier with a bounce in and a quick shrink out. */
    float scale(float partial) {
        float t = age + partial;
        if (thinking && t >= in) {
            return 1f;
        }
        if (t < in) {
            return easeOutBack(t / in);
        }
        float left = lifetime - t;
        if (left < out) {
            float p = 1f - Math.max(0f, left) / out;
            // small pop up before shrinking away
            return p < 0.3f ? 1f + 0.12f * (p / 0.3f) : 1.12f * (1f - (p - 0.3f) / 0.7f);
        }
        return 1f;
    }

    /** Extra height offset (blocks) for the bounce. */
    float lift(float partial) {
        float t = age + partial;
        if (t < in) {
            float p = t / in;
            return -0.25f * (1f - p);
        }
        return 0f;
    }

    float alpha(float partial) {
        float t = age + partial;
        float left = lifetime - t;
        if (left < out) {
            return Math.max(0.05f, left / out);
        }
        return Math.min(1f, 0.35f + t / in);
    }

    private static float easeOutBack(float x) {
        float c1 = 2.2f;
        float c3 = c1 + 1f;
        float y = x - 1f;
        return Math.max(0f, 1f + c3 * y * y * y + c1 * y * y);
    }
}
