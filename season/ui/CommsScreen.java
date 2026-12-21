package dev.afterglow.ui;

import com.google.gson.*;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.screen.ApricityScreen;
import java.util.*;
import net.minecraft.client.Minecraft;

/** Mail, channels, direct messages and the cross-server market. Every state change repaints #liveRoot; the look lives in
 *  comms.html (design/panels/comms.html: dark rows, angled unread banners, paper capsule actions, grey and white bubbles),
 *  and the page wrapper's class picks the motion: intro on the first paint, swap when the view changes, pick when the
 *  selection changes, none for data refreshes, so a poll never replays an entrance. */
final class CommsScreen extends ApricityScreen {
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
        if(orders==null){txt("f-h3 c2",640,196,780,40,"正在同步跨服市场…");return;}
        open("grp sd");
        if(!resource.isEmpty()){
            JsonArray filtered=new JsonArray();
            for(var e:orders)if(resource.equals(t(e.getAsJsonObject().getAsJsonObject("item"),"item")))filtered.add(e);
            orders=filtered;
            button("clearResource",400,190,160,40,"全部商品","",()->{resource="";paint();});
        }
        raw("f-label c3",32,198,346,24,"<span class='sl'>//</span>ORDERS<b class='c1'>&#160;&#160;"+orders.size()+"</b>&#160;&#160;跨服挂单");
        top=Math.clamp(top,0,Math.max(0,orders.size()-7));
        JsonObject active=null;
        for(int j=0;j<orders.size();j++){
            var row=orders.get(j).getAsJsonObject();String id=t(row,"id");
            if(offer.equals(id))active=row;
            if(j<top||j>=top+7)continue;
            var item=row.getAsJsonObject("item");int y=244+(j-top)*94;boolean on=offer.equals(id);
            open("rw d"+(3+j-top));
            hotBlock("order"+j,"crow"+(on?" on":""),32,y,528,86,()->{offer=id;orderConfirm="";paint();});
            block(yes(row,"mine")?"bar own":"bar",32,y,4,86);
            txt("f-t "+(on?"ci":"c1"),56,y+14,330,26,t(item,"name")+" ×"+t(item,"count"));
            txt("f-xs "+(on?"ci2":"c3"),56,y+50,330,20,t(row,"seller")+"  ·  "+t(row,"source"));
            txt("f-tech big r "+(on?"ci":"cy"),392,y+24,150,36,t(row,"price"));
            end();
        }
        if(orders.isEmpty())txt("f-s c3",32,262,528,40,"暂无上架商品 · 手持物品在右侧整组上架");
        end();
        open("grp dt");
        raw("meta",640,128,800,22,"<span class='reg'><i></i><i></i><i></i></span><span class='crumb'><span class='sl'>//</span>CROSS-SERVER <b>MARKET</b></span>");
        raw("f-h2 c1",640,170,800,48,"协议积分&#160;&#160;<span class='f-tech big2'>"+safe(t(data,"balance"))+"</span>");
        block("hair",640,240,800,1);
        if(active==null)txt("f-h3 c3",640,330,760,40,orders.isEmpty()?"暂无上架商品":"从左侧选择一件商品");
        else{
            var it=active.getAsJsonObject("item");
            raw("rv f-h1 c1",640,266,780,60,"<span class='rvi'><b></b><span>"+safe(t(it,"name")+"   × "+t(it,"count"))+"</span></span>");
            txt("f-tech c3",640,340,760,22,t(it,"item")+"  ·  "+t(active,"seller"));
            txt("f-b c2 wrap top",640,382,760,120,t(it,"detail"));
            txt("f-label c3",640,560,340,20,"ASK  ·  挂牌价");txt("f-label c3",1040,560,340,20,"GUIDE  ·  系统参考价");
            txt("f-tech huge c1",640,590,380,64,t(active,"price"));
            txt("f-tech huge c2",1040,590,380,64,t(it,"value").equals("0")?"未定价":t(it,"value"));
            String op=yes(active,"mine")?"cancel":"buy";
            String text=op.equals("buy")?"购买并扣款":"撤单退回邮箱";
            String id=offer;
            if(!t(active,"blocked").isEmpty()&&op.equals("buy"))txt("f-s cn",640,860,780,40,t(active,"blocked")+"，请前往兼容服交易");
            else if(orderConfirm.equals(op+" "+id)){
                pair("decline",640,856,220,56,"Esc","取消","w",()->{orderConfirm="";paint();});
                pair("trade",872,856,300,56,"Enter","确认"+text,"y",()->trade(op,id));
            }else action("trade",640,852,400,64,text,"","",()->trade(op,id));
        }
        end();
        open("grp rl");
        sec(1520,128,"LIST ITEM","出售主手物品");
        var held=data.getAsJsonObject("held");
        if(held==null){txt("f-s c3 wrap top",1520,214,356,120,"请手持可交易物品。未开放的物品和内含物不能上架。");end();return;}
        txt("f-h3 c1",1520,214,360,32,t(held,"name")+" ×"+t(held,"count"));
        txt("f-s c3 wrap top",1520,256,356,100,t(held,"detail"));
        lim(1520,380,"参考价",t(held,"value").equals("0")?"未定价":t(held,"value")+"  协议积分");
        lim(1520,550,"整组售价","协议积分");
        String args=t(held,"item")+" "+t(held,"count");
        String proposed=t(held,"value");
        button("suggest",1520,679,350,48,"填入参考价","",()->{if(proposed.equals("0"))warn("尚未设定参考价");else doc.getElementById("price").setValue(proposed);});
        Runnable list=()->{
            String price=doc.getElementById("price").getValue().strip();
            if(!price.matches("[1-9][0-9]{0,7}")){warn("价格需为 1 至 99999999 的整数");return;}
            trade("list",price+" "+args);
        };
        if(orderConfirm.startsWith("list ")){
            pair("unlist",1520,852,136,64,"Esc","取消","w",()->{orderConfirm="";paint();});
            pair("list",1664,852,212,64,"Enter","确认上架","y",list);
        }else action("list",1520,852,356,64,"上架整组","","",list);
        end();
    }
    private boolean chat,confirm,direct,checkout;
    private String peer="",item="",itemName="";
    private int quantity=1,contactOffset;
    private long noteEnd;
    /** Notes from the server (receipts, refusals) read neutral; the client's own refusals and timeouts read as warnings. */
    private boolean alarm;
    void note(String text){show(text,false);}
    private void warn(String text){show(text,true);}
    private void show(String text,boolean warning){
        hint=text;alarm=warning;noteEnd=System.currentTimeMillis()+3800;sent=0;checkout=false;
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
        if(!name.matches("[A-Za-z0-9_]{1,16}")){warn("请输入完整玩家名");return;}
        checkout=false;peer="";doc.getElementById("draft").setValue("");ask("lookup",name);paint();
    }
    private void post(){
        var hand=minecraft.player.getMainHandItem();
        if(!checkout){
            if(hand.isEmpty()){warn("请手持可寄送物品");return;}
            quantity=Math.min(quantity,hand.getCount());
            item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(hand.getItem()).toString();
            itemName=hand.getHoverName().getString();checkout=true;paint();return;
        }
        String letter=doc.getElementById("draft").getValue().strip();
        if(letter.length()>90||letter.contains("§")){warn("寄件留言最多 90 字");return;}
        ask("prepare",peer+" "+item+" "+quantity+(letter.isEmpty()?"":" "+letter));
        checkout=false;hint="正在核对寄件…";alarm=false;paint();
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
        if(next.has("receipt")){hint=t(next,"receipt");alarm=false;noteEnd=System.currentTimeMillis()+3700;}
        if(direct&&next.has("contacts")&&!t(next,"peer").equals(peer)&&!peer.isEmpty())return;
        if(direct&&peer.isEmpty())peer=t(next,"peer");
        sent=0;
        if(data.equals(next)&&channel.equals(t(next,"channel"))&&hint.isEmpty())return;
        if(System.currentTimeMillis()>noteEnd)hint="";data=next;channel=t(next,"channel");focusParcel();paint();
    }
    void pulse(){
        if(sent!=0&&System.currentTimeMillis()-sent>4500){sent=0;hint="未收到回执，请同步核对";alarm=true;paint();}
        if(++ticks%(chat?40:80)==0&&sent==0)poll();
    }
    private void say(){
        var input=doc.getElementById("draft");String body=input.getValue().strip();
        if(body.isBlank()||body.startsWith("/")||body.length()>150||body.contains("§")){hint="仅可发送 1–150 字的普通消息";alarm=true;paint();return;}
        if(direct){if(peer.isEmpty()||!peer.equals(t(data,"peer"))||checkout)return;ask("whisper",peer+" "+body);}else ask("say",body);input.setValue("");scroll=0;
        // Until the relay answers (or 4.5 s pass, see pulse) the line reads as sending; the refreshed history clears it.
        hint="发送中…";alarm=false;noteEnd=0;paint();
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
    private void claim(){
        var o=current();
        if(o!=null&&available(o)&&t(o,"blocked").isEmpty()){ask("claim",selected);hint="正在领取附件…";alarm=false;noteEnd=0;paint();}
    }
    private void remove(){
        var o=current();if(o==null||available(o)||yes(o,"pending"))return;
        if(confirm)ask("delete",selected);confirm=!confirm;paint();
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==256){if(!orderConfirm.isEmpty()){orderConfirm="";paint();}else if(checkout){checkout=false;paint();}else if(confirm){confirm=false;paint();}else onClose();return true;}
        // Enter is the signal half of an open confirm pair, ahead of the text fields that would otherwise take it.
        if((key==257||key==335)&&market&&!orderConfirm.isEmpty()){var click=clicks.get(orderConfirm.startsWith("list ")?"list":"trade");if(click!=null)click.run();return true;}
        if((key==257||key==335)&&direct&&checkout){post();return true;}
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

    // ── markup: the class carries the look (comms.html), the rectangle the place on the 1920 × 1080 canvas ──
    private String rect(int x,int y,int w,int h){return "position:absolute;left:"+x+"px;top:"+y+"px;width:"+w+"px;height:"+h+"px;";}
    private void block(String cls,int x,int y,int w,int h){html.append("<div class='"+cls+"' style='"+rect(x,y,w,h)+"'></div>");}
    private void txt(String cls,int x,int y,int w,int h,String s){raw(cls,x,y,w,h,safe(s));}
    /** Text whose dynamic parts the caller has escaped (crumbs, key caps, counts). */
    private void raw(String cls,int x,int y,int w,int h,String inner){html.append("<div class='agText "+cls+"' style='"+rect(x,y,w,h)+"'>"+inner+"</div>");}
    private void image(int x,int y,int w,int h,String path,String cls){html.append("<img class='"+cls+"' src='"+path+"' style='"+rect(x,y,w,h)+"'>");}
    /** An interactive block: it is its own hover state (state grammar: colour only, 200 ms) and click target. */
    private void hotBlock(String id,String cls,int x,int y,int w,int h,Runnable task){hotRaw(id,cls,x,y,w,h,"",task);}
    private void hotRaw(String id,String cls,int x,int y,int w,int h,String inner,Runnable task){
        clicks.put(id,task);
        html.append("<div class='"+cls+" hot' id='live-"+id+"' style='"+rect(x,y,w,h)+"'>"+inner+"</div>");
    }
    private void open(String cls){html.append("<div class='"+cls+"'>");}
    private void end(){html.append("</div>");}
    private static String key(String k){return "<span class='key'>"+safe(k)+"</span>";}
    private static String safe(String raw){return raw.replace("&","&amp;").replace("'","&#39;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
    /** Neutral button: grey only with the signal bar that says "this goes somewhere" (design/README.md .btn .mk). Kind "on" is the
     *  current mode, drawn as paper without the bar. */
    private void button(String id,int x,int y,int w,int h,String s,String kind,Runnable fn){
        String inner=(kind.equals("on")?"":"<span class='mk'><i></i><b></b></span>")+"<span>"+safe(s)+"</span>";
        if(fn==null)raw("btn "+kind,x,y,w,h,inner);
        else hotRaw(id,"btn "+kind,x,y,w,h,inner,fn);
    }
    /** Tool button whose glyph is its label: sync, quantity steps. */
    private void icon(String id,int x,int y,int w,int h,String glyph,Runnable fn){hotRaw(id,"ibtn",x,y,w,h,glyph,fn);}
    /** Confirm pair from design/panels/overlays.html: paper "w" backs out, signal "y" confirms, alert "dg" confirms a deletion. */
    private void pair(String id,int x,int y,int w,int h,String keyCap,String s,String kind,Runnable fn){
        hotRaw(id,"pair "+kind,x,y,w,h,key(keyCap)+"<span>"+safe(s)+"</span>",fn);
    }
    /** Primary action: paper capsule with a round stamp; "dark" is the secondary capsule, "warn" a confirm step, "on" done. */
    private void action(String id,int x,int y,int w,int h,String s,String keyCap,String kind,Runnable fn){
        String inner=(keyCap.isEmpty()?"":key(keyCap))+"<span class='al'>"+safe(s)+"</span><i class='stamp'></i>";
        if(fn==null)raw("act "+kind,x,y,w,h,inner);else hotRaw(id,"act "+kind,x,y,w,h,inner,fn);
    }
    /** Section head: signal bar, English label above, Chinese title below. */
    private void sec(int x,int y,String en,String cn){
        block("sbar",x,y+2,4,46);
        txt("f-label c3",x+16,y,340,16,en);txt("f-h3 c1",x+16,y+20,340,30,cn);
    }
    /** Name / value row of a rail list, hairline above. */
    private void lim(int x,int y,String k,String v){
        block("hair",x,y,356,1);txt("f-s c3",x,y+1,170,42,k);txt("f-s c1 b r",x+170,y+1,186,42,v);
    }
    private void avatar(int x,int y,int d,String name,boolean me){
        String first=name.isEmpty()?"?":name.substring(0,Character.charCount(name.codePointAt(0)));
        raw("av"+(me?" me":"")+(d>=56?" lg":""),x,y,d,d,safe(first));
    }
    private String phase="",lastView="",lastFocus="",lastNewest="";
    private long phaseAt;
    private void paint(){
        if(doc==null)return;
        html.setLength(0);clicks.clear();
        boolean ready=data.has("mail");
        String view=(ready?"":"wait ")+(market?"market":direct?"direct":chat?"chat":"mail");
        String focus=market?offer:direct?peer:chat?channel:selected;
        long now=System.currentTimeMillis();
        String next=lastView.isEmpty()?"intro":!view.equals(lastView)?"swap":!focus.equals(lastFocus)?"pick":"";
        // Several paints in one action (mode, then focus) keep the motion the first one started.
        if(next.isEmpty()&&now-phaseAt<150)next=phase;
        if(!next.isEmpty()&&!next.equals(phase)||!next.isEmpty()&&now-phaseAt>=150)phaseAt=now;
        phase=next;lastView=view;lastFocus=focus;
        html.append("<div class='page ").append(phase).append("'>");
        txt("ghost",1060,770,900,240,market?"MARKET":direct?"DIRECT":chat?"RELAY":"INBOX");
        open("grp sh");
        hotRaw("back",
            "back",32,20,48,48,"<svg viewBox='0 0 20 20' fill='none'><path d='M12.5 3.5L6 10L12.5 16.5' stroke='#fafafa' stroke-width='2'></path></svg>",this::onClose);
        txt("f-h2 c1",100,22,90,44,"通讯");
        raw("crumb",186,36,360,18,"<span class='sl'>//</span><span>TERMINAL /&#160;<b>COMMS</b></span>");
        String node=t(data,"node");
        boolean waiting=sent!=0;
        raw("net",1300,32,240,24,"<i class='"+(!ready?"warn":waiting?"busy":"ok")+"'></i>"+(!ready?"CONNECTING":waiting?"SYNCING":"ONLINE")
            +"<b>"+safe(node.equals("LOCAL")?"LOCAL":node.toUpperCase(Locale.ROOT))+"</b>");
        if(ready&&data.has("contacts"))button("market",1640,21,176,46,"跨服市场",market?"on":"",this::enterMarket);
        icon("refresh",1832,20,48,48,"<svg viewBox='0 0 24 24' fill='none'><path d='M19 9 A7.5 7.5 0 0 0 5.2 8.5 M5 15 A7.5 7.5 0 0 0 18.8 15.5' stroke='#fafafa' stroke-width='1.6'></path><path d='M19.5 4.5 V9.5 H14.5 M4.5 19.5 V14.5 H9.5' stroke='#fafafa' stroke-width='1.6'></path></svg>",this::poll);
        block("hair top",32,87,1856,1);
        end();
        doc.getElementById("recipient").setInlineStyleProperty("display",direct&&ready?"flex":"none");
        doc.getElementById("draft").setAttribute("placeholder",direct?"私信或包裹留言":"输入频道消息…");
        doc.getElementById("price").setInlineStyleProperty("display",market&&data.has("held")?"flex":"none");
        doc.getElementById("draft").setInlineStyleProperty("display",!market&&chat&&ready&&(!direct||!peer.isEmpty())?"flex":"none");
        if(!ready){
            open("grp dt");
            raw("meta",640,330,800,22,"<span class='reg'><i></i><i></i><i></i></span><span class='crumb'><span class='sl'>//</span>COMMS <b>OFFLINE</b></span>");
            txt("f-h2 c1",640,366,880,48,"通讯服务未开放或正在连接");
            txt("f-b c2 wrap top",640,426,760,96,"邮件、频道与私信由当前服务器的通讯组件提供。连接后自动载入；也可点右上「同步」重新查询。");
            end();
        }else{
            open("grp sd");
            int x=32;
            x=tab("mail",x,"Q","邮件",String.valueOf(unread(data)),!chat,()->mode(false));
            x=tab("chat",x,"E","频道","",chat&&!direct&&!market,()->{mode(true);poll();});
            if(data.has("contacts"))tab("direct",x,"P","私信",t(data,"unreadDM"),direct,this::personal);
            end();
            block("vhair",598,112,1,870);block("vhair",1480,112,1,870);
            if(market)exchange();else if(chat)conversation();else mailbox();
        }
        open("grp ft");
        block("hair",32,1022,1856,1);
        raw("foot",32,1023,1120,57,!ready?key("Esc")+"返回终端":chat?key("Esc")+"返回"+key("Ctrl")+key("Q")+"邮件"+key("Enter")+"发送"+key("滚轮")+"回看历史"
            :key("Esc")+"返回"+key("↑")+key("↓")+"阅读"+key("Enter")+"领取"+key("A")+"全部领取"+key("Del")+"删除"+key("E")+"频道"+(data.has("contacts")?key("P")+"私信":""));
        if(hint.isEmpty())raw("sys r",1160,1023,728,57,"NODE&#160;<b>"+safe(node.toUpperCase(Locale.ROOT))+"</b>&#160;&#160;·&#160;&#160;MAIL&#160;<b>"+(ready?data.getAsJsonArray("mail").size():0)+"</b>&#160;&#160;·&#160;&#160;UNREAD&#160;<b>"+unread(data)+"</b>");
        else raw("note r"+(alarm?" warn":""),1160,1023,728,57,"<i></i>"+safe(hint));
        end();
        html.append("</div>");
        doc.getElementById("liveRoot").setInnerHTML(html.toString().replace((char)39,(char)34));
        clicks.forEach((k,v)->doc.getElementById("live-"+k).addEventListener("click",e->{e.stopPropagation();if(minecraft.screen==this)v.run();}));
        doc.markDirty(7);
    }
    /** View tab: key cap, label, count; the current view is the signal fill. Returns the next tab's left edge. */
    private int tab(String id,int x,String keyCap,String label,String count,boolean on,Runnable fn){
        int w=keyCap.length()*12+label.length()*17+(count.isEmpty()?0:count.length()*9+10)+60;
        hotRaw(id,"tab"+(on?" on":""),x,112,w,48,key(keyCap)+"<span>"+safe(label)+"</span>"+(count.isEmpty()?"":"<span class='n'>"+safe(count)+"</span>"),fn);
        return x+w+4;
    }
    private void mailbox(){
        List<String> groups=new ArrayList<>();groups.add("");int pending=0;
        for(var el:data.getAsJsonArray("mail")){
            var o=el.getAsJsonObject();String group=t(o,"group");if(!groups.contains(group))groups.add(group);if(available(o))pending++;
        }
        if(!groups.contains(filter))filter="";
        open("grp sd");
        int w=528/groups.size();
        for(int i=0;i<groups.size();i++){
            String g=groups.get(i);
            hotRaw("filter"+i,"chip"+(filter.equals(g)?" on":""),32+i*w,176,w-8,36,safe(i==0?"全部":g),()->{focusDelivery=false;filter=g;offset=0;paint();});
        }
        var list=rows();var active=current();offset=Math.min(offset,Math.max(0,list.size()-7));
        for(int i=offset;i<Math.min(offset+7,list.size());i++){
            var o=list.get(i);boolean on=t(o,"id").equals(selected);int y=236+94*(i-offset);
            boolean fresh=!yes(o,"read")&&!yes(o,"expired");
            open("rw d"+(3+i-offset));
            hotBlock("row"+i,"crow"+(on?" on":""),32,y,528,86,()->choose(o));
            block("ic"+(on?" on":""),48,y+21,44,44);
            image(58,y+31,24,24,yes(o,"expired")?"comm-2.png":available(o)?"comm-1.png":"comm-0.png","icon");
            txt("f-t "+(on?"ci":fresh?"c1":"c2"),108,y+14,330,26,t(o,"title"));
            txt("f-xs "+(on?"ci2":"c3"),108,y+48,330,22,t(o,"sender")+"  ·  "+t(o,"date"));
            txt("f-xs r "+(on?"ci2":yes(o,"expired")?"c3":available(o)?"c2":"c3"),440,y+48,104,22,
                yes(o,"expired")?"已过期":yes(o,"claimed")?"已领取":yes(o,"pending")?"发放中":available(o)?"附件 "+o.getAsJsonArray("items").size():"无附件");
            if(fresh)raw("ub",502,y,58,20,"NEW");
            end();
        }
        if(list.isEmpty())txt("f-s c3",32,252,528,40,filter.isEmpty()?"邮箱是空的 · 新邮件会在这里出现":"这个分组没有邮件");
        raw("lfoot",32,944,528,24,"<span>共&#160;<b>"+list.size()+"</b>&#160;封</span><span>未读&#160;<b>"+unread(data)+"</b></span><span>附件待领&#160;<b>"+pending+"</b></span>");
        end();
        open("grp rl");
        sec(1520,128,"MAILBOX","邮箱");
        raw("capn",1520,200,356,52,"<span class='big'>"+data.getAsJsonArray("mail").size()+"</span><span class='f-tech c3'>&#160;封</span>");
        String[][] notes={{"领取范围","当前角色"},{"发放位置","当前服务器"},{"背包已满","附件保留原处"},{"到期后","不可领取附件"}};
        for(int i=0;i<notes.length;i++)lim(1520,270+i*44,notes[i][0],notes[i][1]);
        if(pending>0)action("all",1520,895,360,64,"一键领取（"+pending+" 封）","A","dark",()->ask("all",""));
        end();
        if(active==null){
            open("grp dt");
            raw("meta",640,128,800,22,"<span class='reg'><i></i><i></i><i></i></span><span class='crumb'><span class='sl'>//</span>MAIL <b>EMPTY</b></span>");
            txt("f-h1 c1",640,170,800,60,"暂无邮件");
            txt("f-b c2 wrap top",640,246,760,64,"赛季补给、跨服包裹和市场成交都会投递到这里。");
            end();return;
        }
        var o=active;
        open("grp dt");
        boolean fresh=!yes(o,"read")&&!yes(o,"expired");
        raw("meta",640,128,800,22,"<span class='reg'><i></i><i></i><i></i></span><span class='crumb'><span class='sl'>//</span>MAIL · <b>"+safe(t(o,"group"))+"</b></span>"
            +(fresh?"<span class='tag new'>NEW</span>":yes(o,"expired")?"<span class='tag line'>已过期</span>":""));
        txt("f-label c2",640,168,800,20,t(o,"subtitle"));
        raw("rv f-h1 c1",640,194,800,62,"<span class='rvi'><b></b><span>"+safe(t(o,"title"))+"</span></span>");
        raw("av paper",640,280,44,44,"<img src='comm-3.png' style='width:26px;height:26px'>");
        txt("f-t c1",698,280,520,24,t(o,"sender"));
        txt("f-xs c3",698,306,520,20,"发给 你"+(t(o,"source").isEmpty()?"":"  ·  来源 "+t(o,"source").toUpperCase(Locale.ROOT)));
        txt("f-tech c2 r",1180,288,260,22,t(o,"date"));
        block("hair",640,342,800,1);
        txt("f-b c2 wrap top",640,362,760,224,t(o,"body"));
        String cover=t(o,"art");
        if(Set.of("gloam.jpg","cinnabar.jpg","verdigris.jpg").contains(cover))cover=cover.replace(".jpg",".png");
        if(!cover.isEmpty())image(1520,470,360,200,asset(cover,"gloam.png"),"cover");
        var items=o.getAsJsonArray("items");
        if(!items.isEmpty()){
            raw("ah",640,604,800,24,"<span class='crumb'><span class='sl'>//</span>ATTACHMENTS</span><span class='f-h3 c1'>附件</span><span class='f-tech c3'>"+items.size()+" 件</span>");
            int i=0;for(var el:items){
                var v=el.getAsJsonObject();int x=640+i++*124;
                block("cell"+(yes(o,"claimed")?" got":""),x,644,112,132);
                image(x+24,656,64,64,asset(t(v,"icon"),"event-icon-2.png"),"art");
                block("rar",x,706,112,40);
                raw("q",x,745,112,31,"×"+safe(t(v,"count")));
                txt("f-xs c2 m",x-6,784,124,20,t(v,"name"));
            }
            if(items.size()==1)txt("f-xs c3",780,700,560,40,t(items.get(0).getAsJsonObject(),"detail"));
        }
        String date=o.has("expires")?java.time.Instant.ofEpochSecond(o.get("expires").getAsLong()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString():"长期有效";
        long days=o.has("expires")?Math.max(0,(o.get("expires").getAsLong()-System.currentTimeMillis()/1000)/86400):-1;
        raw("due",640,932,520,28,"<span class='kv'><span class='k'>有效期</span><span class='v'>"+safe(date)+"</span></span>"
            +(days<0||yes(o,"expired")?"":"<span class='timer"+(days<=1?" crit":days<=7?" warn":"")+"'><i></i>"+days+" 天</span>"));
        if(yes(o,"claimed"))action("claimed",1190,904,250,64,"已领取","","on",null);
        if(available(o)&&!t(o,"blocked").isEmpty())txt("f-s cn wrap",900,904,540,56,t(o,"blocked")+" · 来源 "+t(o,"source"));
        else if(available(o))action("claim",1190,904,250,64,"领取附件","Enter","",this::claim);
        else if(yes(o,"pending"))txt("f-s c2 r",1140,918,300,36,"原服发放处理中");
        else if(!yes(o,"claimed")&&confirm){
            pair("keep",1000,908,212,56,"Esc","取消","w",()->{confirm=false;paint();});
            pair("delete",1228,908,212,56,"Del","确认删除","dg",this::remove);
        }else if(!yes(o,"claimed"))button("delete",1228,908,212,56,"删除邮件","",this::remove);
        if(fresh&&!confirm)button("seen",976,908,190,56,"标为已读","",()->choose(o));
        end();
    }
    private JsonArray messages(){
        if(!direct)return data.getAsJsonArray("chat");
        return data.has("private")&&peer.equals(t(data,"peer"))?data.getAsJsonArray("private"):new JsonArray();
    }
    private void peers(){
        open("grp sd");
        button("lookup",448,190,112,48,"查找","",this::lookup);
        var list=data.getAsJsonArray("contacts");
        for(int j=contactOffset;j<Math.min(contactOffset+7,list.size());j++){
            var o=list.get(j).getAsJsonObject();String id=t(o,"id");boolean on=id.equals(peer);int y=264+(j-contactOffset)*94;
            open("rw d"+(3+j-contactOffset));
            hotBlock("peer"+j,"crow"+(on?" on":""),32,y,528,86,()->selectPeer(id));
            avatar(48,y+21,44,t(o,"name"),false);
            txt("f-t "+(on?"ci":"c1"),108,y+14,330,26,t(o,"name"));
            txt("f-tech "+(on?"ci2":"c3"),108,y+48,330,22,t(o,"node").toUpperCase(Locale.ROOT));
            if(!t(o,"unread").equals("0"))raw("ub",502,y,58,20,safe(t(o,"unread")));
            end();
        }
        if(list.isEmpty())txt("f-s c3",32,264,528,40,"还没有私信联系人 · 输入完整玩家名查找");
        end();
        if(peer.isEmpty()||!peer.equals(t(data,"peer"))){
            open("grp dt");txt("f-h2 c1",640,128,800,48,"请选择联系人");
            txt("f-b c2",640,186,760,32,"私信与包裹只发给同一赛季里登记过的玩家。");end();return;
        }
        open("grp dt");
        raw("meta",640,128,800,22,"<span class='reg'><i></i><i></i><i></i></span><span class='crumb'><span class='sl'>//</span>DIRECT <b>"+safe(t(data,"peerNode").toUpperCase(Locale.ROOT))+"</b></span>");
        raw("rv f-h2 c1",640,164,800,48,"<span class='rvi'><b></b><span>"+safe(t(data,"peerName"))+"</span></span>");
        block("hair",640,222,800,1);
        end();
        open("grp rl");
        sec(1520,128,"PERSONAL DELIVERY","跨服寄件");
        lim(1520,196,"收件人",t(data,"peerName"));
        var held=minecraft.player.getMainHandItem();
        txt("f-h3 c1",1520,260,360,32,checkout?itemName:held.isEmpty()?"主手为空":held.getHoverName().getString());
        txt("f-tech c3",1520,298,360,22,"主手  × "+held.getCount()+"  ·  生存模式");
        if(!held.isEmpty()&&!checkout){
            quantity=Math.clamp(quantity,1,held.getCount());
            icon("less",1520,344,56,48,"−",()->{quantity=Math.max(1,quantity-1);paint();});
            txt("f-tech big m c1",1584,344,104,48,"× "+quantity);
            icon("more",1696,344,56,48,"+",()->{quantity=Math.min(held.getCount(),quantity+1);paint();});
            button("max",1764,344,112,48,"全部","",()->{quantity=held.getCount();paint();});
        }
        if(checkout){
            raw("confirm",1520,344,356,48,"<i></i>确认寄出&#160;&#160;<span class='f-tech'>× "+quantity+"</span>");
        }
        txt("f-s c3 wrap top",1520,420,356,140,"物品与容器内容均须通过白名单。输入框内的文字将作为包裹留言，最多 90 字。");
        if(checkout){
            pair("cancelPost",1520,904,136,64,"Esc","取消","w",()->{checkout=false;paint();});
            pair("post",1664,904,212,64,"Enter","确认寄出","y",this::post);
        }else if(!held.isEmpty())action("post",1520,904,356,64,"寄送主手物品","","",this::post);
        end();
    }
    private void conversation(){
        if(direct){
            peers();if(peer.isEmpty()||!peer.equals(t(data,"peer")))return;
        }else{
            var names=data.getAsJsonObject("channels");int i=0;
            open("grp sd");
            raw("f-label c3",32,184,528,20,"<span class='sl'>//</span>CHANNELS&#160;&#160;频道");
            for(String key:names.keySet()){
                int y=236+i*94;boolean on=key.equals(channel);i++;
                open("rw d"+(2+i));
                hotBlock("ch"+i,"crow"+(on?" on":""),32,y,528,86,()->{channel=key;scroll=0;ask("sync","");});
                raw("ic"+(on?" on":""),48,y+21,44,44,"#");
                txt("f-t "+(on?"ci":"c1"),108,y+14,420,26,t(names,key));
                txt("f-tech "+(on?"ci2":"c3"),108,y+48,420,22,key.toUpperCase(Locale.ROOT)+"  ·  SEASON RELAY");
                end();
            }
            end();
            open("grp dt");
            raw("meta",640,128,800,22,"<span class='reg'><i></i><i></i><i></i></span><span class='crumb'><span class='sl'>//</span>CHANNEL <b>"+safe(channel.toUpperCase(Locale.ROOT))+"</b> · CROSS-SERVER</span>");
            raw("rv f-h2 c1",640,160,800,48,"<span class='rvi'><b></b><span>#&#160;"+safe(t(names,channel))+"</span></span>");
            raw("chead",640,212,800,22,"<i></i>经赛季中枢转发 · 显示最近 24 条");
            block("hair",640,246,800,1);
            end();
        }
        var history=messages();int y=870;scroll=Math.min(scroll,Math.max(0,history.size()-1));
        // A line that arrived since the last paint of this same thread rises in once.
        String newest=history.isEmpty()?"":lastView+lastFocus+history.get(history.size()-1).toString();
        boolean arrived=phase.isEmpty()&&!newest.equals(lastNewest)&&lastNewest.startsWith(lastView+lastFocus);
        lastNewest=newest;
        open("grp st");
        if(history.isEmpty())txt("f-b c3",640,300,760,32,direct?"还没有私信 · 在下方输入第一条":"暂无消息 · 界面显示最近 24 条");
        var people=new LinkedHashSet<String>();
        for(int j=history.size()-1;j>=0;j--)people.add(t(history.get(j).getAsJsonObject(),"name"));
        int shown=0;
        for(int j=history.size()-1-scroll;j>=0;j--){
            var o=history.get(j).getAsJsonObject();boolean mine=yes(o,"own");String body=t(o,"body");
            // 17 px CJK runs about 17 px a glyph; bubbles wrap at 540 px (29 glyphs) like design/panels/comms.html.
            int lines=Math.max(1,(body.length()+28)/29), h=22+27*lines;y-=h+46;if(y<(direct?236:262))break;
            int width=Math.clamp(34+body.length()*17,96,540),x=mine?1386-width:694;
            String time=java.time.Instant.ofEpochSecond(o.get("stamp").getAsLong()).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0).toString();
            String who=direct?(mine?"我":t(data,"peerName")):t(o,"name");
            open("msg"+(shown<3?" m"+shown:"")+(shown==0&&scroll==0&&arrived?" new":""));
            avatar(mine?1400:640,y,40,who,mine);
            raw("who"+(mine?" r":""),694,y,692,20,"<b>"+safe(who)+"</b>"+(direct?"":"<span class='srv'>"+safe(t(o,"node").toUpperCase(Locale.ROOT))+"</span>")+"<span class='tm'>"+safe(time)+"</span>");
            txt("bub wrap"+(mine?" me":""),x,y+26,width,h,body);
            end();shown++;
        }
        end();
        if(!checkout)action("send",1316,907,124,62,"发送","","",this::say);
        if(direct)return;
        open("grp rl");
        sec(1520,128,"RECENT SPEAKERS","近期发言  "+people.size());
        int k=0;for(String name:people){if(k>=10)break;avatar(1520+(k%5)*70,204+(k/5)*70,56,name,false);k++;}
        sec(1520,370,"LIMITS","频道限制");
        lim(1520,438,"单条消息","普通文本 · 最多 150 字");
        lim(1520,482,"历史","最近 24 条 · 滚轮回看");
        lim(1520,526,"以 / 开头","不会发送");
        lim(1520,570,"跨服转发","经赛季中枢");
        end();
    }
}
