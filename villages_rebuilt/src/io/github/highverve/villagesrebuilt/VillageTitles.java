package io.github.highverve.villagesrebuilt;

import io.github.highverve.villagesrebuilt.ui.Net;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Walking into a village shows its name on screen (through Traveler's Titles when it's installed, else as a title):
 * once on the way in, not again until the player has been away from it a while.
 */
final class VillageTitles {
    private VillageTitles() {
    }

    /** The village each player is in now ("" for none). */
    private static final Map<UUID, String> IN = new HashMap<>();
    /** When each player last left or was shown each village (server ticks), by "uuid|vkey". */
    private static final Map<String, Long> SEEN = new HashMap<>();
    /** Out of a village this long before walking back in shows its name again. */
    private static final int AWAY = 2400;

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 20 != 11) {
            return;
        }
        long now = srv.getTickCount();
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (p.isSpectator()) {
                continue;
            }
            ServerLevel level = p.serverLevel();
            String was = IN.getOrDefault(p.getUUID(), "");
            String in = "";
            BlockPos main = null;
            BlockPos bell = Crimes.bell(level, p.blockPosition(), 112);
            if (bell != null) {
                main = Crimes.main(level, bell);
                Settlements.Settlement st = Settlements.ofBell(level, main);
                int r = st == null ? 56 : st.wallR > 0 ? st.wallR : st.radius;
                String vk = Builds.vkey(level, main);
                // a little give on the way out, so walking along the edge doesn't flicker
                double reach = vk.equals(was) ? r + 12 : r;
                double dx = p.getX() - main.getX(), dz = p.getZ() - main.getZ();
                if (dx * dx + dz * dz <= reach * reach) {
                    in = vk;
                }
            }
            if (in.equals(was)) {
                if (!in.isEmpty()) {
                    SEEN.put(p.getUUID() + "|" + in, now);
                }
                continue;
            }
            IN.put(p.getUUID(), in);
            if (in.isEmpty()) {
                continue;
            }
            Long last = SEEN.put(p.getUUID() + "|" + in, now);
            if (last != null && now - last < AWAY) {
                continue;
            }
            String name = Standing.placeName(level, main);
            if (name == null || name.isBlank() || name.equalsIgnoreCase("the village")) {
                continue;
            }
            String style = Builds.styleLabel(Builds.styleOf(level, main));
            String sub = Settlements.ofBell(level, main) != null ? "Settlement" : style.isEmpty() ? "Village" : style + " Village";
            Net.notice(p, Net.TITLE + name + "\n" + sub, 0xFFFFFF);
        }
    }

    static void clear() {
        IN.clear();
        SEEN.clear();
    }
}
