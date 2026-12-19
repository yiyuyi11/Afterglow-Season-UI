package dev.afterglow.ui;

import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.screen.ApricityScreen;
import java.util.*;
import java.util.function.IntConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.*;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.packs.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** The native screen owns option values, button actions and Done/Cancel behavior.
 * Only the visible page is materialized in Apricity. No translated labels are used for dispatch. */
final class SettingsBrowser extends ApricityScreen {
    private final Screen model;
    private final Screen parent;
    private final Map<Integer,AbstractSliderButton> controls=new HashMap<>();
    private final Map<Integer,Double> sliders=new HashMap<>();
    private final List<Row> rows=new ArrayList<>();
    private int selected,packTicks;
    private Document doc;
    private long generation;
    private boolean bypass,initialized;
    private record Row(String name,String less,String more,boolean active,IntConsumer action){}
    SettingsBrowser(Screen model,Screen parent){
        super("afterglow/browser.html");
        this.model=model;this.parent=parent;
        setPauseGame(model.isPauseScreen());setShowDefaultBackground(false);
    }
    static boolean supports(Screen screen){
        return screen instanceof OptionsSubScreen||screen instanceof PackSelectionScreen
            ||screen instanceof net.minecraft.client.gui.screens.CreditsAndAttributionScreen
            ||screen instanceof net.minecraft.client.gui.screens.telemetry.TelemetryInfoScreen;
    }
    static boolean intercept(ScreenEvent.Opening e){
        if(!(e.getCurrentScreen() instanceof SettingsBrowser here)||here.bypass)return false;
        var next=e.getNewScreen();
        if(next==here.parent)return true;
        if(here.parent instanceof SettingsBrowser previous && next==previous.model){
            e.setNewScreen(previous);return true;
        }
        if(next!=null&&supports(next)){
            e.setNewScreen(new SettingsBrowser(next,here));return true;
        }
        return false;
    }
    private void txt(String id,String s){doc.getElementById(id).setTextContent(s);}
    private void cls(String id,String s){doc.getElementById(id).setClassName(s);}
    private void bind(String id,Runnable fn){
        doc.getElementById(id).addEventListener("click",e->{e.stopPropagation();fn.run();});
    }
    @Override protected void init(){
        super.init();
        if(!initialized){model.init(minecraft,width,height);initialized=true;}
        else model.resize(minecraft,width,height);
        bindPage();
    }
    private String modQuery="",keyQuery="";
    private int focus;
    private final Map<String,String> owners=new HashMap<>();
    private String owner(KeyMapping mapping){
        return owners.computeIfAbsent(mapping.getCategory()+" "+mapping.getName(),ignored->{
            String category=mapping.getCategory();
            String raw=(category+" "+mapping.getName()).toLowerCase(Locale.ROOT);
            StringBuilder value=new StringBuilder(category+" "+Component.translatable(category).getString());
            if(category.startsWith("key.categories.")&&Set.of("movement","misc","multiplayer","gameplay","inventory","creative","ui").contains(category.substring(15)))value.append(" minecraft 原版");
            for(var mod:net.neoforged.fml.ModList.get().getMods()){
                String id=mod.getModId();
                if(raw.contains(id)||raw.contains(mod.getDisplayName().toLowerCase(Locale.ROOT)))value.append(" ").append(id).append(" ").append(mod.getDisplayName());
            }
            return value.toString().toLowerCase(Locale.ROOT);
        });
    }
    private boolean matches(KeyMapping mapping,String label){
        if(!owner(mapping).contains(modQuery.strip().toLowerCase(Locale.ROOT)))return false;
        String q=keyQuery.strip().toLowerCase(Locale.ROOT);
        String key=mapping.getTranslatedKeyMessage().getString().toLowerCase(Locale.ROOT);
        if(q.matches("[a-z0-9]|f[0-9]{1,2}"))return key.equals(q)||mapping.saveString().equals("key.keyboard."+q);
        return (label+" "+mapping.getName()+" "+mapping.saveString()).toLowerCase(Locale.ROOT).contains(q);
    }
    private void input(String text){
        text=text.replaceAll("[\\p{Cntrl}]","");
        if(text.length()>64)text=text.substring(0,64);
        if(focus==1)modQuery=text;else keyQuery=text;
        selected=0;scroll.reset();rebuild();
    }
    private void searchPaint(){
        if(!(model instanceof KeyBindsScreen))return;
        for(int i=1;i<=2;i++){
            String v=i==1?modQuery:keyQuery;
            if(v.length()>21)v="…"+v.substring(v.length()-20);
            txt("filter"+i,(v.isEmpty()?(i==1?"模组名或分类":"动作名或按键，如 F8"):v)+(focus==i?"  |":""));
            cls("filter"+i,focus==i?"query typing":"query");
        }
    }
    @Override public boolean charTyped(char ch,int mods){
        if(focus==0)return super.charTyped(ch,mods);
        if(!Character.isISOControl(ch)&&(mods&6)==0)input((focus==1?modQuery:keyQuery)+ch);
        return true;
    }
    private void bindPage(){
        scroll.reset();doc=getLinkedDocument();if(doc==null)return;
        generation=doc.getRefreshGeneration();
        bind("navBack",this::onClose);bind("navDone",this::onClose);
        if(model instanceof KeyBindsScreen){
            cls("keyFilters","filters");
            bind("filter1",()->{focus=1;paint();});
            bind("filter2",()->{focus=2;paint();});
            bind("resetFilter",()->{modQuery=keyQuery="";focus=selected=0;scroll.reset();rebuild();});
        }
        bind("original",this::original);
        var drag=new SettingsDrag(doc);
        for(int i=0;i<11;i++){
            int n=i;
            drag.bind("track"+n,(ratio,release)->{
                int index=scroll.first()+n;
                var slider=controls.get(index);
                if(slider==null||!slider.active)return;
                selected=index;
                if(release){
                    slide(slider,ratio);
                    if(minecraft.screen==this)rebuild();
                }else{
                    sliders.put(index,ratio);paint();
                    txt("browserLabel",rows.get(index).name+"   /   "+Math.round(100*ratio)+"%");
                }
            });
            bind("row"+i,()->use(n,0));bind("left"+i,()->use(n,-1));bind("right"+i,()->use(n,1));
        }
        rebuild();
    }
    @SuppressWarnings("unchecked")
    private static <T> T field(Object obj,Class<T> type){
        for(Class<?> c=obj.getClass();c!=null;c=c.getSuperclass()){
            for(var f:c.getDeclaredFields())if(f.getType()==type&&!java.lang.reflect.Modifier.isStatic(f.getModifiers())){
                try{if(f.trySetAccessible())return (T)f.get(obj);}
                catch(ReflectiveOperationException|RuntimeException ignored){}
            }
        }
        return null;
    }
    private void slide(AbstractSliderButton slider,double ratio){
        double x=slider.getX()+4+ratio*(slider.getWidth()-8);
        slider.onClick(x,slider.getY()+2);
        slider.onRelease(x,slider.getY()+2);
        for(var child:model.children())if(child instanceof OptionsList list)list.applyUnsavedChanges();
    }
    private void widget(AbstractWidget w){
        if(!w.visible)return;
        String title=w.getMessage().getString();
        if(title.isBlank()&&w instanceof LockIconButton)title=Component.translatable("difficulty.lock.title").getString();
        if(title.isBlank())return;
        if(model instanceof OptionsScreen && w.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents c && c.getKey().equals("options.video")){
            rows.add(new Row(title,"","→",w.active,dir->minecraft.setScreen(
                new SettingsBrowser(new VideoSettingsScreen(model,minecraft,minecraft.options),this))));
        }else if(w instanceof AbstractSliderButton slider){
            controls.put(rows.size(),slider);
            Double pos=field(slider,double.class);
            if(pos!=null)sliders.put(rows.size(),pos);
            rows.add(new Row(title,"−","+",w.active,dir->{
                var current=field(slider,double.class);
                if(current==null){original();return;}
                double value=Math.clamp(current+dir*(hasShiftDown()?.01:.05),0d,1d);
                slide(slider,value);
            }));
        }else if(w instanceof AbstractButton b){
            rows.add(new Row(title,"",w.active?"→":"不可用",w.active,dir->b.onPress()));
        }
    }
    private void collect(AbstractSelectionList<?> list){
        for(Object entry:(List<?>)list.children()){
            if(list instanceof OptionsList && entry instanceof net.minecraft.client.gui.components.events.ContainerEventHandler row){
                for(var c:row.children())if(c instanceof AbstractWidget w)widget(w);
            }else if(model instanceof LanguageSelectScreen && entry instanceof ObjectSelectionList.Entry<?> language){
                var name=field(entry,Component.class);
                rows.add(new Row(name==null?language.getNarration().getString():name.getString(),"",list.getSelected()==entry?"已选中":"选择",true,
                    dir->language.mouseClicked(0,0,0)));
            }else if(model instanceof KeyBindsScreen keys){
                var mapping=field(entry,KeyMapping.class);
                if(mapping==null)continue;
                String label=Component.translatable(mapping.getName()).getString()+"    /    "+mapping.getTranslatedKeyMessage().getString();
                if(!matches(mapping,label))continue;
                rows.add(new Row(label,"重置",keys.selectedKey==mapping?"请按键":"改键",true,dir->{
                    if(entry instanceof net.minecraft.client.gui.components.events.ContainerEventHandler group){
                        var buttons=group.children();
                        if(buttons.size()>=2&&buttons.get(dir<0?1:0) instanceof AbstractButton button&&button.active)button.onPress();
                    }
                }));
            }else if(model instanceof PackSelectionScreen){
                var pack=field(entry,PackSelectionModel.Entry.class);
                if(pack==null)continue;
                String label=(pack.isSelected()?"已启用   /   ":"可用   /   ")+pack.getTitle().getString();
                rows.add(new Row(label,"",pack.canSelect()?"启用":pack.canUnselect()?"停用":"必需",pack.canSelect()||pack.canUnselect(),
                    dir->{if(entry instanceof TransferableSelectionList.PackEntry item)item.keyboardSelection();}));
                if(pack.canMoveUp()||pack.canMoveDown()){
                    rows.add(new Row("排序    /    "+pack.getTitle().getString(),pack.canMoveUp()?"上移":"",pack.canMoveDown()?"下移":"",true,
                        dir->{if(dir<0&&pack.canMoveUp())pack.moveUp();else if(dir>0&&pack.canMoveDown())pack.moveDown();}));
                }
            }
        }
    }
    private void rebuild(){
        rows.clear();sliders.clear();controls.clear();
        if(model instanceof VideoSettingsScreen && net.neoforged.fml.ModList.get().isLoaded("sodium"))
            rows.add(new Row("Sodium  /  Iris　·　图形与光影","","打开",true,dir->{
                try{
                    var factory=Class.forName("net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen").getMethod("createScreen",Screen.class);
                    minecraft.setScreen((Screen)factory.invoke(null,this));
                }catch(ReflectiveOperationException|LinkageError ex){
                    AfterglowUI.LOG.warn("Sodium settings API unavailable",ex);original();
                }
            }));
        if(model instanceof net.minecraft.client.gui.screens.telemetry.TelemetryInfoScreen)
            rows.add(new Row("查看完整遥测说明与数据清单","","原文",true,dir->original()));
        for(var c:model.children()){
            if(c instanceof AbstractSelectionList<?> list)collect(list);
            else if(c instanceof AbstractWidget w&&(!(model instanceof KeyBindsScreen)||(modQuery.isBlank()&&keyQuery.isBlank())))widget(w);
        }
        if(rows.isEmpty()&&model instanceof KeyBindsScreen)rows.add(new Row("没有匹配的按键绑定","","",false,d->{}));
        if(rows.isEmpty())rows.add(new Row("打开原版界面","","→",true,d->original()));
        selected=Math.min(selected,rows.size()-1);
        paint();
    }
    private void paint(){
        scroll.limit(rows.size());int base=scroll.first();
        searchPaint();
        txt("caption",model.getTitle().getString());
        txt("browserLabel",rows.get(selected).name);
        txt("itemCount",String.format(Locale.ROOT,"%02d   /   %02d",selected+1,rows.size()));
        doc.getElementById("meter").setInlineStyleProperty("width",Math.round((selected+1)*100f/rows.size())+"%");
        txt("browserHint",sliders.containsKey(selected)?"点击或拖动滑块，松开鼠标后生效。按住 Shift 可用方向键微调。":model instanceof KeyBindsScreen?"点击改键后按下目标按键。Esc 清除绑定。":
            model instanceof PackSelectionScreen?"更改资源包顺序后返回，游戏将重新加载资源。":
            model instanceof LanguageSelectScreen?"选择语言后点击完成。":
            "选择条目或按 Enter 操作。按 F4 打开对应的原版页面。");
        for(int i=0;i<11;i++){
            int n=base+i;
            if(n>=rows.size()){cls("row"+i,"off");continue;}
            Row row=rows.get(n);
            cls("row"+i,"browserRow"+(sliders.containsKey(n)?" slider":"")+(selected==n?" selected":"")+(row.active?"":" muted"));
            cls("track"+i,sliders.containsKey(n)?"barLine":"off");
            if(sliders.containsKey(n))doc.getElementById("fill"+i).setInlineStyleProperty("width",Math.round(100*sliders.get(n))+"%");
            txt("seq"+i,String.format(Locale.ROOT,"%02d",n+1));txt("text"+i,row.name);
            txt("left"+i,row.less);txt("right"+i,row.more);
            cls("left"+i,row.less.isEmpty()?"off":"choice");cls("right"+i,row.more.isEmpty()?"off":"choice");
        }
        doc.markDirty(7);
    }
    private void use(int line,int dir){
        int i=scroll.first()+line;if(i<0||i>=rows.size())return;
        focus=0;selected=i;
        var row=rows.get(i);
        if(row.active&&!(dir==0&&!row.less.isEmpty()))row.action.accept(dir==0?1:dir);
        if(minecraft.screen==this)rebuild();
    }
    private void move(int by){
        if(Math.abs(by)==10)selected=scroll.shift(by,rows.size());
        else {selected=Math.clamp(selected+by,0,rows.size()-1);scroll.reveal(selected,rows.size());}
        paint();
    }
    private void original(){bypass=true;minecraft.setScreen(model);}
    @Override public void tick(){
        super.tick();
        if(doc==null)return;
        if(generation!=doc.getRefreshGeneration()){bindPage();return;}
        model.tick();
        if(model instanceof PackSelectionScreen && minecraft.screen==this){
            if(++packTicks%20==0)rebuild();
        }
    }
    private final SmoothList scroll=new SmoothList(10,82,"scrollRows");
    @Override public void render(net.minecraft.client.gui.GuiGraphics graphics,int x,int y,float delta){
        scroll.frame(doc,this::paint);
        super.render(graphics,x,y,delta);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(doc==null||rows.isEmpty()||dy==0)return false;
        selected=scroll.shift(-dy,rows.size());paint();return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(model instanceof KeyBindsScreen binds&&binds.selectedKey!=null){
            binds.keyPressed(key,scan,mods);rebuild();return true;
        }
        if(model instanceof KeyBindsScreen){
            if(key==70&&(mods&2)!=0){focus=2;paint();return true;}
            if(focus!=0){
                String v=focus==1?modQuery:keyQuery;
                if(key==256||key==257)focus=0;
                else if(key==258)focus=3-focus;
                else if(key==259&&!v.isEmpty())input((mods&2)!=0?"":v.substring(0,v.offsetByCodePoints(v.length(),-1)));
                else if(key==261)input("");
                else if(Screen.isPaste(key))input(v+minecraft.keyboardHandler.getClipboard());
                paint();return true;
            }
        }
        switch(key){
            case 256 -> onClose();
            case 293 -> original();
            case 265,264 -> move(key==265?-1:1);
            case 81,69 -> move(key==81?-10:10);
            case 257,335,32,262,263 -> use(selected-scroll.first(),key==263?-1:1);
            default -> {return super.keyPressed(key,scan,mods);}
        }
        return true;
    }
    @Override public void onClose(){model.onClose();}
    @Override public void removed(){
        var old=doc;doc=null;super.removed();AfterglowUI.retire(old);
        if(!bypass)model.removed();
    }
}
