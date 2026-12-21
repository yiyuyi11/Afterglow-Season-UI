"""Validate the resource paths and controls expected by the AUI screens, offline."""
from collections import Counter
from html.parser import HTMLParser
import json
from pathlib import Path
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
assets = root / "assets"
ui = assets / "apricityui/apricity/afterglow"


class Controls(HTMLParser):
    def __init__(self, filename):
        super().__init__()
        self.ids = Counter()
        self.feed((ui / filename).read_text(encoding="utf-8-sig"))
        self.close()
        assert all(n == 1 for n in self.ids.values()), self.ids.most_common(5)

    def handle_starttag(self, tag, attrs):
        ident = dict(attrs).get("id")
        if ident:
            self.ids[ident] += 1


page = Controls("terminal.html")
live=Controls("tracking.html")
assert {"target","node","dimension","coords","mission","objective","terrain","bearing","feed","lines","channel","radarKey","chatKey","pullKey","questKey","dungeonKey"} <= live.ids.keys()
markup=(ui/"tracking.html").read_text(encoding="utf8")
assert "pointer-events:none" in markup
for marker in ["ENDFIELD","RESERVED","-4280","04:32","霜穹锚点","冰核巨构","裂隙侵蚀","data-screen="]:
    assert marker not in markup, marker
