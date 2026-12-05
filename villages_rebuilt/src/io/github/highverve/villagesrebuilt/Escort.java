package io.github.highverve.villagesrebuilt;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Guards who agreed to come along (follow / patrol with you). Guard Villagers only lets heroes of the village lead
 * its guards, so Villages: Rebuilt walks them itself: close behind, catching up if left far behind, pausing to fight.
 */
final class Escort {
    private static final Map<UUID, UUID> GUARDS = new ConcurrentHashMap<>();

    private Escort() {
    }

    static void clear() {
        GUARDS.clear();
    }

    static void start(Mob guard, ServerPlayer p) {
        GUARDS.put(guard.getUUID(), p.getUUID());
    }

    static void stop(Mob guard) {
        if (GUARDS.remove(guard.getUUID()) != null) {
            guard.getNavigation().stop();
        }
    }

    static boolean active(UUID guard) {
        return GUARDS.containsKey(guard);
    }

    static boolean escorting(Mob guard, ServerPlayer p) {
        return p.getUUID().equals(GUARDS.get(guard.getUUID()));
    }

    static void tick(MinecraftServer srv) {
        if (GUARDS.isEmpty() || srv.getTickCount() % 10 != 0) {
            return;
        }
        Iterator<Map.Entry<UUID, UUID>> it = GUARDS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, UUID> en = it.next();
            Entity e = LifeState.find(srv, en.getKey());
            ServerPlayer p = srv.getPlayerList().getPlayer(en.getValue());
            if (!(e instanceof Mob g) || !g.isAlive() || p == null || !p.isAlive()) {
                it.remove();
                continue;
            }
            if (p.level() != g.level()) {
                continue; // wait for them to come back
            }
            if (g.getTarget() != null) {
                continue; // fighting first
            }
            double d = g.distanceTo(p);
            if (d > 40 && p.onGround()) {
                g.teleportTo(p.getX(), p.getY(), p.getZ());
                g.getNavigation().stop();
            } else if (d > 4) {
                g.getNavigation().moveTo(p, d > 12 ? 1.2 : 1.0);
            } else if (d < 2.5) {
                g.getNavigation().stop();
                g.getLookControl().setLookAt(p);
            }
        }
    }
}
