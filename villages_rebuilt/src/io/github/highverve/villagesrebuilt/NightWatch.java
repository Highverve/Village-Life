package io.github.highverve.villagesrebuilt;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * At night a guard may ask you to help keep watch. Monsters you kill near the village overnight earn the whole
 * village's thanks in the morning.
 */
final class NightWatch {
    private static final class Tally {
        String dim;
        BlockPos bell;
        java.util.UUID player;
        int kills;
    }

    /** "dim|bell|day|player" -> kills that night. */
    private static final Map<String, Tally> TALLY = new ConcurrentHashMap<>();
    private static final Set<String> ASKED = new HashSet<>();

    private NightWatch() {
    }

    static void clear() {
        TALLY.clear();
        ASKED.clear();
    }

    static void onDeath(LivingDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (!LifeSettings.get().nightWatch || !(dead instanceof Enemy) || !(dead.level() instanceof ServerLevel level)
                || !(e.getSource().getEntity() instanceof ServerPlayer p) || !LifeState.night(level)) {
            return;
        }
        BlockPos bell = Crimes.bell(level, dead.blockPosition(), 64);
        if (bell == null) {
            return;
        }
        long day = level.getDayTime() / 24000L;
        String k = level.dimension().location() + "|" + bell.toShortString() + "|" + day + "|" + p.getUUID();
        Tally t = TALLY.computeIfAbsent(k, x -> {
            Tally n = new Tally();
            n.dim = level.dimension().location().toString();
            n.bell = bell;
            n.player = p.getUUID();
            return n;
        });
        t.kills++;
    }

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 200 != 0 || !LifeSettings.get().nightWatch) {
            return;
        }
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            ServerLevel level = p.serverLevel();
            if (!LifeState.night(level)) {
                continue;
            }
            BlockPos bell = Crimes.bell(level, p.blockPosition(), 64);
            if (bell == null) {
                continue;
            }
            long day = level.getDayTime() / 24000L;
            String k = level.dimension().location() + "|" + bell.toShortString() + "|" + day + "|" + p.getUUID();
            if (ASKED.contains(k) || Crimes.activeThreat(level, bell, p)) {
                continue;
            }
            Mob guard = null;
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16),
                    m -> m.isAlive() && GuardCompat.isGuard(m) && m.getTarget() == null && m.hasLineOfSight(p))) {
                if (Regard.get(m, p) >= -10 && (guard == null || m.distanceToSqr(p) < guard.distanceToSqr(p))) {
                    guard = m;
                }
            }
            if (guard != null) {
                ASKED.add(k);
                VillagesRebuiltApi.fire(guard, p, "night_watch_ask", "");
            }
        }
        // morning: thank whoever kept watch
        Iterator<Map.Entry<String, Tally>> it = TALLY.entrySet().iterator();
        while (it.hasNext()) {
            Tally t = it.next().getValue();
            ServerLevel level = null;
            for (ServerLevel l : srv.getAllLevels()) {
                if (l.dimension().location().toString().equals(t.dim)) {
                    level = l;
                }
            }
            if (level == null) {
                it.remove();
                continue;
            }
            if (LifeState.night(level)) {
                continue;
            }
            it.remove();
            Player p = srv.getPlayerList().getPlayer(t.player);
            if (p == null || t.kills < LifeSettings.get().nightWatchKills) {
                continue;
            }
            int gain = Math.min(5, 1 + t.kills / 3);
            Mob thanker = null;
            for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(t.bell).inflate(64, 24, 64),
                    m -> m.isAlive() && (m instanceof AbstractVillager || GuardCompat.isGuard(m)))) {
                Regard.adjust(m, p, gain);
                if (!m.isSleeping() && (thanker == null || m.distanceToSqr(p) < thanker.distanceToSqr(p))) {
                    thanker = m;
                }
            }
            VillagesRebuilt.LOG.info("[villages_rebuilt] {} kept watch overnight ({} monsters): +{} regard around the village",
                    p.getName().getString(), t.kills, gain);
            Rumors.good(level, t.bell, p, "kept watch through the night in");
            if (thanker != null) {
                VillagesRebuiltApi.fire(thanker, p, "night_watch_thanks", String.valueOf(t.kills));
            }
        }
        if (ASKED.size() > 200) {
            ASKED.clear();
        }
    }
}
