package io.github.highverve.villagesrebuilt;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.PathType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Villagers, guards and golems path around fire, campfires, magma, berry bushes and powder snow rather than across them.
 */
final class Hazards {
    private Hazards() {
    }

    static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof Mob m)) {
            return;
        }
        if (!(m instanceof net.minecraft.world.entity.npc.AbstractVillager
                || m instanceof net.minecraft.world.entity.animal.IronGolem
                || m instanceof net.minecraft.world.entity.animal.SnowGolem || GuardCompat.isGuard(m))) {
            return;
        }
        boolean fireproof = m.fireImmune();
        if (!fireproof) {
            m.setPathfindingMalus(PathType.DAMAGE_FIRE, -1.0f);
            m.setPathfindingMalus(PathType.DANGER_FIRE, 16.0f);
            m.setPathfindingMalus(PathType.LAVA, -1.0f);
        }
        m.setPathfindingMalus(PathType.DAMAGE_OTHER, -1.0f);
        m.setPathfindingMalus(PathType.DANGER_OTHER, 8.0f);
        m.setPathfindingMalus(PathType.POWDER_SNOW, -1.0f);
        m.setPathfindingMalus(PathType.DANGER_POWDER_SNOW, 8.0f);
    }
}
