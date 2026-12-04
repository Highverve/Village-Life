package io.github.highverve.villagevoices;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Short scripted crowd lines (no AI), by topic: config/village_voices/crowd_lines.json. "{name}" is the person the
 * line is about (the departed at a funeral, the couple at a wedding). Asterisk text is pure sound: *sniff*, not
 * *wipes eyes*. Topics missing from the file are added back from the defaults.
 */
final class CrowdLines {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Random RNG = new Random();
    private static Map<String, List<String>> lines;
    private static long loadedAt;

    private CrowdLines() {
    }

    private static Map<String, List<String>> defaults() {
        Map<String, List<String>> d = new LinkedHashMap<>();
        d.put("fireworks", List.of("Ooh!", "Aah!", "*ooh*", "*whoa*", "Look at that one!", "Beautiful!",
                "Did you see that?", "That was the best one yet!", "So bright!", "Again! Again!", "Happy Founders' Day!",
                "Look, it's green!", "Wow!", "*gasp*"));
        d.put("funeral", List.of("*sniff*", "*sob*", "*hic*", "*sniff* *sniff*", "Rest well, {name}.",
                "Gone too soon.", "I'll miss {name}.", "{name} was always kind to me.", "It won't be the same.",
                "*sob* Why {name}?", "We'll remember you, {name}.", "Hush now."));
        d.put("wedding", List.of("They look so happy!", "About time!", "*aww*", "To {name}!", "What a lovely day for it.",
                "Congratulations!", "I knew they'd marry.", "*sniff* I always cry at weddings.", "Hooray!",
                "Who's next, I wonder?"));
        d.put("founders", List.of("Happy Founders' Day!", "Best day of the year.", "Try the pie!",
                "To the founders!", "Wait for the fireworks tonight.", "Have you heard the elder's story?",
                "Mmm, cookies.", "What a turnout!"));
        d.put("remembrance", List.of("I still miss them.", "Quiet day today.", "We remember.", "*sniff*",
                "They'd be glad we're together.", "Rest well, all of you."));
        d.put("idle", List.of("Fine day.", "How's the family?", "Busy morning.", "Nice to get some air.",
                "Have you heard the news?", "My knees ache.", "Anyone seen my hat?", "Hmm.", "Good to see you.",
                "The bell needs polishing.", "Did you hear that noise last night?", "Mind the chickens.",
                "I could use a nap.", "Same as always."));
        d.put("build", List.of("Have you seen the new house?", "Coming along nicely, that house.",
                "Who's moving in, I wonder?", "That mason never stops.", "More neighbors soon!"));
        d.put("repair", List.of("The mason's fixing the wall.", "Who wrecked that, anyway?",
                "It'll be good as new.", "Someone made a mess.", "Hand me that block, would you?"));
        d.put("rain", List.of("Looks like rain.", "Good for the crops.", "*brr*", "My roof had better hold.",
                "Wet again.", "Someone fetch an umbrella!"));
        d.put("loss", List.of("I can't believe {name} is gone.", "I keep expecting to see {name}.",
                "{name} would've loved this weather.", "It's quiet without {name}.", "*sniff*"));
        d.put("day_market", List.of("Market day!", "Fresh goods today!", "The trader's in town.",
                "I need to haggle for some wool.", "Prices are up again."));
        d.put("day_harvest", List.of("Good crop this year.", "My back's sore from picking.",
                "Plenty to go around.", "Harvest day!", "Who wants carrots?"));
        d.put("day_sowing", List.of("Seeds in the ground today.", "Sowing day!", "Mind where you step.",
                "It'll be a good season.", "More hands, faster work."));
        d.put("day_remembrance", List.of("A quiet day.", "Light a candle tonight.", "We remember.",
                "Shops are shut this afternoon."));
        d.put("day_trial", List.of("Justice today.", "Trial at midday.", "Good riddance to them.",
                "I'm not watching.", "They had it coming."));
        d.put("day_founders", List.of("Happy Founders' Day!", "Fireworks tonight!", "Try the pie!",
                "Have you heard the elder's story?"));
        return d;
    }

    private static Path file() {
        return VoicesSettings.dir().resolve("crowd_lines.json");
    }

    private static Map<String, List<String>> get() {
        long now = System.currentTimeMillis();
        if (lines != null && now - loadedAt < 30000) {
            return lines;
        }
        loadedAt = now; // reread now and then, so edits show up without a restart
        Map<String, List<String>> d = defaults();
        Map<String, List<String>> out = new LinkedHashMap<>(d);
        boolean write = true;
        try {
            Path f = file();
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    Map<String, List<String>> got = GSON.fromJson(r, new TypeToken<LinkedHashMap<String, List<String>>>() {
                    }.getType());
                    if (got != null) {
                        out.putAll(got);
                        write = !got.keySet().containsAll(d.keySet());
                    }
                }
            }
            if (write) {
                Files.createDirectories(f.getParent());
                try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                    GSON.toJson(out, w);
                }
            }
        } catch (Exception e) {
            VillageVoices.LOG.warn("[village_voices] Could not read crowd_lines.json, using defaults: {}", e.toString());
            out = d;
        }
        lines = out;
        return out;
    }

    /** A line for "topic|name", or null if the topic has none. */
    static String pick(String detail) {
        String[] b = detail.split("\\|", 2);
        List<String> pool = get().get(b[0]);
        if (pool == null || pool.isEmpty()) {
            return null;
        }
        String name = b.length > 1 ? b[1] : "";
        List<String> usable = name.isEmpty() ? pool.stream().filter(l -> !l.contains("{name}")).toList() : pool;
        if (usable.isEmpty()) {
            return null;
        }
        // sounds like *sniff* show as written, asterisks and all, not in italics
        return usable.get(RNG.nextInt(usable.size())).replace("{name}", name).replace("*", "\\*");
    }
}
