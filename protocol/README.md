# ReelWatch protocol

This directory documents the **ReelWatch application protocol** carried over the watch's host/app communication channel.

## Layering

Keep these concerns separate:

1. **FMC transport:** BLE connection, authentication/session setup, message delivery and the watch app channel. Reuse the supported FMC implementation where possible; do not invent a parallel encryption or pairing scheme.
2. **ReelWatch messages:** commands and frame-transfer semantics defined by this project.
3. **Video pipeline:** Android-side decoding, scaling and conversion to the pixel format expected by the watch renderer.

## Existing SDK capability to validate

The FMC SDK documentation describes a progressive bitmap-streaming mechanism using RGB565 pixels and START / DATA / DONE packet types. It is a useful candidate for the first still-frame experiment, but it must be tested with the exact CMF Watch 3 Pro firmware, stub and App Loader combination targeted by ReelWatch.

Do not assume that the documented prototype throughput is sufficient for continuous video.

## Initial milestones

- [ ] Confirm the exact transport API and message-size limit for the target WP3 stub.
- [ ] Send a small control message from phone to watch.
- [ ] Send one low-resolution RGB565 test frame.
- [ ] Confirm byte order, orientation, clipping and progressive rendering.
- [ ] Measure transfer duration and sustainable update rate.
- [ ] Only then specify a versioned playback protocol.

## Design rules

- Treat all received bytes as untrusted input.
- Validate message type, declared length, dimensions and offsets before using them.
- Keep memory bounded; do not allocate based solely on an untrusted length field.
- Define explicit protocol versions and reject unsupported versions safely.
- Keep transport framing separate from ReelWatch message semantics.

The wire format is intentionally **not frozen yet**. It will be specified after the target SDK and sample implementation have been inspected and exercised.
