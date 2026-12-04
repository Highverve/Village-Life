package io.github.highverve.villagelife;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/** Your standing in a village as a title ("Friend of Arcanholm", "Known Thief"...), from the whole town's regard. */
final class Standing {
    record Title(String text, int average, int tone) {
    }

    private Standing() {
    }

    static String placeName(ServerLevel level, BlockPos bell) {
        Settlements.Settlement s = Settlements.near(level, bell.getX(), bell.getZ(), 32);
        if (s != null) {
            return s.name;
        }
        String n = WaystoneCompat.nameNear(level, bell.getX(), bell.getZ(), 128);
        return n != null ? n : given(level, bell);
    }

    /**
     * A village of the world's own with no waystone: a name of its own, picked the way a charter picks one, the first
     * time it's asked for, and kept.
     */
    private static String given(ServerLevel level, BlockPos bell) {
        BlockPos main = Crimes.main(level, bell);
        String k = Builds.vkey(level, main);
        String have = Standing.names().get(k);
        if (have != null) {
            return have;
        }
        if (!level.hasChunkAt(main) || !(level.getBlockState(main).getBlock() instanceof net.minecraft.world.level.block.BellBlock)) {
            return "the village";
        }
        String n = Settlements.randomName();
        Standing.names().put(k, n);
        LifeState.save();
        VillageLife.LOG.info("[village_life] Named the village at {} {}", main.toShortString(), n);
        return n;
    }

    static java.util.Map<String, String> names() {
        if (LifeState.data.villageNames == null) {
            LifeState.data.villageNames = new java.util.HashMap<>();
        }
        return LifeState.data.villageNames;
    }

    /** The name given to a village around (x, z) with no waystone, or null. */
    static String givenNear(ServerLevel level, int x, int z, int radius) {
        String dim = level.dimension().location() + "|";
        String best = null;
        double bd = (double) radius * radius;
        for (var en : Standing.names().entrySet()) {
            if (!en.getKey().startsWith(dim)) {
                continue;
            }
            String[] c = en.getKey().substring(dim.length()).split(",");
            try {
                double dx = Integer.parseInt(c[0]) - x, dz = Integer.parseInt(c[2]) - z;
                if (dx * dx + dz * dz <= bd) {
                    bd = dx * dx + dz * dz;
                    best = en.getValue();
                }
            } catch (RuntimeException ignored) {
                // not a bell's key
            }
        }
        return best;
    }

    /** tone: 1 good, 0 neutral, -1 bad. */
    static Title title(ServerLevel level, BlockPos bell, Player p) {
        int avg = Crimes.villageRegard(level, bell, p);
        String place = placeName(level, bell);
        long now = level.getGameTime();
        LifeState.Crime c = Crimes.rec(level, bell, p.getUUID(), false);
        LifeSettings cfg = LifeSettings.get();
        if (c != null && now - c.lastKill < cfg.killMemoryDays * 24000L) {
            return new Title("Killer", avg, -1);
        }
        if (c != null && Crimes.banished(c, now)) {
            return new Title("Banished from " + place, avg, -1);
        }
        if (c != null && c.fine > 0 && c.reasons.stream().anyMatch(r -> r.contains("stealing"))) {
            return new Title("Known Thief", avg, -1);
        }
        if (avg <= -70) {
            return new Title("Outcast", avg, -1);
        }
        if (avg <= -40) {
            return new Title("Troublemaker", avg, -1);
        }
        if (avg >= 70) {
            return new Title("Hero of " + place, avg, 1);
        }
        if (avg >= 45) {
            return new Title("Friend of " + place, avg, 1);
        }
        Homes.Home h = Homes.of(p);
        if (h != null && h.dim.equals(level.dimension().location().toString())
                && bell.distSqr(new BlockPos(h.x, h.y, h.z)) < 96 * 96) {
            return new Title("Resident of " + place, avg, 1);
        }
        if (avg >= 15) {
            return new Title("Welcome Guest", avg, 0);
        }
        if (avg <= -15) {
            return new Title("Unwelcome Stranger", avg, -1);
        }
        return new Title("Stranger", avg, 0);
    }

    static String status(Mob mob, Player p) {
        if (!LifeSettings.get().titles || !(mob.level() instanceof ServerLevel level)) {
            return "";
        }
        BlockPos bell = Crimes.bell(level, mob.blockPosition(), 64);
        if (bell == null) {
            return "";
        }
        Title t = title(level, bell, p);
        if (t.text().equals("Stranger")) {
            return "";
        }
        return "Around this village, " + p.getName().getString() + " is known as: " + t.text() + ".";
    }
}
