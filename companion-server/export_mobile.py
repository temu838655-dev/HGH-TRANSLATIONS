"""Write the compact title index bundled with both mobile clients."""
import json
from pathlib import Path
import library


def mobile_index():
    platforms, entries = library.index()
    return {name: [[key, entries[key]["title"]] for _, key in
                   sorted(rows, key=lambda row: not entries[row[1]]["guide"])]
            for name, rows in platforms.items()}


if __name__ == "__main__":
    path = Path(__file__).parent / "../app/catalog/index.json"
    path.write_text(json.dumps(mobile_index(), ensure_ascii=False, separators=(",", ":"))+"\n",
                    encoding="utf8")
