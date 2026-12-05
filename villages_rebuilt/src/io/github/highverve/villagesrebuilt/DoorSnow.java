package io.github.highverve.villagesrebuilt;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/**
 * Villagers sweep snow off their doorsteps. Snow that piles up (Snow! Real Magic lets it build layer on layer) can
 * stand tall enough in front of a door that nobody gets in or out.
 */
final class DoorSnow {
    private DoorSnow() {
    }

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 200 != 100) {
            return;
        }
        Set<String> done = new HashSet<>();
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            ServerLevel level = p.serverLevel();
            for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(64, 24, 64),
                    Villager::isAlive)) {
                BlockPos c = v.blockPosition();
                if (!done.add(level.dimension().location() + " " + (c.getX() >> 3) + " " + (c.getY() >> 3) + " "
                        + (c.getZ() >> 3))) {
                    continue; // this patch of the village was swept already
                }
                sweep(level, c);
            }
        }
    }

    private static void sweep(ServerLevel level, BlockPos c) {
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-8, -3, -8), c.offset(8, 3, 8))) {
            BlockState s = level.getBlockState(q);
            if (!(s.getBlock() instanceof DoorBlock) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) {
                continue;
            }
            Direction f = s.getValue(DoorBlock.FACING);
            for (BlockPos step : new BlockPos[] {q.relative(f), q.relative(f.getOpposite())}) {
                for (BlockPos at : new BlockPos[] {step, step.above()}) {
                    if (snow(level.getBlockState(at))) {
                        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        }
    }

    private static boolean snow(BlockState s) {
        if (s.is(Blocks.SNOW)) {
            return true;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return id.getNamespace().equals("snowrealmagic") && id.getPath().startsWith("snow");
    }
}
