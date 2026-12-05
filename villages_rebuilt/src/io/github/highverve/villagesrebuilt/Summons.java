package io.github.highverve.villagesrebuilt;

import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * A villager calls the guards on a player. A guard comes over, hears the villager out, then goes and has a word
 * with the player: usually a warning, now and then a small fine. Never an attack.
 */
final class Summons {
    private static final Random RNG = new Random();
    private static final String CALLED = "villages_rebuilt:called_guards";

    private static final class S {
        UUID guard, caller, player;
        String callerName, why, vouch = "";
        long started, stageAt, outSince = -1;
        int stage; // 0 walking to the caller, 1 hearing them out, 2 walking to the player, 3 questioning the player
    }

    private static final Map<UUID, S> BY_GUARD = new ConcurrentHashMap<>();

    private Summons() {
    }

    static void clear() {
        BY_GUARD.clear();
    }

    /** Is this guard on its way to settle a complaint? (so talking doesn't freeze it in place) */
    static boolean active(UUID guard) {
        return BY_GUARD.containsKey(guard);
    }

    /** Returns null when a guard is on the way, else why not: cannot, too_soon, no_guard. */
    static String call(Mob caller, ServerPlayer p, String why) {
        if (!LifeSettings.get().callGuards || GuardCompat.isGuard(caller) || !(caller.level() instanceof ServerLevel level)) {
            return "cannot";
        }
        long now = level.getGameTime();
        if (caller.getPersistentData().contains(CALLED) && now - caller.getPersistentData().getLong(CALLED) < 6000) {
            return "too_soon";
        }
        Mob guard = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, caller.getBoundingBox().inflate(48),
                m -> m.isAlive() && GuardCompat.isGuard(m) && !BY_GUARD.containsKey(m.getUUID()) && m.getTarget() == null)) {
            if (guard == null || m.distanceToSqr(caller) < guard.distanceToSqr(caller)) {
                guard = m;
            }
        }
        if (guard == null) {
            return "no_guard";
        }
        caller.getPersistentData().putLong(CALLED, now);
        S s = new S();
        s.guard = guard.getUUID();
        s.caller = caller.getUUID();
        s.player = p.getUUID();
        s.callerName = caller.getName().getString();
        s.why = why == null || why.isBlank() ? "they were making trouble" : why.trim();
        s.started = now;
        s.stageAt = now;
        BY_GUARD.put(guard.getUUID(), s);
        level.playSound(null, caller.blockPosition(), SoundEvents.VILLAGER_NO, caller.getSoundSource(), 1.2f, 1.1f);
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} called the guards on {} ({}); {} is coming", s.callerName,
                p.getName().getString(), s.why, guard.getName().getString());
        return null;
    }

    static void tick(MinecraftServer srv) {
        if (BY_GUARD.isEmpty() || srv.getTickCount() % 5 != 0) {
            return;
        }
        Iterator<S> it = BY_GUARD.values().iterator();
        while (it.hasNext()) {
            S s = it.next();
            Entity ge = LifeState.find(srv, s.guard), ce = LifeState.find(srv, s.caller);
            ServerPlayer p = srv.getPlayerList().getPlayer(s.player);
            if (!(ge instanceof Mob g) || !g.isAlive() || p == null || !p.isAlive() || p.level() != g.level()
                    || !(g.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            long now = level.getGameTime();
            if (g.getTarget() != null) {
                s.stageAt += 5; // fighting something first (zombies at night...): the complaint can wait
                s.started += 5;
                continue;
            }
            if (now - s.started > 6000 || g.distanceTo(p) > 96) {
                VillagesRebuilt.LOG.info("[villages_rebuilt] {} gave up on {}'s complaint ({})", g.getName().getString(),
                        s.callerName, now - s.started > 6000 ? "took too long" : "the traveler is too far away");
                it.remove();
                continue;
            }
            Mob caller = ce instanceof Mob c && c.isAlive() && c.level() == g.level() ? c : null;
            switch (s.stage) {
                case 0 -> {
                    if (caller == null) {
                        s.stage = 2;
                        s.stageAt = now;
                        continue;
                    }
                    g.getNavigation().moveTo(caller, 1.15);
                    if (g.distanceTo(caller) < 3.5 || now - s.stageAt > 600) {
                        g.getNavigation().stop();
                        g.getLookControl().setLookAt(caller);
                        caller.getLookControl().setLookAt(g);
                        s.stage = 1;
                        s.stageAt = now;
                        VillagesRebuiltApi.fire(g, p, "guard_hears", s.callerName + "|" + s.why);
                    }
                }
                case 1 -> {
                    g.getNavigation().stop();
                    if (caller != null) {
                        g.getLookControl().setLookAt(caller);
                    }
                    if (now - s.stageAt > 80) {
                        s.stage = 2;
                        s.stageAt = now;
                    }
                }
                case 3 -> {
                    g.getNavigation().stop();
                    g.getLookControl().setLookAt(p);
                    double d = g.distanceTo(p);
                    if (d > 16) {
                        if (s.outSince < 0) {
                            s.outSince = now;
                        }
                    } else {
                        s.outSince = -1;
                    }
                    boolean fled = d > 24 || s.outSince >= 0 && now - s.outSince > 600;
                    if (fled || now - s.stageAt > 1800) {
                        it.remove();
                        VillagesRebuilt.LOG.info("[villages_rebuilt] {} ended the questioning ({})", g.getName().getString(),
                                fled ? "the traveler fled" : "no answer");
                        if (fled) {
                            Crimes.add(level, g.blockPosition(), p, 2, "fleeing a hearing", false, false);
                            VillagesRebuiltApi.fire(g, p, "guard_fled", "2");
                        } else {
                            verdict(level, g, caller, p, s, 0);
                        }
                    }
                }
                default -> {
                    g.getNavigation().moveTo(p, 1.0);
                    g.getLookControl().setLookAt(p);
                    if (now - s.stageAt > 2400) {
                        VillagesRebuilt.LOG.info("[villages_rebuilt] {} couldn't reach the traveler", g.getName().getString());
                        it.remove();
                        continue;
                    }
                    if (g.distanceTo(p) < 3.5) {
                        g.getNavigation().stop();
                        s.stage = 3;
                        s.stageAt = now;
                        s.started = now;
                        s.vouch = vouchers(level, p, s);
                        VillagesRebuiltApi.fire(g, p, "guard_question", s.callerName + "|" + s.vouch + "|" + s.why);
                    }
                }
            }
        }
    }

    /** Villagers nearby who like the player enough to speak up for them. */
    private static String vouchers(ServerLevel level, ServerPlayer p, S s) {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (net.minecraft.world.entity.npc.Villager v : level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                p.getBoundingBox().inflate(12), v -> v.isAlive() && !v.isSleeping() && !v.isBaby()
                        && !v.getUUID().equals(s.caller) && Regard.get(v, p) >= 40)) {
            if (names.size() < 2) {
                names.add(v.getName().getString());
            }
        }
        return String.join(" and ", names);
    }

    /** The guard's decision after questioning (from the AI). Null, or no_hearing. */
    static String decide(Mob g, ServerPlayer p, String arg) {
        S s = BY_GUARD.get(g.getUUID());
        if (s == null || s.stage != 3 || !s.player.equals(p.getUUID()) || !(g.level() instanceof ServerLevel level)) {
            return "no_hearing";
        }
        BY_GUARD.remove(g.getUUID());
        String a = arg == null ? "" : arg.toLowerCase(java.util.Locale.ROOT);
        if (a.startsWith("fine") && LifeSettings.get().fines) {
            int n = 1;
            try {
                n = Math.max(1, Math.min(3, Integer.parseInt(a.replaceAll("[^0-9]", ""))));
            } catch (NumberFormatException ignored) {
                n = 1;
            }
            Crimes.add(level, g.blockPosition(), p, n, "a complaint from " + s.callerName, false, false);
            VillagesRebuilt.LOG.info("[villages_rebuilt] {} fined {} {} after questioning", g.getName().getString(),
                    p.getName().getString(), n);
        } else {
            VillagesRebuilt.LOG.info("[villages_rebuilt] {} {} {} after questioning", g.getName().getString(),
                    a.startsWith("dismiss") ? "let off" : "warned", p.getName().getString());
            if (!a.startsWith("dismiss")) {
                Crimes.warn(level, g.blockPosition(), p, "a complaint from " + s.callerName);
            }
        }
        return null;
    }

    /** For the AI: the guard is in the middle of questioning the player. */
    static String status(Mob mob, net.minecraft.world.entity.player.Player p) {
        S s = BY_GUARD.get(mob.getUUID());
        if (s == null || s.stage != 3 || !s.player.equals(p.getUUID())) {
            return "";
        }
        String n = p.getName().getString();
        return "You're questioning " + n + " about a complaint from " + s.callerName + " (\"" + s.why + "\")."
                + (s.vouch.isEmpty() ? "" : " " + s.vouch + " spoke up for " + n + ", saying they're a good sort.")
                + " Hear their side fairly; most complaints end in a warning, a fine is only for clear wrongdoing, and"
                + " a good explanation (or a misunderstanding) means you let them go.";
    }

    private static void verdict(ServerLevel level, Mob g, Mob caller, ServerPlayer p, S s, double extra) {
        LifeSettings cfg = LifeSettings.get();
        double chance = cfg.callGuardsFineChance + extra;
        if (caller != null && Regard.get(caller, p) < -40) {
            chance += 0.15; // a villager who truly can't stand you is more convincing
        }
        LifeState.Crime prior = Crimes.rec(level, Crimes.anchor(level, g.blockPosition(), 96, p.getUUID(), false),
                p.getUUID(), false);
        if (prior != null) {
            chance += 0.1 * Math.min(3, prior.fines); // repeat offenders get less benefit of the doubt
        }
        if (cfg.fines && RNG.nextDouble() < chance) {
            int n = 1 + RNG.nextInt(2);
            Crimes.add(level, g.blockPosition(), p, n, "a complaint from " + s.callerName, false, false);
            VillagesRebuiltApi.fire(g, p, "guard_fine", s.callerName + "|" + n + "|" + s.why);
        } else {
            Crimes.warn(level, g.blockPosition(), p, "a complaint from " + s.callerName);
            VillagesRebuiltApi.fire(g, p, "guard_warning", s.callerName + "|" + s.why);
        }
    }
}
