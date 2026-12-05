package io.github.highverve.villagevoices;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Line of sight that sees (and talks) through what you can see through: iron bars, glass and panes, fences, fence
 * gates, walls and chains. Minecraft's own stops at anything with a collision box, so a villager behind a fence or a
 * prisoner behind bars couldn't be spoken to.
 */
final class Sight {
    private Sight() {
    }

    /** Can {@code viewer} see {@code target} (its eyes or its middle)? */
    static boolean sees(Entity viewer, Entity target) {
        if (viewer.level() != target.level()) {
            return false;
        }
        Vec3 from = viewer.getEyePosition();
        return clear(viewer.level(), from, target.getEyePosition(), viewer)
                || clear(viewer.level(), from, target.getBoundingBox().getCenter(), viewer);
    }

    /** Nothing but see-through blocks between the two points. */
    static boolean clear(Level level, Vec3 from, Vec3 to, Entity who) {
        Vec3 dir = to.subtract(from);
        double total = dir.length();
        if (total < 0.01) {
            return true;
        }
        dir = dir.scale(1 / total);
        Vec3 start = from;
        for (int i = 0; i < 16; i++) {
            BlockHitResult hit = level.clip(new ClipContext(start, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
            if (hit.getType() == HitResult.Type.MISS) {
                return true;
            }
            BlockPos p = hit.getBlockPos();
            if (!seeThrough(level.getBlockState(p))) {
                return false;
            }
            // on past this block, along the line
            Vec3 at = hit.getLocation();
            int guard = 0;
            while (BlockPos.containing(at).equals(p) && guard++ < 40) {
                at = at.add(dir.scale(0.05));
            }
            if (at.subtract(from).length() >= total) {
                return true;
            }
            start = at;
        }
        return false;
    }

    /** Bars, panes, glass, fences, fence gates, walls, chains. */
    static boolean seeThrough(BlockState s) {
        var b = s.getBlock();
        return b instanceof IronBarsBlock || b instanceof TransparentBlock || b instanceof FenceBlock
                || b instanceof FenceGateBlock || b instanceof WallBlock || b instanceof ChainBlock
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS)
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES);
    }
}
