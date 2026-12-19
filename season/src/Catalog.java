package dev.afterglow.season;

import com.google.gson.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Standalone datapack season. All decisions are made on the server thread. */
final class Catalog {
    private static final ResourceLocation PATH=ResourceLocation.parse("afterglow:season/catalog.json");
    private static JsonObject config;
    private static final Map<UUID,Long> cooldown=new HashMap<>();
    private static String str(JsonObject o,String k){return o.get(k).getAsString();}
    private static String currency(){return config.has("currency")?str(config,"currency"):"积分";}
    private static void name(JsonObject o,String key,int max){
        if(!o.get(key).isJsonPrimitive()||!o.getAsJsonPrimitive(key).isString()||str(o,key).isBlank()||o.get(key).toString().length()>max+2)throw new IllegalArgumentException(key);
    }
    private static int num(JsonObject o,String k){if(!o.getAsJsonPrimitive(k).isNumber())throw new IllegalArgumentException(k);return o.get(k).getAsBigDecimal().intValueExact();}
    private static int positive(JsonObject o,String k,int max){
        int v=num(o,k);if(v<1||v>max)throw new IllegalArgumentException(k);return v;
    }
    private static JsonArray list(JsonObject o,String k,int max){
        var a=o.getAsJsonArray(k);if(a==null||a.isEmpty()||a.size()>max)throw new IllegalArgumentException(k);return a;
    }
    private static ItemStack stack(JsonObject o){
        var item=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(str(o,"item"))).orElseThrow();
        var s=new ItemStack(item,positive(o,"count",64));
        if(s.isEmpty()||s.getCount()>s.getMaxStackSize())throw new IllegalArgumentException("item stack");
        return s;
    }
    private static void reload(net.minecraft.server.MinecraftServer server){
        config=null;cooldown.clear();
        var file=server.getResourceManager().getResource(PATH);
        if(file.isEmpty())return;
        try(var in=file.get().openAsReader()){
            var c=JsonParser.parseReader(in).getAsJsonObject();
            if(!str(c,"id").matches("[a-z0-9_-]{1,40}")||c.toString().length()>23500)throw new IllegalArgumentException("season id/size");
            name(c,"name",40);
            if(c.has("currency"))name(c,"currency",10);
            positive(c,"xpStep",100000);
            if(num(c,"startPoints")<0||num(c,"startPoints")>1000000)throw new IllegalArgumentException("startPoints");
            Set<String> ids=new HashSet<>();
            for(String key:List.of("missions","rewards","offers","pools")){
                for(var el:list(c,key,switch(key){case "offers"->20;case "pools"->6;case "missions"->12;default->20;})){
                    var o=el.getAsJsonObject();
                    if(!str(o,"id").matches("[a-z0-9_-]{1,32}")||!ids.add(str(o,"id")))throw new IllegalArgumentException("duplicate id");
                    name(o,"name",32);
                    switch(key){
                        case "missions" -> {
                            positive(o,"target",10000000);positive(o,"xp",100000);positive(o,"points",100000);
                            if(!BuiltInRegistries.CUSTOM_STAT.containsKey(ResourceLocation.parse(str(o,"stat"))))throw new IllegalArgumentException("unknown statistic");
                        }
                        case "rewards" -> {positive(o,"level",1000);stack(o);}
                        case "offers" -> {positive(o,"price",1000000);positive(o,"limit",10000);stack(o);}
                        case "pools" -> {
                            positive(o,"price",100000);
                            for(var v:list(o,"items",8)){var reward=v.getAsJsonObject();stack(reward);name(reward,"name",24);positive(reward,"weight",100000);}
                        }
                    }
                }
            }
            for(String key:List.of("missions","offers")){
                Map<String,Integer> groups=new HashMap<>();
                for(var el:c.getAsJsonArray(key)){
                    var o=el.getAsJsonObject();
                    int n=groups.merge(o.has("group")?str(o,"group"):"精选",1,Integer::sum);
                    if(groups.size()>(key.equals("missions")?8:9)||n>(key.equals("missions")?4:20))throw new IllegalArgumentException("group capacity");
                }
            }
            config=c;
        }catch(Exception e){com.mojang.logging.LogUtils.getLogger().error("Cannot load {}",PATH,e);}
    }
    static void sync(OnDatapackSyncEvent event){
        var p=event.getPlayer();
        if(p==null||config==null)reload(event.getPlayerList().getServer());
        if(p!=null)send(p,"");else for(var s:event.getPlayerList().getPlayers())send(s,"");
    }
    static void clear(){config=null;cooldown.clear();}
    static void commands(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("agseason")
            .executes(c->{send(c.getSource().getPlayerOrException(),"");return 1;})
            .then(Commands.argument("action",StringArgumentType.greedyString())
                .executes(c->action(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"action")))));
    }
    private static CompoundTag state(ServerPlayer p){
        var root=p.getPersistentData();
        String key=Player.PERSISTED_NBT_TAG;
        if(!root.contains(key))root.put(key,new CompoundTag());
        var persisted=root.getCompound(key);
        String id="ag_season_"+str(config,"id");
        if(!persisted.contains(id)){
            var data=new CompoundTag();data.putInt("points",num(config,"startPoints"));persisted.put(id,data);
        }
        return persisted.getCompound(id);
    }
    private static int progress(ServerPlayer p,JsonObject task){
        return p.getStats().getValue(Stats.CUSTOM.get(BuiltInRegistries.CUSTOM_STAT.getOptional(ResourceLocation.parse(str(task,"stat"))).orElseThrow()));
    }
    private static void send(ServerPlayer p,String note){
        if(!p.connection.hasChannel(SeasonPanel.TYPE))return;
        var r=new JsonObject();r.addProperty("op","catalog");r.addProperty("notice",note);
        r.addProperty("progress","赛季");r.addProperty("wallet","");
        if(config!=null){
            var s=state(p);
            r.add("catalog",config);r.addProperty("points",s.getInt("points"));r.addProperty("xp",s.getInt("xp"));
            r.addProperty("wallet",s.getInt("points")+" "+currency());r.addProperty("revision",s.getInt("revision"));
            var values=new JsonObject();
            for(String key:List.of("missions","rewards","offers","pools"))for(var el:config.getAsJsonArray(key)){
                var o=el.getAsJsonObject();String id=str(o,"id");
                values.addProperty(id,s.getInt("n_"+id));
                if(key.equals("missions"))values.addProperty("stat."+id,progress(p,o));
            }
            r.add("values",values);
            var last=new JsonArray();
            for(int i=0;i<6;i++)if(!s.getString("history"+i).isBlank())last.add(s.getString("history"+i));
            r.add("history",last);
        }
        String json=r.toString();
        if(json.length()<32767)PacketDistributor.sendToPlayer(p,new SeasonPanel(json));
    }
    private static void deliver(ServerPlayer p,ItemStack item){
        if(!p.getInventory().add(item)&&!item.isEmpty())p.drop(item,false);
    }
    private static int action(ServerPlayer p,String line){
        if(config==null)return 0;
        long tick=p.serverLevel().getGameTime();
        if(tick<cooldown.getOrDefault(p.getUUID(),0L))return 0;
        cooldown.put(p.getUUID(),tick+3);
        String[] args=line.split(" ");
        if(args.length!=4||!args[0].equals(str(config,"id")))return 0;
        var s=state(p);
        if(!args[3].equals("1")&&!args[3].equals("10"))return 0;
        if(!args[1].equals(""+s.getInt("revision"))){send(p,"数据已刷新，请重新选择");return 0;}
        for(String key:List.of("missions","rewards","offers","pools"))for(var el:config.getAsJsonArray(key)){
            var o=el.getAsJsonObject();
            if(!str(o,"id").equals(args[2]))continue;
            if(args[3].equals("10")&&!key.equals("pools"))return 0;
            int count=args[3].equals("10")&&key.equals("pools")?10:1;
            String n="n_"+args[2];int used=s.getInt(n),points=s.getInt("points"),xp=s.getInt("xp");
            String msg;
            if(key.equals("missions")){
                if(used>0||progress(p,o)<num(o,"target")){send(p,"当前任务不可领取");return 0;}
                s.putInt("xp",xp+num(o,"xp"));s.putInt("points",points+num(o,"points"));
                msg="已领取  +"+num(o,"xp")+" XP  /  +"+num(o,"points")+" "+currency();
            }else if(key.equals("rewards")){
                if(used>0||xp/num(config,"xpStep")<num(o,"level")){send(p,"当前等级奖励不可领取");return 0;}
                deliver(p,stack(o));msg="已领取 "+str(o,"name");
            }else{
                int cost=count*num(o,"price");
                if(points<cost){send(p,currency()+"不足");return 0;}
                if(key.equals("offers")){
                    if(used>=num(o,"limit")){send(p,"已达限购次数");return 0;}
                    s.putInt("points",points-cost);deliver(p,stack(o));msg="已兑换 "+str(o,"name");
                }else{
                    var rewards=o.getAsJsonArray("items");int total=0;
                    for(var item:rewards)total+=num(item.getAsJsonObject(),"weight");
                    var won=new ArrayList<String>();
                    s.putInt("points",points-cost);
                    for(int j=0;j<count;j++){
                        int roll=p.getRandom().nextInt(total);
                        for(var item:rewards){
                            var reward=item.getAsJsonObject();
                            if((roll-=num(reward,"weight"))<0){
                                deliver(p,stack(reward));won.add(str(reward,"name")+" ×"+num(reward,"count"));break;
                            }
                        }
                    }
                    msg=String.join(" · ",won);
                    for(int j=5;j>0;j--)s.putString("history"+j,s.getString("history"+(j-1)));
                    s.putString("history0",str(o,"name")+" / "+msg);
                }
            }
            s.putInt(n,used+count);s.putInt("revision",s.getInt("revision")+1);
            send(p,msg);return 1;
        }
        send(p,"项目已下架");return 0;
    }
}
