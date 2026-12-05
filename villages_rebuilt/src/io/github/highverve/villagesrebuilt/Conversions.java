package io.github.highverve.villagesrebuilt;

import java.util.List;
import java.util.Objects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * When a villager becomes a guard (Guard Villagers' sneak + right-click, or picking up a fallen guard's weapon),
 * the guard is a new entity. Carry over who they were: how they feel about people, their memories (via Village
 * Voices), and hand back anything they were keeping.
 */
final class Conversions {
    private static final String REGARD = "villages_rebuilt:regard";

    private Conversions() {
    }

    static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || e.loadedFromDisk() || !(e.getEntity() instanceof Mob guard)
                || !GuardCompat.isGuard(guard)) {
            return;
        }
        List<Villager> near = e.getLevel().getEntitiesOfClass(Villager.class, guard.getBoundingBox().inflate(0.6),
                v -> v.isAlive() && !v.isRemoved() && v.distanceToSqr(guard) < 0.01 && Objects.equals(v.getCustomName(), guard.getCustomName()));
        if (near.isEmpty()) {
            return;
        }
        Villager v = near.get(0);
        if (v.getPersistentData().contains(REGARD) && !guard.getPersistentData().contains(REGARD)) {
            guard.getPersistentData().put(REGARD, v.getPersistentData().getCompound(REGARD).copy());
        }
        for (Gifts.Kept k : Gifts.stored(v)) {
            Gifts.drop(v, k.stack(), v.level().getNearestPlayer(v, 16));
        }
        v.getPersistentData().remove(Gifts.KEY);
        VillagesRebuiltApi.fire(guard, null, "converted", v.getUUID().toString());
    }
}
