package io.github.highverve.villagesrebuilt;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * The mod was called Village Life (id village_life) before it was Villages: Rebuilt. Worlds and configs from then carry
 * on: the old folders are moved over, the old item ids point at the new items, and what villagers remember under the
 * old name is moved to the new one the first time each is loaded.
 */
final class Migrate {
    private Migrate() {
    }

    static final String OLD = "village_life";

    /** {@code dir} (a folder named for the mod): if only the old one is there, it's renamed to the new. */
    static Path folder(Path dir) {
        Path old = dir.resolveSibling(OLD);
        if (!Files.exists(dir) && Files.isDirectory(old)) {
            try {
                Files.move(old, dir);
                VillagesRebuilt.LOG.info("[villages_rebuilt] Moved {} to {}", old, dir);
            } catch (Exception e) {
                VillagesRebuilt.LOG.warn("[villages_rebuilt] Could not move {} to {}: {}", old, dir, e.toString());
            }
        }
        return dir;
    }

    /** Items saved under the old id load as the new ones. */
    static void aliases() {
        for (var h : ModItems.ITEMS.getEntries()) {
            ModItems.ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(OLD, h.getId().getPath()), h.getId());
        }
    }

    /** What a mob or player remembers under the old name ("village_life:regard" and the like), under the new one. */
    static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) {
            return;
        }
        CompoundTag t = e.getEntity().getPersistentData();
        List<String> old = new ArrayList<>();
        for (String k : t.getAllKeys()) {
            if (k.startsWith(OLD + ":")) {
                old.add(k);
            }
        }
        for (String k : old) {
            String now = VillagesRebuilt.MODID + k.substring(OLD.length());
            if (!t.contains(now)) {
                t.put(now, t.get(k).copy());
            }
            t.remove(k);
        }
    }
}
