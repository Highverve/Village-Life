package io.github.highverve.actiontext;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

/** Sound text such as *click* or *creak* above blocks when they make their "used" sound. */
public final class BlockBubbles {
    private static final class Entry {
        final double x, y, z;
        final Bubble bubble;

        Entry(double x, double y, double z, Bubble bubble) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.bubble = bubble;
        }
    }

    /** One bubble per block position, oldest first. */
    private static final Map<BlockPos, Entry> ACTIVE = new LinkedHashMap<>();
    private static final Random RNG = new Random();
    private static ClientLevel lastLevel;

    private BlockBubbles() {
    }

    static void onSound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        Settings cfg = Settings.get();
        if (sound == null || !cfg.enabled || sound.isRelative()) {
            return;
        }
        if (sound.getSource() != SoundSource.BLOCKS) {
            // Mob sounds listed by exact id (e.g. the Kodama's rattle) go to the nearest mob at the sound.
            List<String> mobLines = LineBank.INSTANCE.exactSoundLines(sound.getLocation().toString());
            if (!mobLines.isEmpty()) {
                Tracker.sayAtSound(sound.getX(), sound.getY(), sound.getZ(),
                        mobLines.get(RNG.nextInt(mobLines.size())));
            }
            return;
        }
        if (!cfg.blockSounds) {
            return;
        }
        List<String> lines = LineBank.INSTANCE.soundLines(sound.getLocation().toString());
        if (lines.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        double sx = sound.getX(), sy = sound.getY(), sz = sound.getZ();
        if (mc.player.distanceToSqr(sx, sy, sz) > cfg.range * cfg.range) {
            return;
        }
        BlockPos pos = BlockPos.containing(sx, sy, sz);
        BlockState clicked = level.getBlockState(pos);
        if (clicked.getBlock() instanceof DoorBlock) {
            // Doors: middle of the upper half, just in front of the panel on the player's side.
            BlockPos upper = clicked.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos : pos.above();
            BlockPos lower = upper.below();
            AABB box = level.getBlockState(upper).getShape(level, upper).isEmpty()
                    ? new AABB(0, 0, 0, 1, 1, 1) : level.getBlockState(upper).getShape(level, upper).bounds();
            double cx = upper.getX() + (box.minX + box.maxX) / 2;
            double cz = upper.getZ() + (box.minZ + box.maxZ) / 2;
            boolean thinX = box.getXsize() < box.getZsize();
            double out = 0.35;
            if (thinX) {
                cx += Math.signum(mc.player.getX() - cx) * (box.getXsize() / 2 + out);
            } else {
                cz += Math.signum(mc.player.getZ() - cz) * (box.getZsize() / 2 + out);
            }
            String text = lines.get(RNG.nextInt(lines.size()));
            ACTIVE.remove(upper);
            ACTIVE.remove(lower);
            trim(cfg);
            ACTIVE.put(upper, new Entry(cx, upper.getY() + 0.4, cz, new Bubble(text, true)));
            return;
        }
        double top = pos.getY() + blockTop(level, pos);
        // Two-tall blocks (doors, tall modded blocks): sit above the upper half.
        BlockState here = level.getBlockState(pos);
        BlockPos above = pos.above();
        if (!here.isAir() && level.getBlockState(above).is(here.getBlock())) {
            top = above.getY() + blockTop(level, above);
        }
        String text = lines.get(RNG.nextInt(lines.size()));
        ACTIVE.remove(pos);
        trim(cfg);
        ACTIVE.put(pos, new Entry(pos.getX() + 0.5, top + 0.3, pos.getZ() + 0.5, new Bubble(text, true)));
    }

    private static void trim(Settings cfg) {
        while (ACTIVE.size() >= cfg.maxBlockBubbles) {
            Iterator<BlockPos> it = ACTIVE.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    private static double blockTop(ClientLevel level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
        return shape.isEmpty() ? 0.6 : shape.max(Direction.Axis.Y);
    }

    static void tick(Minecraft mc) {
        if (mc.level != lastLevel) {
            ACTIVE.clear();
            lastLevel = mc.level;
        }
        if (mc.level == null || mc.isPaused() || ACTIVE.isEmpty()) {
            return;
        }
        ACTIVE.values().removeIf(e -> ++e.bubble.age >= e.bubble.lifetime);
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()
                || !Settings.get().enabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Map.Entry<BlockPos, Entry> me : ACTIVE.entrySet()) {
            Entry e = me.getValue();
            boolean front = Settings.get().textInFront && mc.level != null
                    && Visibility.clear(mc.level, cam, new Vec3(e.x, e.y, e.z), me.getKey(), me.getKey().below());
            double dist = Math.sqrt(cam.distanceToSqr(e.x, e.y, e.z));
            e.bubble.block = true;
            if (Overlay.on()) {
                if (mc.level != null && Visibility.clear(mc.level, cam, new Vec3(e.x, e.y, e.z), me.getKey(), me.getKey().below())) {
                    Overlay.queue(new Vec3(e.x, e.y, e.z), e.bubble, dist, false);
                }
                continue;
            }
            pose.pushPose();
            pose.translate(e.x - cam.x, e.y - cam.y, e.z - cam.z);
            pose.mulPose(event.getCamera().rotation());
            BubbleRenderer.draw(pose, buffers, e.bubble, partial, LightTexture.FULL_BRIGHT, front, dist);
            pose.popPose();
        }
        buffers.endBatch();
    }
}
