import {nativeRequest,xhome} from "./xhome.mjs"
import X from "./upstream/src/library"
import {bindController,negotiate,provision,stickVector} from "./session.mjs"

const el = id => document.getElementById(id)
const message = text => { el("status").textContent = text }
const held = new Map()
let live
const call = xhome(nativeRequest(window),window.HGH ? "android" : "ios")
function reason(error) {
  switch (error?.message) {
    case "401":return "Phiên đã hết hạn. Quay lại và đăng nhập Microsoft."
    case "403":return "Microsoft chưa cấp quyền chơi từ xa cho tài khoản hoặc ứng dụng."
    case "429":return "Xbox đang giới hạn yêu cầu. Hãy thử lại sau."
    case "timeout":return "Xbox không phản hồi kịp. Kiểm tra nguồn và mạng của máy."
    case "Missing local ICE":return "Thiết bị chưa có đường kết nối WebRTC. Kiểm tra quyền mạng cục bộ hoặc thử mạng khác."
    case "bridge":return "Trình phát cần chạy trong HGH Translator."
    default:return "Không thể kết nối Xbox. Kiểm tra tính năng chơi từ xa và thử lại."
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
    el("notice").hidden = true
    try {old.pad?.detach()} catch {}
    try {old.player?.destroy()} catch {}
    old.call("stop",{id:old.id}).catch(()=>{})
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
  const fail = error => {
    if (current()) stop(reason(error))
  }
  try {
    run.id = await provision(call,serverId,current)
    if (!current()) return
    run.deadline = setTimeout(()=>fail(Error("timeout")),45000)
    message("Đang kết nối hình ảnh và âm thanh…")
    const exchange = async (action, body) => {
      if (!current()) throw Error("Cancelled")
      const result = await call(action,{id:run.id,...body})
      if (!current()) throw Error("Cancelled")
      return result
    }
    const player = run.player = new X.Player("screen")
    let connected = false, authorized = false
    const showGame = () => {
      if (!current() || !connected || !authorized) return
      clearTimeout(run.deadline)
      el("notice").hidden = el("menu").hidden = true
      el("pad").hidden = false
    }
    run.pad = new X.Gamepad(0)
    bindController(player,run.pad,current,()=>{
      authorized = true
      showGame()
    })
    player.onConnectionStateChange(state => {
      if (!current()) return
      if (state==="failed" || state==="closed") return fail()
      connected = state==="connected"
      if (state==="disconnected") {
        release()
        el("notice").textContent = "Đang nối lại…"
        el("notice").hidden = false
        clearTimeout(run.deadline)
        run.deadline = setTimeout(fail,12000)
      }
      if (connected) showGame()
    })
    await negotiate(player,exchange,fail)
    if (current()) run.ping = setInterval(()=>exchange("keepalive",{}).catch(fail),25000)
  } catch(error) {fail(error)}
}
async function discover() {
  if (live) return
  el("hosts").replaceChildren()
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
    stop(results.length ? "Chọn Xbox để bắt đầu chơi" : "Chưa tìm thấy Xbox. Kiểm tra tài khoản và cài đặt chơi từ xa trên máy.")
  } catch (error) {
    if (live===run) stop(reason(error))
  }
}
el("connect").onsubmit = e => { e.preventDefault(); discover() }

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

discover()
