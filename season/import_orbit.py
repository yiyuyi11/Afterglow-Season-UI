"""Compile the repository hub for ApricityUI. Navigation and snapshots are owned by Java."""
from pathlib import Path
import re, shutil

root=Path(__file__).resolve().parent
design=root.parent/'design'
dest=root/'assets/apricityui/apricity/afterglow'
css=(design/'system/afterglow.css').read_text('utf8')
for sub in ['fonts','tex']:
    for f in (design/'system'/sub).iterdir():
        if f.is_file():
            # License texts ship with LF endings whatever the checkout uses, so a re-run is byte-identical.
            if f.suffix=='.txt':(dest/f.name.lower()).write_bytes(f.read_bytes().replace(b'\r\n',b'\n'))
            else:shutil.copyfile(f,dest/f.name.lower())
            css=css.replace(sub+'/'+f.name,f.name.lower())
shutil.copyfile(design/'assets/gloam.jpg',dest/'gloam.jpg')
h=(design/'panels/hub.html').read_text('utf8').splitlines()
# The system menu lives in three marked blocks of the template: its rules at the end of the page style, its overlay
# after the footer and the prototype's demo script. Lift them out first so the line numbers below keep addressing the
# hub itself; the rules and the overlay are put back further down, the demo script is dropped (Java drives the menu).
def lift(first,last):
    i=next(n for n,line in enumerate(h) if first in line)
    j=next(n for n in range(i,len(h)) if last in h[n])
    block=h[i:j+1]
    del h[i:j+1]
    return '\n'.join(block)
menu_css=lift('/* SYSTEM-MENU','/* /SYSTEM-MENU */')
menu_dom=lift('<!-- SYSTEM-MENU：','<!-- /SYSTEM-MENU -->')
lift('<!-- SYSTEM-MENU DEMO','<!-- /SYSTEM-MENU DEMO -->')
assert 'class="tile ' in h[146] and 'class="launch"' in h[160], 'Review changed hub template'
assert 'class="row-x ident"' in h[97] and 'class="cap"' in h[98] and 'id="power"' in h[100] and 'class="close"' in h[101], 'Review changed hub top bar'
assert h[85]=='</style>' and 'id="wipe"' in h[176] and 'proto.js' in h[178], 'Review changed hub template'
h[6]=''
h[7]='<style>\n'+css
h[9]=h[9].replace('../assets/','')
h[85]=menu_css+'''
/* Avoid letting long live values push keyboard hints outside the viewport. */
.shell-foot .sys{position:absolute;right:0;top:20px}
.shell-foot .grow{display:none}
.shell-top .cap .cur{padding-right:10px}
.tile.focus .no{color:#fcea00}
.tile.focus{border-left:3px solid #fcea00}
.news .t{width:380px}
.news .item{cursor:pointer}
.level .lv{font-size:60px}
.level .xp{font-size:17px}
.scope .read{pointer-events:none}
.shell-top .close,.iconbtn,.tile,.launch{cursor:pointer}
.go-launch .launch .arr{position:absolute;right:26px;top:28px}
</style>'''
# Identity is its own block (avatar circle, name, where); the capsule only carries the real resource and its unit.
h[97]=(h[97].replace('<div class="avatar">A</div>','<div class="avatar" id="pilotMark"></div>')
    .replace('<div class="nm">Aurora_Kai</div>','<div class="nm" id="pilot"></div>')
    .replace('<div class="nd">PILOT · 航空学服</div>','<div class="nd" id="pilotWhere"></div>'))
h[98]=(h[98].replace('2,400','<span id="wallet"></span>').replace('<div class="cur">积分</div>','<div class="cur" id="currency"></div>')
    .replace('<div class="plus">+</div>',''))
for i,name in [(99,'mail'),(100,'pause'),(126,'notice'),(160,'launch')]:
    h[i]=h[i].replace('<div ',f'<div id="{name}" ',1)
h[101]=h[101].replace('<div class="close"','<div id="close" class="close"',1)
# The catalog subtitle (written into seasonEn) already names the season; keep the crumb generic.
h[106]=h[106].replace('</span>SEASON 01<','</span>SEASON PROTOCOL<')
h[107]=h[107].replace('<div class="en ','<div id="seasonEn" class="en ',1)
h[108]=h[108].replace('<span>霜穹协议</span>','<span id="seasonTitle">霜穹协议</span>')
h[110]=h[110].replace('27天 06小时','<span id="remaining"></span>')
h[111]=h[111].replace('S01','<span id="world"></span>')
h[112]=h[112].replace('2026.12.01 — 2027.01.15','<span id="coords"></span>')
h[116]=h[116].replace('PROTOCOL LV','FIELD OBJECTIVES').replace('>12<',' id="cleared">0<')
h[118]=''
h[119]='<div class="xp" id="total"></div>'
h[121]=h[121].replace('<i>','<i id="progress">')
h[126]='<div class="decor row-x a-rise d-12" id="openPass" style="left:64px;top:552px;width:440px;height:62px;cursor:pointer;pointer-events:auto;background-color:rgba(25,25,25,.86);padding:0 18px;gap:16px;border-left:3px solid #fcea00;"><span class="key">0</span><b style="font-size:22px">协议通行证</b><span class="t-label">PROTOCOL PASS</span></div>'+h[126]
h[127]=h[127].replace('02 / 14','<span id="time"></span>')
h[128]='<div class="row-x item"><span class="d">任务追踪</span><span class="t" id="tracked"></span></div>'
h[129]='<div class="row-x item"><span class="d">最新通讯</span><span class="t" id="news"></span></div>'
h[137]=h[137].replace('CURRENT ORBIT','ORBITAL ARCHIVE')
h[138]=h[138].replace('LOW ORBIT · 84 KM','PLANETARY SURVEY')
h[141]='<div class="xy a-fade d-20" id="state"></div>'
# Only route to modules that exist on the live server.
for i in range(8):
    k=i+146
    h[k]=h[k].replace('<div ',f'<div id="tile{i}" ',1)
    h[k]=re.sub(r'<span class="tag (gain|new)">.*?</span>', '',h[k])
