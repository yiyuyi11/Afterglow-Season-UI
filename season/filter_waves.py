"""Resolve AUI's 4x SVG canvas at two samples per screen axis on the 1280x720 reference viewport."""
import json,re
from pathlib import Path
assets=Path(__file__).resolve().parent/'assets/apricityui/apricity/afterglow'
def curve(m):
    tag=m[0]
    if 'data-design-width' in tag or ' C' not in tag or 'stroke="' not in tag or 'opacity=' in tag:return tag
    w=re.search('stroke-width="([.0-9]+)"',tag)
    if not w or not 0<float(w[1])<1.3:return tag
    # Preserve integrated coverage while softening subpixel strokes.
    return tag.replace(w[0],f'data-design-width="{w[1]}" stroke-width="1.3" opacity="{float(w[1])/1.3:.6f}"')
def resolve(m):
    svg=m[0]
    if not re.search('viewBox="0 0 (1200 |260 380|360 360|120 120)',svg):return svg
    svg=svg.replace('top:0;left:0;width:100%;height:192px;', 'top:72px;left:37.5%;width:25%;height:48px;transform-origin:50% 50%;transform:scale(4);')
    svg=svg.replace('top:0;left:0;width:100%;height:100%;','top:37.5%;left:37.5%;width:25%;height:25%;transform-origin:50% 50%;transform:scale(4);')
    if 'image-rendering:' not in svg:svg=svg.replace('style="','style="image-rendering:high-quality;',1)
    return re.sub('<path[^>]*>',curve,svg)
def apply(html):
    out=re.sub('<svg\\b.*?</svg>',resolve,html,flags=re.S)
    assert re.findall(r' d="[^"]+"',out)==re.findall(r' d="[^"]+"',html)
    return out
p=assets/'terminal.html'
p.write_text(apply(p.read_text(encoding='utf-8-sig')),encoding='utf8')
p=assets/'original.json'
data=json.loads(p.read_text(encoding='utf8'))
for view in data['layouts'].values():view['doc']=apply(view['doc'])
p.write_text(json.dumps(data,ensure_ascii=False,separators=(',',':')),encoding='utf8')
print('Wave paths unchanged. Adjusted strokes:',p.read_text(encoding='utf8').count('data-design-width'))
