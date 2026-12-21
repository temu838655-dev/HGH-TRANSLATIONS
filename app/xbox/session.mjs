// Native requests own authorization. The renderer receives signaling data only.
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
  // Some mobile WebRTC implementations finish gathering after the answer.
  let local = player.getIceCandidates()
  for (let i=0; !local.length && i<40; i++) {
    await new Promise(done=>setTimeout(done,50))
    local = player.getIceCandidates()
  }
  if (!local.length) throw Error("Missing local ICE")
  const candidates = local.map(c => ({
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

// A cancelled start can still allocate a session on Xbox.
export async function provision(call, serverId, current) {
  const {id} = await call("start",{serverId})
  if (!id) throw Error("Missing session")
  if (!current()) {
    await call("stop",{id})
    return null
  }
  return id
}

// The pinned player resets slot 0 while processing HandshakeAck, immediately
// before input.start(). Attaching earlier silently drops controller packets.
export function bindController(player, pad, current, ready) {
  const input = player._channels.input
  const start = input.start.bind(input)
  let attached = false
  input.start = () => {
    if (!current() || attached) return
    attached = true
    start()
    pad.attach(player)
    ready()
  }
  // The upstream timer runs recursively even after destroy(), and normally
  // queues inputs behind video metadata. Stop it with this session and send
  // button changes immediately, even when a video frame is delayed.
  const loop = input.gamepadStateLoop.bind(input)
  input.gamepadStateLoop = () => { if (current()) loop() }
  const queue = input.queueGamepadFrames.bind(input)
  input.queueGamepadFrames = frames => queue(frames, true)
}
