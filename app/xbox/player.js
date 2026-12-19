import X from "./upstream/src/library"
import {negotiate} from "./session.mjs"
const byId = id => document.getElementById(id)
const message = text => { byId("status").textContent = text }
let player, pad, timer, session, key, generation = 0
async function call(action, body, signal) {
  const response = await fetch("/v1/xbox/" + action, {
    method:"POST", redirect:"error", cache:"no-store", signal,
    headers:{"Content-Type":"application/json", Authorization:"Bearer "+key},
    body:JSON.stringify(body)
  })
  if (!response.ok) throw new Error(String(response.status))
  return response.json()
}
async function stop() {
  generation++
  clearInterval(timer)
  pad?.detach(); pad = null
  player?.destroy(); player = null
  const id = session
  session = null
  byId("pad").hidden = true
  byId("menu").hidden = false
  byId("screen").replaceChildren()
  if (id) await call("stop",{id}).catch(()=>{})
}
async function start(serverId) {
  await stop()
  const current = ++generation
  message("Đang mở Xbox…")
  try {
    const data = await call("start",{serverId})
    if (current !== generation) return
    session = data.id
    if (!session) throw Error()
    const exchange = (action, body) => call(action,{id:data.id,...body})
    player = new X.Player("screen")
    player.onConnectionStateChange(s => {
      if (current !== generation) return
      message(s)
      if (s === "failed" || s === "closed") stop()
    })
    pad = new X.Gamepad(0)
    pad.attach(player)
    await negotiate(player,exchange)
    if (current !== generation) return
    timer = setInterval(()=>exchange("keepalive",{}).catch(()=>stop()),25000)
    byId("menu").hidden = true
    byId("pad").hidden = false
  } catch { if(current===generation){await stop();message("Không thể mở phiên Xbox. Kiểm tra quyền dịch vụ và kết nối.")} }
}
byId("list").onclick = async () => {
  key = byId("key").value
  byId("key").value = ""
  byId("hosts").replaceChildren()
  try {
    const {results} = await call("consoles",{})
    message(results.length ? "Chọn console" : "Không có console")
    for (const host of results) {
      const b = document.createElement("button")
      b.textContent = host.deviceName + " · " + host.consoleType
      b.onclick = () => start(host.serverId)
      byId("hosts").append(b)
    }
  } catch {message("Cần Companion đã kết nối dịch vụ Xbox và mã truy cập hợp lệ.")}
}
for(const button of ["DPadLeft","DPadUp","DPadDown","DPadRight","A","B","X","Y","Menu","Nexus"]){
  const b = document.createElement("button")
  b.textContent = ({DPadLeft:"←",DPadRight:"→",DPadUp:"↑",DPadDown:"↓"})[button] || button
  b.onpointerdown = e => {b.setPointerCapture(e.pointerId);pad?.sendButtonState(button,1)}
  b.onlostpointercapture = () => pad?.sendButtonState(button,0)
  byId("pad").append(b)
}
byId("stop").onclick = stop
window.addEventListener("pagehide",stop)
