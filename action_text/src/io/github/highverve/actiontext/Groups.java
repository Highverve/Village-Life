package io.github.highverve.actiontext;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.Tags;

/** Works out which personality group a mob falls back to, so every mob in the pack has something to say. */
public final class Groups {
    private static final Map<EntityType<?>, String> CACHE = new HashMap<>();

    private Groups() {
    }

    static void clearCache() {
        synchronized (CACHE) {
            CACHE.clear();
        }
    }

    public static String id(Mob mob) {
        ResourceLocation rl = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        return rl.toString();
    }

    /** Primary group. Tamed pets are decided per entity; everything else is cached per type. */
    public static String primary(Mob mob) {
        String override = LineBank.INSTANCE.entityGroupOverride(id(mob));
        if (override != null) {
            return override;
        }
        if (mob instanceof TamableAnimal t && t.isTame()) {
            return "pet";
        }
        synchronized (CACHE) {
            return CACHE.computeIfAbsent(mob.getType(), k -> classify(mob));
        }
    }

    private static String classify(Mob mob) {
        EntityType<?> type = mob.getType();
        String path = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
        String ns = BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace();
        boolean enemy = mob instanceof Enemy;
        if (type.is(Tags.EntityTypes.BOSSES) || (enemy && mob.getMaxHealth() >= 150)) {
            return "boss";
        }
        if (mob instanceof AbstractVillager) {
            return "villager";
        }
        if (mob instanceof Raider || type.is(EntityTypeTags.ILLAGER)) {
            return "illager";
        }
        if (mob instanceof AbstractGolem) {
            return "golem";
        }
        if (ns.equals("ghosts") || path.matches(".*(ghost|spirit|wraith|specter|spectre|banshee|phantom|soul|haunt).*")) {
            return "ghost";
        }
        if (type.is(EntityTypeTags.UNDEAD)) {
            return "undead";
        }
        if (type.is(EntityTypeTags.ARTHROPOD)) {
            return "arthropod";
        }
        if (mob instanceof EnderMan || (enemy && path.contains("ender"))) {
            return "ender";
        }
        if (mob instanceof Slime) {
            return "slime";
        }
        if (mob instanceof AbstractFish) {
            return "fish";
        }
        if (mob instanceof WaterAnimal) {
            return enemy ? "aquatic_monster" : "aquatic";
        }
        if (enemy && type.is(EntityTypeTags.AQUATIC)) {
            return "aquatic_monster";
        }
        if (enemy) {
            return "monster";
        }
        if (mob instanceof FlyingAnimal || mob instanceof FlyingMob || mob instanceof AmbientCreature) {
            return "flyer";
        }
        if (mob instanceof NeutralMob && !(mob instanceof Animal)) {
            return "neutral";
        }
        if (mob instanceof Animal) {
            if (mob instanceof NeutralMob) {
                return "animal_large";
            }
            return mob.getBbWidth() < 0.75f ? "animal_small" : "animal_large";
        }
        return "creature";
    }

    /** Flavour group for the realm the mob is in, mixed into ambient lines. */
    public static String realm(Mob mob) {
        Level level = mob.level();
        String dim = level.dimension().location().toString();
        String ns = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace();
        if (dim.equals("minecraft:the_nether")) {
            return "realm_nether";
        }
        if (dim.equals("minecraft:the_end")) {
            return "realm_end";
        }
        if (dim.startsWith("aether:") || ns.equals("aether") || ns.equals("deep_aether")) {
            return "realm_aether";
        }
        if (dim.startsWith("undergarden:") || ns.equals("undergarden")) {
            return "realm_undergarden";
        }
        if (ns.equals("the_deep_void") || dim.startsWith("the_deep_void:")) {
            return "realm_deep_void";
        }
        return null;
    }
}
