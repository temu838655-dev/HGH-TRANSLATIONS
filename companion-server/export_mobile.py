"""Write only the two PlayStation lists used by the mobile catalog."""
import json
from pathlib import Path
import library

catalog = Path(__file__).parent / "../app/catalog"


def mobile_index():
    platforms, entries = library.index()
    art = json.loads((catalog / "library.json").read_text(encoding="utf8"))
    result = {}
    for name in ("ps4", "ps5"):
        rows = [[key, entries[key]["title"]] for _, key in platforms[name]]
        rows.sort(key=lambda row: (art.get(row[0], {}).get("rank", 100000), row[1].casefold()))
        result[name] = rows
    return result


if __name__ == "__main__":
    (catalog / "index.json").write_text(
        json.dumps(mobile_index(), ensure_ascii=False, separators=(",", ":"))+"\n", encoding="utf8")
