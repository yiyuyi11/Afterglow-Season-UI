package dev.afterglow.ui;

import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.element.Canvas;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Passive during play. Only Alt and chat open an interactive AUI screen. AUI invalidates exactly the elements each
 *  write touches (text: relayout, transform and canvas: repaint), so nothing here marks the whole document dirty. */
final class FlightHud {
    /** Passive overlay (tracking.html). It survives screens and Alt taps: AUI stops drawing overlays while a screen or F1 is up. */
    private Document hud;
    /** Page tick() writes into: the overlay, or the Pointer's interaction.html. */
    private Document doc;
    boolean enabled=true;
    private final Map<String,String> cache=new HashMap<>();
    private record Line(String channel,String message,long at){}
    private final Deque<Line> lines=new ArrayDeque<>();
    private static final String[] channels={"全部","航空学","生电","小队","系统"};
    private int channel;
    private boolean composing;
    private String draft="";
    private Pointer pointer;
    private final java.util.function.IntConsumer navigate;
    private static final String[] actions={"guide","party","quests","chat","shop","pull","events","boss","dungeon","radar"};
    /** Lines since the compose bar was last open (the chat icon's badge), and filters that have not shown their newest line. */
    private int unread;
    private final boolean[] unseen=new boolean[5];
    private void add(String ch,String value){
        if(lines.size()>=80)lines.removeFirst();
        long now=System.nanoTime();
        lines.addLast(new Line(ch,value,now));
        int k=Math.max(0,Arrays.asList(channels).indexOf(ch));
        boolean shown=channel==0||channel==k;
        if(!composing)unread++;
        if(!composing||!shown)unseen[k]=true;
        // Only a message the active filter shows may open the feed, which also hides vanilla chat.
        if(shown)until=now+9_000_000_000L;
    }
    /** The last four lines the filter shows, one element each; the newest enters with an animation once. */
    private String recent(){
        var out=new LinkedList<String>();
        long fresh=System.nanoTime()-1_000_000_000L;
        for(var it=lines.descendingIterator();it.hasNext()&&out.size()<4;){
            Line l=it.next();
            if(channel!=0&&!channels[channel].equals(l.channel))continue;
            String msg=l.message;
            out.addFirst("<div class=\"ln k"+Math.max(0,Arrays.asList(channels).indexOf(l.channel))+(out.isEmpty()&&l.at>fresh?" new":"")+"\"><b>"
                +safe(l.channel)+"</b><span>"+safe(msg.length()>48?msg.substring(0,47)+"…":msg)+"</span></div>");
        }
        return String.join("",out);
    }
    private static String safe(String raw){return raw.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
    /** Compose status under the input: what was just sent, or why it was not (4 s). */
    private String note="";
    private boolean alarm;
    private long noteUntil,sentAt;
    private void status(String s,boolean warning){
        note=s;alarm=warning;noteUntil=System.nanoTime()+(warning?4_000_000_000L:2_500_000_000L);
        if(doc!=null)refreshFeed();
    }
    private void openInput(){
        composing=true;
        refreshFeed();
        var input=doc.getElementById("chatInput");
        input.setValue(draft);
        input.focus();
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
        String sent;
        if(msg.startsWith("/")){
            if(msg.length()==1)return;
            con.sendCommand(msg.substring(1));sent="已提交命令";
        }else if(channel==4){warn("系统频道只读");return;}
        else if(channel==3){
            if(mc.player.getTeam()==null){warn("尚未加入本服队伍");return;}
            if(msg.length()>248){warn("队伍消息过长");return;}
            con.sendCommand("teammsg "+msg);sent="已发送到本服队伍";
        }else if(channel==0||channels[channel].equals(node)){
            con.sendChat(msg);sent="已发送 · 本服聊天";
        }else{
            if(node.equals("联机")){warn("正在同步服务器信息");return;}
            if(msg.length()>180){warn("跨服消息最多 180 字符");return;}
            con.sendCommand("season chat "+msg);sent="已提交跨服中继 · 每 5 秒最多 3 条";
        }
        sentAt=System.nanoTime();status(sent,false);
        draft="";input.setValue("");input.focus();
    }
    private void warn(String s){status(s,true);}
    private void refreshFeed(){
        boolean allowed=Minecraft.getInstance().options.chatVisibility().get()==net.minecraft.world.entity.player.ChatVisiblity.FULL;
        long now=System.nanoTime();
        feed=allowed&&(composing||(now<until&&!lines.isEmpty()));
        if(composing){unread=0;if(channel==0)Arrays.fill(unseen,false);else unseen[channel]=false;}
        // The passive feed fades out over its last 450 ms (CSS transition on .fading).
        cls("feed",!feed?"off":composing?"visible open":until-now<450_000_000L?"visible fading":"visible");
        show("compose",feed&&composing);
        if(feed){
            boolean any=false;
            for(int i=1;i<5;i++)any|=unseen[i];
            for(int i=0;i<5;i++)cls("channel"+i,i==channel?"tab active":(i==0?any:unseen[i])?"tab unread":"tab");
            html("lines",recent());
            boolean live=now<noteUntil;
            text("status",live?note:"");cls("status",live?(alarm?"warn":"sent"):"");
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
        composing=false;until=0;channel=0;
        if(pointer!=null)pointer.onClose();
    }
    void input(Minecraft mc,boolean alt,boolean chatPressed){
        if(mc.player==null||mc.level==null||mc.options.hideGui||(!enabled&&!chatPressed))return;
        if(mc.screen==null&&(chatPressed||alt)){
            if(chatPressed)enabled=true;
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
            var page=getLinkedDocument();
            if(page==null||doc==page)return;
            pointer=this;use(page);bind();
            if(chatStart)openInput();
            FlightHud.this.tick(minecraft, FlightHud.this.title);
        }
        /** Attaches the listeners; again after a resource reload rebuilt the page. */
        void bind(){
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
                    else {refreshFeed();doc.getElementById("chatInput").focus();}
                });
            }
            click("fold",FlightHud.this::fold);
            click("send",FlightHud.this::submit);
            doc.getElementById("chatInput").addEventListener("keydown",e->{
                if(e instanceof com.sighs.apricityui.event.KeyEvent k&&(k.keyCode==257||k.keyCode==335)){
                    e.preventDefault();submit();
                }
            });
        }
        @Override public void tick(){
            if(!composing&&!held(pointerKey))onClose();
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
                // Back to the passive feed, which always shows every channel.
                pointer=null;doc=null;composing=false;feed=false;channel=0;cache.clear();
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
    private long gen;
    /** Set when tick() writes into a new or rebuilt page, until one full pass has filled it. */
    private boolean fresh;
    private final KeyMapping pointerKey;
    private final KeyMapping[] bindings;
    private static final String[] ids={"guideKey","partyKey","questKey","chatKey","shopKey","pullKey","eventKey","bossKey","dungeonKey","radarKey"};
    FlightHud(java.util.function.IntConsumer nav,KeyMapping pointerKey,KeyMapping... bindings){this.navigate=nav;this.pointerKey=pointerKey;this.bindings=bindings;}
    /** Physical state of k's bound key, polled so it also works while the Pointer screen has the keyboard. */
    static boolean held(KeyMapping k){
        if(k.isUnbound())return false;
        var key=k.getKey();
        long win=Minecraft.getInstance().getWindow().getWindow();
        return key.getType()==com.mojang.blaze3d.platform.InputConstants.Type.MOUSE
            ?org.lwjgl.glfw.GLFW.glfwGetMouseButton(win,key.getValue())==org.lwjgl.glfw.GLFW.GLFW_PRESS
            :com.mojang.blaze3d.platform.InputConstants.isKeyDown(win,key.getValue());
    }
    private void use(Document target){doc=target;gen=target.getRefreshGeneration();cache.clear();fresh=true;}
    /** Drops the overlay; only on logout or when the HUD is switched off. */
    void close(){
        if(hud!=null){hud.remove();hud=null;}
        if(pointer==null){doc=null;feed=false;}
        cache.clear();
    }
    void logout(){
        lastLevel=null;resumeOverlay=0;close();pointer=null;draft="";composing=false;channel=0;node="联机";title=objective=count=kind=dim="";lines.clear();next=until=0;
        unread=0;Arrays.fill(unseen,false);noteUntil=sentAt=0;progress=0;complete=false;
    }
    /** Tracked card: the first objective still open (or the last one once all are met), its type colour and progress. */
    private String count="",kind="";
    private int progress;
    private boolean complete,bump;
    void sync(JsonObject data,String selected){
        if(data.has("node"))node=data.get("node").getAsString().equals("srv-aero")?"航空学":"生电";
        if(!data.has("rows"))return;
        title=objective=count=kind="";progress=0;complete=false;
        for(var entry:data.getAsJsonArray("rows")){
            var r=entry.getAsJsonObject();
            if(!r.get("quest").getAsString().equals(selected))continue;
            int now=r.get("current").getAsInt(), goal=r.get("target").getAsInt();
            title=selected;
            objective=r.get("label").getAsString();
            count=now+" / "+goal;
            progress=goal<=0?100:Math.clamp(100L*now/goal,0,100);
            kind=switch(r.has("category")?r.get("category").getAsString():""){
                case "主线"->"c-main";case "赛季"->"c-season";case "副本"->"c-dungeon";case "事件"->"c-event";default->"";
            };
            complete=now>=goal;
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
        // The relay answers a refused cross-server line with these system texts (hub.py, Season.Bridge); show why under the input.
        if(event instanceof ClientChatReceivedEvent.System&&System.nanoTime()-sentAt<6_000_000_000L){
            if(line.equals("频道限流"))warn("频道限流 · 每 5 秒最多 3 条，稍后再发");
            else if(line.startsWith("联通中断")||line.equals("赛季联通未配置"))warn("跨服中继未送达 · "+line);
        }
    }
    void layer(RenderGuiLayerEvent.Pre event){
        if(feed&&doc!=null&&(Minecraft.getInstance().screen==null||pointer!=null)&&event.getName().equals(VanillaGuiLayers.CHAT))event.setCanceled(true);
    }
    private boolean changed(String k,String value){return !value.equals(cache.put(k,value));}
    // Writes skip elements a resource pack's older page does not have.
    private void text(String id,String value){
        if(!changed(id,value))return;
        var e=doc.getElementById(id);if(e!=null)e.setTextContent(value);
    }
    private void html(String id,String value){
        if(!changed(id,value))return;
        var e=doc.getElementById(id);if(e!=null)e.setInnerHTML(value);
    }
    private void cls(String id,String value){
        if(!changed("@"+id,value))return;
        var e=doc.getElementById(id);if(e!=null)e.setClassName(value);
    }
    private void show(String id,boolean visible){cls(id,visible?"visible":"off");}
    private static String name(KeyMapping k){return k.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);}
    private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> lastLevel;
    private long resumeOverlay;
    /** Width (page px) of the top-right cluster measured from the right edge, and JourneyMap's minimap bottom over it. */
    private static final float ROW=480f;
    private int mapBottom;
    void tick(Minecraft mc,String selected){
        var player=mc.player;
        var con=mc.getConnection();
        if(pointer!=null&&mc.screen==pointer&&mc.options.hideGui)pointer.onClose();
        if(!enabled||player==null||mc.level==null){
            if(!enabled&&player!=null)JourneyMapBridge.syncMinimap(false);
            close();return;
        }
        // AUI can invalidate its document on a world change. Avoid rebuilding
        // the radar and glyph atlas on the same frame as the vehicle transfer.
        if(lastLevel!=mc.level.dimension()){
            resumeOverlay=lastLevel==null?0:System.nanoTime()+180_000_000L;
            lastLevel=mc.level.dimension();
        }
        boolean passive=mc.screen==null;
        // Vanilla chat (T) shows the same history, so it counts as read for the chat icon's badge.
        if(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)unread=0;
        if(passive && System.nanoTime()<resumeOverlay)return;
        // Other screens and F1 only hide the overlay; its document and canvas stay alive for the return.
        if(mc.options.hideGui||!passive&&mc.screen!=pointer){feed=false;return;}
        JourneyMapBridge.syncMinimap(true);
        long time=System.nanoTime();
        if(con!=null&&time>=next&&con.getCommands().getRoot().getChild("season")!=null){
            if(con.getCommands().getRoot().getChild("season").getChild("hud")!=null)con.sendCommand("season hud");
            next=time+15_000_000_000L;
        }
        if(passive){
            if(hud==null||!hud.isActive()){hud=Document.create("afterglow/tracking.html");if(hud==null)return;}
            if(doc!=hud)use(hud);
        }
        if(doc==null)return;
        // A resource reload rebuilt the page: every cached write and Pointer listener is gone.
        if(doc.getRefreshGeneration()!=gen){use(doc);if(doc!=hud&&pointer!=null)pointer.bind();}
        boolean first=fresh;
        // F3 text sits under the top-left cluster: hide the passive overlay (it stays alive) while the debug screen is up.
        boolean debug=passive&&mc.getDebugOverlay().showDebugScreen();
        if(changed("hidden",debug?"off":""))doc.body.setClassName(debug?"off":"");
        if(debug){feed=false;return;}
        if(first||player.tickCount%20==0){
            for(int i=0;i<ids.length;i++)text(ids[i],name(bindings[i]));
            // Hints beside the channel, the empty mission slot and the pointer follow the same bindings.
            text("replyKey",name(bindings[3]));text("idleKey",name(bindings[2]));text("ptrKey",name(pointerKey));
        }
        // The top-right corner also holds vanilla effect icons (beneficial row to y 25, harmful row to y 51 GUI px, +15 in
        // demo) and, unless the HUD took it over, JourneyMap's own minimap: the menu row moves below the lowest of them.
        // JourneyMap's bounds are read once a second (plus 28 GUI px for its info lines); when it is shown but they cannot be
        // read, the row drops to 40% of the screen height. 2.94551% is the top of the cluster that holds the row.
        var view=doc.getViewport();
        if(first||player.tickCount%20==0){
            float right=view.layoutWidth()*view.renderScale();
            mapBottom=JourneyMapBridge.minimapBottom(Math.round(right-ROW*view.renderScale()),Math.round(right));
        }
        int effects=0;
        for(var effect:player.getActiveEffects())if(effect.showIcon())effects=Math.max(effects,effect.getEffect().value().isBeneficial()?25:51);
        float below=Math.max(effects>0?effects+(mc.isDemo()?18:3):0,
            mapBottom<0?view.layoutHeight()*view.renderScale()*0.4f:mapBottom>0?mapBottom+28:0);
        String top=below<=0?"0%":String.format(Locale.ROOT,"%.1fpx",Math.max(0f,below/view.renderScale()-view.layoutHeight()*0.0294551f));
        if(changed("topRight",top)){var row=doc.getElementById("topRight");if(row!=null)row.setInlineStyleProperty("top",top);}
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
        boolean tracking=!title.isBlank()&&selected.equals(title);
        // Tracking state, type colour, completion; adding "done" plays the card's inversion once in the overlay.
        cls("mission",tracking?("visible "+kind+(complete?" done":"")).replace("  "," ").strip():"off");
        show("idle",selected.isBlank());
        text("target",title);text("objective",objective);
        var c=doc.getElementById("count");
        if(changed("count",count)&&c!=null){
            c.setTextContent(count);
            // A changed count flashes once; two classes so consecutive steps restart the animation.
            if(!first)c.setClassName((bump=!bump)?"a":"b");
        }
        var f=doc.getElementById("fill");
        if(changed("fill",progress+"%")&&f!=null)f.setInlineStyleProperty("width",progress+"%");
        cls("go_chat",unread>0?"action unread":"action");
        text("chatUnread",unread>9?"9+":unread>0?String.valueOf(unread):"");
        refreshFeed();
        if(first||Math.abs(AfterglowUI.minimapScale-prevScale)>0.005f){
            prevScale=AfterglowUI.minimapScale;
            var mm=doc.getElementById("minimapBtn");
            // aspect-ratio:1 keeps the dial round; the quick actions and the mission card follow it in the page's flow.
            if(mm!=null)mm.setInlineStyleProperty("width",String.format(Locale.ROOT,"%.1fpx",264f*prevScale));
        }
        int yaw=Math.floorMod(Math.round(player.getYRot())+180,360);
        if(first||angle!=yaw){angle=yaw;doc.getElementById("bearing").setInlineStyleProperty("transform","rotate("+yaw+"deg)");}
        boolean zoomChanged=Math.abs(AfterglowUI.minimapZoom-prevZoom)>0.005f;
        if(first||zoomChanged||("rocketnautics:deep_space".equals(world)&&player.tickCount%3==0)||!world.equals(dim)||player.tickCount%10==0||
             (player.tickCount%2==0&&(Math.abs(px-prevX)>=0.35||Math.abs(pz-prevZ)>=0.35))){
            prevX=px;prevZ=pz;prevZoom=AfterglowUI.minimapZoom;dim=world;map(mc,px,pz);
        }
        fresh=false;
    }
    // Minimap: block columns are sampled into a direct-mapped cache (a quarter re-sampled per redraw so block changes
    // still show); raster, vignette, colours and shapes are reused, and an unchanged picture is neither redrawn nor uploaded.
    private static final int GRID=96, HALF=48, SLOTS=256;
    private static final int[] FADE=new int[GRID*GRID];
    private static final boolean[] DISC=new boolean[GRID*GRID];
    /** Faint diagonal hatch for columns with no loaded surface, so unknown ground reads as unknown rather than as a hole. */
    private static final int[] HATCH=new int[GRID*GRID];
    private static int discCells;
    private static final java.awt.geom.Path2D.Double ARROW=new java.awt.geom.Path2D.Double();
    static{
        for(int j=0;j<GRID;j++)for(int i=0;i<GRID;i++){
            double dx=i-HALF+0.5, dz=j-HALF+0.5, dist=Math.hypot(dx,dz)/HALF;
            double fade=dist<=0.74?1.0:Math.max(0.0,1.0-(dist-0.74)/0.26);
            DISC[j*GRID+i]=dx*dx+dz*dz<=(HALF+1.5)*(HALF+1.5);
            FADE[j*GRID+i]=(int)Math.round(235*fade*fade);
            if(DISC[j*GRID+i])discCells++;
            if(DISC[j*GRID+i]&&((i+j)&3)==0)HATCH[j*GRID+i]=(FADE[j*GRID+i]*40/235)<<24|0xD9D9D9;
        }
        ARROW.moveTo(6,0);ARROW.lineTo(-4,-4.5);ARROW.lineTo(-2,0);ARROW.lineTo(-4,4.5);ARROW.closePath();
    }
    private static final Color DOT_EDGE=new Color(14,17,21,210), DOT_PLAYER=new Color(252,234,0,245), DOT_HOSTILE=new Color(248,113,113,235),
        DOT_OTHER=new Color(165,243,252,200), PIN_EDGE=new Color(14,17,21,230), ARROW_EDGE=new Color(14,17,21,220), PIN_CORE=new Color(255,255,255,220);
    private static final java.awt.BasicStroke PIN_STROKE=new java.awt.BasicStroke(2.4f), ARROW_STROKE=new java.awt.BasicStroke(1.8f);
    private final long[] colKey=new long[SLOTS*SLOTS];
    private final int[] colY=new int[SLOTS*SLOTS], colRgb=new int[SLOTS*SLOTS], colStamp=new int[SLOTS*SLOTS];
    private final int[] cellY=new int[GRID*GRID], cellRgb=new int[GRID*GRID];
    private final BufferedImage low=new BufferedImage(GRID,GRID,BufferedImage.TYPE_INT_ARGB);
    private final int[] lowPx=((java.awt.image.DataBufferInt)low.getRaster().getDataBuffer()).getData();
    private final BlockPos.MutableBlockPos probe=new BlockPos.MutableBlockPos();
    private final java.awt.geom.Ellipse2D.Double disc=new java.awt.geom.Ellipse2D.Double();
    private final java.awt.geom.Path2D.Double diamond=new java.awt.geom.Path2D.Double();
    private final Map<Integer,Color> pinColors=new HashMap<>();
    private int[] dots=new int[96];
    private BufferedImage vignette, drawn;
    private long drawnSig;
    private int columnsLevel, redraws;
    /** Cache slot of the block column (colRgb: map colour, bit 24 = water, 0 = nothing; colY: its height), -1 while unloaded. */
    private int column(Minecraft mc,int xx,int zz){
        int slot=(xx&SLOTS-1)*SLOTS+(zz&SLOTS-1);
        long key=(long)xx<<32|zz&0xFFFFFFFFL;
        if(colKey[slot]==key&&(colStamp[slot]==redraws||(zz&3)!=(redraws&3)))return slot;
        var chunk=mc.level.getChunkSource().getChunkNow(xx>>4,zz>>4);
        if(chunk==null){colKey[slot]=Long.MIN_VALUE;return -1;}
        int min=mc.level.getMinBuildHeight(), y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,xx&15,zz&15), rgb=0;
        for(int dy=0;dy<16&&y-dy>=min;dy++){
            probe.set(xx,y-dy,zz);
            var st=chunk.getBlockState(probe);
            if(st.getFluidState().is(net.minecraft.tags.FluidTags.WATER)){rgb=0x1E455C|1<<24;y-=dy;break;}
            if(st.isAir()||!st.blocksMotion())continue;
            int col=st.getMapColor(mc.level,probe).col;
            if(col!=0){rgb=col;y-=dy;break;}
        }
        colKey[slot]=key;colStamp[slot]=redraws;colRgb[slot]=rgb;colY[slot]=rgb==0?0:y;
        return slot;
    }
    private boolean land(int cell){return cellRgb[cell]!=0&&(cellRgb[cell]&1<<24)==0;}
    private static BufferedImage vignette(int w,int h){
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        try{
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            // Soft dark radial ring that blends the terrain into the bezel
            g.setPaint(new java.awt.RadialGradientPaint(w*0.5f,h*0.5f,w*0.5f,new float[]{0.0f,0.70f,0.90f,1.0f},
                new Color[]{new Color(18,20,24,0),new Color(18,20,24,14),new Color(16,18,22,120),new Color(14,16,20,215)}));
            g.fillRect(0,0,w,h);
        }finally{g.dispose();}
        return image;
    }
    private void map(Minecraft mc,double cxW,double czW){
        if(!(doc.getElementById("terrain") instanceof Canvas canvas))return;
        var image=canvas.getSurface();
        if(image==null)return;
        if("rocketnautics:deep_space".equals(dim) && SpaceRadar.paint(canvas,image,AfterglowUI.minimapZoom)){
            drawnSig=Long.MIN_VALUE;cls("minimapBtn","space");
            return;
        }
        int level=System.identityHashCode(mc.level);
        if(level!=columnsLevel){columnsLevel=level;Arrays.fill(colKey,Long.MIN_VALUE);}
        redraws++;
        // Real-time tactical cartography: sub-block smooth scroll over the loaded surface
        double blocksRadius=Math.max(18.0,Math.min(96.0,46.0/AfterglowUI.minimapZoom));
        double bPerCell=(blocksRadius*2.0)/GRID;
        int known=0;
        for(int j=0;j<GRID;j++)for(int i=0;i<GRID;i++){
            int c=j*GRID+i, slot=DISC[c]?column(mc,(int)Math.floor(cxW+(i-HALF+0.5)*bPerCell),(int)Math.floor(czW+(j-HALF+0.5)*bPerCell)):-1;
            cellRgb[c]=slot<0?0:colRgb[slot];cellY[c]=slot<0?0:colY[slot];
            if(cellRgb[c]!=0)known++;
        }
        // Under an eighth of the dial has surface (void, unloaded chunks): the page labels the dial.
        cls("minimapBtn",known*8<discCells?"nodata":"");
        int playerY=mc.player!=null?mc.player.getBlockY():64;
        for(int j=0;j<GRID;j++)for(int i=0;i<GRID;i++){
            int c=j*GRID+i, rgb=cellRgb[c];
            if(rgb==0){lowPx[c]=HATCH[c];continue;}
            int y=cellY[c], nr, ng, nb;
            if((rgb&1<<24)!=0){
                boolean shore=(i>0&&land(c-1))||(j>0&&land(c-GRID))||(i+1<GRID&&land(c+1))||(j+1<GRID&&land(c+GRID));
                nr=shore?104:26; ng=shore?172:56; nb=shore?204:78;
            }else{
                // High-readability shading: 52% real block hue + 48% cool slate relief + crisp contours
                int r=(rgb>>16)&255, gr=(rgb>>8)&255, b=rgb&255;
                int lum=(r*30+gr*59+b*11)/100;
                int sx=(i>0&&i+1<GRID&&cellY[c+1]!=0&&cellY[c-1]!=0)?cellY[c+1]-cellY[c-1]:0;
                int sz=(j>0&&j+1<GRID&&cellY[c+GRID]!=0&&cellY[c-GRID]!=0)?cellY[c+GRID]-cellY[c-GRID]:0;
                int shade=Math.max(-36,Math.min(42,-(sx+sz)*6));
                int rel=Math.max(-22,Math.min(28,(y-playerY)*2));
                boolean contour=(i>0&&cellY[c-1]!=0&&Math.floorDiv(cellY[c-1],4)!=Math.floorDiv(y,4))
                    ||(j>0&&cellY[c-GRID]!=0&&Math.floorDiv(cellY[c-GRID],4)!=Math.floorDiv(y,4));
                nr=(r*52+lum*48)/100+shade+rel;
                ng=(gr*52+lum*48)/100+shade+rel;
                nb=(b*52+(int)(lum*1.06)*48)/100+shade+rel;
                if(contour){nr-=26;ng-=24;nb-=20;}
                nr=Math.max(18,Math.min(242,nr));
                ng=Math.max(20,Math.min(244,ng));
                nb=Math.max(24,Math.min(248,nb));
            }
            lowPx[c]=(FADE[c]<<24)|(nr<<16)|(ng<<8)|nb;
        }
        int w=image.getWidth(), h=image.getHeight();
        double cx=w*0.5, cy=h*0.5, pxPerBlock=(w*0.5)/blocksRadius, rimR=w*0.43;
        long sig=Arrays.hashCode(lowPx)*31L+w*65537L+h;
        // Live nearby entity dots
        int n=0;
        for(var ent:mc.level.getEntitiesOfClass(LivingEntity.class,new AABB(cxW-blocksRadius,mc.level.getMinBuildHeight()-64,czW-blocksRadius,
                cxW+blocksRadius,mc.level.getMaxBuildHeight()+64,czW+blocksRadius))){
            if(ent==mc.player)continue;
            double dx=(ent.getX()-cxW)*pxPerBlock, dz=(ent.getZ()-czW)*pxPerBlock;
            if(dx*dx+dz*dz>(rimR-4)*(rimR-4))continue;
            if(n+3>dots.length)dots=Arrays.copyOf(dots,dots.length*2);
            int kind=ent instanceof net.minecraft.world.entity.player.Player?2:ent instanceof net.minecraft.world.entity.monster.Enemy?1:0;
            dots[n]=(int)(cx+dx);dots[n+1]=(int)(cy+dz);dots[n+2]=kind;
            sig=sig*31+dots[n]*1_000_003L+dots[n+1]*31L+kind;
            n+=3;
        }
        // Live JourneyMap waypoints (in-range diamonds + out-of-range rim pointers)
        var pins=JourneyMapBridge.waypoints(mc.level.dimension());
        for(var pin:pins)sig=sig*31+Math.round((pin.x()-cxW)*pxPerBlock*4)*1_000_003L+Math.round((pin.z()-czW)*pxPerBlock*4)*31L+pin.color();
        if(sig==drawnSig&&image==drawn)return;
        drawnSig=sig;drawn=image;
        canvas.clearSurfaceRect(0,0,w,h);
        var g=image.createGraphics();
        try{
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            disc.setFrame(1,1,w-2,h-2);
            g.setClip(disc);
            g.drawImage(low,0,0,w,h,null);
            if(vignette==null||vignette.getWidth()!=w||vignette.getHeight()!=h)vignette=vignette(w,h);
            g.drawImage(vignette,0,0,null);
            for(int k=0;k<n;k+=3){
                int x=dots[k], y=dots[k+1], kind=dots[k+2], r=kind==2?4:kind==1?3:2;
                g.setColor(DOT_EDGE);g.fillOval(x-r-1,y-r-1,(r+1)*2,(r+1)*2);
                g.setColor(kind==2?DOT_PLAYER:kind==1?DOT_HOSTILE:DOT_OTHER);g.fillOval(x-r,y-r,r*2,r*2);
            }
            for(var pin:pins){
                double dx=(pin.x()-cxW)*pxPerBlock, dz=(pin.z()-czW)*pxPerBlock;
                var col=pinColors.computeIfAbsent(pin.color(),v->new Color((v>>16)&255,(v>>8)&255,v&255,245));
                if(Math.hypot(dx,dz)<=rimR-4){
                    double mx=cx+dx, my=cy+dz;
                    diamond.reset();
                    diamond.moveTo(mx,my-6);diamond.lineTo(mx+6,my);diamond.lineTo(mx,my+6);diamond.lineTo(mx-6,my);diamond.closePath();
                    g.setColor(PIN_EDGE);g.setStroke(PIN_STROKE);g.draw(diamond);
                    g.setColor(col);g.fill(diamond);
                    g.setColor(PIN_CORE);g.fillOval((int)mx-2,(int)my-2,4,4);
                }else{
                    double ang=Math.atan2(dz,dx);
                    var oldTx=g.getTransform();
                    g.translate(cx+Math.cos(ang)*rimR,cy+Math.sin(ang)*rimR);
                    g.rotate(ang);
                    g.setColor(ARROW_EDGE);g.setStroke(ARROW_STROKE);g.draw(ARROW);
                    g.setColor(col);g.fill(ARROW);
                    g.setTransform(oldTx);
                }
            }
        }finally{g.dispose();}
        canvas.markSurfaceDirty();
    }
}
