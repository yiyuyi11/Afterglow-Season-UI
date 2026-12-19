package dev.afterglow.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Options;
import net.minecraft.client.OptionInstance;

/** Stages settings locally. Never round an untouched option or overwrite a native edit on return. */
final class ClientPreferences {
    private record Entry(int min,int max,int step,String suffix,java.util.function.IntSupplier read,
                         java.util.function.IntConsumer write){}
    private final Map<String,Entry> fields=new LinkedHashMap<>();
    private final Map<String,Integer> edits=new LinkedHashMap<>();
    ClientPreferences(Options o){
        fields.put("fov",new Entry(30,110,5,"°",o.fov()::get,o.fov()::set));
        slider("gamma",o.gamma(),100);
        slider("sense",o.sensitivity(),200);
        slider("opacity",o.chatOpacity(),100);
        slider("scale",o.chatScale(),100);
        toggle("bob",o.bobView());
        toggle("vsync",o.enableVsync());
        toggle("shadow",o.entityShadows());
        toggle("invert",o.invertYMouse());
        toggle("jump",o.autoJump());
        toggle("sprint",o.toggleSprint());
        toggle("sneak",o.toggleCrouch());
        toggle("colors",o.chatColors());
        toggle("links",o.chatLinks());
        toggle("subtitles",o.showSubtitles());
    }
    private void slider(String key,OptionInstance<Double> option,int max){
        fields.put(key,new Entry(0,max,5,"%",()->(int)Math.round(option.get()*max),n->option.set((double)n/max)));
    }
    private void toggle(String key,OptionInstance<Boolean> option){
        fields.put(key,new Entry(0,1,1,"",()->option.get()?1:0,n->option.set(n==1)));
    }
    private int get(String key){return edits.getOrDefault(key,fields.get(key).read.getAsInt());}
    void adjust(String key,int direction){
        Entry e=fields.get(key);
        int next=e.max==1?1-get(key):Math.clamp(get(key)+direction*e.step,e.min,e.max);
        if(next==e.read.getAsInt())edits.remove(key);else edits.put(key,next);
    }
    double ratio(String key){
        Entry e=fields.get(key);
        return (double)(get(key)-e.min)/(e.max-e.min);
    }
    void slide(String key,double ratio){
        Entry e=fields.get(key);
        int next=e.min+(int)Math.round(ratio*(e.max-e.min));
        if(next==e.read.getAsInt())edits.remove(key);else edits.put(key,next);
    }
    boolean dirty(String key){return edits.containsKey(key);}
    String label(String key){
        Entry e=fields.get(key);
        return e.max==1?(get(key)==1?"开启":"关闭"):get(key)+e.suffix;
    }
    void apply(Options options){
        if(edits.isEmpty())return;
        edits.forEach((key,v)->fields.get(key).write.accept(v));
        edits.clear();
        options.save();
    }
}
