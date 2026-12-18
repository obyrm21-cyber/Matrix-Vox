# MATRIX VOX

**Hear. Connect. Anywhere.**

Independent Android audio-only WebRTC prototype. This project is separate from the MATRIX camera application and does not modify or share its code or configuration.

## Alpha scope
- Audio only: microphone and WebRTC audio track. No camera permission or camera APIs.
- Room-code pairing.
- WebRTC peer-to-peer audio with STUN discovery.
- MQTT/TLS signaling through the public EMQX broker for the initial prototype.
- Microphone mute control.
- Hardware echo cancellation and noise suppression when supported by the device.

## Important limitations
This is an early test build, not a production-secure calling service. The public MQTT broker is used for signaling, not as a private relay. Treat room codes as temporary pairing secrets. STUN-only connectivity will not work on every carrier/NAT. Authenticated TURN fallback will be added through a separate configuration path after the new Metered account is ready. Never commit TURN passwords, API keys, or other secrets to this public repository.

## Build
GitHub Actions builds a debug APK on pushes to the main branch and on manual workflow dispatch. Download the artifact named matrix-vox-debug-apk from the workflow run.

- Application ID: com.obyrm21.matrixvox
- Version: 1.0.0
- Minimum Android: 9 (API 28)
