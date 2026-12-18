package dev.afterglow.ui;

import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.element.Canvas;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Non-interactive overlay. No Screen, cursor capture, or example data. */
final class FlightHud {
    private Document doc;
    boolean enabled=true;
    private final Map<String,String> cache=new HashMap<>();
    private final Deque<String> lines=new ArrayDeque<>();
    private String node="联机", title="", objective="",dim="";
    private boolean feed;
    private long until,next;
    private int prevX,prevZ,angle;
    private final KeyMapping[] bindings;
    private static final String[] ids={"guideKey","partyKey","questKey","chatKey","shopKey","pullKey","eventKey","bossKey","dungeonKey","radarKey"};
    FlightHud(KeyMapping... bindings){this.bindings=bindings;}
    void close(){if(doc!=null)doc.remove();doc=null;cache.clear();feed=false;}
    void logout(){close();node="联机";title=objective=dim="";lines.clear();next=until=0;}
    void sync(JsonObject data,String selected){
        if(data.has("node"))node=data.get("node").getAsString().equals("srv-aero")?"航空学":"生电";
        if(!data.has("rows"))return;
        title=objective="";
        for(var entry:data.getAsJsonArray("rows")){
            var r=entry.getAsJsonObject();
            if(!r.get("quest").getAsString().equals(selected))continue;
            int now=r.get("current").getAsInt(), goal=r.get("target").getAsInt();
            title=selected;
            objective=r.get("label").getAsString()+"  ("+now+" / "+goal+")";
            if(now<goal)break;
        }
    }
    void message(ClientChatReceivedEvent event){
        if(doc==null||event.isCanceled()||event instanceof ClientChatReceivedEvent.System s && s.isOverlay())return;
        var mc=Minecraft.getInstance();
        if(mc.options.chatVisibility().get()!=net.minecraft.world.entity.player.ChatVisiblity.FULL)return;
        String line=event.getMessage().getString().strip();
        if(line.isEmpty())return;
        if(lines.size()==3)lines.removeFirst();
        lines.addLast(line.length()>46?line.substring(0,45)+"…":line);
        until=System.nanoTime()+9_000_000_000L;
    }
    void layer(RenderGuiLayerEvent.Pre event){
        if(feed&&doc!=null&&Minecraft.getInstance().screen==null&&event.getName().equals(VanillaGuiLayers.CHAT))event.setCanceled(true);
    }
    private boolean changed(String k,String value){return !value.equals(cache.put(k,value));}
    private void text(String id,String value){
        if(changed(id,value)){doc.getElementById(id).setTextContent(value);dirty=true;}
    }
    private void show(String id,boolean visible){
        String cls=visible?"visible":"off";
        if(changed(id,cls)){doc.getElementById(id).setClassName(cls);dirty=true;}
    }
    private boolean dirty;
    void tick(Minecraft mc,String selected){
        var player=mc.player;
        var con=mc.getConnection();
        if(!enabled||mc.options.hideGui||mc.screen!=null||player==null||con==null||mc.level==null){close();return;}
        long time=System.nanoTime();
        if(time>=next&&con.getCommands().getRoot().getChild("season")!=null){
            if(con.getCommands().getRoot().getChild("season").getChild("hud")!=null)con.sendCommand("season hud");
            next=time+15_000_000_000L;
        }
        boolean first=doc==null;
        if(first){
            doc=Document.create("afterglow/tracking.html");
            if(doc==null)return;
            angle=1000;
        }
        if(first||player.tickCount%20==0){
            for(int i=0;i<ids.length;i++)text(ids[i],bindings[i].getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT));
        }
        int x=player.getBlockX(),z=player.getBlockZ();
        String world=mc.level.dimension().location().toString();
        text("node",node);
        text("dimension",switch(world){
            case "minecraft:overworld"->"主世界";
            case "minecraft:the_nether"->"下界";
            case "minecraft:the_end"->"末地";
            case "rocketnautics:deep_space"->"深空";
            default->world.substring(world.indexOf(':')+1).replace('_',' ');
        });
        text("coords","X "+x+" Z "+z);
        show("mission",!title.isBlank()&&selected.equals(title));
        text("target",title);text("objective",objective);
        feed=time<until&&!lines.isEmpty()&&mc.options.chatVisibility().get()==net.minecraft.world.entity.player.ChatVisiblity.FULL;
        show("feed",feed);
        if(feed){text("channel","全部    "+node+"    系统");text("lines",String.join("\n",lines));}
        int yaw=Math.floorMod(Math.round(player.getYRot())+180,360);
        if(angle!=yaw){angle=yaw;doc.getElementById("bearing").setInlineStyleProperty("transform","rotate("+yaw+"deg)");dirty=true;}
        if(first||!world.equals(dim)||player.tickCount%40==0||
             player.tickCount%5==0&&(Math.abs(x-prevX)>=3||Math.abs(z-prevZ)>=3)){
            prevX=x;prevZ=z;dim=world;map(mc,x,z);
        }
        if(dirty){doc.markDirty(7);dirty=false;}
    }
    private void map(Minecraft mc,int x,int z){
        if(!(doc.getElementById("terrain") instanceof Canvas canvas))return;
        canvas.ensureSurface();
        var image=canvas.getSurface();
        if(image==null)return;
        var g=image.createGraphics();
        try{
            g.setComposite(java.awt.AlphaComposite.Clear);
            g.fillRect(0,0,image.getWidth(),image.getHeight());
            g.setComposite(java.awt.AlphaComposite.Src);
            g.scale(image.getWidth()/114.0,image.getHeight()/114.0);
            var pos=new BlockPos.MutableBlockPos();
            for(int i=-18;i<=18;i++)for(int j=-18;j<=18;j++){
                if(i*i+j*j>320)continue;
                int xx=x+i*3,zz=z+j*3;
                var chunk=mc.level.getChunkSource().getChunkNow(xx>>4,zz>>4);
                if(chunk==null)continue;
                int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,xx&15,zz&15);
                if(y<mc.level.getMinBuildHeight())continue;
                pos.set(xx,y,zz);
                int rgb=chunk.getBlockState(pos).getMapColor(mc.level,pos).col;
                if(rgb==0)continue;
                g.setColor(new java.awt.Color((rgb>>16)&255,(rgb>>8)&255,rgb&255,155));
                g.fillRect(56+i*3,56+j*3,3,3);
            }
        }finally{g.dispose();}
        canvas.markSurfaceDirty();dirty=true;
    }
}
