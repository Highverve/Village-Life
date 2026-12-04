package io.github.highverve.villagevoices;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.world.entity.Mob;

/**
 * Whether the locals know the traveler's name. Until told, they call them "traveler" (and ask). Once someone hears
 * it, everyone in that town knows it from then on (word gets around).
 */
final class Names {
    /** Towns count as "the same place" within this many blocks of where the name was learned. */
    private static final double TOWN = 96;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> NOT_NAMES = Set.of("not", "a", "an", "the", "just", "here", "fine", "good", "ok",
            "okay", "well", "sorry", "lost", "new", "back", "looking", "from", "only", "so", "very", "glad", "happy",
            "tired", "hungry", "traveler", "traveller", "your", "you", "no", "yes", "nobody", "none", "what", "who",
            // little words that follow "names" in ordinary talk ("the names of...")
            "of", "in", "on", "at", "to", "for", "and", "or", "with", "by", "is", "are", "was", "were", "that", "this",
            "it", "my", "his", "her", "their", "our", "me", "him", "them", "us", "too", "also", "all", "some", "any");

    static final class Data {
        String told;
        /** "dimension|x|z" where the name was learned. */
        List<String> towns = new ArrayList<>();
        /** Mobs told in person (they remember it anywhere). */
        List<String> mobs = new ArrayList<>();
    }

    private static Data data;
    private static Path loadedFrom;

    private Names() {
    }

    private static Data data() {
        Path dir = WorldFacts.storageDir();
        if (data == null || dir == null ? data == null : !dir.equals(loadedFrom)) {
            data = new Data();
            loadedFrom = dir;
            if (dir != null) {
                try {
                    Path f = dir.resolve("player-name.json");
                    if (Files.exists(f)) {
                        Data d = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Data.class);
                        if (d != null) {
                            if (d.told != null && NOT_NAMES.contains(d.told.toLowerCase(Locale.ROOT))) {
                                d.told = null; // picked up by mistake from ordinary talk ("the names of...")
                            }
                            data = d;
                        }
                    }
                } catch (Exception e) {
                    VillageVoices.LOG.warn("[village_voices] Could not read player-name.json: {}", e.toString());
                }
            }
        }
        return data;
    }

    private static void save() {
        Path dir = WorldFacts.storageDir();
        if (dir == null) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("player-name.json"), GSON.toJson(data()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            VillageVoices.LOG.warn("[village_voices] Could not save player-name.json: {}", e.toString());
        }
    }

    /**
     * The name this mob calls the traveler by, or null if nobody around here has been told yet. A mob that already
     * talked with them before names were tracked (its notes mention the name) counts as told.
     */
    static String known(Mob mob, Memory.Data mem, String username) {
        Data d = data();
        if (!Moods.title().isEmpty()) {
            return d.told != null ? d.told : username; // everyone in the village knows its Advisor
        }
        if (d.told == null && mem != null && mem.talks >= 2 && mem.summary != null
                && mem.summary.toLowerCase(Locale.ROOT).contains(username.toLowerCase(Locale.ROOT))) {
            learn(mob, username);
        }
        if (d.told == null) {
            return null;
        }
        if (d.mobs.contains(mob.getUUID().toString())) {
            return d.told;
        }
        String dim = mob.level().dimension().location().toString();
        for (String t : d.towns) {
            String[] p = t.split("\\|");
            if (p.length == 3 && p[0].equals(dim)) {
                double dx = Double.parseDouble(p[1]) - mob.getX(), dz = Double.parseDouble(p[2]) - mob.getZ();
                if (dx * dx + dz * dz < TOWN * TOWN) {
                    return d.told;
                }
            }
        }
        if (d.told != null && mem != null && mem.talks >= 2 && mem.summary != null
                && mem.summary.toLowerCase(Locale.ROOT).contains(d.told.toLowerCase(Locale.ROOT))) {
            learn(mob, d.told);
            return d.told;
        }
        return null;
    }

    static void learn(Mob mob, String name) {
        Data d = data();
        boolean changed = !name.equals(d.told);
        d.told = name;
        String id = mob.getUUID().toString();
        if (!d.mobs.contains(id)) {
            d.mobs.add(id);
            changed = true;
        }
        String dim = mob.level().dimension().location().toString();
        boolean near = false;
        for (String t : d.towns) {
            String[] p = t.split("\\|");
            if (p.length == 3 && p[0].equals(dim)) {
                double dx = Double.parseDouble(p[1]) - mob.getX(), dz = Double.parseDouble(p[2]) - mob.getZ();
                near |= dx * dx + dz * dz < 48 * 48;
            }
        }
        if (!near) {
            d.towns.add(dim + "|" + (int) mob.getX() + "|" + (int) mob.getZ());
            changed = true;
        }
        if (changed) {
            save();
            VillageVoices.LOG.info("[village_voices] {} now knows the traveler as {}", Persona.of(mob).name, name);
        }
    }

    private static final Pattern INTRO = Pattern.compile(
            "(?i)\\b(?:my\\s+name(?:'s|\\s+is)|name['’]s|call\\s+me|i'?m\\s+called|i\\s+am\\s+called|they\\s+call\\s+me"
                    + "|people\\s+call\\s+me|you\\s+can\\s+call\\s+me)\\s+([\\p{L}][\\p{L}\\d'_-]{1,20})");

    /** The name the traveler just gave, or null. */
    static String detect(String said, String username) {
        if (said == null) {
            return null;
        }
        Matcher m = INTRO.matcher(said);
        if (m.find() && !NOT_NAMES.contains(m.group(1).toLowerCase(Locale.ROOT))) {
            String n = m.group(1);
            return n.equalsIgnoreCase(username) ? username : Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
        String u = Pattern.quote(username);
        if (Pattern.compile("(?i)\\b(i'?m|i\\s+am|it'?s|this\\s+is|name\\s*:)\\s+" + u + "\\b").matcher(said).find()
                || Pattern.compile("(?i)^\\W*" + u + "\\W*$").matcher(said.trim()).find()) {
            return username;
        }
        return null;
    }

    /** Rewrites a prompt for what this mob knows: the username becomes the told name, or "the traveler". */
    static String apply(String prompt, String username, String known) {
        if (known != null) {
            return known.equals(username) ? prompt : prompt.replace(username, known);
        }
        String s = prompt.replace(username, "the traveler")
                .replace("traveler the traveler", "traveler").replace("Traveler the traveler", "Traveler");
        return s + "You don't know the traveler's name yet, so call them \"traveler\". You're curious who they are:"
                + " if you haven't asked yet, ask their name.\n";
    }
}
