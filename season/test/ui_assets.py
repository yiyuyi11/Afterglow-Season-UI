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
print("PASS passive HUD, ten original icon targets, five channel filters, compose/send/fold")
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
