package io.github.highverve.villagesrebuilt.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Base for the mod's screens: a centered wooden panel with the title on top. Subclasses set the panel size in
 * {@link #size()}, add their widgets in {@link #build()} with panel-relative coordinates ({@link #button},
 * {@link #textField}), and draw any extra text in {@link #extras}.
 */
public abstract class UiScreen extends Screen {
    protected static final int BORDER = 0xFF6B5236, FILL = 0xF0201A14, TITLE = 0xFFE8C170, TEXT = 0xFFDDDDDD,
            DIM = 0xFFAAAAAA;
    protected int panelW = 260, panelH = 180, left, top;

    protected UiScreen(Component title) {
        super(title);
    }

    /** Set panelW / panelH here (font is ready). */
    protected void size() {
    }

    /** Add the widgets. */
    protected abstract void build();

    /** Draw text and such on top of the panel and widgets. */
    protected void extras(GuiGraphics g, int mouseX, int mouseY) {
    }

    @Override
    protected final void init() {
        size();
        left = (width - panelW) / 2;
        top = Math.max(4, (height - panelH) / 2);
        build();
    }

    protected Button button(Component label, int x, int y, int w, Runnable onPress) {
        return addRenderableWidget(Button.builder(label, b -> onPress.run()).bounds(left + x, top + y, w, 20).build());
    }

    protected Button button(String label, int x, int y, int w, int h, Runnable onPress) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> onPress.run())
                .bounds(left + x, top + y, w, h).build());
    }

    protected Button button(String label, int x, int y, int w, Runnable onPress) {
        return button(Component.literal(label), x, y, w, onPress);
    }

    protected EditBox textField(int x, int y, int w, String value, int maxLength) {
        EditBox e = new EditBox(font, left + x, top + y, w, 18, Component.empty());
        e.setMaxLength(maxLength);
        e.setValue(value);
        return addRenderableWidget(e);
    }

    /** Height a block of wrapped text takes. */
    protected int wrapHeight(String s, int w) {
        return s == null || s.isEmpty() ? 0 : font.split(Component.literal(s), w).size() * 9;
    }

    protected void wrap(GuiGraphics g, String s, int x, int y, int w, int color) {
        if (s != null && !s.isEmpty()) {
            g.drawWordWrap(font, Component.literal(s), left + x, top + y, w, color);
        }
    }

    protected void text(GuiGraphics g, String s, int x, int y, int color) {
        g.drawString(font, s, left + x, top + y, color);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        round(g, left - 2, top - 2, left + panelW + 2, top + panelH + 2, BORDER);
        round(g, left, top, left + panelW, top + panelH, FILL);
        g.drawCenteredString(font, title, left + panelW / 2, top + 8, TITLE);
    }

    /** A rectangle with stepped, pixel-rounded corners (two steps, like vanilla tooltips and Action Text panels). */
    protected static void round(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0 + 2, y0, x1 - 2, y0 + 1, color);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, color);
        g.fill(x0, y0 + 2, x1, y1 - 2, color);
        g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, color);
        g.fill(x0 + 2, y1 - 1, x1 - 2, y1, color);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        extras(g, mouseX, mouseY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
