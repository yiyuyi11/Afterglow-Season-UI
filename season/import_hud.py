from html.parser import HTMLParser
import json,pathlib,re,runpy
# The draft's lime accent and tinted greys map onto the design tokens on the way out.
palette=runpy.run_path(str(pathlib.Path(__file__).with_name('palette.py')))['apply']
p=pathlib.Path(__file__).resolve().parent/pathlib.Path('assets/apricityui/apricity/afterglow')
s=json.loads((p/'original.json').read_text(encoding='utf8'))['layouts']['hud']['doc']
class Parser(HTMLParser):
 def __init__(self):
  super().__init__(convert_charrefs=False)
  self.n=[];self.st=[]
 def handle_starttag(self,t,a):
  if not self.st or self.st[-1][1]!='svg':
   self.n.append([self.getpos(),t,dict(a),len(self.st),''])
   self.st.append(self.n[-1])
 def handle_endtag(self,t):
  if self.st and self.st[-1][1]==t:self.st.pop().append(self.getpos())
 def handle_data(self,d):
  if self.st:self.st[-1][4]+=d.strip()
q=Parser();q.feed(s)
n=q.n
lines=s.splitlines(True)
def offset(pos):return sum(map(len,lines[:pos[0]-1]))+pos[1]
def raw(i):return s[offset(n[i][0]):offset(n[i][5])+len(n[i][1])+3]

assert n[23][3]==0 and '霜穹' in raw(65) and '航空学' in raw(30)
def ident(i,key):
 return re.sub(r' id="ref\d+"','',raw(i)).replace('<div ',f'<div id="{key}" ',1).replace('>'+n[i][4]+'<', '><') if n[i][4] else raw(i).replace('<div ',f'<div id="{key}" ',1)
hud=raw(25)
for i in [72,82,98,103]:hud=hud.replace(raw(i),'')
for i,key in [(30,'node'),(34,'dimension'),(36,'coords'),(65,'target'),(71,'objective'),(40,'guideKey'),(44,'partyKey'),(51,'questKey'),(58,'chatKey'),(92,'shopKey'),(96,'pullKey'),(101,'eventKey'),(106,'bossKey'),(110,'dungeonKey'),(115,'radarKey')]:
 hud=hud.replace(raw(i),ident(i,key))
# The mockup measured individual glyphs. Reserve the full keycap for live bindings such as F10.
hud,count=re.subn(r'(id="(?:shop|pull|event|boss|dungeon|radar)Key" style="position:absolute;)left:[^;]+;top:20%;width:[^;]+;',
                  r'\1left:0%;top:20%;width:100%;text-align:center;',hud)
assert count==6, count
hud=hud.replace(raw(59).split('>')[0]+'>','<div id="mission" class="off" '+raw(59)[5:].split('>')[0]+'>',1)
hud=hud.replace(n[64][2]['style'],n[64][2]['style'].replace('25.35211%','80%'))
hud=hud.replace(n[35][2]['style'],n[35][2]['style'].replace('35.83174%','44%').replace('59.27342%','55%'))
hud=hud.replace(n[28][2]['style'],n[28][2]['style'].replace('57.54842%','59.5%').replace('0.75);','0.78);').replace('border-radius:4px;','border-radius:3px;')+'overflow:hidden;')
# Hand-drawn dial (bezel ring, ticks, view cone) over the terrain canvas that FlightHud repaints; the source bezel art is dropped.
pad='\n'+' '*16
dialSvg='<svg viewBox="0 0 140 140" style="image-rendering:high-quality;position:absolute;left:0%;top:0%;width:100%;height:100%;pointer-events:none;">'
ring=dialSvg+''.join(pad+e for e in (
 '<circle cx="70" cy="70" r="66" fill="none" stroke="rgba(255,255,255,0.20)" stroke-width="1"></circle>',
 '<circle cx="70" cy="70" r="59" fill="none" stroke="rgba(255,255,255,0.14)" stroke-width="1" stroke-dasharray="2 5"></circle>',
 '<circle cx="70" cy="70" r="34" fill="none" stroke="rgba(255,255,255,0.11)" stroke-width="0.9" stroke-dasharray="2 4"></circle>',
 '<path d="M 28 24 A 63 63 0 0 1 46 13" fill="none" stroke="rgba(255,255,255,0.72)" stroke-width="2"></path>',
 '<path d="M 94 13 A 63 63 0 0 1 112 24" fill="none" stroke="rgba(255,255,255,0.72)" stroke-width="2"></path>',
 '<path d="M 112 116 A 63 63 0 0 1 94 127" fill="none" stroke="rgba(252,234,0,0.75)" stroke-width="2"></path>',
 '<path d="M 46 127 A 63 63 0 0 1 28 116" fill="none" stroke="rgba(255,255,255,0.72)" stroke-width="2"></path>',
 '<polygon points="70,3 74.5,11 65.5,11" fill="#FCEA00"></polygon>',
 '<line x1="70" y1="129" x2="70" y2="135" stroke="rgba(255,255,255,0.55)" stroke-width="1.4"></line>',
 '<line x1="5" y1="70" x2="11" y2="70" stroke="rgba(255,255,255,0.55)" stroke-width="1.4"></line>',
 '<line x1="129" y1="70" x2="135" y2="70" stroke="rgba(255,255,255,0.55)" stroke-width="1.4"></line>',
 '</svg>'))
