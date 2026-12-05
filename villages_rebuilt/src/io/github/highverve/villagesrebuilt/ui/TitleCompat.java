package io.github.highverve.villagesrebuilt.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Client only: shows a village's name on screen, the way Traveler's Titles shows a biome's when it's installed. */
final class TitleCompat {
    private TitleCompat() {
    }

    static void show(String title, String sub) {
        if (net.neoforged.fml.ModList.get().isLoaded("travelerstitles")) {
            try {
                Travelers.show(title, sub);
                return;
            } catch (Throwable ignored) {
                // an older or newer Traveler's Titles: fall back to a plain title
            }
        }
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setTimes(10, 50, 20);
        mc.gui.setSubtitle(Component.literal(sub).withStyle(net.minecraft.ChatFormatting.GRAY));
        mc.gui.setTitle(Component.literal(title).withStyle(net.minecraft.ChatFormatting.GOLD));
    }

    /**
     * A title of our own drawn the way Traveler's Titles draws a biome's (its size, place, colour and timing), so the
     * two never share text. While ours is up, the biome title waits.
     */
    private static final class Travelers {
        private static com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderer<Object> mine;

        static void show(String title, String sub) {
            var biome = com.yungnickyoung.minecraft.travelerstitles.TravelersTitlesCommon.titleManager.biomeTitleRenderer;
            if (mine == null) {
                mine = new com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderer<>(1, true, biome.titleFadeInTicks,
                        biome.titleDisplayTime, biome.titleFadeOutTicks, biome.titleDefaultTextColor, biome.showTextShadow,
                        biome.titleTextSize, biome.titleXOffset, biome.titleYOffset, biome.isTextCentered);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                        net.neoforged.neoforge.client.event.ClientTickEvent.Post.class, e -> mine.tick());
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                        net.neoforged.neoforge.client.event.RenderGuiEvent.Post.class,
                        e -> mine.renderText(e.getPartialTick().getGameTimeDeltaPartialTick(true), e.getGuiGraphics()));
                biome.displayedSubTitle = null; // an older build left a village's subtitle there
            }
            int total = mine.titleFadeInTicks + mine.titleDisplayTime + mine.titleFadeOutTicks;
            biome.clearTimer();
            biome.cooldownTimer = Math.max(biome.cooldownTimer, total);
            mine.setColor(mine.titleDefaultTextColor);
            mine.displayTitle(Component.literal(title), Component.literal(sub));
        }
    }
}
