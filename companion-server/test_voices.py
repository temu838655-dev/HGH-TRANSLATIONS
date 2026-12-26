import importlib.util
import os
import re
import types
import unittest
from pathlib import Path
from unittest.mock import patch

import providers

ROOT = Path(__file__).resolve().parent.parent
# Only the apps expose these external presets. They follow the local catalog
# so previously saved voice indices still refer to the same speakers.
EDGE_LABELS = ["Edge Neural · vi-VN-HoaiMyNeural", "Edge Neural · vi-VN-NamMinhNeural"]
LABELS = ["Giọng hệ thống"] + [f"{region} · {name}" for region, name in providers.CATALOG] + EDGE_LABELS


def read(*parts):
    return ROOT.joinpath(*parts).read_text(encoding="utf-8")


def strings(block):
    return re.findall(r'"([^"]+)"', block)


class Catalog(unittest.TestCase):
    def test_shape(self):
        self.assertEqual(len(providers.VOICES), 23)
        self.assertEqual(len(set(providers.VOICES)), 23)
        self.assertTrue(all("," not in name and " · " not in name for name in providers.VOICES))
        self.assertTrue(all(region in {"Bắc", "Trung", "Nam"} for region, _ in providers.CATALOG))

    def test_saved_positions_never_move(self):
        self.assertEqual(providers.VOICES[:6],
                         ("Minh Quân", "Mai Anh", "Quang Sơn", "Ngọc Trân", "Adam", "Kim Thanh"))


class Apps(unittest.TestCase):
    def test_android_list_and_pitch(self):
        source = read("app", "android", "src", "main", "java", "vn", "hgh", "SettingsPanel.java")
        voices = re.search(r"VOICES=\{(.*?)\};", source, re.S).group(1)
        pitch = re.search(r"PITCH=\{(.*?)\};", source, re.S).group(1)
        self.assertEqual(strings(voices), LABELS)
        self.assertEqual(len(re.findall(r"\d*\.?\d+f", pitch)), len(LABELS))

    def test_android_reads_shared_pitch(self):
        source = read("app", "android", "src", "main", "java", "vn", "hgh", "CharacterSpeech.java")
        self.assertIn("SettingsPanel.PITCH[index]", source)
        self.assertNotIn("new float[]{1f", source)

    def test_ios_list(self):
        source = read("app", "ios", "Sources", "DirectVoice.swift")
        names = re.search(r"static let names = \[(.*?)\]", source, re.S).group(1)
        self.assertEqual(strings(names), LABELS)

    def test_ios_pitch_covers_every_voice(self):
        source = read("app", "ios", "Sources", "DialogueProfile.swift")
        table = re.search(r"let pitch: \[String:Double\] = \[(.*?)\]", source, re.S).group(1)
        keys = re.findall(r'"([^"]+)":\s*[\d.]+', table)
        self.assertEqual(sorted(keys), sorted(providers.VOICES))

    def test_readme_lists_the_same_voices(self):
        text = read("companion-server", "README.md")
        listed = re.search(r"HGH_VOICES bằng `([^`]+)`", text).group(1)
        self.assertEqual(listed.split(","), list(providers.VOICES))


@unittest.skipUnless(importlib.util.find_spec("fastapi"), "FastAPI is not installed")
class DefaultAllowList(unittest.IsolatedAsyncioTestCase):
    async def test_every_voice_reaches_the_local_engine(self):
        import main
        seen = []

        def render(line, name, speed):
            seen.append(name)
            return b"RIFF\0\0\0\0WAVE", name

        with patch.dict(os.environ, {"HGH_LOCAL_TTS": "vieneu"}), \
                patch.object(main.providers, "render", render):
            os.environ.pop("HGH_VOICES", None)
            for name in providers.VOICES:
                answer = {}
                await main.synthesize(name, "Xin chào", types.SimpleNamespace(speed=1), None, answer)
                self.assertNotIn("fallback", answer, name)
                self.assertEqual(answer["provider_voice"], name)
        self.assertEqual(seen, list(providers.VOICES))


if __name__ == "__main__":
    unittest.main()
