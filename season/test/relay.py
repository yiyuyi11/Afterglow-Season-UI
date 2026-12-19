"""Gateway-only regression checks. No client data or real credentials."""
from pathlib import Path
import sys,uuid,tempfile
root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root))
from hub import Hub
with tempfile.TemporaryDirectory() as tmp:
    hub=Hub(Path(tmp),root/"pack")
    names=["Aster","Cedar","Other"]
    ids=[str(uuid.uuid4()) for _ in names]
    tx=str(uuid.uuid4())
    def send(i,op="sync",peer="",text="",mid=""):
        return hub.handle("srv-tech" if i==1 else "srv-aero",
            dict(op="comms",action=op,season=hub.season,uid=ids[i],name=names[i],
                peer=peer,channel="global",text=text,ids={},id=mid,tx=tx,
                item={"item":"minecraft:diamond","name":"Diamond","count":3}))
    for i in range(3):send(i)
    assert send(0,"lookup","cedar")["peer"]==ids[1]
    assert "error" in send(0,"lookup","missing")
    assert "error" in send(1,"prepare",ids[1])
    send(0,"whisper",ids[1],"isolated message")
    assert send(1)["unreadDM"]==1
    assert send(2,"thread",ids[0])["private"]==[]
    assert not send(2)["chat"] and not send(1)["chat"]
    assert send(1,"thread",ids[0])["private"][0]["body"]=="isolated message"
    assert send(1)["unreadDM"]==0
    assert send(0,"prepare",ids[1])["prepared"]
    mid=send(0,"commit",ids[1])["posted"]
    hub.db.close()
    hub=Hub(Path(tmp),root/"pack")
    assert send(0,"commit",ids[1])["posted"]==mid
    assert send(2,"claim",mid=mid)["parcels"]==[]
    assert len(send(1)["parcels"])==1
    assert send(1,"claim",mid=mid)["states"][mid]["owner"]=="srv-tech"
    assert send(1,"ack",mid=mid)["states"][mid]["owner"]=="done"
    assert send(1,"claim",mid=mid)["states"][mid]["owner"]=="done"
    assert mid not in send(1,"delete",mid=mid)["states"]
    assert not send(1)["parcels"]
    hub.db.close()
print("PASS private thread isolation, unread, offline arrival, duplicate commit, claim and delete")
