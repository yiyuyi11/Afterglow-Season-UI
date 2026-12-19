package dev.afterglow.ui;

import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.screen.ApricityScreen;
import java.util.*;
import net.minecraft.client.Minecraft;

final class CommsScreen extends ApricityScreen {
    private static final String INK="#191919",WHITE="#fafafa",Y="#fcea00",GRAY="#a3a3a3",CARD="#282828";
    private final StringBuilder html=new StringBuilder();
    private final Map<String,Runnable> clicks=new LinkedHashMap<>();
    private final Map<String,Boolean> assets=new HashMap<>();
    private final Runnable back;
    private Document doc;
    private JsonObject data;
    private String channel="",selected="",filter="",hint="";
    private String resource="";
    void openFor(String key){resource=key;enterMarket();}
    private boolean market;
    private int top;
    private String offer="",orderConfirm="";
    private void enterMarket(){
        mode(true);market=true;offer=orderConfirm="";top=0;
        doc.getElementById("price").setValue("");paint();poll();
    }
    private void trade(String op,String id){
        String key=op+" "+id;
        if(!orderConfirm.equals(key)){orderConfirm=key;paint();return;}
        orderConfirm="";ask(op,id);paint();
    }
    private void exchange(){
        var orders=data.getAsJsonArray("orders");
        if(orders==null){small(642,154,660,"正在同步跨服市场…",GRAY);return;}
        if(!resource.isEmpty()){
            JsonArray filtered=new JsonArray();
            for(var e:orders)if(resource.equals(t(e.getAsJsonObject().getAsJsonObject("item"),"item")))filtered.add(e);
            orders=filtered;
            button("clearResource",386,198,174,42,"全部商品",CARD,()->{resource="";paint();});
        }
        title(32,205,346,"跨服挂单    /    "+orders.size(),24,WHITE);
        top=Math.clamp(top,0,Math.max(0,orders.size()-7));
        JsonObject active=null;
        for(int j=0;j<orders.size();j++){
            var row=orders.get(j).getAsJsonObject();String id=t(row,"id");
            if(offer.equals(id))active=row;
            if(j<top||j>=top+7)continue;
            var item=row.getAsJsonObject("item");int y=260+(j-top)*96;boolean on=offer.equals(id);
            fill(32,y,528,88,on?WHITE:CARD);fill(32,y,5,88,yes(row,"mine")?Y:"#57c5df");
            title(54,y+11,323,t(item,"name")+" ×"+t(item,"count"),21,on?INK:WHITE);
            small(54,y+47,390,t(row,"seller")+"    /    "+t(row,"source"),on?INK:GRAY);
            title(403,y+21,148,t(row,"price"),24,on?INK:Y);
            hot("order"+j,32,y,528,88,()->{offer=id;orderConfirm="";paint();});
        }
        small(640,128,786,"//    CROSS-SERVER MARKET      /      跨服市场",Y);
        title(640,195,770,"协议积分     "+t(data,"balance"),40,WHITE);
        fill(640,295,795,1,"#454545");
        if(active==null)title(640,398,750,orders.isEmpty()?"暂无上架商品":"从左侧选择一件商品",30,GRAY);
        else{
            var it=active.getAsJsonObject("item");
            title(640,348,755,t(it,"name")+"   × "+t(it,"count"),44,WHITE);
            small(640,440,750,t(it,"item")+"    /    "+t(active,"seller"),GRAY);
            label(640,495,760,76,t(it,"detail"),21,WHITE,"");
            small(640,639,340,"挂牌价   /   ASK",GRAY);small(1040,639,350,"系统参考价   /   GUIDE",GRAY);
            title(640,682,375,t(active,"price"),48,Y);title(1040,682,370,t(it,"value").equals("0")?"未定价":t(it,"value"),42,WHITE);
            String op=yes(active,"mine")?"cancel":"buy";
            String text=op.equals("buy")?"购买并扣款":"撤单退回邮箱";
            String id=offer;
            if(!t(active,"blocked").isEmpty()&&op.equals("buy"))small(640,867,765,t(active,"blocked")+"，请前往兼容服交易",Y);
            else button("trade",640,851,430,76,orderConfirm.equals(op+" "+id)?"确认"+text:text,Y,()->trade(op,id));
            if(!orderConfirm.isEmpty())button("decline",1100,851,170,76,"取消",CARD,()->{orderConfirm="";paint();});
        }
        title(1520,128,358,"出售主手物品",29,WHITE);
        small(1520,192,352,"//    LIST ITEM",GRAY);
        var held=data.getAsJsonObject("held");
        if(held==null){label(1520,278,355,150,"请手持可交易物品。未开放的物品和内含物不能上架。",20,GRAY,"");return;}
        title(1520,273,360,t(held,"name")+" ×"+t(held,"count"),27,WHITE);
        label(1520,338,350,104,t(held,"detail"),18,GRAY,"");
        small(1520,479,360,"参考价    "+(t(held,"value").equals("0")?"未定价":t(held,"value")+"  协议积分"),Y);
        small(1520,552,358,"整组售价  /  协议积分",WHITE);
        String args=t(held,"item")+" "+t(held,"count");
        String proposed=t(held,"value");
        button("suggest",1520,679,350,50,"填入参考价",CARD,()->{if(proposed.equals("0"))note("尚未设定参考价");else doc.getElementById("price").setValue(proposed);});
        button("list",1520,851,350,76,orderConfirm.startsWith("list ")?"确认上架":"上架整组",Y,()->{
            String price=doc.getElementById("price").getValue().strip();
            if(!price.matches("[1-9][0-9]{0,7}")){note("价格需为 1 至 99999999 的整数");return;}
            trade("list",price+" "+args);
        });
    }
    private boolean chat,confirm,direct,checkout;
    private String peer="",item="",itemName="";
    private int quantity=1,contactOffset;
    private long noteEnd;
    void note(String text){
        hint=text;noteEnd=System.currentTimeMillis()+3800;sent=0;checkout=false;
        if(doc!=null&&text.startsWith("寄件成功"))doc.getElementById("draft").setValue("");
        paint();
    }
    private void selectPeer(String uid){
        if(!uid.equals(peer))doc.getElementById("draft").setValue("");
        peer=uid;checkout=false;scroll=0;quantity=1;ask("thread",uid);paint();
    }
    private void personal(){
        if(!data.has("contacts"))return;
        mode(true);direct=true;peer="";contactOffset=0;
        if(!data.getAsJsonArray("contacts").isEmpty())selectPeer(t(data.getAsJsonArray("contacts").get(0).getAsJsonObject(),"id"));
        else paint();
    }
    private void lookup(){
        String name=doc.getElementById("recipient").getValue().strip();
        if(!name.matches("[A-Za-z0-9_]{1,16}")){note("请输入完整玩家名");return;}
        checkout=false;peer="";doc.getElementById("draft").setValue("");ask("lookup",name);paint();
    }
    private void post(){
        var hand=minecraft.player.getMainHandItem();
        if(!checkout){
            if(hand.isEmpty()){note("请手持可寄送物品");return;}
            quantity=Math.min(quantity,hand.getCount());
            item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(hand.getItem()).toString();
            itemName=hand.getHoverName().getString();checkout=true;paint();return;
        }
        String letter=doc.getElementById("draft").getValue().strip();
        if(letter.length()>90||letter.contains("§")){note("寄件留言最多 90 字");return;}
        ask("prepare",peer+" "+item+" "+quantity+(letter.isEmpty()?"":" "+letter));
        checkout=false;hint="正在核对寄件…";paint();
    }
    private void poll(){if(market)ask("market","");else if(direct&&!peer.isEmpty())ask("thread",peer);else ask("sync","");}

