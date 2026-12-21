"""Import unmodified design sources into AUI. Requires lxml; Java handles prototype events."""
from pathlib import Path
import runpy
controls=runpy.run_path(str(Path(__file__).with_name("smooth_controls.py")))["controls"]
from lxml import html
import json,re,subprocess,tempfile
root=Path(__file__).resolve().parent
dest=root/'assets/apricityui/apricity/afterglow'
base=root.parent/'design'
css=(base/'system/afterglow.css').read_text('utf8')
for folder in ['fonts','tex']:
    for f in (base/'system'/folder).iterdir():
        css=css.replace(folder+'/'+f.name,f.name.lower())
meta={}
for name in ['pass','headhunt','store','settings']:
    raw=(base/'panels'/(name+'.html')).read_text('utf8').split('<script')[0]
    page=html.fromstring(raw+'</body></html>')
    def drop(query):
        for n in page.xpath(query):n.drop_tree()
    def one(query):return page.xpath(query)[0]
    def label(node,value):
        for c in list(node):node.remove(c)
        node.text=value
    def put(node,id):
        node.set('id',id)
        return node
    def sel(c):return '//*[contains(concat(" ",@class," ")," '+c+' ")]'
    drop('//link|//*[@id="wipe"]|//*[@id="toast"]')
    style=one('//style')
    style.text=css+'\n'+style.text.replace('../assets/','')+"""
    .screen .off,.screen .gone{display:none}
    .shell-foot .sys{position:absolute;right:0;top:20px}

    .screen .close,.screen .back{cursor:pointer}
    .screen .shell-foot .grow{display:none}
    .screen .bt{width:304px;clip-path:polygon(0 0,304px 0,304px 118px,294px 128px,0 128px)}
    .screen .pb.one{clip-path:polygon(0 0,360px 0,360px 112px,344px 128px,0 128px)}
    .screen .pb.ten{clip-path:polygon(0 0,420px 0,420px 112px,404px 128px,0 128px)}
    .screen #pay{clip-path:polygon(0 0,400px 0,400px 50px,386px 64px,0 64px)}
    .screen .shell-foot #pend{position:absolute;right:350px}
    .screen .shell-foot #revert{position:absolute;right:184px}
    .screen .shell-foot #apply{position:absolute;right:40px}
    """
    if name=='store':
        drop(sel('list')+'|'+sel('tmr')+'|'+sel('ssn')+'|'+sel('iconbtn')+'|'+sel('step')+'|//*[@id="add"]|'+sel('cap')+'[2]')
        for n in page.xpath(sel('tab')+'//span[@class="n"]'):n.drop_tree()
        put(one(sel('cap')+'/div[@class="val"]'),'wallet')
        put(one(sel('bal')+'/span[1]'),'balance')
        put(one(sel('shell-foot')+'/div[contains(@class,"sys")]'),'sync')
        put(one(sel('dt')),'detail')
        # AUI has no CSS grid. Preserve the five columns, 12px gap and featured double cell.
        style.text+=' .screen .mx{display:block;position:relative;width:1088px;height:804px} .screen .mx .card{position:absolute;} .screen .pair .py{width:100%} '
        for i,n in enumerate(page.xpath('//*[@data-no]')):
            idx=0 if i==0 else i+1
            n.set('style',f'position:absolute;left:{idx%5*220}px;top:{idx//5*204}px;width:{428 if i==0 else 208}px;height:192px;')
            if i==5:
                put(n.xpath('.//div[@class="nm"]')[0],'realName')
                put(n.xpath('.//span[@class="v"]')[0],'realPrice')
            for child in n.xpath('.//div[@class="br"]'):label(child,'样稿' if i!=5 else '联机')
        for i,n in enumerate(page.xpath(sel('sold'))):
            n.set('style',f'position:absolute;left:{660+i*220}px;top:612px;width:208px;height:192px;')
        label(one(sel('ql')),'兑换数量  ×1')
        label(one('//*[@id="d-tg"]'),'')
    if name=='pass':
        one(sel('sb')).addprevious(html.fragment_fromstring('<div class="seasonArt"><img id="passArt" src="gloam.jpg"><div class="seasonFade"></div></div>'))
        style.text+="""
.screen .seasonArt{position:absolute;top:90px;left:0;width:1920px;height:214px;overflow:hidden;background-color:#191919}
.screen #passArt{position:absolute;right:0;top:0;width:960px;height:214px;object-fit:cover}
.screen .seasonFade{position:absolute;left:0;top:0;width:1650px;height:214px;background:linear-gradient(90deg,#fff 0%,#fff 85%,rgba(255,255,255,0) 100%)}
.screen .lvb{left:660px}
.screen .xpb{left:965px;width:450px}
"""
        drop(sel('actb')+'|'+sel('cap')+'|'+sel('hint')+'[span[text()="F"] or span[text()="A"]]')
        n=one(sel('shell-top')+'/'+ 'div[@class="grow"]')
        n.addnext(html.fragment_fromstring('<div class="tag notice">通行证预览 · 样例进度不结算</div>'))
        for n in page.xpath(sel('sys')):label(n,'PROTOCOL PASS   /   PREVIEW')
        # Leaf elements only, and never the stylesheet: the design-system comments mention 领取 too.
        for n in page.xpath('//*[not(*) and not(self::style) and contains(text(),"领取")]'):
            if not n.get('data-go'):label(n,'预览')
    if name=='settings':
        drop(sel('cat')+'/span[contains(@class,"notice")]')
        drop(sel('dm')+'|'+sel('vm')+'|'+sel('sys')+'|'+sel('hint')+'[span[text()="↑"]]')
        drop('//*[@id="pv"]')
        title=one('//*[text()="实时预览"]')
        title.getparent()[0].tail='STATUS　'
        label(title,'当前状态')
        style.text+='.catalog .line{margin-bottom:12px} .catalog .ticks{width:100%;margin-bottom:24px}'

        cats=[
          ('disp','画面','DISPLAY','调整画面与声音。光影和资源包可从完整原版设置进入。',[
            ('CAMERA','镜头',[('fov','视野','改变游戏视角的宽度。',True),('bob','行走时视角摇晃','随脚步移动镜头。'),('gamma','亮度','光影开启时，曝光还受着色器影响。',True)]),
            ('RENDERING','渲染与声音',[('vsync','垂直同步','让帧率与显示器刷新率同步。'),('shadow','实体阴影','显示原版实体脚下的阴影。'),('graphics','Sodium · 图形设置','G   渲染质量、性能与高级选项。','link'),('shaders','Iris · 光影设置','I   切换光影包，编辑当前光影参数。','link'),('video','视频设置','打开游戏的视频与图形选项。','link'),('audio','音乐和声音','调整各类声音的音量。','link')])]),
          ('ui','界面','INTERFACE','管理终端入口和飞行 HUD。开启接管后仍可随时进入原版设置。',[
            ('MINECRAFT','菜单接管',[('take','接管原版设置','从标题页或暂停菜单进入选项时打开此页。按住 Shift 点击可绕过。'),('esc','Esc 优先打开终端','游戏中按 Shift + Esc 仍会打开原版暂停菜单。')]),
            ('HUD DISPLAY','常驻显示',[('hud','常驻 HUD','在游戏画面上显示导航与追踪任务，按 V 可临时切换。'),('jm','接管 JourneyMap 小地图','关闭后交还 JourneyMap 控制小地图。'),('msize','小地图尺寸','调整 HUD 中地图的大小。',True),('zoom','地图比例','调整地图缩放倍率。',True)]),
            ('DEFAULTS','恢复默认',[('reset-ui','重置界面设置','恢复这一页的默认值，按应用后生效。','link')])]),
          ('keys','操作','CONTROLS','鼠标与移动选项直接使用 Minecraft 当前值。',[
            ('MOUSE','鼠标',[('sense','鼠标灵敏度','调整鼠标移动时的视角转速。',True),('invert','反转鼠标','颠倒垂直视角输入。')]),
            ('MOVEMENT','移动',[('jump','自动跳跃','靠近一格高的障碍时自动跳跃。'),('sprint','切换疾跑','开启后无需持续按住疾跑键。'),('sneak','切换潜行','开启后无需持续按住潜行键。'),('controls','控制与按键绑定','在原版控制页修改游戏和模组按键。','link')])]),
          ('comm','通讯','COMMUNICATION','这些选项控制 Minecraft 原版聊天窗口。',[
            ('CHAT','聊天',[('opacity','聊天不透明度','调整原版聊天文字的可见度。',True),('scale','聊天缩放','调整原版聊天窗口的大小。',True),('colors','聊天颜色','显示聊天消息的格式颜色。'),('links','网页链接','允许点击消息里的网址。'),('chat','完整聊天设置','打开原版聊天设置。','link')]),
            ('ACCESSIBILITY','辅助功能',[('subtitles','声音字幕','显示附近游戏声音的方向与名称。'),('access','辅助功能设置','调整字幕和其他辅助选项。','link')])]),
          ('acct','系统','SYSTEM','保留所有原版与第三方选项。返回后，未应用的更改仍会保留。',[
            ('MINECRAFT','原版入口',[('browser','全部游戏选项','浏览 Minecraft 创建的完整选项列表。','link'),('native','完整原版设置','在这里访问资源包、语言、皮肤以及其他模组的选项。','link'),('audio','音乐和声音','打开原版声音分类。','link'),('controls','控制与按键绑定','编辑全部按键映射。','link')])])]
        anchor=one('//*[@id="ds-hud"]').getparent()
        drop('//*[@data-view="row"]')
        for idx,(key,title,en,desc,groups) in enumerate(cats):
            ident='v-'+key
            rail=one('//*[@data-show="'+ident+'"]')
            label(rail.xpath('.//div[@class="ttl"]')[0],title)
            label(rail.xpath('.//div[@class="sub"]')[0],en)
            v=one('//*[@id="'+ident+'"]')
            for c in list(v):
                if 'vh' not in c.get('class','').split():v.remove(c)
            label(v.xpath('.//div[contains(@class,"vd")]')[0],desc)
            if idx!=1:label(v.xpath('.//div[@class="vt"]')[0],title)
            label(v.xpath('.//div[contains(@class,"crumb")]/b')[0],en)
            for gi,(group,cn,rows) in enumerate(groups):
                g=html.fragment_fromstring(f'<div class="grp a-rise d-{4+gi*2}"><div class="sec"><div class="bar"></div><div class="en">{group}</div><div class="cn">{cn}</div></div><div class="opts"></div></div>')
                v.append(g)
                for ri,row in enumerate(rows):
                    k,t,h=row[:3]
                    kind=row[3] if len(row)>3 else False
                    if kind=='link':
                        attrs=f'data-go="{k}"'
                        # Link rows say what they do and carry the design system's "can go there" marker: a yellow bar that
                        # turns into an arrow on hover.
                        ctl=f'<span class="go">{"重置" if k=="reset-ui" else "打开"}</span><span class="mk"><i></i><b></b></span>'
                    else:
                        attrs=f'data-pick="row" data-show="ds-{k}"'
                        ctl=f'<span id="val-ds-{k}" class="agVal"></span>'
                        if kind:
                            ctl=f'<div class="qSlide" id="slide-{k}"><div class="railLine"><div class="qFill" id="quickFill-{k}"><i></i></div></div></div><div id="dec-{k}" class="stepKey">−</div>'+ctl+f'<div class="stepKey" id="inc-{k}">+</div>'
                        else:ctl+=f'<div id="sw-{k}" class="switch"><i></i></div>'
                        # Key hints follow Terminal.settingsKey: arrows step a slider, Space toggles, Enter applies the draft.
                        keys='<span class="key">←</span><span class="key">→</span>调整　拖动滑条连续取值' if kind else '<span class="key">Space</span>切换'
                        anchor.append(html.fragment_fromstring(f'<div class="ds off" id="ds-{k}" data-view="row"><div class="crumb"><span class="sl">//</span>0{idx+1}-{chr(65+gi)}　·　<b>{group}</b></div><div class="dt">{t}</div><div class="de">{en} / {cn}</div><div class="db">{h}</div><div class="dh">{keys}　<span class="key">Enter</span>应用</div><div class="dk">{"config/afterglow-ui.json" if idx==1 else "Minecraft · options.txt"}</div></div>'))
                    g[-1].append(html.fragment_fromstring(f'<div class="opt" {attrs}><div class="lab"><div class="n">{t}</div><div class="s">{h}</div></div><div class="ctl">{ctl}</div></div>'))
        put(one('//*[text()="1920 × 1080 · GUI AUTO"]'),'resolution')
        one('//*[@id="pend"]').addprevious(html.fragment_fromstring('<div id="catalogLink" data-go="browser" class="hint link"><span class="key">A</span>全部选项</div>'))
        for key,title in [('pv-s','HUD'),('pv-a','原版入口'),('pv-m','小地图')]:
            label(one(f'//*[@id="{key}"]/../span[1]'),title)
        anchor.append(html.fragment_fromstring('<div class="ds off" id="systemInfo"><div class="crumb"><span class="sl">//</span>05　·　<b>MINECRAFT</b></div><div class="dt">完整原版设置</div><div class="de">SYSTEM / MINECRAFT</div><div class="db">按 F4 直接打开原版选项。在标题页或暂停菜单按住 Shift 点击选项，也可临时跳过接管。</div></div>'))
        # Where the sample live preview was: how drafts are saved, and the shortcuts the footer has no room for.
        anchor.addnext(html.fragment_fromstring('<div class="saveCard a-fade d-8"><div class="sec"><div class="bar"></div><div class="en">DRAFT &amp; SAVE</div><div class="cn">暂存与保存</div></div>'
            '<div class="sv"><span class="tag line">暂存</span>改动先暂存，左缘黄条标出改过的项；按 Enter 或点应用才写入，点还原撤销全部暂存。</div>'
            '<div class="sv"><span class="tag line">存档</span>画面、操作、通讯写入 Minecraft options.txt；界面写入 config/afterglow-ui.json。</div>'
            '<div class="sv"><span class="tag line">快捷</span><span class="key">G</span>图形设置　<span class="key">I</span>光影设置　<span class="key">A</span>全部选项　<span class="key">F4</span>原版设置</div></div>'))
        label(one(sel('hint')+'[span[text()="Esc"]]'),'Esc　返回')
        one('//*[@id="pend"]').addprevious(html.fragment_fromstring('<div id="nativeLink" data-go="native" class="hint link"><span class="key">F4</span>原版设置</div>'))
        style.text+="""
        .screen .opt{height:68px;cursor:pointer}
        .screen .opt::before{top:0;bottom:0;transition:opacity 200ms ease,background-color 200ms ease}
        .screen .opt:hover{background-color:#eeeeed}
        .screen .opt:hover::before{opacity:1}
        .screen .opt:active{background-color:#e4e4e1;transition:background-color 50ms ease}
        .screen .opt.on{background-color:#e9e9e6}
        .screen .opt.on::before{opacity:1;background-color:#191919}
        .screen .ds .dh{display:flex;flex-direction:row;align-items:center;gap:8px;margin-top:18px;font-size:15px;color:#626262;line-height:1}
        .screen .saveCard{position:absolute;left:0;top:548px;width:640px;padding:22px 24px;background-color:#fafafa;box-shadow:0 0 12px rgba(0,0,0,.06);background-image:linear-gradient(180deg,#ffffff 0%,rgba(255,255,255,0) 40%,rgba(0,0,0,.03) 100%)}
        .screen .saveCard .sv{display:flex;flex-direction:row;align-items:center;gap:10px;margin-top:14px;font-size:15px;line-height:1.5;color:#484848}
        .screen .saveCard .sv .tag{flex-shrink:0}
        .screen .act#apply:not(.ready){background-color:#e6e6e6;color:#8a8a8a;box-shadow:none;cursor:default}
        .screen .act#apply:not(.ready) .stamp{background-color:#b3b3b3}
        .screen .act#apply:not(.ready)::after{display:none}
        .screen .opt .n{font-size:19px;font-weight:bold}
        .screen .opt .s{font-size:14px;color:#666}
        .screen .grp{margin-top:24px}
        .screen .grp .sec{margin-bottom:9px}
        .screen .agVal{font-family:var(--f-tech);font-size:18px;min-width:62px;text-align:center}
        .qSlide{position:relative;width:185px;height:44px;cursor:pointer}
        .railLine{position:absolute;left:0;top:19px;width:100%;height:6px;background-color:#c7c7c7;pointer-events:none}
        .qFill{position:relative;height:6px;background-color:#191919;pointer-events:none}
        .qFill i{position:absolute;top:-6px;right:-9px;width:18px;height:18px;border-radius:10px;background-color:#fcea00;border:3px solid #191919;pointer-events:none}
        .qSlide:hover .qFill i{background-color:#fafafa}
        .screen .stepKey{width:34px;height:34px;line-height:32px;text-align:center;background-color:#191919;color:white;font-size:23px;border-radius:17px;cursor:pointer;transition:opacity 200ms ease}
        .screen .stepKey:hover{background-color:#fcea00;color:#191919}
        .screen .stepKey:active{opacity:.5;transition:opacity 50ms ease}
        .screen .opt .go{font-size:15px;color:#626262;transition:color 200ms ease}
        .screen .opt:hover .go{color:#191919}
        .screen .opt .mk{margin-right:8px}
        .screen .opt .mk i{width:4px;box-shadow:0 0 0 1px #d6c600}
        .screen .opt .mk b{background-color:#191919}
        .screen .opt:hover .mk i{opacity:0;transform:translateX(6px)}
        .screen .opt:hover .mk b{opacity:1;transform:translateX(4px)}
        .screen .hint.link{position:relative;height:32px;padding:0 10px 0 13px;color:#484848;cursor:pointer;transition:background-color 200ms ease,color 200ms ease}
        .screen .hint.link::before{content:"";position:absolute;left:0;top:8px;width:3px;height:16px;background-color:#fcea00}
        .screen .hint.link:hover{background-color:#eeeeed;color:#191919}
        .screen .hint.link:active{background-color:#e4e4e1;transition:background-color 50ms ease}
        #nativeLink,#catalogLink{margin-left:12px}
        .screen .switch.on i{background-color:#fcea00}
        .screen .opt.changed::before{opacity:1;background-color:#fcea00}
        .screen .opt.changed .agVal{color:#925000}
        .screen #apply.ready{background-color:#fcea00}
        """
    if name=='headhunt':
        drop('//*[@data-go="operator.html"]')
        # AUI lacks text-stroke. Outline the exact words using the original display face.
        with tempfile.TemporaryDirectory() as classes:
            subprocess.run(['javac','-d',classes,str(root/'OrbitOutline.java')],check=True)
            for i,n in enumerate(page.xpath(sel('gt'))):
                size=140 if i==2 else 176
                words=[n.text,n[0].tail]
                label(n,'')
                for row,word in enumerate(words):
                    svg=subprocess.check_output(['java','-cp',classes,'OrbitOutline',str(dest/'archivoexpanded-bold.ttf'),word],text=True)
                    width,height=[float(s)*size/264 for s in re.search(r'viewBox="0 0 ([0-9.]+) ([0-9.]+)"',svg).groups()]
                    glyph=html.fragment_fromstring(svg.replace('stroke-width="1.5"','stroke-width="3"'))
                    glyph.set('style',f'position:absolute;left:{width*0.375}px;top:{size*(row*.96+.1)+height*.375}px;width:{width/4}px;height:{height/4}px;transform:scale(4);opacity:.42;')
                    n.append(glyph)
        style.text+=' .screen .gt{width:860px;height:360px} .screen .pb .dg{opacity:.22} .screen .pity .pm .grow{width:36px;flex-grow:0} '
        for n in page.xpath(sel('sys')):label(n,'HEADHUNT    /    PREVIEW')
    if name in ('store','pass','headhunt'):
        # No waiting on the first usable frame. Stagger only decorative content.
        for node in page.xpath('//*[@class]'):
            node.set('class',' '.join(v for v in node.get('class').split() if not re.fullmatch(r'd-[0-9]+|a-flash|a-far-r|a-far|a-left|a-right|a-rise|a-fade',v)))
        style.text+="""
        @keyframes panelIn{from{opacity:.55;transform:translateY(9px)}to{opacity:1;transform:translateY(0)}}
        @keyframes panelItem{from{opacity:.45;transform:translateY(10px)}to{opacity:1;transform:translateY(0)}}
        @keyframes panelAccent{from{transform:scale(.92);opacity:.55}to{transform:scale(1);opacity:1}}
        @keyframes panelLight{from{opacity:.65}to{opacity:1}}
        .screen .shell-top,.screen .shell-foot{animation:none}
        .screen .cell,.screen .mb.done{cursor:default}
        .screen .card .art,.screen .tab,.screen .bt{transition:background-color 140ms ease-out,opacity 140ms ease-out}
        .screen .mv,.screen .dlg,.screen .view .tb{animation:panelIn 240ms cubic-bezier(.16,1,.3,1) both}
        .screen .art .fig{animation:panelIn 360ms cubic-bezier(.16,1,.3,1) both}
        .screen .bgimg,.screen .seasonArt,.screen .floor{animation:panelLight 300ms ease-out both}
        .screen .pull,.screen .dt,.screen .pnote,.screen .gt,.screen .ssn,.screen .alb{animation:panelIn 230ms ease-out both}
        .screen .xpb .prog i,.screen .pity .prog i,.screen .railf{animation:ag-draw 380ms ease-out both}
        .screen .col.cur .th,.screen .card.on .art img,.screen .itemDetail{animation:panelAccent 220ms ease-out both}
        .screen .col.cur .brk i,.screen .card.on .brk i{animation:ag-brk 170ms ease-out both}
        .screen .py.unavailable,.screen .py.unavailable:hover{background-color:#dededb;color:#575757;cursor:default;pointer-events:none}
        .screen .cell:hover{transform:none;box-shadow:none}
        """
        if name=='pass':
            for n in page.xpath(sel('mb')+'[contains(@class,"can")]'):
                n.attrib.pop('data-toggle',None);n.set('class','mb done');label(n,'已达成')
            for i,n in enumerate(page.xpath(sel('col'))):
                n.set('style',n.get('style','')+f';animation:panelItem 240ms ease-out {min(i,10)*16}ms both;')
            for n in page.xpath(sel('mv')):
                for i,row in enumerate(n.xpath('.//div[contains(@class,"mr row-x")]')):
                    row.set('style',f'animation:panelItem 200ms ease-out {i*24}ms both;')
        if name=='store':
            for i,n in enumerate(page.xpath('//*[@data-no]')):
                n.set('style',n.get('style','')+f';animation:panelItem 230ms ease-out {i//5*30+i%5*12}ms both;')
            put(one(sel('et')),'shelfStatus')
            label(one(sel('ed')),'当前没有可兑换的商品。可返回赛季精选查看商品，或前往任务获取积分。')
            label(one(sel('ql')),'数量  ×1')
        if name=='headhunt':
            for n in page.xpath('//*[text()="寻访确认"]'):label(n,'寻访消耗预览')
            for n in page.xpath('//*[text()="确认（预览）"]'):
                parent=n.getparent()
                for child in list(parent):
                    if child!=n:child.drop_tree()
                label(n,'返回卡池')
            for n in page.xpath(sel('pv')+'/span[@class="s"]'):label(n,'仅展示消耗，不扣除资源，不生成寻访结果。')
        runpy.run_path(str(root/'panel_vectors.py'))['bake'](page,name,style,dest)
    entries=[]
    for n in page.xpath('//*[@data-go or @data-view or @data-pick]'):
        id=n.get('id') or 'proto'+str(len(entries))
        put(n,id)
        entry=[id,n.get('class',''),n.get('data-go',''),n.get('data-view',''),n.get('data-pick',''),n.get('data-show','')]
        if n.get('data-no'):
            entry+=[n.get('data-'+k,'') for k in 'no name en desc price lim ref give srv'.split()]
            entry+=[n.xpath('.//div[@class="inc"]')[0].text_content(),f'<img class="vector itemDetail" src="{n.attrib["data-detail"]}" style="width:164px;height:164px;pointer-events:none;">']
        entries.append(entry)
    out=html.tostring(page,encoding='unicode').replace('viewbox=','viewBox=').replace('preserveaspectratio=','preserveAspectRatio=')
    (dest/(name+'.html')).write_bytes(controls(out).encode())
    meta[name]=entries

    if name=='settings':
        # The full catalog shares the shell, typography and footer with quick preferences.
        center=one('//*[@id="screen"]')
        for el in list(center):
            if 'shell-top' not in (el.get('class') or ''):center.remove(el)
        put(one(sel('back')),'navBack')
        put(one(sel('close')),'navDone')
        label(one(sel('title-cn')),'全部选项')
        style.text+="""
        .catalog{position:absolute;top:138px;left:68px;width:465px}
        .catalog .dt{font-size:47px;font-weight:bold;margin:24px 0 20px 0}
        .catalog .db{font-size:19px;color:#606060;line-height:32px;margin-top:18px}
        .browserList{position:absolute;top:124px;left:604px;width:1236px}
        .browserRow{position:relative;display:flex;flex-direction:row;align-items:center;height:82px;gap:22px;border-top:1px solid #cdcdcd;padding:0 20px;cursor:pointer;border-left:5px solid transparent;transition:background-color 200ms ease,color 200ms ease}
        .browserRow .barLine{position:absolute;left:74px;bottom:0;width:846px;height:30px;cursor:pointer}
        .barLine .railLine{top:11px}
        .barLine .qFill i{background-color:white}
        .selected .barLine .qFill i,.barLine:hover .qFill i{background-color:#fcea00}
        .selected .barLine .railLine{background-color:#555}
        .selected .barLine .qFill{background-color:#fcea00}
        .browserRow.slider .rowName{margin-bottom:18px}
        .pager .navKey:hover{background-color:#fcea00;color:#191919}
        .screen .shell-foot .sys{right:40px;width:370px;text-align:right;white-space:nowrap}

        #itemCount{font-family:var(--f-tech);font-size:26px;letter-spacing:3px;margin:34px 0 14px}
        .catalog .line{background-color:#bbb;height:5px;margin:0 0 36px}
        #meter{height:100%;background-color:#191919;border-right:10px solid #fcea00}
        .browserRow:hover{background-color:#dedede;border-left-color:#fcea00}
        .browserRow:active{background-color:#d2d2d2;transition:background-color 50ms ease}
        .browserRow.selected,.browserRow.selected:hover{background-color:#191919;color:#fafafa;border-left-color:#fcea00;background-image:linear-gradient(90deg,rgba(252,234,0,.12) 0%,rgba(252,234,0,0) 40%)}
        .browserRow.muted,.browserRow.muted:hover{opacity:.46;cursor:default;border-left-color:transparent}
        .browserRow.muted .choice{background-color:#d9d9d9;color:#8a8a8a}
        .serial{font-family:var(--f-tech);font-size:18px;color:#888}
        .rowName{font-size:22px;font-weight:bold;width:886px;white-space:nowrap;text-overflow:ellipsis;overflow:hidden}
        .choice{position:relative;height:40px;min-width:40px;padding:0 12px;font-size:17px;font-weight:bold;line-height:40px;background-color:#191919;color:#fafafa;text-align:center;cursor:pointer;transition:background-color 200ms ease,color 200ms ease}
        .choice::after{content:"";position:absolute;right:0;bottom:0;width:7px;height:7px;background-color:#fcea00;clip-path:polygon(100% 0,100% 100%,0 100%);pointer-events:none}
        .choice:hover,.selected .choice{background-color:#fcea00;color:#191919}
        .choice:hover::after,.selected .choice::after{background-color:#191919}
        .choice:active,.selected .choice:active{background-color:#e9d800;transition:background-color 50ms ease}
        .browserRow.muted .choice::after{display:none}
        .browserRow .off{display:none}
        .catalog .key{margin-right:8px}
        .navKey{position:relative;height:44px;padding:0 18px 0 28px;border-radius:4px;background-color:#191919;color:#fafafa;font-size:17px;font-weight:bold;line-height:44px;cursor:pointer;transition:background-color 200ms ease}
        .navKey::before{content:"";position:absolute;left:13px;top:13px;width:3px;height:18px;background-color:#fcea00}
        .navKey:hover{background-color:#383838}
        .navKey:active{background-color:#000000;transition:background-color 50ms ease}
        .catalog .t-label{color:#666}
        #browserLabel{font-size:24px;font-weight:bold;margin-top:22px}
        #browserHint{font-size:18px;line-height:30px;color:#444;margin-top:14px}
        """
        center.append(html.fragment_fromstring('<div class="tex-dots" style="position:absolute;left:68px;top:885px;width:465px;height:80px;pointer-events:none"></div>'))
        center.append(html.fragment_fromstring('<div class="catalog a-left"><div class="crumb"><span class="sl">//</span> MINECRAFT　/　OPTIONS</div><div class="dt" id="caption"></div><div id="itemCount"></div><div class="line"><div id="meter"></div></div><div class="ticks"></div><div class="t-label">SELECTION</div><div id="browserLabel"></div><div id="browserHint"></div></div>'))
        rows=''.join(f'<div class="browserRow" id="row{i}"><div class="serial" id="seq{i}"></div><div class="rowName" id="text{i}"></div><div class="barLine" id="track{i}"><div class="railLine"><div class="qFill" id="fill{i}"><i></i></div></div></div><div class="choice" id="left{i}"></div><div class="choice" id="right{i}"></div></div>' for i in range(11))
        center.append(html.fragment_fromstring('<div class="browserList a-rise" style="height:820px;overflow:hidden"><div id="scrollRows" style="position:absolute;width:100%;top:0">'+rows+'</div><div id="scrollRowsBar" style="position:absolute;right:0;top:0;width:4px;height:0;background-color:#aaa;pointer-events:none"></div></div>'))
        center.append(html.fragment_fromstring('<div class="shell-foot"><div class="line"></div><div class="hint"><span class="key">Esc</span>返回</div><div class="hint"><span class="key">滚轮</span>滚动</div><div class="hint"><span class="key">↑ / ↓</span>选择</div><div class="hint"><span class="key">Enter</span>操作</div><div class="hint link" id="original"><span class="key">F4</span>原版界面</div><div class="sys">MINECRAFT　/　原版选项</div></div>'))
        style.text+="""
        .filters{position:absolute;left:68px;top:580px;width:465px}
        .query{background-color:#efefed;font-size:22px;padding:16px;border-left:5px solid #bbb;cursor:pointer;margin:10px 0 24px}
        .query.typing{background-color:#191919;color:white;border-left-color:#fcea00}
        #resetFilter{width:165px;text-align:center}
        """
        center.append(html.fragment_fromstring('<div class="off" id="keyFilters"><div class="t-label">模组　 /　MOD</div><div id="filter1"></div><div class="t-label">按键　 /　KEY　　 Ctrl + F</div><div id="filter2"></div><div id="resetFilter" class="navKey">清空筛选</div></div>'))
        (dest/'browser.html').write_bytes(controls(html.tostring(page,encoding='unicode').replace('viewbox=','viewBox=')).encode())

(dest/'panels.json').write_bytes(json.dumps(meta,ensure_ascii=False).encode())

# SeasonDeck host page (store / pass / headhunt in game): design tokens, shell, keyframes and the deck components.
# SeasonDeck.java writes the markup into #liveRoot; this page only carries styles.
deck=(base/'system/deck.css').read_text('utf8')
(dest/'live.html').write_bytes(('<html><head><meta charset="UTF-8"><meta name="aui-viewport" content="mode=browser,width=1920,user-scalable=false">'
    '<meta name="aui-mouse-events" content="intercept">\n<style>\n'+css+'\n'+deck+
    '\n#liveRoot{position:absolute;left:0;top:0;width:100%;height:100%;overflow:hidden}\n</style></head><body><div id="liveRoot"></div></body></html>').encode())
