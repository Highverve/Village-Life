package io.github.highverve.villagesrebuilt.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws a {@link Net.Blueprint}: front, side and top views side by side, each block a flat colored square (cells
 * further back darker), on dark panels with a label under each. Hovering a cell names its block.
 */
final class BlueprintView {
    private BlueprintView() {
    }

    static final int LABEL = 11;

    /**
     * Draws into the box (x, y, w, h), screen coordinates. Returns the name of the block under the mouse, or null.
     */
    static String draw(GuiGraphics g, Font font, Net.Blueprint bp, int x, int y, int w, int h, int mouseX, int mouseY) {
        // a single column (a post, a lamp): its top view is one square, so it's left out
        int views = bp.tw() <= 1 && bp.th() <= 1 ? 2 : 3;
        int gap = 4, vw = (w - gap * (views - 1)) / views, vh = h - LABEL;
        String hover = null;
        String[] names = {"Front", "Side", "Top"};
        int[][] cells = {bp.front(), bp.side(), bp.top()};
        int[] cw = {bp.fw(), bp.sw(), bp.tw()}, ch = {bp.fh(), bp.sh(), bp.th()};
        for (int v = 0; v < views; v++) {
            int vx = x + v * (vw + gap);
            UiScreen.round(g, vx, y, vx + vw, y + vh, 0x60000000);
            g.drawCenteredString(font, names[v], vx + vw / 2, y + vh + 2, 0xFF8A7A62);
            if (cw[v] <= 0 || ch[v] <= 0) {
                continue;
            }
            int cell = Math.max(1, Math.min((vw - 6) / cw[v], (vh - 6) / ch[v]));
            int ox = vx + (vw - cell * cw[v]) / 2, oy = y + (vh - cell * ch[v]) / 2;
            int inset = cell >= 4 ? 1 : 0;
            for (int r = 0; r < ch[v]; r++) {
                for (int c = 0; c < cw[v]; c++) {
                    int val = cells[v][r * cw[v] + c];
                    if (val == 0) {
                        continue;
                    }
                    int idx = (val & 0xFFFF) - 1, shade = (val >> 16) & 0xFF;
                    if (idx < 0 || idx >= bp.colors().size()) {
                        continue;
                    }
                    int rgb = bp.colors().get(idx);
                    int red = ((rgb >> 16) & 0xFF) * shade / 255, grn = ((rgb >> 8) & 0xFF) * shade / 255,
                            blu = (rgb & 0xFF) * shade / 255;
                    int px = ox + c * cell, py = oy + r * cell;
                    g.fill(px, py, px + cell - inset, py + cell - inset, 0xFF000000 | red << 16 | grn << 8 | blu);
                    if (mouseX >= px && mouseX < px + cell && mouseY >= py && mouseY < py + cell) {
                        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse(bp.blocks().get(idx)));
                        hover = block.getName().getString();
                    }
                }
            }
        }
        return hover;
    }
}
