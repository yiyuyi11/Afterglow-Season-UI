"""Map the legacy prototype palette onto the design tokens in design/system/afterglow.css.

The early terminal, HUD and live-view drafts (original.json, sample.json, terminal.html and the
pages import_hud.py builds from original.json) used a lime accent and blue-tinted greys. The
design system has one signal yellow and a neutral grey scale. Run after any re-import:

    python season/palette.py

The mapping is idempotent: a second run changes nothing.
"""
import re
from pathlib import Path

ASSETS = Path(__file__).resolve().parent / 'assets/apricityui/apricity/afterglow'
FILES = ('original.json', 'sample.json', 'terminal.html', 'tracking.html', 'interaction.html')

# Lime family -> signal family. Keys are lowercase RGB triples.
ACCENTS = {
    (233, 249, 59): (252, 234, 0),   # lime accent      -> --signal
    (242, 247, 106): (252, 234, 0),  # light lime text  -> --signal (accent ink on dark)
    (27, 36, 6): (20, 20, 20),       # olive ink        -> --n950
    (122, 126, 28): (107, 93, 0),    # olive wash       -> --signal-ink
}
# Greys whose channels differ by at most this much are treated as tinted neutrals.
TINT = 20


def neutral(rgb):
    r, g, b = rgb
    if rgb in ACCENTS:
        return ACCENTS[rgb]
    if max(rgb) - min(rgb) > TINT or r == g == b:
        return rgb
    y = round(0.299 * r + 0.587 * g + 0.114 * b)
    return (y, y, y)


def _hex(m):
    s = m.group(1)
    rgb = tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))
    out = neutral(rgb)
    if out == rgb:
        return m.group(0)
    return '#%02x%02x%02x' % out


def _rgb(m):
    rgb = (int(m.group(2)), int(m.group(4)), int(m.group(5)))
    if max(rgb) > 255:
        return m.group(0)
    out = neutral(rgb)
    if out == rgb:
        return m.group(0)
    sep = m.group(3)
    return f'{m.group(1)}({out[0]}{sep}{out[1]}{sep}{out[2]}{m.group(6)}'


HEX = re.compile(r'#([0-9a-fA-F]{6})(?![0-9a-fA-F])')
# rgb(r, g, b) / rgba(r, g, b, a) with the separator spacing preserved.
RGB = re.compile(r'(rgba?)\(\s*(\d{1,3})(\s*,\s*)(\d{1,3})\s*,\s*(\d{1,3})((?:\s*,[^)]*)?\))')


def apply(text):
    return RGB.sub(_rgb, HEX.sub(_hex, text))


def main():
    for name in FILES:
        p = ASSETS / name
        before = p.read_text(encoding='utf-8-sig')
        after = apply(before)
        if after != before:
            p.write_text(after, encoding='utf8')
        print(f'{name}: {"updated" if after != before else "unchanged"}')


if __name__ == '__main__':
    main()
