package io.github.highverve.villagesrebuilt;

import io.github.highverve.villagesrebuilt.ui.Net;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * Targets: extra mobs a village's guards and golems kill on sight inside the village (monsters, or a nuisance like
 * pigs), set on the Threats page by the Marshal, an Advisor or the Elder, or by a vote. Their loot goes to the
 * supplies. The village's own livestock, tame, named and leashed animals are spared. Each village keeps a note of the
 * kinds of mob it's seen (what a vote may be called on), and now and then one of the world's own villages takes
 * against its most numerous animal as a pest.
 */
final class Targets {
    private Targets() {
    }

    static final int SLOTS = 9;

    static final class Book {
        /** What the guards kill on sight (entity type ids). */
        List<String> types = new ArrayList<>();
        /** Every kind of mob seen in the village, and the day it was last seen. */
        Map<String, Long> seen = new HashMap<>();
        /** The most of each kind of animal seen at once. */
        Map<String, Integer> most = new HashMap<>();
        int scans;
        boolean pestRolled;
        /** The animal this village counts a pest (it took against it on its own), or "". */
        String pest = "";
    }

    private static final Random RNG = new Random();

    static Book of(String vk) {
        return LifeState.data.targets.computeIfAbsent(vk, k -> new Book());
    }

    static Book of(ServerLevel level, BlockPos bell) {
        return of(Builds.vkey(level, Crimes.main(level, bell)));
    }

