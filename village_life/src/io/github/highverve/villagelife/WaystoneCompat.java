package io.github.highverve.villagelife;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.blay09.mods.waystones.api.Waystone;
import net.blay09.mods.waystones.api.WaystonesAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

    /** Names the village's undiscovered generated waystones for where they stand around its main bell. */
    static void nameFor(ServerLevel level, BlockPos main, String village, List<ServerPlayer> players) {
        if (!ModList.get().isLoaded("waystones")) {
            return;
        }
        try {
            Impl.nameFor(level, main, village, players);
        } catch (Throwable t) {
            VillageLife.LOG.warn("[village_life] Could not name the waystones of {}: {}", village, t.toString());
        }
    }

    private static final String[] COMPASS = {"East", "South-East", "South", "South-West", "West", "North-West", "North",
            "North-East"};

    private static final class Impl {
        static void nameFor(ServerLevel level, BlockPos main, String village, List<ServerPlayer> players) {
            var srv = level.getServer();
            List<Waystone> mine = new ArrayList<>();
            for (Waystone w : (Iterable<Waystone>) WaystonesAPI.getAllWaystones(srv)::iterator) {
                if (!w.getDimension().equals(level.dimension()) || !w.wasGenerated() || !w.isValid()) {
                    continue;
                }
                BlockPos at = w.getPos();
                double dx = at.getX() - main.getX(), dz = at.getZ() - main.getZ();
                if (dx * dx + dz * dz > 96 * 96) {
                    continue;
                }
                if (level.isLoaded(at) ? !main.equals(Crimes.bell(level, at, 96)) : dx * dx + dz * dz > 64 * 64) {
                    continue; // another village's
                }
                boolean found = false;
                for (ServerPlayer p : players) {
                    found |= WaystonesAPI.isWaystoneActivated(p, w);
                }
                if (!found) {
                    mine.add(w);
                }
            }
            mine.sort(Comparator.comparingDouble(w -> w.getPos().distSqr(main)));
            Set<String> used = new HashSet<>();
            var manager = net.blay09.mods.waystones.core.WaystoneManagerImpl.get(srv);
            for (Waystone w : mine) {
                BlockPos at = w.getPos();
                double dx = at.getX() - main.getX(), dz = at.getZ() - main.getZ();
                List<String> tries = new ArrayList<>();
                if (dx * dx + dz * dz <= 16 * 16) {
                    tries.add(village + " Square");
                    tries.add("Center " + village);
                }
                String dir = COMPASS[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dz, dx)) / 45.0), 8)];
                tries.add(dir + " " + village);
                tries.add("Far " + dir + " " + village);
                String name = tries.stream().filter(n -> !used.contains(n)).findFirst().orElse(null);
                if (name == null) {
                    continue;
                }
                used.add(name);
                var real = manager.getWaystoneById(w.getWaystoneUid()).orElse(w);
                if (!(real instanceof net.blay09.mods.waystones.api.MutableWaystone mw)) {
                    continue;
                }
                String old = w.getName().getString();
                mw.setName(Component.literal(name));
                manager.setDirty();
                net.blay09.mods.waystones.core.WaystoneSyncManager.sendWaystoneUpdateToAll(srv, real);
                VillageLife.LOG.info("[village_life] Waystone {} at {} renamed {}", old, at.toShortString(), name);
            }
        }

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
