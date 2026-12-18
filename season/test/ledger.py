import sys, tempfile, uuid
from pathlib import Path
from unittest.mock import patch
base=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(base))
from hub import Hub

a,b='srv-aero','srv-tech'
with tempfile.TemporaryDirectory() as folder,patch('hub.time.time',return_value=1797593800):
    def new():return Hub(Path(folder),base/'pack')
    h=new()
    uid=str(uuid.uuid4())
    def msg(op,**kw):
        return dict(op=op,tx=str(uuid.uuid4()),uid=uid,name='pilot',season=h.season,**kw)
    gear=msg('event',type='craft',value='create:cogwheel',delta=2)
    h.handle(a,gear)
    h.db.close()
    h=new()
    assert h.handle(a,gear)['replay']
    assert h.handle(a,msg('status'))['points']==0
    try:h.handle(a,dict(gear,delta=3));raise AssertionError()
    except ValueError:pass
    assert h.handle(b,msg('buy'))['notice']=='积分不足'
    assert h.handle(a,msg('event',type='craft',value='create:cogwheel',delta=2))['points']==100
    assert h.handle(b,msg('event',type='reentry',value='minecraft:overworld',delta=1))['points']==100
    h.handle(a,msg('event',type='reentry',value='minecraft:overworld',delta=1))
    assert h.handle(b,msg('event',type='craft',value='minecraft:repeater',delta=1))['points']==700
    pay=msg('buy')
    assert h.handle(a,pay)['points']==300
    assert h.handle(a,pay)['replay']
    assert h.handle(b,msg('buy'))['notice']=='已拥有'
    assert h.handle(b,dict(msg('status'),uid=str(uuid.uuid4())))['points']==0
    for i in range(3):assert not h.handle(a,msg('chat',text='ready'))
    assert 'error' in h.handle(b,msg('chat',text='listen'))
    with patch('hub.time.time',return_value=h.end+1):
        assert not h.handle(b,msg('status'))['active']
        assert 'error' in h.handle(a,msg('buy'))
    h.db.close()
    print('PASS restart replay, conflict, limits, season window, wallet isolation, chat throttle')
