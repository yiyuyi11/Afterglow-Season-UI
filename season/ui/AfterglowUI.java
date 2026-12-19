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
    private long openFallbackAt, nextRequest;
    private static boolean escOpensTerminal=true;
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
            o.addProperty("escOpensTerminal",escOpensTerminal);
            o.addProperty("takeOverMinimap",JourneyMapBridge.isTakeOverMinimap());
            o.addProperty("minimapScale",minimapScale);
            o.addProperty("minimapZoom",minimapZoom);
            Files.writeString(CONFIG_PATH,new GsonBuilder().setPrettyPrinting().create().toJson(o));
        }catch(Exception ignored){}
    }
    public AfterglowUI(IEventBus bus){
        loadConfig();
        SeasonPanel.display=this::receive;
        bus.addListener((RegisterKeyMappingsEvent e)->{e.register(chat);e.register(boss);e.register(dungeon);e.register(pointer);e.register(open);e.register(radar);e.register(purchase);e.register(quests);e.register(mapGrow);e.register(mapShrink);e.register(zoomIn);e.register(zoomOut);for(var k:tabs)e.register(k);});
        bus.addListener((RegisterClientReloadListenersEvent e)->e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)rm->{Suite.clearCache();Terminal.clearCache();}));
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::screenOpening);
        NeoForge.EVENT_BUS.addListener(this::clientCommands);
        NeoForge.EVENT_BUS.addListener(hud::layer);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,hud::message);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->{hide();tracked="";hud.logout();openShop=false;entry=-1;bypassPauseOnce=false;openFallbackAt=nextRequest=0;});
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
    private void screenOpening(ScreenEvent.Opening e){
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
        if(requestOrPreview(mc,false,0))e.setCanceled(true);
    }
    private void navigate(int icon){
        var mc=Minecraft.getInstance();
        if(mc.player==null)return;
        requestOrPreview(mc,icon==4,switch(icon){case 0->3;case 1->4;case 5->2;case 6->1;case 7,9->0;case 8->6;default->-1;});
    }
    /** Asks the hub for a snapshot (or opens the offline preview). False when throttled: at most one /season per second. */
    private boolean requestOrPreview(Minecraft mc,boolean market,int page){
        if(openFallbackAt!=0)return true;
        long now=System.nanoTime();
        if(now<nextRequest)return false;
        nextRequest=now+1_000_000_000L;
        openShop=market;entry=page;
        var con=mc.getConnection();
        if(con!=null && con.hasChannel(SeasonPanel.TYPE) && con.getCommands().getRoot().getChild("season")!=null){
            openFallbackAt=now+1_200_000_000L;
            con.sendCommand("season");
        }else{
            openOfflineTerminal(mc);
        }
        return true;
    }
    private void openOfflineTerminal(Minecraft mc){
        openFallbackAt=0;
        var stub=new JsonObject();
        stub.addProperty("op","status");
        stub.addProperty("node","srv-aero");
        stub.addProperty("active",false);
        stub.addProperty("owned",false);
        stub.addProperty("points",2400);
        stub.addProperty("price",400);
        stub.addProperty("reward","高危协议密钥");
        stub.addProperty("notice","本地预览模式 · 未连接赛季中枢");
        stub.add("rows",new JsonArray());
        boolean market=openShop;int map=entry;
        openShop=false;entry=-1;
        mc.setScreen(new Terminal(stub,market,map,hud,Terminal.preview(),this));
    }
    private boolean wasAlt;
    private void hide(){if(toast!=null){toast.remove();toast=null;}}
    private void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(toast!=null && (System.nanoTime()>expires || mc.options.hideGui || mc.screen!=null))hide();
        if(mc.player==null||mc.level==null){hud.close();openFallbackAt=0;return;}
        if(openFallbackAt!=0 && System.nanoTime()>openFallbackAt && mc.screen==null){
            openOfflineTerminal(mc);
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
        int page=dungeon.consumeClick()?6:(open.consumeClick()||boss.consumeClick())?0:-1;
        for(int i=0;i<tabs.length;i++)if(tabs[i].consumeClick())page=i+1;
        if((quests.consumeClick()||market||page>=0) && mc.screen==null)requestOrPreview(mc,market,page);
        if(mc.screen instanceof Terminal t)t.timeout();
    }
    private void receive(String json){
        var mc=Minecraft.getInstance();
        if(mc.player==null)return;
        var data=JsonParser.parseString(json).getAsJsonObject();
        hud.sync(data,tracked);
        if("hud".equals(data.get("op").getAsString()))return;
        openFallbackAt=0;
        hide();
        if(mc.screen instanceof Terminal t){t.update(data);return;}
        if(data.get("op").getAsString().equals("status") && mc.screen==null){
            mc.setScreen(new Terminal(data,openShop,entry,hud,false,this));openShop=false;entry=-1;return;
        }
        if(mc.screen!=null || mc.options.hideGui)return;
        toast=Document.create("afterglow/season.html");
        if(toast==null)return;
        for(String field:new String[]{"title","progress","wallet"})toast.getElementById(field).setTextContent(data.get(field).getAsString());
        toast.getElementById("offer").setTextContent(data.get("notice").getAsString());
        toast.markDirty(7);expires=System.nanoTime()+8_000_000_000L;
    }
    public static final class Terminal extends ApricityScreen {
        /** sample.json, parsed once per resource load. */
        private static JsonObject reference;
        private static boolean referenceMissing;
        private JsonObject data;
        private Document bound;
        private long boundGen;
        private boolean store,sample,confirm,stale;
        private String sampleTrack="q1";
        private int cat,tab,shelf,selected,page;
        private long pending;
        private final String[] cats={"ALL","主线","赛季","副本","事件"};
        private record Quest(String id,String group,String cat,String title,String zone,String desc,
                             String objective,String timer,String[] rewards){}
        private final java.util.List<Quest> list=new java.util.ArrayList<>();
        private final FlightHud playerHud;
        private final AfterglowUI keys;
        private Suite suite;
        private int firstRadar;
        private boolean enteredViaSuite;
        Terminal(JsonObject data,boolean market,int map,FlightHud playerHud,boolean offlinePreview,AfterglowUI keys){
            super("afterglow/terminal.html");this.playerHud=playerHud;this.keys=keys;this.data=data;store=market;firstRadar=map;sample=offlinePreview;enteredViaSuite=map>=0;setPauseGame(false);setShowDefaultBackground(false);
        }
        static void clearCache(){reference=null;referenceMissing=false;}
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
            if(bound!=null&&bound.getRefreshGeneration()!=boundGen){bind(bound);paint();}
        }
        private void bind(Document doc){
            bound=doc;boundGen=doc.getRefreshGeneration();
            suite=new Suite(bound);
            if(firstRadar==6){suite.openDungeon();firstRadar=-1;}else if(firstRadar>=0){suite.open(firstRadar);firstRadar=-1;}
            click("exit",this::onClose);click("quit",this::onClose);
            click("refresh",()->{sample=false;reset();request("season");});
            click("sample",()->{if(sample){sample=false;reset();request("season");}else suite.open(store?7:6);});
            click("shop",()->show(true));click("tasks",()->show(false));
            txt("shop","采购中心  "+key(keys.purchase));txt("tasks","任务  "+key(keys.quests));
            for(int j=0;j<5;j++){
                int i=j;
                click("cat"+i,()->category(i));click("item"+i,()->choose(page*5+i));
                click("tab"+i,()->category(i));click("shelf"+i,()->{shelf=i;confirm=false;paint();});
            }
            click("prev",()->choose(page*5-1));click("next",()->choose(page*5+5));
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
        private void choose(int i){if(list.isEmpty())return;selected=Math.floorMod(i,list.size());page=selected/5;paint();}
        private void show(boolean s){store=s;confirm=false;paint();}
        private void category(int i){if(store){tab=Math.floorMod(i,5);shelf=0;}else{cat=Math.floorMod(i,5);page=selected=0;}confirm=false;paint();}
        private void reset(){cat=tab=shelf=page=selected=0;confirm=false;}
        @Override public boolean keyPressed(int key,int scan,int mods){
            if(key==256 && (mods & 1)!=0){
                bypassPauseOnce=true;
                minecraft.setScreen(new PauseScreen(true));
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
                suite.open(dest);return true;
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
        /** A live snapshot also ends the offline preview that the 1.2 s fallback opened for a slow hub. */
        void update(JsonObject val){if(sample){sample=false;reset();}data=val;pending=0;stale=false;confirm=false;paint();}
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
            if(selected>=list.size())page=selected=0;
        }
        private void quests(){
            load();
            String group="";
            for(int i=0;i<5;i++){
                cls("cat"+i,cat==i?"cat on":"cat");
                int j=page*5+i;
                cls("slot"+i,j<list.size()?"slot":"off");
                if(j>=list.size())continue;
                var q=list.get(j);
                cls("group"+i,group.equals(q.group)?"off":"group flex");
                group=q.group;
                txt("groupname"+i,group);txt("phase"+i,group.equals("进行中")?"进行中 ]":"");
                cls("item"+i,j==selected?"card flex selected":"card flex");
                txt("name"+i,q.title);txt("zone"+i,q.zone);
                cls("limit"+i,q.timer.isEmpty()?"off":"limit flex");
            }
            cls("empty",list.isEmpty()?"group":"off");cls("detail",list.isEmpty()?"off":"detail");
            cls("paging",list.size()>5?"flex":"off");txt("page",(page+1)+" / "+((list.size()+4)/5));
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
            cls("quests",store?"off":"full");cls("store",store?"full":"off");
            txt("sample",sample?"返回联机":"样稿预览");cls("sample",sample||suite.ready()?"link":"off");
            txt("notice",sample?"设计预览 · 数据不结算":pending!=0?"同步中":stale?"同步超时，请重新同步余额":get(data,"notice"));
            if(store)shop();else quests();
            bound.markDirty(7);
        }
    }
}
