"""Build the flight HUD pages, tracking.html (passive overlay) and interaction.html (pointer screen).

Both pages come from one template, so their ids match and FlightHud can write into either. Layout, type,
colour, icons and motion follow design/README.md, row 12: the centre stays clear and the corners hold
groups (navigation and minimap top left, tracked mission under it, channel bottom left, menu and status
top right). Readability comes from corner and edge gradients, not solid plates: icons stand on the shade
without tiles, and key caps stay quiet except while they are being taught (first seconds, pointer).

tracking.html plays the entrance once, when FlightHud creates the overlay (joining a world, toggling
the HUD). interaction.html is created on every pointer press, so the HUD itself appears without motion
there and only the pointer affordances wipe in. Neither page loops an animation.
"""
import math, pathlib

p = pathlib.Path(__file__).resolve().parent / 'assets/apricityui/apricity/afterglow'

# One line-icon family: 24 px grid, 1.6 px stroke, round ends, no fills and no accent colour. Signal yellow
# stays for real signals (tracking, completion, unread, the heading), never for decoration.
LINE = ('<svg viewBox="0 0 24 24" fill="none" stroke="{}" stroke-width="1.6" stroke-linecap="round" '
        'stroke-linejoin="round" style="width:100%;height:100%;">{}</svg>')


def glyph(shapes, ink='rgba(250,250,250,0.92)', halo=False):
    """halo: each shape is first drawn as a wider dark stroke, so the line stays legible over bright scenes without a
    tile behind it; the SVG is rasterised once, so this costs nothing per frame (no CSS filter)."""
    under = [x.replace('></', ' stroke="rgba(10,10,10,0.5)" stroke-width="3.6"></', 1) for x in shapes] if halo else []
    return LINE.format(ink, ''.join(under + list(shapes)))


ACTIONS = ('guide', 'party', 'quests', 'chat', 'shop', 'pull', 'events', 'boss', 'dungeon', 'radar')
KEYS = ('guideKey', 'partyKey', 'questKey', 'chatKey', 'shopKey', 'pullKey', 'eventKey', 'bossKey', 'dungeonKey', 'radarKey')
NAMES = ('教程', '小队', '任务', '通讯', '采购', '寻访', '活动', '讨伐', '副本', '雷达')
icons = {
    # tutorial: an open manual
    'guide': glyph(('<path d="M12 7.2V19.4"></path>',
                    '<path d="M12 7.2C10.4 5.9 7.7 5.5 4.5 5.8V17.9C7.7 17.6 10.4 18.1 12 19.4C13.6 18.1 16.3 17.6 19.5 17.9V5.8C16.3 5.5 13.6 5.9 12 7.2Z"></path>'), halo=True),
    # squad: two members
    'party': glyph(('<circle cx="9" cy="8.6" r="3.1"></circle>',
                    '<path d="M3.6 19.2C3.9 15.9 6.1 14 9 14C11.9 14 14.1 15.9 14.4 19.2"></path>',
                    '<path d="M15.4 5.9C17 6.1 18.2 7.3 18.2 8.9C18.2 10.5 17 11.7 15.4 11.9"></path>',
                    '<path d="M17 14.4C19 14.9 20.3 16.6 20.5 19.2"></path>'), halo=True),
    # missions: a clipboard
    'quests': glyph(('<path d="M8.5 5H6V20.5H18V5H15.5"></path>', '<path d="M9 3.5H15V6.5H9Z"></path>',
                     '<path d="M9 11H15M9 14.5H15M9 18H12.5"></path>'), halo=True),
    # comms: a speech bubble
    'chat': glyph(('<path d="M4 5H20V16H11.5L7.5 19.5V16H4Z"></path>', '<path d="M8 9.4H16M8 12.4H13"></path>'), halo=True),
    # store: a cart
    'shop': glyph(('<path d="M3 4.5H5.6L7.7 15H17.7L19.8 7.6H6.3"></path>',
                   '<circle cx="9.3" cy="18.9" r="1.4"></circle>', '<circle cx="16.3" cy="18.9" r="1.4"></circle>'), halo=True),
    # headhunt: a four-point star
    'pull': glyph(('<path d="M12 3L14 10L21 12L14 14L12 21L10 14L3 12L10 10Z"></path>',), halo=True),
    # events: a pennant
    'events': glyph(('<path d="M6 21V3.8"></path>', '<path d="M6 4.6H18.4L15.8 8.6L18.4 12.6H6"></path>'), halo=True),
    # world boss: a target
    'boss': glyph(('<circle cx="12" cy="12" r="7"></circle>', '<circle cx="12" cy="12" r="2.2"></circle>',
                   '<path d="M12 2.5V6.5M12 17.5V21.5M2.5 12H6.5M17.5 12H21.5"></path>'), halo=True),
    # dungeon: a gate in a hexagon
    'dungeon': glyph(('<path d="M12 3L20 7.5V16.5L12 21L4 16.5V7.5Z"></path>', '<path d="M12 7.6L16 9.9V14.1L12 16.4L8 14.1V9.9Z"></path>'), halo=True),
    # radar: rings and a sweep
    'radar': glyph(('<circle cx="12" cy="12" r="8.5"></circle>', '<circle cx="12" cy="12" r="4.5"></circle>', '<path d="M12 12L18 6"></path>'), halo=True),
}
fold = glyph(('<path d="M6 9.5L12 15.5L18 9.5"></path>',))
send = glyph(('<path d="M4.5 12H18.5M13.5 7L18.5 12L13.5 17"></path>',), '#141414')


