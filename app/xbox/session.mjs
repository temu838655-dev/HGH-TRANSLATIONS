// The gateway owns sign-in. No Xbox account credentials are passed to the WebView.
export async function negotiate(player, exchange, fail = error => { throw error }) {
  player.setChatSdpHandler(async offer => {
    try {
      const response = await exchange("chat", {offer})
      if (!response.sdp) throw Error("Missing chat SDP")
      await player.setRemoteOffer(response.sdp)
    } catch (error) {fail(error)}
  })
  const offer = await player.createOffer()
  const answer = await exchange("sdp", {offer})
  if (!answer.sdp) throw new Error("Missing SDP")
  await player.setRemoteOffer(answer.sdp)
  const candidates = player.getIceCandidates().map(c => ({
    candidate:c.candidate,sdpMid:c.sdpMid,sdpMLineIndex:c.sdpMLineIndex,usernameFragment:c.usernameFragment
  }))
  const result = await exchange("ice", {candidates})
  if (!Array.isArray(result.candidates)) throw new Error("Missing ICE")
  player.setRemoteIceCandidates(result.candidates)
}

export function stickVector(x, y) {
  const scale = Math.max(1,Math.hypot(x,y))
  return [x/scale,y/scale]
}

// A cancelled start can still allocate a session at the gateway.
export async function provision(call, serverId, current) {
  const {id} = await call("start",{serverId})
  if (!id) throw Error("Missing session")
  if (!current()) {
    await call("stop",{id})
    return null
  }
  return id
}
