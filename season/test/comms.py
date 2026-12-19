"""Two authenticated node roles share an offline mailbox, including after a hub restart."""
import sys, tempfile, uuid
from pathlib import Path
base = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(base))
from hub import Hub

a,b = "srv-aero","srv-tech"
player = str(uuid.uuid4())
with tempfile.TemporaryDirectory() as tmp:
    hub = Hub(Path(tmp),base/"pack")
    def op(node, action="sync", user=player, channel="global", text=""):
        return hub.handle(node, dict(op="comms",season=hub.season,uid=user,
            name="Tester",channel=channel,action=action,text=text,
            ids={"parcel":True,"notice":False},id="notice" if action=="delete" else "parcel"))
    op(a,"read")
    assert op(b)["states"]["parcel"]["read"]
    op(a,"delete")
    assert "notice" not in op(b)["states"]
    op(a,"say",channel="flight",text="Approach 01")
    assert not op(b)["chat"]
    assert op(b,channel="flight")["chat"][-1]["body"]=="Approach 01"
    assert op(a,"claim")["states"]["parcel"]["owner"]==a
    hub.db.close()
    hub = Hub(Path(tmp),base/"pack")
    for action in ["claim","ack","all"]:
        assert op(b,action)["states"]["parcel"]["owner"]==a
    assert op(a,"ack")["states"]["parcel"]["owner"]=="done"
    assert op(b,"claim")["states"]["parcel"]["owner"]=="done"
    other=op(b,user=str(uuid.uuid4()))
    assert other["states"]["parcel"]=={"read":False,"owner":""}
    assert "notice" in other["states"]
    hub.db.close()
print("PASS comms restart, recipient isolation, cross-node claim, private state, channel separation")