def action(i, extra=''):
    name = ACTIONS[i]
    return (f'<div id="go_{name}" class="action"><div class="ic"><i class="hl"></i>{icons[name]}{extra}</div>'
            f'<div id="{KEYS[i]}" class="cap"></div><span class="lb">{NAMES[i]}</span></div>')


# Dial: a smoke bezel (from the inner radius to 69.4) carries the ticks and the cardinal letters, so nothing is printed on
# the terrain. Ticks every 10 degrees, longer every 30, none under the four letters; north is a signal plate.
def tick(a, r1, r2):
    t = math.radians(a)
    return (f'M{70 + r1 * math.sin(t):.2f} {70 - r1 * math.cos(t):.2f}'
            f'L{70 + r2 * math.sin(t):.2f} {70 - r2 * math.cos(t):.2f}')


def plate(a, half, r1, r2):
    """Annular sector centred on bearing a."""
    p = lambda b, r: f'{70 + r * math.sin(math.radians(b)):.2f} {70 - r * math.cos(math.radians(b)):.2f}'
    return (f'M{p(a - half, r1)}L{p(a - half, r2)}A{r2} {r2} 0 0 1 {p(a + half, r2)}'
            f'L{p(a + half, r1)}A{r1} {r1} 0 0 0 {p(a - half, r1)}Z')


def dial(inner, north, line):
    """Bezel and letters. inner: terrain radius of 70; north: half width of the plate in degrees; line: hairline width.
    import_field.py draws the radar page's larger dial with the same function and a slimmer bezel."""
    band = 69.4 - inner
    minor = ''.join(tick(a, 68.6 - band * 0.25, 68.6) for a in range(0, 360, 10) if a % 30 and min(a % 90, 90 - a % 90) > 10)
    major = ''.join(tick(a, 68.6 - band * 0.46, 68.6) for a in range(0, 360, 30) if a % 90)
    return ('<svg class="ring" viewBox="0 0 140 140">'
            f'<circle cx="70" cy="70" r="{69.4 - band / 2:.2f}" fill="none" stroke="rgba(20,20,20,0.88)" stroke-width="{band:.2f}"></circle>'
            f'<circle cx="70" cy="70" r="69.4" fill="none" stroke="rgba(255,255,255,0.5)" stroke-width="{line}"></circle>'
            f'<circle cx="70" cy="70" r="{inner}" fill="none" stroke="rgba(255,255,255,0.3)" stroke-width="{line}"></circle>'
            f'<path d="{minor}" fill="none" stroke="rgba(255,255,255,0.4)" stroke-width="{line * 1.1:.2f}"></path>'
            f'<path d="{major}" fill="none" stroke="rgba(255,255,255,0.8)" stroke-width="{line * 1.5:.2f}"></path>'
            f'<circle cx="70" cy="70" r="{inner / 2:.1f}" fill="none" stroke="rgba(255,255,255,0.16)" stroke-width="{line}"></circle>'
            f'<path d="{plate(0, north, inner, 69.4)}" fill="#FCEA00"></path></svg>'
            '<div class="cp n">N</div><div class="cp e">E</div><div class="cp s">S</div><div class="cp w">W</div>')
# View cone and the player's arrow; FlightHud rotates #bearing with the player's yaw. The cone ends at the bezel.
needle = ('<svg viewBox="0 0 140 140"><path d="M70 70L41.8 21.2A56.4 56.4 0 0 1 98.2 21.2Z" fill="rgba(250,250,250,0.1)"></path>'
          '<path d="M70 70L41.8 21.2M70 70L98.2 21.2" fill="none" stroke="rgba(250,250,250,0.34)" stroke-width="0.7"></path>'
          '<polygon points="70,59.5 76.6,77 70,72.8 63.4,77" fill="#FCEA00" stroke="#141414" stroke-width="1.6"></polygon></svg>')
track = ('<svg class="trk" viewBox="0 0 18 18"><circle cx="9" cy="9" r="6.6" fill="none" stroke="#FCEA00" stroke-width="2"></circle>'
         '<circle cx="9" cy="9" r="2.4" fill="#FCEA00"></circle></svg>')
check = ('<svg class="ok" viewBox="0 0 18 18"><circle cx="9" cy="9" r="8.4" fill="#141414"></circle>'
         '<path d="M5 9.4L7.9 12.2L13.2 6.4" fill="none" stroke="#FCEA00" stroke-width="2"></path></svg>')

