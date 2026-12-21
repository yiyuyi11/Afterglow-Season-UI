package dev.afterglow.ui;
import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import net.minecraft.client.Minecraft;
import java.util.*;

/** Data-only renderer. Commands reference stable ids and never carry a price or item.
 * Markup uses the design-system classes compiled into live.html (design/system/afterglow.css + deck.css);
 * only catalog-driven geometry and accent colours are written inline. */
final class SeasonDeck {
    private final Document doc;
    private final Runnable back;
    private final String page;
    private JsonObject state,c;
    private int tab,index,dialog;
    private String selected="",notice="",tone="";
    private boolean busy,enter=true;
    private long sent;
    private final StringBuilder html=new StringBuilder();
    private final Map<String,Runnable> clicks=new LinkedHashMap<>();
    private final Map<String,Boolean> assets=new HashMap<>();
    /** One-shot feedback for the paint right after a confirmed change: ids whose count rose, the point delta, the XP before. */
    private final Set<String> gained=new HashSet<>();
    private int delta,xpBefore=-1;
    /** Items won by the last headhunt, parsed from the server notice: name, count, icon, accent. */
    private final List<String[]> results=new ArrayList<>();
    private static final String Y="#fcea00";
    SeasonDeck(Document doc,String page,Runnable back,JsonObject state){
        this.doc=doc;this.page=page;this.back=back;
        update(state);
    }
    static String text(JsonObject o,String k,String def){
        if(o==null||!(o.get(k) instanceof JsonPrimitive v))return def;
        return v.getAsString();
    }
    static String t(JsonObject o,String k){return text(o,k,"");}
    private int num(JsonObject o,String k){return o!=null&&o.get(k) instanceof JsonPrimitive v&&v.isNumber()?v.getAsInt():0;}
    private int value(String id){return num(state.getAsJsonObject("values"),id);}
    private static String safe(String raw){return raw.replace("&","&amp;").replace("'","&#39;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
    private JsonArray rows(String key){return c.getAsJsonArray(key);}
    private String color(JsonObject o){String a=t(o,"accent");return a.matches("#[a-fA-F0-9]{6}")?a:Y;}
    private static String rgba(String hex,double a){
        return "rgba("+Integer.parseInt(hex.substring(1,3),16)+","+Integer.parseInt(hex.substring(3,5),16)+","+Integer.parseInt(hex.substring(5,7),16)+","+(a==0?"0":String.valueOf(a))+")";
    }
    private static String fmt(int n){return String.format(Locale.ROOT,"%,d",n);}
    private static String pct(double v,int digits){return String.format(Locale.ROOT,"%."+digits+"f",v);}
    private String cur(){return text(c,"currency","积分");}
    private String asset(String key,String fallback){
        if(key.length()>128||!key.matches("(?:[a-z0-9_-]+/)*[a-z0-9_-]+[.](png|jpg|jpeg)"))return fallback;
        return assets.computeIfAbsent(key,k->Minecraft.getInstance().getResourceManager().getResource(net.minecraft.resources.ResourceLocation.parse("apricityui:apricity/afterglow/"+k)).isPresent())?key:fallback;
    }
    private String icon(JsonObject o){return asset(t(o,"icon"),"event-icon-2.png");}
    // ── markup helpers (single quotes; turned into double quotes once at the end) ──
    private void a(String s){html.append(s);}
    private static String pos(int x,int y){return "left:"+x+"px;top:"+y+"px;";}
    private static String pos(int x,int y,int w,int h){return pos(x,y)+"width:"+w+"px;"+(h>=0?"height:"+h+"px;":"");}
    private static String delay(int ms){return ms>0?"animation-delay:"+ms+"ms;":"";}
    private String rar(JsonObject o,double alpha){
        String col=color(o);
        return "<div class='rar' style='background-image:linear-gradient(0deg,"+rgba(col,alpha)+","+rgba(col,0)+")'></div>";
    }
    private String hl(JsonObject o){
        String col=color(o);
        return "<div class='hl' style='background-image:linear-gradient(90deg,"+rgba(col,0)+","+col+" 50%,"+rgba(col,0)+")'></div>";
    }
    private static String img(String cls,String src){return "<img class='"+cls+"' src='"+src+"'>";}
    private static String key(String k){return "<span class='key'>"+k+"</span>";}
    /** Registers a click target; the element keeps its own hover / press styles. */
    private String hot(String id,Runnable task){clicks.put(id,task);return " id='live-"+id+"'";}

    private void switchTab(int n){tab=n;index=dialog=0;notice="";tone="";enter=true;paint();}
    private void close(){if(dialog!=0){if(dialog==-3)results.clear();dialog=0;paint();}else back.run();}
    void update(JsonObject s){
        var old=state;
        state=s;c=s.getAsJsonObject("catalog");busy=false;dialog=0;notice=t(s,"notice");
        gained.clear();results.clear();delta=0;xpBefore=-1;
        boolean same=old!=null&&c!=null&&old.get("catalog") instanceof JsonObject prev&&t(prev,"id").equals(t(c,"id"));
        if(same){
            var before=old.getAsJsonObject("values");
            var now=s.getAsJsonObject("values");
            if(before!=null&&now!=null)for(var e:now.entrySet())
                if(!e.getKey().startsWith("stat.")&&num(now,e.getKey())>num(before,e.getKey()))gained.add(e.getKey());
            delta=num(s,"points")-num(old,"points");
            if(num(s,"xp")!=num(old,"xp"))xpBefore=num(old,"xp");
            if(page.equals("headhunt"))for(var p:rows("pools")){
                var pool=p.getAsJsonObject();
                if(gained.contains(t(pool,"id"))){won(pool);break;}
            }
            if(!results.isEmpty())dialog=-3;
        }
        tone=!gained.isEmpty()||delta!=0?"ok":notice.isBlank()?"":"warn";
        enter|=!same;
        if(c!=null){tab=Math.min(tab,Math.max(0,(page.equals("headhunt")?rows("pools").size():groups().size())-1));index=Math.min(index,Math.max(0,visible().size()-1));}
        paint();
    }
    /** The server reports a headhunt as "name ×count · name ×count"; icons and accents come from the pool definition. */
    private void won(JsonObject pool){
        for(String part:notice.split(" · ")){
            int at=part.lastIndexOf(" ×");
            if(at<0)continue;
            String name=part.substring(0,at);
            for(var e:pool.getAsJsonArray("items")){
                var item=e.getAsJsonObject();
                if(t(item,"name").equals(name)){results.add(new String[]{name,part.substring(at+2),icon(item),color(item)});break;}
            }
        }
    }
    void tick(){
        if(busy&&System.nanoTime()-sent>5_000_000_000L){busy=false;notice="未收到回执，请刷新后核对余额";tone="warn";paint();}
    }
    private void sync(){
        var net=Minecraft.getInstance().getConnection();
        if(busy||net==null)return;
        busy=true;sent=System.nanoTime();notice="正在同步…";tone="";
        net.sendCommand("agseason");paint();
    }
    private void submit(String id,int count){
        if(busy)return;
        var net=Minecraft.getInstance().getConnection();if(net==null)return;
        busy=true;sent=System.nanoTime();dialog=0;notice="正在同步…";tone="";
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
        a("<div class='screen dk dk-"+page+(dark?" theme-dark":" theme-light")+(enter?" dk-enter":"")+(busy?" dk-busy":"")+"'>");
        if(c==null)empty();else if(page.equals("pass"))pass();else if(page.equals("store"))store();else draw();
        top();foot();
        if(dialog!=0&&c!=null)modal();
        a("</div>");
        var root=doc.getElementById("liveRoot");
        root.setInnerHTML(html.toString().replace((char)39,(char)34));
        clicks.forEach((k,v)->{
            var el=doc.getElementById("live-"+k);
            if(el!=null)el.addEventListener("click",e->{e.stopPropagation();v.run();});
        });
        doc.markDirty(7);
        // Entrance and gain feedback play once; a later repaint (selection, notice) keeps the page still.
        enter=false;gained.clear();delta=0;xpBefore=-1;
    }
    private void top(){
        String title=text(c,page+"Title",page.equals("pass")?"协议通行证":page.equals("headhunt")?"寻访":"采购中心");
        a("<div class='shell-top dk-top'><div class='back hot'"+hot("back",this::close)+"><i class='dk-chev'></i></div>");
        a("<div class='title-cn'>"+safe(title)+"</div>");
        a("<div class='crumb'><span class='sl'>//</span>TERMINAL / <b>"+(page.equals("pass")?"PROTOCOL PASS":page.toUpperCase(Locale.ROOT))+"</b></div><div class='grow'></div>");
        if(c!=null){
            int pts=num(state,"points");
            String val=delta==0?fmt(pts):"<span class='roll'><span><b>"+fmt(pts-delta)+"</b><b>"+fmt(pts)+"</b></span></span>";
            a("<div class='cap dk-wallet'><div class='ico'><i></i></div><div class='val'>"+val+"</div><div class='cur'>"+safe(cur())+"</div>");
            if(delta!=0)a("<span class='delta dk-delta"+(delta<0?" minus":"")+"'>"+(delta>0?"+":"−")+fmt(Math.abs(delta))+"</span>");
            // Sync is a tool, so it is an icon button (design/panels/store.html top bar), not a grey text button.
            a("</div><div class='dk-sync hot'"+hot("refresh",this::sync)+"><svg viewBox='0 0 24 24' fill='none'><path d='M19 9 A7.5 7.5 0 0 0 5.2 8.5 M5 15 A7.5 7.5 0 0 0 18.8 15.5' stroke='#eeeeee' stroke-width='1.6'></path><path d='M19.5 4.5 V9.5 H14.5 M4.5 19.5 V14.5 H9.5' stroke='#eeeeee' stroke-width='1.6'></path></svg></div>");
        }
        a("<div class='line dk-draw'></div></div>");
    }
    private void foot(){
        var hints=new ArrayList<String[]>();
        hints.add(new String[]{"Esc","返回"});
        if(c!=null){
            if(page.equals("store")){hints.add(new String[]{"Q E","切换货架"});hints.add(new String[]{"← →","选择商品"});hints.add(new String[]{"Enter","兑换"});}
            else if(page.equals("pass"))hints.add(new String[]{"Tab","切换任务组"});
            else{hints.add(new String[]{"W S","切换卡池"});hints.add(new String[]{"I","概率公示"});hints.add(new String[]{"H","寻访记录"});hints.add(new String[]{"1 0","寻访 ×1 / ×10"});}
        }
        a("<div class='shell-foot dk-foot'><div class='line dk-draw'></div>");
        for(var h:hints){
            a("<div class='hint'>");
            for(String k:h[0].split(" "))a(key(k));
            a(h[1]+"</div>");
        }
        a("<div class='grow'></div>");
        if(busy)a("<div class='dk-note'><span class='spin'></span>正在同步…</div>");
        else if(!notice.isBlank()){
            if(tone.equals("ok"))a("<div class='dk-note ok'><i class='ico-check pop'></i><b>"+safe(notice)+"</b></div>");
            else a("<div class='dk-note warn'><i class='pip'></i>"+safe(notice)+"</div>");
        }
        a("</div>");
    }
    /** No catalog yet (nothing received) or none on this server: say which, and offer a manual sync. */
    private void empty(){
        boolean loading=t(state,"op").isEmpty();
        a(loading?"<div class='dk-empty empty-state'><div class='row-x'><div class='mark'><div class='cross'></div></div><div class='spin'></div></div>"
            :"<div class='dk-empty empty-state'><div class='mark'><div class='cross'></div></div>");
        a(loading?"<div class='t'>正在同步赛季目录</div><div class='d'>终端正在向服务器请求本赛季的通行证、商品与卡池。若长时间没有响应，点同步重试；服务器未安装赛季数据包时这里会显示未开放。</div>"
            :"<div class='t'>本服暂未开放此赛季内容</div><div class='d'>服务器没有加载赛季目录（data/afterglow/season/catalog.json），通行证、采购与寻访暂不可用。管理员添加数据包并执行 /reload 后，点同步刷新。</div>");
        a("<div class='act hot'"+hot("retry",this::sync)+">同步<div class='stamp'><i class='dk-arr' style='background-color:#fafafa;width:20px;height:16px'></i></div></div></div>");
    }
    private void store(){
        var gs=groups();
        var goods=visible();
        int pts=num(state,"points");
        a("<div class='dk-floor'><div class='tex-dots'></div></div>");
        a("<div class='sec dk-sec dk-in' style='"+pos(32,120)+"'><div class='bar'></div><div class='en'>SHELF · "+String.format(Locale.ROOT,"%02d",gs.size())+"</div><div class='cn'>货架</div></div>");
        for(int j=0;j<gs.size();j++){
            int k=j,n=0;
            for(var e:rows("offers"))if(text(e.getAsJsonObject(),"group","精选").equals(gs.get(j)))n++;
            a("<div class='dk-shelf dk-lit hot"+(j==tab?" on":"")+"'"+hot("group"+j,()->switchTab(k))+" style='"+pos(32,200+j*64)+delay(j*40)+"'><i class='bar'></i><span class='no'>"+String.format(Locale.ROOT,"%02d",j+1)+"</span><div class='grow'><div class='cn'>"+safe(gs.get(j))+"</div><div class='en'>"+n+" ITEMS</div></div><span class='cnt'>"+n+"</span></div>");
        }
        int bought=0;
        for(var e:rows("offers"))bought+=value(t(e.getAsJsonObject(),"id"));
        a("<div class='dk-ssn dk-fade' style='top:"+Math.max(232+gs.size()*64,800)+"px;"+delay(240)+"'><div class='crumb'><span class='sl'>//</span>SEASON</div><div class='nm'>"+safe(t(c,"name"))+"</div><div class='d'>"+safe(t(c,"subtitle"))+"</div>"
            +"<div class='stat'><div><b>"+fmt(pts)+"</b><span>BALANCE</span></div><div><b>"+bought+"</b><span>REDEEMED</span></div></div></div>");
        int can=0,sold=0;
        a("<div class='dk-set'>");
        for(int i=0;i<goods.size();i++){
            var v=goods.get(i);int k=i,x=320+i%5*220,y=120+i/5*204;
            int left=num(v,"limit")-value(t(v,"id")),price=num(v,"price");
            if(left<1)sold++;else if(pts>=price)can++;
            String cls="dk-card hot"+(i==index?" on":"")+(left<1?" sold":pts<price?" poor":"")+(gained.contains(t(v,"id"))?" fx-gain":"");
            a("<div class='"+cls+"'"+hot("card"+i,()->{index=k;notice="";tone="";paint();})+" style='"+pos(x,y)+"'><div class='in'>"+rar(v,.5)+hl(v)+"<div class='edge' style='background-color:"+color(v)+"'></div>");
            a("<span class='no'>"+String.format(Locale.ROOT,"%02d",i+1)+"</span>");
            if(left>=1)a("<span class='lim"+(left==1?" low":"")+"'>限购 "+left+"/"+num(v,"limit")+"</span>");
            a(img("art",icon(v)));
            a("<div class='nm'>"+safe(t(v,"name"))+"</div><div class='pr'><i class='dk-coin'></i><b>"+fmt(price)+"</b><span>×"+num(v,"count")+"</span></div>");
            if(left<1)a("<div class='so'><b>已售罄</b><span>SOLD OUT</span></div>");
            a("</div><div class='brk'><i></i><i></i><i></i><i></i></div></div>");
        }
        a("</div>");
        a("<div class='dk-sum dk-fade' style='top:"+(120+(goods.size()+4)/5*204+10)+"px;"+delay(320)+"'><span>本货架 <b>"+goods.size()+"</b> 件</span><span>可兑换 <b>"+can+"</b></span><span>已售罄 <b>"+sold+"</b></span><div class='ticks'></div><span class='t-micro'>"+safe(t(c,"id").toUpperCase(Locale.ROOT))+" · REV "+num(state,"revision")+"</span></div>");
        detail(goods.get(index),goods.size(),pts);
    }
    private void detail(JsonObject o,int total,int pts){
        int left=num(o,"limit")-value(t(o,"id")),price=num(o,"price");
        boolean ok=left>0&&pts>=price&&!busy;
        a("<div class='dk-detail lit dk-far-r' style='"+delay(120)+"'>");
        a("<div class='crumb abs' style='"+pos(40,40)+"'><span class='sl'>//</span>DETAIL　<b>"+String.format(Locale.ROOT,"%02d / %02d",index+1,total)+"</b></div>");
        a("<div class='pic'>"+rar(o,.45)+"<div class='gno'>"+String.format(Locale.ROOT,"%02d",index+1)+"</div>"+hl(o)+img("art a-swap",asset(t(o,"detail"),icon(o)))+"</div>");
        a("<div class='nm a-swap'>"+safe(t(o,"name"))+"</div>");
        a("<div class='id t-micro a-swap'>"+safe(t(o,"item").toUpperCase(Locale.ROOT))+"　×"+num(o,"count")+"</div>");
        a("<div class='desc a-swap'>"+safe(t(o,"description"))+"</div>");
        a("<div class='kvs a-swap'><div class='kv'><span class='k'>限购</span><span class='v'>"+num(o,"limit")+" 次</span></div><div class='kv'><span class='k'>已兑</span><span class='v'>"+value(t(o,"id"))+"</span></div><div class='kv'><span class='k'>剩余</span><span class='v'>"+Math.max(0,left)+"</span></div></div>");
        a("<div class='divider mask-x'></div>");
        a("<div class='tot'><div class='t-label'>合计　TOTAL</div><div class='row-x' style='margin-top:12px'><i class='dk-coin' style='width:22px;height:22px'></i><span class='big'>"+fmt(price)+"</span><span class='c2'>"+safe(cur())+"</span></div>"
            +"<div class='after"+(pts<price?" short":"")+"'>余额 "+fmt(pts)+"　→　<b>"+(pts>=price?fmt(pts-price):"不足")+"</b></div></div>");
        String label=left<1?"已售罄":ok?"兑换":busy?"同步中":"积分不足";
        a("<div class='launch dk-buy"+(ok?" hot'"+hot("buy",()->confirm(o,1)):" is-dis'")+"><div class='tx tex-stripe-ink'></div><div class='grow'><div class='cn'>"+label+"</div><div class='en'>"+(ok?"REDEEM":"UNAVAILABLE")+"　·　"+fmt(price)+" "+safe(cur())+"</div></div><i class='dk-arr'></i></div>");
        String why=left<1?"本期限购已用完，下个赛季目录更新后补货。":pts<price?"还差 "+fmt(price-pts)+" "+cur()+"。完成通行证任务可获得"+cur()+"。":busy?"等待服务器回执…":"确认后从余额扣除，物品直接放入背包。";
        a("<div class='why'>"+(ok?"":"<i class='ico-lock'></i>")+safe(why)+"</div></div>");
    }
    private void pass(){
        int xp=num(state,"xp"),step=Math.max(1,num(c,"xpStep")),level=xp/step;
        var rewards=new ArrayList<JsonObject>();
        int top=level;
        for(var e:rows("rewards")){var r=e.getAsJsonObject();rewards.add(r);top=Math.max(top,num(r,"level"));}
        a("<div class='dk-head'>");
        a("<img class='pa dk-veil' src='"+asset(t(c,"passArt"),"gloam.jpg")+"'><div class='fade'></div><div class='shade'></div>");
        a("<div class='crumb abs dk-in' style='"+pos(60,34)+"'><span class='sl'>//</span>"+safe(text(c,"subtitle","SEASON  /  PROTOCOL PASS"))+"</div>");
        a("<div class='abs dk-in' style='"+pos(60,64,700,-1)+"font-size:64px;font-weight:bold;line-height:1.15;white-space:nowrap;"+delay(40)+"'>"+safe(t(c,"name"))+"</div>");
        a("<div class='abs c2 dk-in' style='"+pos(62,150,700,-1)+"font-size:16px;"+delay(80)+"'>"+safe(t(c,"description"))+"</div>");
        a("<div class='abs t-label dk-fade' style='"+pos(760,40)+delay(80)+"'>PASS LEVEL</div>");
        a("<div class='dk-lv"+(xpBefore>=0&&xpBefore/step<level?" a-tick":" dk-in")+"' style='"+pos(752,66)+"font-size:"+(level>=1000?84:level>=100?110:150)+"px;"+delay(120)+"'>"+level+"<span class='of'>/ "+top+"</span></div>");
        int next=(level+1)*step;
        double fill=level<top?Math.min(100.0,100.0*(xp%step)/step):100.0;
        a("<div class='dk-xp dk-in' style='"+pos(1060,60,380,-1)+delay(160)+"'><div class='t-label'>NEXT · LV "+(level+1)+"</div>");
        a("<div class='row-x' style='margin-top:14px;gap:10px'><span class='t-tech'>"+fmt(xp)+"</span><span class='t-tech c3' style='font-size:16px'>/ "+fmt(next)+" XP</span>");
        if(xpBefore>=0&&xp>xpBefore)a("<span class='delta' style='margin-left:6px'>+"+fmt(xp-xpBefore)+" XP</span>");
        a("</div>");
        if(xpBefore>=0&&xp>xpBefore&&xpBefore/step==level){
            // The gained part of the bar draws in after the old fill, in the gain colour.
            double from=100.0*(xpBefore%step)/step;
            a("<div class='prog thick'><i style='width:"+pct(from,1)+"%'></i><i style='width:"+pct(fill-from,1)+"%;left:"+pct(from,1)+"%;background-color:#bce41d;animation:ag-draw 500ms ease-out 200ms both'></i></div>");
        }else a("<div class='prog thick'><i class='dk-draw' style='width:"+pct(fill,1)+"%;"+delay(300)+"'></i></div>");
        a("<div class='t-micro' style='margin-top:10px'>还需 "+fmt(Math.max(0,next-xp))+" XP · 每级 "+fmt(step)+" XP</div></div>");
        JsonObject upcoming=null;
        for(var r:rewards)if(num(r,"level")>level&&(upcoming==null||num(r,"level")<num(upcoming,"level")))upcoming=r;
        if(upcoming!=null)a("<div class='dk-next dk-far-r' style='"+pos(1500,82)+delay(240)+"'><div class='ic'>"+rar(upcoming,.5)+img("art",icon(upcoming))+"</div><div><div class='t-label'>NEXT REWARD · LV "+num(upcoming,"level")+"</div><b>"+safe(t(upcoming,"name"))+" ×"+num(upcoming,"count")+"</b></div></div>");
        a("</div>");
        int claimable=0;
        for(var r:rewards)if(value(t(r,"id"))==0&&level>=num(r,"level"))claimable++;
        a("<div class='sec dk-sec dk-in' style='"+pos(60,344)+delay(120)+"'><div class='bar'></div><div class='en'>REWARD TRACK · "+String.format(Locale.ROOT,"%02d",rewards.size())+"</div><div class='cn'>等级奖励</div></div>");
        a("<div class='dk-legend dk-fade' style='"+pos(1430,372)+"'><span><i class='ok'></i>可领取 "+claimable+"</span><span><i class='got'></i>已领取</span><span><i class='lock'></i>未解锁</span></div>");
        for(int row=0;row<rewards.size();row+=10){
            var seg=rewards.subList(row,Math.min(rewards.size(),row+10));
            int y=428+row/10*160,last=0;
            for(int k=0;k<seg.size();k++)if(level>=num(seg.get(k),"level"))last=k;
            a("<div class='dk-track dk-fade' style='"+pos(146,y-10,(seg.size()-1)*181,-1)+"'><i style='width:"+last*181+"px'></i></div>");
            for(int k=0;k<seg.size();k++){
                var r=seg.get(k);
                boolean got=value(t(r,"id"))>0,ok=level>=num(r,"level")&&!got;
                a("<div class='dk-node "+(got?"got":ok?"ok":"")+"' style='"+pos(146+k*181,y-10)+"'>"+(got?"<i class='ico-check'></i>":"")+"</div>");
            }
        }
        a("<div class='dk-set'>");
        for(int i=0;i<rewards.size();i++){
            var r=rewards.get(i);int x=60+i%10*181,y=428+i/10*160;
            boolean got=value(t(r,"id"))>0,ok=level>=num(r,"level")&&!got,fresh=gained.contains(t(r,"id"));
            String st=ok?"ok":got?"got":"lock";
            a("<div class='dk-rw "+st+(ok?" hot":"")+(fresh?" fx-gain":"")+"'"+(ok?hot("reward"+i,()->submit(t(r,"id"),1)):"")+" style='"+pos(x,y+16)+"'><div class='in'>"+rar(r,.42)+hl(r));
            if(st.equals("lock"))a("<div class='hatch'></div>");
            a("<span class='lv'>LV "+num(r,"level")+"</span>"+img("art",icon(r)));
            if(ok)a("<i class='pip'></i><div class='st'><span class='nm'>领取 · "+safe(t(r,"name"))+"</span><span class='q'>×"+num(r,"count")+"</span></div>");
            else if(got)a("<div class='st'><i class='ico-check"+(fresh?" pop stamp-ok":"")+"'></i><span class='nm'>已领取 · "+safe(t(r,"name"))+"</span><span class='q'>×"+num(r,"count")+"</span></div>");
            else a("<div class='st'><i class='ico-lock'></i><span class='nm'>LV "+num(r,"level")+" 解锁</span><span class='q'>×"+num(r,"count")+"</span></div>");
            a("</div></div>");
        }
        a("</div>");
        var gs=groups();
        a("<div class='sec dk-sec dk-in' style='"+pos(60,752)+delay(200)+"'><div class='bar'></div><div class='en'>MISSIONS</div><div class='cn'>赛季任务</div></div>");
        a("<div class='dk-tabs tabs dk-fade' style='"+pos(260,758)+delay(200)+"'>");
        for(int j=0;j<gs.size();j++){
            int k=j,ready=0,n=0;
            for(var e:rows("missions")){
                var m=e.getAsJsonObject();
                if(!text(m,"group","精选").equals(gs.get(j)))continue;
                n++;
                if(value(t(m,"id"))==0&&value("stat."+t(m,"id"))>=num(m,"target"))ready++;
            }
            a("<div class='tab hot"+(j==tab?" on":"")+"'"+hot("group"+j,()->switchTab(k))+">"+safe(gs.get(j))+"<span class='n"+(ready>0?" hot":"")+"'>"+(ready>0?ready:n)+"</span><span class='go'><i></i></span></div>");
        }
        a("</div>");
        var shown=visible();
        a("<div class='dk-set'>");
        for(int i=0;i<shown.size();i++){
            var m=shown.get(i);int x=60+i%2*904,y=822+i/2*92;
            boolean got=value(t(m,"id"))>0,fresh=gained.contains(t(m,"id"));
            int n=value("stat."+t(m,"id")),goal=Math.max(1,num(m,"target"));
            boolean ready=!got&&n>=goal;
            a("<div class='dk-mr"+(got?" got":ready?" ok":"")+(fresh?" fx-gain":"")+"' style='"+pos(x,y,892,80)+"'><i class='bar'></i><div class='in'>");
            a("<div class='grow' style='width:300px'><div class='nm'>"+safe(t(m,"name"))+"</div><div class='row-x rw' style='margin-top:8px'><span class='tag gain'>+"+fmt(num(m,"xp"))+" XP</span><span class='tag line'>+"+fmt(num(m,"points"))+" "+safe(cur())+"</span></div></div>");
            a("<div class='col-y' style='gap:10px;width:170px'><span class='num'>"+fmt(Math.min(n,goal))+" / "+fmt(goal)+"</span><div class='prog"+(got?" done":"")+"' style='width:170px'><i class='dk-draw' style='width:"+pct(Math.min(100.0,100.0*n/goal),1)+"%;"+delay(300+i*40)+"'></i></div></div>");
            if(ready)a("<div class='go claim sweep hot'"+hot("claim"+i,()->submit(t(m,"id"),1))+">领取<i class='dk-arr' style='width:16px;height:12px'></i></div>");
            else if(got)a("<div class='go done'><i class='ico-check"+(fresh?" pop":"")+"'></i>已领取</div>");
            else a("<div class='go wait'>"+Math.min(99,(int)(100L*n/goal))+"%　进行中</div>");
            a("</div></div>");
        }
        a("</div>");
    }
    private void draw(){
        var pools=rows("pools");var o=pools.get(tab).getAsJsonObject();
        String acc=color(o);
        int pts=num(state,"points");
        a("<img class='dk-bg dk-veil' src='"+asset(t(o,"background"),"verdigris.jpg")+"'>");
        a("<div class='vignette dk-veil'></div><div class='vignette r' style='opacity:.55'></div>");
        a("<div class='dk-wedge dk-far' style='background-image:linear-gradient(180deg,"+rgba(acc,.78)+" 0%,"+rgba(acc,.42)+" 70%,"+rgba(acc,.12)+" 100%)'></div>");
        a("<div class='dk-ghost dk-far' style='"+pos(380,96)+delay(60)+"'>"+safe(text(o,"subtitle","HEADHUNT"))+"</div>");
        a("<img class='dk-figure dk-far-r' src='"+asset(t(o,"art"),"event-icon-0.png")+"' style='"+delay(80)+"'>");
        a("<div class='crumb abs dk-fade' style='"+pos(32,120)+"'><span class='sl'>//</span>BANNERS　<b>"+String.format(Locale.ROOT,"%02d",pools.size())+"</b></div>");
        for(int i=0;i<pools.size();i++){
            var v=pools.get(i).getAsJsonObject();int k=i;
            String col=color(v);
            a("<div class='dk-pool dk-lit hot"+(i==tab?" on":"")+"'"+hot("pool"+i,()->switchTab(k))+" style='top:"+(160+i*106)+"px;"+delay(i*40)+"'><i class='bar' style='background-color:"+col+"'></i>"
                +"<div class='th' style='background-color:"+rgba(col,.5)+"'>"+img("",asset(t(v,"art"),"event-icon-0.png"))+"</div>"
                +"<div class='grow'><div class='sub'>"+safe(text(v,"subtitle","POOL 0"+(i+1)))+"</div><div class='nm'>"+safe(t(v,"name"))+"</div><div class='pr'>"+fmt(num(v,"price"))+" "+safe(cur())+" / 次</div></div><i class='arrow'></i></div>");
        }
        var items=o.getAsJsonArray("items");
        int total=0;
        for(var e:items)total+=num(e.getAsJsonObject(),"weight");
        a("<div class='dk-hh'>");
        a("<div class='row-x dk-fade' style='gap:12px;"+delay(120)+"'><div class='reg dk-flick' style='"+delay(120)+"'><i></i><i></i><i></i></div><div class='crumb'><span class='sl'>//</span>HEADHUNT　<b>"+String.format(Locale.ROOT,"%02d",tab+1)+"</b></div></div>");
        a("<div class='ttl'>"+(enter?"<span class='rv'><b></b><span>"+safe(t(o,"name"))+"</span></span>":safe(t(o,"name")))+"</div>");
        a("<div class='sub dk-in' style='"+delay(200)+"'>"+safe(t(o,"subtitle"))+"</div>");
        a("<div class='d dk-in' style='"+delay(240)+"'>"+safe(t(o,"description"))+"</div>");
        a("<div class='kvs dk-in' style='"+delay(280)+"'><div class='kv'><span class='k'>单次</span><span class='v'>"+fmt(num(o,"price"))+" "+safe(cur())+"</span></div><div class='kv'><span class='k'>已寻访</span><span class='v'>"+value(t(o,"id"))+" 次</span></div><div class='kv'><span class='k'>奖励</span><span class='v'>"+items.size()+" 种</span></div></div>");
        a("</div>");
        // Rates and history open overlays: link rows with the signal bar that turns into an arrow (design/panels/headhunt.html .lk).
        double rarest=100;
        for(var e:items)rarest=Math.min(rarest,100.0*num(e.getAsJsonObject(),"weight")/Math.max(1,total));
        int logged=0;
        if(state.getAsJsonArray("history")!=null)for(var e:state.getAsJsonArray("history"))if(!e.getAsString().isBlank())logged++;
        a("<div class='dk-links dk-fade' style='"+delay(320)+"'>");
        a("<div class='dk-lk go hot'"+hot("rates",()->{dialog=-1;paint();})+"><div class='mk'><i></i><b></b></div><div class='grow'><div class='c'>概率公示</div><div class='e'>RATES</div></div><span class='n'>最低 "+pct(rarest,rarest<1?2:1)+"%</span></div>");
        a("<div class='dk-lk go hot'"+hot("history",()->{dialog=-2;paint();})+"><div class='mk'><i></i><b></b></div><div class='grow'><div class='c'>寻访记录</div><div class='e'>HISTORY</div></div><span class='n'>最近 "+logged+" 条</span></div>");
        a("</div>");
        a("<div class='dk-drop'><div class='crumb dk-fade' style='margin-bottom:18px'><span class='sl'>//</span>DROP TABLE　<b>奖励池</b></div>");
        for(int i=0;i<items.size();i++){
            var v=items.get(i).getAsJsonObject();
            double share=100.0*num(v,"weight")/Math.max(1,total);
            a("<div class='it dk-in' style='"+delay(160+i*40)+"'><div class='ic'>"+rar(v,.55)+img("art",icon(v))+"</div><div><div class='nm'>"+safe(t(v,"name"))+" ×"+num(v,"count")+"</div><div class='p'><i class='dk-draw' style='width:"+pct(share,1)+"%;"+delay(360+i*40)+"'></i></div></div><span class='pc'>"+pct(share,1)+"%</span></div>");
        }
        a("</div>");
        for(int count:new int[]{1,10}){
            int price=num(o,"price")*count,n=count;
            boolean ok=pts>=price&&!busy;
            String why=pts<price?"<span class='why'>还差 "+fmt(price-pts)+" "+safe(cur())+"</span>":"";
            a("<div class='dk-pull "+(count==1?"one":"ten")+" sweep"+(ok?" hot'"+hot("pull"+count,()->confirm(o,n)):" is-dis'")+"><span class='big'>"+count+"</span><div class='en'>HEADHUNT ×"+count+"</div><div class='cn'>"+(count==1?"寻访一次":"寻访十次")+"</div>"
                +"<div class='pr'><i class='dk-coin'></i>"+fmt(price)+" "+safe(cur())+key(count==1?"1":"0")+why+"</div></div>");
        }
    }
    private void modal(){
        clicks.clear();
        boolean store=page.equals("store");
        var o=store?visible().get(index):rows("pools").get(tab).getAsJsonObject();
        String cn=dialog==-1?"概率公示":dialog==-2?"最近寻访":dialog==-3?"寻访结果":store?"确认兑换":"确认寻访";
        String en=dialog==-1?"RATES":dialog==-2?"HISTORY":dialog==-3?"RESULTS":store?"CONFIRM EXCHANGE":"CONFIRM HEADHUNT";
        a("<div class='scrim a-fade'></div><div class='dialog dk-dlg a-rise'>");
        a("<div class='hd'><i class='bar'></i><b>"+cn+"</b><span class='t-label'>"+en+"</span><div class='close hot'"+hot("cancel",this::close)+"><i></i></div></div><div class='bd'>");
        if(dialog==-1){
            var items=o.getAsJsonArray("items");int sum=0;
            for(var e:items)sum+=num(e.getAsJsonObject(),"weight");
            a("<div class='t-micro' style='margin-bottom:14px'>"+safe(t(o,"name"))+" · 每次独立抽取，按权重结算</div>");
            for(int i=0;i<items.size();i++){
                var v=items.get(i).getAsJsonObject();int w=num(v,"weight");
                a("<div class='rate'><div class='ic'>"+rar(v,.5)+img("art",icon(v))+"</div><div class='nm'>"+safe(t(v,"name"))+" ×"+num(v,"count")+"</div><div class='p'><i style='width:"+pct(100.0*w/Math.max(1,sum),1)+"%;animation-delay:"+i*40+"ms'></i></div><div class='w'>"+w+"</div><div class='pc'>"+pct(100.0*w/Math.max(1,sum),2)+"%</div></div>");
            }
        }else if(dialog==-2){
            int i=0;
            var history=state.getAsJsonArray("history");
            if(history!=null)for(var e:history){
                String line=e.getAsString();
                if(line.isBlank())continue;
                int cut=line.indexOf(" / ");
                a("<div class='hist a-rise' style='animation-delay:"+i*40+"ms'><span class='i'>"+String.format(Locale.ROOT,"%02d",i+1)+"</span><span class='pool'>"+safe(cut<0?line:line.substring(0,cut))+"</span><span class='got'>"+safe(cut<0?"":line.substring(cut+3))+"</span></div>");
                i++;
            }
            if(i==0)a("<div class='empty-state' style='padding:24px 0'><div class='mark'><div class='cross'></div></div><div class='t'>暂无寻访记录</div><div class='d'>完成一次寻访后，最近 6 次结果会记在这里，换卡池也不会清空。</div></div>");
        }else if(dialog==-3){
            a("<div class='dk-res'>");
            for(int i=0;i<results.size();i++){
                var r=results.get(i);String col=r[3];
                a("<div class='dk-rescell a-rise' style='animation-delay:"+i*60+"ms'><div class='rar' style='background-image:linear-gradient(0deg,"+rgba(col,.55)+","+rgba(col,0)+")'></div><div class='hl' style='background-image:linear-gradient(90deg,"+rgba(col,0)+","+col+" 50%,"+rgba(col,0)+")'></div>"
                    +img("art",r[2])+"<div class='edge' style='background-color:"+col+"'></div><div class='q'>×"+safe(r[1])+"</div><div class='rn'>"+safe(r[0])+"</div></div>");
            }
            a("</div><div class='t-micro' style='margin-top:22px'>物品已放入背包；背包已满时掉落在脚边。</div>");
        }else{
            int cost=dialog*num(o,"price"),pts=num(state,"points");
            String art=store?asset(t(o,"detail"),icon(o)):asset(t(o,"art"),"event-icon-0.png");
            a("<div class='item'><div class='ic'>"+rar(o,.5)+img("art",art)+"</div><div><div class='t-label'>"+safe(t(o,store?"item":"subtitle").toUpperCase(Locale.ROOT))+"</div><div class='nm' style='margin-top:10px'>"+safe(t(o,"name"))+"　×"+(store?num(o,"count"):dialog)+"</div>"
                +"<div class='d'>"+(store?safe(t(o,"description")):"每次随机获得奖励池中的一项，结果直接放入背包；背包已满时掉落在脚边。")+"</div></div></div>");
            a("<div class='cost'><span class='t-label'>消耗</span><i class='dk-coin' style='width:22px;height:22px'></i><span class='big'>"+fmt(cost)+"</span><span class='c2'>"+safe(cur())+"</span><div class='after'>余额 <b>"+fmt(pts)+"</b><i></i><b>"+fmt(pts-cost)+"</b></div></div>");
        }
        a("</div><div class='ft'>");
        // Footer pair from design/panels/overlays.html: paper "Esc 取消" beside the signal "Enter 确认"; a read-only overlay keeps
        // only the paper way back, the headhunt result only the signal acknowledgement.
        if(dialog>0)a("<span class='t-micro'>REV "+num(state,"revision")+" · 目录变化时服务器会拒绝并刷新</span><div class='grow'></div><div class='pair w hot'"+hot("cancel2",this::close)+">"+key("Esc")+"取消</div><div class='pair y sweep hot'"+hot("confirm",()->submit(selected,dialog))+">"+key("Enter")+(store?"确认兑换":"确认寻访")+"</div>");
        else if(dialog==-3)a("<div class='grow'></div><div class='pair y sweep hot'"+hot("cancel2",this::close)+">"+key("Enter")+"确定</div>");
        else a("<div class='grow'></div><div class='pair w hot'"+hot("cancel2",this::close)+">"+key("Esc")+"返回</div>");
        a("</div></div>");
    }
    boolean key(int k){
        if(k==256){close();return true;}
        if(busy||c==null)return true;
        if(dialog!=0){
            if(k==257||k==335){if(dialog>0)submit(selected,dialog);else close();}
            return true;
        }
        if(page.equals("headhunt")){
            if(k==83||k==87)switchTab(Math.floorMod(tab+(k==83?1:-1),rows("pools").size()));
            if(k==73||k==72){dialog=k==73?-1:-2;paint();}
            if(k==49||k==48){var task=clicks.get("pull"+(k==49?1:10));if(task!=null)task.run();}
        }else if(page.equals("store")){
            if(k==262||k==263){index=Math.floorMod(index+(k==262?1:-1),visible().size());notice="";tone="";paint();}
            if(k==69||k==81)switchTab(Math.floorMod(tab+(k==69?1:-1),groups().size()));
            if((k==257||k==335)&&clicks.containsKey("buy"))clicks.get("buy").run();
        }else if(k==258)switchTab((tab+1)%groups().size());
        return true;
    }
}
