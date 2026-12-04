package io.github.highverve.villagelife;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * Every guard carries a crossbow and keeps their melee weapon at their belt. They shoot at anything far off or in the
 * air, and draw the melee weapon only when the target is close and on the ground; once it backs off or takes to the
 * air, the crossbow comes back out. When the target is going after a villager, they run in with the melee weapon
 * whatever the distance, rather than shoot at a fight a villager is in the middle of.
 */
final class GuardWeapons {
    /** The weapon a guard isn't holding right now (their melee weapon, or the crossbow while they fight up close). */
    private static final String SIDE = "village_life:sidearm";
    /** Set once a guard has been handed a crossbow, so a lost or broken one isn't replaced for free. */
    private static final String ARMED = "village_life:crossbow_given";
    /** Game time of the last swap, so they don't flicker between the two. */
    private static final String SWAPPED = "village_life:swapped";

    /** Closer than this (and on the ground): draw the melee weapon. */
    private static final double CLOSE = 4.0;
    /** Farther than this (or in the air): back to the crossbow. */
    private static final double FAR = 6.5;

    private GuardWeapons() {
    }

    static void tick(MinecraftServer srv) {
        if (!LifeSettings.get().guardCrossbows || GuardCompat.type() == null || srv.getTickCount() % 5 != 2) {
            return;
        }
        java.util.Set<Mob> seen = new java.util.HashSet<>();
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            ServerLevel level = p.serverLevel();
            for (Mob g : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(96, 48, 96),
                    m -> m.isAlive() && GuardCompat.isGuard(m))) {
                if (seen.add(g)) {
                    tend(level, g);
                }
            }
        }
    }

    private static void tend(ServerLevel level, Mob g) {
        CompoundTag tag = g.getPersistentData();
        ItemStack hand = g.getMainHandItem();
        // a bow (or nothing) in hand: someone set them up that way; leave them be
        if (!(hand.getItem() instanceof CrossbowItem) && !melee(hand)) {
            return;
        }
        ItemStack side = side(level, g);
        // a guard with only a melee weapon gets a crossbow, once
        if (side.isEmpty() && melee(hand) && !tag.getBoolean(ARMED)) {
            tag.putBoolean(ARMED, true);
            setSide(level, g, hand.copy());
            g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            return;
        }
        if (side.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        if (now - tag.getLong(SWAPPED) < 20) {
            return;
        }
        LivingEntity t = g.getTarget();
        boolean holdingBow = hand.getItem() instanceof CrossbowItem;
        // a mob going after a villager: run in with the melee weapon rather than shoot past (or into) them
        boolean rescue = t != null && t.isAlive() && !flies(t) && threatens(level, t);
        if (holdingBow && melee(side) && t != null && t.isAlive() && (rescue || close(g, t))) {
            swap(level, g, hand, side, now);
        } else if (!holdingBow && side.getItem() instanceof CrossbowItem
                && (t == null || !t.isAlive() || !rescue && far(g, t) || rescue && t.getY() - g.getY() > 2.5)) {
            swap(level, g, hand, side, now);
        }
    }

    private static void swap(ServerLevel level, Mob g, ItemStack hand, ItemStack side, long now) {
        setSide(level, g, hand.copy());
        g.setItemSlot(EquipmentSlot.MAINHAND, side.copy());
        g.getPersistentData().putLong(SWAPPED, now);
        level.playSound(null, g.getX(), g.getY(), g.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL,
                0.6f, 1.1f);
    }

    /** Close enough to reach, on about the same level, and not something that flies. */
    private static boolean close(Mob g, LivingEntity t) {
        double dy = t.getY() - g.getY();
        return g.distanceTo(t) < CLOSE && dy < 1.6 && dy > -2.5 && !flies(t);
    }

    /** Is {@code t} after a villager: targeting one, having just hit one, or right next to one? */
    private static boolean threatens(ServerLevel level, LivingEntity t) {
        if (t instanceof Mob m && m.getTarget() instanceof net.minecraft.world.entity.npc.AbstractVillager) {
            return true;
        }
        if (t.getLastHurtMob() instanceof net.minecraft.world.entity.npc.AbstractVillager
                && t.tickCount - t.getLastHurtMobTimestamp() < 100) {
            return true;
        }
        return !level.getEntitiesOfClass(net.minecraft.world.entity.npc.AbstractVillager.class,
                t.getBoundingBox().inflate(3, 2, 3), LivingEntity::isAlive).isEmpty();
    }

    private static boolean far(Mob g, LivingEntity t) {
        double dy = t.getY() - g.getY();
        return g.distanceTo(t) > FAR || dy > 2.5 || flies(t);
    }

    /** Phantoms, ghasts, vexes, blazes, bees, parrots and the like: no sword reaches them for long. */
    private static boolean flies(LivingEntity t) {
        return t instanceof net.minecraft.world.entity.FlyingMob
                || t instanceof net.minecraft.world.entity.monster.Vex
                || t instanceof net.minecraft.world.entity.monster.Blaze
                || t instanceof net.minecraft.world.entity.monster.breeze.Breeze
                || t instanceof net.minecraft.world.entity.animal.FlyingAnimal
                || t.isNoGravity();
    }

    /** A weapon for close fighting: a sword, axe, trident, mace or anything else that hits hard. */
    static boolean melee(ItemStack s) {
        return !s.isEmpty() && !(s.getItem() instanceof ProjectileWeaponItem) && !(s.getItem() instanceof ShieldItem)
                && !(s.getItem() instanceof ArmorItem) && Gifts.weapon(s);
    }

    private static ItemStack side(ServerLevel level, Mob g) {
        CompoundTag tag = g.getPersistentData();
        if (!tag.contains(SIDE)) {
            return ItemStack.EMPTY;
        }
        return ItemStack.parseOptional(level.registryAccess(), tag.getCompound(SIDE));
    }

    private static void setSide(ServerLevel level, Mob g, ItemStack s) {
        if (s.isEmpty()) {
            g.getPersistentData().remove(SIDE);
        } else {
            g.getPersistentData().put(SIDE, s.save(level.registryAccess()));
        }
    }

    /** A fallen guard drops the melee weapon they had at their belt (the crossbow they were given stays lost). */
    static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof Mob g) || !(g.level() instanceof ServerLevel level) || !GuardCompat.isGuard(g)) {
            return;
        }
        ItemStack side = side(level, g);
        g.getPersistentData().remove(SIDE);
        if (melee(side)) {
            e.getDrops().add(new ItemEntity(level, g.getX(), g.getY() + 0.5, g.getZ(), side));
        }
    }
}