needle=dialSvg+'<path d="M 70 70 L 45 27 A 48 48 0 0 1 95 27 Z" fill="rgba(252,234,0,0.16)"></path><polygon points="70,56 78,77 70,72 62,77" fill="#FFFFFF" stroke="#FCEA00" stroke-width="1.6"></polygon>\n'+' '*14+'</svg>'
dial='<canvas id="terrain" width="256" height="256" style="position:absolute;left:0;top:0;width:100%;height:100%;image-rendering:high-quality;"></canvas>'+ring+'<div id="bearing" style="position:absolute;left:0;top:0;width:100%;height:100%;transform-origin:50% 50%;">'+needle+'</div>'
hud=hud.replace(raw(53),dial)
# Bind the original ten icon containers, preserving their exact hit rectangles.
for i,name in enumerate(('guide','party','quests','chat','shop','pull','events','boss','dungeon','radar'),8):
 token=f'id="ref{i}"'
 assert hud.count(token)==1,token
 hud=hud.replace(token,f'id="go_{name}" class="action"')
hud=re.sub(r'cursor:pointer;|animation:[^;]+;', '',hud)
hud=hud.replace('height:47.64359%;z-index:10;', 'height:45%;z-index:10;')
# Clickable minimap. aspect-ratio keeps it round on any window shape; FlightHud resizes it by width only.
mm=re.findall(r'<div style="position:absolute;left:16\.84859%;top:1\.72414%;[^"]*">',hud)
assert len(mm)==1,mm
hud=hud.replace(mm[0],'<div id="minimapBtn" style="position:absolute;left:16.84859%;top:1.72414%;width:32.11268%;height:auto;aspect-ratio:1;background-color:rgba(16,19,24,0.86);border-radius:19998px;box-shadow:0px 18px 34px -8px rgba(0, 0, 0, 0.45);overflow:hidden;border-top:2px solid rgba(255, 255, 255, 0.32);border-left:2px solid rgba(255, 255, 255, 0.22);border-bottom:2px solid rgba(255, 255, 255, 0.22);border-right:2px solid rgba(255, 255, 255, 0.32);">')
# Top-right icon row; FlightHud moves it below the vanilla status-effect icons.
row='<div style="position:absolute;left:81.12903%;top:0%;width:18.87097%;height:13.29212%;">'
assert hud.count(row)==1
hud=hud.replace(row,row.replace('<div ','<div id="topRight" ',1))
tabs=''.join(f'<div id="channel{i}" class="tab">{name}</div>' for i,name in enumerate(('全部','航空学','生电','小队','系统')))
out="""<!DOCTYPE html><html><head><meta name="aui-viewport" content="mode=browser,width=2560,user-scalable=false"></head><body>"""+hud+"""
<div id="feed" class="off">
<div id="channel">"""+tabs+"""<div style="flex-grow:1;"></div><div id="fold" class="action">"""+raw(135).replace('position:absolute;', 'position:relative;').replace('width:100%;height:100%;','width:28px;height:28px;')+"""</div></div>
<div id="lines"></div>
<div id="compose" class="off"><input type="text" id="chatInput" maxlength="256" placeholder="输入消息或命令" /><div id="send" class="action">"""+raw(170).replace('position:absolute;','position:relative;').replace('width:100%;height:100%;','width:28px;height:28px;')+"""</div></div></div>
</body><style>
html,body{margin:0;width:100%;height:100%;overflow:hidden;background-color:transparent;font-family:"Microsoft YaHei UI","Bahnschrift",default,sans-serif;color:#f0f2f5;}
body,div,svg,canvas{pointer-events:none;}
svg,canvas,img{image-rendering:high-quality;}
#feed{position:absolute;left:1.56%;bottom:8%;width:26%;padding:14px 18px;background-color:rgba(18,20,25,0.84);border:1px solid rgba(255,255,255,0.20);border-left:3px solid #fcea00;border-radius:3px;}
#channel,#compose{display:flex;flex-direction:row;align-items:center;gap:8px;}
#compose{margin-top:12px;background-color:rgba(0,0,0,0.45);}
#compose.off{display:none;}
#chatInput{font-size:23px;color:white;flex-grow:1;height:46px;padding:4px 10px;background-color:transparent;border:0;}
.tab{color:#bfc4c9;padding:6px 11px;}
.tab.active,#send{color:#14171a;background-color:#fcea00;}
#send,#fold{width:40px;height:40px;display:flex;justify-content:center;align-items:center;}
#channel{color:#fcea00;font-size:22px;padding-bottom:8px;border-bottom:1px solid #666;}
#lines{font-size:22px;line-height:32px;white-space:pre-wrap;margin-top:10px;}
#target,#objective{overflow:hidden;white-space:nowrap;}
#guideKey,#partyKey,#questKey,#chatKey,#shopKey,#pullKey,#eventKey,#bossKey,#dungeonKey,#radarKey{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;}
.off,#feed.off,#mission.off{display:none;}
#feed{border-radius:0;border-left:3px solid #fcea00;} .tab{border-radius:20px;} #channel{gap:6px;}
</style></html>"""
assert not any(x in out for x in ('ENDFIELD','RESERVED','霜穹','-4280','裂隙侵蚀','冰核巨构','>68%<','04:32','ref18'))
out=palette(out)
# Design pass. Key caps become the system's paper caps, shadows lose their offset, readouts take the
# structure faces, and the tracked mission enters once when it appears. Coordinates keep the draft's
# condensed face: their box was measured for it.
cap='background-color:rgba(18, 18, 18, 0.72);border-radius:4px;'
assert out.count(cap)==10,out.count(cap)
out=out.replace(cap,'background-color:#fafafa;border-radius:2px;')
shadow='box-shadow:0px 18px 34px -8px rgba(0, 0, 0, 0.45);'
assert out.count(shadow)==1
out=out.replace(shadow,'box-shadow:0px 0px 28px 0px rgba(0, 0, 0, 0.45);')
keys='#guideKey,#partyKey,#questKey,#chatKey,#shopKey,#pullKey,#eventKey,#bossKey,#dungeonKey,#radarKey'
out=out.replace('</style></html>','''@font-face{font-family:"AG Label";src:url("archivoexpanded-medium.ttf");}
@font-face{font-family:"AG Tech";src:url("spacegrotesk-medium.ttf");}
#node{font-family:"AG Label";letter-spacing:1px;color:#fafafa !important;}
'''+keys+'''{font-family:"AG Tech";}
'''+keys+'''{color:#141414 !important;}
#mission{animation:hudIn 320ms cubic-bezier(0.19,1,0.22,1) both;}
#target{animation:flick 100ms steps(1,end) 140ms both;}
@keyframes hudIn{from{opacity:0;transform:translateX(-24px);}to{opacity:1;transform:translateX(0px);}}
@keyframes flick{0%{opacity:0;}25%{opacity:1;}50%{opacity:0;}75%{opacity:1;}100%{opacity:1;}}
</style></html>''',1)
(p/'tracking.html').write_text(out,encoding='utf8')
interactive=out.replace('body,div,svg,canvas{pointer-events:none;}\nsvg,canvas,img{image-rendering:high-quality;}','''svg,canvas,img{image-rendering:high-quality;}

svg,canvas,.action div,.tab div{pointer-events:none;}
.action,.tab,#mission,#minimapBtn{pointer-events:auto;cursor:pointer;}
.action:hover,.tab:hover,#mission:hover{background-color:rgba(252,234,0,0.22);}
#minimapBtn:hover{border-top:2px solid #fcea00;border-bottom:2px solid #fcea00;}
#chatInput{pointer-events:auto;cursor:text;}''').replace('</head>','<meta name="aui-mouse-events" content="intercept"></head>',1)
assert interactive!=out
(p/'interaction.html').write_text(interactive,encoding='utf8')