tabs = ''.join(f'<div id="channel{i}" class="tab">{name}<i class="dot"></i></div>'
               for i, name in enumerate(('全部', '航空学', '生电', '小队', '系统')))

body = (
    '<div class="scrim s-tl"></div><div class="scrim s-tr"></div>'
    # Top left: where am I (server, dimension, coordinates), the dial, four quick actions.
    '<div class="g-tl">'
    '<div class="loc"><span id="node"></span><span id="dimension"></span><span id="coords"></span></div>'
    '<div class="deck">'
    '<div id="minimapBtn" style="width:264px;"><div class="disc"></div>'
    '<canvas id="terrain" width="256" height="256"></canvas>' + dial(56.4, 8, 0.8) +
    '<div id="bearing" style="transform-origin:50% 50%;">' + needle + '</div>'
    '<div class="note nd"><b>无地表数据</b><span>NO SURFACE DATA</span></div>'
    '<div class="note sp"><span>DEEP SPACE RADAR</span></div></div>'
    '<div class="quick">' + action(0) + action(1) + action(2) +
    action(3, '<i id="chatUnread" class="pip"></i>') + '</div></div>'
    # Tracked mission: type bar, objective, progress; inverts with a signal sweep when complete.
    '<div id="mission" class="off"><div class="plate"></div><div class="inv"></div><i class="tbar"></i>'
    '<div class="mh"><span class="tk">TRACKING</span><span class="kind"></span><span class="st">已完成</span></div>'
    '<div class="mt">' + track + check + '<div id="target"></div></div>'
    '<div class="mo"><div id="objective"></div><div id="count"></div></div>'
    '<div class="mbar"><i id="fill" style="width:0%;"></i></div><div class="sweep"></div></div>'
    '<div id="idle" class="off"><i class="tbar"></i>'
    '<div class="ih"><span class="tk">NO ACTIVE TRACK</span>未追踪任务</div>'
    '<div class="it"><span id="idleKey" class="cap"></span>打开任务页，点击「追踪」显示目标与进度</div></div>'
    '</div>'
    # Top right: menu row; FlightHud lowers #topRight below the vanilla status-effect icons.
    '<div class="g-tr"><div id="topRight"><div class="row">' + ''.join(action(i) for i in range(4, 9)) +
    '<i class="vr"></i>' + action(9) + '</div>'
    '<div class="ptr"><span id="ptrKey" class="cap"></span><span class="t-pass">按住呼出指针，点选图标</span>'
    '<span class="t-ptr">指针模式 · 点击图标前往 · Esc 返回驾驶</span></div></div></div>'
    # Bottom left: channel. Passive it shows new lines for nine seconds; the pointer screen adds compose.
    '<div id="feed" class="off"><div class="fbg"></div><i class="fedge"></i>'
    '<div id="channel">' + tabs + '<div class="grow"></div><div id="fold" class="action">' + fold + '</div></div>'
    '<div id="lines"></div>'
    '<div id="compose" class="off"><div class="field"><input type="text" id="chatInput" maxlength="256" placeholder="输入消息或命令" /></div>'
    '<div id="send" class="action">' + send + '</div></div>'
    '<div class="ftr"><div id="status"></div><div class="grow"></div>'
    '<span class="hint h-pass"><span id="replyKey" class="cap"></span>回复</span>'
    '<span class="hint h-open"><span class="cap">Enter</span>发送<span class="cap">Esc</span>收起</span></div></div>'
)

