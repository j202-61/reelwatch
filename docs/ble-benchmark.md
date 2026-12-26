# BLE benchmark mode

Status: **phone-side synthetic upload benchmark implemented; watch-side image receiver source added, not yet built or hardware-validated.** The current Android app measures phone → watch useful payload goodput over the FMC K app channel. RTT echo, watch → phone, sustained mode and the integrated RGB565 image path remain follow-up work.

## Android implementation

The native Kotlin activity:
- requests Android 12+ Bluetooth scan/connect permissions;
- connects as a second GATT client to the CMF Watch already paired/connected through Nothing X;
- negotiates MTU 247 and discovers FMC characteristics;
- opens channel K;
- sends synthetic app messages of 20, 64 and 120 bytes, for 5 seconds per size;
- waits for each FMC acknowledgement before sending the next message;
- reports application payload KiB/s, Mbit/s, message count and bytes accepted.

This measures host-side accepted application payload. It does not prove that the watch app parsed or rendered the data.

## Watch receiver source

`watch/` now contains a Rust receiver based on FMC's public `bitmap-stream` example:
- receives and drains FMC `MESSAGE` inbox events;
- parses the temporary `B5 01 / B5 02 / B5 03` RGB565 stream;
- draws chunks progressively with `Api::pixels`, without allocating a full image buffer;
- handles pause/resume by discarding an interrupted frame.

The crate must be copied into the FMC SDK workspace as described in [watch/README.md](../watch/README.md). It has **not yet been compiled or run**.

## Protocol and limits

- FMC app messages are at most 128 bytes.
- RGB565 stream: START = `B5 01` + width/height u16 LE; DATA = `B5 02` + byte offset u32 LE + pixel bytes; DONE = `B5 03`.
- DATA carries at most 120 image bytes (60 RGB565 pixels).
- Requests remain serialized; FMC has no link-level request IDs.
- The current Android benchmark uses synthetic payloads and does not yet send this image protocol.

## Known limitations

- Android second-GATT-client behavior remains unvalidated on the physical CMF Watch 3 Pro.
- Exact package compatibility with the reported App Loader `79eedde4` and Stub `32` has not been verified.
- No RTT echo, watch → phone benchmark, sustained mode, JSON export, video decoder, audio or playback controls.
- A host-side FMC acknowledgement means the message was accepted by the channel, not that the watch displayed a frame.
- No physical-watch measurements are claimed.

## Next milestones

1. Build the watch crate against a pinned FMC SDK checkout and run its host protocol tests / emulator test.
2. Confirm WP3 package compatibility before any physical install.
3. Connect the Android app to the image START/DATA/DONE sender.
4. Measure frame transfer latency on the physical watch before attempting playback.
