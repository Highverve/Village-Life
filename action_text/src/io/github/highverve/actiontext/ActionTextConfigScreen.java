package io.github.highverve.actiontext;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

/**
 * Action Text's settings, opened from the Config button in the Mods list. Laid out like Minecraft's own options
 * screens. Changes show at once and are saved to config/action_text/settings.json on Done. Settings for mods that
 * aren't installed (Iris shaders, Sound Attract) are left off.
 */
final class ActionTextConfigScreen extends Screen {
    private final Screen parent;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    private SettingsList list;

    ActionTextConfigScreen(Screen parent) {
        super(Component.literal("Action Text Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        layout.addTitleHeader(title, font);
        list = layout.addToContents(new SettingsList(minecraft, width, layout.getContentHeight(), layout.getHeaderHeight()));
        fill(list);
        LinearLayout footer = layout.addToFooter(LinearLayout.horizontal().spacing(8));
        footer.addChild(Button.builder(Component.literal("Reset to Defaults"), b -> {
            Settings.reset();
            minecraft.setScreen(new ActionTextConfigScreen(parent));
        }).width(150).tooltip(Tooltip.create(Component.literal("Every setting back to how a fresh install has it."))).build());
        footer.addChild(Button.builder(Component.literal("Done"), b -> onClose()).width(150).build());
        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    @Override
    protected void repositionElements() {
        layout.arrangeElements();
        if (list != null) {
            list.updateSize(width, layout);
        }
    }

    @Override
    public void onClose() {
        Settings.sanitize();
        Settings.save();
        minecraft.setScreen(parent);
    }

    // ---- the settings ----

    private void fill(SettingsList l) {
        Settings s = Settings.get();

        l.header("Speech");
        l.pair(toggle("Mob Speech", s.enabled, v -> s.enabled = v,
                        "Mobs say short lines in bubbles over their heads. The \"Toggle mob speech\" key (Controls) flips this too.\nWith it off, Village Voices' conversations go to chat instead."),
                toggle("Block Sounds", s.blockSounds, v -> s.blockSounds = v,
                        "Sound text like *click* above levers, buttons, doors, chests and other blocks as they're used."));
        l.pair(slider("Range", 4, 64, 1, s.range, v -> s.range = v, v -> (int) v + " blocks",
                        "How close a mob has to be to speak."),
                slider("Reactions", 0, 1, 0.05, s.reactionChance, v -> s.reactionChance = v, v -> percent(v),
                        "Chance a mob says something when something happens to it (hurt, fed, pushed...)."));
        l.pair(slider("Idle Lines Every", 3, 300, 1, s.idleMinSeconds, v -> s.idleMinSeconds = (int) v, v -> (int) v + "s",
                        "The shortest wait between a mob's idle lines."),
                slider("...Up To", 3, 600, 5, s.idleMaxSeconds, v -> s.idleMaxSeconds = (int) v, v -> (int) v + "s",
                        "The longest wait between a mob's idle lines (never less than the shortest)."));
        l.pair(slider("Most Bubbles", 1, 20, 1, s.maxBubbles, v -> s.maxBubbles = (int) v, v -> String.valueOf((int) v),
                        "The most idle-line bubbles on screen at once. Reactions may go a little over."),
                slider("Most Block Sounds", 1, 32, 1, s.maxBlockBubbles, v -> s.maxBlockBubbles = (int) v, v -> String.valueOf((int) v),
                        "The most block sound bubbles at once."));

        l.header("Text");
        l.pair(slider("Text Size", 0.5, 3, 0.05, s.scale, v -> s.scale = v, v -> percent(v),
                        "How big bubble text is."),
                slider("Wrap Width", 60, 400, 10, s.maxLineWidth, v -> s.maxLineWidth = (int) v, v -> (int) v + " px",
                        "How wide a line runs before it wraps, in text pixels."));
        l.pair(toggle("Shrink Long Lines", s.shrinkLongText, v -> s.shrinkLongText = v,
                        "Long lines (AI replies) shrink a little and wrap wider, so they stay compact."),
                slider("Smallest Size", 0.4, 1, 0.05, s.minTextScale, v -> s.minTextScale = v, v -> percent(v),
                        "How small the longest lines may get."));
        l.pair(toggle("Full Bright", s.fullBright, v -> s.fullBright = v,
                        "Text at full brightness, easy to read at night."),
                toggle("Text in Front", s.textInFront, v -> s.textInFront = v,
                        "Text stays on top of blocks while its speaker is in view, so a fence or leaves never cut through it. It's still hidden when the speaker is truly behind a wall."));
        l.pair(toggle("Fade with Distance", s.distanceFade, v -> s.distanceFade = v,
                        "Text farther away fades: full up to Fade Starts, down to Faintest at the edge of Range."),
                slider("Fade Starts", 0, 64, 1, s.fadeStartDistance, v -> s.fadeStartDistance = v, v -> (int) v + " blocks",
                        "How far away text starts to fade."));
        l.pair(slider("Faintest", 0.05, 1, 0.05, s.fadeMinOpacity, v -> s.fadeMinOpacity = v, v -> percent(v),
                        "How faint the farthest text gets."), null);

        l.header("Panel");
        l.pair(toggle("Panel", s.panel, v -> s.panel = v,
                        "A translucent dark panel behind spoken lines (not short sounds like *boing!*)."),
                CycleButton.<String>builder(v -> Component.literal(v.substring(0, 1).toUpperCase(Locale.ROOT) + v.substring(1)))
                        .withValues("pixel", "soft", "square")
                        .withInitialValue(List.of("pixel", "soft", "square").contains(s.panelCorners) ? s.panelCorners : "pixel")
                        .withTooltip(v -> Tooltip.create(Component.literal(
                                "Pixel: stepped, like Minecraft's own buttons. Soft: rounded. Square: no rounding.")))
                        .create(0, 0, 150, 20, Component.literal("Corners"), (b, v) -> s.panelCorners = v));
        l.color("Panel Color", s.panelColor, v -> s.panelColor = v,
                "The panel's colour, as a hex code like 1C1916 (the default, a warm near-black).");

        l.header("Focus");
        l.pair(toggle("Focus", s.focus, v -> s.focus = v,
                        "With several bubbles about, one is in focus: the one you look at, else the newest spoken line. It's drawn in front with a stronger panel; the rest step back, fainter and smaller."),
                slider("Look Angle", 1, 30, 0.5, s.focusLookDegrees, v -> s.focusLookDegrees = v, v -> String.format("%.1f°", v),
                        "How close to your crosshair a bubble has to be for looking at it to bring it into focus."));
        l.pair(slider("Focused Panel", 0, 1, 0.05, s.focusPanelOpacity, v -> s.focusPanelOpacity = v, v -> percent(v),
                        "Panel opacity of the bubble in focus (never less than Unfocused Panel)."),
                slider("Unfocused Panel", 0, 1, 0.05, s.panelOpacity, v -> s.panelOpacity = v, v -> percent(v),
                        "Panel opacity of every other bubble (and of all of them with Focus off)."));
        l.pair(slider("Unfocused Text", 0.1, 1, 0.05, s.focusDimOpacity, v -> s.focusDimOpacity = v, v -> percent(v),
                        "Text opacity of the bubbles not in focus, while one is."),
                slider("Unfocused Size", 0.3, 1, 0.01, s.focusDimScale, v -> s.focusDimScale = v, v -> percent(v),
                        "Size of the bubbles not in focus, while one is."));

        boolean iris = ModList.get().isLoaded("iris") || ModList.get().isLoaded("oculus");
        boolean soundAttract = ModList.get().isLoaded("soundattract");
        if (iris || soundAttract) {
            l.header("Other Mods");
        }
        if (iris) {
            l.pair(toggle("Flat with Shaders", s.overlayWithShaders, v -> s.overlayWithShaders = v,
                            "With a shader pack on, bubbles are drawn flat on the screen over each speaker, out of the pack's light and fog."),
                    toggle("Keep with F1", s.bubblesWithF1, v -> s.bubblesWithF1 = v,
                            "Keep those on-screen bubbles when F1 hides the HUD (for filming)."));
        }
        if (soundAttract) {
            l.pair(toggle("Calm Stealth Icons", s.hidePassiveStealthIcons, v -> s.hidePassiveStealthIcons = v,
                    "Hides Sound Attract's alert icons (the red eye and such) over passive mobs that aren't hunting you."), null);
        }
    }

    private static String percent(double v) {
        return Math.round(v * 100) + "%";
    }

    private static CycleButton<Boolean> toggle(String label, boolean value, Consumer<Boolean> set, String tip) {
        return CycleButton.onOffBuilder(value).withTooltip(v -> Tooltip.create(Component.literal(tip)))
                .create(0, 0, 150, 20, Component.literal(label), (b, v) -> set.accept(v));
    }

    private static Slider slider(String label, double min, double max, double step, double value, DoubleConsumer set,
            DoubleFunction<String> fmt, String tip) {
        Slider s = new Slider(label, min, max, step, value, set, fmt);
        s.setTooltip(Tooltip.create(Component.literal(tip)));
        return s;
    }

    // ---- the list ----

    private final class SettingsList extends ContainerObjectSelectionList<Row> {
        SettingsList(Minecraft mc, int width, int height, int top) {
            super(mc, width, height, top, 25);
        }

        @Override
        public int getRowWidth() {
            return 310;
        }

        void header(String text) {
            addEntry(new Row(List.of()) {
                @Override
                void layout(GuiGraphics g, int left, int top, int width) {
                    g.drawCenteredString(font, Component.literal(text).withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW),
                            left + width / 2, top + 9, 0xFFFFFF);
                }
            });
        }

        void pair(AbstractWidget a, AbstractWidget b) {
            addEntry(new Row(b == null ? List.of(a) : List.of(a, b)) {
                @Override
                void layout(GuiGraphics g, int left, int top, int width) {
                    a.setX(left);
                    a.setY(top);
                    if (b != null) {
                        b.setX(left + 160);
                        b.setY(top);
                    }
                }
            });
        }

        /** A hex colour box with a swatch; it only takes a value once it's six hex digits. */
        void color(String label, String value, Consumer<String> set, String tip) {
            EditBox box = new EditBox(font, 0, 0, 70, 18, Component.literal(label));
            box.setMaxLength(7);
            box.setValue(value == null ? "" : value);
            box.setTooltip(Tooltip.create(Component.literal(tip)));
            box.setResponder(v -> {
                String hex = v.replace("#", "").trim();
                boolean ok = hex.matches("[0-9a-fA-F]{6}");
                box.setTextColor(ok ? 0xE0E0E0 : 0xFF5555);
                if (ok) {
                    set.accept(hex.toUpperCase(Locale.ROOT));
                }
            });
            addEntry(new Row(List.of(box)) {
                @Override
                void layout(GuiGraphics g, int left, int top, int width) {
                    g.drawString(font, label, left, top + 6, 0xFFFFFF);
                    box.setX(left + 160);
                    box.setY(top + 1);
                    int rgb;
                    try {
                        rgb = Integer.parseInt(Settings.get().panelColor.replace("#", "").trim(), 16) & 0xFFFFFF;
                    } catch (Exception e) {
                        rgb = 0x1C1916;
                    }
                    int x = left + 236;
                    g.fill(x, top + 1, x + 74, top + 19, 0xFFA0A0A0);
                    g.fill(x + 1, top + 2, x + 73, top + 18, 0xFF000000 | rgb);
                }
            });
        }
    }

    /** One row: its widgets, placed (and anything else drawn) by layout() each frame. */
    private abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final List<AbstractWidget> widgets;

        Row(List<AbstractWidget> widgets) {
            this.widgets = widgets;
        }

        abstract void layout(GuiGraphics g, int left, int top, int width);

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                boolean hovered, float partial) {
            layout(g, left, top, width);
            for (AbstractWidget w : widgets) {
                w.render(g, mouseX, mouseY, partial);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }
    }

    /** A vanilla slider over [min, max] in steps, showing "Label: value". */
    private static final class Slider extends AbstractSliderButton {
        private final String label;
        private final double min, max, step;
        private final DoubleConsumer set;
        private final DoubleFunction<String> fmt;

        Slider(String label, double min, double max, double step, double value, DoubleConsumer set, DoubleFunction<String> fmt) {
            super(0, 0, 150, 20, Component.empty(), (Math.max(min, Math.min(max, value)) - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.step = step;
            this.set = set;
            this.fmt = fmt;
            updateMessage();
        }

        private double current() {
            double v = min + value * (max - min);
            v = Math.round(v / step) * step;
            v = Math.round(v * 1000) / 1000.0; // no 0.30000000000000004
            return Math.max(min, Math.min(max, v));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + ": " + fmt.apply(current())));
        }

        @Override
        protected void applyValue() {
            set.accept(current());
        }
    }
}
