import asyncio
import os
import unittest
from unittest.mock import patch
import httpx
from fastapi.testclient import TestClient
from main import app, Cue, process


class Tests(unittest.TestCase):
    @patch.dict(os.environ, HGH_VOICES="Minh Quân,Mai Anh,Quang Sơn,Ngọc Trân,Adam,Kim Thanh", TTS_BACKEND="")
    def test_regions(self):
        import base64, io, wave, json
        buf = io.BytesIO()
        with wave.open(buf, "wb") as wav:
            wav.setparams((1, 2, 48000, 0, "NONE", ""))
            wav.writeframes(bytes(960))
        names = []
        def endpoint(req):
            names.append(json.loads(req.content)["voice"])
            return httpx.Response(200, content=buf.getvalue())
        async def run():
            async with httpx.AsyncClient(base_url="http://localhost/v1/", transport=httpx.MockTransport(endpoint)) as client:
                for name in os.environ["HGH_VOICES"].split(","):
                    result = await process(Cue(**self.cue, voice=name), client)
                    self.assertEqual(base64.b64decode(result["wav"]), buf.getvalue())
            self.assertEqual(names, os.environ["HGH_VOICES"].split(","))
        asyncio.run(run())

    def setUp(self):
        env = patch.dict(os.environ, HGH_TOKEN="t" * 32)
        env.start()
        self.addCleanup(env.stop)
        self.api = TestClient(app)
        self.headers = {"Authorization": "Bearer " + "t" * 32}
        self.cue = {"seq": 1, "source": "vi", "data": "Xin chào"}

    def test_private(self):
        self.assertEqual(self.api.post("/v1/cue", json=self.cue).status_code, 401)

    def test_ws(self):
        with self.api.websocket_connect("/v1/session", headers=self.headers) as ws:
            ws.send_json(self.cue)
            self.assertEqual(ws.receive_json(), {"seq": 1, "text": "Xin chào"})
            ws.send_json(self.cue)
            self.assertIn("error", ws.receive_json())

    def test_bad_audio(self):
        res = self.api.post("/v1/cue", headers=self.headers, json=dict(self.cue, kind="pcm", data="AQ=="))
        self.assertEqual(res.status_code, 422)

    def test_translate(self):
        def backend(request):
            self.assertEqual(request.url.path, "/v1/chat/completions")
            return httpx.Response(200,json={"choices":[{"message":{"content":"Xin chào"}}]})
        async def run():
            async with httpx.AsyncClient(base_url="http://localhost/v1/",transport=httpx.MockTransport(backend)) as client:
                result = await process(Cue(seq=3, data="Hello", voice="missing"), client)
                self.assertEqual(result, {"seq":3, "text":"Xin chào", "fallback":"system"})
        asyncio.run(run())
