"""Offline check of the showcase datapack (season/example/showcase), its hub pack (season/example/showcase-hub) and the
release ZIP against the server parsers: Catalog.reload, Comms.load, StarChart.sync, Season.Bridge.backgrounds and hub.py.

    python3 -B season/test/showcase.py [client-or-neoforge.jar]

Item and statistic ids are checked against the 1.21.1 registries read from the jar with javap (default: $MC_JAR or the
moddev NeoForge artifact); without a jar those two checks are reported as skipped. Atlas keys must be bodies that exist
in Cosmonautics 26.12.310 (stock universe), the Afterglow example pack and the optional Afterglow-Twilight pack."""
import json, os, re, subprocess, sys, tempfile, uuid, zipfile
from pathlib import Path
from unittest.mock import patch

root = Path(__file__).resolve().parents[1]
pack = root / "example/showcase"
hub_pack = root / "example/showcase-hub"
season = pack / "data/afterglow/season"
assets = root / "assets/apricityui/apricity/afterglow"
release = root.parent / "release/Afterglow-Showcase-1.21.1.zip"
ID40, ID32 = re.compile(r"[a-z0-9_-]{1,40}"), re.compile(r"[a-z0-9_-]{1,32}")
IMAGE = re.compile(r"(?:[a-z0-9_-]+/)*[a-z0-9_-]+[.](png|jpg|jpeg)")
# Linked dimension, or orbital frame name for bodies without one (PlanetAtlas.key).
BODIES = {"sol", "minecraft:overworld", "rocketnautics:moon", "mars", "gas_giant", "ice_world",   # Cosmonautics universe_planets
          "afterglow:verdigris", "afterglow:cinnabar",                                              # Afterglow example pack
          "twilightforest:twilight_forest"}                                                         # Afterglow-Twilight
DIMENSIONS = {"minecraft:overworld", "rocketnautics:moon", "afterglow:verdigris", "afterglow:cinnabar", "twilightforest:twilight_forest"}
# Required by season_protocol: nothing but Minecraft, so delivered items must be vanilla.
OPTIONAL_MODS = {"rocketnautics", "twilightforest", "create"}


def load(path):
    return json.loads(path.read_text("utf-8-sig"))


