package io.github.highverve.villagesrebuilt;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * Villagers look after themselves: a good night's sleep heals them, a badly hurt villager eats from what they carry,
 * and small wounds mend slowly over the day (vanilla villagers never heal at all).
 */
final class Healing {
    private Healing() {
    }

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 20 != 0 || !LifeSettings.get().villagersHeal) {
            return;
        }
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            ServerLevel level = p.serverLevel();
            for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(80),
                    v -> v.isAlive() && v.getHealth() < v.getMaxHealth())) {
                if (v.getPersistentData().getLong("villages_rebuilt:healed") == srv.getTickCount()) {
                    continue; // already handled this second (near two players)
                }
                v.getPersistentData().putLong("villages_rebuilt:healed", srv.getTickCount());
                if (v.isSleeping()) {
                    v.heal(1.0f); // a full night mends everything
                    continue;
                }
                boolean hurtRecently = v.getLastHurtByMobTimestamp() > 0 && v.tickCount - v.getLastHurtByMobTimestamp() < 600;
                if (v.getHealth() < v.getMaxHealth() * 0.5f && v.tickCount % 200 < 20 && eat(level, v)) {
                    continue;
                }
                if (!hurtRecently && !Illness.sick(v) && v.tickCount % 300 < 20) {
                    v.heal(1.0f);
                }
            }
        }
    }

    /** Eats one food item from the villager's own pockets (farmers carry bread, carrots, potatoes...). */
    private static boolean eat(ServerLevel level, Villager v) {
        SimpleContainer inv = v.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            FoodProperties food = s.get(DataComponents.FOOD);
            if (food == null || s.isEmpty()) {
                continue;
            }
            ItemStack one = s.split(1);
            inv.setChanged();
            v.heal(Math.max(2, food.nutrition()));
            v.playSound(SoundEvents.GENERIC_EAT, 1f, 1f);
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, one), v.getX(), v.getEyeY() - 0.2, v.getZ(),
                    6, 0.15, 0.1, 0.15, 0.05);
            return true;
        }
        return false;
    }
}
