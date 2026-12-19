"""SQLite relay state transitions. The real ItemStack codecs run on NeoForge."""
import json,sys,tempfile,uuid
from pathlib import Path
base=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(base))
from hub import Hub
with tempfile.TemporaryDirectory() as tmp:
    h=Hub(Path(tmp),base/'pack')
    users=[str(uuid.uuid4()) for _ in range(3)]
    def op(i,action,**kw):
        return h.handle("srv-tech" if i else "srv-aero",dict(op="comms",season=h.season,
            uid=users[i],name="user"+str(i),channel="global",id="",ids={},action=action,cargo=2,**kw))
    for i,uid in enumerate(users):
        op(i,"sync")
        state=h.wallet(uid)
        state["points"]=100
        with h.db:h.db.execute("INSERT OR REPLACE INTO players VALUES(?,?,?)",(h.season,uid,json.dumps(state)))
    def listing(price):
        tx=str(uuid.uuid4())
        op(0,"commit",price=price,tx=tx,item=dict(item="minecraft:diamond",count=1,nbt="test"))
        return uuid.UUID(tx).hex
    try:
        k=listing(90)
        assert "nbt" not in op(1,"market")["orders"][0]["item"]
        assert k in op(1,"buy",order=k)["inspect"]
        assert "error" in op(1,"buy",order=k,checked=[])
        assert "error" in op(1,"cancel",order=k)
        assert "error" in op(0,"buy",order=k,checked=[k])
        assert "receipt" in op(1,"buy",order=k,checked=[k])
        for i in (1,2):assert "error" in op(i,"buy",order=k,checked=[k])
        assert "error" in op(0,"cancel",order=k)
        assert len(op(1,"sync")["parcels"])==1
        assert not op(2,"sync")["parcels"]
        second=listing(95)
        assert "error" in op(1,"buy",order=second,checked=[second])
        assert "receipt" in op(0,"cancel",order=second)
        assert "error" in op(0,"cancel",order=second)
        assert len(op(0,"sync")["parcels"])==1
        assert [h.wallet(uid)["points"] for uid in users]==[190,10,100]
    finally:h.db.close()
print("PASS purchases, unsupported environment, insufficient balance, duplicate settlement, cancel, wallet conservation")
