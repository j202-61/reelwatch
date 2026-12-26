# FMC integration audit

Audit date: 2026-12-26

This document records what the public FMC sources establish, and what still needs validation on the target CMF Watch 3 Pro.

## Target

- Watch: CMF Watch 3 Pro
- Stock firmware: `1.0.1.77`
- Installed App Loader reported by the maintainer: `79eedde4`
- Installed stub reported by the maintainer: `32`
- Phone: CMF Phone 1, Android 16

These installed versions are project inputs, not independently queried from the watch.

## Source repositories

- [cmf-watch-sdk](https://github.com/fmctools/cmf-watch-sdk)
- [companion](https://github.com/fmctools/companion)
- [cmf-watch-utils](https://github.com/arnav-kr/cmf-watch-utils)

The SDK source inspected during this audit includes:
- `sdk/examples/bitmap-stream/src/main.rs`
- `sdk/examples/bitmap-stream/src/protocol.rs`
- `sdk/cmf-wp2-app/src/lib.rs`
- `docs/bitmap-assets.md`
- `docs/abi-1.4.md`
- `docs/app-guide.md`
- `docs/ota.md`

The companion source inspected includes:
- `android/app/src/main/java/tools/fmc/companion/BleLink.kt`
- `android/app/src/main/java/tools/fmc/companion/wire/Frame.kt`
- the Kotlin WireKit transport under `android/app/src/main/java/tools/fmc/companion/wire/`

## What we can reuse

### Watch-side app API

FMC's Rust app API provides:
- `Api::event` for input and lifecycle events;
- `Api::send` / `Api::recv` for the host app channel;
- `Api::pixels` for RGB565 framebuffer writes;
- `Api::show` to flush the display.

The existing `bitmap-stream` example is a useful receiver reference. It parses image messages and writes each chunk directly to the framebuffer; it does not allocate a full image buffer.

### Existing image-stream format

The current FMC prototype uses messages no larger than 128 bytes:

| Message | Payload |
| --- | --- |
| START | `B5 01` + width (u16 LE) + height (u16 LE) |
| DATA | `B5 02` + byte offset (u32 LE) + RGB565 bytes |
| DONE | `B5 03` |

DATA carries at most 120 image bytes (60 RGB565 pixels). The receiver validates dimensions, alignment and bounds, then renders progressively.

This is explicitly a temporary prototype format: it has no per-chunk CRC, retransmission, compression, scaling or resume support. ReelWatch should initially reuse it for a still-frame transport spike rather than invent a competing format.

### Phone-side BLE transport

FMC Companion already contains a Kotlin port of WireKit:
- GATT connection and characteristic discovery in `BleLink.kt`;
- frame encoding, AES-CBC sealing, CRC32 and notification reassembly in `wire/Frame.kt`;
- shared protocol test vectors with the iOS implementation.

The host-channel documentation describes using the pairing secret as channel key K, allowing a second GATT client to coexist with Nothing X. It also explicitly says the Android second-GATT-client approach is not yet verified on a real watch. The ABI 1.4 documentation describes its proof as emulator-only.

ReelWatch must reuse this implementation or a minimal extracted module; it must not independently reimplement FMC framing or key handling.

## Watch 3 Pro compatibility status

There is meaningful WP3-specific work in the FMC sources:
- the Watch 3 Pro stock firmware target is `1.0.1.77`;
- the companion's firmware code recognizes the Watch 3 Pro model and its `0x90A9` DATA opcode;
- the app guide documents Watch 3 Pro app-menu behavior on newer stubs;
- the SDK contains a WP3 stub tree.

However, the public SDK README and app guide still primarily describe the Watch Pro 2 app target. The SDK's `fw-ota-wp3` target is documented as a watch-face guard only, not a complete loader/app firmware image. The companion README also describes its app primarily as a Watch Pro 2 companion, and says Android's second GATT client has not been tested on real hardware.

Therefore, the presence of WP3-specific source code is not sufficient proof that the current SDK build/package/install path supports the user's exact installed combination (`79eedde4` + stub `32`). This needs a source-level compatibility check and then a controlled hardware test.

## Throughput implications

The FMC bitmap prototype documents:
- 64×64: 35 messages;
- 96×96: 154 messages;
- 128×128: 274 messages;
- 466×466: 3,621 messages.

At the documented default pacing of 10 ms plus a BLE round trip per message, 64×64 is roughly a one-second transfer and 128×128 is already a demo-scale transfer. This is not a 24/30 fps video transport.

The first performance target should be a reliable still frame, followed by measurements at 64×64 and 96×96. Only then should we test frame pacing, changed-region updates or a more efficient encoding.

## Watch app implementation update

The ReelWatch repository now contains a watch-side Rust crate template under `watch/`:
- `watch/Cargo.toml` matches the FMC SDK example-crate layout;
- `watch/src/protocol.rs` parses the temporary `B5 01 / B5 02 / B5 03` stream and splits chunks into framebuffer row spans;
- `watch/src/main.rs` drains FMC `MESSAGE` events and progressively draws RGB565 chunks with `Api::pixels`, without a full-frame allocation;
- `watch/README.md` documents copying the crate into `sdk/examples/reelwatch` and building with `scripts/build-app`.

This is source implementation only. It has not yet been compiled against an FMC SDK checkout, run in the emulator, or installed on the physical watch. The Android app still sends synthetic benchmark messages rather than the image protocol.

## Next implementation steps

1. Pin a specific FMC SDK commit and build the watch crate in that SDK workspace; run protocol tests and emulator validation.
2. Verify WP3 package header/model selection and compatibility with the installed loader/stub before any physical installation.
3. Connect the Android app to the image START/DATA/DONE sender.
4. Build an Android debug companion that accepts a local video or Android Share input and sends one decoded frame.
5. Measure real-watch latency and reliability before attempting playback.

No firmware update, loader installation or app installation should be performed on the physical watch without the owner's explicit approval.
