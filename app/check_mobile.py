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
assert set(index) == {"ps4","ps5"} and games
for platform, rows in index.items():
    assert len(rows) == len({key for key, title in rows if key and title}), platform
print(brand, sum(map(len, index.values())), "platform listings,", len(games), "profiles")
live = (root / "ios/Sources/Live.swift").read_text()
assert 'min(names.count - 1, max(0, d.integer(forKey:"hgh.voice")))' in live
assert "XboxCaptions" in (root / "ios/Sources/Xbox.swift").read_text()
assert (root / "ios/Sources/XboxCaptions.swift").is_file()

art = json.loads((root / "catalog/library.json").read_text())
titles = {key: title for rows in index.values() for key, title in rows}
assert art.keys() <= titles.keys()
files = set()
for key, entry in art.items():
    cast = entry.get("names", [])
    assert isinstance(cast, list) and len(cast) <= 128
    assert all(0 < len(name.strip()) <= 48 and "\n" not in name for name in cast), key
    assert len({name.casefold() for name in cast}) == len(cast), key
    if "file" in entry:
        filename = entry["file"]
        assert re.fullmatch(r"[a-zA-Z0-9_-]+\.(?:png|jpg)", filename)
        data = (root / "catalog/covers" / filename).read_bytes()
        assert data.startswith((b"\x89PNG", b"\xff\xd8")) and len(data) <= 2_000_000
        assert entry["image"].startswith(("https://upload.wikimedia.org/", "https://thumb.wikimedia.org/"))
        files.add(filename)
assert files == {p.name for p in (root / "catalog/covers").iterdir() if p.is_file()}
characters = {titles[key] for key, entry in art.items() if entry.get("names")}
for rows in index.values():
    for key, _ in rows[:5]:
        assert art[key].get("file") and art[key].get("names"), key
gta6 = next(key for key, title in index["ps5"] if title == "Grand Theft Auto VI")
assert {"Jason", "Lucia"} <= set(art[gta6]["names"])
print(len(files), "packaged images,", len(characters), "titles with a roster")

# Android connection sheets must replace, not stack, modal dialogs.
connect = (root / "android/src/main/java/vn/hgh/ConnectDashboard.java").read_text()
assert "if(activeDialog!=null){activeDialog.dismiss();activeDialog=null;}" in connect
assert "dialog.setOnDismissListener" in connect
assert "if(value.equals(pref.getString(\"connect.location\",\"home\")))return;" in connect

# Validate bundled game localization datasets.
ds_root = root / "catalog/game_datasets"
manifest = json.loads((ds_root / "manifest.json").read_text())
assert manifest.get("version") == 1 and manifest.get("common") and manifest.get("games")
common_ds = json.loads((ds_root / manifest["common"]).read_text())
assert isinstance(common_ds.get("entries"), dict) and len(common_ds["entries"]) >= 100
for g in manifest["games"]:
    rel = g["file"]
    data = json.loads((ds_root / rel).read_text())
    assert isinstance(data.get("entries"), dict) and len(data["entries"]) > 0, rel
print(len(manifest["games"]), "game datasets,", len(common_ds["entries"]), "common glossary entries")

