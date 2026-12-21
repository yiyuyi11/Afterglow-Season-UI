package dev.afterglow.ui;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.*;
import java.util.StringJoiner;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.screen.ApricityScreen;
import dev.afterglow.season.SeasonPanel;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import com.mojang.realmsclient.RealmsMainScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ShareToLanScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

@Mod(value="afterglow_ui",dist=Dist.CLIENT)
public final class AfterglowUI {
    static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    private final KeyMapping open=new KeyMapping("赛季终端",KeyConflictContext.IN_GAME,
        com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,77,"Afterglow");
    private final KeyMapping purchase=new KeyMapping("采购中心",KeyConflictContext.IN_GAME,
        com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,295,"Afterglow");
    private final KeyMapping quests=new KeyMapping("任务",KeyConflictContext.IN_GAME,
        com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,73,"Afterglow");
    private final KeyMapping[] tabs={bind("活动",297),bind("寻访",296),bind("科技教程",85),bind("区块小队",91)};
    private static KeyMapping bind(String name,int code){
        return new KeyMapping(name,KeyConflictContext.IN_GAME,com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,code,"Afterglow");
    }
    private final KeyMapping radar=new KeyMapping("探索 HUD",KeyConflictContext.IN_GAME,
        com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,86,"Afterglow");
    private boolean openShop;private int entry=-1;
    private long nextRequest;
    private JsonObject recent;
    static AfterglowUI current;
    JsonObject catalog=new JsonObject(),comms=new JsonObject();
    private int mailTick;
    private boolean waitingForStatus;
    private static boolean escOpensTerminal=true,hudDefault=true,replaceOptions=false;
    private static boolean bypassPauseOnce=false;
    static float minimapScale=1.0f;
    static float minimapZoom=1.0f;
    private final KeyMapping mapGrow=bind("放大探索小地图",266), mapShrink=bind("缩小探索小地图",267);
    private final KeyMapping zoomIn=bind("小地图比例放大",93), zoomOut=bind("小地图比例缩小",92);
    private static final Path CONFIG_PATH=Path.of("config","afterglow-ui.json");
    private static String tracked="";
    private final KeyMapping chat=bind("聊天",72), boss=bind("讨伐雷达",298), dungeon=bind("副本雷达",299), pointer=bind("指针",342);
    private final FlightHud hud=new FlightHud(this::navigate,pointer,tabs[2],tabs[3],quests,chat,purchase,tabs[1],tabs[0],boss,dungeon,open);
    private Document toast;
    private long expires;
    private static void loadConfig(){
        try{
            if(Files.isRegularFile(CONFIG_PATH)){
                var o=JsonParser.parseString(Files.readString(CONFIG_PATH)).getAsJsonObject();
                if(o.has("replaceOptions"))replaceOptions=o.get("replaceOptions").getAsBoolean();
                if(o.has("hudDefault"))hudDefault=o.get("hudDefault").getAsBoolean();
                if(o.has("escOpensTerminal"))escOpensTerminal=o.get("escOpensTerminal").getAsBoolean();
                if(o.has("takeOverMinimap"))JourneyMapBridge.setTakeOverMinimap(o.get("takeOverMinimap").getAsBoolean());
                if(o.has("minimapScale"))minimapScale=Math.max(0.7f,Math.min(1.6f,o.get("minimapScale").getAsFloat()));
                if(o.has("minimapZoom"))minimapZoom=Math.max(0.5f,Math.min(2.5f,o.get("minimapZoom").getAsFloat()));
            }else saveConfig();
        }catch(Exception ignored){}
    }
    private static void saveConfig(){
        try{
            Files.createDirectories(CONFIG_PATH.getParent());
            var o=new JsonObject();
            o.addProperty("replaceOptions",replaceOptions);
            o.addProperty("hudDefault",hudDefault);
            o.addProperty("escOpensTerminal",escOpensTerminal);
            o.addProperty("takeOverMinimap",JourneyMapBridge.isTakeOverMinimap());
            o.addProperty("minimapScale",minimapScale);
            o.addProperty("minimapZoom",minimapZoom);
            Files.writeString(CONFIG_PATH,new GsonBuilder().setPrettyPrinting().create().toJson(o));
        }catch(Exception ex){LOG.warn("Cannot save Afterglow UI options",ex);}
    }
    public AfterglowUI(IEventBus bus){
        current=this;
        loadConfig();hud.enabled=hudDefault;
        SeasonPanel.display=this::receive;
        bus.addListener((RegisterKeyMappingsEvent e)->{e.register(chat);e.register(boss);e.register(dungeon);e.register(pointer);e.register(open);e.register(radar);e.register(purchase);e.register(quests);e.register(mapGrow);e.register(mapShrink);e.register(zoomIn);e.register(zoomOut);for(var k:tabs)e.register(k);});
        bus.addListener((RegisterClientReloadListenersEvent e)->e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)rm->{Suite.clearCache();Terminal.clearCache();}));
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::screenOpening);
        // Apricity may consume the pre-event before Screen.mouseScrolled runs.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST,this::scrollList);
        NeoForge.EVENT_BUS.addListener(this::clientCommands);
        NeoForge.EVENT_BUS.addListener(hud::layer);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,hud::message);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->{AtlasLink.clear();hide();tracked="";hud.logout();openShop=false;entry=-1;bypassPauseOnce=false;nextRequest=0;recent=null;catalog=new JsonObject();comms=new JsonObject();mailTick=0;waitingForStatus=false;});
    }
    private void clientCommands(RegisterClientCommandsEvent e){
        e.getDispatcher().register(Commands.literal("agui")
            .then(Commands.literal("esc").executes(ctx->{
                escOpensTerminal=!escOpensTerminal;
                saveConfig();
                var p=Minecraft.getInstance().player;
                if(p!=null)p.displayClientMessage(Component.literal("ESC 优先打开终末地终端已"+(escOpensTerminal?"开启（Shift+ESC 打开原版暂停）":"关闭（恢复原版 ESC）")),false);
                return 1;
            }))
            .then(Commands.literal("jm").executes(ctx->{
                boolean next=!JourneyMapBridge.isTakeOverMinimap();
                JourneyMapBridge.setTakeOverMinimap(next);
                saveConfig();
                var p=Minecraft.getInstance().player;
                if(p!=null)p.displayClientMessage(Component.literal("JourneyMap 小地图接管模式已"+(next?"开启（使用终末地小地图）":"关闭（恢复 JourneyMap 原生小地图）")),false);
                return 1;
            }))
            .then(Commands.literal("map").executes(ctx->{
                if(!JourneyMapBridge.openFullscreenMap()){
                    var p=Minecraft.getInstance().player;
                    if(p!=null)p.displayClientMessage(Component.literal("[协议终端] 未检测到 JourneyMap 模组"),false);
                }
                return 1;
            }))
            .then(Commands.literal("mapsize")
                .then(Commands.literal("small").executes(ctx->setMapSize(0.8f)))
                .then(Commands.literal("medium").executes(ctx->setMapSize(1.0f)))
                .then(Commands.literal("large").executes(ctx->setMapSize(1.35f)))
                .then(Commands.argument("scale",com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0.7f,1.6f))
                    .executes(ctx->setMapSize(com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx,"scale")))))
            .then(Commands.literal("mapzoom")
                .then(Commands.argument("zoom",com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0.5f,2.5f))
                    .executes(ctx->setMapZoom(com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx,"zoom"))))));
    }
    static String key(KeyMapping k){return k.getTranslatedKeyMessage().getString();}
    private int setMapZoom(float z){
        minimapZoom=Math.max(0.5f,Math.min(2.5f,Math.round(z*20f)/20f));
        saveConfig();
        var p=Minecraft.getInstance().player;
        int radius=(int)Math.round(46.0/minimapZoom);
        if(p!=null)p.displayClientMessage(Component.literal(String.format("[小地图] 地图比例 %.2fx（视野半径 %d 格，%s / %s 实时缩放）",minimapZoom,radius,key(zoomIn),key(zoomOut))),true);
        return 1;
    }
    private int setMapSize(float s){
        minimapScale=Math.max(0.7f,Math.min(1.6f,Math.round(s*20f)/20f));
        saveConfig();
        var p=Minecraft.getInstance().player;
        if(p!=null)p.displayClientMessage(Component.literal(String.format("[小地图] 尺寸 %.0f%%（%s / %s 实时调整）",minimapScale*100f,key(mapGrow),key(mapShrink))),true);
        return 1;
    }
    static void openVanillaPause(Minecraft mc){
        bypassPauseOnce=true;
        mc.setScreen(new PauseScreen(true));
    }
    private void scrollList(net.neoforged.neoforge.client.event.ScreenEvent.MouseScrolled.Pre e){
        var screen=e.getScreen();
        if(screen instanceof CommsScreen || screen instanceof SettingsBrowser || screen instanceof GraphicsDesk ||
            (screen instanceof Terminal terminal && terminal.missionWheel(e.getMouseX()))){
            if(screen.mouseScrolled(e.getMouseX(),e.getMouseY(),e.getScrollDeltaX(),e.getScrollDeltaY()))
                e.setCanceled(true);
        }
    }
    private void screenOpening(ScreenEvent.Opening e){
        // Restrict takeover to vanilla entry points. Never redirect children returning to Options.
        if(replaceOptions&&GraphicsDesk.matches(e.getNewScreen())&&!net.minecraft.client.gui.screens.Screen.hasShiftDown()){
            e.setNewScreen(new GraphicsDesk(e.getCurrentScreen(),e.getNewScreen().getClass().getName().startsWith("net.irisshaders.")));return;
        }
        if(SettingsBrowser.intercept(e))return;
        var parent=e.getCurrentScreen();
        if(replaceOptions && parent instanceof net.minecraft.client.gui.screens.TitleScreen
                && SettingsBrowser.supports(e.getNewScreen())&&!net.minecraft.client.gui.screens.Screen.hasShiftDown()){
            e.setNewScreen(new SettingsBrowser(e.getNewScreen(),parent));return;
        }
        if(replaceOptions && e.getNewScreen()!=null && e.getNewScreen().getClass()==OptionsScreen.class
            && (parent instanceof PauseScreen || parent instanceof net.minecraft.client.gui.screens.TitleScreen)
            && !net.minecraft.client.gui.screens.Screen.hasShiftDown()){
            var page=new Terminal(new JsonObject(),false,8,hud,false,this);
            page.settingsParent=parent;
            page.setPauseGame(parent.isPauseScreen());
            e.setNewScreen(page);
            return;
        }
        if(!(e.getNewScreen() instanceof PauseScreen))return;
        if(bypassPauseOnce){bypassPauseOnce=false;return;}
        var mc=Minecraft.getInstance();
        if(!escOpensTerminal || mc.player==null || mc.level==null)return;
        // Only a real in-game Esc press: never the focus-loss auto pause, a return from Options/Advancements/Stats,
        // F3+Esc or Shift+Esc, which all keep the vanilla pause screen.
        if(e.getCurrentScreen()!=null || !mc.isWindowActive())return;
        long win=mc.getWindow().getWindow();
        if(!InputConstants.isKeyDown(win,256) || InputConstants.isKeyDown(win,292)
            || InputConstants.isKeyDown(win,340) || InputConstants.isKeyDown(win,344))return;
        if(requestPanel(mc,false,-2))e.setCanceled(true);
    }
    private void navigate(int icon){
        var mc=Minecraft.getInstance();
        if(mc.player==null)return;
        requestPanel(mc,icon==4,switch(icon){case 0->3;case 1->4;case 5->2;case 6->1;case 7->0;case 9->-2;case 8->6;default->-1;});
    }
    /** Only the network command is rate limited. Navigation is always local. */
    private boolean requestPanel(Minecraft mc,boolean market,int page){
        var con=mc.getConnection();
        boolean online=!mc.hasSingleplayerServer()&&con!=null && con.hasChannel(SeasonPanel.TYPE) && con.getCommands().getRoot().getChild("season")!=null;
        long now=System.nanoTime();
        boolean cached=online&&recent!=null;
        JsonObject initial=cached?recent:placeholder(online);
        openPanel(initial,market,page,false);
        if(online&&now>=nextRequest){
            nextRequest=now+1_000_000_000L;
            waitingForStatus=true;
            con.sendCommand("season");
        }
        return true;
    }
    private JsonObject placeholder(boolean online){
        var stub=new JsonObject();
        stub.addProperty("op","status");
        stub.addProperty("node","srv-aero");
        stub.addProperty("active",false);
        stub.addProperty("owned",false);
        stub.addProperty("points",0);
        stub.addProperty("price",0);
        stub.addProperty("reward","");
        stub.addProperty("notice","未连接跨服赛季中枢");
        stub.add("rows",new JsonArray());
        if(online){
            stub.addProperty("loading",true);
            stub.addProperty("points",0);stub.addProperty("price",0);
            stub.addProperty("notice","正在同步赛季数据");
        }
        return stub;
    }
    private boolean wasAlt;
    private void hide(){if(toast!=null){toast.remove();toast=null;}}
    private void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(toast!=null && (System.nanoTime()>expires || mc.options.hideGui || mc.screen!=null))hide();
        if(mc.player==null||mc.level==null){hud.close();return;}
        if(waitingForStatus&&System.nanoTime()>nextRequest+5_000_000_000L){
            waitingForStatus=false;
            if(mc.screen instanceof Terminal t && t.data.has("loading"))t.update(placeholder(false),true);
            if(mc.screen instanceof OrbitHub h && h.data.has("loading"))h.update(placeholder(false),true);
        }
        while(mapGrow.consumeClick()){setMapSize(minimapScale+0.15f);}
        while(mapShrink.consumeClick()){setMapSize(minimapScale-0.15f);}
        while(zoomIn.consumeClick()){setMapZoom(minimapZoom+0.25f);}
        while(zoomOut.consumeClick()){setMapZoom(minimapZoom-0.25f);}
        if(radar.consumeClick())hud.enabled=!hud.enabled;
        boolean alt=FlightHud.held(pointer);
        hud.input(mc,alt&&!wasAlt&&mc.isWindowActive(),chat.consumeClick());
        wasAlt=alt;
        hud.tick(mc,tracked);
        boolean market=purchase.consumeClick();
        int page=dungeon.consumeClick()?6:open.consumeClick()?-2:boss.consumeClick()?0:-1;
        for(int i=0;i<tabs.length;i++)if(tabs[i].consumeClick())page=i+1;
        if((quests.consumeClick()||market||page!=-1) && mc.screen==null)requestPanel(mc,market,page);
        if(mc.screen instanceof Terminal t)t.timeout();
        if(mc.screen instanceof CommsScreen box)box.pulse();
        else if(mc.player!=null&&++mailTick%600==70&&mc.getConnection()!=null&&mc.getConnection().getCommands().getRoot().getChild("agmail")!=null)mc.getConnection().sendCommand("agmail");
    }
    private void receive(String json){
        var mc=Minecraft.getInstance();
        if(mc.player==null)return;
        var data=JsonParser.parseString(json).getAsJsonObject();
        if("chart".equals(data.get("op").getAsString())){AtlasLink.chart=data;return;}
        if("quotes".equals(data.get("op").getAsString())){AtlasLink.prices=data;AtlasLink.received=System.currentTimeMillis();return;}
        if("postNote".equals(data.get("op").getAsString())){
            String msg=SeasonDeck.t(data,"note");
            if(mc.screen instanceof CommsScreen box)box.note(msg);else mc.player.displayClientMessage(Component.literal(msg),true);
            return;
        }
        if("comms".equals(data.get("op").getAsString())){
            if(data.has("unreadDM")&&data.get("unreadDM").getAsInt()>(comms.has("unreadDM")?comms.get("unreadDM").getAsInt():0))
                mc.player.displayClientMessage(Component.literal("收到跨服私信   [ M → H → P ]"),true);
            int n=CommsScreen.unread(data);
            if(n>CommsScreen.unread(comms))mc.player.displayClientMessage(Component.literal("通讯   /   "+n+" 封未读邮件    [ M → H ]"),true);
            comms=data;
            if(mc.screen instanceof CommsScreen box)box.refresh(data);
            if(mc.screen instanceof OrbitHub hub)hub.refreshLabels();
            return;
        }
        if("catalog".equals(data.get("op").getAsString())){
            catalog=data;
            if(mc.screen instanceof Terminal t&&t.deck!=null)t.deck.update(data);
            if(mc.screen instanceof OrbitHub h)h.refreshLabels();
            return;
        }
        hud.sync(data,tracked);
        if("hud".equals(data.get("op").getAsString()))return;
        boolean status="status".equals(data.get("op").getAsString());
        boolean requested=status&&waitingForStatus;
        if(status)waitingForStatus=false;
        if(data.has("rows")&&data.has("points")&&data.has("owned"))recent=data;
        hide();
        if(mc.screen instanceof OrbitHub h && status){h.update(data,false);return;}
        if(mc.screen instanceof Terminal t){
            if(requested&&t.pending!=0)return;
            t.update(data,false);return;
        }
        if(requested)return;
        if(data.get("op").getAsString().equals("status") && mc.screen==null){
            openPanel(data,openShop,entry,false);openShop=false;entry=-1;return;
        }
        if(mc.screen!=null || mc.options.hideGui)return;
        toast=Document.create("afterglow/season.html");
        if(toast==null)return;
        // Only three hub outcomes reach this notice (hub.py, Season.Bridge.reply): a finished quest (op event, notice
        // "已完成 <title>"), an exchange (op buy, "兑换成功") or a refused one (op buy, "积分不足" / "已拥有"). Others stay neutral.
        String op=SeasonDeck.t(data,"op"), notice=SeasonDeck.t(data,"notice").strip();
        String kind=op.equals("event")&&notice.startsWith("已完成")?"done":!op.equals("buy")?"note"
            :notice.equals("兑换成功")?"gain":notice.equals("积分不足")||notice.equals("已拥有")?"warn":"note";
        java.util.function.UnaryOperator<String> esc=v->v.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
        var finished=new java.util.ArrayList<String>();
        for(String name:notice.split("已完成"))if(!name.isBlank())finished.add(name.strip());
        var rows=new StringBuilder();var paid=new java.util.HashSet<String>();int goals=0,reward=0;
        if(kind.equals("done")&&data.get("rows") instanceof JsonArray all)for(var e:all){
            var r=e.getAsJsonObject();String quest=SeasonDeck.t(r,"quest");
            if(!finished.contains(quest))continue;
            if(paid.add(quest)&&r.has("reward"))reward+=r.get("reward").getAsInt();
            if(++goals<=4)rows.append("<div class=\"obj\"><i></i><span class=\"l\">").append(esc.apply(SeasonDeck.t(r,"label")))
                .append("</span><span class=\"n\">").append(SeasonDeck.t(r,"current")).append(" / ").append(SeasonDeck.t(r,"target")).append("</span></div>");
        }
        if(kind.equals("gain"))rows.append("<div class=\"obj\"><i></i><span class=\"l\">称号 · ").append(esc.apply(SeasonDeck.t(data,"reward"))).append("</span><span class=\"n\">赛季摘要</span></div>");
        // A resource pack's older season.html may lack the newer fields; those writes are skipped.
        var notePage=toast;
        java.util.function.BiConsumer<String,String> put=(id,v)->{var el=notePage.getElementById(id);if(el!=null)el.setTextContent(v);};
        var noteRoot=notePage.getElementById("toast");
        if(noteRoot!=null)noteRoot.setClassName("season "+kind);
        for(String field:new String[]{"title","code","wallet"})put.accept(field,SeasonDeck.t(data,field));
        put.accept("offer",kind.equals("done")?String.join("、",finished):kind.equals("gain")?SeasonDeck.t(data,"reward"):notice);
        put.accept("tally",kind.equals("done")?goals+" / "+goals:kind.equals("gain")?SeasonDeck.t(data,"price"):"");
        put.accept("gain",kind.equals("done")&&reward>0?"+"+reward:kind.equals("gain")?"−"+SeasonDeck.t(data,"price"):"");
        var objectives=notePage.getElementById("progress");
        if(objectives!=null)objectives.setInnerHTML(rows.toString());
        put.accept("key",key(kind.equals("gain")?purchase:quests).toUpperCase(java.util.Locale.ROOT));
        toast.markDirty(7);expires=System.nanoTime()+8_000_000_000L;
    }
    private void openPanel(JsonObject snapshot,boolean shop,int page,boolean sample){
        var mc=Minecraft.getInstance();
        if(page==-2)mc.setScreen(new OrbitHub(this,snapshot,sample));
        else mc.setScreen(new Terminal(snapshot,shop,page,hud,sample,this));
    }

    /** The hub is a live AUI document. Keep the existing transaction and quest handlers. */
    // AUI 1.3.2 detaches documents without freeing canvas backing stores.
    // Release only the terminal's own surfaces after the last frame, on the render thread.
    static void retire(Document doc){
        if(doc==null)return;
        try{
            var type=com.sighs.apricityui.element.Canvas.class;
            var resize=type.getDeclaredMethod("resizeRasterSurface",int.class,int.class);
            var staging=type.getDeclaredField("uploadStaging");
            if(!resize.trySetAccessible()||!staging.trySetAccessible())return;
            for(var el:new java.util.ArrayList<>(doc.getElements())){
                if(el instanceof com.sighs.apricityui.element.Canvas canvas){
                    resize.invoke(canvas,1,1);
                    staging.set(canvas,null);
                }
            }
        }catch(ReflectiveOperationException|RuntimeException ex){LOG.debug("Canvas cleanup unavailable",ex);}
    }
    public static final class OrbitHub extends ApricityScreen {
        private final AfterglowUI owner;
        private JsonObject data;
        private boolean sample;
        void update(JsonObject value,boolean preview){data=value;sample=preview;if(bound!=null){refreshLabels();bound.markDirty(7);}}
        private Document bound;
        private long generation=-1;
        private int focus;
        /** System menu (power button / P): 0 closed, 1 menu, 2 exit confirmation. pick is the highlighted row; settle is
         *  when a closing menu leaves the page; leaving holds input once an exit has been confirmed. */
        private int menu,pick;
        private long settle;
        private boolean returningFromConfirm;
        private boolean leaving;
        OrbitHub(AfterglowUI owner,JsonObject data,boolean sample){
            super("afterglow/orbit.html");
            this.owner=owner;this.data=data;this.sample=sample;
            setPauseGame(false);setShowDefaultBackground(false);
        }
        private void label(String id,String value){bound.getElementById(id).setTextContent(value);}
        private void bind(String id,Runnable action){bound.getElementById(id).addEventListener("click",event->action.run());}
        private String value(String key,String fallback){
            return data.has(key)&&data.get(key).isJsonPrimitive()?data.get(key).getAsString():fallback;
        }
        private void open(int index){

            int page=switch(index){case 2->2;case 3->3;case 4->1;case 5->4;case 6->0;case 7->6;default->-1;};
            var child=new Terminal(data,index==1,page,owner.hud,sample,owner);
            child.fromHub=true;
            minecraft.setScreen(child);
        }
        private void mail(){minecraft.setScreen(new CommsScreen(owner.comms,()->owner.openPanel(data,false,-2,false)));}
        private void pass(){var child=new Terminal(data,false,9,owner.hud,sample,owner);child.fromHub=true;minecraft.setScreen(child);}
        private void settings(){var child=new Terminal(data,false,8,owner.hud,sample,owner);child.fromHub=true;minecraft.setScreen(child);}
        private void select(int next){
            bound.getElementById("tile"+focus).setInlineStyleProperty("border-left-width","0px");
            focus=Math.floorMod(next,8);
            bound.getElementById("tile"+focus).setInlineStyleProperty("border-left","3px solid #fcea00");
        }
        /** Opens, swaps or closes the system menu. While it is up a single-player world pauses, as under the vanilla
         *  pause menu; children opened from it (options, advancements, statistics, LAN) come back to it. */
        private void system(int next){
            if(leaving||next==menu)return;
            if(menu==0)pick=0;
            returningFromConfirm=menu==2&&next==1;
            settle=next==0?System.nanoTime()+180_000_000L:0;
            menu=next;
            setPauseGame(next!=0);
            paintSystem();
        }
        private void back(){system(menu==2?1:0);}
        private boolean lanReady(){return minecraft.hasSingleplayerServer()&&!minecraft.getSingleplayerServer().isPublished();}
        private void step(int d){
            int next=pick;
            do next=Math.floorMod(next+d,8);while(next==5&&!lanReady());
            int previous=pick;
            pick=next;
            if(bound!=null){
                boolean ready=lanReady();
                paintRow(previous,ready);
                paintRow(pick,ready);
            }
        }
        private void paintRow(int i,boolean ready){
            bound.getElementById("sys"+i).setClassName("lrow"+(i==7?" warn":"")+(i==5&&!ready?" is-dis":"")+(i==pick?" on":""));
        }
        /** Same targets as the vanilla pause menu; the vanilla screens get this hub as their parent screen. */
        private void choose(int row){
            if(leaving||menu!=1||row==5&&!lanReady())return;
            pick=row;
            switch(row){
                case 0 -> onClose();
                case 1 -> settings();
                case 2 -> minecraft.setScreen(new OptionsScreen(this,minecraft.options));
                case 3 -> minecraft.setScreen(new AdvancementsScreen(minecraft.player.connection.getAdvancements(),this));
                case 4 -> minecraft.setScreen(new StatsScreen(this,minecraft.player.getStats()));
                case 5 -> minecraft.setScreen(new ShareToLanScreen(this));
                case 6 -> openVanillaPause(minecraft);
                default -> system(2);
            }
        }
        /** PauseScreen's disconnect button (1.21.1): an unsent chat report is offered first, then onDisconnect. It runs as
         *  the next client task, outside the AUI click dispatch, because leaving tears this document down. */
        private void leave(){
            if(leaving||menu!=2)return;
            leaving=true;
            minecraft.tell(()->minecraft.getReportingContext().draftReportHandled(minecraft,this,this::disconnect,true));
        }
        /** PauseScreen.onDisconnect, step for step. */
        private void disconnect(){
            var mc=minecraft;
            if(mc.level==null)return;
            boolean local=mc.isLocalServer();
            ServerData server=mc.getCurrentServer();
            mc.level.disconnect();
            if(local)mc.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
            else mc.disconnect();
            var title=new TitleScreen();
            if(local)mc.setScreen(title);
            else if(server!=null&&server.isRealm())mc.setScreen(new RealmsMainScreen(title));
            else mc.setScreen(new JoinMultiplayerScreen(title));
        }
        /** The overlay's classes on #sysMenu drive every entrance and exit; the labels follow the live session. */
        private void paintSystem(){
            if(bound==null)return;
            bound.getElementById("sysMenu").setClassName(menu==1?(returningFromConfirm?"sysm resume":"sysm open"):menu==2?"sysm ask":settle!=0?"sysm gone":"sysm off");
            if(menu==0)return;
            var lan=minecraft.getSingleplayerServer();
            var server=minecraft.getCurrentServer();
            boolean local=minecraft.isLocalServer(),published=lan!=null&&lan.isPublished(),realm=server!=null&&server.isRealm(),ready=lanReady();
            String where=lan!=null?lan.getWorldData().getLevelName():server!=null?server.name:"—";
            label("sysMode",lan==null?realm?"Realms":"多人服务器":published?"单人世界   ·   局域网":"单人世界");
            label("sysWorld",where);
            bound.getElementById("sysState").setClassName(lan!=null&&!published?"row-x st":"row-x st warn");
            label("sysStateText",lan==null?"服务器上的世界不会暂停":published?"已对局域网开放，世界不会暂停":"游戏已暂停");
            for(int i=0;i<8;i++)paintRow(i,ready);
            bound.getElementById("sysLan").setClassName(ready?"aux":"aux nt");
            label("sysLan",ready?"OPEN TO LAN":lan==null?"仅单人世界可用":"已开放   ·   端口 "+lan.getPort());
            label("sysQuit",local?"保存并退出到标题":"断开连接");
            bound.getElementById("sysQuitAux").setClassName(local?"aux":"aux nt");
            label("sysQuitAux",local?"SAVE & QUIT":where);
            label("sysAskCn",local?"保存并退出到标题":"断开连接");
            label("sysAskEn",local?"SAVE AND QUIT TO TITLE   ·   单人世界":realm?"DISCONNECT   ·   REALMS":"DISCONNECT   ·   多人服务器");
            label("sysAskText",local?"世界「"+where+"」会先保存，再回到标题画面。保存需要几秒，期间请不要关闭游戏。"
                :"将断开与「"+where+"」的连接，回到"+(realm?"Realms 列表":"多人游戏列表")+"。服务器上的世界会继续运行。");
            label("sysAskKind",local?"世界":"服务器");
            label("sysAskFrom",where);
            label("sysAskTo",local?"标题画面":realm?"Realms":"多人游戏");
            label("sysAskTag",local?"离开世界":"离开服务器");
            label("sysAskOk",local?"保存并退出":"断开连接");
        }
        @Override public void tick(){
            super.tick();
            if(settle!=0&&System.nanoTime()>=settle){settle=0;paintSystem();}
        }
        @Override public void removed(){
            var old=bound;
            bound=null;
            super.removed();
            retire(old);
        }
        @Override protected void init(){
            super.init();
            var doc=getLinkedDocument();
            if(doc==null)return;
            leaving=false;
            if(doc!=bound||generation!=doc.getRefreshGeneration()){
                bound=doc;generation=doc.getRefreshGeneration();
                for(int i=0;i<8;i++){int n=i;bind("tile"+n,()->open(n));}
                bind("launch",this::onClose);bind("close",this::onClose);
                bind("pause",this::settings);bind("openPass",this::pass);
                bind("notice",()->open(0));bind("mail",this::mail);
                bind("power",()->system(1));bind("sysScrim",this::back);bind("sysClose",()->system(0));
                bind("sysAskClose",()->system(1));bind("sysAskNo",()->system(1));bind("sysAskYes",this::leave);
                for(int i=0;i<8;i++){int n=i;bind("sys"+n,()->choose(n));}
            }
            refreshLabels();
            paintSystem();
        }
        private void refreshLabels(){
            // The notice pip and underline show only while mail is unread (styled by #mail.unread in orbit.html).
            bound.getElementById("mail").setClassName(CommsScreen.unread(owner.comms)>0?"iconbtn unread":"iconbtn");
            var p=minecraft.player;
            if(p==null)return;
            var dim=p.level().dimension().location();
            String world=switch(dim.toString()){
                case "minecraft:overworld"->"主世界";case "rocketnautics:deep_space"->"深空";
                case "afterglow:verdigris"->"铜锈星";case "afterglow:cinnabar"->"朱砂星";
                case "twilightforest:twilight_forest"->"暮林星";default->dim.getPath();
            };
            label("world",world);
            label("coords","X "+p.getBlockX()+"    Y "+p.getBlockY()+"    Z "+p.getBlockZ());
            // Identity: an avatar circle with the initial, the name and where the session runs.
            String name=p.getGameProfile().getName();
            var server=minecraft.getCurrentServer();
            label("pilot",name);
            label("pilotMark",name.isEmpty()?"·":name.substring(0,1).toUpperCase(java.util.Locale.ROOT));
            label("pilotWhere","PILOT   ·   "+(minecraft.hasSingleplayerServer()?"单人世界":server!=null?server.name:"—"));
            // The capsule carries the resource only: grouped like the mission page, the unit as a separate quiet label.
            label("wallet",sample?"预览":Terminal.group(value("points","—")));
            label("currency",sample?"":"积分");
            label("node",sample?"本地预览":"srv-aero".equals(value("node",""))?"航空学服":value("node","LOCAL"));
            var notice=value("notice","");
            label("news",notice.isBlank()?value("offer","暂无公告"):notice);
            long hours=Math.max(0,(data.has("ends")?data.get("ends").getAsLong():0)-java.time.Instant.now().getEpochSecond())/3600;
            label("remaining",sample?"本地预览":hours==0?"不足一小时":hours/24+"天 "+hours%24+"小时");
            if(!sample && (!data.has("active")||!data.get("active").getAsBoolean()))label("remaining","赛季关闭");
            if(data.has("loading")){label("remaining","同步中");label("wallet","—");}
            label("resume",p.isPassenger()?"返回驾驶席":"返回游戏");
            String title=value("title","霜穹协议").split("[ ·｜|]")[0];
            label("seasonTitle",title.length()>7?"赛季协议":title);
            int cleared=0,total=0;
            if(data.has("rows")&&data.get("rows").isJsonArray())for(var row:data.getAsJsonArray("rows")){
                var q=row.getAsJsonObject();
                if(!q.has("target")||!q.has("current")||q.get("target").getAsInt()<=0)continue;
                total++;
                if(q.get("current").getAsInt()>=q.get("target").getAsInt())cleared++;
            }
            label("cleared",String.format(java.util.Locale.ROOT,"%02d",cleared));
            label("total","已完成   /   "+total+" 项");
            bound.getElementById("progress").setInlineStyleProperty("width",(total==0?0:100*cleared/total)+"%");
            var info=minecraft.getConnection()==null?null:minecraft.getConnection().getPlayerInfo(p.getUUID());
            label("network","NODE   "+value("node","LOCAL").toUpperCase(java.util.Locale.ROOT)
                +(info==null?"":"     /     PING   "+info.getLatency()+" MS"));
            label("tracked",tracked.isBlank()?"选择任务开始追踪":tracked);
            String art=switch(dim.toString()){
                case "afterglow:verdigris"->"verdigris";
                case "afterglow:cinnabar"->"cinnabar";
                default->"gloam";
            };
            bound.getElementById("landscape").setAttribute("src",art+".png");
            label("atlasEn",art.toUpperCase(java.util.Locale.ROOT));
            label("atlasCn",switch(art){case "verdigris"->"铜锈星";case "cinnabar"->"朱砂星";default->"暮林星";});
            label("state",p.isPassenger()?"已登乘   /   ON BOARD":"星图档案   /   SURVEY");
            label("time",String.format(java.util.Locale.ROOT,"%02d ∶ %02d",((p.level().getDayTime()/1000)+6)%24,(p.level().getDayTime()%1000)*60/1000));
            label("count",data.has("rows")&&data.get("rows").isJsonArray()?Integer.toString(data.getAsJsonArray("rows").size()):"—");
            if(owner.catalog.has("catalog")){
                var definition=owner.catalog.getAsJsonObject("catalog");
                label("wallet",Terminal.group(SeasonDeck.t(owner.catalog,"points")));
                label("currency",SeasonDeck.text(definition,"currency","积分"));
                label("seasonTitle",SeasonDeck.t(definition,"name"));
                label("news",SeasonDeck.t(definition,"description"));
                // The timer pill keeps a status; the catalog subtitle replaces the sample English line above the title.
                label("remaining","赛季进行中");
                label("seasonEn",SeasonDeck.t(definition,"subtitle"));
                int claimed=0;
                for(var row:definition.getAsJsonArray("missions")){
                    String id=SeasonDeck.t(row.getAsJsonObject(),"id");
                    if(owner.catalog.getAsJsonObject("values").get(id).getAsInt()>0)claimed++;
                }
                label("cleared",String.format(java.util.Locale.ROOT,"%02d",claimed));
                bound.getElementById("progress").setInlineStyleProperty("width",(100*claimed/definition.getAsJsonArray("missions").size())+"%");
                label("node","赛季服务");label("count",""+definition.getAsJsonArray("missions").size());
            }
            select(focus);
        }
        @Override public boolean keyPressed(int key,int scan,int mods){
            if(key==256&&(mods&1)!=0){openVanillaPause(minecraft);return true;}
            if(menu!=0)return systemKey(key,scan,mods);
            if(key==256){onClose();return true;}
            if(key==80){system(1);return true;}
            if(key==258||key==265||key==264){select(focus+((key==265||(mods&1)!=0)?-1:1));return true;}
            if(key==257||key==335){open(focus);return true;}
            if(key==72){mail();return true;}
            if(key==48){pass();return true;}
            if(key==57){settings();return true;}
            if(key>=49&&key<=56){open(key-49);return true;}
            return super.keyPressed(key,scan,mods);
        }
        /** Keys while the system menu is up: arrows / Tab move, Enter or Space opens, digits pick a row, Esc steps back one
         *  layer (confirmation → menu → hub). The hub's own shortcuts are held back. */
        private boolean systemKey(int key,int scan,int mods){
            if(leaving)return true;
            if(menu==2){
                if(key==257||key==335)leave();
                else if(key==256)system(1);
                return true;
            }
            if(key==256||key==80)system(0);
            else if(key==264||key==265||key==258)step(key==265||key==258&&(mods&1)!=0?-1:1);
            else if(key==257||key==335||key==32)choose(pick);
            else if(key>=49&&key<=56)choose(key-49);
            else return super.keyPressed(key,scan,mods);
            return true;
        }
    }

    public static final class Terminal extends ApricityScreen {
        /** sample.json, parsed once per resource load. */
        private static JsonObject reference;
        private static final com.google.gson.Gson GSON=new com.google.gson.Gson();
        private static final java.util.Map<String,String[][]> panelNodes=new java.util.HashMap<>();
        private static JsonObject metadata;
        private int lastProduct=-1;
        private static boolean referenceMissing;
        private JsonObject data;
        private Document bound;
        private long boundGen;
        private boolean store,sample,confirm,stale;
        private String sampleTrack="season_protocol:joint";
        private int cat,tab,shelf,selected;
        private long pending;
        private final String[] cats={"ALL","主线","赛季","副本","事件"};
        /** One quest as the mission page draws it; info carries the display fields (a sample.json entry, or a summary of the hub rows). */
        private record Quest(String id,boolean done,String cat,String title,JsonObject info){}
        /** roster: every quest, unfinished first. list: the current category. entries: the visible list order, quest
         *  indexes into list and -1 / -2 for the "进行中" / "已完成" section headers; each entry takes one list slot. */
        private final java.util.List<Quest> list=new java.util.ArrayList<>(),roster=new java.util.ArrayList<>();
        private final java.util.List<Integer> entries=new java.util.ArrayList<>();
        private final int[] counts=new int[5];
        /** pass: reading column entrance, 0 on open then 1 / 2 per newly shown quest (alternating keyframe names replay it).
         *  listPass: the same for the list rows (category switch, quests arriving after open); rowsPass: the value last applied.
         *  tick: 1 / 2 flips when the shown protocol points change. */
        private int finished,pass=-1,listPass,rowsPass,tick;
        private boolean painted,listed;
        private String shown="",objectives="",shownPoints="";
        private static final int SLOTS=10;
        private static final java.util.regex.Pattern DAYS=java.util.regex.Pattern.compile("^(\\d+)天");
        private static final java.time.format.DateTimeFormatter STAMP=java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm").withZone(java.time.ZoneId.systemDefault());
        private final FlightHud playerHud;
        private final AfterglowUI keys;
        private Suite suite;
        private int firstRadar;
        private boolean fromHub;
        private boolean enteredViaSuite;
        private final String design;
        private final java.util.List<String[]> nodes=new java.util.ArrayList<>();
        private int pool,section=1,period=1,product=5;
        private boolean overlay;
        private boolean cfgHud,cfgMap,cfgEsc;
        private float cfgSize,cfgZoom;
        private void route(boolean market,int index){
            if(pending!=0)return;
            var child=new Terminal(data,market,index,playerHud,sample,keys);
            child.fromHub=fromHub;
            minecraft.setScreen(child);
        }
        private void back(){
            if(pending!=0)return;
            if(settingsParent!=null)minecraft.setScreen(settingsParent);
            else if(fromHub)keys.openPanel(data,false,-2,sample);
            else onClose();
        }
        private net.minecraft.client.gui.screens.Screen settingsParent;
        private boolean cfgTake;
        private ClientPreferences preferences;
        private String focusRow="take";
        private static final String[] SECTIONS={"v-disp","v-ui","v-keys","v-comm","v-acct"};
        private static final String[][] ROWS={
            {"fov","bob","gamma","vsync","shadow"},
            {"take","esc","hud","jm","msize","zoom"},
            {"sense","invert","jump","sprint","sneak"},
            {"opacity","scale","colors","links","subtitles"},{}
        };
        private static final java.util.Set<String> STEPPERS=java.util.Set.of("fov","gamma","sense","opacity","scale","msize","zoom");
        private void readSettings(){
            cfgHud=playerHud.enabled;cfgMap=JourneyMapBridge.isTakeOverMinimap();
            cfgEsc=escOpensTerminal;cfgSize=minimapScale;cfgZoom=minimapZoom;
            cfgTake=replaceOptions;
            preferences=new ClientPreferences(minecraft.options);
        }
        private void applySettings(){
            if(playerHud.enabled!=cfgHud)playerHud.enabled=hudDefault=cfgHud;
            if(cfgMap!=JourneyMapBridge.isTakeOverMinimap())JourneyMapBridge.setTakeOverMinimap(cfgMap);
            escOpensTerminal=cfgEsc;minimapScale=cfgSize;minimapZoom=cfgZoom;replaceOptions=cfgTake;
            preferences.apply(minecraft.options);
            saveConfig();paint();
        }
        private void section(int index){
            section=Math.floorMod(index,SECTIONS.length);
            focusRow=ROWS[section].length==0?"":ROWS[section][0];
            pick("cat",SECTIONS[section]);paint();
        }
        private void adjust(String field,int direction){
            focusRow=field;
            switch(field){
                case "take" -> cfgTake=!cfgTake;
                case "esc" -> cfgEsc=!cfgEsc;
                case "hud" -> cfgHud=!cfgHud;
                case "jm" -> cfgMap=!cfgMap;
                case "msize" -> cfgSize=Math.clamp(Math.round(cfgSize*100)+15*direction,70,160)/100f;
                case "zoom" -> cfgZoom=Math.clamp(Math.round(cfgZoom*100)+25*direction,50,250)/100f;
                default -> preferences.adjust(field,direction);
            }
            paint();
        }
        private boolean changed(String id){
            return switch(id){
                case "take" -> cfgTake!=replaceOptions;
                case "esc" -> cfgEsc!=escOpensTerminal;
                case "jm" -> cfgMap!=JourneyMapBridge.isTakeOverMinimap();
                case "hud" -> cfgHud!=playerHud.enabled;
                case "msize" -> cfgSize!=minimapScale;
                case "zoom" -> cfgZoom!=minimapZoom;
                default -> preferences.dirty(id);
            };
        }
        private void paintSettings(){
            int changes=0;
            for(var n:nodes){
                if(!"row".equals(n[4]))continue;
                String key=n[5].substring(3);
                String label=switch(key){
                    case "take" -> cfgTake?"开启":"关闭";
                    case "esc" -> cfgEsc?"开启":"关闭";
                    case "jm" -> cfgMap?"开启":"关闭";
                    case "hud" -> cfgHud?"开启":"关闭";
                    case "msize" -> Math.round(cfgSize*100)+"%";
                    case "zoom" -> Math.round(cfgZoom*100)+"%";
                    default -> preferences.label(key);
                };
                boolean dirty=changed(key);
                if(dirty)changes++;
                txt("val-"+n[5],label);
                cls(n[0],"opt"+(key.equals(focusRow)?" on":"")+(dirty?" changed":""));
                if(STEPPERS.contains(key)){
                    double pos=switch(key){
                        case "msize" -> (cfgSize-.7)/.9;
                        case "zoom" -> (cfgZoom-.5)/2;
                        default -> preferences.ratio(key);
                    };
                    bound.getElementById("quickFill-"+key).setInlineStyleProperty("width",Math.round(1000*pos)/10.0+"%");
                }else cls("sw-"+key,"switch"+("开启".equals(label)?" on":""));
            }
            for(var n:nodes)if("row".equals(n[3]))cls(n[0],n[0].equals("ds-"+focusRow)?"ds":"ds off");
            txt("pend-n",""+changes);
            cls("pend",changes==0?"off":"pend");
            cls("apply",changes==0?"act sm":"act sm ready");
            var window=minecraft.getWindow();
            txt("resolution",window.getWidth()+" × "+window.getHeight()+"  /  GUI "+(int)window.getGuiScale());
            cls("systemInfo",section==4?"ds":"ds off");
            txt("pv-s",cfgHud?"开启":"关闭");txt("pv-a",cfgTake?"已接管":"默认");txt("pv-m",Math.round(cfgSize*100)+"%");
        }
        private void nativePage(String key){
            if(key.equals("graphics")||key.equals("shaders")){minecraft.setScreen(new GraphicsDesk(this,key.equals("shaders")));return;}
            var o=minecraft.options;
            net.minecraft.client.gui.screens.Screen next=switch(key){
                case "video" -> new VideoSettingsScreen(this,minecraft,o);
                case "audio" -> new SoundOptionsScreen(this,o);
                case "controls" -> new net.minecraft.client.gui.screens.options.controls.ControlsScreen(this,o);
                case "chat" -> new ChatOptionsScreen(this,o);
                case "access" -> new AccessibilityOptionsScreen(this,o);
                default -> new OptionsScreen(this,o);
            };
            minecraft.setScreen(key.equals("native")?next:new SettingsBrowser(next,this));
        }
        private boolean settingsKey(int k){
            if(k==293){nativePage("native");return true;}
            if(k==71||k==73){nativePage(k==71?"graphics":"shaders");return true;}
            if(k==65){nativePage("browser");return true;}
            if(k==81||k==69){section(section+(k==81?-1:1));return true;}
            var rows=ROWS[section];
            if(rows.length==0)return false;
            if(k==264||k==265){
                int index=java.util.Arrays.asList(rows).indexOf(focusRow);
                focusRow=rows[Math.floorMod(index+(k==264?1:-1),rows.length)];
                paint();return true;
            }
            if(k==263||k==262||k==32){
                if(k==32||STEPPERS.contains(focusRow)||bound.getElementById("val-ds-"+focusRow).getTextContent().equals(k==263?"开启":"关闭"))
                    adjust(focusRow,k==263?-1:1);
                return true;
            }
            return false;
        }
        private void bindDesign(){
            nodes.clear();
            lastProduct=-1;
            try{
                if(metadata==null)try(var in=minecraft.getResourceManager().openAsReader(net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/panels.json"))){
                    metadata=JsonParser.parseReader(in).getAsJsonObject();
                }
                for(var node:panelNodes.computeIfAbsent(design,key->GSON.fromJson(metadata.get(key),String[][].class))){
                    nodes.add(node);
                    if(!node[2].isEmpty()||!node[4].isEmpty())click(node[0],()->action(node));
                }
            }catch(java.io.IOException|RuntimeException ex){LOG.error("Panel resource failure",ex);return;}
            if(store){
                click("pay",this::checkout);
                click("sync",()->{if(!sample)request("season");});
            }
            if(design.equals("settings")){
                if(preferences==null)readSettings();
                pick("cat",SECTIONS[section]);
                var drag=new SettingsDrag(bound);
                for(String key:STEPPERS){
                    drag.bind("slide-"+key,(ratio,release)->{
                        focusRow=key;
                        if(key.equals("msize"))cfgSize=(70+Math.round(90*ratio))/100f;
                        else if(key.equals("zoom"))cfgZoom=(50+Math.round(200*ratio))/100f;
                        else preferences.slide(key,ratio);
                        paint();
                    });
                    for(int dir:new int[]{-1,1}){
                        bound.getElementById((dir<0?"dec-":"inc-")+key).addEventListener("click",event->{
                            event.stopPropagation();adjust(key,dir);
                        });
                    }
                }
                click("revert",()->{readSettings();paint();});
                click("apply",this::applySettings);
            }
        }
        private void checkout(){
            if(stale){request("season");return;}
            if(!store||tab!=0||shelf!=0||product!=5||pending!=0||sample||!eligible())return;
            if(confirm)request("season buy");
            else{confirm=true;paint();}
        }
        private void pick(String group,String id){
            for(var n:nodes){
                if(group.equals(n[3]))cls(n[0],n[1].replace(" off","")+(n[0].equals(id)?"":" off"));
                if(group.equals(n[4])&&!group.equals("ovl"))
                    cls(n[0],n[1].replace(" on "," ").replaceAll(" on$","")+(id.equals(n[5])?" on":""));
            }
            if(group.equals("ovl"))overlay=!id.equals("none");
            bound.markDirty(7);
        }
        private void action(String[] n){
            if(pending!=0)return;
            switch(n[2]){
                case "hub.html" -> {back();return;}
                case "hud.html" -> {onClose();return;}
                case "store.html","mission.html" -> {route(n[2].equals("store.html"),-1);return;}
                case "graphics","shaders","browser","native","audio","video","controls","chat","access" -> {nativePage(n[2]);return;}
                case "reset-ui" -> {cfgHud=cfgMap=cfgEsc=true;cfgTake=false;cfgSize=cfgZoom=1;paint();return;}
            }
            int index=0;
            for(var other:nodes){if(other==n)break;if(other[4].equals(n[4]))index++;}
            switch(n[4]){
                case "card" -> {product=index;confirm=false;paint();}
                case "sh" -> {shelf=index;confirm=false;paint();}
                case "ex" -> category(index);
                case "cat" -> section(index);
                case "banner" -> {pool=index;pick("banner",n[5]);}
                case "mis" -> {period=index;pick("mis",n[5]);}
                case "row" -> {
                    focusRow=n[5].substring(3);
                    if(STEPPERS.contains(focusRow))paint();else adjust(focusRow,1);
                }
                default -> pick(n[4],n[5]);
            }
        }
        private void paintDesign(){
            if(design.equals("pass"))bound.getElementById("passArt").setAttribute("src",Suite.artwork(data,"pass","gloam.jpg"));
            if(nodes.isEmpty())return;
            if(design.equals("settings")){
                paintSettings();
            }
            if(store){
                boolean open=tab==0&&shelf==0;
                if(!open)txt("shelfStatus",new String[]{"赛季兑换所","源石交易所","讨伐军需库","副本词缀所","信用交易所"}[tab]+" · "+new String[]{"赛季精选","通行证补给","副本密钥","讨伐军需","周常兑换"}[shelf]+" 未开放");
                cls("sh-1",open?"decor mxw":"off");
                cls("sh-0",open?"off":"decor mxw");
                cls("detail",open?"decor dt d-2":"off");
                int ex=0,sh=0,c=0;
                for(var n:nodes){
                    int i=switch(n[4]){case "ex" -> ex++;case "sh" -> sh++;case "card" -> c++;default -> -1;};
                    if(i<0)continue;
                    boolean selected=i==(n[4].equals("ex")?tab:n[4].equals("sh")?shelf:product);
                    cls(n[0],n[1].replace(" on "," ").replaceAll(" on$","")+(selected?" on":""));
                    if(!selected||!n[4].equals("card"))continue;
                    boolean real=i==5&&!sample;
                    var name=real?get(data,"reward"):n[7];
                    var price=real?get(data,"price"):n[10];
                    var points=sample?"2400":get(data,"points");
                    txt("d-ix",n[6]+" / 19");txt("d-no",n[6]);txt("d-name",name);txt("d-en",n[8]);txt("d-desc",n[9]);
                    txt("d-lim",real?(data.get("owned").getAsBoolean()?"已兑换":"限兑 1 次"):"预览");
                    txt("d-ref",n[12]);txt("d-give",n[13]);txt("d-srv",n[14]);txt("d-inc",n[15]);
                    if(lastProduct!=i){
                        lastProduct=i;
                        bound.getElementById("d-pic").setInnerHTML(n[16]);
                    }
                    txt("d-qs","单价 "+price);txt("d-total",price);txt("pay-v",price);
                    txt("wallet",points);txt("balance",points);
                    txt("d-after",real&&eligible()?""+(data.get("points").getAsInt()-data.get("price").getAsInt()):"—");
                    cls("pay",real&&pending==0&&(eligible()||stale)?"row-x py":"row-x py unavailable");
                    txt("pay-cn",data.has("loading")?"同步中":!real?"仅供预览":pending!=0?"同步中":stale?"重新同步":data.get("owned").getAsBoolean()?"已兑换":
                        !data.get("active").getAsBoolean()?"赛季关闭":!eligible()?"积分不足":confirm?"确认扣除":"前往兑换");
                    txt("pay-en",!real?"PREVIEW":confirm?"CONFIRM":"REDEEM");
                    txt("sync",sample?"预览 · 不结算":get(data,"notice")+"   /   点击同步");
                    if(!sample){txt("realName",get(data,"reward"));txt("realPrice",get(data,"price"));}
                }
            }
            bound.markDirty(7);
        }
        private boolean designKey(int k){
            if(k==256){
                if(overlay)pick("ovl","none");
                else if(confirm){confirm=false;paint();}
                else back();
                return true;
            }
            if(overlay||pending!=0)return true;
            if(k==257||k==335){if(store)checkout();else if(design.equals("settings"))applySettings();return true;}
            if(store){
                if((k==263||k==262)&&tab==0&&shelf==0){
                    product=Math.floorMod(product+(k==263?-1:1),17);confirm=false;paint();return true;
                }
                if(k==81||k==69){category(tab+(k==81?-1:1));return true;}
                if(k==264||k==265){shelf=Math.floorMod(shelf+(k==264?1:-1),5);confirm=false;paint();return true;}
            }
            if(design.equals("headhunt")){
                if(k==73||k==72){pick("ovl",k==73?"ov-rates":"ov-hist");return true;}
                if(k==87||k==83){pool=Math.floorMod(pool+(k==87?-1:1),3);pick("banner","bv"+(pool+1));return true;}
            }
            if(design.equals("pass")&&k==258){period=(period+1)%3;pick("mis",new String[]{"mv-d","mv-w","mv-s"}[period]);return true;}
            if(design.equals("settings"))return settingsKey(k);
            if(keys.quests.matches(k,0)){route(false,-1);return true;}
            if(keys.purchase.matches(k,0)){if(store)back();else route(true,-1);return true;}
            return false;
        }
        private SeasonDeck deck;
        private static String template(boolean market,int page){
            if(market)return "store";
            return switch(page){case 9->"pass";case 2->"headhunt";case 8->"settings";default->"terminal";};
        }
        Terminal(JsonObject data,boolean market,int map,FlightHud playerHud,boolean offlinePreview,AfterglowUI keys){
            super("afterglow/"+(market||map==9||map==2?"live":template(market,map))+".html");design=template(market,map);this.playerHud=playerHud;this.keys=keys;this.data=data;store=market;firstRadar=map;sample=offlinePreview;enteredViaSuite=map>=0;setPauseGame(false);setShowDefaultBackground(false);
        }
        static void clearCache(){metadata=null;panelNodes.clear();reference=null;referenceMissing=false;}
        /** A resource pack that removes or breaks sample.json only disables the design preview (logged once per reload). */
        private static JsonObject reference(){
            if(reference==null){
                try(var input=Minecraft.getInstance().getResourceManager().openAsReader(
                        net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/sample.json"))){
                    reference=JsonParser.parseReader(input).getAsJsonObject();
                }catch(java.io.IOException|RuntimeException ex){
                    LOG.warn("[Afterglow UI] sample.json unavailable, design preview disabled",ex);
                    referenceMissing=true;
                    reference=JsonParser.parseString("{\"quests\":[],\"offers\":[{\"limit\":0},{\"limit\":0},{\"limit\":0}]}").getAsJsonObject();
                }
            }
            return reference;
        }
        static boolean preview(){reference();return !referenceMissing;}
        private void txt(String id,String s){bound.getElementById(id).setTextContent(s);}
        private void cls(String id,String s){bound.getElementById(id).setClassName(s);}
        private void click(String id,Runnable fn){bound.getElementById(id).addEventListener("click",e->fn.run());}
        @Override public void removed(){
            var old=bound;
            bound=null;
            super.removed();
            retire(old);
        }
        @Override protected void init(){
            super.init();
            var doc=getLinkedDocument();
            if(doc==null)return;
            if(bound!=doc||boundGen!=doc.getRefreshGeneration())bind(doc);
            paint();
        }
        /** A resource reload rebuilds the page and drops every listener, so the terminal binds again. */
        @Override public void tick(){
            super.tick();
            if(deck!=null)deck.tick();
            if(bound!=null&&bound.getRefreshGeneration()!=boundGen){bind(bound);paint();}
        }
        private void bind(Document doc){
            bound=doc;boundGen=doc.getRefreshGeneration();
            if(store||design.equals("pass")||design.equals("headhunt")){
                deck=new SeasonDeck(bound,design,this::back,keys.catalog);return;
            }
            if(!design.equals("terminal")){bindDesign();return;}
            suite=new Suite(data,bound,()->keyPressed(256,0,0),this::route);
            if(firstRadar==6){suite.openDungeon();firstRadar=-1;}else if(firstRadar>=0){suite.open(firstRadar);firstRadar=-1;}
            click("questBack",()->keyPressed(256,0,0));click("exit",()->keyPressed(256,0,0));click("quit",()->keyPressed(256,0,0));
            click("refresh",()->{sample=false;reset();request("season");});
            click("shop",()->show(true));click("tasks",()->show(false));
            txt("shop","采购中心  "+key(keys.purchase));txt("tasks","任务  "+key(keys.quests));
            shown=objectives=shownPoints="";pass=-1;listPass=rowsPass=tick=0;painted=listed=false;
            for(int j=0;j<5;j++){
                int i=j;
                click("cat"+i,()->category(i));
                click("tab"+i,()->category(i));click("shelf"+i,()->{shelf=i;confirm=false;paint();});
            }
            for(int j=0;j<SLOTS;j++){int i=j;click("item"+i,()->pickSlot(i));}
            click("track",this::track);
            click("sample",()->{if(pending==0&&preview()){sample=true;reset();paint();}});
            click("buy1",()->{
                if(sample || !store || shelf!=0 || tab!=0 || pending!=0 || stale || !eligible())return;
                if(!confirm){confirm=true;paint();return;}
                request("season buy");
            });
        }
        private final SmoothList missions=new SmoothList(SLOTS-1,102,"missionRows");
        @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float delta){
            if(bound!=null&&design.equals("terminal")&&!store&&suite!=null&&!suite.active()){
                // The list window's height follows the viewport (window size, aspect ratio, short-screen rules): refit it every frame.
                var win=bound.getElementById("missionWin");
                if(win!=null&&missions.fit(win.getClientHeight())){reveal();paint();}
                missions.frame(bound,this::paint);
            }
            super.render(g,x,y,delta);
        }
        private boolean missionWheel(double x){
            return bound!=null&&design.equals("terminal")&&!store&&suite!=null&&!suite.active()&&x<width*.38;
        }
        @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
            if(missionWheel(x)&&dy!=0){
                scrollTasks(-dy);return true;
            }
            return super.mouseScrolled(x,y,dx,dy);
        }
        /** The wheel scrolls by list slots and selects the first quest at the new top; a section header there selects the quest below it. */
        private void scrollTasks(double amount){
            if(list.isEmpty())return;
            int e=Math.min(missions.shift(amount,entries.size()),entries.size()-1);
            if(entries.get(e)<0&&e+1<entries.size())e++;
            selected=Math.max(0,entries.get(e));paint();
        }
        private void choose(int i){
            if(list.isEmpty())return;
            selected=Math.clamp(i,0,list.size()-1);
            reveal();paint();
        }
        /** Keeps the selected quest inside the visible window; the first quest of a section brings its header along. */
        private void reveal(){
            int e=entries.indexOf(selected);
            if(e<0)return;
            if(e>0&&entries.get(e-1)<0)missions.reveal(e-1,entries.size());
            missions.reveal(e,entries.size());
        }
        private void pickSlot(int slot){
            int e=missions.first()+slot;
            if(e<entries.size()&&entries.get(e)>=0)choose(entries.get(e));
        }
        /** F / Space and the track button. A finished quest has nothing left to track; a tracked one can still be released. */
        private void track(){
            if(store||list.isEmpty())return;
            Quest q=list.get(selected);
            if(q.done&&!following(q))return;
            if(sample)sampleTrack=sampleTrack.equals(q.id)?"":q.id;
            else{tracked=tracked.equals(q.title)?"":q.title;playerHud.sync(data,tracked);}
            paint();
        }
        private void show(boolean s){if(s){route(true,-1);return;}store=s;confirm=false;paint();}
        private void category(int i){
            if(store){tab=Math.floorMod(i,5);shelf=0;}
            else{
                int next=Math.floorMod(i,5);
                if(next!=cat)listPass=listPass==1?2:1;
                cat=next;selected=0;missions.reset();
            }
            confirm=false;paint();
        }
        private void reset(){cat=tab=shelf=selected=0;missions.reset();confirm=false;}
        @Override public boolean keyPressed(int key,int scan,int mods){
            if(key==256 && (mods & 1)!=0 && !design.equals("settings")){
                bypassPauseOnce=true;
                minecraft.setScreen(new PauseScreen(true));
                return true;
            }
            if(deck!=null)return deck.key(key);
            if(!design.equals("terminal"))return designKey(key)||super.keyPressed(key,scan,mods);
            if(key==256 && fromHub && pending==0){
                if(confirm){confirm=false;paint();return true;}
                keys.openPanel(data,false,-2,sample);
                return true;
            }
            if(suite==null)return super.keyPressed(key,scan,mods);
            // Hotkeys follow the Controls bindings; Esc, Q/E, arrows, F/Space and Enter stay fixed navigation keys.
            if(keys.radar.matches(key,scan)){onClose();playerHud.enabled=true;return true;}
            var fullMap=JourneyMapBridge.fullscreenKey();
            if(suite.isRadar()&&fullMap!=null&&fullMap.matches(key,scan)&&JourneyMapBridge.openFullscreenMap())return true;
            if(keys.dungeon.matches(key,scan)){
                if(suite.active()&&suite.isDungeon()){onClose();return true;}
                suite.openDungeon();return true;
            }
            int dest=keys.open.matches(key,scan)||keys.boss.matches(key,scan)?0:-1;
            for(int i=0;i<keys.tabs.length&&dest<0;i++)if(keys.tabs[i].matches(key,scan))dest=i+1;
            if(dest>=0){
                if(suite.active()&&suite.isPage(dest)){onClose();return true;}
                if(dest==1||dest==2)route(false,dest);else suite.open(dest);return true;
            }
            boolean quest=keys.quests.matches(key,scan), shop=keys.purchase.matches(key,scan);
            if(suite.active()){
                if(key==256){
                    if(enteredViaSuite){onClose();return true;}
                    suite.leave();paint();return true;
                }
                if(quest||shop){enteredViaSuite=false;suite.leave();show(shop);return true;}
                return super.keyPressed(key,scan,mods);
            }
            if((key==70||key==32)&&!store&&!list.isEmpty()){track();return true;}
            if(key==81||key==69){category((store?tab:cat)+(key==81?-1:1));return true;}
            if(key==264||key==265){
                int d=key==264?1:-1;
                if(store){shelf=Math.floorMod(shelf+d,5);confirm=false;paint();}else choose(selected+d);
                return true;
            }
            if(quest||shop){if(store==shop)onClose();else show(!store);return true;}
            return super.keyPressed(key,scan,mods);
        }
        private void request(String cmd){
            if(pending!=0 || minecraft.getConnection()==null)return;
            pending=System.nanoTime()+6_000_000_000L;confirm=false;
            minecraft.getConnection().sendCommand(cmd);paint();
        }
        /** No answer within 6 s: the shown balance may be outdated. This is not a closed season. */
        void timeout(){
            if(pending!=0 && System.nanoTime()>pending){pending=0;stale=true;confirm=false;paint();}
        }
        void update(JsonObject val,boolean preview){
            sample=preview;data=val;pending=0;stale=false;confirm=false;
            if(suite!=null)suite.snapshot(val);
            paint();
        }
        private static String get(JsonObject v,String k){return v.has(k)?v.get(k).getAsString():"";}
        private boolean eligible(){return data.get("active").getAsBoolean() && !data.get("owned").getAsBoolean()
            && data.get("points").getAsInt()>=data.get("price").getAsInt();}
        private void load(){
            list.clear();roster.clear();entries.clear();java.util.Arrays.fill(counts,0);finished=0;
            if(sample)for(var el:reference().getAsJsonArray("quests")){
                var q=el.getAsJsonObject();
                roster.add(new Quest(get(q,"id"),flag(q,"done"),get(q,"cat"),get(q,"title"),q));
            }else{
                var groups=new java.util.LinkedHashMap<String,java.util.List<JsonObject>>();
                for(var el:data.getAsJsonArray("rows")){
                    var o=el.getAsJsonObject();
                    groups.computeIfAbsent(get(o,"quest"),k->new java.util.ArrayList<>()).add(o);
                }
                long end=data.has("ends")?data.get("ends").getAsLong():0,left=Math.max(0,end-java.time.Instant.now().getEpochSecond());
                for(var rows:groups.values()){
                    var q=rows.getFirst();boolean done=true;int cleared=0;
                    var objs=new JsonArray();var nodes=new java.util.LinkedHashSet<String>();
                    for(var o:rows){
                        int current=o.get("current").getAsInt(),target=o.get("target").getAsInt();
                        done&=current>=target;
                        if(current>=target)cleared++;
                        var where=new StringJoiner(" / ");
                        if(o.get("servers") instanceof JsonArray names)for(var n:names){where.add(n.getAsString());nodes.add(n.getAsString());}
                        var row=new JsonArray();row.add(get(o,"label"));row.add(current);row.add(target);row.add(where.toString());
                        objs.add(row);
                    }
                    var info=new JsonObject();
                    info.addProperty("zone",get(q,"zone"));
                    info.addProperty("desc",get(q,"description"));
                    info.addProperty("en",get(q,"qid").replace('_',' ').replace(":","  ·  ").toUpperCase(java.util.Locale.ROOT));
                    info.addProperty("where",String.join(" ⇄ ",nodes));
                    info.addProperty("tip",(rows.size()>1?"各项目标分别计数，完成顺序不限；":"")+"进度按玩家身份记录在赛季中枢，全部达成后奖励自动计入协议积分。");
                    info.addProperty("timer",done?"":clock(left));
                    info.addProperty("dueKey",done?"状态":"截止");
                    info.addProperty("due",done?"已完成":end>0?STAMP.format(java.time.Instant.ofEpochSecond(end)):"—");
                    info.addProperty("note",done?"奖励已计入协议积分":"赛季结算后不再计入进度");
                    var spec=new JsonArray();
                    spec.add(pair("适用服务器",nodes.isEmpty()?"全部节点":String.join(" + ",nodes)));
                    spec.add(pair("任务类别",get(q,"category")));
                    spec.add(pair("目标进度",cleared+" / "+rows.size()+" 项"));
                    spec.add(pair("可完成次数",done?"赛季内 1 / 1":"赛季内 1 次"));
                    var rewards=new JsonArray();rewards.add(pair("协议积分",get(q,"reward")));
                    info.add("objs",objs);info.add("spec",spec);info.add("rewards",rewards);
                    roster.add(new Quest(get(q,"qid"),done,get(q,"category"),get(q,"quest"),info));
                }
            }
            roster.sort(java.util.Comparator.comparing(Quest::done));
            for(var q:roster){
                int k=java.util.Arrays.asList(cats).indexOf(q.cat);
                counts[0]++;
                if(k>0)counts[k]++;
                if(q.done)finished++;
                if(cat==0||q.cat.equals(cats[cat]))list.add(q);
            }
            for(int i=0;i<list.size();i++){
                if(i==0||list.get(i).done!=list.get(i-1).done)entries.add(list.get(i).done?-2:-1);
                entries.add(i);
            }
            if(selected>=list.size()){selected=0;missions.reset();}
        }
        private void quests(){
            load();
            missions.limit(entries.size());
            // Quests that arrive after the page opened (sync answer, category with content again) cascade in like a category switch.
            if(painted&&!listed&&!entries.isEmpty()&&listPass==rowsPass)listPass=listPass==1?2:1;
            listed=!entries.isEmpty();painted=true;rowsPass=listPass;
            int closed=0;
            for(var q:list)if(q.done)closed++;
            for(int i=0;i<5;i++){cls("cat"+i,cat==i?"cat on":"cat");txt("count"+i,Integer.toString(counts[i]));}
            cls("missionRows",listPass==0?"rows":"rows k"+listPass);
            for(int i=0;i<SLOTS;i++){
                int e=missions.first()+i;
                if(e>=entries.size()){cls("slot"+i,"off");continue;}
                int k=entries.get(e);
                if(k<0){
                    cls("slot"+i,"slot head");cls("group"+i,k==-2?"group flex done":"group flex");
                    txt("groupname"+i,k==-2?"已完成":"进行中");
                    txt("phase"+i,String.format(java.util.Locale.ROOT,"%02d",k==-2?closed:list.size()-closed));
                    continue;
                }
                var q=list.get(k);
                String left=get(q.info,"timer");
                int level=q.done?0:urgency(left);
                cls("slot"+i,"slot");
                cls("item"+i,"card flex c-"+kind(q.cat)+" u"+level+(q.done?" done":"")+(following(q)?" tracked":"")+(k==selected?" selected":""));
                txt("name"+i,q.title);txt("zone"+i,q.cat+" · "+get(q.info,"zone"));
                txt("limit"+i,left);cls("limit"+i,level==0?"off":"limit u"+level);
            }
            season();
            boolean busy=data.has("loading")||pending!=0;
            if(list.isEmpty()){
                cls("detail","off");cls("empty",busy?"busy":"");shown="";
                String title,why;
                if(busy){title="正在同步赛季任务";why="正在向跨服赛季中枢请求任务数据，中枢回应后列表会自动出现。";}
                else if(stale){title="同步超时";why="赛季中枢 6 秒内没有回应。点「同步」重试，已显示的数据可能不是最新。";}
                else if(!roster.isEmpty()){title="「"+cats[cat]+"」暂无任务";why="按 Q / E 切换分类，或回到「全部」查看其余 "+roster.size()+" 项任务。";}
                else if(!sample&&!data.has("ends")){title="未连接跨服赛季中枢";why="赛季任务由跨服赛季中枢下发，单人游戏或未连上中枢时这里为空。点「同步」重试"+(preview()?"，或先查看离线样稿。":"。");}
                else{title="本赛季暂无任务";why="赛季中枢还没有发布任务，稍后点「同步」刷新。";}
                txt("emptyTitle",title);txt("emptyWhy",why);
                cls("sample",!sample&&!busy&&roster.isEmpty()&&preview()?"act alt":"off");
                return;
            }
            cls("empty","off");cls("sample","off");
            var q=list.get(selected);
            if(!q.id.equals(shown)){shown=q.id;pass=pass<0?0:pass==1?2:1;}
            boolean on=following(q);
            String left=get(q.info,"timer"),tip=get(q.info,"tip"),no=String.format(java.util.Locale.ROOT,"M-%02d",roster.indexOf(q)+1);
            int level=q.done?0:urgency(left);
            cls("detail","detail p"+pass+" c-"+kind(q.cat)+(q.done?" done":"")+(on?" tracked":""));
            txt("ghost",no);txt("qno",no);txt("qkind",english(q.cat));
            cls("qlim",flag(q.info,"limited")&&!q.done?"tag notice":"off");
            txt("qen",get(q.info,"en"));txt("qtitle",q.title);
            txt("zoneName",get(q.info,"zone"));txt("qwhere",get(q.info,"where"));txt("description",get(q.info,"desc"));
            objectives(q);
            cls("tipBox",tip.isEmpty()?"off":"tipb");txt("qtip",tip);
            txt("dueKey",q.info.has("dueKey")?get(q.info,"dueKey"):q.done?"状态":"截止");
            txt("qdue",get(q.info,"due"));txt("qnote",get(q.info,"note"));
            cls("timer",level==0?"off":"timer u"+level);txt("remaining",left);
            txt("qid",q.id);
            var spec=q.info.get("spec") instanceof JsonArray sp?sp:new JsonArray();
            for(int i=0;i<4;i++){
                var kv=i<spec.size()?spec.get(i).getAsJsonArray():null;
                txt("sk"+i,kv==null?"":kv.get(0).getAsString());txt("sv"+i,kv==null?"":kv.get(1).getAsString());
            }
            var rewards=q.info.get("rewards") instanceof JsonArray rw?rw:new JsonArray();
            int gain=0;
            for(int i=0;i<4;i++){
                var r=i<rewards.size()?rewards.get(i).getAsJsonArray():null;
                if(r==null){cls("prize"+i,"off");continue;}
                String name=r.get(0).getAsString(),amount=r.get(1).getAsString();
                cls("prize"+i,"cell "+(r.size()>2?r.get(2).getAsString():name.contains("积分")?"r3":"r2")+" i-"+icon(name));
                txt("pname"+i,name);txt("amount"+i,group(amount));
                if(name.contains("积分"))gain+=parse(amount);
            }
            long points=sample?2400:data.has("points")?data.get("points").getAsLong():0;
            cls("gains",gain==0?"off":q.done?"gains done":"gains");
            txt("gainFrom",q.done?"已计入":group(points));txt("gainTo",q.done?"+"+group(gain):group(points+gain));txt("gainPlus","+"+group(gain));
            txt("trackText",on?"停止追踪":q.done?"奖励已入账":"开始追踪");
            cls("track",on?"track flex tracked":q.done?"track flex is-dis":"track flex");
        }
        /** Header pills and the season log: season name and time left, protocol points, completed / total. */
        private void season(){
            boolean loading=data.has("loading"),open=!data.has("active")||data.get("active").getAsBoolean();
            long end=data.has("ends")?data.get("ends").getAsLong():0,left=Math.max(0,end-java.time.Instant.now().getEpochSecond());
            String code=sample?"S01":get(data,"code"),title=get(data,"title");
            cls("sCode",code.isEmpty()?"off":"code");txt("sCode",code);
            txt("sName",sample?"霜穹协议 · 第二阶段":title.isEmpty()?"赛季协议":title);
            txt("sLeft",sample?"离线样稿":loading?"同步中":end==0?"未连接":!open?"赛季关闭":clock(left));
            cls("sTimer",sample||end==0||!open?"timer u0":"timer u"+(left<86400?3:left<3*86400?2:1));
            // A changed balance (sync arrived, quest credited, purchase) flips n1 / n2 so the readout ticks once.
            String points=sample?"2,400":loading||end==0?"—":group(data.has("points")?data.get("points").getAsLong():0);
            if(!points.equals(shownPoints)){if(!shownPoints.isEmpty())tick=tick==1?2:1;shownPoints=points;}
            cls("qpts",tick==0?"val":"val n"+tick);txt("qpts",points);
            txt("logDone",Integer.toString(finished));txt("logAll","/ "+roster.size());
            bound.getElementById("logFill").setInlineStyleProperty("width",(roster.isEmpty()?0:Math.round(1000f*finished/roster.size())/10f)+"%");
            txt("logNote",sample?"离线样稿 · 进度与奖励不结算":end>0?"赛季结算 "+STAMP.format(java.time.Instant.ofEpochSecond(end))+" · 结算后不再计入进度":"连接跨服赛季中枢后显示本赛季进度");
        }
        /** Objective rows with progress bars. The markup is replaced only when it changes, so the bars draw in again
         *  exactly when the selection or the progress changes. */
        private void objectives(Quest q){
            var html=new StringBuilder();int cleared=0,total=0;
            if(q.info.get("objs") instanceof JsonArray objs)for(var el:objs){
                var o=el.getAsJsonArray();
                int current=o.get(1).getAsInt(),target=Math.max(1,o.get(2).getAsInt());
                boolean ok=current>=target,lock=!ok&&o.size()>4&&o.get(4).getAsBoolean();
                String tag=o.size()>3?o.get(3).getAsString():"";
                total++;if(ok)cleared++;
                html.append("<div class=\"obj").append(ok?" done":lock?" lock":"").append("\"><i class=\"box\"><i></i></i><div class=\"ob\"><div class=\"ol\"><span class=\"lb\">")
                    .append(escape(o.get(0).getAsString()));
                if(!tag.isEmpty())html.append("<span class=\"tg\">").append(escape(tag)).append("</span>");
                html.append("</span><span class=\"num\"><b>").append(current).append("</b> / ").append(target)
                    .append("</span></div><div class=\"prog\"><i style=\"width:").append(Math.min(100f,Math.round(1000f*current/target)/10f))
                    .append("%\"><b></b></i></div></div></div>");
            }
            txt("objDone",Integer.toString(cleared));txt("objAll",Integer.toString(total));
            String markup=html.toString();
            if(!markup.equals(objectives)){objectives=markup;bound.getElementById("objective").setInnerHTML(markup);}
        }
        private boolean following(Quest q){return sample?sampleTrack.equals(q.id):tracked.equals(q.title);}
        private static String kind(String cat){return switch(cat){case "主线"->"main";case "赛季"->"season";case "副本"->"dungeon";case "事件"->"event";default->"other";};}
        private static String english(String cat){return switch(cat){case "主线"->"MAIN";case "赛季"->"SEASON";case "副本"->"DUNGEON";case "事件"->"EVENT";default->"FIELD";};}
        private static String icon(String name){
            return name.contains("积分")?"pt":name.contains("源石")?"ingot":name.contains("密钥")?"key":name.contains("芯片")?"chip"
                :name.contains("核心")?"core":name.contains("残片")||name.contains("碎片")?"shard":"item";
        }
        /** Countdown tier of the timer pills: 0 no time limit, 1 ample, 2 under three days, 3 under a day. */
        private static int urgency(String left){
            if(left.isEmpty())return 0;
            var days=DAYS.matcher(left);
            return days.find()?(Integer.parseInt(days.group(1))<3?2:1):3;
        }
        private static String clock(long left){
            return left>=86400?left/86400+"天 "+String.format(java.util.Locale.ROOT,"%02d",left%86400/3600)+"小时":left>=3600?left/3600+"小时":(left+59)/60+"分钟";
        }
        private static String group(long n){return String.format(java.util.Locale.ROOT,"%,d",n);}
        private static String group(String s){return s.matches("\\d{1,15}")?group(Long.parseLong(s)):s;}
        private static int parse(String s){String d=s.replaceAll("[^0-9]","");return d.isEmpty()||d.length()>9?0:Integer.parseInt(d);}
        private static boolean flag(JsonObject o,String k){return o.has(k)&&o.get(k).isJsonPrimitive()&&o.get(k).getAsBoolean();}
        private static JsonArray pair(String k,String v){var a=new JsonArray();a.add(k);a.add(v);return a;}
        private static String escape(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
        private void shop(){
            txt("pts",sample?"2400":get(data,"points"));cls("ingot",sample?"balance":"off");
            for(int i=0;i<5;i++){
                cls("tab"+i,i==tab?"pill on":"pill");cls("shelf"+i,i==shelf?"shelf on":"shelf");
            }
            boolean show=tab==0 && shelf==0;
            cls("offers",show?"offers":"off");cls("sold",show?"off":"sold");
            for(int i=0;i<3;i++){
                var o=reference().getAsJsonArray("offers").get(i).getAsJsonObject();
                boolean real=!sample && i==1;
                boolean owned=data.get("owned").getAsBoolean();
                txt("product"+i,real?get(data,"reward"):get(o,"title"));
                txt("desc"+i,real?"航空学服与生电服共享的纪念称号":get(o,"desc"));
                txt("price"+i,real?get(data,"price"):get(o,"price"));
                int limit=o.get("limit").getAsInt();
                txt("stock"+i,real?"赛季限购 "+(owned?0:1)+"/1":sample?get(o,"scope")+" "+(limit-(i==1?1:0))+"/"+limit:"未开放");
                boolean enabled=real && eligible() && pending==0 && !stale;
                txt("buy"+i,sample?"前往兑换":!real?"未开放":pending!=0?"同步中":stale?"请重新同步":owned?"本期已售罄":
                    !data.get("active").getAsBoolean()?"赛季关闭":!eligible()?"积分不足":confirm?"确认扣除 "+get(data,"price")+" 积分":"前往兑换");
                cls("buy"+i,enabled||sample?"buy":"buy disabled");
            }
        }
        private void paint(){
            if(bound==null || suite!=null && suite.active())return;
            if(deck!=null)return;
            if(!design.equals("terminal")){paintDesign();return;}
            cls("quests",store?"off":"full");cls("store",store?"full":"off");
            String note=get(data,"notice");
            txt("notice",sample?"离线样稿 · 数据不结算":pending!=0?"同步中":stale?"同步超时，请重新同步余额":note.isBlank()?"赛季中枢已同步":note);
            cls("notice",sample?"demo":pending!=0||data.has("loading")?"busy":stale?"fail":data.has("ends")?"ok":"");
            if(store)shop();else quests();
            bound.markDirty(7);
        }
    }
}
