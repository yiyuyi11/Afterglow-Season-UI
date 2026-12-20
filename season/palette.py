"""Give the early drafts the same accent yellow as the rest of the terminal.

The early terminal, HUD and live-view drafts (original.json, sample.json, terminal.html and the
pages import_hud.py builds from original.json) used a lime accent, which sat right next to the
design pages' signal yellow. Only that accent family is mapped; every other colour, greys
included, stays as drawn. Run after any re-import:

    python season/palette.py

The mapping is idempotent: a second run changes nothing.
"""
import re
from pathlib import Path

ASSETS = Path(__file__).resolve().parent / 'assets/apricityui/apricity/afterglow'
FILES = ('original.json', 'sample.json', 'terminal.html', 'tracking.html', 'interaction.html')

# Lime family -> signal family, keyed by RGB triple.
ACCENTS = {
    (233, 249, 59): (252, 234, 0),   # lime accent      -> signal yellow
    (242, 247, 106): (252, 234, 0),  # light lime text  -> signal yellow
    (27, 36, 6): (20, 20, 20),       # olive ink drawn on lime -> ink
    (122, 126, 28): (107, 93, 0),    # olive wash       -> dark signal
}


def neutral(rgb):
    return ACCENTS.get(rgb, rgb)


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
