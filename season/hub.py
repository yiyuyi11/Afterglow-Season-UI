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
        CREATE TABLE IF NOT EXISTS directory(season TEXT,uid TEXT,name TEXT,node TEXT,updated INTEGER,PRIMARY KEY(season,uid));
        CREATE TABLE IF NOT EXISTS direct(seq INTEGER PRIMARY KEY, season TEXT, sender TEXT, recipient TEXT, body TEXT, stamp INTEGER, seen INTEGER DEFAULT 0);
        CREATE INDEX IF NOT EXISTS direct_peer ON direct(season,recipient,sender,seq);
        CREATE TABLE IF NOT EXISTS listings(season TEXT,id TEXT,seller TEXT,node TEXT,item TEXT,price INTEGER,stamp INTEGER,buyer TEXT,PRIMARY KEY(season,id));
        CREATE TABLE IF NOT EXISTS parcels(season TEXT,mid TEXT, sender TEXT,recipient TEXT,node TEXT,letter TEXT,stamp INTEGER,PRIMARY KEY(season,mid));
        CREATE INDEX IF NOT EXISTS parcel_recipient ON parcels(season,recipient,stamp);
        CREATE TABLE IF NOT EXISTS mailbox(season TEXT,uid TEXT,mid TEXT,seen INTEGER DEFAULT 0,owner TEXT DEFAULT '',gone INTEGER DEFAULT 0, PRIMARY KEY(season,uid,mid));
        CREATE TABLE IF NOT EXISTS channels(seq INTEGER PRIMARY KEY,season TEXT,channel TEXT,node TEXT,uid TEXT,name TEXT,body TEXT,stamp INTEGER);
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
    def record(self,channel,node,uid,name,body,now):
        self.db.execute("INSERT INTO channels(season,channel,node,uid,name,body,stamp) VALUES(?,?,?,?,?,?,?)",(self.season,channel,node,uid,name[:16],body,int(now)))
        self.db.execute("DELETE FROM channels WHERE seq IN (SELECT seq FROM channels WHERE season=? AND channel=? ORDER BY seq DESC LIMIT -1 OFFSET 128)",(self.season,channel))
    def wallet(self,uid):
        result=self.db.execute("SELECT state FROM players WHERE season=? AND uid=?",(self.season,uid)).fetchone()
        return json.loads(result[0]) if result else dict(points=0,owned=False,progress={},done=[])

    def market(self,node,uid,msg,now):
        sql=self.db.execute
        season=self.season
        action=msg["action"]
        if action=="commit" and "price" in msg:
            key=uuid.UUID(msg["tx"]).hex
            item=msg["item"]
            price=msg["price"]
            if not 1<=price<=99999999 or not item.get("nbt"):raise ValueError("listing")
            sql("INSERT OR IGNORE INTO listings VALUES(?,?,?,?,?,?,?,NULL)",
                (season,key,uid,node,json.dumps(item,ensure_ascii=False),price,int(now)))
            return dict(posted=key)
        if action not in ("buy","cancel"):return {}
        key=msg["order"]
        row=sql("SELECT seller,item,price FROM listings WHERE season=? AND id=? AND buyer IS NULL",(season,key)).fetchone()
        if not row:return dict(error="该商品已成交或已撤下")
        seller,raw,price=row
        if (seller==uid)!=(action=="cancel"):return dict(error="无法操作此挂单")
        if action=="buy":
            payer=self.wallet(uid)
            if payer["points"]<price:return dict(error="跨服协议积分不足")
            payee=self.wallet(seller)
            if payee["points"]+price>2000000000:return dict(error="卖家余额达到上限")
            payer["points"]-=price
            payee["points"]+=price
            for account,state in [(uid,payer),(seller,payee)]:
                sql("INSERT OR REPLACE INTO players VALUES(?,?,?)",(season,account,json.dumps(state)))
        mid="mkt_"+key
        letter=dict(id=mid,title="市场成交" if action=="buy" else "撤单退回",sender="跨服市场",group="玩家",
            subtitle="MARKET    /    DELIVERY",date=dt.datetime.fromtimestamp(now,dt.timezone.utc).strftime("%m-%d %H:%M UTC"),
            body=f"已支付 {price} 协议积分，请查收物品。" if action=="buy" else "已撤销挂单，原物品退回。",items=[json.loads(raw)])
        sql("UPDATE listings SET buyer=? WHERE season=? AND id=?",(uid,season,key))
        sql("INSERT INTO parcels VALUES(?,?,?,?,?,?,?)",(season,mid,seller,uid,node,json.dumps(letter,ensure_ascii=False),int(now)))
        return dict(receipt=letter["title"]+" · 请到邮箱领取")

    def public_orders(self,uid):
        result=[]
        for key,seller,source,raw,price,name in self.db.execute("""SELECT l.id,l.seller,l.node,l.item,l.price,d.name
               FROM listings l JOIN directory d ON d.season=l.season AND d.uid=l.seller
               WHERE l.season=? AND l.buyer IS NULL ORDER BY l.stamp DESC,l.id""",(self.season,)):
            item=json.loads(raw)
            item.pop("nbt",None)
            result.append(dict(id=key,mine=seller==uid,source=source,item=item,price=price,seller=name))
        return result

    def personal(self,node,uid,msg,now):
        season=self.season
        sql=self.db.execute
        action=msg["action"]
        sql("INSERT OR REPLACE INTO directory VALUES(?,?,?,?,?)",(season,uid,msg["name"][:16],node,int(now)))
        result={}
        if action in ("buy","cancel","market") or "price" in msg:
            if msg.get("cargo")!=2:return {"error":"请更新通讯组件"}
            if action=="prepare":
                if len(self.public_orders(uid))>=16:return {"error":"市场挂单已满"}
                return {"prepared":True,"cargo":2}
            result=self.market(node,uid,msg,now)
            if "error" in result or action=="commit":return result
        peer=msg.get("peer","")
        if action=="lookup":
            row=sql("SELECT uid FROM directory WHERE season=? AND name=? COLLATE NOCASE ORDER BY updated DESC LIMIT 1",(season,peer)).fetchone()
            if not row:return {"error":"本赛季查不到这名玩家"}
            peer=row[0]
        if peer:
            row=sql("SELECT name,node FROM directory WHERE season=? AND uid=?",(season,peer)).fetchone()
            if not row or peer==uid:return {"error":"收件人无效"}
        elif action in ("whisper","prepare","commit","thread"):
            return {"error":"请选择收件人"}
        if action in ("whisper","prepare"):
            window=[t for t in self.rates.get(uid,[]) if now-t<5]
            if len(window)>=3:return {"error":"操作过快"}
            self.rates[uid]=window+[now]
        if action=="whisper":
            text=" ".join(msg["text"].split()).replace("§","")
            if not 0<len(text)<=150:return {"error":"消息长度无效"}
            sql("INSERT INTO direct(season,sender,recipient,body,stamp) VALUES(?,?,?,?,?)",(season,uid,peer,text,int(now)))
            sql("DELETE FROM direct WHERE seq IN (SELECT seq FROM direct WHERE season=? AND sender=? AND recipient=? ORDER BY seq DESC LIMIT -1 OFFSET 128)",(season,uid,peer))
        if action=="prepare":
            count=sql("SELECT count(*) FROM parcels p LEFT JOIN mailbox m ON p.season=m.season AND m.uid=p.recipient AND m.mid=p.mid WHERE p.season=? AND p.recipient=? AND coalesce(m.gone,0)=0",(season,peer)).fetchone()[0]
            if count>=12:return {"error":"对方包裹已满，请先删除已领取的包裹"}
            return {"prepared":True,"cargo":2}
        if action=="commit":
            mid="pkg_"+uuid.UUID(msg["tx"]).hex
            item=msg["item"]
            if not 1<=item["count"]<=64:raise ValueError("parcel")
            letter=dict(id=mid,title=msg["name"][:16]+" 寄来的物品",sender=msg["name"][:16],group="玩家",subtitle="PERSONAL DELIVERY",date=dt.datetime.fromtimestamp(now,dt.timezone.utc).strftime("%m-%d %H:%M UTC"),body=msg["text"][:90],items=[item])
            sql("INSERT OR IGNORE INTO parcels VALUES(?,?,?,?,?,?,?)",(season,mid,uid,peer,node,json.dumps(letter,ensure_ascii=False),int(now)))
            return {"posted":mid}
        result["peer"]=peer
        if action in ("market","buy","cancel"):
            result.update(orders=self.public_orders(uid),balance=self.wallet(uid)["points"])
        if peer:
            result.update(peerName=row[0],peerNode=row[1])
            if action in ("thread","whisper","lookup"):
                sql("UPDATE direct SET seen=1 WHERE season=? AND sender=? AND recipient=? AND seen=0",(season,peer,uid))
            rows=sql("SELECT sender,body,stamp FROM direct WHERE season=? AND ((sender=? AND recipient=?) OR (sender=? AND recipient=?)) ORDER BY seq DESC LIMIT 20",(season,uid,peer,peer,uid)).fetchall()
            result["private"]=[dict(own=s==uid,body=b,stamp=t) for s,b,t in reversed(rows)]
        rows=sql("""SELECT d.uid,d.name,d.node,count(m.seq) AS n FROM directory d LEFT JOIN direct m
                    ON m.season=d.season AND m.sender=d.uid AND m.recipient=? AND m.seen=0
                    WHERE d.season=? AND d.uid<>? GROUP BY d.uid ORDER BY n DESC,d.updated DESC,d.name LIMIT 12""",(uid,season,uid))
        result["contacts"]=[dict(id=k,name=n,node=v,unread=c) for k,n,v,c in rows]
        result["unreadDM"]=sql("SELECT count(*) FROM direct WHERE season=? AND recipient=? AND seen=0",(season,uid)).fetchone()[0]
        parcels=sql("""SELECT p.letter,p.node FROM parcels p LEFT JOIN mailbox m ON m.season=p.season AND m.mid=p.mid AND m.uid=p.recipient
                       WHERE p.season=? AND p.recipient=? AND coalesce(m.gone,0)=0 ORDER BY p.rowid DESC LIMIT 12""",(season,uid))
        result["parcels"]=[dict(json.loads(v),source=origin) for v,origin in parcels]
        # Never expose binary component data to old nodes or ordinary UI snapshots.
        visible=[]
        for o in result["parcels"]:
            if "nbt" in o["items"][0]:
                if msg.get("cargo")!=2:continue
                if action!="all" and not (action=="claim" and msg["id"]==o["id"]):
                    o["items"][0].pop("nbt")
            visible.append(o)
        result["parcels"]=visible
        msg["ids"].update({o["id"]:True for o in visible})
        return result

    def handle(self,node,msg):
        op=msg["op"]
        now=time.time()
        if op=="poll":
            cursor=int(msg["cursor"]) if msg.get("epoch")==self.epoch else self.seq
            return dict(epoch=self.epoch,cursor=self.seq,season=self.season,
                watch=[o["event_type"]+"|"+o["filter"] for q in self.quests for o in q["objectives"]],
                events=[e for e in self.events if e["seq"]>cursor and e["node"]!=node and now-e["at"]<20])
        uid=str(uuid.UUID(msg["uid"]))
        if op=="comms":
            if msg["season"]!=self.season:return {"error":"赛季不一致"}
            action=msg["action"]
            channel=msg["channel"]
            with self.db:
                self.db.execute("BEGIN IMMEDIATE")
                if action in ("buy","claim","all") and msg.get("cargo")==2 and "checked" not in msg:
                    if action=="buy":
                        row=self.db.execute("SELECT item FROM listings WHERE season=? AND id=? AND buyer IS NULL",(self.season,msg["order"])).fetchone()
                        if not row:return {"error":"挂单已失效"}
                        return {"inspect":{msg["order"]:json.loads(row[0])}}
                    entries=self.db.execute("""SELECT p.mid,p.letter FROM parcels p LEFT JOIN mailbox m
                        ON m.season=p.season AND m.uid=p.recipient AND m.mid=p.mid
                        WHERE p.season=? AND p.recipient=? AND coalesce(m.gone,0)=0 AND coalesce(m.owner,'')!='done'
                        ORDER BY p.rowid DESC LIMIT 12""",(self.season,uid))
                    return {"inspect":{k:json.loads(v)["items"][0] for k,v in entries if action=="all" or k==msg["id"]}}
                if action=="buy" and msg["order"] not in msg.get("checked",[]):return {"error":"当前服不能还原该物品"}
                if action=="atlas":
                    quotes=[]
                    for listing in self.public_orders(uid):
                        it=listing["item"]
                        it["price"]=listing["price"]
                        it["node"]=listing["source"]
                        quotes.append(it)
                    rows=self.db.execute("""SELECT json_extract(item,'$.item') AS id, SUM(json_extract(item,'$.count'))
                        FROM listings WHERE season=? AND buyer IS NOT NULL AND seller!=buyer
                        GROUP BY json_extract(item,'$.item') ORDER BY 2 DESC,1 LIMIT 128""",(self.season,))
                    return dict(quotes=quotes,sold=dict(rows))
                extra=self.personal(node,uid,msg,now)
                if action in ("prepare","commit") or "error" in extra:return extra
                if action=="say":
                    window=[t for t in self.rates.get(uid,[]) if now-t<5]
                    if len(window)>=3:return {"error":"频道限流"}
                    body=" ".join(msg["text"].split()).replace("§","")
                    if not body or body.startswith("/") or len(body)>150:raise ValueError("chat")
                    self.rates[uid]=window+[now]
                    self.record(channel,node,uid,msg["name"],body,now)
                    if channel=="global":self.publish(node,"["+NODES[node]+"] "+msg["name"][:16]+" › "+body)
                states={}
                for mid,can in msg["ids"].items():
                    key=(self.season,uid,mid)
                    self.db.execute("INSERT OR IGNORE INTO mailbox(season,uid,mid) VALUES(?,?,?)",key)
                    seen,owner,gone=self.db.execute("SELECT seen,owner,gone FROM mailbox WHERE season=? AND uid=? AND mid=?",key).fetchone()
                    if gone:continue
                    if mid==msg["id"] or action=="all":
                        if action=="read":seen=1
                        if action in ("claim","all") and can and not owner:
                            if msg.get("cargo")!=2 or not mid.startswith(("pkg_","mkt_")) or mid in msg.get("checked",[]):owner=node
                        if action=="ack" and owner==node:owner="done"
                        if action=="delete" and (owner=="done" or not can and not owner):gone=1
                        if owner:seen=1
                        self.db.execute("UPDATE mailbox SET seen=?,owner=?,gone=? WHERE season=? AND uid=? AND mid=?",(seen,owner,gone,*key))
                    if not gone:states[mid]=dict(read=bool(seen),owner=owner)
                rows=self.db.execute("SELECT node,uid,name,body,stamp FROM channels WHERE season=? AND channel=? ORDER BY seq DESC LIMIT 24",(self.season,channel)).fetchall()
                return dict(**extra,states=states,chat=[dict(node=n,name=name,own=user==uid,body=b,stamp=t) for n,user,name,b,t in reversed(rows)])
        if op=="chat":
            window=[t for t in self.rates.get(uid,[]) if now-t<5]
            if len(window)>=3:return {"error":"频道限流"}
            self.rates[uid]=window+[now]
            text=" ".join(msg["text"].split())[:180].replace("§","")
            if not text or text.startswith("/"):raise ValueError("invalid chat")
            with self.db:self.record("global",node,uid,msg["name"],text,now)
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
            if not 0<size<=160000:raise ValueError()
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
