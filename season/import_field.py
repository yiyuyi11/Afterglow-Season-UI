"""Compile the field pages (events, field manual, territory, radar, dungeon) into field.json. Run with Python 3.

Text comes from the bundled reference strings; shell, rows, buttons and headings are the mission page's components
(the .fd-* rules in terminal.html), so the pages share one grammar: smoke or paper ground, one inverted row for the
selection, signal yellow for the current item and the main action only. Entrance motion stays inline: Suite strips it
when a click re-renders the page. Sizes are pixels of the 2560-wide canvas.
"""
import json,re
from pathlib import Path
root=Path(__file__).parent/'assets/apricityui/apricity/afterglow'
src=json.loads((root/'original.json').read_text('utf8'))['layouts']
layouts={}
BACK='<svg viewBox="0 0 20 20" fill="none"><path d="M12.5 3.5 L6 10 L12.5 16.5" stroke="{}" stroke-width="2"/></svg>'
# Category colours of the mission page: season, event, event, dungeon.
EVENT_KIND=['season','event','event','dungeon']
def strings(k):
    return [s.strip() for s in re.findall('>([^<>]+)<',src[k]['doc']) if s.strip()]
def at(css,body,cls='',tag='div'):
    return f'<{tag} class="fd-at {cls}" style="{css}">{body}</{tag}>'
def tap(cls,body,action=None,id='',css=''):
    """A clickable element. Actions are wired by Suite in document order through ref0, ref1, ..."""
    if action:
        id='ref'+str(len(actions));actions.append(action)
    return f'<div id="{id}" class="{cls}"'+(f' style="{css}"' if css else '')+f'>{body}</div>'
def head(en,cn,count=''):
    return f'<div class="fd-h"><span class="sl">//</span><span class="en">{en}</span><span class="cn">{cn}</span><span class="grow"></span><span class="n">{count}</span></div>'
def row(title,sub,action,on=False,no='',kind='',thumb=''):
    return tap('fd-row'+(' on' if on else '')+(f' c-{kind}' if kind else ''),
        thumb+'<i class="bar"></i>'+(f'<span class="no">{no}</span>' if no else '')+
        f'<span class="tx"><b>{title}</b><span class="sub">{sub}</span></span><span class="arr"><i></i></span>',action)
def tab(t,action,on):
    return tap('fd-tab'+(' on' if on else ''),f'<span>{t}</span>',action)
def btn(t,action=None,id='',css=''):
    return tap('fd-btn',f'<i class="mk"></i><span>{t}</span>',action,id,css)
def main(t,action=None,id=''):
    return tap('fd-act',f'<span>{t}</span><span class="stamp">'+BACK.format('#fafafa')+'</span>',action,id)
def base(title,label,planet='',light=False,hint='本地预览 · 不结算'):
    global actions,doc
    actions=[]
    doc=f'<div class="fd{" lt" if light else ""}">'
    if planet:doc+=f'<img class="fd-bg" src="{planet}.jpg"><i class="fd-veil"></i>'
    shell(title,label,light,hint)
def shell(title,label,light,hint):
    global doc
    doc+=('<div class="fd-top"><div class="fd-back" id="agBack">'+BACK.format('#191919' if light else '#fafafa')+'</div>'
        f'<div class="tt">{title}</div><div class="cr"><span class="sl">//</span>TERMINAL / <b>{label}</b></div><span class="grow"></span>'
        f'<span class="hint">{hint}</span><i class="ln"></i></div>')
def save(k):
    layouts[k]={'doc':doc+'</div>','actions':actions}

