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

    def test_private_pair(self):
        with TestClient(app, base_url="https://testserver") as client:
            with client.websocket_connect("/tv/live",headers={"origin":"https://testserver"}) as ws:
                ws.send_text("PAIR")
                code = ws.receive_json()
                self.assertRegex(code["code"], r"^[0-9]{8}$")
                self.assertEqual(client.post("/tv/pair",json=code).status_code,401)
                auth = {"Authorization":"Bearer "+"s"*32}
                session = client.post("/tv/pair",json=code,headers=auth).json()["session"]
                self.assertTrue(ws.receive_json()["ready"])
                self.assertEqual(client.post("/tv/pair",json=code,headers=auth).status_code,404)
                headers = {"Authorization":"Bearer "+session}
                body = {"text":"Chào bạn", "style":{"size":120,"width":3,"color":"#FFD487","outline":"#111111"}}
                self.assertEqual(client.post("/tv/caption",json=body,headers=headers).status_code,200)
                self.assertEqual(ws.receive_json(),body)
                client.post("/tv/disconnect",headers=headers)
                self.assertEqual(client.post("/tv/caption",json=body,headers=headers).status_code,401)

    def test_browser_and_cancel(self):
        with TestClient(app, base_url="https://testserver") as client:
            page = client.get("/tv/pair")
            self.assertEqual(page.status_code,200)
            self.assertNotIn("NONCE",page.text)
            self.assertIn("HGH Translator",page.text)
            with client.websocket_connect("/tv/live",headers={"origin":"null"}) as ws:
                ws.send_text("PAIR")
                code = ws.receive_json()["code"]
            self.assertNotIn(code,tv._pending)

    def test_tv_auth_and_validation(self):
        with TestClient(app) as client:
            self.assertEqual(client.post("/tv/caption",json={"text":"test"}).status_code,401)
            self.assertEqual(client.post("/tv/caption",json={"text":"test","style":{"width":100}}).status_code,422)
            self.assertEqual(client.post("/tv/caption",json={"text":"test","style":{"color":"red"}}).status_code,422)
            with self.assertRaises(WebSocketDisconnect):
                with client.websocket_connect("/tv/live",headers={"origin":"https://other.example"}):
                    self.fail("Unexpected origin accepted")
