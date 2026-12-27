package dev.tripper.bridge;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.*;

public final class BridgeService extends Service {
    public static final String EVENT = "dev.tripper.bridge.EVENT";
    private static volatile BridgeService live;
    private static volatile String latestStatus = "Stopped. Allow access, then scan to begin.";
    public static String statusText() { return latestStatus; }
    public static String connectionText() {
        BridgeService s = live;
        if (s == null || s.stopping) return "Not connected";
        if (s.ready) return s.resume ? "Pod linked" : "Pairing needed";
        if (s.gatt != null) return "Connecting…";
        if (s.scanning) return "Searching…";
        return "Waiting for pod";
    }
    public static Navigation currentNavigation() {
        BridgeService s = live;
        return s != null && s.ready && !s.resetToClock && (s.resume || s.pinSent) ? s.nav : null;
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private BluetoothAdapter adapter;
    private BluetoothGatt gatt;
    private BluetoothGattServer server;
    private BluetoothGattCharacteristic output;
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private boolean writing, ready, stopping, sentScreen, resetToClock, scanning, pinSent;
    private Navigation nav;
    private long navUpdated, lastWrite;
    private String address;
    private boolean resume;
    private int generation;
    private int scanGeneration;
    private int retries;
    private Runnable reconnectTask;
    private final Runnable listenerRebind = () -> MapsListener.ensureBound(this);
    public static void report(String message) {
        latestStatus = message;
        BridgeService s = live;
        if (s != null) s.sendBroadcast(new Intent(EVENT).setPackage(s.getPackageName()).putExtra("status", message));
    }
    public static void navigation(Navigation update) {
        BridgeService s = live;
        if (s != null) s.handler.post(() -> {
            s.testUntil = 0; s.nav = update; s.navUpdated = SystemClock.elapsedRealtime();
            if (update != null) report(update.instruction);
        });
    }
    @Override public void onCreate() {
        super.onCreate(); live = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("bridge", "Tripper connection", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, BridgeService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        try {
        startForeground(1, new Notification.Builder(this, "bridge").setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle("Tripper Bridge running").setContentText("Reading Google Maps directions while connected")
                .setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build());
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !permissions()) { stopSelf(); return; }
        registerBluetoothState();
        MapsListener.ensureBound(this);
        handler.post(tick);
        } catch (SecurityException e) { stopRide("Android denied background connection access. Open the app and check permissions."); }
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        try {
        if (stopping) return START_NOT_STICKY;
        if (intent == null) {
            String saved = getSharedPreferences("pod", 0).getString("verified", "");
            if (!RecoveryPolicy.restore(getSharedPreferences("pod", 0).getBoolean("rideActive", false), saved)
                    || adapter == null || !permissions() || !adapter.isEnabled()) {
                stopRide("Ride could not be restored. Open the app to reconnect."); return START_NOT_STICKY;
            }
            address = saved; resume = true; retries = 0;
            connect();
            return START_STICKY;
        }
        if ("STOP".equals(intent.getAction())) { stopRide("Stopped."); return START_NOT_STICKY; }
        if (!permissions() || adapter == null || !adapter.isEnabled()) { stopRide("Enable Bluetooth and grant Nearby devices permission first."); return START_NOT_STICKY; }
        switch (String.valueOf(intent.getAction())) {
            case "SCAN" -> scan();
            case "CONNECT" -> {
                String selected = intent.getStringExtra("address");
                if (BluetoothAdapter.checkBluetoothAddress(selected == null ? "" : selected)) {
                    cancelReconnect(); retries = 0; stopScan(); closeLink(); address = selected;
                    resume = selected.equals(getSharedPreferences("pod", 0).getString("verified", ""));
                    setRideActive(resume);
                    connect();
                }
            }
            case "REPAIR" -> {
                if (ready) {
                    getSharedPreferences("pod", 0).edit().remove("verified").apply();
                    cancelReconnect(); setRideActive(false);
                    resume = false; pinSent = false; nav = null;
                    enqueue(TripperProtocol.packet(0x21, 1));
                    report("Pair again: enter the PIN shown on the Tripper.");
                } else report("Connect to a pod first.");
            }
            case "PIN" -> {
                if (ready) {
                    try { enqueue(TripperProtocol.pin(intent.getStringExtra("pin"))); pinSent = true; handler.postDelayed(this::setTime, 300); report("PIN sent. Use Test right turn and confirm the pod display before saving pairing."); }
                    catch (IllegalArgumentException e) { report(e.getMessage()); }
                } else report("Connect to a pod first.");
            }
            case "TEST" -> {
                if (ready && (resume || pinSent)) { nav = new Navigation(0x15, 200, "TEST: right turn in 200 m"); navUpdated = SystemClock.elapsedRealtime(); report(nav.instruction + " (expires in 15 seconds)"); testUntil = navUpdated + 15000; }
                else report("Connect and enter the displayed PIN first.");
            }
            case "VERIFY" -> {
                if (ready && (resume || pinSent) && address != null) { getSharedPreferences("pod", 0).edit().putString("verified", address).apply(); resume = true; setRideActive(true); report("Pairing saved after your display confirmation."); nav = null; MapsListener.refreshCurrent(); }
            }
        }
        return getSharedPreferences("pod", 0).getBoolean("rideActive", false) ? START_STICKY : START_NOT_STICKY;

        } catch (SecurityException e) { stopRide("Bluetooth access revoked. Grant access and restart the bridge."); return START_NOT_STICKY; }
    }
    private boolean permissions() {
        return Build.VERSION.SDK_INT < 31 || (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED);
    }
    private long testUntil;
    private final Runnable tick = new Runnable() { public void run() {
        try {
            long now = SystemClock.elapsedRealtime();
            if (nav != null && ((testUntil > 0 && now > testUntil) || now - navUpdated > 120000)) { nav = null; testUntil = 0; report("Directions cleared; waiting for a fresh Maps update."); }
            if (ready) {
                if (nav != null && (resume || pinSent) && !resetToClock) { enqueue(TripperProtocol.navigate(nav)); sentScreen = true; }
                else if (sentScreen) { resetToClock = true; /* Let the pod watchdog return it to the clock, then reconnect. */ }
                else if (now - lastWrite >= 1800) enqueue(TripperProtocol.packet(0x03));
            }
        } catch (SecurityException e) { stopRide("Bluetooth permission revoked. Stop and grant access again."); }
        handler.postDelayed(this, 2000);
    }};
    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult result) {
            String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
            if (name != null && name.startsWith("RE_DISP")) sendBroadcast(new Intent(EVENT).setPackage(getPackageName()).putExtra("device", result.getDevice().getAddress()).putExtra("name", name));
        }
        @Override public void onScanFailed(int error) { scanning = false; report("Bluetooth scan failed: " + error); }
    };
    private void scan() {
        try {
        stopScan(); report("Scanning for RE_DISP for 20 seconds. Turn the ignition on now.");
        if (adapter.getBluetoothLeScanner() == null) { report("Bluetooth scanner unavailable."); return; }
        scanning = true;
        int scanAttempt = ++scanGeneration;
        adapter.getBluetoothLeScanner().startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback);
        handler.postDelayed(() -> { if (!scanning || scanAttempt != scanGeneration) return; stopScan(); report("Scan finished. Select a pod, or cycle ignition and scan again."); }, 20000);

        } catch (SecurityException e) { stopRide("Bluetooth access revoked. Grant access and restart the bridge."); }
    }
    private void stopScan() {
        try {
        if (scanning && adapter != null && permissions() && adapter.getBluetoothLeScanner() != null) adapter.getBluetoothLeScanner().stopScan(scanCallback);
        scanning = false; scanGeneration++;

        } catch (SecurityException e) { report("Bluetooth access revoked. Grant access and restart the bridge."); }
    }
    private void connect() {
        try {
        if (stopping || address == null || !permissions()) return;
        report("Connecting to " + address + "…");
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        if (server == null) {
            server = manager.openGattServer(this, new BluetoothGattServerCallback() {
                @Override public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId, BluetoothGattCharacteristic characteristic, boolean preparedWrite, boolean responseNeeded, int offset, byte[] value) {
                    try { if (server != null && responseNeeded) server.sendResponse(device, requestId, preparedWrite || offset != 0 ? BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED : BluetoothGatt.GATT_SUCCESS, offset, null); } catch (SecurityException e) { handler.post(() -> { stopRide("Bluetooth access revoked."); }); }
                    // Receipt is transport feedback only; it does not prove PIN acceptance.
                }
            });
            if (server == null) { stopRide("Unable to open Bluetooth reply server."); return; }
            BluetoothGattService local = new BluetoothGattService(TripperProtocol.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
            local.addCharacteristic(new BluetoothGattCharacteristic(TripperProtocol.CHARACTERISTIC,
                    BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE, BluetoothGattCharacteristic.PERMISSION_WRITE));
            if (!server.addService(local)) { stopRide("Unable to register Bluetooth reply service."); return; }
        }
        final int attempt = ++generation;
        gatt = adapter.getRemoteDevice(address).connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE);
        handler.postDelayed(() -> {
            if (generation == attempt && !ready && !stopping) { report("Connection timed out."); closeLink(); scheduleReconnect(); }
        }, 20000);

        } catch (SecurityException e) { stopRide("Bluetooth access revoked. Grant access and restart the bridge."); }
    }
    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt link, int status, int state) { handler.post(() -> {
            if (link != gatt) return;
            if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) { try { if (!link.discoverServices()) { report("Service discovery failed."); closeLink(); scheduleReconnect(); } } catch (SecurityException e) { stopRide("Bluetooth access revoked."); } }
            else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                boolean recover = resetToClock;
                closeLink(); report("Disconnected (" + status + ")." + (recover ? " Returning to clock…" : " Attempting to reconnect if this ride is saved."));
                if (recover && resume) { retries = 0; scheduleReconnect(); }
                else scheduleReconnect();
            }
        }); }
        @Override public void onServicesDiscovered(BluetoothGatt link, int status) { handler.post(() -> {
            if (link != gatt) return;
            BluetoothGattService service = link.getService(TripperProtocol.SERVICE);
            output = service == null ? null : service.getCharacteristic(TripperProtocol.CHARACTERISTIC);
            if (status != 0 || output == null) { closeLink(); stopRide("This device does not expose the Tripper Pod service."); return; }
            if ((output.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) { closeLink(); stopRide("Pod characteristic is not writable."); return; }
            handler.postDelayed(() -> {
                if (link != gatt) return;
                ready = true;
                enqueue(TripperProtocol.packet(0x21, resume ? 0 : 1));
                if (resume) { handler.postDelayed(BridgeService.this::setTime, 250); MapsListener.refreshCurrent(); }
                report(resume ? "Linked to saved pod. Waiting for Google Maps." : "Enter the six-digit PIN shown on your Tripper.");
            }, 250);
        }); }
        @Override public void onCharacteristicWrite(BluetoothGatt link, BluetoothGattCharacteristic c, int status) { handler.post(() -> {
            if (link != gatt) return;
            writing = false;
            if (status != BluetoothGatt.GATT_SUCCESS) { report("Bluetooth write failed: " + status); closeLink(); scheduleReconnect(); return; }
            retries = 0;
            pump();
        }); }
    };
    private void setTime() {
        Calendar now = Calendar.getInstance(); enqueue(TripperProtocol.packet(0x50, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)));
    }
    private void enqueue(byte[] packet) { if (!ready || queue.size() > 4) return; queue.add(packet); pump(); }
    @SuppressWarnings("deprecation") private void pump() {
        try {
        if (writing || !ready || gatt == null || output == null || queue.isEmpty()) return;
        byte[] packet = queue.remove();
        int type = (output.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        writing = true; lastWrite = SystemClock.elapsedRealtime();
        boolean accepted;
        if (Build.VERSION.SDK_INT >= 33) accepted = gatt.writeCharacteristic(output, packet, type) == BluetoothStatusCodes.SUCCESS;
        else { output.setWriteType(type); output.setValue(packet); accepted = gatt.writeCharacteristic(output); }
        if (!accepted) { writing = false; report("Pod write rejected."); closeLink(); scheduleReconnect(); return; }
        BluetoothGatt expected = gatt;
        long writeAt = lastWrite;
        handler.postDelayed(() -> { if (gatt == expected && writing && lastWrite == writeAt) { report("Pod write timed out."); closeLink(); scheduleReconnect(); } }, 5000);

        } catch (SecurityException e) { stopRide("Bluetooth access revoked. Grant access and restart the bridge."); }
    }
    private void closeLink() {
        try {
        generation++; ready = false; pinSent = false; output = null; writing = false; queue.clear(); sentScreen = false; resetToClock = false;
        BluetoothGatt old = gatt; gatt = null;
        if (old != null) { if (permissions()) old.disconnect(); old.close(); }

        } catch (SecurityException e) { report("Bluetooth access revoked. Grant access and restart the bridge."); }
    }
    @Override public void onDestroy() {
        stopping = true;
        handler.removeCallbacksAndMessages(null);
        cancelReconnect();
        if (bluetoothReceiverRegistered) { unregisterReceiver(bluetoothState); bluetoothReceiverRegistered = false; }
        stopScan();
        closeLink();
        try { if (server != null) server.close(); }
        catch (SecurityException ignored) { /* Android has already revoked Bluetooth access. */ }
        finally { server = null; live = null; super.onDestroy(); }
    }
    private void setRideActive(boolean active) {
        // Synchronous persistence only at explicit session transitions, never on navigation updates.
        getSharedPreferences("pod", 0).edit().putBoolean("rideActive", active).commit();
    }
    private void stopRide(String reason) {
        stopping = true;
        setRideActive(false);
        cancelReconnect();
        report(reason);
        stopSelf();
    }
    private void cancelReconnect() {
        if (reconnectTask != null) handler.removeCallbacks(reconnectTask);
        reconnectTask = null;
    }
    private void scheduleReconnect() {
        if (stopping || !resume || !getSharedPreferences("pod", 0).getBoolean("rideActive", false)) return;
        if (reconnectTask != null || gatt != null) return;
        long delay = RecoveryPolicy.retryDelay(retries);
        if (delay < 0) { stopRide("Pod unavailable after six retries. Cycle ignition and reconnect from the app."); return; }
        retries++;
        report("Pod disconnected. Reconnect attempt " + retries + " in " + delay / 1000 + " seconds.");
        reconnectTask = () -> {
            reconnectTask = null;
            try {
                if (!permissions()) { stopRide("Bluetooth permission needed to reconnect."); return; }
                if (adapter == null || !adapter.isEnabled()) { scheduleReconnect(); return; }
                connect();
            } catch (SecurityException e) { stopRide("Bluetooth permission needed to reconnect."); }
        };
        handler.postDelayed(reconnectTask, delay);
    }
    public static void listenerDisconnected() {
        BridgeService s = live;
        if (s != null) s.handler.post(() -> {
            s.nav = null;
            report("Maps notification listener disconnected. Requesting reconnection…");
            s.handler.removeCallbacks(s.listenerRebind);
            s.handler.postDelayed(s.listenerRebind, 2000);
        });
    }
    private boolean bluetoothReceiverRegistered;
    private final BroadcastReceiver bluetoothState = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_TURNING_OFF || state == BluetoothAdapter.STATE_OFF) {
                closeLink(); scheduleReconnect();
            } else if (state == BluetoothAdapter.STATE_ON && gatt == null) {
                cancelReconnect(); scheduleReconnect();
            }
        }
    };
    private void registerBluetoothState() {
        IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        // Bluetooth state is emitted by a privileged system component.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(bluetoothState, filter, Context.RECEIVER_EXPORTED);
        else registerReceiver(bluetoothState, filter);
        bluetoothReceiverRegistered = true;
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
