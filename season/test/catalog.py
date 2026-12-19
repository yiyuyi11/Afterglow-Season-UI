from pathlib import Path
import json

root = Path(__file__).resolve().parents[1]
data = json.loads((root / 'example/field-season/data/afterglow/season/catalog.json').read_text('utf8'))
assets = root / 'assets/apricityui/apricity/afterglow'
ids = set()
for key, limit in [('missions', 12), ('offers', 20), ('rewards', 20), ('pools', 6)]:
    assert 1 <= len(data[key]) <= limit
    for row in data[key]:
        assert row['id'] not in ids
        ids.add(row['id'])
        if key == 'pools':
            assert 1 <= len(row['items']) <= 8
            assert all(item['weight'] > 0 for item in row['items'])
assert sum(m['xp'] for m in data['missions']) >= max(r['level'] for r in data['rewards']) * data['xpStep']
def check(o):
    if isinstance(o, list):
        for row in o:
            check(row)
    if isinstance(o, dict):
        for key, value in o.items():
            if key in ('passArt', 'icon', 'art', 'background', 'detail'):
                assert (assets / value).is_file(), value
            check(value)
check(data)
print('catalog ok', len(ids))
