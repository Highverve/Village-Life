package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;

/**
 * Dropping things in a village in front of a guard and leaving them lying there (30 seconds) is littering: the first
 * time each day a warning, after that a one-emerald fine. Picking it back up (or a villager taking it) is fine.
 */
final class Litter {
    private record Toss(UUID item, UUID player, UUID guard, String dim, long at) {
    }

    private static final List<Toss> PENDING = new ArrayList<>();
    private static final Map<UUID, long[]> COUNT = new ConcurrentHashMap<>(); // player -> {day, offenses}

    private Litter() {
    }

    static void clear() {
        PENDING.clear();
    }

    static void onToss(ItemTossEvent e) {
        if (!LifeSettings.get().littering || !(e.getPlayer() instanceof ServerPlayer p) || p.isCreative()
                || !(p.level() instanceof ServerLevel level)) {
            return;
        }
        if (level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(32, 12, 32)).isEmpty()) {
            return; // not in a village
        }
        Mob guard = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16),
                m -> m.isAlive() && GuardCompat.isGuard(m) && m.hasLineOfSight(p))) {
            if (guard == null || m.distanceToSqr(p) < guard.distanceToSqr(p)) {
                guard = m;
            }
        }
        if (guard != null) {
            PENDING.add(new Toss(e.getEntity().getUUID(), p.getUUID(), guard.getUUID(),
                    level.dimension().location().toString(), level.getGameTime()));
        }
    }

    static void tick(MinecraftServer srv) {
        if (PENDING.isEmpty() || srv.getTickCount() % 20 != 0) {
            return;
        }
        Iterator<Toss> it = PENDING.iterator();
        while (it.hasNext()) {
            Toss t = it.next();
            ServerLevel level = null;
            for (ServerLevel l : srv.getAllLevels()) {
                if (l.dimension().location().toString().equals(t.dim())) {
                    level = l;
                }
            }
            if (level == null || level.getGameTime() - t.at() < 600) {
                if (level == null) {
                    it.remove();
                }
                continue;
            }
            it.remove();
            Entity item = level.getEntity(t.item());
            Entity ge = level.getEntity(t.guard());
            ServerPlayer p = srv.getPlayerList().getPlayer(t.player());
            if (!(item instanceof ItemEntity ie) || !ie.isAlive() || !(ge instanceof Mob guard) || !guard.isAlive()
                    || p == null || level.getEntitiesOfClass(Villager.class, new AABB(ie.blockPosition()).inflate(32, 12, 32)).isEmpty()) {
                continue;
            }
            long day = level.getDayTime() / 24000L;
            long[] c = COUNT.computeIfAbsent(p.getUUID(), k -> new long[] {day, 0});
            if (c[0] != day) {
                c[0] = day;
                c[1] = 0;
            }
            c[1]++;
            String what = ie.getItem().getHoverName().getString();
            if (c[1] == 1) {
                VillagesRebuilt.LOG.info("[villages_rebuilt] {} warned {} about littering ({})", guard.getName().getString(),
                        p.getName().getString(), what);
                Crimes.warn(level, ie.blockPosition(), p, "littering");
                VillagesRebuiltApi.fire(guard, p, "litter_warning", what);
            } else {
                Crimes.add(level, ie.blockPosition(), p, 1, "littering", false, false);
                VillagesRebuiltApi.fire(guard, p, "litter_fine", what);
            }
        }
    }
}
