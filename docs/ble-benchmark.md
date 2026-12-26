# BLE benchmark mode

Status: **first Android implementation committed** in `android/`. The current milestone measures phone → watch useful payload goodput over the FMC K app channel. RTT echo, watch → phone, sustained mode and the RGB565 image path remain follow-up work.

## Current implementation

The Android debug app is a small native Kotlin activity. It:

- requests Android 12+ Bluetooth scan/connect permissions;
- connects as a second GATT client to the CMF Watch already paired/connected through Nothing X;
- negotiates MTU 247 and discovers the FMC command and shell characteristics;
- reads the FMC channel secret in memory and opens channel K;
- sends synthetic app messages of 20, 64 and 120 bytes, for 5 seconds per size;
- waits for each FMC acknowledgement before sending the next message;
- reports application payload KiB/s, Mbit/s, message count and bytes accepted.

The current watch app drains its inbox and increments its received-message counter. No benchmark-specific watch response is required for upload goodput because the FMC send acknowledgement is used as the completion signal.

## Running

See [android/README.md](../android/README.md). Keep Nothing X connected, launch ReelWatch on the watch, then connect and run the test in ReelWatch BLE Bench on the phone.

## What the numbers mean

This is **application goodput**, not raw BLE PHY bitrate. It includes encryption/framing, GATT write pacing, FMC request/acknowledgement latency and the watch app's inbox processing. The app payload is counted; transport headers and acknowledgements are not.

Requests are intentionally serialized. FMC replies do not carry a link-level request ID, so concurrent outstanding requests could be mis-associated. Multiple logical sessions would still share the same physical BLE link and are not expected to multiply radio bandwidth.

The FMC app-message envelope is limited to 128 bytes. The benchmark uses at most 120 bytes of user payload so it remains within that limit after the FMC app-slot byte is added.

## Known limitations

- The Android second-GATT-client approach is documented upstream by FMC but has not yet been validated by FMC on a physical watch. Hardware testing is required.
- The current test measures only phone → watch.
- No RTT echo, sustained 10–60 second mode, JSON export, or image START/DATA/DONE benchmark yet.
- A successful host-side send acknowledgement means the watch accepted the app message; it is not proof of a rendered image.
- Emulator measurements must never be presented as physical-watch results.

## Next milestones

1. Validate connection and upload goodput on the physical CMF Watch 3 Pro.
2. Add watch → phone echo/RTT if the app protocol supports a safe reply path.
3. Add a sustained test and exportable report.
4. Add the real RGB565 image-transfer path and separate conversion time from transfer time.
5. Compare sequential FMC sessions only if there is a concrete reason; do not assume parallel channels improve throughput.
