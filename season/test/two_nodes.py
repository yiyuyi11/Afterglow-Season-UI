"""Dev-only smoke test with two real NeoForge servers and a synthetic player fixture."""
from pathlib import Path
import json,os,sys,subprocess as sp,time,shutil,tempfile,sqlite3
project=Path(__file__).resolve().parents[2]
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
    launch("hub",[sys.executable,'-B',str(project/'season/hub.py')])
    wait(lambda:(folder/'hub/state/keys.json').exists() and 'ready' in log('hub'),'hub',10)
def send(n,verb):
    s=processes[n].stdin
    s.write(('fixture_'+verb+'\n').encode());s.flush()
def state():
    with sqlite3.connect(folder/'hub/state/ledger.sqlite') as conn:
        row=conn.execute('select state from players').fetchone()
        return json.loads(row[0]) if row else {}
def receipt_count():
    with sqlite3.connect(folder/'hub/state/ledger.sqlite') as conn:
        return conn.execute('select count(*) from receipts').fetchone()[0]
try:
    (folder/'hub').mkdir()
    hub()
    keys=json.loads((folder/'hub/state/keys.json').read_text())
    for idx,n in enumerate(nodes):
        d=folder/n
        for name in ['config','mods','tmp','home','world/datapacks']:(d/name).mkdir(parents=True)
        if idx==0:
            for file in (src/'mods').glob('*.jar'):
                if not file.name.startswith(('vss','twilightforest')):shutil.copy(file,d/'mods')
            shutil.copy(project/'build/skytrial/run-core/instance/Afterglow-Planets.zip',d/'world/datapacks')
        shutil.copy(project/'dist/Season/season-protocol-0.1.1.jar',d/'mods')
        shutil.copy(project/'build/season/fixture.jar',d/'mods')
        cfg=dict(node=n,token=keys[n],season='frost_pilot_01',port=28478,mirror=True)
        (d/'config/season-node.json').write_text(json.dumps(cfg))
        args=(src/'java.args').read_text(encoding='utf-8-sig').replace(src.as_posix(),d.as_posix())
        args='\n'.join(line for line in args.splitlines() if '-Dafterglow.' not in line)
        (d/'java.args').write_text('"-Dseason.trace=true"\n'+args.replace('-Xmx2230m','-Xmx1900m').replace('ProcessorCount=6','ProcessorCount=4'),encoding='utf-8')
        (d/'server.properties').write_text(f"""server-ip=127.0.0.1
server-port={28479+idx}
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
    send(a,'muted');send(a,'chat')
    wait(lambda:'ORBIT-READY' in log(b),'chat a -> b',12)
    assert 'DO-NOT-RELAY' not in log(b)
    send(b,'flight')
    wait(lambda:receipt_count()>=1,'wrong node receipt',10)
    assert not state()['done'] and not any(state()['progress'].values())
    send(a,'flight');send(a,'gear')
    wait(lambda:state().get('points')==100,'aero reentry and Create gears',12)
    processes.pop("hub").terminate()
    time.sleep(1)
    send(b,'tech')
    wait(lambda:len(list((folder/b/'season-outbox').rglob('*.json')))>0,'offline spool',10)
    hub()
    wait(lambda:state().get('points')==700,'joint reward after reconnect',15)
    send(b,'status');send(a,'status')
    wait(lambda:all('"points":700' in log(n) for n in nodes),'same wallet on both nodes',12)
    send(a,'buy');send(b,'buy')
    wait(lambda:receipt_count()>=6 and all('Season result "buy"' in log(n) for n in nodes),'dual redemption',12)
    assert state()['points']==300 and state()['owned']
    send(a,'flight');send(b,'tech')
    wait(lambda:receipt_count()>=8,'repeat completion',10)
    assert state()['points']==300
    print('PASS',json.dumps(state()),flush=True)
finally:
    for n,p in processes.items():
        if n!='hub' and p.poll() is None:
            try:p.stdin.write(b'stop\n');p.stdin.flush()
            except BrokenPipeError:pass
    for n,p in processes.items():
        if n=='hub':p.terminate()
        try:p.wait(timeout=25)
        except sp.TimeoutExpired:p.terminate()
