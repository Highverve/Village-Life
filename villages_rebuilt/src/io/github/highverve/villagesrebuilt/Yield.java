package io.github.highverve.villagesrebuilt;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;

/**
 * Yielding: with guards or golems after you, no one killed, and no blow struck for 10 seconds, hold up your shield (or
 * crouch) for a second and they stand down. A guard comes over to settle the fines for what you did.
 */
final class Yield {
    private Yield() {
    }

    /** When each player last struck a villager, guard or golem; when they took up the pose; when they last yielded. */
    private static final Map<UUID, Long> STRUCK = new ConcurrentHashMap<>(), POSE = new ConcurrentHashMap<>(),
            YIELDED = new ConcurrentHashMap<>();

    static void struck(Player p, long now) {
        STRUCK.put(p.getUUID(), now);
    }

    /** Yielded in the last minute and struck no one since: guards and golems leave them be. */
    static boolean yielded(Player p, long now) {
        Long y = YIELDED.get(p.getUUID());
        Long s = STRUCK.get(p.getUUID());
        return y != null && now - y >= 0 && now - y < 1200 && (s == null || s < y);
    }

    private static boolean hunting(Mob m, Player p) {
        return m.getTarget() == p || m instanceof NeutralMob n && p.getUUID().equals(n.getPersistentAngerTarget());
    }

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 5 != 0) {
            return;
        }
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (Crimes.exempt(p) || !p.isAlive()) {
                POSE.remove(p.getUUID());
                continue;
            }
            ServerLevel level = p.serverLevel();
            long now = level.getGameTime();
            List<Mob> hunters = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32),
                    m -> m.isAlive() && (GuardCompat.isGuard(m) || m instanceof IronGolem) && hunting(m, p));
            Long s = STRUCK.get(p.getUUID());
            boolean pose = p.isBlocking() || p.isCrouching();
            if (hunters.isEmpty() || !pose || s != null && now - s < 200 || Crimes.killer(level, p.blockPosition(), p)) {
                POSE.remove(p.getUUID());
                continue;
            }
            long since = POSE.computeIfAbsent(p.getUUID(), k -> now);
            if (now - since >= 20) {
                POSE.remove(p.getUUID());
                yieldTo(level, p, hunters, now);
            }
        }
    }

    private static void yieldTo(ServerLevel level, ServerPlayer p, List<Mob> hunters, long now) {
        YIELDED.put(p.getUUID(), now);
        Crimes.standDown(level, p.blockPosition(), p);
        Mob guard = null;
        for (Mob m : hunters) {
            m.setTarget(null);
            if (m instanceof NeutralMob n) {
                n.stopBeingAngry();
            }
            m.setLastHurtByMob(null);
            m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            m.getNavigation().stop();
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(24),
                m -> m.isAlive() && !m.isSleeping() && GuardCompat.isGuard(m))) {
            if (guard == null || hunters.contains(m) && !hunters.contains(guard) || hunters.contains(m) == hunters.contains(guard)
                    && m.distanceToSqr(p) < guard.distanceToSqr(p)) {
                guard = m;
            }
        }
        boolean seized = guard != null && Heists.seize(level, p, guard); // says what's owed itself
        int owed = Crimes.owed(level, p.blockPosition(), p);
        if (!seized) Works.say(p, "You yield. The guards lower their weapons." + (owed > 0 ? " You owe " + Msg.g(owed
                + (owed == 1 ? " emerald" : " emeralds")) + " in fines: ~~sneak and hand them to a guard.~~" : ""), ChatFormatting.GOLD);
        if (guard != null) {
            guard.getNavigation().moveTo(p, 0.7);
            guard.getLookControl().setLookAt(p);
            VillagesRebuiltApi.fire(guard, p, "yielded", String.valueOf(owed));
        }
        BlockPos at = p.blockPosition();
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} yielded at {} ({} stood down, {} owed)", p.getName().getString(),
                at.toShortString(), hunters.size(), owed);
    }
}
