# PocketDesk

**Use a nearby Android phone as a remote screen, mouse, and keyboard for a Windows laptop over Bluetooth.** PocketDesk is for people who want to sit away from the laptop and still view its desktop, open apps such as Codex or Claude, and work in them from the phone.

PocketDesk is an early prototype. Version **0.2.0** builds on Android and Windows, but has not yet been checked with a physical phone.

## What you get

- A live desktop view sent as compressed screen frames, targeting up to about 8 frames per second. The actual rate depends on the Bluetooth hardware and connection.
- Mouse control from the screen view: tap to click, drag to hold and move, plus right-click and scroll mode.
- A launcher for shortcuts in the laptop's Windows Start menu.
- A full-screen view with an on-screen keyboard panel, text and prompt modes, and quick keys for Escape, Tab, Enter, and Backspace.
- A laptop-side approval dialog before a phone prompt is typed into the previously focused app and submitted with Enter.

## How it works

The Android app connects directly to the Windows agent over a paired Bluetooth Classic RFCOMM link. The Windows agent captures the laptop's primary display and sends compressed JPEG frames; the phone sends mouse, keyboard, and app-launch actions back over the same link.

There is no cloud account, relay server, or access from outside Bluetooth range. The Windows agent must be open and the laptop must stay awake. This prototype sends screen frames rather than a dedicated video codec, so the view can still look choppy on a slower Bluetooth link. A future smooth-video version would use Wi-Fi for the screen stream while keeping Bluetooth for pairing and control.

## Downloads

Download the matching file from the **Assets** section of the [PocketDesk v0.2.0 GitHub Release](https://github.com/SpiderMan-22/PocketDesk/releases/tag/v0.2.0):

| Device | Download | What it is |
| --- | --- | --- |
| Android phone | `PocketDesk-Android-v0.2.0.apk` | Sideloadable prototype APK. It is signed with a development key, not distributed through Google Play. |
| Windows 64-bit laptop (recommended) | `PocketDesk-Windows-x64-v0.2.0.zip` | Contains the standalone agent and its license notices. Extract it, then open the `.exe`. |
| Windows 64-bit laptop (direct) | `PocketDesk-Windows-x64-v0.2.0.exe` | Standalone agent executable with the .NET runtime included. No separate .NET installation is needed. |
| Windows notices | `PocketDesk-THIRD-PARTY-NOTICES.zip` | License notices for libraries bundled in the standalone Windows executable. |

The Windows app is portable; it does not create a service or install itself into Program Files. The executable is not code-signed, so Windows may show an unknown-publisher notice. Android may ask you to allow your browser or file manager to install the APK; only grant that permission for a file you trust.

## Install and connect

1. Pair the Android phone and laptop in their Bluetooth settings.
2. On Windows, extract `PocketDesk-Windows-x64-v0.2.0.zip` (or open the standalone `.exe`) and click **Start Bluetooth agent**. Keep it open while using PocketDesk.
3. On Android, open `PocketDesk-Android-v0.2.0.apk` and complete the install. Grant the app its **Nearby devices** permission when requested.
4. Open PocketDesk on the phone, choose the paired laptop, and wait for the desktop view.
5. Tap or drag on the desktop view to control the mouse. Use **Apps** to open an app, **Scroll** to change a swipe into scrolling, **Right click** for the context menu, or **Full screen** to expand the view.
6. In full screen, tap the keyboard button to open the keyboard panel. Choose **Text** to type into the active laptop app or **Prompt** to send a prompt. The laptop asks for approval before a prompt is submitted.

For prompts, focus the intended app on the laptop before approving. Regular mouse and text actions go to the laptop's active desktop and do not show a separate confirmation dialog.

## Requirements

- **Phone:** Android 8.0 (API 26) or newer, with Bluetooth Classic.
- **Laptop:** Windows 10/11, 64-bit, with Bluetooth Classic.
- Both devices must be paired and within Bluetooth range.
- Android 12 and later require the Nearby devices permission for Bluetooth connections.

## Limits and safety

- PocketDesk is nearby-only. It does not provide remote access over the internet or through a cloud service.
- Screen speed varies with the Bluetooth link; the 8 fps target is not guaranteed.
- Only the laptop's primary display is shown.
- The app launcher lists Windows Start menu shortcuts (up to 100 entries). Apps without a Start menu shortcut will not appear.
- While the Windows agent is running, a paired phone can view and control the desktop. Close the agent when you are done and pair only devices you trust.
- Each prompt requires approval on the laptop. Mouse clicks, scrolling, shortcuts, and text entry from the phone act directly on the active desktop.

## Build from source

### Android

Open `android/` in Android Studio, or run this command from the `android/` folder:

```powershell
.\gradlew.bat assembleDebug
```

The APK is created at `android/app/build/outputs/apk/debug/app-debug.apk`.

### Windows agent

Install the .NET 10 SDK, then run from the project folder:

```powershell
dotnet publish .\windows-agent\PocketDesk.Host.csproj `
  -c Release -r win-x64 --self-contained true `
  -p:PublishSingleFile=true `
  -p:IncludeNativeLibrariesForSelfExtract=true `
  -p:EnableCompressionInSingleFile=true `
  -o .\release-assets\windows
```

The standalone executable is written to `release-assets/windows/`.

## Project layout

```text
android/              Android phone app source
windows-agent/        Windows desktop agent source
third-party-licenses/ Third-party license texts and notices
release-assets/       Locally built APK and standalone Windows executable
```

The Windows agent uses 32feet.NET for Bluetooth Classic and includes its transitive packages and the .NET runtime in the standalone release. See `THIRD-PARTY-NOTICES.md` and `third-party-licenses/` for their notices.

**Project license:** No reuse license has been chosen for PocketDesk itself yet. The third-party notices apply only to the bundled dependencies.