common = r'''
@font-face{font-family:"AG Label";src:url("archivoexpanded-medium.ttf");}
@font-face{font-family:"AG Tech";src:url("spacegrotesk-medium.ttf");}
html,body{margin:0;width:100%;height:100%;overflow:hidden;background-color:transparent;font-family:"Microsoft YaHei UI",default,sans-serif;color:#fafafa;}
svg,canvas{image-rendering:high-quality;}
.off{display:none;}
.grow{flex-grow:1;}
/* Corner shade: a diagonal fade carries the text, the scene stays visible. */
.scrim{position:absolute;}
.s-tl{left:0;top:0;width:1180px;height:980px;background-image:linear-gradient(135deg,rgba(8,8,8,0.6) 0%,rgba(8,8,8,0.32) 26%,rgba(8,8,8,0) 54%);}
.s-tr{right:0;top:0;width:1100px;height:520px;background-image:linear-gradient(225deg,rgba(8,8,8,0.55) 0%,rgba(8,8,8,0.24) 28%,rgba(8,8,8,0) 56%);}
/* Key caps: paper caps with the technical face, one size everywhere. */
.cap{display:block;min-width:30px;max-width:132px;height:26px;padding:0 7px;box-sizing:border-box;background-color:rgba(20,20,20,0.5);color:#e6e6e6;border-radius:2px;
  box-shadow:inset 0px 0px 0px 1px rgba(255,255,255,0.32);font-family:"AG Tech";font-size:17px;line-height:26px;text-align:center;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}
.lb{display:none;}

.g-tl{position:absolute;left:40px;top:2.94551%;display:flex;flex-direction:column;gap:18px;}
.loc{position:relative;display:flex;flex-direction:row;align-items:center;height:34px;margin-bottom:6px;}
#node{height:34px;padding:0 12px;background-color:#fafafa;color:#141414;font-size:21px;line-height:34px;font-weight:bold;white-space:nowrap;}
#dimension{height:34px;padding:0 14px;background-color:rgba(20,20,20,0.74);color:#fafafa;font-size:21px;line-height:34px;white-space:nowrap;}
#coords{margin-left:16px;font-family:"AG Tech";font-size:23px;letter-spacing:1px;color:#e6e6e6;white-space:nowrap;text-shadow:0px 0px 4px rgba(0,0,0,0.8);}
.deck{display:flex;flex-direction:row;align-items:flex-start;gap:18px;}

/* Dial. FlightHud drives its width (minimap size); aspect-ratio keeps it round. */
#minimapBtn{position:relative;height:auto;aspect-ratio:1;border-radius:999px;box-shadow:0px 0px 18px rgba(0,0,0,0.4);}
#minimapBtn .disc{position:absolute;left:5%;top:5%;width:90%;height:90%;border-radius:999px;background-color:rgba(20,20,20,0.82);}
#minimapBtn .ring,#bearing{position:absolute;left:0;top:0;width:100%;height:100%;}
/* The terrain reaches a hair under the bezel's inner line, which hides the canvas' hard clip edge. */
#terrain{position:absolute;left:9%;top:9%;width:82%;height:82%;}
#bearing svg{position:absolute;left:0;top:0;width:100%;height:100%;}
.cp{position:absolute;width:30px;height:22px;margin-left:-15px;margin-top:-11px;font-family:"AG Label";font-size:15px;line-height:22px;text-align:center;color:#d9d9d9;}
.cp.n{left:50%;top:5.2%;color:#141414;}
.cp.e{left:94.9%;top:50%;} .cp.s{left:50%;top:94.8%;} .cp.w{left:5.1%;top:50%;}
.note{position:absolute;left:0;top:0;width:100%;height:100%;display:none;flex-direction:column;align-items:center;justify-content:center;gap:4px;}
.note b{padding:3px 10px;background-color:rgba(20,20,20,0.72);font-size:18px;line-height:24px;color:#d9d9d9;}
.note span{font-family:"AG Label";font-size:11px;letter-spacing:2px;color:#8a8a8a;}
.note.sp{justify-content:flex-end;padding-bottom:22%;box-sizing:border-box;}
#minimapBtn.nodata .nd,#minimapBtn.space .sp{display:flex;}

/* Quick actions beside the dial; the menu row top right uses the same tile. */
.action{position:relative;}
.ic{position:relative;width:48px;height:48px;border-radius:4px;display:flex;align-items:center;justify-content:center;}
.ic svg{width:30px;height:30px;}
.ic .hl{position:absolute;left:0;bottom:0;width:100%;height:3px;background-color:#fcea00;transform:scaleX(0);transform-origin:0% 50%;}
.quick{display:flex;flex-direction:column;gap:12px;padding-top:6px;}
.quick .action{display:flex;flex-direction:row;align-items:center;gap:10px;height:54px;}
.pip{display:none;position:absolute;right:-9px;top:-9px;min-width:22px;height:22px;padding:0 5px;box-sizing:border-box;background-color:#fc6c00;color:#141414;
  border-radius:2px;font-family:"AG Tech";font-size:14px;line-height:22px;text-align:center;}
#go_chat.unread .pip{display:block;}

/* Tracked mission */
#mission,#idle{position:relative;width:560px;overflow:hidden;}
#mission{padding:12px 22px 16px 26px;box-sizing:border-box;}
#mission .plate{position:absolute;left:0;top:0;width:100%;height:100%;background-image:linear-gradient(90deg,rgba(16,16,16,0.8) 0%,rgba(16,16,16,0.62) 62%,rgba(16,16,16,0) 100%);}
#mission .inv{position:absolute;left:0;top:0;width:100%;height:100%;opacity:0;background-image:linear-gradient(90deg,#fafafa 0%,#fafafa 86%,rgba(250,250,250,0) 100%);}
.tbar{position:absolute;left:0;top:0;width:4px;height:100%;background-color:#8a8a8a;transform-origin:50% 0%;transition:background-color 200ms ease;}
#mission.c-main .tbar{background-color:#fafafa;} #mission.c-season .tbar{background-color:#904ef0;}
#mission.c-dungeon .tbar{background-color:#06a2a2;} #mission.c-event .tbar{background-color:#fc6c00;}
.mh{position:relative;display:flex;flex-direction:row;align-items:center;gap:12px;height:20px;}
.tk{font-family:"AG Label";font-size:13px;letter-spacing:2px;color:#a6a6a6;transition:color 200ms ease;}
.kind{font-size:15px;color:#b3b3b3;transition:color 200ms ease;}
#mission.c-main .kind::before{content:"主线";} #mission.c-season .kind::before{content:"赛季";}
#mission.c-dungeon .kind::before{content:"副本";} #mission.c-event .kind::before{content:"事件";}
.st{display:none;height:20px;padding:0 8px;background-color:#fcea00;color:#141414;font-size:14px;line-height:20px;font-weight:bold;}
.loc::after{content:"";position:absolute;left:0;bottom:-10px;width:460px;height:1px;background-image:linear-gradient(90deg,rgba(255,255,255,0.5) 0%,rgba(255,255,255,0.18) 60%,rgba(255,255,255,0) 100%);}
.mt{position:relative;display:flex;flex-direction:row;align-items:center;gap:12px;margin-top:6px;height:42px;}
.mt svg{width:22px;height:22px;}
.mt .ok{display:none;}
#target{flex-grow:1;font-size:29px;line-height:42px;font-weight:bold;color:#fafafa;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;text-shadow:0px 0px 4px rgba(0,0,0,0.6);transition:color 200ms ease;}
.mo{position:relative;display:flex;flex-direction:row;align-items:baseline;gap:16px;margin-top:4px;width:88%;}
#objective{flex-grow:1;font-size:21px;line-height:30px;color:#d9d9d9;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;transition:color 200ms ease;}
#count{font-family:"AG Tech";font-size:22px;line-height:30px;color:#fafafa;white-space:nowrap;transition:color 200ms ease;}
.mbar{position:relative;height:4px;margin-top:10px;width:88%;background-color:rgba(255,255,255,0.18);transition:background-color 200ms ease;}
#fill{position:absolute;left:0;top:0;height:100%;background-color:#fcea00;transition:width 600ms ease-out,background-color 200ms ease;}
#fill::after{content:"";position:absolute;right:0;top:-2px;width:14px;height:8px;background-image:linear-gradient(90deg,rgba(255,255,255,0) 0%,rgba(255,255,255,0.9) 100%);}
.sweep{position:absolute;left:0;top:0;width:44%;height:100%;opacity:0;background-image:linear-gradient(90deg,rgba(252,234,0,0) 0%,rgba(252,234,0,0.85) 55%,rgba(252,234,0,0) 100%);}
/* Complete: the type bar turns signal and the ring becomes a stamp. The overlay flashes the card to paper
   and back once (light and dark invert, a signal sweep crosses it); the pointer screen shows the settled card. */
#mission.done .tbar{background-color:#fcea00;}
#mission.done .st,#mission.done .mt .ok{display:block;}
#mission.done .mt .trk{display:none;}
#count.a{animation:bumpA 500ms ease-out both;} #count.b{animation:bumpB 500ms ease-out both;}
#idle{padding:10px 22px 12px 26px;box-sizing:border-box;background-image:linear-gradient(90deg,rgba(16,16,16,0.6) 0%,rgba(16,16,16,0.4) 60%,rgba(16,16,16,0) 100%);}
#idle .tbar{background-color:#626262;}
.ih{display:flex;flex-direction:row;align-items:center;gap:12px;font-size:21px;line-height:30px;color:#d9d9d9;font-weight:bold;}
.it{display:flex;flex-direction:row;align-items:center;gap:10px;margin-top:6px;font-size:17px;line-height:26px;color:#a6a6a6;white-space:nowrap;}

/* Menu row top right */
.g-tr{position:absolute;right:40px;top:2.94551%;}
#topRight{position:relative;top:0px;display:flex;flex-direction:column;align-items:flex-end;gap:12px;}
#topRight .row{position:relative;display:flex;flex-direction:row;align-items:flex-start;gap:12px;padding-bottom:12px;}
#topRight .row::after{content:"";position:absolute;right:0;bottom:0;width:100%;height:1px;background-image:linear-gradient(270deg,rgba(255,255,255,0.5) 0%,rgba(255,255,255,0.16) 60%,rgba(255,255,255,0) 100%);}
#topRight .action{display:flex;flex-direction:column;align-items:center;gap:8px;width:58px;}
.vr{display:block;width:1px;height:44px;margin:2px 4px 0 4px;background-color:rgba(255,255,255,0.32);}
.ptr{display:flex;flex-direction:row;align-items:center;gap:10px;height:26px;font-size:17px;color:#d9d9d9;text-shadow:0px 0px 4px rgba(0,0,0,0.8);white-space:nowrap;}
.t-ptr{display:none;}

/* Channel */
#feed{position:absolute;left:40px;bottom:8%;width:780px;padding:14px 96px 14px 24px;box-sizing:border-box;}
#feed .fbg{position:absolute;left:0;top:0;width:100%;height:100%;background-image:linear-gradient(90deg,rgba(14,14,14,0.84) 0%,rgba(14,14,14,0.7) 64%,rgba(14,14,14,0.42) 84%,rgba(14,14,14,0) 100%);}
#feed .fedge{position:absolute;left:0;top:0;width:3px;height:100%;background-color:rgba(250,250,250,0.7);transform-origin:50% 100%;}
#feed{transition:opacity 400ms ease-in;}
#feed.fading{opacity:0;}
#channel{display:none;position:relative;flex-direction:row;align-items:center;gap:8px;padding-bottom:12px;margin-bottom:4px;border-bottom:1px solid rgba(255,255,255,0.16);}
#feed.open #channel{display:flex;}
.tab{position:relative;height:36px;padding:0 16px;border-radius:36px;background-color:rgba(255,255,255,0.12);color:#d9d9d9;font-size:19px;line-height:36px;white-space:nowrap;
  transition:background-color 200ms ease,color 200ms ease;}
.tab.active{background-color:#fafafa;color:#141414;font-weight:bold;}
.tab .dot{display:none;position:absolute;right:3px;top:3px;width:8px;height:8px;background-color:#fc6c00;transform:rotate(45deg);}
.tab.unread .dot{display:block;}
#fold{width:40px;height:40px;display:flex;align-items:center;justify-content:center;border-radius:4px;transition:background-color 200ms ease;}
#fold svg{width:22px;height:22px;}
#lines{position:relative;display:flex;flex-direction:column;gap:6px;}
.ln{position:relative;display:flex;flex-direction:row;align-items:flex-start;gap:10px;}
.ln b{flex-shrink:0;height:24px;margin-top:5px;padding:0 8px;border-radius:2px;font-size:15px;line-height:24px;font-weight:bold;white-space:nowrap;
  background-color:rgba(255,255,255,0.14);color:#d9d9d9;}
.ln.k1 b{background-color:rgba(6,162,162,0.24);color:#5fd6d6;}
.ln.k2 b{background-color:rgba(42,132,180,0.3);color:#8cc8ec;}
.ln.k3 b{background-color:rgba(188,228,29,0.2);color:#cfee5a;}
.ln.k4 b{background-color:rgba(255,255,255,0.1);color:#b3b3b3;}
.ln span{font-size:23px;line-height:34px;color:#f2f2f2;word-break:break-all;text-shadow:0px 0px 4px rgba(0,0,0,0.7);}
.ln.k4 span{color:#cfcfcf;}
.ln.new::before{content:"";position:absolute;left:-24px;top:8px;width:3px;height:18px;background-color:#fcea00;animation:lnTick 1200ms linear both;}
.ln.new{animation:lnIn 300ms ease-out both;}
#compose{display:none;position:relative;flex-direction:row;align-items:center;gap:10px;margin-top:14px;}
#feed.open #compose.visible{display:flex;}
.field{position:relative;flex-grow:1;height:50px;background-color:rgba(0,0,0,0.6);}
.field::after{content:"";position:absolute;left:0;bottom:0;width:100%;height:2px;background-color:#fafafa;transform-origin:0% 50%;}
#chatInput{width:100%;height:50px;padding:0 14px;box-sizing:border-box;background-color:transparent;border:0;color:#fafafa;font-size:23px;}
#send{width:50px;height:50px;display:flex;align-items:center;justify-content:center;background-color:#fcea00;clip-path:polygon(0 0,100% 0,100% 72%,72% 100%,0 100%);transition:background-color 200ms ease;}
#send svg{width:24px;height:24px;}
.ftr{position:relative;display:flex;flex-direction:row;align-items:center;gap:12px;margin-top:10px;height:26px;}
#status{font-size:17px;line-height:26px;color:#a6a6a6;white-space:nowrap;}
#status.sent{color:#d9d9d9;}
#status.warn{color:#fc8a3a;}
#status.sent,#status.warn{animation:agFlick 100ms steps(1,end) both;}
.hint{display:flex;flex-direction:row;align-items:center;gap:8px;font-size:17px;color:#b3b3b3;white-space:nowrap;}
.h-open{display:none;}
#feed.open .h-open{display:flex;}
#feed.open .h-pass{display:none;}

@keyframes agFade{from{opacity:0;}to{opacity:1;}}
@keyframes agLeft{from{opacity:0;transform:translateX(-12px);}to{opacity:1;transform:translateX(0px);}}
@keyframes agRight{from{opacity:0;transform:translateX(12px);}to{opacity:1;transform:translateX(0px);}}
@keyframes agDrop{from{opacity:0;transform:translateY(-10px);}to{opacity:1;transform:translateY(0px);}}
@keyframes agRise{from{opacity:0;transform:translateY(10px);}to{opacity:1;transform:translateY(0px);}}
@keyframes agFlick{0%{opacity:0;}25%{opacity:1;}50%{opacity:0;}75%{opacity:1;}100%{opacity:1;}}
@keyframes agWipe{from{transform:scaleX(0);}to{transform:scaleX(1);}}
@keyframes agDrawY{from{transform:scaleY(0);}to{transform:scaleY(1);}}
@keyframes lnIn{from{opacity:0;transform:translateX(-12px);}to{opacity:1;transform:translateX(0px);}}
@keyframes lnTick{0%{opacity:0;}4%{opacity:1;}8%{opacity:0;}12%{opacity:1;}75%{opacity:1;}100%{opacity:0;}}
@keyframes bumpA{0%{color:#fcea00;transform:translateY(-4px);}100%{color:#fafafa;transform:translateY(0px);}}
@keyframes bumpB{0%{color:#fcea00;transform:translateY(-4px);}100%{color:#fafafa;transform:translateY(0px);}}
'''

