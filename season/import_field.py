"""Compile AUI terminal panels from the bundled reference strings. Run with Python 3."""
import json,re
from pathlib import Path
root=Path(__file__).parent/'assets/apricityui/apricity/afterglow'
src=json.loads((root/'original.json').read_text('utf8'))['layouts']
layouts={}
paper='#eeede9'
ink='#191919'
yellow='#fcea00'
white='#fafafa'
def strings(k):
    return [s.strip() for s in re.findall('>([^<>]+)<',src[k]['doc']) if s.strip()]
def box(x,y,w,h,text='',bg='',color='',size=28,css='',action=None,id='',cls=''):
    style=f'position:absolute;left:{x}%;top:{y}%;width:{w}%;height:{h}%;font-size:{size}px;'
    if bg:style+='background-color:'+bg+';'
    if color:style+='color:'+color+';'
    if action:
        id='ref'+str(len(actions))
        actions.append(action)
    attr=f' id="{id}"' if id else ''
    return f'<div{attr} class="agBox {cls}{" agTap" if action or id else ""}" style="{style}{css}">{text}</div>'
def tag(x,y,w,t,c=''):
    return box(x,y,w,4,t,color=c,size=21,css='font-family:AGTech;letter-spacing:3px;')
def btn(x,y,w,t,a,on=False,h=6,id=''):
    return box(x,y,w,h,t,yellow if on else white,ink,27,'justify-content:center;font-weight:bold;',a,id)
def base(title,label,planet='',light=False,hint='本地预览 · 不结算'):
    global actions,doc
    actions=[]
    doc=box(0,0,100,100,bg=paper if light else '#111214')
    if planet:
        doc+=f'<img src="{planet}.jpg" class="agPlanet">'
        doc+=box(0,0,100,100,css='background:linear-gradient(90deg,rgba(10,11,13,.91),rgba(15,15,18,.24) 60%,rgba(10,11,13,.8));')
    doc+=box(0,0,100,8.15,bg=white if light else 'rgba(16,16,16,.92)',css='border-bottom:1px solid #818181;')
    doc+=box(1.7,0,3.2,8.15,'<div class="agBackIcon"><svg viewBox="0 0 20 20" fill="none"><path d="M12.5 3.5 L6 10 L12.5 16.5" stroke="#191919" stroke-width="2"/></svg></div>',id='agBack')
    doc+=box(5.4,0,7.8,8.15,title,color=ink if light else white,size=40,css='font-weight:bold;')
    doc+=tag(13.6,2.08,42,'//  TERMINAL  /  '+label,'#666' if light else '#aaa')
    doc+=box(56,0,40.5,8.15,hint,color='#666' if light else '#ccc',size=22,css='justify-content:flex-end;')
def save(k):
    layouts[k]={'doc':doc,'actions':actions}
def menu(i,y,t,sub,a,on):
    global doc
    doc+=box(3,y,23,10,tag(5,10,90,f'0{i+1}   /   '+sub)+box(5,45,93,42,t,size=30,css='font-weight:bold;'),white if on else '#262627',ink if on else white,css='border-left:8px solid '+(yellow if on else '#474747')+';',action=a)
# The four old event tabs are independent of the season pass. The server does not
# supply an event calendar, so do not render the prototype timer or fake a claim.
def emblem(n):
    return f'<img src="event-icon-{n}.png" style="width:72px;height:72px;pointer-events:none;">'