# Events. The four tabs are independent of the season pass. The server does not supply an event calendar, so the page
# renders no prototype timer and fakes no claim.
events=['a1','a2','a3','a4']
names=[strings(key)[29] for key in events]
planets=['gloam','verdigris','cinnabar','gloam']
for i,k in enumerate(events):
    actions=[]
    doc=(f'<div class="fd"><img id="eventArt" class="fd-bg" style="animation:eventReveal 500ms cubic-bezier(.2,.65,.23,1) both;" src="{planets[i]}.jpg">'
        '<i class="fd-veil ev"></i>')
    shell('活动中心','EVENTS',False,'活动预览 · 不发放奖励')
    body=head('FEATURED','推荐活动',f'{len(names):02d}')
    for j,title in enumerate(names):
        thumb=f'<img id="eventThumb{j}" src="{planets[j]}.jpg"><i class="sh"></i>'
        body+=row(title,['CHECK-IN','FIELD EVENT','WORLD BOSS','DUNGEON'][j],('atab',events[j]),i==j,f'{j+1:02d}',EVENT_KIND[j],thumb)
    doc+=at('left:43px;top:149px;width:560px;',body,'fd-list art')
    data=strings(k)[-16:]
    tasks=[[0,1,2,3],[0],[1],[2]][i]
    body=(f'<div class="cr"><span class="sl">//</span>EVENT <b>{i+1:02d}</b></div>'
        f'<div class="fd-title" style="animation:eventTitle 320ms ease-out 30ms both;">{names[i]}</div>'+head('TASKS','活动任务',f'{len(tasks):02d}'))
    for j,num in enumerate(tasks):
        text=data[num*4+2]
        body+=(f'<div class="fd-task" style="animation:eventCard 340ms cubic-bezier(.16,1,.3,1) {70+j*44}ms both;">'
            f'<img src="event-icon-{num}.png"><span class="tx"><span class="sub">{["FIELD","BOSS","DUNGEON","MISSION"][num]}</span><b>{text}</b></span>'
            +btn(['探索雷达','讨伐雷达','查看副本','查看任务'][num],('eventLink',str([0,0,6,-1][num])))+'</div>')
    doc+=at('right:53px;top:171px;width:1080px;',body,'fd-list')
    save(k)
layouts['activity']=layouts['a1']

# Field manual: paper ground like the settings page.
for k in ['tech']+[s for s in src if re.fullmatch('[ts]\\d-\\d',s)]:
    v=strings(k)
    cur='t1-0' if k=='tech' else k
    aero=cur.startswith('t')
    base('科技教程','FIELD MANUAL',light=True,hint='教程样例 · 规则以当前服务器为准')
    body='<div class="fd-tabs">'+tab('航空学',('tsrv','aero'),aero)+tab('生电',('tsrv','tech'),not aero)+'</div>'
    guides=3 if aero else 2
    body+=head('GUIDES','教程',f'{guides:02d}')
    for i in range(guides):
        mod,kind,title=v[18+i*3:21+i*3]
        tid=('t' if aero else 's')+str(i+1)
        body+=row(title,f'{mod} · {kind}',('tid',tid),cur.startswith(tid),f'{i+1:02d}')
    doc+=at('left:43px;top:149px;width:660px;',body,'fd-list')
    p=next(i for i,s in enumerate(v) if s.startswith('PONDER STORYBOARD'))
    m=v.index('STEP 01')
    n=v.index('// MATERIALS BOM · 推荐材料')
    body=(f'<div class="cr"><span class="sl">//</span>PONDER <b>{v[p+1]}</b></div><div class="fd-title">{v[p+2]}</div>'
        f'<div class="fd-copy">{v[p+3]}</div><div class="fd-tip">{v[p+4]}</div>')
    doc+=at('left:789px;top:171px;width:1000px;',body)
    doc+=at('left:789px;bottom:107px;width:1000px;','<div class="fd-tabs">'+''.join(
        tab(v[m+i],('pstep',str(i)),cur.endswith(str(i))) for i in range(n-m))+'</div>')
    body=head('MATERIALS','推荐材料','03')+''.join(f'<div class="fd-kv"><span>{v[n+1+2*i]}</span><b>{v[n+2+2*i]}</b></div>' for i in range(3))
    body+=head('SERVER','服务器规则')+f'<div class="fd-copy sm">{v[n+8]}</div><div class="fd-code">{v[n+9]}</div>'
    doc+=at('right:53px;top:149px;width:629px;',body,'fd-list')
    doc+=at('right:53px;bottom:107px;',main('关联任务',('screen','quest')),'fd-end')
    save(k)

