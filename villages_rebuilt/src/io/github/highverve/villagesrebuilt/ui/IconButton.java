package io.github.highverve.villagesrebuilt.ui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A button with its label on the left (scrolling back and forth when it's too long to fit, like vanilla's) and a
 * row of item icons on the right.
 */
public class IconButton extends Button {
    private static final int ICON = 17;
    private final List<ItemStack> icons = new ArrayList<>();
    /** An icon before the label (then the label is centred in what's left). */
    private ItemStack lead = ItemStack.EMPTY;

    /** A button with an item icon on the left and its label centred. */
    public IconButton(int x, int y, int w, Component label, String leadId, Runnable onPress) {
        this(x, y, w, label, List.of(), 0, onPress);
        if (leadId != null && !leadId.isEmpty()) {
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(leadId));
            if (item != null && item != Items.AIR) {
                lead = new ItemStack(item);
            }
        }
    }

    public IconButton(int x, int y, int w, Component label, List<String> itemIds, int maxIcons, Runnable onPress) {
        super(x, y, w, 20, label, b -> onPress.run(), DEFAULT_NARRATION);
        for (String id : itemIds) {
            if (icons.size() >= maxIcons) {
                break;
            }
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id));
            if (item != null && item != Items.AIR) {
                icons.add(new ItemStack(item));
            }
        }
    }

    private int iconsLeft() {
        return getX() + getWidth() - 3 - icons.size() * ICON;
    }

    @Override
    public void renderString(GuiGraphics g, Font font, int color) {
        if (!lead.isEmpty()) {
            g.renderItem(lead, getX() + 3, getY() + 2);
            renderScrollingString(g, font, getMessage(), getX() + 21, getY(), getX() + getWidth() - 4, getY() + getHeight(),
                    color);
            return;
        }
        int minX = getX() + 5, maxX = icons.isEmpty() ? getX() + getWidth() - 5 : iconsLeft() - 4;
        int w = font.width(getMessage());
        // centered on its own width: drawn from the left edge when it fits, scrolling when it doesn't
        int centerX = w <= maxX - minX ? minX + w / 2 : (minX + maxX) / 2;
        renderScrollingString(g, font, getMessage(), centerX, minX, getY(), maxX, getY() + getHeight(), color);
        int x = iconsLeft();
        for (ItemStack s : icons) {
            g.renderItem(s, x, getY() + 2);
            x += ICON;
        }
    }

    /** The icon under the mouse, or null. */
    public ItemStack iconAt(int mouseX, int mouseY) {
        if (!visible || mouseY < getY() + 2 || mouseY >= getY() + 18) {
            return null;
        }
        int i = (mouseX - iconsLeft()) / ICON;
        return mouseX >= iconsLeft() && i >= 0 && i < icons.size() ? icons.get(i) : null;
    }
}
