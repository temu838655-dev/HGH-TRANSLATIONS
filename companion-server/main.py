"""HGH companion. Run behind TLS, with a private OpenAI-compatible backend."""
import asyncio
import base64
import binascii
import io
import os
import secrets
import wave
from typing import Literal, Annotated

import httpx
import providers
import dialogue
import library
import tv
from contextlib import asynccontextmanager
from xhome import home
from collections import OrderedDict
from fastapi import FastAPI, WebSocket, WebSocketDisconnect, HTTPException, Header
from pydantic import BaseModel, Field, ValidationError
from pathlib import Path
from fastapi.responses import FileResponse

clips = OrderedDict()


@asynccontextmanager
async def lifespan(application):
    async with dialogue.lifespan(application):
        try:
            yield
        finally:
            await home.shutdown()


app = FastAPI(lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)
app.include_router(tv.router)
slots = asyncio.Semaphore(2)


@app.get("/xbox/{asset}")
async def player_asset(asset: str):
    if asset not in {"index.html", "xbox.js", "NOTICE.txt"}:
        raise HTTPException(404)
    file = Path(__file__).resolve().parent.parent / "app" / "xbox" / "build" / asset
    if not file.is_file():
        raise HTTPException(503, "Build app/xbox first")
    return FileResponse(file, headers={"Referrer-Policy":"no-referrer","X-Frame-Options":"DENY",
        "Content-Security-Policy":"default-src 'self'; style-src 'self' 'unsafe-inline'; media-src 'self' blob:; object-src 'none'; frame-ancestors 'none'"})


@app.post("/v1/xbox/{action}")
async def xbox(action: str, payload: dict, authorization: str | None = Header(None)):
    if not authorized(authorization):
        raise HTTPException(401)
    if action not in {"consoles", "start", "sdp", "ice", "chat", "keepalive", "stop"}:
        raise HTTPException(404)
    base = os.getenv("XBOX_SIGNALING_URL", "")
    if not base and os.getenv("XHOME_BASE_URL"):
        try:
            return await home.dispatch(action, payload)
        except (KeyError, TypeError, AttributeError, ValueError, TimeoutError, httpx.HTTPError, httpx.InvalidURL):
            raise HTTPException(502, "Xbox streaming service unavailable")
    if not base.startswith(("https://", "http://127.0.0.1:")):
        raise HTTPException(503, "Xbox service not configured")
    headers = {}
    if os.getenv("XBOX_GATEWAY_TOKEN"):
        headers["Authorization"] = "Bearer " + os.environ["XBOX_GATEWAY_TOKEN"]
    try:
        async with httpx.AsyncClient(base_url=base,headers=headers,trust_env=False,timeout=60) as client:
            response = await client.post(action,json=payload)
            data = response.raise_for_status().json()
            fields = {"consoles":"results","start":"id","sdp":"sdp","chat":"sdp","ice":"candidates"}
            if action == "consoles":
                return {"results":[{k: h[k] for k in ("serverId","deviceName","consoleType")} for h in data["results"]]}
            return {fields[action]:data[fields[action]]} if action in fields else {"ok":True}
    except (KeyError,TypeError,ValueError,httpx.HTTPError):
        raise HTTPException(502,"Xbox gateway unavailable")


ShortText = Annotated[str, Field(min_length=1, max_length=80)]


class Cue(BaseModel):
    engine: Literal["gemini"] = "gemini"
    style: Literal["natural","literal","concise","cinematic","casual","formal","fantasy","military","humorous","custom"] = "natural"
    context: list[Annotated[str, Field(max_length=4096)]] = Field(default_factory=list, max_length=6)
    custom_prompt: str = Field(default="", max_length=1000)
    cast: dict[ShortText,ShortText] = Field(default_factory=dict, max_length=128)
    emotion: bool = False
    game: str = Field(default="default", pattern=r"^[a-zA-Z0-9_-]{1,64}$")
    seq: int = Field(ge=0)
    kind: Literal["text", "jpeg", "pcm"] = "text"
    data: str = Field(min_length=1, max_length=700000)
    source: Literal["en", "ja", "ko", "zh", "vi"] = "en"
    voice: str | None = Field(default=None, max_length=80)
    speed: float = Field(default=1, ge=0.5, le=2)


def authorized(value):
    token = os.getenv("HGH_TOKEN", "")
    return len(token) >= 24 and secrets.compare_digest(
        (value or "").encode(), ("Bearer " + token).encode())


@app.get("/v1/games")
async def games(platform: str, q: str = "", page: int = 1, authorization: str | None = Header(None)):
    if not authorized(authorization):
        raise HTTPException(401)
    return library.search(platform, q, page)


@app.get("/v1/games/{game}")
async def details(game: str, authorization: str | None = Header(None)):
    if not authorized(authorization):
        raise HTTPException(401)
    return await library.enrich(game, dialogue.api)


def binary(cue):
    raw = base64.b64decode(cue.data, validate=True)
    if not 1 <= len(raw) <= 524288:
        raise ValueError()
    if cue.kind == "jpeg" and not raw.startswith(b"\xff\xd8\xff"):
        raise ValueError()
    if cue.kind == "pcm" and (len(raw) % 2 or len(raw) > 320000):
        raise ValueError()
    return raw


