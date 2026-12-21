"""Offline check that AUI pages only use what ApricityUI 1.3.2 renders.

Usage: python -B season/test/aui_css.py [file-or-directory ...]
Without arguments it checks the runtime pages under season/assets and the design prototypes.
Rules follow AUI's html-css-coverage notes and design/README.md: unsupported values are dropped silently in
game, so they must not appear in the source at all.
"""
from html.parser import HTMLParser
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[2]
DEFAULT = [root / "season/assets/apricityui", root / "design"]

TRANSITION_OK = {
    "all", "none", "opacity", "width", "height", "min-width", "min-height", "max-width", "max-height",
    "transform", "filter", "color", "background-color", "top", "right", "bottom", "left", "inset",
    "margin", "margin-top", "margin-right", "margin-bottom", "margin-left",
    "padding", "padding-top", "padding-right", "padding-bottom", "padding-left",
    "border-width", "border-top-width", "border-right-width", "border-bottom-width", "border-left-width",
    "border-radius", "border-top-left-radius", "border-top-right-radius", "border-bottom-left-radius",
    "border-bottom-right-radius", "box-shadow", "gap", "row-gap", "column-gap",
    "grid-template-columns", "grid-template-rows",
}
TIMING = re.compile(r"^(-?[0-9.]+m?s|ease|ease-in|ease-out|ease-in-out|linear|step-start|step-end|"
                    r"cubic-bezier\(.*\)|steps\(.*\)|var\(.*\))$")

CSS_RULES = [
    (re.compile(r"\b(radial|conic|repeating-radial|repeating-conic)-gradient\s*\(", re.I), "radial/conic gradient"),
    (re.compile(r"\b(skew|skewX|skewY|matrix|matrix3d|perspective)\s*\(", re.I), "skew/matrix/perspective transform"),
    (re.compile(r"\bcurrentColor\b", re.I), "currentColor resolves to black outside SVG"),
    (re.compile(r"\bborder(-top|-right|-bottom|-left)?(-style)?\s*:[^;{}]*\b(dashed|dotted|double|groove|ridge)\b", re.I),
     "only solid borders render"),
    (re.compile(r"\boutline(-style)?\s*:[^;{}]*\b(dashed|dotted|double)\b", re.I), "only solid outlines render"),
    (re.compile(r":has\(", re.I), ":has() is unsupported"),
    (re.compile(r"(?<![-\w])(overflow-wrap|word-spacing|will-change|contain)\s*:", re.I), "unsupported property"),
    (re.compile(r"(?<![-\w])font\s*:", re.I), "font shorthand is unsupported"),
    (re.compile(r"font-style\s*:\s*italic", re.I), "italic does nothing, use oblique"),
    (re.compile(r"text-align\s*:\s*justify", re.I), "justify renders as start"),
    (re.compile(r"@(supports|layer|container|scope|page)\b", re.I), "unsupported at-rule"),
    (re.compile(r"(?<![\w.#-])-?(?:\d+\.?\d*|\.\d+)(vmin|vmax|ch|ex)\b"), "unsupported unit"),
    (re.compile(r"(?<![-\w])(translate|scale)\s*:", re.I), "independent translate/scale properties are unsupported"),
]
SCRIPT_RULES = [
    (re.compile(r"=>"), "arrow function (pages are ES5)"),
    (re.compile(r"(^|[^\w$.])(let|const|class)\s+[\w${\[]"), "let/const/class (pages are ES5)"),
    (re.compile(r"`"), "template literal (pages are ES5)"),
]


def calc_bodies(text):
    """Yield the inside of every calc(...), balancing nested parentheses."""
    for m in re.finditer(r"calc\(", text, re.I):
        depth, i = 1, m.end()
        while i < len(text) and depth:
            depth += {"(": 1, ")": -1}.get(text[i], 0)
            i += 1
        yield text[m.end():i - 1]


def transition_problems(css):
    for m in re.finditer(r"(?<![-\w])transition(-property)?\s*:([^;{}]*)", css, re.I):
        prop_only = bool(m.group(1))
        for part in split_top(m.group(2)):
            words = [w for w in split_space(part.strip()) if w]
            if not words:
                continue
            names = words if prop_only else [w for w in words if not TIMING.match(w)][:1]
            for name in names:
                name = name.strip().lower()
                if name.startswith("var(") or name == "!important":
                    continue
                if name not in TRANSITION_OK:
                    yield f"transition on '{name}' jumps (not in AUI's whitelist)"


def split_top(value, sep=","):
    depth, cur = 0, ""
    for ch in value:
        depth += {"(": 1, ")": -1}.get(ch, 0)
        if ch == sep and depth == 0:
            yield cur
            cur = ""
        else:
            cur += ch
    yield cur


def split_space(value):
    return list(split_top(value.replace("\n", " ").replace("\t", " "), " "))


def css_problems(css):
    css = re.sub(r"/\*.*?\*/", "", css, flags=re.S)
    for rule, message in CSS_RULES:
        for m in rule.finditer(css):
            yield message, m.group(0)
    for body in calc_bodies(css):
        if re.search(r"[*/]", body):
            yield "calc() only supports + and -", "calc(" + body + ")"
    for message in transition_problems(css):
        yield message, ""


class Page(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.css, self.scripts, self.ids, self.stack = [], [], {}, []
        self._mode = None

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag not in ("br", "img", "input", "meta", "link", "hr", "source", "path", "circle", "rect", "line",
                       "polyline", "polygon", "ellipse"):
            self.stack.append(tag)
        if a.get("id"):
            self.ids[a["id"]] = self.ids.get(a["id"], 0) + 1
        if a.get("style") and "svg" not in self.stack:
            self.css.append(a["style"])
        if tag == "style":
            self._mode = "css"
        elif tag == "script":
            self._mode = "js"

    def handle_startendtag(self, tag, attrs):
        a = dict(attrs)
        if a.get("id"):
            self.ids[a["id"]] = self.ids.get(a["id"], 0) + 1
        if a.get("style") and "svg" not in self.stack and tag != "svg":
            self.css.append(a["style"])

    def handle_endtag(self, tag):
        if tag in ("style", "script"):
            self._mode = None
        while self.stack:
            if self.stack.pop() == tag:
                break

    def handle_data(self, data):
        if self._mode == "css":
            self.css.append(data)
        elif self._mode == "js":
            self.scripts.append(data)


def check(path):
    text = path.read_text(encoding="utf-8-sig")
    page = Page()
    page.feed(text)
    page.close()
    out = []
    for css in page.css:
        out += [f"{m} {s[:60]!r}".rstrip() for m, s in css_problems(css)]
    for js in page.scripts:
        for rule, message in SCRIPT_RULES:
            out += [message for _ in rule.finditer(re.sub(r"//[^\n]*|/\*.*?\*/", "", js, flags=re.S))]
    out += [f"duplicate id '{k}' ×{n}" for k, n in page.ids.items() if n > 1]
    return out


def main(args):
    targets = [Path(a) for a in args] or DEFAULT
    files = []
    for t in targets:
        files += sorted(t.rglob("*.html")) if t.is_dir() else [t]
    bad = 0
    for f in files:
        problems = check(f)
        for p in dict.fromkeys(problems):
            print(f"{f.relative_to(root) if f.is_relative_to(root) else f}: {p}")
        bad += bool(problems)
    print(("FAIL" if bad else "PASS"), f"{len(files) - bad}/{len(files)} AUI pages within ApricityUI 1.3.2 CSS/ES5 subset")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
