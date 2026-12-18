package dev.afterglow.ui;

import java.util.*;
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

    static void syncMinimap(boolean hudActive) {
        if (!isAvailable()) return;
        if (takeOverMinimap && hudActive) JourneyMapCompat.ensureNativeHidden();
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
