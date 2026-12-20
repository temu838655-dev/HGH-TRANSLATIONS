"""Cheap checks for the resources shipped to phones and TVs."""
import json
from pathlib import Path
import re
from xml.etree import ElementTree as ET

root = Path(__file__).resolve().parent
brand = "HGH Translator"
for folder in ("android", "tv-android"):
    manifest = ET.parse(root / folder / "src/main/AndroidManifest.xml")
    assert manifest.find("application").get("{http://schemas.android.com/apk/res/android}label") == brand
project = (root / "ios/project.yml").read_text()
for key in ("CFBundleName", "CFBundleDisplayName"):
    assert f'{key}: "{brand}"' in project
assert ET.parse(root / "tv-web/config.xml").findtext("{*}name") == brand
assert json.loads((root / "tv-web/appinfo.json").read_text())["title"] == brand
for folder in ("android/src/main", "ios/Sources", "tv-android/src/main", "tv-web", "catalog", "xbox"):
    for file in (root / folder).rglob("*"):
        if file.suffix not in (".java", ".swift", ".html", ".xml", ".md", ".js", ".mjs"): continue
        if set(file.parts) & {"build","upstream","node_modules"}: continue
        assert not re.search(r"\bcompanion\b|HGH[- ]TRAÁ|HGH-TRANSLATOR", file.read_text(), re.I), file
index, games = (json.loads((root / "catalog" / name).read_text()) for name in ("index.json", "games.json"))
assert index and games
for platform, rows in index.items():
    assert len(rows) == len({key for key, title in rows if key and title}), platform
print(brand, sum(map(len, index.values())), "platform listings,", len(games), "profiles")
