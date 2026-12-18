from html.parser import HTMLParser
import json,pathlib,re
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
hud=hud.replace(raw(59).split('>')[0]+'>','<div id="mission" class="off" '+raw(59)[5:].split('>')[0]+'>',1)
hud=hud.replace(n[64][2]['style'],n[64][2]['style'].replace('25.35211%','80%'))
hud=hud.replace(n[35][2]['style'],n[35][2]['style'].replace('35.83174%','44%').replace('59.27342%','55%'))
hud=hud.replace(n[28][2]['style'],n[28][2]['style'].replace('57.54842%','62%'))
# Keep the source bezel and player glyph. Draw nearby loaded terrain on a separate transparent canvas.
svg=raw(53)
needle=svg[svg.index('<polygon points="60,48'):svg.index('</svg>')]
ring=svg[:svg.index('<path')]+ '</svg>'
dial='<canvas id="terrain" width="114" height="114" style="position:absolute;left:0;top:0;width:100%;height:100%;image-rendering:high-quality;"></canvas>'+ring+'<div id="bearing" style="position:absolute;left:0;top:0;width:100%;height:100%;transform-origin:50% 50%;">'+svg[:svg.index('>')+1]+needle+'</svg></div>'
hud=hud.replace(svg,dial)
hud=re.sub(r' id="ref\d+"|cursor:pointer;|animation:[^;]+;', '',hud)
hud=hud.replace('height:47.64359%;z-index:10;', 'height:45%;z-index:10;')
hud=hud.replace('left:16.84859%;top:1.72414%;width:32.11268%;height:98.27586%;','left:16.84859%;top:1.72414%;width:32.11268%;height:98.27586%;background-color:rgba(22,25,30,0.8);')
out="""<!DOCTYPE html><html><head><meta name="aui-viewport" content="mode=browser"></head><body>"""+hud+"""
<div id="feed" class="off"><div id="channel"></div><div id="lines"></div></div>
</body><style>
html,body{margin:0;width:100%;height:100%;overflow:hidden;background-color:transparent;font-family:default;color:#f0f2f5;}
body,div,svg,canvas{pointer-events:none;}
#feed{position:absolute;left:1.56%;bottom:8%;width:26%;padding:14px 20px;background-color:rgba(22,25,30,0.72);border:2px solid rgba(229,231,235,0.75);border-radius:6px;}
#channel{color:#e9f93b;font-size:22px;padding-bottom:8px;border-bottom:1px solid #666;}
#lines{font-size:22px;line-height:32px;white-space:pre-wrap;margin-top:10px;}
#target,#objective{overflow:hidden;white-space:nowrap;}
.off,#feed.off,#mission.off{display:none;}
</style></html>"""
assert not any(x in out for x in ('ENDFIELD','RESERVED','霜穹','-4280','裂隙侵蚀','冰核巨构','>68%<','04:32','ref18'))
(p/'tracking.html').write_text(out,encoding='utf8')

