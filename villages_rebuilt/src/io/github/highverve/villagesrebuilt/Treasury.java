package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * A village's treasury: emeralds kept as a count, and the village record (what's been decided and paid). It fills from
 * a tax on trading with its villagers (theirs with each other too), the wandering trader on Market Day, a fee from
 * newcomers who settle, fines, repair bills, and whatever the elder sells; buying a house back from a player draws on
 * it. An Elder pays the village's way from it.
 */
final class Treasury {
    private Treasury() {
    }

    static final class Book {
        long coins;
        /** Tax too small to make a whole emerald yet. */
        double frac;
        /** The village record, newest last. */
        List<Entry> record = new ArrayList<>();
        /** Today's small takings, by source, written up as one line when the day turns. */
        Map<String, Double> today = new LinkedHashMap<>();
        long day = -1;
        /** Tribute taken: {day, emeralds}. */
        List<long[]> tributes = new ArrayList<>();
        /** Donations by player: {day, emeralds that day}. */
        Map<String, long[]> donated = new java.util.HashMap<>();
    }

    static final class Entry {
        long day;
        String text = "";
    }

    private static final int RECORD = 80;

    private static Map<String, Book> all() {
        return LifeState.data.treasury;
    }

    static Book book(ServerLevel level, BlockPos bell) {
        String vk = Builds.vkey(level, Crimes.main(level, bell));
        Book b = all().computeIfAbsent(vk, k -> new Book());
        if (b.record == null) {
            b.record = new ArrayList<>();
        }
        if (b.today == null) {
            b.today = new LinkedHashMap<>();
        }
        if (b.tributes == null) {
            b.tributes = new ArrayList<>();
        }
        if (b.donated == null) {
            b.donated = new java.util.HashMap<>();
        }
        long day = level.getDayTime() / 24000L;
        if (b.day != day) {
            if (b.day >= 0 && !b.today.isEmpty()) {
                List<String> parts = new ArrayList<>();
                for (var en : b.today.entrySet()) {
                    parts.add(String.format(java.util.Locale.ROOT, "%.1f", en.getValue()).replace(".0", "") + " from "
                            + en.getKey());
                }
                Entry e = new Entry();
                e.day = b.day;
                e.text = "Taxes: " + String.join(", ", parts);
                b.record.add(e);
            }
            b.today.clear();
            b.day = day;
            trim(b);
        }
        return b;
    }

    private static void trim(Book b) {
        while (b.record.size() > RECORD) {
            b.record.remove(0);
        }
    }

    static long balance(ServerLevel level, BlockPos bell) {
        return book(level, bell).coins;
    }

    /** A line in the village record. */
    static void note(ServerLevel level, BlockPos bell, String text) {
        Book b = book(level, bell);
        Entry e = new Entry();
        e.day = level.getDayTime() / 24000L;
        e.text = text;
        b.record.add(e);
        trim(b);
        LifeState.save();
    }

    static List<Entry> record(ServerLevel level, BlockPos bell) {
        return book(level, bell).record;
    }

    /** Emeralds in: whole ones noted in the record (with why), fractions of a tax gathered up into the day's line. */
    static void add(ServerLevel level, BlockPos bell, double n, String why, boolean small) {
        if (n <= 0 || !LifeSettings.get().treasury) {
            return;
        }
        Book b = book(level, bell);
        b.frac += n;
        long whole = (long) Math.floor(b.frac);
        b.coins += whole;
        b.frac -= whole;
        if (small) {
            b.today.merge(why, n, Double::sum);
        } else {
            Entry e = new Entry();
            e.day = level.getDayTime() / 24000L;
            e.text = "+" + Math.round(n) + " " + why;
            b.record.add(e);
            trim(b);
        }
        LifeState.save();
    }

    /** Emeralds in for whatever village is near {@code where} (none if no village). */
    static void addNear(ServerLevel level, BlockPos where, double n, String why, boolean small) {
        BlockPos bell = Crimes.bell(level, where, 96);
        if (bell != null) {
            add(level, bell, n, why, small);
        }
    }

    /** Emeralds out, as many as there are up to n; how many were taken. */
    static long take(ServerLevel level, BlockPos bell, long n, String why) {
        Book b = book(level, bell);
        long t = Math.max(0, Math.min(b.coins, n));
        if (t > 0) {
            b.coins -= t;
            Entry e = new Entry();
            e.day = level.getDayTime() / 24000L;
            e.text = "−" + t + " " + why;
            b.record.add(e);
            trim(b);
            LifeState.save();
        }
        return t;
    }

    // ---------------------------------------------------------------- trade

    private static int emeralds(ItemStack s) {
        return s.is(Items.EMERALD) ? s.getCount() : s.is(Items.EMERALD_BLOCK) ? s.getCount() * 9 : 0;
    }

    /**
     * A player trading with one of the village's villagers: what the elder sells (the village's tools and stakes) goes
     * to the treasury whole; any other trade is taxed on the emeralds that change hands.
     */
    static void onTrade(net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent e) {
        AbstractVillager av = e.getAbstractVillager();
        if (av instanceof net.minecraft.world.entity.npc.WanderingTrader wt && wt.level() instanceof ServerLevel tl) {
            // a wandering trader's trades in a village are taxed like anyone's
            MerchantOffer o = e.getMerchantOffer();
            int n = emeralds(o.getCostA()) + emeralds(o.getCostB()) + emeralds(o.getResult());
            BlockPos bell = Crimes.bell(tl, wt.blockPosition(), 96);
            if (bell != null && n > 0) {
                add(tl, bell, n * Laws.tax(tl, bell), "trade with the wandering trader", true);
            }
            return;
        }
        if (!(av instanceof Villager v) || !(v.level() instanceof ServerLevel level)) {
            return;
        }
        MerchantOffer o = e.getMerchantOffer();
        int paid = emeralds(o.getCostA()) + emeralds(o.getCostB());
        int got = emeralds(o.getResult());
        String ns = BuiltInRegistries.ITEM.getKey(o.getResult().getItem()).getNamespace();
        if (paid > 0 && ns.equals(VillagesRebuilt.MODID) && Elder.elderOf(v) != null) {
            addNear(level, v.blockPosition(), paid, "from the sale of a " + o.getResult().getHoverName().getString(), false);
            return;
        }
        BlockPos bell = Crimes.bell(level, v.blockPosition(), 96);
        if (bell != null) {
            add(level, bell, (paid + got) * Laws.tax(level, bell), "trade", true);
        }
    }
}
