// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.meshunity.app.RadioPackets.*;

public final class MeshService extends Service implements RadioSession.Sink {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long VOICE_KEEP = 12 * 60_000L;
    /** How long an unconfirmed direct voice clip waits for its recipient when "Retransmitir áudios" is on. */
    private static final long VOICE_HOLD = 24 * 60 * 60_000L;
    private static final long GROUP_KEEP = 48 * 60 * 60_000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService voiceEncoder = Executors.newSingleThreadExecutor();
    private final Map<Wire.Network, RadioSession> sessions = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Long> nextSend = new EnumMap<>(Wire.Network.class);
    private final Map<String, Store.Job> inFlight = new HashMap<>();
    private final Map<String, NativeAck> nativeAcks = new HashMap<>();
    /** Plain private texts sent with a receipt request: "network:peer:packet id" → message id. Last 300 sends. */
    private final Map<String, String> textReceipts = new LinkedHashMap<String, String>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) { return size() > 300; }
    };
    /** Private texts already shown, by sender and text: a retry of the same message is answered but not shown twice. */
    private final Map<String, Long> recentTexts = new LinkedHashMap<String, Long>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) { return size() > 300; }
    };
    private final Map<Wire.Network, ArrayDeque<VoiceTx>> voiceQueues = new EnumMap<>(Wire.Network.class);
    private final Map<String, SentVoice> sentVoice = new LinkedHashMap<>();
    private final Map<String, InVoice> assembling = new LinkedHashMap<>();
    private final Map<String, Long> completed = new LinkedHashMap<>();
    private final Map<String, Long> voiceAcknowledgedAt = new HashMap<>();
    private final Map<String, Long> recoveryRequests = new HashMap<>();
    private final Set<Runnable> listeners = new LinkedHashSet<>();
    private final Runnable tick = this::schedule;
    private final Runnable refresh = () -> {
        for (Runnable listener : new ArrayList<>(listeners)) listener.run();
    };
    static final String ACTION_STOP_RECONNECT = "org.meshunity.app.STOP_RECONNECT";
    /** Wall-clock time at which a radio put to sleep by the power-saving profile reconnects. */
    private final Map<Wire.Network, Long> sleeping = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Long> awakeSince = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Long> lastPositionSent = new EnumMap<>(Wire.Network.class);
    private final Set<Wire.Network> lowWarned = java.util.EnumSet.noneOf(Wire.Network.class);
    /** Networks already warned that the radio's voltage does not fit the chosen battery chemistry (once per run). */
    private final Set<Wire.Network> mismatchWarned = java.util.EnumSet.noneOf(Wire.Network.class);
    private final Set<Wire.Network> highWarned = java.util.EnumSet.noneOf(Wire.Network.class);
    private final Runnable powerTick = this::powerTick;
    private final Runnable mirrorTick = this::mirrorTick;
    private final ExecutorService mirrorWriter = Executors.newSingleThreadExecutor();
    private volatile int prefsVersion;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsWatcher = (shared, key) -> {
        if (key == null || !key.startsWith("mirror-") && !key.startsWith("usage-history:")) prefsVersion++;
    };
    private String mirrorSaved = "", mirrorPending = "";
    private long mirrorChangedAt;
    private android.location.LocationListener phoneLocation;
    private android.location.Location lastFix;
    private final Map<Wire.Network, Runnable> reconnectTasks = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Integer> reconnectAttempts = new EnumMap<>(Wire.Network.class);
    private int sequence;
    private boolean foreground, closed, encodingQuickVoice;
    private String foregroundText = "";
    Store store;
    SharedPreferences prefs;
    ManagedGroups managed;
    MessageNotifier notifier;

    final class LocalBinder extends Binder { MeshService instance() { return MeshService.this; } }

    @Override public IBinder onBind(Intent intent) { return new LocalBinder(); }

    /** Notifications and service texts in the same language as the screens. */
    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override public void onCreate() {
        super.onCreate();
        store = new Store(this);
        store.interruptVoices();
        prefs = getSharedPreferences("mesh-unity", MODE_PRIVATE);
        migrateEnergy(prefs);
        managed = new ManagedGroups(store, prefs);
        notifier = new MessageNotifier(this, prefs);
        store.incomingListener = this::notifyIncoming;
        handler.post(tick);
        handler.postDelayed(powerTick, 5000);
        prefs.registerOnSharedPreferenceChangeListener(prefsWatcher);
        handler.postDelayed(mirrorTick, 15_000);
        mirrorWriter.execute(() -> Mirror.restoreCodecs(this));
        updatePhoneLocation();
        registerReceiver(bluetoothState, new android.content.IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
        android.content.IntentFilter pairing = new android.content.IntentFilter(BluetoothDevice.ACTION_PAIRING_REQUEST);
        pairing.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        // Ahead of the system's PIN dialog, so a PIN the user already typed in the app is answered by itself.
        pairing.setPriority(android.content.IntentFilter.SYSTEM_HIGH_PRIORITY - 1);
        registerReceiver(pairingWatcher, pairing);
    }

    // ---- Live copy in the shared storage (Armazenamento interno/MeshUnity) ----

    /** What the copy depends on: database files, preferences and codec packages. */
    private String mirrorSignature() {
        File db = getDatabasePath("mesh-unity.db"), wal = new File(db.getPath() + "-wal");
        File lyra = new File(getFilesDir(), "lyra.zip");
        return db.length() + ":" + db.lastModified() + ":" + wal.length() + ":" + wal.lastModified() + ":" + prefsVersion
                + ":" + lyra.lastModified();
    }

    /** Every 20 s: once the data has changed and stayed still for 10 s, refreshes the copy. */
    private void mirrorTick() {
        if (closed) return;
        handler.postDelayed(mirrorTick, 20_000);
        if (!Mirror.active(this, prefs)) return;
        String now = mirrorSignature();
        if (now.equals(mirrorSaved)) return;
        if (!now.equals(mirrorPending)) {
            mirrorPending = now;
            mirrorChangedAt = SystemClock.elapsedRealtime();
            return;
        }
        if (SystemClock.elapsedRealtime() - mirrorChangedAt >= 10_000) saveMirror();
    }

    /** Refreshes the copy now when anything changed since the last one (app going to the background, closing). */
    void saveMirror() {
        if (closed || !Mirror.active(this, prefs)) return;
        String signature = mirrorSignature();
        if (signature.equals(mirrorSaved)) return;
        mirrorSaved = signature;
        mirrorWriter.execute(() -> {
            try {
                Mirror.save(this, store, prefs);
                prefs.edit().putLong("mirror-saved", System.currentTimeMillis()).remove("mirror-error").apply();
            } catch (IOException | RuntimeException failed) {
                handler.post(() -> mirrorSaved = "");
                prefs.edit().putString("mirror-error", String.valueOf(failed.getMessage())).apply();
            }
        });
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && ACTION_STOP_RECONNECT.equals(intent.getAction())) {
            for (Wire.Network network : Wire.Network.values()) if (tryingToConnect(network)) cancelReconnect(network);
            if (!hasWork()) { stopRadios(); return START_NOT_STICKY; }
            return START_STICKY;
        }
        if (intent == null && !hasWork()) {
            // Restarted by the system with nothing to resume.
            stopSelf();
            return START_NOT_STICKY;
        }
        ensureForeground();
        resumeSessions();
        return START_STICKY;
    }

    /**
     * Bluetooth turned off: Android gives the open GATT links no callback, so they are failed here and the
     * reconnection takes over. Turned back on: the remembered Bluetooth radios are reconnected at once.
     */
    private final android.content.BroadcastReceiver bluetoothState = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
            for (Wire.Network network : Wire.Network.values()) {
                RadioSession session = sessions.get(network);
                if (state == BluetoothAdapter.STATE_TURNING_OFF || state == BluetoothAdapter.STATE_OFF) {
                    if (session != null && !session.stopped && session.link instanceof RadioLink.Ble) session.link.failed(getString(R.string.svc_bluetooth_off));
                } else if (state == BluetoothAdapter.STATE_ON
                        && prefs.getString(network.name() + ":endpoint", "").startsWith("ble|") && !sleeping.containsKey(network)) {
                    reconnectNow(network);
                }
            }
        }
    };

    @Override public void onDestroy() {
        try { unregisterReceiver(bluetoothState); } catch (IllegalArgumentException notRegistered) { }
        try { unregisterReceiver(pairingWatcher); } catch (IllegalArgumentException notRegistered) { }
        closed = true;
        stopPhoneLocation();
        for (Wire.Network network : Wire.Network.values()) stopWatch(network);
        voiceEncoder.shutdownNow();
        for (RadioSession session : sessions.values()) session.close();
        saveUsage();
        handler.removeCallbacksAndMessages(null);
        prefs.unregisterOnSharedPreferenceChangeListener(prefsWatcher);
        if (Mirror.active(this, prefs) && !mirrorSignature().equals(mirrorSaved)) {
            mirrorWriter.execute(() -> {
                try { Mirror.save(this, store, prefs); } catch (IOException | RuntimeException ignored) { }
            });
        }
        mirrorWriter.shutdown();
        try { mirrorWriter.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        store.close();
        super.onDestroy();
    }

    // ---- Bluetooth PIN: answered from the app, and asked again when the radio refuses it ----

    /** A pairing that failed: the radio's name, why (Android's bond reason or the link status) and how it went on. */
    static final class PinFailure {
        final String radio, detail;
        /** The saved pairing no longer matches the radio (encryption failing), rather than a PIN refused. */
        final boolean stale;
        /** "Redefinir PIN" sent the user to Android's pairing screen: the app waits for the new bond. */
        boolean handedToSystem;
        PinFailure(String radio, String detail, boolean stale) { this.radio = radio; this.detail = detail; this.stale = stale; }
    }

    private final Map<Wire.Network, PinFailure> pinFailures = new EnumMap<>(Wire.Network.class);
    /** Links lost in a row during encryption or setup, after coming up: three of them point to a stale pairing. */
    private final Map<Wire.Network, Integer> handshakeLosses = new EnumMap<>(Wire.Network.class);
    /** Radios whose pairing the app answered with a stored PIN, until the bond settles. */
    private final java.util.Set<String> pinAnswered = new java.util.HashSet<>();

    private static String pinKey(String address) { return "ble-pin:" + address.toUpperCase(java.util.Locale.ROOT); }

    /** Bluetooth address of the remembered radio of a network, or null when it is not a Bluetooth one. */
    String bleAddress(Wire.Network network) {
        String[] part = prefs.getString(network.name() + ":endpoint", "").split("\\|");
        return part.length > 1 && part[0].equals("ble") ? part[1] : null;
    }

    private Wire.Network networkOf(String address) {
        for (Wire.Network network : Wire.Network.values()) {
            String own = bleAddress(network);
            if (own != null && own.equalsIgnoreCase(address)) return network;
        }
        return null;
    }

    /** Keeps the PIN of the network's radio (after the user sets a fixed PIN or types it after a failure). */
    void rememberPin(Wire.Network network, String pin) {
        String address = bleAddress(network);
        if (address == null) return;
        if (pin == null || pin.isEmpty()) prefs.edit().remove(pinKey(address)).apply();
        else prefs.edit().putString(pinKey(address), pin).apply();
    }

    /** The last pairing failure of the network, or null. */
    PinFailure pinFailure(Wire.Network network) { return pinFailures.get(network); }

    /** "Agora não": a refused PIN keeps the radio off until asked; a suspected stale pairing goes on retrying. */
    void dismissPinFailure(Wire.Network network) {
        PinFailure failure = pinFailures.remove(network);
        if (failure != null && failure.stale) { reconnectAttempts.remove(network); scheduleReconnect(network, 0); }
        update();
    }

    /**
     * "Redefinir PIN": forgets the PIN kept by the app and the pairing saved in Android, so the next pairing asks for
     * the PIN in Android's own dialog. The app reconnects by itself once the radio is paired again.
     */
    void resetPairing(Wire.Network network) {
        String address = bleAddress(network);
        if (address == null) return;
        prefs.edit().remove(pinKey(address)).apply();
        PinFailure failure = pinFailures.get(network);
        if (failure == null) {
            failure = new PinFailure(prefs.getString(network.name() + ":endpoint-name", address), getString(R.string.svc_pairing_redoing), false);
            pinFailures.put(network, failure);
        }
        failure.handedToSystem = true;
        handshakeLosses.remove(network);
        RadioSession old = sessions.get(network);
        if (old != null && !old.stopped) drop(network);
        stopReconnectTask(network);
        BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        if (adapter != null) {
            try {
                BluetoothDevice device = adapter.getRemoteDevice(address);
                if (device.getBondState() != BluetoothDevice.BOND_NONE) device.getClass().getMethod("removeBond").invoke(device);
            } catch (ReflectiveOperationException | RuntimeException notAllowed) { /* the user forgets it in Android's screen */ }
        }
        update();
    }

    /** Android's reasons for a bonding that ended without a bond (BluetoothDevice.UNBOND_REASON_*). */
    private String unbondReason(int reason) {
        switch (reason) {
            case 1: return getString(R.string.svc_unbond_auth);
            case 2: return getString(R.string.svc_unbond_radio_refused);
            case 3: return getString(R.string.svc_unbond_phone_cancelled);
            case 6: return getString(R.string.svc_unbond_timeout);
            case 7: return getString(R.string.svc_unbond_too_many);
            case 8: return getString(R.string.svc_unbond_radio_cancelled);
            // Several phones (moto g04s) report "removed" for a failed authentication too.
            case 9: return getString(R.string.svc_unbond_not_completed);
            default: return getString(R.string.svc_unbond_other, reason);
        }
    }

    /**
     * The radio refused the pairing (wrong PIN, or a PIN changed on the radio): reconnection stops, so Android does
     * not ask again and again, and the app offers to type the PIN.
     */
    private void pinFailed(Wire.Network network, String detail, boolean stale) {
        if (closed || pinFailures.containsKey(network)) return;
        String address = bleAddress(network);
        if (autoRepair(network, address, detail)) return;
        if (!stale && address != null && pinAnswered.remove(address.toUpperCase(java.util.Locale.ROOT))) prefs.edit().remove(pinKey(address)).apply();
        handshakeLosses.remove(network);
        pinFailures.put(network, new PinFailure(prefs.getString(network.name() + ":endpoint-name", address == null ? network.title : address), detail, stale));
        stopReconnectTask(network);
        openDeadline.remove(network);
        openFailures.remove(network);
        update();
    }

    /** Radios seen forgetting the pairing between connections: their pairing is redone at the first lost handshake. */
    private static String forgetsKey(String address) { return "ble-forgets:" + address.toUpperCase(java.util.Locale.ROOT); }

    /**
     * Last automatic re-pairing per network (elapsedRealtime) that has not led to a connection yet. It is cleared when
     * the radio connects, so a radio that forgets the pairing each time is re-paired each time, while one that really
     * refuses the PIN is asked for it after one automatic attempt.
     */
    private final Map<Wire.Network, Long> autoRepaired = new EnumMap<>(Wire.Network.class);

    /**
     * A radio that forgets the pairing between connections (some MeshCore boards after a restart or a lost link) makes
     * the saved Android bond fail, although the PIN never changed. With the PIN kept in the app, the pairing is redone
     * by itself — old bond removed, the new pairing answered with the same PIN — instead of asking the user to type it.
     * Only when that automatic pairing also fails (or it already ran in the last 3 minutes) is the PIN asked for.
     */
    private boolean autoRepair(Wire.Network network, String address, String detail) {
        if (address == null) return false;
        String pin = prefs.getString(pinKey(address), "");
        if (pin.isEmpty() || pinAnswered.contains(address.toUpperCase(java.util.Locale.ROOT))) return false;
        long now = SystemClock.elapsedRealtime();
        Long last = autoRepaired.get(network);
        if (last != null && now - last < 3 * 60_000L) return false;
        autoRepaired.put(network, now);
        android.util.Log.i("MeshUnity", "Pareamento de " + network + " recusado (" + detail + "): refazendo com o PIN guardado"); // chave interna
        handshakeLosses.remove(network);
        RadioSession session = sessions.get(network);
        if (session != null) session.status = getString(R.string.svc_repairing_saved_pin);
        retryPin(network, pin);
        return true;
    }

    /** Pairs again with the PIN typed: the old bond is removed and the next pairing is answered with this PIN. */
    void retryPin(Wire.Network network, String pin) {
        String address = bleAddress(network);
        pinFailures.remove(network);
        if (address == null) return;
        prefs.edit().putString(pinKey(address), pin).putBoolean(network.name() + ":auto", true).apply();
        userOff.remove(network);
        BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        if (adapter != null) {
            try {
                BluetoothDevice device = adapter.getRemoteDevice(address);
                if (device.getBondState() != BluetoothDevice.BOND_NONE) device.getClass().getMethod("removeBond").invoke(device);
            } catch (ReflectiveOperationException | RuntimeException notAllowed) { /* the pairing request still gets the PIN */ }
        }
        RadioSession old = sessions.get(network);
        if (old != null && !old.stopped) drop(network);
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
        // A moment for the stack to forget the bond before connecting again.
        handler.postDelayed(() -> { if (!closed) scheduleReconnect(network, 0); }, 1500);
        if (!foreground) startForegroundService(new Intent(this, MeshService.class));
        update();
    }

    /** Android keeps a pairing with the network's radio. */
    private boolean bonded(Wire.Network network) {
        String address = bleAddress(network);
        BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        if (address == null || adapter == null) return false;
        try { return adapter.getRemoteDevice(address).getBondState() == BluetoothDevice.BOND_BONDED; }
        catch (RuntimeException notAllowed) { return false; }
    }

    /** Last presence scan per network (elapsedRealtime), so a radio failing again and again is not scanned each time. */
    private final Map<Wire.Network, Long> presenceChecked = new EnumMap<>(Wire.Network.class);

    /**
     * The radio never answered the connection: a 5 s Bluetooth scan for its address tells "not around" (off, out of
     * range, or connected to another phone, since the radio stops advertising then) from "around but not answering".
     * The finding is added to the status shown in Conexões.
     */
    private void checkPresence(RadioSession radio) {
        Wire.Network network = radio.network;
        String address = bleAddress(network);
        long now = SystemClock.elapsedRealtime();
        Long last = presenceChecked.get(network);
        if (address == null || (last != null && now - last < 60_000L)) return;
        String permission = Build.VERSION.SDK_INT >= 31 ? android.Manifest.permission.BLUETOOTH_SCAN : android.Manifest.permission.ACCESS_FINE_LOCATION;
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return;
        BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        android.bluetooth.le.BluetoothLeScanner scanner = adapter == null || !adapter.isEnabled() ? null : adapter.getBluetoothLeScanner();
        if (scanner == null) return;
        presenceChecked.put(network, now);
        boolean[] seen = {false};
        android.bluetooth.le.ScanCallback callback = new android.bluetooth.le.ScanCallback() {
            @Override public void onScanResult(int type, android.bluetooth.le.ScanResult result) { seen[0] = true; }
        };
        try {
            scanner.startScan(java.util.Collections.singletonList(new android.bluetooth.le.ScanFilter.Builder().setDeviceAddress(address).build()),
                    new android.bluetooth.le.ScanSettings.Builder().setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback);
        } catch (RuntimeException notAllowed) { return; }
        handler.postDelayed(() -> {
            try { scanner.stopScan(callback); } catch (RuntimeException gone) { /* Bluetooth turned off meanwhile */ }
            if (closed || sessions.get(network) != radio || !radio.stopped || radio.status == null) return;
            radio.status = seen[0]
                    ? getString(R.string.svc_radio_nearby_refused, radio.status)
                    : getString(R.string.svc_radio_not_found);
            update();
        }, 5000);
    }

    private final android.content.BroadcastReceiver pairingWatcher = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (device == null) return;
            String address = device.getAddress();
            Wire.Network network = networkOf(address);
            if (network == null) return;
            if (BluetoothDevice.ACTION_PAIRING_REQUEST.equals(intent.getAction())) {
                String pin = prefs.getString(pinKey(address), "");
                if (pin.isEmpty()) return;
                int variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1);
                boolean answered = false;
                try {
                    // PIN entry (0) or 16-digit PIN (5) take the digits; passkey entry (1) takes the number.
                    if (variant == BluetoothDevice.PAIRING_VARIANT_PIN || variant == 5) {
                        answered = device.setPin(pin.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    } else if (variant == 1) {
                        Object ok = device.getClass().getMethod("setPasskey", int.class).invoke(device, Integer.parseInt(pin));
                        answered = !(ok instanceof Boolean) || (Boolean) ok;
                    }
                } catch (ReflectiveOperationException | RuntimeException notAllowed) { answered = false; }
                if (answered) {
                    pinAnswered.add(address.toUpperCase(java.util.Locale.ROOT));
                    if (isOrderedBroadcast()) abortBroadcast();
                }
                return;
            }
            int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1);
            int previous = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1);
            if (state == BluetoothDevice.BOND_BONDED) {
                pinAnswered.remove(address.toUpperCase(java.util.Locale.ROOT));
                // Paired again (in Android's screen after "Redefinir PIN", or by hand): connect to it now.
                PinFailure failure = pinFailures.get(network);
                if (failure != null && previous == BluetoothDevice.BOND_BONDING) {
                    pinFailures.remove(network);
                    handshakeLosses.remove(network);
                    userOff.remove(network);
                    prefs.edit().putBoolean(network.name() + ":auto", true).apply();
                    RadioSession session = sessions.get(network);
                    if (session == null || session.stopped) {
                        stopReconnectTask(network);
                        reconnectAttempts.remove(network);
                        handler.postDelayed(() -> { if (!closed) scheduleReconnect(network, 0); }, 1000);
                    }
                    update();
                }
            }
            // Bonding that ended without a bond: PIN refused, typed wrong or cancelled. "Device down" (4) and
            // "discovery in progress" (5) are not about the PIN.
            int reason = intent.getIntExtra("android.bluetooth.device.extra.REASON", -1);
            if (previous == BluetoothDevice.BOND_BONDING && state == BluetoothDevice.BOND_NONE && reason != 4 && reason != 5) {
                PinFailure waiting = pinFailures.get(network);
                if (waiting != null && waiting.handedToSystem) return; // the user is pairing in Android's screen
                boolean answered = pinAnswered.contains(address.toUpperCase(java.util.Locale.ROOT));
                pinFailed(network, answered ? getString(R.string.svc_saved_pin_refused)
                        : unbondReason(reason), false);
            }
        }
    };

    // ---- Last radio memory and automatic reconnection ----

    /**
     * Radios the user turned off ("Desligar"/"Desconectar"): not reconnected again, not even when the app comes back to
     * the screen, until the app is restarted or the user asks for a connection. Kept for the life of the process.
     */
    static final java.util.Set<Wire.Network> userOff = java.util.EnumSet.noneOf(Wire.Network.class);

    /** True when a radio is connected, connecting or waiting to reconnect. */
    private boolean hasWork() {
        for (Wire.Network network : Wire.Network.values()) {
            RadioSession session = sessions.get(network);
            if ((session != null && !session.stopped) || autoReconnect(network)) return true;
        }
        return false;
    }

    boolean autoReconnect(Wire.Network network) {
        return prefs.getBoolean(network.name() + ":auto", false) && !prefs.getString(network.name() + ":endpoint", "").isEmpty()
                && !userOff.contains(network);
    }

    boolean reconnecting(Wire.Network network) { return reconnectTasks.containsKey(network); }

    /** True while the app is after a radio: between reconnection attempts or in the middle of one. */
    boolean tryingToConnect(Wire.Network network) {
        RadioSession session = sessions.get(network);
        return reconnecting(network) || session != null && !session.stopped && !session.ready;
    }

    /** Text for the interface while a radio is between attempts, or null. */
    String reconnectStatus(Wire.Network network) {
        if (!reconnecting(network)) return null;
        Long wake = sleeping.get(network);
        if (wake != null) return getString(R.string.svc_sleeping_until,
                new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(wake)));
        return getString(R.string.svc_reconnecting_attempt, reconnectAttempts.getOrDefault(network, 1));
    }

    /** Describes the remembered radio, such as "Bluetooth · AA:BB:…", or an empty string. */
    String lastEndpointLabel(Wire.Network network) {
        String[] part = prefs.getString(network.name() + ":endpoint", "").split("\\|");
        switch (part[0]) {
            case "ble": return part.length > 1 ? "Bluetooth · " + prefs.getString(network.name() + ":endpoint-name", part[1]) : "";
            case "usb": return "USB";
            case "tcp": return part.length > 2 ? "Wi-Fi · " + part[1] + ":" + part[2] : "";
            default: return "";
        }
    }

    private void remember(Wire.Network network, String endpoint) {
        userOff.remove(network);
        pinFailures.remove(network);
        prefs.edit().putString(network.name() + ":endpoint", endpoint).putBoolean(network.name() + ":auto", true)
                .remove(network.name() + ":endpoint-name").apply();
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
    }

    void rememberBleName(Wire.Network network, String name) {
        if (name != null && !name.isEmpty()) prefs.edit().putString(network.name() + ":endpoint-name", name).apply();
    }

    /**
     * Stops trying to reach the last radio, also an attempt already under way. It is the user's choice ("Parar",
     * "Desconectar", "Agora não", the notification) and holds until a manual connection or the next time the app
     * starts: nothing in the background (reopening the screen, Bluetooth back on, an advert, the energy plan) retries.
     */
    void cancelReconnect(Wire.Network network) {
        userOff.add(network);
        RadioSession attempt = sessions.get(network);
        if (attempt != null && !attempt.ready) drop(network);
        prefs.edit().putBoolean(network.name() + ":auto", false).apply();
        openDeadline.remove(network);
        openFailures.remove(network);
        sleeping.remove(network);
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
        updateForeground();
        update();
    }

    private void stopReconnectTask(Wire.Network network) {
        Runnable task = reconnectTasks.remove(network);
        if (task != null) handler.removeCallbacks(task);
    }

    /** "Reconectar" pressed by the user: the radio turned off by hand is wanted again. */
    void reconnectByUser(Wire.Network network) {
        userOff.remove(network);
        pinFailures.remove(network);
        prefs.edit().putBoolean(network.name() + ":auto", true).apply();
        resumeSessions();
    }

    /** Starts at once a connection to each remembered radio that is not connected. Called when the app opens. */
    void resumeSessions() {
        if (closed) return;
        boolean any = false;
        for (Wire.Network network : Wire.Network.values()) {
            RadioSession session = sessions.get(network);
            if (!autoReconnect(network) || (session != null && !session.stopped)) continue;
            any = true;
            sleeping.remove(network);
            stopReconnectTask(network);
            reconnectAttempts.remove(network);
            scheduleReconnect(network, 0);
        }
        if (any && !foreground) startForegroundService(new Intent(this, MeshService.class));
    }

    // ---- Reconnection when the app opens ----

    /** How long the app waits for a remembered radio after it opens before offering to try again. */
    private static final long OPEN_WINDOW = 40_000L;
    private final Map<Wire.Network, Long> openDeadline = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, String> openFailures = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, String> reopenProblems = new EnumMap<>(Wire.Network.class);

    /**
     * The app came to the screen, started cold or from the background: tries at once each radio connected last that
     * is not connected now, even one disconnected by hand. If it is not ready within {@link #OPEN_WINDOW} (or cannot
     * be attempted, such as Bluetooth off), {@link #openFailure} says so and the app offers to try again.
     */
    void openAppReconnect() {
        if (closed) return;
        boolean any = false;
        for (Wire.Network network : Wire.Network.values()) {
            if (prefs.getString(network.name() + ":endpoint", "").isEmpty() || userOff.contains(network)) continue;
            // A refused PIN waits for the user to type it again; reconnecting would only bring the system dialog back.
            if (pinFailures.containsKey(network)) continue;
            RadioSession session = sessions.get(network);
            if (session != null && session.ready && !session.stopped) continue;
            // A radio the energy plan put to sleep stays asleep unless the user wants it woken when the app opens.
            if (sleeping.containsKey(network) && !wakeOnOpen(network)) continue;
            any |= openAttempt(network);
        }
        if (any && !foreground) startForegroundService(new Intent(this, MeshService.class));
        update();
    }

    /** "Tentar novamente" after a failed reconnection: a fresh attempt with a new waiting window. */
    void retryOpenReconnect(Wire.Network network) {
        if (closed || prefs.getString(network.name() + ":endpoint", "").isEmpty()) return;
        userOff.remove(network);
        if (openAttempt(network) && !foreground) startForegroundService(new Intent(this, MeshService.class));
        update();
    }

    private boolean openAttempt(Wire.Network network) {
        prefs.edit().putBoolean(network.name() + ":auto", true).apply();
        openFailures.remove(network);
        long deadline = SystemClock.elapsedRealtime() + OPEN_WINDOW;
        openDeadline.put(network, deadline);
        handler.postDelayed(() -> openWindowEnded(network, deadline), OPEN_WINDOW);
        RadioSession session = sessions.get(network);
        if (session != null && !session.stopped) return false; // already connecting: just wait for it
        sleeping.remove(network);
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
        scheduleReconnect(network, 0);
        return true;
    }

    private void openWindowEnded(Wire.Network network, long deadline) {
        Long current = openDeadline.get(network);
        if (current == null || current != deadline) return;
        RadioSession session = sessions.get(network);
        if (session != null && session.ready && !session.stopped) { openDeadline.remove(network); return; }
        String cause = session != null && session.stopped && session.status != null && !session.status.isEmpty() ? session.status + "." : null;
        failOpen(network, cause != null ? cause : getString(R.string.svc_radio_no_answer));
    }

    private void failOpen(Wire.Network network, String why) {
        if (openDeadline.remove(network) == null) return;
        openFailures.put(network, why);
        update();
    }

    /** Why the reconnection made when the app opened failed, or null while it is pending, done or dismissed. */
    String openFailure(Wire.Network network) { return openFailures.get(network); }

    void dismissOpenFailure(Wire.Network network) { openFailures.remove(network); update(); }

    private void scheduleReconnect(Wire.Network network, long delay) {
        if (closed || reconnecting(network) || !autoReconnect(network)) return;
        int attempt = reconnectAttempts.merge(network, 1, Integer::sum);
        long wait = delay >= 0 ? delay : PowerPolicy.reconnectDelay(plan(network), attempt);
        Runnable task = new Runnable() {
            @Override public void run() {
                if (reconnectTasks.get(network) != this) return;
                reconnectTasks.remove(network);
                sleeping.remove(network);
                RadioSession current = sessions.get(network);
                if (!autoReconnect(network) || (current != null && !current.stopped)) return;
                if (!reopen(network)) {
                    failOpen(network, reopenProblems.getOrDefault(network, getString(R.string.svc_open_failed)));
                    scheduleReconnect(network, -1);
                }
            }
        };
        reconnectTasks.put(network, task);
        handler.postDelayed(task, Math.max(0, wait));
        updateForeground();
        update();
    }

    /** Opens the remembered link again. Returns false when it cannot even be attempted now. */
    private boolean reopen(Wire.Network network) {
        String[] part = prefs.getString(network.name() + ":endpoint", "").split("\\|");
        reopenProblems.remove(network);
        try {
            switch (part[0]) {
                case "ble": {
                    if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                            != PackageManager.PERMISSION_GRANTED) {
                        reopenProblems.put(network, getString(R.string.svc_no_bt_permission));
                        return false;
                    }
                    BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
                    BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
                    if (adapter == null || !adapter.isEnabled()) {
                        reopenProblems.put(network, getString(R.string.svc_phone_bt_off));
                        return false;
                    }
                    openBle(network, adapter.getRemoteDevice(part[1]));
                    return true;
                }
                case "usb": {
                    UsbManager usb = getSystemService(UsbManager.class);
                    int vendor = Integer.parseInt(part[1]), product = Integer.parseInt(part[2]);
                    for (UsbDevice device : usb.getDeviceList().values()) {
                        if (device.getVendorId() == vendor && device.getProductId() == product && usb.hasPermission(device)) {
                            openUsb(network, device, Integer.parseInt(part[3]));
                            return true;
                        }
                    }
                    reopenProblems.put(network, getString(R.string.svc_usb_not_connected));
                    return false;
                }
                case "tcp":
                    openTcp(network, part[1], Integer.parseInt(part[2]));
                    return true;
                default:
                    return false;
            }
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private void updateForeground() {
        if (!foreground) return;
        String text = foregroundSummary();
        if (text.equals(foregroundText)) return;
        getSystemService(NotificationManager.class).notify(1, foregroundNotification(text));
    }

    private String foregroundSummary() {
        List<String> parts = new ArrayList<>();
        for (Wire.Network network : Wire.Network.values()) {
            RadioSession session = sessions.get(network);
            if (reconnecting(network)) parts.add(getString(R.string.svc_fg_reconnecting, network.title));
            else if (session != null && session.ready) parts.add(getString(R.string.svc_fg_connected, network.title));
            else if (session != null && !session.stopped) parts.add(getString(R.string.svc_fg_connecting, network.title));
        }
        return parts.isEmpty() ? getString(R.string.svc_fg_active) : String.join(" · ", parts);
    }

    private Notification foregroundNotification(String text) {
        foregroundText = text;
        PendingIntent launch = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder = new Notification.Builder(this, "radios").setSmallIcon(R.drawable.ic_mesh)
                .setContentTitle("Mesh Unity").setContentText(text).setContentIntent(launch).setOngoing(true);
        boolean reconnecting = false;
        for (Wire.Network network : Wire.Network.values()) reconnecting |= tryingToConnect(network);
        if (reconnecting) {
            PendingIntent stop = PendingIntent.getService(this, 3, new Intent(this, MeshService.class).setAction(ACTION_STOP_RECONNECT),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            builder.addAction(new Notification.Action.Builder(null, getString(R.string.svc_stop_reconnect), stop).build());
        }
        return builder.build();
    }

    private void notifyIncoming(Store.Chat chat) {
        boolean group = BROADCAST.equals(chat.peer);
        String author = store.label(chat.net, chat.author);
        String title = author;
        if (group) {
            ManagedGroups.Group managedGroup = managed.at(chat.net, chat.channel);
            RadioSession session = sessions.get(chat.net);
            String name = managedGroup != null ? managedGroup.name
                    : session == null ? "" : session.channels.getOrDefault(chat.channel, "");
            title = name.isEmpty() ? getString(R.string.chat_channel_number, chat.channel) : name;
        }
        RadioSession own = sessions.get(chat.net);
        boolean mention = !chat.outgoing && own != null && Mentions.mentions(chat.body, own.deviceName, own.shortName);
        notifier.show(chat, author, title, mention);
    }

    void subscribe(Runnable callback) { listeners.add(callback); }
    void unsubscribe(Runnable callback) { listeners.remove(callback); }

    void update() {
        handler.removeCallbacks(refresh);
        handler.postDelayed(refresh, 100);
    }

    private void ensureForeground() {
        if (foreground) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("radios", getString(R.string.svc_channel_radios), NotificationManager.IMPORTANCE_LOW));
        startForegroundWithTypes(foregroundNotification(foregroundSummary()));
        foreground = true;
    }

    /** Connected device always; location too while the phone GPS feeds the mesh, so it keeps working in the background. */
    private void startForegroundWithTypes(Notification notification) {
        if (Build.VERSION.SDK_INT < 29) { startForeground(1, notification); return; }
        int types = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
        if (phoneGps() && locationAllowed()) types |= android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        try { startForeground(1, notification, types); }
        catch (RuntimeException notAllowedNow) {
            startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        }
    }

    // ---- Energy plan per radio, battery limits and position sharing ----------------------------------------

    /** Saved settings as the pure-Java policy reads them. */
    static PowerPolicy.Settings settings(SharedPreferences prefs) {
        return new PowerPolicy.Settings() {
            @Override public String text(String key, String fallback) { return prefs.getString(key, fallback); }
            @Override public int number(String key, int fallback) { return prefs.getInt(key, fallback); }
            @Override public boolean flag(String key, boolean fallback) { return prefs.getBoolean(key, fallback); }
        };
    }

    static PowerPolicy.Editor editor(SharedPreferences.Editor edit) {
        return new PowerPolicy.Editor() {
            @Override public void text(String key, String value) { edit.putString(key, value); }
            @Override public void number(String key, int value) { edit.putInt(key, value); }
            @Override public void flag(String key, boolean value) { edit.putBoolean(key, value); }
        };
    }

    /** 0.3.2: energy, battery and position settings became per radio; the old global values seed both radios. */
    static void migrateEnergy(SharedPreferences prefs) {
        if (prefs.getBoolean("energy-per-radio", false)) return;
        SharedPreferences.Editor edit = prefs.edit();
        String profile = PowerPolicy.Profile.of(prefs.getString("power-profile", "BALANCED")).name();
        boolean sleep = prefs.getBoolean("power-sleep", true);
        int quiet = prefs.getInt("power-quiet", 10), wake = prefs.getInt("power-wake", 15);
        for (Wire.Network network : Wire.Network.values()) {
            String p = network.name() + ":";
            if (prefs.contains(p + "power-profile")) continue;
            if (profile.equals("SAVER") && (!sleep || quiet != 10 || wake != 15)) {
                PowerPolicy.Plan custom = PowerPolicy.Plan.preset(PowerPolicy.Profile.SAVER);
                custom.sleep = sleep;
                custom.quietMinutes = quiet;
                custom.wakeMinutes = wake;
                custom.saveCustom(editor(edit), p);
                edit.putString(p + "power-profile", "CUSTOM");
            } else edit.putString(p + "power-profile", profile);
            edit.putString(p + "battery-type", prefs.getString("battery-type", "LI_ION"));
            edit.putInt(p + "battery-min", prefs.getInt("battery-min", 15));
            edit.putInt(p + "battery-max", prefs.getInt("battery-max", 100));
            edit.putBoolean(p + "battery-shutdown", prefs.getBoolean("battery-shutdown", false));
            edit.putString(p + "gps-source", prefs.getString("gps-source", "off"));
            edit.putInt(p + "gps-interval", prefs.getInt("gps-interval", 15));
        }
        edit.putBoolean("energy-per-radio", true).apply();
    }

    private boolean phoneSaverActive;
    private final Map<Wire.Network, Long> powerAdjusted = new EnumMap<>(Wire.Network.class);

    /** The energy plan in force for a radio (the power-saving preset while the phone battery rule is active). */
    PowerPolicy.Plan plan(Wire.Network network) {
        return PowerPolicy.Plan.load(settings(prefs), network.name() + ":", phoneSaverActive);
    }

    boolean phoneSaverActive() { return phoneSaverActive; }

    PowerPolicy.Battery batteryType(Wire.Network network) {
        return PowerPolicy.Battery.of(prefs.getString(network.name() + ":battery-type", "LI_ION"));
    }

    /** Battery profile of the connected radio of a network (its own, else the network's chemistry). */
    PowerPolicy.BatteryProfile batteryProfile(Wire.Network network) {
        RadioSession radio = sessions.get(network);
        return PowerPolicy.BatteryProfile.load(settings(prefs), network.name() + ":", radio == null ? "" : radio.self);
    }

    /** Radio charge in percent (reported, or estimated from the recent average voltage), or -1. */
    int batteryPercent(Wire.Network network) {
        RadioSession radio = sessions.get(network);
        if (radio == null) return -1;
        Double average = radio.voltages.average(System.currentTimeMillis());
        return PowerPolicy.charge(radio.battery, average != null ? average : radio.voltage, batteryProfile(network));
    }

    /** Warning when the radio's readings do not fit the chosen chemistry, or null. */
    String batteryMismatch(Wire.Network network) {
        RadioSession radio = sessions.get(network);
        if (radio == null || radio.voltage == null || radio.externalPower) return null;
        return batteryProfile(network).mismatch(radio.voltage, radio.voltages.highest(System.currentTimeMillis()));
    }

    /** Phone charge in percent, or -1. */
    int phoneBattery() {
        android.os.BatteryManager manager = getSystemService(android.os.BatteryManager.class);
        return manager == null ? -1 : manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    /** Reconnects now a radio that the energy plan disconnected. */
    void wake(Wire.Network network) {
        if (sleeping.remove(network) == null) return;
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
        scheduleReconnect(network, 0);
    }

    /** True while a radio is disconnected on purpose by its energy plan. */
    boolean asleep(Wire.Network network) { return sleeping.containsKey(network); }

    boolean wakeOnOpen(Wire.Network network) { return prefs.getBoolean(network.name() + ":wake-open", true); }

    boolean wakeOnMessage(Wire.Network network) { return prefs.getBoolean(network.name() + ":wake-message", true); }

    /**
     * Reconnects a remembered radio at once: one the energy plan put to sleep, one between reconnection attempts or
     * one whose link dropped. Called when the user opens messages or settings and by the advert watcher.
     */
    void reconnectNow(Wire.Network network) {
        RadioSession session = sessions.get(network);
        if (closed || !autoReconnect(network) || (session != null && !session.stopped)) return;
        sleeping.remove(network);
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
        scheduleReconnect(network, 0);
        if (!foreground) startForegroundService(new Intent(this, MeshService.class));
    }

    /** Closes the link and reconnects at once, so the radio sends its configuration and hardware again. */
    void reload(Wire.Network network) {
        if (!autoReconnect(network)) return;
        drop(network);
        awakeSince.remove(network);
        sleeping.remove(network);
        stopReconnectTask(network);
        reconnectAttempts.remove(network);
        scheduleReconnect(network, 300);
    }
    /** Applies a profile, battery or location change made in the settings. */
    void powerSettingsChanged() {
        mismatchWarned.clear();
        lowWarned.clear();
        for (Wire.Network network : Wire.Network.values()) {
            if (!plan(network).sleep) wake(network);
            RadioSession radio = sessions.get(network);
            if (radio != null && radio.ready) applyLink(radio);
        }
        lowWarned.clear();
        highWarned.clear();
        updatePhoneLocation();
        if (foreground) startForegroundWithTypes(foregroundNotification(foregroundSummary()));
        update();
    }

    /** Bluetooth connection priority of the plan: low power, balanced or high (shorter connection interval). */
    private void applyLink(RadioSession radio) {
        if (radio.link instanceof RadioLink.Ble) ((RadioLink.Ble) radio.link).priority(plan(radio.network).linkPriority);
    }

    /** Hop limit of a Meshtastic message: from the hops known to the destination, between the radio's minimum and maximum. */
    private int hopLimit(Wire.Network network, String peer) {
        int min = prefs.getInt(network.name() + ":hop-min", 1), max = prefs.getInt(network.name() + ":hop-max", 3);
        return PowerPolicy.hopsFor(BROADCAST.equals(peer) ? -1 : store.hops(network, peer), min, max);
    }

    private boolean pendingWork(Wire.Network network, RadioSession radio) {
        if (!store.due(network, radio.self).isEmpty()) return true;
        ArrayDeque<VoiceTx> queue = voiceQueues.get(network);
        if (queue != null && !queue.isEmpty()) return true;
        for (Store.Job job : inFlight.values()) if (job.net == network) return true;
        for (InVoice input : assembling.values()) if (input.radio.network == network) return true;
        for (SentVoice clip : sentVoice.values()) if (clip.radio.network == network && clip.deadline > 0) return true;
        return false;
    }

    private void powerTick() {
        if (closed) return;
        long elapsed = SystemClock.elapsedRealtime(), now = System.currentTimeMillis();
        updatePhoneSaver();
        for (Wire.Network network : Wire.Network.values()) {
            RadioSession radio = sessions.get(network);
            if (radio == null || !radio.ready) continue;
            PowerPolicy.Plan plan = plan(network);
            checkBattery(network, radio);
            syncAdvertLocation(radio, false);
            sharePosition(network, radio, now);
            adaptPower(network, radio, plan, elapsed);
            long awake = elapsed - awakeSince.getOrDefault(network, elapsed);
            long lastTraffic = Math.max(radio.lastActivity, now - awake);
            if (PowerPolicy.shouldSleep(plan, pendingWork(network, radio), now - lastTraffic, awake)) {
                long wake = now + Math.max(1, plan.wakeMinutes) * 60_000L;
                drop(network);
                awakeSince.remove(network);
                sleeping.put(network, wake);
                stopReconnectTask(network);
                reconnectAttempts.remove(network);
                scheduleReconnect(network, wake - now);
            }
        }
        updateAdvertWatch();
        handler.postDelayed(powerTick, 5000);
    }

    /** "Troca automática pela bateria do celular": both radios use the power-saving preset while the phone is low. */
    private void updatePhoneSaver() {
        int threshold = prefs.getInt("phone-saver", 0);
        android.os.BatteryManager manager = getSystemService(android.os.BatteryManager.class);
        boolean active = threshold > 0 && manager != null && PowerPolicy.phoneSaver(phoneSaverActive,
                manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY), manager.isCharging(), threshold);
        if (active == phoneSaverActive) return;
        phoneSaverActive = active;
        powerNotice(null, active ? getString(R.string.svc_phone_battery_low) : getString(R.string.svc_power_restored),
                active ? getString(R.string.svc_phone_battery_low_text)
                        : getString(R.string.svc_power_restored_text));
        powerSettingsChanged();
    }

    /**
     * Adaptive transmit power: from the weakest neighbour heard directly in the last 30 minutes. MeshCore changes power
     * without restarting, so it is checked every 10 minutes; a Meshtastic LoRa write may restart the radio, so it is
     * checked at most every 6 hours and only for a change of 3 dB or more with nothing waiting to be sent.
     */
    private void adaptPower(Wire.Network network, RadioSession radio, PowerPolicy.Plan plan, long elapsed) {
        if (!plan.adaptivePower || radio.busy()) return;
        boolean meshCore = network == Wire.Network.MESHCORE;
        Long last = powerAdjusted.get(network);
        if (last != null && elapsed - last < (meshCore ? 10 * 60_000L : 6 * 60 * 60_000L)) return;
        if (elapsed - awakeSince.getOrDefault(network, elapsed) < 5 * 60_000L) return;
        powerAdjusted.put(network, elapsed);
        Float weakest = store.weakestNeighbourSnr(network, System.currentTimeMillis() - 30 * 60_000L);
        if (weakest == null) return;
        if (meshCore) {
            int current = radio.mcTxPower;
            int max = radio.mcMaxTxPower > 0 ? Math.min(plan.powerMax, radio.mcMaxTxPower) : plan.powerMax;
            int next = PowerPolicy.adaptPower(current, weakest, Math.min(plan.powerMin, max), max);
            if (current != RadioSession.MC_POWER_UNKNOWN && current > 0 && next != current) radio.setMeshCoreTxPower(next, ok -> update());
        } else if (!pendingWork(network, radio)) {
            int current = radio.mtSection(6).number(10);
            int next = PowerPolicy.adaptPower(current, weakest, plan.powerMin, plan.powerMax);
            if (Math.abs(next - (current <= 0 ? plan.powerMax : current)) >= 3) {
                radio.setMeshtasticConfigQuietly(6, new Wire.Proto().value(10, next), new int[]{10}, ok -> update());
            }
        }
    }

    private void checkBattery(Wire.Network network, RadioSession radio) {
        String mismatch = batteryMismatch(network);
        if (mismatch != null && mismatchWarned.add(network))
            powerNotice(network, getString(R.string.svc_radio_battery_check_type, network.title), mismatch);
        int percent = batteryPercent(network);
        if (percent < 0 || radio.externalPower) return;
        String p = network.name() + ":";
        int minimum = prefs.getInt(p + "battery-min", 15), maximum = prefs.getInt(p + "battery-max", 100);
        if (minimum > 0 && percent <= minimum) {
            if (lowWarned.add(network)) {
                boolean shutdown = prefs.getBoolean(p + "battery-shutdown", false) && network == Wire.Network.MESHTASTIC;
                powerNotice(network, getString(R.string.svc_radio_battery_at, network.title, percent),
                        shutdown ? getString(R.string.svc_battery_min_shutdown, minimum)
                                : getString(R.string.svc_battery_min, minimum));
                if (shutdown) radio.meshtasticAction(98, 5, ok -> { });
            }
        } else if (percent > minimum + 5) lowWarned.remove(network);
        if (maximum < 100 && percent >= maximum) {
            if (highWarned.add(network)) powerNotice(network, getString(R.string.svc_radio_charge_at, network.title, percent),
                    getString(R.string.svc_battery_max, maximum));
        } else if (percent < maximum - 5) highWarned.remove(network);
    }

    private void powerNotice(Wire.Network network, String title, String text) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        String channel = NotifyStyle.ensure(this, prefs, NotifyStyle.ALERTS);
        PendingIntent launch = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(network == null ? 19 : 20 + network.ordinal(), new Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_mesh)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(launch).setAutoCancel(true).build());
    }

    // ---- "Reconectar ao chegar mensagem": watching the radio's Bluetooth advertising ----

    private final Map<Wire.Network, android.bluetooth.le.ScanCallback> watchers = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Long> advertSeen = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Long> watchSince = new EnumMap<>(Wire.Network.class);
    private final Map<Wire.Network, Long> watchReconnect = new EnumMap<>(Wire.Network.class);

    /**
     * While a Bluetooth radio is away (put to sleep by the plan, or out of reach), a low-power scan filtered on its
     * address watches its advertising. A Meshtastic radio in power saving switches Bluetooth back on when a message
     * for the phone arrives: advertising that reappears after 30 s of silence means there is something to fetch.
     * A radio that comes back within reach after losing the link is reconnected at its first advert.
     */
    private void updateAdvertWatch() {
        for (Wire.Network network : Wire.Network.values()) {
            RadioSession session = sessions.get(network);
            String[] part = prefs.getString(network.name() + ":endpoint", "").split("\\|");
            boolean away = autoReconnect(network) && (session == null || session.stopped) && reconnecting(network);
            boolean want = away && wakeOnMessage(network) && "ble".equals(part[0]) && part.length > 1;
            if (want && !watchers.containsKey(network)) startWatch(network, part[1]);
            else if (!want && watchers.containsKey(network)) stopWatch(network);
        }
    }

    private void startWatch(Wire.Network network, String address) {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) return;
        Long last = watchReconnect.get(network);
        if (last != null && SystemClock.elapsedRealtime() - last < 20_000L) return;
        BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        if (adapter == null || !adapter.isEnabled() || adapter.getBluetoothLeScanner() == null) return;
        android.bluetooth.le.ScanCallback callback = new android.bluetooth.le.ScanCallback() {
            @Override public void onScanResult(int type, android.bluetooth.le.ScanResult result) { handler.post(() -> advertSeen(network)); }
        };
        try {
            adapter.getBluetoothLeScanner().startScan(
                    java.util.Collections.singletonList(new android.bluetooth.le.ScanFilter.Builder().setDeviceAddress(address).build()),
                    new android.bluetooth.le.ScanSettings.Builder().setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_POWER).build(),
                    callback);
            watchers.put(network, callback);
            watchSince.put(network, SystemClock.elapsedRealtime());
            advertSeen.remove(network);
        } catch (SecurityException | IllegalArgumentException | IllegalStateException unavailable) { }
    }

    private void stopWatch(Wire.Network network) {
        android.bluetooth.le.ScanCallback callback = watchers.remove(network);
        if (callback == null) return;
        BluetoothManager bluetooth = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        try {
            if (adapter != null && adapter.getBluetoothLeScanner() != null) adapter.getBluetoothLeScanner().stopScan(callback);
        } catch (SecurityException | IllegalStateException ignored) { }
    }

    private void advertSeen(Wire.Network network) {
        if (!watchers.containsKey(network)) return;
        long now = SystemClock.elapsedRealtime();
        Long previous = advertSeen.put(network, now);
        long silentSince = previous != null ? previous : watchSince.getOrDefault(network, now);
        if (!sleeping.containsKey(network) || now - silentSince >= 30_000L) {
            stopWatch(network);
            watchReconnect.put(network, now);
            reconnectNow(network);
        }
    }

    // ---- Tempo de ar ----

    /** How long an automatic job waits when the hour's share of time on air is used up. */
    private static final long AIRTIME_WAIT = 30_000L;

    /** Share of the hour (%) the automatic traffic of this network may use: "Tempo de ar automático" in Ajustes. */
    int airtimePercent(Wire.Network network) {
        return Math.max(AirtimeBudget.MIN_PERCENT, Math.min(AirtimeBudget.MAX_PERCENT,
                prefs.getInt(network.name() + ":airtime-percent", AirtimeBudget.DEFAULT_PERCENT)));
    }

    /**
     * Whether automatic traffic of {@code kind}, about {@code ms} on air, may go now through this radio. A transmission
     * held back is counted, for Ajustes. Messages the user sends are never held.
     */
    private boolean airtimeAllows(RadioSession radio, AirtimeBudget.Kind kind, int ms) {
        if (radio == null) return false;
        long now = SystemClock.elapsedRealtime();
        if (radio.airtime.allows(kind, ms, airtimePercent(radio.network),
                radio.network == Wire.Network.MESHTASTIC ? radio.channelUse : null, now)) return true;
        radio.airtime.hold(kind, now);
        return false;
    }

    /** The kind of traffic a queued job is, from its id: the app's own control traffic, or a retry of a message. */
    static AirtimeBudget.Kind kindOf(Store.Job job) {
        String id = job.id;
        if (id.startsWith("receipt:") || id.startsWith("voiceack:") || id.startsWith("nack:")) return AirtimeBudget.Kind.RECEIPT;
        if (id.startsWith("gw:")) return AirtimeBudget.Kind.GATEWAY;
        if (id.startsWith("request:") || id.startsWith("history:") || id.startsWith("group-control:")) return AirtimeBudget.Kind.GROUP;
        return job.tries > 0 ? AirtimeBudget.Kind.RESEND : AirtimeBudget.Kind.USER;
    }

    // ---- Presence scan ----

    private final Map<String, Long> probed = new HashMap<>();

    /**
     * Presence scan of an open conversation: asks a node for telemetry, so its answer refreshes "online" and the signal.
     * At most once per {@code intervalMillis} per node, and never while the radio is busy sending.
     */
    boolean probe(Wire.Network network, String id, long intervalMillis) {
        RadioSession radio = sessions.get(network);
        if (radio == null || !radio.ready || radio.busy() || BROADCAST.equals(id) || id.equals(radio.self)) return false;
        String key = network.name() + ":" + id;
        long now = SystemClock.elapsedRealtime();
        Long last = probed.get(key);
        if (last != null && now - last < intervalMillis) return false;
        probed.put(key, now);
        if (!airtimeAllows(radio, AirtimeBudget.Kind.PRESENCE, radio.airtimeMs(40))) return false;
        radio.as(AirtimeBudget.Kind.PRESENCE);
        try { requestTelemetry(network, id, ok -> { }); }
        catch (RuntimeException unavailable) { return false; }
        return true;
    }

    // ---- Position ----

    String gpsSource(Wire.Network network) { return prefs.getString(network.name() + ":gps-source", "off"); }

    int gpsInterval(Wire.Network network) { return Math.max(1, prefs.getInt(network.name() + ":gps-interval", 15)); }

    boolean phoneGps() {
        for (Wire.Network network : Wire.Network.values()) if ("phone".equals(gpsSource(network))) return true;
        return false;
    }

    private boolean locationAllowed() {
        return checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void updatePhoneLocation() {
        stopPhoneLocation();
        if (!phoneGps() || !locationAllowed()) return;
        android.location.LocationManager manager = getSystemService(android.location.LocationManager.class);
        if (manager == null) return;
        int minutes = Integer.MAX_VALUE;
        for (Wire.Network network : Wire.Network.values()) if ("phone".equals(gpsSource(network))) minutes = Math.min(minutes, gpsInterval(network));
        long interval = minutes * 60_000L;
        phoneLocation = new android.location.LocationListener() {
            @Override public void onLocationChanged(android.location.Location fix) {
                if (lastFix == null || !fix.hasAccuracy() || !lastFix.hasAccuracy() || fix.getAccuracy() <= lastFix.getAccuracy() * 2
                        || fix.getTime() - lastFix.getTime() > 120_000L) lastFix = fix;
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, android.os.Bundle extras) { }
        };
        for (String provider : new String[]{android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER}) {
            try {
                if (manager.isProviderEnabled(provider)) manager.requestLocationUpdates(provider, interval / 2, 25f, phoneLocation, handler.getLooper());
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
    }

    private void stopPhoneLocation() {
        if (phoneLocation == null) return;
        android.location.LocationManager manager = getSystemService(android.location.LocationManager.class);
        try { if (manager != null) manager.removeUpdates(phoneLocation); } catch (SecurityException ignored) { }
        phoneLocation = null;
    }

    private long advertLocationTry;

    /**
     * MeshCore leaves the coordinates out of its adverts while the radio's location policy is off, so other nodes never
     * see where it is. Sharing the position (phone or radio GPS) turns the policy on; when sharing stops, it goes off
     * again, but only if the app was the one that turned it on.
     */
    private void syncAdvertLocation(RadioSession radio, boolean force) {
        if (radio.network != Wire.Network.MESHCORE || !radio.ready) return;
        boolean wanted = force || !"off".equals(gpsSource(Wire.Network.MESHCORE));
        if (wanted == (radio.mcLocationPolicy != 0)) return;
        if (!wanted && !prefs.getBoolean("MESHCORE:loc-auto", false)) return;
        long elapsed = SystemClock.elapsedRealtime();
        if (!force && elapsed - advertLocationTry < 60_000L) return;
        advertLocationTry = elapsed;
        radio.setMeshCoreOptions(radio.mcManualAdd, radio.mcTelemetry, wanted ? 1 : 0, ok -> {
            if (ok) prefs.edit().putBoolean("MESHCORE:loc-auto", wanted).apply();
        });
    }

    private void sharePosition(Wire.Network network, RadioSession radio, long now) {
        if (!"phone".equals(gpsSource(network)) || lastFix == null || now - lastFix.getTime() > 10 * 60_000L || radio.busy()) return;
        long interval = gpsInterval(network) * 60_000L;
        if (now - lastPositionSent.getOrDefault(network, 0L) < interval) return;
        int ms = radio.airtimeMs(network == Wire.Network.MESHCORE ? RadioSession.MC_ADVERT_BYTES : 40);
        if (!airtimeAllows(radio, AirtimeBudget.Kind.POSITION, ms)) {
            lastPositionSent.put(network, now - interval + 60_000L); // tries again in a minute
            return;
        }
        lastPositionSent.put(network, now);
        radio.as(AirtimeBudget.Kind.POSITION).sendPosition(lastFix.getLatitude(), lastFix.getLongitude(),
                lastFix.hasAltitude() ? (int) Math.round(lastFix.getAltitude()) : Integer.MIN_VALUE, ok -> { });
    }

    /** Sends the newest phone position now through one radio, or every connected radio when {@code only} is null. */
    boolean sendPositionNow(android.location.Location fix, Wire.Network only) {
        boolean sent = false;
        for (RadioSession radio : sessions.values()) {
            if (radio == null || !radio.ready || (only != null && radio.network != only)) continue;
            syncAdvertLocation(radio, true);
            radio.sendPosition(fix.getLatitude(), fix.getLongitude(), fix.hasAltitude() ? (int) Math.round(fix.getAltitude()) : Integer.MIN_VALUE, ok -> { });
            lastPositionSent.put(radio.network, System.currentTimeMillis());
            sent = true;
        }
        lastFix = fix;
        return sent;
    }
    RadioSession session(Wire.Network network) { return sessions.get(network); }

    private final java.util.EnumMap<Wire.Network, UsageHistory> usage = new java.util.EnumMap<>(Wire.Network.class);

    /** The last 24 hours of a radio (charge and packets per hour), kept across restarts. */
    synchronized UsageHistory usage(Wire.Network network) {
        UsageHistory history = usage.get(network);
        if (history == null) {
            history = UsageHistory.load(prefs.getString("usage-history:" + network.name(), null), System.currentTimeMillis());
            usage.put(network, history);
        }
        return history;
    }

    private void saveUsage() {
        android.content.SharedPreferences.Editor editor = prefs.edit();
        boolean any = false;
        synchronized (this) {
            for (java.util.Map.Entry<Wire.Network, UsageHistory> entry : usage.entrySet()) {
                if (!entry.getValue().takeDirty()) continue;
                editor.putString("usage-history:" + entry.getKey().name(), entry.getValue().save());
                any = true;
            }
        }
        if (any) editor.apply();
    }

    private RadioSession newSession(Wire.Network network) {
        drop(network);
        RadioSession session = new RadioSession(handler, network, this);
        session.hopLimit = peer -> hopLimit(network, peer);
        session.usage = usage(network);
        sessions.put(network, session);
        return session;
    }

    void connectTcp(Wire.Network network, String host, int port) {
        remember(network, "tcp|" + host + "|" + port);
        openTcp(network, host, port);
    }

    void connectUsb(Wire.Network network, UsbDevice device, int baud) {
        remember(network, "usb|" + device.getVendorId() + "|" + device.getProductId() + "|" + baud);
        openUsb(network, device, baud);
    }

    void connectBle(Wire.Network network, BluetoothDevice device) {
        remember(network, "ble|" + device.getAddress());
        openBle(network, device);
    }

    private void openTcp(Wire.Network network, String host, int port) {
        RadioSession session = newSession(network);
        session.link = new RadioLink.Tcp(handler, session, network, host, port);
        session.link.start();
        update();
    }

    private void openUsb(Wire.Network network, UsbDevice device, int baud) {
        RadioSession session = newSession(network);
        session.link = new RadioLink.Usb(handler, session, network, getSystemService(UsbManager.class), device, baud);
        session.link.start();
        update();
    }

    private void openBle(Wire.Network network, BluetoothDevice device) {
        RadioSession session = newSession(network);
        session.link = new RadioLink.Ble(handler, session, network, this, device);
        session.link.start();
        update();
    }

    /** Disconnects at the user's request: the radio is not reconnected automatically afterwards. */
    void disconnect(Wire.Network network) {
        userOff.add(network);
        pinFailures.remove(network);
        cancelReconnect(network);
        drop(network);
    }

    private void drop(Wire.Network network) {
        RadioSession old = sessions.remove(network);
        if (old != null) old.close();
        nextSend.remove(network);
        cancelVoice(network);
        updateForeground();
        update();
    }

    /**
     * "Encerrar aplicativo", in this order: every radio disconnected with its Bluetooth, Wi-Fi or USB link closed;
     * the foreground service stopped and its notification removed; reconnection, sleep and wake timers, GPS and
     * advert scans cancelled (the automatic reconnection is turned off, so neither the system restart of the service
     * nor BootReceiver brings it back until the app is opened); pending data saved. The message queue already lives
     * in the database, and the preferences are written when the service stops.
     */
    void shutdown() {
        userOff.clear();
        stopRadios();
        stopPhoneLocation();
        for (Wire.Network network : Wire.Network.values()) stopWatch(network);
        handler.removeCallbacksAndMessages(null);
        saveMirror();
    }

    void stopRadios() {
        for (Wire.Network network : Wire.Network.values()) disconnect(network);
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foreground = false;
        }
        stopSelf();
    }

    private void cancelVoice(Wire.Network network) {
        ArrayDeque<VoiceTx> queue = voiceQueues.remove(network);
        if (queue != null) for (VoiceTx tx : queue) if (tx.chatId != null) store.status(tx.chatId, "Envio de voz interrompido"); // chave interna
        sentVoice.entrySet().removeIf(entry -> {
            if (entry.getValue().radio.network != network) return false;
            Store.Chat chat = store.chat(entry.getKey());
            if (chat != null && chat.delivery < 2 && (chat.state.contains("aguardando confirmação do áudio") || chat.state.contains("aguardando confirmação da imagem"))) { // chave interna
                store.status(chat.id, "Envio de voz interrompido"); // chave interna
            }
            return true;
        });
    }

    /**
     * Queues a text written on this phone on the radio of {@code network} and returns the id of its bubble (null when
     * nothing was queued). On a bridged channel the bridge also carries it to the other network.
     */
    String sendText(Wire.Network network, String peer, int channel, String text, boolean reliable) {
        String id = queueText(network, peer, channel, text, reliable);
        if (id != null) bridgeOwn(network, peer, channel, text, id);
        return id;
    }

    /** Queues a text on the radio of {@code network}; what the bridge sends comes through here, never bridged again. */
    private String queueText(Wire.Network network, String peer, int channel, String text, boolean reliable) {
        String[] gateway = viaGateway(network, peer);
        if (gateway != null) return sendViaGateway(network, peer, text, gateway);
        wake(network);
        RadioSession radio = sessions.get(network);
        String self = radio != null && radio.ready ? radio.self : prefs.getString(network.name() + ":last-self", "");
        if (self.isEmpty()) throw new IllegalStateException(getString(R.string.svc_connect_radio_first, network.title));
        if (self.equals(peer)) throw new IllegalArgumentException(getString(R.string.svc_pick_other_radio));
        if (BROADCAST.equals(peer) && channel >= ManagedGroups.FIRST_CHANNEL) {
            managed.send(requireRadio(network), managed.at(network, channel), text.trim());
            update();
            return null;
        }
        boolean group = BROADCAST.equals(peer);
        text = text.trim();
        if (text.isEmpty()) return null;
        // MeshCore, radios that do not keep each other, Mesh Unity on both sides: through #meshunity.
        if (!group && openRoute(network, peer) == 1 && openReady(network)) return openSendText(radio, network, self, peer, text);
        int max = network == Wire.Network.MESHCORE ? (group ? 100 : 145) : 200;
        // Meshtastic private text with receipt: plain text on the air (buzzer, other apps), receipt by packet id.
        boolean plainReceipt = reliable && !group && network == Wire.Network.MESHTASTIC;
        // Meshtastic channel text: the same request on the channel; the nodes online now are the expected receivers.
        List<String> expected = !reliable && group && network == Wire.Network.MESHTASTIC && prefs.getBoolean("channel-receipts", true)
                ? onlinePeers(network, self) : java.util.Collections.emptyList();
        boolean channelReceipt = !expected.isEmpty();
        if ((!reliable || plainReceipt) && Wire.utf(text).length > max) throw new IllegalArgumentException("Limite de " + max + " bytes UTF-8"); // chave interna
        Group policy = reliable && group ? group(network, channel) : null;
        if (reliable && group && policy == null) throw new IllegalArgumentException(getString(R.string.svc_setup_receipt_group));
        Reliable packet = !reliable || plainReceipt ? null : group ? Reliable.group(policy.code, policy.secret, self, text) : Reliable.text(text);
        String id = key(network, packet == null ? Wire.hex(Reliable.id(), 0, 8) : packet.key());
        long now = System.currentTimeMillis();
        // "@todos" on a Meshtastic text also rings the radios (bell character); the bubble keeps the plain text.
        byte[] payload = packet == null ? Wire.utf(Mentions.outgoing(network, text, true)) : packet.encode();
        boolean trackedGroup = policy != null && policy.members.stream().anyMatch(member -> !self.equals(member));
        int mode = trackedGroup ? Store.TRACKED_GROUP : group ? Store.SEND_ONCE : reliable ? Store.APPLICATION : Store.NATIVE;
        int attempts = mode == Store.SEND_ONCE ? 1 : prefs.getInt("tries", 4);
        long period = prefs.getInt("period", 45) * 1000L;
        Store.Chat chat = new Store.Chat(id, network, peer, channel, self, text, null, true, now, "Na fila", // chave interna
                policy == null ? "" : policy.key, policy == null ? null : payload);
        Store.Job job = new Store.Job(id, network, peer, channel, self, plainReceipt || channelReceipt ? TEXT_RECEIPT : reliable ? UNITY : TEXT, payload,
                mode, 0, attempts, period, now);
        store.queue(chat, java.util.Collections.singletonList(job));
        if (policy != null) for (String member : policy.members) if (!member.equals(self)) store.expect(id, member);
        for (String node : expected) store.expect(id, node);
        update();
        return id;
    }

    /**
     * Shares a location. Meshtastic: a waypoint (port 8, 📍, valid for 24 h) that the official app places on its
     * map; Mesh Unity shows it as a location card. MeshCore has no waypoint: a text with a geo: link, which Mesh
     * Unity turns into the same card and other apps show as text.
     */
    void sendLocation(Wire.Network network, String peer, int channel, double lat, double lon, String name) {
        String id = queueLocation(network, peer, channel, lat, lon, name);
        if (id != null) bridgeOwn(network, peer, channel, locationText(clip(name == null ? "" : name.trim().replace('\n', ' '),
                WAYPOINT_NAME_BYTES), lat, lon), id);
    }

    private String queueLocation(Wire.Network network, String peer, int channel, double lat, double lon, String name) {
        if (Math.abs(lat) > 90 || Math.abs(lon) > 180) throw new IllegalArgumentException(getString(R.string.svc_invalid_coordinates));
        name = clip(name == null ? "" : name.trim().replace('\n', ' '), WAYPOINT_NAME_BYTES);
        boolean group = BROADCAST.equals(peer);
        if (network != Wire.Network.MESHTASTIC || group && channel >= ManagedGroups.FIRST_CHANNEL || viaGateway(network, peer) != null) {
            return queueText(network, peer, channel, locationText(name, lat, lon), false);
        }
        wake(network);
        RadioSession radio = sessions.get(network);
        String self = radio != null && radio.ready ? radio.self : prefs.getString(network.name() + ":last-self", "");
        if (self.isEmpty()) throw new IllegalStateException(getString(R.string.svc_connect_radio_first, network.title));
        if (self.equals(peer)) throw new IllegalArgumentException(getString(R.string.svc_pick_other_radio));
        long now = System.currentTimeMillis();
        int waypointId = RANDOM.nextInt() | 1;
        byte[] payload = mtWaypoint(waypointId, lat, lon, name.isEmpty() ? "Localização" : name, now + 24 * 3_600_000L); // protocolo
        String id = key(network, Wire.hex(Reliable.id(), 0, 8));
        int mode = group ? Store.SEND_ONCE : Store.NATIVE;
        int attempts = group ? 1 : prefs.getInt("tries", 4);
        long period = prefs.getInt("period", 45) * 1000L;
        Store.Chat chat = new Store.Chat(id, network, peer, channel, self, locationText(name, lat, lon), null, true, now,
                "Na fila", "", null); // chave interna
        Store.Job job = new Store.Job(id, network, peer, channel, self, WAYPOINT, payload, mode, 0, attempts, period, now);
        store.queue(chat, java.util.Collections.singletonList(job));
        update();
        return id;
    }

    /** Nodes of the network heard within the online window (twice the plan's presence interval, at least 5 min). */
    private List<String> onlinePeers(Wire.Network network, String self) {
        RadioSession radio = sessions.get(network);
        if (radio == null || !radio.ready) return java.util.Collections.emptyList();
        long window = Math.max(5, plan(network).presenceMinutes * 2) * 60_000L, now = System.currentTimeMillis();
        List<String> online = new ArrayList<>();
        for (Store.Node node : store.nodes()) {
            if (node.net != network || node.id.equals(self) || node.heard <= 0) continue;
            long age = now - node.heard;
            if (age >= 0 && age < window) online.add(node.id);
        }
        return online;
    }

    static String voiceLabel(byte[] audio) {
        if (ImageClip.matches(audio)) return IMAGE_LABEL;
        return AudioDecClip.matches(audio) ? "Mensagem de voz AudioDec" : LyraClip.matches(audio) ? "Mensagem de voz Lyra" // protocolo
                : MimiClip.matches(audio) ? "Mensagem de voz Mimi" : Codec2Clip.matches(audio) ? "Mensagem de voz Codec2" : "Mensagem de voz"; // protocolo
    }

    static final String IMAGE_LABEL = "Imagem"; // protocolo

    /**
     * After an automatic reconnection the radio has a new session object. A transfer started on the old one
     * (same network, same own node) moves to the new one, so its fragments and repair requests keep flowing.
     */
    private RadioSession sameRadio(RadioSession old, RadioSession heard) {
        if (old == heard) return old;
        if (heard == null || old.network != heard.network || !old.self.equals(heard.self) || old.ready) return null;
        return heard;
    }

    private static String kind(List<Voice.Frame> frames) {
        return !frames.isEmpty() && frames.get(0).codec == ImageClip.CODEC ? "da imagem" : "do áudio"; // chave interna
    }

    boolean encodingVoice() { return encodingQuickVoice; }

    /** Encodes a recorded clip off the main thread, then queues it on the radio that was active when it was sent. */
    void sendEncoded(java.util.concurrent.Callable<byte[]> encoder, RadioSession radio, String peer, int channel) {
        encodingQuickVoice = true;
        update();
        voiceEncoder.execute(() -> {
            try {
                byte[] encoded;
                try { encoded = encoder.call(); }
                catch (IOException | RuntimeException error) { throw error; }
                catch (Exception other) { throw new IOException(getString(R.string.svc_encode_failed), other); }
                handler.post(() -> {
                    if (closed) return;
                    encodingQuickVoice = false;
                    try {
                        // After an automatic reconnection the session object changes; the same radio is accepted.
                        RadioSession current = session(radio.network);
                        if (current == null || !radio.self.equals(current.self)) throw new IOException(getString(R.string.svc_radio_changed_recording));
                        sendVoice(radio.network, peer, channel, encoded);
                    } catch (IOException | RuntimeException error) {
                        Toast.makeText(this, error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (IOException | RuntimeException error) {
                handler.post(() -> {
                    if (closed) return;
                    encodingQuickVoice = false;
                    Toast.makeText(this, error.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    void sendVoice(Wire.Network network, String peer, int channel, byte[] audio) throws IOException {
        if (BROADCAST.equals(peer) && channel >= ManagedGroups.FIRST_CHANNEL) {
            throw new IOException(getString(R.string.svc_closed_groups_text));
        }
        RadioSession radio = requireRadio(network);
        boolean group = BROADCAST.equals(peer);
        if (group && !radio.meshCoreGroupVoice()) throw new IOException(getString(R.string.svc_update_mc_firmware));
        int limit = voiceFrameLimit(radio, group);
        if (limit < Voice.HEADER + 16) throw new IOException(getString(R.string.svc_packet_too_small));
        int id = RANDOM.nextInt();
        List<Voice.Frame> frames = Voice.split(audio, limit, id, sequence++, group);
        ArrayDeque<VoiceTx> queue = voiceQueue(network);
        if (queue.size() >= 8) throw new IOException(getString(R.string.svc_voice_queue_full));
        if (sentVoice.size() >= 32) {
            sentVoice.entrySet().removeIf(entry -> entry.getValue().deadline == 0 && !entry.getValue().held
                    && !sendingInQueue(entry.getKey(), entry.getValue().radio.network));
        }
        if (sentVoice.size() >= 32) throw new IOException(getString(R.string.svc_voice_waiting));
        String chatId = key(network, "voice:" + radio.self + ":" + Integer.toUnsignedString(id));
        Group policy = group ? group(network, channel) : null;
        store.put(new Store.Chat(chatId, network, peer, channel, radio.self,
                voiceLabel(audio), audio, true,
                System.currentTimeMillis(), (ImageClip.matches(audio) ? "Imagem na fila • " : "Voz na fila • ") + frames.size() + " fragmentos", // chave interna
                policy == null ? "" : policy.key, null));
        if (policy != null) for (String member : policy.members) if (!member.equals(radio.self)) store.expect(chatId, member);
        long now = SystemClock.elapsedRealtime();
        sentVoice.put(voiceKey(network, radio.self, id), new SentVoice(radio, peer, channel, frames, now));
        queue.add(new VoiceTx(radio, peer, channel, frames, chatId));
        update();
    }

    int voiceFrameLimit(RadioSession radio, boolean group) {
        int host = radio.link.maxFrameBytes();
        if (radio.network == Wire.Network.MESHTASTIC) {
            return Math.min(host - 32, Math.min(radio.voiceLimit(), group ? Voice.MT_FRAME : Voice.MT_DIRECT_FRAME));
        }
        int limit = group ? host - 13 : (host - 13 - MC_VOICE_PREFIX.length()) * 3 / 4;
        return Math.min(limit, group ? Voice.MC_GROUP_FRAME : Voice.MC_DIRECT_FRAME);
    }

    boolean sendingVoice(String id) {
        for (ArrayDeque<VoiceTx> queue : voiceQueues.values()) {
            for (VoiceTx tx : queue) if (id.equals(tx.chatId)) return true;
        }
        SentVoice pending = sentVoice.get(id);
        return pending != null && (pending.deadline > 0 || pending.held);
    }

    /** True when an unconfirmed direct clip should wait for its recipient ("Retransmitir áudios" on that radio). */
    private boolean relayVoice(SentVoice clip) {
        return !BROADCAST.equals(clip.peer) && clip.relays < 3 && prefs.getBoolean(clip.radio.network.name() + ":relay-voice", false);
    }

    /** A recipient was heard again: clips kept for it are sent once more, at most three times, a minute apart. */
    private void peerHeard(RadioSession radio, String id) {
        if (id == null || id.isEmpty() || radio == null || !radio.ready || sentVoice.isEmpty()) return;
        long elapsed = SystemClock.elapsedRealtime();
        for (Map.Entry<String, SentVoice> entry : new ArrayList<>(sentVoice.entrySet())) {
            SentVoice clip = entry.getValue();
            if (!clip.held || clip.radio.network != radio.network || !id.equals(clip.peer) || elapsed - clip.heldAt < 60_000L) continue;
            if (!radio.self.equals(clip.radio.self) || sendingInQueue(entry.getKey(), radio.network) || voiceQueue(radio.network).size() >= 8) continue;
            if (!airtimeAllows(radio, AirtimeBudget.Kind.RESEND, radio.airtimeMs(clip.frames.get(0).encode().length) * clip.frames.size())) continue;
            SentVoice again = new SentVoice(radio, clip.peer, clip.channel, clip.frames, elapsed);
            again.relays = clip.relays + 1;
            sentVoice.put(entry.getKey(), again);
            voiceQueue(radio.network).add(new VoiceTx(radio, clip.peer, clip.channel, clip.frames, entry.getKey()));
            store.status(entry.getKey(), "Contato voltou • reenviando áudio (" + again.relays + "/3)"); // chave interna
            update();
        }
    }

    /** Estimated milliseconds until the last fragment of this clip leaves the radio (queued clips first), or -1. */
    long voiceEta(String id) {
        for (ArrayDeque<VoiceTx> queue : voiceQueues.values()) {
            long frames = 0;
            for (VoiceTx tx : queue) {
                frames += tx.frames.size() - tx.index;
                if (id.equals(tx.chatId)) return frames * tx.radio.pacingMs();
            }
        }
        return -1;
    }

    /** Where a sent clip stands, for the bar in its bubble: stage 0 queue, 1 sending, 2 confirming, 3 resending. */
    static final class VoiceProgress { int stage, done, total, asked, probes; long millis; }

    VoiceProgress voiceProgress(String id) {
        SentVoice sent = sentVoice.get(id);
        long elapsed = SystemClock.elapsedRealtime();
        for (ArrayDeque<VoiceTx> queue : voiceQueues.values()) {
            long ahead = 0;
            boolean head = true;
            for (VoiceTx tx : queue) {
                ahead += tx.frames.size() - tx.index;
                if (!id.equals(tx.chatId)) { head = false; continue; }
                VoiceProgress p = new VoiceProgress();
                p.asked = sent == null ? 0 : sent.asked;
                p.probes = sent == null ? 0 : sent.probes;
                p.millis = ahead * tx.radio.pacingMs();
                p.done = tx.index;
                p.total = tx.frames.size();
                if (!tx.repair) p.stage = head || tx.index > 0 ? 1 : 0;
                else if (tx.frames.size() == 1 && p.probes > 0) { p.stage = 2; p.total = p.done = sent.frames.size(); }
                else p.stage = 3;
                return p;
            }
        }
        if (sent == null || sent.deadline <= 0) return null;
        VoiceProgress p = new VoiceProgress();
        p.stage = 2;
        p.done = p.total = sent.frames.size();
        p.asked = sent.asked;
        p.probes = sent.probes;
        p.millis = Math.max(0, sent.deadline - elapsed);
        return p;
    }

    void stopVoice(Store.Chat chat) {
        ArrayDeque<VoiceTx> queue = voiceQueues.get(chat.net);
        SentVoice sent = sentVoice.remove(chat.id);
        if (queue != null) queue.removeIf(tx -> chat.id.equals(tx.chatId) || (sent != null
                && !tx.frames.isEmpty() && tx.frames.get(0).id == sent.frames.get(0).id));
        store.status(chat.id, "Envio cancelado"); // chave interna
        update();
    }

    void resendVoice(Store.Chat chat, byte[] audio) throws IOException {
        RadioSession radio = requireRadio(chat.net);
        if (!radio.self.equals(chat.author)) throw new IllegalStateException(getString(R.string.svc_reconnect_sender_radio));
        sendVoice(chat.net, chat.peer, chat.channel, audio);
        stopVoice(chat);
        store.status(chat.id, "Substituída por nova tentativa"); // chave interna
        update();
    }

    void retryText(Store.Chat chat) {
        if (chat.id.startsWith(chat.net.name() + ":gw:")) {
            // Through a gateway: a new request (a new id), since the gateway already answered the old one.
            String[] route = viaGateway(chat.net, chat.peer);
            if (route == null) throw new IllegalStateException(getString(R.string.svc_no_relay_radio));
            store.deleteChats(java.util.Collections.singletonList(chat.id));
            sendViaGateway(chat.net, chat.peer, chat.body, route);
            return;
        }
        if (!store.retryChat(chat.id)) throw new IllegalStateException(getString(R.string.svc_already_queued));
        update();
    }

    void deleteMessages(List<String> ids) {
        for (String id : ids) {
            Store.Chat chat = store.chat(id);
            if (chat != null && chat.outgoing && chat.audio != null) stopVoice(chat);
        }
        store.deleteChats(ids);
        update();
    }

    @Override public void identity(RadioSession radio, String id, byte[] key, String model) {
        android.content.ContentValues values = new android.content.ContentValues();
        if (key.length == 32) values.put("pubkey", Wire.hex(key, 0, 32));
        if (!model.isEmpty()) values.put("model", model);
        store.contact(radio.network, id, values);
        update();
    }

    @Override public void metrics(RadioSession radio, String id, Integer rssi, Float snr, Integer battery, Double volts, long heard) {
        if (id.isEmpty()) return;
        if (heard > 0 && System.currentTimeMillis() - heard < 120_000L) peerHeard(radio, id);
        if (heard > 0) store.node(new Store.Node(radio.network, id, "", Double.NaN, Double.NaN,
                Math.min(heard, System.currentTimeMillis()), 0));
        android.content.ContentValues values = new android.content.ContentValues();
        if (rssi != null) values.put("rssi", rssi);
        if (snr != null && Float.isFinite(snr)) values.put("snr", snr);
        if (battery != null) values.put("battery", battery);
        if (volts != null) values.put("voltage", volts);
        if (values.size() > 0) store.contact(radio.network, id, values);
        if (id.equals(radio.self) && (battery != null || volts != null)
                && usage(radio.network).battery(System.currentTimeMillis(), batteryPercent(radio.network), radio.externalPower)) saveUsage();
        // A packet heard on the air (it carries signal readings): counted for the properties page.
        if ((rssi != null || snr != null) && !id.equals(radio.self)) store.countPacket(radio.network, id, System.currentTimeMillis());
        update();
    }

    @Override public void extra(RadioSession radio, String id, java.util.Map<String, String> values) {
        if (id.isEmpty() || values.isEmpty()) return;
        store.putMetrics(radio.network, id, values, System.currentTimeMillis());
    }

    @Override public void contactType(RadioSession radio, String id, int type) {
        if (radio.network != Wire.Network.MESHCORE || type < 1 || type > 4 || store.mcType(radio.network, id) == type) return;
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("mc_type", type);
        store.contact(radio.network, id, values);
    }

    @Override public void topology(RadioSession radio, String id, Integer kind, Integer hops) {
        if (id.isEmpty() || id.equals(radio.self)) return;
        android.content.ContentValues values = new android.content.ContentValues();
        if (kind != null) values.put("kind", kind);
        if (hops != null && hops >= 0) values.put("hops", hops);
        if (values.size() > 0) store.contact(radio.network, id, values);
    }

    /** Message footer and map: local pin, favourite and reaction. */
    void flagMessage(String id, int flag, boolean on) { store.flag(id, flag, on); update(); }

    /**
     * The own reaction: kept on this phone and sent to the conversation (see Reactions). Meshtastic: the native
     * reaction, which the official apps show, when the message has a known packet id; otherwise, on MeshCore and to
     * take a reaction back, the one-line text of the Mesh Unity protocol. A closed group carries it encrypted
     * through the owner's radio (ManagedGroups.react). Returns why it was not sent, or null.
     */
    String reactMessage(String id, String emoji) {
        Store.Chat chat = store.chat(id);
        String before = chat == null ? "" : chat.reaction;
        store.react(id, emoji);
        update();
        if (chat == null || emoji.equals(before)) return null;
        boolean group = BROADCAST.equals(chat.peer);
        RadioSession radio = sessions.get(chat.net);
        if (radio == null || !radio.ready) return getString(R.string.svc_reaction_saved_connect, chat.net.title);
        if (group && chat.channel >= ManagedGroups.FIRST_CHANNEL) {
            try {
                managed.react(radio, managed.at(chat.net, chat.channel), chat, emoji);
            } catch (IllegalArgumentException refused) {
                return getString(R.string.svc_reaction_saved_reason, refused.getMessage());
            }
            return null;
        }
        RadioSession.Result ignore = (ok, token, delay) -> { };
        try {
            int packet = chat.net == Wire.Network.MESHTASTIC ? store.lastPacket(id) : 0;
            if (packet != 0 && !emoji.isEmpty()) {
                byte[] reply = {(byte) (packet >>> 24), (byte) (packet >>> 16), (byte) (packet >>> 8), (byte) packet};
                radio.send(chat.peer, chat.channel, REACTION, Wire.join(reply, Wire.utf(emoji)), !group, ignore);
            } else {
                int max = chat.net == Wire.Network.MESHCORE ? (group ? 100 : 145) : 200;
                String line = Reactions.line(emoji.isEmpty() ? Reactions.REMOVED : emoji, chat.body, max);
                radio.send(chat.peer, chat.channel, TEXT, Wire.utf(line), !group, ignore);
            }
        } catch (RuntimeException failed) {
            return getString(R.string.svc_reaction_saved_refused);
        }
        return null;
    }

    /**
     * A received text of the Mesh Unity reaction protocol: applied to the message it points at, and true so that it is
     * not shown as a message. A line whose message is not in this conversation stays an ordinary text.
     */
    private boolean reactionText(RadioSession radio, String sender, boolean group, int channel, String text) {
        Reactions.Parsed reaction = Reactions.parse(text);
        if (reaction == null) return false;
        String target = Reactions.find(store.recent(radio.network, group ? BROADCAST : sender, channel), reaction);
        if (target == null) return false;
        store.putReaction(target, sender, reaction.removes() ? "" : reaction.emoji, System.currentTimeMillis());
        store.appSeen(radio.network, sender, System.currentTimeMillis());
        update();
        return true;
    }

    /**
     * Meshtastic traceroute to {@code id}; the relays (from that node to this radio) are saved on the message
     * when {@code messageId} is given. The callback runs on the main thread with null on failure.
     */
    /** Traceroutes made from a sent message's path sheet, by message id; kept while the app runs. */
    final Map<String, RadioSession.Trace> messageTraces = new HashMap<>();

    /**
     * Traceroute for the path of a sent message: both directions with the SNR of each hop. The way there is
     * also kept as the message route, so the map draws it after a restart (without the SNR).
     */
    void traceMessage(Wire.Network network, String peer, String messageId, java.util.function.Consumer<RadioSession.Trace> result) {
        RadioSession radio = requireRadio(network);
        radio.traceRoute(peer, route -> {
            if (route == null || radio.lastDiscovery == null) { result.accept(null); return; }
            RadioSession.Trace trace = RadioSession.mtTrace(peer, radio.lastDiscovery);
            messageTraces.put(messageId, trace);
            store.route(messageId, String.join(",", trace.towards));
            update();
            result.accept(trace);
        });
    }

    void traceRoute(Wire.Network network, String id, String messageId, java.util.function.Consumer<List<String>> result) {
        RadioSession radio = requireRadio(network);
        radio.traceRoute(id, route -> {
            if (route != null && messageId != null) store.route(messageId, String.join(",", route));
            if (route != null) update();
            result.accept(route);
        });
    }

    /** Asks a node for fresh battery telemetry over the mesh. */
    void requestTelemetry(Wire.Network network, String id, java.util.function.Consumer<Boolean> result) {
        RadioSession radio = requireRadio(network);
        byte[] key = null;
        if (network == Wire.Network.MESHCORE) {
            String hex = store.publicKey(network, id);
            if (hex.length() == 64) key = Wire.fromHex(hex);
        }
        radio.requestTelemetry(id, key, result);
    }

    private RadioSession requireRadio(Wire.Network network) {
        RadioSession radio = session(network);
        if (radio == null || !radio.ready) throw new IllegalStateException(getString(R.string.svc_connect_radio, network.title));
        return radio;
    }

    // ---- MeshCore private messages without each other as contacts (OpenDirect) --------------------------------
    //
    // A MeshCore radio decrypts a direct message only from a contact it keeps. Between two Mesh Unity apps the text
    // can go through the #meshunity channel instead, encrypted by the app for the recipient; the recipient's app then
    // asks whether to save the sender in its radio, and once saved both sides switch to ordinary direct messages.
    // With another app nothing can bypass the radio: the user is told that both radios must keep each other.

    static final String EXTRA_ACTION = "org.meshunity.app.ACTION";
    /** MeshCore radio private key (read from the radio, kept in memory only) and the session it belongs to. */
    private byte[] openKey;
    private RadioSession openKeyRadio;
    private RadioSession openPrepared;
    /** Why private messages cannot use #meshunity on this radio, or null. */
    private String openProblem;
    /** "Rafa salvou você no rádio": shown in the conversation for a while (peer → until). */
    private final Map<String, Long> openNotes = new HashMap<>();

    /** Installs #meshunity and reads the radio key once per connection of the MeshCore radio. */
    private void prepareOpen(RadioSession radio) {
        if (radio.network != Wire.Network.MESHCORE || sessions.get(radio.network) != radio || !radio.ready || radio.stopped) return;
        if (!radio.meshCoreGroupVoice()) {
            openProblem = getString(R.string.svc_open_no_datagrams);
            update();
            return;
        }
        if (!radio.channelsRead) {
            // The channel list is still being read: never pick a slot that may hold one of the user's channels.
            handler.postDelayed(() -> prepareOpen(radio), 5000);
            return;
        }
        if (radio.openChannel() == null) {
            int slot = radio.freeChannel();
            if (slot < 0) {
                openProblem = getString(R.string.svc_open_no_slot, OpenDirect.CHANNEL);
                update();
                return;
            }
            radio.setChannel(slot, OpenDirect.CHANNEL, OpenDirect.channelSecret(), true, ok -> {
                if (!ok) { openProblem = getString(R.string.svc_open_channel_refused, OpenDirect.CHANNEL); update(); }
            });
        }
        radio.readPrivateKey(key -> {
            if (sessions.get(radio.network) != radio) return;
            if (key == null || key.length < 32) {
                openProblem = getString(R.string.svc_open_no_key);
            } else {
                if (openKey != null) Arrays.fill(openKey, (byte) 0);
                openKey = key;
                openKeyRadio = radio;
                if (openProblem != null && openProblem.equals(getString(R.string.svc_open_no_key))) openProblem = null;
            }
            update();
        });
    }

    private void forgetOpenKey(RadioSession radio) {
        if (openKeyRadio != radio) return;
        if (openKey != null) Arrays.fill(openKey, (byte) 0);
        openKey = null;
        openKeyRadio = null;
    }

    /** The MeshCore radio can send and read private messages through #meshunity now. */
    boolean openReady(Wire.Network net) {
        RadioSession radio = sessions.get(net);
        return net == Wire.Network.MESHCORE && radio != null && radio.ready && openKey != null && openKeyRadio == radio
                && radio.openChannel() != null && radio.meshCoreGroupVoice() && radio.publicKey.length == 32;
    }

    String openProblem(Wire.Network net) {
        if (net != Wire.Network.MESHCORE) return null;
        RadioSession radio = sessions.get(net);
        if (radio == null || !radio.ready) return getString(R.string.svc_open_mc_disconnected);
        if (openReady(net)) return null;
        return openProblem == null ? getString(R.string.svc_open_preparing, OpenDirect.CHANNEL) : openProblem;
    }

    /** MeshCore private conversation: 0 both radios keep each other, 1 via #meshunity (Mesh Unity on both), 2 the other must save this radio. */
    int openRoute(Wire.Network net, String peer) {
        if (net != Wire.Network.MESHCORE || BROADCAST.equals(peer) || store.mutual(net, peer)) return 0;
        return store.usesApp(net, peer) ? 1 : 2;
    }

    /** "salvou você no rádio": shown in the conversation for 30 min after the other app said so, else null. */
    String openNote(Wire.Network net, String peer) {
        Long until = openNotes.get(net.name() + ":" + peer);
        if (until == null || until < System.currentTimeMillis()) return null;
        return getString(R.string.svc_open_note);
    }

    /** "Rafa quer conversar": the sender's name while the question is open, else null. */
    String openRequest(Wire.Network net, String peer) {
        return prefs.getString("open-request:" + net.name() + ":" + peer, null);
    }

    void acceptOpen(Wire.Network net, String peer) {
        prefs.edit().remove("open-request:" + net.name() + ":" + peer).putBoolean("open-accept:" + net.name() + ":" + peer, true).apply();
        getSystemService(NotificationManager.class).cancel("open:" + peer, 30);
        Store.RadioContact row = radioContact(net, peer);
        RadioSession radio = sessions.get(net);
        if (row != null && row.state == Store.RADIO_ON && radio != null) openAccepted(radio, peer);
        else radioAdd(net, peer);
        update();
    }

    void declineOpen(Wire.Network net, String peer) {
        prefs.edit().remove("open-request:" + net.name() + ":" + peer).putBoolean("open-declined:" + net.name() + ":" + peer, true).apply();
        getSystemService(NotificationManager.class).cancel("open:" + peer, 30);
        update();
    }

    /** The peer is now in this radio: tell its app, which then saves this radio too, and talk directly. */
    private void openAccepted(RadioSession radio, String peer) {
        String flag = "open-accept:" + radio.network.name() + ":" + peer;
        if (!prefs.getBoolean(flag, false)) return;
        prefs.edit().remove(flag).apply();
        if (sendOpenControl(radio, peer, OpenDirect.ACCEPT, new byte[]{1})) store.setMutual(radio.network, peer, true);
        update();
    }

    /** Sends the MeshCore advert so that radios in auto-add mode save this one. */
    void sendAdvert(Wire.Network net, java.util.function.Consumer<Boolean> result) {
        RadioSession radio = sessions.get(net);
        if (radio == null || !radio.ready) { result.accept(false); return; }
        radio.discoverNodes(result);
    }

    private String openSendText(RadioSession radio, Wire.Network network, String self, String peer, String text) {
        String hex = store.publicKey(network, peer);
        if (hex.length() != 64) throw new IllegalArgumentException(getString(R.string.svc_open_missing_key));
        byte[] id = OpenDirect.newId();
        byte[] frame;
        try {
            frame = OpenDirect.seal(OpenDirect.MESSAGE, radio.publicKey, openKey, Wire.fromHex(hex), id, OpenDirect.messageBody(radio.deviceName, text));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(getString(R.string.svc_open_encrypt_failed));
        }
        String chatId = key(network, Wire.hex(id, 0, 8));
        long now = System.currentTimeMillis();
        Store.Chat chat = new Store.Chat(chatId, network, peer, 0, self, text, null, true, now, "Na fila · canal Mesh Unity", "", null); // chave interna
        Store.Job job = new Store.Job(chatId, network, peer, 0, self, OPEN, frame, Store.APPLICATION, 0, 3, 60_000L, now);
        store.queue(chat, java.util.Collections.singletonList(job));
        update();
        return chatId;
    }

    /** A direct MeshCore text that got no answer: one more way through #meshunity before giving up. */
    private boolean openFallback(RadioSession radio, Store.Job job) {
        if (job.net != Wire.Network.MESHCORE || BROADCAST.equals(job.peer) || job.port != TEXT || job.mode != Store.NATIVE) return false;
        if (store.mutual(job.net, job.peer) || !openReady(job.net)) return false;
        String hex = store.publicKey(job.net, job.peer);
        Store.Chat chat = store.chat(job.id);
        int colon = job.id.indexOf(':');
        String idHex = colon < 0 ? "" : job.id.substring(colon + 1);
        if (chat == null || hex.length() != 64 || !idHex.matches("[0-9a-f]{16}")) return false;
        try {
            byte[] frame = OpenDirect.seal(OpenDirect.MESSAGE, radio.publicKey, openKey, Wire.fromHex(hex), Wire.fromHex(idHex),
                    OpenDirect.messageBody(radio.deviceName, chat.body));
            store.convertJob(job, OPEN, frame, Store.APPLICATION, 2, System.currentTimeMillis());
            store.status(job.id, "Sem confirmação direta · tentando pelo canal Mesh Unity"); // chave interna
            return true;
        } catch (java.security.GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    /** A private MeshCore message that never arrived, to someone whose radio may not keep this one. */
    private void openFailed(Store.Job job) {
        if (job.net != Wire.Network.MESHCORE || BROADCAST.equals(job.peer) || (job.port != TEXT && job.port != OPEN)) return;
        if (store.mutual(job.net, job.peer)) return;
        boolean app = store.usesApp(job.net, job.peer);
        if (!app) store.status(job.id, "Não entregue · o contato precisa salvar você no rádio dele"); // chave interna
        String gate = "open-warned:" + job.net.name() + ":" + job.peer;
        long now = System.currentTimeMillis();
        if (app || now - prefs.getLong(gate, 0) < 6 * 3_600_000L) return;
        prefs.edit().putLong(gate, now).apply();
        String name = store.nodeName(job.net, job.peer);
        if (name.isEmpty()) name = job.peer;
        openNotice(job.net, job.peer, 31, getString(R.string.svc_open_must_save_title, name),
                getString(R.string.svc_open_must_save_text, name),
                new String[]{getString(R.string.conv_send_advert), "advert", getString(R.string.svc_show_my_qr), "qr"});
    }

    private void openNotice(Wire.Network net, String peer, int id, String title, String text, String[] actions) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        String channel = NotifyStyle.ensure(this, prefs, NotifyStyle.DIRECT);
        Intent open = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MessageNotifier.EXTRA_NET, net.name()).putExtra(MessageNotifier.EXTRA_PEER, peer).putExtra(MessageNotifier.EXTRA_CHANNEL, 0);
        Notification.Builder builder = new Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_mesh)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(this, (peer + id).hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).setSubText(net.title);
        for (int i = 0; i + 1 < actions.length; i += 2) {
            Intent act = new Intent(open).putExtra(EXTRA_ACTION, actions[i + 1]);
            builder.addAction(new Notification.Action.Builder(null, actions[i],
                    PendingIntent.getActivity(this, (peer + id + actions[i + 1]).hashCode(), act,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
        }
        manager.notify("open:" + peer, id, builder.build());
    }

    /** RECEIPT or ACCEPT to a peer, sent once (the sender repeats its message when a receipt is lost). */
    private boolean sendOpenControl(RadioSession radio, String peer, int kind, byte[] body) {
        String hex = store.publicKey(radio.network, peer);
        if (!openReady(radio.network) || hex.length() != 64) return false;
        try {
            byte[] frame = OpenDirect.seal(kind, radio.publicKey, openKey, Wire.fromHex(hex), OpenDirect.newId(), body);
            radio.send(peer, 0, OPEN, frame, false, (ok, token, delay) -> { });
            return true;
        } catch (java.security.GeneralSecurityException e) {
            return false;
        }
    }

    @Override public void openDatagram(RadioSession radio, int channel, byte[] frame) {
        if (radio.network != Wire.Network.MESHCORE || openKey == null || openKeyRadio != radio) return;
        OpenDirect.Envelope envelope = OpenDirect.open(frame, radio.publicKey, openKey);
        if (envelope == null) return;
        Wire.Network net = radio.network;
        String sender = envelope.senderId();
        long now = System.currentTimeMillis();
        store.appSeen(net, sender, now);
        android.content.ContentValues key = new android.content.ContentValues();
        key.put("pubkey", Wire.hex(envelope.sender, 0, 32));
        store.contact(net, sender, key);
        if (envelope.kind == OpenDirect.MESSAGE) {
            String name = envelope.name();
            store.node(new Store.Node(net, sender, store.nodeName(net, sender).isEmpty() ? name : "", Double.NaN, Double.NaN, now, 0));
            String id = key(net, "open:" + sender + ":" + envelope.idHex());
            boolean fresh = store.putIncoming(new Store.Chat(id, net, sender, 0, sender, Mentions.clean(envelope.text()), null, false, now,
                    "Recebida pelo canal Mesh Unity", "", null, radio.packetHops, 0)); // chave interna
            sendOpenControl(radio, sender, OpenDirect.RECEIPT, envelope.id);
            if (fresh) openAsk(radio, sender, name.isEmpty() ? sender : name);
        } else if (envelope.kind == OpenDirect.RECEIPT && envelope.body.length >= 8) {
            String chatId = key(net, Wire.hex(envelope.body, 0, 8));
            if (store.receipt(chatId, sender, net, radio.self, now)) store.markDelivery(chatId, 0, -1);
        } else if (envelope.kind == OpenDirect.ACCEPT) {
            // The other radio keeps this one now; this one saves it back (its own user already wrote to it).
            store.setMutual(net, sender, true);
            Store.RadioContact row = radioContact(net, sender);
            if (row == null || row.state != Store.RADIO_ON) radioAdd(net, sender);
            openNotes.put(net.name() + ":" + sender, now + 30 * 60_000L);
        }
        update();
    }

    /** A first message through #meshunity: asks whether to save the sender in the radio (never saves by itself). */
    private void openAsk(RadioSession radio, String sender, String name) {
        Wire.Network net = radio.network;
        Store.RadioContact row = radioContact(net, sender);
        if (row != null && row.state == Store.RADIO_ON) {
            prefs.edit().putBoolean("open-accept:" + net.name() + ":" + sender, true).apply();
            openAccepted(radio, sender);
            return;
        }
        if (prefs.getBoolean("open-declined:" + net.name() + ":" + sender, false) || openRequest(net, sender) != null) return;
        prefs.edit().putString("open-request:" + net.name() + ":" + sender, name).apply();
        openNotice(net, sender, 30, getString(R.string.svc_open_ask_title, name),
                getString(R.string.svc_open_ask_text, name, OpenDirect.CHANNEL),
                new String[]{getString(R.string.conv_save_on_radio), "save", getString(R.string.action_not_now), "decline"});
    }

    // ---- Contacts in the radios' memory ----------------------------------------------------------------------
    //
    // The app keeps every contact; each radio keeps a part of them, limited by its memory. radio_contact holds, per
    // radio (its node id), whether a contact is there, only on this phone, or waiting to be written or removed.
    // The radio's list is read only when it connects (and when it reports a change); pending changes run then, one
    // at a time, each tried once per connection and given up after three failures until "Tentar de novo".

    private static final int CONTACT_TRIES = 3;
    private final java.util.Set<Wire.Network> contactSyncing = java.util.EnumSet.noneOf(Wire.Network.class);
    private final Map<Wire.Network, java.util.Set<String>> contactTried = new EnumMap<>(Wire.Network.class);

    /** Node id of the network's radio: the connected one, else the last one that connected ("" before any). */
    String radioKey(Wire.Network net) {
        RadioSession radio = sessions.get(net);
        if (radio != null && radio.ready && !radio.self.isEmpty()) return radio.self;
        return prefs.getString(net.name() + ":last-self", "");
    }

    /** Where the contact is for the network's radio, or null when the app never saw it there nor asked for it. */
    Store.RadioContact radioContact(Wire.Network net, String id) { return store.radioContact(net, radioKey(net), id); }

    /** The connected radio's list is known (read in full since it connected). */
    boolean radioContactsKnown(Wire.Network net) {
        RadioSession radio = sessions.get(net);
        return radio != null && radio.ready && radio.contactsComplete;
    }

    /** {contacts kept, slots, 1 when the slots are an estimate}; null without a connected radio whose list was read. */
    int[] radioSlots(Wire.Network net) {
        RadioSession radio = sessions.get(net);
        if (radio == null || !radio.ready || !radio.contactsComplete) return null;
        return new int[]{radio.radioContacts.size(), radio.contactSlots(), radio.slotsEstimated() ? 1 : 0};
    }

    /** Writing one more contact would not fit: kept plus waiting to be written reach the slots. */
    boolean radioFull(Wire.Network net) {
        int[] slots = radioSlots(net);
        if (slots == null || slots[1] <= 0) return false;
        int adding = 0, removing = 0;
        for (Store.RadioContact row : store.radioContacts(net, radioKey(net)).values()) {
            if (row.state == Store.RADIO_PENDING_ADD) adding++;
            if (row.state == Store.RADIO_PENDING_REMOVE) removing++;
        }
        return slots[0] + adding - removing >= slots[1];
    }

    /**
     * Contacts the radio keeps that could make room, least recently heard first: never a favourite (of the app or
     * of the radio), a member of a closed group or one already being removed.
     */
    List<Store.Node> roomCandidates(Wire.Network net, int max) {
        RadioSession radio = sessions.get(net);
        List<Store.Node> found = new ArrayList<>();
        if (radio == null || !radio.ready) return found;
        Map<String, Store.RadioContact> rows = store.radioContacts(net, radio.self);
        for (Store.Node node : store.nodes()) {
            if (node.net != net || node.favorite || !radio.radioContacts.contains(node.id) || radio.mtFavorites.contains(node.id)) continue;
            Store.RadioContact row = rows.get(node.id);
            if (row != null && (row.state == Store.RADIO_PENDING_REMOVE || row.wantFavorite == 1)) continue;
            if (!contactGroups(net, node.id).isEmpty()) continue;
            found.add(node);
        }
        found.sort((a, b) -> Long.compare(a.heard, b.heard));
        return found.size() > max ? new ArrayList<>(found.subList(0, max)) : found;
    }

    /** Changes waiting for the radio, and how many of them failed. */
    int[] radioPending(Wire.Network net) {
        int waiting = 0, failed = 0;
        for (Store.RadioContact row : store.radioContacts(net, radioKey(net)).values()) {
            if (!row.pending()) continue;
            waiting++;
            if (!row.error.isEmpty()) failed++;
        }
        return new int[]{waiting, failed};
    }

    /** The first failure among the pending changes, or "". */
    String radioPendingError(Wire.Network net) {
        for (Store.RadioContact row : store.radioContacts(net, radioKey(net)).values()) {
            if (row.pending() && !row.error.isEmpty()) return row.error;
        }
        return "";
    }

    /** "Cadastrar no rádio": written now when the radio is connected, else at its next connection. */
    void radioAdd(Wire.Network net, String id) {
        Store.RadioContact row = radioContact(net, id);
        if (row != null && row.state == Store.RADIO_ON) return;
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("state", Store.RADIO_PENDING_ADD);
        values.put("error", "");
        values.put("tries", 0);
        store.putRadioContact(net, radioKey(net), id, Store.RADIO_PENDING_ADD, values);
        kickContacts(net);
    }

    /** "Remover do rádio": the contact stays in the app. A write still waiting is simply cancelled. */
    void radioRemove(Wire.Network net, String id) {
        Store.RadioContact row = radioContact(net, id);
        if (row == null || row.state == Store.RADIO_APP_ONLY) return;
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("state", row.state == Store.RADIO_PENDING_ADD ? Store.RADIO_APP_ONLY : Store.RADIO_PENDING_REMOVE);
        values.put("want_fav", -1);
        values.put("error", "");
        values.put("tries", 0);
        store.putRadioContact(net, radioKey(net), id, row.state, values);
        kickContacts(net);
    }

    /** Meshtastic "Favoritar no rádio": a contact the radio does not keep is written first. */
    void radioFavorite(Wire.Network net, String id, boolean favorite) {
        Store.RadioContact row = radioContact(net, id);
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("want_fav", favorite ? 1 : 0);
        values.put("error", "");
        values.put("tries", 0);
        boolean absent = row == null || row.state == Store.RADIO_APP_ONLY;
        if (favorite && absent) values.put("state", Store.RADIO_PENDING_ADD);
        store.putRadioContact(net, radioKey(net), id, favorite && absent ? Store.RADIO_PENDING_ADD : Store.RADIO_APP_ONLY, values);
        kickContacts(net);
    }

    /**
     * MeshCore "Limpar a base de nós": every contact the radio keeps is queued for removal through the same
     * contact sync (removals one at a time, with retries). The contacts stay in the app. With {@code keepImportant},
     * the app's favourites and members of closed groups stay on the radio. Returns how many were queued.
     */
    int clearRadioContacts(Wire.Network net, boolean keepImportant) {
        RadioSession radio = sessions.get(net);
        if (radio == null || !radio.ready || !radio.contactsComplete) return -1;
        java.util.Set<String> favorites = new java.util.HashSet<>();
        for (Store.Node node : store.nodes()) if (node.net == net && node.favorite) favorites.add(node.id);
        int queued = 0;
        for (String id : new ArrayList<>(radio.radioContacts)) {
            if (id.equals(radio.self)) continue;
            if (keepImportant && (favorites.contains(id) || !contactGroups(net, id).isEmpty())) continue;
            Store.RadioContact row = radioContact(net, id);
            if (row != null && row.state == Store.RADIO_PENDING_REMOVE) continue;
            if (row == null) store.putRadioContact(net, radio.self, id, Store.RADIO_ON, new android.content.ContentValues());
            radioRemove(net, id);
            queued++;
        }
        return queued;
    }

    /** Drops what was asked for this contact and is still waiting. */
    void cancelRadioChange(Wire.Network net, String id) {
        Store.RadioContact row = radioContact(net, id);
        if (row == null) return;
        android.content.ContentValues values = new android.content.ContentValues();
        if (row.state == Store.RADIO_PENDING_ADD) values.put("state", Store.RADIO_APP_ONLY);
        if (row.state == Store.RADIO_PENDING_REMOVE) values.put("state", Store.RADIO_ON);
        values.put("want_fav", -1);
        values.put("error", "");
        values.put("tries", 0);
        store.putRadioContact(net, radioKey(net), id, row.state, values);
        update();
    }

    /** "Tentar de novo": the failed changes run again now (or at the next connection). */
    void retryRadioChanges(Wire.Network net) {
        store.resetRadioTries(net, radioKey(net));
        contactTried.remove(net);
        kickContacts(net);
    }

    private void kickContacts(Wire.Network net) {
        RadioSession radio = sessions.get(net);
        if (radio != null && radio.ready && radio.contactsComplete) syncContacts(radio);
        update();
    }

    @Override public void contactsRead(RadioSession radio) {
        // Meshtastic reads its node database before it is ready; wait for the end of the handshake.
        handler.postDelayed(() -> reconcileContacts(radio, 0), 1500);
    }

    /**
     * Compares the list just read with the app's: what the radio keeps is marked as there (the radio prevails on
     * name, key, route and signal, written by node/identity/topology); a contact it no longer keeps stays in the app,
     * marked as only there. Nothing is removed by itself. Then the pending changes run.
     */
    private void reconcileContacts(RadioSession radio, int attempt) {
        if (sessions.get(radio.network) != radio || radio.stopped || !radio.contactsComplete) return;
        if (!radio.ready || radio.self.isEmpty()) {
            if (attempt < 40) handler.postDelayed(() -> reconcileContacts(radio, attempt + 1), 1500);
            return;
        }
        Wire.Network net = radio.network;
        store.adoptRadioContacts(net, radio.self);
        Map<String, Store.RadioContact> rows = store.radioContacts(net, radio.self);
        long now = System.currentTimeMillis();
        android.database.sqlite.SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            for (String id : new ArrayList<>(radio.radioContacts)) {
                Store.RadioContact row = rows.get(id);
                android.content.ContentValues values = new android.content.ContentValues();
                values.put("seen", now);
                boolean favorite = radio.mtFavorites.contains(id);
                if (net == Wire.Network.MESHTASTIC) values.put("radio_fav", favorite ? 1 : 0);
                if (row == null) {
                    store.putRadioContact(net, radio.self, id, Store.RADIO_ON, values);
                    // A contact of the radio the app did not have: MeshCore contacts and Meshtastic favourites join
                    // Contatos (the rest of the Meshtastic database is every node heard: they stay in "descobertos").
                    if (net == Wire.Network.MESHCORE || favorite) {
                        android.content.ContentValues saved = new android.content.ContentValues();
                        saved.put("saved", 1);
                        store.contact(net, id, saved);
                    }
                } else {
                    if (row.state == Store.RADIO_APP_ONLY || row.state == Store.RADIO_PENDING_ADD) {
                        values.put("state", Store.RADIO_ON);
                        values.put("error", "");
                        values.put("tries", 0);
                    }
                    if (row.wantFavorite >= 0 && (row.wantFavorite == 1) == favorite) values.put("want_fav", -1);
                    store.putRadioContact(net, radio.self, id, row.state, values);
                }
            }
            for (Store.RadioContact row : rows.values()) {
                if (radio.radioContacts.contains(row.id)) continue;
                android.content.ContentValues values = new android.content.ContentValues();
                if (row.state == Store.RADIO_ON) {
                    values.put("state", Store.RADIO_APP_ONLY);
                    values.put("radio_fav", 0);
                    values.put("error", net == Wire.Network.MESHTASTIC
                            ? getString(R.string.svc_contact_gone_mt)
                            : getString(R.string.svc_contact_gone_mc));
                } else if (row.state == Store.RADIO_PENDING_REMOVE) {
                    values.put("state", Store.RADIO_APP_ONLY);
                    values.put("error", "");
                    values.put("want_fav", -1);
                } else continue;
                store.putRadioContact(net, radio.self, row.id, row.state, values);
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        contactTried.remove(net);
        update();
        syncContacts(radio);
    }

    @Override public void contactOnRadio(RadioSession radio, String id, boolean present) {
        if (radio.self.isEmpty() || id.equals(radio.self)) return;
        Wire.Network net = radio.network;
        Store.RadioContact row = store.radioContact(net, radio.self, id);
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("seen", System.currentTimeMillis());
        if (present) {
            if (row == null) {
                store.putRadioContact(net, radio.self, id, Store.RADIO_ON, values);
                if (net == Wire.Network.MESHCORE) {
                    android.content.ContentValues saved = new android.content.ContentValues();
                    saved.put("saved", 1);
                    store.contact(net, id, saved);
                }
            } else if (row.state == Store.RADIO_APP_ONLY || row.state == Store.RADIO_PENDING_ADD) {
                values.put("state", Store.RADIO_ON);
                values.put("error", "");
                values.put("tries", 0);
                store.putRadioContact(net, radio.self, id, row.state, values);
            } else return;
        } else {
            if (row == null || row.state != Store.RADIO_ON) return;
            values.put("state", Store.RADIO_APP_ONLY);
            values.put("error", getString(R.string.svc_contact_evicted));
            store.putRadioContact(net, radio.self, id, row.state, values);
        }
        update();
    }

    private void syncContacts(RadioSession radio) {
        if (!radio.ready || sessions.get(radio.network) != radio || !contactSyncing.add(radio.network)) return;
        nextContactChange(radio);
    }

    /** Runs the next pending change: removals first (they make room), then writes, then favourites. */
    private void nextContactChange(RadioSession radio) {
        Wire.Network net = radio.network;
        if (!radio.ready || radio.stopped || sessions.get(net) != radio) { contactSyncing.remove(net); return; }
        java.util.Set<String> tried = contactTried.computeIfAbsent(net, k -> new java.util.HashSet<>());
        Store.RadioContact next = null;
        int rank = Integer.MAX_VALUE;
        for (Store.RadioContact row : store.radioContacts(net, radio.self).values()) {
            if (!row.pending() || row.tries >= CONTACT_TRIES || tried.contains(row.id)) continue;
            int order = row.state == Store.RADIO_PENDING_REMOVE ? 0 : row.state == Store.RADIO_PENDING_ADD ? 1 : 2;
            if (order < rank) { rank = order; next = row; }
        }
        if (next == null) { contactSyncing.remove(net); update(); return; }
        Store.RadioContact row = next;
        tried.add(row.id);
        String hex = store.publicKey(net, row.id);
        byte[] key = hex.length() == 64 ? Wire.fromHex(hex) : null;
        java.util.function.BiConsumer<android.content.ContentValues, String> done = (values, error) -> handler.post(() -> {
            if (error != null) {
                values.put("error", error);
                values.put("tries", row.tries + 1);
            } else {
                values.put("error", "");
                values.put("tries", 0);
            }
            store.putRadioContact(net, radio.self, row.id, row.state, values);
            update();
            nextContactChange(radio);
        });
        android.content.ContentValues values = new android.content.ContentValues();
        if (row.state == Store.RADIO_PENDING_REMOVE) {
            radio.removeContact(row.id, key, ok -> {
                if (ok) { values.put("state", Store.RADIO_APP_ONLY); values.put("radio_fav", 0); values.put("want_fav", -1); }
                done.accept(values, ok ? null : key == null && net == Wire.Network.MESHCORE
                        ? getString(R.string.svc_contact_missing_key) : getString(R.string.svc_contact_remove_unconfirmed));
            });
        } else if (row.state == Store.RADIO_PENDING_ADD) {
            if (key == null) { done.accept(values, getString(R.string.svc_contact_missing_key_qr)); return; }
            int slots = radio.contactSlots();
            if (slots > 0 && radio.radioContacts.size() >= slots && net == Wire.Network.MESHCORE) {
                done.accept(values, getString(R.string.svc_radio_memory_full_count, radio.radioContacts.size(), slots));
                return;
            }
            String name = store.nodeName(net, row.id);
            radio.addContact(row.id, name.isEmpty() ? row.id : name, key, store.mcType(net, row.id), ok -> {
                if (ok) {
                    values.put("state", Store.RADIO_ON);
                    values.put("seen", System.currentTimeMillis());
                    handler.post(() -> openAccepted(radio, row.id));
                }
                done.accept(values, ok ? null : radio.lastError == 3 ? getString(R.string.svc_radio_memory_full)
                        : getString(R.string.svc_contact_add_unconfirmed));
            });
        } else {
            boolean favorite = row.wantFavorite == 1;
            radio.setFavorite(row.id, favorite, ok -> {
                if (ok) { values.put("radio_fav", favorite ? 1 : 0); values.put("want_fav", -1); }
                done.accept(values, ok ? null : getString(R.string.svc_contact_fav_unconfirmed));
            });
        }
    }

    @Override public void changed(RadioSession radio) {
        if (radio.ready && !radio.self.equals(prefs.getString(radio.network.name() + ":last-self", ""))) {
            prefs.edit().putString(radio.network.name() + ":last-self", radio.self).apply();
        }
        if (radio.ready && !radio.historyScheduled) {
            radio.historyScheduled = true;
            handler.postDelayed(() -> syncGroups(radio), 4500);
            if (radio.network == Wire.Network.MESHTASTIC) handler.postDelayed(() -> buzzerDefault(radio), 9000);
            handler.postDelayed(() -> autoSound(radio), 15000);
        }
        if (radio.ready && radio.network == Wire.Network.MESHCORE && openPrepared != radio) {
            openPrepared = radio;
            handler.postDelayed(() -> prepareOpen(radio), 8000);
        }
        if (!radio.ready && openPrepared == radio) openPrepared = null;
        if (radio.stopped) forgetOpenKey(radio);
        if (radio.ready) {
            handshakeLosses.remove(radio.network);
            if (autoRepaired.remove(radio.network) != null) {
                // The automatic re-pairing worked: this radio forgets the pairing between connections, so the next
                // time it is redone at the first lost handshake instead of after three.
                String address = bleAddress(radio.network);
                if (address != null) prefs.edit().putBoolean(forgetsKey(address), true).apply();
            }
            openDeadline.remove(radio.network);
            openFailures.remove(radio.network);
            reconnectAttempts.remove(radio.network);
            sleeping.remove(radio.network);
            stopWatch(radio.network);
            if (awakeSince.putIfAbsent(radio.network, SystemClock.elapsedRealtime()) == null) applyLink(radio);
        } else awakeSince.remove(radio.network);
        ConfigCheck check = configChecks.get(radio.network);
        // Reconnected after the restart that applied the change: the handshake just read the whole config again.
        if (check != null && radio.ready && check.session != radio) verifyConfig(radio);
        if (radio.stopped && sessions.get(radio.network) == radio) {
            cancelVoice(radio.network);
            String why = radio.status == null ? "" : radio.status;
            if (why.startsWith(RadioLink.pairingRefused())) pinFailed(radio.network, why, false);
            else if (why.startsWith(RadioLink.pairingStale())) pinFailed(radio.network, why, true);
            else {
                // Three links in a row lost while encrypting or setting up, with a saved pairing: likely a stale bond.
                if (why.startsWith(RadioLink.handshakeLost()) && bonded(radio.network)) {
                    String address = bleAddress(radio.network);
                    int limit = address != null && prefs.getBoolean(forgetsKey(address), false) ? 1 : 3;
                    if (handshakeLosses.merge(radio.network, 1, Integer::sum) >= limit) pinFailed(radio.network, why, true);
                } else handshakeLosses.remove(radio.network);
                if (why.startsWith(RadioLink.notReached())) checkPresence(radio);
                if (!pinFailures.containsKey(radio.network)) scheduleReconnect(radio.network, -1);
            }
        }
        updateForeground();
        update();
    }

    /**
     * App default: the radio's buzzer sounds when a message arrives. Applied once per radio, the first time it
     * connects: if it has a buzzer and message beeps are off, they are turned on (External Notification module).
     * After that the choice is the user's, in Avisos no dispositivo; the app never turns it back on by itself.
     */
    private void buzzerDefault(RadioSession radio) {
        if (sessions.get(radio.network) != radio || !radio.ready || radio.self.isEmpty()) return;
        String done = "buzzer-default:" + radio.network.name() + ":" + radio.self;
        String brief = "alert-brief:" + radio.network.name() + ":" + radio.self;
        boolean buzzerDone = prefs.getBoolean(done, false), briefDone = prefs.getBoolean(brief, false);
        if (buzzerDone && briefDone) return;
        Wire.Proto device = radio.mtSection(1), notify = radio.mtModule(3);
        boolean hasBuzzer = device.number(5) != 0 || notify.number(9) != 0 || notify.number(15) != 0 || MainActivity.buzzerBoard(radio.model);
        if (!hasBuzzer) {
            prefs.edit().putBoolean(done, true).putBoolean(brief, true).apply();
            return;
        }
        Wire.Proto changes = new Wire.Proto();
        List<Integer> fields = new ArrayList<>();
        boolean buzzerOn = false;
        if (!buzzerDone && !(notify.number(1) != 0 && notify.number(11) != 0)) {
            buzzerOn = true;
            changes.value(1, 1).value(11, 1);
            fields.add(1);
            fields.add(11);
            if (notify.number(2) == 0) { changes.value(2, 1000); fields.add(2); }
            // Without a buzzer pin of its own the module plays through the board's buzzer by PWM.
            if (notify.number(9) == 0 && notify.number(15) == 0 && notify.number(7) == 0) { changes.value(7, 1); fields.add(7); }
        }
        // App default for how long an alert sounds: brief, ALERT_SECONDS (nag_timeout). The firmware's own is 15 s.
        // Applied once per radio; a value chosen later in Avisos no dispositivo is kept.
        if (!briefDone && notify.number(14) != ALERT_SECONDS) { changes.value(14, ALERT_SECONDS); fields.add(14); }
        if (fields.isEmpty()) {
            prefs.edit().putBoolean(done, true).putBoolean(brief, true).apply();
            return;
        }
        int[] written = new int[fields.size()];
        for (int i = 0; i < written.length; i++) written[i] = fields.get(i);
        boolean turnedOn = buzzerOn;
        radio.setMeshtasticModule(3, changes, written, ok -> {
            if (!ok) return;
            prefs.edit().putBoolean(done, true).putBoolean(brief, true).apply();
            Toast.makeText(this, getString(turnedOn ? R.string.svc_buzzer_on : R.string.svc_buzzer_adjusted, ALERT_SECONDS),
                    Toast.LENGTH_LONG).show();
        });
    }

    // ---- Som automático: the radio follows the phone, applied when it connects ----

    static final String SOUND_AUTO = "sound-auto";

    static String autoMutedKey(RadioSession radio) { return "auto-muted:" + radio.network.name() + ":" + radio.self; }

    /** The phone in silent or vibrate, or with Do Not Disturb on. */
    boolean phoneQuiet() {
        android.media.AudioManager audio = getSystemService(android.media.AudioManager.class);
        android.app.NotificationManager system = getSystemService(android.app.NotificationManager.class);
        boolean ringer = audio != null && audio.getRingerMode() != android.media.AudioManager.RINGER_MODE_NORMAL;
        boolean dnd = system != null && system.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL;
        return ringer || dnd;
    }

    /**
     * Once per connection: with the phone quiet the radio's message sound goes off (the earlier values are kept);
     * with the phone ringing again they come back. Never while connected: on Meshtastic each write restarts the
     * radio (about 20 s off the air, measured on a WisMesh Tag). The write's own reconnection finds the radio
     * already as wanted, so it does not repeat.
     */
    private void autoSound(RadioSession radio) {
        if (sessions.get(radio.network) != radio || !radio.ready || radio.self.isEmpty()) return;
        if (radio.network == Wire.Network.MESHCORE) {
            if (!radio.meshCoreCli()) return;
            // Read whether the board has a buzzer at all, for the settings screen, even without the automatic mode.
            if (!radio.mcBuzzerRead) {
                radio.meshCoreBuzzer(state -> {
                    android.util.Log.i("MeshUnity", "MeshCore CLI " + radio.lastCli);
                    update();
                    if (state != null) autoSound(radio);
                });
                return;
            }
            if (!prefs.getBoolean(SOUND_AUTO, false) || radio.mcBuzzer == null) return;
            String key = autoMutedKey(radio), muted = prefs.getString(key, null);
            boolean quiet = phoneQuiet();
            if (quiet && muted == null && radio.mcBuzzer) {
                radio.setMeshCoreBuzzer(false, ok -> { if (ok) { prefs.edit().putString(key, "on").apply(); autoToast(radio, false); } });
            } else if (!quiet && muted != null) {
                radio.setMeshCoreBuzzer(true, ok -> { if (ok) { prefs.edit().remove(key).apply(); autoToast(radio, true); } });
            }
            return;
        }
        if (!prefs.getBoolean(SOUND_AUTO, false)) return;
        Wire.Proto notify = radio.mtModule(3);
        String key = autoMutedKey(radio), muted = prefs.getString(key, null);
        boolean quiet = phoneQuiet();
        if (quiet && muted == null && (notify.number(11) != 0 || notify.number(13) != 0)) {
            String earlier = notify.number(11) + "," + notify.number(13);
            radio.setMeshtasticModule(3, new Wire.Proto().value(11, 0).value(13, 0), new int[]{11, 13}, ok -> {
                if (ok || radio.adminUnanswered()) { prefs.edit().putString(key, earlier).apply(); autoToast(radio, false); }
            });
        } else if (!quiet && muted != null) {
            String[] parts = muted.split(",");
            int message = parts.length > 0 ? parse(parts[0]) : 1, bell = parts.length > 1 ? parse(parts[1]) : 1;
            Wire.Proto changes = new Wire.Proto().value(11, message).value(13, bell);
            if (notify.number(1) == 0 && (message != 0 || bell != 0)) changes.value(1, 1);
            int[] fields = notify.number(1) == 0 ? new int[]{1, 11, 13} : new int[]{11, 13};
            radio.setMeshtasticModule(3, changes, fields, ok -> {
                if (ok || radio.adminUnanswered()) { prefs.edit().remove(key).apply(); autoToast(radio, true); }
            });
        }
    }

    private static int parse(String text) {
        try { return Integer.parseInt(text.trim()); } catch (NumberFormatException e) { return 1; }
    }

    private void autoToast(RadioSession radio, boolean on) {
        Toast.makeText(this, on ? getString(R.string.svc_auto_sound_on, radio.network.title)
                : getString(radio.network == Wire.Network.MESHTASTIC ? R.string.svc_auto_sound_off_restart : R.string.svc_auto_sound_off,
                radio.network.title), Toast.LENGTH_LONG).show();
    }

    /** Default length of a radio's sound alert, in seconds (External Notification nag_timeout). */
    static final int ALERT_SECONDS = 3;

    // ---- Check of Meshtastic config after saving ----------------------------------------------------------

    /** How long a radio that does not restart gets before its sections are read back. */
    private static final long CONFIG_SETTLE_MS = 20_000L;
    /** Time for the get_config answers to arrive before comparing. */
    private static final long CONFIG_READ_MS = 8_000L;
    /** Give up when the radio has not come back by then. */
    private static final long CONFIG_GIVE_UP_MS = 5 * 60_000L;

    private static final class ConfigCheck {
        /** Last value sent for each field, by "m|c:section:field". */
        final Map<String, RadioSession.ConfigWrite> expected = new java.util.LinkedHashMap<>();
        RadioSession session;
        Runnable settle, giveUp;
    }

    private final Map<Wire.Network, ConfigCheck> configChecks = new EnumMap<>(Wire.Network.class);

    /** How the last check of a saved configuration ended: shown by the "Aplicando as mudanças" window. */
    static final class ConfigOutcome {
        final String text;
        final boolean ok;
        /** elapsedRealtime when it ended. */
        final long at;
        ConfigOutcome(String text, boolean ok) { this.text = text; this.ok = ok; at = SystemClock.elapsedRealtime(); }
    }

    private final Map<Wire.Network, ConfigOutcome> configOutcomes = new EnumMap<>(Wire.Network.class);

    /** A change was written and the app is still waiting to read it back (through the restart, when there is one). */
    boolean configPending(Wire.Network network) { return configChecks.containsKey(network); }

    ConfigOutcome configOutcome(Wire.Network network) { return configOutcomes.get(network); }

    @Override public void configWritten(RadioSession radio, List<RadioSession.ConfigWrite> writes, boolean confirmed) {
        Wire.Network network = radio.network;
        ConfigCheck check = configChecks.get(network);
        if (check == null) { check = new ConfigCheck(); configChecks.put(network, check); }
        for (RadioSession.ConfigWrite write : writes) {
            for (int field : write.fields) check.expected.put((write.module ? "m:" : "c:") + write.section + ":" + field, write);
        }
        check.session = radio;
        ConfigCheck current = check;
        if (current.settle != null) handler.removeCallbacks(current.settle);
        if (current.giveUp != null) handler.removeCallbacks(current.giveUp);
        // No restart: read the sections back while still connected. A restart instead ends in changed() above.
        current.settle = () -> {
            if (configChecks.get(network) != current || current.session != radio || !radio.ready) return;
            long asked = SystemClock.elapsedRealtime();
            radio.refreshMeshtastic(current.expected.values());
            // Compare only with sections the radio sent again; otherwise the values in memory are the ones the
            // app sent, and the check waits for the reconnection (or gives up) instead of a false "conferida".
            handler.postDelayed(() -> {
                if (configChecks.get(network) == current && current.session == radio && radio.ready
                        && radio.readSince(current.expected.values(), asked)) verifyConfig(radio);
            }, CONFIG_READ_MS);
        };
        current.giveUp = () -> {
            if (configChecks.get(network) != current) return;
            configChecks.remove(network);
            String text = getString(R.string.svc_config_check_failed, network.title);
            configOutcomes.put(network, new ConfigOutcome(text, false));
            Toast.makeText(this, text, Toast.LENGTH_LONG).show();
            update();
        };
        handler.postDelayed(current.settle, CONFIG_SETTLE_MS);
        handler.postDelayed(current.giveUp, CONFIG_GIVE_UP_MS);
    }

    /** Compares the fields sent with what the radio reports now and says which ones it did not keep. */
    private void verifyConfig(RadioSession radio) {
        ConfigCheck check = configChecks.remove(radio.network);
        if (check == null) return;
        if (check.settle != null) handler.removeCallbacks(check.settle);
        if (check.giveUp != null) handler.removeCallbacks(check.giveUp);
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, RadioSession.ConfigWrite> entry : check.expected.entrySet()) {
            RadioSession.ConfigWrite write = entry.getValue();
            int field = Integer.parseInt(entry.getKey().substring(entry.getKey().lastIndexOf(':') + 1));
            Wire.Proto sent, kept;
            try { sent = Wire.Proto.parse(write.changes); } catch (java.io.IOException malformed) { continue; }
            kept = write.module ? radio.mtModule(write.section) : radio.mtSection(write.section);
            // proto3: a field left out by the radio is 0 / empty, the same as sending 0.
            boolean same = sent.number(field) == kept.number(field) && java.util.Arrays.equals(sent.bytes(field), kept.bytes(field));
            if (!same) {
                String title = RadioSession.fieldTitle(write.module, write.section, field);
                wrong.add(sent.bytes(field).length > 0 || kept.bytes(field).length > 0 ? title
                        : getString(R.string.svc_config_field_values, title, sent.number(field), kept.number(field)));
            }
        }
        String message = wrong.isEmpty()
                ? getString(R.string.svc_config_ok, radio.network.title)
                : getString(R.string.svc_config_wrong, radio.network.title, String.join("; ", wrong));
        configOutcomes.put(radio.network, new ConfigOutcome(message, wrong.isEmpty()));
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        // A mismatch must not depend on the toast being seen.
        if (!wrong.isEmpty()) powerNotice(radio.network, getString(R.string.svc_config_differs, radio.network.title), message);
        update();
    }

    @Override public void node(RadioSession radio, String id, String name, double lat, double lon, long seen, long pos) {
        if (System.currentTimeMillis() - seen < 120_000L) peerHeard(radio, id);
        store.node(new Store.Node(radio.network, id, name, lat, lon, Math.min(seen, System.currentTimeMillis()), pos));
        update();
    }

    @Override public void ack(RadioSession radio, int token, boolean ok) {
        NativeAck pending = nativeAcks.remove(key(radio.network, radio.self + ":" + token));
        if (pending == null) return;
        Store.Job job = pending.job;
        int hops = radio.packetHops;
        // MeshCore: an ACK sent back along a known path does not carry the hop count; the contact's path length does.
        if (hops < 0 && radio.network == Wire.Network.MESHCORE && !BROADCAST.equals(job.peer)) hops = store.hops(radio.network, job.peer);
        if (ok) {
            // The destination radio decrypted a MeshCore direct message: it keeps this radio as a contact.
            if (radio.network == Wire.Network.MESHCORE && !BROADCAST.equals(job.peer) && job.port != OPEN) store.setMutual(radio.network, job.peer, true);
            if (job.mode == Store.NATIVE) {
                store.success(job, "Confirmada pelo rádio de destino"); // chave interna
                store.markDelivery(job.id, 2, hops, radio.packetRssi, radio.packetSnr, radio.packetHops > 0 ? radio.packetRoute : "");
            }
            else if (job.mode == Store.APPLICATION) {
                // An app receipt may have already arrived; never regress that status.
                store.markDelivery(job.id, 2, hops, radio.packetRssi, radio.packetSnr, radio.packetHops > 0 ? radio.packetRoute : "");
                if (store.receipts(job.id, true).isEmpty()) store.status(job.id, "Confirmada pelo rádio • aguardando app"); // chave interna
            }
        } else if (job.mode == Store.NATIVE) store.status(job.id, "Sem ACK do rádio • nova tentativa programada"); // chave interna
        update();
    }

    @Override public void payload(RadioSession radio, String sender, String peer, int channel, int port, int packetId,
                                  boolean authenticatedDirect, byte[] data) {
        if (data.length == 0) return;
        peerHeard(radio, sender);
        boolean group = BROADCAST.equals(peer);
        // A MeshCore direct message decrypted by this radio: both radios keep each other.
        if (radio.network == Wire.Network.MESHCORE && !group && authenticatedDirect && !sender.equals(radio.self)) store.setMutual(radio.network, sender, true);
        // Only Mesh Unity sends its envelope port or texts that ask for an app receipt.
        if (port == UNITY || port == TEXT_RECEIPT) store.appSeen(radio.network, sender, System.currentTimeMillis());
        try {
            if ((port == TEXT || port == TEXT_RECEIPT) && reactionText(radio, sender, group, channel, Wire.str(data))) {
                return;
            } else if (port == REACTION) {
                // Native Meshtastic reaction: 4-byte reply id, then the emoji.
                if (data.length < 5) return;
                int reply = (data[0] & 0xff) << 24 | (data[1] & 0xff) << 16 | (data[2] & 0xff) << 8 | (data[3] & 0xff);
                String emoji = Wire.str(Arrays.copyOfRange(data, 4, data.length)).trim();
                String target = store.chatByPacket(radio.network, reply);
                if (target != null && !emoji.isEmpty() && emoji.codePointCount(0, emoji.length()) <= 8) {
                    store.putReaction(target, sender, emoji, System.currentTimeMillis());
                    update();
                }
            } else if (port == VOICE) {
                handleVoice(radio, sender, group, channel, authenticatedDirect, false, data);
            } else if (port == UNITY) {
                Reliable reliable = Reliable.parse(data);
                handleReliable(radio, sender, group, channel, authenticatedDirect, reliable);
                if (radio.network == Wire.Network.MESHTASTIC) store.addPacket(key(radio.network, reliable.key()), packetId);
            } else if (port == TEXT_RECEIPT && group) {
                // Channel text from a Mesh Unity app: shown like any channel text, and answered once with a private receipt.
                String text = Mentions.clean(Wire.str(data));
                long now = System.currentTimeMillis();
                String id = key(radio.network, "native:" + sender + ":" + channel + ":" + packetId + ":" + text.hashCode());
                if (!bridgeEcho(radio, sender, channel, text) && store.putIncoming(new Store.Chat(id, radio.network, BROADCAST, channel, sender, text, null,
                        false, now, "Recebida", "", null, radio.packetHops, 0).received(radio.packetRssi, radio.packetSnr, radio.packetRoute))) { // chave interna
                    bridge(radio.network, sender, channel, text, null);
                }
                if (radio.network == Wire.Network.MESHTASTIC) store.addPacket(id, packetId);
                if (prefs.getBoolean("channel-receipts", true) && allowedReceipt("channel:" + sender + ":" + packetId, now)) {
                    byte[] receiptId = Wire.join(TEXT_RECEIPT_MARK, new byte[]{(byte) (packetId >>> 24), (byte) (packetId >>> 16), (byte) (packetId >>> 8), (byte) packetId});
                    receipt(radio, sender, 0, receiptId);
                }
                update();
            } else if (port == TEXT_RECEIPT) {
                // Private text from a Mesh Unity app: shown once (its retries carry new packet ids), each copy answered.
                String text = Mentions.clean(Wire.str(data));
                String seen = key(radio.network, sender + ":" + text.hashCode());
                long now = System.currentTimeMillis();
                Long before = recentTexts.get(seen);
                if (before == null || before + 15 * 60_000L < now) {
                    String id = key(radio.network, "native:" + sender + ":" + channel + ":" + packetId + ":" + text.hashCode());
                    if (store.putIncoming(new Store.Chat(id, radio.network, sender, channel, sender, text, null, false, now,
                            "Recebida pelo app", "", null, radio.packetHops, 0).received(radio.packetRssi, radio.packetSnr, radio.packetRoute))) { // chave interna
                        gatewayReply(radio, sender, text);
                    }
                    if (radio.network == Wire.Network.MESHTASTIC) store.addPacket(id, packetId);
                }
                recentTexts.put(seen, now);
                if (authenticatedDirect) {
                    byte[] receiptId = Wire.join(TEXT_RECEIPT_MARK, new byte[]{(byte) (packetId >>> 24), (byte) (packetId >>> 16), (byte) (packetId >>> 8), (byte) packetId});
                    receipt(radio, sender, channel, receiptId);
                }
                update();
            } else if (port == TEXT) {
                String text = Mentions.clean(Wire.str(data));
                String id = key(radio.network, "native:" + sender + ":" + channel + ":" + packetId + ":" + text.hashCode());
                if (group && bridgeEcho(radio, sender, channel, text)) {
                    update();
                } else if (store.putIncoming(new Store.Chat(id, radio.network, group ? BROADCAST : sender, channel, sender, text, null,
                        false, System.currentTimeMillis(), "Recebida", "", null, radio.packetHops, 0).received(radio.packetRssi, radio.packetSnr, radio.packetRoute))) { // chave interna
                    if (group) bridge(radio.network, sender, channel, text, null);
                    else gatewayReply(radio, sender, text);
                }
                if (radio.network == Wire.Network.MESHTASTIC) store.addPacket(id, packetId);
                update();
            } else if (port == WAYPOINT) {
                // Meshtastic waypoint (official app's map or Mesh Unity's "Compartilhar localização"): a location card.
                Wire.Proto waypoint = Wire.Proto.parse(data);
                if (!waypoint.has(2) || !waypoint.has(3)) return; // no position: the sender deleted it
                long now = System.currentTimeMillis();
                long expire = Integer.toUnsignedLong(waypoint.number(4));
                if (expire != 0 && expire * 1000 < now) return;
                double lat = waypoint.number(2) / 1e7, lon = waypoint.number(3) / 1e7;
                if (Math.abs(lat) > 90 || Math.abs(lon) > 180) return;
                String name = Wire.str(waypoint.bytes(6)).trim(), note = Wire.str(waypoint.bytes(7)).trim();
                if (!note.isEmpty()) name = name.isEmpty() ? note : name + " · " + note;
                String id = key(radio.network, "wp:" + sender + ":" + Integer.toUnsignedString(waypoint.number(1))
                        + ":" + waypoint.number(2) + ":" + waypoint.number(3));
                if (group && bridgeEcho(radio, sender, channel, locationText(name, lat, lon))) return;
                boolean fresh = store.putIncoming(new Store.Chat(id, radio.network, group ? BROADCAST : sender, channel, sender,
                        locationText(name, lat, lon), null, false, now, "Recebida", "", null, radio.packetHops, 0) // chave interna
                        .received(radio.packetRssi, radio.packetSnr, radio.packetRoute));
                if (fresh && group) bridge(radio.network, sender, channel, locationText(name, lat, lon), null);
                update();
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // Invalid application datagrams are excluded from chat and are never acknowledged.
        }
    }

    private void handleReliable(RadioSession radio, String sender, boolean broadcast, int channel,
                                boolean authenticatedDirect, Reliable packet) throws IOException {
        if (Gateway.handles(packet.type)) {
            if (!broadcast && authenticatedDirect) gatewayPacket(radio, sender, packet);
            return;
        }
        if (packet.type >= GroupPacket.JOIN) {
            if (!broadcast && authenticatedDirect) {
                managed.receive(radio, sender, packet);
                update();
            }
            return;
        }
        long now = System.currentTimeMillis();
        String id = key(radio.network, packet.key());
        if (packet.type == Reliable.RECEIPT && Arrays.equals(Arrays.copyOf(packet.id, 4), TEXT_RECEIPT_MARK)) {
            // Receipt for a plain private text: it names the packet; find which message that packet carried.
            int packetId = (packet.id[4] & 0xff) << 24 | (packet.id[5] & 0xff) << 16 | (packet.id[6] & 0xff) << 8 | (packet.id[7] & 0xff);
            String chatId = textReceipts.get(key(radio.network, sender + ":" + packetId));
            // A channel text is answered by any app that received it.
            if (chatId == null) chatId = textReceipts.get(key(radio.network, "*:" + packetId));
            if (chatId != null && authenticatedDirect && store.receipt(chatId, sender, radio.network, radio.self, now)) {
                store.markDelivery(chatId, 0, radio.packetHops);
                update();
            }
            return;
        }
        if (packet.type == Reliable.RECEIPT) {
            if (authenticatedDirect && store.receipt(id, sender, radio.network, radio.self, now)) {
                store.markDelivery(id, 0, radio.packetHops);
                update();
            }
            return;
        }
        if (packet.type == Reliable.GROUP_VOICE_FEEDBACK) {
            if (!broadcast && authenticatedDirect && Voice.parse(packet.content).type == Voice.NACK) {
                handleVoice(radio, sender, false, channel, true, true, packet.content);
            }
            return;
        }
        if (packet.type == Reliable.DIRECT) {
            if (!authenticatedDirect) return;
            if (store.putIncoming(new Store.Chat(id, radio.network, sender, channel, sender, packet.displayText(), null, false, now,
                    "Recebida pelo app", "", null, radio.packetHops, 0).received(radio.packetRssi, radio.packetSnr, radio.packetRoute))) { // chave interna
                gatewayReply(radio, sender, packet.displayText());
            }
            receipt(radio, sender, channel, packet.id);
            update();
            return;
        }
        Group policy = findGroup(radio.network, packet.groupKey());
        if (policy == null) return;
        if (packet.type == Reliable.HISTORY) {
            if (authenticatedDirect && policy.relay && (!policy.closed() || policy.members.contains(sender))) {
                String request = key(radio.network, sender + ":" + packet.key());
                if (recoveryRequests.putIfAbsent(request, now + 60_000) != null) return;
                long delay = 1100 + RANDOM.nextInt(2100);
                int replies = 0;
                for (Store.Chat chat : store.history(radio.network, policy.key, now - GROUP_KEEP, 24)) {
                    if (packet.historyKnows(chat.id.substring(chat.id.lastIndexOf(':') + 1))) continue;
                    if (replies++ >= 6) break;
                    String jobId = "history:" + request + ":" + chat.id;
                    queueInternal(radio, sender, policy.channel, jobId, UNITY, chat.packet, now + delay);
                    delay += Math.max(1200, radio.pacingMs());
                }
            }
            return;
        }
        if (broadcast && channel != policy.channel) return;
        if (!broadcast && (!authenticatedDirect || (policy.closed() && !policy.members.contains(sender)))) return;
        String author = packet.author(radio.network);
        if (policy.closed() && !policy.members.contains(author)) return;
        String groupText = packet.groupText(policy.secret);
        if (broadcast && radio.network == Wire.Network.MESHTASTIC && !author.equals(sender)) return;
        store.putIncoming(new Store.Chat(id, radio.network, BROADCAST, policy.channel, author,
                groupText, null, false, now, broadcast ? "Recebida no grupo" : "Recuperada do histórico", // chave interna
                policy.key, packet.encode(), radio.packetHops, 0).received(radio.packetRssi, radio.packetSnr, radio.packetRoute));
        if (policy.confirm && !author.equals(radio.self)
                && !store.isHidden(id) && allowedReceipt("group:" + id, now)) {
            receipt(radio, author, policy.channel, packet.id);
        }
        update();
    }

    private boolean allowedReceipt(String key, long now) {
        long last = voiceAcknowledgedAt.getOrDefault(key, 0L);
        if (last + 12_000 > now) return false;
        voiceAcknowledgedAt.put(key, now);
        return true;
    }

    private void receipt(RadioSession radio, String sender, int channel, byte[] id) {
        long when = System.currentTimeMillis() + 600 + RANDOM.nextInt(2600);
        queueInternal(radio, sender, channel, "receipt:" + Wire.hex(id, 0, id.length) + ":" + Wire.hex(Reliable.id(), 0, 4),
                UNITY, Reliable.receipt(id).encode(), when);
    }

    void requestHistory(Wire.Network network, int channel, String peer) {
        RadioSession radio = requireRadio(network);
        Group policy = group(network, channel);
        if (policy == null) throw new IllegalArgumentException(getString(R.string.svc_setup_receipt_group));
        if (!policy.members.contains(peer) || peer.equals(radio.self)) throw new IllegalArgumentException(getString(R.string.svc_pick_other_member));
        List<String> known = new ArrayList<>();
        for (Store.Chat recent : store.history(network, policy.key, System.currentTimeMillis() - GROUP_KEEP, 8)) {
            known.add(recent.id.substring(recent.id.lastIndexOf(':') + 1));
        }
        Reliable request = Reliable.history(policy.code, known);
        queueInternal(radio, peer, channel, "request:" + request.key(), UNITY, request.encode(), System.currentTimeMillis());
    }

    private void queueInternal(RadioSession session, String peer, int channel, String id, int port, byte[] data, long due) {
        store.enqueue(new Store.Job(id, session.network, peer, channel, session.self, port, data, Store.SEND_ONCE,
                0, 1, 20_000, due));
    }

    // ---- Ponte Meshtastic ⇄ MeshCore ---------------------------------------------------------------------------

    /** One link between a Meshtastic channel and a MeshCore channel; {@code ways}: 1 Meshtastic → MeshCore, 2 the reverse, 3 both. */
    static final class BridgeLink {
        final int meshtastic, meshcore, ways;
        BridgeLink(int meshtastic, int meshcore, int ways) { this.meshtastic = meshtastic; this.meshcore = meshcore; this.ways = ways; }
        int channel(Wire.Network net) { return net == Wire.Network.MESHTASTIC ? meshtastic : meshcore; }
        boolean from(Wire.Network net) { return (ways & (net == Wire.Network.MESHTASTIC ? 1 : 2)) != 0; }
        @Override public String toString() { return meshtastic + ">" + meshcore + ":" + ways; }
    }

    /** The links of the bridge ("0>0:3;2>1:1"); the single pair of earlier versions becomes one two-way link. */
    static List<BridgeLink> bridgeLinks(SharedPreferences prefs) {
        List<BridgeLink> links = new ArrayList<>();
        String saved = prefs.getString("bridge-links", null);
        if (saved == null) {
            links.add(new BridgeLink(prefs.getInt(Wire.Network.MESHTASTIC.name() + ":bridge", 0), prefs.getInt(Wire.Network.MESHCORE.name() + ":bridge", 0), 3));
            return links;
        }
        for (String part : saved.split(";")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)>(\\d+):([123])").matcher(part.trim());
            if (m.matches()) links.add(new BridgeLink(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))));
        }
        return links;
    }

    static void saveBridgeLinks(SharedPreferences prefs, List<BridgeLink> links) {
        StringBuilder text = new StringBuilder();
        for (BridgeLink link : links) text.append(text.length() == 0 ? "" : ";").append(link);
        prefs.edit().putString("bridge-links", text.toString()).apply();
    }

    /** Content already present on a network ("MESHCORE:fingerprint" → when): what another bridge carried is not sent twice. */
    private final Map<String, Long> bridgeSeen = new java.util.HashMap<>();

    private boolean seenOn(Wire.Network net, String print, long now) {
        synchronized (bridgeSeen) {
            Long when = bridgeSeen.get(net.name() + ":" + print);
            return when != null && now - when < 3_600_000L;
        }
    }

    private void markSeen(Wire.Network net, String print, long now) {
        synchronized (bridgeSeen) {
            if (bridgeSeen.size() > 500) bridgeSeen.values().removeIf(when -> now - when > 3_600_000L);
            bridgeSeen.put(net.name() + ":" + print, now);
        }
    }

    private String nodeLabel(Wire.Network net, String id) {
        for (Store.Node node : store.nodes()) if (node.net == net && node.id.equals(id)) return node.label();
        return id;
    }

    /** The name a node announces on the mesh (never the nickname given on this phone): what the bridge shows. */
    private String publicName(Wire.Network net, String id) {
        RadioSession radio = sessions.get(net);
        if (radio != null && id.equals(radio.self) && !radio.deviceName.trim().isEmpty()) return radio.deviceName.trim();
        for (Store.Node node : store.nodes()) {
            if (node.net == net && node.id.equals(id)) return node.name.trim().isEmpty() ? id : node.name.trim();
        }
        return id;
    }

    private static Wire.Network other(Wire.Network net) {
        return net == Wire.Network.MESHCORE ? Wire.Network.MESHTASTIC : Wire.Network.MESHCORE;
    }

    /** A message written on this phone to an open channel: the bridge of this phone carries it too. */
    private void bridgeOwn(Wire.Network network, String peer, int channel, String text, String chatId) {
        if (!BROADCAST.equals(peer) || channel >= ManagedGroups.FIRST_CHANNEL) return;
        RadioSession radio = sessions.get(network);
        String self = radio != null && !radio.self.isEmpty() ? radio.self : prefs.getString(network.name() + ":last-self", "");
        if (!self.isEmpty()) bridge(network, self, channel, text.trim(), chatId);
    }

    /**
     * Carries a channel message to the linked channel of the other network. It always leaves through the radio of the
     * target network (queueText/queueLocation queue it there): while that radio is away the message waits in its
     * queue. Text keeps its author (the name the node announces) and origin and is split for the target's limit; a
     * location goes as a location (Meshtastic waypoint, MeshCore geo: text). What another bridge already carried is
     * not repeated, and a location is known by its place, so it never goes back and forth between two bridges.
     * {@code ownChat}: the own message being carried, marked once it is queued on the other network.
     */
    private void bridge(Wire.Network source, String sender, int channel, String text, String ownChat) {
        if (!prefs.getBoolean("bridge", false) || text == null || text.trim().isEmpty() || text.startsWith("[MU↔] ")) return;
        long now = System.currentTimeMillis();
        Wire.Network target = other(source);
        String[] carried = BridgeText.parse(text);
        if (carried != null) {
            // Arrived through another bridge: its content now exists here; it is never bridged again (no loops).
            markSeen(source, BridgeText.fingerprint(carried[2]), now);
            return;
        }
        String print = BridgeText.fingerprint(text);
        markSeen(source, print, now);
        if (seenOn(target, print, now)) return;
        if (ownChat == null) {
            // Received: waits 3 to 7 s, so a copy that another bridge (or the author's other radio) already sent to
            // the other network arrives first and this bridge does not send it twice.
            handler.postDelayed(() -> carry(source, target, sender, channel, text, print, null), 3000 + RANDOM.nextInt(4000));
        } else {
            carry(source, target, sender, channel, text, print, ownChat);
        }
    }

    private void carry(Wire.Network source, Wire.Network target, String sender, int channel, String text, String print, String ownChat) {
        long now = System.currentTimeMillis();
        if (seenOn(target, print, now)) return;
        String author = publicName(source, sender);
        for (BridgeLink link : bridgeLinks(prefs)) {
            if (link.channel(source) != channel || !link.from(source)) continue;
            int to = link.channel(target);
            try {
                double[] spot = RadioPackets.location(text);
                if (spot != null) {
                    String place = author + " · " + RadioPackets.locationName(text);
                    queueLocation(target, BROADCAST, to, spot[0], spot[1], place.length() > 28 ? place.substring(0, 27) + "…" : place);
                } else {
                    String body = BridgeText.compose(author, source, text);
                    for (String part : MainActivity.forwardParts(body, target, true)) queueText(target, BROADCAST, to, part, false);
                }
                markSeen(target, print, now);
                if (ownChat != null) store.markBridged(ownChat, "", now);
            } catch (RuntimeException unavailable) {
                // Target radio never connected on this phone: nothing to queue it on.
                android.util.Log.w("MeshUnity", "Ponte " + source.title + " → " + target.title + ": " + unavailable.getMessage());
            }
        }
    }

    /**
     * An own channel message coming back from another bridge (this phone has both radios): it is not shown again as a
     * new message; the own message gets the mark "↪ MeshCore via B8C2" instead. True when it was such an echo.
     */
    private boolean bridgeEcho(RadioSession radio, String sender, int channel, String text) {
        if (channel >= ManagedGroups.FIRST_CHANNEL || text == null) return false;
        Wire.Network origin = other(radio.network);
        String[] carried = BridgeText.parse(text);
        String piece;
        if (carried != null) {
            if (!carried[1].equals(origin.title) || !ownName(origin, carried[0])) return false;
            piece = carried[2];
        } else if (RadioPackets.location(text) != null || BridgeText.part(text) > 1) {
            piece = text;
        } else {
            return false;
        }
        long now = System.currentTimeMillis();
        for (String[] own : store.ownChannelTexts(origin, now - 3_600_000L)) {
            if (!BridgeText.sameContent(own[1], piece)) continue;
            store.markBridged(own[0], publicName(radio.network, sender), now);
            markSeen(radio.network, BridgeText.fingerprint(piece), now);
            update();
            return true;
        }
        return false;
    }

    /** True when a bridge named this phone's own radio of {@code net} ("Ana - 6b97", or its node id). */
    private boolean ownName(Wire.Network net, String name) {
        RadioSession radio = sessions.get(net);
        String self = radio != null && !radio.self.isEmpty() ? radio.self : prefs.getString(net.name() + ":last-self", "");
        if (self.isEmpty()) return false;
        name = name.trim();
        if (name.equalsIgnoreCase(self) || radio != null && name.equalsIgnoreCase(radio.deviceName.trim())) return true;
        if (name.equalsIgnoreCase(publicName(net, self)) || name.equalsIgnoreCase(nodeLabel(net, self))) return true;
        String tail = self.length() >= 4 ? self.substring(self.length() - 4) : self;
        return name.toLowerCase(java.util.Locale.ROOT).endsWith(tail.toLowerCase(java.util.Locale.ROOT));
    }

    // ---- Gateway entre redes (usuários Mesh Unity) -------------------------------------------------------------

    /** Packet waiting for its answer (STATUS): resent up to three times, a minute apart. */
    private static final class GatewayWait {
        final Wire.Network net; final String peer, chatId; final Reliable packet; int tries = 1; long next;
        GatewayWait(Wire.Network net, String peer, Reliable packet, String chatId, long next) {
            this.net = net; this.peer = peer; this.packet = packet; this.chatId = chatId; this.next = next;
        }
    }

    /** A text the gateway sent to a node for a user: its bubble here, who asked and the user's message id. */
    private static final class GatewayOut {
        final Wire.Network from, target; final String user; final byte[] message; final long time;
        GatewayOut(Wire.Network from, String user, byte[] message, Wire.Network target, long time) {
            this.from = from; this.user = user; this.message = message; this.target = target; this.time = time;
        }
    }

    private final Map<String, GatewayWait> gatewayWaits = new java.util.HashMap<>();
    private final Map<String, GatewayOut> gatewayOut = new java.util.HashMap<>();
    /** Messages already taken by this gateway ("NET:user:msg" → last status sent), so a resent SEND is not sent twice. */
    private final Map<String, Integer> gatewayTaken = new java.util.LinkedHashMap<String, Integer>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) { return size() > 200; }
    };
    private final Map<String, List<Long>> gatewayRate = new java.util.HashMap<>();
    private long gatewayChecked;

    /**
     * The gateway route for a private text to a node of a network with no radio of this phone connected, when the
     * radio that reaches the gateway is connected: {via network, gateway id}. Otherwise null (normal sending).
     */
    String[] viaGateway(Wire.Network network, String peer) {
        if (peer == null || BROADCAST.equals(peer)) return null;
        RadioSession own = sessions.get(network);
        if (own != null && own.ready) return null;
        String[] route = Gateway.route(prefs, network, peer);
        if (route == null) return null;
        try {
            RadioSession via = sessions.get(Wire.Network.valueOf(route[0]));
            return via != null && via.ready ? route : null;
        } catch (IllegalArgumentException unknown) { return null; }
    }

    /** User side: the text goes to the gateway's node through this phone's radio of the other network. */
    private String sendViaGateway(Wire.Network target, String node, String text, String[] route) {
        Wire.Network via = Wire.Network.valueOf(route[0]);
        RadioSession radio = requireRadio(via);
        String gateway = route[1], name = nodeLabel(via, gateway), first = null;
        text = text.trim();
        if (text.isEmpty()) return null;
        long now = System.currentTimeMillis();
        for (String part : Gateway.split(text, Gateway.MAX - 7)) {
            Reliable packet = new Reliable(Gateway.SEND, Reliable.id(), Gateway.send(target, node, part));
            String chatId = key(target, "gw:" + packet.key());
            Store.Chat chat = new Store.Chat(chatId, target, node, 0, radio.self, part, null, true, now,
                    "Enviando pelo gateway " + name, "", null); // chave interna
            Store.Job job = new Store.Job(chatId, via, gateway, 0, radio.self, UNITY, packet.encode(), Store.SEND_ONCE, 0, 1, 20_000, now);
            store.queue(chat, java.util.Collections.singletonList(job));
            gatewayWaits.put(packet.key(), new GatewayWait(via, gateway, packet, chatId, now + 60_000));
            if (first == null) first = chatId;
            now += 1;
        }
        update();
        return first;
    }

    private void sendGateway(RadioSession radio, String peer, Reliable packet, String chatId, boolean wait) {
        long now = System.currentTimeMillis();
        queueInternal(radio, peer, 0, "gw:" + packet.key() + ":" + Wire.hex(Reliable.id(), 0, 4), UNITY, packet.encode(), now);
        if (wait) gatewayWaits.put(packet.key(), new GatewayWait(radio.network, peer, packet, chatId, now + 60_000));
    }

    private void gatewayStatus(RadioSession radio, String peer, byte[] message, Wire.Network target, int status) {
        sendGateway(radio, peer, new Reliable(Gateway.STATUS, message, Gateway.status(target, status)), null, false);
    }

    private void gatewayPacket(RadioSession radio, String sender, Reliable packet) {
        long now = System.currentTimeMillis();
        byte[] c = packet.content;
        switch (packet.type) {
            case Gateway.HELLO: {
                if (prefs.getBoolean("gateway", false)) gatewayOffer(radio, sender);
                break;
            }
            case Gateway.OFFER: {
                Wire.Network target = Gateway.network(c[0]);
                if (target == null || target == radio.network) return;
                int page = c[1] & 0xff;
                String key = Gateway.key(radio.network, sender);
                StringBuilder contacts = new StringBuilder(page == 0 ? "" : prefs.getString("gwc:" + key, ""));
                SharedPreferences.Editor edit = prefs.edit();
                for (int at = 4; at + 8 <= c.length; ) {
                    String id = Gateway.id(target, c, at);
                    int hours = c[at + 6] & 0xff, size = c[at + 7] & 0xff;
                    if (at + 8 + size > c.length) break;
                    String name = Wire.str(Arrays.copyOfRange(c, at + 8, at + 8 + size)).replace(';', ',').trim();
                    long heard = hours == 255 ? 0 : now - hours * 3_600_000L;
                    if (!contacts.toString().contains("," + id + ",")) {
                        if (contacts.length() > 0) contacts.append(';');
                        contacts.append(target.name()).append(',').append(id).append(',').append(heard).append(',').append(name);
                    }
                    edit.putString("gwr:" + target.name() + ":" + id, radio.network.name() + ":" + sender);
                    store.node(new Store.Node(target, id, name, Double.NaN, Double.NaN, heard, 0L));
                    at += 8 + size;
                }
                edit.putString("gwc:" + key, contacts.toString())
                        .putString("gw:" + key, nodeLabel(radio.network, sender).replace('|', ' ') + "|" + now + "|" + target.name() + "|" + (c[3] != 0 ? "1" : "0"))
                        .apply();
                update();
                break;
            }
            case Gateway.SEND: {
                Wire.Network target = Gateway.network(c[0]);
                if (target == null) return;
                String taken = key(radio.network, sender + ":" + packet.key());
                Integer before = gatewayTaken.get(taken);
                if (before != null) { gatewayStatus(radio, sender, packet.id, target, before); return; }
                int refusal = gatewayRefusal(radio, sender, target, now);
                if (refusal != 0) { gatewayTaken.put(taken, Gateway.REFUSED); gatewayStatus(radio, sender, packet.id, target, Gateway.REFUSED); return; }
                String node = Gateway.id(target, c, 1);
                String text = Wire.str(Arrays.copyOfRange(c, 7, c.length));
                String chatId;
                try {
                    // The text for the other network leaves through this phone's radio of that network.
                    chatId = sendText(target, node, 0, "↪ " + nodeLabel(radio.network, sender) + " (" + radio.network.title + "): " + text, false);
                } catch (RuntimeException unavailable) {
                    gatewayTaken.put(taken, Gateway.REFUSED);
                    gatewayStatus(radio, sender, packet.id, target, Gateway.REFUSED);
                    return;
                }
                gatewayTaken.put(taken, Gateway.ACCEPTED);
                if (chatId != null) gatewayOut.put(chatId, new GatewayOut(radio.network, sender, packet.id, target, now));
                // Answers of that node go back to the last user who wrote to it through here.
                prefs.edit().putString("gwreply:" + target.name() + ":" + node, radio.network.name() + ":" + sender + ":" + now)
                        .putInt("gw-relayed", prefs.getInt("gw-relayed", 0) + 1).apply();
                gatewayStatus(radio, sender, packet.id, target, Gateway.ACCEPTED);
                break;
            }
            case Gateway.STATUS: {
                GatewayWait wait = gatewayWaits.remove(packet.key());
                Wire.Network target = Gateway.network(c[0]);
                int status = c[1] & 0xff;
                if (status == Gateway.RECEIVED || target == null) return;
                String chatId = wait != null && wait.chatId != null ? wait.chatId : key(target, "gw:" + packet.key());
                if (store.chat(chatId) == null) return;
                String name = nodeLabel(radio.network, sender);
                if (status == Gateway.ACCEPTED) store.status(chatId, "Com o gateway " + name + " • aguardando entrega"); // chave interna
                else if (status == Gateway.DELIVERED) {
                    store.markDelivery(chatId, 2, -1);
                    store.status(chatId, "Entregue pelo gateway " + name); // chave interna
                } else if (status == Gateway.FAILED) store.status(chatId, "O gateway " + name + " não confirmou a entrega"); // chave interna
                else if (status == Gateway.REFUSED) store.status(chatId, "Recusada pelo gateway " + name); // chave interna
                update();
                break;
            }
            case Gateway.DELIVER: {
                Wire.Network source = Gateway.network(c[0]);
                if (source == null || source == radio.network) return;
                String node = Gateway.id(source, c, 1);
                int size = c[7] & 0xff;
                if (8 + size > c.length) return;
                String name = Wire.str(Arrays.copyOfRange(c, 8, 8 + size)).trim();
                String text = Wire.str(Arrays.copyOfRange(c, 8 + size, c.length));
                store.node(new Store.Node(source, node, name, Double.NaN, Double.NaN, now, 0L));
                prefs.edit().putString("gwr:" + source.name() + ":" + node, radio.network.name() + ":" + sender).apply();
                store.putIncoming(new Store.Chat(key(source, "gw:" + packet.key()), source, node, 0, node, text, null, false, now,
                        "Recebida via gateway " + nodeLabel(radio.network, sender), "", null, -1, 0)); // chave interna
                gatewayStatus(radio, sender, packet.id, source, Gateway.RECEIVED);
                update();
                break;
            }
            default:
        }
    }

    /** 0 when this phone takes the text; otherwise why not. */
    private int gatewayRefusal(RadioSession radio, String sender, Wire.Network target, long now) {
        if (!prefs.getBoolean("gateway", false) || target == radio.network) return 1;
        if (prefs.getString(target.name() + ":last-self", "").isEmpty() && (sessions.get(target) == null || !sessions.get(target).ready)) return 2;
        if (prefs.getInt("gateway-who", 0) == 1) {
            boolean saved = false;
            for (Store.Node node : store.nodes()) if (node.net == radio.network && node.id.equals(sender) && node.saved) saved = true;
            if (!saved) return 3;
        }
        List<Long> times = gatewayRate.computeIfAbsent(key(radio.network, sender), unused -> new ArrayList<>());
        times.removeIf(time -> now - time > 10 * 60_000L);
        if (times.size() >= 12) return 4;
        times.add(now);
        return 0;
    }

    /** Gateway side: what this phone reaches on the other network, in up to three pages of four contacts. */
    private void gatewayOffer(RadioSession radio, String user) {
        Wire.Network target = Gateway.other(radio.network);
        RadioSession far = sessions.get(target);
        boolean accepting = prefs.getBoolean("gateway", false) && far != null && far.ready;
        long now = System.currentTimeMillis();
        List<Store.Node> nodes = new ArrayList<>();
        String self = far != null ? far.self : prefs.getString(target.name() + ":last-self", "");
        for (Store.Node node : store.nodes()) {
            if (node.net != target || node.id.equals(self) || node.id.length() != (target == Wire.Network.MESHTASTIC ? 8 : 12)) continue;
            // Only people: repeaters, room servers and routers do not answer private texts.
            if (node.kind == Store.KIND_ROUTER) continue;
            if (node.saved || node.heard > now - 48 * 3_600_000L) nodes.add(node);
        }
        nodes.sort((a, b) -> a.saved != b.saved ? (a.saved ? -1 : 1) : Long.compare(b.heard, a.heard));
        if (nodes.size() > Gateway.PAGE * Gateway.PAGES) nodes = new ArrayList<>(nodes.subList(0, Gateway.PAGE * Gateway.PAGES));
        int pages = Math.max(1, (nodes.size() + Gateway.PAGE - 1) / Gateway.PAGE);
        for (int page = 0; page < pages; page++) {
            List<Store.Node> slice = nodes.subList(Math.min(nodes.size(), page * Gateway.PAGE), Math.min(nodes.size(), (page + 1) * Gateway.PAGE));
            Reliable offer = new Reliable(Gateway.OFFER, Reliable.id(), Gateway.offer(target, page, pages, accepting, slice, now));
            queueInternal(radio, user, 0, "gw:" + offer.key(), UNITY, offer.encode(), now + page * 2500L);
        }
    }

    /** Gateway side: a private answer from a node that a user wrote to through here goes back to that user. */
    private void gatewayReply(RadioSession radio, String sender, String text) {
        if (!prefs.getBoolean("gateway", false) || text == null || text.trim().isEmpty()) return;
        String[] back = prefs.getString("gwreply:" + radio.network.name() + ":" + sender, "").split(":");
        if (back.length != 3) return;
        try {
            if (System.currentTimeMillis() - Long.parseLong(back[2]) > Gateway.REPLY_WINDOW) return;
            RadioSession via = sessions.get(Wire.Network.valueOf(back[0]));
            if (via == null || !via.ready) return;
            String name = nodeLabel(radio.network, sender);
            for (String part : Gateway.split(text, Gateway.deliverRoom(name))) {
                Reliable deliver = new Reliable(Gateway.DELIVER, Reliable.id(), Gateway.deliver(radio.network, sender, name, part));
                sendGateway(via, back[1], deliver, null, true);
            }
        } catch (RuntimeException invalid) {
            android.util.Log.w("MeshUnity", "Gateway: resposta não repassada: " + invalid.getMessage()); // chave interna
        }
    }

    /** Resends what got no answer, and tells each user whether the node received what the gateway sent for them. */
    private void gatewayTick(long now) {
        if (now - gatewayChecked < 2000 || gatewayWaits.isEmpty() && gatewayOut.isEmpty()) return;
        gatewayChecked = now;
        for (Iterator<Map.Entry<String, GatewayWait>> it = gatewayWaits.entrySet().iterator(); it.hasNext(); ) {
            GatewayWait wait = it.next().getValue();
            if (now < wait.next) continue;
            RadioSession radio = sessions.get(wait.net);
            if (wait.tries >= 3 || radio == null || !radio.ready) {
                if (wait.tries >= 3) {
                    it.remove();
                    if (wait.chatId != null) { store.status(wait.chatId, "O gateway não respondeu"); update(); } // chave interna
                }
                continue;
            }
            wait.tries++;
            wait.next = now + 60_000;
            queueInternal(radio, wait.peer, 0, "gw:" + wait.packet.key() + ":" + wait.tries, UNITY, wait.packet.encode(), now);
        }
        for (Iterator<Map.Entry<String, GatewayOut>> it = gatewayOut.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, GatewayOut> entry = it.next();
            GatewayOut out = entry.getValue();
            Store.Chat chat = store.chat(entry.getKey());
            int status = chat == null ? 0 : chat.delivery >= 2 ? Gateway.DELIVERED
                    : chat.state.startsWith("Tentativas encerradas") || chat.state.startsWith("Envio sem confirmação") ? Gateway.FAILED : 0; // chave interna
            if (status == 0 && chat != null && now - out.time < 2 * 3_600_000L) continue;
            it.remove();
            RadioSession radio = sessions.get(out.from);
            if (status != 0 && radio != null && radio.ready) {
                gatewayTaken.put(key(out.from, out.user + ":" + Wire.hex(out.message, 0, out.message.length)), status);
                gatewayStatus(radio, out.user, out.message, out.target, status);
            }
        }
    }

    /** User side: asks the Mesh Unity users heard lately whether they are gateways. Returns how many were asked. */
    int discoverGateways() {
        int asked = 0;
        long now = System.currentTimeMillis();
        Map<String, long[]> platforms = store.platforms();
        for (Store.Node node : store.nodes()) {
            if (asked >= 8) break;
            RadioSession radio = sessions.get(node.net);
            if (radio == null || !radio.ready || node.id.equals(radio.self) || now - node.heard > 6 * 3_600_000L) continue;
            long[] seen = platforms.get(node.net.name() + ":" + node.id);
            if (seen == null || seen[0] <= 0) continue;
            askGateway(node.net, node.id);
            asked++;
        }
        return asked;
    }

    void askGateway(Wire.Network via, String gateway) {
        RadioSession radio = requireRadio(via);
        Reliable hello = new Reliable(Gateway.HELLO, Reliable.id(), new byte[]{(byte) Gateway.code(Gateway.other(via))});
        queueInternal(radio, gateway, 0, "gw:" + hello.key(), UNITY, hello.encode(), System.currentTimeMillis());
    }

    /** Gateway side: offers what it reaches to the Mesh Unity users heard lately on each network. */
    int announceGateway() {
        int told = 0;
        long now = System.currentTimeMillis();
        Map<String, long[]> platforms = store.platforms();
        for (Store.Node node : store.nodes()) {
            if (told >= 8) break;
            RadioSession radio = sessions.get(node.net);
            if (radio == null || !radio.ready || node.id.equals(radio.self) || now - node.heard > 2 * 3_600_000L) continue;
            long[] seen = platforms.get(node.net.name() + ":" + node.id);
            if (seen == null || seen[0] <= 0) continue;
            gatewayOffer(radio, node.id);
            told++;
        }
        return told;
    }

    private void handleVoice(RadioSession radio, String sender, boolean group, int channel,
                             boolean authenticatedDirect, boolean groupFeedback, byte[] data) throws IOException {
        Voice.Frame frame = Voice.parse(data);
        long now = SystemClock.elapsedRealtime();
        if (frame.type == Voice.NACK) {
            if (group || (frame.body[1] & 1) != 0) return;
            String outgoingId = voiceKey(radio.network, radio.self, frame.id);
            SentVoice saved = sentVoice.get(outgoingId);
            if (saved == null || sameRadio(saved.radio, radio) == null) return;
            saved.radio = radio;
            boolean toGroup = BROADCAST.equals(saved.peer);
            if (toGroup != groupFeedback) return;
            if (toGroup ? !store.receipts(outgoingId, false).contains(sender) : !saved.peer.equals(sender)) return;
            Voice.Frame first = saved.frames.get(0);
            if (first.total != frame.total || first.sequence != frame.sequence || first.codec != frame.codec || first.bitrate != frame.bitrate) return;
            List<Voice.Frame> missing = new ArrayList<>();
            for (Voice.Frame source : saved.frames) {
                if (source.type == Voice.DATA && (frame.body[2 + source.index / 8] & 128 >>> (source.index % 8)) != 0) missing.add(source);
            }
            if (missing.isEmpty()) {
                if (authenticatedDirect && store.voiceReceipt(outgoingId, sender, radio.network, radio.self, radio.packetHops)) {
                    if (store.allConfirmed(outgoingId)) {
                        saved.deadline = 0;
                        voiceQueue(radio.network).removeIf(tx -> outgoingId.equals(tx.chatId));
                    }
                    update();
                }
            } else if (saved.retransmits < 4 && voiceQueue(radio.network).size() < 8) {
                saved.retransmits++;
                saved.asked = missing.size();
                long wait = radio.pacingMs() * (missing.size() + 15L);
                saved.deadline = Math.max(saved.deadline, now + wait);
                voiceQueue(radio.network).add(new VoiceTx(radio, saved.peer, saved.channel, missing, outgoingId, true));
                update();
            }
            return;
        }
        boolean amr = frame.codec == 0 && frame.bitrate < Voice.BITRATES.length;
        boolean audioDec = frame.codec == AudioDecClip.CODEC
                && (frame.bitrate == AudioDecClip.PROFILE_4 || frame.bitrate == AudioDecClip.PROFILE_8);
        boolean lyraClip = frame.codec == LyraClip.CODEC && frame.bitrate == LyraClip.PROFILE;
        boolean mimiClip = frame.codec == MimiClip.CODEC && frame.bitrate == MimiClip.PROFILE;
        boolean codec2Clip = frame.codec == Codec2Clip.CODEC && Codec2Clip.known(frame.bitrate);
        boolean image = frame.codec == ImageClip.CODEC && frame.bitrate == ImageClip.WEBP;
        if (!amr && !audioDec && !lyraClip && !mimiClip && !codec2Clip && !image) return;
        String id = voiceKey(radio.network, sender, frame.id);
        if (store.isHidden(id)) return;
        if (completed.containsKey(id)) {
            if (frame.type == Voice.DATA && frame.index == frame.total - 1) acknowledgeVoice(radio, sender, group, channel, frame);
            return;
        }
        InVoice input = assembling.get(id);
        if (input == null) {
            Store.Chat previous = store.chat(id);
            if (previous != null && (previous.state.equals("Voz recebida") || previous.state.equals("Imagem recebida"))) { // chave interna
                completed.put(id, now + VOICE_KEEP);
                if (frame.type == Voice.DATA && frame.index == frame.total - 1) acknowledgeVoice(radio, sender, group, channel, frame);
                return;
            }
            if (assembling.size() >= 24) return;
            long senderAssemblies = 0;
            for (InVoice current : assembling.values()) if (sender.equals(current.sender)) senderAssemblies++;
            if (senderAssemblies >= 4) return;
            input = new InVoice(radio, sender, group, channel, new Voice.Assembly(frame, now));
            assembling.put(id, input);
        }
        if (sameRadio(input.radio, radio) == null || input.group != group || input.channel != channel) return;
        input.radio = radio;
        if (radio.packetHops >= 0) input.hops = Math.max(input.hops, radio.packetHops);
        if (radio.packetRssi != null) input.rssi = radio.packetRssi;
        if (radio.packetSnr != null) input.snr = radio.packetSnr;
        if (!radio.packetRoute.isEmpty()) input.route = radio.packetRoute;
        if (input.assembly.accept(frame, now)) {
            assembling.remove(id);
            finishVoice(id, input, true, now);
            return;
        }
        Voice.Assembly assembly = input.assembly;
        // Midway report on long transfers: the gaps so far, so the sender resends them right after the last fragment.
        if (!group && !assembly.progressSent && assembly.shards.length > 12 && assembly.have * 2 >= assembly.shards.length) {
            assembly.progressSent = true;
            Voice.Frame gaps = assembly.gaps();
            if (gaps != null) queueVoiceFeedback(radio, sender, false, channel, "progress:" + id, gaps,
                    System.currentTimeMillis() + 600 + RANDOM.nextInt(900));
        }
        if (image) imageArriving(id, input);
        else voiceArriving(id, input, frame.codec);
    }

    /** A voice message still arriving: a row with the count of fragments and the time left, replaced when it completes. */
    private void voiceArriving(String id, InVoice input, int codec) {
        Voice.Assembly assembly = input.assembly;
        if (assembly.shards.length < 4) return;
        long left = (long) (assembly.shards.length - assembly.have) * input.radio.pacingMs() / 1000;
        String state = "Recebendo voz • " + assembly.have + "/" + assembly.shards.length + (left > 0 ? " • faltam cerca de " + left + " s" : ""); // chave interna
        if (!input.preview) {
            input.preview = true;
            String label = codec == Codec2Clip.CODEC ? "Mensagem de voz Codec2" : codec == LyraClip.CODEC ? "Mensagem de voz Lyra" // protocolo
                    : codec == MimiClip.CODEC ? "Mensagem de voz Mimi" // protocolo
                    : codec == AudioDecClip.CODEC ? "Mensagem de voz AudioDec" : "Mensagem de voz"; // protocolo
            store.putIncoming(new Store.Chat(id, input.radio.network, input.group ? BROADCAST : input.sender, input.channel,
                    input.sender, label, null, false, System.currentTimeMillis(), state, "", null, input.hops, 0)
                    .received(input.rssi, input.snr, input.route));
        } else store.status(id, state);
        update();
    }

    private boolean voiceFeedback(RadioSession radio, boolean group, int channel, String sender) {
        Group policy = group ? group(radio.network, channel) : null;
        return !group || (policy != null && policy.confirm && policy.members.contains(sender));
    }

    private void acknowledgeVoice(RadioSession radio, String sender, boolean group, int channel, Voice.Frame frame) {
        long now = System.currentTimeMillis();
        String ackId = voiceKey(radio.network, sender, frame.id);
        if (!voiceFeedback(radio, group, channel, sender) || !allowedReceipt(ackId, now)) return;
        queueVoiceFeedback(radio, sender, group, channel, "voiceack:" + ackId + ":" + now,
                Voice.receipt(frame), now + 1200 + RANDOM.nextInt(group ? 3500 : 1000));
        // A lost confirmation used to cost the sender a 22-55 s wait: a second copy follows a few seconds later.
        if (!group) queueVoiceFeedback(radio, sender, false, channel, "voiceack2:" + ackId + ":" + now,
                Voice.receipt(frame), now + 4500 + RANDOM.nextInt(2500));
    }

    private void queueVoiceFeedback(RadioSession radio, String sender, boolean group, int channel,
                                    String id, Voice.Frame frame, long at) {
        byte[] data = frame.encode();
        if (group) queueInternal(radio, sender, channel, id, UNITY, Reliable.groupVoiceFeedback(data).encode(), at);
        else queueInternal(radio, sender, channel, id, VOICE, data, at);
    }

    /** A picture still arriving: its blurred preview (first fragment) is shown with the count of fragments. */
    private void imageArriving(String id, InVoice input) {
        Voice.Assembly assembly = input.assembly;
        long left = (long) (assembly.shards.length - assembly.have) * input.radio.pacingMs() / 1000;
        String state = "Imagem chegando • " + assembly.have + "/" + assembly.shards.length + " fragmentos" + (left > 0 ? " • faltam cerca de " + left + " s" : ""); // chave interna
        if (!input.preview) {
            byte[] preview = ImageClip.partial(assembly.shards[0]);
            if (preview == null) return;
            input.preview = true;
            store.putIncoming(new Store.Chat(id, input.radio.network, input.group ? BROADCAST : input.sender, input.channel,
                    input.sender, IMAGE_LABEL, preview, false, System.currentTimeMillis(), state, "", null, input.hops, 0)
                    .received(input.rssi, input.snr, input.route));
        } else {
            Store.Chat shown = store.chat(id);
            if (shown == null || shown.audio == null) return;
            store.updateVoice(id, shown.audio, state, input.hops);
        }
        update();
    }

    private void finishVoice(String id, InVoice input, boolean complete, long elapsed) {
        Voice.Assembly assembly = input.assembly;
        byte[] audio;
        if (!complete && assembly.first.codec != ImageClip.CODEC && input.preview) {
            store.status(id, "Voz incompleta • " + assembly.have + "/" + assembly.shards.length + " fragmentos"); // chave interna
            update();
        }
        if (assembly.first.codec == ImageClip.CODEC) {
            if (!complete) {
                Store.Chat shown = input.preview ? store.chat(id) : null;
                if (shown != null && shown.audio != null) {
                    store.updateVoice(id, shown.audio, "Imagem incompleta • " + assembly.have + "/" + assembly.shards.length + " fragmentos", input.hops); // chave interna
                    update();
                }
                return;
            }
            audio = ImageClip.fromWire(assembly.body());
            try { ImageClip.decode(audio); } catch (IOException invalid) { return; }
        } else if (assembly.first.codec == AudioDecClip.CODEC) {
            if (!complete) return;
            audio = AudioDecClip.fromWire(assembly.body(), assembly.first.bitrate);
            try { AudioDecClip.decode(audio); } catch (IOException invalid) { return; }
        } else if (assembly.first.codec == Codec2Clip.CODEC) {
            if (!complete) return;
            audio = Codec2Clip.fromWire(assembly.body());
            try { Codec2Clip.decode(audio); } catch (IOException invalid) { return; }
        } else if (assembly.first.codec == LyraClip.CODEC) {
            if (!complete) return;
            audio = LyraClip.fromWire(assembly.body());
            try { LyraClip.decode(audio); } catch (IOException invalid) { return; }
        } else if (assembly.first.codec == MimiClip.CODEC) {
            if (!complete) return;
            audio = MimiClip.fromWire(assembly.body());
            try { MimiClip.decode(audio); } catch (IOException invalid) { return; }
        } else {
            audio = assembly.amr();
            if (audio.length <= Voice.AMR.length || (!complete && !prefs.getBoolean("voice-partial", true))) return;
        }
        String state = ImageClip.matches(audio) ? "Imagem recebida" : complete ? "Voz recebida" : "Voz parcial • " + assembly.have + "/" + assembly.shards.length + " fragmentos"; // chave interna
        boolean saved = store.putIncoming(new Store.Chat(id, input.radio.network, input.group ? BROADCAST : input.sender, input.channel,
                input.sender, voiceLabel(audio), audio, false, System.currentTimeMillis(), state, "", null, input.hops, 0)
                .received(input.rssi, input.snr, input.route));
        if (!complete && !saved && !store.isHidden(id)) store.updateVoice(id, audio, state, input.hops);
        if (complete && (saved || !store.isHidden(id))) {
            if (!saved) store.updateVoice(id, audio, state, input.hops);
            input.preview = false;
            completed.put(id, elapsed + VOICE_KEEP);
            while (completed.size() > 160) completed.remove(completed.keySet().iterator().next());
            acknowledgeVoice(input.radio, input.sender, input.group, input.channel, assembly.first);
        }
        update();
    }

    private ArrayDeque<VoiceTx> voiceQueue(Wire.Network network) {
        return voiceQueues.computeIfAbsent(network, unused -> new ArrayDeque<>());
    }

    private void schedule() {
        long elapsed = SystemClock.elapsedRealtime();
        long now = System.currentTimeMillis();
        gatewayTick(now);
        for (Wire.Network network : Wire.Network.values()) {
            RadioSession radio = session(network);
            if (radio == null || radio.busy() || elapsed < nextSend.getOrDefault(network, 0L)) continue;
            boolean used = false;
            for (Store.Job job : store.due(network, radio.self)) {
                if (inFlight.containsKey(jobKey(job))) continue;
                if (job.tries >= job.maxTries) {
                    if (openFallback(radio, job)) { update(); continue; }
                    store.failure(job);
                    openFailed(job);
                    update();
                    continue;
                }
                startJob(radio, job, now, elapsed);
                used = true;
                break;
            }
            if (!used) tickVoice(network, elapsed);
        }
        Iterator<Map.Entry<String, InVoice>> frames = assembling.entrySet().iterator();
        while (frames.hasNext()) {
            Map.Entry<String, InVoice> entry = frames.next();
            InVoice input = entry.getValue();
            RadioSession current = session(input.radio.network);
            if (current != null && sameRadio(input.radio, current) != null) input.radio = current;
            Voice.Assembly assembly = input.assembly;
            long gap = Math.max(prefs.getInt("voice-timeout", 30) * 1000L, input.radio.pacingMs() * 5L);
            long idle = elapsed - assembly.last;
            // Once the sender has finished (last fragment or a probe heard), the missing ones are asked for in seconds.
            long ask = assembly.endSeen ? Math.max(2500L, input.radio.pacingMs() * 2L) : gap;
            if (voiceFeedback(input.radio, input.group, input.channel, input.sender) && assembly.requests < 3
                    && idle >= ask && elapsed - assembly.lastRequest >= gap && input.radio.ready) {
                assembly.lastRequest = elapsed;
                assembly.requests++;
                queueVoiceFeedback(input.radio, input.sender, input.group, input.channel, "nack:" + entry.getKey() + ":" + assembly.requests,
                        assembly.nack(), now + RANDOM.nextInt(input.group ? 4500 : 1500));
            }
            if (idle >= gap * 4 || elapsed - assembly.created > 20 * 60_000L) {
                frames.remove();
                finishVoice(entry.getKey(), input, false, elapsed);
            }
        }
        nativeAcks.values().removeIf(ack -> ack.expiry < elapsed);
        Iterator<Map.Entry<String, SentVoice>> awaiting = sentVoice.entrySet().iterator();
        while (awaiting.hasNext()) {
            Map.Entry<String, SentVoice> entry = awaiting.next();
            SentVoice clip = entry.getValue();
            RadioSession fresh = session(clip.radio.network);
            if (fresh != null && sameRadio(clip.radio, fresh) != null) clip.radio = fresh;
            if (clip.deadline > 0 && elapsed >= clip.deadline && clip.radio.ready && !sendingInQueue(entry.getKey(), clip.radio.network)) {
                if (clip.probes < 2 && voiceQueue(clip.radio.network).size() < 8) {
                    Voice.Frame lastData = clip.frames.get(clip.frames.get(0).total - 1);
                    voiceQueue(clip.radio.network).add(new VoiceTx(clip.radio, clip.peer, clip.channel,
                            java.util.Collections.singletonList(lastData), entry.getKey(), true));
                    clip.probes++;
                    clip.deadline = elapsed + voiceWait(clip.radio);
                } else if (clip.probes >= 2) {
                    if (relayVoice(clip)) {
                        clip.held = true;
                        clip.heldAt = elapsed;
                        store.status(entry.getKey(), (kind(clip.frames).equals("da imagem") ? "Imagem guardada" : "Áudio guardado") + " • reenvia quando o contato voltar"); // chave interna
                    } else store.status(entry.getKey(), "Tentativas encerradas • " + (kind(clip.frames).equals("da imagem") ? "imagem" : "áudio") + " sem confirmação"); // chave interna
                    clip.deadline = 0;
                    update();
                }
            }
            if (clip.held && clip.heldAt + VOICE_HOLD < elapsed) {
                clip.held = false;
                store.status(entry.getKey(), "Tentativas encerradas • o contato não voltou"); // chave interna
                update();
            }
            if (clip.deadline == 0 && !clip.held && clip.created + VOICE_KEEP < elapsed && !sendingInQueue(entry.getKey(), clip.radio.network)) awaiting.remove();
        }
        voiceAcknowledgedAt.values().removeIf(sentAt -> sentAt + 120_000L < now);
        completed.values().removeIf(expiry -> expiry < elapsed);
        recoveryRequests.values().removeIf(expiry -> expiry < now);
        handler.postDelayed(tick, 250);
    }

    private void startJob(RadioSession radio, Store.Job job, long now, long elapsed) {
        // Policy: a message for a network leaves only through that network's radio. Never cross here.
        if (radio.network != job.net) {
            android.util.Log.e("MeshUnity", "Envio recusado: job " + job.net + " no rádio " + radio.network); // chave interna
            store.failure(job);
            update();
            return;
        }
        // The app's own traffic and the retries wait while the hour's share of time on air is used up.
        AirtimeBudget.Kind kind = kindOf(job);
        if (kind.automatic() && !airtimeAllows(radio, kind, radio.airtimeMs(job.payload.length))) {
            store.defer(job, now + AIRTIME_WAIT);
            if (kind == AirtimeBudget.Kind.RESEND && store.chat(job.id) != null && store.receipts(job.id, true).isEmpty()) {
                store.status(job.id, "Canal ocupado • nova tentativa em breve"); // chave interna
            }
            return;
        }
        String pending = jobKey(job);
        inFlight.put(pending, job);
        nextSend.put(job.net, elapsed + radio.pacingMs());
        store.retry(job, now + job.period);
        int channel = job.channel >= ManagedGroups.FIRST_CHANNEL ? 0 : job.channel;
        // MeshCore private text: every attempt is the same message (its timestamp), counted in the attempt byte; the
        // last one first drops the learned route, so it floods instead of following a route that may be broken.
        int mcTime = 0, mcAttempt = 0;
        if (job.net == Wire.Network.MESHCORE && !BROADCAST.equals(job.peer) && (job.port == TEXT || job.port == UNITY)) {
            Store.Chat chat = store.chat(job.id);
            if (chat != null) mcTime = (int) (chat.time / 1000);
            mcAttempt = job.tries;
            if (job.maxTries > 1 && job.tries == job.maxTries - 1) {
                String hex = store.publicKey(job.net, job.peer);
                if (hex.length() == 64) radio.resetPath(Wire.fromHex(hex), ok -> { });
            }
        }
        radio.as(kind).send(job.peer, channel, job.port, job.payload, job.mode == Store.NATIVE || job.mode == Store.APPLICATION, mcTime, mcAttempt, (ok, token, suggestion) -> {
            inFlight.remove(pending);
            if (ok) store.markDelivery(job.id, 1, -1);
            if (ok && job.mode == Store.TRACKED_GROUP) {
                if (store.allConfirmed(job.id)) store.success(job, "Entregue aos membros cadastrados"); // chave interna
                else store.status(job.id, "Enviada • aguardando confirmações do grupo"); // chave interna
            } else if (ok && job.mode == Store.MANAGED_CONFIRM) {
                if (store.chat(job.id) != null && store.chat(job.id).delivery < 2) store.status(job.id, "Enviada • aguardando confirmação do grupo"); // chave interna
            } else if (ok && job.mode == Store.SEND_ONCE) {
                int[] count = store.receiptCount(job.id);
                store.success(job, count[1] == 0 ? "Aceita pelo rádio" : "Recebida por " + count[0] + " de " + count[1]); // chave interna
                if (job.port == TEXT_RECEIPT && token != 0) textReceipts.put(key(job.net, "*:" + token), job.id);
            } else if (ok && job.port == OPEN) {
                if (store.receipts(job.id, true).isEmpty()) store.status(job.id, "Enviada pelo canal Mesh Unity • aguardando app"); // chave interna
            } else if (ok && token != 0) {
                long firmwareDue = now + suggestion + 1500;
                if (firmwareDue > now + job.period) store.defer(job, firmwareDue);
                nativeAcks.put(key(job.net, radio.self + ":" + token),
                        new NativeAck(job, SystemClock.elapsedRealtime() + Math.max(job.period, suggestion + 5000)));
                if (job.port == TEXT_RECEIPT) textReceipts.put(key(job.net, job.peer + ":" + token), job.id);
                if (store.receipts(job.id, true).isEmpty()) store.status(job.id, "Aceita pelo rádio • aguardando confirmação"); // chave interna
            } else if (job.mode == Store.SEND_ONCE) {
                store.failure(job);
            } else if (store.receipts(job.id, true).isEmpty()) {
                store.status(job.id, "Nova tentativa programada"); // chave interna
            }
            update();
        });
        // Meshtastic reactions point at the packet id: every id that carried the message is kept.
        if (radio.network == Wire.Network.MESHTASTIC) store.addPacket(job.id, radio.lastPacketId);
    }

    private boolean sendingInQueue(String id, Wire.Network network) {
        ArrayDeque<VoiceTx> queue = voiceQueues.get(network);
        return queue != null && queue.stream().anyMatch(tx -> id.equals(tx.chatId));
    }

    /** The first probe goes out soon after the last fragment; the next ones keep the long wait. */
    private long voiceWait(RadioSession radio, boolean first, boolean group) {
        if (!first) return voiceWait(radio);
        return group ? Math.max(16_000L, radio.pacingMs() * 6L) : Math.max(10_000L, radio.pacingMs() * 4L);
    }

    private long voiceWait(RadioSession radio) {
        return Math.max(22_000L, Math.max(radio.pacingMs() * 18L, prefs.getInt("voice-timeout", 30) * 1100L));
    }

    private void tickVoice(Wire.Network network, long elapsed) {
        ArrayDeque<VoiceTx> queue = voiceQueues.get(network);
        if (queue == null) return;
        VoiceTx tx = queue.peek();
        if (tx == null) return;
        // The radio's Bluetooth link came back as a new session: the queue follows it. A fragment handed to the old
        // session may never get its answer, so it is sent again through the new one.
        RadioSession fresh = session(network);
        if (fresh != null && fresh != tx.radio && sameRadio(tx.radio, fresh) != null) {
            tx.radio = fresh;
            tx.inFlight = false;
        }
        if (tx.inFlight || tx.radio.busy()) return;
        Voice.Frame frame = tx.frames.get(tx.index);
        byte[] encoded = frame.encode();
        // A repair (missing fragments, last-fragment probe) is dropped when the hour's share of time on air is used up.
        if (tx.repair && tx.index == 0 && !airtimeAllows(tx.radio, AirtimeBudget.Kind.RESEND,
                tx.radio.airtimeMs(encoded.length) * tx.frames.size())) {
            queue.remove();
            update();
            return;
        }
        tx.inFlight = true;
        RadioSession via = tx.radio;
        nextSend.put(network, elapsed + tx.radio.pacingMs());
        tx.radio.as(tx.repair ? AirtimeBudget.Kind.RESEND : AirtimeBudget.Kind.USER)
                .send(tx.peer, tx.channel, VOICE, encoded, network == Wire.Network.MESHTASTIC, (ok, token, delay) -> {
            if (tx.radio != via) return;
            tx.inFlight = false;
            if (queue.peek() != tx) return;
            if (ok || ++tx.failures >= 3) {
                if (!ok && frame.type == Voice.DATA) tx.dropped++;
                tx.failures = 0;
                tx.index++;
            }
            if (tx.index == tx.frames.size()) {
                queue.remove();
                SentVoice sent = sentVoice.get(tx.chatId);
                if (sent != null && !store.allConfirmed(tx.chatId)) {
                    boolean tracked = !BROADCAST.equals(tx.peer) || !store.receipts(tx.chatId, false).isEmpty();
                    if (tx.dropped == 0 && !tx.repair) store.markDelivery(tx.chatId, 1, -1);
                    sent.deadline = tracked ? SystemClock.elapsedRealtime() + voiceWait(tx.radio, sent.probes == 0, BROADCAST.equals(tx.peer)) : 0;
                    String state = tracked ? "Enviada • aguardando confirmação " + kind(tx.frames) : "Fragmentos aceitos pelo rádio"; // chave interna
                    if (tx.dropped > 0) state = tracked ? "Envio parcial • aguardando confirmação " + kind(tx.frames) : "Envio de voz incompleto"; // chave interna
                    if (!tx.repair || tracked) store.status(tx.chatId, state);
                }
            } else if (tx.chatId != null && !tx.repair) {
                store.status(tx.chatId, (kind(tx.frames).equals("da imagem") ? "Enviando imagem • " : "Enviando voz • ") + tx.index + "/" + tx.frames.size()); // chave interna
            }
            update();
        });
    }

    Group group(Wire.Network network, int channel) {
        String base = network.name() + ":group:" + channel + ":";
        String code = prefs.getString(base + "code", "").trim();
        if (code.isEmpty()) return null;
        String secret = prefs.getString(base + "secret", "");
        String list = prefs.getString(base + "members", "");
        Set<String> members = new LinkedHashSet<>(Arrays.asList(list.split(",")));
        members.remove("");
        return new Group(channel, code, secret, members, prefs.getBoolean(base + "relay", false),
                prefs.getBoolean(base + "confirm", true), prefs.getBoolean(base + "auto", false));
    }

    private List<Group> groups(Wire.Network network) {
        String prefix = network.name() + ":group:";
        List<Group> configured = new ArrayList<>();
        for (String entry : prefs.getAll().keySet()) {
            if (!entry.startsWith(prefix) || !entry.endsWith(":code")) continue;
            int channel = Integer.parseInt(entry.substring(prefix.length(), entry.length() - 5));
            Group policy = group(network, channel);
            if (policy != null) configured.add(policy);
        }
        return configured;
    }

    List<String> contactGroups(Wire.Network network, String id) {
        ArrayList<String> memberships = new ArrayList<>();
        for (Group group : groups(network)) {
            if (group.members.contains(id)) memberships.add(getString(R.string.svc_group_code_channel, group.code, group.channel));
        }
        for (ManagedGroups.Group group : managed.list(network)) {
            if (group.state == ManagedGroups.ACTIVE && managed.role(group, id) >= 0) memberships.add(group.name);
        }
        return memberships;
    }

    private Group findGroup(Wire.Network network, String groupKey) {
        for (Group policy : groups(network)) if (policy.key.equals(groupKey)) return policy;
        return null;
    }

    private void syncGroups(RadioSession radio) {
        if (radio != sessions.get(radio.network) || !radio.ready) return;
        long delay = 0;
        for (Group policy : groups(radio.network)) {
            if (!policy.auto) continue;
            List<String> candidates = new ArrayList<>(policy.members);
            candidates.remove(radio.self);
            java.util.Collections.shuffle(candidates);
            for (String candidate : candidates.subList(0, Math.min(candidates.size(), 3))) {
                handler.postDelayed(() -> {
                    if (radio != sessions.get(radio.network) || !radio.ready) return;
                    Group current = group(radio.network, policy.channel);
                    if (current != null && current.auto && current.key.equals(policy.key) && current.members.contains(candidate)) {
                        requestHistory(radio.network, policy.channel, candidate);
                    }
                }, delay);
                delay += 25000;
            }
        }
    }

    private static String key(Wire.Network network, String id) { return network.name() + ":" + id; }
    private static String jobKey(Store.Job job) { return key(job.net, job.id + ":" + job.peer); }
    private static String voiceKey(Wire.Network network, String sender, int id) {
        return key(network, "voice:" + sender + ":" + Integer.toUnsignedString(id));
    }

    static final class Group {
        final int channel;
        final String code, key, secret;
        final Set<String> members;
        final boolean relay, confirm, auto;

        Group(int channel, String code, String secret, Set<String> members, boolean relay, boolean confirm, boolean auto) {
            this.channel = channel; this.code = code; this.secret = secret;
            this.key = Wire.hex(Reliable.groupCode(code), 0, 4);
            this.members = members; this.relay = relay; this.confirm = confirm; this.auto = auto;
        }

        boolean closed() { return !secret.isEmpty(); }
    }

    private static final class NativeAck {
        final Store.Job job;
        final long expiry;

        NativeAck(Store.Job job, long expiry) { this.job = job; this.expiry = expiry; }
    }

    private static final class VoiceTx {
        RadioSession radio;
        final String peer, chatId;
        final int channel;
        final List<Voice.Frame> frames;
        int index, failures, dropped;
        boolean inFlight;
        final boolean repair;

        VoiceTx(RadioSession radio, String peer, int channel, List<Voice.Frame> frames, String chatId) {
            this(radio, peer, channel, frames, chatId, false);
        }

        VoiceTx(RadioSession radio, String peer, int channel, List<Voice.Frame> frames, String chatId, boolean repair) {
            this.radio = radio; this.peer = peer; this.channel = channel; this.frames = frames; this.chatId = chatId; this.repair = repair;
        }
    }

    private static final class SentVoice {
        RadioSession radio;
        final String peer;
        final int channel;
        final List<Voice.Frame> frames;
        final long created;
        int retransmits, probes, relays, asked;
        long deadline, heldAt;
        boolean held;

        SentVoice(RadioSession radio, String peer, int channel, List<Voice.Frame> frames, long created) {
            this.radio = radio; this.peer = peer; this.channel = channel; this.frames = frames; this.created = created;
        }
    }

    private static final class InVoice {
        RadioSession radio;
        final String sender;
        final boolean group;
        final int channel;
        final Voice.Assembly assembly;
        int hops = -1;
        Integer rssi;
        Float snr;
        String route = "";
        boolean preview;

        InVoice(RadioSession radio, String sender, boolean group, int channel, Voice.Assembly assembly) {
            this.radio = radio; this.sender = sender; this.group = group; this.channel = channel; this.assembly = assembly;
        }
    }
}
