"""Keep graphics settings on the same design system as the rest of the terminal."""
from pathlib import Path
import runpy
controls=runpy.run_path(str(Path(__file__).with_name("smooth_controls.py")))["controls"]
root=Path(__file__).parent/'assets/apricityui/apricity/afterglow'
template=(root/'browser.html').read_text(encoding='utf8')
top=template.split('<div class="tex-dots" style="position:absolute;left:68px;top:885px;')[0].replace('全部选项','图形与光影').replace('/ <b>SETTINGS','/ <b>GRAPHICS')
top=top.replace('</style>',"""
.deck{position:absolute;top:135px;left:36px;width:294px}
.gLabel{font-family:var(--f-label);font-size:14px;letter-spacing:2px;color:#747474}
.gSection{font-size:27px;font-weight:bold;margin:12px 0 26px}
.gNav,.gOption,.gFoot,.gPair,.gBtn,.gKeys{display:flex;flex-direction:row;align-items:center}
.gNav{height:83px;gap:13px;border-left:5px solid transparent;padding-left:18px;cursor:pointer;border-bottom:1px solid #d7d7d7;transition:background-color 200ms ease,color 200ms ease}
.gNav:hover,.gOption:hover{background-color:#ebebea;border-left-color:#fcea00}
.gNav:active,.gOption:active{background-color:#dfdfdd;transition:background-color 50ms ease}
.gNav.on,.gNav.on:hover{background-color:#191919;border-left-color:#fcea00;color:#fafafa;background-image:linear-gradient(90deg,rgba(252,234,0,.12) 0%,rgba(252,234,0,0) 45%)}
.gNav .seq{font-family:var(--f-tech);font-size:15px;color:#999}
.gNav .gn{font-size:19px;font-weight:bold;white-space:nowrap;overflow:hidden;width:230px}
.gNav .source{font-size:12px;letter-spacing:2px;color:#888;margin-top:6px}
.gNav.on .source{color:#bbb}
.gMain{position:absolute;left:386px;top:135px;width:884px}
.gOption{position:relative;height:80px;padding:0 14px 0 18px;border-top:1px solid #d5d5d5;border-left:5px solid transparent;gap:10px;cursor:pointer;transition:background-color 200ms ease}
.gOption.focused{background-color:#e8e8e6;border-left-color:#191919}
.gOption.changed,.gOption.focused.changed{border-left-color:#fcea00}
.gOption.changed .gValue{color:#925000}
.gOption.disabled,.gOption.disabled:hover{opacity:.5;cursor:default;border-left-color:transparent;background-color:transparent;background-image:repeating-linear-gradient(-45deg,rgba(0,0,0,.04) 0px,rgba(0,0,0,.04) 2px,transparent 2px,transparent 8px)}
.gText{width:485px;overflow:hidden;font-size:21px;font-weight:bold;white-space:nowrap;text-overflow:ellipsis}
.gValue{width:238px;text-align:center;font-size:18px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}
.gOption.range .gText{margin-bottom:27px}
.gSlide{width:468px;height:32px;position:absolute;bottom:0;left:20px;cursor:pointer}
.gSlide .railLine{top:12px}
.gSide{position:absolute;left:1332px;top:135px;width:538px}
.gName{font-size:30px;line-height:38px;font-weight:bold;margin:12px 0}
.gDesc{font-size:18px;line-height:30px;color:#555;max-height:550px;overflow:hidden}
.gBadge{position:relative;margin:20px 0 8px;line-height:32px;background:linear-gradient(90deg,#191919,#393939);color:white;font-size:17px;padding:9px 14px;border-left:4px solid #fcea00}
.gPair{justify-content:center;gap:18px;position:absolute;left:385px;top:951px;width:884px}
.gBtn{height:44px;padding:0 24px;justify-content:center;cursor:pointer;background-color:#191919;color:#fafafa;font-size:17px;font-weight:bold;border-radius:0;transition:background-color 200ms ease,color 200ms ease}
.gBtn:hover,.gBtn.primary{background-color:#fcea00;color:#191919}
.gBtn.primary:hover{background-color:#fff15c}
.gBtn:active,.gBtn.primary:active{background-color:#e9d800;transition:background-color 50ms ease}
.gFoot{position:absolute;bottom:0;left:40px;width:1840px;height:68px;border-top:1px solid #aaa;gap:16px}
.gKeys{gap:10px;font-size:16px;color:#555}
#msg{width:475px;color:#8c4500;text-align:right;overflow:hidden;white-space:nowrap}
#crumb2{height:18px;overflow:hidden;white-space:nowrap}
#groupTitle{height:42px;overflow:hidden;white-space:nowrap;margin-bottom:18px}
.gMain .stepKey{flex-shrink:0}
.screen .gFoot .grow{flex-grow:1}
</style>""",1)
nav=''.join(f'<div class="gNav" id="nav{i}"><span class="seq" id="seq{i}">0{i+1}</span><div><div class="gn" id="title{i}"></div><div class="source" id="source{i}"></div></div></div>' for i in range(9))
rows=''.join(f'<div class="gOption" id="opt{i}"><div class="gText" id="name{i}"></div><div class="gSlide" id="slider{i}"><div class="railLine"><div class="qFill" id="progress{i}"><i></i></div></div></div><div class="stepKey" id="minus{i}">−</div><div class="gValue" id="value{i}"></div><div class="stepKey" id="plus{i}">+</div></div>' for i in range(10))
out=top+f"""
<div class="tex-dots" style="position:absolute;left:1332px;top:854px;width:538px;height:90px;pointer-events:none"></div><div class="deck a-left"><div class="gLabel">///　GRAPHICS</div><div class="gSection">渲染设置</div><div style="position:relative;height:664px;overflow:hidden"><div id="scrollNav" style="position:absolute;width:100%;top:0">{nav}</div><div id="scrollNavBar" style="position:absolute;right:0;top:0;width:4px;height:0;background-color:#aaa;pointer-events:none"></div></div></div>
<div class="gMain a-rise"><div class="gLabel" id="crumb2"></div><div class="gSection" id="groupTitle"></div><div style="position:relative;height:720px;overflow:hidden"><div id="scrollRows" style="position:absolute;width:100%;top:0">{rows}</div><div id="scrollRowsBar" style="position:absolute;right:0;top:0;width:4px;height:0;background-color:#aaa;pointer-events:none"></div></div></div>
<div class="gSide a-fade"><div class="gLabel">///　RENDER PIPELINE</div><div class="gBadge" id="pack"></div><div class="ticks" style="margin-bottom:38px"></div><div class="gLabel" id="kind"></div><div class="gName" id="picked"></div><div class="gDesc" id="explain"></div></div>
<div class="gFoot"><div class="gKeys"><span class="key">Esc</span>返回　<span class="key">Q / E</span>切换分类　<span class="key">↑ / ↓</span>选择</div>
<div class="gBtn" id="native">F4　原生设置</div><div class="grow"></div><div id="msg"></div><div class="gBtn" id="undo">还原</div><div class="gBtn primary sweep" id="apply">应用</div></div></div></body></html>"""
(root/'graphics.html').write_bytes(controls(out).encode())
