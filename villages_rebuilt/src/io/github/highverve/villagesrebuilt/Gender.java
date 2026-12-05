package io.github.highverve.villagesrebuilt;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.world.entity.Mob;
import net.neoforged.fml.ModList;

/**
 * Villager Names picks each name from Collective's female or male name list. Minecraft keeps no gender, so it's
 * worked out from the name: only in the female list = woman, only in the male list = man, otherwise unknown.
 */
final class Gender {
    private static Set<String> female;
    private static Set<String> male;

    private Gender() {
    }

    private static void load() {
        if (female != null) {
            return;
        }
        female = new HashSet<>();
        male = new HashSet<>();
        try {
            var info = ModList.get().getModFileById("collective");
            if (info == null) {
                return;
            }
            Path p = info.getFile().findResource("data", "collective", "json", "entity_names.json");
            if (!Files.exists(p)) {
                return;
            }
            try (InputStream in = Files.newInputStream(p)) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                fill(o.getAsJsonArray("female_names"), female);
                fill(o.getAsJsonArray("male_names"), male);
            }
            VillagesRebuilt.LOG.info("[villages_rebuilt] Name genders loaded ({} female, {} male names)", female.size(), male.size());
        } catch (Exception e) {
            VillagesRebuilt.LOG.warn("[villages_rebuilt] Could not read Collective's name lists: {}", e.toString());
        }
    }

    private static void fill(JsonArray a, Set<String> into) {
        if (a == null) {
            return;
        }
        for (JsonElement e : a) {
            into.add(e.getAsString().toLowerCase(Locale.ROOT));
        }
    }

    /** "f", "m", or null when the name doesn't say. */
    static String of(Mob mob) {
        if (!mob.hasCustomName()) {
            return null;
        }
        load();
        String first = mob.getName().getString().trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        boolean f = female.contains(first), m = male.contains(first);
        return f == m ? null : f ? "f" : "m";
    }

    /** A first name that's clearly a woman's ("f") or a man's ("m"), from the same lists; null if unknown. */
    static String randomName(String g, java.util.Random rng) {
        load();
        java.util.List<String> pool = new java.util.ArrayList<>(g.equals("f") ? female : male);
        pool.removeAll(g.equals("f") ? male : female);
        if (pool.isEmpty()) {
            return null;
        }
        String n = pool.get(rng.nextInt(pool.size()));
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    /** Could these two be a couple (a man and a woman, when it's known)? */
    static boolean couple(Mob a, Mob b) {
        String ga = of(a), gb = of(b);
        return ga == null || gb == null || !ga.equals(gb);
    }
}
