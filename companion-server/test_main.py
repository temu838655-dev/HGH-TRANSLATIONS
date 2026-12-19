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

    def test_game_audio(self):
        import base64, json
        def endpoint(req):
            if req.url.path.endswith("/transcriptions"):
                wav = req.content[req.content.index(b"RIFF"):]
                self.assertEqual(int.from_bytes(wav[24:28],"little"),16000)
                self.assertEqual(int.from_bytes(wav[22:24],"little"),1)
                self.assertEqual(int.from_bytes(wav[34:36],"little"),16)
                return httpx.Response(200,json={"text":"Look out!"})
            self.assertEqual(json.loads(req.content)["messages"][-1]["content"],"Look out!")
            return httpx.Response(200,json={"choices":[{"message":{"content":"Cẩn thận!"}}]})
        async def run():
            async with httpx.AsyncClient(base_url="http://localhost/v1/",transport=httpx.MockTransport(endpoint)) as client:
                answer=await process(Cue(seq=9,kind="pcm",data=base64.b64encode(bytes(32000)).decode()),client)
                self.assertEqual(answer,{"seq":9,"text":"Cẩn thận!"})
        asyncio.run(run())

    @patch.dict(os.environ, XBOX_SIGNALING_URL="")
    def test_xbox_access(self):
        self.assertEqual(self.api.post("/v1/xbox/consoles",json={}).status_code,401)
        self.assertEqual(self.api.post("/v1/xbox/consoles",json={},headers=self.headers).status_code,503)
        self.assertEqual(self.api.post("/v1/xbox/unknown",json={},headers=self.headers).status_code,404)

    def test_translate(self):
        def backend(request):
            self.assertEqual(request.url.path, "/v1/chat/completions")
            return httpx.Response(200,json={"choices":[{"message":{"content":"Xin chào"}}]})
        async def run():
            async with httpx.AsyncClient(base_url="http://localhost/v1/",transport=httpx.MockTransport(backend)) as client:
                result = await process(Cue(seq=3, data="Hello", voice="missing"), client)
                self.assertEqual(result, {"seq":3, "text":"Xin chào", "fallback":"system"})
        asyncio.run(run())
