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
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.options.*;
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
        for(String field:new String[]{"title","progress","wallet"})toast.getElementById(field).setTextContent(data.get(field).getAsString());
        toast.getElementById("offer").setTextContent(data.get("notice").getAsString());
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
            if(doc!=bound||generation!=doc.getRefreshGeneration()){
                bound=doc;generation=doc.getRefreshGeneration();
                for(int i=0;i<8;i++){int n=i;bind("tile"+n,()->open(n));}
                bind("launch",this::onClose);bind("close",this::onClose);
                bind("pause",this::settings);bind("openPass",this::pass);
                bind("notice",()->open(0));bind("mail",this::mail);
            }
            refreshLabels();
        }
        private void refreshLabels(){
            bound.getElementById("mail").setInlineStyleProperty("border-bottom",CommsScreen.unread(owner.comms)>0?"3px solid #fcea00":"0");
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
            label("pilot",p.getGameProfile().getName());
            label("wallet",sample?"预览":value("points","—")+"  积分");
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
                label("wallet",SeasonDeck.t(owner.catalog,"wallet"));
                label("seasonTitle",SeasonDeck.t(definition,"name"));
                label("news",SeasonDeck.t(definition,"description"));
                label("remaining",SeasonDeck.t(definition,"subtitle"));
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
            if(key==256){if((mods&1)!=0){bypassPauseOnce=true;minecraft.setScreen(new PauseScreen(true));}else onClose();return true;}
            if(key==258||key==265||key==264){select(focus+((key==265||(mods&1)!=0)?-1:1));return true;}
            if(key==257||key==335){open(focus);return true;}
            if(key==72){mail();return true;}
            if(key==48){pass();return true;}
            if(key==57){settings();return true;}
            if(key>=49&&key<=56){open(key-49);return true;}
            return super.keyPressed(key,scan,mods);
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
        private String sampleTrack="q1";
        private int cat,tab,shelf,selected;
        private long pending;
        private final String[] cats={"ALL","主线","赛季","副本","事件"};
        private record Quest(String id,String group,String cat,String title,String zone,String desc,
                             String objective,String timer,String[] rewards){}
        private final java.util.List<Quest> list=new java.util.ArrayList<>();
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
            for(int j=0;j<5;j++){
                int i=j;
                click("cat"+i,()->category(i));click("item"+i,()->choose(missions.first()+i));
                click("tab"+i,()->category(i));click("shelf"+i,()->{shelf=i;confirm=false;paint();});
            }
            click("item5",()->choose(missions.first()+5));
            click("track",()->{
                if(list.isEmpty())return;
                Quest q=list.get(selected);
                if(sample)sampleTrack=sampleTrack.equals(q.id)?"":q.id;
                else{tracked=tracked.equals(q.title)?"":q.title;playerHud.sync(data,tracked);}
                paint();
            });
            click("buy1",()->{
                if(sample || !store || shelf!=0 || tab!=0 || pending!=0 || stale || !eligible())return;
                if(!confirm){confirm=true;paint();return;}
                request("season buy");
            });
        }
        private final SmoothList missions=new SmoothList(5,154,"missionRows");
        @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float delta){
            if(bound!=null&&design.equals("terminal")&&!store&&suite!=null&&!suite.active())missions.frame(bound,this::paint);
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
        private void scrollTasks(double amount){if(list.isEmpty())return;selected=missions.shift(amount,list.size());paint();}
        private void choose(int i){if(list.isEmpty())return;selected=Math.clamp(i,0,list.size()-1);missions.reveal(selected,list.size());paint();}
        private void show(boolean s){if(s){route(true,-1);return;}store=s;confirm=false;paint();}
        private void category(int i){if(store){tab=Math.floorMod(i,5);shelf=0;}else{cat=Math.floorMod(i,5);selected=0;missions.reset();}confirm=false;paint();}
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
            if((key==70||key==32)&&!store&&!list.isEmpty()){
                Quest q=list.get(selected);
                if(sample)sampleTrack=sampleTrack.equals(q.id)?"":q.id;
                else{tracked=tracked.equals(q.title)?"":q.title;playerHud.sync(data,tracked);}
                paint();return true;
            }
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
            list.clear();
            if(sample)for(var el:reference().getAsJsonArray("quests")){
                var q=el.getAsJsonObject();String[] rewards=new String[4];int at=0;
                for(var r:q.getAsJsonArray("rewards"))for(var part:r.getAsJsonArray())rewards[at++]=part.getAsString();
                list.add(new Quest(get(q,"id"),get(q,"group"),get(q,"cat"),get(q,"title"),get(q,"zone"),get(q,"desc"),get(q,"obj"),get(q,"timer"),rewards));
            }else{
                var groups=new java.util.LinkedHashMap<String,java.util.List<JsonObject>>();
                for(var el:data.getAsJsonArray("rows")){
                    var o=el.getAsJsonObject();
                    groups.computeIfAbsent(get(o,"quest"),k->new java.util.ArrayList<>()).add(o);
                }
                for(var rows:groups.values()){
                    var q=rows.getFirst();boolean done=true;
                    StringJoiner text=new StringJoiner("\n□    ");
                    for(var o:rows){
                        done&=o.get("current").getAsInt()>=o.get("target").getAsInt();
                        text.add(get(o,"label")+"  （"+get(o,"current")+" / "+get(o,"target")+"）");
                    }
                    long left=data.has("ends")?Math.max(0,data.get("ends").getAsLong()-java.time.Instant.now().getEpochSecond()):0;
                    String clock=done?"":left>=86400?left/86400+"天"+left%86400/3600+"小时":left>=3600?left/3600+"小时":(left+59)/60+"分钟";
                    list.add(new Quest(get(q,"qid"),done?"已完成":"进行中",get(q,"category"),get(q,"quest"),
                        get(q,"zone"),get(q,"description"),text.toString(),clock,new String[]{"协议积分",get(q,"reward"),null,null}));
                }
                list.sort(java.util.Comparator.comparing(q->q.group.equals("已完成")));
            }
            if(cat>0)list.removeIf(q->!q.cat.equals(cats[cat]));
            if(selected>=list.size()){selected=0;missions.reset();}
        }
        private void quests(){
            load();
            missions.limit(list.size());
            String group="";
            for(int i=0;i<6;i++){
                if(i<5)cls("cat"+i,cat==i?"cat on":"cat");
                int j=missions.first()+i;
                cls("slot"+i,j<list.size()?"slot":"off");
                if(j>=list.size())continue;
                var q=list.get(j);
                cls("group"+i,"group flex");
                group=q.group;
                txt("groupname"+i,group);txt("phase"+i,"");
                cls("item"+i,j==selected?"card flex selected":"card flex");
                txt("name"+i,q.title);txt("zone"+i,q.zone);
                cls("limit"+i,q.timer.isEmpty()?"off":"limit flex");
            }
            cls("empty",list.isEmpty()?"group":"off");cls("detail",list.isEmpty()?"off":"detail");
            if(list.isEmpty())return;
            var q=list.get(selected);
            txt("qtitle",q.title);txt("zoneName",q.zone);txt("description",q.desc);
            txt("objective",q.objective);cls("timer",q.timer.isEmpty()?"off":"timer flex");txt("remaining",q.timer);
            for(int i=0;i<2;i++){
                cls("prize"+i,q.rewards[2*i]==null?"off":"prize");
                if(q.rewards[2*i]!=null){txt("pname"+i,q.rewards[2*i]);txt("amount"+i,q.rewards[2*i+1]);}
            }
            boolean on=sample?sampleTrack.equals(q.id):tracked.equals(q.title);
            txt("trackText",on?"停止追踪":"开始追踪");cls("track",on?"track flex tracked":"track flex");
        }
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
            cls("sample","off");
            txt("notice",sample?"设计预览 · 数据不结算":pending!=0?"同步中":stale?"同步超时，请重新同步余额":get(data,"notice"));
            if(store)shop();else quests();
            bound.markDirty(7);
        }
    }
}
