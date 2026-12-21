"""Exercise the actual bundled renderer against a local WebRTC peer, without Xbox credentials."""
from pathlib import Path
import shutil
import sys

from playwright.sync_api import sync_playwright

bundle = Path(sys.argv[1] if len(sys.argv) > 1 else "app/xbox/build/xbox.html").resolve()
address = "https://appassets.androidplatform.net/"
# Replace only native signaling. Chrome itself handles SDP, ICE, video and data channels.
peer = """
const remote = new RTCPeerConnection()
let answer
const ice = []
window.ops = []
window.buttons = []
window.channels = []
remote.ondatachannel = ({channel}) => {
  channels.push(channel.label)
  channel.binaryType = 'arraybuffer'
  channel.onmessage = ({data}) => {
    if (channel.label === "message") {
      const msg = JSON.parse(typeof data === "string" ? data : new TextDecoder().decode(data))
      if (msg.type === "Handshake") channel.send(JSON.stringify({type:"HandshakeAck"}))
    }
    if (channel.label !== "input") return
    const view = new DataView(data)
    const flags = view.getUint16(0,true)
    if (!(flags & 2)) return
    // Input packet header, optional video metadata, then 23 bytes per pad.
    let offset = 14
    if (flags & 1) offset += 1 + 28 * view.getUint8(offset)
    const count = view.getUint8(offset++)
    for (let i=0; i<count; i++,offset+=23) {
      buttons.push(view.getUint16(offset+1,true))
    }
  }
}
remote.onicecandidate = ({candidate}) => { if(candidate) ice.push(JSON.stringify(candidate)) }
const bridge = {postMessage:async str=>{
  const {id,op,body} = JSON.parse(str)
  ops.push(op)
  let reply = {}
  if (op==="consoles") reply={results:[{serverId:"demo",deviceName:"Test",consoleType:"Series X"}]}
  if (op==="state") reply={state:"Provisioned"}
  if (op==="sdp") {
    await remote.setRemoteDescription({type:"offer",sdp:body.sdp})
    const frame = document.createElement("canvas")
    frame.width = 320
    frame.height = 180
    const ctx = frame.getContext("2d")
    setInterval(()=>{
      ctx.fillStyle="navy"
      ctx.fillRect(0,0,320,180)
      ctx.fillStyle="white"
      ctx.fillText(String(Date.now()),100,90)
    },100)
    const video=frame.captureStream(10)
    remote.addTrack(video.getVideoTracks()[0],video)
    answer=await remote.createAnswer()
    await remote.setLocalDescription(answer)
  }
  if (op==="sdpResult") reply={exchangeResponse:JSON.stringify(answer)}
  if (op==="ice") for(const cand of body.candidates) await remote.addIceCandidate(JSON.parse(cand))
  if (op==="iceResult" && ice.length) reply={exchangeResponse:JSON.stringify(ice)}
  if (op==="stop") remote.close()
  window.hghReply(id,200,reply)
}}
"""


def wait(page, condition):
    # Poll from the test process. The player itself disallows unsafe-eval.
    for _ in range(100):
        if page.evaluate(condition):
            return
        page.wait_for_timeout(100)
    raise AssertionError(condition)


def play(browser, platform):
    page = browser.new_page(viewport={"width": 390, "height": 844})
    errors = []
    page.on("pageerror", lambda err: errors.append(str(err)))
    page.set_default_timeout(12000)
    bridge = "window.HGH=bridge" if platform == "Android" else "window.webkit={messageHandlers:{hgh:bridge}}"
    page.add_init_script("(()=>{"+peer+"\n"+bridge+"})()")
    page.route(address, lambda req: req.fulfill(path=str(bundle)))
    page.goto(address)
    try:
        page.click("#hosts button")
        wait(page, 'document.querySelector("video")?.videoWidth === 320')
        page.wait_for_selector("#pad:visible")
        page.click("#toggle")
        assert not page.locator("#controls").is_visible()
        page.click("#toggle")
        page.set_viewport_size({"width": 844, "height": 390})
        page.locator('#right button[aria-label="A"]').hover()
        page.mouse.down()
        wait(page, "buttons.includes(16)")
        page.mouse.up()
        wait(page, "buttons.at(-1) === 0")
        page.click("#stop")
        wait(page, 'ops.includes("stop")')
        assert not errors, errors
        print(platform, "decoded video, press and release, teardown OK")
    except Exception:
        print(platform, page.locator("#status").inner_text(), errors)
        print(page.evaluate("({ops,channels,buttons:buttons.slice(-3)})"))
        raise
    finally:
        page.close()


with sync_playwright() as p:
    chrome = shutil.which("google-chrome") or shutil.which("chromium")
    browser = p.chromium.launch(executable_path=chrome, headless=True)
    for platform in ("Android", "iOS"):
        play(browser, platform)
    browser.close()
