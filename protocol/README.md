# ReelWatch protocol

This directory documents the **ReelWatch application protocol** carried over the watch's host/app communication channel.

## Layering

Keep these concerns separate:

1. **FMC transport:** BLE connection, authentication/session setup, message delivery and the watch app channel. Reuse FMC WireKit / host implementation; do not invent a parallel encryption or pairing scheme.
2. **Frame transport:** for the first still-image proof of concept, reuse the existing FMC bitmap-stream messages unchanged.
3. **ReelWatch controls:** playback and navigation commands will be specified separately after the frame path works.
4. **Video pipeline:** Android-side decoding, scaling and conversion to RGB565.

## First proof of concept: FMC bitmap stream

The FMC SDK's `bitmap-stream` example already implements a phone-to-watch RGB565 receiver. ReelWatch should reuse this format for the initial still-frame test rather than create a competing format.

All messages are at most 128 bytes:

| Message | Bytes |
| --- | --- |
| START | `B5 01` + width (`u16 LE`) + height (`u16 LE`) |
| DATA | `B5 02` + byte offset (`u32 LE`) + RGB565 payload |
| DONE | `B5 03` |

Constraints in the current FMC prototype:
- dimensions are 1..466 in each direction;
- DATA offset is even and payload is non-empty, even-sized;
- maximum DATA payload is 120 bytes (60 RGB565 pixels);
- chunks are rendered progressively into the framebuffer;
- the watch-side receiver uses a 128-byte message buffer, not a full-frame allocation.

This format is a temporary prototype, not a finished video protocol. It has no per-chunk CRC, retransmission, compression, scaling or resume support. Keep the implementation compatible with FMC's current parser for the first experiment; any future extension must be versioned and coordinated with the watch app.

## FMC host channel

The phone-side transport must follow FMC's documented host channel:
- reuse the Kotlin WireKit implementation in FMC Companion;
- use the existing channel-key/session handling;
- reassemble BLE notifications into FMC frames before delivering app messages;
- do not log or persist the pairing secret.

The Android second-GATT-client approach is documented by FMC but is not yet verified by its maintainers on a real watch. It is a hardware validation item, not an assumption.

## Initial milestones

- [ ] Confirm package build/install compatibility for the target WP3 stub and App Loader.
- [ ] Send a small control message from phone to watch.
- [ ] Send one 64×64 RGB565 test frame.
- [ ] Confirm byte order, orientation, clipping and progressive rendering.
- [ ] Measure transfer duration and sustainable update rate.
- [ ] Only then design ReelWatch-specific playback/control messages.

## Design rules

- Treat all received bytes as untrusted input.
- Validate message type, declared length, dimensions and offsets before using them.
- Keep memory bounded; do not allocate based solely on an untrusted length field.
- Keep FMC transport framing separate from ReelWatch message semantics.
- Do not claim continuous video playback until real-watch throughput and power use have been measured.

The long-term ReelWatch control protocol is intentionally **not frozen yet**.
