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
            var mm=doc.getElementById("minimapBtn");
            if(mm!=null)mm.addEventListener("click",e->{if(minecraft.screen==this){onClose();if(!JourneyMapBridge.openFullscreenMap())navigate.accept(9);}});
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
    private double prevX,prevZ;
    private float prevScale=-1f, prevZoom=-1f;
    private int angle;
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
        JourneyMapBridge.syncMinimap(true);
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
        double px=player.getX(), pz=player.getZ();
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
        if(first||Math.abs(AfterglowUI.minimapScale-prevScale)>0.005f){
            prevScale=AfterglowUI.minimapScale;
            var mm=doc.getElementById("minimapBtn");
            if(mm!=null){
                float wPct=32.11268f*prevScale;
                float hPct=98.27586f*prevScale;
                mm.setInlineStyleProperty("width",String.format(Locale.ROOT,"%.3f%%",wPct));
                mm.setInlineStyleProperty("height",String.format(Locale.ROOT,"%.3f%%",hPct));
                // Dynamically push chat icon, quest icon, and mission tracker so enlarged minimap NEVER overlaps
                float iconTop=Math.max(54f,77.58621f+(prevScale-1.0f)*98.27586f);
                var goChat=doc.getElementById("go_chat");
                if(goChat!=null){
                    goChat.setInlineStyleProperty("left",String.format(Locale.ROOT,"%.3f%%",16.84859f+wPct+3.94f));
                    goChat.setInlineStyleProperty("top",String.format(Locale.ROOT,"%.3f%%",iconTop));
                }
                var goQuests=doc.getElementById("go_quests");
                if(goQuests!=null){
                    goQuests.setInlineStyleProperty("top",String.format(Locale.ROOT,"%.3f%%",iconTop));
                }
                var mission=doc.getElementById("mission");
                if(mission!=null){
                    float missionTop=54.71406f+Math.max(0f,(prevScale-1.0f)*36.5f);
                    mission.setInlineStyleProperty("top",String.format(Locale.ROOT,"%.3f%%",missionTop));
                }
                dirty=true;
            }
        }
        int yaw=Math.floorMod(Math.round(player.getYRot())+180,360);
        if(angle!=yaw){angle=yaw;doc.getElementById("bearing").setInlineStyleProperty("transform","rotate("+yaw+"deg)");dirty=true;}
        boolean zoomChanged=Math.abs(AfterglowUI.minimapZoom-prevZoom)>0.005f;
        if(first||zoomChanged||!world.equals(dim)||player.tickCount%10==0||
             (player.tickCount%2==0&&(Math.abs(px-prevX)>=0.35||Math.abs(pz-prevZ)>=0.35))){
            prevX=px;prevZ=pz;prevZoom=AfterglowUI.minimapZoom;dim=world;map(mc,px,pz);
        }
        if(dirty){doc.markDirty(7);dirty=false;}
    }
    private void map(Minecraft mc,double cxW,double czW){
        if(!(doc.getElementById("terrain") instanceof Canvas canvas))return;
        canvas.ensureSurface();
        var image=canvas.getSurface();
        if(image==null)return;
        var g=image.createGraphics();
        try{
            int w=image.getWidth(), h=image.getHeight();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            g.setComposite(java.awt.AlphaComposite.Clear);
            g.fillRect(0,0,w,h);

            // Real-time high-readability Endfield tactical cartography (sub-block smooth scroll + live entities)
            double blocksRadius=Math.max(18.0,Math.min(96.0,46.0/AfterglowUI.minimapZoom));
            int grid=96, half=48;
            double bPerCell=(blocksRadius*2.0)/grid;
            var low=new java.awt.image.BufferedImage(grid,grid,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            int[][] H=new int[grid][grid];
            int[][] C=new int[grid][grid];
            boolean[][] W=new boolean[grid][grid];
            var pos=new BlockPos.MutableBlockPos();
            int playerY=mc.player!=null?mc.player.getBlockY():64;
            for(int i=0;i<grid;i++)for(int j=0;j<grid;j++){
                double dx=i-half+0.5, dz=j-half+0.5;
                if(dx*dx+dz*dz>(half+1.5)*(half+1.5))continue;
                int xx=(int)Math.floor(cxW+dx*bPerCell);
                int zz=(int)Math.floor(czW+dz*bPerCell);
                var chunk=mc.level.getChunkSource().getChunkNow(xx>>4,zz>>4);
                if(chunk==null)continue;
                int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,xx&15,zz&15);
                if(y<mc.level.getMinBuildHeight())continue;
                int rgb=0;
                boolean isW=false;
                for(int dy=0;dy<16&&y-dy>=mc.level.getMinBuildHeight();dy++){
                    pos.set(xx,y-dy,zz);
                    var st=chunk.getBlockState(pos);
                    if(st.getFluidState().is(net.minecraft.tags.FluidTags.WATER)){isW=true;rgb=0x1E455C;y=y-dy;break;}
                    if(st.isAir()||!st.blocksMotion()){continue;}
                    int col=st.getMapColor(mc.level,pos).col;
                    if(col!=0){rgb=col;y=y-dy;break;}
                }
                if(rgb==0)continue;
                H[i][j]=y; C[i][j]=rgb; W[i][j]=isW;
            }
            for(int i=0;i<grid;i++)for(int j=0;j<grid;j++){
                int rgb=C[i][j];
                if(rgb==0)continue;
                int y=H[i][j];
                int nr, ng, nb;
                if(W[i][j]){
                    boolean shore=(i>0&&!W[i-1][j]&&C[i-1][j]!=0)||(j>0&&!W[i][j-1]&&C[i][j-1]!=0)
                        ||(i+1<grid&&!W[i+1][j]&&C[i+1][j]!=0)||(j+1<grid&&!W[i][j+1]&&C[i][j+1]!=0);
                    nr=shore?104:26; ng=shore?172:56; nb=shore?204:78;
                }else{
                    // High-readability Endfield tactical shading: 52% real block hue + 48% cool slate relief + crisp contours
                    int r=(rgb>>16)&255, gr=(rgb>>8)&255, b=rgb&255;
                    int lum=(r*30+gr*59+b*11)/100;
                    int sx=(i>0&&i+1<grid&&H[i+1][j]!=0&&H[i-1][j]!=0)?H[i+1][j]-H[i-1][j]:0;
                    int sz=(j>0&&j+1<grid&&H[i][j+1]!=0&&H[i][j-1]!=0)?H[i][j+1]-H[i][j-1]:0;
                    int shade=Math.max(-36,Math.min(42,-(sx+sz)*6));
                    int rel=Math.max(-22,Math.min(28,(y-playerY)*2));
                    boolean contour=(i>0&&H[i-1][j]!=0&&Math.floorDiv(H[i-1][j],4)!=Math.floorDiv(y,4))
                        ||(j>0&&H[i][j-1]!=0&&Math.floorDiv(H[i][j-1],4)!=Math.floorDiv(y,4));
                    nr=(r*52+lum*48)/100+shade+rel;
                    ng=(gr*52+lum*48)/100+shade+rel;
                    nb=(b*52+(int)(lum*1.06)*48)/100+shade+rel;
                    if(contour){nr-=26;ng-=24;nb-=20;}
                    nr=Math.max(18,Math.min(242,nr));
                    ng=Math.max(20,Math.min(244,ng));
                    nb=Math.max(24,Math.min(248,nb));
                }
                double dist=Math.hypot(i-half+0.5,j-half+0.5)/half;
                double fade=dist<=0.74?1.0:Math.max(0.0,1.0-(dist-0.74)/0.26);
                int alpha=(int)Math.round(235*fade*fade);
                low.setRGB(i,j,(alpha<<24)|(nr<<16)|(ng<<8)|nb);
            }

            g.setComposite(java.awt.AlphaComposite.SrcOver);
            g.setClip(new java.awt.geom.Ellipse2D.Double(1,1,w-2,h-2));
            g.drawImage(low,0,0,w,h,null);

            // Soft dark radial vignette ring for seamless Endfield bezel blend
            var vignette=new java.awt.RadialGradientPaint(
                w*0.5f, h*0.5f, w*0.5f,
                new float[]{0.0f, 0.70f, 0.90f, 1.0f},
                new java.awt.Color[]{
                    new java.awt.Color(18,20,24,0),
                    new java.awt.Color(18,20,24,14),
                    new java.awt.Color(16,18,22,120),
                    new java.awt.Color(14,16,20,215)
                }
            );
            g.setPaint(vignette);
            g.fillRect(0,0,w,h);

            // Live nearby entity radar dots (proves real-time tracking at a glance!)
            double cx=w*0.5, cy=h*0.5;
            double pxPerBlock=(w*0.5)/blocksRadius;
            double rimR=w*0.43;
            for(var ent:mc.level.entitiesForRendering()){
                if(ent==mc.player||!(ent instanceof net.minecraft.world.entity.LivingEntity))continue;
                double dx=(ent.getX()-cxW)*pxPerBlock;
                double dz=(ent.getZ()-czW)*pxPerBlock;
                if(dx*dx+dz*dz>(rimR-4)*(rimR-4))continue;
                boolean hostile=ent instanceof net.minecraft.world.entity.monster.Enemy;
                boolean otherPlayer=ent instanceof net.minecraft.world.entity.player.Player;
                g.setColor(new java.awt.Color(14,17,21,210));
                int rDot=otherPlayer?4:(hostile?3:2);
                g.fillOval((int)(cx+dx)-rDot-1,(int)(cy+dz)-rDot-1,(rDot+1)*2,(rDot+1)*2);
                g.setColor(otherPlayer?new java.awt.Color(233,249,59,245):(hostile?new java.awt.Color(248,113,113,235):new java.awt.Color(165,243,252,200)));
                g.fillOval((int)(cx+dx)-rDot,(int)(cy+dz)-rDot,rDot*2,rDot*2);
            }

            // Overlay live JourneyMap waypoints (in-range diamonds + out-of-range rim pointers)
            var pins=JourneyMapBridge.waypoints(mc.level.dimension());
            if(!pins.isEmpty()){
                for(var pin:pins){
                    double dx=(pin.x()-cxW)*pxPerBlock;
                    double dz=(pin.z()-czW)*pxPerBlock;
                    double dist=Math.hypot(dx,dz);
                    var col=new java.awt.Color((pin.color()>>16)&255,(pin.color()>>8)&255,pin.color()&255,245);
                    if(dist<=rimR-4){
                        double mx=cx+dx, my=cy+dz;
                        var dia=new java.awt.geom.Path2D.Double();
                        dia.moveTo(mx,my-6); dia.lineTo(mx+6,my); dia.lineTo(mx,my+6); dia.lineTo(mx-6,my); dia.closePath();
                        g.setColor(new java.awt.Color(14,17,21,230));
                        g.setStroke(new java.awt.BasicStroke(2.4f));
                        g.draw(dia);
                        g.setColor(col);
                        g.fill(dia);
                        g.setColor(new java.awt.Color(255,255,255,220));
                        g.fillOval((int)mx-2,(int)my-2,4,4);
                    }else{
                        double ang=Math.atan2(dz,dx);
                        double mx=cx+Math.cos(ang)*rimR;
                        double my=cy+Math.sin(ang)*rimR;
                        var oldTx=g.getTransform();
                        g.translate(mx,my);
                        g.rotate(ang);
                        var tri=new java.awt.geom.Path2D.Double();
                        tri.moveTo(6,0); tri.lineTo(-4,-4.5); tri.lineTo(-2,0); tri.lineTo(-4,4.5); tri.closePath();
                        g.setColor(new java.awt.Color(14,17,21,220));
                        g.setStroke(new java.awt.BasicStroke(1.8f));
                        g.draw(tri);
                        g.setColor(col);
                        g.fill(tri);
                        g.setTransform(oldTx);
                    }
                }
            }
        }finally{g.dispose();}
        canvas.markSurfaceDirty();dirty=true;
    }
}
