package io.github.highverve.actiontext;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * With a shader pack on (Iris), anything drawn in the world goes through the pack's lighting, fog and clouds, which
 * can wash bubble text out or hide it. So then bubbles are drawn flat on the screen instead, over each speaker, the
 * way the hotbar is: the world render only notes where each one goes, and the HUD pass draws them. A wall between
 * you and the speaker hides the bubble whole.
 */
final class Overlay {
    private Overlay() {
    }

    private record Item(Vec3 at, Bubble bubble, double dist, boolean focus) {
    }

    private static final List<Item> QUEUE = new ArrayList<>();
    private static final Matrix4f VIEW = new Matrix4f(), PROJ = new Matrix4f();
    private static Vec3 cam = Vec3.ZERO;
    private static float partial;
    private static boolean ready;

    private static Method irisGet, irisInUse;
    private static boolean irisTried;

    /** Whether a shader pack is in use right now (Iris installed, a pack on). */
    static boolean shaders() {
        if (!irisTried) {
            irisTried = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisGet = api.getMethod("getInstance");
                irisInUse = api.getMethod("isShaderPackInUse");
            } catch (Throwable t) {
                irisGet = null;
            }
        }
        if (irisGet == null) {
            return false;
        }
        try {
            return (Boolean) irisInUse.invoke(irisGet.invoke(null));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Draw bubbles on the screen this frame, not in the world. */
    static boolean on() {
        return Settings.get().overlayWithShaders && shaders();
    }

    /** Each frame, before the world draws: forget last frame's bubbles, and note the camera for placing them. */
    static void capture(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        QUEUE.clear();
        VIEW.set(e.getModelViewMatrix());
        PROJ.set(e.getProjectionMatrix());
        cam = e.getCamera().getPosition();
        partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        ready = true;
    }

    /** A bubble to draw on the screen at this spot in the world (its anchor: the middle of its bottom edge). */
    static void queue(Vec3 at, Bubble bubble, double dist, boolean focus) {
        for (Item it : QUEUE) {
            if (it.bubble() == bubble) {
                return; // drawn twice in one frame (a shadow pass, say): once is enough
            }
        }
        QUEUE.add(new Item(at, bubble, dist, focus));
    }

    /** Under the HUD: the far bubbles first, the near ones over them, the one in focus last of all. */
    static void render(RenderGuiEvent.Pre e) {
        if (!ready || QUEUE.isEmpty() || !Settings.get().enabled) {
            return;
        }
        ready = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) {
            return;
        }
        GuiGraphics g = e.getGuiGraphics();
        int gw = g.guiWidth(), gh = g.guiHeight();
        List<Item> items = new ArrayList<>(QUEUE);
        items.sort((a, b) -> a.focus() != b.focus() ? (a.focus() ? 1 : -1) : Double.compare(b.dist(), a.dist()));
        for (Item it : items) {
            Vec3 at = it.at().add(0, it.bubble().lift(partial), 0);
            Vector4f v = new Vector4f((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z), 1f);
            v.mul(VIEW).mul(PROJ);
            if (v.w() < 0.1f) {
                continue; // behind the camera
            }
            float nx = v.x() / v.w(), ny = v.y() / v.w();
            if (nx < -1.5f || nx > 1.5f || ny < -1.5f || ny > 1.5f) {
                continue;
            }
            float sx = (nx + 1f) / 2f * gw, sy = (1f - ny) / 2f * gh;
            float perBlock = gh / 2f * PROJ.m11() / v.w(); // GUI pixels per block at that distance
            g.pose().pushPose();
            g.pose().translate(sx, sy, 0);
            BubbleRenderer.drawOnScreen(g.pose(), g.bufferSource(), it.bubble(), partial, it.dist(), perBlock);
            g.pose().popPose();
            g.flush();
            // each bubble wholly over the ones before it (and the HUD over all of them)
            RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
    }
}
