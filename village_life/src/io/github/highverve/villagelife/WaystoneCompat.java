package io.github.highverve.villagelife;

import net.blay09.mods.waystones.api.Waystone;
import net.blay09.mods.waystones.api.WaystonesAPI;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

/** The name of the waystone standing in a village, used as the village's name. Only touches Waystones if loaded. */
final class WaystoneCompat {
    private WaystoneCompat() {
    }

    static String nameNear(ServerLevel level, int x, int z, int radius) {
        if (!ModList.get().isLoaded("waystones")) {
            return null;
        }
        try {
            return Impl.nameNear(level, x, z, radius);
        } catch (Throwable t) {
            return null;
        }
    }

    private static final class Impl {
        static String nameNear(ServerLevel level, int x, int z, int radius) {
            Waystone best = null;
            double bestD = (double) radius * radius;
            for (Waystone w : (Iterable<Waystone>) WaystonesAPI.getAllWaystones(level.getServer())::iterator) {
                if (!w.getDimension().equals(level.dimension()) || !w.hasName()) {
                    continue;
                }
                double dx = w.getPos().getX() - x, dz = w.getPos().getZ() - z;
                double d = dx * dx + dz * dz;
                if (d <= bestD) {
                    bestD = d;
                    best = w;
                }
            }
            if (best == null) {
                return null;
            }
            String n = best.getName().getString().trim();
            return n.isEmpty() ? null : n;
        }
    }
}
