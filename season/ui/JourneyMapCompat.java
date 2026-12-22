package dev.afterglow.ui;

import java.util.*;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.JourneyMapPlugin;
import journeymap.api.v2.client.display.Context;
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
        FullscreenEventRegistry.FULLSCREEN_RENDER_EVENT.subscribe(MOD_ID, JourneyMapCompat::renderFrame);
    }

    /** Fullscreen map frame in the HUD's language: corner brackets, an ink label plate with a signal edge, paper key caps. */
    private static void renderFrame(FullscreenRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        GuiGraphics gg = event.getGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int yellow = 0xFFFCEA00;
        int dimWhite = 0x8AFAFAFA;
        int panelBg = 0xD9141414;

        // Corner brackets framing the fullscreen map; signal on the leading diagonal
        int pad = 10, len = 18;
        gg.fill(pad, pad, pad + len, pad + 2, yellow);
        gg.fill(pad, pad, pad + 2, pad + len, yellow);
        gg.fill(w - pad - len, pad, w - pad, pad + 2, dimWhite);
        gg.fill(w - pad - 2, pad, w - pad, pad + len, dimWhite);
        gg.fill(pad, h - pad - 2, pad + len, h - pad, dimWhite);
        gg.fill(pad, h - pad - len, pad + 2, h - pad, dimWhite);
        gg.fill(w - pad - len, h - pad - 2, w - pad, h - pad, yellow);
        gg.fill(w - pad - 2, h - pad - len, w - pad, h - pad, yellow);

        // Top-left label plate: what this is, then where (ink plate, signal edge, location in paper white)
        String title = "// 战术全息测绘";
        String sub = Suite.location();
        int boxW = Math.max(mc.font.width(title), mc.font.width(sub)) + 22;
        int bx = 18, by = 16;
        gg.fill(bx, by, bx + boxW, by + 30, panelBg);
        gg.fill(bx, by, bx + 3, by + 30, yellow);
        gg.drawString(mc.font, title, bx + 10, by + 5, 0xFFB3B3B3, false);
        gg.drawString(mc.font, sub, bx + 10, by + 17, 0xFFFAFAFA, false);

        // Top-right key legend (clear of JourneyMap's bottom toolbar): paper key caps from the player's own bindings
        String[][] keys = {
            {JourneyMapBridge.keyName(JourneyMapBridge.fullscreenKey(), "J"), "关闭地图"},
            {JourneyMapBridge.keyName(JourneyMapBridge.waypointKey(), "B"), "新建信标"},
            {"滚轮", "缩放"}};
        int hw = 8;
        for (String[] k : keys) hw += mc.font.width(k[0]) + 6 + 4 + mc.font.width(k[1]) + 12;
        int hx = w - hw - 18, hy = 16;
        gg.fill(hx, hy, hx + hw, hy + 18, panelBg);
        int x = hx + 8;
        for (String[] k : keys) {
            int kw = mc.font.width(k[0]) + 6;
            gg.fill(x, hy + 3, x + kw, hy + 15, 0xFFFAFAFA);
            gg.drawString(mc.font, k[0], x + 3, hy + 5, 0xFF191919, false);
            x += kw + 4;
            gg.drawString(mc.font, k[1], x, hy + 5, 0xFFB3B3B3, false);
            x += mc.font.width(k[1]) + 12;
        }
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

    /** Last on-screen bounds of JourneyMap's minimap; reused while its UI state is momentarily inactive (a screen is open). */
    private static java.awt.geom.Rectangle2D lastMinimap;

    /** Bottom edge, in GUI pixels, of JourneyMap's own minimap where it overlaps the horizontal span [left, right] (GUI
     *  pixels): 0 when it is hidden or elsewhere, -1 when it is shown but its bounds cannot be read. UIState.displayBounds
     *  are screen pixels per the API; anything outside the window means another space, so that also counts as unreadable. */
    static int minimapBottom(int left, int right) {
        var a = api;
        if (a == null) return 0;
        try {
            if (!a.minimapEnabled()) { lastMinimap = null; return 0; }
            var state = a.getUIState(Context.UI.Minimap);
            var window = Minecraft.getInstance().getWindow();
            var b = state != null && state.active ? state.displayBounds : null;
            if (b != null && b.getWidth() > 0 && b.getHeight() > 0 && b.getMinX() >= 0 && b.getMinY() >= 0
                    && b.getMaxX() <= window.getWidth() + 1 && b.getMaxY() <= window.getHeight() + 1) lastMinimap = b;
            if (lastMinimap == null) return -1;
            double scale = window.getGuiScale();
            if (lastMinimap.getMaxX() / scale < left || lastMinimap.getMinX() / scale > right) return 0;
            return (int) Math.ceil(lastMinimap.getMaxY() / scale);
        } catch (Throwable ignored) {
            return -1;
        }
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
                if ((color & 0xFFFFFF) == 0) color = 0xFCEA00;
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
                .setColor(0xFCEA00)
                .setBackgroundColor(0x141414)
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
                    .setStrokeColor(0xFCEA00)
                    .setStrokeOpacity(0.88f)
                    .setStrokeWidth(2.4f)
                    .setFillColor(0xFCEA00)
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
                int color = state == 2 ? 0xFCEA00 : 0x06A2A2;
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