controls=Controls('interaction.html')
assert live.ids==controls.ids
assert set('go_'+n for n in 'guide party quests chat shop pull events boss dungeon radar'.split()) <= controls.ids.keys()
assert {'fold','chatInput','send',*(f'channel{i}' for i in range(5))} <= controls.ids.keys()
interactive=(ui/'interaction.html').read_text(encoding='utf8')
assert 'pointer-events:auto' in interactive and 'pointer-events:auto' not in markup
assert 'type="text"' in interactive
# FlightHud also drives the dial size, the menu row, the mission card's count and fill, the empty slot, key hints,
# the compose status and the chat badge; AfterglowUI fills the season notice; CommsScreen paints into liveRoot.
assert {"minimapBtn","topRight","compose","count","fill","idle","idleKey","replyKey","ptrKey","status","chatUnread"} <= live.ids.keys()
assert {"toast","title","code","offer","tally","gain","progress","wallet","key"} <= Controls("season.html").ids.keys()
assert {"liveRoot","draft","recipient","price"} <= Controls("comms.html").ids.keys()
print("PASS passive HUD, ten original icon targets, five channel filters, compose/send/fold, notice and comms bindings")
import re
ref = json.loads((ui / 'original.json').read_text(encoding='utf-8-sig'))
assert {"sourceStage","sourceFx","sample","quests","store"} <= page.ids.keys()
for name,count in zip(('hud','quest','activity','radar','shop','gacha','tech','chunk'),(16,6,1,7,3,1,2,0)):
    template = ref['layouts'][name]
    assert template['doc'].count('<svg') == count, name
    assert ref['fx'][name]
    if name in ('activity','gacha'):
        assert ref['fx'][name].count("ef-tile") == 40
        delays = re.findall(r'animation-delay:([0-9.]+)(ms|s)',ref['fx'][name])
        assert [round(float(t)*(1000 if unit=="s" else 1)) for t,unit in delays] == [
            22*(i%8)+24*(i//8) for i in range(40)]
for name in ['activity','gacha']:
    assert 'scale(4)' in ref['layouts'][name]['doc'], "Avoid allocating 4x fullscreen SVG canvases"
motion=(ui/'terminal.html').read_text(encoding='utf8')
for key in ['efTileFlash','efRadarPitch','trScanDown','trYellowSlash','trCloseFade','trRadarPulse']:
    assert '@keyframes '+key in motion, key
assert 'efRadarPitch 0.48s' in ref['layouts']['radar']['doc']
print("PASS matrix wave delays, radar timing and transition definitions")
for name,template in ref["layouts"].items():
    assert len(re.findall('id="ref[0-9]+"',template['doc']))==len(template['actions']), name
    assert all(f'id="ref{i}"' in template['doc'] for i in range(len(template['actions']))), name
print("PASS",len(ref['layouts']),"original template states")
if len(sys.argv) > 1:
    with ZipFile(sys.argv[1]) as jar:
        assert "dev/afterglow/ui/Suite.class" in jar.namelist()
        for file in ui.iterdir():
            if file.is_file():
                assert jar.read(file.relative_to(root).as_posix()) == file.read_bytes(), file
print("PASS", len(page.ids), "unique AUI controls and resource bindings")

hub=Controls("orbit.html")
assert {"launch","close","mail","pause","notice","seasonEn",*(f"tile{i}" for i in range(8))} <= hub.ids.keys()
# OrbitHub binds and paints all of these; a missing id throws when the hub or its system menu opens.
assert {"pilot","pilotMark","pilotWhere","wallet","currency","power","sysMenu","sysScrim","sysClose",*(f"sys{i}" for i in range(8)),
        "sysMode","sysWorld","sysState","sysStateText","sysLan","sysQuit","sysQuitAux","sysAsk","sysAskClose","sysAskNo","sysAskYes",
        "sysAskCn","sysAskEn","sysAskText","sysAskKind","sysAskFrom","sysAskTo","sysAskTag","sysAskOk"} <= hub.ids.keys()
assert "<script" not in (ui/"orbit.html").read_text(encoding="utf8"), "the hub prototype's demo script must not reach AUI"
field=json.loads((ui/"field.json").read_text(encoding="utf8"))
assert {"chunk","tech","radar","dungeon"} <= field.keys()
for key,panel in field.items():
    ids=re.findall(r'id="([^"]+)"',panel["doc"])
    assert len(ids)==len(set(ids)) and "agBack" in ids,key
    assert set(x for x in ids if x.startswith("ref"))=={f"ref{i}" for i in range(len(panel["actions"]))},key
    assert all((ui/file).is_file() for file in re.findall(r'src="([^"]+)"',panel["doc"]))
    if key in ("radar","dungeon"):assert "radarTerrain" in ids
    if key=="chunk":assert len({v for k,v in panel["actions"] if k=="ck"})==49
print("PASS hub and",len(field),"field panel states")

panels=json.loads((ui/"panels.json").read_text(encoding="utf8"))
for name, entries in panels.items():
    doc=Controls(name+".html")
    assert {e[0] for e in entries} <= doc.ids.keys(),name
    for e in entries:
        if e[5] and e[5]!="none":assert e[5] in doc.ids,(name,e)
    if name=="store":
        assert len([e for e in entries if e[4]=="card"])==17
        assert {"wallet","balance","d-ix","realName","realPrice","pay","pay-cn","pay-v","sync"}<=doc.ids.keys()
    if name=="settings":assert {"apply","revert","pend-n","val-ds-hud","val-ds-esc","resolution","pv-s","pv-a","pv-m"}<=doc.ids.keys()
    assert "@keyframes ag-sweep" in (ui/(name+".html")).read_text(encoding="utf8"),name+" lost the design-system stylesheet"
    print("PASS",name,len(entries),"bindings")

# Store / pass / headhunt in game: SeasonDeck writes markup into live.html; every class it emits must be styled there.
deck=(ui/"live.html").read_text(encoding="utf8")
assert 'id="liveRoot"' in deck
used={c for attr in re.findall(r"class='([^'\"+]*)",(root/"ui/SeasonDeck.java").read_text(encoding="utf8")) for c in attr.split() if not c.endswith("-")}
missing=sorted(c for c in used if not re.search(r"\."+re.escape(c)+r"\b",deck))
assert not missing,missing
print("PASS",len(used),"SeasonDeck classes styled by live.html")

settings=Controls("settings.html")
for row in panels["settings"]:
    if row[4]!="row":continue
    id=row[5][3:]
    assert "val-ds-"+id in settings.ids,id
    if "sw-"+id not in settings.ids:
        assert {"slide-"+id,"quickFill-"+id,"dec-"+id,"inc-"+id} <= settings.ids.keys(),id
assert {"nativeLink","resolution","sw-take","ds-take","val-ds-take"} <= settings.ids.keys()
assert "questBack" in page.ids
print("PASS settings switches, steppers, native fallback and mission navigation")

catalog=Controls("browser.html")
assert {"caption","original","navBack","navDone","meter","itemCount"}<=catalog.ids.keys()
for i in range(10):
    assert {k+str(i) for k in ("row","seq","text","left","right","track","fill")}<=catalog.ids.keys()
assert {"catalogLink","nativeLink"}<=settings.ids.keys()
assert {"openPass","tile4"}<=hub.ids.keys()
assert "activity" in field
assert {v for k,v in field["activity"]["actions"] if k=="atab"}=={"a1","a2","a3","a4"}
assert all(("eventLink" in str(field[k]["actions"]) and "PROTOCOL PASS" not in field[k]["doc"]) for k in ("a1","a2","a3","a4"))
assert "REWARD TRACK" in (ui/"pass.html").read_text(encoding="utf8")
print("PASS full settings browser, independent event tabs and protocol pass")

graphics=Controls("graphics.html")
assert {"apply","undo","native","scrollRowsBar","scrollNavBar"}<=graphics.ids.keys()
for i in range(9):
    assert {k+str(i) for k in ("opt","minus","plus","slider","progress","value")}<=graphics.ids.keys()
assert "passArt" in Controls("pass.html").ids
assert all('id="eventArt"' in field[k]["doc"] for k in ("activity","a1","a2","a3","a4"))
print("PASS graphics controls and season art slots")

assert {"scrollRows","keyFilters","filter1","filter2","resetFilter","row10"}<=catalog.ids.keys()
assert {"scrollRows","scrollNav","nav8","opt9"}<=graphics.ids.keys()
# Terminal.quests() writes all of these (SLOTS = 10 list slots, 4 reward cells); a missing id throws when the terminal opens.
assert {"missionWin","missionRows","missionRowsBar",*(f"{k}{i}" for k in ("slot","item","group","groupname","phase","name","zone","limit") for i in range(10)),
        *(f"count{i}" for i in range(5)),*(f"{k}{i}" for k in ("prize","pname","amount","sk","sv") for i in range(4)),
        "objective","objDone","objAll","tipBox","gains","sample","logFill","emptyTitle","emptyWhy","ghost","sTimer","qpts"}<=Controls("terminal.html").ids.keys()
assert all('eventReveal' in field[k]["doc"] for k in ("activity","a1","a2","a3","a4"))
print("PASS continuous scrolling, keyboard filters and event backgrounds")

for panel in (catalog,graphics,Controls("terminal.html")):
    assert not {"prev","next","priorGroup","nextGroup","pageNo","paging"} & panel.ids.keys()

translation=json.loads((ui.parents[2]/"afterglow_ui/lang/zh_cn.json").read_text(encoding="utf8"))
assert len([k for k in translation if k.startswith("sodium.options.") and k.endswith(".tooltip")])>=33
assert all(all(f'eventThumb{i}' in field[k]["doc"] for i in range(4)) for k in ("activity","a1","a2","a3","a4"))
print("PASS Sodium Chinese tooltips and event thumbnails")

for i in range(4):
    asset=f"event-icon-{i}.png"
    assert asset in field["activity"]["doc"]
    png=(ui/asset).read_bytes()
    assert png[12:16]==b"IHDR" and png[25]==6 and int.from_bytes(png[16:20],"big")==48
for rule in ("eventReveal","eventExit","eventTitle","eventPick","eventCard"):
    assert "@keyframes "+rule in (ui/"terminal.html").read_text("utf8")
print("PASS RGBA task icons and event transition keyframes")
