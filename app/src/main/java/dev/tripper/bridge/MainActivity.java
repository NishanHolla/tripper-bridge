package dev.tripper.bridge;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG = 0xff101612, CARD = 0xff1c251f, LINE = 0xff344238;
    private static final int INK = 0xfff2f5ed, MUTED = 0xffacb9ad, ACCENT = 0xffb9f572;
    private static final String MAPS = "com.google.android.apps.maps";
    private LinearLayout ride, setup, devices;
    private ScrollView scroll;
    private TextView status, setupStatus, connection, turn, distance, permissionState, deviceHint;
    private Button rideTab, setupTab;
    private EditText pin;
    private final Set<String> seen = new HashSet<>();
    private boolean listening, setupSelected;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.hasExtra("status")) { status.setText(i.getStringExtra("status")); setupStatus.setText(i.getStringExtra("status")); refreshState(); }
            String address = i.getStringExtra("device");
            if (address != null && seen.add(address)) {
                deviceHint.setText("Tap your pod to connect");
                action(devices, i.getStringExtra("name") + "\n" + address, false,
                        () -> command("CONNECT", "address", address));
            }
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = column(); root.setBackgroundColor(BG); setContentView(root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header = column(); header.setPadding(dp(24), dp(20), dp(24), dp(8)); root.addView(header);
        label(header, "TRIPPER / BRIDGE", 13, ACCENT, true);
        label(header, "Take the next turn.", 29, INK, true);
        label(header, "Google Maps → your navigation pod", 14, MUTED, false);
        LinearLayout tabs = new LinearLayout(this); tabs.setPadding(dp(24), dp(10), dp(24), dp(10)); root.addView(tabs);
        rideTab = tab("Ride", () -> selectTab(false)); setupTab = tab("Setup", () -> selectTab(true));
        tabs.addView(rideTab, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, dp(48), 1); right.leftMargin = dp(8); tabs.addView(setupTab, right);
        scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout pages = column(); pages.setPadding(dp(20), dp(8), dp(20), dp(24)); scroll.addView(pages);
        ride = column(); setup = column(); pages.addView(ride); pages.addView(setup);
        buildRide(); buildSetup();
        setupSelected = saved != null && saved.getBoolean("setup");
        selectTab(setupSelected);
    }
    private void buildRide() {
        LinearLayout summary = card(ride);
        label(summary, "CONNECTION", 11, MUTED, true);
        connection = label(summary, "Not connected", 23, INK, true);
        label(summary, "Pair your pod in Setup before starting a ride.", 14, MUTED, false);
        LinearLayout guidance = card(ride);
        label(guidance, "NEXT DIRECTION", 11, MUTED, true);
        turn = label(guidance, "Ready when you are", 30, INK, true);
        distance = label(guidance, "Start a route in Google Maps", 17, MUTED, false);
        label(guidance, "Directions appear here when a supported Maps notification arrives.", 13, MUTED, false);
        action(ride, "Open Google Maps  ↗", true, this::openMaps);
        action(ride, "Connect your Tripper", false, () -> selectTab(true));
        LinearLayout activity = card(ride);
        label(activity, "LIVE STATUS", 11, MUTED, true);
        status = label(activity, BridgeService.statusText(), 15, INK, false);
        action(activity, "Stop bridge", false, this::stopBridge);
        label(ride, "TEST BUILD 0.3  ·  Set up while parked", 11, MUTED, true);
    }
    private void buildSetup() {
        LinearLayout access = card(setup);
        label(access, "01  /  ALLOW ACCESS", 11, ACCENT, true);
        label(access, "Ready your phone", 23, INK, true);
        permissionState = label(access, "", 14, MUTED, false);
        action(access, "Allow Bluetooth & notifications", true, this::requestAccess);
        action(access, "Allow Maps notification access", false,
                () -> openSetting(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        label(access, "Notification access can expose all notifications. The bridge processes only ongoing Google Maps notifications, with no upload or notification history.", 13, MUTED, false);
        action(access, "Turn on Bluetooth", false, () -> {
            if (!hasBluetooth()) { requestAccess(); return; }
            try { startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); }
            catch (SecurityException e) { requestAccess(); }
            catch (ActivityNotFoundException e) { showMessage("Open your phone's Bluetooth settings to turn it on."); }
        });
        LinearLayout pairing = card(setup);
        label(pairing, "02  /  PAIR YOUR POD", 11, ACCENT, true);
        label(pairing, "Find your Tripper", 23, INK, true);
        label(pairing, "Close the RE app. Turn the ignition on just before scanning so your pod is discoverable.", 14, MUTED, false);
        action(pairing, "Scan for pod", true, () -> {
            if (!hasBluetooth()) { requestAccess(); return; }
            seen.clear(); devices.removeAllViews(); deviceHint.setText("Searching for 20 seconds…");
            command("SCAN", null, null);
        });
        setupStatus = label(pairing, BridgeService.statusText(), 14, ACCENT, false);
        deviceHint = label(pairing, "Available pods will appear here", 13, MUTED, false);
        devices = column(); pairing.addView(devices);
        label(pairing, "Enter the six digits shown on the pod", 14, INK, false);
        pin = new EditText(this); pin.setId(R.id.pairing_pin); pin.setHint("000000"); pin.setTextColor(INK); pin.setHintTextColor(MUTED);
        pin.setTextSize(26); pin.setGravity(Gravity.CENTER); pin.setSingleLine(true);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER); pin.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        pin.setBackground(shape(BG, LINE)); pairing.addView(pin, spaced(dp(64)));
        action(pairing, "Send pairing PIN", true, () -> {
            if (!pin.getText().toString().matches("[0-9]{6}")) { pin.setError("Enter all six digits from the pod"); return; }
            command("PIN", "pin", pin.getText().toString());
        });
        action(pairing, "Show a new PIN", false, () -> command("REPAIR", null, null));
        label(pairing, "Android 8–11 also needs location services enabled for Bluetooth scanning.", 12, MUTED, false);
        LinearLayout test = card(setup);
        label(test, "03  /  CHECK THE DISPLAY", 11, ACCENT, true);
        label(test, "One quick test", 23, INK, true);
        label(test, "While parked, send a right turn in 200 m. Save pairing only when it appears on your pod.", 14, MUTED, false);
        action(test, "Send right-turn test", false, () -> command("TEST", null, null));
        action(test, "I saw it — save pairing", true, () -> { command("VERIFY", null, null); });
        LinearLayout background = card(setup);
        label(background, "04  /  SCREEN-OFF RIDING", 11, ACCENT, true);
        label(background, "Keep updates flowing", 23, INK, true);
        label(background, "Allow Unrestricted battery use for both apps. Your phone may also need Auto-start or background activity enabled. Recovery after Android stops the app is best effort.", 14, MUTED, false);
        action(background, "App battery settings", false, () -> openSetting(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        action(background, "Battery optimisation", false, () -> openSetting(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        LinearLayout info = card(setup);
        label(info, "BEFORE YOUR FIRST RIDE", 11, MUTED, true);
        label(info, "Use English driving or motorcycle directions in Google Maps. This test build supports text-based turns and distances. Roundabouts and icon-only directions are not supported yet. Test with the screen locked while parked.", 14, MUTED, false);
    }
    private void openMaps() {
        Intent launcher = getPackageManager().getLaunchIntentForPackage(MAPS);
        try {
            if (launcher != null) { startActivity(launcher); return; }
        } catch (ActivityNotFoundException | SecurityException ignored) { /* Try a direct Maps intent next. */ }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")).setPackage(MAPS)); }
        catch (ActivityNotFoundException | SecurityException e) {
            new android.app.AlertDialog.Builder(this).setTitle("Couldn't open Google Maps")
                    .setMessage("Check that Google Maps is installed and enabled in this phone profile. You can also open it manually and start navigation.")
                    .setPositiveButton("Open Maps app info", (d, w) -> openSetting(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + MAPS))))
                    .setNegativeButton("Close", null).show();
        }
    }
    private void openSetting(Intent intent) {
        try { startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException e) { showMessage("This shortcut isn't available. Open your phone's Settings app instead."); }
    }
    private void showMessage(String message) { status.setText(message); setupStatus.setText(message); Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
    private void stopBridge() {
        getSharedPreferences("pod", 0).edit().putBoolean("rideActive", false).commit();
        BridgeService.report("Stopped."); stopService(new Intent(this, BridgeService.class));
        status.setText("Stopped."); setupStatus.setText("Stopped."); connection.setText("Not connected"); turn.setText("Ready when you are"); distance.setText("Start a route in Google Maps");
    }
    private void selectTab(boolean selected) {
        if (scroll != null) scroll.scrollTo(0, 0);
        setupSelected = selected; setup.setVisibility(selected ? View.VISIBLE : View.GONE); ride.setVisibility(selected ? View.GONE : View.VISIBLE);
        styleButton(rideTab, !selected); styleButton(setupTab, selected);
    }
    private void refreshState() {
        connection.setText(BridgeService.connectionText());
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        ComponentName listener = new ComponentName(this, MapsListener.class);
        boolean notifications = enabled != null && Arrays.stream(enabled.split(":")).anyMatch(s -> listener.equals(ComponentName.unflattenFromString(s)));
        permissionState.setText("Bluetooth access  ·  " + (hasBluetooth() ? "Allowed" : "Needed") + "\nMaps notification access  ·  " + (notifications ? "Allowed" : "Needed"));
        Navigation n = BridgeService.currentNavigation();
        if (n == null) { turn.setText("Ready when you are"); distance.setText("Start a route in Google Maps"); }
        else { turn.setText(maneuver(n.icon)); distance.setText(n.icon == 0x1c ? "Waiting for an updated route" : formatDistance(n.meters)); }
    }
    private String maneuver(int icon) {
        return switch (icon) {
            case 0x14 -> "↰  Turn left"; case 0x15 -> "↱  Turn right";
            case 0x16 -> "Sharp left"; case 0x17 -> "Sharp right";
            case 0x18 -> "Keep / slight left"; case 0x19 -> "Keep / slight right";
            case 0x09 -> "↑  Continue straight"; case 0x3d -> "↶  Make a U-turn";
            case 0x1c -> "Recalculating…"; default -> "Next direction";
        };
    }
    private String formatDistance(int meters) { return meters < 1000 ? meters + " m to go" : String.format(Locale.ENGLISH, "%.1f km to go", meters / 1000.0); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams spaced(int height) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height); p.topMargin = dp(8); return p; }
    private GradientDrawable shape(int fill, int stroke) { GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(18)); if (stroke != 0) d.setStroke(dp(1), stroke); return d; }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column(); c.setPadding(dp(20), dp(16), dp(20), dp(20)); c.setBackground(shape(CARD, LINE));
        LinearLayout.LayoutParams p = spaced(-2); p.bottomMargin = dp(8); parent.addView(c, p); return c;
    }
    private TextView label(LinearLayout parent, String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setPadding(0, dp(4), 0, dp(8)); t.setLineSpacing(dp(2), 1); parent.addView(t); return t;
    }
    private Button tab(String label, Runnable action) { Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setTextSize(15); b.setOnClickListener(v -> action.run()); return b; }
    private void styleButton(Button b, boolean primary) {
        b.setTextColor(primary ? BG : INK); b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x337e9d70), shape(primary ? ACCENT : CARD, primary ? 0 : LINE), null));
        b.setPadding(dp(14), dp(12), dp(14), dp(12)); b.setMinimumHeight(dp(52)); b.setStateListAnimator(null);
    }
    private void action(LinearLayout parent, String text, boolean primary, Runnable action) {
        Button b = tab(text, action); styleButton(b, primary); parent.addView(b, spaced(-2));
    }
    private boolean hasBluetooth() {
        if (Build.VERSION.SDK_INT >= 31) return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }
    private void requestAccess() {
        ArrayList<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) { permissions.add(Manifest.permission.BLUETOOTH_SCAN); permissions.add(Manifest.permission.BLUETOOTH_CONNECT); }
        else { permissions.add(Manifest.permission.ACCESS_FINE_LOCATION); permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION); }
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        requestPermissions(permissions.toArray(new String[0]), 1);
    }
    private void command(String action, String key, String value) {
        if (!hasBluetooth()) { requestAccess(); return; }
        Intent i = new Intent(this, BridgeService.class).setAction(action); if (key != null) i.putExtra(key, value);
        try {
            startForegroundService(i);
            String pending = switch (action) {
                case "SCAN" -> "Searching for nearby pods…";
                case "CONNECT" -> "Connecting to your pod…";
                case "PIN" -> "Sending pairing PIN…";
                case "REPAIR" -> "Requesting a new PIN…";
                case "TEST" -> "Sending a right-turn test…";
                case "VERIFY" -> "Saving your pairing confirmation…";
                default -> "Updating connection…";
            };
            status.setText(pending); setupStatus.setText(pending);
        }
        catch (RuntimeException e) { showMessage("Could not start the bridge: " + e.getMessage()); }
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        refreshState();
    }
    @Override protected void onSaveInstanceState(Bundle out) { out.putBoolean("setup", setupSelected); super.onSaveInstanceState(out); }
    // API 26–32 use a signature permission; API 33+ additionally use NOT_EXPORTED.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override protected void onResume() {
        super.onResume();
        if (!listening) {
            IntentFilter f = new IntentFilter(BridgeService.EVENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(receiver, f, "dev.tripper.bridge.INTERNAL", null);
            listening = true;
        }
        status.setText(BridgeService.statusText()); setupStatus.setText(BridgeService.statusText()); refreshState();
    }
    @Override protected void onPause() {
        if (listening) { unregisterReceiver(receiver); listening = false; } super.onPause();
    }
}
