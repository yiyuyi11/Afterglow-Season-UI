package dev.afterglow.ui;

import com.google.gson.*;
import net.minecraft.client.Minecraft;

/** Called by the optional planet renderer. Never permits a transaction. */
public final class AtlasLink {
    static JsonObject chart=new JsonObject(),prices=new JsonObject();
    static long received,last;
    static void clear(){chart=new JsonObject();prices=new JsonObject();received=last=0;}
    public static JsonObject snapshot(){
        var mc=Minecraft.getInstance();
        long now=System.currentTimeMillis();
        if(now-last>6000&&mc.getConnection()!=null&&mc.getConnection().getCommands().getRoot().getChild("agmail")!=null){
            last=now;mc.getConnection().sendCommand("agmail atlas");
        }
        var result=new JsonObject();result.add("chart",chart);
        if(now-received<15000)result.add("market",prices);
        return result;
    }
    public static void open(String item){
        var mc=Minecraft.getInstance();var previous=mc.screen;
        if(previous==null||System.currentTimeMillis()-received>=15000)return;
        var screen=new CommsScreen(AfterglowUI.current.comms,()->mc.setScreen(previous));
        mc.setScreen(screen);screen.openFor(item);
    }
}
