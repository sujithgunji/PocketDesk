using System.Collections.Concurrent;
using System.Diagnostics;
using System.Text.Json;
using System.Security.Cryptography;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using InTheHand.Net.Sockets;
using Microsoft.Win32;

namespace PocketDesk.Host;

public sealed class MainForm : Form
{
    private enum DeviceApprovalChoice { Denied, Once, Remember }

    private static readonly Guid ServiceUuid = Guid.Parse("7c7e0001-5a8c-4d42-9a0c-0f8f7c7e0001");
    private const int MaxPacketSize = 4 * 1024 * 1024;
    private const int NetworkPort = 47831;
    private const int DiscoveryPort = 47832;
    private const string StartupValueName = "PocketDesk";
    private readonly Label _status = new();
    private readonly Label _peer = new();
    private readonly Label _networkInfo = new();
    private readonly Label _accessCode = new();
    private readonly TextBox _prompt = new();
    private readonly Button _start = new();
    private readonly Button _copy = new();
    private readonly CheckBox _startWithWindows = new();
    private readonly CheckBox _allowRememberedDevices = new();
    private readonly NotifyIcon _tray = new();
    private readonly ToolStripMenuItem _trayStatus = new("Agent starting…");
    private readonly ToolStripMenuItem _trayToggle = new("Pause agent");
    private readonly SemaphoreSlim _activeSession = new(1, 1);
    private readonly ConcurrentDictionary<string, byte> _approvedBluetoothPeers = new(StringComparer.OrdinalIgnoreCase);
    private readonly TrustSettings _trustSettings = TrustSettingsStore.Load();
    private CancellationTokenSource? _lifetime;
    private BluetoothListener? _listener;
    private TcpListener? _tcpListener;
    private UdpClient? _discoverySender;
    private string _networkCode = "";
    private int _failedNetworkAttempts;
    private DateTime _networkLockoutUntil = DateTime.MinValue;
    private bool _allowClose;
    private bool _updatingStartupToggle;

