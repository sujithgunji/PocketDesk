# PocketDesk v0.3.0 downloads

The v0.3.0 install files are attached to the [GitHub release](https://github.com/sujithgunji/PocketDesk/releases/tag/v0.3.0):

- `PocketDesk-Android-v0.3.0.apk` — Android APK for sideloading.
- `PocketDesk-Windows-x64-v0.3.0.exe` — standalone Windows agent.
- `PocketDesk-Windows-x64-v0.3.0.zip` — portable Windows agent with third-party notices.
- `PocketDesk-THIRD-PARTY-NOTICES-v0.3.0.zip` — license notices for the bundled Windows dependencies and .NET runtime.
- `SHA256SUMS.txt` — checksums for the four downloadable files.

## Install

1. On Windows, run the agent and select **Start PocketDesk agent**. Keep it open; note the temporary six-digit code and the Wi-Fi or Tailscale address it displays.
2. Install the APK on Android and open PocketDesk.
3. Choose Bluetooth, Wi-Fi, or Internet. Wi-Fi requires both devices on the same local network. Internet requires Tailscale running and both devices signed in to the same tailnet.

The APK is development-signed and must be sideloaded. The Windows executable is not code-signed, so Windows may show an unknown-publisher prompt.
