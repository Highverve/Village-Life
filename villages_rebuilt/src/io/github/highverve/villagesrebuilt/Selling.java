package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * Selling in conversation ("two emeralds for the stew"), but only what the villager really trades: items from their
 * own trade list, at the trade's emerald price, using up the trade's stock just like the trading screen.
 */
final class Selling {
    private Selling() {
    }

    /** Trades they could do by hand: emeralds (only) in, an item out, not sold out. */
    static List<MerchantOffer> sellable(Mob mob) {
        List<MerchantOffer> out = new ArrayList<>();
        if (!(mob instanceof AbstractVillager v) || mob.isBaby()) {
            return out;
        }
        MerchantOffers offers = v.getOffers();
        for (MerchantOffer o : offers) {
            if (!o.isOutOfStock() && o.getCostA().is(Items.EMERALD) && o.getCostB().isEmpty()
                    && !o.getResult().is(Items.EMERALD)) {
                out.add(o);
            }
        }
        return out;
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").replaceAll("^(the|a|an|some)\\s+", "").trim();
    }

    static MerchantOffer find(Mob mob, String what) {
        String w = norm(what == null ? "" : what);
        if (w.isEmpty()) {
            return null;
        }
        MerchantOffer best = null;
        for (MerchantOffer o : sellable(mob)) {
            String n = norm(o.getResult().getHoverName().getString());
            if (n.equals(w)) {
                return o;
            }
            if (best == null && (n.contains(w) || w.contains(n))) {
                best = o;
            }
        }
        return best;
    }

    private static String label(MerchantOffer o) {
        ItemStack r = o.getResult();
        return (r.getCount() > 1 ? r.getCount() + " " : "") + r.getHoverName().getString();
    }

    /** Agreed to sell: the player pays first (hands over emeralds). Null, or why not: nothing_to_sell, dislike. */
    static String offer(Mob mob, Player p, String what) {
        MerchantOffer o = find(mob, what);
        if (o == null) {
            return "nothing_to_sell";
        }
        if (Regard.get(mob, p) < -30) {
            return "dislike";
        }
        Orders.setDeal(mob, p, "sell", o.getResult().getHoverName().getString(), Math.max(1, o.getCostA().getCount()));
        return null;
    }

    /** Paid in full: hand it over. */
    static boolean deliver(Mob mob, Player p, String what) {
        MerchantOffer o = find(mob, what);
        if (o == null) {
            return false;
        }
        Gifts.drop(mob, o.getResult().copy(), p);
        o.increaseUses();
        mob.playSound(SoundEvents.VILLAGER_YES, 1f, 1f);
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} sold {} to {}", mob.getName().getString(), label(o), p.getName().getString());
        VillagesRebuiltApi.fire(mob, p, "sold", label(o));
        return true;
    }

    /** For the AI. */
    static String status(Mob mob) {
        if (!(mob instanceof AbstractVillager) || mob.isBaby()) {
            return "";
        }
        List<String> l = new ArrayList<>();
        for (MerchantOffer o : sellable(mob)) {
            if (l.size() >= 8) {
                break;
            }
            int price = Math.max(1, o.getCostA().getCount());
            l.add(label(o) + " for " + price + (price == 1 ? " emerald" : " emeralds"));
        }
        if (l.isEmpty()) {
            return "You have nothing to sell right now; never offer to sell anything.";
        }
        return "What you could sell by hand (only these, at these prices; nothing else): " + String.join("; ", l) + ".";
    }
}
