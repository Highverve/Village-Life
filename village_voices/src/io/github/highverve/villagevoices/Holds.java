package io.github.highverve.villagevoices;

import io.github.highverve.villagelife.VillageLifeApi;
import java.util.UUID;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** Keeps a talking mob still and facing someone (done by Village Life on the integrated server). */
final class Holds {
    private Holds() {
    }

    static void hold(Mob mob, Entity target, int ticks) {
        IntegratedServer srv = Life.srv();
        if (srv == null || mob == null || target == null) {
            return;
        }
        UUID m = mob.getUUID(), t = target.getUUID();
        srv.execute(() -> VillageLifeApi.hold(srv, m, t, ticks));
    }

    static void release(Mob mob) {
        IntegratedServer srv = Life.srv();
        if (srv == null || mob == null) {
            return;
        }
        UUID m = mob.getUUID();
        srv.execute(() -> VillageLifeApi.release(srv, m));
    }
}