events=['a1','a2','a3','a4']
names=[strings(key)[29] for key in events]
for i,k in enumerate(events):
    base('活动中心','EVENTS',hint='活动预览 · 不发放奖励')
    header=doc[doc.index('<div',6):]
    colors=['#a684ff','#41d5d0','#ffa04a','#ff6445']
    accent=colors[i]
    planets=['gloam','verdigris','cinnabar','gloam']
    doc=f'<img id="eventArt" style="position:absolute;left:0%;top:0%;width:100%;height:100%;object-fit:cover;animation:eventReveal 500ms cubic-bezier(.2,.65,.23,1) both;" src="{planets[i]}.jpg">'
    doc+=box(0,0,100,100,css='background:linear-gradient(90deg,rgba(10,10,14,.85),rgba(10,10,14,.04) 37%,rgba(10,10,14,.12) 51%,rgba(10,10,14,.87) 100%);')
    doc+=box(0,0,100,27,css='background:linear-gradient(180deg,rgba(10,10,14,.73),rgba(10,10,14,0));')
    doc+=header.replace('background-color:#111214;','background-color:transparent;').replace('border-bottom:1px solid #818181;','')
    doc+=box(0,13.5,20.7,3.4,css='background:linear-gradient(90deg,rgba(255,255,255,.29),rgba(255,255,255,.04));')
    doc+=tag(2.4,13.2,22,'推荐活动    /    FEATURED',white)
    for j,title in enumerate(names):
        y=19+j*12
        active=i==j
        thumb=f'<img id="eventThumb{j}" src="{planets[j]}.jpg" style="position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover;pointer-events:none;">'
        shade='rgba(255,255,255,.98)' if active else 'rgba(15,16,20,.96)'
        thumb+=box(0,0,100,100,css=f'background:linear-gradient(90deg,{shade} 0%,{shade} 43%,rgba(10,10,14,.08) 100%);pointer-events:none;')
        thumb+=box(0,0,2,100,bg=colors[j])
        thumb+=box(7,9,90,28,f'0{j+1}   /   '+['CHECK-IN','FIELD EVENT','WORLD BOSS','DUNGEON'][j],color=ink if active else '#ddd',size=16,css='letter-spacing:2px;font-family:AGTech;')
        thumb+=box(7,35,90,54,title,color=ink if active else white,size=26,css='font-weight:bold;')
        doc+=box(1.8 if active else 2.4,y,20 if active else 19,10.7,thumb,action=('atab',events[j]),css='overflow:hidden;'+('animation:eventPick 260ms ease-out both;' if active else ''))
    doc+=box(2.4,70,19,4,css='background-image:url(dots-paper.png);background-size:20px 20px;opacity:.2;')
    doc+=box(55,12,41,4,'EVENT   /   0'+str(i+1),color=white,size=20,css='justify-content:flex-end;font-family:AGTech;letter-spacing:4px;')
    doc+=box(48,15,48,10,names[i],color=white,size=62,css='justify-content:flex-end;font-weight:bold;animation:eventTitle 320ms ease-out 30ms both;')
    doc+=box(97,13,.25,11,bg=accent)
    doc+=box(87,25.5,10,3.7,'推荐活动',yellow,ink,22,css='font-weight:bold;justify-content:center;')
    data=strings(k)[-16:]
    for j,num in enumerate([[0,1,2,3],[0],[1],[2]][i]):
        row=data[num*4:num*4+4]
        y=33+j*14.8
        card=box(0,0,100,100,bg='rgba(248,248,244,.96)')
        card+=box(3,16,11,68,emblem(num),ink,white,css='justify-content:center;border-bottom:4px solid '+colors[num]+';')
        card+=box(17,0,.15,100,bg='#bdbdb8')+box(73,0,.15,100,bg='#bdbdb8')
        card+=box(20,5,52,24,'0'+str(j+1)+'   /   '+['FIELD','BOSS','DUNGEON','MISSION'][num],color='#68686a',size=16,css='letter-spacing:2px;font-family:AGTech;')
        card+=box(20,28,51,66,row[2],color=ink,size=23,css='line-height:30px;')
        card+=box(28,0,5,3,bg=accent)+box(33.4,0,3,3,bg='#79dbff')
        card+=box(0,97,100,3,bg='#a8b4a1')
        card+=box(76,29,21,42,['探索雷达','讨伐雷达','查看副本','查看任务'][num]+'   ›',ink,white,22,css='justify-content:center;font-weight:bold;')
        doc+=box(56,y,41,12.7,card,action=('eventLink',str([0,0,6,-1][num])),css=f'animation:eventCard 340ms cubic-bezier(.16,1,.3,1) {70+j*44}ms both;')
    save(k)
layouts['activity']=layouts['a1']
for k in ['tech']+[s for s in src if re.fullmatch('[ts]\\d-\\d',s)]:
    v=strings(k)
    cur='t1-0' if k=='tech' else k
    aero=cur.startswith('t')
    base('科技教程','FIELD MANUAL',light=True,hint='教程样例 · 规则以当前服务器为准')
    doc+=btn(3,14,11,'航空学',('tsrv','aero'),aero)+btn(15,14,11,'生电',('tsrv','tech'),not aero)
    for i in range(3 if aero else 2):
        tid=('t' if aero else 's')+str(i+1)
        menu(i,23+i*11,v[22+i*3],v[20+i*3],('tid',tid),cur.startswith(tid))
    p=next(i for i,s in enumerate(v) if s.startswith('PONDER STORYBOARD'))
    m=v.index('STEP 01')
    n=v.index('// MATERIALS BOM · 推荐材料')
    doc+=box(29,14,45,77,bg=white)+tag(32,18,40,v[p+1],ink)
    doc+=box(32,24,40,10,v[p+2],color=ink,size=48,css='font-weight:bold;')
    doc+=box(32,35,38,16,v[p+3],color=ink,size=32,css='line-height:50px;')
    doc+=box(32,55,39,12,v[p+4],'#e8e8e5',ink,25,'padding:20px;border-left:8px solid #191919;')
    for i in range(n-m):
        doc+=btn(32+i*13,73,12,v[m+i],('pstep',str(i)),cur.endswith(str(i)))
    doc+=tag(77,15,22,'MATERIALS   /   推荐材料',ink)
    for i in range(3):
        doc+=box(77,22+i*7,20,6,'   '+v[n+1+2*i]+'    '+v[n+2+2*i],white,ink,26,'padding-left:24px;')
    doc+=tag(77,50,22,'SERVER   /   服务器规则',ink)+box(77,55,20,16,v[n+8],color=ink,size=25)
    doc+=box(77,72,20,9,v[n+9],bg=ink,size=23,css='padding:16px;')+btn(77,85,20,'关联任务   →',('screen','quest'),True)
    save(k)
