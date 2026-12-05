package io.github.highverve.villagesrebuilt;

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
            VillagesRebuilt.LOG.warn("[villages_rebuilt] Could not name the waystones of {}: {}", village, t.toString());
        }
    }

    /** The village was renamed: its waystones carrying the old name ("North Ashford") take the new one. */
    static void rename(ServerLevel level, BlockPos main, String old, String name) {
        if (!ModList.get().isLoaded("waystones") || old == null || old.isBlank()) {
            return;
        }
        try {
            Impl.rename(level, main, old, name);
        } catch (Throwable t) {
            VillagesRebuilt.LOG.warn("[villages_rebuilt] Could not rename the waystones of {}: {}", old, t.toString());
        }
    }

    /** Was this name made up by Waystones' own name generator (rather than chosen by a player)? */
    static boolean madeUp(net.minecraft.server.MinecraftServer srv, String name) {
        if (name == null || !ModList.get().isLoaded("waystones")) {
            return false;
        }
        try {
            return Impl.madeUp(srv).contains(name.trim());
        } catch (Throwable t) {
            return false;
        }
    }

    private static final String[] COMPASS = {"East", "South-East", "South", "South-West", "West", "North-West", "North",
            "North-East"};

    private static final class Impl {
        /** The names Waystones' generator has handed out (it keeps them so it doesn't repeat itself). */
        static Set<String> madeUp(net.minecraft.server.MinecraftServer srv) {
            Set<String> out = new HashSet<>();
            var tag = net.blay09.mods.waystones.worldgen.namegen.NameGeneratorManager.get(srv)
                    .save(new net.minecraft.nbt.CompoundTag(), srv.registryAccess());
            var list = tag.getList("UsedNames", net.minecraft.nbt.Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                out.add(list.getString(i).trim());
            }
            return out;
        }

        static void nameFor(ServerLevel level, BlockPos main, String village, List<ServerPlayer> players) {
            var srv = level.getServer();
            Set<String> made = madeUp(srv);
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
                // undiscovered, or still carrying the name Waystones made up for it (a player's own name stays)
                if (!found || !w.hasName() || made.contains(w.getName().getString().trim())) {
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
                if (old.equals(name)) {
                    continue;
                }
                mw.setName(Component.literal(name));
                manager.setDirty();
                net.blay09.mods.waystones.core.WaystoneSyncManager.sendWaystoneUpdateToAll(srv, real);
                // players who know it get their list again, so titles and tooltips show the new name
                for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
                    if (WaystonesAPI.isWaystoneActivated(p, real)) {
                        net.blay09.mods.waystones.core.WaystoneSyncManager.sendActivatedWaystones(p);
                    }
                }
                VillagesRebuilt.LOG.info("[villages_rebuilt] Waystone {} at {} renamed {}", old, at.toShortString(), name);
            }
        }

        static void rename(ServerLevel level, BlockPos main, String old, String name) {
            var srv = level.getServer();
            var manager = net.blay09.mods.waystones.core.WaystoneManagerImpl.get(srv);
            java.util.regex.Pattern word = java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(old) + "\\b");
            for (Waystone w : (Iterable<Waystone>) WaystonesAPI.getAllWaystones(srv)::iterator) {
                if (!w.getDimension().equals(level.dimension()) || !w.hasName() || w.getPos().distSqr(main) > 128 * 128) {
                    continue;
                }
                String was = w.getName().getString();
                if (!word.matcher(was).find()) {
                    continue;
                }
                var real = manager.getWaystoneById(w.getWaystoneUid()).orElse(w);
                if (!(real instanceof net.blay09.mods.waystones.api.MutableWaystone mw)) {
                    continue;
                }
                String now = word.matcher(was).replaceAll(java.util.regex.Matcher.quoteReplacement(name));
                mw.setName(Component.literal(now));
                manager.setDirty();
                net.blay09.mods.waystones.core.WaystoneSyncManager.sendWaystoneUpdateToAll(srv, real);
                for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
                    if (WaystonesAPI.isWaystoneActivated(p, real)) {
                        net.blay09.mods.waystones.core.WaystoneSyncManager.sendActivatedWaystones(p);
                    }
                }
                VillagesRebuilt.LOG.info("[villages_rebuilt] Waystone {} renamed {}", was, now);
            }
        }

        static String nameNear(ServerLevel level, int x, int z, int radius) {
            Set<String> made = madeUp(level.getServer());
            Waystone best = null;
            double bestD = (double) radius * radius;
            for (Waystone w : (Iterable<Waystone>) WaystonesAPI.getAllWaystones(level.getServer())::iterator) {
                if (!w.getDimension().equals(level.dimension()) || !w.hasName()
                        || made.contains(w.getName().getString().trim())) {
                    continue; // a made-up name isn't the village's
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
