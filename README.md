# ReelWatch

A lightweight Instagram Reels viewer for the **CMF Watch 3 Pro**.

ReelWatch is a companion project: the Android phone handles content acquisition, video decoding and frame preparation; the watch focuses on displaying frames and sending simple playback controls.

> **Status: early development / proof of concept.** No working watch app or Android companion is shipped yet. The FMC source audit is documented in [docs/fmc-integration-audit.md](docs/fmc-integration-audit.md). WP3-specific code exists, but the complete app build/install path and Android second-GATT-client behavior still need validation against the installed watch.

## Target hardware

- Watch: CMF Watch 3 Pro
- Firmware: `1.0.1.77`
- App Loader reported by the project maintainer: `79eedde4`
- Stub reported by the project maintainer: `32`
- Phone: CMF Phone 1, Android 16

These are the maintainer's target versions, not a claim of broad device compatibility.

## Architecture

```text
Instagram Reel URL / Android share / local video
                    |
                    v
          Android companion app
       content input + video decoding
          scaling + RGB565 frames
                    |
             FMC BLE app channel
                    |
                    v
             Watch app (Rust)
       frame rendering + user controls
```

The phone is responsible for expensive work. The watch should avoid buffering a complete video or image when progressive rendering is possible.

## Development roadmap

- [ ] **v0.1 — Watch proof of concept:** launchable app, basic screen and connection state.
- [ ] **v0.2 — Frame transport:** receive and render a still RGB565 frame using the FMC bitmap-stream reference.
- [ ] **v0.3 — Android companion:** reuse FMC WireKit and validate the second GATT client on real WP3 hardware.
- [ ] **v0.4 — Reel navigation:** accept a shared Reel or local video and support next/previous.
- [ ] **v0.5 — Playback experiments:** measure achievable frame rate, latency and power use.

## Important constraints

- The FMC bitmap-stream prototype uses 128-byte messages, with up to 120 image bytes per DATA message. It is suitable for a still-frame proof of concept, not assumed to be a 24/30 fps video transport.
- Start with a low-resolution still image and measure real-watch transfer time before attempting playback.
- Instagram content acquisition is not implemented. The first end-to-end demo should use Android Share input or a local video file.
- Do not install firmware, a loader or an app on the physical watch without explicit owner approval.

## Repository layout

- `watch/` — Rust watch application.
- `android/` — Android companion application.
- `protocol/` — application-level message protocol.
- `docs/` — architecture notes and development records.

## License

No license has been selected yet. Until one is added, all rights are reserved by default.
