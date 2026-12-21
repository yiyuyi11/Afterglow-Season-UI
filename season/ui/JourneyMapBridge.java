package dev.afterglow.ui;

import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/** Pure soft-dependency bridge to JourneyMap API v2. Safe when JourneyMap is not installed. */
final class JourneyMapBridge {
    record MapPin(String name, int x, int y, int z, int color) {}

    private static volatile boolean takeOverMinimap = true;
    private static volatile boolean loadedChecked = false;
    private static volatile boolean loaded = false;

    static boolean isAvailable() {
        if (!loadedChecked) {
            loaded = ModList.get().isLoaded("journeymap");
            loadedChecked = true;
        }
        return loaded;
    }

    static boolean isTakeOverMinimap() {
        return takeOverMinimap;
    }

    static void setTakeOverMinimap(boolean takeOver) {
        takeOverMinimap = takeOver;
        if (isAvailable()) JourneyMapCompat.applyMinimapMode(takeOver);
    }

    /** With the takeover on, JourneyMap's own minimap is hidden while the HUD is shown and restored while it is switched off. */
    static void syncMinimap(boolean hudActive) {
        if (!isAvailable() || !takeOverMinimap) return;
        if (hudActive) JourneyMapCompat.ensureNativeHidden();
        else JourneyMapCompat.restoreNative();
    }

    /** Bottom edge (GUI pixels) of JourneyMap's own minimap over the span [left, right]; 0 without it, -1 if unreadable. */
    static int minimapBottom(int left, int right) {
        return isAvailable() ? JourneyMapCompat.minimapBottom(left, right) : 0;
    }

    private static KeyMapping fullscreenKey, waypointKey;

    /** JourneyMap's "show/hide fullscreen map" binding (default J), or null without JourneyMap. */
    static KeyMapping fullscreenKey() {
        return fullscreenKey != null ? fullscreenKey : (fullscreenKey = key("key.journeymap.map_toggle_alt"));
    }

    /** JourneyMap's "create waypoint (at cursor)" binding used on the fullscreen map (default B), or null without JourneyMap. */
    static KeyMapping waypointKey() {
        return waypointKey != null ? waypointKey : (waypointKey = key("key.journeymap.fullscreen_create_waypoint"));
    }

    /** Bound key of a mapping for on-screen hints, or the fallback when the mapping is missing. */
    static String keyName(KeyMapping key, String fallback) {
        return key == null ? fallback : key.getTranslatedKeyMessage().getString();
    }

    private static KeyMapping key(String name) {
        if (!isAvailable()) return null;
        for (KeyMapping k : Minecraft.getInstance().options.keyMappings) if (k.getName().equals(name)) return k;
        return null;
    }

    static boolean openFullscreenMap() {
        if (!isAvailable()) return false;
        return JourneyMapCompat.openFullscreen();
    }

    static List<MapPin> waypoints(ResourceKey<Level> dim) {
        if (!isAvailable() || dim == null) return List.of();
        return JourneyMapCompat.readWaypoints(dim);
    }

    static void setTacticalZone(ResourceKey<Level> dim, BlockPos center, String label, int radius) {
        if (!isAvailable() || dim == null || center == null) return;
        JourneyMapCompat.publishTacticalZone(dim, center, label, radius);
    }

    static void syncChunkClaims(ResourceKey<Level> dim, int centerChunkX, int centerChunkZ, Map<String, Integer> cells) {
        if (!isAvailable() || dim == null || cells == null) return;
        JourneyMapCompat.publishChunkClaims(dim, centerChunkX, centerChunkZ, cells);
    }
}