base('区块小队','SQUAD   /   TERRITORY','verdigris',hint='本地模拟 · 不修改服务器领地')
doc+=tag(4,16,32,'CHUNK   /   区块状态')+box(4,23,24,8,'常加载配额：3 / 6',size=38)
doc+=box(4,35,21,19,'点击网格切换状态。中心格对应当前区块。',size=30)
for i,t in enumerate(['空闲','领地','常加载']):
    doc+=box(4,59+i*7,2,3.5,bg=['#4b4b4b','#38bdf8',yellow][i])+box(7,59+i*7,14,4,t)
for i in range(7):
    for j in range(7):
        doc+=box(29+j*6,17+i*10.65,5.65,10,'●' if i==j==3 else '·',css='justify-content:center;border:3px solid #777;',action=('ck',f'{i},{j}'))
doc+=tag(74,17,25,'PERMISSIONS   /   权限')
for i,(p,t) in enumerate([('container','访问容器'),('breakBlock','破坏方块'),('autoRally','自动集结提示')]):
    doc+=box(74,26+10*i,23,9,t,'#242424',css='padding-left:26px;')+btn(89,28+10*i,7,'',('perm',p),h=5)
doc+=btn(74,81,23,'前往集结雷达   →',('screen','radar'),True,9)
save('chunk')
for k in ['radar','dungeon']:
    instance=k=='dungeon'
    base('副本协议' if instance else '探索雷达','SURVEY   /   LOCAL TERRAIN','cinnabar' if instance else 'gloam',hint='地形实测 · 活动与副本为预览')
    for i,(t,en,dest) in enumerate([('活动中心','EVENTS','activity'),('协议寻访','HEADHUNT','gacha'),('采购中心','STORE','shop'),('任务追踪','MISSION','quest')]):
        menu(i,22+i*11,t,en,('screen',dest),False)
    doc+=btn(3,74,11,'游戏设置',None,id='esc_opt')+btn(15,74,11,'暂停菜单',None,id='esc_vanilla')
    doc+=box(3,84,23,9,'pauseScreenMode = ENDFIELD_RADAR',size=22)
    doc+=box(30,14,39,69,'<canvas id="radarTerrain" width="512" height="512" style="width:100%;height:100%;image-rendering:high-quality;"></canvas>','rgba(12,13,15,.89)',css='border-radius:50%;overflow:hidden;border:3px solid #888;',cls='agScope')
    doc+=box(32,17.5,35,62,css='border:2px solid rgba(255,255,255,.24);border-radius:50%;pointer-events:none;')
    doc+=box(29,84,41,5,'裂谷盆地 · 冰核巨构',size=30,css='justify-content:center;')+box(28,90,43,5,'X -4280 Z 1920 · 18人讨伐中',size=24,css='justify-content:center;')
    doc+=btn(73,22,11,'世界讨伐',('rfocus','boss'),not instance)+btn(85,22,12,'副本协议',('rfocus','dungeon'),instance)
    doc+=box(73,30,24,48,bg='rgba(22,22,22,.92)')+tag(75,34,21,'DUNGEON' if instance else 'WORLD BOSS',yellow)
    doc+=box(75,40,21,10,'霜穹裂隙' if instance else '冰核巨构',size=48,css='font-weight:bold;')
    doc+=box(75,53,20,19,'四人副本样例。需要服务器配置动态维度模板后才能进入。' if instance else '世界讨伐样例。可在地图中将当前位置标记为集结区。',size=28)
    doc+=btn(73,80,24,'查看配置提示' if instance else '标记当前位置',None,id='esc_cta',h=8)
    save(k)
(root/'field.json').write_text(json.dumps(layouts,ensure_ascii=False,separators=(',',':')),encoding='utf8')
