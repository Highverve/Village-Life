package io.github.highverve.actiontext;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Action Text: short lines bounce in above mobs' heads depending on what they are doing.
 * Entirely client-side.
 */
@Mod(value = ActionText.MODID, dist = Dist.CLIENT)
public final class ActionText {
    public static final String MODID = "action_text";

    static final KeyMapping TOGGLE_KEY = new KeyMapping("key.action_text.toggle",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.action_text");

    public ActionText(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        Settings.load();
        // the Config button in the Mods list
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                (mod, parent) -> new ActionTextConfigScreen(parent));
        modBus.addListener(EventPriority.NORMAL, false, RegisterClientReloadListenersEvent.class,
                e -> e.registerReloadListener(LineBank.INSTANCE));
        modBus.addListener(EventPriority.NORMAL, false, RegisterKeyMappingsEvent.class,
                e -> e.register(TOGGLE_KEY));
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ClientTickEvent.Post.class, e -> onTick());
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLivingEvent.Post.class,
                BubbleRenderer::render);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlaySoundEvent.class, BlockBubbles::onSound);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderLevelStageEvent.class,
                StealthIconFilter::onRender);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class,
                BlockBubbles::render);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class,
                BubbleRenderer::renderMissed);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, RenderLevelStageEvent.class, Overlay::capture);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                net.neoforged.neoforge.client.event.RenderGuiEvent.Pre.class, Overlay::render);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                net.neoforged.neoforge.client.event.RenderFrameEvent.Post.class, Overlay::afterFrame);
    }

    private static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE_KEY.consumeClick()) {
            Settings.get().enabled = !Settings.get().enabled;
            Settings.save();
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.translatable(
                        Settings.get().enabled ? "message.action_text.on" : "message.action_text.off"), true);
            }
        }
        Tracker.tick(mc);
        BlockBubbles.tick(mc);
    }
}