# Territory: a local simulation; the cell colours are written by Suite and match the legend and the JourneyMap overlay.
base('区块小队','SQUAD / TERRITORY','verdigris',hint='本地模拟 · 不修改服务器领地')
body=head('CHUNKS','区块状态')+'<div class="fd-kv"><span>常加载配额：3 / 6</span></div><div class="fd-copy sm">点击网格切换状态。中心格对应当前区块。</div>'
body+=''.join(f'<div class="fd-key"><i class="{c}"></i><span>{t}</span></div>' for c,t in [('free','空闲'),('claim','领地'),('force','常加载')])
doc+=at('left:43px;top:149px;width:560px;',body,'fd-list')
doc+=at('left:720px;top:171px;',''.join('<div class="fd-line">'+''.join(
    tap('fd-cell'+(' me' if i==j==3 else ''),'<i></i>',('ck',f'{i},{j}')) for i in range(7))+'</div>' for j in range(7)),'fd-grid')
body=head('PERMISSIONS','权限')+''.join(f'<div class="fd-kv"><span>{t}</span>'+tap('fd-sw','关闭',('perm',p))+'</div>'
    for p,t in [('container','访问容器'),('breakBlock','破坏方块'),('autoRally','自动集结提示')])
doc+=at('right:53px;top:149px;width:560px;',body,'fd-list')
doc+=at('right:53px;bottom:107px;',main('前往集结雷达',('screen','radar')),'fd-end')
save('chunk')

for k in ['radar','dungeon']:
    instance=k=='dungeon'
    base('副本协议' if instance else '探索雷达','DUNGEON' if instance else 'SURVEY','cinnabar' if instance else 'gloam',hint='地形实测 · 活动与副本为预览')
    body=head('MODULES','功能入口','04')
    for i,(t,en,dest) in enumerate([('活动中心','EVENTS','activity'),('协议寻访','HEADHUNT','gacha'),('采购中心','STORE','shop'),('任务追踪','MISSION','quest')]):
        body+=row(t,en,('screen',dest),no=f'{i+1:02d}')
    doc+=at('left:43px;top:149px;width:560px;',body,'fd-list')
    # Suite looks three divs back from the hint for the pause button, so nothing with a div goes between these.
    doc+=at('left:43px;bottom:107px;width:560px;','<div class="fd-pair">'+btn('游戏设置',id='esc_opt')+btn('暂停菜单',id='esc_vanilla')+'</div>'
        '<span class="fd-note">pauseScreenMode = ENDFIELD_RADAR</span>')
    doc+=('<div class="fd-scope"><div class="face"><canvas id="radarTerrain" width="512" height="512"></canvas></div><!--DIAL-->'
        '<div class="cap"><b>裂谷盆地 · 冰核巨构</b><span>X -4280 Z 1920 · 18人讨伐中</span></div></div>')
    body='<div class="fd-tabs">'+tab('世界讨伐',('rfocus','boss'),not instance)+tab('副本协议',('rfocus','dungeon'),instance)+'</div>'
    body+=f'<div class="cr" style="margin-top:56px;"><span class="sl">//</span>{"DUNGEON" if instance else "WORLD BOSS"}</div>'
    body+=f'<div class="fd-title">{"霜穹裂隙" if instance else "冰核巨构"}</div>'
    body+='<div class="fd-copy">'+('四人副本样例。需要服务器配置动态维度模板后才能进入。' if instance else '世界讨伐样例。可在地图中将当前位置标记为集结区。')+'</div>'
    doc+=at('right:53px;top:149px;width:560px;',body)
    doc+=at('right:53px;bottom:107px;',main('查看配置提示' if instance else '标记当前位置',id='esc_cta'),'fd-end')
    save(k)
# The survey dial is the HUD minimap's bezel in a slimmer cut, so both instruments read alike.
import runpy
dial=runpy.run_path(str(Path(__file__).with_name('import_hud.py')))['dial'](63.6,3.6,.3)
for k in ('radar','dungeon'):layouts[k]['doc']=layouts[k]['doc'].replace('<!--DIAL-->',dial)
(root/'field.json').write_text(json.dumps(layouts,ensure_ascii=False,separators=(',',':')),encoding='utf8')
