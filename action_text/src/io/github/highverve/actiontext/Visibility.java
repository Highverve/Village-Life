package io.github.highverve.actiontext;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

/** Line-of-sight checks so bubbles can draw in front of nearby walls, but stay hidden when truly behind blocks. */
final class Visibility {
    private Visibility() {
    }

    /** True if nothing opaque lies between {@code from} and {@code to}. Glass, panes, ice and the ignored blocks don't count. */
    static boolean clear(Level level, Vec3 from, Vec3 to, BlockPos ignoreA, BlockPos ignoreB) {
        Entity cam = Minecraft.getInstance().getCameraEntity();
        if (cam == null) {
            return false;
        }
        Vec3 start = from;
        for (int i = 0; i < 8; i++) {
            BlockHitResult hit = level.clip(new ClipContext(start, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cam));
            if (hit.getType() == HitResult.Type.MISS) {
                return true;
            }
            BlockPos p = hit.getBlockPos();
            if (!p.equals(ignoreA) && !p.equals(ignoreB) && !seeThrough(level.getBlockState(p))) {
                return false;
            }
            Vec3 dir = to.subtract(start);
            double len = dir.length();
            if (len < 0.05) {
                return true;
            }
            // step just past this block and keep looking
            Vec3 next = hit.getLocation().add(dir.scale(0.02 / len));
            if (next.distanceToSqr(to) >= start.distanceToSqr(to)) {
                return true;
            }
            start = next;
            if (level.getBlockState(BlockPos.containing(start)).equals(level.getBlockState(p))) {
                // still inside the same see-through block: jump to its far side
                start = start.add(dir.scale(0.5 / len));
            }
        }
        return false;
    }

    static boolean seeThrough(BlockState s) {
        return s.getBlock() instanceof HalfTransparentBlock || s.getBlock() instanceof IronBarsBlock
                || s.getBlock() instanceof BeaconBeamBlock || s.is(Tags.Blocks.GLASS_BLOCKS)
                || s.is(Tags.Blocks.GLASS_PANES);
    }
}
