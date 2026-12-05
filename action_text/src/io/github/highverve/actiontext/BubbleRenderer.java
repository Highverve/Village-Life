package io.github.highverve.actiontext;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Draws the bubble text above the mob, facing the camera, white with a black shadow. */
public final class BubbleRenderer {
    private BubbleRenderer() {
    }

    /** Frame counter, and the frame each mob was last drawn through the normal living-entity render event. */
    private static long frame;
    private static final java.util.Map<Integer, Long> DRAWN = new java.util.HashMap<>();

    @SuppressWarnings("rawtypes")
    static void render(RenderLivingEvent.Post event) {
        LivingEntity entity = event.getEntity();
        Bubble bubble = Tracker.bubbleFor(entity);
        if (bubble != null && entity.getId() == Tracker.focusId()) {
            return; // the bubble in focus is drawn last, over the others (see renderMissed)
        }
        DRAWN.put(entity.getId(), frame);
        if (bubble == null || !Settings.get().enabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float partial = event.getPartialTick();
        if (Overlay.on()) {
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            Vec3 at = anchor(entity, partial);
            if (Visibility.clear(entity.level(), cam, entity.getEyePosition(partial), null, null)
                    || Visibility.clear(entity.level(), cam, at, null, null)) {
                Overlay.queue(at, bubble, Math.sqrt(entity.distanceToSqr(cam)), false);
            }
            return;
        }
        PoseStack pose = event.getPoseStack();
        double nameOffset = entity.shouldShowName() ? 0.48 : 0.0;
        int light = Settings.get().fullBright ? LightTexture.FULL_BRIGHT : event.getPackedLight();
        pose.pushPose();
        pose.translate(0.0, entity.getBbHeight() + 0.5 + nameOffset, 0.0);
        pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        boolean front = false;
        if (Settings.get().textInFront) {
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            Vec3 eye = entity.getEyePosition(partial);
            Vec3 anchor = entity.getPosition(partial).add(0, entity.getBbHeight() + 0.5 + nameOffset, 0);
            front = Visibility.clear(entity.level(), cam, eye, null, null)
                    || Visibility.clear(entity.level(), cam, anchor, null, null);
        }
        double dist = Math.sqrt(entity.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()));
        draw(pose, event.getMultiBufferSource(), bubble, partial, light, front, dist);
        pose.popPose();
    }

