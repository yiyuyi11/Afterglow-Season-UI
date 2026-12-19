package dev.afterglow.ui;
import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import net.minecraft.client.Minecraft;
import java.util.*;

/** Data-only renderer. Commands reference stable ids and never carry a price or item. */
final class SeasonDeck {
    private final Document doc;
    private final Runnable back;
    private final String page;
    private JsonObject state,c;
    private int tab,index,dialog;
    private String selected="",notice="";
    private boolean busy;
    private long sent;
    private final StringBuilder html=new StringBuilder();
    private final Map<String,Runnable> clicks=new LinkedHashMap<>();
    private final Map<String,Boolean> assets=new HashMap<>();
    private static final String INK="#191919", WHITE="#fafafa", Y="#fcea00", GRAY="#757575";
    SeasonDeck(Document doc,String page,Runnable back,JsonObject state){
        this.doc=doc;this.page=page;this.back=back;
        update(state);
    }
    static String text(JsonObject o,String k,String def){
        if(o==null||!(o.get(k) instanceof JsonPrimitive v))return def;
        return v.getAsString();
    }
    static String t(JsonObject o,String k){return text(o,k,"");}
    private int num(JsonObject o,String k){return o.has(k)?o.get(k).getAsInt():0;}
    private int value(String id){return num(state.getAsJsonObject("values"),id);}
    private static String safe(String raw){return raw.replace("&","&amp;").replace("'","&#39;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
    private JsonArray rows(String key){return c.getAsJsonArray(key);}
    private String color(JsonObject o){String a=t(o,"accent");return a.matches("#[a-fA-F0-9]{6}")?a:Y;}
    private String asset(String key,String fallback){
        if(key.length()>128||!key.matches("(?:[a-z0-9_-]+/)*[a-z0-9_-]+[.](png|jpg|jpeg)"))return fallback;
        return assets.computeIfAbsent(key,k->Minecraft.getInstance().getResourceManager().getResource(net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/"+k)).isPresent())?key:fallback;
    }
    private String rect(int x,int y,int w,int h){return "position:absolute;left:"+x+"px;top:"+y+"px;width:"+w+"px;height:"+h+"px;";}
    private void box(int x,int y,int w,int h,String style){
        html.append("<div style='"+rect(x,y,w,h)+style+";pointer-events:none'></div>");
    }
    private void fill(int x,int y,int w,int h,String col){box(x,y,w,h,"background-color:"+col);}
    private void label(int x,int y,int w,int h,String s,int size,String col,String css){
        html.append("<div class='agText' style='"+rect(x,y,w,h)+"font-size:"+size+"px;line-height:"+(int)(size*1.34)+"px;color:"+col+";"+css+"'>"+safe(s)+"</div>");
    }
    private void title(int x,int y,int w,String s,int size,String col){label(x,y,w,(int)(size*1.5),s,size,col,"font-weight:bold;");}
    private void small(int x,int y,int w,String s,String col){label(x,y,w,30,s,16,col,"font-family:AGTech;letter-spacing:1px;");}
    private void image(int x,int y,int w,int h,String path,String css){
        html.append("<img src='"+path+"' style='"+rect(x,y,w,h)+"pointer-events:none;"+css+"'>");
    }
    private void art(int x,int y,int size,JsonObject o){image(x,y,size,size,asset(t(o,"icon"),"event-icon-2.png"),"object-fit:contain;animation:softFocus 200ms ease-out both;");}
    private void hot(String id,int x,int y,int w,int h,Runnable task){
        clicks.put(id,task);
        html.append("<div class='hot' id='live-"+id+"' style='"+rect(x,y,w,h)+"'></div>");
    }
    private void btn(String id,int x,int y,int w,int h,String s,boolean bright,Runnable task){
        fill(x,y,w,h,task==null?"#dadad7":bright?Y:INK);
        label(x,y,w,h,s,21,task==null?GRAY:bright?INK:WHITE,"justify-content:center;font-weight:bold;");
        if(task!=null)hot(id,x,y,w,h,task);
    }
    private void panel(int delay){html.append("<div class='stagger' style='animation-delay:"+delay+"ms'>");}
    private void end(){html.append("</div>");}
    private void meter(int x,int y,int width,int amount,int total){
        fill(x,y,width,9,"#c9c9c5");
        box(x,y,(int)(width*Math.min(1,amount/(double)Math.max(1,total))),9,"background-color:"+Y+";animation:growRail 340ms ease-out both;transform-origin:left center;");
    }
    private void switchTab(int n){tab=n;index=dialog=0;notice="";paint();}
    private void close(){if(dialog!=0){dialog=0;paint();}else back.run();}
    void update(JsonObject s){
        state=s;c=s.getAsJsonObject("catalog");busy=false;dialog=0;notice=t(s,"notice");
        if(c!=null){tab=Math.min(tab,Math.max(0,(page.equals("headhunt")?rows("pools").size():groups().size())-1));index=Math.min(index,Math.max(0,visible().size()-1));}
        paint();
    }
    void tick(){
        if(busy&&System.nanoTime()-sent>5_000_000_000L){busy=false;notice="未收到回执，请刷新后核对余额";paint();}
    }
    private void submit(String id,int count){
        if(busy)return;
        var net=Minecraft.getInstance().getConnection();if(net==null)return;
        busy=true;sent=System.nanoTime();dialog=0;notice="正在同步…";
        net.sendCommand("agseason "+t(c,"id")+" "+num(state,"revision")+" "+id+" "+count);paint();
    }
    private void confirm(JsonObject o,int count){
        selected=t(o,"id");dialog=count;paint();
    }
    private List<String> groups(){
        var out=new ArrayList<String>();
        for(var e:rows(page.equals("store")?"offers":"missions")){
            String g=text(e.getAsJsonObject(),"group","精选");if(!out.contains(g))out.add(g);
        }
        return out;
    }
    private List<JsonObject> visible(){
        var out=new ArrayList<JsonObject>();var gs=groups();String group=gs.get(Math.min(tab,gs.size()-1));
        for(var e:rows(page.equals("store")?"offers":"missions")){
            var v=e.getAsJsonObject();if(group.equals(text(v,"group","精选")))out.add(v);
        }
        return out;
    }
    private void paint(){
        html.setLength(0);clicks.clear();
        boolean dark=page.equals("headhunt");
        fill(0,0,1920,1080,dark?"#151619":"#f4f4f2");
        if(c==null){title(100,390,1400,"本服暂未开放此赛季内容",54,dark?WHITE:INK);}
        else if(page.equals("pass"))pass();else if(page.equals("store"))store();else draw();
        fill(0,0,1920,86,dark?"rgba(12,13,16,.93)":WHITE);
        boolean pass=page.equals("pass");
        btn("back",30,19,55,48,"‹",false,this::close);
        title(108,18,400,text(c,page+"Title",pass?"协议通行证":dark?"寻访":"采购中心"),33,dark?WHITE:INK);
        small(444,31,650,"//  TERMINAL     /     "+page.toUpperCase(Locale.ROOT),dark?"#ccc":GRAY);
        if(c!=null){
            label(1300,16,390,54,num(state,"points")+"  "+text(c,"currency","积分"),24,dark?WHITE:INK,"justify-content:flex-end;font-weight:bold;");
            btn("refresh",1730,19,140,48,"同步",false,()->{if(!busy)Minecraft.getInstance().getConnection().sendCommand("agseason");});
        }
        fill(0,1010,1920,70,dark?"#151619":WHITE);
        small(46,1030,600,"ESC  返回     /     "+(pass?"TAB  分类":dark?"W S  切换寻访池":"← →  选择商品"),dark?"#ccc":GRAY);
        label(580,1013,1290,60,notice,19,dark?Y:INK,"justify-content:flex-end;");
        if(dialog!=0&&c!=null)modal();
        var root=doc.getElementById("liveRoot");
        root.setInnerHTML(html.toString().replace((char)39,(char)34));
        clicks.forEach((k,v)->doc.getElementById("live-"+k).addEventListener("click",e->{e.stopPropagation();v.run();}));
        doc.markDirty(7);
    }
    private void pass(){
        int xp=num(state,"xp"),step=num(c,"xpStep"),level=xp/step;
        fill(0,86,1920,242,WHITE);
        image(940,86,980,242,asset(t(c,"passArt"),"gloam.jpg"),"object-fit:cover;");
        box(900,86,610,242,"background:linear-gradient(90deg,#fff 12%,rgba(255,255,255,0) 100%);");
        small(60,115,560,text(c,"subtitle","SEASON  /  PROTOCOL PASS"),GRAY);
        title(60,153,605,t(c,"name"),68,INK);
        small(60,265,600,t(c,"description"),GRAY);
        small(700,111,270,"PASS LEVEL",GRAY);title(695,138,230,""+level,94,INK);
        title(913,178,360,xp+" / "+((level+1)*step)+" XP",25,INK);meter(913,236,350,xp%step,step);
        small(60,343,800,"//   REWARD TRACK     /     等级奖励      ·      点击可领取的物品",INK);
        int i=0;
        for(var e:rows("rewards")){
            var v=e.getAsJsonObject();int x=60+i%10*181,y=392+i/10*136;
            boolean got=value(t(v,"id"))>0,ok=level>=num(v,"level")&&!got;
            panel(i%10*13);fill(x,y,172,126,WHITE);
            box(x,y,172,100,"background:linear-gradient(0deg,"+color(v)+",rgba(255,255,255,0) 78%);opacity:.49;");
            small(x+9,y+1,115,"LV "+num(v,"level"),INK);art(x+56,y+20,60,v);
            fill(x,y+92,172,34,ok?Y:got?"#888":INK);
            label(x+7,y+92,161,34,(got?"已领":ok?"领取":"锁定")+"  "+t(v,"name")+" ×"+num(v,"count"),15,ok?INK:WHITE,"justify-content:center;");
            if(ok)hot("reward"+i,x,y,172,126,()->submit(t(v,"id"),1));
            end();i++;
        }
        var groups=groups();
        for(int j=0;j<groups.size();j++){int k=j;btn("group"+j,60+j*200,678,188,48,groups.get(j),tab==j,()->switchTab(k));}
        i=0;
        for(var v:visible()){
            int y=739+i*65;boolean got=value(t(v,"id"))>0;int n=value("stat."+t(v,"id")),goal=num(v,"target");
            panel(20*i);fill(60,y,1790,60,INK);fill(60,y,5,60,n>=goal?Y:"#888");
            title(88,y+11,720,t(v,"name"),23,WHITE);
            small(825,y+14,240,Math.min(n,goal)+" / "+goal,WHITE);meter(1040,y+26,210,n,goal);
            small(1280,y+14,340,"+"+num(v,"xp")+" XP     +"+num(v,"points")+" "+text(c,"currency","积分"),Y);
            btn("claim"+i,1650,y+8,180,44,got?"已领取":n>=goal?"领取":"进行中",true,!got&&n>=goal?()->submit(t(v,"id"),1):null);
            end();i++;
        }
    }
    private void store(){
        int j=0;
        small(44,144,300,"//  EXCHANGE   /   货架",GRAY);
        for(String g:groups()){int k=j;btn("group"+j,44,206+j*86,246,75,"0"+(j+1)+"   "+g,j==tab,()->switchTab(k));j++;}
        var goods=visible();int i=0;
        for(var v:goods){
            int x=322+i%5*216,y=148+i/5*209,k=i;
            boolean on=i==index;panel((i%5)*12+i/5*30);
            fill(x,y,205,198,on?INK:WHITE);fill(x,y,205,5,on?Y:color(v));
            box(x,y+6,205,106,"background:linear-gradient(0deg,"+color(v)+",rgba(255,255,255,0) 90%);opacity:.4;");
            small(x+11,y+8,100,String.format(Locale.ROOT,"%02d",i+1),on?WHITE:INK);
            art(x+64,y+21,78,v);title(x+12,y+117,184,t(v,"name"),20,on?WHITE:INK);
            small(x+12,y+156,180,num(v,"price")+"  /  ×"+num(v,"count"),on?Y:GRAY);
            hot("card"+i,x,y,205,198,()->{index=k;notice="";paint();});end();i++;
        }
        var o=goods.get(index);
        int left=num(o,"limit")-value(t(o,"id")),price=num(o,"price");
        fill(1435,86,485,924,WHITE);
        small(1478,138,400,"//  DETAIL    /    "+(index+1)+" OF "+goods.size(),GRAY);
        box(1478,201,400,253,"background:linear-gradient(0deg,"+color(o)+",rgba(255,255,255,0));opacity:.45;");
        image(1588,226,180,180,asset(t(o,"detail"),asset(t(o,"icon"),"event-icon-2.png")),"object-fit:contain;animation:softFocus 220ms ease-out both;");
        title(1478,476,400,t(o,"name"),36,INK);
        label(1478,545,395,130,t(o,"description"),21,INK,"");
        small(1478,699,390,"剩余 "+left+" 次   /   每次 ×"+num(o,"count"),GRAY);
        title(1478,788,400,price+"  "+text(c,"currency","积分"),30,INK);
        boolean ok=left>0&&num(state,"points")>=price;
        btn("buy",1478,883,398,72,left<1?"已售罄":ok?"兑换":"余额不足",true,ok?()->confirm(o,1):null);
    }
    private void draw(){
        var pools=rows("pools");var o=pools.get(tab).getAsJsonObject();
        image(0,0,1920,1080,asset(t(o,"background"),"verdigris.jpg"),"object-fit:cover;animation:fadeArt 350ms ease-out both;");
        box(0,0,1920,1080,"background:linear-gradient(90deg,rgba(12,13,16,.96),rgba(15,16,17,.6) 54%,rgba(12,13,16,.95));");
        box(647,86,888,924,"background-color:"+color(o)+";opacity:.69;clip-path:polygon(325px 0,888px 0,563px 924px,0 924px);");
        image(756,90,680,919,asset(t(o,"art"),"event-icon-0.png"),"object-fit:contain;animation:softFocus 290ms ease-out both;");
        small(42,166,270,"//   BANNERS     /     寻访池","#ccc");
        for(int i=0;i<pools.size();i++){
            var v=pools.get(i).getAsJsonObject();int k=i,y=222+i*113;
            fill(40,y,290,100,i==tab?WHITE:INK);fill(40,y,6,100,color(v));
            small(66,y+9,243,text(v,"subtitle","POOL 0"+(i+1)),GRAY);
            title(66,y+46,240,t(v,"name"),26,i==tab?INK:WHITE);
            hot("pool"+i,40,y,290,100,()->switchTab(k));
        }
        small(390,173,510,"//   HEADHUNT    /    0"+(tab+1),WHITE);
        title(388,228,587,t(o,"name"),72,WHITE);
        label(394,354,420,152,t(o,"description"),22,WHITE,"");
        small(393,547,400,"累计寻访   "+value(t(o,"id"))+" 次",WHITE);
        btn("rates",390,666,194,57,"概率公示",false,()->{dialog=-1;paint();});
        btn("history",598,666,192,57,"寻访记录",false,()->{dialog=-2;paint();});
        small(1496,185,380,"//   DROP TABLE    /    奖励池",WHITE);
        int i=0;
        for(var e:o.getAsJsonArray("items")){
            var v=e.getAsJsonObject();int y=242+68*i;panel(i*25);
            fill(1496,y,57,57,WHITE);art(1500,y+4,48,v);
            title(1578,y+11,280,t(v,"name")+" ×"+num(v,"count"),21,WHITE);end();i++;
        }
        for(int count:new int[]{1,10}){
            int price=num(o,"price")*count;
            btn("pull"+count,count==1?1090:1484,850,370,105,"寻访 ×"+count+"    /    "+price+" "+text(c,"currency","积分"),count==10,num(state,"points")>=price?()->confirm(o,count):null);
        }
    }
    private void modal(){
        clicks.clear();
        fill(0,0,1920,1080,"rgba(0,0,0,.65)");panel(0);fill(455,191,1010,690,WHITE);fill(455,191,12,690,Y);
        var o=page.equals("store")?visible().get(index):rows("pools").get(tab).getAsJsonObject();
        title(520,240,820,dialog==-1?"概率公示":dialog==-2?"最近寻访":page.equals("store")?"确认兑换":"确认寻访",42,INK);
        if(dialog==-1){
            var a=o.getAsJsonArray("items");int sum=0,i=0;
            for(var e:a)sum+=num(e.getAsJsonObject(),"weight");
            for(var e:a){var v=e.getAsJsonObject();int w=num(v,"weight");
                title(520,337+i*49,460,t(v,"name"),21,INK);meter(980,350+i*49,240,w,sum);
                small(1270,337+i++*49,172,String.format(Locale.ROOT,"%.2f %%",100.0*w/sum),INK);}
        }else if(dialog==-2){
            int i=0;
            for(var e:state.getAsJsonArray("history"))if(!e.getAsString().isBlank())label(520,322+i++*68,890,67,e.getAsString(),17,INK,"");
            if(i==0)title(520,400,800,"暂无寻访记录",25,GRAY);
        }else{
            int cost=dialog*num(o,"price");
            title(520,362,870,t(o,"name")+"  ×"+(page.equals("store")?num(o,"count"):dialog),36,INK);
            title(520,466,865,"消耗 "+cost+" "+text(c,"currency","积分")+"     /     剩余 "+(num(state,"points")-cost),27,INK);
            small(520,596,854,"物品直接放入背包；背包已满时掉落在脚边。",GRAY);
            btn("confirm",1100,761,290,66,"确认扣除",true,()->submit(selected,dialog));
        }
        btn("cancel",520,761,225,66,dialog>0?"取消":"返回",false,this::close);end();
    }
    boolean key(int k){
        if(k==256){close();return true;}
        if(busy||c==null)return true;
        if(dialog!=0){if(k==257&&dialog>0)submit(selected,dialog);return true;}
        if(page.equals("headhunt")){
            if(k==83||k==87)switchTab(Math.floorMod(tab+(k==83?1:-1),rows("pools").size()));
            if(k==73||k==72){dialog=k==73?-1:-2;paint();}
            if(k==49||k==48){var task=clicks.get("pull"+(k==49?1:10));if(task!=null)task.run();}
        }else if(page.equals("store")){
            if(k==262||k==263){index=Math.floorMod(index+(k==262?1:-1),visible().size());notice="";paint();}
            if(k==69||k==81)switchTab(Math.floorMod(tab+(k==69?1:-1),groups().size()));
            if(k==257&&clicks.containsKey("buy"))clicks.get("buy").run();
        }else if(k==258)switchTab((tab+1)%groups().size());
        return true;
    }
}
