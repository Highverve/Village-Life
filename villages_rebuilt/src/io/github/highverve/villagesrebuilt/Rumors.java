package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Big news travels: a banishment or a killing becomes a rumor that villagers in other towns have heard (as
 * hearsay, for a while). So do good deeds: keeping watch, curing the sick, helping with a job.
 */
final class Rumors {
    static final class Rumor {
        String player;
        String dim;
        int x;
        int z;
        String place;
        String what;
        long day;
        boolean good;
    }

    private Rumors() {
    }

    /** Good news, e.g. "kept watch through the night in". */
    static void good(ServerLevel level, BlockPos where, Player p, String what) {
        add(level, where, p, what, true);
    }

    /** @param what e.g. "was banished from", "killed a villager in" */
    static void add(ServerLevel level, BlockPos where, Player p, String what) {
        add(level, where, p, what, false);
    }

    private static void add(ServerLevel level, BlockPos where, Player p, String what, boolean good) {
        if (!LifeSettings.get().rumors) {
            return;
        }
        Rumor r = new Rumor();
        r.player = p.getUUID().toString();
        r.dim = level.dimension().location().toString();
        r.x = where.getX();
        r.z = where.getZ();
        String name = WaystoneCompat.nameNear(level, r.x, r.z, 128);
        r.place = name;
        r.what = what;
        r.day = level.getDayTime() / 24000L;
        r.good = good;
        List<Rumor> all = LifeState.data.rumors;
        all.removeIf(o -> o.player.equals(r.player) && o.what.equals(r.what)
                && Math.abs(o.x - r.x) < 128 && Math.abs(o.z - r.z) < 128);
        all.add(r);
        while (all.size() > 40) {
            all.remove(0);
        }
        LifeState.save();
    }

    /** What this mob has heard about the player from elsewhere (not their own town). */
    static String status(Mob mob, Player p) {
        if (!LifeSettings.get().rumors || LifeState.data.rumors.isEmpty()) {
            return "";
        }
        long day = mob.level().getDayTime() / 24000L;
        String dim = mob.level().dimension().location().toString();
        String id = p.getUUID().toString();
        List<String> heard = new ArrayList<>(), praised = new ArrayList<>();
        for (int i = LifeState.data.rumors.size() - 1; i >= 0 && (heard.size() < 2 || praised.size() < 2); i--) {
            Rumor r = LifeState.data.rumors.get(i);
            double dx = r.x - mob.getX(), dz = r.z - mob.getZ();
            if (!r.player.equals(id) || !r.dim.equals(dim) || dx * dx + dz * dz < 200 * 200
                    || day - r.day > LifeSettings.get().rumorDays) {
                continue;
            }
            String place = r.place != null ? r.place : "a village " + Orders.roughDistance(Math.sqrt(dx * dx + dz * dz))
                    + " to the " + Orders.compass(dx, dz);
            long ago = day - r.day;
            List<String> into = r.good ? praised : heard;
            if (into.size() >= 2) {
                continue;
            }
            into.add(p.getName().getString() + " " + r.what + " " + place
                    + (ago <= 0 ? " just recently" : ago == 1 ? " a day ago" : " " + ago + " days ago"));
        }
        List<String> out = new ArrayList<>();
        if (!heard.isEmpty()) {
            out.add("You've heard a rumor, only hearsay from passing traders, that " + String.join("; and that ", heard)
                    + ". It makes you a little wary, though you can't be sure it's true.");
        }
        if (!praised.isEmpty()) {
            out.add("You've heard good things from travelers: that " + String.join("; and that ", praised)
                    + ". It makes you think well of them.");
        }
        return String.join(" ", out);
    }
}
