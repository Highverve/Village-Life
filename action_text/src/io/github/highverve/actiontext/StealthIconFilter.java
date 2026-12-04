package io.github.highverve.actiontext;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Hides Sound Attract's overhead alert icons (the red eye etc.) on passive mobs.
 * Runs just before Sound Attract draws them and drops alerts for mobs that are not hostile and not currently aggressive.
 * Uses reflection so it silently does nothing if Sound Attract is missing or changes.
 */
final class StealthIconFilter {
    private static boolean broken;
    private static Field alertsField;
    private static Method asMap;
    private static Method entityId;

    private StealthIconFilter() {
    }

    static void onRender(RenderLevelStageEvent event) {
        if (broken || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || !Settings.get().hidePassiveStealthIcons) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        try {
            if (alertsField == null) {
                Class<?> state = Class.forName("com.example.soundattract.client.AwarenessClientState");
                alertsField = state.getDeclaredField("ALERTS");
                alertsField.setAccessible(true);
                asMap = Class.forName("com.github.benmanes.caffeine.cache.Cache").getMethod("asMap");
                entityId = Class.forName("com.example.soundattract.client.AwarenessClientState$MobAlert").getMethod("entityId");
            }
            Object cache = alertsField.get(null);
            if (cache == null) {
                return;
            }
            Map<?, ?> map = (Map<?, ?>) asMap.invoke(cache);
            if (map.isEmpty()) {
                return;
            }
            map.entrySet().removeIf(en -> {
                try {
                    Entity e = mc.level.getEntity((Integer) entityId.invoke(en.getValue()));
                    return e instanceof Mob m && !(m instanceof Enemy) && !m.isAggressive();
                } catch (ReflectiveOperationException ex) {
                    return false;
                }
            });
        } catch (ClassNotFoundException | NoSuchFieldException | NoSuchMethodException ex) {
            broken = true;
        } catch (Exception ex) {
            broken = true;
            System.err.println("[action_text] Stealth icon filter disabled: " + ex);
        }
    }
}
