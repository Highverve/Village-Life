package io.github.highverve.villagesrebuilt;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Writing on a sign in a village (or wiping one) is vandalism: a fine, and a bigger one for the village's own signs
 * (who lives and works where). Putting a sign up is fine (they make good decoration), and so is anything on or in
 * your own house. A sign's words are noted whenever a player might be about to edit it (placing it, or using it), and
 * any change they make is caught a moment later.
 */
final class SignVandal {
    private SignVandal() {
    }

    private record Snap(UUID who, String dim, BlockPos pos, String text, long until) {
    }

    private static final Map<String, Snap> SNAPS = new HashMap<>();

    private static String text(SignBlockEntity be) {
        StringBuilder sb = new StringBuilder();
        for (boolean front : new boolean[] {true, false}) {
            var t = be.getText(front);
            for (int i = 0; i < 4; i++) {
                sb.append(t.getMessage(i, false).getString()).append('\n');
            }
        }
        return sb.toString();
    }

    private static void watch(ServerLevel level, BlockPos pos, Player p) {
        if (!LifeSettings.get().vandalism || !(level.getBlockEntity(pos) instanceof SignBlockEntity be)) {
            return;
        }
        String dim = level.dimension().location().toString();
        SNAPS.put(dim + "|" + pos.asLong(), new Snap(p.getUUID(), dim, pos.immutable(), text(be), level.getGameTime() + 2400));
    }

    static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof ServerPlayer p) {
            watch(level, e.getPos(), p);
        }
    }

    static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof ServerPlayer p) {
            watch(level, e.getPos(), p);
        }
    }

    static void tick(MinecraftServer srv) {
        if (SNAPS.isEmpty() || srv.getTickCount() % 10 != 3) {
            return;
        }
        for (Iterator<Snap> it = SNAPS.values().iterator(); it.hasNext();) {
            Snap s = it.next();
            ServerLevel level = null;
            for (ServerLevel l : srv.getAllLevels()) {
                if (l.dimension().location().toString().equals(s.dim())) {
                    level = l;
                }
            }
            if (level == null || level.getGameTime() > s.until()) {
                it.remove();
                continue;
            }
            if (!level.hasChunkAt(s.pos())) {
                continue;
            }
            if (!(level.getBlockEntity(s.pos()) instanceof SignBlockEntity be)) {
                it.remove();
                continue;
            }
            String now = text(be);
            if (now.equals(s.text())) {
                continue;
            }
            it.remove();
            ServerPlayer p = srv.getPlayerList().getPlayer(s.who());
            if (p != null) {
                judge(level, s.pos(), p);
            }
        }
    }

    /** On or in a house the player owns (a deed of theirs, walls and roof included). */
    private static boolean ownHouse(ServerLevel level, BlockPos pos, Player p) {
        String dim = level.dimension().location().toString(), me = p.getUUID().toString();
        for (Houses.Deed d : LifeState.data.deeds) {
            if (me.equals(d.owner) && dim.equals(d.dim) && pos.getX() >= d.x0 - 1 && pos.getX() <= d.x1 + 1
                    && pos.getY() >= d.y0 - 1 && pos.getY() <= d.y1 + 2 && pos.getZ() >= d.z0 - 1 && pos.getZ() <= d.z1 + 1) {
                return true;
            }
        }
        return false;
    }

    private static void judge(ServerLevel level, BlockPos pos, ServerPlayer p) {
        LifeSettings cfg = LifeSettings.get();
        if (!cfg.vandalism || Crimes.bell(level, pos, cfg.villageRadius) == null || ownHouse(level, pos, p)) {
            return;
        }
        boolean signage = Signs.is(level, pos);
        int base = signage ? cfg.signageVandalFine : cfg.signVandalFine;
        BlockPos bell = Crimes.bell(level, pos, cfg.villageRadius);
        int fine = Laws.fine(level, bell, base);
        Crimes.add(level, pos, p, base, signage ? "defacing a village sign" : "writing on a sign in the village", false, false);
        if (!Crimes.exempt(p) && cfg.fines) {
            Works.say(p, (signage ? "Defacing one of the village's signs" : "Writing on a sign in the village") + " is vandalism: a fine of "
                    + fine + (fine == 1 ? " emerald." : " emeralds."), ChatFormatting.RED);
        }
        Mob seen = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16), m -> m.isAlive() && !m.isSleeping()
                && (m instanceof AbstractVillager || GuardCompat.isGuard(m)) && m.hasLineOfSight(p))) {
            if (seen == null || m.distanceToSqr(p) < seen.distanceToSqr(p)) {
                seen = m;
            }
        }
        if (seen != null) {
            VillagesRebuiltApi.fire(seen, p, signage ? "sign_defaced" : "sign_vandal", "");
        }
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} {} at {}", p.getName().getString(), signage ? "defaced a village sign"
                : "wrote on a sign", pos.toShortString());
    }
}
