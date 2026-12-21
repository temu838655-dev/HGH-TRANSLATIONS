"""Isolated paired receivers and an optional legacy broadcast on a single worker."""
import asyncio
import os
import secrets
import time

from pathlib import Path

from fastapi import APIRouter, Header, HTTPException, WebSocket, WebSocketDisconnect
from pydantic import BaseModel, Field
from fastapi.responses import HTMLResponse

router = APIRouter()
_viewers = set()


def _channel():
    token = os.getenv("HGH_TV_TOKEN", "")
    if len(token) >= 24 and token != os.getenv("HGH_TOKEN"):
        return os.getenv("HGH_TV_GAME", "")
    return ""


def publish(game, text):
    """Called on the ASGI event loop. Do not wait for a slow TV."""
    if game != _channel() or not game:
        return
    for queue in _viewers:
        if queue.full():
            queue.get_nowait()
        queue.put_nowait((time.monotonic(), text))


@router.websocket("/tv/live")
async def captions(ws: WebSocket):
    channel = _channel()
    origin = ws.headers.get("origin", "")
    same = origin == "https://" + ws.headers.get("host", "")
    if not same and origin not in ("", "null", "file://") and not origin.startswith(("app://", "widget://")):
        await ws.close(code=1008)
        return
    await ws.accept()
    queue = asyncio.Queue(maxsize=1)
    try:
        key = await asyncio.wait_for(ws.receive_text(), 8)
        if key == "PAIR":
            return await _paired(ws)
        if not same or not channel or not secrets.compare_digest(key.encode(), os.environ["HGH_TV_TOKEN"].encode()):
            await ws.close(code=1008)
            return
        _viewers.add(queue)
        await ws.send_json({"ready": True})
        while True:
            try:
                stamp, text = await asyncio.wait_for(queue.get(), 12)
                if time.monotonic() - stamp > 3:
                    continue
                data = {"text": text}
            except asyncio.TimeoutError:
                data = {"ping": True}
            await asyncio.wait_for(ws.send_json(data), 2)
    except asyncio.TimeoutError:
        await ws.close(code=1008)
    except (WebSocketDisconnect, OSError):
        pass
    finally:
        _viewers.discard(queue)


@router.get("/tv")
async def screen():
    if not _channel():
        raise HTTPException(404)
    nonce = secrets.token_urlsafe(24)
    return HTMLResponse(_PAGE.replace("NONCE", nonce), headers={
        "Cache-Control": "no-store",
        "Referrer-Policy": "no-referrer",
        "X-Frame-Options": "DENY",
        "Content-Security-Policy": f"default-src 'none'; connect-src wss:; style-src 'nonce-{nonce}'; script-src 'nonce-{nonce}'; frame-ancestors 'none'; form-action 'none'",
    })


_PAGE = """<!DOCTYPE html>
<html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Phụ đề TV · HGH Translator</title>
<style nonce="NONCE">
body{background:#060912;color:white;font:2vw sans-serif;text-align:center;margin:0}
header{color:#ffca73;letter-spacing:.15em;font-size:1.5vw;margin:6vh 0 18vh}
input,button{font:inherit;padding:.7em;border-radius:.6em;border:0;margin:.3em}
button{background:#ffca73;color:#061b22}
#status{color:#adbbcf}#caption{position:fixed;bottom:10vh;left:6%;width:88%;font:bold 3.8vw/1.3 sans-serif;
overflow-wrap:break-word;max-height:65vh;overflow:auto;white-space:pre-wrap}
</style>
<header>HGH Translator &nbsp; / &nbsp; PHỤ ĐỀ TV</header>
<div id="join"><input aria-label="Mã TV" type="password" id="key" placeholder="Mã TV" autocomplete="off">
<button id="connect">Kết nối</button></div>
<div id="status" role="status">Nhập mã TV riêng của máy chủ Companion</div>
<div id="caption" aria-live="polite"></div>
<script nonce="NONCE">
var key=document.getElementById('key'),join=document.getElementById('join'),
caption=document.getElementById('caption'),msg=document.getElementById('status'),timer;
document.getElementById('connect').onclick=function(){
  if(!key.value || location.protocol!=='https:'){msg.textContent='Cần HTTPS và mã TV';return;}
  join.style.display='none';msg.textContent='Đang kết nối…';
  var socket=new WebSocket('wss://'+location.host+'/tv/live');
  socket.onopen=function(){socket.send(key.value);key.value='';};
  socket.onmessage=function(e){
    var data=JSON.parse(e.data);
    if(data.ready){msg.textContent='Đã kết nối · Đang chờ câu thoại';}
    if(data.text){
      msg.textContent='';caption.textContent=data.text;
      clearTimeout(timer);timer=setTimeout(function(){caption.textContent='';},6000);
    }
  };
  socket.onclose=function(){
    key.value='';caption.textContent='';join.style.display='';
    msg.textContent='Đã ngắt kết nối · Kiểm tra mạng và mã TV';
  };
};
</script></html>"""


