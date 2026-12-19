package dev.afterglow.season.test;

import com.mojang.authlib.GameProfile;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;

@Mod("season_fixture")
public class Fixture{
    public Fixture(){
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e)->{
            for(String verb:new String[]{"flight","tech","gear","chat","status","buy","muted","claim","mail","say","inspect","bulk","read","discard","full","free"}){
                e.getDispatcher().register(Commands.literal("fixture_"+verb).requires(s->s.hasPermission(4)).executes(c->{
                    var server=c.getSource().getServer();
                    var p=FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("33333333-3333-4333-8333-333333333333"),"SeasonProbe"));
                    try{
                        var list=server.getPlayerList();
                        var field=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
                        field.setAccessible(true);((java.util.Map)field.get(list)).put(p.getUUID(),p);
                    }catch(Exception ex){throw new RuntimeException(ex);}
                    switch(verb){
                        case "full" -> {for(int i=0;i<36;i++)p.getInventory().items.set(i,new ItemStack(Items.STONE,64));}
                        case "free" -> p.getInventory().clearContent();
                        case "inspect" -> System.out.println("MAILINV "+p.getInventory().countItem(Items.IRON_INGOT)+" red="+p.getInventory().countItem(Items.REDSTONE));
                        case "mail","say","read","discard","bulk","claim" -> server.getCommands().performPrefixedCommand(p.createCommandSourceStack(),"agmail "+switch(verb){
                            case "say"->"say global FLIGHT-LIVE";
                            case "read"->"read global trial_01_2";
                            case "discard"->"delete global trial_01_2";
                            case "bulk"->"all global";
                            case "claim"->"claim global trial_01_0";
                            default->"sync global";});

                        case "flight"->NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(p,ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("rocketnautics:deep_space")),Level.OVERWORLD));
                        case "gear","tech"->NeoForge.EVENT_BUS.post(new PlayerEvent.ItemCraftedEvent(p,verb.equals("gear")?new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:cogwheel")),4):new ItemStack(Items.REPEATER),new SimpleContainer(9)));
                        case "chat","muted"->{
                            String word=verb.equals("chat")?"ORBIT-READY":"DO-NOT-RELAY";
                            var evt=new ServerChatEvent(p,word,Component.literal(word));
                            if(verb.equals("muted"))evt.setCanceled(true);
                            NeoForge.EVENT_BUS.post(evt);
                        }
                        default->server.getCommands().performPrefixedCommand(p.createCommandSourceStack(),verb.equals("buy")?"season buy":"season");
                    }
                    return 1;
                }));
            }
        });
    }
}
