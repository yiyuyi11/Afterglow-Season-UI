package dev.afterglow.season;

import com.google.gson.JsonObject;
import java.io.*;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Only server registry-aware ItemStack data crosses the relay. */
final class Cargo {
    private static final int MAX=96*1024;
    private static String id(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    static int quote(ItemStack s,int depth){
        var rule=Comms.allowed.get(id(s));
        if(rule==null||s.isEmpty()||s.getCount()>s.getMaxStackSize()||depth>4)throw new IllegalArgumentException("unsupported cargo");
        if(!s.getComponentsPatch().isEmpty()&&(!rule.has("components")||!rule.get("components").getAsBoolean()))
            throw new IllegalArgumentException("component policy");
        if(s.has(DataComponents.BUNDLE_CONTENTS)||s.has(DataComponents.CHARGED_PROJECTILES)||s.has(DataComponents.BLOCK_ENTITY_DATA))
            throw new IllegalArgumentException("unsupported inventory");
        long unit=rule.has("value")?rule.get("value").getAsInt():0;
        long value=unit;
        if(s.isDamageableItem())value=Math.max(1,Math.round(unit*(1.0-s.getDamageValue()/(double)s.getMaxDamage())));
        for(var entry:s.getEnchantments().entrySet())value+=Comms.enchantRate*(long)entry.getIntValue();
        long total=value*s.getCount();
        boolean unknown=unit<=0;
        for(var nested:s.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY).nonEmptyItems()){
            int sub=quote(nested,depth+1);if(sub<=0)unknown=true;
            total+=(long)sub*s.getCount();
        }
        return unknown?0:(int)Math.min(100000000,total);
    }
    static String profile(String key){
        var def=Comms.allowed.get(key);
        if(def==null)return "";
        String ns=key.split(":")[0];
        String version=net.neoforged.fml.ModList.get().getModContainerById(ns)
            .map(mod->mod.getModInfo().getVersion().toString()).orElse("default");
        return version+"|"+Comms.str(def,"profile");
    }
    static void requirements(ItemStack s,JsonObject out){
        out.addProperty(id(s),profile(id(s)));
        for(var n:s.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY).nonEmptyItems())requirements(n,out);
    }
    static String reason(JsonObject item){
        if(!Comms.allowed.containsKey(Comms.str(item,"item")))return "本服缺少物品或未开放";
        if(!item.has("requires"))return "";
        if(item.get("format").getAsInt()!=net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion())return "存档版本不同";
        for(var e:item.getAsJsonObject("requires").entrySet())
            if(!e.getValue().getAsString().equals(profile(e.getKey())))return "物品或内含物环境不同";
        return "";
    }
    static JsonObject summary(ItemStack s){
        var item=new JsonObject();var rule=Comms.allowed.get(id(s));int value=quote(s,0);
        item.addProperty("item",id(s));item.addProperty("count",s.getCount());item.addProperty("value",value);
        item.addProperty("name",Comms.str(rule,"name"));item.addProperty("icon",Comms.str(rule,"icon"));
        var info=new StringJoiner("  /  ");
        if(s.isEnchanted())info.add("附魔 "+s.getEnchantments().size());
        if(s.isDamageableItem())info.add("耐久 "+(s.getMaxDamage()-s.getDamageValue())+" / "+s.getMaxDamage());
        if(s.has(DataComponents.CUSTOM_DATA))info.add("自定义数据");
        if(s.has(DataComponents.CONTAINER))info.add("箱内 "+s.get(DataComponents.CONTAINER).stream().filter(x->!x.isEmpty()).count()+" 格");
        item.addProperty("detail",info.toString());
        return item;
    }
    static JsonObject pack(ServerPlayer p,ItemStack source)throws IOException{
        var item=summary(source);
        var required=new JsonObject();requirements(source,required);
        if(required.toString().length()>640)throw new IOException("item requirements too large");
        item.add("requires",required);
        item.addProperty("format",net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        var bytes=new ByteArrayOutputStream();
        NbtIo.write((CompoundTag)source.save(p.registryAccess()),new DataOutputStream(bytes));
        if(bytes.size()>MAX)throw new IOException("too large");
        item.addProperty("nbt",Base64.getEncoder().encodeToString(bytes.toByteArray()));
        if(!ItemStack.matches(source,restore(p,item)))throw new IOException("non-persistent components");
        return item;
    }
    static ItemStack restore(ServerPlayer p,JsonObject item)throws IOException{
        if(!reason(item).isEmpty())throw new IOException("profile mismatch");
        byte[] payload=Base64.getDecoder().decode(Comms.str(item,"nbt"));
        if(payload.length>MAX)throw new IOException("size");
        var input=new DataInputStream(new ByteArrayInputStream(payload));
        var tag=NbtIo.read(input,NbtAccounter.create(4L*1024*1024));
        var s=ItemStack.parse(p.registryAccess(),tag).orElseThrow();
        if(input.available()!=0||!tag.equals(s.save(p.registryAccess()))||!id(s).equals(Comms.str(item,"item"))||s.getCount()!=item.get("count").getAsInt())
            throw new IOException("registry mismatch");
        quote(s,0);
        return s;
    }
}