def gson(o):
    """Length of Gson's JsonElement.toString(): compact, non-ASCII kept, counted in UTF-16 units."""
    return len(json.dumps(o, ensure_ascii=False, separators=(",", ":")).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029").encode("utf-16-le")) // 2


def jlen(s):
    return len(s.encode("utf-16-le")) // 2


def registries(jar):
    """Item id -> max stack size and the custom statistic ids, read from the 1.21.1 classes."""
    def clinit(cls):
        out = subprocess.run(["javap", "-p", "-c", "-cp", jar, cls], capture_output=True, text=True, check=True).stdout
        return out[out.index("  static {};"):].splitlines()
    blocks, last = {}, None
    for ln in clinit("net.minecraft.world.level.block.Blocks"):
        if m := re.search(r"ldc(?:_w)?\s+#\d+\s+// String (\S+)$", ln): last = m.group(1)
        if m := re.search(r"getstatic .*// Field net/minecraft/references/Blocks\.(\w+):", ln): last = m.group(1).lower()
        if (m := re.search(r"putstatic .*// Field (\w+):Lnet/minecraft/world/level/block/Block;", ln)) and last: blocks[m.group(1)], last = last, None
    items, seg = {}, []
    tools = {"SwordItem", "PickaxeItem", "AxeItem", "ShovelItem", "HoeItem", "DiggerItem", "TieredItem", "MaceItem"}
    for ln in clinit("net.minecraft.world.item.Items"):
        seg.append(ln)
        if not (m := re.search(r"putstatic .*// Field (\w+):Lnet/minecraft/world/item/Item;", ln)): continue
        text, seg, iid = "\n".join(seg), [], None
        for l in text.splitlines():
            if mb := re.search(r"getstatic .*// Field net/minecraft/world/level/block/Blocks\.(\w+):", l): iid = blocks[mb.group(1)]; break
            if mr := re.search(r"getstatic .*// Field net/minecraft/references/Items\.(\w+):", l): iid = mr.group(1).lower(); break
            if ms := re.search(r"ldc(?:_w)?\s+#\d+\s+// String (\S+)$", l): iid = ms.group(1); break
        stack = 64
        if found := re.findall(r"(?:bipush\s+(\d+)|iconst_(\d))\n[^\n]*Item\$Properties\.stacksTo", text): stack = int(found[-1][0] or found[-1][1])
        if "Item$Properties.durability" in text or tools & set(re.findall(r"new\s+#\d+\s+// class net/minecraft/world/item/(\w+)", text)): stack = 1
        items["minecraft:" + iid] = stack
    stats, last = set(), None
    for ln in clinit("net.minecraft.stats.Stats"):
        if m := re.search(r"ldc(?:_w)?\s+#\d+\s+// String (\w+)$", ln): last = m.group(1)
        if "makeCustomStat" in ln and last: stats.add("minecraft:" + last)
    return items, stats


jar = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("MC_JAR", str(Path.home() / "ui-review/ncp/build/moddev/artifacts/neoforge-21.1.268.jar"))
ITEMS, STATS = registries(jar) if Path(jar).is_file() else (None, None)
checks = []


def item(o, where, deliver=True):
    """Catalog.stack / Comms.stack: registered, 1..64, within the stack size. Delivered items must be vanilla."""
    iid, count = o["item"], o.get("count", 1)
    assert re.fullmatch(r"[a-z0-9_.-]+:[a-z0-9_./-]+", iid), (where, iid)
    assert isinstance(count, int) and 1 <= count <= 64, (where, count)
    if deliver:
        assert iid.startswith("minecraft:"), (where, iid, "season_protocol requires nothing but Minecraft")
        if ITEMS is not None:
            assert iid in ITEMS, (where, iid, "not a 1.21.1 item")
            assert count <= ITEMS[iid], (where, iid, count, "above stack size", ITEMS[iid])
    elif ITEMS is not None and iid.startswith("minecraft:"):
        assert iid in ITEMS, (where, iid)


def image(name, where):
    assert len(name) <= 128 and IMAGE.fullmatch(name), (where, name)
    assert (assets / name).is_file(), (where, name, "missing in assets/apricityui/apricity/afterglow")


# ── catalog.json (Catalog.reload) ──
c = load(season / "catalog.json")
assert ID40.fullmatch(c["id"]) and gson(c) <= 23500, gson(c)
assert 0 < jlen(c["name"]) <= 40 and 0 < jlen(c["currency"]) <= 10
assert 1 <= c["xpStep"] <= 100000 and 0 <= c["startPoints"] <= 1000000
ids = set()
for key, limit in (("missions", 12), ("rewards", 20), ("offers", 20), ("pools", 6)):
    assert 1 <= len(c[key]) <= limit, key
    for o in c[key]:
        assert ID32.fullmatch(o["id"]) and o["id"] not in ids, o["id"]
        ids.add(o["id"])
        assert 0 < jlen(json.dumps(o["name"], ensure_ascii=False)) - 2 <= 32, o["name"]
        if key == "missions":
            assert 1 <= o["target"] <= 10000000 and 1 <= o["xp"] <= 100000 and 1 <= o["points"] <= 100000
            assert STATS is None or o["stat"] in STATS, o["stat"]
        if key == "rewards": assert 1 <= o["level"] <= 1000; item(o, o["id"])
        if key == "offers": assert 1 <= o["price"] <= 1000000 and 1 <= o["limit"] <= 10000; item(o, o["id"])
        if key == "pools":
            assert 1 <= o["price"] <= 100000 and 1 <= len(o["items"]) <= 8
            for v in o["items"]:
                item(v, o["id"]); assert 0 < jlen(v["name"]) <= 24 and 1 <= v["weight"] <= 100000
for key, groups_max, per in (("missions", 8, 4), ("offers", 9, 20)):
    groups = {}
    for o in c[key]: groups[o.get("group", "精选")] = groups.get(o.get("group", "精选"), 0) + 1
    assert len(groups) <= groups_max and max(groups.values()) <= per, (key, groups)
for o in [c] + c["rewards"] + c["offers"] + c["pools"] + [v for p in c["pools"] for v in p["items"]]:
    for k in ("passArt", "icon", "detail", "art", "background"):
        if k in o: image(o[k], o.get("id", k))
    if "accent" in o: assert re.fullmatch(r"#[0-9A-Fa-f]{6}", o["accent"]), o["accent"]
top = max(r["level"] for r in c["rewards"])
assert sum(m["xp"] for m in c["missions"]) >= top * c["xpStep"], "highest reward level unreachable"
assert any(m["target"] <= 1000 for m in c["missions"]) and any(m["target"] >= 360000 for m in c["missions"])
assert len({r["level"] for r in c["rewards"]}) < len(c["rewards"]), "no level carries two rewards"
assert {o["accent"].upper() for o in c["offers"]} >= {"#24BAFC", "#904EF6", "#FCBA00", "#FC6C00"}
assert any(o["limit"] == 1 for o in c["offers"]) and any(o["price"] > c["startPoints"] + sum(m["points"] for m in c["missions"]) for o in c["offers"])
assert any("detail" in o for o in c["offers"]) and any("icon" not in o for o in c["offers"])
checks.append(f"catalog {gson(c)}/23500, {len(ids)} ids, max level {top} reachable")

# ── comms.json (Comms.load) ──
m = load(season / "comms.json")
assert gson(m) <= 16200, gson(m)
values = {}
for d in m["postage"]:
    assert 0 < jlen(d["name"]) <= 16 and jlen(d.get("icon", "")) <= 128, d
    if d["item"].split(":")[0] == "minecraft": item(dict(d, count=1), d["item"], deliver=False)
    else: assert d["item"].split(":")[0] in OPTIONAL_MODS, d["item"]
    if d.get("icon"): image(d["icon"], d["item"])
    values[d["item"]] = d["value"]
channels = [ch["id"] for ch in m["channels"]]
assert 1 <= len(channels) <= 6 and len(set(channels)) == len(channels)
assert all(ID40.fullmatch(ch["id"]) and 0 < jlen(ch["name"]) <= 20 for ch in m["channels"])
assert "global" in channels
mails, groups = set(), set()
for o in m["mail"]:
    assert ID40.fullmatch(o["id"]) and not o["id"].startswith(("mkt_", "pkg_")) and o["id"] not in mails, o["id"]
    mails.add(o["id"]); groups.add(o.get("group", ""))
    assert 0 < jlen(o["title"]) <= 17 and 0 < jlen(o["body"]) <= 180 and o["sender"].strip(), o["id"]
    for k in ("start", "expires"):
        if k in o: assert isinstance(o[k], int), (o["id"], k)
    for uid in o.get("to", []): uuid.UUID(uid)
    assert len(o["items"]) <= 5
    for v in o["items"]:
        item(v, o["id"]); assert v["name"].strip(); image(v["icon"], o["id"])
    if o.get("art"): image(o["art"], o["id"])
assert len(mails) <= 32 and len(groups) <= 4, groups
kinds = {"attached": any(o["items"] for o in m["mail"]), "plain": any(not o["items"] for o in m["mail"]),
         "expired": any(o.get("expires", 1 << 62) < 1796083200 for o in m["mail"]), "five": any(len(o["items"]) == 5 for o in m["mail"]),
         "single detail": any(len(o["items"]) == 1 and "detail" in o["items"][0] for o in m["mail"])}
assert all(kinds.values()), kinds
checks.append(f"comms {gson(m)}/16200, {len(mails)} mails in {len(groups)} groups, {len(values)} valued items")

# ── atlas.json (StarChart.sync) and its market link ──
a = load(season / "atlas.json")
assert len(a) <= 64 and gson(a) <= 19000
assert set(a) == BODIES, set(a) ^ BODIES
for key, d in a.items():
    assert len(key) <= 128
    for k in ("environment", "icon", "background", "name", "region", "accent"):
        if k in d: assert isinstance(d[k], str) and jlen(d[k]) <= 128, (key, k)
    assert d["environment"] and d["region"] and re.fullmatch(r"#[0-9A-Fa-f]{6}", d["accent"]), key
    assert 1 <= len(d["resources"]) <= 6, key
    for r in d["resources"]:
        assert r["name"].strip(); item(dict(r, count=1), key, deliver=False)
        assert r["item"] in values, (key, r["item"], "no reference price in comms.json postage")
    if "background" in d:
        ns, path = d["background"].split(":")
        assert ns == "apricityui" and path.endswith(".png") and (root / "assets/apricityui" / path).is_file(), d["background"]
checks.append(f"atlas {len(a)} bodies, every resource priced")

# ── backgrounds.json (Season.Bridge.backgrounds) ──
b = load(season / "backgrounds.json")
assert set(b) <= {"pass", "activity", "a1", "a2", "a3", "a4"}
for v in b.values(): image(v, "backgrounds")

# ── hub pack (hub.py) ──
sys.path.insert(0, str(root))
from hub import Hub, NODES
with tempfile.TemporaryDirectory() as tmp, patch("hub.time.time", return_value=1798000000):
    h = Hub(Path(tmp), hub_pack)
    try:
        cats = {q["category_label"] for q in h.quests}
        assert cats == {"主线", "赛季", "副本", "事件"}, cats
        assert any(len(q["objectives"]) > 1 for q in h.quests)
        for q in h.quests:
            assert re.fullmatch(r"[a-z_]+:[a-z0-9_]+", q["quest_id"]) and "已完成" not in q["title"]
            for o in q["objectives"]:
                assert o["event_type"] in ("craft", "reentry", "guardian"), o
                if o["event_type"] == "reentry": assert o["filter"] in DIMENSIONS, o["filter"]
                if o["event_type"] == "craft" and o["filter"].startswith("minecraft:"): assert ITEMS is None or o["filter"] in ITEMS, o["filter"]
                if o["event_type"] == "craft": assert o["filter"].split(":")[0] in {"minecraft"} | OPTIONAL_MODS
        uid = str(uuid.uuid4())
        def msg(op, **kw): return dict(op=op, tx=str(uuid.uuid4()), uid=uid, name="Showcase", season=h.season, **kw)
        status = h.handle("srv-tech", msg("status"))
        assert status["active"] and len({r["quest"] for r in status["rows"]}) == len(h.quests)
        for value, delta in (("minecraft:compass", 1), ("minecraft:map", 1)):
            done = h.handle("srv-tech", msg("event", type="craft", value=value, delta=delta))
        assert "信标校准" in done["notice"] and done["points"] == 200, done["notice"]
        assert "通用" in {s for r in done["rows"] for s in r["servers"]}
        assert h.handle("srv-aero", msg("event", type="reentry", value="afterglow:verdigris", delta=1))["points"] == 200
        watch = h.handle("srv-aero", dict(op="poll", epoch="", cursor=0))["watch"]
        assert "guardian|minecraft:husk" in watch and "reentry|afterglow:verdigris" in watch
        assert h.handle("srv-aero", msg("buy"))["notice"] == "积分不足"
    finally:
        h.db.close()
checks.append(f"hub season {h.season}: {len(h.quests)} quests, four categories, crafted quest pays out")

# ── release ZIP: datapack root, same bytes as the folder ──
with zipfile.ZipFile(release) as z:
    names = sorted(n for n in z.namelist() if not n.endswith("/"))
    files = sorted(p.relative_to(pack).as_posix() for p in pack.rglob("*") if p.is_file() and p.suffix in (".json", ".mcmeta"))
    assert names == files, (names, files)
    for n in names: assert z.read(n) == (pack / n).read_bytes(), n
checks.append(f"{release.name}: {len(names)} files at the ZIP root")

for line in checks: print("PASS", line)
print("PASS item registry and statistics", f"({len(ITEMS)} items, {len(STATS)} statistics from {Path(jar).name})" if ITEMS else "SKIPPED (no client jar)")
