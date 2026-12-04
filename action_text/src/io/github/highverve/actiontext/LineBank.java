package io.github.highverve.actiontext;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * All dialogue lines. Loaded from assets/<any namespace>/lines/*.json (the mod's own files, or a resource pack),
 * then from config/action_text/lines/*.json, where later files replace earlier ones per state.
 *
 * File format: {"groups": {group: {state: [lines]}}, "entities": {"ns:path": {"group": "optional", state: [lines]}},
 *               "sounds": {"ns:exact.sound.id" or "fragment": [lines]}}
 * Sound keys containing ':' match one sound exactly; other keys match any block sound whose id contains them
 * (the longest matching fragment wins). An empty list silences a sound.
 */
public final class LineBank implements ResourceManagerReloadListener {
    public static final Logger LOG = LoggerFactory.getLogger("action_text");
    public static final LineBank INSTANCE = new LineBank();
    private static final List<String> NONE = List.of();

    /** group -> state -> lines */
    private volatile Map<String, Map<String, List<String>>> groups = new HashMap<>();
    /** entity id -> state -> lines (state "group" holds the group override as a single-element list) */
    private volatile Map<String, Map<String, List<String>>> entities = new HashMap<>();
    /** sound key -> lines */
    private volatile Map<String, List<String>> sounds = new HashMap<>();
    private final Map<String, List<String>> soundCache = new ConcurrentHashMap<>();

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<String, Map<String, List<String>>> g = new HashMap<>();
        Map<String, Map<String, List<String>>> e = new HashMap<>();
        Map<String, List<String>> snd = new HashMap<>();
        int files = 0;
        Map<ResourceLocation, Resource> found = manager.listResources("lines", rl -> rl.getPath().endsWith(".json"));
        List<ResourceLocation> keys = new ArrayList<>(found.keySet());
        keys.sort((a, b) -> a.toString().compareTo(b.toString()));
        for (ResourceLocation rl : keys) {
            try (Reader r = found.get(rl).openAsReader()) {
                merge(JsonParser.parseReader(r).getAsJsonObject(), g, e, snd);
                files++;
            } catch (Exception ex) {
                LOG.warn("[action_text] Skipping bad lines file {}: {}", rl, ex.toString());
            }
        }
        Path dir = Settings.dir().resolve("lines");
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                for (Path p : s.filter(x -> x.toString().endsWith(".json")).sorted().toList()) {
                    try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                        merge(JsonParser.parseReader(r).getAsJsonObject(), g, e, snd);
                        files++;
                    } catch (Exception ex) {
                        LOG.warn("[action_text] Skipping bad lines file {}: {}", p, ex.toString());
                    }
                }
            } catch (Exception ex) {
                LOG.warn("[action_text] Could not list {}", dir, ex);
            }
        }
        groups = g;
        entities = e;
        sounds = snd;
        soundCache.clear();
        Groups.clearCache();
        Settings.load();
        LOG.info("[action_text] Loaded {} line files: {} groups, {} entities, {} block sounds",
                files, g.size(), e.size(), snd.size());
    }

    private static void merge(JsonObject root, Map<String, Map<String, List<String>>> g,
                              Map<String, Map<String, List<String>>> e, Map<String, List<String>> snd) {
        if (root.has("groups")) {
            mergeSection(root.getAsJsonObject("groups"), g);
        }
        if (root.has("entities")) {
            mergeSection(root.getAsJsonObject("entities"), e);
        }
        if (root.has("sounds")) {
            for (Map.Entry<String, JsonElement> s : root.getAsJsonObject("sounds").entrySet()) {
                snd.put(s.getKey(), readLines(s.getValue()));
            }
        }
    }

    private static List<String> readLines(JsonElement v) {
        List<String> lines = new ArrayList<>();
        if (v.isJsonArray()) {
            JsonArray arr = v.getAsJsonArray();
            for (JsonElement el : arr) {
                if (el.isJsonPrimitive() && !el.getAsString().isBlank()) {
                    lines.add(literal(el.getAsString()));
                }
            }
        } else if (v.isJsonPrimitive() && !v.getAsString().isBlank()) {
            lines.add(literal(v.getAsString()));
        }
        return lines;
    }

    /** Scripted sounds like "*squeal!*" show as written: their asterisks aren't italics. */
    private static String literal(String s) {
        return s.replace("\\*", "*").replace("*", "\\*");
    }

    private static void mergeSection(JsonObject section, Map<String, Map<String, List<String>>> into) {
        for (Map.Entry<String, JsonElement> owner : section.entrySet()) {
            if (!owner.getValue().isJsonObject()) {
                continue;
            }
            Map<String, List<String>> states = into.computeIfAbsent(owner.getKey(), k -> new HashMap<>());
            for (Map.Entry<String, JsonElement> st : owner.getValue().getAsJsonObject().entrySet()) {
                states.put(st.getKey(), readLines(st.getValue()));
            }
        }
    }

    public List<String> entityLines(String entityId, String state) {
        Map<String, List<String>> m = entities.get(entityId);
        return m == null ? NONE : m.getOrDefault(state, NONE);
    }

    public String entityGroupOverride(String entityId) {
        Map<String, List<String>> m = entities.get(entityId);
        if (m == null) {
            return null;
        }
        List<String> g = m.get("group");
        return g == null || g.isEmpty() ? null : g.get(0);
    }

    public List<String> groupLines(String group, String state) {
        Map<String, List<String>> m = groups.get(group);
        return m == null ? NONE : m.getOrDefault(state, NONE);
    }

    /** Lines for a mob sound: exact sound ids only, so block fragment rules never fire on mobs. */
    public List<String> exactSoundLines(String soundId) {
        return sounds.getOrDefault(soundId, NONE);
    }

    /** Lines for a block sound id, resolved once per id and cached. Empty means "show nothing". */
    public List<String> soundLines(String soundId) {
        return soundCache.computeIfAbsent(soundId, id -> {
            Map<String, List<String>> map = sounds;
            List<String> exact = map.get(id);
            if (exact != null) {
                return exact;
            }
            String best = null;
            for (String k : map.keySet()) {
                if (k.indexOf(':') < 0 && id.contains(k) && (best == null || k.length() > best.length())) {
                    best = k;
                }
            }
            return best == null ? NONE : map.get(best);
        });
    }
}
