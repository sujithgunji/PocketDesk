# PocketDesk v0.3.0 · source preview

This source version adds Wi-Fi and Internet connection choices alongside Bluetooth. The Windows agent listens on TCP port 47831 and generates a temporary six-digit access code for network sessions. Internet access uses Tailscale so users can connect across networks without router port forwarding.

The Android workspace has a touchpad/direct-touch toggle, scroll and right-click controls, a bordered full-screen keyboard button, a single text/prompt composer, and app-aware shortcuts for browsers, terminals, files, and assistant apps. The Windows agent reports the foreground app so the phone can update its context controls as the active window changes. Mouse movement updates are coalesced to avoid lag from a backlog of old pointer positions.

## Known limitations

- This source preview has not been released as updated APK/EXE artifacts and has not been tested with a physical Android phone.
- Screen updates are JPEG frames, not a dedicated video stream. Wi-Fi targets a faster update interval than Bluetooth, but speed depends on capture and network performance.
- Internet mode requires Tailscale installed and signed in on both devices.
- Local Wi-Fi traffic is not separately encrypted by PocketDesk. Use a trusted local network. Do not forward the network port from a public router.
- App launcher entries still come from Windows Start menu shortcuts; installed apps without a shortcut may not be listed.
