# PocketDesk

**Use an Android phone as a screen, mouse, and keyboard for a Windows laptop.** Choose Bluetooth nearby, Wi-Fi on the same network, or Internet access through a private Tailscale network.

PocketDesk is an early prototype for opening desktop apps and working in them from a phone. It can launch Start menu apps, follow the active laptop app with a small set of relevant controls, and send text or prompts. A prompt asks for approval on the laptop before it is submitted.

## Choose a connection

| Mode | Works when | What to enter on Android |
| --- | --- | --- |
| **Bluetooth** | The phone is near the laptop | Pair both devices in their Bluetooth settings, then choose the laptop in PocketDesk. |
| **Wi-Fi** | Both devices are on the same local network | Enter the laptop’s Wi-Fi IPv4 address and the six-digit code shown by the Windows agent. |
| **Internet** | The phone and laptop are on different networks | Install Tailscale on both, sign in to the same tailnet, then enter the laptop’s Tailscale IPv4 address and the six-digit code. |

The Internet mode uses Tailscale to provide private connectivity between the devices. It does not require router port forwarding. Tailscale encrypts traffic between tailnet devices and can relay the encrypted connection if a direct peer connection is unavailable. See [Tailscale’s connection guide](https://tailscale.com/docs/how-to/connect-to-devices) and [connection types](https://tailscale.com/docs/reference/connection-types).

## What PocketDesk does

- Shows the laptop’s primary display as compressed screen frames.
- Offers relative touchpad controls, direct touch, tap-to-click, double-tap-and-drag, two-finger right-click, and a side scroll rail.
- Includes a restrained graphite-and-lavender dark palette and warm ivory-and-brass light palette, plus a custom Android launcher icon.
- Provides a full-screen desktop view with a bordered on-screen keyboard panel and compact controls.
- Lists up to 100 Windows Start menu shortcuts so you can launch installed apps from your phone.
- Changes its quick controls for common app types, including browsers, terminals, files, chat apps, VS Code, and assistant apps such as ChatGPT, Claude, Perplexity, Codex, Copilot, and Gemini. It follows the active laptop window; an app also needs a Start menu shortcut to appear in the launcher.
- Lets you type text into the active app or send a prompt for laptop-side approval.

Wi-Fi and Internet links use the same Windows agent and control protocol. Wi-Fi uses TCP port **47831** and needs a six-digit access code generated when the agent starts. After five failed code attempts, the agent locks network sign-in for one minute. Bluetooth still uses the paired Bluetooth Classic connection.

The screen is still sent as JPEG frames rather than a video codec. Wi-Fi can update faster than Bluetooth, but actual smoothness depends on the laptop, phone, and network. Bluetooth and network operation have not yet been checked on a range of physical phones.

## Install and connect

### Windows laptop

1. Start the PocketDesk Windows host. It opens a visible, always-on-top panel near the top of the screen, starts its Bluetooth and network listeners, and shows a temporary access code plus the laptop’s active addresses.
2. Pair Bluetooth devices in Windows and Android settings once. The laptop asks before allowing a new Bluetooth phone to control it. Network connections need the six-digit code and laptop approval.
3. Minimize or close the host window to keep it in the system tray. Open the tray menu to show the window, pause or resume the agent, or quit.
4. **Start PocketDesk with Windows** is off by default. Turn it on in the host window to open the floating panel and start listening after you sign in; turn it off there to remove the startup entry.
5. If Windows Firewall asks, allow PocketDesk on the trusted network you plan to use.
6. When approving a phone, choose to remember it for future access; the host then enables **Allow saved phones without code**. New phones still require the code and a laptop approval. Turn this setting off at any time to require the code again.

### Android phone

1. Install and open PocketDesk.
2. Choose **Bluetooth**, **Wi-Fi**, or **Internet**.
3. For Bluetooth, pair the phone and laptop in Android and Windows settings, then choose the laptop.
4. For Wi-Fi, enter a laptop Wi-Fi address from the Windows agent and its access code the first time. After the laptop approves and remembers this phone, use its saved reconnect tile; PocketDesk discovers its local address and reconnects without asking for either value.
5. For Internet, start Tailscale on both devices, sign them into the same tailnet, and enter the laptop’s Tailscale address and access code the first time. A remembered connection can reuse its saved Tailscale address.
6. Tap the desktop to click. Touchpad mode moves the pointer relative to your finger; swipe to move, and double-tap then drag to keep a click held while moving. Two fingers send a right-click. Choose **Direct** when you want the pointer to follow the exact point touched on the desktop.
7. Use the app controls for common actions. Open **More** in full-screen mode for app-specific shortcuts. The on-screen keyboard opens in a bordered panel.

## Security and limits

- A running Windows host lets a connected phone view the screen and send mouse, keyboard, and app-launch actions. Use **Pause agent** or **Quit PocketDesk** in the tray menu to stop access.
- A new network phone needs the temporary six-digit code and laptop approval. Choosing to remember an explicitly approved phone enables **Allow saved phones without code**. Its device-specific token is stored on the phone and checked by the laptop. Phones from older PocketDesk versions must complete this approval once to enable quick reconnect. New Bluetooth devices require operating-system pairing and laptop approval. Turning off saved-phone access disables quick reconnects.
- The Windows agent only accepts network peers from private local subnets and Tailscale address ranges, then checks the code.
- Tailscale provides the encrypted Internet path. On a local Wi-Fi network, PocketDesk does not add a separate TLS layer; use a trusted network.
- Internet mode is for a private Tailscale tailnet. Do not expose port 47831 through public router port forwarding.
- Prompts require approval on the laptop. Mouse actions, keyboard shortcuts, and ordinary text entry act directly on the active desktop.
- Only the primary display is shown. App launcher discovery uses Windows Start menu shortcuts.
- The phone and laptop must stay awake and connected for a session.

## Downloads

Download the updated Android app and Windows host from the [PocketDesk v0.5.1 GitHub Release](https://github.com/sujithgunji/PocketDesk/releases/tag/v0.5.1):

| Device | Download | What it is |
| --- | --- | --- |
| Android phone | [PocketDesk-Android-v0.5.1.apk](https://github.com/sujithgunji/PocketDesk/releases/download/v0.5.1/PocketDesk-Android-v0.5.1.apk) | Development-signed APK with glass tiles, icon-only theme selection, side scrolling, and a compact prompt editor. |
| Windows 64-bit laptop (recommended) | [PocketDesk-Windows-x64-v0.5.1.zip](https://github.com/sujithgunji/PocketDesk/releases/download/v0.5.1/PocketDesk-Windows-x64-v0.5.1.zip) | Portable self-contained host and notices. Extract the EXE and run it. |
| Windows 64-bit laptop (direct) | [PocketDesk-Windows-x64-v0.5.1.exe](https://github.com/sujithgunji/PocketDesk/releases/download/v0.5.1/PocketDesk-Windows-x64-v0.5.1.exe) | Single-file self-contained host; run it directly. |
| Windows notices | [PocketDesk-THIRD-PARTY-NOTICES-v0.5.1.zip](https://github.com/sujithgunji/PocketDesk/releases/download/v0.5.1/PocketDesk-THIRD-PARTY-NOTICES-v0.5.1.zip) | License terms for bundled dependencies and the .NET runtime. |
| Android integrity check | [SHA256SUMS.txt](https://github.com/sujithgunji/PocketDesk/releases/download/v0.5.1/SHA256SUMS.txt) | SHA-256 checksum for the v0.5.1 APK. |
| Windows integrity check | [WINDOWS-SHA256SUMS.txt](https://github.com/sujithgunji/PocketDesk/releases/download/v0.5.1/WINDOWS-SHA256SUMS.txt) | SHA-256 checksum for the v0.5.1 Windows host. |

The Windows executable is not code-signed, so Windows may show an unknown-publisher notice. The older [v0.3.0 release](https://github.com/sujithgunji/PocketDesk/releases/tag/v0.3.0) remains available. The [v0.2.0 release](https://github.com/sujithgunji/PocketDesk/releases/tag/v0.2.0) is Bluetooth-only.

## Build from source

### Android

Open `android/` in Android Studio, or run this from the `android/` folder:

```powershell
.\gradlew.bat assembleDebug
```

The APK is created at `android/app/build/outputs/apk/debug/app-debug.apk`.

### Windows agent

With the .NET 10 SDK available, build from the repository root:

```powershell
dotnet build .\windows-agent\PocketDesk.Host.csproj -c Release
```

Run `windows-agent\bin\Release\net10.0-windows\PocketDesk.Host.exe`. It starts listening automatically and opens in a visible floating panel. Startup remains off until you enable **Start PocketDesk with Windows** in the host.

## Project layout

```text
android/              Android phone app source
windows-agent/        Windows desktop agent source
third-party-licenses/ Third-party license texts and notices
dist-v3/              v0.3.0 download index and local distribution files
dist-v4/              v0.4.0 Android release index and checksum
dist-v5/              v0.5.0 Android release index and checksum
dist-v5.1/            v0.5.1 Android release index and checksum
```

The Windows agent uses 32feet.NET for Bluetooth Classic. See `THIRD-PARTY-NOTICES.md` and `third-party-licenses/` for dependency notices.

**Project license:** No reuse license has been chosen for PocketDesk itself yet. The third-party notices apply only to bundled dependencies.