    static String id(EntityType<?> t) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
    }

    static String name(String id) {
        return EntityType.byString(id).map(t -> t.getDescription().getString()).orElse(id);
    }

    /** "Pigs", "Sheep", "Zombies". */
    static String plural(String id) {
        String n = name(id);
        String l = n.toLowerCase(java.util.Locale.ROOT);
        if (l.endsWith("sheep") || l.endsWith("fish") || l.endsWith("s") || l.endsWith("deer") || l.endsWith("folk")) {
            return n;
        }
        if (l.endsWith("man")) {
            return n.substring(0, n.length() - 3) + "men";
        }
        return l.endsWith("y") && !l.matches(".*[aeiou]y") ? n.substring(0, n.length() - 1) + "ies" : n + "s";
    }

    /** How far the village's guards keep watch: inside the palisade, or the village's reach. */
    static int bounds(ServerLevel level, BlockPos main) {
        Settlements.Settlement s = Settlements.wall(level, main);
        if (s != null && s.wallR > 0) {
            return s.wallR + 4;
        }
        Settlements.Settlement own = Settlements.ofBell(level, main);
        return own != null ? own.radius : LifeSettings.get().villageRadius;
    }

    /** Spared: the village's own livestock, tame, named, leashed or ridden animals, and prisoners. */
    static boolean spared(Mob m) {
        return Livestock.village(m) || m.hasCustomName() || m.isLeashed()
                || m instanceof OwnableEntity o && o.getOwnerUUID() != null
                || m instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h && h.isTamed()
                || m.isVehicle() || Jails.prisoner(m);
    }

    /** One the village wants dead: its kind on the list, and not spared. */
    static boolean targeted(ServerLevel level, Mob m) {
        if (LifeState.data.targets.isEmpty() || spared(m)) {
            return false;
        }
        BlockPos bell = Crimes.bell(level, m.blockPosition(), 96);
        if (bell == null) {
            return false;
        }
        Book b = LifeState.data.targets.get(Builds.vkey(level, Crimes.main(level, bell)));
        return b != null && b.types.contains(id(m.getType()));
    }

    private static boolean ours(Mob m) {
        return m instanceof net.minecraft.world.entity.npc.AbstractVillager || GuardCompat.isGuard(m) || m instanceof IronGolem;
    }

    // ---------------------------------------------------------------- the tick

    static void tick(MinecraftServer srv) {
        int t = srv.getTickCount();
        if (t % 20 != 11) {
            return;
        }
        boolean scan = t % 200 == 11;
        Set<String> done = new HashSet<>();
        for (ServerLevel level : srv.getAllLevels()) {
            for (ServerPlayer p : level.players()) {
                BlockPos bell = Crimes.bell(level, p.blockPosition(), 96);
                if (bell == null) {
                    continue;
                }
                BlockPos main = Crimes.main(level, bell);
                String vk = Builds.vkey(level, main);
                if (!done.add(vk) || !level.hasChunkAt(main)) {
                    continue;
                }
                int r = bounds(level, main);
                if (scan) {
                    scan(level, main, of(vk), r);
                }
                Book b = LifeState.data.targets.get(vk);
                if (b != null && !b.types.isEmpty()) {
                    hunt(level, main, b, r);
                }
            }
        }
    }

    /** Every ten seconds: what kinds of mob are about, and (once) whether the village takes against one as a pest. */
    private static void scan(ServerLevel level, BlockPos main, Book b, int r) {
        long day = level.getDayTime() / 24000L;
        Map<String, Integer> animals = new HashMap<>();
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(main).inflate(r, 32, r),
                m -> m.isAlive() && !ours(m) && !spared(m) && m.distanceToSqr(main.getX(), m.getY(), main.getZ()) < (double) r * r)) {
            String id = id(m.getType());
            b.seen.put(id, day);
            if (!(m instanceof Enemy) && m.getType().getCategory() != MobCategory.MONSTER) {
                animals.merge(id, 1, Integer::sum);
            }
        }
        for (var en : animals.entrySet()) {
            b.most.merge(en.getKey(), en.getValue(), Math::max);
        }
        b.scans++;
        if (!b.pestRolled && b.scans >= 6) {
            b.pestRolled = true;
            String top = null;
            int n = 3;
            for (var en : b.most.entrySet()) {
                if (en.getValue() > n) {
                    top = en.getKey();
                    n = en.getValue();
                }
            }
            // uncommonly, one of the world's own villages counts its commonest animal a nuisance
            if (top != null && Settlements.ofBell(level, main) == null && RNG.nextInt(100) < LifeSettings.get().pestChance
                    && b.types.size() < SLOTS && !b.types.contains(top)) {
                b.types.add(top);
                b.pest = top;
                VillagesRebuilt.LOG.info("[villages_rebuilt] {} counts its {} a pest: the guards will cull them",
                        Standing.placeName(level, main), plural(top));
            }
        }
        LifeState.save();
    }

    /**
     * How pressing a mob is, lowest first: 1 a monster (made to be fought; not creepers or the easily-angered), 2 one
     * going for the village's own, 3 one on the targets list; 0 none of these.
     */
    private static int rank(Mob m, Book b) {
        if (ours(m) || spared(m)) {
            return 0;
        }
        if (m instanceof Enemy && !(m instanceof NeutralMob) && !(m instanceof net.minecraft.world.entity.monster.Creeper)) {
            return 1;
        }
        if (m.getTarget() instanceof Mob t && t.isAlive() && ours(t)) {
            return 2;
        }
        return b.types.contains(id(m.getType())) ? 3 : 0;
    }

    /**
     * Every second, while a target's about: guards and golems with nothing to fight go for the most pressing mob they
     * can see (monsters, then anything attacking the village's own, then targets, nearest first), and one busy with a
     * mere target breaks off for something worse.
     */
    private static void hunt(ServerLevel level, BlockPos main, Book b, int r) {
        AABB box = new AABB(main).inflate(r, 32, r);
        List<Mob> near = level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive()
                && m.distanceToSqr(main.getX(), m.getY(), main.getZ()) < (double) r * r);
        Map<Mob, Integer> prey = new HashMap<>();
        boolean listed = false;
        for (Mob m : near) {
            int k = rank(m, b);
            if (k > 0) {
                prey.put(m, k);
                listed |= k == 3 || b.types.contains(id(m.getType()));
            }
        }
        if (!listed) {
            return; // nothing on the list about: the guards fight as they always do
        }
        for (Mob g : near) {
            if (g.isSleeping() || !(GuardCompat.isGuard(g) || g instanceof IronGolem)) {
                continue;
            }
            LivingEntity cur = g.getTarget();
            int now = 4;
            if (cur != null && cur.isAlive()) {
                if (!(cur instanceof Mob cm) || prey.getOrDefault(cm, 0) != 3) {
                    continue; // fighting something that matters (or a player): leave them to it
                }
                now = 3;
            }
            Mob best = null;
            int bestK = now;
            double bestD = 0, reach = g instanceof IronGolem ? 16 : 24;
            for (var en : prey.entrySet()) {
                Mob m = en.getKey();
                int k = en.getValue();
                double d = m.distanceToSqr(g);
                if (m == g || m == cur || d >= reach * reach || k > bestK || k == bestK && best != null && d >= bestD
                        || k == now) {
                    continue;
                }
                if (g.hasLineOfSight(m)) {
                    best = m;
                    bestK = k;
                    bestD = d;
                }
            }
            if (best != null) {
                g.setTarget(best);
            }
        }
    }

    /** A target the guards or golems killed: its loot goes to the supplies. */
    static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof Mob m) || !(m.level() instanceof ServerLevel level)
                || !(e.getSource().getEntity() instanceof Mob by) || !(GuardCompat.isGuard(by) || by instanceof IronGolem)
                || m.getPersistentData().contains(Jails.EXECUTED) || !targeted(level, m)) {
            return;
        }
        BlockPos main = Crimes.main(level, Crimes.bell(level, m.blockPosition(), 96));
        Storehouse.Box box = Storehouse.box(level, main, Storehouse.SUPPLIES);
        List<net.minecraft.world.entity.item.ItemEntity> left = new ArrayList<>();
        for (net.minecraft.world.entity.item.ItemEntity it : e.getDrops()) {
            ItemStack rest = box.addItem(it.getItem().copy());
            if (!rest.isEmpty()) {
                it.setItem(rest);
                left.add(it);
            }
        }
        e.getDrops().clear();
        e.getDrops().addAll(left);
    }

    // ---------------------------------------------------------------- the Targets page

    /** Who's editing the targets, where; {@code vote}: putting them to the village's vote rather than setting them. */
    private record Edit(String dim, BlockPos main, boolean vote) {
    }

    private static final Map<UUID, Edit> EDITING = new HashMap<>();

    static void init() {
        Net.on("targetsave", (p, choice, text, t) -> saved(p, choice));
        Net.on("targetvote", (p, choice, text, t) -> proposed(p, choice));
    }

    /** Spawn egg item id -> the entity type it hatches, and back; built once from the item registry. */
    private static Map<String, String> eggType, typeEgg;

    /**
     * Every spawn egg in the game, modded ones too: real spawn eggs by what they hatch, and any other "x_spawn_egg"
     * item matched to an "x" mob of the same mod. Eggs that can't be tied to a mob are left out.
     */
    static synchronized Map<String, String> eggs() {
        if (eggType == null) {
            Map<String, String> et = new java.util.LinkedHashMap<>(), te = new HashMap<>();
            for (Item it : BuiltInRegistries.ITEM) {
                ResourceLocation key = BuiltInRegistries.ITEM.getKey(it);
                String path = key.getPath(), type = "";
                if (it instanceof SpawnEggItem s) {
                    try {
                        EntityType<?> t = s.getType(new ItemStack(it));
                        type = t == null ? "" : id(t);
                    } catch (RuntimeException ex) {
                        type = "";
                    }
                }
                if (type.isEmpty() && (path.endsWith("_spawn_egg") || path.startsWith("spawn_egg_"))) {
                    String mob = path.endsWith("_spawn_egg") ? path.substring(0, path.length() - 10) : path.substring(10);
                    ResourceLocation guess = ResourceLocation.fromNamespaceAndPath(key.getNamespace(), mob);
                    if (BuiltInRegistries.ENTITY_TYPE.containsKey(guess)) {
                        type = guess.toString();
                    }
                }
                if (!type.isEmpty()) {
                    et.put(key.toString(), type);
                    te.putIfAbsent(type, key.toString());
                }
            }
            eggType = et;
            typeEgg = te;
        }
        return eggType;
    }

    /** The spawn egg for a kind of mob, or "". */
    static String egg(String type) {
        eggs();
        return typeEgg.getOrDefault(type, "");
    }

    /** Threats → Targets: the nine slots, and every spawn egg in the game to drag onto them. */
    static void open(ServerPlayer p, ServerLevel level, BlockPos bell) {
        open(p, level, bell, false);
    }

    /** Call a Vote → Change the Targets: the same screen, set as you'd have them, then put to the vote. */
    static void open(ServerPlayer p, ServerLevel level, BlockPos bell, boolean vote) {
        BlockPos main = Crimes.main(level, bell);
        EDITING.put(p.getUUID(), new Edit(level.dimension().location().toString(), main, vote));
        Book b = of(Builds.vkey(level, main));
        List<String> data = new ArrayList<>(), none = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) {
            data.add(i < b.types.size() ? egg(b.types.get(i)) : "");
            none.add("");
        }
        List<String> eggs = new ArrayList<>();
        for (String e : eggs().keySet()) {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(e));
            if (it.isEnabled(level.enabledFeatures())) {
                eggs.add(e);
            }
        }
        eggs.sort((a, c) -> name(typeOfEgg(a)).compareToIgnoreCase(name(typeOfEgg(c))));
        // selected = 1: read-only, for anyone who can't set the targets
        Net.edit(p, new Net.Profiles(Standing.placeName(level, main) + (vote ? ": Targets, for a Vote" : ": Targets"),
                vote ? 2 : Roles.can(level, main, p, Roles.MARSHAL) ? 0 : 1, data, none, eggs, List.of()));
    }

    private static String typeOfEgg(String egg) {
        return egg == null ? "" : eggs().getOrDefault(egg, "");
    }

    /** The kinds of mob a saved Targets screen holds, in order, at most nine. */
    private static List<String> typesOf(String choice) {
        List<String> types = new ArrayList<>();
        for (String egg : choice.split("\n", -1)) {
            String t = egg.isEmpty() ? "" : typeOfEgg(egg);
            if (!t.isEmpty() && !types.contains(t) && types.size() < SLOTS) {
                types.add(t);
            }
        }
        return types;
    }

    private static void proposed(ServerPlayer p, String choice) {
        Edit e = EDITING.get(p.getUUID());
        ServerLevel level = p.serverLevel();
        if (e == null || !e.vote() || !e.dim().equals(level.dimension().location().toString())) {
            return;
        }
        Votes.proposeTargets(level, e.main(), p, String.join(",", typesOf(choice)));
    }

    private static void saved(ServerPlayer p, String choice) {
        Edit e = EDITING.get(p.getUUID());
        ServerLevel level = p.serverLevel();
        if (e == null || e.vote() || !e.dim().equals(level.dimension().location().toString())) {
            return;
        }
        if (!Roles.can(level, e.main(), p, Roles.MARSHAL)) {
            Works.say(p, "Only the Marshal, an Advisor or the Elder may set the village's targets.", ChatFormatting.RED);
            return;
        }
        List<String> types = typesOf(choice);
        Book b = of(Builds.vkey(level, e.main()));
        b.types = types;
        if (!types.contains(b.pest)) {
            b.pest = "";
        }
        LifeState.save();
        Works.say(p, types.isEmpty() ? "No targets: the guards only fight what attacks." : "Targets saved: the guards will kill "
                + Msg.g(String.join(", ", types.stream().map(Targets::plural).toList())) + " on sight.", ChatFormatting.GOLD);
    }

    // ---------------------------------------------------------------- votes

    private static int killsBy(ServerLevel level, BlockPos main, String type) {
        return Threats.killsBy(level, main, type);
    }

    /** How much the village wants this kind targeted (add) or let be (remove), as votes weigh it. */
    static int voteNeed(ServerLevel level, BlockPos bell, String type, boolean add) {
        BlockPos main = Crimes.main(level, bell);
        Book b = of(Builds.vkey(level, main));
        int kills = killsBy(level, main, type);
        boolean monster = EntityType.byString(type).map(t -> t.getCategory() == MobCategory.MONSTER).orElse(false);
        long ago = level.getDayTime() / 24000L - b.seen.getOrDefault(type, -100L);
        if (add) {
            if (b.types.contains(type) || b.types.size() >= SLOTS) {
                return -60;
            }
            return addNeed(level, main, b, type);
        }
        if (!b.types.contains(type)) {
            return -60;
        }
        return (ago >= 7 ? 20 : -10) - Math.min(30, kills * 10) - (type.equals(b.pest) ? 10 : 0);
    }

    private static int addNeed(ServerLevel level, BlockPos main, Book b, String type) {
        int kills = killsBy(level, main, type);
        boolean monster = EntityType.byString(type).map(t -> t.getCategory() == MobCategory.MONSTER).orElse(false);
        long ago = level.getDayTime() / 24000L - b.seen.getOrDefault(type, -100L);
        return -15 + Math.min(45, kills * 15) + (monster ? 15 : 0) + (type.equals(b.pest) ? 10 : 0) + (ago <= 1 ? 5 : 0);
    }

    /** Uncommonly a villager wants a kind seen here targeted (most of all a killer), or an old one dropped. */
    static Votes.Item suggestion(ServerLevel level, BlockPos bell) {
        BlockPos main = Crimes.main(level, bell);
        Book b = of(Builds.vkey(level, main));
        long day = level.getDayTime() / 24000L;
        String best = null;
        boolean add = true;
        int top = -5;
        for (var en : b.seen.entrySet()) {
            if (day - en.getValue() > 7) {
                continue;
            }
            int n = voteNeed(level, bell, en.getKey(), true);
            if (n > top) {
                top = n;
                best = en.getKey();
            }
        }
        for (String t : b.types) {
            int n = voteNeed(level, bell, t, false);
            if (n > top) {
                top = n;
                best = t;
                add = false;
            }
        }
        return best == null ? null : item(best, add);
    }

    static Votes.Item item(String type, boolean add) {
        return Votes.item(add ? "target" : "untarget", type, "", plural(type),
                (add ? "Target " : "Stop targeting ") + plural(type));
    }

    /** The kinds a vote could add (seen here lately, not yet targeted), and the ones it could take off. */
    static List<Votes.Item> voteOptions(ServerLevel level, BlockPos bell) {
        Book b = of(level, bell);
        long day = level.getDayTime() / 24000L;
        List<Votes.Item> out = new ArrayList<>();
        List<String> seen = new ArrayList<>(b.seen.keySet());
        seen.sort(String::compareTo);
        for (String t : seen) {
            if (day - b.seen.get(t) <= 30 && !b.types.contains(t) && b.types.size() < SLOTS) {
                out.add(item(t, true));
            }
        }
        for (String t : b.types) {
            out.add(item(t, false));
        }
        return out;
    }

    /** The village's targets now. */
    static List<String> current(ServerLevel level, BlockPos bell) {
        return new ArrayList<>(of(level, bell).types);
    }

    /** A whole new list of targets ("a,b,c" type ids), as a vote proposes it. */
    static List<String> listOf(String arg) {
        List<String> out = new ArrayList<>();
        for (String t : arg == null ? new String[0] : arg.split(",")) {
            if (!t.isBlank() && !out.contains(t) && out.size() < SLOTS) {
                out.add(t.trim());
            }
        }
        return out;
    }

    /** "Set the targets: zombies, skeletons", or clear them, for a vote's item. */
    static String listLabel(String arg) {
        List<String> l = listOf(arg);
        return l.isEmpty() ? "Clear the targets" : "Set the targets: " + String.join(", ", l.stream().map(Targets::plural).toList());
    }

    /** How much the village wants the targets set this way: each kind added or dropped, on average (-60 if no change). */
    static int listNeed(ServerLevel level, BlockPos bell, String arg) {
        BlockPos main = Crimes.main(level, bell);
        Book b = of(Builds.vkey(level, main));
        List<String> want = listOf(arg);
        int sum = 0, n = 0;
        for (String t : want) {
            if (!b.types.contains(t)) {
                sum += addNeed(level, main, b, t);
                n++;
            }
        }
        for (String t : b.types) {
            if (!want.contains(t)) {
                sum += voteNeed(level, bell, t, false);
                n++;
            }
        }
        return n == 0 ? -60 : sum / n;
    }

    /** A vote on the whole list passed. */
    static void applyList(ServerLevel level, BlockPos bell, String arg) {
        Book b = of(level, bell);
        b.types = listOf(arg);
        if (!b.types.contains(b.pest)) {
            b.pest = "";
        }
        LifeState.save();
    }

    /** A target vote passed. */
    static void apply(ServerLevel level, BlockPos bell, String type, boolean add) {
        Book b = of(level, bell);
        if (add && !b.types.contains(type) && b.types.size() < SLOTS) {
            b.types.add(type);
        } else if (!add) {
            b.types.remove(type);
            if (type.equals(b.pest)) {
                b.pest = "";
            }
        }
        LifeState.save();
    }

    // ---------------------------------------------------------------- what villagers know

    static String status(Mob mob, net.minecraft.world.entity.player.Player p) {
        if (!(mob.level() instanceof ServerLevel level) || !(ours(mob))) {
            return "";
        }
        BlockPos bell = Crimes.bell(level, mob.blockPosition(), 96);
        Book b = bell == null ? null : LifeState.data.targets.get(Builds.vkey(level, Crimes.main(level, bell)));
        if (b == null || b.types.isEmpty()) {
            return "";
        }
        String s = "The village's guards kill these on sight: " + String.join(", ", b.types.stream().map(Targets::plural).toList()) + ".";
        if (!b.pest.isEmpty() && b.types.contains(b.pest)) {
            s += " The " + plural(b.pest).toLowerCase(java.util.Locale.ROOT) + " are a nuisance here, pests: too many of them,"
                    + " trampling the crops and fouling the paths, so the guards cull them. If asked why, say they're pests.";
        }
        return s;
    }
}
