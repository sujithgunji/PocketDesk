package com.pocketdesk.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.EditorInfo;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.text.InputType;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class MainActivity extends Activity {
    private static final int REQUEST_CONNECT_PERMISSION = 41;
    private static final int REQUEST_ENABLE_BLUETOOTH = 42;
    private static final UUID SERVICE_UUID = UUID.fromString("7c7e0001-5a8c-4d42-9a0c-0f8f7c7e0001");
    private static final int MAX_PACKET_SIZE = 4 * 1024 * 1024;
    private static final int NETWORK_PORT = 47831;

    private static final String PREFS_NAME = "pocketdesk_preferences";
    private static final String PREF_LIGHT_THEME = "light_theme";
    private int bg;
    private int panel;
    private int panelSoft;
    private int accent;
    private int primaryText;
    private int muted;
    private int outline;
    private int primaryButtonText;
    private boolean lightTheme;
    private String visiblePage = "connect";
    private String networkAddressDraft = "";
    private String networkCodeDraft = "";
    private EditText networkHostInput;
    private EditText networkPinInput;

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothSocket socket;
    private Socket tcpSocket;
    private DataInputStream input;
    private DataOutputStream output;
    private final Object outputLock = new Object();
    private final ExecutorService sendQueue = Executors.newSingleThreadExecutor();
    private LinearLayout page;
    private TextView connectionStatus;
    private ImageView screenPreview;
    private FrameLayout fullScreenRoot;
    private LinearLayout inputOverlay;
    private EditText overlayInput;
    private Button overlayModeButton;
    private Button overlayScrollButton;
    private Button overlayTouchModeButton;
    private Button overlaySubmitButton;
    private Button scrollModeButton;
    private Button touchModeButton;
    private Button inputModeButton;
    private EditText normalInput;
    private LinearLayout contextControls;
    private TextView mouseHint;
    private TextView fullScreenStatus;
    private View pointerView;
    private Bitmap lastFrame;
    private String laptopName = "your laptop";
    private boolean connected = false;
    private boolean fullScreen = false;
    private boolean scrollMode = false;
    private boolean mouseHeld = false;
    private boolean promptInputMode = false;
    private float lastPointerX = 0.5f;
    private float lastPointerY = 0.5f;
    private float lastTouchY;
    private float lastTouchX;
    private long lastMoveSentAt;
    private String connectionMode = "Bluetooth";
    private String activeAppName = "Desktop";
    private boolean relativeTouchpad = true;
    private boolean dragStarted = false;
    private boolean rightClickGesture = false;
    private boolean gestureMoved = false;
    private boolean secondTapCandidate = false;
    private long lastTapAt = 0;
    private float lastTapX;
    private float lastTapY;
    private float downTouchX;
    private float downTouchY;
    private final AtomicReference<JSONObject> pendingMouseMove = new AtomicReference<>();
    private final AtomicBoolean mouseMoveQueued = new AtomicBoolean(false);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        lightTheme = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(PREF_LIGHT_THEME, false);
        setTheme(lightTheme ? R.style.AppThemeLight : R.style.AppThemeDark);
        super.onCreate(savedInstanceState);
        applyThemePalette();
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        showConnectPage("Ready to connect");
    }

    private void applyThemePalette() {
        if (lightTheme) {
            bg = Color.rgb(248, 246, 240);
            panel = Color.WHITE;
            panelSoft = Color.rgb(243, 239, 230);
            accent = Color.rgb(151, 111, 31);
            primaryText = Color.rgb(39, 34, 27);
            muted = Color.rgb(111, 102, 88);
            outline = Color.rgb(226, 218, 202);
            primaryButtonText = Color.rgb(39, 34, 27);
            setTheme(R.style.AppThemeLight);
        } else {
            bg = Color.rgb(15, 11, 22);
            panel = Color.rgb(26, 20, 37);
            panelSoft = Color.rgb(37, 28, 52);
            accent = Color.rgb(183, 145, 255);
            primaryText = Color.rgb(247, 243, 255);
            muted = Color.rgb(181, 171, 198);
            outline = Color.rgb(61, 48, 79);
            primaryButtonText = Color.rgb(24, 16, 34);
            setTheme(R.style.AppThemeDark);
        }
        if (getWindow() != null) {
            getWindow().setStatusBarColor(bg);
            getWindow().setNavigationBarColor(bg);
            if (!fullScreen) {
                getWindow().getDecorView().setSystemUiVisibility(lightTheme
                        ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        : 0);
            }
        }
    }

    private void chooseTheme(boolean useLightTheme) {
        if (lightTheme == useLightTheme) return;
        boolean wasFullScreen = fullScreen;
        if ("network".equals(visiblePage)) {
            if (networkHostInput != null) networkAddressDraft = networkHostInput.getText().toString();
            if (networkPinInput != null) networkCodeDraft = networkPinInput.getText().toString();
        }
        lightTheme = useLightTheme;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(PREF_LIGHT_THEME, lightTheme).apply();
        applyThemePalette();
        if (wasFullScreen) {
            exitFullScreen();
            enterFullScreen();
        } else if (connected) {
            showRemotePage();
        } else if ("network".equals(visiblePage)) {
            showNetworkConnectPage(connectionMode);
        } else {
            showConnectPage("Ready to connect");
        }
    }

    private ImageView brandIcon(int sizeDp) {
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setContentDescription("PocketDesk icon");
        icon.setBackground(round(panelSoft, 14));
        icon.setClipToOutline(true);
        icon.setPadding(dp(3), dp(3), dp(3), dp(3));
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return icon;
    }

    private void addThemeSelector(LinearLayout target) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(8), dp(8));
        row.setBackground(surface(panel, 16));
        target.addView(row, matchWrap());
        TextView label = text("APPEARANCE", 11, muted, true);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        Button dark = button("Dark", !lightTheme);
        Button light = button("Light", lightTheme);
        LinearLayout.LayoutParams darkParams = new LinearLayout.LayoutParams(dp(76), dp(40));
        darkParams.leftMargin = dp(5);
        LinearLayout.LayoutParams lightParams = new LinearLayout.LayoutParams(dp(76), dp(40));
        lightParams.leftMargin = dp(5);
        row.addView(dark, darkParams);
        row.addView(light, lightParams);
        dark.setOnClickListener(v -> chooseTheme(false));
        light.setOnClickListener(v -> chooseTheme(true));
    }

    private void showThemeChooser() {
        new AlertDialog.Builder(this)
                .setTitle("Choose appearance")
                .setSingleChoiceItems(new String[]{"Dark · purple and black", "Light · white and gold"}, lightTheme ? 1 : 0,
                        (dialog, which) -> {
                            dialog.dismiss();
                            chooseTheme(which == 1);
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showConnectPage(String status) {
        visiblePage = "connect";
        networkHostInput = null;
        networkPinInput = null;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(24));
        page.setBackgroundColor(bg);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);

        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(brandRow, matchWrap());
        brandRow.addView(brandIcon(44));
        LinearLayout brandTitle = new LinearLayout(this);
        brandTitle.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams brandTitleParams = new LinearLayout.LayoutParams(0, -2, 1);
        brandTitleParams.leftMargin = dp(11);
        brandRow.addView(brandTitle, brandTitleParams);
        brandTitle.addView(text("PocketDesk", 19, primaryText, true));
        brandTitle.addView(text("REMOTE WORKSPACE", 10, accent, true));
        page.addView(space(15));
        addThemeSelector(page);
        page.addView(space(21));
        page.addView(text("Your laptop,\nwithin reach.", 31, primaryText, true));
        page.addView(space(12));
        page.addView(text("See the desktop, move the mouse, and get work done from your phone.", 15, muted, false));
        page.addView(space(21));
        page.addView(text("Choose a connection", 19, primaryText, true));
        page.addView(space(7));
        page.addView(text(status, 13, muted, false));
        page.addView(space(12));

        addConnectionChoice("Bluetooth", "Nearby · paired devices", "Best when you are beside the laptop.", () -> chooseLaptop());
        addConnectionChoice("Wi-Fi", "Same local network", "Fast screen updates when both devices use the same Wi-Fi.", () -> showNetworkConnectPage("Wi-Fi"));
        addConnectionChoice("Internet", "Away from home · Tailscale", "Connect securely from anywhere through your private Tailscale network.", () -> showNetworkConnectPage("Internet"));

        page.addView(space(14));
        LinearLayout note = card();
        note.setBackground(surface(panel, 18));
        page.addView(note, matchWrap());
        note.addView(text("START THE WINDOWS AGENT", 11, accent, true));
        note.addView(space(7));
        note.addView(text("Keep PocketDesk open on the laptop. It listens for Bluetooth and network connections and shows a six-digit access code for network connections.", 14, muted, false));
    }

    private void addConnectionChoice(String name, String subtitle, String detail, Runnable action) {
        LinearLayout choice = card();
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(10);
        page.addView(choice, params);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        choice.addView(titleRow, matchWrap());
        TextView icon = text(name.equals("Bluetooth") ? "BT" : name.equals("Wi-Fi") ? "Wi" : "↗", 16, accent, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(round(panelSoft, 14));
        titleRow.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelsParams.leftMargin = dp(12);
        titleRow.addView(labels, labelsParams);
        labels.addView(text(name, 18, primaryText, true));
        labels.addView(text(subtitle, 12, accent, true));
        choice.addView(space(9));
        choice.addView(text(detail, 14, muted, false));
        choice.addView(space(12));
        Button connect = button(name.equals("Bluetooth") ? "Choose paired laptop" : "Connect over " + name, true);
        choice.addView(connect, matchWrap());
        connect.setOnClickListener(v -> action.run());
        if (name.equals("Bluetooth")) {
            Button settings = button("Open Bluetooth settings", false);
            LinearLayout.LayoutParams settingParams = matchWrap();
            settingParams.topMargin = dp(8);
            choice.addView(settings, settingParams);
            settings.setOnClickListener(v -> startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));
        }
    }

    private void showNetworkConnectPage(String mode) {
        boolean keepDraft = "network".equals(visiblePage) && mode.equals(connectionMode);
        if (!keepDraft) {
            networkAddressDraft = "";
            networkCodeDraft = "";
        }
        visiblePage = "network";
        connectionMode = mode;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(24));
        page.setBackgroundColor(bg);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(topRow, matchWrap());
        Button back = button("‹  Back", false);
        back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        topRow.addView(back, new LinearLayout.LayoutParams(0, dp(46), 1));
        Button appearance = button("Theme", false);
        topRow.addView(appearance);
        appearance.setOnClickListener(v -> showThemeChooser());
        back.setOnClickListener(v -> showConnectPage("Ready to connect"));
        page.addView(space(25));
        page.addView(text(mode.equals("Internet") ? "Connect from anywhere" : "Connect over Wi-Fi", 28, primaryText, true));
        page.addView(space(9));
        page.addView(text(mode.equals("Internet")
                ? "Install Tailscale on the phone and laptop, sign both into the same tailnet, then enter the laptop’s Tailscale IPv4 address. No router port forwarding is needed."
                : "Connect the phone and laptop to the same Wi-Fi. Enter the laptop’s local IPv4 address shown in the Windows agent.", 15, muted, false));
        page.addView(space(22));
        LinearLayout form = card();
        page.addView(form, matchWrap());
        form.addView(text(mode.equals("Internet") ? "LAPTOP TAILSCALE ADDRESS" : "LAPTOP WI-FI ADDRESS", 12, accent, true));
        form.addView(space(8));
        EditText host = edit(mode.equals("Internet") ? "100.x.x.x" : "192.168.1.20", 1);
        host.setText(networkAddressDraft);
        networkHostInput = host;
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(host, new LinearLayout.LayoutParams(-1, dp(50)));
        form.addView(space(14));
        form.addView(text("WINDOWS ACCESS CODE", 12, accent, true));
        form.addView(space(8));
        EditText pin = edit("6-digit code shown on the laptop", 1);
        pin.setText(networkCodeDraft);
        networkPinInput = pin;
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        form.addView(pin, new LinearLayout.LayoutParams(-1, dp(50)));
        page.addView(space(16));
        TextView error = text("", 14, Color.rgb(255, 150, 140), false);
        page.addView(error);
        Button connect = button("Connect to laptop", true);
        page.addView(connect, matchWrap());
        connect.setOnClickListener(v -> {
            String address = host.getText().toString().trim();
            String code = pin.getText().toString().trim();
            if (address.isEmpty() || !code.matches("\\d{6}")) {
                error.setText("Enter a laptop address and the six-digit access code.");
                return;
            }
            connectToNetwork(address, code, mode);
        });
    }

    private void chooseLaptop() {
        if (bluetoothAdapter == null) {
            showConnectPage("Bluetooth is not available on this phone");
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_CONNECT_PERMISSION);
            return;
        }
        try {
            if (!bluetoothAdapter.isEnabled()) {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BLUETOOTH);
                return;
            }
            Set<BluetoothDevice> paired = bluetoothAdapter.getBondedDevices();
            ArrayList<BluetoothDevice> devices = new ArrayList<>();
            for (BluetoothDevice device : paired) devices.add(device);
            if (devices.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle("No paired devices")
                        .setMessage("Pair this phone with your laptop in Bluetooth settings, then come back here.")
                        .setPositiveButton("Open settings", (dialog, which) -> startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)))
                        .setNegativeButton("Not now", null)
                        .show();
                return;
            }
            String[] names = new String[devices.size()];
            for (int i = 0; i < devices.size(); i++) {
                String name = devices.get(i).getName();
                names[i] = name == null || name.isEmpty() ? "Paired device" : name;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Choose your laptop")
                    .setItems(names, (dialog, which) -> connectTo(devices.get(which), names[which]))
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (SecurityException e) {
            showConnectPage("Bluetooth permission is needed");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CONNECT_PERMISSION && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) chooseLaptop();
        else if (requestCode == REQUEST_CONNECT_PERMISSION) showConnectPage("Allow Nearby devices to connect");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ENABLE_BLUETOOTH && resultCode == RESULT_OK) chooseLaptop();
    }

    private void connectTo(BluetoothDevice device, String name) {
        connectionMode = "Bluetooth";
        laptopName = name;
        showConnectPage("Connecting to " + name + "…");
        Thread worker = new Thread(() -> {
            try {
                BluetoothSocket newSocket = device.createRfcommSocketToServiceRecord(SERVICE_UUID);
                newSocket.connect();
                socket = newSocket;
                input = new DataInputStream(newSocket.getInputStream());
                output = new DataOutputStream(newSocket.getOutputStream());
                connected = true;
                runOnUiThread(() -> showRemotePage());
                send("requestScreen");
                readLoop();
            } catch (Exception e) {
                closeConnection();
                runOnUiThread(() -> showConnectPage("Could not connect. Check the Windows agent and try again."));
            }
        }, "pocketdesk-bluetooth");
        worker.start();
    }

    private void connectToNetwork(String address, String code, String mode) {
        connectionMode = mode;
        laptopName = address;
        showConnectPage("Connecting over " + mode + " to " + address + "…");
        Thread worker = new Thread(() -> {
            try {
                Socket newSocket = new Socket();
                newSocket.connect(new InetSocketAddress(address, NETWORK_PORT), 10000);
                newSocket.setTcpNoDelay(true);
                tcpSocket = newSocket;
                input = new DataInputStream(newSocket.getInputStream());
                output = new DataOutputStream(newSocket.getOutputStream());

                JSONObject auth = new JSONObject();
                auth.put("type", "auth");
                auth.put("code", code);
                writePacket(auth);
                JSONObject reply = readPacket();
                if (!reply.optBoolean("ok", false)) throw new SecurityException("Access code was not accepted");
                laptopName = reply.optString("name", address);
                connected = true;
                runOnUiThread(() -> showRemotePage());
                send("requestScreen");
                readLoop();
            } catch (Exception e) {
                closeConnection();
                String message = e instanceof SecurityException
                        ? "Access code not accepted. Check the code on the laptop."
                        : "Could not connect. Check the address, agent, and network.";
                runOnUiThread(() -> showConnectPage(message));
            }
        }, "pocketdesk-" + mode.toLowerCase(java.util.Locale.ROOT));
        worker.start();
    }

    private JSONObject readPacket() throws Exception {
        int size = input.readInt();
        if (size < 1 || size > MAX_PACKET_SIZE) throw new IOException("Invalid message size");
        byte[] bytes = new byte[size];
        input.readFully(bytes);
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private void writePacket(JSONObject message) throws Exception {
        byte[] bytes = message.toString().getBytes(StandardCharsets.UTF_8);
        synchronized (outputLock) {
            output.writeInt(bytes.length);
            output.write(bytes);
            output.flush();
        }
    }

    private void readLoop() {
        try {
            while (connected && input != null) {
                JSONObject message = readPacket();
                String type = message.optString("type", "");
                if ("screen".equals(type)) {
                    byte[] imageBytes = android.util.Base64.decode(message.getString("data"), android.util.Base64.DEFAULT);
                    Bitmap bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length);
                    if (bitmap != null) {
                        lastFrame = bitmap;
                        runOnUiThread(() -> {
                            if (screenPreview != null) screenPreview.setImageBitmap(bitmap);
                        });
                    }
                } else if ("hello".equals(type)) {
                    String hostName = message.optString("name", laptopName);
                    runOnUiThread(() -> {
                        laptopName = hostName;
                            if (connectionStatus != null) connectionStatus.setText(connectionMode + " · " + hostName);
                    });
                } else if ("status".equals(type)) {
                    String value = message.optString("message", "Connected");
                    runOnUiThread(() -> {
                        if (connectionStatus != null) connectionStatus.setText(value);
                    });
                } else if ("apps".equals(type)) {
                    JSONArray apps = message.optJSONArray("apps");
                    runOnUiThread(() -> showInstalledApps(apps));
                } else if ("activeApp".equals(type)) {
                    String name = message.optString("name", "");
                    runOnUiThread(() -> updateActiveApp(name));
                }
            }
        } catch (Exception ignored) {
            closeConnection();
            runOnUiThread(() -> {
                if (fullScreen) {
                    fullScreen = false;
                    fullScreenRoot = null;
                    inputOverlay = null;
                    overlayInput = null;
                    screenPreview = null;
                    restoreNormalWindow();
                }
                showConnectPage("Connection ended");
            });
        }
    }

    private void showRemotePage() {
        visiblePage = "remote";
        fullScreen = false;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(18), dp(16), dp(16));
        page.setBackgroundColor(bg);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(header, matchWrap());
        header.addView(brandIcon(40));
        LinearLayout titleGroup = new LinearLayout(this);
        titleGroup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.leftMargin = dp(10);
        header.addView(titleGroup, titleParams);
        titleGroup.addView(text("PocketDesk", 17, primaryText, true));
        connectionStatus = text(connectionMode + " · " + laptopName, 12, muted, false);
        titleGroup.addView(connectionStatus);
        Button theme = button("Theme", false);
        theme.setTextSize(12);
        header.addView(theme);
        theme.setOnClickListener(v -> showThemeChooser());
        Button disconnect = button("Leave", false);
        disconnect.setTextSize(12);
        LinearLayout.LayoutParams disconnectParams = new LinearLayout.LayoutParams(-2, dp(46));
        disconnectParams.leftMargin = dp(6);
        disconnect.setLayoutParams(disconnectParams);
        disconnect.setOnClickListener(v -> {
            closeConnection();
            showConnectPage("Disconnected");
        });
        header.addView(disconnect);
        page.addView(space(12));

        LinearLayout previewCard = card();
        page.addView(previewCard, matchWrap());
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(surface(lightTheme ? Color.rgb(236, 232, 222) : Color.rgb(9, 7, 14), 14));
        previewCard.addView(frame, new LinearLayout.LayoutParams(-1, dp(230)));
        screenPreview = new ImageView(this);
        screenPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        screenPreview.setContentDescription("Laptop screen. Swipe to move the pointer, tap to click, and double-tap then drag to hold the left button.");
        if (lastFrame != null) screenPreview.setImageBitmap(lastFrame);
        frame.addView(screenPreview, new FrameLayout.LayoutParams(-1, -1));
        pointerView = new View(this);
        GradientDrawable pointer = new GradientDrawable();
        pointer.setShape(GradientDrawable.OVAL);
        pointer.setColor(accent);
        pointer.setStroke(dp(2), primaryText);
        pointerView.setBackground(pointer);
        pointerView.setVisibility(View.GONE);
        frame.addView(pointerView, new FrameLayout.LayoutParams(dp(18), dp(18)));
        screenPreview.setOnTouchListener(this::handleScreenTouch);
        Button expand = button("⛶", false);
        FrameLayout.LayoutParams expandParams = new FrameLayout.LayoutParams(dp(48), dp(44), Gravity.TOP | Gravity.END);
        expandParams.setMargins(0, dp(8), dp(8), 0);
        frame.addView(expand, expandParams);
        expand.setOnClickListener(v -> enterFullScreen());

        mouseHint = text("Touchpad · swipe to move · tap to click · double-tap and drag", 12, muted, false);
        mouseHint.setPadding(dp(3), dp(9), dp(3), dp(2));
        page.addView(mouseHint);
        page.addView(space(7));
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(toolbar, matchWrap());
        addToolButton(toolbar, "Apps", this::requestInstalledApps);
        touchModeButton = addToolButton(toolbar, relativeTouchpad ? "Touchpad" : "Direct", this::toggleTouchMode);
        scrollModeButton = addToolButton(toolbar, scrollMode ? "Scroll on" : "Scroll", this::toggleScrollMode);
        addToolButton(toolbar, "Right click", () -> sendCoordinates("rightClick", lastPointerX, lastPointerY));

        page.addView(space(8));
        contextControls = card();
        contextControls.setPadding(dp(12), dp(10), dp(12), dp(10));
        page.addView(contextControls, matchWrap());
        rebuildContextControls();

        page.addView(space(8));
        LinearLayout composer = card();
        composer.setPadding(dp(10), dp(10), dp(10), dp(10));
        page.addView(composer, matchWrap());
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        composer.addView(inputRow, matchWrap());
        inputModeButton = button(promptInputMode ? "Prompt" : "Text", false);
        inputRow.addView(inputModeButton, new LinearLayout.LayoutParams(dp(82), dp(48)));
        inputModeButton.setOnClickListener(v -> setPromptMode(!promptInputMode));
        normalInput = edit(promptInputMode ? "Prompt for the focused app…" : "Type on laptop…", 2);
        normalInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        normalInput.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        LinearLayout.LayoutParams normalInputParams = new LinearLayout.LayoutParams(0, dp(68), 1);
        normalInputParams.leftMargin = dp(7);
        inputRow.addView(normalInput, normalInputParams);
        Button sendInput = button("Send", true);
        LinearLayout.LayoutParams sendInputParams = new LinearLayout.LayoutParams(-2, dp(48));
        sendInputParams.leftMargin = dp(7);
        sendInputParams.height = dp(48);
        inputRow.addView(sendInput, sendInputParams);
        sendInput.setOnClickListener(v -> submitNormalInput());
        composer.addView(space(5));
        composer.addView(text("Prompts ask for approval on the laptop before they are submitted.", 11, muted, false));
    }

    private void rebuildContextControls() {
        if (contextControls == null) return;
        contextControls.removeAllViews();
        contextControls.addView(text("APP CONTROLS · " + activeAppName.toUpperCase(java.util.Locale.ROOT), 11, accent, true));
        contextControls.addView(space(7));
        android.widget.HorizontalScrollView scroller = new android.widget.HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        scroller.addView(actions);
        contextControls.addView(scroller, matchWrap());
        String name = activeAppName.toLowerCase(java.util.Locale.ROOT);
        if (isAssistant(name)) {
            addContextButton(actions, "Write prompt", () -> {
                setPromptMode(true);
                if (normalInput != null) {
                    normalInput.requestFocus();
                    InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (manager != null) manager.showSoftInput(normalInput, InputMethodManager.SHOW_IMPLICIT);
                } else if (fullScreen) openKeyboardOverlay();
            });
            addContextButton(actions, "New line", () -> send("key", "key", "SHIFT+ENTER"));
        } else if (name.contains("browser") || name.contains("chrome") || name.contains("edge") || name.contains("firefox")) {
            addContextButton(actions, "Back", () -> send("key", "key", "ALT+LEFT"));
            addContextButton(actions, "Forward", () -> send("key", "key", "ALT+RIGHT"));
            addContextButton(actions, "Address", () -> send("key", "key", "CTRL+L"));
            addContextButton(actions, "Refresh", () -> send("key", "key", "CTRL+R"));
        } else if (name.contains("powershell") || name.contains("terminal") || name.equals("cmd")) {
            addContextButton(actions, "Stop", () -> send("key", "key", "CTRL+C"));
            addContextButton(actions, "Clear", () -> send("key", "key", "CTRL+L"));
            addContextButton(actions, "↑", () -> send("key", "key", "ARROWUP"));
            addContextButton(actions, "Enter", () -> send("key", "key", "ENTER"));
        } else if (name.contains("explorer") || name.contains("files")) {
            addContextButton(actions, "Back", () -> send("key", "key", "ALT+LEFT"));
            addContextButton(actions, "Up", () -> send("key", "key", "ALT+UP"));
            addContextButton(actions, "New folder", () -> send("key", "key", "CTRL+SHIFT+N"));
        } else if (name.equals("chat")) {
            addContextButton(actions, "Search", () -> send("key", "key", "CTRL+F"));
            addContextButton(actions, "New line", () -> send("key", "key", "SHIFT+ENTER"));
            addContextButton(actions, "Send", () -> send("key", "key", "ENTER"));
        } else if (name.contains("vs code")) {
            addContextButton(actions, "Save", () -> send("key", "key", "CTRL+S"));
            addContextButton(actions, "Find", () -> send("key", "key", "CTRL+F"));
            addContextButton(actions, "Undo", () -> send("key", "key", "CTRL+Z"));
        } else {
            addContextButton(actions, "Keyboard", () -> {
                if (normalInput != null) {
                    normalInput.requestFocus();
                    InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (manager != null) manager.showSoftInput(normalInput, InputMethodManager.SHOW_IMPLICIT);
                }
            });
            addContextButton(actions, "Prompt", () -> setPromptMode(true));
        }
    }

    private void addContextButton(LinearLayout row, String label, Runnable action) {
        Button item = button(label, false);
        item.setTextSize(12);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(38));
        params.rightMargin = dp(6);
        row.addView(item, params);
        item.setOnClickListener(v -> action.run());
    }

    private boolean isAssistant(String name) {
        return name.contains("chatgpt") || name.contains("claude") || name.contains("perplexity")
                || name.contains("codex") || name.contains("copilot") || name.contains("gemini");
    }

    private String normalizeAppName(String value) {
        String name = value.toLowerCase(java.util.Locale.ROOT);
        if (name.contains("perplexity")) return "Perplexity";
        if (name.contains("claude")) return "Claude";
        if (name.contains("chatgpt") || name.contains("openai")) return "ChatGPT";
        if (name.contains("codex")) return "Codex";
        if (name.contains("copilot")) return "Copilot";
        if (name.contains("gemini")) return "Gemini";
        if (name.contains("powershell") || name.contains("pwsh")) return "PowerShell";
        if (name.contains("windowsterminal") || name.contains("terminal") || name.contains("cmd.exe") || name.contains("command prompt") || name.startsWith("cmd ")) return "Terminal";
        if (name.contains("whatsapp") || name.contains("slack") || name.contains("discord") || name.contains("telegram") || name.contains("msteams")) return "Chat";
        if (name.contains("chrome") || name.contains("msedge") || name.contains("firefox") || name.contains("browser")) return "Browser";
        if (name.contains("explorer")) return "Files";
        if (name.contains("code") || name.contains("visual studio")) return "VS Code";
        return "Desktop";
    }

    private void updateActiveApp(String reportedName) {
        if (reportedName == null || reportedName.trim().isEmpty()) return;
        String normalized = normalizeAppName(reportedName);
        if (normalized.equals(activeAppName)) return;
        activeAppName = normalized;
        if (isAssistant(normalized.toLowerCase(java.util.Locale.ROOT))) setPromptMode(true);
        rebuildContextControls();
        if (fullScreenStatus != null) fullScreenStatus.setText(connectionMode + " · " + activeAppName);
    }

    private void setPromptMode(boolean prompt) {
        promptInputMode = prompt;
        if (inputModeButton != null) inputModeButton.setText(prompt ? "Prompt" : "Text");
        if (normalInput != null) normalInput.setHint(prompt ? "Prompt for the focused app…" : "Type on laptop…");
        if (overlayModeButton != null) overlayModeButton.setText(prompt ? "Prompt" : "Text");
        if (overlayInput != null) overlayInput.setHint(prompt ? "Write a prompt for the focused app…" : "Type into the focused app…");
        if (overlaySubmitButton != null) overlaySubmitButton.setText(prompt ? "Send for laptop approval" : "Send text");
    }

    private void submitNormalInput() {
        if (normalInput == null) return;
        String value = normalInput.getText().toString().trim();
        if (value.isEmpty()) return;
        send(promptInputMode ? "prompt" : "type", "text", value);
        normalInput.setText("");
        hideKeyboard(normalInput);
        if (connectionStatus != null && promptInputMode) connectionStatus.setText("Prompt sent · waiting for laptop approval");
    }

    private void addKeyButton(LinearLayout row, String label, String key) {
        Button button = button(label, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
        params.leftMargin = dp(3);
        params.rightMargin = dp(3);
        row.addView(button, params);
        button.setOnClickListener(v -> send("key", "key", key));
    }

    private Button addToolButton(LinearLayout row, String label, Runnable action) {
        Button tool = button(label, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(43), 1);
        params.leftMargin = dp(3);
        params.rightMargin = dp(3);
        row.addView(tool, params);
        tool.setTextSize(12);
        tool.setOnClickListener(v -> action.run());
        return tool;
    }

    private void requestInstalledApps() {
        if (!connected) return;
        if (connectionStatus != null) connectionStatus.setText("Loading apps from laptop…");
        send("listApps");
    }

    private void showInstalledApps(JSONArray apps) {
        if (apps == null || apps.length() == 0) {
            new AlertDialog.Builder(this)
                    .setTitle("No Start menu apps found")
                    .setMessage("Add a shortcut to the Windows Start menu, then try again.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        String[] names = new String[apps.length()];
        String[] ids = new String[apps.length()];
        try {
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.getJSONObject(i);
                names[i] = app.optString("name", "App");
                ids[i] = app.optString("id", "");
            }
        } catch (Exception ignored) { return; }
        new AlertDialog.Builder(this)
                .setTitle("Open an app on " + laptopName)
                .setItems(names, (dialog, which) -> {
                    activeAppName = normalizeAppName(names[which]);
                    setPromptMode(isAssistant(activeAppName.toLowerCase(java.util.Locale.ROOT)));
                    rebuildContextControls();
                    if (fullScreenStatus != null) fullScreenStatus.setText(connectionMode + " · " + activeAppName);
                    send("openApp", "appId", ids[which]);
                    if (connectionStatus != null) connectionStatus.setText("Opening " + activeAppName + " · " + connectionMode);
                })
                .setNegativeButton("Cancel", null)
                .show();
        if (connectionStatus != null) connectionStatus.setText(connectionMode + " · " + laptopName);
    }

    private void toggleScrollMode() {
        scrollMode = !scrollMode;
        String label = scrollMode ? "Scrolling" : "Scroll";
        if (scrollModeButton != null) scrollModeButton.setText(label);
        if (overlayScrollButton != null) overlayScrollButton.setText(label);
        if (mouseHint != null) mouseHint.setText(scrollMode
                ? "Scroll mode · swipe vertically over the laptop screen"
                : relativeTouchpad
                ? "Touchpad · swipe to move · tap to click · double-tap and drag"
                : "Direct · tap to move and click · double-tap and drag");
    }

    private void toggleTouchMode() {
        relativeTouchpad = !relativeTouchpad;
        if (touchModeButton != null) touchModeButton.setText(relativeTouchpad ? "Touchpad" : "Direct");
        if (overlayTouchModeButton != null) overlayTouchModeButton.setText(relativeTouchpad ? "Touchpad" : "Direct");
        if (mouseHint != null) mouseHint.setText(relativeTouchpad
                ? "Touchpad · swipe to move · tap to click · double-tap and drag"
                : "Direct · tap to move and click · double-tap and drag");
    }

    private float[] screenCoordinates(float touchX, float touchY, int viewW, int viewH) {
        if (lastFrame == null || viewW <= 0 || viewH <= 0) return null;
        float scale = Math.min((float) viewW / lastFrame.getWidth(), (float) viewH / lastFrame.getHeight());
        float displayW = lastFrame.getWidth() * scale;
        float displayH = lastFrame.getHeight() * scale;
        float left = (viewW - displayW) / 2f;
        float top = (viewH - displayH) / 2f;
        float x = (touchX - left) / displayW;
        float y = (touchY - top) / displayH;
        if (x < 0 || x > 1 || y < 0 || y > 1) return null;
        lastPointerX = x;
        lastPointerY = y;
        updatePointerIndicator();
        return new float[]{x, y};
    }

    private void updatePointerIndicator() {
        if (pointerView == null || screenPreview == null || lastFrame == null) return;
        int viewW = screenPreview.getWidth();
        int viewH = screenPreview.getHeight();
        if (viewW <= 0 || viewH <= 0) return;
        float scale = Math.min((float) viewW / lastFrame.getWidth(), (float) viewH / lastFrame.getHeight());
        float displayW = lastFrame.getWidth() * scale;
        float displayH = lastFrame.getHeight() * scale;
        float left = (viewW - displayW) / 2f;
        float top = (viewH - displayH) / 2f;
        pointerView.setX(left + lastPointerX * displayW - dp(9));
        pointerView.setY(top + lastPointerY * displayH - dp(9));
        pointerView.setVisibility(View.VISIBLE);
    }

    private boolean handleScreenTouch(View view, MotionEvent event) {
        long now = event.getEventTime();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downTouchX = event.getX();
                downTouchY = event.getY();
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                lastMoveSentAt = now;
                dragStarted = false;
                gestureMoved = false;
                rightClickGesture = false;
                ViewConfiguration config = ViewConfiguration.get(this);
                secondTapCandidate = lastTapAt > 0
                        && now - lastTapAt <= ViewConfiguration.getDoubleTapTimeout()
                        && Math.hypot(event.getX() - lastTapX, event.getY() - lastTapY) <= config.getScaledDoubleTapSlop();
                if (secondTapCandidate) lastTapAt = 0;
                if (!relativeTouchpad) {
                    float[] directPoint = screenCoordinates(event.getX(), event.getY(), view.getWidth(), view.getHeight());
                    if (directPoint != null) sendCoordinates("mouseMove", directPoint[0], directPoint[1]);
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() >= 2 && !scrollMode) {
                    rightClickGesture = true;
                    secondTapCandidate = false;
                    lastTapAt = 0;
                    sendCoordinates("rightClick", lastPointerX, lastPointerY);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (scrollMode) {
                    int delta = Math.round((lastTouchY - event.getY()) * 2.5f);
                    if (Math.abs(delta) >= 8) send("scroll", "delta", delta);
                    lastTouchY = event.getY();
                    return true;
                }
                if (rightClickGesture) return true;
                float moveX;
                float moveY;
                if (relativeTouchpad) {
                    float stepX = event.getX() - lastTouchX;
                    float stepY = event.getY() - lastTouchY;
                    lastPointerX = Math.max(0, Math.min(1, lastPointerX + stepX * 2.6f / Math.max(1, view.getWidth())));
                    lastPointerY = Math.max(0, Math.min(1, lastPointerY + stepY * 2.6f / Math.max(1, view.getHeight())));
                    updatePointerIndicator();
                    moveX = lastPointerX;
                    moveY = lastPointerY;
                } else {
                    float[] point = screenCoordinates(event.getX(), event.getY(), view.getWidth(), view.getHeight());
                    if (point == null) return true;
                    moveX = point[0];
                    moveY = point[1];
                }
                float distance = (float) Math.hypot(event.getX() - downTouchX, event.getY() - downTouchY);
                if (distance > ViewConfiguration.get(this).getScaledTouchSlop()) gestureMoved = true;
                if (secondTapCandidate && gestureMoved && !dragStarted) {
                    send("mouseDown");
                    mouseHeld = true;
                    dragStarted = true;
                }
                if (now - lastMoveSentAt >= 18) {
                    sendCoordinates("mouseMove", moveX, moveY);
                    lastMoveSentAt = now;
                }
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (!scrollMode && !rightClickGesture && !dragStarted && !gestureMoved) {
                    if (relativeTouchpad) sendCoordinates("click", lastPointerX, lastPointerY);
                    else {
                        float[] point = screenCoordinates(event.getX(), event.getY(), view.getWidth(), view.getHeight());
                        if (point != null) sendCoordinates("click", point[0], point[1]);
                    }
                    lastTapAt = now;
                    lastTapX = event.getX();
                    lastTapY = event.getY();
                } else {
                    lastTapAt = 0;
                }
                if (mouseHeld) {
                    send("mouseUp");
                    mouseHeld = false;
                }
                dragStarted = false;
                rightClickGesture = false;
                secondTapCandidate = false;
                gestureMoved = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mouseHeld) {
                    send("mouseUp");
                    mouseHeld = false;
                }
                dragStarted = false;
                rightClickGesture = false;
                secondTapCandidate = false;
                gestureMoved = false;
                lastTapAt = 0;
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onPause() {
        if (mouseHeld) {
            send("mouseUp");
            mouseHeld = false;
        }
        dragStarted = false;
        rightClickGesture = false;
        secondTapCandidate = false;
        gestureMoved = false;
        lastTapAt = 0;
        super.onPause();
    }

    private void enterFullScreen() {
        if (screenPreview == null || fullScreen) return;
        fullScreen = true;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN);

        ViewGroup oldParent = (ViewGroup) screenPreview.getParent();
        if (oldParent != null) oldParent.removeView(screenPreview);
        if (pointerView != null && pointerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) pointerView.getParent()).removeView(pointerView);
        }
        fullScreenRoot = new FrameLayout(this);
        fullScreenRoot.setBackgroundColor(Color.BLACK);
        fullScreenRoot.addView(screenPreview, new FrameLayout.LayoutParams(-1, -1));
        if (pointerView != null) {
            fullScreenRoot.addView(pointerView, new FrameLayout.LayoutParams(dp(18), dp(18)));
            updatePointerIndicator();
        }

        inputOverlay = card();
        GradientDrawable overlayBorder = round(panel, 20);
        overlayBorder.setStroke(dp(1), outline);
        inputOverlay.setBackground(overlayBorder);
        inputOverlay.setVisibility(View.GONE);
        LinearLayout overlayTop = new LinearLayout(this);
        overlayTop.setGravity(Gravity.CENTER_VERTICAL);
        inputOverlay.addView(overlayTop, matchWrap());
        overlayModeButton = button(promptInputMode ? "Prompt" : "Text", false);
        overlayTop.addView(overlayModeButton);
        overlayModeButton.setOnClickListener(v -> setPromptMode(!promptInputMode));
        Button doneTyping = button("Hide keyboard", false);
        LinearLayout.LayoutParams doneParams = new LinearLayout.LayoutParams(-2, dp(46));
        doneParams.leftMargin = dp(8);
        overlayTop.addView(doneTyping, doneParams);
        doneTyping.setOnClickListener(v -> closeKeyboardOverlay());

        overlayInput = edit(promptInputMode ? "Write a prompt for the focused app…" : "Type into the focused app…", 3);
        overlayInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        overlayInput.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        LinearLayout quickKeys = new LinearLayout(this);
        quickKeys.setOrientation(LinearLayout.HORIZONTAL);
        inputOverlay.addView(quickKeys, matchWrap());
        addKeyButton(quickKeys, "ESC", "ESCAPE");
        addKeyButton(quickKeys, "TAB", "TAB");
        addKeyButton(quickKeys, "ENTER", "ENTER");
        addKeyButton(quickKeys, "⌫", "BACKSPACE");
        inputOverlay.addView(space(8));
        inputOverlay.addView(overlayInput, new LinearLayout.LayoutParams(-1, dp(84)));
        inputOverlay.addView(space(8));
        overlaySubmitButton = button(promptInputMode ? "Send for laptop approval" : "Send text", true);
        inputOverlay.addView(overlaySubmitButton, matchWrap());
        overlaySubmitButton.setOnClickListener(v -> submitOverlayInput());
        FrameLayout.LayoutParams inputParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        inputParams.setMargins(dp(12), 0, dp(12), dp(76));
        fullScreenRoot.addView(inputOverlay, inputParams);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(4), dp(4), dp(4), dp(4));
        toolbar.setBackground(surface(panel, 17));
        FrameLayout.LayoutParams toolbarParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        toolbarParams.setMargins(dp(12), 0, dp(76), dp(12));
        overlayTouchModeButton = addDockButton(toolbar, relativeTouchpad ? "Touchpad" : "Direct", this::toggleTouchMode);
        overlayScrollButton = addDockButton(toolbar, scrollMode ? "Scrolling" : "Scroll", this::toggleScrollMode);
        Button more = addDockButton(toolbar, "More", () -> {});
        more.setOnClickListener(v -> {
            android.widget.PopupMenu menu = new android.widget.PopupMenu(this, more);
            menu.getMenu().add("Open app").setOnMenuItemClickListener(item -> { requestInstalledApps(); return true; });
            menu.getMenu().add("Right click").setOnMenuItemClickListener(item -> { sendCoordinates("rightClick", lastPointerX, lastPointerY); return true; });
            menu.getMenu().add("Appearance").setOnMenuItemClickListener(item -> { showThemeChooser(); return true; });
            String app = activeAppName.toLowerCase(java.util.Locale.ROOT);
            if (isAssistant(app)) {
                menu.getMenu().add("Write prompt").setOnMenuItemClickListener(item -> { setPromptMode(true); openKeyboardOverlay(); return true; });
                menu.getMenu().add("New line").setOnMenuItemClickListener(item -> { send("key", "key", "SHIFT+ENTER"); return true; });
            } else if (app.contains("browser")) {
                menu.getMenu().add("Back").setOnMenuItemClickListener(item -> { send("key", "key", "ALT+LEFT"); return true; });
                menu.getMenu().add("Forward").setOnMenuItemClickListener(item -> { send("key", "key", "ALT+RIGHT"); return true; });
                menu.getMenu().add("Address bar").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+L"); return true; });
                menu.getMenu().add("Refresh").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+R"); return true; });
            } else if (app.contains("terminal") || app.contains("powershell")) {
                menu.getMenu().add("Stop command").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+C"); return true; });
                menu.getMenu().add("Clear view").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+L"); return true; });
            } else if (app.equals("chat")) {
                menu.getMenu().add("Search").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+F"); return true; });
                menu.getMenu().add("Send message").setOnMenuItemClickListener(item -> { send("key", "key", "ENTER"); return true; });
            } else if (app.contains("vs code")) {
                menu.getMenu().add("Save").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+S"); return true; });
                menu.getMenu().add("Find").setOnMenuItemClickListener(item -> { send("key", "key", "CTRL+F"); return true; });
            }
            menu.getMenu().add("Leave full screen").setOnMenuItemClickListener(item -> { exitFullScreen(); return true; });
            menu.show();
        });
        fullScreenRoot.addView(toolbar, toolbarParams);

        LinearLayout statusChip = new LinearLayout(this);
        statusChip.setGravity(Gravity.CENTER_VERTICAL);
        statusChip.setPadding(dp(12), dp(7), dp(7), dp(7));
        statusChip.setBackground(surface(panel, 16));
        TextView fullStatus = text(connectionMode + " · " + activeAppName, 12, primaryText, true);
        fullScreenStatus = fullStatus;
        statusChip.addView(fullStatus, new LinearLayout.LayoutParams(0, -2, 1));
        Button exit = button("×", false);
        exit.setMinWidth(dp(38));
        exit.setPadding(0, 0, 0, 0);
        statusChip.addView(exit, new LinearLayout.LayoutParams(dp(38), dp(38)));
        exit.setOnClickListener(v -> exitFullScreen());
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        statusParams.setMargins(dp(12), dp(12), dp(12), 0);
        fullScreenRoot.addView(statusChip, statusParams);

        Button keyboard = button("⌨", false);
        keyboard.setTextSize(22);
        keyboard.setMinWidth(dp(56));
        keyboard.setPadding(0, 0, 0, 0);
        GradientDrawable keyboardBorder = round(panel, 16);
        keyboardBorder.setStroke(dp(2), accent);
        keyboard.setBackground(keyboardBorder);
        keyboard.setContentDescription("Open keyboard");
        keyboard.setOnClickListener(v -> openKeyboardOverlay());
        FrameLayout.LayoutParams keyboardParams = new FrameLayout.LayoutParams(dp(58), dp(50), Gravity.BOTTOM | Gravity.END);
        keyboardParams.setMargins(0, 0, dp(12), dp(12));
        fullScreenRoot.addView(keyboard, keyboardParams);
        setContentView(fullScreenRoot);
    }

    private Button addDockButton(LinearLayout row, String label, Runnable action) {
        Button item = button(label, false);
        item.setTextSize(12);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(42));
        params.leftMargin = dp(3);
        params.rightMargin = dp(3);
        row.addView(item, params);
        item.setOnClickListener(v -> action.run());
        return item;
    }

    private void openKeyboardOverlay() {
        if (inputOverlay == null || overlayInput == null) return;
        inputOverlay.setVisibility(View.VISIBLE);
        overlayInput.requestFocus();
        InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.showSoftInput(overlayInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void submitOverlayInput() {
        if (overlayInput == null) return;
        String value = overlayInput.getText().toString().trim();
        if (value.isEmpty()) return;
        send(promptInputMode ? "prompt" : "type", "text", value);
        overlayInput.setText("");
        if (overlaySubmitButton != null) overlaySubmitButton.setText(promptInputMode ? "Send for laptop approval" : "Send text");
        if (connectionStatus != null && promptInputMode) connectionStatus.setText("Prompt sent · waiting for laptop approval");
        closeKeyboardOverlay();
    }

    private void closeKeyboardOverlay() {
        if (overlayInput != null) hideKeyboard(overlayInput);
        if (inputOverlay != null) inputOverlay.setVisibility(View.GONE);
    }

    private void exitFullScreen() {
        if (!fullScreen) return;
        closeKeyboardOverlay();
        if (fullScreenRoot != null && screenPreview != null && screenPreview.getParent() == fullScreenRoot) {
            fullScreenRoot.removeView(screenPreview);
        }
        if (fullScreenRoot != null && pointerView != null && pointerView.getParent() == fullScreenRoot) {
            fullScreenRoot.removeView(pointerView);
        }
        fullScreenRoot = null;
        inputOverlay = null;
        overlayInput = null;
        overlayModeButton = null;
        overlayScrollButton = null;
        overlayTouchModeButton = null;
        overlaySubmitButton = null;
        fullScreenStatus = null;
        screenPreview = null;
        pointerView = null;
        fullScreen = false;
        restoreNormalWindow();
        showRemotePage();
    }

    private void restoreNormalWindow() {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        applyThemePalette();
    }

    @Override
    public void onBackPressed() {
        if (inputOverlay != null && inputOverlay.getVisibility() == View.VISIBLE) {
            closeKeyboardOverlay();
        } else if (fullScreen) {
            exitFullScreen();
        } else {
            super.onBackPressed();
        }
    }

    private void send(String type) {
        JSONObject message = new JSONObject();
        try { message.put("type", type); } catch (Exception ignored) {}
        send(message);
    }

    private void send(String type, String key, String value) {
        JSONObject message = new JSONObject();
        try {
            message.put("type", type);
            message.put(key, value);
        } catch (Exception ignored) {}
        send(message);
    }

    private void send(String type, String key, int value) {
        JSONObject message = new JSONObject();
        try {
            message.put("type", type);
            message.put(key, value);
        } catch (Exception ignored) {}
        send(message);
    }

    private void sendCoordinates(String type, float x, float y) {
        JSONObject message = new JSONObject();
        try {
            message.put("type", type);
            message.put("x", x);
            message.put("y", y);
        } catch (Exception ignored) {}
        send(message);
    }

    private void send(JSONObject message) {
        if ("mouseMove".equals(message.optString("type", ""))) {
            pendingMouseMove.set(message);
            if (mouseMoveQueued.compareAndSet(false, true)) {
                try { sendQueue.execute(this::flushLatestMouseMove); }
                catch (Exception ignored) { mouseMoveQueued.set(false); }
            }
            return;
        }
        try {
            sendQueue.execute(() -> {
                try { writePacket(message); } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }

    private void flushLatestMouseMove() {
        while (true) {
            JSONObject latest = pendingMouseMove.getAndSet(null);
            if (latest != null) {
                try { writePacket(latest); } catch (Exception ignored) {}
            }
            mouseMoveQueued.set(false);
            if (pendingMouseMove.get() == null || !mouseMoveQueued.compareAndSet(false, true)) return;
        }
    }

    private void closeConnection() {
        connected = false;
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        try { if (tcpSocket != null) tcpSocket.close(); } catch (IOException ignored) {}
        socket = null;
        tcpSocket = null;
        input = null;
        output = null;
    }

    private void hideKeyboard(View view) {
        InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    private LinearLayout card() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(17), dp(17), dp(17), dp(17));
        view.setBackground(surface(panel, 20));
        return view;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String label, boolean primary) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(14);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setMinHeight(dp(46));
        view.setPadding(dp(12), 0, dp(12), 0);
        view.setTextColor(primary ? primaryButtonText : primaryText);
        view.setBackground(primary ? round(accent, 14) : surface(panelSoft, 14));
        return view;
    }

    private EditText edit(String hint, int lines) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setTextColor(primaryText);
        view.setHintTextColor(muted);
        view.setTextSize(15);
        view.setSingleLine(lines == 1);
        if (lines > 1) {
            view.setGravity(Gravity.TOP | Gravity.START);
            view.setMinLines(lines);
        }
        view.setPadding(dp(13), dp(11), dp(13), dp(11));
        view.setBackground(surface(panelSoft, 13));
        return view;
    }

    private GradientDrawable surface(int color, int radius) {
        GradientDrawable drawable = round(color, radius);
        drawable.setStroke(dp(1), outline);
        return drawable;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private View space(int height) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(height)));
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        closeConnection();
        sendQueue.shutdownNow();
        super.onDestroy();
    }
}
