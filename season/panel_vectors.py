"""Compile the original vector paths into transparent, coverage-filtered UI textures."""
from pathlib import Path
from lxml import html
import subprocess, json, hashlib, re

def bake(page, name, style, dest):
    jobs={}
    def image(n,w,h):
        from copy import deepcopy
        copy=deepcopy(n)
        for attr in ['id','class','style','width','height']:copy.attrib.pop(attr,None)
        svg=html.tostring(copy,encoding='unicode',method='xml',with_tail=False).replace('viewbox','viewBox')
        width,height=max(1,round(w*2/3)),max(1,round(h*2/3))
        key='panel-'+hashlib.sha256((str((width,height))+svg).encode()).hexdigest()[:16]+'.png'
        if not (dest/key).exists():jobs[key]=[key,svg,width,height]
        return key
    for n in page.xpath('//svg'):
        parent=n.getparent()
        c=parent.get('class','').split()
        v=n.get('viewbox') or n.get('viewBox')
        if not v:continue
        w,h=map(float,v.split()[-2:])
        css=n.get('style','')
        if 'art' in c and name=='pass':w=h=48
        if 'art' in c and name=='store':
            w=h=96 if any('feat' in a.get('class','').split() for a in n.iterancestors()) else 64
            for a in n.iterancestors():
                if a.get('data-no'):
                    a.set('data-detail',image(n,164,164));break
        if 'pic' in c:w=h=164
        if 'lk' in n.get('class','').split():w=h=14
        if n.get('class')=='outline':
            w,h=[float(re.search(k+':([0-9.]+)px',css).group(1)) for k in ('width','height')]
            scale=re.search('scale[(]([0-9.]+)',css)
            if scale:w*=float(scale.group(1));h*=float(scale.group(1))
        else:css+=f';width:{w:g}px;height:{h:g}px;'
        src=image(n,w,h)
        img=html.Element('img',src=src)
        img.set('class',('vector '+n.get('class','')).strip())
        img.set('style',css+';pointer-events:none;')
        if n.get('id'):img.set('id',n.get('id'))
        img.tail=n.tail
        parent.replace(n,img)
    if jobs:
        subprocess.run(['node',str(Path(__file__).with_name('panel-icons.cjs')),str(dest)],input=json.dumps(list(jobs.values())).encode(),check=True)
    style.text=style.text.replace(' svg',' img.vector')
