"""Use a simulated, already authorized xHome provider. No Microsoft credentials."""
import json
import os
import unittest
from unittest.mock import patch

import httpx
from fastapi.testclient import TestClient
from main import app, home


@patch.dict(os.environ, HGH_TOKEN="x"*32, XBOX_SIGNALING_URL="", XHOME_BASE_URL="https://home.test")
class HomeTests(unittest.TestCase):
    def setUp(self):
        self.calls = []
        self.state = "Provisioned"
        self.path = "v5/sessions/home/demo"
        self.headers = {"Authorization": "Bearer "+"x"*32}
        self.first = True

    def provider(self, request):
        path = request.url.path
        self.calls.append((request.method, path))
        if path == "/v6/servers/home":
            return httpx.Response(200,json={"results":[dict(deviceName="Living Room",serverId="mine",
                                                            consoleType="SeriesX",extra="private")]})
        if path.endswith("/play"):
            self.assertEqual(json.loads(request.content)["serverId"],"mine")
            return httpx.Response(200,json={"sessionPath":self.path})
        if path.endswith("/state"):
            return httpx.Response(200,json={"state":self.state})
        if request.method == "GET":
            if self.first:
                self.first=False
                return httpx.Response(204)
            answer = [{"candidate":"test"}] if path.endswith("/ice") else {"sdp":"answer"}
            return httpx.Response(200,json={"exchangeResponse":json.dumps(answer)})
        return httpx.Response(204)

    def client(self):
        return httpx.AsyncClient(base_url="https://home.test/",transport=httpx.MockTransport(self.provider))

    def test_end_to_end_signaling(self):
        with patch.object(home, "client", self.client), TestClient(app) as api:
            def post(action, **body):
                return api.post("/v1/xbox/"+action,json=body,headers=self.headers)
            self.assertNotIn("extra",post("consoles").json()["results"][0])
            self.assertEqual(post("start",serverId="not-mine").status_code,403)
            key = post("start",serverId="mine").json()["id"]
            self.assertNotIn("demo",key)
            self.assertEqual(post("start",serverId="mine").status_code,409)
            for action in ("sdp", "chat"):
                self.assertEqual(post(action,id=key,offer={"sdp":"test"}).json(),{"sdp":"answer"})
            self.assertEqual(post("ice",id=key,candidates=[]).json(),{"candidates":[{"candidate":"test"}]})
            self.assertTrue(post("keepalive",id=key).json()["ok"])
            self.assertTrue(post("stop",id=key).json()["ok"])
            self.assertEqual(self.calls[-1],("DELETE","/v5/sessions/home/demo"))
            self.assertEqual(post("keepalive",id=key).status_code,404)

    def test_denied_service_closes_allocation(self):
        with patch.object(home, "client", self.client), TestClient(app) as api:
            self.state="Error"
            response=api.post("/v1/xbox/start",json={"serverId":"mine"},headers=self.headers)
            self.assertEqual(response.status_code,502)
            self.assertEqual(self.calls[-1],("DELETE","/v5/sessions/home/demo"))
            self.assertFalse(home.sessions)

    def test_no_redirect_to_foreign_service(self):
        with patch.object(home, "client", self.client), TestClient(app) as api:
            self.path="https://other.test/"
            self.assertEqual(api.post("/v1/xbox/start",json={"serverId":"mine"},headers=self.headers).status_code,502)
            self.assertEqual(len(self.calls),2)
