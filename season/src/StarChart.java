package dev.afterglow.season;

import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import java.util.*;

final class StarChart {
    static JsonObject map=new JsonObject();
    static void sync(OnDatapackSyncEvent e){
        if(e.getPlayer()==null||map.isEmpty()){
            map=new JsonObject();
            var resource=e.getPlayerList().getServer().getResourceManager().getResource(ResourceLocation.parse("afterglow:season/atlas.json"));
            if(resource.isPresent())try(var read=resource.get().openAsReader()){
                var m=JsonParser.parseReader(read).getAsJsonObject();
                if(m.size()>64||m.toString().length()>19000)throw new IllegalArgumentException("size");
                for(var entry:m.entrySet()){
                    var def=entry.getValue().getAsJsonObject();
                    if(entry.getKey().length()>128)throw new IllegalArgumentException("id");
                    for(String key:List.of("environment","icon","background","name","region","accent"))
                        if(def.has(key)&&(!def.get(key).isJsonPrimitive()||Comms.str(def,key).length()>128))throw new IllegalArgumentException(key);
                    if(def.has("resources")){
                        if(def.getAsJsonArray("resources").size()>6)throw new IllegalArgumentException("resources");
                        for(var res:def.getAsJsonArray("resources")){
                            var item=res.getAsJsonObject();
                            ResourceLocation.parse(Comms.str(item,"item"));
                            if(Comms.str(item,"name").isBlank())throw new IllegalArgumentException("name");
                        }
                    }
                }
                map=m;
            }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().error("Invalid season/atlas.json",ex);}
        }
        if(e.getPlayer()!=null)send(e.getPlayer());else e.getPlayerList().getPlayers().forEach(StarChart::send);
    }
    static void send(ServerPlayer p){
        var packet=new JsonObject();packet.addProperty("op","chart");
        var marks=Comms.state(p);String here=p.serverLevel().dimension().location().toString();
        if(map.has(here))marks.putBoolean("visited:"+here,true);
        var visited=new JsonArray();
        for(String id:map.keySet())if(marks.getBoolean("visited:"+id))visited.add(id);
        packet.add("visited",visited);packet.add("map",map);
        var prices=new JsonObject();
        for(var def:map.entrySet())if(def.getValue().getAsJsonObject().has("resources"))
            for(var res:def.getValue().getAsJsonObject().getAsJsonArray("resources")){
                String key=Comms.str(res.getAsJsonObject(),"item");var rule=Comms.allowed.get(key);
                if(rule!=null&&rule.has("value"))prices.add(key,rule.get("value"));
            }
        packet.add("prices",prices);Comms.send(p,packet);
    }
}
