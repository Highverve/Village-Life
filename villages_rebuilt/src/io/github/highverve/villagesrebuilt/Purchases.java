package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

/**
 * Villagers buying things from the player: "I'll give you five emeralds for that potion."
 * <p>
 * Guardrails, so it can't become an emerald farm:
 * <ul>
 * <li>they only pay for something the player actually handed them (just before, or within two minutes after
 * agreeing), once per item;</li>
 * <li>each item has a worth: what they'd really pay (a healing potion means a lot when you're hurt, a stack of
 * dirt means nothing);</li>
 * <li>each villager can only spare so many emeralds a day, and each player can only earn so many a day from
 * all villagers together;</li>
 * <li>they don't pay people they dislike, children have no money, and something they paid for is theirs:
 * they won't hand it back.</li>
 * </ul>
 */
final class Purchases {
    private static final String RECEIVED = "villages_rebuilt:received";
    private static final String PROMISE = "villages_rebuilt:promise";
    private static final String PURSE = "villages_rebuilt:purse";
    private static final String SOLD = "villages_rebuilt:sold";
    /** How long after a gift they'll still agree to pay for it. */
    private static final long PAY_WINDOW = 6000;
    /** How long a promise to pay waits for the item. */
    private static final long PROMISE_WINDOW = 2400;

    private Purchases() {
    }

    /** What the villager would honestly pay for this, judged before they use it. */
    static int worth(Mob mob, ItemStack s) {
        boolean hurt = mob.getHealth() < mob.getMaxHealth() - 1;
        int w;
        FoodProperties food = s.get(DataComponents.FOOD);
        PotionContents potion = s.get(DataComponents.POTION_CONTENTS);
        if (potion != null && s.is(Items.POTION)) {
            List<MobEffectInstance> fx = new ArrayList<>();
            potion.forEachEffect(fx::add);
            boolean heals = fx.stream().anyMatch(e -> e.getEffect().equals(MobEffects.HEAL)
                    || e.getEffect().equals(MobEffects.REGENERATION));
            w = fx.isEmpty() ? 0 : heals && hurt ? 5 : 2;
        } else if (food != null) {
            boolean fav = BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(Gifts.favorite(mob));
            w = (hurt ? Math.max(1, food.nutrition() / 3) : 0) + (fav ? 1 : 0);
        } else {
            String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
            boolean gear = s.getItem() instanceof ArmorItem || Gifts.weapon(s) || s.getMaxStackSize() == 1;
            w = s.getRarity().ordinal() * 3 + (s.isEnchanted() ? 2 : 0);
            if (gear) {
                w += id.contains("netherite") ? 8 : id.contains("diamond") ? 5 : id.contains("iron")
                        || id.contains("chainmail") ? 2 : 1;
            } else if (s.is(Items.DIAMOND) || s.is(Items.GOLD_INGOT) || s.is(Items.IRON_INGOT)) {
                w += s.getCount() * (s.is(Items.DIAMOND) ? 2 : 1) / (s.is(Items.IRON_INGOT) ? 4 : 1);
            }
        }
        return Math.max(0, Math.min(LifeSettings.get().maxPayPerItem, w));
    }

    /** Emeralds this villager can still spare today. */
    static int purse(Mob mob) {
        if (!(mob instanceof AbstractVillager) || mob.isBaby()) {
            return 0;
        }
        int budget;
        if (mob instanceof WanderingTrader) {
            budget = 10;
        } else if (mob instanceof Villager v) {
            budget = Gifts.jobless(v) ? 3 : 4 + v.getVillagerData().getLevel() * 2;
        } else {
            budget = 4;
        }
        CompoundTag t = mob.getPersistentData().getCompound(PURSE);
        long day = mob.level().getDayTime() / 24000L;
        return t.getLong("day") == day ? Math.max(0, budget - t.getInt("spent")) : budget;
    }

    static void spend(Mob mob, int n) {
        long day = mob.level().getDayTime() / 24000L;
        CompoundTag root = mob.getPersistentData();
        CompoundTag t = root.getCompound(PURSE);
        if (t.getLong("day") != day) {
            t.putLong("day", day);
            t.putInt("spent", 0);
        }
        t.putInt("spent", t.getInt("spent") + n);
        root.put(PURSE, t);
    }

    /** What the player can still earn from villagers today. */
    static int playerRoom(Player p) {
        CompoundTag t = p.getPersistentData().getCompound(SOLD);
        long day = p.level().getDayTime() / 24000L;
        int cap = LifeSettings.get().playerSalesPerDay;
        return t.getLong("day") == day ? Math.max(0, cap - t.getInt("n")) : cap;
    }

    static void earned(Player p, int n) {
        long day = p.level().getDayTime() / 24000L;
        CompoundTag t = p.getPersistentData().getCompound(SOLD);
        if (t.getLong("day") != day) {
            t.putLong("day", day);
            t.putInt("n", 0);
        }
        t.putInt("n", t.getInt("n") + n);
        p.getPersistentData().put(SOLD, t);
    }

