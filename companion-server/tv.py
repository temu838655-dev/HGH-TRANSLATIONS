"""One opt-in caption channel per private, single-worker Companion."""
import asyncio
import os
import secrets
import time

from fastapi import APIRouter, HTTPException, WebSocket, WebSocketDisconnect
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
    if not channel or ws.headers.get("origin") != "https://" + ws.headers.get("host", ""):
        await ws.close(code=1008)
        return
    await ws.accept()
    queue = asyncio.Queue(maxsize=1)
    try:
        key = await asyncio.wait_for(ws.receive_text(), 8)
        if not secrets.compare_digest(key.encode(), os.environ["HGH_TV_TOKEN"].encode()):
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
<title>Phụ đề TV · Console Translator &amp; Remote AI</title>
<style nonce="NONCE">
body{background:#060912;color:white;font:2vw sans-serif;text-align:center;margin:0}
header{color:#72f8cf;letter-spacing:.15em;font-size:1.5vw;margin:6vh 0 18vh}
input,button{font:inherit;padding:.7em;border-radius:.6em;border:0;margin:.3em}
button{background:#72f8cf;color:#061b22}
#status{color:#adbbcf}#caption{position:fixed;bottom:10vh;left:6%;width:88%;font:bold 3.8vw/1.3 sans-serif;
overflow-wrap:break-word;max-height:65vh;overflow:auto;white-space:pre-wrap}
</style>
<header>REMOTE AI &nbsp; / &nbsp; PHỤ ĐỀ TV</header>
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
