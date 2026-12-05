package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.neoforged.neoforge.common.Tags;

/**
 * How the player looks: badly hurt, on fire, decked out in netherite, or walking up with a weapon out. Villagers
 * notice (and say so now and then), and talking to them with a drawn weapon makes them nervous: no warm feelings
 * from the chat, and a little regard lost (at most 3 a day each). Guards just remark on it.
 */
final class Appearance {
    private static final String WEAPON_LOSS = "villages_rebuilt:weapon_loss";
    private static final Map<String, Long> SAID = new ConcurrentHashMap<>();

    private Appearance() {
    }

    static void clear() {
        SAID.clear();
    }

    /**
     * A weapon in hand, by category so modded weapons count: swords, maces, tridents, anything tagged as a melee
     * weapon, or anything else that adds attack damage and isn't a tool; bows and crossbows only when drawn or
     * loaded. Axes, pickaxes, shovels and hoes are tools.
     */
    static boolean drawnWeapon(Player p) {
        ItemStack s = p.getMainHandItem();
        if (s.isEmpty() || s.is(ItemTags.AXES) || s.getItem() instanceof DiggerItem) {
            return false;
        }
        if (s.getItem() instanceof ProjectileWeaponItem || s.is(Tags.Items.RANGED_WEAPON_TOOLS)) {
            return p.isUsingItem() && p.getUseItem() == s || s.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(s);
        }
        if (s.getItem() instanceof SwordItem || s.getItem() instanceof TridentItem || s.getItem() instanceof MaceItem
                || s.is(ItemTags.SWORDS) || s.is(Tags.Items.MELEE_WEAPON_TOOLS)) {
            return true;
        }
        return Gifts.weapon(s);
    }

    private static String weaponName(Player p) {
        return p.getMainHandItem().getHoverName().getString();
    }

    /** "full netherite" / "full diamond" / null. */
    private static String fullSet(Player p) {
        Holder<ArmorMaterial> mat = null;
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET}) {
            if (!(p.getItemBySlot(slot).getItem() instanceof ArmorItem a)) {
                return null;
            }
            if (mat != null && !mat.equals(a.getMaterial())) {
                return null;
            }
            mat = a.getMaterial();
        }
        if (mat == null) {
            return null;
        }
        if (mat.value() == ArmorMaterials.NETHERITE.value()) {
            return "a full suit of netherite armor, rare and impressive";
        }
        if (mat.value() == ArmorMaterials.DIAMOND.value()) {
            return "a full suit of diamond armor, a fortune in gems";
        }
        if (mat.value() == ArmorMaterials.GOLD.value()) {
            return "a full suit of glittering gold armor";
        }
        return null;
    }

    private static boolean hurt(Player p) {
        return p.getHealth() <= p.getMaxHealth() * 0.3f;
    }

    /** Talking with a weapon out: called for each reply's mood. Returns the mood to use. */
    static int onTalk(Mob mob, Player p, int mood) {
        if (true) {
            return mood; // talking with a weapon in hand no longer costs anything (player's choice)
        }
        long day = mob.level().getDayTime() / 24000L;
        CompoundTag root = mob.getPersistentData();
        CompoundTag t = root.getCompound(WEAPON_LOSS);
        if (t.getLong("day") != day) {
            t.putLong("day", day);
            t.putInt("lost", 0);
        }
        if (t.getInt("lost") < 3) {
            t.putInt("lost", t.getInt("lost") + 1);
            root.put(WEAPON_LOSS, t);
            Regard.adjust(mob, p, -1);
        }
        return Math.min(mood, 0);
    }

    /** Villagers nearby notice when you're on fire, badly hurt, or in a full set of fine armor. */
    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 20 != 0 || !LifeSettings.get().appearance) {
            return;
        }
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive()) {
                continue;
            }
            String kind = p.isOnFire() ? "seen_on_fire" : hurt(p) ? "seen_hurt" : fullSet(p) != null ? "seen_armor" : null;
            if (kind == null) {
                continue;
            }
            long now = p.level().getGameTime();
            long gap = kind.equals("seen_on_fire") ? 600 : kind.equals("seen_hurt") ? 3600 : 24000;
            String k = p.getUUID() + "|" + kind;
            Long last = SAID.get(k);
            if (last != null && now - last < gap) {
                continue;
            }
            Mob seer = null;
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(8, 4, 8),
                    m -> m.isAlive() && !m.isSleeping() && (m instanceof Villager || GuardCompat.isGuard(m))
                            && m.hasLineOfSight(p) && !Regard.hostile(m, p))) {
                if (seer == null || m.distanceToSqr(p) < seer.distanceToSqr(p)) {
                    seer = m;
                }
            }
            if (seer == null) {
                continue;
            }
            SAID.put(k, now);
            VillagesRebuiltApi.fire(seer, p, kind, kind.equals("seen_armor") ? fullSet(p) : "");
        }
        if (SAID.size() > 200) {
            SAID.clear();
        }
    }

    static String status(Mob mob, Player p) {
        if (!LifeSettings.get().appearance) {
            return "";
        }
        String n = p.getName().getString();
        boolean guard = GuardCompat.isGuard(mob);
        List<String> out = new ArrayList<>();
        if (p.isOnFire()) {
            out.add(n + " is on fire right now!");
        } else if (hurt(p)) {
            out.add(n + " looks badly hurt, bloodied and limping.");
        }
        String set = fullSet(p);
        if (set != null) {
            out.add(n + " is wearing " + set + ".");
        }
        if (drawnWeapon(p)) {
            out.add(guard ? n + " is talking to you with a " + weaponName(p) + " out. As a guard it doesn't scare you,"
                    + " but in town you'd rather they put it away."
                    : n + " is talking to you with a " + weaponName(p) + " drawn. It makes you nervous; you'd much"
                    + " rather they put it away.");
        }
        return String.join(" ", out);
    }
}
