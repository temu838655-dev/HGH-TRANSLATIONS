import json
import os
import unittest
from unittest.mock import patch

import httpx
from fastapi.testclient import TestClient

from pathlib import Path
from export_mobile import mobile_index
import dialogue
import library
from main import app


class Games(unittest.IsolatedAsyncioTestCase):
    def test_mobile_parity(self):
        index = json.loads(Path("../app/catalog/index.json").read_text(encoding="utf8"))
        self.assertEqual(index, mobile_index())
        for games in index.values():
            self.assertTrue(library.index()[1][games[0][0]]["guide"])

    @patch.dict(os.environ, HGH_TOKEN="a"*32)
    def test_catalog(self):
        with TestClient(app) as client:
            self.assertEqual(client.get("/v1/games?platform=ps4").status_code,401)
            client.headers["Authorization"] = "Bearer "+"a"*32
            for platform in ("ps4","ps5","xbox-one","xbox-series"):
                page = client.get("/v1/games",params={"platform":platform}).json()
                self.assertTrue(page["more"])
                self.assertEqual(len(page["games"]),30)
                game = library.search(platform,"Elden Ring",1)["games"][0]
                self.assertEqual(game["id"],"elden-ring")
            self.assertEqual(dialogue.profile("elden-ring")["lines"]["en"]["Inventory"], "Túi đồ")
            self.assertEqual(client.get("/v1/games/unknown").status_code,404)

    @patch.dict(os.environ,GEMINI_API_KEY="test")
    async def test_auto_fill(self):
        slug = library.search("ps5","Astro Bot",1)["games"][0]["id"]
        self.addCleanup(library.index.cache_clear)
        calls = []
        def endpoint(request):
            calls.append(request)
            guide = dict(characters="Astro",menu={"Map":"Bản đồ"},guide="Tìm robot")
            candidate = {"content":{"parts":[{"text":json.dumps(guide)}]}}
            if len(calls)>1:
                candidate["groundingMetadata"] = {"groundingChunks":[{"web":{"uri":"https://example.org"}}]}
            return httpx.Response(200,json={"candidates":[candidate]})
        async with httpx.AsyncClient(transport=httpx.MockTransport(endpoint)) as api:
            self.assertFalse((await library.enrich(slug,api))["guide"])
            for _ in range(2):
                self.assertIn("AI tổng hợp",(await library.enrich(slug,api))["guide"])
        self.assertEqual(len(calls),2)
        self.assertIn("Astro",dialogue.profile(slug)["context"])