async def process(cue, client):
    line = cue.data.strip()
    if cue.kind == "text" and not 1 <= len(line) <= 4096:
        raise ValueError()
    if cue.kind == "pcm":
        buf = io.BytesIO()
        with wave.open(buf, "wb") as w:
            w.setparams((1, 2, 16000, 0, "NONE", ""))
            w.writeframes(binary(cue))
        if os.getenv("HGH_WHISPER"):
            try:
                line = await asyncio.to_thread(providers.transcribe,buf.getvalue(),cue.source)
            except Exception as exc:
                raise HTTPException(503,"Local speech model unavailable") from exc
        else:
            res = await client.post("audio/transcriptions", data={
                "model": os.getenv("ASR_MODEL", "whisper-1"), "language": cue.source},
                files={"file": ("speech.wav", buf.getvalue(), "audio/wav")})
            line = res.raise_for_status().json()["text"]
        if not isinstance(line,str) or not line.strip():
            raise ValueError()
    if cue.kind == "jpeg":
        binary(cue)
        line = ""
    pack = dialogue.profile(cue.game)
    result = await dialogue.lookup(cue, line.strip(), pack)
    if not result:
        raise HTTPException(503, "Gemini is not configured")
    line = result.text
    if not isinstance(line, str) or not 1 <= len(line.strip()) <= 4096:
        raise ValueError()
    answer = {"seq": cue.seq, "text": line.strip()}
    speaker = result.speaker
    if speaker:
        answer.update(speaker=speaker, emotion=result.emotion,
                      text=f"{speaker}: {line}")
    voice = cue.voice
    if voice and speaker:
        cast = {name.casefold(): value for name, value in pack.get("cast", {}).items()}
        cast.update({name.casefold(): value for name, value in cue.cast.items()})
        voice = cast.get(speaker.casefold(), voice)
    if cue.emotion:
        factor = {"excited":1.1, "happy":1.05, "angry":1.08, "sad":0.88, "afraid":1.07}.get(result.emotion.lower(), 1)
        cue = cue.model_copy(update={"speed":min(2.0,max(0.8,cue.speed*factor))})
    tv.publish(cue.game, answer["text"])
    if voice:
        key = (cue.game, voice, cue.speed, line)
        if key in clips:
            clips.move_to_end(key)
            answer.update(clips[key])
            return answer
        try:
            await asyncio.wait_for(synthesize(voice, line, cue, client, answer), 0.8)
            if "wav" in answer and len(answer["wav"]) <= 500000:
                clips[key] = {k: answer[k] for k in ("wav", "provider_voice") if k in answer}
                if len(clips) > 32:
                    clips.popitem(last=False)
        except TimeoutError:
            answer["fallback"] = "system"
    return answer


async def synthesize(voice, line, cue, client, answer):
    defaults = "Minh Quân,Mai Anh,Quang Sơn,Ngọc Trân,Adam,Kim Thanh" if os.getenv("HGH_LOCAL_TTS") else ""
    allowed = os.getenv("HGH_VOICES", defaults).split(",")
    if voice not in allowed:
        answer["fallback"] = "system"
    elif os.getenv("HGH_LOCAL_TTS") in {"piper","vieneu"}:
        try:
            sound, selected = await asyncio.to_thread(providers.render,line,voice,cue.speed)
            if len(sound)>4000000 or sound[8:12]!=b"WAVE":
                raise ValueError()
            answer["wav"] = base64.b64encode(sound).decode()
            answer["provider_voice"] = selected
        except Exception:
            answer["fallback"] = "system"
    else:
        try:
            params = {"model": os.getenv("TTS_MODEL", "vieneu-v3-turbo"), "voice": voice,
                      "input": line, "speed": cue.speed, "response_format": "wav"}
            if os.getenv("TTS_BACKEND"):
                auth = {}
                if os.getenv("TTS_TOKEN"):
                    auth["Authorization"] = "Bearer " + os.environ["TTS_TOKEN"]
                async with httpx.AsyncClient(base_url=os.environ["TTS_BACKEND"], headers=auth,
                                            timeout=10, trust_env=False) as speech:
                    res = await speech.post("audio/speech", json=params)
            else:
                res = await client.post("audio/speech", json=params)
            sound = res.raise_for_status().content
            if not sound.startswith(b"RIFF") or sound[8:12] != b"WAVE" or len(sound) > 4000000:
                raise ValueError()
            answer["wav"] = base64.b64encode(sound).decode()
        except (httpx.HTTPError, ValueError):
            answer["fallback"] = "system"



async def resolve(cue):
    headers = {}
    if os.getenv("MODEL_TOKEN"):
        headers["Authorization"] = "Bearer " + os.environ["MODEL_TOKEN"]
    async with slots, httpx.AsyncClient(base_url=os.getenv("HGH_BACKEND", "http://127.0.0.1:1234/v1/"),
                                        headers=headers, timeout=12, trust_env=False) as client:
        return await process(cue, client)


@app.post("/v1/cue")
async def translate(cue: Cue, authorization: str | None = Header(None)):
    if not authorized(authorization):
        raise HTTPException(401)
    try:
        return await asyncio.wait_for(resolve(cue), 18)
    except (ValueError, binascii.Error):
        raise HTTPException(422, "Invalid cue or model response")
    except (httpx.HTTPError, TimeoutError, KeyError, IndexError, TypeError):
        raise HTTPException(503, "Backend unavailable")


@app.websocket("/v1/session")
async def session(ws: WebSocket):
    if not authorized(ws.headers.get("authorization")):
        await ws.close(code=1008)
        return
    await ws.accept()
    last = -1
    try:
        while True:
            payload = await ws.receive_text()
            try:
                cue = Cue.model_validate_json(payload)
                if cue.seq <= last:
                    raise ValueError()
                last = cue.seq
                await ws.send_json(await translate(cue, ws.headers.get("authorization")))
            except (ValidationError, ValueError):
                await ws.send_json({"error": "invalid_or_stale"})
            except HTTPException as err:
                await ws.send_json({"seq": last, "error": err.status_code})
    except WebSocketDisconnect:
        pass
