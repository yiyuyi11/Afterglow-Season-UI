"""Use Apricity's vector renderer for small circles instead of geometric corner clipping."""
import re

def controls(s):
    def icon(m):
        plus='<rect x="15.6" y="9" width="2.8" height="16" fill="#ffffff"/>' if m[2]=='+' else ''
        disk=''.join(f'<circle cx="17" cy="17" r="{r}" fill="#191919" opacity="{a}"/>' for r,a in [(17,.07),(16.75,.13),(16.5,.21),(16.25,.29),(16,.39),(15.75,.52),(15.5,.7),(15.25,1)])
        return m[1]+f'<svg viewBox="0 0 34 34" style="width:34px;height:34px;pointer-events:none">{disk}<rect x="9" y="15.6" width="16" height="2.8" fill="#ffffff"/>{plus}</svg></div>'
    s=re.sub(r'(<div [^>]*class="stepKey"[^>]*>)([+−])</div>',icon,s)
    s=re.sub(r'(<div class="qFill" [^>]*>)<i></i>',r'\1<i><svg viewBox="0 0 20 20" style="width:20px;height:20px;pointer-events:none"><circle cx="10" cy="10" r="10" fill="#191919" opacity=".28"/><circle cx="10" cy="10" r="9.5" fill="#191919" opacity=".6"/><circle cx="10" cy="10" r="9" fill="#191919"/><circle cx="10" cy="10" r="6.7" fill="#fcea00" opacity=".23"/><circle cx="10" cy="10" r="6.2" fill="#fcea00" opacity=".55"/><circle cx="10" cy="10" r="5.7" fill="#fcea00"/></svg></i>',s)
    return s.replace('</style>',"""
    .screen .stepKey,.screen .stepKey:hover,.screen .qFill i,.screen .barLine .qFill i,.screen .qSlide:hover .qFill i,.screen .selected .barLine .qFill i{border:0;border-radius:0;background-color:transparent}
    .screen .stepKey:hover{opacity:.7}
    .screen .qFill i{width:20px;height:20px;right:-10px;top:-7px}
    .screen .choice{border-radius:0}
    </style>""")
