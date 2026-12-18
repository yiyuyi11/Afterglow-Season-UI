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

/** Passive during play. Only Alt and chat open an interactive AUI screen. */
final class FlightHud {
    private Document doc;
    boolean enabled=true;
    private final Map<String,String> cache=new HashMap<>();
    private record Line(String channel,String message){}
    private final Deque<Line> lines=new ArrayDeque<>();
    private static final String[] channels={"全部","航空学","生电","小队","系统"};
    private int channel;
    private boolean composing;
    private String draft="";
    private Pointer pointer;
    private final java.util.function.IntConsumer navigate;
    private static final String[] actions={"guide","party","quests","chat","shop","pull","events","boss","dungeon","radar"};
    private void add(String ch,String value){
        if(lines.size()>=80)lines.removeFirst();
        lines.addLast(new Line(ch,value));
        until=System.nanoTime()+9_000_000_000L;
    }
    private String recent(){
        var out=new LinkedList<String>();
        for(var it=lines.descendingIterator();it.hasNext()&&out.size()<4;){
            Line l=it.next();
            if(channel!=0&&!channels[channel].equals(l.channel))continue;
            String msg=l.message;
            out.addFirst("["+l.channel+"] "+(msg.length()>48?msg.substring(0,47)+"…":msg));
        }
        return String.join("\n",out);
    }
    private void openInput(){
        composing=true;
        refreshFeed();
        var input=doc.getElementById("chatInput");
        input.setValue(draft);
        input.focus();
        doc.markDirty(7);
    }
    private void submit(){
        if(!composing||pointer==null||doc==null)return;
        var mc=Minecraft.getInstance();
        var con=mc.getConnection();
        if(con==null||mc.player==null)return;
        var input=doc.getElementById("chatInput");
        String msg=input.getValue().strip();
        if(msg.isEmpty())return;
        if(msg.length()>256||!net.minecraft.util.StringUtil.filterText(msg).equals(msg)){
            warn("消息过长或含不支持的字符");return;
        }
        if(msg.startsWith("/")){
            if(msg.length()==1)return;
            con.sendCommand(msg.substring(1));
        }else if(channel==4){warn("系统频道只读");return;}
        else if(channel==3){
            if(mc.player.getTeam()==null){warn("尚未加入本服队伍");return;}
            if(msg.length()>248){warn("队伍消息过长");return;}
            con.sendCommand("teammsg "+msg);
        }else if(channel==0||channels[channel].equals(node)){
            con.sendChat(msg);
        }else{
            if(node.equals("联机")){warn("正在同步服务器信息");return;}
            if(msg.length()>180){warn("跨服消息最多 180 字符");return;}
            con.sendCommand("season chat "+msg);
        }
        draft="";input.setValue("");input.focus();doc.markDirty(7);
    }
    private void warn(String s){
        doc.getElementById("lines").setTextContent(s);
        doc.markDirty(7);
    }
    private void refreshFeed(){
        boolean allowed=Minecraft.getInstance().options.chatVisibility().get()==net.minecraft.world.entity.player.ChatVisiblity.FULL;
        feed=allowed&&(composing||(System.nanoTime()<until&&!lines.isEmpty()));
        show("feed",feed);show("compose",feed&&composing);
        if(feed){
            for(int i=0;i<5;i++){
                String cl=i==channel?"tab active":"tab";
                if(changed("channel"+i,cl)){doc.getElementById("channel"+i).setClassName(cl);dirty=true;}
            }
            text("lines",recent());
            String hint=switch(channel){
                case 4->"系统频道只读";
                case 3->"发送到本服队伍";
                case 0->"本服聊天或 /命令";
                default->(channels[channel].equals(node)?"本服聊天":"跨服发送至 "+channels[channel]);
            };
            if(changed("hint",hint))doc.getElementById("chatInput").setAttribute("placeholder",hint);
        }
    }
    private void fold(){
        if(composing){draft=doc.getElementById("chatInput").getValue();doc.getElementById("chatInput").setValue("");}
        composing=false;until=0;
        if(pointer!=null)pointer.onClose();
    }
    void input(Minecraft mc,boolean alt,boolean chatPressed){
        if(mc.player==null||mc.level==null||mc.options.hideGui||(!enabled&&!chatPressed))return;
        if(mc.screen==null&&(chatPressed||alt)){
            if(chatPressed)enabled=true;
            close();
            mc.setScreen(new Pointer(chatPressed));
        }
    }
    private final class Pointer extends com.sighs.apricityui.screen.ApricityScreen {
        private final boolean chatStart;
        Pointer(boolean chatStart){
            super("afterglow/interaction.html");this.chatStart=chatStart;
            setPauseGame(false);setShowDefaultBackground(false);
        }
        private void click(String id,Runnable f){doc.getElementById(id).addEventListener("click",e->{if(minecraft.screen==this)f.run();});}
        @Override protected void init(){
            super.init();
            if(doc==getLinkedDocument())return;
            pointer=this;doc=getLinkedDocument();cache.clear();angle=1000;dim="";
            for(int j=0;j<actions.length;j++){
                int i=j;
                click("go_"+actions[i],()->{
                    if(i==3){if(composing)fold();else openInput();}
                    else {onClose();navigate.accept(i);}
                });
            }
            click("mission",()->{onClose();navigate.accept(2);});
            for(int j=0;j<5;j++){
                int i=j;
                click("channel"+i,()->{
                    channel=i;
                    if(!composing)openInput();
                    else {refreshFeed();doc.getElementById("chatInput").focus();doc.markDirty(7);}
                });
            }
            click("fold",FlightHud.this::fold);
            click("send",FlightHud.this::submit);
            doc.getElementById("chatInput").addEventListener("keydown",e->{
                if(e instanceof com.sighs.apricityui.event.KeyEvent k&&(k.keyCode==257||k.keyCode==335)){
                    e.preventDefault();submit();
                }
            });
            if(chatStart)openInput();
            FlightHud.this.tick(minecraft, FlightHud.this.title);
        }
        @Override public void tick(){
            if(!composing&&!com.mojang.blaze3d.platform.InputConstants.isKeyDown(minecraft.getWindow().getWindow(),342))onClose();
        }
        @Override public boolean keyPressed(int key,int scan,int mods){
            if(key==256){fold();return true;}
            if(composing&&(key==257||key==335)){submit();return true;}
            if(!composing&&bindings[3].matches(key,scan)){openInput();return true;}
            return super.keyPressed(key,scan,mods);
        }
        @Override public void removed(){
            if(pointer==this){
                if(composing&&doc!=null)draft=doc.getElementById("chatInput").getValue();
                pointer=null;doc=null;composing=false;feed=false;cache.clear();
            }
            super.removed();
        }
    }
    private String node="联机", title="", objective="",dim="";
    private boolean feed;
    private long until,next;
    private int prevX,prevZ,angle;
    private final KeyMapping[] bindings;
    private static final String[] ids={"guideKey","partyKey","questKey","chatKey","shopKey","pullKey","eventKey","bossKey","dungeonKey","radarKey"};
    FlightHud(java.util.function.IntConsumer nav,KeyMapping... bindings){this.navigate=nav;this.bindings=bindings;}
    void close(){if(doc!=null&&pointer==null)doc.remove();doc=null;cache.clear();feed=false;}
    void logout(){close();pointer=null;draft="";composing=false;channel=0;node="联机";title=objective=dim="";lines.clear();next=until=0;}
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
        if(!enabled||Minecraft.getInstance().getConnection()==null||event.isCanceled()||event instanceof ClientChatReceivedEvent.System s && s.isOverlay())return;
        var mc=Minecraft.getInstance();
        if(mc.options.chatVisibility().get()!=net.minecraft.world.entity.player.ChatVisiblity.FULL)return;
        String line=event.getMessage().getString().strip();
        if(line.isEmpty())return;
        String ch=event instanceof ClientChatReceivedEvent.System?"系统":node;
        if(event instanceof ClientChatReceivedEvent.System){
            for(String name:channels)if(line.startsWith("["+name+"] ")){ch=name;line=line.substring(name.length()+3);break;}
            if(line.startsWith("[跨服发送]"))ch=node.equals("航空学")?"生电":"航空学";
        }else if(event.getBoundChatType()!=null&&
                (event.getBoundChatType().chatType().is(net.minecraft.network.chat.ChatType.TEAM_MSG_COMMAND_INCOMING)
                || event.getBoundChatType().chatType().is(net.minecraft.network.chat.ChatType.TEAM_MSG_COMMAND_OUTGOING)))ch="小队";
        add(ch,line);
    }
    void layer(RenderGuiLayerEvent.Pre event){
        if(feed&&doc!=null&&(Minecraft.getInstance().screen==null||pointer!=null)&&event.getName().equals(VanillaGuiLayers.CHAT))event.setCanceled(true);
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
        if(pointer!=null&&mc.screen==pointer&&mc.options.hideGui)pointer.onClose();
        if(!enabled||mc.options.hideGui||(mc.screen!=null&&mc.screen!=pointer)||player==null||mc.level==null){close();return;}
        long time=System.nanoTime();
        if(con!=null&&time>=next&&con.getCommands().getRoot().getChild("season")!=null){
            if(con.getCommands().getRoot().getChild("season").getChild("hud")!=null)con.sendCommand("season hud");
            next=time+15_000_000_000L;
        }
        boolean first=doc==null;
        if(first){
            doc=Document.create("afterglow/tracking.html");
            if(doc==null)return;
            angle=1000;
        }
        if(first||!cache.containsKey("guideKey")||player.tickCount%20==0){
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
        refreshFeed();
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
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setComposite(java.awt.AlphaComposite.Clear);
            g.fillRect(0,0,image.getWidth(),image.getHeight());
            g.setComposite(java.awt.AlphaComposite.SrcOver);
            g.setClip(new java.awt.geom.Ellipse2D.Double(1,1,image.getWidth()-2,image.getHeight()-2));
            g.scale(image.getWidth()/228.0,image.getHeight()/228.0);
            var pos=new BlockPos.MutableBlockPos();
            for(int i=-28;i<=28;i++)for(int j=-28;j<=28;j++){
                if(i*i+j*j>784)continue;
                int xx=x+i*2,zz=z+j*2;
                var chunk=mc.level.getChunkSource().getChunkNow(xx>>4,zz>>4);
                if(chunk==null)continue;
                int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,xx&15,zz&15);
                if(y<mc.level.getMinBuildHeight())continue;
                int rgb=0;
                for(int dy=0;dy<=3&&rgb==0&&y-dy>=mc.level.getMinBuildHeight();dy++){
                    pos.set(xx,y-dy,zz);
                    rgb=chunk.getBlockState(pos).getMapColor(mc.level,pos).col;
                }
                if(rgb==0)continue;
                g.setColor(new java.awt.Color((rgb>>16)&255,(rgb>>8)&255,rgb&255,175));
                g.fillRect(112+i*4,112+j*4,4,4);
            }
        }finally{g.dispose();}
        canvas.markSurfaceDirty();dirty=true;
    }
}
