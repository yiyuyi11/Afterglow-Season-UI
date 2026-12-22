package dev.afterglow.season;

import com.google.gson.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.*;

@Mod("season_protocol")
public final class Season {
    private static final org.slf4j.Logger LOG=LogUtils.getLogger();
    private volatile Bridge bridge;
    public Season(IEventBus bus){bus.addListener(SeasonPanel::register);NeoForge.EVENT_BUS.register(this);}
    @SubscribeEvent public void start(ServerStartedEvent e){
        if(!e.getServer().isDedicatedServer())return;
        Comms.load(e.getServer());
        try{
            Path cfg=Path.of("config/season-node.json");
            if(Files.isRegularFile(cfg))bridge=new Bridge(e.getServer(),JsonParser.parseString(Files.readString(cfg)).getAsJsonObject());
        }catch(Exception ex){LOG.error("Season bridge disabled. Check config/season-node.json");}
    }
    @SubscribeEvent public void stop(ServerStoppingEvent e){
        StarChart.map=new JsonObject();Comms.clear();Catalog.clear();Bridge b=bridge;bridge=null;
        if(b!=null)b.close();
    }
    @SubscribeEvent public void syncCatalog(net.neoforged.neoforge.event.OnDatapackSyncEvent e){Catalog.sync(e);Comms.sync(e,bridge);StarChart.sync(e);}
    @SubscribeEvent public void commands(RegisterCommandsEvent e){
        Catalog.commands(e);Comms.commands(e,()->bridge);
        e.getDispatcher().register(Commands.literal("season")
            .executes(c->request(c.getSource().getPlayerOrException(),"status",""))
            .then(Commands.literal("hud").executes(c->request(c.getSource().getPlayerOrException(),"hud","")))
            .then(Commands.literal("buy").executes(c->request(c.getSource().getPlayerOrException(),"buy","")))
            .then(Commands.literal("chat").then(Commands.argument("message",StringArgumentType.greedyString())
                .executes(c->request(c.getSource().getPlayerOrException(),"chat",StringArgumentType.getString(c,"message"))))));
    }
    private int request(ServerPlayer p,String op,String text){
        var b=bridge;
        if(b==null){p.sendSystemMessage(Component.literal("赛季联通未配置"));return 0;}
        var m=b.message(p,op.equals("hud")?"status":op);
        if(op.equals("hud"))m.addProperty("hud",true);
        if(op.equals("chat")){
            if(text.isBlank() || text.startsWith("/") || text.length()>180)return 0;
            m.addProperty("text",text);
            p.sendSystemMessage(Component.literal("[跨服发送] "+text));
        }
        b.submit(m,false);
        return 1;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void chat(ServerChatEvent e){
        var b=bridge;
        if(b==null || !b.mirror || e.isCanceled())return;
        String s=e.getMessage().getString();
        if(s.isBlank() || s.startsWith("/"))return;
        var m=b.message(e.getPlayer(),"chat");
        m.addProperty("text",s.substring(0,Math.min(180,s.length())));
        b.submit(m,false);
    }
    private void progress(ServerPlayer p,String type,String value,int delta){
        var b=bridge;
        if(b==null || delta<=0 || (!b.watch.isEmpty() && !b.watch.contains(type+"|"+value)))return;
        var m=b.message(p,"event");
        m.addProperty("type",type);m.addProperty("value",value);m.addProperty("delta",delta);
        b.submit(m,true);
    }
    @SubscribeEvent public void travel(PlayerEvent.PlayerChangedDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer player)StarChart.send(player);
        if(e.getEntity() instanceof ServerPlayer p && e.getFrom().location().toString().equals("rocketnautics:deep_space"))
            progress(p,"reentry",e.getTo().location().toString(),1);
    }
    @SubscribeEvent public void craft(PlayerEvent.ItemCraftedEvent e){
        var stack=e.getCrafting();
        if(e.getEntity() instanceof ServerPlayer p && !stack.isEmpty())
            progress(p,"craft",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public void killed(LivingDeathEvent e){
        if(!e.isCanceled() && e.getSource().getEntity() instanceof ServerPlayer p && e.getEntity().getPersistentData().contains("afterglow:guardian"))
            progress(p,"guardian",BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()).toString(),1);
    }

    static final class Bridge {
        final MinecraftServer server;
        final boolean mirror;
        final String node,token,season;
        final URI endpoint;
        final Path out;
        final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).version(HttpClient.Version.HTTP_1_1).build();
        final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("season-io").factory());
        volatile Set<String> watch=Set.of();
        final ArrayBlockingQueue<JsonObject> inbox=new ArrayBlockingQueue<>(1024);
        String epoch="";
        long cursor=0;
        boolean down=false;
        Bridge(MinecraftServer server,JsonObject cfg)throws IOException{
            this.server=server;
            node=cfg.get("node").getAsString();token=cfg.get("token").getAsString();season=cfg.get("season").getAsString();
            if(!Set.of("srv-aero","srv-tech").contains(node)||!token.matches("[0-9a-f]{64}")||!season.matches("[a-z0-9_-]+"))throw new IOException();
            mirror=cfg.has("mirror") && cfg.get("mirror").getAsBoolean();
            endpoint=URI.create("http://127.0.0.1:"+cfg.get("port").getAsInt()+"/season");
            out=Files.createDirectories(Path.of("season-outbox",node,season));
            worker.scheduleWithFixedDelay(this::pump,0,450,TimeUnit.MILLISECONDS);
        }
        JsonObject message(ServerPlayer p,String op){
            var m=new JsonObject();
            m.addProperty("op",op);m.addProperty("uid",p.getUUID().toString());m.addProperty("name",p.getGameProfile().getName());
            m.addProperty("season",season);m.addProperty("tx",UUID.randomUUID().toString());return m;
        }
        JsonObject post(JsonObject m)throws Exception{
            var req=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(2))
                .header("X-Node",node).header("Authorization","Bearer "+token)
                .POST(HttpRequest.BodyPublishers.ofString(m.toString())).build();
            var r=http.send(req,HttpResponse.BodyHandlers.ofString());
            if(r.statusCode()!=200)throw new IOException("hub "+r.statusCode());
            return JsonParser.parseString(r.body()).getAsJsonObject();
        }
        void submit(JsonObject m,boolean durable){
            if(durable)m.addProperty("durable",true);
            if(!inbox.offer(m))LOG.warn("Season queue full, dropped {}",m.get("op"));
        }
        void save(JsonObject m)throws IOException{
            String id=m.get("tx").getAsString();
            Path temp=out.resolve(id+".tmp");
            Files.writeString(temp,m.toString());
            Files.move(temp,out.resolve(id+".json"),StandardCopyOption.ATOMIC_MOVE);
        }
        private JsonObject backgrounds(){
            JsonObject out=new JsonObject();
            var file=server.getResourceManager().getResource(net.minecraft.resources.ResourceLocation.parse("afterglow:season/backgrounds.json"));
            if(file.isPresent())try(var in=file.get().openAsReader()){
                var obj=com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
                for(String k:java.util.List.of("pass","activity","a1","a2","a3","a4")){
                    if(obj.get(k) instanceof com.google.gson.JsonPrimitive v&&v.isString()&&v.getAsString().length()<=128)
                        out.addProperty(k,v.getAsString());
                }
            }catch(Exception e){System.err.println("Invalid afterglow:season/backgrounds.json "+e);}
            return out;
        }
        void reply(JsonObject m,JsonObject r){
            String op=m.get("op").getAsString();
            UUID uid=UUID.fromString(m.get("uid").getAsString());
            if(!op.equals("comms")&&r.has("error")){send(uid,Component.literal(r.get("error").getAsString()));return;}
            if(op.equals("comms")){
                server.execute(()->{var p=server.getPlayerList().getPlayer(uid);if(p!=null)Comms.reply(p,this,m,r);});
                return;
            }
            if(op.equals("chat"))return;
            String note=r.get("notice").getAsString();
            if(m.has("hud")||op.equals("event")&&note.isEmpty())op="hud";
            r.addProperty("node",node);
            r.addProperty("op",op);
            boolean withArt=!op.equals("hud");
            server.execute(()->{
                var p=server.getPlayerList().getPlayer(uid);
                if(p==null)return;
                if(withArt)r.add("backgrounds",backgrounds());
                String payload=r.toString();
                if(p.connection.hasChannel(SeasonPanel.TYPE) && payload.length()<=32767)
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,new SeasonPanel(payload));
                else p.sendSystemMessage(Component.literal(r.get("progress").getAsString()+"  "+r.get("wallet").getAsString()+"  "+note));
            });
        }
        void send(UUID uid,Component message){
            server.execute(()->{
                if(uid==null)server.getPlayerList().broadcastSystemMessage(message,false);
                else{
                    var p=server.getPlayerList().getPlayer(uid);
                    if(p!=null)p.sendSystemMessage(message);
                }
            });
        }
        void pump(){
            var live=new ArrayList<JsonObject>();
            try{
                for(int i=0;i<64;i++){
                    var m=inbox.peek();if(m==null)break;
                    if(m.has("durable"))save(m);else live.add(m);
                    inbox.poll();
                }
                var poll=new JsonObject();poll.addProperty("op","poll");poll.addProperty("epoch",epoch);poll.addProperty("cursor",cursor);
                var r=post(poll);
                if(!season.equals(r.get("season").getAsString()))throw new IOException("season mismatch");
                if(!epoch.equals(r.get("epoch").getAsString())){
                    var filters=new HashSet<String>();
                    for(var f:r.getAsJsonArray("watch"))filters.add(f.getAsString());
                    watch=Set.copyOf(filters);
                }
                if(epoch.isEmpty()||down)LOG.info("Season connected {}",node);
                down=false;epoch=r.get("epoch").getAsString();cursor=r.get("cursor").getAsLong();
                for(var event:r.getAsJsonArray("events")){
                    var e=event.getAsJsonObject();
                    String id=e.get("uid").getAsString(),s=e.get("text").getAsString();
                    if(Boolean.getBoolean("season.trace"))LOG.info("Season inbound {}",s);
                    send(id.isEmpty()?null:UUID.fromString(id),Component.literal(s).withColor(e.get("node").getAsString().equals("srv-aero")?0x5fd6d6:0x8cc8ec)); // the HUD feed's node tag inks
                }
                try(var files=Files.list(out)){
                    for(Path f:files.filter(p->p.toString().endsWith(".json")).limit(32).toList()){
                        var m=JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                        var result=post(m);
                        if(result.has("error")){Files.move(f,f.resolveSibling(f.getFileName()+".held"));LOG.warn("Season rejected event {}",result.get("error"));continue;}
                        Files.delete(f);reply(m,result);
                    }
                }
                while(!live.isEmpty()){
                    var m=live.getFirst();var response=post(m);
                    if(!"comms".equals(m.get("op").getAsString())&&Boolean.getBoolean("season.trace"))LOG.info("Season result {} {}",m.get("op"),response);
                    reply(m,response);live.removeFirst();
                }
            }catch(Exception ex){
                if(!down)LOG.warn("Season unavailable, progress queued. {}",ex.toString());
                down=true;
                for(var m:live)send(UUID.fromString(m.get("uid").getAsString()),Component.literal("联通中断，请恢复后查询 /season 核对结果"));
            }
        }
        void close(){
            worker.shutdown();
            try{
                if(!worker.awaitTermination(3,TimeUnit.SECONDS))worker.shutdownNow();
                JsonObject m;
                while((m=inbox.poll())!=null)if(m.has("durable"))save(m);
            }catch(Exception ex){LOG.error("Season spool shutdown",ex);}
            http.close();
        }
    }
}
