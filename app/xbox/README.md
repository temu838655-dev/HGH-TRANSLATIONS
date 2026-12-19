# Xbox WebRTC
Build with bash app/xbox/build.sh (Node.js, npm, Git) or extract the HGH-Xbox-WebRTC artifact into app/xbox/build/. Serve the Companion through your private HTTPS endpoint. Open Xbox on mobile and enter that endpoint. The page only asks for your Companion key. Never enter your Microsoft password or Xbox credentials there.

The player uses the MIT-licensed xbox-xcloud-player library at the revision in build.sh. The server does not implement Microsoft sign-in. Set XBOX_SIGNALING_URL only to a private, authorized Xbox Home Streaming gateway you control, not to an Xbox public API URL. Set XBOX_GATEWAY_TOKEN if required. This is an adapter contract, not a bundled gateway. Without it, the server returns 503 and playback is unavailable.

POST JSON routes below are relative to XBOX_SIGNALING_URL. The gateway owns Microsoft sign-in, console authorization, provisioning, wake and teardown. It must restrict every action to the signed-in owner and expire idle sessions.
- consoles {} returns results containing serverId, deviceName and consoleType.
- start {serverId} returns {id} after provisioning.
- sdp and chat {id,offer} return {sdp}.
- ice {id,candidates} returns {candidates} as WebRTC candidate objects.
- keepalive and stop {id} return a JSON acknowledgement.

The phone exchanges media directly through WebRTC. No Xbox credentials are returned to JavaScript. Verify access and routing before testing over mobile data. The current tests cover browser bundling, signaling order and error handling, not Xbox account login.
