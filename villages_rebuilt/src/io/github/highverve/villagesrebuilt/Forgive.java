package io.github.highverve.villagesrebuilt;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * A wide swing that clips a villager, guard or golem while you're fighting monsters is an accident: the hit does no
 * harm and angers nobody. Each mob forgives a few such accidents per couple of minutes; hits outside a fight count.
 */
final class Forgive {
    private static final Map<UUID, Long> LAST_MONSTER_HIT = new HashMap<>();
    private static final Map<UUID, Deque<Long>> FORGIVEN = new HashMap<>();
    private static final Map<UUID, Long> LAST_REACTION = new HashMap<>();
    private static final Map<UUID, Long> LAST_REAL_HIT = new HashMap<>();

    private Forgive() {
    }

    static boolean friendly(LivingEntity e) {
        return LifeSettings.get().friendlyMobs.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
    }

    static void onIncomingDamage(LivingIncomingDamageEvent e) {
        LivingEntity victim = e.getEntity();
        if (victim.level().isClientSide() || !(e.getSource().getEntity() instanceof Player p)) {
            return;
        }
        long now = victim.level().getGameTime();
        if (victim instanceof net.minecraft.world.entity.npc.AbstractVillager || GuardCompat.isGuard(victim)
                || victim instanceof net.minecraft.world.entity.animal.IronGolem) {
            Yield.struck(p, now);
        }
        if (victim instanceof Enemy || (victim instanceof Mob m && m.getTarget() == p)) {
            LAST_MONSTER_HIT.put(p.getUUID(), now);
            return;
        }
        if (!(victim instanceof Mob mob) || !friendly(victim) || !LifeSettings.get().forgiveAccidentalHits) {
            return;
        }
        LifeSettings cfg = LifeSettings.get();
        // area effects (relics, spells, explosions...) aren't aimed at anyone: friendly mobs just don't take them
        boolean melee = e.getSource().is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK);
        boolean projectile = e.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile;
        if (cfg.ignoreAreaDamage && !melee && !projectile) {
            e.setCanceled(true);
            return;
        }
        boolean fighting = now - LAST_MONSTER_HIT.getOrDefault(p.getUUID(), -1000L) <= 10
                || monsterNear(p, cfg.combatRadius) || monsterNear(victim, cfg.combatRadius * 0.6);
        if (Crimes.threatened(p, now)) {
            fighting = false; // they threatened to: no hit is an accident now
        }
        Deque<Long> q = FORGIVEN.computeIfAbsent(victim.getUUID(), k -> new ArrayDeque<>());
        while (!q.isEmpty() && now - q.peekFirst() > cfg.forgiveWindowSeconds * 20L) {
            q.pollFirst();
        }
        if (fighting && q.size() < cfg.forgivePerMob) {
            e.setCanceled(true);
            // one swing can register several times; count it once
            if (q.isEmpty() || now - q.peekLast() > 5) {
                q.addLast(now);
            }
            if (now - LAST_REACTION.getOrDefault(victim.getUUID(), -1000L) > 60) {
                LAST_REACTION.put(victim.getUUID(), now);
                VillagesRebuiltApi.fire(mob, p, "accident", "");
            }
            return;
        }
        // a real hit: they remember it (once per swing)
        if (now - LAST_REAL_HIT.getOrDefault(victim.getUUID(), -1000L) > 10) {
            LAST_REAL_HIT.put(victim.getUUID(), now);
            Regard.adjust(mob, p, fighting ? -4 : -12);
            VillagesRebuilt.LOG.info("[villages_rebuilt] {} hit {} for real ({}, via {})", p.getName().getString(),
                    mob.getName().getString(), e.getSource().getMsgId(), e.getSource().getDirectEntity() == null ? "nothing"
                            : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(
                            e.getSource().getDirectEntity().getType()));
            if (!fighting && mob.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                Crimes.add(sl, mob.blockPosition(), p, 5, "attacking " + mob.getName().getString(), true, false);
                VillagesRebuiltApi.fire(mob, p, "struck", "");
            }
        }
    }

    private static boolean monsterNear(LivingEntity around, double r) {
        return !around.level().getEntitiesOfClass(Mob.class, around.getBoundingBox().inflate(r),
                m -> m.isAlive() && (m instanceof Enemy) && !friendly(m)).isEmpty();
    }
}
