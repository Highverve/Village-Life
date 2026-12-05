package io.github.highverve.actiontext;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.neoforged.fml.loading.FMLPaths;

/** config/action_text/settings.json */
public final class Settings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Settings instance = new Settings();

    public boolean enabled = true;
    /** Blocks from the player within which mobs may speak. */
    public double range = 16.0;
    /** Random delay between a mob's ambient lines. */
    public int idleMinSeconds = 20;
    public int idleMaxSeconds = 60;
    /** Max bubbles on screen at once from ambient lines (reactions may go slightly over). */
    public int maxBubbles = 5;
    /** Chance (0-1) that a mob reacts with a line when something happens to it. */
    public double reactionChance = 0.6;
    /** Text size multiplier. */
    public double scale = 1.0;
    /** Wrap width in text pixels. */
    public int maxLineWidth = 150;
    /** Draw text on top of walls when its speaker (or block) is in view; stays hidden when truly behind blocks. */
    public boolean textInFront = true;
    /** With a shader pack on (Iris), draw bubbles flat on the screen over each speaker, out of the shader's light and fog. */
    public boolean overlayWithShaders = true;
    /** Keep those on-screen bubbles when F1 hides the HUD (for filming). */
    public boolean bubblesWithF1 = true;
    /** Shrink long lines (AI replies) a little and wrap them wider. */
    public boolean shrinkLongText = true;
    /** Smallest size multiplier for long lines. */
    public double minTextScale = 0.7;
    /** Fade text out with distance: full opacity up to fadeStartDistance, down to fadeMinOpacity at "range". */
    public boolean distanceFade = true;
    public double fadeStartDistance = 6.0;
    public double fadeMinOpacity = 0.2;
    /** Render text at full brightness (easier to read at night). */
    public boolean fullBright = true;
    /** A translucent dark panel behind spoken lines (not short sounds like *boing!*). */
    public boolean panel = true;
    /** Panel opacity, 0-1. */
    public double panelOpacity = 0.35;
    /** Panel corners: "pixel" (stepped, like Minecraft's own UI), "soft" (smooth) or "square". */
    public String panelCorners = "pixel";
    /** Panel color (RGB hex, no alpha). */
    public String panelColor = "1C1916";
    /**
     * With several bubbles about, one is in focus: the bubble of the mob under your crosshair, else the newest spoken
     * (AI) line. It is drawn in front of the others with a stronger panel; the rest step back, fainter and smaller.
     */
    public boolean focus = true;
    /** Text opacity of the bubbles that aren't in focus while one is, 0-1. */
    public double focusDimOpacity = 0.5;
    /** Size of the bubbles that aren't in focus while one is, 0-1. */
    public double focusDimScale = 0.88;
    /** Panel opacity of the bubble in focus, 0-1 (never less than panelOpacity). */
    public double focusPanelOpacity = 0.6;
    /** How close to the crosshair (degrees) a bubble has to be for looking at it to bring it into focus. */
    public double focusLookDegrees = 6.0;
    /** Show sound text (e.g. *click*) above levers, buttons, doors, chests and other used blocks. */
    public boolean blockSounds = true;
    /** Max block sound bubbles at once. */
    public int maxBlockBubbles = 6;
    /** Hide Sound Attract's overhead alert icons (red eye etc.) on passive, non-aggressive mobs. */
    public boolean hidePassiveStealthIcons = true;

    public static Settings get() {
        return instance;
    }

    static Path dir() {
        return FMLPaths.CONFIGDIR.get().resolve(ActionText.MODID);
    }

    private static Path file() {
        return dir().resolve("settings.json");
    }

    public static void load() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    Settings s = GSON.fromJson(r, Settings.class);
                    if (s != null) {
                        instance = s;
                    }
                }
            }
            sanitize();
            save();
        } catch (Exception e) {
            LineBank.LOG.warn("[action_text] Could not read settings.json, using defaults", e);
            instance = new Settings();
        }
    }

    /** Every setting back to a fresh install's (the config screen's Reset to Defaults); saved on Done. */
    static void reset() {
        instance = new Settings();
        sanitize();
    }

    static void sanitize() {
        Settings s = instance;
        s.range = Math.max(4, Math.min(64, s.range));
        s.idleMinSeconds = Math.max(3, s.idleMinSeconds);
        s.idleMaxSeconds = Math.max(s.idleMinSeconds, s.idleMaxSeconds);
        s.maxBubbles = Math.max(1, s.maxBubbles);
        s.reactionChance = Math.max(0, Math.min(1, s.reactionChance));
        s.scale = Math.max(0.3, Math.min(4, s.scale));
        s.maxLineWidth = Math.max(60, s.maxLineWidth);
        s.minTextScale = Math.max(0.4, Math.min(1.0, s.minTextScale));
        s.fadeStartDistance = Math.max(0, Math.min(64, s.fadeStartDistance));
        s.fadeMinOpacity = Math.max(0.05, Math.min(1, s.fadeMinOpacity));
        s.maxBlockBubbles = Math.max(1, Math.min(32, s.maxBlockBubbles));
    }

    public static void save() {
        try {
            Files.createDirectories(dir());
            Files.createDirectories(dir().resolve("lines"));
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(instance, w);
            }
        } catch (Exception e) {
            LineBank.LOG.warn("[action_text] Could not write settings.json", e);
        }
    }
}
