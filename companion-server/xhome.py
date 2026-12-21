"""Adapter for an authorized xHome-compatible service, one private Companion per user.

Protocol reference: xbox-xcloud-player at the revision in app/xbox/build.sh.
See app/xbox/NOTICE.txt (MIT). This module never handles Microsoft sign-in.
"""
import asyncio
import json
import os
import re
import secrets
import time

import httpx
from fastapi import HTTPException

CHANNELS = {name: {"minVersion": low, "maxVersion": high} for name, low, high in [
    ("chat", 1, 1), ("control", 1, 3), ("input", 1, 9), ("message", 1, 1),
    ("reliableinput", 9, 9), ("unreliableinput", 9, 9)]}
CHANNELS["chatConfiguration"] = {
    "bytesPerSample": 2, "expectedClipDurationMs": 20, "numChannels": 1,
    "sampleFrequencyHz": 24000, "format": {"codec": "opus", "container": "webm"}}


class Home:
    def __init__(self):
        self.sessions = {}
        self.start_lock = asyncio.Lock()
        self.reaper = None

    @staticmethod
    def client():
        host = httpx.URL(os.environ["XHOME_BASE_URL"])
        token = os.getenv("XHOME_ACCESS_TOKEN")
        if host.scheme != "https" or not host.host or host.userinfo or host.query or host.fragment or not token:
            raise HTTPException(503, "Configure authorized xHome service")
        return httpx.AsyncClient(base_url=host, timeout=8, trust_env=False, follow_redirects=False,
                                 headers={"Authorization": "Bearer " + token, "Accept": "application/json"})

    async def consoles(self, api):
        data = (await api.get("v6/servers/home")).raise_for_status().json()
        return [{k: row[k] for k in ("serverId", "deviceName", "consoleType")}
                for row in data["results"]]

    async def remove(self, api, key):
        session = self.sessions.pop(key, None)
        if session:
            await api.delete(session[0])

    async def expire(self):
        while self.sessions:
            await asyncio.sleep(15)
            async with self.client() as api:
                for key, (_, last) in list(self.sessions.items()):
                    if time.monotonic() - last > 100:
                        try:
                            await self.remove(api, key)
                        except httpx.HTTPError:
                            pass

    async def shutdown(self):
        if self.reaper:
            self.reaper.cancel()
            await asyncio.gather(self.reaper, return_exceptions=True)
        if self.sessions:
            async with self.client() as api:
                for key in list(self.sessions):
                    try:
                        await self.remove(api, key)
                    except httpx.HTTPError:
                        pass

    async def start(self, api, server):
        async with self.start_lock:
            if self.sessions:
                raise HTTPException(409, "An Xbox session is active")
            if not any(row["serverId"] == server for row in await self.consoles(api)):
                raise HTTPException(403, "Console not linked")
            payload = {"serverId": server, "clientSessionId": "", "titleId": "", "systemUpdateGroup": "",
                       "fallbackRegionNames": [], "settings": {
                           "nanoVersion": "V3;WebrtcTransport.dll", "locale": "en-US",
                           "sdkType": "web", "enableOptionalDataCollection": False,
                           "enableTextToSpeech": False, "highContrast": 0, "useIceConnection": False}}
            result = (await api.post("v5/sessions/home/play", json=payload)).raise_for_status().json()
            path = result["sessionPath"].lstrip("/")
            if not re.fullmatch(r"v[0-9]+/sessions/home/[a-zA-Z0-9_-]{1,160}", path):
                raise ValueError("Unexpected provisioning response")
            key = secrets.token_urlsafe(24)
            self.sessions[key] = (path, time.monotonic())
            if not self.reaper or self.reaper.done():
                self.reaper = asyncio.create_task(self.expire())
            state = None
            try:
                async with asyncio.timeout(42):
                    while True:
                        state = (await api.get(path+"/state")).raise_for_status().json()["state"]
                        if state in ("Provisioned", "ReadyToConnect"):
                            return {"id": key}
                        if state not in ("New", "Provisioning", "WaitingForResources"):
                            raise HTTPException(502, "Provider requires additional authorization or is unavailable")
                        await asyncio.sleep(0.75)
            finally:
                if state not in ("Provisioned", "ReadyToConnect"):
                    await self.remove(api, key)

    async def dispatch(self, action, body):
        async with self.client() as api:
            if action == "consoles":
                return {"results": await self.consoles(api)}
            if action == "start":
                return await self.start(api, body["serverId"])
            key = body["id"]
            if action == "stop":
                await self.remove(api, key)
                return {"ok": True}
            if key not in self.sessions:
                raise HTTPException(404, "Session ended")
            path = self.sessions[key][0]
            self.sessions[key] = (path, time.monotonic())
            if action == "keepalive":
                (await api.post(path+"/keepalive", content=b"")).raise_for_status()
                return {"ok": True}
            if action == "ice":
                items = body["candidates"]
                if not isinstance(items, list) or len(items) > 128:
                    raise HTTPException(422)
                payload = {"candidates": [json.dumps(item) for item in items]}
                endpoint = path + "/ice"
            else:
                offer = body["offer"]["sdp"]
                if not isinstance(offer, str) or not 1 <= len(offer) <= 131072:
                    raise HTTPException(422)
                payload = {"sdp": offer, "messageType": "offer", "requestId": 2 if action == "chat" else "1",
                           "configuration": {"isMediaStreamsChatRenegotiation": True} if action == "chat" else CHANNELS}
                endpoint = path + "/sdp"
            async with asyncio.timeout(14):
                (await api.post(endpoint, json=payload)).raise_for_status()
                while True:
                    reply = (await api.get(endpoint)).raise_for_status()
                    if reply.status_code != 204:
                        break
                    await asyncio.sleep(0.35)
                answer = json.loads(reply.json()["exchangeResponse"])
                if action == "ice":
                    return {"candidates": [json.loads(c) if isinstance(c, str) else c for c in answer]}
                return {"sdp": answer["sdp"]}


home = Home()
