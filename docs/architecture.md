# Architecture

## Responsibilities

### Android companion

- Receive a Reel through Android's share flow or select a local video for the first prototype.
- Decode media on the phone.
- Scale frames to a watch-friendly resolution.
- Convert frames to the pixel format required by the watch renderer.
- Send frames and playback commands over the supported FMC BLE app channel.
- Handle connection state, retries and user-facing errors.

Instagram-specific retrieval is out of scope for the first proof of concept. Avoid depending on private endpoints until the basic local-video pipeline works.

### Watch application

- Start reliably under the target App Loader.
- Display a waiting/connection screen.
- Receive and validate commands and frame data.
- Render frames progressively where the SDK supports it.
- Send button/touch controls back to the phone.
- Keep allocations and per-message processing bounded.

## First technical proof

The first meaningful demo is not video playback. It is:

1. Launch the watch app.
2. Connect the phone using the existing FMC transport.
3. Send one small RGB565 test image.
4. Render it correctly on the watch.
5. Return a simple acknowledgement or button event.

This isolates app packaging, transport, pixel format and rendering before introducing video decoding.

## Performance strategy

BLE throughput is the main unknown. Begin with a small image (for example 96×96 or 128×128) and measure the complete transfer time. Test low frame rates before attempting higher ones. Potential optimizations such as frame differencing or compression should be considered only after the baseline is measured.

## Compatibility

The initial target is the maintainer's CMF Watch 3 Pro setup:

- Firmware `1.0.1.77`
- App Loader `79eedde4`
- Stub `32`

SDK examples and ABI documentation must be checked against this exact target. A feature documented for another CMF watch model must not be assumed to work on WP3 without verification.
