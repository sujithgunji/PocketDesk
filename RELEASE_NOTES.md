# PocketDesk v0.2.0

This prototype release adds a faster Bluetooth screen feed, touch-and-drag mouse control, right-click and scrolling, a Windows Start menu app launcher, and a full-screen keyboard panel with Text and Prompt modes.

## Downloads

- `PocketDesk-Android-v0.2.0.apk` — development-signed Android APK.
- `PocketDesk-Windows-x64-v0.2.0.exe` — standalone Windows x64 agent; no separate .NET installation is needed.
- `PocketDesk-THIRD-PARTY-NOTICES.zip` — license texts and notices for bundled dependencies and the .NET runtime.

## Known limitations

- Nearby-only Bluetooth Classic connection; no cloud or internet relay.
- Screen is sent as JPEG frames, up to about 8 fps depending on the Bluetooth link, not as a dedicated video codec.
- Only the primary display is shown. App launching uses Start menu shortcuts.
- Built successfully, but not yet tested with a physical Android phone.
