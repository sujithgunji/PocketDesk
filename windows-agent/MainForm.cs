using System.Diagnostics;
using System.Text.Json;
using System.Security.Cryptography;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using InTheHand.Net.Sockets;

namespace PocketDesk.Host;

public sealed class MainForm : Form
{
    private static readonly Guid ServiceUuid = Guid.Parse("7c7e0001-5a8c-4d42-9a0c-0f8f7c7e0001");
    private const int MaxPacketSize = 4 * 1024 * 1024;
    private const int NetworkPort = 47831;
    private readonly Label _status = new();
    private readonly Label _peer = new();
    private readonly Label _networkInfo = new();
    private readonly TextBox _prompt = new();
    private readonly Button _start = new();
    private readonly Button _copy = new();
    private readonly SemaphoreSlim _activeSession = new(1, 1);
    private CancellationTokenSource? _lifetime;
    private BluetoothListener? _listener;
    private TcpListener? _tcpListener;
    private string _networkCode = "";
    private int _failedNetworkAttempts;
    private DateTime _networkLockoutUntil = DateTime.MinValue;

    public MainForm()
    {
        Text = "PocketDesk · Laptop agent";
        MinimumSize = new Size(560, 460);
        Size = new Size(620, 520);
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = Color.FromArgb(16, 23, 19);
        ForeColor = Color.FromArgb(241, 245, 239);
        Font = new Font("Segoe UI", 10F);

        var page = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            Padding = new Padding(26),
            ColumnCount = 1,
            RowCount = 8,
            BackColor = BackColor,
        };
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 28));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 66));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 48));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 50));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 68));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 28));
        page.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 44));
        Controls.Add(page);

        var brand = new Label
        {
            Text = "POCKETDESK · WINDOWS AGENT",
            ForeColor = Color.FromArgb(167, 243, 107),
            Font = new Font("Segoe UI Semibold", 10F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        page.Controls.Add(brand, 0, 0);

        var headline = new Label
        {
            Text = "Control your laptop from your phone",
            Font = new Font("Segoe UI Semibold", 21F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        page.Controls.Add(headline, 0, 1);

        _status.Text = "Agent stopped";
        _status.ForeColor = Color.FromArgb(197, 208, 198);
        _status.Dock = DockStyle.Fill;
        _status.TextAlign = ContentAlignment.MiddleLeft;
        page.Controls.Add(_status, 0, 2);

        _start.Text = "Start PocketDesk agent";
        _start.Dock = DockStyle.Left;
        _start.Width = 220;
        _start.FlatStyle = FlatStyle.Flat;
        _start.FlatAppearance.BorderSize = 0;
        _start.BackColor = Color.FromArgb(167, 243, 107);
        _start.ForeColor = Color.FromArgb(19, 31, 19);
        _start.Font = new Font("Segoe UI Semibold", 10F);
        _start.Click += async (_, _) =>
        {
            if (_lifetime is not null) StopAgent();
            else await StartAgentAsync();
        };
        page.Controls.Add(_start, 0, 3);

        _networkInfo.Text = "Wi-Fi and Internet connections use port 47831 and a temporary six-digit access code.";
        _networkInfo.Dock = DockStyle.Fill;
        _networkInfo.ForeColor = Color.FromArgb(157, 171, 160);
        _networkInfo.TextAlign = ContentAlignment.MiddleLeft;
        page.Controls.Add(_networkInfo, 0, 4);

        var promptLabel = new Label
        {
            Text = "PHONE PROMPTS · APPROVAL REQUIRED",
            ForeColor = Color.FromArgb(167, 243, 107),
            Font = new Font("Segoe UI Semibold", 9F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.BottomLeft,
        };
        page.Controls.Add(promptLabel, 0, 5);

        _prompt.Multiline = true;
        _prompt.ReadOnly = true;
        _prompt.ScrollBars = ScrollBars.Vertical;
        _prompt.BorderStyle = BorderStyle.None;
        _prompt.BackColor = Color.FromArgb(27, 37, 31);
        _prompt.ForeColor = Color.FromArgb(241, 245, 239);
        _prompt.Font = new Font("Segoe UI", 10F);
        _prompt.Dock = DockStyle.Fill;
        _prompt.Text = "Prompts from your paired phone will appear here. You will approve each one before it is submitted to the focused app.";
        page.Controls.Add(_prompt, 0, 6);

        var footer = new Panel { Dock = DockStyle.Fill };
        page.Controls.Add(footer, 0, 7);

        _copy.Text = "Copy selected prompt";
        _copy.Dock = DockStyle.Left;
        _copy.Width = 190;
        _copy.FlatStyle = FlatStyle.Flat;
        _copy.FlatAppearance.BorderColor = Color.FromArgb(71, 87, 74);
        _copy.BackColor = Color.FromArgb(34, 46, 38);
        _copy.ForeColor = Color.FromArgb(241, 245, 239);
        _copy.Click += (_, _) =>
        {
            if (!string.IsNullOrWhiteSpace(_prompt.SelectedText)) Clipboard.SetText(_prompt.SelectedText);
        };
        footer.Controls.Add(_copy);

        _peer.Text = "No phone connected";
        _peer.Dock = DockStyle.Right;
        _peer.Width = 250;
        _peer.TextAlign = ContentAlignment.MiddleRight;
        _peer.ForeColor = Color.FromArgb(157, 171, 160);
        footer.Controls.Add(_peer);
        FormClosing += (_, _) => StopAgent();
    }

    private async Task StartAgentAsync()
    {
        if (_lifetime is not null) return;
        _lifetime = new CancellationTokenSource();
        _start.Text = "Stop PocketDesk agent";
        _status.Text = "Starting connection services…";
        try
        {
            var startupWarnings = new List<string>();
            try
            {
                _listener = new BluetoothListener(ServiceUuid);
                _listener.ServiceName = "PocketDesk Laptop";
                _listener.Start();
            }
            catch (Exception ex)
            {
                _listener = null;
                startupWarnings.Add("Bluetooth unavailable: " + ex.Message);
            }

            try
            {
                _tcpListener = new TcpListener(IPAddress.Any, NetworkPort);
                _tcpListener.Start();
            }
            catch (Exception ex)
            {
                _tcpListener = null;
                startupWarnings.Add("Network listener unavailable: " + ex.Message);
            }

            if (_listener is null && _tcpListener is null)
                throw new InvalidOperationException("Bluetooth and network listeners could not be started.");

            _networkCode = _tcpListener is null ? "" : RandomNumberGenerator.GetInt32(0, 1_000_000).ToString("D6");
            _failedNetworkAttempts = 0;
            _networkLockoutUntil = DateTime.MinValue;
            var transportSummary = string.Join(" + ", new[]
            {
                _listener is not null ? "Bluetooth" : null,
                _tcpListener is not null ? "Wi-Fi / Tailscale" : null
            }.Where(value => value is not null));
            _networkInfo.Text = _tcpListener is null
                ? "Wi-Fi / Internet listener unavailable. Bluetooth may still work."
                : $"Network: port {NetworkPort} · access code {_networkCode}\r\nAddresses: {GetNetworkAddresses()}";
            _status.Text = $"Listening on {transportSummary} · keep this app open";
            _peer.Text = startupWarnings.Count == 0 ? "No phone connected" : string.Join(" · ", startupWarnings);
            var token = _lifetime.Token;
            var listeners = new List<Task>();
            if (_listener is not null) listeners.Add(Task.Run(() => AcceptBluetoothLoop(token), token));
            if (_tcpListener is not null) listeners.Add(AcceptNetworkLoop(token));
            await Task.WhenAll(listeners);
        }
        catch (OperationCanceledException) { }
        catch (Exception ex)
        {
            _status.Text = "Could not start: " + ex.Message;
            StopAgent();
        }
    }

    private string GetNetworkAddresses()
    {
        var localAddresses = new List<string>();
        var tailnetAddresses = new List<string>();
        try
        {
            foreach (var adapter in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (adapter.OperationalStatus != OperationalStatus.Up) continue;
                var adapterLooksLikeTailscale = adapter.Name.Contains("tailscale", StringComparison.OrdinalIgnoreCase)
                    || adapter.Description.Contains("tailscale", StringComparison.OrdinalIgnoreCase);
                foreach (var address in adapter.GetIPProperties().UnicastAddresses)
                {
                    if (address.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                    if (IPAddress.IsLoopback(address.Address) || address.Address.ToString().StartsWith("169.254.")) continue;
                    var bytes = address.Address.GetAddressBytes();
                    var isTailnetAddress = bytes[0] == 100 && bytes[1] >= 64 && bytes[1] <= 127;
                    if (adapterLooksLikeTailscale || isTailnetAddress) tailnetAddresses.Add(address.Address.ToString());
                    else localAddresses.Add(address.Address.ToString());
                }
            }
        }
        catch { }
        var wifiText = localAddresses.Count == 0 ? "Wi-Fi: unavailable" : "Wi-Fi: " + string.Join(", ", localAddresses.Distinct().Take(3));
        var internetText = tailnetAddresses.Count == 0 ? "Internet: Tailscale not connected" : "Internet / Tailscale: " + string.Join(", ", tailnetAddresses.Distinct().Take(2));
        return wifiText + "\r\n" + internetText;
    }

    private async Task AcceptBluetoothLoop(CancellationToken token)
    {
        try
        {
            while (!token.IsCancellationRequested && _listener is not null)
            {
                var activeListener = _listener;
                if (activeListener is null) break;
                using var client = await Task.Run(() => activeListener.AcceptBluetoothClient(), token);
                await HandleClientAsync(client.GetStream(), token, requiresCode: false, frameInterval: TimeSpan.FromMilliseconds(120));
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception ex) { if (!token.IsCancellationRequested) SetUi(() => _status.Text = "Bluetooth listener ended: " + ex.Message); }
    }

    private async Task AcceptNetworkLoop(CancellationToken token)
    {
        try
        {
            while (!token.IsCancellationRequested && _tcpListener is not null)
            {
                using var client = await _tcpListener.AcceptTcpClientAsync(token);
                if (client.Client.RemoteEndPoint is not IPEndPoint peer || !IsAllowedNetworkPeer(peer.Address)) continue;
                client.NoDelay = true;
                await HandleClientAsync(client.GetStream(), token, requiresCode: true, frameInterval: TimeSpan.FromMilliseconds(75));
            }
        }
        catch (OperationCanceledException) { }
        catch (ObjectDisposedException) { }
        catch (Exception ex) { if (!token.IsCancellationRequested) SetUi(() => _status.Text = "Network listener ended: " + ex.Message); }
    }

    private static bool IsAllowedNetworkPeer(IPAddress address)
    {
        if (address.IsIPv4MappedToIPv6) address = address.MapToIPv4();
        var bytes = address.GetAddressBytes();
        if (address.AddressFamily == AddressFamily.InterNetwork)
        {
            return bytes[0] == 10
                || (bytes[0] == 172 && bytes[1] >= 16 && bytes[1] <= 31)
                || (bytes[0] == 192 && bytes[1] == 168)
                || (bytes[0] == 100 && bytes[1] >= 64 && bytes[1] <= 127);
        }
        return address.AddressFamily == AddressFamily.InterNetworkV6 && bytes.Length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }

    private async Task HandleClientAsync(Stream stream, CancellationToken token, bool requiresCode, TimeSpan frameInterval)
    {
        await _activeSession.WaitAsync(token);
        var writeLock = new SemaphoreSlim(1, 1);
        using var linked = CancellationTokenSource.CreateLinkedTokenSource(token);
        Task? sender = null;
        try
        {
            SetUi(() =>
            {
                _peer.Text = requiresCode ? "Network phone connecting" : "Bluetooth phone connecting";
                _status.Text = "Checking phone connection…";
            });

            if (requiresCode)
            {
                using var authTimeout = CancellationTokenSource.CreateLinkedTokenSource(linked.Token);
                authTimeout.CancelAfter(TimeSpan.FromSeconds(8));
                using var authMessage = await ReadMessageAsync(stream, authTimeout.Token);
                var supplied = authMessage.RootElement.TryGetProperty("code", out var codeElement) ? codeElement.GetString() ?? "" : "";
                var validFormat = authMessage.RootElement.TryGetProperty("type", out var authType)
                        && authType.GetString() == "auth"
                        && supplied.Length == 6;
                var lockedOut = DateTime.UtcNow < _networkLockoutUntil;
                var validCode = validFormat && !lockedOut && CryptographicOperations.FixedTimeEquals(
                    System.Text.Encoding.ASCII.GetBytes(supplied),
                    System.Text.Encoding.ASCII.GetBytes(_networkCode));
                var valid = validFormat && validCode;
                if (!valid && !lockedOut)
                {
                    _failedNetworkAttempts++;
                    if (_failedNetworkAttempts >= 5)
                    {
                        _networkLockoutUntil = DateTime.UtcNow.AddMinutes(1);
                        _failedNetworkAttempts = 0;
                    }
                }
                else if (valid) _failedNetworkAttempts = 0;
                await SendMessageAsync(stream, writeLock, new { type = "auth", ok = valid, name = valid ? Environment.MachineName : "" }, linked.Token);
                if (!valid) return;
            }
            else
            {
                await SendMessageAsync(stream, writeLock, new { type = "hello", name = Environment.MachineName }, linked.Token);
            }

            SetUi(() =>
            {
                _peer.Text = requiresCode ? "Phone connected over network" : "Phone connected over Bluetooth";
                _status.Text = "Connected · screen and input are active";
            });
            sender = SendScreensAsync(stream, writeLock, linked.Token, frameInterval);
            _ = sender.ContinueWith(
                _ => linked.Cancel(),
                CancellationToken.None,
                TaskContinuationOptions.OnlyOnFaulted,
                TaskScheduler.Default);
            while (!linked.IsCancellationRequested)
            {
                var message = await ReadMessageAsync(stream, linked.Token);
                var kind = message.RootElement.TryGetProperty("type", out var typeElement) ? typeElement.GetString() : null;
                switch (kind)
                {
                    case "requestScreen":
                        await SendScreenAsync(stream, writeLock, linked.Token);
                        break;
                    case "click":
                        RemoteInput.Click(
                            message.RootElement.GetProperty("x").GetDouble(),
                            message.RootElement.GetProperty("y").GetDouble());
                        break;
                    case "mouseMove":
                        RemoteInput.Move(
                            message.RootElement.GetProperty("x").GetDouble(),
                            message.RootElement.GetProperty("y").GetDouble());
                        break;
                    case "mouseDown":
                        RemoteInput.MouseDown();
                        break;
                    case "mouseUp":
                        RemoteInput.MouseUp();
                        break;
                    case "rightClick":
                        RemoteInput.RightClick(
                            message.RootElement.GetProperty("x").GetDouble(),
                            message.RootElement.GetProperty("y").GetDouble());
                        break;
                    case "scroll":
                        RemoteInput.Scroll(message.RootElement.GetProperty("delta").GetInt32());
                        break;
                    case "type":
                        RemoteInput.TypeText(message.RootElement.GetProperty("text").GetString() ?? "");
                        break;
                    case "key":
                        RemoteInput.PressKey(message.RootElement.GetProperty("key").GetString() ?? "");
                        break;
                    case "listApps":
                        await SendInstalledAppsAsync(stream, writeLock, linked.Token);
                        break;
                    case "openApp":
                        var appId = message.RootElement.GetProperty("appId").GetString() ?? "";
                        var launched = LaunchInstalledApp(appId);
                        await SendMessageAsync(stream, writeLock, new
                        {
                            type = "status",
                            message = launched ? "App opened" : "App could not be opened"
                        }, linked.Token);
                        break;
                    case "prompt":
                        var prompt = message.RootElement.GetProperty("text").GetString() ?? "";
                        var submitted = await ApproveAndSubmitAsync(prompt);
                        await SendMessageAsync(stream, writeLock, new
                        {
                            type = "status",
                            message = submitted ? "Prompt approved and submitted" : "Prompt declined on laptop"
                        }, linked.Token);
                        break;
                }
                message.Dispose();
            }
        }
        catch (OperationCanceledException) { }
        catch (IOException) { }
        catch (Exception ex)
        {
            SetUi(() => _status.Text = "Connection ended: " + ex.Message);
        }
        finally
        {
            linked.Cancel();
            RemoteInput.ReleaseMouseButtons();
            if (sender is not null) { try { await sender; } catch { } }
            writeLock.Dispose();
            _activeSession.Release();
            SetUi(() =>
            {
                _peer.Text = "No phone connected";
                if (_lifetime is not null) _status.Text = "Listening · choose Bluetooth, Wi-Fi, or Internet on the phone";
            });
        }
    }

    private async Task<bool> ApproveAndSubmitAsync(string prompt)
    {
        var completion = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        SetUi(() =>
        {
            _prompt.Text = $"Received from paired phone at {DateTime.Now:t}\r\n\r\n{prompt}";
            var targetWindow = RemoteInput.GetForegroundWindow();
            var answer = MessageBox.Show(
                this,
                "A prompt arrived from your paired phone.\n\n" + prompt + "\n\nApprove to type it into the previously focused app and press Enter.",
                "Approve phone prompt?",
                MessageBoxButtons.YesNo,
                MessageBoxIcon.Question,
                MessageBoxDefaultButton.Button2);
            if (answer == DialogResult.Yes)
            {
                RemoteInput.RestoreForegroundWindow(targetWindow);
                RemoteInput.TypeText(prompt);
                RemoteInput.PressKey("ENTER");
                completion.TrySetResult(true);
            }
            else completion.TrySetResult(false);
        });
        return await completion.Task;
    }

    private async Task SendScreensAsync(Stream stream, SemaphoreSlim writeLock, CancellationToken token, TimeSpan frameInterval)
    {
        var lastAppName = "";
        while (!token.IsCancellationRequested)
        {
            await SendScreenAsync(stream, writeLock, token);
            var appName = RemoteInput.GetForegroundAppName();
            if (!string.IsNullOrWhiteSpace(appName) && !string.Equals(appName, lastAppName, StringComparison.Ordinal))
            {
                lastAppName = appName;
                await SendMessageAsync(stream, writeLock, new { type = "activeApp", name = appName }, token);
            }
            await Task.Delay(frameInterval, token);
        }
    }

    private async Task SendInstalledAppsAsync(Stream stream, SemaphoreSlim writeLock, CancellationToken token)
    {
        var apps = await Task.Run(FindInstalledApps, token);
        await SendMessageAsync(stream, writeLock, new { type = "apps", apps }, token);
    }

    private object[] FindInstalledApps()
    {
        var roots = new[]
        {
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs"),
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonStartMenu), "Programs")
        };
        var shortcuts = new List<string>();
        foreach (var root in roots)
        {
            try
            {
                if (Directory.Exists(root)) shortcuts.AddRange(Directory.EnumerateFiles(root, "*.lnk", SearchOption.AllDirectories));
            }
            catch { }
        }

        _appShortcuts.Clear();
        var apps = new List<object>();
        var unique = shortcuts.Distinct(StringComparer.OrdinalIgnoreCase)
            .Select(path => (path, name: Path.GetFileNameWithoutExtension(path)))
            .Where(app => !string.IsNullOrWhiteSpace(app.name))
            .Where(app => !app.name.Contains("uninstall", StringComparison.OrdinalIgnoreCase)
                       && !app.name.Contains("uninstaller", StringComparison.OrdinalIgnoreCase))
            .OrderBy(app => app.name, StringComparer.OrdinalIgnoreCase)
            .Take(100);

        foreach (var app in unique)
        {
            var id = Convert.ToHexString(SHA256.HashData(System.Text.Encoding.UTF8.GetBytes(app.path)))[..12];
            _appShortcuts[id] = app.path;
            apps.Add(new { id, name = app.name });
        }
        return apps.ToArray();
    }

    private readonly Dictionary<string, string> _appShortcuts = new(StringComparer.Ordinal);

    private bool LaunchInstalledApp(string appId)
    {
        if (!_appShortcuts.TryGetValue(appId, out var shortcut) || !File.Exists(shortcut)) return false;
        try
        {
            Process.Start(new ProcessStartInfo(shortcut) { UseShellExecute = true });
            return true;
        }
        catch { return false; }
    }

    private async Task SendScreenAsync(Stream stream, SemaphoreSlim writeLock, CancellationToken token)
    {
        var image = await Task.Run(ScreenCapture.CaptureJpegBase64, token);
        await SendMessageAsync(stream, writeLock, new { type = "screen", data = image }, token);
    }

    private static async Task SendMessageAsync(Stream stream, SemaphoreSlim writeLock, object message, CancellationToken token)
    {
        var body = JsonSerializer.SerializeToUtf8Bytes(message);
        if (body.Length > MaxPacketSize) return;
        var prefix = new byte[4];
        System.Buffers.Binary.BinaryPrimitives.WriteInt32BigEndian(prefix, body.Length);
        await writeLock.WaitAsync(token);
        try
        {
            await stream.WriteAsync(prefix, token);
            await stream.WriteAsync(body, token);
            await stream.FlushAsync(token);
        }
        finally { writeLock.Release(); }
    }

    private static async Task<JsonDocument> ReadMessageAsync(Stream stream, CancellationToken token)
    {
        var prefix = new byte[4];
        await ReadExactlyAsync(stream, prefix, token);
        var size = System.Buffers.Binary.BinaryPrimitives.ReadInt32BigEndian(prefix);
        if (size < 1 || size > MaxPacketSize) throw new IOException("Invalid message size");
        var body = new byte[size];
        await ReadExactlyAsync(stream, body, token);
        return JsonDocument.Parse(body);
    }

    private static async Task ReadExactlyAsync(Stream stream, byte[] buffer, CancellationToken token)
    {
        var offset = 0;
        while (offset < buffer.Length)
        {
            var read = await stream.ReadAsync(buffer.AsMemory(offset), token);
            if (read == 0) throw new IOException("Bluetooth connection closed");
            offset += read;
        }
    }

    private void SetUi(Action update)
    {
        if (IsDisposed) return;
        if (InvokeRequired) BeginInvoke(update);
        else update();
    }

    private void StopAgent()
    {
        _lifetime?.Cancel();
        _lifetime?.Dispose();
        _lifetime = null;
        try { _listener?.Stop(); } catch { }
        try { _tcpListener?.Stop(); } catch { }
        _listener = null;
        _tcpListener = null;
        if (!IsDisposed)
        {
            _start.Text = "Start PocketDesk agent";
            _start.Enabled = true;
            _status.Text = "Agent stopped";
            _peer.Text = "No phone connected";
            _networkInfo.Text = $"Wi-Fi / Tailscale: port {NetworkPort} · start the agent to show an access code and laptop addresses.";
            _networkCode = "";
        }
    }
}
