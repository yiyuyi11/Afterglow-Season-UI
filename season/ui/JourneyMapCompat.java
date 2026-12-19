package dev.afterglow.ui;

import java.util.*;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.JourneyMapPlugin;
import journeymap.api.v2.client.display.MarkerOverlay;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.event.FullscreenRenderEvent;
import journeymap.api.v2.client.event.MappingEvent;
import journeymap.api.v2.client.model.MapImage;
import journeymap.api.v2.client.model.MapPolygon;
import journeymap.api.v2.client.model.ShapeProperties;
import journeymap.api.v2.client.model.TextProperties;
import journeymap.api.v2.common.event.ClientEventRegistry;
import journeymap.api.v2.common.event.FullscreenEventRegistry;
import journeymap.api.v2.common.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/** JourneyMap API v2 plugin for Afterglow Season UI (loaded only when JourneyMap is present). */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyMapCompat implements IClientPlugin {
    static final String MOD_ID = "afterglow_ui";
    private static final ResourceLocation BEACON_ICON = ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/map/endfield_beacon.png");
    private static volatile IClientAPI api;
    private static volatile boolean hidOnce = false;

    @Override
    public String getModId() {
        return MOD_ID;
    }

    @Override
    public void initialize(IClientAPI clientAPI) {
        api = clientAPI;
        hidOnce = false;
        ClientEventRegistry.MAPPING_EVENT.subscribe(MOD_ID, event -> {
            if (event.getStage() == MappingEvent.Stage.MAPPING_STARTED) {
                hidOnce = false;
                if (JourneyMapBridge.isTakeOverMinimap()) ensureNativeHidden();
            } else if (event.getStage() == MappingEvent.Stage.MAPPING_STOPPED) {
                if (api != null) api.removeAll(MOD_ID);
                hidOnce = false;
            }
        });
        FullscreenEventRegistry.FULLSCREEN_RENDER_EVENT.subscribe(MOD_ID, JourneyMapCompat::renderEndfieldFrame);
    }

    private static void renderEndfieldFrame(FullscreenRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        GuiGraphics gg = event.getGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int yellow = 0xFFE9F93B;
        int dimWhite = 0x88FFFFFF;
        int panelBg = 0xCC14171C;

        // 4 Endfield industrial L-brackets framing the fullscreen map
        int pad = 10, len = 18;
        gg.fill(pad, pad, pad + len, pad + 2, yellow);
        gg.fill(pad, pad, pad + 2, pad + len, yellow);
        gg.fill(w - pad - len, pad, w - pad, pad + 2, dimWhite);
        gg.fill(w - pad - 2, pad, w - pad, pad + len, dimWhite);
        gg.fill(pad, h - pad - 2, pad + len, h - pad, dimWhite);
        gg.fill(pad, h - pad - len, pad + 2, h - pad, dimWhite);
        gg.fill(w - pad - len, h - pad - 2, w - pad, h - pad, yellow);
        gg.fill(w - pad - 2, h - pad - len, w - pad, h - pad, yellow);

        // Top-left Endfield Tactical Cartography header badge
        String title = "// 战术全息测绘";
        String sub = Suite.location();
        int boxW = Math.max(mc.font.width(title), mc.font.width(sub)) + 20;
        int bx = 18, by = 16;
        gg.fill(bx, by, bx + boxW, by + 28, panelBg);
        gg.fill(bx, by, bx + 3, by + 28, yellow);
        gg.drawString(mc.font, title, bx + 9, by + 5, 0xFFF0F2F5, false);
        gg.drawString(mc.font, sub, bx + 9, by + 16, 0xFFE9F93B, false);

        // Top-right subtle Endfield hotkey legend (clear of JourneyMap's bottom toolbar), from the player's own bindings
        String hint = "[" + JourneyMapBridge.keyName(JourneyMapBridge.fullscreenKey(), "J") + "] 关闭地图   ["
            + JourneyMapBridge.keyName(JourneyMapBridge.waypointKey(), "B") + "] 新建信标   [滚轮] 缩放";
        int hw = mc.font.width(hint) + 14;
        int hx = w - hw - 18, hy = 16;
        gg.fill(hx, hy, hx + hw, hy + 16, panelBg);
        gg.fill(hx + hw - 2, hy, hx + hw, hy + 16, yellow);
        gg.drawString(mc.font, hint, hx + 6, hy + 4, 0xFFB8C0CC, false);
    }

    static void applyMinimapMode(boolean takeOver) {
        var a = api;
        if (a == null) return;
        try {
            a.toggleMinimap(!takeOver);
            hidOnce = takeOver;
        } catch (Throwable ignored) {}
    }

    static void ensureNativeHidden() {
        var a = api;
        if (a == null || hidOnce) return;
        try {
            if (a.minimapEnabled()) a.toggleMinimap(false);
            hidOnce = true;
        } catch (Throwable ignored) {}
    }

    /** Shows JourneyMap's minimap again after ensureNativeHidden(), e.g. while the Afterglow HUD is switched off. */
    static void restoreNative() {
        var a = api;
        if (a == null || !hidOnce) return;
        try {
            if (!a.minimapEnabled()) a.toggleMinimap(true);
            hidOnce = false;
        } catch (Throwable ignored) {}
    }

    static boolean openFullscreen() {
        try {
            Class<?> uiMgr = Class.forName("journeymap.client.ui.UIManager");
            Object instance = uiMgr.getField("INSTANCE").get(null);
            uiMgr.getMethod("getOrOpenFullscreenMap").invoke(instance);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static List<JourneyMapBridge.MapPin> readWaypoints(ResourceKey<Level> dim) {
        var a = api;
        if (a == null) return List.of();
        try {
            var wps = a.getAllWaypoints(dim);
            if (wps == null || wps.isEmpty()) return List.of();
            var out = new ArrayList<JourneyMapBridge.MapPin>(wps.size());
            for (Waypoint wp : wps) {
                if (wp == null || !wp.isEnabled()) continue;
                int color = wp.getColor();
                if ((color & 0xFFFFFF) == 0) color = 0xE9F93B;
                out.add(new JourneyMapBridge.MapPin(wp.getName(), wp.getX(), wp.getY(), wp.getZ(), color & 0xFFFFFF));
            }
            return out;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    static void publishTacticalZone(ResourceKey<Level> dim, BlockPos center, String label, int radius) {
        var a = api;
        if (a == null) return;
        try {
            MapImage icon = new MapImage(BEACON_ICON, 32, 32)
                .setDisplayWidth(22)
                .setDisplayHeight(22)
                .centerAnchors();
            MarkerOverlay marker = new MarkerOverlay(MOD_ID, center, icon);
            marker.setDimension(dim);
            marker.setOverlayGroupName("Afterglow Tactical");
            marker.setLabel(label);
            marker.setTitle(label);
            marker.setTextProperties(new TextProperties()
                .setColor(0xE9F93B)
                .setBackgroundColor(0x14171A)
                .setBackgroundOpacity(0.78f)
                .setFontShadow(false)
                .setScale(1.1f)
                .setOffsetY(16));
            a.show(marker);

            if (radius > 4) {
                int sides = 24;
                var pts = new ArrayList<BlockPos>(sides);
                for (int i = 0; i < sides; i++) {
                    double ang = (Math.PI * 2.0 * i) / sides;
                    pts.add(new BlockPos(
                        center.getX() + (int) Math.round(Math.cos(ang) * radius),
                        center.getY(),
                        center.getZ() + (int) Math.round(Math.sin(ang) * radius)
                    ));
                }
                ShapeProperties shape = new ShapeProperties()
                    .setStrokeColor(0xE9F93B)
                    .setStrokeOpacity(0.88f)
                    .setStrokeWidth(2.4f)
                    .setFillColor(0xE9F93B)
                    .setFillOpacity(0.14f);
                PolygonOverlay poly = new PolygonOverlay(MOD_ID, dim, shape, new MapPolygon(pts));
                poly.setOverlayGroupName("Afterglow Tactical");
                poly.setLabel(label);
                a.show(poly);
            }
        } catch (Throwable ignored) {}
    }

    static void publishChunkClaims(ResourceKey<Level> dim, int centerChunkX, int centerChunkZ, Map<String, Integer> cells) {
        var a = api;
        if (a == null) return;
        try {
            for (var entry : cells.entrySet()) {
                int state = entry.getValue();
                if (state <= 0) continue;
                String[] parts = entry.getKey().split(",");
                if (parts.length != 2) continue;
                int gx = Integer.parseInt(parts[0]) - 3;
                int gz = Integer.parseInt(parts[1]) - 3;
                int cx = (centerChunkX + gx) << 4;
                int cz = (centerChunkZ + gz) << 4;
                int color = state == 2 ? 0xE9F93B : 0x38BDF8;
                ShapeProperties shape = new ShapeProperties()
                    .setStrokeColor(color)
                    .setStrokeOpacity(0.85f)
                    .setStrokeWidth(2.0f)
                    .setFillColor(color)
                    .setFillOpacity(state == 2 ? 0.22f : 0.14f);
                MapPolygon poly = new MapPolygon(
                    new BlockPos(cx, 64, cz),
                    new BlockPos(cx + 16, 64, cz),
                    new BlockPos(cx + 16, 64, cz + 16),
                    new BlockPos(cx, 64, cz + 16)
                );
                PolygonOverlay overlay = new PolygonOverlay(MOD_ID, dim, shape, poly);
                overlay.setOverlayGroupName("Afterglow Territory");
                overlay.setLabel(state == 2 ? "常加载区块" : "领地区块");
                a.show(overlay);
            }
        } catch (Throwable ignored) {}
    }
}