    /**
     * A gift was accepted. Remembers it (so they can pay for it in a moment), and if they'd already promised to pay
     * for it, pays now. Returns true when it fired its own event (so the plain gift event isn't needed).
     */
    static boolean received(Mob mob, Player p, ItemStack gift, int worth) {
        if (!LifeSettings.get().buyFromPlayers || !(mob instanceof AbstractVillager)) {
            return false;
        }
        long now = mob.level().getGameTime();
        CompoundTag promise = mob.getPersistentData().getCompound(PROMISE);
        CompoundTag rec = new CompoundTag();
        rec.putUUID("p", p.getUUID());
        rec.putString("item", (gift.getCount() > 1 ? gift.getCount() + " " : "") + gift.getHoverName().getString());
        rec.putString("id", BuiltInRegistries.ITEM.getKey(gift.getItem()).toString());
        rec.putInt("worth", worth);
        rec.putLong("t", now);
        ListTag list = mob.getPersistentData().getList(RECEIVED, Tag.TAG_COMPOUND);
        list.removeIf(c -> now - ((CompoundTag) c).getLong("t") > PAY_WINDOW);
        list.add(rec);
        while (list.size() > 4) {
            list.remove(0);
        }
        mob.getPersistentData().put(RECEIVED, list);
        if (promise.hasUUID("p") && promise.getUUID("p").equals(p.getUUID()) && now <= promise.getLong("until")) {
            mob.getPersistentData().remove(PROMISE);
            settle(mob, p, rec, promise.getInt("n"));
            return true;
        }
        return false;
    }

    /**
     * The villager agreed to pay {@code n} emeralds. Pays for the latest unpaid thing the player gave them, or
     * promises to pay for the next thing handed over. Returns null, or why not: child, dislike, broke.
     */
    static String pay(Mob mob, Player p, int n) {
        if (!LifeSettings.get().buyFromPlayers || n <= 0) {
            return "cannot";
        }
        if (mob.isBaby()) {
            return "child";
        }
        if (payIfOwed(mob, p, n)) {
            return null;
        }
        // nothing to pay for, but shut in or threatened: that's giving in, not buying
        if (LifeSettings.get().extortion && Extortion.underDuress(mob, p)) {
            return Extortion.handOver(mob, p, n);
        }
        if (Regard.get(mob, p) < -20) {
            return "dislike";
        }
        if (purse(mob) <= 0) {
            return "broke";
        }
        long now = mob.level().getGameTime();
        CompoundTag promise = new CompoundTag();
        promise.putUUID("p", p.getUUID());
        promise.putInt("n", Math.min(n, LifeSettings.get().maxPayPerItem));
        promise.putLong("until", now + PROMISE_WINDOW);
        mob.getPersistentData().put(PROMISE, promise);
        return null;
    }

    /** Pays for a recent unpaid gift from this player, if there is one. Returns whether it did. */
    static boolean payIfOwed(Mob mob, Player p, int n) {
        if (!LifeSettings.get().buyFromPlayers || mob.isBaby() || Regard.get(mob, p) < -20) {
            return false;
        }
        long now = mob.level().getGameTime();
        ListTag list = mob.getPersistentData().getList(RECEIVED, Tag.TAG_COMPOUND);
        for (int i = list.size() - 1; i >= 0; i--) {
            CompoundTag c = list.getCompound(i);
            if (!c.getBoolean("paid") && c.hasUUID("p") && c.getUUID("p").equals(p.getUUID())
                    && now - c.getLong("t") <= PAY_WINDOW) {
                settle(mob, p, c, n);
                mob.getPersistentData().put(RECEIVED, list);
                return true;
            }
        }
        return false;
    }

    private static void settle(Mob mob, Player p, CompoundTag rec, int asked) {
        rec.putBoolean("paid", true);
        String item = rec.getString("item");
        int give = Math.min(Math.min(asked, rec.getInt("worth")), Math.min(purse(mob), playerRoom(p)));
        if (give <= 0) {
            mob.playSound(SoundEvents.VILLAGER_NO, 1f, 1f);
            VillagesRebuiltApi.fire(mob, p, rec.getInt("worth") <= 0 ? "buy_worthless" : "buy_broke", item);
            return;
        }
        spend(mob, give);
        earned(p, give);
        Gifts.drop(mob, new ItemStack(Items.EMERALD, give), p);
        Gifts.markBought(mob, rec.getString("id"));
        mob.playSound(SoundEvents.VILLAGER_YES, 1f, 1f);
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} paid {} emeralds for {} (asked {})", mob.getName().getString(), give,
                item, asked);
        VillagesRebuiltApi.fire(mob, p, give < asked ? "bought_short" : "bought", give + "|" + asked + "|" + item);
    }

    /** For the AI: what they can spare, and anything just handed over that isn't paid for. */
    static String status(Mob mob, Player p) {
        if (!LifeSettings.get().buyFromPlayers || !(mob instanceof AbstractVillager) || mob.isBaby()) {
            return "";
        }
        int spare = Math.min(purse(mob), playerRoom(p));
        StringBuilder sb = new StringBuilder();
        long now = mob.level().getGameTime();
        ListTag list = mob.getPersistentData().getList(RECEIVED, Tag.TAG_COMPOUND);
        for (int i = list.size() - 1; i >= 0; i--) {
            CompoundTag c = list.getCompound(i);
            if (!c.getBoolean("paid") && c.hasUUID("p") && c.getUUID("p").equals(p.getUUID())
                    && now - c.getLong("t") <= PAY_WINDOW) {
                sb.append(p.getName().getString()).append(" just gave you ").append(c.getString("item"))
                        .append(", which you haven't paid for; to you it's worth about ").append(c.getInt("worth"))
                        .append(" emeralds at most. ");
                break;
            }
        }
        CompoundTag promise = mob.getPersistentData().getCompound(PROMISE);
        if (promise.hasUUID("p") && promise.getUUID("p").equals(p.getUUID()) && now <= promise.getLong("until")) {
            sb.append("You promised ").append(promise.getInt("n")).append(" emeralds once they hand it over. ");
        }
        sb.append(spare > 0 ? "You could spare up to " + spare + " emeralds today." : "You have no emeralds to spare today.");
        return sb.toString();
    }
}
