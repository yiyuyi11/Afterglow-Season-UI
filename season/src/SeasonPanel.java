package dev.afterglow.season;

import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server snapshot only. The client cannot set points, progress or offer prices. */
public record SeasonPanel(String json) implements CustomPacketPayload {
    public static final Type<SeasonPanel> TYPE=new Type<>(ResourceLocation.parse("season_protocol:snapshot"));
    private static final StreamCodec<RegistryFriendlyByteBuf,SeasonPanel> CODEC=StreamCodec.of(
        (b,p)->b.writeUtf(p.json,32767),b->new SeasonPanel(b.readUtf(32767)));
    public static Consumer<String> display;
    @Override public Type<SeasonPanel> type(){return TYPE;}
    public static void register(RegisterPayloadHandlersEvent e){
        e.registrar("1").optional().playToClient(TYPE,CODEC,(p,c)->c.enqueueWork(()->{
            if(display!=null)display.accept(p.json);
            else {
                var s=com.google.gson.JsonParser.parseString(p.json).getAsJsonObject();
                c.player().sendSystemMessage(net.minecraft.network.chat.Component.literal(s.get("progress").getAsString()+"  "+s.get("wallet").getAsString()));
            }
        }));
    }
}
