import asyncio
import os
import unittest
from unittest.mock import patch

from fastapi import FastAPI
from fastapi.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

import tv

app = FastAPI()
app.include_router(tv.router)


@patch.dict(os.environ, HGH_TV_TOKEN="v" * 32, HGH_TV_GAME="default", HGH_TOKEN="s" * 32)
class TVTests(unittest.TestCase):
    def test_disabled(self):
        with patch.dict(os.environ, HGH_TV_TOKEN="s" * 32):
            self.assertFalse(tv._channel())
        with patch.dict(os.environ, HGH_TV_GAME=""):
            self.assertFalse(tv._channel())

    def test_latest_only(self):
        q = asyncio.Queue(maxsize=1)
        with patch.object(tv, "_viewers", {q}):
            tv.publish("other", "private")
            self.assertTrue(q.empty())
            tv.publish("default", "one")
            tv.publish("default", "two")
            self.assertEqual(q.get_nowait()[1], "two")

    def test_tv(self):
        with TestClient(app, base_url="https://testserver") as client:
            page = client.get("/tv")
            self.assertEqual(page.status_code, 200)
            self.assertNotIn("v" * 32, page.text)
            headers = {"origin": "https://testserver"}
            with client.websocket_connect("/tv/live", headers=headers) as ws:
                ws.send_text("s" * 32)
                with self.assertRaises(WebSocketDisconnect):
                    ws.receive_json()
            with client.websocket_connect("/tv/live", headers=headers) as ws:
                ws.send_text("v" * 32)
                self.assertEqual(ws.receive_json(), {"ready": True})
                client.portal.call(tv.publish, "default", "Xin chào")
                self.assertEqual(ws.receive_json(), {"text": "Xin chào"})
