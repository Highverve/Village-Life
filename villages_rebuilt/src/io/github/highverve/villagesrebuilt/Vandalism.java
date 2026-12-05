package io.github.highverve.villagesrebuilt;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Breaking parts of villagers' homes (walls, doors, windows...) in front of them costs a little regard; a lot of it
 * adds a small fine. Blocks the player placed themselves are theirs to take down.
 */
final class Vandalism {
    private static final Pattern HOUSE = Pattern.compile(
            "(planks|_log$|_wood$|door|stairs|slab|fence|glass|pane|bricks?$|brick_|cobblestone|_wall$|_bed$|trapdoor"
                    + "|terracotta|lantern|bookshelf|carpet|_wool$|bell$)");
    private static final Pattern NOT_HOUSE = Pattern.compile("(leaves|torch|sapling|ore|mushroom|coral|_bars$)");
    private static final String SEEN = "villages_rebuilt:vandal_seen";

    private static final class Tally {
        long day;
        int count;
        long lastSpoke = -1_000_000L;
    }

    private static final Map<UUID, Tally> TALLY = new ConcurrentHashMap<>();

    private Vandalism() {
    }

    private static String key(ServerLevel level, BlockPos p) {
        return level.dimension().location() + "|" + p.getX() + "|" + p.getY() + "|" + p.getZ();
    }

    static boolean houseBlock(ServerLevel level, BlockPos pos, BlockState st) {
        String path = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        if (NOT_HOUSE.matcher(path).find() || !HOUSE.matcher(path).find()) {
            return false;
        }
        if (st.is(BlockTags.LOGS)) {
            for (Direction d : Direction.values()) {
                if (level.getBlockState(pos.relative(d)).is(BlockTags.LEAVES)) {
                    return false; // a tree, not a house
                }
            }
        }
        return true;
    }

    private static boolean inVillage(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(32, 16, 32)).isEmpty();
    }

    static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof Player)
                || !LifeSettings.get().vandalism || !houseBlock(level, e.getPos(), e.getPlacedBlock())
                || !inVillage(level, e.getPos())) {
            return;
        }
        LifeState.data.placedBlocks.add(key(level, e.getPos()));
    }

    static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || e.getPlayer() == null || e.getPlayer().isCreative()
                || !LifeSettings.get().vandalism) {
            return;
        }
        if (LifeState.data.placedBlocks.remove(key(level, e.getPos())) || !houseBlock(level, e.getPos(), e.getState())
                || !inVillage(level, e.getPos())) {
            return;
        }
        Player p = e.getPlayer();
        long day = level.getDayTime() / 24000L;
        List<Mob> witnesses = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16),
                m -> m.isAlive() && !m.isSleeping() && (m instanceof AbstractVillager || GuardCompat.isGuard(m))
                        && m.hasLineOfSight(p));
        if (witnesses.isEmpty()) {
            return;
        }
        Mob speaker = null;
        for (Mob m : witnesses) {
            CompoundTag t = m.getPersistentData().getCompound(SEEN);
            if (t.getLong("day") != day) {
                t.putLong("day", day);
                t.putInt("n", 0);
            }
            if (t.getInt("n") < LifeSettings.get().vandalismDailyLoss) {
                t.putInt("n", t.getInt("n") + 1);
                m.getPersistentData().put(SEEN, t);
                Regard.adjust(m, p, -1);
            }
            if (speaker == null || m.distanceToSqr(p) < speaker.distanceToSqr(p)) {
                speaker = m;
            }
        }
        Tally tally = TALLY.computeIfAbsent(p.getUUID(), k -> new Tally());
        if (tally.day != day) {
            tally.day = day;
            tally.count = 0;
        }
        tally.count++;
        if (!(LifeSettings.get().repairs && LifeSettings.get().repairBills) && tally.count % 8 == 0) {
            Crimes.add(level, e.getPos(), p, 1, "damaging village homes", false, false);
        }
        long now = level.getGameTime();
        if (now - tally.lastSpoke > 600) {
            tally.lastSpoke = now;
            VillagesRebuiltApi.fire(speaker, p, "vandal_seen", e.getState().getBlock().getName().getString());
        }
    }
}
