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
