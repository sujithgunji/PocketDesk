package com.pocketdesk.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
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
import android.view.animation.DecelerateInterpolator;
import android.text.InputType;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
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
    private static final int NETWORK_DISCOVERY_PORT = 47832;

    private static final String PREFS_NAME = "pocketdesk_preferences";
    private static final String PREF_LIGHT_THEME = "light_theme";
    private static final String PREF_DEVICE_ID = "network_device_id";
    private static final String PREF_REMEMBERED_HOST_ID = "remembered_host_id";
    private static final String PREF_REMEMBERED_HOST_NAME = "remembered_host_name";
    private static final String PREF_REMEMBERED_HOST_ADDRESS = "remembered_host_address";
    private static final String PREF_REMEMBERED_HOST_MODE = "remembered_host_mode";
    private static final String PREF_REMEMBERED_DEVICE_TOKEN = "remembered_device_token";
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
    private View screenPlaceholder;
    private FrameLayout fullScreenRoot;
    private LinearLayout inputOverlay;
    private EditText overlayInput;
    private Button overlayModeButton;
    private Button overlayTouchModeButton;
    private Button overlaySubmitButton;
    private Button touchModeButton;
    private Button inputModeButton;
    private EditText normalInput;
    private LinearLayout contextControls;
    private TextView mouseHint;
    private TextView fullScreenStatus;
    private TextView composerHint;
    private String composerDraft = "";
    private int connectionChoiceAnimationIndex;
    private View pointerView;
    private Bitmap lastFrame;
    private String laptopName = "your laptop";
    private boolean connected = false;
    private boolean fullScreen = false;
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
        getOrCreateDeviceId();
        applyThemePalette();
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        showConnectPage("Ready to connect");
    }

    private void applyThemePalette() {
        if (lightTheme) {
            bg = Color.rgb(247, 245, 240);
            panel = Color.WHITE;
            panelSoft = Color.rgb(238, 235, 228);
            accent = Color.rgb(154, 115, 64);
            primaryText = Color.rgb(42, 41, 38);
            muted = Color.rgb(112, 110, 103);
            outline = Color.rgb(220, 216, 207);
            primaryButtonText = Color.rgb(255, 252, 246);
            setTheme(R.style.AppThemeLight);
        } else {
            bg = Color.rgb(15, 16, 21);
            panel = Color.rgb(25, 26, 33);
            panelSoft = Color.rgb(33, 34, 42);
            accent = Color.rgb(169, 149, 194);
            primaryText = Color.rgb(239, 237, 242);
            muted = Color.rgb(159, 157, 168);
            outline = Color.rgb(57, 58, 69);
            primaryButtonText = Color.rgb(30, 27, 35);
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
        icon.setBackground(glassSurface(panelSoft, 14));
        icon.setClipToOutline(true);
        icon.setPadding(dp(3), dp(3), dp(3), dp(3));
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return icon;
    }

    private LinearLayout themeSelector() {
        LinearLayout segment = new LinearLayout(this);
        segment.setGravity(Gravity.CENTER);
        segment.setPadding(dp(3), dp(3), dp(3), dp(3));
        segment.setBackground(glassSurface(panel, 14));
        LinearLayout.LayoutParams selectorParams = new LinearLayout.LayoutParams(-2, dp(46));

        Button dark = themeIconButton(R.drawable.ic_moon, "Dark theme", !lightTheme);
        Button light = themeIconButton(R.drawable.ic_sun, "Light theme", lightTheme);
        segment.addView(dark, new LinearLayout.LayoutParams(dp(40), dp(40)));
        segment.addView(light, new LinearLayout.LayoutParams(dp(40), dp(40)));
        dark.setOnClickListener(v -> chooseTheme(false));
        light.setOnClickListener(v -> chooseTheme(true));
        segment.setLayoutParams(selectorParams);
        return segment;
    }

    private Button themeIconButton(int iconResource, String description, boolean selected) {
        Button choice = iconButton(iconResource, description, false);
        choice.setPadding(0, 0, 0, 0);
        choice.setBackground(rippleSurface(selected ? accent : panelSoft, 12));
        Drawable icon = choice.getCompoundDrawables()[0];
        if (icon != null) icon.setTint(selected ? primaryButtonText : muted);
        return choice;
    }

    private void showThemeChooser() {
        LinearLayout choices = new LinearLayout(this);
        choices.setGravity(Gravity.CENTER);
        choices.setPadding(dp(10), dp(10), dp(10), dp(10));
        choices.setBackground(glassSurface(panel, 18));
        Button dark = themeIconButton(R.drawable.ic_moon, "Dark theme", !lightTheme);
        Button light = themeIconButton(R.drawable.ic_sun, "Light theme", lightTheme);
        LinearLayout.LayoutParams darkParams = new LinearLayout.LayoutParams(dp(52), dp(52));
        darkParams.rightMargin = dp(8);
        choices.addView(dark, darkParams);
        choices.addView(light, new LinearLayout.LayoutParams(dp(52), dp(52)));
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        dialog.setView(choices, dp(10), dp(10), dp(10), dp(10));
        dark.setOnClickListener(v -> { dialog.dismiss(); chooseTheme(false); });
        light.setOnClickListener(v -> { dialog.dismiss(); chooseTheme(true); });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(-2, -2);
        }
        animateDialogIn(dialog);
    }

    private void showConnectPage(String status) {
        visiblePage = "connect";
        connectionChoiceAnimationIndex = 0;
        networkHostInput = null;
        networkPinInput = null;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(22), dp(22), dp(22));
        page.setBackground(pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(page);
        setContentView(scroll);
        animatePageIn(scroll);

        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(brandRow, matchWrap());
        brandRow.addView(brandIcon(40));
        LinearLayout brandTitle = new LinearLayout(this);
        brandTitle.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams brandTitleParams = new LinearLayout.LayoutParams(0, -2, 1);
        brandTitleParams.leftMargin = dp(12);
        brandRow.addView(brandTitle, brandTitleParams);
        brandTitle.addView(text("PocketDesk", 18, primaryText, true));
        brandTitle.addView(text("Android remote desktop", 12, muted, false));
        LinearLayout.LayoutParams themeParams = new LinearLayout.LayoutParams(-2, -2);
        themeParams.leftMargin = dp(8);
        brandRow.addView(themeSelector(), themeParams);
        page.addView(space(23));
        page.addView(text("Connect your laptop", 25, primaryText, true));
        page.addView(space(5));
        page.addView(text("Choose how this phone reaches your PC.", 14, muted, false));
        if (!"Ready to connect".equals(status)) {
            page.addView(space(14));
            TextView statusView = text(status, 13, primaryText, false);
            statusView.setPadding(dp(12), dp(11), dp(12), dp(11));
            statusView.setBackground(surface(panelSoft, 12));
            page.addView(statusView, matchWrap());
        }
        android.content.SharedPreferences preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String rememberedToken = preferences.getString(PREF_REMEMBERED_DEVICE_TOKEN, "");
        String rememberedAddress = preferences.getString(PREF_REMEMBERED_HOST_ADDRESS, "");
        String rememberedName = preferences.getString(PREF_REMEMBERED_HOST_NAME, "My laptop");
        String rememberedMode = preferences.getString(PREF_REMEMBERED_HOST_MODE, "Wi-Fi");
        if (!rememberedToken.isEmpty() && !rememberedAddress.isEmpty()) {
            page.addView(space(15));
            addConnectionChoice("Reconnect to " + rememberedName,
                    "Previously approved · " + rememberedMode + " · no code needed",
                    R.drawable.ic_monitor, this::reconnectRememberedHost);
        }
        page.addView(space(23));
        page.addView(sectionLabel("CONNECTION"));
        page.addView(space(9));
        addConnectionChoice("Bluetooth", "Nearby · paired devices", R.drawable.ic_bluetooth, () -> chooseLaptop());
        addConnectionChoice("Wi-Fi", "Same network · faster screen updates", R.drawable.ic_wifi, () -> showNetworkConnectPage("Wi-Fi"));
        addConnectionChoice("Internet", "Tailscale · connect from anywhere", R.drawable.ic_public, () -> showNetworkConnectPage("Internet"));

        Button settings = button("Bluetooth pairing settings", false);
        settings.setTextSize(13);
        settings.setBackground(rippleSurface(bg, 12));
        LinearLayout.LayoutParams settingsParams = matchWrap();
        settingsParams.topMargin = dp(5);
        page.addView(settings, settingsParams);
        settings.setOnClickListener(v -> startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));

        page.addView(space(18));
        LinearLayout note = new LinearLayout(this);
        note.setGravity(Gravity.CENTER_VERTICAL);
        note.setPadding(dp(13), dp(12), dp(13), dp(12));
        note.setBackground(glassSurface(panel, 14));
        page.addView(note, matchWrap());
        ImageView agentIcon = iconView(R.drawable.ic_monitor, 21, "Windows agent");
        note.addView(agentIcon, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView help = text("On Windows, open the PocketDesk agent and keep it running. It shows the address and access code for network connections.", 13, muted, false);
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(0, -2, 1);
        helpParams.leftMargin = dp(10);
        note.addView(help, helpParams);
    }

    private void addConnectionChoice(String name, String subtitle, int iconResource, Runnable action) {
        LinearLayout choice = new LinearLayout(this);
        choice.setOrientation(LinearLayout.HORIZONTAL);
        choice.setGravity(Gravity.CENTER_VERTICAL);
        choice.setPadding(dp(13), dp(12), dp(12), dp(12));
        choice.setMinimumHeight(dp(72));
        choice.setBackground(glassRippleSurface(panel, 14));
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(8);
        page.addView(choice, params);
        FrameLayout iconTile = new FrameLayout(this);
        iconTile.setBackground(glassSurface(panelSoft, 12));
        choice.addView(iconTile, new LinearLayout.LayoutParams(dp(44), dp(44)));
        ImageView icon = iconView(iconResource, 22, name);
        iconTile.addView(icon, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelsParams.leftMargin = dp(12);
        choice.addView(labels, labelsParams);
        labels.addView(text(name, 16, primaryText, true));
        labels.addView(text(subtitle, 12, muted, false));
        ImageView arrow = iconView(R.drawable.ic_arrow_forward, 18, "Open " + name + " connection");
        choice.addView(arrow, new LinearLayout.LayoutParams(dp(24), dp(24)));
        choice.setContentDescription(name + ". " + subtitle);
        choice.setOnClickListener(v -> action.run());
        animateTileIn(choice, connectionChoiceAnimationIndex++ * 55L);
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
        page.setPadding(dp(22), dp(20), dp(22), dp(22));
        page.setBackground(pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);
        animatePageIn(scroll);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(topRow, matchWrap());
        Button back = iconButton(R.drawable.ic_arrow_back, "Back", false);
        topRow.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout titleGroup = new LinearLayout(this);
        titleGroup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.leftMargin = dp(10);
        topRow.addView(titleGroup, titleParams);
        titleGroup.addView(text(mode, 17, primaryText, true));
        titleGroup.addView(text(mode.equals("Internet") ? "Private Tailscale connection" : "Local network connection", 12, muted, false));
        topRow.addView(themeSelector());
        back.setOnClickListener(v -> showConnectPage("Ready to connect"));
        page.addView(space(26));
        page.addView(text(mode.equals("Internet") ? "Connect from anywhere" : "Connect over Wi-Fi", 25, primaryText, true));
        page.addView(space(6));
        page.addView(text(mode.equals("Internet")
                ? "Join the same Tailscale network on your phone and laptop."
                : "Use the same Wi-Fi network on your phone and laptop.", 14, muted, false));
        page.addView(space(20));
        LinearLayout form = card();
        page.addView(form, matchWrap());
        form.setPadding(dp(16), dp(16), dp(16), dp(16));
        form.addView(text(mode.equals("Internet") ? "Laptop Tailscale address" : "Laptop Wi-Fi address", 13, primaryText, true));
        form.addView(space(7));
        form.addView(text(mode.equals("Internet") ? "For example, 100.x.x.x" : "IPv4 address shown in the Windows agent", 12, muted, false));
        form.addView(space(8));
        EditText host = edit(mode.equals("Internet") ? "100.x.x.x" : "192.168.1.20", 1);
        host.setText(networkAddressDraft);
        networkHostInput = host;
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(host, new LinearLayout.LayoutParams(-1, dp(50)));
        form.addView(space(17));
        form.addView(text("Six-digit access code", 13, primaryText, true));
        form.addView(space(8));
        EditText pin = edit("6-digit code shown on the laptop", 1);
        pin.setText(networkCodeDraft);
        networkPinInput = pin;
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        form.addView(pin, new LinearLayout.LayoutParams(-1, dp(50)));
        page.addView(space(14));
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
        connectToNetwork(address, code, mode, "", "");
    }

    private void reconnectRememberedHost() {
        android.content.SharedPreferences preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String address = preferences.getString(PREF_REMEMBERED_HOST_ADDRESS, "");
        String mode = preferences.getString(PREF_REMEMBERED_HOST_MODE, "Wi-Fi");
        String hostId = preferences.getString(PREF_REMEMBERED_HOST_ID, "");
        String token = preferences.getString(PREF_REMEMBERED_DEVICE_TOKEN, "");
        if (address.isEmpty() || token.isEmpty()) {
            showConnectPage("Connect with the laptop code once to enable quick reconnect.");
            return;
        }
        connectToNetwork(address, "", mode, token, hostId);
    }

    private void connectToNetwork(String address, String code, String mode, String rememberedToken, String rememberedHostId) {
        connectionMode = mode;
        laptopName = address;
        networkAddressDraft = address;
        networkCodeDraft = code;
        showConnectPage((rememberedToken.isEmpty() ? "Connecting over " + mode + " to " + address : "Reconnecting to your saved laptop") + "…");
        Thread worker = new Thread(() -> {
            try {
                String connectAddress = rememberedToken.isEmpty()
                        ? address : discoverRememberedHost(rememberedHostId, address);
                Socket newSocket = new Socket();
                newSocket.connect(new InetSocketAddress(connectAddress, NETWORK_PORT), 10000);
                newSocket.setTcpNoDelay(true);
                tcpSocket = newSocket;
                input = new DataInputStream(newSocket.getInputStream());
                output = new DataOutputStream(newSocket.getOutputStream());

                JSONObject auth = new JSONObject();
                auth.put("type", "auth");
                auth.put("deviceId", getOrCreateDeviceId());
                auth.put("deviceName", Build.MANUFACTURER + " " + Build.MODEL);
                if (rememberedToken.isEmpty()) auth.put("code", code);
                else {
                    auth.put("deviceToken", rememberedToken);
                    auth.put("hostId", rememberedHostId);
                }
                writePacket(auth);
                JSONObject reply = readPacket();
                if (!reply.optBoolean("ok", false)) {
                    String reason = reply.optString("reason", "accessCode");
                    throw new SecurityException("approvalDenied".equals(reason)
                            ? "The laptop did not approve this phone."
                            : "savedDeviceDisabled".equals(reason)
                            ? "Saved-phone access is turned off on the laptop. Enter the laptop code to reconnect."
                            : "savedDeviceInvalid".equals(reason)
                            ? "This saved approval is no longer valid. Enter the laptop code to approve this phone again."
                            : "Access code was not accepted");
                }
                laptopName = reply.optString("name", address);
                String returnedHostId = reply.optString("hostId", "");
                String returnedToken = reply.optString("deviceToken", "");
                if (!returnedHostId.isEmpty() && !returnedToken.isEmpty()) {
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString(PREF_REMEMBERED_HOST_ID, returnedHostId)
                            .putString(PREF_REMEMBERED_HOST_NAME, laptopName)
                            .putString(PREF_REMEMBERED_HOST_ADDRESS, connectAddress)
                            .putString(PREF_REMEMBERED_HOST_MODE, mode)
                            .putString(PREF_REMEMBERED_DEVICE_TOKEN, returnedToken)
                            .apply();
                }
                connected = true;
                runOnUiThread(() -> showRemotePage());
                send("requestScreen");
                readLoop();
            } catch (Exception e) {
                closeConnection();
                String message = e instanceof SecurityException
                        ? e.getMessage()
                        : "Could not connect. Check the address, agent, and network.";
                runOnUiThread(() -> showConnectPage(message));
            }
        }, "pocketdesk-" + mode.toLowerCase(java.util.Locale.ROOT));
        worker.start();
    }

    private String getOrCreateDeviceId() {
        android.content.SharedPreferences preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String deviceId = preferences.getString(PREF_DEVICE_ID, "");
        if (deviceId.isEmpty()) {
            deviceId = UUID.randomUUID().toString();
            preferences.edit().putString(PREF_DEVICE_ID, deviceId).apply();
        }
        return deviceId;
    }

    private String discoverRememberedHost(String expectedHostId, String fallbackAddress) {
        if (expectedHostId == null || expectedHostId.isEmpty()) return fallbackAddress;
        try (DatagramSocket discovery = new DatagramSocket(null)) {
            discovery.setReuseAddress(true);
            discovery.bind(new InetSocketAddress(NETWORK_DISCOVERY_PORT));
            discovery.setSoTimeout(250);
            long deadline = System.currentTimeMillis() + 2600;
            byte[] buffer = new byte[1024];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    discovery.receive(packet);
                    JSONObject message = new JSONObject(new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8));
                    if ("pocketdeskHost".equals(message.optString("type"))
                            && expectedHostId.equalsIgnoreCase(message.optString("hostId", ""))) {
                        return packet.getAddress().getHostAddress();
                    }
                } catch (SocketTimeoutException ignored) { }
                catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        return fallbackAddress;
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
                            if (screenPlaceholder != null) screenPlaceholder.setVisibility(View.GONE);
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
        page.setPadding(dp(20), dp(26), dp(20), dp(20));
        page.setBackground(pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(page);
        setContentView(scroll);
        animatePageIn(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(header, matchWrap());
        header.addView(brandIcon(38));
        LinearLayout titleGroup = new LinearLayout(this);
        titleGroup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.leftMargin = dp(10);
        header.addView(titleGroup, titleParams);
        titleGroup.addView(text(laptopName, 15, primaryText, true));
        connectionStatus = text(connectionMode + " · Connected", 12, muted, false);
        titleGroup.addView(connectionStatus);
        header.addView(themeSelector());
        Button disconnect = iconButton(R.drawable.ic_close, "Disconnect", false);
        disconnect.setTextSize(12);
        LinearLayout.LayoutParams disconnectParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        disconnectParams.leftMargin = dp(6);
        disconnect.setLayoutParams(disconnectParams);
        disconnect.setOnClickListener(v -> {
            closeConnection();
            showConnectPage("Disconnected");
        });
        header.addView(disconnect);
        page.addView(space(17));

        LinearLayout displayHeading = new LinearLayout(this);
        displayHeading.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(displayHeading, matchWrap());
        displayHeading.addView(text("Desktop", 17, primaryText, true), new LinearLayout.LayoutParams(0, -2, 1));
        Button expand = iconButton(R.drawable.ic_expand, "Open full-screen desktop", false);
        displayHeading.addView(expand, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout previewCard = new LinearLayout(this);
        previewCard.setOrientation(LinearLayout.VERTICAL);
        previewCard.setPadding(dp(7), dp(7), dp(7), dp(7));
        previewCard.setBackground(surface(panel, 17));
        LinearLayout.LayoutParams previewParams = matchWrap();
        previewParams.topMargin = dp(5);
        page.addView(previewCard, previewParams);
        LinearLayout displayRow = new LinearLayout(this);
        displayRow.setOrientation(LinearLayout.HORIZONTAL);
        previewCard.addView(displayRow, new LinearLayout.LayoutParams(-1, dp(220)));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(round(lightTheme ? Color.rgb(239, 237, 230) : Color.rgb(8, 8, 12), 12));
        displayRow.addView(frame, new LinearLayout.LayoutParams(0, -1, 1));
        ScrollRailView scrollRail = new ScrollRailView(this);
        LinearLayout.LayoutParams scrollRailParams = new LinearLayout.LayoutParams(dp(30), -1);
        scrollRailParams.leftMargin = dp(5);
        displayRow.addView(scrollRail, scrollRailParams);
        screenPreview = new ImageView(this);
        screenPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        screenPreview.setContentDescription("Laptop screen. Swipe to move the pointer, tap to click, and double-tap then drag to hold the left button.");
        if (lastFrame != null) screenPreview.setImageBitmap(lastFrame);
        frame.addView(screenPreview, new FrameLayout.LayoutParams(-1, -1));
        if (lastFrame == null) {
            LinearLayout waiting = new LinearLayout(this);
            waiting.setOrientation(LinearLayout.VERTICAL);
            waiting.setGravity(Gravity.CENTER);
            ImageView monitor = iconView(R.drawable.ic_monitor, 28, "Desktop stream");
            waiting.addView(monitor, new LinearLayout.LayoutParams(dp(32), dp(32)));
            TextView waitingText = text("Waiting for desktop stream", 13, muted, false);
            LinearLayout.LayoutParams waitingTextParams = new LinearLayout.LayoutParams(-2, -2);
            waitingTextParams.topMargin = dp(8);
            waiting.addView(waitingText, waitingTextParams);
            frame.addView(waiting, new FrameLayout.LayoutParams(-1, -1));
            screenPlaceholder = waiting;
        } else {
            screenPlaceholder = null;
        }
        pointerView = new View(this);
        GradientDrawable pointer = new GradientDrawable();
        pointer.setShape(GradientDrawable.OVAL);
        pointer.setColor(accent);
        pointer.setStroke(dp(2), primaryText);
        pointerView.setBackground(pointer);
        pointerView.setVisibility(View.GONE);
        frame.addView(pointerView, new FrameLayout.LayoutParams(dp(18), dp(18)));
        screenPreview.setOnTouchListener(this::handleScreenTouch);
        expand.setOnClickListener(v -> enterFullScreen());

        mouseHint = text(relativeTouchpad
                ? "Touchpad · swipe to move · tap to click · double-tap and drag"
                : "Direct · tap to move and click · double-tap and drag", 12, muted, false);
        mouseHint.setPadding(dp(2), dp(9), dp(2), dp(1));
        page.addView(mouseHint);
        page.addView(space(15));
        page.addView(sectionLabel("POINTER"));
        page.addView(space(7));
        LinearLayout pointerRow = new LinearLayout(this);
        page.addView(pointerRow, matchWrap());
        touchModeButton = addToolButton(pointerRow, relativeTouchpad ? "Touchpad" : "Direct", this::toggleTouchMode);
        styleToggleButton(touchModeButton, true);
        Button rightClick = addToolButton(pointerRow, "Right click", () -> sendCoordinates("rightClick", lastPointerX, lastPointerY));
        Button apps = addToolButton(pointerRow, "Apps", this::requestInstalledApps);
        rightClick.setTextSize(11);
        apps.setTextSize(11);

        page.addView(space(15));
        contextControls = card();
        contextControls.setPadding(dp(13), dp(12), dp(13), dp(12));
        page.addView(contextControls, matchWrap());
        rebuildContextControls();

        page.addView(space(10));
    }

    private void rebuildContextControls() {
        if (contextControls == null) return;
        contextControls.removeAllViews();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        contextControls.addView(header, matchWrap());
        header.addView(text("App shortcuts", 14, primaryText, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView activeApp = text(activeAppName, 11, accent, true);
        activeApp.setPadding(dp(9), dp(5), dp(9), dp(5));
        activeApp.setBackground(glassSurface(panelSoft, 9));
        header.addView(activeApp);
        Button prompt = iconButton(R.drawable.ic_prompt, "Write an AI prompt", false);
        prompt.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams promptParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        promptParams.leftMargin = dp(5);
        header.addView(prompt, promptParams);
        prompt.setOnClickListener(v -> showInputComposer(true));
        contextControls.addView(space(8));
        android.widget.HorizontalScrollView scroller = new android.widget.HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        scroller.addView(actions);
        contextControls.addView(scroller, matchWrap());
        String name = activeAppName.toLowerCase(java.util.Locale.ROOT);
        if (isAssistant(name)) {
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
                showInputComposer(false);
            });
        }
    }

    private void addContextButton(LinearLayout row, String label, Runnable action) {
        Button item = button(label, false);
        item.setTextSize(12);
        item.setMinHeight(dp(36));
        item.setPadding(dp(11), 0, dp(11), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(40));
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
        if (composerHint != null) composerHint.setText(prompt
                ? "Prompts wait for approval on the laptop."
                : "Text is sent to the active laptop app.");
    }

    private void showInputComposer(boolean prompt) {
        setPromptMode(prompt);
        LinearLayout composer = new LinearLayout(this);
        composer.setOrientation(LinearLayout.VERTICAL);
        composer.setPadding(dp(15), dp(14), dp(15), dp(15));
        composer.setBackground(glassSurface(panel, 22));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        composer.addView(header, matchWrap());
        header.addView(text("Send to laptop", 17, primaryText, true), new LinearLayout.LayoutParams(0, -2, 1));
        inputModeButton = button(promptInputMode ? "Prompt" : "Text", false);
        inputModeButton.setTextSize(12);
        header.addView(inputModeButton);
        inputModeButton.setOnClickListener(v -> setPromptMode(!promptInputMode));
        Button close = iconButton(R.drawable.ic_close, "Close prompt composer", false);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        closeParams.leftMargin = dp(6);
        header.addView(close, closeParams);

        normalInput = edit(promptInputMode ? "Write a prompt…" : "Type a message…", 4);
        normalInput.setText(composerDraft);
        normalInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        normalInput.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, dp(112));
        inputParams.topMargin = dp(10);
        composer.addView(normalInput, inputParams);

        composerHint = text(promptInputMode
                ? "Prompts wait for approval on the laptop."
                : "Text is sent to the active laptop app.", 11, muted, false);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = dp(8);
        composer.addView(composerHint, hintParams);
        Button sendInput = button(promptInputMode ? "Send for approval" : "Send text", true);
        LinearLayout.LayoutParams sendParams = matchWrap();
        sendParams.topMargin = dp(12);
        composer.addView(sendInput, sendParams);

        AlertDialog dialog = new AlertDialog.Builder(this).create();
        dialog.setView(composer, dp(10), dp(10), dp(10), dp(10));
        close.setOnClickListener(v -> dialog.dismiss());
        sendInput.setOnClickListener(v -> {
            submitNormalInput();
            dialog.dismiss();
        });
        dialog.setOnDismissListener(ignored -> {
            if (normalInput != null) composerDraft = normalInput.getText().toString();
            normalInput = null;
            inputModeButton = null;
            composerHint = null;
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(-1, -2);
        }
        animateDialogIn(dialog);
        normalInput.requestFocus();
        normalInput.postDelayed(() -> {
            if (normalInput == null || !normalInput.hasWindowFocus()) return;
            InputMethodManager manager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (manager != null) manager.showSoftInput(normalInput, InputMethodManager.SHOW_IMPLICIT);
        }, 120);
    }

    private void submitNormalInput() {
        if (normalInput == null) return;
        String value = normalInput.getText().toString().trim();
        if (value.isEmpty()) return;
        send(promptInputMode ? "prompt" : "type", "text", value);
        normalInput.setText("");
        composerDraft = "";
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

    private void styleToggleButton(Button button, boolean selected) {
        if (button == null) return;
        button.setTextColor(selected ? primaryButtonText : primaryText);
        button.setBackground(rippleSurface(selected ? accent : panelSoft, 12));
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

    private void toggleTouchMode() {
        relativeTouchpad = !relativeTouchpad;
        if (touchModeButton != null) touchModeButton.setText(relativeTouchpad ? "Touchpad" : "Direct");
        if (overlayTouchModeButton != null) overlayTouchModeButton.setText(relativeTouchpad ? "Touchpad" : "Direct");
        styleToggleButton(touchModeButton, true);
        styleToggleButton(overlayTouchModeButton, true);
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
        pointerView.setX(screenPreview.getX() + left + lastPointerX * displayW - dp(9));
        pointerView.setY(screenPreview.getY() + top + lastPointerY * displayH - dp(9));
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
                if (event.getPointerCount() >= 2) {
                    rightClickGesture = true;
                    secondTapCandidate = false;
                    lastTapAt = 0;
                    sendCoordinates("rightClick", lastPointerX, lastPointerY);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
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
                if (!rightClickGesture && !dragStarted && !gestureMoved) {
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
        if (screenPlaceholder != null && screenPlaceholder.getParent() instanceof ViewGroup) {
            ((ViewGroup) screenPlaceholder.getParent()).removeView(screenPlaceholder);
        }
        fullScreenRoot = new FrameLayout(this);
        fullScreenRoot.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams screenParams = new FrameLayout.LayoutParams(-1, -1);
        screenParams.setMargins(dp(10), dp(68), dp(10), dp(8));
        fullScreenRoot.addView(screenPreview, screenParams);
        if (screenPlaceholder != null) {
            FrameLayout.LayoutParams placeholderParams = new FrameLayout.LayoutParams(-1, -1);
            placeholderParams.setMargins(dp(10), dp(68), dp(10), dp(8));
            fullScreenRoot.addView(screenPlaceholder, placeholderParams);
        }
        ScrollRailView scrollRail = new ScrollRailView(this);
        FrameLayout.LayoutParams scrollRailParams = new FrameLayout.LayoutParams(dp(40), -1, Gravity.END | Gravity.CENTER_VERTICAL);
        scrollRailParams.setMargins(0, dp(84), dp(10), dp(78));
        fullScreenRoot.addView(scrollRail, scrollRailParams);
        if (pointerView != null) {
            fullScreenRoot.addView(pointerView, new FrameLayout.LayoutParams(dp(18), dp(18)));
            updatePointerIndicator();
        }

        inputOverlay = card();
        inputOverlay.setBackground(glassSurface(panel, 20));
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

        Button prompt = iconButton(R.drawable.ic_prompt, "Write an AI prompt", false);
        FrameLayout.LayoutParams promptParams = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.END);
        promptParams.setMargins(0, 0, dp(78), dp(15));
        fullScreenRoot.addView(prompt, promptParams);
        prompt.setOnClickListener(v -> {
            setPromptMode(true);
            openKeyboardOverlay();
        });
        setContentView(fullScreenRoot);
        animatePageIn(fullScreenRoot);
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
        if (fullScreenRoot != null && screenPlaceholder != null && screenPlaceholder.getParent() == fullScreenRoot) {
            fullScreenRoot.removeView(screenPlaceholder);
        }
        fullScreenRoot = null;
        inputOverlay = null;
        overlayInput = null;
        overlayModeButton = null;
        overlayTouchModeButton = null;
        overlaySubmitButton = null;
        fullScreenStatus = null;
        screenPreview = null;
        screenPlaceholder = null;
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
        view.setMinHeight(dp(44));
        view.setPadding(dp(11), 0, dp(11), 0);
        view.setTextColor(primary ? primaryButtonText : primaryText);
        view.setBackground(rippleSurface(primary ? accent : panelSoft, 12));
        view.setStateListAnimator(null);
        return view;
    }

    private Button iconButton(int iconResource, String description, boolean primary) {
        Button view = button("", primary);
        view.setMinHeight(dp(36));
        view.setContentDescription(description);
        Drawable drawable = getDrawable(iconResource);
        if (drawable != null) {
            drawable = drawable.mutate();
            drawable.setTint(primary ? primaryButtonText : primaryText);
            drawable.setBounds(0, 0, dp(20), dp(20));
            view.setCompoundDrawables(drawable, null, null, null);
            view.setCompoundDrawablePadding(0);
        }
        return view;
    }

    private ImageView iconView(int iconResource, int sizeDp, String description) {
        ImageView view = new ImageView(this);
        view.setImageResource(iconResource);
        view.setColorFilter(accent);
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setContentDescription(description);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return view;
    }

    private TextView sectionLabel(String value) {
        TextView label = text(value, 11, muted, true);
        label.setLetterSpacing(0.1f);
        return label;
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

    private final class ScrollRailView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float thumbY = -1f;
        private float lastY;
        private boolean dragging;

        ScrollRailView(Context context) {
            super(context);
            setBackground(glassSurface(panelSoft, 16));
            setContentDescription("Scroll laptop vertically");
            setFocusable(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float centerX = getWidth() / 2f;
            float top = dp(13);
            float bottom = Math.max(top + dp(30), getHeight() - dp(13));
            float middle = (top + bottom) / 2f;
            if (thumbY < 0f) thumbY = middle;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(lightTheme
                    ? Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent))
                    : Color.argb(76, 239, 237, 242));
            canvas.drawRoundRect(centerX - dp(2), top, centerX + dp(2), bottom, dp(2), dp(2), paint);

            float thumbHalf = dp(23);
            thumbY = Math.max(top + thumbHalf, Math.min(bottom - thumbHalf, thumbY));
            paint.setColor(Color.argb(236, Color.red(accent), Color.green(accent), Color.blue(accent)));
            canvas.drawRoundRect(centerX - dp(7), thumbY - thumbHalf, centerX + dp(7), thumbY + thumbHalf,
                    dp(7), dp(7), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(lightTheme ? 170 : 100,
                    Color.red(primaryText), Color.green(primaryText), Color.blue(primaryText)));
            canvas.drawRoundRect(centerX - dp(7), thumbY - thumbHalf, centerX + dp(7), thumbY + thumbHalf,
                    dp(7), dp(7), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    lastY = event.getY();
                    thumbY = lastY;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) return false;
                    int delta = Math.round((lastY - event.getY()) * 3f);
                    if (delta != 0) send("scroll", "delta", delta);
                    lastY = event.getY();
                    thumbY = lastY;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    dragging = false;
                    thumbY = event.getY();
                    invalidate();
                    performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    private Drawable pageBackground() {
        int[] colors = lightTheme
                ? new int[]{Color.rgb(252, 250, 245), Color.rgb(239, 236, 229)}
                : new int[]{Color.rgb(19, 20, 26), Color.rgb(13, 14, 19)};
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        background.setCornerRadius(0);
        return background;
    }

    private GradientDrawable surface(int color, int radius) {
        return glassSurface(color, radius);
    }

    private GradientDrawable glassSurface(int color, int radius) {
        int highlight = lightTheme ? Color.WHITE : Color.rgb(213, 203, 225);
        int topColor = blendColor(color, highlight, lightTheme ? 0.28f : 0.12f);
        int topAlpha = lightTheme ? 232 : 208;
        int bottomAlpha = lightTheme ? 216 : 184;
        int[] colors = new int[]{
                Color.argb(topAlpha, Color.red(topColor), Color.green(topColor), Color.blue(topColor)),
                Color.argb(bottomAlpha, Color.red(color), Color.green(color), Color.blue(color))
        };
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        drawable.setCornerRadius(dp(radius));
        int stroke = lightTheme ? Color.argb(172, 255, 255, 255) : Color.argb(58, 255, 255, 255);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int blendColor(int base, int overlay, float amount) {
        int red = Math.round(Color.red(base) * (1 - amount) + Color.red(overlay) * amount);
        int green = Math.round(Color.green(base) * (1 - amount) + Color.green(overlay) * amount);
        int blue = Math.round(Color.blue(base) * (1 - amount) + Color.blue(overlay) * amount);
        return Color.rgb(red, green, blue);
    }

    private void animatePageIn(View view) {
        view.setAlpha(0f);
        view.setTranslationY(dp(8));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    private void animateTileIn(View view, long delayMillis) {
        view.setAlpha(0f);
        view.setTranslationY(dp(7));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMillis)
                .setDuration(230)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .start();
    }

    private void animateDialogIn(AlertDialog dialog) {
        if (dialog.getWindow() == null) return;
        View decor = dialog.getWindow().getDecorView();
        decor.setAlpha(0f);
        decor.setScaleX(0.97f);
        decor.setScaleY(0.97f);
        decor.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(190)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .start();
    }

    private Drawable rippleSurface(int color, int radius) {
        int rippleColor = lightTheme ? 0x1F17130C : 0x32FFFFFF;
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), surface(color, radius), null);
    }

    private Drawable glassRippleSurface(int color, int radius) {
        return rippleSurface(color, radius);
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
