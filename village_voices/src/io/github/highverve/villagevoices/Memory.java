package io.github.highverve.villagevoices;

import io.github.highverve.actiontext.ActionTextApi;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-mob memory, one small JSON file per mob in the world save (action_text/memory/&lt;uuid&gt;.json).
 * Holds a running summary, the last few exchanges and the last villager conversation it took part in.
 */
final class Memory {
    static final class Line {
        String who;
        String text;

        Line(String who, String text) {
            this.who = who;
            this.text = text;
        }
    }

    /** A dated note: a promise, a grudge. */
    static final class Note {
        String text;
        long day;
        /** For grudges: struck, theft, debt, threat, vandal, abandoned, poison. */
        String kind;

        Note(String text, long day) {
            this.text = text;
            this.day = day;
        }
    }

    /** Gossip about the traveler, heard from a neighbor (kept apart from the summary, never folded into it). */
    static final class Heard {
        String text;
        String kind;
        /** Who said it (hops 1), or null ("folk are saying"). */
        String from;
        int hops;
        long day;
    }

    static final class Data {
        String name;
        String summary = "";
        int talks;
        long firstMetDay = -1;
        long lastTalkDay = -1;
        List<Line> recent = new ArrayList<>();
        List<String> lastChatter = new ArrayList<>();
        long lastChatterDay = -1;
        /** Exchanges since the summary was last refreshed. */
        int sinceSummary;
        /** Game time of the last exchange (a new conversation starts after a couple of minutes). */
        long lastTalkTime;
        /** How the last talk left them: +1 pleased, -1 annoyed, 0 neither. */
        int lastMood;
        long lastMoodDay = -1;
        List<Note> promises = new ArrayList<>();
        List<String> told = new ArrayList<>();
        List<Note> grudges = new ArrayList<>();
        List<Heard> heard = new ArrayList<>();
        List<String> openers = new ArrayList<>();
    }

    static final int RECENT_MAX = 8;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Map<UUID, Data> CACHE = new HashMap<>();
    private static Path cachedDir;

    private Memory() {
    }

    static Data get(UUID id, String name) {
        Path dir = WorldFacts.storageDir();
        if (dir == null) {
            return CACHE.computeIfAbsent(id, k -> new Data());
        }
        if (!dir.equals(cachedDir)) {
            CACHE.clear();
            cachedDir = dir;
        }
        Data d = CACHE.computeIfAbsent(id, k -> load(dir.resolve("memory").resolve(k + ".json")));
        if (name != null) {
            d.name = name;
        }
        return d;
    }

    private static Data load(Path f) {
        try {
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    Data d = GSON.fromJson(r, Data.class);
                    if (d != null) {
                        if (d.recent == null) {
                            d.recent = new ArrayList<>();
                        }
                        if (d.lastChatter == null) {
                            d.lastChatter = new ArrayList<>();
                        }
                        if (d.summary == null) {
                            d.summary = "";
                        }
                        if (d.promises == null) {
                            d.promises = new ArrayList<>();
                        }
                        if (d.told == null) {
                            d.told = new ArrayList<>();
                        }
                        if (d.grudges == null) {
                            d.grudges = new ArrayList<>();
                        }
                        if (d.heard == null) {
                            d.heard = new ArrayList<>();
                        }
                        if (d.openers == null) {
                            d.openers = new ArrayList<>();
                        }
                        return d;
                    }
                }
            }
        } catch (Exception e) {
            VillageVoices.LOG.warn("[village_voices] Bad memory file {}: {}", f, e.toString());
        }
        return new Data();
    }

    /** A villager became someone new (a guard): carry their memories over to the new entity. */
    static void migrate(UUID from, UUID to) {
        Data d = get(from, null);
        if (d.talks == 0 && d.recent.isEmpty() && (d.summary == null || d.summary.isEmpty()) && d.lastChatter.isEmpty()) {
            return;
        }
        CACHE.put(to, d);
        save(to);
        VillageVoices.LOG.info("[village_voices] Memories of {} carried over to their new self", d.name);
    }

    static void save(UUID id) {
        Path dir = WorldFacts.storageDir();
        Data d = CACHE.get(id);
        if (dir == null || d == null) {
            return;
        }
        try {
            Path f = dir.resolve("memory").resolve(id + ".json");
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                GSON.toJson(d, w);
            }
        } catch (Exception e) {
            VillageVoices.LOG.warn("[village_voices] Could not save memory for {}: {}", id, e.toString());
        }
    }

    static void addExchange(Data d, String playerName, String said, String reply, long day) {
        d.recent.add(new Line(playerName, said));
        d.recent.add(new Line(d.name, reply));
        while (d.recent.size() > RECENT_MAX) {
            d.recent.remove(0);
        }
        d.talks++;
        d.sinceSummary++;
        if (d.firstMetDay < 0) {
            d.firstMetDay = day;
        }
        d.lastTalkDay = day;
    }
}
