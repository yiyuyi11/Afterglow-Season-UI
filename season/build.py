"""JDK 21, NeoForge 21.1.268 remapped development classpath (one entry per line)."""
import os, subprocess, sys, tempfile, zipfile
from pathlib import Path
here=Path(__file__).resolve().parent
project=here.parent
cp=os.pathsep.join(Path(sys.argv[1]).read_text(encoding="utf-8-sig").splitlines())
aui=Path(sys.argv[2]).resolve()
if not aui.is_file():raise SystemExit("Pass the ApricityUI 1.3.2 jar as second argument")
for name,src,out in [('season_protocol','src','dist/Season/season-protocol-0.1.1.jar'),('afterglow_ui','ui','dist/Season/afterglow-ui-0.1.0.jar'),('season_fixture','test','build/season/fixture.jar')]:
    target=project/out
    target.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp)
        args=root/'cp.args'
        jmapi=here/'journeymap-api-2.0.0.jar'
        extra=(os.pathsep+str(aui)+os.pathsep+str(project/'dist/Season/season-protocol-0.1.1.jar')+(os.pathsep+str(jmapi) if jmapi.is_file() else '')) if src=='ui' else ''
        classpath=cp+extra
        args.write_text('-cp "'+classpath.replace(chr(92),'/')+'"',encoding='utf-8')
        subprocess.run(['javac','@'+str(args),'-proc:none','-processorpath',str(root),'--release','21','-encoding','UTF-8','-d',root,*sorted((here/src).glob('*.java'))],check=True)
        with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED) as z:
            z.writestr('META-INF/neoforge.mods.toml',(here/('ui' if src=='ui' else 'src')/'neoforge.mods.toml').read_text(encoding="utf-8-sig").replace('season_protocol','season_fixture' if src=='test' else 'season_protocol'))
            for f in root.rglob('*.class'):z.write(f,f.relative_to(root))
            if src!='test':
                z.write(project/'LICENSE','LICENSE')
            if src=='ui':
                for f in (here/'assets').rglob('*'):
                    if f.is_file():z.write(f,f.relative_to(here))
