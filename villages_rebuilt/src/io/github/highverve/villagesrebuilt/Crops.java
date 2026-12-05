package io.github.highverve.villagesrebuilt;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * The village's fields: harvesting them in front of a villager is crop theft (a warning first, then fines), and
 * trampling them is a minor upset. Your own plantings, community service, and friends of the farmers are exempt.
 */
final class Crops {
    private static final Map<String, int[]> TODAY = new HashMap<>(); // player|bell|day -> {thefts, trampled}

    private Crops() {
    }

    static void clear() {
        TODAY.clear();
    }

    private static String key(ServerLevel level, BlockPos pos) {
        return level.dimension().location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    /** Crops a player plants are theirs to harvest. */
    static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level)
                || !e.getPlacedBlock().is(BlockTags.CROPS)) {
            return;
        }
        if (Crimes.bell(level, e.getPos(), 64) == null) {
            return;
        }
        Service.onReplant(level, e.getPos(), p);
        if (LifeState.data.plantedCrops.add(key(level, e.getPos()))) {
            if (LifeState.data.plantedCrops.size() > 4000) {
                LifeState.data.plantedCrops.clear();
            }
            LifeState.save();
        }
    }

    static void onBreak(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !LifeSettings.get().cropTheft || !(e.getPlayer() instanceof ServerPlayer p)
                || p.isCreative() || !(e.getLevel() instanceof ServerLevel level) || !e.getState().is(BlockTags.CROPS)) {
            return;
        }
        if (LifeState.data.plantedCrops.remove(key(level, e.getPos()))) {
            LifeState.save();
            return; // theirs
        }
        BlockState s = e.getState();
        boolean ripe = s.getBlock() instanceof CropBlock c && c.isMaxAge(s);
        upset(level, e.getPos(), p, ripe);
    }

    /** Trampling farmland with crops on it. */
    static void onTrample(BlockEvent.FarmlandTrampleEvent e) {
        if (!LifeSettings.get().cropTheft || !(e.getEntity() instanceof ServerPlayer p) || p.isCreative()
                || !(e.getLevel() instanceof ServerLevel level)
                || !level.getBlockState(e.getPos().above()).is(BlockTags.CROPS)
                || LifeState.data.plantedCrops.contains(key(level, e.getPos().above()))) {
            return;
        }
        upset(level, e.getPos(), p, false);
    }

    private static void upset(ServerLevel level, BlockPos pos, ServerPlayer p, boolean ripe) {
        BlockPos bell = Crimes.bell(level, pos, 64);
        if (bell == null) {
            return;
        }
        if (ripe && Service.farming(p)) {
            return; // working off a fine in the fields
        }
        Mob witness = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16, 6, 16),
                m -> m.isAlive() && !m.isSleeping() && (m instanceof Villager v && !v.isBaby() || GuardCompat.isGuard(m))
                        && m.hasLineOfSight(p))) {
            if (witness == null || m.distanceToSqr(p) < witness.distanceToSqr(p)) {
                witness = m;
            }
        }
        if (witness == null || Regard.get(witness, p) >= 25) {
            return;
        }
        Villager farmer = null;
        for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(32, 8, 32),
                v -> v.isAlive() && v.getVillagerData().getProfession() == VillagerProfession.FARMER)) {
            if (farmer == null || v.distanceToSqr(p) < farmer.distanceToSqr(p)) {
                farmer = v;
            }
        }
        if (farmer != null && Regard.get(farmer, p) >= 25) {
            return; // the farmer doesn't mind
        }
        String k = p.getUUID() + "|" + bell.toShortString() + "|" + level.getDayTime() / 24000L;
        int[] t = TODAY.computeIfAbsent(k, x -> new int[] {0, 0});
        if (TODAY.size() > 300) {
            TODAY.clear();
            TODAY.put(k, t);
        }
        if (!ripe) {
            t[1]++;
            if (t[1] == 1) {
                Regard.adjust(witness, p, -1);
                VillagesRebuiltApi.fire(witness, p, "crop_trample", "");
            }
            return;
        }
        t[0]++;
        Regard.adjust(farmer != null ? farmer : witness, p, -1);
        if (t[0] == 1) {
            Crimes.warn(level, pos, p, "taking crops from the fields");
            VillagesRebuiltApi.fire(witness, p, "crop_warn", "");
        } else if (t[0] % 3 == 0) {
            Crimes.add(level, pos, p, 1, "stealing crops", false, false);
            VillagesRebuiltApi.fire(witness, p, GuardCompat.isGuard(witness) ? "crop_fine_guard" : "crop_fine", "");
        }
    }
}