    public MainForm()
    {
        Text = "PocketDesk — Laptop host";
        MinimumSize = new Size(700, 540);
        Size = new Size(780, 580);
        StartPosition = FormStartPosition.Manual;
        var workingArea = Screen.PrimaryScreen?.WorkingArea ?? SystemInformation.WorkingArea;
        Location = new Point(workingArea.Left + Math.Max(12, (workingArea.Width - Width) / 2), workingArea.Top + 12);
        FormBorderStyle = FormBorderStyle.SizableToolWindow;
        MaximizeBox = false;
        TopMost = true;
        BackColor = Color.FromArgb(12, 11, 17);
        ForeColor = Color.FromArgb(246, 244, 250);
        Font = new Font("Segoe UI", 10F);
        ShowInTaskbar = true;

        var page = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            Padding = new Padding(24),
            ColumnCount = 1,
            RowCount = 8,
            BackColor = BackColor,
        };
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 28));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 48));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 78));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 140));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 74));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 30));
        page.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
        page.RowStyles.Add(new RowStyle(SizeType.Absolute, 40));
        Controls.Add(page);

        var brand = new Label
        {
            Text = "POCKETDESK     WINDOWS HOST",
            ForeColor = Color.FromArgb(184, 157, 255),
            Font = new Font("Segoe UI Semibold", 9.5F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        page.Controls.Add(brand, 0, 0);

        var headline = new Label
        {
            Text = "Laptop remote access",
            Font = new Font("Segoe UI Semibold", 22F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        page.Controls.Add(headline, 0, 1);

        var statusCard = CreateCard();
        page.Controls.Add(statusCard, 0, 2);
        var statusLayout = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 2,
            RowCount = 2,
            BackColor = statusCard.BackColor,
        };
        statusLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        statusLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 170));
        statusLayout.RowStyles.Add(new RowStyle(SizeType.Percent, 58));
        statusLayout.RowStyles.Add(new RowStyle(SizeType.Percent, 42));
        statusCard.Controls.Add(statusLayout);

        _status.Text = "Starting PocketDesk agent…";
        _status.ForeColor = Color.FromArgb(246, 244, 250);
        _status.Font = new Font("Segoe UI Semibold", 11F);
        _status.Dock = DockStyle.Fill;
        _status.TextAlign = ContentAlignment.MiddleLeft;
        statusLayout.Controls.Add(_status, 0, 0);
        statusLayout.SetRowSpan(_status, 2);

        _peer.Text = "No phone connected";
        _peer.ForeColor = Color.FromArgb(165, 161, 174);
        _peer.Dock = DockStyle.Fill;
        _peer.TextAlign = ContentAlignment.MiddleLeft;
        statusLayout.Controls.Add(_peer, 1, 0);

        _start.Text = "Stop agent";
        _start.Dock = DockStyle.Fill;
        StyleButton(_start, primary: true);
        _start.Click += async (_, _) =>
        {
            if (_lifetime is not null) StopAgent();
            else await StartAgentAsync();
        };
        statusLayout.Controls.Add(_start, 1, 1);

        var connectionCard = CreateCard();
        page.Controls.Add(connectionCard, 0, 3);
        var connectionLayout = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 2,
            RowCount = 3,
            BackColor = connectionCard.BackColor,
        };
        connectionLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        connectionLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 154));
        connectionLayout.RowStyles.Add(new RowStyle(SizeType.Absolute, 28));
        connectionLayout.RowStyles.Add(new RowStyle(SizeType.Absolute, 38));
        connectionLayout.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
        connectionCard.Controls.Add(connectionLayout);
        var connectionTitle = new Label
        {
            Text = "Connection details",
            Font = new Font("Segoe UI Semibold", 11F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
            ForeColor = ForeColor,
        };
        connectionLayout.Controls.Add(connectionTitle, 0, 0);
        _accessCode.Text = "------";
        _accessCode.ForeColor = Color.FromArgb(184, 157, 255);
        _accessCode.Font = new Font("Consolas", 19F, FontStyle.Bold);
        _accessCode.Dock = DockStyle.Fill;
        _accessCode.TextAlign = ContentAlignment.MiddleLeft;
        connectionLayout.Controls.Add(_accessCode, 0, 1);
        var copyCode = new Button { Text = "Copy access code", Dock = DockStyle.Fill };
        StyleButton(copyCode, primary: false);
        copyCode.Click += (_, _) =>
        {
            if (!string.IsNullOrEmpty(_networkCode)) Clipboard.SetText(_networkCode);
        };
        connectionLayout.Controls.Add(copyCode, 1, 1);
        _networkInfo.Text = "Bluetooth and network listeners are starting.";
        _networkInfo.Dock = DockStyle.Fill;
        _networkInfo.ForeColor = Color.FromArgb(165, 161, 174);
        _networkInfo.TextAlign = ContentAlignment.MiddleLeft;
        _networkInfo.AutoEllipsis = true;
        connectionLayout.Controls.Add(_networkInfo, 0, 2);
        connectionLayout.SetColumnSpan(_networkInfo, 2);

        var startupCard = CreateCard();
        page.Controls.Add(startupCard, 0, 4);
        var startupLayout = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 2,
            RowCount = 2,
            BackColor = startupCard.BackColor,
        };
        startupLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        startupLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
        startupLayout.RowStyles.Add(new RowStyle(SizeType.Percent, 50));
        startupLayout.RowStyles.Add(new RowStyle(SizeType.Percent, 50));
        startupCard.Controls.Add(startupLayout);
        _startWithWindows.Text = "Start with Windows";
        _startWithWindows.ForeColor = ForeColor;
        _startWithWindows.Font = new Font("Segoe UI Semibold", 9F);
        _startWithWindows.Dock = DockStyle.Fill;
        _startWithWindows.Checked = IsStartupEnabled();
        _startWithWindows.CheckedChanged += (_, _) =>
        {
            if (!_updatingStartupToggle) SetStartupEnabled(_startWithWindows.Checked);
        };
        startupLayout.Controls.Add(_startWithWindows, 0, 0);
        var startupHint = new Label
        {
            Text = "Off by default · opens the floating panel",
            ForeColor = Color.FromArgb(165, 161, 174),
            Font = new Font("Segoe UI", 8.5F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        startupLayout.Controls.Add(startupHint, 0, 1);
        _allowRememberedDevices.Text = "Allow saved phones without code";
        _allowRememberedDevices.ForeColor = ForeColor;
        _allowRememberedDevices.Font = new Font("Segoe UI Semibold", 9F);
        _allowRememberedDevices.Dock = DockStyle.Fill;
        _allowRememberedDevices.Checked = _trustSettings.AllowRememberedDevices;
        _allowRememberedDevices.CheckedChanged += (_, _) =>
        {
            _trustSettings.AllowRememberedDevices = _allowRememberedDevices.Checked;
            if (!_allowRememberedDevices.Checked) _approvedBluetoothPeers.Clear();
            SaveTrustSettings();
        };
        startupLayout.Controls.Add(_allowRememberedDevices, 1, 0);
        var trustHint = new Label
        {
            Text = "Only phones approved on this laptop",
            ForeColor = Color.FromArgb(165, 161, 174),
            Font = new Font("Segoe UI", 8.5F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        startupLayout.Controls.Add(trustHint, 1, 1);

        var promptLabel = new Label
        {
            Text = "PHONE PROMPTS   /   APPROVAL REQUIRED",
            ForeColor = Color.FromArgb(184, 157, 255),
            Font = new Font("Segoe UI Semibold", 9F),
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        page.Controls.Add(promptLabel, 0, 5);

        _prompt.Multiline = true;
        _prompt.ReadOnly = true;
        _prompt.ScrollBars = ScrollBars.Vertical;
        _prompt.BorderStyle = BorderStyle.FixedSingle;
        _prompt.BackColor = Color.FromArgb(21, 20, 29);
        _prompt.ForeColor = Color.FromArgb(246, 244, 250);
        _prompt.Font = new Font("Segoe UI", 10F);
        _prompt.Dock = DockStyle.Fill;
        _prompt.Text = "Prompts from your paired phone will appear here. You will approve each one before it is submitted to the focused app.";
        page.Controls.Add(_prompt, 0, 6);

        var footer = new Panel { Dock = DockStyle.Fill };
        page.Controls.Add(footer, 0, 7);

        _copy.Text = "Copy selected prompt";
        _copy.Dock = DockStyle.Left;
        _copy.Width = 190;
        StyleButton(_copy, primary: false);
        _copy.Click += (_, _) =>
        {
            if (!string.IsNullOrWhiteSpace(_prompt.SelectedText)) Clipboard.SetText(_prompt.SelectedText);
        };
        footer.Controls.Add(_copy);

        var trayHelpFooter = new Label
        {
            Text = "Tray menu: show · pause · quit",
            Dock = DockStyle.Right,
            Width = 250,
            TextAlign = ContentAlignment.MiddleRight,
            ForeColor = Color.FromArgb(165, 161, 174),
        };
        footer.Controls.Add(trayHelpFooter);

        InitializeTray();
        Shown += (_, _) =>
        {
            SaveTrustSettings();
            _ = StartAgentAsync();
        };
        Resize += (_, _) =>
        {
            if (WindowState == FormWindowState.Minimized) HideToTray();
        };
        FormClosing += OnFormClosing;
        FormClosed += (_, _) => _tray.Dispose();
    }

    private Task StartAgentAsync()
    {
        if (_lifetime is not null) return Task.CompletedTask;
        _lifetime = new CancellationTokenSource();
        _approvedBluetoothPeers.Clear();
        _start.Text = "Pause agent";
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
                : $"Port {NetworkPort}\r\n{GetNetworkAddresses()}";
            _accessCode.Text = _tcpListener is null ? "------" : _networkCode;
            _status.Text = $"Listening on {transportSummary}";
            _peer.Text = startupWarnings.Count == 0 ? "No phone connected" : string.Join(" · ", startupWarnings);
            var token = _lifetime.Token;
            if (_listener is not null) _ = Task.Run(() => AcceptBluetoothLoop(token), token);
            if (_tcpListener is not null) _ = AcceptNetworkLoop(token);
            if (_tcpListener is not null)
            {
                try
                {
                    _discoverySender = new UdpClient { EnableBroadcast = true };
                    _ = BroadcastDiscoveryLoop(_discoverySender, token);
                }
                catch (Exception ex)
                {
                    startupWarnings.Add("Laptop discovery unavailable: " + ex.Message);
                    _peer.Text = string.Join(" · ", startupWarnings);
                }
            }
            UpdateTrayStatus();
            return Task.CompletedTask;
        }
        catch (Exception ex)
        {
            _status.Text = "Could not start: " + ex.Message;
            StopAgent();
            return Task.CompletedTask;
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

    private async Task BroadcastDiscoveryLoop(UdpClient sender, CancellationToken token)
    {
        var payload = System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(new
        {
            type = "pocketdeskHost",
            hostId = _trustSettings.HostId,
            name = Environment.MachineName,
            port = NetworkPort
        });
        var endpoint = new IPEndPoint(IPAddress.Broadcast, DiscoveryPort);
        try
        {
            while (!token.IsCancellationRequested)
            {
                await sender.SendAsync(payload, payload.Length, endpoint);
                await Task.Delay(TimeSpan.FromSeconds(2), token);
            }
        }
        catch (OperationCanceledException) { }
        catch (ObjectDisposedException) { }
        catch (SocketException) { }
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
                var peerKey = client.Client.RemoteEndPoint?.ToString() ?? "";
                var hasStablePeerId = !string.IsNullOrWhiteSpace(peerKey);
                if (!hasStablePeerId) peerKey = "Unknown Bluetooth device";
                var peerName = client.RemoteMachineName;
                var peerLabel = string.IsNullOrWhiteSpace(peerName) ? peerKey : $"{peerName} · {peerKey}";
                if (!_approvedBluetoothPeers.ContainsKey(peerKey))
                {
                    var remembered = hasStablePeerId && _trustSettings.AllowRememberedDevices
                        && FindRememberedDevice("Bluetooth", peerKey) is not null;
                    var choice = remembered
                        ? DeviceApprovalChoice.Remember
                        : await RequestDeviceApprovalAsync("Bluetooth", peerLabel, token);
                    if (choice == DeviceApprovalChoice.Denied)
                    {
                        SetUi(() => _status.Text = "Bluetooth connection declined");
                        continue;
                    }
                    if (choice == DeviceApprovalChoice.Remember && hasStablePeerId)
                        RememberDevice("Bluetooth", peerKey, peerLabel, "");
                    _approvedBluetoothPeers.TryAdd(peerKey, 0);
                }
                await HandleClientAsync(client.GetStream(), token, requiresCode: false,
                    frameInterval: TimeSpan.FromMilliseconds(120), peerAddress: null, peerLabel);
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
                await HandleClientAsync(client.GetStream(), token, requiresCode: true,
                    frameInterval: TimeSpan.FromMilliseconds(75), peer.Address, peer.Address.ToString());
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

    private async Task HandleClientAsync(
        Stream stream,
        CancellationToken token,
        bool requiresCode,
        TimeSpan frameInterval,
        IPAddress? peerAddress,
        string peerLabel)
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
                var isAuthMessage = authMessage.RootElement.TryGetProperty("type", out var initialAuthType)
                    && initialAuthType.GetString() == "auth";
                var supplied = authMessage.RootElement.TryGetProperty("code", out var codeElement) ? codeElement.GetString() ?? "" : "";
                var deviceId = authMessage.RootElement.TryGetProperty("deviceId", out var deviceIdElement)
                    ? NormalizeDeviceId(deviceIdElement.GetString()) : "";
                var deviceName = authMessage.RootElement.TryGetProperty("deviceName", out var deviceNameElement)
                    ? deviceNameElement.GetString() ?? "" : "";
                var deviceToken = authMessage.RootElement.TryGetProperty("deviceToken", out var deviceTokenElement)
                    ? deviceTokenElement.GetString() ?? "" : "";
                if (!isAuthMessage)
                {
                    await SendMessageAsync(stream, writeLock, new
                    {
                        type = "auth", ok = false, reason = "accessCode", name = "",
                        hostId = _trustSettings.HostId, deviceToken = ""
                    }, linked.Token);
                    return;
                }
                if (!string.IsNullOrWhiteSpace(deviceToken))
                {
                    var remembered = _trustSettings.AllowRememberedDevices
                        ? FindRememberedDevice("Network", deviceId) : null;
                    var tokenAccepted = remembered is not null
                        && TrustSettingsStore.TokenMatches(deviceToken, remembered.TokenHash);
                    if (!tokenAccepted)
                    {
                        var reason = _trustSettings.AllowRememberedDevices ? "savedDeviceInvalid" : "savedDeviceDisabled";
                        await SendMessageAsync(stream, writeLock, new
                        {
                            type = "auth",
                            ok = false,
                            reason,
                            name = "",
                            hostId = _trustSettings.HostId,
                            deviceToken = ""
                        }, linked.Token);
                        return;
                    }
                    await SendMessageAsync(stream, writeLock, new
                    {
                        type = "auth",
                        ok = true,
                        reason = "",
                        name = Environment.MachineName,
                        hostId = _trustSettings.HostId,
                        deviceToken
                    }, linked.Token);
                }
                else
                {
                    var validFormat = authMessage.RootElement.TryGetProperty("type", out var authType)
                            && authType.GetString() == "auth"
                            && supplied.Length == 6
                            && supplied.All(char.IsAsciiDigit);
                    var lockedOut = DateTime.UtcNow < _networkLockoutUntil;
                    var validCode = validFormat && !lockedOut && CryptographicOperations.FixedTimeEquals(
                        System.Text.Encoding.ASCII.GetBytes(supplied),
                        System.Text.Encoding.ASCII.GetBytes(_networkCode));
                    var codeAccepted = validFormat && validCode;
                    if (!codeAccepted && !lockedOut)
                    {
                        _failedNetworkAttempts++;
                        if (_failedNetworkAttempts >= 5)
                        {
                            _networkLockoutUntil = DateTime.UtcNow.AddMinutes(1);
                            _failedNetworkAttempts = 0;
                        }
                    }
                    else if (codeAccepted) _failedNetworkAttempts = 0;

                    var friendlyPeer = string.IsNullOrWhiteSpace(deviceName) ? peerLabel : $"{deviceName} · {peerLabel}";
                    var choice = codeAccepted && peerAddress is not null
                        ? await RequestDeviceApprovalAsync("Network", friendlyPeer, linked.Token)
                        : DeviceApprovalChoice.Denied;
                    var valid = codeAccepted && choice != DeviceApprovalChoice.Denied;
                    var issuedToken = "";
                    if (valid && choice == DeviceApprovalChoice.Remember && deviceId.Length > 0)
                    {
                        issuedToken = Convert.ToHexString(RandomNumberGenerator.GetBytes(32));
                        RememberDevice("Network", deviceId, friendlyPeer, issuedToken);
                    }
                    var reason = codeAccepted ? "approvalDenied" : "accessCode";
                    await SendMessageAsync(stream, writeLock, new
                    {
                        type = "auth",
                        ok = valid,
                        reason = valid ? "" : reason,
                        name = valid ? Environment.MachineName : "",
                        hostId = _trustSettings.HostId,
                        deviceToken = issuedToken
                    }, linked.Token);
                    if (!valid) return;
                }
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

    private async Task<DeviceApprovalChoice> RequestDeviceApprovalAsync(string transport, string peerLabel, CancellationToken token)
    {
        var completion = new TaskCompletionSource<DeviceApprovalChoice>(TaskCreationOptions.RunContinuationsAsynchronously);
        using var registration = token.Register(() => completion.TrySetResult(DeviceApprovalChoice.Denied));
        SetUi(() =>
        {
            if (IsDisposed || token.IsCancellationRequested)
            {
                completion.TrySetResult(DeviceApprovalChoice.Denied);
                return;
            }

            ShowFromTray();
            _status.Text = $"Approve new {transport} device";
            _peer.Text = peerLabel;
            var choice = MessageBox.Show(
                this,
                $"A phone is requesting access over {transport}.\r\n\r\n{peerLabel}\r\n\r\nYes allows and remembers this phone. No allows it for this session only. Cancel denies access.",
                "Approve new device",
                MessageBoxButtons.YesNoCancel,
                MessageBoxIcon.Warning,
                MessageBoxDefaultButton.Button3);
            var approval = choice switch
            {
                DialogResult.Yes => DeviceApprovalChoice.Remember,
                DialogResult.No => DeviceApprovalChoice.Once,
                _ => DeviceApprovalChoice.Denied
            };
            completion.TrySetResult(approval);
            if (approval == DeviceApprovalChoice.Denied) _status.Text = $"New {transport} device declined";
        });
        return await completion.Task;
    }

    private static string NormalizeDeviceId(string? deviceId)
        => Guid.TryParse(deviceId, out var id) ? id.ToString("N") : "";

    private RememberedDevice? FindRememberedDevice(string transport, string deviceId)
        => _trustSettings.Devices.FirstOrDefault(device =>
            string.Equals(device.Transport, transport, StringComparison.OrdinalIgnoreCase)
            && string.Equals(device.Id, deviceId, StringComparison.OrdinalIgnoreCase));

    private void RememberDevice(string transport, string deviceId, string name, string token)
    {
        if (string.IsNullOrWhiteSpace(deviceId)) return;
        var normalizedId = string.Equals(transport, "Network", StringComparison.OrdinalIgnoreCase)
            ? NormalizeDeviceId(deviceId) : deviceId;
        if (string.IsNullOrWhiteSpace(normalizedId)) return;
        _trustSettings.Devices.RemoveAll(device =>
            string.Equals(device.Transport, transport, StringComparison.OrdinalIgnoreCase)
            && string.Equals(device.Id, normalizedId, StringComparison.OrdinalIgnoreCase));
        _trustSettings.Devices.Add(new RememberedDevice
        {
            Id = normalizedId,
            Name = name,
            Transport = transport,
            TokenHash = string.IsNullOrWhiteSpace(token) ? "" : TrustSettingsStore.HashToken(token)
        });
        _trustSettings.AllowRememberedDevices = true;
        SetUi(() => _allowRememberedDevices.Checked = true);
        SaveTrustSettings();
    }

    private void SaveTrustSettings()
    {
        try { TrustSettingsStore.Save(_trustSettings); }
        catch (Exception ex)
        {
            SetUi(() => _status.Text = "Could not save trusted-device settings: " + ex.Message);
        }
    }

    private Panel CreateCard() => new()
    {
        Dock = DockStyle.Fill,
        BackColor = Color.FromArgb(21, 20, 29),
        Padding = new Padding(14),
        Margin = new Padding(0, 0, 0, 10),
    };

    private static void StyleButton(Button button, bool primary)
    {
        button.FlatStyle = FlatStyle.Flat;
        button.FlatAppearance.BorderSize = 1;
        button.FlatAppearance.BorderColor = primary
            ? Color.FromArgb(184, 157, 255)
            : Color.FromArgb(71, 66, 82);
        button.BackColor = primary ? Color.FromArgb(91, 65, 165) : Color.FromArgb(30, 28, 39);
        button.ForeColor = Color.FromArgb(246, 244, 250);
        button.Font = new Font("Segoe UI Semibold", 9.5F);
        button.Cursor = Cursors.Hand;
        button.UseVisualStyleBackColor = false;
    }

    private bool IsStartupEnabled()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run");
            return key?.GetValue(StartupValueName) is string value && !string.IsNullOrWhiteSpace(value);
        }
        catch { return false; }
    }

    private void SetStartupEnabled(bool enabled)
    {
        try
        {
            using var key = Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run", writable: true);
            if (enabled)
            {
                var executable = Environment.ProcessPath
                    ?? Process.GetCurrentProcess().MainModule?.FileName
                    ?? throw new InvalidOperationException("Could not find the PocketDesk executable path.");
                key.SetValue(StartupValueName, $"\"{executable}\" --floating", RegistryValueKind.String);
            }
            else key.DeleteValue(StartupValueName, throwOnMissingValue: false);
            _startWithWindows.ForeColor = Color.FromArgb(246, 244, 250);
        }
        catch (Exception ex)
        {
            _updatingStartupToggle = true;
            _startWithWindows.Checked = !enabled;
            _updatingStartupToggle = false;
            _startWithWindows.ForeColor = Color.FromArgb(255, 150, 140);
            _startWithWindows.Text = "Could not change startup setting: " + ex.Message;
        }
    }

    private void InitializeTray()
    {
        var menu = new ContextMenuStrip();
        _trayStatus.Enabled = false;
        menu.Items.Add(_trayStatus);
        menu.Items.Add(new ToolStripSeparator());
        var showItem = new ToolStripMenuItem("Show PocketDesk");
        showItem.Click += (_, _) => ShowFromTray();
        menu.Items.Add(showItem);
        _trayToggle.Click += async (_, _) =>
        {
            if (_lifetime is null) await StartAgentAsync();
            else StopAgent();
        };
        menu.Items.Add(_trayToggle);
        menu.Items.Add(new ToolStripSeparator());
        var quitItem = new ToolStripMenuItem("Quit PocketDesk");
        quitItem.Click += (_, _) =>
        {
            _allowClose = true;
            StopAgent();
            Close();
        };
        menu.Items.Add(quitItem);
        _tray.Icon = SystemIcons.Application;
        _tray.Text = "PocketDesk host";
        _tray.ContextMenuStrip = menu;
        _tray.DoubleClick += (_, _) => ShowFromTray();
        _tray.Visible = true;
        UpdateTrayStatus();
    }

    private void UpdateTrayStatus()
    {
        var running = _lifetime is not null;
        var status = running ? "PocketDesk listening" : "PocketDesk paused";
        _trayStatus.Text = status;
        _trayToggle.Text = running ? "Pause agent" : "Resume agent";
        _tray.Text = status;
    }

    private void HideToTray()
    {
        if (IsDisposed) return;
        _tray.Visible = true;
        ShowInTaskbar = false;
        Hide();
    }

    private void ShowFromTray()
    {
        if (IsDisposed) return;
        ShowInTaskbar = true;
        if (!Visible) Show();
        if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal;
        Activate();
        BringToFront();
    }

    private void OnFormClosing(object? sender, FormClosingEventArgs e)
    {
        if (_allowClose) return;
        if (e.CloseReason != CloseReason.UserClosing)
        {
            _allowClose = true;
            StopAgent();
            return;
        }
        e.Cancel = true;
        HideToTray();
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
        try { _discoverySender?.Dispose(); } catch { }
        _listener = null;
        _tcpListener = null;
        _discoverySender = null;
        _approvedBluetoothPeers.Clear();
        UpdateTrayStatus();
        if (!IsDisposed)
        {
            _start.Text = "Start PocketDesk agent";
            _start.Enabled = true;
            _status.Text = "Agent stopped";
            _peer.Text = "No phone connected";
            _networkInfo.Text = $"Wi-Fi / Tailscale: port {NetworkPort} · start the agent to show an access code and laptop addresses.";
            _networkCode = "";
            _accessCode.Text = "------";
        }
    }
}
