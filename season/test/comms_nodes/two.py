"""Dev-only smoke test with two real NeoForge servers and a synthetic player fixture."""
from pathlib import Path
import json,os,sys,subprocess as sp,time,shutil,tempfile,sqlite3
project=Path(sys.argv[2]).resolve()
ui=Path(__file__).resolve().parents[3]
src=Path(sys.argv[1]).resolve()
folder=Path(tempfile.mkdtemp(dir=project/'build/season'))
print(folder,flush=True)
nodes=['srv-aero','srv-tech']
processes={}
def wait(fn,label,timeout=100):
    end=time.monotonic()+timeout
    while not fn():
        if time.monotonic()>end or any(p.poll()!=None for p in processes.values()):
            raise RuntimeError(label)
        time.sleep(.3)
    print('PASS',label,flush=True)
def log(n):
    return (folder/n/'test.log').read_text(encoding='utf8',errors='replace')
def launch(name,cmd):
    d=folder/name
    with (d/'test.log').open('ab') as f:
        processes[name]=sp.Popen(cmd,cwd=d,stdout=f,stderr=sp.STDOUT,stdin=sp.PIPE,creationflags=sp.CREATE_NO_WINDOW,env={k:v for k,v in os.environ.items() if k not in ('MOD_CLASSES','JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','_JAVA_OPTIONS')})
def hub():
    launch("hub",[sys.executable,'-B',str(ui/'season/hub.py'),'--port','28618'])
    wait(lambda:(folder/'hub/state/keys.json').exists() and 'ready' in log('hub'),'hub',10)
def send(n,verb):
    s=processes[n].stdin
    s.write(('fixture_'+verb+'\n').encode());s.flush()
try:
    (folder/'hub').mkdir()
    hub()
    keys=json.loads((folder/'hub/state/keys.json').read_text())
    for idx,n in enumerate(nodes):
        d=folder/n
        for name in ['config','mods','tmp','home','world/datapacks']:(d/name).mkdir(parents=True)
        shutil.copytree(ui/'season/example/field-season',d/'world/datapacks/field-season')
        shutil.copy(ui/'release/common/season-protocol-0.1.1.jar',d/'mods')
        shutil.copy(Path(sys.argv[3]).resolve(),d/'mods')
        cfg=dict(node=n,token=keys[n],season='frost_pilot_01',port=28618,mirror=True)
        (d/'config/season-node.json').write_text(json.dumps(cfg))
        args=(src/'java.args').read_text(encoding='utf-8-sig').replace(src.as_posix(),d.as_posix())
        args='\n'.join(line for line in args.splitlines() if '-Dafterglow.' not in line)
        (d/'java.args').write_text('"-Dseason.trace=true"\n'+args.replace('-Xmx1900m','-Xmx900m').replace('ProcessorCount=6','ProcessorCount=4'),encoding='utf-8')
        (d/'server.properties').write_text(f"""server-ip=127.0.0.1
server-port={28619+idx}
enable-rcon=false
enable-query=false
online-mode=true
white-list=true
enforce-whitelist=true
view-distance=3
simulation-distance=3
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
level-seed=656
""")
        launch(n,['java','@java.args'])
    a,b=nodes
    wait(lambda:all('Season connected' in log(n) for n in nodes),'two NeoForge servers',140)
    def do(n,verb):
        time.sleep(.45)
        send(n,verb)
    def check(n,term):
        old=log(n).count(term)
        do(n,'inspect' if 'MAILINV' in term else 'mail')
        wait(lambda:log(n).count(term)>old,n+" "+term,12)
    do(a,'say')
    time.sleep(1.2)
    check(b,'FLIGHT-LIVE')
    do(a,'read')
    check(b,'"trial_01_2":{"read":true')
    do(b,'discard')
    do(a,'full')
    do(a,'claim')
    time.sleep(1.5)
    check(a,'MAILINV 0 red=0')
    do(b,'claim')
    time.sleep(1)
    check(b,'MAILINV 0 red=0')
    do(a,'free')
    do(a,'claim')
    time.sleep(2)
    check(a,'MAILINV 8 red=0')
    check(b,'"trial_01_0":{"read":true,"owner":"done"')
    do(b,'bulk')
    time.sleep(2)
    check(b,'MAILINV 0 red=8')
    do(a,'bulk')
    time.sleep(1)
    check(a,'MAILINV 8 red=0')
    with sqlite3.connect(folder/'hub/state/ledger.sqlite') as db:
        assert db.execute("select gone from mailbox where mid='trial_01_2'").fetchone()==(1,)
    print("PASS shared mail and chat")
finally:
    for n,p in processes.items():
        if n!='hub' and p.poll() is None:
            try:p.stdin.write(b'stop\n');p.stdin.flush()
            except BrokenPipeError:pass
    for n,p in processes.items():
        if n=='hub':p.terminate()
        try:p.wait(timeout=25)
        except sp.TimeoutExpired:p.terminate()
