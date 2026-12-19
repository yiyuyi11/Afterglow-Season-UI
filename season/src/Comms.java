package dev.afterglow.season;

import com.google.gson.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Supplier;

final class Comms {
    static final Map<String,JsonObject> letters=new LinkedHashMap<>();
    static final Map<String,String> channels=new LinkedHashMap<>();
    static final Map<String,JsonArray> local=new HashMap<>();
    static final Map<UUID,Long> next=new HashMap<>();
    static int generation,enchantRate=12;
    static final Map<String,JsonObject> allowed=new HashMap<>();
    static final Map<UUID,String> preparing=new HashMap<>();
    static final Map<UUID,Long> retryAfter=new HashMap<>();
    static void notifyPlayer(ServerPlayer p,String note){
        var msg=new JsonObject();msg.addProperty("op","postNote");msg.addProperty("note",note);send(p,msg);
    }
    static boolean matches(ServerPlayer p,String id,int count){
        var hand=p.getMainHandItem();
        return !p.isCreative()&&!p.isSpectator()&&!hand.isEmpty()&&count>0&&hand.getCount()>=count&&
            allowed.containsKey(id)&&BuiltInRegistries.ITEM.getKey(hand.getItem()).toString().equals(id);
    }
    static String outgoing(CompoundTag tag){
        return tag.contains("outgoing",7)?new String(tag.getByteArray("outgoing"),java.nio.charset.StandardCharsets.UTF_8):tag.getString("outgoing");
    }
    static void resume(ServerPlayer p,Season.Bridge b){
        var tag=state(p);
        if(!tag.contains("outgoing")||System.nanoTime()<retryAfter.getOrDefault(p.getUUID(),Long.MIN_VALUE))return;
        var msg=JsonParser.parseString(outgoing(tag)).getAsJsonObject();
        if(!b.season.equals(str(msg,"season"))||!b.node.equals(str(msg,"origin")))return;
        retryAfter.put(p.getUUID(),System.nanoTime()+5_000_000_000L);
        b.submit(msg,false);
    }
    static void debit(ServerPlayer p,Season.Bridge b,JsonObject m){
        var item=m.getAsJsonObject("item");int n=item.get("count").getAsInt();
        if(!preparing.remove(p.getUUID(),str(m,"tx")))return;
        var tag=state(p);
        if(tag.contains("outgoing")||!matches(p,str(item,"item"),n)){notifyPlayer(p,"主手物品改变或有待确认寄件，已取消");return;}
        try{
            if(!ItemStack.matches(p.getMainHandItem().copyWithCount(n),Cargo.restore(p,item)))throw new IllegalArgumentException();
        }catch(Exception ex){notifyPlayer(p,"寄件物品数据有变，未扣除");return;}
        m.remove("ids");m.addProperty("origin",b.node);m.addProperty("action","commit");
        p.getMainHandItem().shrink(n);p.getInventory().setChanged();
        tag.putByteArray("outgoing",m.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));p.server.getPlayerList().saveAll();
        retryAfter.remove(p.getUUID());resume(p,b);
    }

    static void clear(){generation++;allowed.clear();preparing.clear();retryAfter.clear();letters.clear();channels.clear();local.clear();next.clear();}
    static String str(JsonObject o,String k){return o.has(k)?o.get(k).getAsString():"";}
    static String id(JsonObject o){
        String key=str(o,"id");
        if(!key.matches("[a-z0-9_-]{1,40}"))throw new IllegalArgumentException("id");
        return key;
    }
    static long now(){return System.currentTimeMillis()/1000;}
    static ItemStack stack(JsonObject o){
        int n=o.get("count").getAsBigDecimal().intValueExact();
        var a=new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(str(o,"item"))).orElseThrow(),n);
        if(a.isEmpty()||n>a.getMaxStackSize()||n>64)throw new IllegalArgumentException("stack");
        return a;
    }
    static void load(net.minecraft.server.MinecraftServer server){
            clear();
            var f=server.getResourceManager().getResource(ResourceLocation.parse("afterglow:season/comms.json"));
            if(f.isPresent())try(var reader=f.get().openAsReader()){
                var c=JsonParser.parseReader(reader).getAsJsonObject();
                if(c.toString().length()>16200)throw new IllegalArgumentException("size");
                enchantRate=c.has("enchantRate")?Math.clamp(c.get("enchantRate").getAsInt(),0,100000):12;
                if(c.has("postage"))for(var el:c.getAsJsonArray("postage")){
                    var def=el.getAsJsonObject();String id=str(def,"item");
                    if(!BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)))continue;
                    if(str(def,"name").isBlank()||str(def,"name").length()>16||str(def,"icon").length()>128)throw new IllegalArgumentException("postage");
                    allowed.put(id,def);
                }
                for(var el:c.getAsJsonArray("channels")){
                    var o=el.getAsJsonObject();
                    if(str(o,"name").isBlank()||str(o,"name").length()>20||channels.put(id(o),str(o,"name"))!=null||channels.size()>6)throw new IllegalArgumentException("channel");
                }
                if(channels.isEmpty())throw new IllegalArgumentException("channels");
                var groups=new HashSet<String>();
                for(var el:c.getAsJsonArray("mail")){
                    var o=el.getAsJsonObject();
                    if(id(o).startsWith("mkt_")||id(o).startsWith("pkg_")||letters.put(id(o),o)!=null||letters.size()>32)throw new IllegalArgumentException("mail id");
                    groups.add(str(o,"group"));
                    if(groups.size()>4||str(o,"body").length()>180||str(o,"title").length()>17)throw new IllegalArgumentException("mail layout");
                    for(String k:List.of("title","sender","body"))if(str(o,k).isBlank())throw new IllegalArgumentException(k);
                    for(String k:List.of("art","subtitle","group","date"))str(o,k);
                    for(String k:List.of("start","expires"))if(o.has(k))o.get(k).getAsLong();
                    if(o.has("to"))for(var uid:o.getAsJsonArray("to"))UUID.fromString(uid.getAsString());
                    var items=o.getAsJsonArray("items");
                    if(items.size()>5)throw new IllegalArgumentException("attachments");
                    for(var v:items){var it=v.getAsJsonObject();stack(it);str(it,"icon");if(str(it,"name").isBlank())throw new IllegalArgumentException("name");}
                }
            }catch(Exception ex){clear();com.mojang.logging.LogUtils.getLogger().error("Invalid season/comms.json",ex);}
    }
    static void sync(OnDatapackSyncEvent e,Season.Bridge b){
        var p=e.getPlayer();
        if(p==null||generation==0||channels.isEmpty()){
            load(e.getPlayerList().getServer());
        }
        if(p!=null)request(p,b,"sync");else for(var player:e.getPlayerList().getPlayers())request(player,b,"sync");
    }
    static void commands(RegisterCommandsEvent e,Supplier<Season.Bridge> bridge){
        e.getDispatcher().register(Commands.literal("agmail")
            .executes(c->request(c.getSource().getPlayerOrException(),bridge.get(),"sync"))
            .then(Commands.argument("op",StringArgumentType.greedyString()).executes(c->request(c.getSource().getPlayerOrException(),bridge.get(),StringArgumentType.getString(c,"op")))));
    }
    static boolean expired(JsonObject o){return o.has("expires")&&o.get("expires").getAsLong()<=now();}
    static boolean eligible(JsonObject o,ServerPlayer p){
        return (!o.has("start")||o.get("start").getAsLong()<=now())&&(!o.has("to")||o.getAsJsonArray("to").contains(new JsonPrimitive(p.getUUID().toString())));
    }
    static boolean can(JsonObject o){return !expired(o)&&!o.getAsJsonArray("items").isEmpty();}
    static CompoundTag state(ServerPlayer p){
        var r=p.getPersistentData();
        if(!r.contains(Player.PERSISTED_NBT_TAG))r.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        var t=r.getCompound(Player.PERSISTED_NBT_TAG);
        if(!t.contains("ag_mail"))t.put("ag_mail",new CompoundTag());
        return t.getCompound("ag_mail");
    }
    static int request(ServerPlayer p,Season.Bridge b,String command){
        if(channels.isEmpty()){
            var empty=new JsonObject();empty.addProperty("op","comms");send(p,empty);return 0;
        }
        if(b==null&&p.server.isDedicatedServer()&&java.nio.file.Files.exists(java.nio.file.Path.of("config/season-node.json")))return 0;
        String[] parts=command.split(" ",3);
        String action=parts[0],ch=parts.length>1?parts[1]:channels.keySet().iterator().next(),arg=parts.length>2?parts[2]:"";
        boolean listing=action.equals("list");
        boolean personal=Set.of("lookup","thread","whisper","prepare","list","buy","cancel","market","atlas").contains(action);
        if(!channels.containsKey(ch)||(!personal&&!Set.of("sync","claim","all","read","delete","say").contains(action)))return 0;
        if(personal&&b==null)return 0;
        if(b!=null)resume(p,b);
        if(action.equals("say")&&(arg.isBlank()||arg.length()>150||arg.startsWith("/")||arg.contains("§")))return 0;
        long tick=p.serverLevel().getGameTime();
        if(action.equals("sync")||action.equals("atlas")){
            if(tick<next.getOrDefault(p.getUUID(),0L))return 0;
            next.put(p.getUUID(),tick+2);
        }
        var m=b==null?new JsonObject():b.message(p,"comms");
        var ids=new JsonObject();
        letters.forEach((k,o)->{if(eligible(o,p))ids.addProperty(k,can(o));});
        m.addProperty("cargo",2);m.add("ids",ids);m.addProperty("action",action);m.addProperty("generation",generation);
        m.addProperty("channel",ch);m.addProperty("id",action.equals("say")?"":arg);
        if(action.equals("say"))m.addProperty("text",arg);
        if(personal){
            String[] args=arg.split(" ",4);
            m.addProperty("id","");
            if(action.equals("buy")||action.equals("cancel")){
                if(!arg.matches("[a-f0-9]{32}"))return 0;
                m.addProperty("order",arg);
            }else if(listing){
                if(args.length!=3||!args[0].matches("[1-9][0-9]{0,7}"))return 0;
                m.addProperty("action","prepare");m.addProperty("price",Integer.parseInt(args[0]));
            }else if(!action.equals("market"))m.addProperty("peer",args[0]);
            if(action.equals("whisper")){
                if(args.length<2||arg.length()>187)return 0;
                m.addProperty("text",arg.substring(args[0].length()+1));
            }
            if(action.equals("prepare")||listing){
                if(args.length<3||!args[2].matches("[1-9][0-9]?"))return 0;
                int n=Integer.parseInt(args[2]);
                if(state(p).contains("outgoing")||!matches(p,args[1],n)){
                    notifyPlayer(p,"请检查生存模式、主手物品、数量和寄件白名单");return 0;
                }
                String body=args.length>3?args[3]:"请查收物品";
                if(body.length()>90)return 0;
                try{m.add("item",Cargo.pack(p,p.getMainHandItem().copyWithCount(n)));}
                catch(Exception ex){notifyPlayer(p,"附件或内含物未获许可、数据过大或无法完整保存");return 0;}
                m.addProperty("text",body);
                preparing.put(p.getUUID(),str(m,"tx"));
            }
        }
        if(b!=null){b.submit(m,false);return 1;}
        var s=state(p);var r=new JsonObject();var states=new JsonObject();
        for(String key:ids.keySet()){
            var o=letters.get(key);
            if(s.getBoolean("del_"+key))continue;
            if(key.equals(arg)&&!action.equals("say")||action.equals("all")){
                if(action.equals("read"))s.putBoolean("read_"+key,true);
                if(action.equals("delete")&&(!can(o)||s.getBoolean("got_"+key))){s.putBoolean("del_"+key,true);continue;}
                if((action.equals("claim")||action.equals("all"))&&can(o)&&!s.getBoolean("got_"+key)){
                    if(deliver(p,o))s.putBoolean("got_"+key,true);s.putBoolean("read_"+key,true);
                }
            }
            var flag=new JsonObject();flag.addProperty("read",s.getBoolean("read_"+key));flag.addProperty("owner",s.getBoolean("got_"+key)?"done":"");states.add(key,flag);
        }
        var history=local.computeIfAbsent(ch,k->new JsonArray());
        if(action.equals("say")){
            var line=new JsonObject();line.addProperty("name",p.getGameProfile().getName());line.addProperty("body",arg);line.addProperty("node","LOCAL");line.addProperty("stamp",now());line.addProperty("uid",p.getUUID().toString());history.add(line);
            if(history.size()>24)history.remove(0);
        }
        var copy=history.deepCopy();
        for(var el:copy)el.getAsJsonObject().addProperty("own",str(el.getAsJsonObject(),"uid").equals(p.getUUID().toString()));
        r.add("chat",copy);r.add("states",states);reply(p,null,m,r);return 1;
    }
    static boolean deliver(ServerPlayer p,JsonObject o){
        var slots=p.getInventory().items;
        var copy=new net.minecraft.world.SimpleContainer(slots.size());
        for(int i=0;i<slots.size();i++)copy.setItem(i,slots.get(i).copy());
        for(var v:o.getAsJsonArray("items")){
            var item=v.getAsJsonObject();ItemStack actual;
            try{actual=item.has("nbt")?Cargo.restore(p,item):stack(item);}
            catch(Exception ex){notifyPlayer(p,"数据不兼容，物品已保留在邮箱");return false;}
            if(!copy.addItem(actual).isEmpty()){
                p.displayClientMessage(net.minecraft.network.chat.Component.literal("背包空间不足，附件仍在邮箱中"),true);return false;
            }
        }
        for(int i=0;i<slots.size();i++)if(!ItemStack.matches(slots.get(i),copy.getItem(i)))slots.set(i,copy.getItem(i));
        p.getInventory().setChanged();
        return true;
    }
    static void reply(ServerPlayer p,Season.Bridge b,JsonObject m,JsonObject r){
        if(r.has("error")){notifyPlayer(p,str(r,"error"));return;}
        if(r.has("posted")){
            var tag=state(p);
            if(tag.contains("outgoing")&&str(JsonParser.parseString(outgoing(tag)).getAsJsonObject(),"tx").equals(str(m,"tx"))){
                tag.remove("outgoing");retryAfter.remove(p.getUUID());notifyPlayer(p,m.has("price")?"上架成功 · 物品已托管":"寄件成功 · 已送达对方邮箱");
            }
            return;
        }
        if(str(m,"action").equals("ack"))return;
        if(m.get("generation").getAsInt()!=generation)return;
        if(r.has("inspect")){
            var checked=new JsonArray();
            for(var e:r.getAsJsonObject("inspect").entrySet()){
                var item=e.getValue().getAsJsonObject();
                try{
                    if(item.has("nbt"))Cargo.restore(p,item);
                    else if(Cargo.reason(item).isEmpty())stack(item);
                    else throw new IllegalArgumentException();
                    checked.add(e.getKey());
                }catch(Exception ex){notifyPlayer(p,"当前环境不兼容，未扣款或领取，请换服");}
            }
            m.add("checked",checked);b.submit(m,false);return;
        }
        if(r.has("quotes")){
            for(var v:r.getAsJsonArray("quotes")){
                var it=v.getAsJsonObject();it.addProperty("blocked",Cargo.reason(it));it.remove("requires");
            }
            r.addProperty("op","quotes");send(p,r);return;
        }
        if(r.has("prepared")){
            if(!"2".equals(str(r,"cargo"))){
                preparing.remove(p.getUUID(),str(m,"tx"));
                notifyPlayer(p,"中枢不支持完整物品数据，未扣除");
                return;
            }
            debit(p,b,m);return;
        }
        var incoming=new LinkedHashMap<String,JsonObject>();
        if(r.has("parcels")){
            for(var el:r.remove("parcels").getAsJsonArray()){
                var letter=el.getAsJsonObject();
                incoming.put(str(letter,"id"),letter);
            }
        }
        incoming.putAll(letters);
        if(r.has("orders")){
            for(var entry:r.getAsJsonArray("orders")){
                var row=entry.getAsJsonObject();
                row.addProperty("blocked",Cargo.reason(row.getAsJsonObject("item")));
                row.getAsJsonObject("item").remove("requires");
            }
            try{r.add("held",Cargo.summary(p.getMainHandItem()));}catch(RuntimeException ignored){}
        }
        var list=new JsonArray();var flags=r.getAsJsonObject("states");
        var acks=new ArrayList<JsonObject>();boolean dirty=false;
        for(var entry:incoming.entrySet()){
            String key=entry.getKey();if(!flags.has(key))continue;
            var flag=flags.getAsJsonObject(key);var o=entry.getValue().deepCopy();
            String owner=str(flag,"owner");
            if(b!=null&&owner.equals(b.node)){
                boolean retry=str(m,"action").equals("all")||str(m,"action").equals("claim")&&str(m,"id").equals(key);
                String receipt="hub_"+b.season+"_"+key;
                var s=state(p);
                if(!s.getBoolean(receipt)){
                    if(key.startsWith("pkg_")&&!allowed.containsKey(str(o.getAsJsonArray("items").get(0).getAsJsonObject(),"item"))){
                        if(retry)notifyPlayer(p,"当前服不支持该物品，请联系管理员核对数据包");
                        retry=false;
                    }
                    if(retry&&deliver(p,o)){s.putBoolean(receipt,true);
                    dirty=true;}
                }
                if(s.getBoolean(receipt)){var ack=b.message(p,"comms");
                ack.addProperty("cargo",2);ack.addProperty("id",key);ack.addProperty("action","ack");ack.addProperty("generation",generation);
                ack.addProperty("channel",str(m,"channel"));ack.add("ids",m.get("ids"));
                acks.add(ack);owner="done";}else owner="";o.addProperty("reserved",true);
            }
            if(o.has("source")){
                var it=o.getAsJsonArray("items").get(0).getAsJsonObject();
                o.addProperty("blocked",Cargo.reason(it));it.remove("requires");
            }
            for(var el:o.getAsJsonArray("items"))el.getAsJsonObject().remove("nbt");
            o.remove("to");o.addProperty("read",flag.get("read").getAsBoolean());
            o.addProperty("claimed",owner.equals("done"));o.addProperty("pending",!owner.isEmpty()&&!owner.equals("done"));
            o.addProperty("expired",expired(o)&&!o.has("reserved"));list.add(o);
        }
        if(dirty)p.server.getPlayerList().saveAll();
        for(var ack:acks)b.submit(ack,false);
        r.remove("states");r.add("mail",list);r.add("channels",new Gson().toJsonTree(channels));
        r.addProperty("channel",str(m,"channel"));r.addProperty("op","comms");r.addProperty("node",b==null?"LOCAL":b.node);
        send(p,r);
    }
    static void send(ServerPlayer p,JsonObject r){
        String data=r.toString();
        while(data.length()>=32767&&r.has("chat")&&!r.getAsJsonArray("chat").isEmpty()){
            r.getAsJsonArray("chat").remove(0);data=r.toString();
        }
        while(data.length()>=32767&&r.has("private")&&!r.getAsJsonArray("private").isEmpty()){
            r.getAsJsonArray("private").remove(0);data=r.toString();
        }
        if(!(p instanceof net.neoforged.neoforge.common.util.FakePlayer)&&p.connection.hasChannel(SeasonPanel.TYPE)&&data.length()<32767)PacketDistributor.sendToPlayer(p,new SeasonPanel(data));
    }
}