# Passive overlay only: the three-plane entrance (shade and dial, then content, then caps and keys),
# the mission card's entrance and completion sweep, and the channel's entrance.
passive = r'''
body,div,span,svg,canvas,input,i,b{pointer-events:none;}
.scrim{animation:agFade 600ms ease-out both;}
#minimapBtn .disc{animation:agFade 400ms ease-out 40ms both;}
#minimapBtn .ring{animation:dialIn 600ms cubic-bezier(0.16,1,0.3,1) 80ms both;}
#terrain{animation:agFade 400ms ease-out 240ms both;}
#bearing svg{animation:agFade 300ms ease-out 320ms both;}
.cp{animation:agFlick 100ms steps(1,end) 400ms both;}
.loc{animation:agLeft 300ms ease-out 120ms both;}
#node{animation:agFlick 100ms steps(1,end) 200ms both;}
.quick .action{animation:agLeft 300ms ease-out both;}
.quick .action:nth-child(1){animation-delay:200ms;} .quick .action:nth-child(2){animation-delay:240ms;}
.quick .action:nth-child(3){animation-delay:280ms;} .quick .action:nth-child(4){animation-delay:320ms;}
#topRight .action{animation:agDrop 300ms ease-out both;}
#go_shop{animation-delay:160ms !important;} #go_pull{animation-delay:200ms !important;} #go_events{animation-delay:240ms !important;}
#go_boss{animation-delay:280ms !important;} #go_dungeon{animation-delay:320ms !important;} #go_radar{animation-delay:400ms !important;}
.vr{animation:agDrawY 300ms ease-out 360ms both;transform-origin:50% 0%;}
.cap{animation:agFlick 100ms steps(1,end) 560ms both,capQuiet 600ms ease 9000ms both;}
.ptr{animation:agFade 300ms ease-out 640ms both,ptrOut 400ms ease-in 9000ms forwards;}
#idle.visible{animation:agLeft 300ms ease-out 360ms both;}
#mission.visible .plate{animation:agWipe 600ms cubic-bezier(0.16,1,0.3,1) both;transform-origin:0% 50%;}
#mission.visible .tbar{animation:agDrawY 200ms ease-out 80ms both;}
#mission.visible .mh{animation:agLeft 300ms ease-out 80ms both;}
#mission.visible .mt{animation:agLeft 300ms ease-out 120ms both;}
#mission.visible #target{animation:agFlick 100ms steps(1,end) 180ms both;}
#mission.visible .mo{animation:agRise 300ms ease-out 200ms both;}
#mission.visible .mbar{animation:agWipe 400ms ease-out 240ms both;transform-origin:0% 50%;}
#mission.done .inv{animation:invFlash 3000ms ease both;}
#mission.done #target,#mission.done #count,#mission.done #count.a,#mission.done #count.b{animation:inkFlash 3000ms ease both;}
#mission.done #objective,#mission.done .kind{animation:ink2Flash 3000ms ease both;}
#mission.done .tk{animation:ink3Flash 3000ms ease both;}
#mission.done .mbar{animation:trackFlash 3000ms ease both;}
#mission.done #fill{animation:fillFlash 3000ms ease both;}
#mission.done .st{animation:stFlash 3000ms ease both;}
#mission.done .sweep{animation:sweep 900ms cubic-bezier(0.16,1,0.3,1) 120ms both;}
#feed.visible .fbg{animation:agWipe 300ms cubic-bezier(0.16,1,0.3,1) both;transform-origin:0% 50%;}
#feed.visible .fedge{animation:agDrawY 200ms ease-out 60ms both;}
#feed.visible #lines,#feed.visible .ftr{animation:agFade 200ms ease-out 120ms both;}
@keyframes dialIn{from{opacity:0;transform:rotate(-40deg);}to{opacity:1;transform:rotate(0deg);}}
@keyframes ptrOut{from{opacity:1;}to{opacity:0;}}
@keyframes capQuiet{from{background-color:#fafafa;color:#141414;box-shadow:inset 0px 0px 0px 1px rgba(255,255,255,0);}to{background-color:rgba(20,20,20,0.5);color:#e6e6e6;box-shadow:inset 0px 0px 0px 1px rgba(255,255,255,0.32);}}
@keyframes sweep{0%{opacity:1;transform:translateX(-110%);}85%{opacity:1;}100%{opacity:0;transform:translateX(240%);}}
@keyframes invFlash{0%{opacity:0;}8%{opacity:1;}80%{opacity:1;}100%{opacity:0;}}
@keyframes inkFlash{0%{color:#fafafa;}8%{color:#141414;}80%{color:#141414;}100%{color:#fafafa;}}
@keyframes ink2Flash{0%{color:#d9d9d9;}8%{color:#484848;}80%{color:#484848;}100%{color:#d9d9d9;}}
@keyframes ink3Flash{0%{color:#a6a6a6;}8%{color:#626262;}80%{color:#626262;}100%{color:#a6a6a6;}}
@keyframes trackFlash{0%{background-color:rgba(255,255,255,0.18);}8%{background-color:rgba(20,20,20,0.14);}80%{background-color:rgba(20,20,20,0.14);}100%{background-color:rgba(255,255,255,0.18);}}
@keyframes fillFlash{0%{background-color:#fcea00;}8%{background-color:#141414;}80%{background-color:#141414;}100%{background-color:#fcea00;}}
@keyframes stFlash{0%{opacity:0;background-color:#141414;color:#fcea00;}10%{opacity:1;}80%{background-color:#141414;color:#fcea00;}100%{opacity:1;background-color:#fcea00;color:#141414;}}
'''

