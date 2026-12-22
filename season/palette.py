"""Give the early drafts the accent colours of the design system (design/system/afterglow.css).

The early terminal and live-view drafts (original.json, sample.json, terminal.html) used their own
lime, cyan, amber, violet and red. Every accent is mapped onto its token; greys stay as drawn.
Run after any re-import:

    python season/palette.py

The mapping is idempotent: a second run changes nothing.
"""
import re
from pathlib import Path

ASSETS = Path(__file__).resolve().parent / 'assets/apricityui/apricity/afterglow'
FILES = ('original.json', 'sample.json', 'terminal.html', 'tracking.html', 'interaction.html')

# Token -> draft colours that become it.
TOKENS = {
    'fcea00': 'e9f93b f2f76a f2f72e d9f934 ebf99b d5ff2e f2e85c f5f9a8 fffa00',  # signal
    '141414': '1b2406',                                                          # ink drawn on lime
    '6b5d00': '7a7e1c',                                                          # signal ink
    'bce41d': 'a4d420 a2d11c',                                                   # gain
    '24bafc': '38bdf8 00e5ff 48d2e0 7deeff 8eb2c6',                              # r1
    'fc6c00': 'ff6b00',                                                          # notice
    'fcba00': 'f59e0b f5b82e fcd34d',                                            # r3
    '904ef0': 'c084fc a855f7 a24af0 703aaa 7056a8 6366f1',                       # special
    'f62a2a': 'f87171 ef4444 fca5a5',                                            # alert
    '00d872': '22c55e',                                                          # confirm
    'fe1aab': 'ff2e9c',                                                          # registration mark
}


def _triple(s):
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


ACCENTS = {_triple(old): _triple(new) for new, olds in TOKENS.items() for old in olds.split()}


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
