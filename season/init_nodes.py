"""Generate two distinct private node files next to the local hub state."""
from pathlib import Path
from hub import Hub
import json
home=Path(__file__).resolve().parent
state=home/'state'
h=Hub(state,home/'pack')
for name,key in h.keys.items():
    path=state/name/'config/season-node.json'
    path.parent.mkdir(parents=True,exist_ok=True)
    if not path.exists():
        with path.open('x') as f:
            json.dump(dict(node=name,season=h.season,port=28478,token=key,mirror=False),f,indent=2)
    print(path)
h.db.close()
