package dev.tripper.bridge;

import android.Manifest;
import android.app.*;
import android.bluetooth.BluetoothAdapter;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private LinearLayout body, devices;
    private TextView status, access;
    private EditText pin;
    private final Set<String> seen = new HashSet<>();
    private boolean listening;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.hasExtra("status")) status.setText(i.getStringExtra("status"));
            String address = i.getStringExtra("device");
            if (address != null && seen.add(address)) {
                Button device = button(i.getStringExtra("name") + " · " + address, () -> command("CONNECT", "address", address));
                devices.addView(device);
            }
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad, pad, pad); body.setBackgroundColor(0xfff4f6f3); scroll.setFillViewport(true); scroll.addView(body); setContentView(scroll);
        // Keep controls clear of system bars with Android 15 edge-to-edge enforcement.
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()); view.setPadding(bars.left, bars.top, bars.right, bars.bottom); }
            else view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        text("TRIPPER BRIDGE", 13);
        text("Your Maps.\nYour next turn.", 32);
        text("Experimental · Tripper navigation pod only", 14);
        text("1  Allow access", 21);
        access = text("", 14);
        addButton("Allow Bluetooth & notifications", this::requestAccess);
        addButton("Enable Bluetooth", () -> { try { if (hasBluetooth()) startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); else requestAccess(); } catch (SecurityException e) { requestAccess(); } });
        addButton("Open notification access settings", () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        text("Android notification access can expose notifications from all apps. This app processes only ongoing Google Maps notifications; it does not store them or send them over the internet.", 14);
        text("Keep directions running with the screen locked", 19);
        text("Set Tripper Bridge and Google Maps to Unrestricted battery use for rides. Some phones also require Auto-start or Allow background activity. Android can still stop an app under memory pressure or after Force stop; recovery is best effort.", 14);
        addButton("Open this app's battery settings", () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))));
        addButton("Open battery optimisation settings", () -> startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        text("2  Find your Tripper", 21);
        text("Close the RE app. Turn the ignition on immediately before scanning. Select your RE_DISP device below. On Android 8–11, location services must also be enabled for BLE scanning.", 15);
        addButton("Scan for 20 seconds", () -> { if (!hasBluetooth()) { requestAccess(); return; } seen.clear(); devices.removeAllViews(); command("SCAN", null, null); });
        devices = new LinearLayout(this); devices.setOrientation(LinearLayout.VERTICAL); body.addView(devices);
        addButton("Pair again — show PIN", () -> command("REPAIR", null, null));
        pin = new EditText(this); pin.setHint("Six-digit PIN on Tripper"); pin.setInputType(InputType.TYPE_CLASS_NUMBER); pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)}); body.addView(pin);
        addButton("Send PIN", () -> {
            if (!pin.getText().toString().matches("[0-9]{6}")) { status.setText("Enter exactly six digits from the pod."); return; }
            command("PIN", "pin", pin.getText().toString());
        });
        text("3  Check the display while parked", 21);
        addButton("Test: right turn in 200 m", () -> command("TEST", null, null));
        addButton("I saw the test — save this pairing", () -> command("VERIFY", null, null));
        text("4  Start Google Maps navigation", 21);
        text("Start a driving or motorcycle route in Google Maps with English directions and its navigation notification enabled. The bridge reads turn text and distance when available. Roundabouts and icon-only instructions are not supported in this first version; unrecognized updates clear the direction. Keep Maps notifications visible on the lock screen if your phone restricts them.", 15);
        addButton("Open Google Maps", () -> {
            Intent maps = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
            if (maps != null) startActivity(maps); else status.setText("Google Maps is not installed.");
        });
        text("Connection / latest update", 19);
        status = text("Stopped. Allow access, then scan to begin.", 16);
        addButton("Stop bridge", () -> { getSharedPreferences("pod", 0).edit().putBoolean("rideActive", false).commit(); BridgeService.report("Stopped."); stopService(new Intent(this, BridgeService.class)); status.setText("Stopped."); });
        text("Later: call icon, caller details, song information, weather & UV. The pod has a fixed display vocabulary; arbitrary names, titles and weather fields are not confirmed. Idle mode uses the pod clock. No weather or media access is requested in this version.", 14);
    }
    private TextView text(String value, int sp) { TextView t = new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(0xff173a35); t.setPadding(0, 14, 0, 10); body.addView(t); return t; }
    private Button button(String label, Runnable action) { Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(v -> action.run()); return b; }
    private void addButton(String label, Runnable action) { body.addView(button(label, action)); }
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
        Intent i = new Intent(this, BridgeService.class).setAction(action);
        if (key != null) i.putExtra(key, value);
        try { startForegroundService(i); }
        catch (RuntimeException e) { status.setText("Could not start the bridge: " + e.getMessage()); }
    }
    // API 26–32 use a signature permission; API 33+ additionally use NOT_EXPORTED.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override protected void onResume() {
        super.onResume();
        if (!listening) {
            IntentFilter f = new IntentFilter(BridgeService.EVENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(receiver, f, "dev.tripper.bridge.INTERNAL", null);
            listening = true;
        }
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        ComponentName listener = new ComponentName(this, MapsListener.class);
        boolean notifications = enabled != null && Arrays.stream(enabled.split(":")).anyMatch(s -> listener.equals(ComponentName.unflattenFromString(s)));
        status.setText(BridgeService.statusText());
        access.setText("Bluetooth access: " + (hasBluetooth() ? "allowed" : "needed") + "\nMaps notification access: " + (notifications ? "allowed" : "needed"));
    }
    @Override protected void onPause() { if (listening) { unregisterReceiver(receiver); listening = false; } super.onPause(); }
}
