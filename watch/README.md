# Watch app spike

This directory contains the ReelWatch watch-side proof of concept.

The source is written against FMC's `cmf-wp2-app` API and follows the structure of the SDK's `hello` and `bitmap-stream` examples. It is not a standalone Cargo workspace: the upstream SDK uses a nested workspace and build scripts to produce the installable app package.

## Build integration

1. Clone [fmctools/cmf-watch-sdk](https://github.com/fmctools/cmf-watch-sdk).
2. Add a `reelwatch` example crate under `sdk/examples/reelwatch` in that checkout, with a Cargo manifest matching a minimal FMC example.
3. Copy `watch/src/main.rs` into that crate.
4. Add `examples/reelwatch` to `sdk/Cargo.toml` workspace members.
5. Build with the SDK's `scripts/build-app reelwatch 1`.

Do not install the resulting package on the physical watch until WP3 package compatibility has been verified for the installed loader and stub. No firmware or loader update is part of this spike.

## Current behavior

- Shows a ReelWatch waiting screen.
- Receives FMC host-channel messages.
- Drains the full message queue when notified.
- Tracks received message count without interpreting untrusted payloads.
- Exits cleanly on the watch button.

Next: replace the generic message counter with the FMC bitmap-stream receiver after validating the target build path.