    /**
     * Some mods draw their mobs without the living-entity render event (GeckoLib models, e.g. Golem Overhaul's
     * golems), so their bubbles never got drawn. After entities are drawn, catch any mob with a bubble that wasn't.
     */
    static void renderMissed(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY) {
            frame++;
            if (DRAWN.size() > 512) {
                DRAWN.values().removeIf(f -> frame - f > 40);
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (stage != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || mc.level == null || !Settings.get().enabled) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean any = false;
        net.minecraft.world.entity.Mob focused = null;
        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof net.minecraft.world.entity.Mob mob) || mob.isInvisible()) {
                continue;
            }
            if (mob.getId() == Tracker.focusId()) {
                focused = mob;
                continue;
            }
            any |= drawLate(event, pose, buffers, cam, partial, mob);
        }
        if (any) {
            buffers.endBatch();
        }
        // the bubble in focus, last of all: in front of every other bubble (walls still hide it)
        if (focused != null && drawLate(event, pose, buffers, cam, partial, focused)) {
            buffers.endBatch();
        }
    }

    /** One bubble drawn after the entities; false if it had none, was drawn already, or is out of view. */
    private static boolean drawLate(net.neoforged.neoforge.client.event.RenderLevelStageEvent event, PoseStack pose,
            MultiBufferSource.BufferSource buffers, Vec3 cam, float partial, net.minecraft.world.entity.Mob mob) {
        {
            Bubble bubble = Tracker.bubbleFor(mob);
            Long last = DRAWN.get(mob.getId());
            if (bubble == null || last != null && last == frame
                    || !event.getFrustum().isVisible(mob.getBoundingBoxForCulling())) {
                return false;
            }
            double nameOffset = mob.shouldShowName() ? 0.48 : 0.0;
            Vec3 at = mob.getPosition(partial).add(0, mob.getBbHeight() + 0.5 + nameOffset, 0);
            if (Overlay.on()) {
                if (Visibility.clear(mob.level(), cam, mob.getEyePosition(partial), null, null)
                        || Visibility.clear(mob.level(), cam, at, null, null)) {
                    Overlay.queue(at, bubble, Math.sqrt(mob.distanceToSqr(cam)), mob.getId() == Tracker.focusId());
                }
                return false;
            }
            boolean front = Settings.get().textInFront && (Visibility.clear(mob.level(), cam, mob.getEyePosition(partial), null, null)
                    || Visibility.clear(mob.level(), cam, at, null, null));
            pose.pushPose();
            pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            pose.mulPose(event.getCamera().rotation());
            draw(pose, buffers, bubble, partial, LightTexture.FULL_BRIGHT, front, Math.sqrt(mob.distanceToSqr(cam)));
            pose.popPose();
            return true;
        }
    }

    /** A bubble's size in blocks as drawn (width, height above its anchor), panel included. */
    static double[] size(Bubble bubble) {
        Font font = Minecraft.getInstance().font;
        String raw = bubble.text();
        String text = Markup.plain(raw);
        float shrink = 1f;
        if (Settings.get().shrinkLongText && text.length() > 60) {
            shrink = (float) Math.max(Settings.get().minTextScale, 1.0 - (text.length() - 60) / 400.0);
        }
        double base = 0.025 * Settings.get().scale * shrink;
        List<FormattedCharSequence> lines = font.split(Markup.parse(raw, true), (int) (Settings.get().maxLineWidth / shrink));
        int maxW = 0;
        for (FormattedCharSequence seq : lines) {
            maxW = Math.max(maxW, font.width(seq));
        }
        return new double[] {(maxW + 8) * base, (lines.size() * (font.lineHeight + 1) + 4) * base};
    }

    /** Where a mob's bubble sits (the middle of its bottom edge). */
    static Vec3 anchor(net.minecraft.world.entity.Entity e, float partial) {
        double nameOffset = e.shouldShowName() ? 0.48 : 0.0;
        return e.getPosition(partial).add(0, e.getBbHeight() + 0.5 + nameOffset, 0);
    }

    /** Draws a bubble at the pose's origin; the caller has already positioned and camera-rotated the pose. */
    static void draw(PoseStack pose, MultiBufferSource buffers, Bubble bubble, float partial, int light) {
        draw(pose, buffers, bubble, partial, light, false);
    }

    /** @param front draw on top of everything (used when the speaker is visible, so walls never cut the text). */
    static void draw(PoseStack pose, MultiBufferSource buffers, Bubble bubble, float partial, int light, boolean front) {
        draw(pose, buffers, bubble, partial, light, front, 0);
    }

    /** Opacity multiplier for text this far from the camera: full up close, fading towards the edge of range. */
    static float distanceFade(double dist) {
        Settings cfg = Settings.get();
        if (!cfg.distanceFade || dist <= cfg.fadeStartDistance) {
            return 1f;
        }
        double end = Math.max(cfg.fadeStartDistance + 1, cfg.range);
        double t = Math.min(1, (dist - cfg.fadeStartDistance) / (end - cfg.fadeStartDistance));
        return (float) (1 - t * (1 - cfg.fadeMinOpacity));
    }

    /** Every mob's bubble gets a panel; block sounds (doors, pressure plates...) don't. */
    private static boolean wantsPanel(Bubble bubble, String text) {
        Settings cfg = Settings.get();
        return cfg.panel && cfg.panelOpacity > 0 && !bubble.block && !text.isBlank();
    }

    /** Drawing on the screen (see Overlay): GUI pixels per block where the bubble is; 0 in the world. */
    private static float SCREEN;

    /** A bubble flat on the screen, at the pose's origin (its anchor), sized as it would look at that distance. */
    static void drawOnScreen(PoseStack pose, MultiBufferSource buffers, Bubble bubble, float partial, double dist,
            float perBlock) {
        SCREEN = perBlock;
        try {
            draw(pose, buffers, bubble, partial, LightTexture.FULL_BRIGHT, false, dist);
        } finally {
            SCREEN = 0;
        }
    }

    /** How far toward the focus panel opacity the bubble being drawn is (0..1). */
    private static float PANEL_BOOST;

    private static int panelRgb = -1;
    private static String panelRgbFrom;

    private static int panelRgb() {
        String c = Settings.get().panelColor;
        if (c == null || !c.equals(panelRgbFrom)) {
            panelRgbFrom = c;
            try {
                panelRgb = Integer.parseInt(c == null ? "1C1916" : c.replace("#", "").trim(), 16) & 0xFFFFFF;
            } catch (NumberFormatException e) {
                panelRgb = 0x1C1916;
            }
        }
        return panelRgb;
    }

    /** Insets per row from the top (or bottom) edge, in text pixels: the corner's shape. */
    private static float[][] cornerRows() {
        String c = Settings.get().panelCorners == null ? "pixel" : Settings.get().panelCorners.toLowerCase(java.util.Locale.ROOT);
        return switch (c) {
            case "square" -> new float[0][];
            case "soft" -> {
                // a quarter circle of radius 3, in half-pixel rows
                float r = 3f;
                int steps = 6;
                float[][] rows = new float[steps][];
                for (int k = 0; k < steps; k++) {
                    float h = r / steps, mid = (k + 0.5f) * h;
                    float dy = r - mid;
                    rows[k] = new float[] {h, r - (float) Math.sqrt(Math.max(0, r * r - dy * dy))};
                }
                yield rows;
            }
            default -> new float[][] {{1, 2}, {1, 1}}; // two steps, like vanilla tooltips and buttons
        };
    }

    /** A translucent rounded panel from (x0, y0) to (x1, y1), drawn just behind the text. */
    private static void panel(Matrix4f m, MultiBufferSource buffers, float x0, float y0, float x1, float y1, int textAlpha,
            int light, boolean front, float depth) {
        double base = Math.max(0, Math.min(1, Settings.get().panelOpacity));
        double strong = Math.max(base, Math.min(1, Settings.get().focusPanelOpacity));
        int a = (int) (textAlpha * (base + (strong - base) * PANEL_BOOST));
        if (a <= 2) {
            return;
        }
        int color = (a << 24) | panelRgb();
        VertexConsumer vc = buffers.getBuffer(SCREEN > 0 ? RenderType.gui()
                : front ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground());
        float z = SCREEN > 0 ? 0f : depth;
        float[][] rows = cornerRows();
        float top = y0, bottom = y1;
        for (float[] row : rows) {
            quad(vc, m, x0 + row[1], top, x1 - row[1], top + row[0], z, color, light);
            quad(vc, m, x0 + row[1], bottom - row[0], x1 - row[1], bottom, z, color, light);
            top += row[0];
            bottom -= row[0];
        }
        if (bottom > top) {
            quad(vc, m, x0, top, x1, bottom, z, color, light);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int color,
            int light) {
        vc.addVertex(m, x0, y0, z).setColor(color).setLight(light);
        vc.addVertex(m, x0, y1, z).setColor(color).setLight(light);
        vc.addVertex(m, x1, y1, z).setColor(color).setLight(light);
        vc.addVertex(m, x1, y0, z).setColor(color).setLight(light);
    }

    static void draw(PoseStack pose, MultiBufferSource buffers, Bubble bubble, float partial, int light, boolean front,
            double dist) {
        Settings cfg = Settings.get();
        float lo = bubble.lo(partial), hi = bubble.hi(partial);
        float s = bubble.scale(partial) * (1f - lo * (1f - (float) Math.max(0.3, Math.min(1, cfg.focusDimScale))));
        if (s <= 0.01f) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        float dim = 1f - lo * (1f - (float) Math.max(0.1, Math.min(1, cfg.focusDimOpacity)));
        // in focus, distance doesn't fade it: it's the one being read
        float far = distanceFade(dist);
        far += (1f - far) * hi;
        int alpha = Math.max(8, Math.min(255, (int) (bubble.alpha(partial) * far * dim * 255)));
        PANEL_BOOST = hi;
        String raw = bubble.text();
        String text = Markup.plain(raw);
        // Longer lines shrink a little (down to minTextScale) and wrap wider, so they stay compact on screen.
        float shrink = 1f;
        if (Settings.get().shrinkLongText && text.length() > 60) {
            shrink = (float) Math.max(Settings.get().minTextScale, 1.0 - (text.length() - 60) / 400.0);
        }
        float base = (float) (0.025 * Settings.get().scale) * s * shrink;
        int wrap = (int) (Settings.get().maxLineWidth / shrink);
        List<FormattedCharSequence> lines = font.split(Markup.parse(raw, true), wrap);
        List<FormattedCharSequence> shade = font.split(Markup.parse(raw, false), wrap);
        int lh = font.lineHeight + 1;
        int total = lines.size() * lh;

        pose.pushPose();
        if (SCREEN > 0) {
            pose.scale(base * SCREEN, base * SCREEN, 1f); // the lift is already in where it was placed
        } else {
            pose.translate(0.0, bubble.lift(partial), 0.0);
            pose.scale(base, -base, base);
        }
        Matrix4f matrix = pose.last().pose();
        Matrix4f textMatrix = SCREEN > 0 ? new Matrix4f(matrix).translate(0, 0, 0.1f) : matrix;
        // Layers in the world sit a step apart (panel, then shadow, then text), far enough for the depth
        // buffer to keep them in order. Its precision falls off with the square of the distance, so the
        // step grows with it: 2 mm up close, about 4 mm at 32 blocks, 9 mm at 48.
        float step = 0f;
        if (SCREEN <= 0) {
            double d = matrix.getTranslation(new org.joml.Vector3f()).length();
            step = (float) (Math.max(0.002, d * d * 4e-6) / base);
        }
        Matrix4f shadowMatrix = SCREEN > 0 ? textMatrix : new Matrix4f(matrix).translate(0, 0, step);
        int black = alpha << 24;
        int white = (alpha << 24) | 0xFFFFFF;
        if (wantsPanel(bubble, text)) {
            int maxW = 0;
            for (FormattedCharSequence seq : lines) {
                maxW = Math.max(maxW, font.width(seq));
            }
            panel(matrix, buffers, -maxW / 2f - 4, -total - 2, maxW / 2f + 4, 2, alpha, light, front, step * 2);
        }
        // Every shadow first, as a batch of its own, then the text. Translucent text is sorted glyph by glyph
        // when a batch is drawn, so a shadow sharing the text's batch can land on top of its letter (the
        // see-through and on-screen modes have no depth test to settle it). Separate batches can't swap.
        Font.DisplayMode shadowMode = SCREEN <= 0 && front ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
        Font.DisplayMode textMode = SCREEN > 0 ? Font.DisplayMode.NORMAL
                : front ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.POLYGON_OFFSET;
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence seq = lines.get(i);
            FormattedCharSequence sh = i < shade.size() ? shade.get(i) : seq;
            float x = -font.width(seq) / 2f;
            font.drawInBatch(sh, x + 1f, i * lh - total + 1f, black, false, shadowMatrix, buffers, shadowMode, 0, light);
        }
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endLastBatch();
        }
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence seq = lines.get(i);
            float x = -font.width(seq) / 2f;
            font.drawInBatch(seq, x, i * lh - total, white, false, SCREEN > 0 ? textMatrix : matrix, buffers, textMode, 0, light);
        }
        pose.popPose();
    }
}