    private int offset,scroll,ticks;
    private long sent;
    CommsScreen(JsonObject snapshot,Runnable back){
        super("afterglow/comms.html");this.back=back;data=snapshot;channel=t(data,"channel");
        setPauseGame(false);setShowDefaultBackground(false);
    }
    @Override protected void init(){
        super.init();var linked=getLinkedDocument();if(linked==null||doc==linked)return;
        doc=linked;
        doc.getElementById("draft").addEventListener("keydown",ev->{
            if(ev instanceof com.sighs.apricityui.event.KeyEvent k&&(k.keyCode==257||k.keyCode==335)){ev.stopPropagation();say();}
        });
        doc.getElementById("recipient").addEventListener("keydown",ev->{
            if(ev instanceof com.sighs.apricityui.event.KeyEvent k&&(k.keyCode==257||k.keyCode==335)){ev.stopPropagation();lookup();}
        });
        paint();poll();
    }
    @Override public void removed(){var old=doc;doc=null;super.removed();AfterglowUI.retire(old);}
    @Override public void onClose(){back.run();}
    private static String t(JsonObject o,String k){return SeasonDeck.t(o,k);}
    private static boolean yes(JsonObject o,String k){return o.has(k)&&o.get(k).getAsBoolean();}
    private static boolean available(JsonObject o){return !yes(o,"pending")&&!yes(o,"claimed")&&!yes(o,"expired")&&!o.getAsJsonArray("items").isEmpty();}
    static int unread(JsonObject data){
        int count=0;if(data.has("mail"))for(var v:data.getAsJsonArray("mail"))if(!yes(v.getAsJsonObject(),"read")&&!yes(v.getAsJsonObject(),"expired"))count++;
        return count;
    }
    private void ask(String op,String arg){
        var net=minecraft.getConnection();
        if(net==null||net.getCommands().getRoot().getChild("agmail")==null)return;
        net.sendCommand("agmail "+op+(channel.isEmpty()?"":" "+channel)+(arg.isEmpty()?"":" "+arg));
        sent=System.currentTimeMillis();
    }
    void refresh(JsonObject next){
        if(market&&next.has("contacts")&&!next.has("orders"))return;
        if(next.has("receipt")){hint=t(next,"receipt");noteEnd=System.currentTimeMillis()+3700;}
        if(direct&&next.has("contacts")&&!t(next,"peer").equals(peer)&&!peer.isEmpty())return;
        if(direct&&peer.isEmpty())peer=t(next,"peer");
        sent=0;
        if(data.equals(next)&&channel.equals(t(next,"channel"))&&hint.isEmpty())return;
        if(System.currentTimeMillis()>noteEnd)hint="";data=next;channel=t(next,"channel");focusParcel();paint();
    }
    void pulse(){
        if(sent!=0&&System.currentTimeMillis()-sent>4500){sent=0;hint="未收到回执，请同步核对";paint();}
        if(++ticks%(chat?40:80)==0&&sent==0)poll();
    }
    private void say(){
        var input=doc.getElementById("draft");String body=input.getValue().strip();
        if(body.isBlank()||body.startsWith("/")||body.length()>150||body.contains("§")){hint="仅可发送 1–150 字的普通消息";paint();return;}
        if(direct){if(peer.isEmpty()||!peer.equals(t(data,"peer"))||checkout)return;ask("whisper",peer+" "+body);}else ask("say",body);input.setValue("");scroll=0;
    }
    private void mode(boolean value){
        market=false;orderConfirm="";
        doc.getElementById("draft").setValue("");chat=value;direct=false;checkout=false;confirm=false;scroll=0;paint();
        if(!value){
            filter="";offset=0;selected="";focusDelivery=true;
            focusParcel();paint();ask("sync","");
        }
    }
    private List<JsonObject> rows(){
        var list=new ArrayList<JsonObject>();
        if(data.has("mail"))for(var el:data.getAsJsonArray("mail")){
            var o=el.getAsJsonObject();if(filter.isEmpty()||filter.equals(t(o,"group")))list.add(o);
        }
        return list;
    }
    private JsonObject current(){
        var list=rows();for(var o:list)if(t(o,"id").equals(selected))return o;
        if(list.isEmpty())return null;
        selected=t(list.getFirst(),"id");confirm=false;return list.getFirst();
    }
    private boolean focusDelivery;
    private void focusParcel(){
        if(focusDelivery&&!chat)for(var o:rows())if((t(o,"id").startsWith("pkg_")||t(o,"id").startsWith("mkt_"))&&available(o)){
            selected=t(o,"id");focusDelivery=false;return;
        }
    }
    private void choose(JsonObject o){focusDelivery=false;selected=t(o,"id");confirm=false;paint();if(!yes(o,"read"))ask("read",selected);}
    private void claim(){var o=current();if(o!=null&&available(o)&&t(o,"blocked").isEmpty())ask("claim",selected);}
    private void remove(){
        var o=current();if(o==null||available(o)||yes(o,"pending"))return;
        if(confirm)ask("delete",selected);confirm=!confirm;paint();
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==256){if(!orderConfirm.isEmpty()){orderConfirm="";paint();}else if(checkout){checkout=false;paint();}else if(confirm){confirm=false;paint();}else onClose();return true;}
        if(chat&&key!=81&&(mods&2)==0)return super.keyPressed(key,scan,mods);
        if(key==81&&(!chat||(mods&2)!=0)){mode(false);return true;}
        if(chat)return super.keyPressed(key,scan,mods);
        if(key==80)personal();
        else if(key==69)mode(true);
        else if(key==65)ask("all","");
        else if(key==257)claim();
        else if(key==261)remove();
        else if(key==265||key==264){
            var list=rows();if(!list.isEmpty()){
                int i=Math.clamp(list.indexOf(current())+(key==265?-1:1),0,list.size()-1);
                offset=Math.clamp(offset,Math.max(0,i-6),i);choose(list.get(i));
            }
        }else return super.keyPressed(key,scan,mods);
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(!data.has("mail")||dy==0)return false;
        if(market)top=Math.max(0,top+(dy>0?-1:1));
        else if(direct&&x<width*.31)contactOffset=Math.clamp(contactOffset+(dy>0?-1:1),0,Math.max(0,data.getAsJsonArray("contacts").size()-7));
        else if(chat)scroll=Math.clamp(scroll+(dy>0?1:-1),0,Math.max(0,messages().size()-1));
        else offset=Math.clamp(offset+(dy>0?-1:1),0,Math.max(0,rows().size()-7));
        paint();return true;
    }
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
    private void panel(int delay){html.append("<div class='stagger' style='animation-delay:"+delay+"ms'>");}
    private void end(){html.append("</div>");}
    private static String safe(String raw){return raw.replace("&","&amp;").replace("'","&#39;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}

    private void button(String id,int x,int y,int w,int h,String s,String bg,Runnable fn){
        box(x,y,w,h,"border-radius:4px;background-color:"+bg);
        label(x,y,w,h,s,19,bg.equals(WHITE)||bg.equals(Y)?INK:WHITE,"justify-content:center;font-weight:bold;");
        if(fn!=null)hot(id,x,y,w,h,fn);
    }
    private void paint(){
        if(doc==null)return;
        html.setLength(0);clicks.clear();fill(0,0,1920,1080,"#141414");
        for(int i=0;i<24;i++)fill(80*i,0,1,1080,"#191919");
        fill(0,0,1920,86,INK);fill(0,86,1920,1,"#414141");
        button("back",32,20,48,48,"‹",WHITE,this::onClose);
        title(102,19,160,"通讯",32,WHITE);small(232,31,600,"//    TERMINAL   /   COMMS",GRAY);
        small(1498,30,234,t(data,"node").equals("LOCAL")?"本地网络   /   LOCAL":t(data,"node"),WHITE);
        button("refresh",1752,21,128,44,"同步",CARD,this::poll);
        boolean ready=data.has("mail");
        doc.getElementById("recipient").setInlineStyleProperty("display",direct&&ready?"flex":"none");
        doc.getElementById("draft").setAttribute("placeholder",direct?"私信或包裹留言":"输入频道消息…");
        doc.getElementById("price").setInlineStyleProperty("display",market&&data.has("held")?"flex":"none");
        doc.getElementById("draft").setInlineStyleProperty("display",!market&&chat&&ready&&(!direct||!peer.isEmpty())?"flex":"none");
        if(!ready)title(640,330,880,"通讯服务未开放或正在连接",32,GRAY);
        else{
            button("mail",32,112,165,54,"邮件   "+unread(data),chat?CARD:Y,()->mode(false));
            button("chat",204,112,162,54,"频道    E",chat&&!direct&&!market?Y:CARD,()->{mode(true);poll();});
            if(data.has("contacts"))button("direct",373,112,187,54,"私信   "+t(data,"unreadDM")+"   P",direct?Y:CARD,this::personal);
            fill(598,112,1,870,"#363636");fill(1480,112,1,870,"#363636");
            if(data.has("contacts"))button("market",1190,20,245,46,"跨服市场",market?Y:CARD,this::enterMarket);
            if(market)exchange();else if(chat)conversation();else mailbox();
        }
        fill(0,1010,1920,70,INK);small(32,1030,1100,chat?"Esc   返回     /     Ctrl + Q   邮件     /     滚轮查看历史":"Esc   返回     /     ↑ ↓   阅读     /     Enter   领取     /     A   全部领取     /     Del   删除",GRAY);
        small(1150,1030,700,hint,Y);
        doc.getElementById("liveRoot").setInnerHTML(html.toString().replace((char)39,(char)34));
        clicks.forEach((k,v)->doc.getElementById("live-"+k).addEventListener("click",e->{e.stopPropagation();if(minecraft.screen==this)v.run();}));
        doc.markDirty(7);
    }
    private void mailbox(){
        List<String> groups=new ArrayList<>();groups.add("");int pending=0;
        for(var el:data.getAsJsonArray("mail")){
            var o=el.getAsJsonObject();String group=t(o,"group");if(!groups.contains(group))groups.add(group);if(available(o))pending++;
        }
        if(!groups.contains(filter))filter="";
        int w=528/groups.size();
        for(int i=0;i<groups.size();i++){
            String g=groups.get(i);button("filter"+i,32+i*w,182,w-7,36,i==0?"全部":g,filter.equals(g)?WHITE:CARD,()->{focusDelivery=false;filter=g;offset=0;paint();});
        }
        var list=rows();var active=current();offset=Math.min(offset,Math.max(0,list.size()-7));
        for(int i=offset;i<Math.min(offset+7,list.size());i++){
            var o=list.get(i);boolean on=t(o,"id").equals(selected);int y=236+94*(i-offset);
            box(32,y,528,86,"border-radius:4px;background-color:"+(on?WHITE:CARD));
            if(!yes(o,"read")&&!yes(o,"expired"))box(32,y,26,26,"background-color:"+Y+";clip-path:polygon(0 0,26px 0,0 26px)");
            fill(50,y+21,45,45,INK);image(58,y+29,29,29,yes(o,"expired")?"comm-2.png":available(o)?"comm-1.png":"comm-0.png","");
            title(114,y+11,430,t(o,"title"),21,on?INK:yes(o,"read")?GRAY:WHITE);
            small(114,y+46,410,t(o,"sender")+"    /    "+(yes(o,"expired")?"已过期":yes(o,"claimed")?"附件已领取":available(o)?"附件待领":t(o,"date")),on?"#606060":GRAY);
            hot("row"+i,32,y,528,86,()->choose(o));
        }
        small(32,936,530,"共 "+list.size()+" 封      未读 "+unread(data)+"      附件待领 "+pending,GRAY);
        if(pending>0)button("all",1520,895,360,66,"一键领取    /    "+pending,Y,()->ask("all",""));
        title(1520,128,358,"收件规则",26,WHITE);small(1520,176,360,"//    DELIVERY POLICY",GRAY);
        String[] notes={"领取范围     /     当前角色","发放位置     /     当前服务器","背包已满     /     附件保留原处","到期后不可领取附件"};
        for(int i=0;i<notes.length;i++){fill(1520,243+i*66,356,1,"#373737");small(1520,257+i*66,356,notes[i],GRAY);}
        if(active==null){title(640,230,700,"暂无邮件",40,WHITE);return;}
        var o=active;panel(0);
        fill(640,130,11,20,Y);small(668,125,700,"//   INBOX     /     "+t(o,"group"),GRAY);
        small(640,176,800,t(o,"subtitle"),Y);title(640,210,800,t(o,"title"),46,WHITE);
        box(640,298,46,46,"border-radius:23px;background-color:#fafafa");image(647,305,32,32,"comm-3.png","");title(702,305,460,t(o,"sender"),23,WHITE);small(1182,306,270,t(o,"date"),GRAY);
        fill(640,362,800,1,"#414141");
        label(640,380,780,202,t(o,"body"),22,"#dedede","line-height:34px;white-space:pre-wrap;align-items:flex-start;");
        String cover=t(o,"art");
        if(Set.of("gloam.jpg","cinnabar.jpg","verdigris.jpg").contains(cover))cover=cover.replace(".jpg",".png");
        if(!cover.isEmpty())image(1520,544,360,220,asset(cover,"gloam.png"),"object-fit:cover;");
        var items=o.getAsJsonArray("items");
        if(!items.isEmpty()){
            if(items.size()==1)small(850,824,570,t(items.get(0).getAsJsonObject(),"detail"),GRAY);
            small(640,606,780,"//   ATTACHMENTS    /    附件     "+items.size(),WHITE);
            int i=0;for(var el:items){
                var v=el.getAsJsonObject();int x=640+i++*158;
                box(x,656,146,146,"background:linear-gradient(0deg,#83c9ed,#fafafa 80%)");
                art(x+31,668,84,v);fill(x,768,146,36,INK);
                label(x,768,146,36,t(v,"name")+" ×"+t(v,"count"),16,WHITE,"justify-content:center;");
            }
        }
        String date=o.has("expires")?java.time.Instant.ofEpochSecond(o.get("expires").getAsLong()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString():"长期有效";
        small(640,933,340,"有效期   /   "+date,GRAY);
        if(yes(o,"claimed"))small(970,927,245,"✓ 已领取",Y);
        if(available(o)&&!t(o,"blocked").isEmpty())small(963,921,482,t(o,"blocked")+" · 来源 "+t(o,"source"),Y);
        else if(available(o))button("claim",1190,908,246,62,"领取附件    ↵",Y,this::claim);
        else if(yes(o,"pending"))small(1140,924,300,"原服发放处理中",Y);
        else button("delete",1224,912,212,56,confirm?"再次确认删除":"删除邮件",confirm?Y:CARD,this::remove);
        if(!yes(o,"read")&&!yes(o,"expired"))button("seen",970,912,190,56,"标为已读",CARD,()->choose(o));end();
    }
    private JsonArray messages(){
        if(!direct)return data.getAsJsonArray("chat");
        return data.has("private")&&peer.equals(t(data,"peer"))?data.getAsJsonArray("private"):new JsonArray();
    }
    private void peers(){
        button("lookup",448,190,112,48,"查找",WHITE,this::lookup);
        var list=data.getAsJsonArray("contacts");
        for(int j=contactOffset;j<Math.min(contactOffset+7,list.size());j++){
            var o=list.get(j).getAsJsonObject();String id=t(o,"id");boolean on=id.equals(peer);int y=264+(j-contactOffset)*95;
            fill(32,y,528,87,on?WHITE:CARD);
            title(56,y+10,400,t(o,"name"),23,on?INK:WHITE);
            small(56,y+45,440,"//    "+t(o,"node"),on?"#505050":GRAY);
            if(!t(o,"unread").equals("0"))button("new"+j,467,y+21,68,44,t(o,"unread"),Y,null);
            hot("peer"+j,32,y,528,87,()->selectPeer(id));
        }
        if(peer.isEmpty()||!peer.equals(t(data,"peer"))){title(640,128,800,"请选择联系人",34,WHITE);return;}
        title(640,128,800,t(data,"peerName")+"    /    私信",34,WHITE);
        small(640,179,800,"DIRECT   //   "+t(data,"peerNode"),GRAY);
        title(1520,128,360,"跨服寄件",30,WHITE);
        small(1520,180,360,"//    PERSONAL DELIVERY",GRAY);
        fill(1520,240,356,1,"#474747");
        small(1520,265,355,"收件人   /   "+t(data,"peerName"),WHITE);
        var held=minecraft.player.getMainHandItem();
        title(1520,346,360,checkout?itemName:held.isEmpty()?"主手为空":held.getHoverName().getString(),29,WHITE);
        small(1520,400,360,"主手   × "+held.getCount()+"    /    生存模式",GRAY);
        if(!held.isEmpty()&&!checkout){
            quantity=Math.clamp(quantity,1,held.getCount());
            button("less",1520,488,55,52,"−",CARD,()->{quantity=Math.max(1,quantity-1);paint();});
            title(1616,493,120,"× "+quantity,27,WHITE);
            button("more",1700,488,56,52,"+",CARD,()->{quantity=Math.min(held.getCount(),quantity+1);paint();});
            button("max",1766,488,110,52,"全部",CARD,()->{quantity=held.getCount();paint();});
        }
        if(checkout){
            title(1520,482,360,"确认寄出   × "+quantity,25,Y);
            button("cancelPost",1520,786,356,54,"取消",CARD,()->{checkout=false;paint();});
        }
        label(1520,574,355,156,"物品与容器内容均须通过白名单。输入框内的文字将作为包裹留言，最多 90 字。",19,GRAY,"line-height:30px;");
        if(!held.isEmpty()||checkout)button("post",1520,905,356,64,checkout?"确认扣除并寄出":"寄送主手物品",Y,this::post);
    }
    private void conversation(){
        if(direct){
            peers();if(peer.isEmpty()||!peer.equals(t(data,"peer")))return;
        }else{
        var names=data.getAsJsonObject("channels");int i=0;
        small(32,185,500,"//    CHANNELS",GRAY);
        for(String key:names.keySet()){
            int y=236+i++*94;boolean on=key.equals(channel);
            button("ch"+i,32,y,528,86,"#    "+t(names,key),on?WHITE:CARD,()->{channel=key;scroll=0;ask("sync","");});
        }
        title(640,128,800,"#  "+t(names,channel),34,WHITE);fill(640,210,800,1,"#414141");
        }
        var history=messages();int y=865;scroll=Math.min(scroll,Math.max(0,history.size()-1));
        if(history.isEmpty())small(640,266,600,"暂无消息",GRAY);
        var people=new LinkedHashSet<String>();
        for(int j=history.size()-1;j>=0;j--)people.add(t(history.get(j).getAsJsonObject(),"name"));
        for(int j=history.size()-1-scroll;j>=0;j--){
            var o=history.get(j).getAsJsonObject();boolean mine=yes(o,"own");String body=t(o,"body");
            int h=30+29*((body.length()+26)/27);y-=h+62;if(y<228)break;
            int width=Math.clamp(50+body.length()*22,176,658),x=mine?1440-width:640;
            String time=java.time.Instant.ofEpochSecond(o.get("stamp").getAsLong()).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0).toString();
            label(640,y,800,32,(direct?(mine?"我":t(data,"peerName")):t(o,"name")+"    /    "+t(o,"node"))+"    "+time,17,GRAY,mine?"justify-content:flex-end;":"");
            box(x,y+36,width,h,"border-radius:6px;background-color:"+(mine?WHITE:CARD));
            label(x+16,y+36,width-32,h,body,21,mine?INK:WHITE,"word-break:break-all;");
        }
        if(!checkout)button("send",1316,907,124,62,"发送",Y,this::say);
        if(direct)return;
        title(1520,128,340,"近期发言    "+people.size(),25,WHITE);
        int k=0;for(String name:people){if(k>=10)break;small(1520,210+50*k++,360,name,WHITE);}
        small(1520,824,358,"普通文本   /   最多 150 字",GRAY);small(1520,870,358,"最近 24 条   /   滚轮回看",GRAY);
    }
}
