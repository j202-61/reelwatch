# Android companion spike

The Android app will be a small ReelWatch-specific shell around FMC's existing Kotlin transport, not a fresh BLE implementation.

## Upstream transport to reuse

Source: [fmctools/companion](https://github.com/fmctools/companion)

- `BleLink.kt`: Android GATT connection, characteristic discovery, notifications and serialized GATT operations.
- `wire/Frame.kt`: FMC frame encoding/decoding, CRC32, AES-CBC and notification reassembly.
- Remaining `wire/` classes: channel/session protocol and app-channel messages.
- Shared vectors: `ios/WireKit/Tests/WireKitTests/vectors.json`.

The transport should be extracted with minimal changes and its upstream test vectors retained. Do not copy only `Frame.kt`: it depends on the other WireKit classes.

## First app scope

1. Request Android Bluetooth permissions.
2. Connect to the bonded CMF Watch 3 Pro already paired through Nothing X.
3. Establish FMC channel K using the upstream implementation.
4. Send one known control message to the running ReelWatch watch app.
5. Decode a local video or Android Share input with Android MediaCodec.
6. Scale one frame to a small RGB565 bitmap and send it using the FMC bitmap-stream format.

## Important caveat

FMC's own Android implementation describes the second GATT client on the Nothing X link as untested on a real watch. The first hardware milestone is therefore connection and one control message, not video playback.

Do not store or log the channel key. Do not perform firmware or loader updates from this app.
