// The bundled player only exchanges signaling data. Authentication and all
// HTTPS destinations are owned by the platform, never by player input.
export function nativeRequest(host) {
  const pending = new Map()
  let serial = 0
  host.hghReply = (id, status, result) => {
    const entry = pending.get(id)
    if (!entry) return
    pending.delete(id)
    clearTimeout(entry.timer)
    if (status >= 200 && status < 300) entry.resolve(result || {})
    else entry.reject(new Error(String(status)))
  }
  return (op, body = {}) => new Promise((resolve, reject) => {
    const id = ++serial
    const target = host.webkit?.messageHandlers?.hgh || host.HGH
    if (!target) return reject(new Error("bridge"))
    const timer = setTimeout(() => {pending.delete(id); reject(new Error("timeout"))},
      op === "consoles" ? 65000 : 25000)
    pending.set(id, {resolve,reject,timer})
    try {target.postMessage(JSON.stringify({id,op,body}))}
    catch (e) { host.hghReply(id, 500, {}) }
  })
}

const format = {codec:"opus",container:"webm"}
const range = (minVersion,maxVersion) => ({minVersion,maxVersion})
const channels = {
  chatConfiguration:{bytesPerSample:2,expectedClipDurationMs:20,format,numChannels:1,sampleFrequencyHz:24000},
  chat:range(1,1),control:range(1,3),input:range(1,9),message:range(1,1),
  reliableinput:range(9,9),unreliableinput:range(9,9)
}
const parse = x => typeof x==="string" ? JSON.parse(x) : x
export function xhome(request, osName, delay = ms => new Promise(done=>setTimeout(done,ms))) {
  let listed = new Set(), active = 0, serial = 0
  async function stop() {
    if (!active) return
    active = 0
    await request("stop")
  }
  async function call(action, body={}) {
    if (action==="consoles") {
      const response = await request("consoles")
      if (!Array.isArray(response.results)) throw Error("list")
      const results = response.results.filter(r=>typeof r?.serverId==="string" && r.serverId.length)
      listed = new Set(results.map(r=>r.serverId))
      return {results}
    }
    if (action==="start") {
      if (active || !listed.has(body.serverId)) throw Error("unlisted")
      const id = active = ++serial
      try {
        await request("start", {
          serverId:body.serverId, clientSessionId:"", titleId:"", systemUpdateGroup:"",fallbackRegionNames:[],
          settings:{nanoVersion:"V3;WebrtcTransport.dll",enableOptionalDataCollection:false,
            enableTextToSpeech:false,highContrast:0,locale:"en-US",useIceConnection:false,
            timezoneOffsetMinutes:-new Date().getTimezoneOffset(),sdkType:"web",osName}
        })
        let connected = false
        const expiry = Date.now()+55000
        while (active===id && Date.now()<expiry) {
          const {state} = await request("state")
          if (active!==id) break
          if (state==="Provisioned") return {id}
          if (state==="ReadyToConnect") {
            if (!connected) { await request("connect"); connected = true }
          } else if (!["New","Queued","Provisioning","WaitingForResources","Connecting"].includes(state)) {
            throw Error("state")
          }
          await delay(750)
        }
        throw Error("timeout")
      } catch (error) {
        if (active===id) await stop().catch(()=>{})
        throw error
      }
    }
    if (action==="stop") {
      if (body.id && body.id!==active) return
      return stop()
    }
    if (!active || body.id!==active) throw Error("stale")
    if (action==="keepalive") return request(action)
    const ice = action==="ice", chat = action==="chat"
    if (!ice && !chat && action!=="sdp") throw Error("action")
    const path = ice ? "ice" : "sdp"
    const data = ice ? {candidates:body.candidates.map(c=>JSON.stringify(c))}
      : {sdp:body.offer.sdp, messageType:"offer",requestId:chat ? 2 : "1",
        configuration:chat ? {isMediaStreamsChatRenegotiation:true} : channels}
    await request(path,data)
    for (let i=0;i<40 && active===body.id;i++) {
      const response = await request(path+"Result")
      if (response.exchangeResponse) {
        const answer = parse(response.exchangeResponse)
        if (!ice) return {sdp:answer.sdp}
        const list = answer.candidates || answer
        return {candidates:list.map(parse)}
      }
      await delay(350)
    }
    throw Error("timeout")
  }
  return call
}
