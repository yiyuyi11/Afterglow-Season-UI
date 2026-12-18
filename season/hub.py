"""Single-host pilot. No public listeners, packages or database service required."""
import argparse, datetime as dt, hmac, json, secrets, sqlite3, time, uuid
from pathlib import Path
from http.server import BaseHTTPRequestHandler, HTTPServer

NODES={"srv-aero":"航空学","srv-tech":"生电"}
def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))

class Hub:
    def __init__(self,root,pack):
        root.mkdir(parents=True,exist_ok=True)
        keys=root/"keys.json"
        if not keys.exists():
            with keys.open("x") as f:json.dump({n:secrets.token_hex(32) for n in NODES},f)
        self.keys=read(keys)
        base=pack/"data/season_protocol"
        self.manifest=m=read(base/"season/season_manifest.json")
        self.season=m["season_id"]
        self.offer=m["offer"]
        self.start,self.end=[dt.datetime.fromisoformat(m["schedule"][k].replace("Z","+00:00")).timestamp() for k in ("start_utc","end_utc")]
        self.quests=[read(p) for p in sorted((base/"quest").glob("*.json"))]
        self.events=[]
        self.rates={}
        self.seq=0
        self.epoch=uuid.uuid4().hex
        self.db=sqlite3.connect(root/"ledger.sqlite")
        self.db.executescript("""
        PRAGMA journal_mode=WAL;
        CREATE TABLE IF NOT EXISTS players(season TEXT,uid TEXT,state TEXT,PRIMARY KEY(season,uid));
        CREATE TABLE IF NOT EXISTS receipts(node TEXT,tx TEXT,body TEXT,result TEXT,PRIMARY KEY(node,tx));
        """)
        ids=set()
        if self.start>=self.end or not 0<self.offer["cost"]<=10000000:raise ValueError("schedule/offer")
        for q in self.quests:
            if not q["objectives"] or q["quest_id"] in ids:raise ValueError("quest")
            ids.add(q["quest_id"])
            seen=set()
            for o in q["objectives"]:
                if o["id"] in seen or o["target"]<=0 or not set(o["allowed_servers"])<=set(NODES)|{"*"}:raise ValueError("objective")
                seen.add(o["id"])
            for reward in q["rewards"]:
                if reward["kind"]!="currency" or reward["id"]!="season_protocol:protocol_point" or reward["amount"]<0:raise ValueError("reward")
    def publish(self,node,text,uid=""):
        self.seq+=1
        self.events.append(dict(seq=self.seq,node=node,text=text,uid=uid,at=time.time()))
        self.events=self.events[-256:]
    def handle(self,node,msg):
        op=msg["op"]
        now=time.time()
        if op=="poll":
            cursor=int(msg["cursor"]) if msg.get("epoch")==self.epoch else self.seq
            return dict(epoch=self.epoch,cursor=self.seq,season=self.season,
                watch=[o["event_type"]+"|"+o["filter"] for q in self.quests for o in q["objectives"]],
                events=[e for e in self.events if e["seq"]>cursor and e["node"]!=node and now-e["at"]<20])
        uid=str(uuid.UUID(msg["uid"]))
        if op=="chat":
            window=[t for t in self.rates.get(uid,[]) if now-t<5]
            if len(window)>=3:return {"error":"频道限流"}
            self.rates[uid]=window+[now]
            text=" ".join(msg["text"].split())[:180].replace("§","")
            if not text or text.startswith("/"):raise ValueError("invalid chat")
            self.publish(node,"["+NODES[node]+"] "+msg["name"][:16]+" › "+text)
            return {}
        if op not in ("event","status","buy"):raise ValueError("op")
        if msg.get("season")!=self.season:return {"error":"赛季不一致"}
        active=self.start<=now<self.end
        if not active and op!="status":return {"error":"赛季未开放"}
        key=(self.season,uid)
        notice=""
        with self.db:
            self.db.execute("BEGIN IMMEDIATE")
            if op!="status":
                tx=str(uuid.UUID(msg["tx"]))
                body=json.dumps(msg,sort_keys=True)
                row=self.db.execute("SELECT body,result FROM receipts WHERE node=? AND tx=?",(node,tx)).fetchone()
                if row:
                    if row[0]!=body:raise ValueError("conflicting transaction")
                    return dict(json.loads(row[1]),replay=True)
            row=self.db.execute("SELECT state FROM players WHERE season=? AND uid=?",key).fetchone()
            state=json.loads(row[0]) if row else dict(points=0,owned=False,progress={},done=[])
            before=json.dumps(state,sort_keys=True)
            lines=[]; rows=[]
            for q in self.quests:
                qid=q["quest_id"]
                p=state["progress"].setdefault(qid,{})
                for o in q["objectives"]:
                    i=o["id"]
                    if op=="event" and (node in o["allowed_servers"] or "*" in o["allowed_servers"]) and (o["event_type"],o["filter"])==(msg["type"],msg["value"]):
                        p[i]=min(o["target"],p.get(i,0)+max(1,min(64,int(msg["delta"]))))
                    rows.append(dict(qid=qid,category=q.get("category_label","赛季"),zone=q.get("zone_label","联合行动"),description=q.get("description",""),reward=sum(x["amount"] for x in q["rewards"]),label=o["label"],current=p.get(i,0),target=o["target"],servers=[NODES.get(n,"通用") for n in o["allowed_servers"]],quest=q["title"]))
                    lines.append(f'{o["label"]} {p.get(i,0)}/{o["target"]}')
                if op=="event" and qid not in state["done"] and all(p.get(o["id"],0)>=o["target"] for o in q["objectives"]):
                    state["done"].append(qid)
                    state["points"]+=sum(r["amount"] for r in q["rewards"])
                    notice+=" 已完成 "+q["title"]
            if op=="buy":
                if state["owned"]:notice="已拥有"
                elif state["points"]<self.offer["cost"]:notice="积分不足"
                else:
                    state["points"]-=self.offer["cost"]
                    state["owned"]=True
                    notice="兑换成功"
            title=self.offer["title"] if state["owned"] else "未拥有"
            result=dict(ends=int(self.end),rows=rows,code=self.manifest["display"]["code"],price=self.offer["cost"],reward=self.offer["title"],title=self.manifest["display"]["title"],progress="  ·  ".join(lines),
                wallet=f'协议积分 {state["points"]}  /  {title}',notice=notice,points=state["points"],owned=state["owned"],
                offer=self.offer["title"]+"  "+str(self.offer["cost"])+" 积分",active=active)
            if op!="status":
                self.db.execute("INSERT OR REPLACE INTO players VALUES(?,?,?)",(*key,json.dumps(state)))
                self.db.execute("INSERT INTO receipts VALUES(?,?,?,?)",(node,tx,body,json.dumps(result)))
        if op!="status" and before!=json.dumps(state,sort_keys=True):self.publish(node,"[赛季] "+result["progress"]+" · "+result["wallet"],uid)
        return result

class Handler(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def do_POST(self):
        self.connection.settimeout(3)
        node=self.headers.get("X-Node","")
        if self.path!="/season" or node not in self.server.hub.keys or not hmac.compare_digest(self.headers.get("Authorization",""),"Bearer "+self.server.hub.keys[node]):
            self.send_error(403);return
        try:
            size=int(self.headers["Content-Length"])
            if not 0<size<=8192:raise ValueError()
            result=self.server.hub.handle(node,json.loads(self.rfile.read(size)))
        except (ValueError,TypeError,KeyError,AttributeError):
            self.send_error(400);return
        body=json.dumps(result,ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type","application/json; charset=utf-8")
        self.send_header("Content-Length",str(len(body)))
        self.end_headers()
        self.wfile.write(body)

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--state",type=Path,default=Path("state"))
    parser.add_argument("--pack",type=Path,default=Path(__file__).parent/"pack")
    parser.add_argument("--port",type=int,default=28478)
    args=parser.parse_args()
    with HTTPServer(("127.0.0.1",args.port),Handler) as server:
        server.hub=Hub(args.state,args.pack)
        print("Season Hub ready",args.port,flush=True)
        server.serve_forever()