# Pointer screen only: input, hover, labels that wipe in beside the icons, and the compose bar.
interactive = r'''
body,div,span,svg,canvas,i,b{pointer-events:none;}
.action,.tab,#mission,#minimapBtn,#chatInput{pointer-events:auto;cursor:pointer;}
#chatInput{cursor:text;}
.ic{transition:background-color 200ms ease;}
.ic .hl{transition:transform 200ms ease;}
.action:hover .ic{background-color:rgba(36,36,36,0.85);}
.cap{background-color:#fafafa;color:#141414;box-shadow:none;}
.action:hover .ic .hl{transform:scaleX(1);}
.lb{display:block;font-size:17px;line-height:22px;color:#d9d9d9;white-space:nowrap;text-shadow:0px 0px 4px rgba(0,0,0,0.85);transition:color 200ms ease;}
.action:hover .lb{color:#fcea00;}
.quick .lb{animation:agRight 300ms ease-out both;}
#topRight .lb{animation:agDrop 300ms ease-out both;}
.quick .action:nth-child(2) .lb{animation-delay:40ms;} .quick .action:nth-child(3) .lb{animation-delay:80ms;} .quick .action:nth-child(4) .lb{animation-delay:120ms;}
#topRight #go_pull .lb{animation-delay:40ms;} #topRight #go_events .lb{animation-delay:80ms;} #topRight #go_boss .lb{animation-delay:120ms;}
#topRight #go_dungeon .lb{animation-delay:160ms;} #topRight #go_radar .lb{animation-delay:200ms;}
#minimapBtn{transition:box-shadow 200ms ease;}
#minimapBtn:hover{box-shadow:0px 0px 0px 3px #fcea00,0px 0px 18px rgba(0,0,0,0.4);}
#mission .plate{transition:opacity 200ms ease;}
#mission:hover .plate{opacity:0.75;}
#mission:hover #target{color:#fcea00;}
#mission.done:hover #target{color:#141414;}
.tab:hover{background-color:rgba(255,255,255,0.24);color:#fafafa;}
.tab.active:hover{background-color:#fafafa;color:#141414;}
#fold:hover{background-color:rgba(255,255,255,0.16);}
#send:hover{background-color:#fff35c;}
#send:active{background-color:#e9d800;}
.ptr{animation:agFade 200ms ease-out both;}
.t-pass{display:none;}
.t-ptr{display:block;}
#feed.open .fbg{animation:agWipe 300ms cubic-bezier(0.16,1,0.3,1) both;transform-origin:0% 50%;}
#feed.open .fedge{animation:agDrawY 200ms ease-out 60ms both;background-color:#fcea00;}
#feed.open #channel{animation:agFade 200ms ease-out 80ms both;}
#feed.open #lines,#feed.open .ftr{animation:agFade 200ms ease-out 120ms both;}
#feed.open .tab{animation:agFlick 100ms steps(1,end) both;}
#feed.open #channel1{animation-delay:40ms;} #feed.open #channel2{animation-delay:80ms;} #feed.open #channel3{animation-delay:120ms;} #feed.open #channel4{animation-delay:160ms;}
#feed.open .field::after{animation:agWipe 300ms ease-out 200ms both;}
#feed.open #send{animation:agFlick 100ms steps(1,end) 260ms both;}
'''

out = ('<!DOCTYPE html><html><head><meta name="aui-viewport" content="mode=browser,width=2560,user-scalable=false"></head><body>'
       + body + '</body><style>' + common + '/*MODE*/</style></html>')
assert not any(x in out for x in ('ENDFIELD', 'RESERVED', '霜穹', '-4280', '裂隙侵蚀', '冰核巨构', '>68%<', '04:32', 'ref18', 'data-screen='))
tracking = out.replace('/*MODE*/', passive)
assert 'pointer-events:none' in tracking and 'pointer-events:auto' not in tracking
(p / 'tracking.html').write_text(tracking, encoding='utf8')
pointer = out.replace('/*MODE*/', interactive).replace('</head>', '<meta name="aui-mouse-events" content="intercept"></head>', 1)
(p / 'interaction.html').write_text(pointer, encoding='utf8')
