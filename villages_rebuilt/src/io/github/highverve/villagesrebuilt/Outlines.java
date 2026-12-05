package io.github.highverve.villagesrebuilt;

import io.github.highverve.villagesrebuilt.ui.Net;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Outlines on the blocks a held tool's jobs cover (with the particles): a Pathway Spade shows the paths, a Palisade Framer
 * the palisade, a Deconstruction Marker what's coming down; the Village Hammer shows all three for the village it's in.
 */
final class Outlines {
    private Outlines() {
    }

    static final int PLACE = 0xFFD24A, REMOVE = 0xFF5040, SPARK = 0x60F0FF, HELD = 0x60FF70;
    static final int RANGE = 48, MAX = 1500;
    private static final Set<UUID> SENT = new HashSet<>();

    /** Collects outlines near the player: positions (BlockPos.asLong) and colours, side by side. */
    static final class Out {
        final ServerPlayer p;
        final List<Long> pos = new ArrayList<>();
        final List<Integer> col = new ArrayList<>();

        Out(ServerPlayer p) {
            this.p = p;
        }

        void add(int x, int y, int z, int colour) {
            if (pos.size() < MAX && p.distanceToSqr(x + 0.5, y + 0.5, z + 0.5) <= RANGE * RANGE) {
                pos.add(BlockPos.asLong(x, y, z));
                col.add(colour);
            }
        }
    }

    /** Where each player's Auxiliary Marker preview was last sent for. */
    private static final java.util.Map<UUID, String> AIM = new java.util.HashMap<>();

    static void tick(MinecraftServer srv) {
        boolean all = srv.getTickCount() % 10 == 3;
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (!(p.level() instanceof ServerLevel level)) {
                continue;
            }
            ItemStack held = p.getMainHandItem();
            Builds.stakeTick(p);
            boolean stake = Builds.isStake(held);
            if (Auxiliary.isBuilder(held) || stake) {
                // between the regular sends, a new one as soon as the player looks at another block (or turns it)
                String aim = stake ? Builds.stakeKey(level, p, held) : Auxiliary.aimKey(level, p, held);
                if (!all && aim.equals(AIM.get(p.getUUID()))) {
                    continue;
                }
                AIM.put(p.getUUID(), aim);
            } else {
                AIM.remove(p.getUUID());
                if (!all) {
                    continue;
                }
            }
            Out out = new Out(p);
            if (Paths.isTool(held)) {
                Paths.outline(Works.tag(held).getString("vk"), out);
            } else if (Palisades.isTool(held)) {
                Works.outline(Works.tag(held).getString("vk"), false, true, out);
            } else if (Works.isTool(held)) {
                Works.outline(Works.tag(held).getString("vk"), true, false, out);
            } else if (Auxiliary.isMarker(held)) {
                Auxiliary.refreshName(held);
                Auxiliary.markerOutline(p, out);
            } else if (Auxiliary.isBuilder(held)) {
                Auxiliary.refreshName(held);
                Auxiliary.builderOutline(level, p, held, out);
            } else if (stake) {
                Builds.stakeOutline(level, p, held, out);
            } else if (Recruits.isTool(held)) {
                Recruits.outline(level, p, held, out);
            } else if (Works.isHammer(held)) {
                BlockPos bell = Crimes.bell(level, p.blockPosition(), 96);
                if (bell != null) {
                    String vk = Builds.vkey(level, Crimes.main(level, bell));
                    Paths.outline(vk, out);
                    Works.outline(vk, true, true, out);
                }
                Builds.hammerOutline(p, out);
                Builds.auxOutline(level, p, out); // auxiliary builds (the village's jail cells among them)
            }
            if (!out.pos.isEmpty()) {
                SENT.add(p.getUUID());
                Net.outline(p, new Net.Outline(out.pos, out.col));
            } else if (SENT.remove(p.getUUID())) {
                Net.outline(p, new Net.Outline(List.of(), List.of()));
            }
        }
    }

    static void clear() {
        SENT.clear();
        AIM.clear();
    }
}
