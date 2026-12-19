package dev.afterglow.ui;

import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.screen.ApricityScreen;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

/** Optional adapters for Sodium 0.8 and Iris 1.8. Compile without linking either mod. */
final class GraphicsDesk extends ApricityScreen {
    private static final String SOD="net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen";
    private static final String IRIS="net.irisshaders.iris.gui.screen.ShaderPackScreen";
    private static final String API="net.irisshaders.iris.Iris";
    private static boolean nativeOnly;
    static boolean matches(Screen s){return !nativeOnly&&s!=null&&(s.getClass().getName().equals(SOD)||s.getClass().getName().equals(IRIS));}
    private final Screen parent;
    private final boolean irisFirst;
    private Document doc;
    private long gen;
    private int tab,index;
    private String status="";
    private boolean closing;
    private record Group(String name,String source,List<Item> items){}
    private record Item(String name,String info,String value,boolean enabled,boolean dirty,double ratio,
                        IntConsumer change,DoubleConsumer drag){}
    private final List<Group> groups=new ArrayList<>();
    private final Map<Object,Object> edits=new LinkedHashMap<>();
    private final Map<String,String> shaders=new LinkedHashMap<>();
    private final Deque<String> path=new ArrayDeque<>();
    private final Map<String,String> lang=new HashMap<>();
    private boolean enabled,baseEnabled;
    private String pack="",basePack="";
    private Object config,irisConfig,menu;
    private List<?> packs=List.of();
    private boolean initialized;
    GraphicsDesk(Screen parent,boolean iris){
        super("afterglow/graphics.html");this.parent=parent;irisFirst=iris;
        setPauseGame(true);setShowDefaultBackground(false);
    }
    private static Class<?> type(String name){
        try{return Class.forName(name);}catch(ClassNotFoundException ex){throw new IllegalStateException(name,ex);}
    }
    private static Object field(Object obj,String name){
        try{return (obj instanceof Class<?> c?c:obj.getClass()).getField(name).get(obj instanceof Class<?>?null:obj);}
        catch(ReflectiveOperationException ex){throw new IllegalStateException(name,ex);}
    }
    private static Object call(Object target,String name,Object... args){
        Class<?> cl=target instanceof Class<?> c?c:target.getClass();
        for(Method m:cl.getMethods()){
            if(!m.getName().equals(name)||m.getParameterCount()!=args.length||m.isBridge())continue;
            try{
                if(!Modifier.isPublic(m.getDeclaringClass().getModifiers()))m.trySetAccessible();
                return m.invoke(target instanceof Class<?>?null:target,args);
            }catch(IllegalArgumentException ignored){}
            catch(ReflectiveOperationException ex){throw new IllegalStateException(name,ex);}
        }
        throw new IllegalStateException(cl.getName()+"."+name);
    }
    private static String text(Object o){return o instanceof Component c?c.getString():Objects.toString(o,"");}
    private static String clean(String s){return s.replaceAll("§.","").replace('\n',' ').strip();}
    private static String cut(String s,int max){s=clean(s);return s.length()>max?s.substring(0,max-1)+"…":s;}
    private static String bool(boolean b){return b?"开启":"关闭";}
    private void label(String id,String s){doc.getElementById(id).setTextContent(s);}
    private void cls(String id,String s){doc.getElementById(id).setClassName(s);}
    private void bind(String id,Runnable r){
        doc.getElementById(id).addEventListener("click",e->{e.stopPropagation();r.run();});
    }
    private void fail(String context,Throwable e){
        status=context+" · 可按 F4 打开原生设置";
        AfterglowUI.LOG.warn("Graphics settings: "+context,e);
    }
    private void read(){
        config=null;irisConfig=null;menu=null;lang.clear();packs=List.of();path.clear();
        if(ModList.get().isLoaded("sodium"))try{
            config=field(type("net.caffeinemc.mods.sodium.client.config.ConfigManager"),"CONFIG");
            if(config!=null&&!(boolean)call(config,"anyOptionChanged"))call(config,"resetAllOptionsFromBindings");
        }catch(RuntimeException|LinkageError e){fail("Sodium 配置不可用",e);}
        if(ModList.get().isLoaded("iris"))try{
            Class<?> iris=type(API);
            irisConfig=call(iris,"getIrisConfig");
            enabled=baseEnabled=(boolean)call(irisConfig,"areShadersEnabled");
            pack=basePack=text(((Optional<?>)call(irisConfig,"getShaderPackName")).orElse(null));
            packs=(List<?>)call(call(iris,"getShaderpacksDirectoryManager"),"enumerate");
            Object active=((Optional<?>)call(iris,"getCurrentPack")).orElse(null);
            if(active!=null){
                menu=call(active,"getMenuContainer");
                Object languageMap=call(active,"getLanguageMap");
                for(String code:List.of("en_us",minecraft.getLanguageManager().getSelected())){
                    if(call(languageMap,"getTranslations",code) instanceof Map<?,?> values)
                        values.forEach((k,v)->lang.put(text(k),text(v)));
                }
            }
        }catch(RuntimeException|LinkageError e){fail("Iris 配置不可用",e);}
    }
    private static Item link(String title,String desc,String value,Runnable action){
        return new Item(title,desc,value,true,false,-1,d->action.run(),null);
    }
    private void stage(Object o,Object v){
        if(Objects.equals(call(o,"getValidatedValue"),v))edits.remove(o);else edits.put(o,v);
        refresh();
    }
    private Item sodium(Object opt,String group){
        String title=text(call(opt,"getName"));
        String desc=(group.isBlank()?"":group+"   /   ")+text(call(opt,"getTooltip"));
        boolean on=(boolean)call(opt,"isEnabled");
        if(opt.getClass().getSimpleName().equals("ExternalButtonOption")){
            return new Item(title,desc,"打开",on,false,-1,dir->external(call(opt,"getCurrentScreenConsumer")),null);
        }
        Object current=edits.getOrDefault(opt,call(opt,"getValidatedValue"));
        boolean changed=edits.containsKey(opt);
        if(current instanceof Boolean b)return new Item(title,desc,bool(b),on,changed,-1,dir->stage(opt,!b),null);
        if(current instanceof Integer value){
            Object validator=call(opt,"getSteppedValidator");
            int min=(int)call(validator,"min"),max=(int)call(validator,"max"),step=Math.max(1,(int)call(validator,"step"));
            int count=(max-min)/step;
            double ratio=count<=0?0:(value-min)/(double)(step*count);
            return new Item(title,desc,text(call(opt,"formatValue",value)),on&&count>0,changed,ratio,
                dir->stage(opt,Math.clamp((long)value+dir*step,min,max)),
                f->stage(opt,min+(int)Math.round(count*f)*step));
        }
        if(current instanceof Enum<?> e){
            var choices=new ArrayList<Object>();
            for(Object v:e.getDeclaringClass().getEnumConstants())if((boolean)call(opt,"isValueAllowed",v))choices.add(v);
            return new Item(title,desc,text(call(opt,"getElementName",current)),on&&!choices.isEmpty(),changed,-1,
                dir->stage(opt,choices.get(Math.floorMod(choices.indexOf(current)+dir,choices.size()))),null);
        }
        throw new IllegalStateException(opt.getClass().getName());
    }
    @SuppressWarnings("unchecked")
    private void external(Object consumer){
        if(dirty()){status="请先应用或还原更改";paint();return;}
        ((Consumer<Screen>)consumer).accept(this);
    }
    private void sodiumPages(){
        for(Object mod:(List<?>)call(config,"getModOptions")){
            String source=text(call(mod,"name"));
            for(Object page:(List<?>)call(mod,"pages")){
                String name=switch(text(call(page,"name"))){
                    case "General" -> "常规";
                    case "Quality" -> "画质";
                    case "Performance" -> "性能";
                    case "Advanced" -> "高级";
                    case "Settings" -> "附加设置";
                    default -> text(call(page,"name"));
                };
                var items=new ArrayList<Item>();
                for(Object group:(List<?>)call(page,"groups")){
                    for(Object opt:(List<?>)call(group,"options")){
                        try{items.add(sodium(opt,text(call(group,"name"))));}
                        catch(RuntimeException e){
                            items.add(link(text(call(opt,"getName")),"使用原生控件编辑此选项。","原生",()->original(false)));
                        }
                    }
                }
                if(!items.isEmpty())groups.add(new Group(name,source,items));
            }
        }
    }
    private String tr(String key,String fallback){return lang.getOrDefault(key,fallback);}
    private void shader(String key,String original,String next){
        if(original.equals(next))shaders.remove(key);else shaders.put(key,next);
        refresh();
    }
    private void openSub(String id){path.push(id);index=0;scroll.reset();refresh();}
    private void irisPages(){
        var list=new ArrayList<Item>();
        list.add(new Item("启用光影","应用后 Iris 会重新加载渲染管线。",bool(enabled),true,enabled!=baseEnabled,-1,
            dir->{enabled=!enabled;refresh();},null));
        for(Object entry:packs){
            String file=text(entry);
            list.add(new Item(file,"应用选中的光影包后，可在光影参数中调整其分级选项。",file.equals(pack)?"已选择":"选择",
                true,file.equals(pack)&&!pack.equals(basePack),-1,dir->{
                    if(!shaders.isEmpty()&&!file.equals(pack)){status="请先应用或还原光影参数";paint();return;}
                    pack=file;enabled=true;refresh();
                },null));
        }
        list.add(link("光影包文件夹","打开客户端的 shaderpacks 文件夹。","打开",
            ()->net.minecraft.Util.getPlatform().openPath((java.nio.file.Path)call(type(API),"getShaderpacksDirectory"))));
        groups.add(new Group("光影包","IRIS",list));
        if(menu==null||!pack.equals(basePack)||!enabled)return;
        String sub=path.peek();
        Object node=sub==null?field(menu,"mainScreen"):((Map<?,?>)field(menu,"subScreens")).get(sub);
        if(node==null){path.clear();node=field(menu,"mainScreen");}
        var options=new ArrayList<Item>();
        if(sub!=null)options.add(link("返回上一级",sub,"←",this::up));
        for(Object entry:(List<?>)field(node,"elements")){
            if(entry==null)continue;
            switch(entry.getClass().getSimpleName()){
                case "OptionMenuLinkElement" -> {
                    String target=text(field(entry,"targetScreenId"));
                    options.add(link(tr("screen."+target,target),tr("screen."+target+".comment",target),"进入  →",()->openSub(target)));
                }
                case "OptionMenuProfileElement" -> {
                    Map<String,Object> profiles=new LinkedHashMap<>();
                    call(field(entry,"profiles"),"forEach",(BiConsumer<String,Object>)profiles::put);
                    for(var profile:profiles.entrySet()){
                        String id=profile.getKey();
                        options.add(link(tr("profile."+id,id),"光影预设 · 应用后生效","选用",()->{
                            ((Map<?,?>)field(profile.getValue(),"optionValues")).forEach((k,v)->shaders.put(text(k),text(v)));refresh();
                        }));
                    }
                }
                case "OptionMenuBooleanOptionElement","OptionMenuStringOptionElement" -> {
                    boolean toggle=entry.getClass().getSimpleName().contains("Boolean");
                    String id=text(field(entry,"optionId"));
                    String original=text(call(call(entry,"getAppliedOptionValues"),toggle?"getBooleanValueOrDefault":"getStringValueOrDefault",id));
                    String now=shaders.getOrDefault(id,original);
                    var values=toggle?List.of("false","true"):(List<?>)call(field(entry,"option"),"getAllowedValues");
                    int at=Math.max(0,values.indexOf(now)),count=values.size();
                    boolean slider=!toggle&&(boolean)field(entry,"slider")&&count>1;
                    String label=toggle?bool(Boolean.parseBoolean(now)):tr("value."+id+"."+now,now);
                    options.add(new Item(tr("option."+id,id),tr("option."+id+".comment",id),label,count>1,shaders.containsKey(id),
                        slider?(double)at/(count-1):-1,dir->shader(id,original,text(values.get(Math.floorMod(at+dir,count)))),
                        slider?f->shader(id,original,text(values.get((int)Math.round(f*(count-1))))):null));
                }
            }
        }
        if(!options.isEmpty())groups.add(new Group(sub==null?"光影参数":tr("screen."+sub,sub),"IRIS",options));
    }
    private boolean irisChanged(){return enabled!=baseEnabled||!pack.equals(basePack)||!shaders.isEmpty();}
    private boolean dirty(){return !edits.isEmpty()||irisChanged();}
    private void apply(){
        if(!dirty())return;
        try{
            if(!edits.isEmpty()){
                if((boolean)call(config,"anyOptionChanged")){status="原生设置有未保存的更改，请先处理";paint();return;}
                edits.forEach((opt,value)->call(opt,"modifyValue",value));
                call(config,"applyAllOptions");edits.clear();
            }
            if(irisChanged()){
                if(!pack.equals(basePack))call(irisConfig,"setShaderPackName",pack);
                queue().putAll(shaders);
                var api=call(type("net.irisshaders.iris.api.v0.IrisApi"),"getInstance");
                call(call(api,"getConfig"),"setShadersEnabledAndApply",enabled);
                shaders.clear();
            }
            status="已应用";read();refresh();
        }catch(RuntimeException|LinkageError e){
            if(config!=null)call(config,"resetAllOptionsFromBindings");
            fail("设置应用失败",e);paint();
        }
    }
    @SuppressWarnings("unchecked")
    private Map<String,String> queue(){return (Map<String,String>)call(type(API),"getShaderPackOptionQueue");}
    private void original(boolean iris){
        if(dirty()){status="请先应用或还原更改";paint();return;}
        nativeOnly=true;
        try{
            Screen screen=iris?(Screen)type(IRIS).getConstructor(Screen.class).newInstance(this):(Screen)call(type(SOD),"createScreen",this);
            minecraft.setScreen(screen);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){fail("原生界面不可用",ex);paint();}
        finally{nativeOnly=false;}
    }
    private boolean iris(){return !groups.isEmpty()&&groups.get(tab).source.equals("IRIS");}
    private void refresh(){
        groups.clear();closing=false;
        if(config!=null)try{sodiumPages();}catch(RuntimeException e){fail("Sodium 菜单不可用",e);}
        if(irisConfig!=null)try{irisPages();}catch(RuntimeException e){fail("Iris 菜单不可用",e);}
        if(groups.isEmpty())groups.add(new Group("兼容模式",irisFirst?"IRIS":"SODIUM",List.of(link("打开原生设置",status,"进入",()->original(irisFirst)))));
        if(!initialized){
            initialized=true;
            if(irisFirst)for(int i=0;i<groups.size();i++)if(groups.get(i).source.equals("IRIS")){tab=i;break;}
        }
        tab=Math.min(tab,groups.size()-1);categories.reveal(tab,groups.size());
        index=Math.min(index,items().size()-1);paint();
    }
    private List<Item> items(){return groups.get(tab).items;}
    private void paint(){
        if(doc==null||groups.isEmpty())return;
        Group g=groups.get(tab);
        categories.limit(groups.size());int base=categories.first();
        for(int i=0;i<9;i++){
            if(i+base>=groups.size()){cls("nav"+i,"off");continue;}
            var section=groups.get(i+base);
            cls("nav"+i,"gNav"+(i+base==tab?" on":""));
            label("seq"+i,String.format(Locale.ROOT,"%02d",base+i+1));
            label("title"+i,cut(section.name,17));label("source"+i,cut(section.source,22));
        }
        label("crumb2",g.source.toUpperCase(Locale.ROOT)+"    /    "+(tab+1)+"    /    "+groups.size());
        label("groupTitle",cut(g.name,35));label("pack",irisConfig==null?"SODIUM":!enabled?"Iris  /  光影关闭":pack.isBlank()?"未选择光影包":cut(pack,52));
        var current=items().get(index);
        label("kind",g.source.toUpperCase(Locale.ROOT)+"   /   "+(index+1)+" OF "+items().size());
        label("picked",cut(current.name,44));label("explain",cut(current.info,380));
        label("msg",!status.isEmpty()?status:dirty()?"待应用":"");
        scroll.limit(items().size());int first=scroll.first();
        for(int i=0;i<10;i++){
            if(first+i>=items().size()){cls("opt"+i,"off");continue;}
            Item row=items().get(first+i);
            cls("opt"+i,"gOption"+(first+i==index?" focused":"")+(row.dirty?" changed":"")+(row.enabled?"":" disabled")+(row.drag!=null?" range":""));
            label("name"+i,cut(row.name,34));label("value"+i,cut(row.value,16));
            cls("slider"+i,row.drag!=null?"gSlide":"off");
            if(row.drag!=null)doc.getElementById("progress"+i).setInlineStyleProperty("width",Math.round(1000*row.ratio)/10.0+"%");
        }
        doc.markDirty(7);
    }
    private void changeTab(int t){
        tab=Math.floorMod(t,groups.size());categories.reveal(tab,groups.size());index=0;scroll.reset();status="";closing=false;paint();
    }
    private void select(int row,int dir){
        if(row<0||scroll.first()+row>=items().size())return;index=scroll.first()+row;closing=false;status="";
        Item option=items().get(index);
        if(dir!=0&&option.enabled)option.change.accept(dir);else paint();
    }
    private void page(int dir){index=scroll.shift(dir*9,items().size());paint();}
    private void up(){
        if(iris()&&tab==groups.size()-1&&!path.isEmpty()){path.pop();index=0;scroll.reset();refresh();return;}
        if(dirty()&&!closing){closing=true;status="再按一次返回以放弃更改";paint();return;}
        minecraft.setScreen(parent);
    }
    @Override public void onClose(){up();}
    @Override protected void init(){
        super.init();bindPage();
    }
    private void bindPage(){
        scroll.reset();doc=getLinkedDocument();if(doc==null)return;
        gen=doc.getRefreshGeneration();
        bind("navBack",this::up);bind("navDone",this::up);
        bind("apply",this::apply);
        bind("native",()->original(iris()));bind("undo",()->{edits.clear();shaders.clear();enabled=baseEnabled;pack=basePack;status="已还原";refresh();});
        var drag=new SettingsDrag(doc);
        for(int i=0;i<10;i++){
            int n=i;
            if(i<9)bind("nav"+i,()->changeTab(categories.first()+n));
            bind("opt"+i,()->select(n,0));bind("minus"+i,()->select(n,-1));bind("plus"+i,()->select(n,1));
            bind("value"+i,()->select(n,1));
            drag.bind("slider"+i,(ratio,release)->{
                int idx=scroll.first()+n;if(idx>=items().size())return;
                var item=items().get(idx);if(!item.enabled||item.drag==null)return;
                index=idx;status="";item.drag.accept(ratio);
            });
        }
        if(!dirty())read();
        refresh();
    }
    @Override public void tick(){
        super.tick();if(doc!=null&&doc.getRefreshGeneration()!=gen)bindPage();
    }
    @Override public void removed(){
        var old=doc;doc=null;super.removed();AfterglowUI.retire(old);
    }
    private final SmoothList categories=new SmoothList(8,83,"scrollNav");
    private final SmoothList scroll=new SmoothList(9,80,"scrollRows");
    @Override public void render(net.minecraft.client.gui.GuiGraphics graphics,int x,int y,float delta){
        categories.frame(doc,this::paint);
        scroll.frame(doc,this::paint);
        super.render(graphics,x,y,delta);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(dy==0||doc==null)return false;
        if(x<width*.19){
            categories.shift(-dy,groups.size());paint();
        }else{index=scroll.shift(-dy,items().size());paint();}
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        switch(key){
            case 256 -> up();
            case 293 -> original(iris());
            case 81,69 -> changeTab(tab+(key==81?-1:1));
            case 264,265 -> {index=Math.clamp(index+(key==264?1:-1),0,items().size()-1);scroll.reveal(index,items().size());paint();}
            case 266,267 -> page(key==266?-1:1);
            case 263,262,32 -> select(index-scroll.first(),key==263?-1:1);
            case 257,335 -> {if((mods&2)!=0)apply();else select(index-scroll.first(),1);}
            default -> {return super.keyPressed(key,scan,mods);}
        }
        return true;
    }
}
