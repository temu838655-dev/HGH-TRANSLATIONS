// The gateway owns sign-in. No Xbox account credentials are passed to the WebView.
export async function negotiate(player, exchange) {
  player.setChatSdpHandler(async offer => {
    const response = await exchange("chat", {offer})
    await player.setRemoteOffer(response.sdp)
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
