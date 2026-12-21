import {test} from "node:test"
import assert from "node:assert/strict"
import {negotiate} from "./session.mjs"
test("Offer, answer and ICE ordering", async () => {
  let calls = []
  const player = {
    setChatSdpHandler: f => {player.chat = f},
    createOffer: () => "offer",
    setRemoteOffer: s => calls.push(s),
    getIceCandidates: () => [{candidate:"ice1",sdpMid:"0",sdpMLineIndex:0}],
    setRemoteIceCandidates: c => calls.push(c[0].candidate)
  }
  await negotiate(player, async (mode,data) => {
    if(mode==="ice"){assert.equal(data.candidates[0].candidate,"ice1");return {candidates:[{candidate:"ice2"}]}}
    assert.equal(data.offer,"offer")
    return {sdp:mode+"-answer"}
  })
  await player.chat("offer")
  assert.deepEqual(calls,["sdp-answer","ice2","chat-answer"])
})
test("Missing SDP is rejected", async () => {
  await assert.rejects(negotiate({setChatSdpHandler(){},createOffer:()=>"x"},async()=>({})),/Missing SDP/)
})
import {provision,stickVector} from "./session.mjs"
test("Cancelled provisioning closes a late session",async()=>{
  const calls = []
  const result = await provision(async (action,body)=>{
    calls.push([action,body])
    return {id:"late"}
  },"mine",()=>false)
  assert.equal(result,null)
  assert.deepEqual(calls,[["start",{serverId:"mine"}],["stop",{id:"late"}]])
})
test("Stick is clamped radially",()=>{
  assert.deepEqual(stickVector(.3,-.1),[.3,-.1])
  assert.deepEqual(stickVector(3,4),[.6,.8])
})

import {nativeRequest, xhome} from "./xhome.mjs"

for (const os of ["android","ios"]) {
  test(os+" bridge correlates native replies, errors and 204 responses", async () => {
    const messages = []
    const bridge = {postMessage:data=>messages.push(JSON.parse(data))}
    const host = os==="android" ? {HGH:bridge} : {webkit:{messageHandlers:{hgh:bridge}}}
    const request = nativeRequest(host)
    const first = request("consoles")
    const second = request("stop")
    host.hghReply(messages[1].id,204)
    host.hghReply(messages[0].id,403,{})
    await assert.rejects(first,/403/)
    assert.deepEqual(await second,{})
  })
}
test("xHome only provisions listed devices and waits for signaling answers",async()=>{
  const steps = [], states = ["Queued","ReadyToConnect","ReadyToConnect","Provisioned"]
  let ice=false
  const call = xhome(async (op,body)=>{
    steps.push(op)
    switch(op) {
      case "consoles":return {results:[{serverId:"mine"},null,{}]}
      case "start":assert.equal(body.serverId,"mine");assert.equal(body.settings.osName,"ios");break
      case "state":return {state:states.shift()}
      case "sdpResult":return {exchangeResponse:JSON.stringify({sdp:"answer"})}
      case "ice":assert.deepEqual(JSON.parse(body.candidates[0]),{candidate:"local"});break
      case "iceResult":
        if (!ice) {ice=true;return {}}
        return {exchangeResponse:JSON.stringify([JSON.stringify({candidate:"remote"})])}
    }
    return {}
  },"ios",async()=>{})
  assert.deepEqual(await call("consoles"),{results:[{serverId:"mine"}]})
  await assert.rejects(call("start",{serverId:"unlisted"}),/unlisted/)
  const {id}=await call("start",{serverId:"mine"})
  assert.deepEqual(await call("sdp",{id,offer:{sdp:"local"}}),{sdp:"answer"})
  assert.deepEqual(await call("ice",{id,candidates:[{candidate:"local"}]}),{candidates:[{candidate:"remote"}]})
  await call("keepalive",{id})
  await call("stop",{id})
  await assert.rejects(call("keepalive",{id}),/stale/)
  assert.deepEqual(steps,["consoles","start","state","state","connect","state","state","sdp","sdpResult","ice","iceResult","iceResult","keepalive","stop"])
})
test("transfer refusal stops the reserved session",async()=>{
  const steps=[]
  const call=xhome(async op=>{
    steps.push(op)
    if(op==="consoles")return {results:[{serverId:"mine"}]}
    if(op==="state")return {state:"ReadyToConnect"}
    if(op==="connect")throw Error("403")
    return {}
  },"android",async()=>{})
  await call("consoles")
  await assert.rejects(call("start",{serverId:"mine"}),/403/)
  assert.deepEqual(steps,["consoles","start","state","connect","stop"])
})

import {bindController} from "./session.mjs"
test("gamepad attaches only after the Xbox handshake and stops with the session",()=>{
  const events=[]
  let current=true
  const input={
    start(){ events.push("ack") },
    gamepadStateLoop(){ events.push("poll") },
    queueGamepadFrames(frames,send){ events.push([frames,send]) }
  }
  const player={_channels:{input}}
  bindController(player,{attach(p){assert.equal(p,player);events.push("attached")}},
    ()=>current,()=>events.push("ready"))
  assert.deepEqual(events,[])
  input.start()
  input.start()
  input.gamepadStateLoop()
  input.queueGamepadFrames(["A"])
  current=false
  input.gamepadStateLoop()
  assert.deepEqual(events,["ack","attached","ready","poll",[["A"],true]])
})
