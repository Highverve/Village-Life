package io.github.highverve.villagesrebuilt;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/**
 * A store opened with a stolen key. A guard who sees it acts at once; a villager who sees it runs for one; otherwise a
 * guard comes to look at the bell a little later. Caught, the thief owes the Burglary fine and what they took: the
 * guard takes the stolen goods back out of their pack when they yield, and what's gone is added to the fine.
 */
final class Heists {
    private Heists() {
    }

    private static final int WATCH = 0, RUNNER = 1, WAIT_ALERT = 2, INSPECT = 3;

    private static final class Heist {
        UUID player;
        ServerLevel level;
        BlockPos main, at;
        String kind;
        Container box;
        Map<String, Integer> before;
        Map<String, Integer> stolen = new HashMap<>();
        long start, closedAt = -1, due;
        int phase = WATCH;
        Mob runner, guard;
        boolean caught;
    }

    private static final Map<UUID, Heist> HEISTS = new ConcurrentHashMap<>();

    static void clear() {
        HEISTS.clear();
    }

    /** Item id → count. */
    static Map<String, Integer> count(Container c) {
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty()) {
                out.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
            }
        }
        return out;
    }

    /** The theft has begun: the player opened a store with a key. */
    static void begin(ServerLevel level, ServerPlayer p, BlockPos main, String kind, Container box, Map<String, Integer> before) {
        if (Crimes.exempt(p)) {
            return;
        }
        Heist h = new Heist();
        h.player = p.getUUID();
        h.level = level;
        h.main = main;
        h.at = box instanceof Storehouse.Box b ? b.bell : main;
        h.kind = kind;
        h.box = box;
        h.before = new HashMap<>(before);
        h.start = level.getGameTime();
        HEISTS.put(p.getUUID(), h);
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} opened the {} at {} with a key", p.getName().getString(),
                Keys.storeName(kind), main.toShortString());
    }

    /** What's been taken so far. */
    private static void tally(Heist h) {
        if (h.box instanceof Keys.TreasuryBox tb) {
            int n = tb.settledTaken >= 0 ? tb.settledTaken : tb.taken();
            h.stolen = n > 0 ? new HashMap<>(Map.of("minecraft:emerald", n)) : new HashMap<>();
            return;
        }
        Map<String, Integer> now = count(h.box);
        Map<String, Integer> out = new HashMap<>();
        for (var en : h.before.entrySet()) {
            int gone = en.getValue() - now.getOrDefault(en.getKey(), 0);
            if (gone > 0) {
                out.put(en.getKey(), gone);
            }
        }
        h.stolen = out;
    }

    private static boolean open(ServerPlayer p, Heist h) {
        return p.containerMenu instanceof ChestMenu cm && cm.getContainer() == h.box;
    }

    static void onClose(PlayerContainerEvent.Close e) {
        Heist h = HEISTS.get(e.getEntity().getUUID());
        if (h != null && h.closedAt < 0 && e.getContainer() instanceof ChestMenu cm && cm.getContainer() == h.box) {
            closed(h);
        }
    }

    private static void closed(Heist h) {
        tally(h);
        h.closedAt = h.level.getGameTime();
        if (h.caught) {
            owe(h);
        }
    }

    // ---------------------------------------------------------------- watching

    static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 10 != 0 || HEISTS.isEmpty()) {
            return;
        }
        for (Iterator<Heist> it = HEISTS.values().iterator(); it.hasNext(); ) {
            Heist h = it.next();
            ServerPlayer p = srv.getPlayerList().getPlayer(h.player);
            if (p == null || !p.isAlive() || p.level() != h.level) {
                if (h.closedAt < 0) {
                    closed(h);
                }
                it.remove();
                continue;
            }
            if (h.closedAt < 0) {
                if (open(p, h)) {
                    tally(h);
                } else {
                    closed(h);
                }
            }
            if (step(p, h)) {
                it.remove();
            }
        }
    }

    /** One look at the theft; true when it's over. */
    private static boolean step(ServerPlayer p, Heist h) {
        ServerLevel level = h.level;
        long now = level.getGameTime();
        if (h.caught) {
            if (h.closedAt >= 0) {
                return true; // the haul is on the record
            }
            owe(h);
            return false;
        }
        switch (h.phase) {
            case WATCH -> {
                Mob g = seen(level, p, 24, true);
                if (g != null) {
                    caught(p, h, g, "saw you");
                    return h.closedAt >= 0;
                }
                Mob v = seen(level, p, 16, false);
                if (v != null) {
                    Mob guard = nearestGuard(level, h.main, v);
                    h.phase = RUNNER;
                    h.runner = v;
                    h.guard = guard;
                    h.due = now + 100 + level.getRandom().nextInt(101);
                    v.playSound(SoundEvents.VILLAGER_NO, 1f, 1.3f);
                    Works.say(p, v.getName().getString() + " saw you! They're running for the guards.", ChatFormatting.RED);
                    VillagesRebuiltApi.fire(v, p, "burglary_seen", Keys.storeName(h.kind));
                    return false;
                }
                if (h.closedAt >= 0 && now - h.closedAt > 60) {
                    h.phase = WAIT_ALERT;
                    h.due = h.start + 300 + level.getRandom().nextInt(301);
                }
                return false;
            }
            case RUNNER -> {
                if (h.guard == null || !h.guard.isAlive()) {
                    h.guard = nearestGuard(level, h.main, h.runner);
                }
                if (h.runner != null && h.runner.isAlive() && h.guard != null) {
                    h.runner.getNavigation().moveTo(h.guard, 0.75);
                }
                if (now >= h.due) {
                    if (h.guard == null) {
                        // no guard to fetch: still a crime the village knows about
                        caught(p, h, h.runner != null && h.runner.isAlive() ? h.runner : null, "were told");
                    } else {
                        h.guard.getNavigation().moveTo(p, 1.1);
                        caught(p, h, h.guard, "were told");
                    }
                    return h.closedAt >= 0;
                }
                return false;
            }
            case WAIT_ALERT -> {
                if (now < h.due) {
                    // still in sight of someone who happens by?
                    Mob g = seen(level, p, 16, true);
                    if (g != null && open(p, h)) {
                        caught(p, h, g, "saw you");
                    }
                    return false;
                }
                h.guard = nearestGuard(level, h.main, null);
                if (h.guard == null) {
                    log(p, h, "got away (no guard)");
                    return true;
                }
                h.phase = INSPECT;
                h.due = now + 1200;
                if (p.distanceToSqr(h.at.getCenter()) < 48 * 48) {
                    Works.say(p, "A guard is heading for the bell to see what's amiss.", ChatFormatting.GOLD);
                }
                VillagesRebuiltApi.fire(h.guard, p, "burglary_inspect", Keys.storeName(h.kind));
                return false;
            }
            case INSPECT -> {
                Mob g = h.guard;
                if (g == null || !g.isAlive()) {
                    log(p, h, "got away");
                    return true;
                }
                g.getNavigation().moveTo(h.at.getX() + 0.5, h.at.getY(), h.at.getZ() + 0.5, 0.9);
                boolean there = g.distanceToSqr(h.at.getCenter()) < 5 * 5;
                if (there || now >= h.due) {
                    boolean near = p.distanceToSqr(g) < 16 * 16 && g.hasLineOfSight(p);
                    if (open(p, h) || near) {
                        caught(p, h, g, "found you");
                        return h.closedAt >= 0;
                    }
                    if (there) {
                        g.getNavigation().stop();
                        log(p, h, "got away (the guard found nothing)");
                        return true;
                    }
                    log(p, h, "got away (the guard never got there)");
                    return true;
                }
                return false;
            }
            default -> {
                return true;
            }
        }
    }

    private static void log(Player p, Heist h, String how) {
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} {} with {} from the {}", p.getName().getString(), how, h.stolen,
                Keys.storeName(h.kind));
    }

    /** An awake guard (or villager) within {@code r} who can see the player. */
    private static Mob seen(ServerLevel level, ServerPlayer p, int r, boolean guard) {
        Mob best = null;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r, 8, r), m -> m.isAlive()
                && !m.isSleeping() && (guard ? GuardCompat.isGuard(m) : m instanceof Villager v && !v.isBaby())
                && m.hasLineOfSight(p))) {
            if (best == null || m.distanceToSqr(p) < best.distanceToSqr(p)) {
                best = m;
            }
        }
        return best;
    }

    private static Mob nearestGuard(ServerLevel level, BlockPos main, Mob near) {
        Mob best = null;
        var from = near != null ? near.position() : main.getCenter();
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(main).inflate(80, 32, 80),
                m -> m.isAlive() && GuardCompat.isGuard(m))) {
            if (best == null || m.distanceToSqr(from) < best.distanceToSqr(from)) {
                best = m;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- caught

    private static void caught(ServerPlayer p, Heist h, Mob by, String how) {
        ServerLevel level = h.level;
        long now = level.getGameTime();
        h.caught = true;
        LifeSettings cfg = LifeSettings.get();
        int law = Laws.of(level, h.main).burglary;
        String store = Keys.storeName(h.kind);
        Crimes.add(level, h.main, p, cfg.burglaryFine, "burglary", false, false);
        LifeState.Crime c = Crimes.rec(level, Crimes.anchor(level, h.main, 96, p.getUUID(), true), p.getUUID(), true);
        for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(h.main).inflate(48), v -> v.isAlive())) {
            Regard.adjust(v, p, -cfg.burglaryRegard);
        }
        if (law >= 1 && c != null) {
            c.lastViolence = now; // an active threat: guards and golems may attack
            for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(h.main).inflate(64, 24, 64),
                    m -> m.isAlive() && (m instanceof Villager || GuardCompat.isGuard(m)))) {
                Regard.grudge(m, p.getUUID(), true); // until the fine is paid
            }
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32),
                    m -> m.isAlive() && (GuardCompat.isGuard(m) || m instanceof IronGolem))) {
                m.setTarget(p);
            }
        }
        if (law >= 2 && c != null) {
            c.banishedUntil = Math.max(c.banishedUntil, now + 24000);
        }
        LifeState.save();
        Rumors.add(level, h.main, p, "robbed the stores of");
        if (open(p, h)) {
            p.closeContainer(); // also records the haul
        }
        if (h.closedAt >= 0) {
            owe(h);
        }
        String who = by == null ? "The village" : by.getName().getString();
        int fine = Crimes.owed(level, h.main, p);
        Works.say(p, who + (how.equals("were told") ? " knows" : " caught you") + " you robbed the " + store + "! "
                + (law >= 1 ? "Yield (sneak or raise a shield) and the guard takes back what you stole; " : "Hand back what you took to a guard (sneak and use them); ")
                + "you owe " + fine + " emeralds" + (law >= 2 ? ", and you're banished for a day." : "."), ChatFormatting.RED);
        if (by != null) {
            by.playSound(SoundEvents.VILLAGER_NO, 1f, 0.8f);
            VillagesRebuiltApi.fire(by, p, "burglary_caught", store + "|" + (Gifts.weapon(p.getMainHandItem())
                    || Gifts.weapon(p.getOffhandItem()) ? "armed" : "unarmed"));
        }
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} was caught robbing the {} at {} ({}; law {})", p.getName().getString(), store,
                h.main.toShortString(), how, law);
    }

    // ---------------------------------------------------------------- what's owed back

    private static String key(ServerLevel level, BlockPos main, UUID p, String kind) {
        return Builds.vkey(level, main) + "|" + p + "#" + kind;
    }

    private static Map<String, LifeState.Loot> loot() {
        if (LifeState.data.loot == null) {
            LifeState.data.loot = new HashMap<>();
        }
        return LifeState.data.loot;
    }

    /** Puts what this theft took on the record (adding to any earlier haul from the same store). */
    private static void owe(Heist h) {
        if (h.stolen.isEmpty()) {
            return;
        }
        String k = key(h.level, h.main, h.player, h.kind) + "@" + h.start;
        LifeState.Loot l = new LifeState.Loot();
        l.kind = h.kind;
        l.x = h.at.getX();
        l.y = h.at.getY();
        l.z = h.at.getZ();
        l.items = new HashMap<>(h.stolen);
        loot().put(k, l);
        LifeState.save();
    }

    private static List<Map.Entry<String, LifeState.Loot>> owing(ServerLevel level, BlockPos main, UUID p) {
        String prefix = Builds.vkey(level, main) + "|" + p + "#";
        return loot().entrySet().stream().filter(en -> en.getKey().startsWith(prefix)).toList();
    }

    /** Has stolen goods to give back to this village. */
    static boolean owes(ServerLevel level, BlockPos near, Player p) {
        BlockPos bell = Crimes.bell(level, near, 96);
        return bell != null && !owing(level, Crimes.main(level, bell), p.getUUID()).isEmpty();
    }

    /** A rough price for goods that can't be given back. */
    static int value(Item item, int n) {
        if (item == Items.EMERALD) {
            return n;
        }
        if (item == Items.EMERALD_BLOCK) {
            return 9 * n;
        }
        if (item == Items.DIAMOND) {
            return 3 * n;
        }
        if (item == Items.DIAMOND_BLOCK) {
            return 27 * n;
        }
        if (item == Items.GOLD_INGOT || item == Items.IRON_INGOT) {
            return Math.max(1, n / 2);
        }
        ItemStack s = new ItemStack(item);
        int rarity = s.getRarity().ordinal();
        if (s.getMaxStackSize() == 1) {
            return n * (3 + rarity * 3);
        }
        return Math.max(1, (n + 15) / 16) + rarity * n;
    }

    /** The guard takes the stolen goods back from the player; what's gone is added to the fine. True if anything was owed. */
    static boolean seize(ServerLevel level, ServerPlayer p, Mob guard) {
        BlockPos bell = Crimes.bell(level, guard.blockPosition(), 96);
        if (bell == null) {
            return false;
        }
        BlockPos main = Crimes.main(level, bell);
        var owed = owing(level, main, p.getUUID());
        if (owed.isEmpty()) {
            return false;
        }
        int back = 0, missing = 0;
        for (var en : owed) {
            LifeState.Loot l = en.getValue();
            BlockPos at = new BlockPos(l.x, l.y, l.z);
            Storehouse.Box box = l.kind.equals(Keys.TREASURY) ? null : Storehouse.box(level, at, l.kind);
            for (var it : l.items.entrySet()) {
                Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(it.getKey())).orElse(null);
                if (item == null) {
                    continue;
                }
                int want = it.getValue();
                int got = take(p, item, want);
                back += got;
                if (got > 0) {
                    if (box == null) {
                        Treasury.add(level, main, got, "recovered from " + p.getName().getString(), false);
                    } else {
                        for (ItemStack s : splitStacks(item, got)) {
                            box.addItem(s); // with no room, the rest is simply lost
                        }
                        box.setChanged();
                    }
                }
                if (want > got) {
                    missing += value(item, want - got);
                }
            }
            loot().remove(en.getKey());
        }
        LifeState.Crime c = Crimes.rec(level, Crimes.anchor(level, main, 96, p.getUUID(), true), p.getUUID(), true);
        if (missing > 0 && c != null) {
            if (c.fine <= 0) {
                c.fineSince = level.getGameTime();
            }
            c.fine += missing;
            c.reasons.remove("stolen goods not returned");
            c.reasons.add("stolen goods not returned");
        }
        LifeState.save();
        p.getInventory().setChanged();
        guard.playSound(SoundEvents.ARMOR_EQUIP_CHAIN.value(), 1f, 1f);
        int fine = Crimes.owed(level, main, p);
        Works.say(p, Msg.g(guard.getName().getString()) + " takes back " + back + " stolen item" + (back == 1 ? "" : "s")
                + (missing > 0 ? "; " + missing + " emeralds are added to your fine for what's gone" : "")
                + (fine > 0 ? ". You owe [[" + fine + " emeralds]]: ~~sneak and hand them to a guard.~~" : "."), ChatFormatting.GOLD);
        VillagesRebuiltApi.fire(guard, p, "burglary_seized", back + "|" + missing);
        VillagesRebuilt.LOG.info("[villages_rebuilt] {} gave back {} stolen items ({} emeralds added for missing ones)",
                p.getName().getString(), back, missing);
        return true;
    }

    private static List<ItemStack> splitStacks(Item item, int n) {
        List<ItemStack> out = new java.util.ArrayList<>();
        int max = new ItemStack(item).getMaxStackSize();
        while (n > 0) {
            int k = Math.min(max, n);
            out.add(new ItemStack(item, k));
            n -= k;
        }
        return out;
    }

    /** Takes up to {@code n} of an item out of the player's inventory; how many. */
    private static int take(ServerPlayer p, Item item, int n) {
        int got = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && got < n; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int k = Math.min(n - got, s.getCount());
                s.shrink(k);
                got += k;
            }
        }
        return got;
    }
}
