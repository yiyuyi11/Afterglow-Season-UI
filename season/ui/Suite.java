package dev.afterglow.ui;

import com.google.gson.*;
import com.sighs.apricityui.element.Canvas;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.init.Element;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import java.util.*;

/** DOM layouts compiled directly from MC_Season_UI_Suite.html by transfer.cjs. */
final class Suite {
    private final Document doc;
    private final Element stage,fx;
    private final JsonObject layouts,effects;
    /** original.json parsed once and shared by every terminal; cleared by the resource reload listener. */
    private static JsonObject source;
    private static boolean missing;
    /** Blocks from the centre of the radar page's dial to its rim. */
    private static final double RADAR_RANGE=72;
    private Ground ground;
    private MapPaint paint;
    /** Inline entrance animations (finite iteration count). Infinite decorative loops are kept. */
    private static final java.util.regex.Pattern ENTRANCE=java.util.regex.Pattern.compile("animation:(?![^;\"]*infinite)[^;\"]*;");
    private final String[] pages={"radar","activity","gacha","tech","chunk","hud","quest","shop"};
    private String screen="",subView="",tech="t1",pool="gp1",quest="q1",tracked="q1";
    private final Map<String,Integer> cells=new HashMap<>();
    private final Set<String> claims=new HashSet<>();
    private final Map<String,Boolean> perms=new HashMap<>();
    private final int[] bought={0,1,0};
    private int tokens=6500,points=2400;
    private boolean entrance;
    private final boolean ready;
    private final Runnable back;
    private final java.util.function.BiConsumer<Boolean,Integer> terminal;
    private JsonObject data;
    void snapshot(JsonObject latest){
        boolean artChanged=!java.util.Objects.equals(data.get("backgrounds"),latest.get("backgrounds"));
        data=latest;
        if(artChanged&&screen.equals("activity")&&!activeEvent.isBlank())show(activeEvent);
    }
    static String artwork(JsonObject data,String key,String fallback){
        if(data==null||!(data.get("backgrounds") instanceof JsonObject art))return fallback;
        for(String id:key.equals("pass")?List.of(key):List.of(key,"activity")){
            if(!(art.get(id) instanceof JsonPrimitive p)||!p.isString())continue;
            String f=p.getAsString();
            if(f.length()>128||!f.matches("(?:[a-z0-9_-]+/)*[a-z0-9_-]+[.](png|jpg|jpeg)"))continue;
            var loc=net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/"+f);
            if(Minecraft.getInstance().getResourceManager().getResource(loc).isPresent())return f;
        }
        return fallback;
    }
    Suite(JsonObject data,Document doc,Runnable back,java.util.function.BiConsumer<Boolean,Integer> terminal){
        this.data=data;
        this.back=back;
        this.terminal=terminal;
        this.doc=doc;
        stage=doc.getElementById("sourceStage");
        fx=doc.getElementById("sourceFx");
        var root=source();
        ready=root!=null;
        layouts=ready?root.getAsJsonObject("layouts"):new JsonObject();effects=ready?root.getAsJsonObject("fx"):new JsonObject();
        cells.put("3,3",2);cells.put("3,4",2);cells.put("4,3",2);cells.put("2,3",1);cells.put("4,4",1);
        perms.put("container",true);perms.put("autoRally",true);
        var link=doc.getElementById("suite");
        if(ready)link.addEventListener("click",e->open(0));else link.setClassName("off");
    }
    /** Null when a resource pack removed or broke original.json: that only disables the preview pages (logged once per reload). */
    private static JsonObject source(){
        if(source!=null||missing)return source;
        try(var in=Minecraft.getInstance().getResourceManager().openAsReader(
          net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/original.json"))){
            if(JsonParser.parseReader(in) instanceof JsonObject root&&root.get("layouts") instanceof JsonObject&&root.get("fx") instanceof JsonObject){
                try(var field=Minecraft.getInstance().getResourceManager().openAsReader(
                    net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/field.json"))){
                    JsonParser.parseReader(field).getAsJsonObject().entrySet().forEach(e->{
                        root.getAsJsonObject("layouts").add(e.getKey(),e.getValue());
                        root.getAsJsonObject("fx").remove(e.getKey());
                    });
                }catch(java.io.IOException|RuntimeException ex){
                    AfterglowUI.LOG.warn("Unable to load terminal panels",ex);
                }
                return source=root;
            }
            AfterglowUI.LOG.warn("[Afterglow UI] original.json has no layouts/fx, design preview disabled");
        }catch(java.io.IOException|RuntimeException ex){
            AfterglowUI.LOG.warn("[Afterglow UI] original.json unavailable, design preview disabled",ex);
        }
        missing=true;
        return null;
    }
    static void clearCache(){source=null;missing=false;}
    static String location(){
        var p=Minecraft.getInstance().player;
        if(p==null)return "";
        return Worlds.name(p.level().dimension().location().toString())+"   X "+p.getBlockX()+"   Z "+p.getBlockZ();
    }
    private static String biomeTitle(){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return "实时地形扫描";
        var holder=mc.level.getBiome(mc.player.blockPosition());
        var key=holder.unwrapKey().map(k->k.location()).orElse(null);
        if(key==null)return "实时地形扫描";
        String name=Component.translatable("biome."+key.getNamespace()+"."+key.getPath()).getString();
        return "区域测绘 · "+name;
    }
    /** Radar footer hint. The full-map key is JourneyMap's own binding and is shown only when JourneyMap is installed. */
    private static String radarHint(){
        var map=JourneyMapBridge.fullscreenKey();
        return map==null?"Shift+ESC 原版暂停":"Shift+ESC 原版暂停 · "+map.getTranslatedKeyMessage().getString()+" 全屏地图";
    }
    boolean ready(){return ready;}
    boolean active(){return !screen.isEmpty();}
    boolean isRadar(){return screen.equals("radar");}
    boolean isPage(int i){return i>=0 && i<pages.length && screen.equals(pages[i]) && !subView.equals("dungeon");}
    boolean isDungeon(){return screen.equals("radar") && subView.equals("dungeon");}
    void leave(){
        screen="";subView="";
        stage.setInnerHTML("");fx.setInnerHTML("");
        stage.setClassName("off");fx.setClassName("off");
        doc.getElementById("terminalFoot").setClassName("foot flex");
    }
    void openDungeon(){if(ready){subView="dungeon";page("radar","dungeon");}}
    void open(int i){if(ready){subView="";page(pages[i]);}}
    private void page(String name){page(name,name);}
    /** Entrance animations and the transition overlay play only when the page actually changes. */
    private void page(String name,String layout){
        boolean fresh=!name.equals(screen);
        screen=name;entrance=fresh;
        if(name.equals("activity")){activeEvent="";lastArt="";}
        if(name.equals("tech"))tech="t1";
        if(name.equals("gacha"))pool="gp1";
        if(name.equals("quest"))quest="q1";
        for(String id:List.of("quests","store","terminalFoot"))doc.getElementById(id).setClassName("off");
        stage.setClassName(fresh?"source agEnter":"source");fx.setClassName("source");
        show(layout);
        var transition=effects.get(name);
        if(fresh&&transition!=null)fx.setInnerHTML(transition.getAsString());
        doc.markDirty(7);
    }
    private String activeEvent="",lastArt="";
    private void show(String key){
        boolean animate=entrance;entrance=false;
        var layout=layouts.getAsJsonObject(key);
        if(layout==null)return;
        String html=layout.get("doc").getAsString()
            .replace("left:0%;top:0%;width:100%;height:5.69444%;z-index:40;","display:none;")
            .replace("top:5.69444%;width:100%;height:94.30556%;","top:0%;width:100%;height:100%;")
            .replace(">6500<",">"+tokens+"<").replace(">2400<",">"+points+"<")
            .replace("源石锭 6500","源石锭 "+tokens).replace("协议积分 2400","协议积分 "+points);
        if(screen.equals("shop")){
            html=html.replace("赛季限购 3/3","赛季限购 "+(3-bought[0])+"/3")
                .replace("每周限购 4/5","每周限购 "+(5-bought[1])+"/5")
                .replace("赛季限购 2/2","赛季限购 "+(2-bought[2])+"/2");
        }
        if(screen.equals("chunk"))html=html.replace("常加载配额：3 / 6","常加载配额："+Collections.frequency(cells.values(),2)+" / 6");
        if(screen.equals("radar")){
            String loc=location();
            if(!loc.isEmpty())html=html.replace("X -4280 Z 1920 · 18人讨伐中",loc);
            html=html.replace("裂谷盆地 · 冰核巨构",biomeTitle())
                .replace("pauseScreenMode = ENDFIELD_RADAR",radarHint());
            // Strip leftover static prototype polygon, beam, fake arrow, and fake contours inside radar SVG
            html=html.replaceAll("<path d=\"M(?:12,235|18,256|26,278)[^>]*></path>","")
                .replaceAll("<polygon points=\"145,58[^>]*></polygon>","")
                .replaceAll("<line x1=\"184\"[^>]*></line>","")
                .replaceAll("<polygon points=\"188,168[^>]*></polygon>","");
            // Fix bottom buttons clipped by circular overflow:hidden
            html=html.replace("left:9.18919%;top:87.56757%;width:81.62162%;height:8.64865%;","left:18%;top:79%;width:64%;height:9%;");
            // Fix truncated 3-line description text
            html=html.replace("line-height:39px;","line-height:32px;");
            // Fix power icon vertical stem path
            html=html.replace("M12 3v8","M12 2 L12 12");
            // Inject Pseudo-3D terrain canvas inside the circular radar (512x512 crisp relief)
            int radIdx=html.indexOf("efRadarPitch");
            if(radIdx>0){
                int svgIdx=html.indexOf("<svg",radIdx);
                if(svgIdx>0){
                    String canvasTag="<canvas id=\"radarTerrain\" width=\"512\" height=\"512\" style=\"position:absolute;left:0;top:0;width:100%;height:100%;image-rendering:high-quality;pointer-events:none;\"></canvas>";
                    html=html.substring(0,svgIdx)+canvasTag+html.substring(svgIdx);
                }
            }
            // Inject click IDs for Options, Top pills, Power/Disconnect, Shift+ESC, and Right CTA
            html=injectParentId(html,"⚙","esc_opt",2);
            html=injectParentId(html,"赛季等级","esc_level",2);
            html=injectParentId(html,"协议密钥","esc_keys",2);
            html=injectParentId(html,"源石锭","esc_tokens",2);
            html=injectParentId(html,"M12 2 L12 12","esc_exit",1);
            html=injectParentId(html,"Shift+ESC","esc_vanilla",3);
            html=injectParentId(html,"集结传送","esc_cta",2);
            html=injectParentId(html,"启动副本协议","esc_cta",2);
        }
        // Re-rendering the same page after a click must not slide every element in again.
        if(!animate)html=ENTRANCE.matcher(html).replaceAll("");
        if(key.equals("activity")||key.matches("a[1-4]")){
            activeEvent=key.equals("activity")?"a1":key;
            String file=artwork(data,activeEvent,switch(activeEvent){
                case "a2" -> "verdigris.jpg";
                case "a3" -> "cinnabar.jpg";
                default -> "gloam.jpg";
            });
            for(int i=0;i<4;i++){
                String thumb=artwork(data,"a"+(i+1),null);
                if(thumb!=null)html=html.replaceFirst("(<img id=\"eventThumb"+i+"\" src=\")[^\"]+","$1"+thumb);
            }
            if(file!=null)html=html.replaceFirst("(<img id=\"eventArt\"[^>]* src=\")[^\"]+","$1"+file);
            if(animate&&!lastArt.isBlank()){
                html="<img src=\""+lastArt+"\" style=\"position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover;pointer-events:none;animation:eventExit 90ms linear 510ms both;\">"+html;
            }
            lastArt=file;
        }
        stage.setInnerHTML(html);
        bindExtra("agBack",back);
        if(screen.equals("radar")){
            bindExtra("esc_opt",()->{var mc=Minecraft.getInstance();mc.setScreen(new OptionsScreen(mc.screen,mc.options));});
            bindExtra("esc_level",()->page("activity"));
            bindExtra("esc_keys",()->page("gacha"));
            bindExtra("esc_tokens",()->page("shop"));
            bindExtra("esc_exit",()->AfterglowUI.openVanillaPause(Minecraft.getInstance()));
            bindExtra("esc_vanilla",()->AfterglowUI.openVanillaPause(Minecraft.getInstance()));
            bindExtra("esc_cta",()->{
                var mc=Minecraft.getInstance();
                if(mc.player!=null&&mc.level!=null&&!subView.equals("dungeon")){
                    JourneyMapBridge.setTacticalZone(mc.level.dimension(),mc.player.blockPosition(),"世界讨伐集结区",48);
                    if(JourneyMapBridge.openFullscreenMap())return;
                }
                mc.setScreen(null);
                if(mc.player!=null)mc.player.displayClientMessage(Component.literal(
                    subView.equals("dungeon")?"[协议终端] 副本协议待服务端配置动态维度模板":"[协议终端] 已标记世界讨伐集结坐标"),false);
            });
            radar();
        }
        var actions=layout.getAsJsonArray("actions");
        for(int i=0;i<actions.size();i++){
            var pair=actions.get(i).getAsJsonArray();
            String action=pair.get(0).getAsString(),v=pair.get(1).getAsString();
            var button=doc.getElementById("ref"+i);
            if(button==null)continue;
            button.addEventListener("click",e->act(action,v,button));
            if(action.equals("mclaim")&&claims.contains(v))button.setTextContent("已模拟领取");
            if(action.equals("perm")){
                boolean on=perms.getOrDefault(v,false);
                button.setInlineStyleProperty("background-color",on?"#fcea00":"#383838");
                button.setInlineStyleProperty("color",on?"#191919":"#d9d9d9");
                button.setTextContent(on?"开启":"关闭");
            }
            if(action.equals("qTrackBtn"))button.setInnerHTML(button.getInnerHTML().replace("停止追踪","开始追踪").replace("开始追踪",tracked.equals(quest)?"停止追踪":"开始追踪"));
            if(action.equals("ck")){
                int state=cells.getOrDefault(v,0);
                button.setInlineStyleProperty("background-color",new String[]{"rgba(20,20,20,0.72)","rgba(6,162,162,0.32)","rgba(252,234,0,0.32)"}[state]);
                button.setInlineStyleProperty("border-color",new String[]{"#484848","#06a2a2","#fcea00"}[state]);
            }
        }
        doc.markDirty(7);
    }
    private static String injectParentId(String html,String marker,String id,int levelsUp){
        int pos=html.indexOf(marker);
        if(pos<0)return html;
        int cur=pos;
        for(int k=0;k<levelsUp;k++){
            cur=html.lastIndexOf("<div ",cur-1);
            if(cur<0)return html;
        }
        if(html.substring(cur,Math.min(html.length(),cur+40)).contains("id="))return html;
        return html.substring(0,cur)+"<div id=\""+id+"\" "+html.substring(cur+5).replaceFirst("style=\"","style=\"cursor:pointer;");
    }
    private void bindExtra(String id,Runnable fn){
        var el=doc.getElementById(id);
        if(el!=null)el.addEventListener("click",e->fn.run());
    }
    /** The radar page's dial: the HUD minimap's survey map over a wider range, drawn once per visit. */
    private void radar(){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return;
        if(!(doc.getElementById("radarTerrain") instanceof Canvas canvas))return;
        canvas.ensureSurface();
        var image=canvas.getSurface();
        if(image==null)return;
        if(ground==null){ground=new Ground();paint=new MapPaint(5);}
        double x=mc.player.getX(), z=mc.player.getZ();
        ground.sample(mc,x,z,RADAR_RANGE);
        paint.terrain(ground.rgb,ground.y,mc.player.getBlockY());
        int w=image.getWidth(), h=image.getHeight();
        canvas.clearSurfaceRect(0,0,w,h);
        var g=image.createGraphics();
        try{
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            paint.ground(g,w,h,ground.slideX,ground.slideZ);
            double cx=w*.5, cy=h*.5, scale=cx/RADAR_RANGE, rim=w*.475;
            for(var pin:JourneyMapBridge.waypoints(mc.level.dimension())){
                double dx=(pin.x()-x)*scale, dz=(pin.z()-z)*scale, angle=Math.atan2(dz,dx);
                var color=new java.awt.Color(pin.color());
                if(Math.hypot(dx,dz)<rim-6)paint.waypoint(g,cx+dx,cy+dz,color);
                else MapPaint.pointer(g,cx+Math.cos(angle)*rim,cy+Math.sin(angle)*rim,angle,color);
            }
            MapPaint.heading(g,cx,cy,Math.toRadians(mc.player.getYRot()+180.0));
        }finally{g.dispose();}
        canvas.markSurfaceDirty();
    }
    private void act(String k,String v,Element b){
        switch(k){
            case "screen"->{if(v.equals("hud"))back.run();
                else if(v.equals("shop")||v.equals("quest")){leave();terminal.accept(v.equals("shop"),-1);}
                else if(v.equals("activity")||v.equals("gacha"))terminal.accept(false,v.equals("activity")?1:2);
                else {subView="";page(v);}}
            case "qcat"->show(v.equals("ALL")?"quest":"cat"+v);
            case "qid"->{quest=v;show(v);}
            case "qTrackBtn"->{tracked=tracked.equals(quest)?"":quest;show(quest);}
            case "eventLink"->terminal.accept(false,Integer.parseInt(v));
            case "atab"->{if(!v.equals(activeEvent)){entrance=true;show(v);}}
            case "mclaim"->{claims.add(v);b.setTextContent("已模拟领取");}
            case "rfocus"->{subView=v.equals("boss")?"":"dungeon";show(v.equals("boss")?"radar":"dungeon");}
            case "stab"->show("tab"+v);
            case "shelf"->show("shelf"+v);
            case "buy"->{
                int i=v.charAt(1)-'1',cost=new int[]{1200,400,800}[i];
                if(points>=cost&&bought[i]<new int[]{3,5,2}[i]){points-=cost;bought[i]++;show("shop");}
            }
            case "farmTokensBtn"->{tokens=Math.min(999999,tokens+5000);show(pool);}
            case "gpool"->{pool=v;show(pool);}
            case "pull"->{int n=Integer.parseInt(v);if(tokens>=500*n){tokens-=500*n;show(pool+"x"+n);}else b.setTextContent("模拟代币不足");}
            case "closePull"->show(pool);
            case "tsrv"->{tech=v.equals("aero")?"t1":"s1";show(tech+"-0");}
            case "tid"->{tech=v;show(tech+"-0");}
            case "pstep"->show(tech+"-"+v);
            case "cch"->show(v.equals("全部")?"hud":"chat"+v);
            case "chatToggleBtn"->show("closed");
            case "hudChatIcon"->show(doc.getElementById("ref23")==null?"hud":"closed");
            case "ck"->{
                int next=(cells.getOrDefault(v,0)+1)%3;
                if(next!=2||Collections.frequency(cells.values(),2)<6)cells.put(v,next);
                var mc=Minecraft.getInstance();
                if(mc.player!=null&&mc.level!=null)JourneyMapBridge.syncChunkClaims(mc.level.dimension(),mc.player.chunkPosition().x,mc.player.chunkPosition().z,cells);
                show("chunk");
            }
            case "perm"->{perms.put(v,!perms.getOrDefault(v,false));show("chunk");}
        }
        doc.markDirty(7);
    }
}
