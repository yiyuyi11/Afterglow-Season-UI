"""Run with JDK 21. Exercise the actual draft class against a small in-memory Options fixture."""
from pathlib import Path
import tempfile
import subprocess

source = Path(__file__).resolve().parents[1]/"ui"/"ClientPreferences.java"
with tempfile.TemporaryDirectory() as work:
    folder=Path(work)
    instance=folder/"OptionInstance.java"
    instance.write_text("""package net.minecraft.client;
public class OptionInstance<T> {
    private T value;
    public int writes;
    public OptionInstance(T value){this.value=value;}
    public T get(){return value;}
    public void set(T next){value=next;writes++;}
}
""",encoding="utf8")
    opts=folder/"Options.java"
    fields=[]
    for kind,initial,names in [
        ("Boolean","false","bobView enableVsync entityShadows invertYMouse autoJump toggleSprint toggleCrouch chatColors chatLinks showSubtitles"),
        ("Integer","70","fov"),
        ("Double","0.533","gamma sensitivity chatOpacity chatScale")]:
        for n in names.split():
            fields.append(f"private final OptionInstance<{kind}> {n}=new OptionInstance<>({initial});")
            fields.append(f"public OptionInstance<{kind}> {n}(){{return {n};}}")
    opts.write_text("package net.minecraft.client; public class Options {public int saves; public void save(){saves++;}"+"\n".join(fields)+"}",encoding="utf8")
    test=folder/"DraftTest.java"
    test.write_text("""package dev.afterglow.ui;
public class DraftTest {
    public static void main(String[] args){
        var o=new net.minecraft.client.Options();
        var p=new ClientPreferences(o);
        p.slide("fov",0.2);
        assert p.label("fov").equals("46°") && o.fov().get()==70;
        p.slide("fov",0.85);
        assert p.label("fov").equals("98°") && o.fov().get()==70;
        p.slide("fov",0.5);
        assert !p.dirty("fov");
        p.adjust("fov",1);
        assert p.dirty("fov") && o.fov().get()==70;
        p.adjust("fov",-1);
        p.apply(o);
        assert o.saves==0 && !p.dirty("fov");
        p.adjust("invert",1);
        p.adjust("gamma",1);
        o.chatScale().set(0.375);
        p.apply(o);
        assert o.invertYMouse().get() && o.gamma().get()==0.58;
        assert o.sensitivity().writes==0 && o.chatScale().get()==0.375;
        assert o.saves==1 && !p.dirty("gamma");
        for(int i=0;i<100;i++){p.adjust("fov",1);p.adjust("opacity",-1);}
        p.apply(o);
        assert o.fov().get()==110 && o.chatOpacity().get()==0.0;
        p.apply(o);
        assert o.saves==2;
        System.out.println("PASS draft rollback, bounds, native edits and selective writes");
    }
}
""",encoding="utf8")
    subprocess.run(["javac","--release","21","-encoding","UTF-8","-d",work,instance,opts,source,test],check=True)
    subprocess.run(["java","-ea","-cp",work,"dev.afterglow.ui.DraftTest"],check=True)
