package dev.afterglow.ui;

import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.init.Element;
import net.minecraft.client.Minecraft;
import java.util.*;

/** DOM layouts compiled directly from MC_Season_UI_Suite.html by transfer.cjs. */
final class Suite {
    private final Document doc;
    private final Element stage,fx;
    private final JsonObject layouts,effects;
    private final String[] pages={"radar","activity","gacha","tech","chunk","hud","quest","shop"};
    private String screen="",subView="",tech="t1",pool="gp1",quest="q1",tracked="q1";
    private final Map<String,Integer> cells=new HashMap<>();
    private final Set<String> claims=new HashSet<>();
    private final Map<String,Boolean> perms=new HashMap<>();
    private final int[] bought={0,1,0};
    private int tokens=6500,points=2400;
    Suite(Document doc){
        this.doc=doc;
        stage=doc.getElementById("sourceStage");
        fx=doc.getElementById("sourceFx");
        try(var in=Minecraft.getInstance().getResourceManager().openAsReader(
          net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/original.json"))){
            var root=JsonParser.parseReader(in).getAsJsonObject();
            layouts=root.getAsJsonObject("layouts");effects=root.getAsJsonObject("fx");
        }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
        cells.put("3,3",2);cells.put("3,4",2);cells.put("4,3",2);cells.put("2,3",1);cells.put("4,4",1);
        perms.put("container",true);perms.put("autoRally",true);
        doc.getElementById("suite").addEventListener("click",e->open(0));
    }
    static String location(){
        var p=Minecraft.getInstance().player;
        if(p==null)return "";
        String dim=p.level().dimension().location().toString();
        return (dim.equals("minecraft:overworld")?"主世界":dim)+"   X "+p.getBlockX()+"   Z "+p.getBlockZ();
    }
    boolean active(){return !screen.isEmpty();}
    boolean isPage(int i){return i>=0 && i<pages.length && screen.equals(pages[i]) && !subView.equals("dungeon");}
    boolean isDungeon(){return screen.equals("radar") && subView.equals("dungeon");}
    void leave(){
        screen="";subView="";
        stage.setInnerHTML("");fx.setInnerHTML("");
        stage.setClassName("off");fx.setClassName("off");
        doc.getElementById("terminalFoot").setClassName("foot flex");
    }
    void openDungeon(){page("radar");subView="dungeon";show("dungeon");}
    void open(int i){subView="";page(pages[i]);}
    private void page(String name){
        screen=name;
        if(name.equals("tech"))tech="t1";
        if(name.equals("gacha"))pool="gp1";
        if(name.equals("quest"))quest="q1";
        for(String id:List.of("quests","store","terminalFoot"))doc.getElementById(id).setClassName("off");
        stage.setClassName("source");fx.setClassName("source");
        show(name);
        fx.setInnerHTML(effects.get(name).getAsString());doc.markDirty(7);
    }
    private void show(String key){
        var layout=layouts.getAsJsonObject(key);
        if(layout==null)return;
        String html=layout.get("doc").getAsString()
            .replace(">6500<",">"+tokens+"<").replace(">2400<",">"+points+"<")
            .replace("源石锭 6500","源石锭 "+tokens).replace("协议积分 2400","协议积分 "+points);
        if(screen.equals("shop")){
            html=html.replace("赛季限购 3/3","赛季限购 "+(3-bought[0])+"/3")
                .replace("每周限购 4/5","每周限购 "+(5-bought[1])+"/5")
                .replace("赛季限购 2/2","赛季限购 "+(2-bought[2])+"/2");
        }
        if(screen.equals("chunk"))html=html.replace("常加载配额：3 / 6","常加载配额："+Collections.frequency(cells.values(),2)+" / 6");
        stage.setInnerHTML(html);
        var actions=layout.getAsJsonArray("actions");
        for(int i=0;i<actions.size();i++){
            var pair=actions.get(i).getAsJsonArray();
            String action=pair.get(0).getAsString(),v=pair.get(1).getAsString();
            var button=doc.getElementById("ref"+i);
            if(button==null)continue;
            button.addEventListener("click",e->act(action,v,button));
            if(action.equals("mclaim")&&claims.contains(v))button.setTextContent("已领取");
            if(action.equals("perm"))button.setInlineStyleProperty("background-color",perms.getOrDefault(v,false)?"#e9f93b":"#31343a");
            if(action.equals("qTrackBtn"))button.setInnerHTML(button.getInnerHTML().replace("停止追踪","开始追踪").replace("开始追踪",tracked.equals(quest)?"停止追踪":"开始追踪"));
            if(action.equals("ck")){
                int state=cells.getOrDefault(v,0);
                button.setInlineStyleProperty("background-color",new String[]{"rgba(0,0,0,0.35)","rgba(56,189,248,0.2)","rgba(233,249,59,0.28)"}[state]);
                button.setInlineStyleProperty("border-color",new String[]{"#45494e","#38bdf8","#e9f93b"}[state]);
                button.setInnerHTML(button.getInnerHTML().replaceAll(">[·■⚡]<",">"+new String[]{"·","■","⚡"}[state]+"<"));
            }
        }
        doc.markDirty(7);
    }
    private void act(String k,String v,Element b){
        switch(k){
            case "screen"->{if(v.equals("hud"))Minecraft.getInstance().setScreen(null);else page(v);}
            case "qcat"->show(v.equals("ALL")?"quest":"cat"+v);
            case "qid"->{quest=v;show(v);}
            case "qTrackBtn"->{tracked=tracked.equals(quest)?"":quest;show(quest);}
            case "atab"->show(v);
            case "mclaim"->{claims.add(v);b.setTextContent("已领取");}
            case "rfocus"->show(v.equals("boss")?"radar":"dungeon");
            case "stab"->show("tab"+v);
            case "shelf"->show("shelf"+v);
            case "buy"->{
                int i=v.charAt(1)-'1',cost=new int[]{1200,400,800}[i];
                if(points>=cost&&bought[i]<new int[]{3,5,2}[i]){points-=cost;bought[i]++;show("shop");}
            }
            case "farmTokensBtn"->{tokens+=5000;show(pool);}
            case "gpool"->{pool=v;show(pool);}
            case "pull"->{int n=Integer.parseInt(v);if(tokens>=500*n){tokens-=500*n;show(pool+"x"+n);}}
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
                show("chunk");
            }
            case "perm"->{perms.put(v,!perms.getOrDefault(v,false));show("chunk");}
        }
        doc.markDirty(7);
    }
}