h[146]=h[146].replace('>3<',' id="count">0<')
for k,title,code in [(149,'科技','TECHNOLOGY'),(150,'活动','EVENTS'),(151,'区块小队','SQUAD'),(152,'探索雷达','RADAR'),(153,'副本','DUNGEON')]:
    h[k]=re.sub('class="cn">[^<]*','class="cn">'+title,h[k])
    h[k]=re.sub('class="en">[^<]*','class="en">'+code,h[k]).replace(' lock"','"')
    h[k]=re.sub('<svg .*?</svg>','<div class="arr"></div>',h[k])
h[157]='<div class="chip on" id="node"></div>'
h[162]=h[162].replace('返回驾驶席','<span id="resume"></span>').replace('RESUME FLIGHT','RESUME')
h[171]='<div class="hint"><span class="key">Enter</span>打开模块</div>'
h[173]='<div class="sys" id="network"></div>'
h[176]=menu_dom
h[178]=''
# The source uses sample values. Live components keep the same geometry.
for asset in ('cinnabar','verdigris'):
    shutil.copyfile(design/'assets'/(asset+'.jpg'),dest/(asset+'.jpg'))
h[89]='<img class="decor hero" id="landscape" src="gloam.jpg">'
h[139]=h[139].replace('class="v ', 'id="atlasEn" class="v ')
h[140]=h[140].replace('class="c ', 'id="atlasCn" class="c ')
h[85]=h[85].replace('</style>', '''
.hero{object-fit:cover;animation:approach 960ms cubic-bezier(.16,1,.3,1) both}
@keyframes approach{0%{opacity:.35;transform:scale(1.035)}100%{opacity:1;transform:scale(1)}}
.tile .arr{position:absolute;right:18px;top:26px}
.tile .tag{position:absolute;right:36px;top:21px}
.tile .grow{flex-grow:0}
.shell-top .grow{flex-grow:1}
#count{padding:0 8px}
#wallet{white-space:nowrap}
#network{font-family:"AG Tech";font-size:13px;color:#b3b3b3}
#state{font-size:14px;line-height:22px}
#seasonTitle{font-size:76px;font-weight:bold}
</style>''')
for i,y in enumerate([188,260,332,426,498,570,664,736]):
    h[146+i]=re.sub(r'top:\d+px;',f'top:{y}px;',h[146+i])
h[91]=(root/'orbit-outline.svg').read_text('utf8')
h[85]=h[85].replace('</style>', '''
/* AUI 1.3.2 rasterizes each SVG at 4x. Keep a 1x backing store. */
.scope svg{width:160px;height:160px;left:240px;top:240px;transform:scale(4)}
.scope .r1{animation:scope-turn 900ms cubic-bezier(0.16,1,0.3,1) 200ms both}
@keyframes scope-turn{from{opacity:0;transform:scale(4) rotate(-45deg)}to{opacity:1;transform:scale(4) rotate(0deg)}}
.outline {position:absolute;left:763.5px;bottom:144px;width:525px;height:48px;transform:scale(4);opacity:.065;pointer-events:none}
.go-launch {position:absolute;right:40px;bottom:84px;width:420px;height:84px}
.go-launch .launch {width:420px;height:84px;clip-path:polygon(0 0,420px 0,420px 68px,404px 84px,0 84px)}
.tile .grow {width:162px}
.tile .en,.tile .cn{white-space:nowrap}
#network{right:0;top:12px}
#resume{font-size:28px;font-weight:bold}
.launch .grow{width:260px;flex-grow:0}
</style>''')
# ApricityUI does not evaluate calc inside polygon vertices.
cssFix='polygon(0 0,420px 0,420px 68px,404px 84px,0 84px)'
h[7]=h[7].replace('polygon(0 0, 100% 0, 100% calc(100% - 16px), calc(100% - 16px) 100%, 0 100%)',cssFix)
html=re.sub(r' data-go="[^"]+"','','\n'.join(h))
# Keep the hit surface still. Use paint-only feedback for rapid pointer movement.
# Tiles enter with ag-lit (an inset flash, no offset, visible and clickable from the first frame).
html=html.replace('transform: translateX(-6px);','transform: none;')
html=html.replace('</style>',"""
.tile{transition:background-color 135ms ease-out,color 110ms ease-out}
.tile:hover,.tile:active{transform:none}
.tile .arr,.tile:hover .arr{transform:none;transition:opacity 135ms ease-out}
.tile .no{transition:color 110ms ease-out,background-color 110ms ease-out,box-shadow 110ms ease-out}
.tile .en{transition:color 110ms ease-out}
.go-launch{animation:ag-fade 170ms ease-out both}
#mail .pip{display:none}
#mail.unread .pip{display:block;animation:ag-flick 100ms steps(1,end) both}
</style>""")
(dest/'orbit.html').write_text(html.replace('gloam.jpg','gloam.png'),encoding='utf8')
