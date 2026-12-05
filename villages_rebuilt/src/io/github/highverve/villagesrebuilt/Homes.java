package io.github.highverve.villagesrebuilt;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;

/**
 * Sleep in a bed inside a village and it's your home: you're a neighbor there. Neighbors warm to you a little each
 * morning you wake up at home, and notice when you've been away for a few days.
 */
final class Homes {
    static final class Home {
        String dim;
        int x, y, z;
        String place;
        long since;
        long lastSeenDay;
        long lastNeighborDay = -1;
        int awayDays;
        long welcomeUntil;
    }

    private Homes() {
    }

    static Home of(Player p) {
        return LifeState.data.homes.get(p.getUUID().toString());
    }

    /** A house the village built for you: it's your home now. */
    static void claim(ServerPlayer p, ServerLevel level, BlockPos bed) {
        if (!LifeSettings.get().homes) {
            return;
        }
        long day = level.getDayTime() / 24000L;
        Home h = new Home();
        h.dim = level.dimension().location().toString();
        h.x = bed.getX();
        h.y = bed.getY();
        h.z = bed.getZ();
        h.place = WaystoneCompat.nameNear(level, bed.getX(), bed.getZ(), 128);
        h.since = day;
        h.lastSeenDay = day;
        LifeState.data.homes.put(p.getUUID().toString(), h);
        LifeState.save();
    }

    static void onWake(PlayerWakeUpEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !LifeSettings.get().homes || e.wakeImmediately()
                || p.getSleepTimer() < 90) {
            return;
        }
        ServerLevel level = p.serverLevel();
        BlockPos bed = p.getSleepingPos().orElse(p.blockPosition());
        List<Villager> around = level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(bed).inflate(40, 16, 40),
                Villager::isAlive);
        if (around.size() < 2) {
            return;
        }
        long day = level.getDayTime() / 24000L;
        Home h = of(p);
        String dim = level.dimension().location().toString();
        boolean same = h != null && h.dim.equals(dim) && bed.distSqr(new BlockPos(h.x, h.y, h.z)) < 48 * 48;
        if (!same) {
            h = new Home();
            h.dim = dim;
            h.x = bed.getX();
            h.y = bed.getY();
            h.z = bed.getZ();
            h.place = WaystoneCompat.nameNear(level, bed.getX(), bed.getZ(), 128);
            h.since = day;
            h.lastSeenDay = day;
            LifeState.data.homes.put(p.getUUID().toString(), h);
            LifeState.save();
            VillagesRebuilt.LOG.info("[villages_rebuilt] {} now lives in {} (bed at {})", p.getName().getString(),
                    h.place == null ? "a village" : h.place, bed.toShortString());
            Mob first = around.stream().filter(v -> !v.isSleeping())
                    .min((a, b) -> Double.compare(a.distanceToSqr(p), b.distanceToSqr(p))).orElse(null);
            for (Villager v : around) {
                VillagesRebuiltApi.fire(v, p, "neighbor_known", ""); // everyone in town learns who you are
            }
            if (first != null) {
                VillagesRebuiltApi.fire(first, p, "new_neighbor", "");
            }
            return;
        }
        h.x = bed.getX();
        h.y = bed.getY();
        h.z = bed.getZ();
        if (h.lastNeighborDay != day) {
            h.lastNeighborDay = day;
            for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(bed).inflate(32, 12, 32),
                    Villager::isAlive)) {
                Regard.adjust(v, p, 1);
            }
        }
        LifeState.save();
    }

    /** Notices when you come home after a while away. */
    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 200 != 0 || !LifeSettings.get().homes) {
            return;
        }
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            Home h = of(p);
            if (h == null || !h.dim.equals(p.level().dimension().location().toString())
                    || p.blockPosition().distSqr(new BlockPos(h.x, h.y, h.z)) > 64 * 64) {
                continue;
            }
            long day = p.level().getDayTime() / 24000L;
            if (day - h.lastSeenDay >= 3) {
                h.awayDays = (int) (day - h.lastSeenDay);
                h.welcomeUntil = p.level().getGameTime() + 12000;
                VillagesRebuilt.LOG.info("[villages_rebuilt] {} is home after {} days away", p.getName().getString(), h.awayDays);
            }
            if (h.lastSeenDay != day) {
                h.lastSeenDay = day;
                LifeState.save();
            }
        }
    }

    static boolean livesNear(Mob mob, Player p, double r) {
        Home h = of(p);
        return h != null && h.dim.equals(mob.level().dimension().location().toString())
                && mob.blockPosition().distSqr(new BlockPos(h.x, h.y, h.z)) < r * r;
    }

    static String status(Mob mob, Player p) {
        if (!LifeSettings.get().homes || !livesNear(mob, p, 72)) {
            return "";
        }
        Home h = of(p);
        String n = p.getName().getString();
        StringBuilder sb = new StringBuilder(n).append(" lives here in the village now");
        sb.append(livesNear(mob, p, 24) ? ", right near you: they're your neighbor." : "; they're one of the villagers' neighbors.");
        if (p.level().getGameTime() < h.welcomeUntil) {
            sb.append(" They've just come home after being away ").append(h.awayDays)
                    .append(" days; you noticed they were gone.");
        }
        return sb.toString();
    }
}