# Paired receivers have private queues, independent of the legacy game broadcast.

_pending = {}
_sessions = {}


class Pair(BaseModel):
    code: str = Field(pattern=r"^[0-9]{8}$")


class Style(BaseModel):
    size: int = Field(default=100, ge=50, le=200)
    color: str = Field(default="#FFFFFF", pattern=r"^#[0-9a-fA-F]{6}$")
    outline: str = Field(default="#000000", pattern=r"^#[0-9a-fA-F]{6}$")
    width: int = Field(default=2, ge=0, le=8)


class Caption(BaseModel):
    text: str = Field(min_length=1, max_length=4096)
    style: Style = Field(default_factory=Style)


@router.get("/tv/pair")
async def receiver():
    page = Path(__file__).resolve().parents[1] / "app/tv-web/index.html"
    nonce = secrets.token_urlsafe(24)
    return HTMLResponse(page.read_text(encoding="utf8").replace('nonce="NONCE"', f'nonce="{nonce}"'),
        headers={"Cache-Control":"no-store","X-Frame-Options":"DENY","Referrer-Policy":"no-referrer",
        "Content-Security-Policy":f"default-src 'none'; connect-src wss:; style-src 'nonce-{nonce}'; script-src 'nonce-{nonce}'; frame-ancestors 'none'"})


@router.post("/tv/pair")
async def pair(body: Pair, authorization: str = Header("")):
    key = os.getenv("HGH_TOKEN","")
    if len(key)<24 or not secrets.compare_digest(authorization.encode(), ("Bearer "+key).encode()):
        raise HTTPException(401)
    future = _pending.pop(body.code, None)
    if not future or future.done():
        raise HTTPException(404)
    session = secrets.token_urlsafe(32)
    _sessions[session] = asyncio.Queue(maxsize=1)
    future.set_result(session)
    return {"session": session}


def _send(auth, data):
    queue = _sessions.get(auth[7:]) if auth.startswith("Bearer ") else None
    if queue is None:
        raise HTTPException(401)
    if queue.full():
        queue.get_nowait()
    queue.put_nowait(data)
    return {"ok":True}


@router.post("/tv/caption")
async def caption(body: Caption, authorization: str = Header("")):
    return _send(authorization, body.model_dump())


@router.post("/tv/disconnect")
async def disconnect(authorization: str = Header("")):
    result = _send(authorization, None)
    _sessions.pop(authorization[7:], None)
    return result


async def _paired(ws):
    if len(_pending)+len(_sessions)>=64 or len(os.getenv("HGH_TOKEN",""))<24:
        return await ws.close(code=1008)
    code = f"{secrets.randbelow(100000000):08d}"
    while code in _pending:
        code = f"{secrets.randbelow(100000000):08d}"
    future = asyncio.get_running_loop().create_future()
    # The receiver sends no data after PAIR. Watch for cancellation even when idle.
    closed = asyncio.create_task(ws.receive())
    _pending[code] = future
    try:
        await ws.send_json({"code":code})
        completed, _ = await asyncio.wait((future, closed), timeout=180,
                                          return_when=asyncio.FIRST_COMPLETED)
        if closed in completed:
            return
        if future not in completed:
            return await ws.close(code=1008)
        session = future.result()
        queue = _sessions.get(session)
        if queue is None:
            return await ws.close()
        await ws.send_json({"ready":True})
        end = time.monotonic()+8*3600
        while time.monotonic()<end:
            next_caption = asyncio.create_task(queue.get())
            try:
                completed, _ = await asyncio.wait((next_caption, closed), timeout=10,
                                                  return_when=asyncio.FIRST_COMPLETED)
                if closed in completed:
                    return
                data = next_caption.result() if next_caption in completed else {"ping": True}
                if data is None:
                    break
                await asyncio.wait_for(ws.send_json(data), 3)
            finally:
                next_caption.cancel()
        await ws.close()
    finally:
        closed.cancel()
        if _pending.get(code) is future:
            _pending.pop(code)
        if future.done() and not future.cancelled():
            _sessions.pop(future.result(), None)
