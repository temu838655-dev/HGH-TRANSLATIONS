# Xbox WebRTC
Build with bash app/xbox/build.sh (Node.js, npm, Git) or extract the HGH-Xbox-WebRTC artifact into app/xbox/build/. Serve the Companion through your private HTTPS endpoint. Open Xbox on mobile and enter that endpoint. The page only asks for your Companion key. Never enter your Microsoft password or Xbox credentials there.

The player uses the MIT-licensed xbox-xcloud-player library at the revision in build.sh. The server does not implement Microsoft sign-in. Set XBOX_SIGNALING_URL only to a private, authorized Xbox Home Streaming gateway you control, not to an Xbox public API URL. Set XBOX_GATEWAY_TOKEN if required. This is an adapter contract, not a bundled gateway. If neither this nor the integrated option below is configured, the server returns 503.

POST JSON routes below are relative to XBOX_SIGNALING_URL. The gateway owns Microsoft sign-in, console authorization, provisioning, wake and teardown. It must restrict every action to the signed-in owner and expire idle sessions.
- consoles {} returns results containing serverId, deviceName and consoleType.
- start {serverId} returns {id} after provisioning.
- sdp and chat {id,offer} return {sdp}.
- ice {id,candidates} returns {candidates} as WebRTC candidate objects.
- keepalive and stop {id} return a JSON acknowledgement.

The phone exchanges media directly through WebRTC. No Xbox credentials are returned to JavaScript. Verify access and routing before testing over mobile data. The current tests cover browser bundling, signaling order and error handling, not Xbox account login.

## Integrated xHome signaling option

Instead of deploying a separate adapter, leave XBOX_SIGNALING_URL unset and configure XHOME_BASE_URL (HTTPS only) and XHOME_ACCESS_TOKEN on a private single-worker Companion. These must come from an authorized, compatible xHome service. Use its documented credential issuance and renewal process. No browser credentials or Microsoft password are accepted here. A console IP and an ordinary Microsoft sign-in are not service credentials. If you don't operate such a service, use the phone's **Mở Xbox Remote Play** action in the system browser.

The adapter implements the v6 home server list, v5 home provisioning and state checks, SDP/chat, ICE, keepalive and DELETE teardown. Only a listed server can be selected. An opaque local reference is returned to the mobile client. Inactive allocations are retired after roughly two minutes. The provider should also enforce idle expiry. Only one active console per Companion is supported. Tests use a simulated provider and do not certify compatibility with live Xbox accounts.

## Microsoft device sign-in

Use a Microsoft app registration you own, configured for personal Microsoft accounts, public client flows, and the Xbox permissions granted to your application. Set the public Application (client) ID as the GitHub Actions repository variable XBOX_CLIENT_ID, then rebuild. For local builds use the XBOX_CLIENT_ID environment variable with Gradle and the XBOX_CLIENT_ID build setting with Xcode. Do not put a client secret or delegated token in either setting.

The native code requests a device code from Microsoft's consumers v2 endpoint, polls at the provider interval, and offers local logout. Microsoft may require additional approval for the requested Xbox scope. The refresh grant is protected by Android Keystore or iOS Keychain. Local logout does not sign out of the web browser or revoke the Microsoft account's provider-side grant.

The native sign-in currently checks and renews a Microsoft grant only. It does not issue an xHome service credential or sign the player into the separate browser. The service endpoint and streaming permission are still needed for in-app WebRTC. Never use another application's client ID or copy sign-in tokens from other clients.
