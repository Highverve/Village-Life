package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Villagers and guards fallen into a pit in the ground (a hole two deep they can't jump out of) dig themselves a step
 * out of it, through plain ground only, never into anything built. If there's no way to dig out, after 30 seconds
 * they're found back at the bell. Either way the hole is noted, and once it's empty the village's repair crew fills it
 * in with the ground around it (and puts back the step).
 *
 * Only a pit in natural ground counts: a villager in a cell someone built (a trading hall, a jail) is left where they are.
 */
final class Stuck {
    private Stuck() {
    }

    /** When each villager was first seen stuck (game time), and whether they've tried digging. */
    private static final Map<UUID, long[]> SINCE = new HashMap<>();
    /** Holes waiting for their villager to be gone before they're noted for the repair crew. */
    private static final List<Hole> HOLES = new ArrayList<>();
    /** How long stuck before digging, and before being found back at the bell (ticks). */
    private static final int DIG_AFTER = 100, HOME_AFTER = 600;
    /** Villagers perched on a block that won't step down: {first seen there (game time), where (packed)}. */
    private static final Map<UUID, long[]> PERCHED = new HashMap<>();
    /** How long a villager who wants to be somewhere stands still on a perch before being helped down (ticks). */
    private static final int PERCH_AFTER = 200;

    private record Hole(String dim, BlockPos feet, BlockState fill, Map<BlockPos, BlockState> dug, long at) {
    }

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 20 != 7) {
            return;
        }
        java.util.Set<Mob> seen = new java.util.HashSet<>();
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            ServerLevel level = p.serverLevel();
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(64, 32, 64),
                    m -> m.isAlive() && (m instanceof AbstractVillager || GuardCompat.isGuard(m)))) {
                if (seen.add(m)) {
                    look(level, m);
                }
            }
        }
        SINCE.keySet().removeIf(id -> seen.stream().noneMatch(m -> m.getUUID().equals(id)));
        PERCHED.keySet().removeIf(id -> seen.stream().noneMatch(m -> m.getUUID().equals(id)));
        fillHoles(srv);
    }

    private static void look(ServerLevel level, Mob m) {
        if (m instanceof Villager v) {
            perch(level, v);
        }
        if (!m.onGround() || m.isPassenger() || m.isLeashed() || m.isSleeping() || !trapped(level, m.blockPosition())) {
            SINCE.remove(m.getUUID());
            return;
        }
        long now = level.getGameTime();
        long[] s = SINCE.computeIfAbsent(m.getUUID(), k -> new long[] {now, 0});
        long stuck = now - s[0];
        if (stuck >= DIG_AFTER && s[1] == 0) {
            s[1] = 1;
            digOut(level, m);
        } else if (stuck >= HOME_AFTER) {
            SINCE.remove(m.getUUID());
            home(level, m);
        }
    }

    /** Standing in a pit of plain ground, open above, with no side they can walk or jump out of. */
    static boolean trapped(ServerLevel level, BlockPos f) {
        if (solid(level, f) || solid(level, f.above()) || solid(level, f.above(2)) || !solid(level, f.below())) {
            return false;
        }
        for (Direction d : SIDES) {
            BlockPos n = f.relative(d);
            boolean low = solid(level, n), high = solid(level, n.above());
            if (!high && (!low || !solid(level, n.above(2)))) {
                return false; // walk out, or jump up a block
            }
            if (low && !ground(level, n) || high && !ground(level, n.above())) {
                return false; // walled in by something built: someone's cell, not a pit
            }
        }
        return true;
    }

    /**
     * A villager standing on a block (a raised block indoors, say) who wants to go somewhere but hasn't moved in 10
     * seconds, with no way out on the level and a one-block step down beside them: their pathfinding sometimes won't
     * take that step, so they're helped down it (toward where they're going), and walk on from there.
     */
    private static void perch(ServerLevel level, Villager v) {
        BlockPos f = v.blockPosition();
        var brain = v.getBrain();
        var walk = brain.getMemory(MemoryModuleType.WALK_TARGET);
        BlockPos to = walk.isPresent() ? walk.get().getTarget().currentBlockPosition() : null;
        boolean wants = to != null && to.distSqr(f) > 3 * 3 || brain.hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        BlockPos down = wants && v.onGround() && !v.isSleeping() && !v.isPassenger() && !v.isLeashed() && !v.isTrading()
                ? stepDown(level, f, to) : null;
        if (down == null) {
            PERCHED.remove(v.getUUID());
            return;
        }
        long now = level.getGameTime();
        long[] s = PERCHED.get(v.getUUID());
        if (s == null || s[1] != f.asLong()) {
            PERCHED.put(v.getUUID(), new long[] {now, f.asLong()});
            return;
        }
        if (now - s[0] < PERCH_AFTER) {
            return;
        }
        PERCHED.remove(v.getUUID());
        v.getNavigation().stop();
        v.teleportTo(down.getX() + 0.5, down.getY(), down.getZ() + 0.5);
        brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} was stuck up on a block at {}; helped down", v.getName().getString(),
                f.toShortString());
    }

    /**
     * Where a villager on a perch can step down (feet and head clear, the ground a block lower), nearest the way
     * they're going; null if there's a way out on the level (then it's not a perch) or no step down.
     */
    private static BlockPos stepDown(ServerLevel level, BlockPos f, BlockPos to) {
        if (!solid(level, f.below()) || solid(level, f) || solid(level, f.above())) {
            return null;
        }
        BlockPos best = null;
        for (Direction d : SIDES) {
            BlockPos n = f.relative(d);
            if (solid(level, n) || solid(level, n.above())) {
                continue;
            }
            if (solid(level, n.below())) {
                return null; // they can walk off on the level
            }
            BlockPos landing = n.below();
            if (!solid(level, landing) && solid(level, landing.below()) && level.getFluidState(landing).isEmpty()
                    && level.getFluidState(landing.below()).isEmpty()
                    && (best == null || to != null && landing.distSqr(to) < best.distSqr(to))) {
                best = landing;
            }
        }
        return best;
    }

    /** Digs a step out (toward the bell first) and walks them up it. */
    private static void digOut(ServerLevel level, Mob m) {
        BlockPos f = m.blockPosition();
        BlockPos bell = Crimes.bell(level, f, 96);
        List<Direction> order = new ArrayList<>(List.of(SIDES));
        if (bell != null) {
            order.sort(java.util.Comparator.comparingDouble(d -> f.relative(d, 3).distSqr(bell)));
        }
        for (Direction d : order) {
            BlockPos n = f.relative(d), e = n.relative(d);
            // the step: n stays as the tread (feet one up), the two above it and the headroom come out
            List<BlockPos> dig = new ArrayList<>();
            for (int k = 1; k <= 3; k++) {
                if (solid(level, n.above(k))) {
                    dig.add(n.above(k));
                }
            }
            boolean stepUp = solid(level, e.above()) && !solid(level, e.above(2)) && !solid(level, e.above(3));
            boolean walk = !solid(level, e.above()) && !solid(level, e.above(2));
            if (!solid(level, n) || !(stepUp || walk) || dig.isEmpty()) {
                continue;
            }
            boolean ok = true;
            for (BlockPos q : dig) {
                ok &= diggable(level, q);
            }
            if (!ok) {
                continue;
            }
            Map<BlockPos, BlockState> dug = new HashMap<>();
            for (BlockPos q : dig) {
                dug.put(q.immutable(), level.getBlockState(q));
                level.destroyBlock(q, false, m);
            }
            m.swing(InteractionHand.MAIN_HAND);
            m.getNavigation().moveTo(e.getX() + 0.5, e.getY() + (stepUp ? 2 : 1), e.getZ() + 0.5, 0.6);
            HOLES.add(new Hole(level.dimension().location().toString(), f.immutable(), common(level, f), dug,
                    level.getGameTime()));
            VillagesRebuilt.LOG.info("[villages_rebuilt] {} dug out of a hole at {}", m.getName().getString(), f.toShortString());
            return;
        }
    }

    /** No way to dig out: found back by the bell. */
    private static void home(ServerLevel level, Mob m) {
        BlockPos f = m.blockPosition();
        BlockPos bell = Crimes.bell(level, f, 128);
        if (bell == null) {
            return;
        }
        BlockPos spot = null;
        for (int r = 1; r <= 5 && spot == null; r++) {
            for (int x = -r; x <= r && spot == null; x++) {
                for (int z = -r; z <= r && spot == null; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) {
                        continue;
                    }
                    BlockPos g = Builds.groundAtPublic(level, bell.getX() + x, bell.getZ() + z);
                    BlockState under = level.getBlockState(g);
                    if (Math.abs(g.getY() - bell.getY()) <= 4 && under.isFaceSturdy(level, g, Direction.UP)
                            && under.getFluidState().isEmpty() && !solid(level, g.above()) && !solid(level, g.above(2))) {
                        spot = g.above();
                    }
                }
            }
        }
        if (spot == null) {
            return;
        }
        m.getNavigation().stop();
        m.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        HOLES.add(new Hole(level.dimension().location().toString(), f.immutable(), common(level, f), Map.of(),
                level.getGameTime()));
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} couldn't get out of a hole at {}; found back at the bell",
                m.getName().getString(), f.toShortString());
    }

    /** Once nobody's in a hole any more, the repair crew is set to fill it in (and put back the step dug out of it). */
    private static void fillHoles(MinecraftServer srv) {
        var it = HOLES.iterator();
        while (it.hasNext()) {
            Hole h = it.next();
            ServerLevel level = null;
            for (ServerLevel l : srv.getAllLevels()) {
                if (l.dimension().location().toString().equals(h.dim())) {
                    level = l;
                }
            }
            if (level == null || level.getGameTime() - h.at() > 24000) {
                it.remove();
                continue;
            }
            if (!level.hasChunkAt(h.feet()) || !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                    new AABB(h.feet()).inflate(1.5, 2, 1.5), net.minecraft.world.entity.LivingEntity::isAlive).isEmpty()) {
                continue;
            }
            it.remove();
            for (var en : h.dug().entrySet()) {
                Repairs.fill(level, en.getKey(), en.getValue());
            }
            Repairs.fill(level, h.feet(), h.fill());
            Repairs.fill(level, h.feet().above(), h.fill());
        }
    }

    /** The ground the hole's walls are mostly made of: what it's filled back in with. */
    private static BlockState common(ServerLevel level, BlockPos f) {
        Map<Block, Integer> n = new HashMap<>();
        for (Direction d : SIDES) {
            for (int k = 0; k <= 1; k++) {
                BlockState s = level.getBlockState(f.relative(d).above(k));
                if (ground(level, f.relative(d).above(k))) {
                    // grass or mycelium on a wall's top is still dirt underneath
                    Block b = s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.MYCELIUM) || s.is(Blocks.PODZOL) ? Blocks.DIRT : s.getBlock();
                    n.merge(b, 1, Integer::sum);
                }
            }
        }
        return n.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey().defaultBlockState())
                .orElse(Blocks.DIRT.defaultBlockState());
    }

    private static boolean solid(ServerLevel level, BlockPos q) {
        BlockState s = level.getBlockState(q);
        return !s.getCollisionShape(level, q).isEmpty();
    }

    /** Plain ground: earth, stone, sand and the like, not placed by anyone, not part of the village's buildings. */
    private static boolean ground(ServerLevel level, BlockPos q) {
        BlockState s = level.getBlockState(q);
        if (s.hasBlockEntity() || !(s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE) || s.is(BlockTags.TERRACOTTA)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND) || s.is(Blocks.MUD))) {
            return false;
        }
        String k = Repairs.key(level, q);
        return !LifeState.data.playerPlaced.contains(k) && !LifeState.data.placedBlocks.contains(k);
    }

    /** May a villager dig this out? Plain ground, outside every building, jail and street, with no water or lava by it. */
    private static boolean diggable(ServerLevel level, BlockPos q) {
        BlockState s = level.getBlockState(q);
        if (!ground(level, q) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND) || s.getDestroySpeed(level, q) < 0
                || Builds.inside(level, q) || Repairs.villagePiece(level, q)
                || Jails.overlaps(level, q.getX(), q.getY(), q.getZ(), q.getX(), q.getY(), q.getZ())) {
            return false;
        }
        for (Direction d : Direction.values()) {
            if (!level.getFluidState(q.relative(d)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    static void clear() {
        SINCE.clear();
        PERCHED.clear();
        HOLES.clear();
    }
}
