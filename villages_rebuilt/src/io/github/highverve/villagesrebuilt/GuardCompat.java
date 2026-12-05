package io.github.highverve.villagesrebuilt;

import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;

/** Talks to Guard Villagers' guards by reflection, so this mod works with or without it. */
final class GuardCompat {
    static final ResourceLocation GUARD = ResourceLocation.fromNamespaceAndPath("guardvillagers", "guard");

    private GuardCompat() {
    }

    static boolean isGuard(Entity e) {
        return GUARD.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()));
    }

    static EntityType<?> type() {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(GUARD).orElse(null);
    }

    static void follow(Entity guard, Player p) {
        call(guard, "setOwnerId", UUID.class, p.getUUID());
        call(guard, "setPatrolling", boolean.class, false);
        call(guard, "setFollowing", boolean.class, true);
    }

    static void stay(Entity guard, BlockPos pos) {
        call(guard, "setFollowing", boolean.class, false);
        call(guard, "setPatrolPos", BlockPos.class, pos);
        call(guard, "setPatrolling", boolean.class, true);
    }

    static void release(Entity guard) {
        call(guard, "setFollowing", boolean.class, false);
        call(guard, "setPatrolling", boolean.class, false);
    }

    static boolean following(Entity guard) {
        return Boolean.TRUE.equals(get(guard, "isFollowing"));
    }

    static boolean patrolling(Entity guard) {
        return Boolean.TRUE.equals(get(guard, "isPatrolling"));
    }

    /** Where a patrolling guard keeps (null if unknown). */
    static BlockPos patrolPos(Entity guard) {
        return get(guard, "getPatrolPos") instanceof BlockPos b ? b : null;
    }

    static void setVariant(Entity guard, String variant) {
        call(guard, "setVariant", String.class, variant);
    }

    /** The guard's own gossip about players (Guard Villagers keeps one per guard, shared with villagers). */
    static net.minecraft.world.entity.ai.gossip.GossipContainer gossips(Entity guard) {
        return get(guard, "getGossips") instanceof net.minecraft.world.entity.ai.gossip.GossipContainer g ? g : null;
    }

    /** Guard Villagers' reputation of the player (what decides whether a guard attacks on sight). */
    static int reputation(Entity guard, Player p) {
        try {
            Object r = guard.getClass().getMethod("getPlayerReputation", Player.class).invoke(guard, p);
            return r instanceof Integer i ? i : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static Integer threshold;

    /** Reputation at or below which guards attack on sight (Guard Villagers config; -100 if unknown). */
    static int threshold() {
        if (threshold == null) {
            try {
                Object common = Class.forName("tallestegg.guardvillagers.configuration.GuardConfig").getField("COMMON")
                        .get(null);
                Object value = common.getClass().getField("reputationRequirement").get(common);
                threshold = (Integer) value.getClass().getMethod("get").invoke(value);
            } catch (Exception e) {
                threshold = -100;
            }
        }
        return threshold;
    }

    private static void call(Object o, String name, Class<?> type, Object value) {
        try {
            Method m = o.getClass().getMethod(name, type);
            m.invoke(o, value);
        } catch (Exception e) {
            VillagesRebuilt.LOG.debug("[villages_rebuilt] Guard call {} failed: {}", name, e.toString());
        }
    }

    private static Object get(Object o, String name) {
        try {
            return o.getClass().getMethod(name).invoke(o);
        } catch (Exception e) {
            return null;
        }
    }
}
