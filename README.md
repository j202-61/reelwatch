# ReelWatch

A lightweight Instagram Reels viewer for the **CMF Watch 3 Pro**.

ReelWatch is a companion project: the Android phone handles content acquisition, video decoding and frame preparation; the watch focuses on displaying frames and sending simple playback controls.

> **Status: early development / proof of concept.** No working watch app or Android companion is shipped yet. Hardware and transport assumptions must be validated against the installed firmware and App Loader before promising smooth video playback.

## Target hardware

- Watch: CMF Watch 3 Pro
- Tested firmware target: `1.0.1.77`
- App Loader reported by the project maintainer: `79eedde4`
- Stub reported by the project maintainer: `32`
- Phone target: Android 16 (CMF Phone 1)

These are the maintainer's current target versions, not a claim of broad device compatibility.

## Architecture

```text
Instagram Reel URL / Android share / local video
                    |
                    v
          Android companion app
       content input + video decoding
          scaling + RGB565 frames
                    |
             BLE app channel
                    |
                    v
             Watch app (Rust)
       frame rendering + user controls
```

The phone is responsible for expensive work. The watch should avoid buffering a complete video or image when progressive rendering is possible.

## Development roadmap

- [ ] **v0.1 — Watch proof of concept:** launchable app, basic screen and connection state.
- [ ] **v0.2 — Frame transport:** receive and render a still RGB565 frame.
- [ ] **v0.3 — Android companion:** establish the phone-to-watch data path.
- [ ] **v0.4 — Reel navigation:** accept a shared Reel or local video and support next/previous.
- [ ] **v0.5 — Playback experiments:** measure achievable frame rate, latency and power use.

## Important constraints

- BLE bandwidth and per-message overhead may make conventional 24/30 fps video unrealistic. Measure before choosing a playback target.
- Start with a low-resolution still image and a deliberately low frame rate.
- Instagram content acquisition is not implemented. The first end-to-end demo should use Android Share input or a local video file.
- The project must validate the exact FMC SDK, WP3 stub and App Loader compatibility before relying on undocumented behavior.

## Repository layout

- `watch/` — Rust watch application.
- `android/` — Android companion application.
- `protocol/` — application-level message protocol.
- `docs/` — architecture notes and development records.

## License

No license has been selected yet. Until one is added, all rights are reserved by default.
