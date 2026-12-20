import X from "./upstream/src/library"
import {negotiate,provision,stickVector} from "./session.mjs"

const el = id => document.getElementById(id)
const message = text => { el("status").textContent = text }
const held = new Map()
let live
function request(key) {
  return async (action, body) => {
    const controller = new AbortController()
    const timeout = setTimeout(()=>controller.abort(), action==="start" ? 65000 : 16000)
    try {
      const response = await fetch("/v1/xbox/"+action, {
        method:"POST", redirect:"error", cache:"no-store", signal:controller.signal,
        keepalive:action==="stop",
        headers:{"Content-Type":"application/json",Authorization:"Bearer "+key},
        body:JSON.stringify(body)
      })
      if (!response.ok) throw Error(String(response.status))
      return await response.json()
    } finally { clearTimeout(timeout) }
  }
}
function release() {
  for (const reset of held.values()) reset()
  held.clear()
}
function stop(reason="Đã kết thúc phiên.") {
  const old = live
  release()
  live = null
  if (old) {
    clearInterval(old.ping)
    clearTimeout(old.deadline)
    try {old.pad?.detach()} catch {}
    try {old.player?.destroy()} catch {}
    if (old.id) old.call("stop",{id:old.id}).catch(()=>{})
  }
  el("screen").replaceChildren()
  el("pad").hidden = el("cancel").hidden = true
  el("menu").hidden = el("connect").hidden = el("hosts").hidden = false
  message(reason)
}
function busy(call, text) {
  live = {call}
  el("connect").hidden = el("hosts").hidden = true
  el("cancel").hidden = false
  message(text)
  return live
}
async function start(serverId, call) {
  if (live) return
  const run = busy(call,"Đang khởi tạo phiên Xbox…")
  const current = () => live===run
  const fail = () => {
    if (current()) stop("Không thể duy trì phiên Xbox. Kiểm tra kết nối và thử lại.")
  }
  try {
    run.id = await provision(call,serverId,current)
    if (!current()) return
    run.deadline = setTimeout(fail,45000)
    message("Đang kết nối hình ảnh và âm thanh…")
    const exchange = async (action, body) => {
      if (!current()) throw Error("Cancelled")
      const result = await call(action,{id:run.id,...body})
      if (!current()) throw Error("Cancelled")
      return result
    }
    const player = run.player = new X.Player("screen")
    player.onConnectionStateChange(state => {
      if (!current()) return
      if (state==="failed" || state==="closed") return fail()
      if (state==="disconnected") {
        release()
        el("notice").textContent = "Đang nối lại…"
        el("notice").hidden = false
        clearTimeout(run.deadline)
        run.deadline = setTimeout(fail,12000)
      }
      if (state==="connected") {
        clearTimeout(run.deadline)
        el("notice").hidden = el("menu").hidden = true
        el("pad").hidden = false
      }
    })
    run.pad = new X.Gamepad(0)
    run.pad.attach(player)
    await negotiate(player,exchange,fail)
    if (current()) run.ping = setInterval(()=>exchange("keepalive",{}).catch(fail),25000)
  } catch {fail()}
}
el("connect").onsubmit = async e => {
  e.preventDefault()
  if (live) return
  const key = el("key").value
  if (key.length < 24) return message("Mã Companion cần ít nhất 24 ký tự.")
  el("key").value = ""
  el("hosts").replaceChildren()
  const call = request(key)
  const run = busy(call,"Đang tìm Xbox của bạn…")
  try {
    const {results} = await call("consoles",{})
    if (live!==run) return
    if (!Array.isArray(results)) throw Error()
    for (const host of results) {
      const b = document.createElement("button")
      b.textContent = host.deviceName+" · "+host.consoleType
      b.onclick = () => start(host.serverId,call)
      el("hosts").append(b)
    }
    stop(results.length ? "Chọn máy để chơi" : "Không có Xbox liên kết. Kiểm tra tài khoản trên máy chủ.")
  } catch (error) {
    if (live===run) stop(error.message==="401" ? "Mã Companion không hợp lệ." :
      error.message==="503" ? "Companion chưa cấu hình dịch vụ Xbox." : "Không thể lấy danh sách Xbox. Hãy thử lại.")
  }
}

function add(side, key, label, stick=false) {
  const b = document.createElement("button")
  b.textContent = label
  b.setAttribute("aria-label",key)
  if (stick) b.className = "stick"
  const move = e => {
    if (!stick) return live?.pad?.sendButtonState(key,e ? 1 : 0)
    const rect = b.getBoundingClientRect()
    const [x,y] = e ? stickVector((e.clientX-rect.left)*2/rect.width-1,(e.clientY-rect.top)*2/rect.height-1) : [0,0]
    b.style.setProperty("--x",50+x*30+"%")
    b.style.setProperty("--y",50+y*30+"%")
    live?.pad?.sendButtonState(key+"XAxis",x)
    live?.pad?.sendButtonState(key+"YAxis",y)
  }
  b.onpointerdown = e => {
    if (held.has(b)) return
    b.setPointerCapture(e.pointerId)
    held.set(b,()=>move(null))
    move(e)
  }
  b.onpointermove = e => {
    if (stick && held.has(b) && b.hasPointerCapture(e.pointerId)) move(e)
  }
  b.onlostpointercapture = () => {held.get(b)?.();held.delete(b)}
  b.oncontextmenu = e => e.preventDefault()
  el(side).append(b)
}
for (const [key,label] of Object.entries({
  LeftTrigger:"LT",LeftShoulder:"LB",LeftThumb:"LS",
  View:"View",DPadUp:"↑",Nexus:"Xbox",DPadLeft:"←",DPadDown:"↓",DPadRight:"→"
})) add("left",key,label)
for (const [key,label] of Object.entries({
  RightThumb:"RS",RightShoulder:"RB",RightTrigger:"RT",Menu:"Menu",Y:"Y",X:"X",A:"A",B:"B"
})) add("right",key,label)
add("left","LeftThumb","",true)
add("right","RightThumb","",true)
el("toggle").onclick = () => {
  release()
  el("controls").hidden = !el("controls").hidden
  el("toggle").textContent = el("controls").hidden ? "Hiện nút" : "Ẩn nút"
}
el("cancel").onclick = () => stop("Đã hủy.")
el("stop").onclick = () => stop()
window.addEventListener("blur",release)
window.addEventListener("pagehide",()=>{stop();el("hosts").replaceChildren()})
