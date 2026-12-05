package io.github.highverve.villagesrebuilt;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;

/** Who a child's parents are, and each parent's children, kept on the villagers themselves. */
final class Family {
    private static final String PARENTS = "villages_rebuilt:parents";
    private static final String CHILDREN = "villages_rebuilt:children";

    private Family() {
    }

    /** Vanilla breeding (player-fed or natural). */
    static void onBaby(BabyEntitySpawnEvent e) {
        if (e.getChild() instanceof Villager child && e.getParentA() instanceof Villager a
                && e.getParentB() instanceof Villager b && !child.level().isClientSide()) {
            Gender.give(child); // named now, so the family remembers the right name
            record(a, b, child);
        }
    }

    static void record(Mob a, Mob b, Mob child) {
        ListTag parents = new ListTag();
        parents.add(entry(a));
        parents.add(entry(b));
        child.getPersistentData().put(PARENTS, parents);
        for (Mob parent : new Mob[] {a, b}) {
            ListTag kids = parent.getPersistentData().getList(CHILDREN, Tag.TAG_COMPOUND);
            kids.add(entry(child));
            parent.getPersistentData().put(CHILDREN, kids);
        }
    }

    private static CompoundTag entry(Mob m) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", m.getUUID());
        t.putString("name", m.getName().getString());
        return t;
    }

    /** Current name if the villager is around (names can be given a moment after birth), else the remembered one. */
    private static String name(ServerLevel level, CompoundTag t) {
        UUID id = t.getUUID("id");
        Entity e = level.getEntity(id);
        if (e != null) {
            String n = e.getName().getString();
            t.putString("name", n);
            return n + (e.isAlive() ? "" : " (passed away)");
        }
        return t.getString("name");
    }

    static List<UUID> parentIds(Mob mob) {
        List<UUID> out = new ArrayList<>();
        for (Tag t : mob.getPersistentData().getList(PARENTS, Tag.TAG_COMPOUND)) {
            out.add(((CompoundTag) t).getUUID("id"));
        }
        return out;
    }

    static List<String> parents(Mob mob) {
        return names(mob, PARENTS);
    }

    static List<String> children(Mob mob) {
        return names(mob, CHILDREN);
    }

    private static List<String> names(Mob mob, String key) {
        List<String> out = new ArrayList<>();
        if (!(mob.level() instanceof ServerLevel level)) {
            return out;
        }
        for (Tag t : mob.getPersistentData().getList(key, Tag.TAG_COMPOUND)) {
            String n = name(level, (CompoundTag) t);
            if (!n.isBlank()) {
                out.add(n);
            }
        }
        return out;
    }

    /** For the AI: "Your parents are A and B." / "Your children: C, D." */
    static String status(Mob mob) {
        List<String> parts = new ArrayList<>();
        List<String> p = parents(mob);
        if (p.size() == 2) {
            parts.add("Your parents are " + p.get(0) + " and " + p.get(1) + ".");
        }
        List<String> c = children(mob);
        if (!c.isEmpty()) {
            parts.add("Your " + (c.size() == 1 ? "child is " : "children are ") + String.join(", ", c) + ".");
        }
        return String.join(" ", parts);
    }
}
