# BLE benchmark mode

Status: product/engineering specification. The Android companion app does not exist yet; this document defines the first diagnostic screen before implementation.

## Goal

Measure the real phone-to-watch application-channel performance on the user's CMF Watch 3 Pro, independently from video decoding. Results must come from the physical watch, not emulator estimates.

## Screen

Add a **Diagnostics → BLE benchmark** screen to the Android companion.

Show connection state and watch/app identity, then provide:
- **Quick test** (default): short upload, download/echo, and RTT measurements.
- **Sustained test**: configurable 10–60 second transfer to expose stalls and throughput degradation.
- **Image test**: send a deterministic RGB565 test pattern through the actual bitmap-stream path and measure time to completion.

Display live elapsed time, bytes/messages transferred, progress, current throughput, and a Stop control. At completion show:
- phone → watch useful payload throughput (KiB/s)
- watch → phone useful payload throughput (KiB/s), where supported
- median, p95 and maximum RTT
- message count, payload size, failures/timeouts and reconnects
- image dimensions, byte count and end-to-end transfer time for image test
- test duration and protocol/session configuration

Allow copying/exporting a plain-text or JSON report, with timestamp, app version, watch firmware, loader/stub versions when available, and test parameters. Never include pairing secrets, channel keys, or personal content.

## Test design

### 1. Upload goodput

Send deterministic, non-sensitive payloads from Android to the watch app. Use sequence numbers and a bounded test buffer; the watch counts received bytes/messages and reports periodic progress plus a final summary. Measure useful application payload, not BLE PHY bitrate.

The current FMC app-message envelope is limited to 128 bytes. With the bitmap DATA header, the current RGB565 stream carries at most 120 image bytes (60 pixels) per DATA message. Keep this as the baseline, but make payload size a protocol capability rather than a hard-coded assumption if a future transport supports larger frames.

### 2. Round-trip latency

Send a small numbered ping and have the watch app echo it. Record per-sample RTT using a monotonic clock. Report median and p95, not only an average. Serialize requests: FMC replies do not carry a link-level request ID, so concurrent outstanding requests can be mis-associated.

### 3. Download direction

Measure watch → Android separately only if the watch app can generate and send a controlled payload using a supported FMC path. If not implemented, mark it **unsupported**, not zero.

### 4. Sustained transfer

Run a bounded 10–60 second upload, with progress reports at intervals. Detect stalls and timeouts. Stop cleanly on user request, disconnect, or app backgrounding. Do not run indefinitely or flood the watch inbox.

### 5. Real image path

Generate a fixed test pattern on Android, convert it to RGB565, then send it using START / DATA / DONE. Record transfer time separately from image conversion time. Confirm DONE/display acknowledgement if the protocol exposes one; otherwise label the result as host-side send completion rather than confirmed display completion.

## Session/channel experiments

Offer a controlled comparison between:
- one FMC session;
- multiple logical sessions, tested sequentially;
- any future supported transport mode.

Do not claim multiple sessions create parallel BLE bandwidth. They share the same physical BLE link. Keep requests serialized unless the protocol provides correlation IDs and the receiver implementation proves safe concurrency.

## Reliability and safety

- Run only while the user is on the diagnostics screen and the watch is connected.
- Use synthetic payloads; never upload Reels, photos, or other personal media for benchmarking.
- Bound bytes, duration, queue depth and retries.
- Stop on disconnect and clean up the temporary benchmark state.
- Keep diagnostic logging opt-in and redact keys/secrets.
- Clearly label emulator results separately from hardware results.

## First implementation milestone

Implement Quick test with upload goodput and RTT echo over the existing FMC channel, plus a report screen. Add sustained and image tests after the basic protocol is validated on the actual Watch 3 Pro.