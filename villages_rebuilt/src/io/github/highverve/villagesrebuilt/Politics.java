package io.github.highverve.villagesrebuilt;

import io.github.highverve.villagesrebuilt.ui.Net;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Politics page: who the Elder is, your rank (and how far to the next), the treasury; then the village record.
 * Laws and Tribute are its sub-pages; Votes come later.
 */
final class Politics {
    private Politics() {
    }

    /** Rows always shown at the top. */
    static final int FIXED = 3;

    static List<Net.Row> rows(ServerLevel level, BlockPos bell, ServerPlayer p) {
        LifeSettings cfg = LifeSettings.get();
        List<Net.Row> out = new ArrayList<>();
        String elderId = Rank.elderPlayer(level, bell);
        boolean you = p.getUUID().toString().equals(elderId);
        String elder = Rank.elderName(level, bell);
        out.add(new Net.Row("Elder: " + (you ? "You" : elder == null ? "none yet" : elder),
                elderId != null ? (you ? "Elected by your Standing" : "A player") : "The village's eldest",
                List.of("minecraft:bell"), you ? "Rename" : "", you ? "vote:rename:now" : ""));
        int rank = Rank.of(level, bell, p), st = Crimes.villageRegard(level, bell, p);
        String next = rank >= Rank.ELDER ? "Lost below " + cfg.elderLose
                : rank == Rank.ADVISOR ? (elderId == null ? "Elder over " + cfg.elderGain : "The village has an Elder")
                        + " · lost below " + cfg.advisorLose
                : "Advisor over " + cfg.advisorGain;
        List<String> titles = Roles.titles(level, bell, p);
        out.add(new Net.Row("Your rank: " + Rank.name(rank) + (titles.isEmpty() ? "" : " · " + String.join(", ", titles)),
                "Standing " + st + " · " + next,
                List.of(rank >= Rank.ELDER ? "minecraft:golden_helmet" : rank == Rank.ADVISOR ? "minecraft:writable_book"
                        : rank == Rank.RESIDENT ? "minecraft:red_bed" : "minecraft:leather_boots"), "", ""));
        out.add(new Net.Row(Net.CENTER, Treasury.balance(level, bell) + " in the treasury", List.of("minecraft:emerald"),
                "", ""));
        List<Treasury.Entry> rec = Treasury.record(level, bell);
        for (int i = rec.size() - 1; i >= 0; i--) {
            Treasury.Entry e = rec.get(i);
            out.add(new Net.Row(e.text, "Day " + (e.day + 1)));
        }
        return out;
    }

    static List<Net.Row> buttons() {
        // Votes come later: shown, not yet open
        return List.of(new Net.Row("Laws", "", List.of(), "", "goto:" + Ledger.LAWS),
                new Net.Row("Roles", "", List.of(), "", "goto:" + Ledger.ROLES),
                new Net.Row("Votes", "", List.of(), "", "goto:" + Ledger.VOTES),
                new Net.Row("Tribute", "", List.of(), "", "goto:" + Ledger.TRIBUTE));
    }
}
