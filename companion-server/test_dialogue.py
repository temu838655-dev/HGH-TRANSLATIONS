import asyncio
import json
import os
import unittest
from unittest.mock import patch

import httpx
from pydantic import ValidationError

import dialogue
from main import Cue, process, clips


@patch.dict(os.environ, GEMINI_API_KEY="fake", HGH_LOCAL_TTS="", TTS_BACKEND="",
            HGH_VOICES="Minh Quân,Mai Anh")
class Tests(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.addCleanup(clips.clear)
        self.addCleanup(dialogue.cache.clear)

    async def test_exact_cast_audio_cache(self):
        calls = []
        def endpoint(req):
            calls.append(json.loads(req.content))
            return httpx.Response(200, content=b"RIFF1234WAVE" + bytes(40))
        async with httpx.AsyncClient(base_url="https://voice.test/", transport=httpx.MockTransport(endpoint)) as api:
            for seq in (1, 2):
                answer = await process(Cue(seq=seq, data="Jason: Wait up!", voice="Mai Anh"), api)
                self.assertEqual(answer["seq"], seq)
                self.assertEqual(answer["text"], "Jason: Này, đợi đã!")
                self.assertIn("wav", answer)
        self.assertEqual(len(calls), 1)
        self.assertEqual(calls[0]["voice"], "Minh Quân")
        self.assertEqual(calls[0]["input"], "Này, đợi đã!")

    async def test_gemini_cached_per_game(self):
        os.environ.pop("GEMINI_MODEL", None)
        calls = []
        def endpoint(req):
            self.assertEqual(req.headers["x-goog-api-key"], "fake")
            self.assertEqual(req.url.host, "generativelanguage.googleapis.com")
            calls.append(json.loads(req.content))
            self.assertEqual(req.url.path, "/v1beta/models/gemini-3.5-flash-lite:generateContent")
            self.assertNotIn("thinkingBudget", str(calls[-1]))
            value = json.dumps(dict(speaker="", text="Đi thôi!", emotion="excited"))
            return httpx.Response(200, json={"candidates":[{"content":{"parts":[{"text":value}]}}]})
        async with httpx.AsyncClient(transport=httpx.MockTransport(endpoint)) as api:
            with patch.object(dialogue, "api", api):
                for game in ("default", "default", "second"):
                    answer = await process(Cue(seq=3, data="Jason - Let's go!", game=game), api)
                    self.assertEqual(answer["text"], "Jason: Đi thôi!")
                    self.assertEqual(answer["emotion"], "excited")
                    self.assertNotIn("wav", answer)
        self.assertEqual(len(calls), 2)
        self.assertIn("điểm lưu", str(calls[0]))

    async def test_custom_prompt_cache_and_speaker(self):
        prompts = []
        def answer(req):
            prompts.append(json.loads(req.content)["systemInstruction"]["parts"][0]["text"])
            result = {"text":"Đi thôi!", "speaker":"", "emotion":"neutral"}
            return httpx.Response(200,json={"candidates":[{"content":{"parts":[{"text":json.dumps(result)}]}}]})
        async with httpx.AsyncClient(transport=httpx.MockTransport(answer)) as api:
            with patch.object(dialogue,"api",api):
                for prompt in ("Dùng ta và ngươi", "Dùng ta và ngươi", "Dùng tôi và bạn"):
                    cue = Cue(seq=1, data="JASON – Let's go!", style="custom", custom_prompt=prompt)
                    result = await process(cue,api)
                    self.assertEqual(result["speaker"],"JASON")
        self.assertEqual(len(prompts),2)
        self.assertIn("Dùng ta và ngươi",prompts[0])
        self.assertIn("Dùng tôi và bạn",prompts[1])
        with self.assertRaises(ValidationError):
            Cue(seq=1,data="test",style="custom",custom_prompt="x"*1001)

    async def test_cast_override_case_insensitive(self):
        def clip(req):
            self.assertEqual(json.loads(req.content)["voice"], "Mai Anh")
            return httpx.Response(200, content=b"RIFF1234WAVE" + bytes(40))
        async with httpx.AsyncClient(base_url="https://voice.test/", transport=httpx.MockTransport(clip)) as api:
            cue = Cue(seq=1,data="Jason: Wait up!",voice="Minh Quân",cast={"JASON":"Mai Anh"})
            self.assertIn("wav",await process(cue,api))

    async def test_timeout_preserves_caption(self):
        async def slow(req):
            await asyncio.sleep(4)
        async with httpx.AsyncClient(base_url="https://voice.test/", transport=httpx.MockTransport(slow)) as api:
            cue = Cue(seq=1, source="vi", data="Xin chào", voice="Mai Anh")
            answer = await asyncio.wait_for(process(cue, api), 1.5)
            self.assertEqual(answer["fallback"], "system")
            self.assertEqual(answer["text"], cue.data)

    def test_invalid_slug(self):
        with self.assertRaises(ValidationError):
            Cue(seq=2, data="Test", game="../other")
