// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.JsonWriter;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.ProgressBar;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.nio.file.Files;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.meshunity.app.RadioPackets.BROADCAST;

public final class MainActivity extends Activity implements FitDialog.Palette {
    private int BG = 0xff0d1420, PANEL = 0xff151f2e, RAISED = 0xff1d2c40, LINE = 0xff2b3d54;
    private int TEXT = 0xffedf4fb, ACCENT = 0xff7ee7e1, DIM = 0xffa6b8cf, BLUE = 0xffa5c8ff;
    private int ON_ACCENT = 0xff092527, OUTGOING = 0xff1d3a5f, RECORDING = 0xffffa5a9;
    private int MESHTASTIC_GREEN = 0xff67ea94, MESHCORE_BLUE = 0xff7cb7ff;
    private boolean discoveredOpen;
    /** "Híbrido": Conversas and Contatos list both protocols together; an opened conversation still has one network. */
    private boolean hybrid;
    /** The user chose to write to the queue while the conversation's radio is disconnected. */
    private boolean queueAnyway;
    /** Above the composer: radio disconnected; and the MeshCore notes on contacts that are not mutual. */
    private LinearLayout offlineBar, openBanner;
    /** Unread counts per network, for the hybrid list. */
    private final Map<Wire.Network, Map<String, Integer>> hybridUnread = new java.util.EnumMap<>(Wire.Network.class);
    private LinearLayout contactRows;
    private String contactSignature = "", contactSearch = "";
    /** Who runs Mesh Unity and who was invited, per "NET:id" (see {@link Store#platforms()}), re-read every 2 s. */
    private java.util.Map<String, long[]> platforms = new java.util.HashMap<>();
    private long platformsRead = -10_000L;
    private LinearLayout platformBanner;
    private static final int BLE_PERMISSION = 21, MIC_PERMISSION = 22, COT_FILE = 24;
    private static final int CONTACT_IMAGE = 25, CONTACT_CAMERA = 26, EXPORT_CONTACTS = 27, EXPORT_CHAT = 28;
    private static final int IMPORT_CONTACTS = 30, IMPORT_CHAT = 31;
    private static final int SAVE_PRIVATE_KEY = 32, MAP_LOCATION_PERMISSION = 33, NOTIFICATION_PERMISSION = 34;
    private static final int LYRA_FILE = 35, MIMI_FILE = 46, KEY_FILE = 47, GPS_PERMISSION = 36, SAVE_MESSAGE = 37, SHARE_LOCATION_PERMISSION = 38;
    private final Set<String> selectedMessages = new java.util.LinkedHashSet<>();
    private final Map<String, Store.Chat> visibleChats = new java.util.LinkedHashMap<>();
    private boolean selectingMessages;
    private LinearLayout selectionBar, chatEditor;
    private TextView selectionCount;
    private Store.Chat savingMessage;
    private final java.util.concurrent.ExecutorService tasks = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final String USB_PERMISSION = "org.meshunity.app.USB_PERMISSION";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable redraw = this::refresh;
    private MeshService mesh;
    private SharedPreferences prefs;
    private boolean bound, started, threadOpen, groupThreads, chatAutoScroll = true;
    private Store.Chat replying;
    private TextView radioTelemetry, peerStatus, peerSignal, replyText;
    private Runnable refreshContactProfile;
    private ProgressBar radioActivity;
    /** With both radios connected the header shows one card per radio (logo, charge, voltage, own activity bar). */
    private LinearLayout radioCards;
    private final TextView[] cardText = new TextView[Wire.Network.values().length];
    private final ProgressBar[] cardBar = new ProgressBar[Wire.Network.values().length];
    private final boolean[] cardShown = new boolean[Wire.Network.values().length];
    private float tabTouchX, tabTouchY;
    private LinearLayout threadRows, replyBar;
    private String threadSignature = "", threadSearch = "";
    private final Runnable presenceClock = this::tickPresence;
    private int page, channel;
    private String peer = BROADCAST, chatSignature = "";
    private Wire.Network network = Wire.Network.MESHTASTIC, usbNetwork, permissionNetwork;
    private UsbDevice expectedUsb;
    private int usbBaud = 115200;
    private LinearLayout root, body, nav, chatItems;
    private TextView subtitle, chatHeading, mapStatus;
    private ImageButton composeButton, emojiButton, locationButton, imageButton;
    /** Other people's reactions to the messages on screen: message id to {author, emoji}. */
    private Map<String, List<String[]>> chatReactions = Collections.emptyMap();
    /** Own channel messages the bridge carried to the other network: message id to the radio that did it ("" this phone). */
    private Map<String, String> chatBridged = Collections.emptyMap();
    private LocationListener shareLocationListener;
    private double[] phoneFix;
    private long phoneFixChecked = -60_000;
    private EditText composer;
    private ScrollView chatScroll;
    private MeshMap map;
    private LinearLayout mapPanel, mapZoom, routeCard;
    private FrameLayout mapSurface;
    private String mapSelected = "", mapPanelSignature = "", routeTitle = "", routeDetail = "", routeWarnings = "";
    private List<MeshMap.RoutePoint> activeRoute;
    private boolean lightTheme;
    private LocationListener mapLocationListener;
    private List<Store.Node> nodes = Collections.emptyList();
    private Store.Node cotNode;
    // Voice recorder: capture → preview (play, seek, continue, delete) → encode with the chosen codec → send.
    private VoiceCapture capture;
    private short[] draftPcm;
    private int draftRate;
    private Wire.Network draftNetwork;
    private String draftPeer;
    private int draftChannel;
    private VoiceCodec draftCodec;
    private boolean holdingMic, lockedRecording, micPermissionAsked;
    private long micDownAt, captureLimit;
    private int composeIcon;
    private LinearLayout editorRow, recordingRow, previewPanel, codecMenu;
    private TextView recordingTimer, previewTime, previewInfo;
    private VoiceWave previewSeek;
    private ImageButton previewPlay;
    private MediaPlayer previewPlayer;
    private File previewFile;
    private final Runnable recordingTick = this::tickRecording;
    private final Runnable previewTick = this::tickPreview;
    private LyraModel lyra;
    private MimiModel mimi;
    private final Map<String, byte[]> mimiPlayed = new java.util.LinkedHashMap<String, byte[]>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) { return size() > 4; }
    };
    private UpscaleModel upscaler;
    private Button upscaleButton;
    private final java.util.concurrent.ExecutorService upscaling = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.Set<String> upscalePending = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private boolean importingModel;
    private int playRequest;
    private File playing;
    private MediaPlayer player;
    // Voice bubble being played, the views of each voice bubble on screen, and clip lengths already read.
    private String playingId;
    private boolean playerReady;
    private float pendingSeek;
    private final java.util.HashMap<String, VoiceRow> voiceViews = new java.util.HashMap<>();
    private final java.util.HashMap<String, Object[]> voiceClips = new java.util.HashMap<>();
    private final Runnable voiceTick = this::tickVoicePlayback;
    private final Runnable mapLocationTimeout = () -> {
        stopMapLocation();
        mapMessage(getString(R.string.map_location_unavailable_now));
    };
    private BluetoothLeScanner activeScanner;
    private ScanCallback activeScan;
    private String lastDevices, pendingGroupLink;
    private byte[] pendingPrivateKey;

    /** Screens in the language picked in Ajustes › Aplicativo (or the phone's), see {@link Lang}. */
    @Override protected void attachBaseContext(Context base) { Text.reset(); super.attachBaseContext(Lang.wrap(base)); }

    @Override public void onCreate(Bundle state) {
        prefs = getSharedPreferences("mesh-unity", MODE_PRIVATE);
        MeshService.migrateEnergy(prefs);
        hybrid = prefs.getBoolean("hybrid-view", false);
        new File(getFilesDir(), "audiodec.zip").delete(); // AudioDec was removed in 0.4.0-etapa7.60
        lyra = new LyraModel(new File(getFilesDir(), "lyra.zip"));
        mimi = new MimiModel(new File(getFilesDir(), "mimi"));
        upscaler = new UpscaleModel(new File(getFilesDir(), "upscale.tflite"));
        String theme = prefs.getString("theme", "dark");
        boolean light = theme.equals("light") || (theme.equals("system")
                && (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                != android.content.res.Configuration.UI_MODE_NIGHT_YES);
        lightTheme = light;
        if (light) {
            setTheme(R.style.AppThemeLight);
            // Light theme after MeshApp: white panels on a cool grey page, blue accent, light-blue own bubbles.
            BG = 0xfff3f5f9; PANEL = 0xffffffff; RAISED = 0xffedf1f7; LINE = 0xffdbe2ec;
            TEXT = 0xff17202c; ACCENT = 0xff2b7de9; DIM = 0xff5b6879; BLUE = 0xff2b7de9;
            ON_ACCENT = 0xffffffff; OUTGOING = 0xffdcebff; RECORDING = 0xffc62f45;
            MESHTASTIC_GREEN = 0xff1f9a52; MESHCORE_BLUE = 0xff2563c9;
        }
        appPalette = currentPalette();
        super.onCreate(state);
        pendingPrivateKey = (byte[]) getLastNonConfigurationInstance();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (state != null) {
            page = state.getInt("page");
            channel = state.getInt("channel");
            peer = state.getString("peer", BROADCAST);
            network = Wire.Network.valueOf(state.getString("network", Wire.Network.MESHTASTIC.name()));
            threadOpen = state.getBoolean("thread");
            groupThreads = state.getBoolean("groups");
        }
        root = column();
        root.setBackgroundColor(BG);
        LinearLayout header = row();
        header.setPadding(dp(17), dp(12), dp(17), dp(13));
        ImageView emblem = new ImageView(this);
        emblem.setImageResource(R.drawable.ic_mesh_emblem);
        emblem.setPadding(dp(2), dp(2), dp(2), dp(2));
        emblem.setBackground(shape(PANEL, LINE, 14));
        emblem.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(emblem, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout heading = column();
        heading.setPadding(dp(12), 0, 0, 0);
        heading.addView(label("Mesh Unity", 25, TEXT, true));
        subtitle = label(getString(R.string.setup_loading_connections), 13, DIM, false);
        heading.addView(subtitle);
        radioTelemetry = label("", 11, DIM, false);
        heading.addView(radioTelemetry);
        radioActivity = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        radioActivity.setProgressTintList(ColorStateList.valueOf(ACCENT));
        radioActivity.setMax(100);
        radioActivity.setContentDescription(getString(R.string.setup_radio_activity));
        heading.addView(radioActivity, new LinearLayout.LayoutParams(-1, dp(3)));
        radioTelemetry.setVisibility(View.GONE);
        radioActivity.setVisibility(View.GONE);
        radioCards = row();
        radioCards.setVisibility(View.GONE);
        for (Wire.Network net : Wire.Network.values()) {
            int i = net.ordinal();
            LinearLayout card = column();
            card.setPadding(dp(7), dp(4), dp(7), dp(6));
            card.setBackground(shape(RAISED, RAISED, 10));
            TextView text = label("", 11, DIM, false);
            text.setSingleLine(true);
            android.graphics.drawable.Drawable logo = getDrawable(networkLogo(net)).mutate();
            logo.setTint(networkColor(net));
            logo.setBounds(0, 0, dp(12), dp(12));
            text.setCompoundDrawablesRelative(logo, null, null, null);
            text.setCompoundDrawablePadding(dp(5));
            text.setGravity(Gravity.CENTER_VERTICAL);
            shrinkToFit(text, 8);
            card.addView(text, new LinearLayout.LayoutParams(-1, -2));
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setMax(100);
            bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams barSize = new LinearLayout.LayoutParams(-1, dp(3));
            barSize.setMargins(0, dp(4), 0, 0);
            card.addView(bar, barSize);
            LinearLayout.LayoutParams cardSize = new LinearLayout.LayoutParams(0, -2, 1);
            cardSize.setMargins(i == 0 ? 0 : dp(6), dp(5), 0, 0);
            radioCards.addView(card, cardSize);
            cardText[i] = text;
            cardBar[i] = bar;
        }
        heading.addView(radioCards, new LinearLayout.LayoutParams(-1, -2));
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);
        addDivider(root, 17, 1, 12);
        appHeader = header;
        appHeaderDivider = root.getChildAt(root.getChildCount() - 1);
        body = column();
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        nav = row();
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(dp(8), dp(5), dp(8), dp(7));
        nav.setBackgroundColor(PANEL);
        root.addView(nav);
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(this::watchKeyboard);
        drawPage();
        if (state != null && page == 0 && threadOpen) composer.setText(state.getString("draft", ""));
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usbReceiver, new IntentFilter(USB_PERMISSION), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(usbReceiver, new IntentFilter(USB_PERMISSION));
        readGroupLink(getIntent());
        bound = bindService(new Intent(this, MeshService.class), connection, BIND_AUTO_CREATE);
        if (state == null) askStartupPermissions(false);
    }

    /** Opens the conversation named by a message notification. */
    private void openFromNotification(Intent intent) {
        String net = intent == null ? null : intent.getStringExtra(MessageNotifier.EXTRA_NET);
        if (net == null) return;
        String target = intent.getStringExtra(MessageNotifier.EXTRA_PEER);
        int ch = intent.getIntExtra(MessageNotifier.EXTRA_CHANNEL, 0);
        String act = intent.getStringExtra(MeshService.EXTRA_ACTION);
        intent.removeExtra(MessageNotifier.EXTRA_NET);
        intent.removeExtra(MeshService.EXTRA_ACTION);
        try { network = Wire.Network.valueOf(net); } catch (IllegalArgumentException unknown) { return; }
        if (target == null) return;
        choose(target, BROADCAST.equals(target) ? ch : 0);
        // Buttons of the MeshCore notifications ("salvar no rádio?", "precisa salvar você").
        if (act != null && mesh != null) openAction(network, target, act);
    }

    private void updateVisibleConversation() {
        if (mesh == null) return;
        String key = started && page == 0 && threadOpen ? MessageNotifier.key(network, peer, channel) : null;
        if (key != null && !key.equals(mesh.notifier.visible)) mesh.notifier.clear(key);
        mesh.notifier.visible = key;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("page", page);
        state.putInt("channel", channel);
        state.putString("peer", peer);
        state.putString("network", network.name());
        state.putBoolean("thread", threadOpen);
        state.putBoolean("groups", groupThreads);
        if (page == 0 && threadOpen && composer != null) state.putString("draft", composer.getText().toString());
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return pendingPrivateKey;
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        // Back in front: what arrived meanwhile gets its own unread band.
        unreadKey = null;
        // Back from the background: reconnect the radios used last (on a cold start this runs once the service binds).
        if (mesh != null) mesh.openAppReconnect();
        if (map != null) map.start();
        handler.post(presenceClock);
        updateVisibleConversation();
        if (page == 3) drawPage();
    }

    @Override protected void onPause() {
        if (map != null) map.pause();
        super.onPause();
    }

    @Override public void onLowMemory() {
        super.onLowMemory();
        if (map != null) map.lowMemory();
    }

    @Override protected void onResume() {
        super.onResume();
        if (map != null) map.resume();
        if (awaitingFilesAccess) {
            awaitingFilesAccess = false;
            if (!Mirror.canAccess(this)) say(getString(R.string.setup_no_storage_access));
            nextStartupStep();
            if (page == 3) drawPage();
        }
        // Back from Android's "install unknown apps" setting: the downloaded version continues to the installer.
        if (pendingUpdate != null && getPackageManager().canRequestPackageInstalls()) {
            File apk = pendingUpdate;
            pendingUpdate = null;
            installUpdate(apk);
        }
    }

    @Override protected void onStop() {
        if (mesh != null) mesh.saveMirror();
        started = false;
        updateVisibleConversation();
        handler.removeCallbacks(presenceClock);
        if (mapLocationListener != null) {
            stopMapLocation();
            if (page == 2 && mapStatus != null) mapStatus.setText(getString(R.string.setup_tap_my_location));
        }
        pauseVoice();
        stopScan();
        if (map != null) map.stop();
        super.onStop();
    }

    @Override public void onDestroy() {
        if (!isChangingConfigurations() && pendingPrivateKey != null) {
            java.util.Arrays.fill(pendingPrivateKey, (byte) 0);
        }
        handler.removeCallbacksAndMessages(null);
        if (capture != null) capture.stop();
        capture = null;
        releasePreview();
        tasks.shutdownNow();
        playRequest++;
        closePlayer();
        if (mesh != null) mesh.unsubscribe(redraw);
        if (map != null) { map.destroy(); map = null; }
        if (bound) unbindService(connection);
        unregisterReceiver(usbReceiver);
        super.onDestroy();
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            mesh = ((MeshService.LocalBinder) binder).instance();
            mesh.subscribe(redraw);
            mesh.openAppReconnect();
            refresh();
            openFromNotification(getIntent());
            if (pendingGroupLink != null) {
                String link = pendingGroupLink;
                pendingGroupLink = null;
                joinGroup(link);
            }
        }

        @Override public void onServiceDisconnected(ComponentName name) { mesh = null; refresh(); }
    };

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readGroupLink(intent);
        if (mesh != null) openFromNotification(intent);
    }

    private void readGroupLink(Intent intent) {
        if (!Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) return;
        String link = intent.getDataString();
        if (mesh == null) pendingGroupLink = link;
        else joinGroup(link);
        intent.setData(null);
    }

    private void openPage(int index) {
        pauseVoice();
        int direction = Integer.compare(index, page);
        if (index != 2) mapPick = null;
        page = index;
        if (index == 0) {
            // Híbrido lists both networks: both radios are woken, as each list wakes its own.
            if (hybrid) { for (Wire.Network net : Wire.Network.values()) if (radioConfigured(net)) wakeForAccess(net); }
            else wakeForAccess(network);
        }
        else if (index == 3) {
            Wire.Network tab = tabNetwork(settingsTab < 0 ? defaultSettingsTab() : settingsTab);
            if (tab != null) wakeForAccess(tab);
        }
        discoveredOpen = false;
        drawPage();
        refresh();
        slideIn(direction);
    }

    /** Screen transition: the new content slides a little from the side it comes from and fades in. */
    private void slideIn(int direction) {
        if (body == null) return;
        body.animate().cancel();
        // Starts mostly visible: a fade from transparent read as the screen blinking on every tab change.
        body.setAlpha(0.8f);
        body.setTranslationX(dp(16) * direction);
        body.setTranslationY(direction == 0 ? dp(8) : 0);
        body.animate().alpha(1f).translationX(0).translationY(0).setDuration(160)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
    }

    private void drawPage() {
        if (page != 2) stopMapLocation();
        body.removeAllViews();
        nav.removeAllViews();
        // Page numbers stay stable (saved state); the bar shows Conexões last.
        String[] titles = {getString(R.string.tab_chats), getString(R.string.tab_contacts), getString(R.string.tab_map),
                getString(R.string.tab_settings), getString(R.string.tab_connections)};
        int[] icons = {R.drawable.ic_tab_chat, R.drawable.ic_tab_contacts, R.drawable.ic_tab_map,
                R.drawable.ic_tab_settings, R.drawable.ic_tab_radios};
        if (page < 0 || page >= titles.length) page = 0;
        for (int i = 0; i < titles.length; i++) {
            int item = i;
            boolean selected = page == i;
            LinearLayout tab = column();
            tab.setGravity(Gravity.CENTER);
            tab.setSelected(selected);
            tab.setContentDescription(titles[i]);
            tab.setBackground(ripple(shape(selected ? RAISED : PANEL, selected ? LINE : PANEL, 14)));
            tab.setOnClickListener(view -> {
                if (selected && item == 0 && threadOpen) closeThread();
                else if (!selected) openPage(item);
            });
            tab.setFocusable(true);
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setColorFilter(selected ? ACCENT : DIM);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (i == 0) {
                // Conversas: red count of unread direct messages over the icon's corner, as in other messengers.
                android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
                holder.setClipChildren(false);
                holder.addView(icon, new android.widget.FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
                navChatBadge = alertBadge(selected ? RAISED : PANEL);
                navChatTab = tab;
                // Its left edge at the icon's middle: the icon spans 14 to 36 dp of the 50 dp holder.
                android.widget.FrameLayout.LayoutParams corner = new android.widget.FrameLayout.LayoutParams(-2, dp(18), Gravity.TOP | Gravity.START);
                corner.setMargins(dp(26), -dp(7), 0, 0);
                holder.addView(navChatBadge, corner);
                tab.setClipChildren(false);
                tab.addView(holder, new LinearLayout.LayoutParams(dp(50), dp(22)));
            } else tab.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView title = label(titles[i], 10, selected ? ACCENT : DIM, selected);
            title.setSingleLine(true);
            shrinkToFit(title, 7);
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, dp(3), 0, 0);
            title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(title, new LinearLayout.LayoutParams(-1, dp(20)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(53), 1);
            lp.setMargins(dp(2), 0, dp(2), 0);
            nav.addView(tab, lp);
        }
        nav.setClipChildren(false);
        refreshUnreadBadges();
        switch (page) {
            case 0: conversation(); break;
            case 1: contactsPage(); break;
            case 2: mapPage(); break;
            case 3: settings(); break;
            default: lastDevices = null; devices();
        }
        // Large screens: Contatos uses two columns; Ajustes and Conexões keep a readable width, centred.
        int side = page == 1 ? sidePadding(1180) : page >= 3 ? sidePadding(860) : 0;
        body.setPadding(side, 0, side, 0);
        int tabs = Math.max(dp(8), sidePadding(680));
        nav.setPadding(tabs, dp(5), tabs, dp(7));
        if (page != 0) listPaneWidth = 0;
        applyChrome();
    }

    // ---- Space on screen: header and tab bar give way to the conversation and to the keyboard ----

    private View appHeader, appHeaderDivider, networkArea, threadArea;
    private boolean keyboardOpen;

    private void watchKeyboard() {
        android.graphics.Rect frame = new android.graphics.Rect();
        root.getWindowVisibleDisplayFrame(frame);
        int full = root.getRootView().getHeight();
        boolean open = full > 0 && full - frame.bottom > full * 0.15f;
        if (open == keyboardOpen) return;
        keyboardOpen = open;
        applyChrome();
    }

    /**
     * Inside a conversation the app header is hidden and the conversation header is a single line; with the
     * keyboard open the tab bar is hidden too, as Telegram does, so the messages keep the screen.
     */
    private void applyChrome() {
        if (appHeader == null) return;
        boolean compact = keyboardOpen || page == 0 && threadOpen && listPaneWidth == 0;
        int header = compact ? View.GONE : View.VISIBLE;
        if (appHeader.getVisibility() != header) {
            appHeader.setVisibility(header);
            appHeaderDivider.setVisibility(header);
        }
        int tabs = keyboardOpen ? View.GONE : View.VISIBLE;
        if (nav.getVisibility() != tabs) nav.setVisibility(tabs);
        // The support strip belongs to the home screen only: leaving it, or typing, closes the strip.
        if (supportStrip != null && (compact || page != 0 || threadOpen)) hideSupportStrip();
        if (updateStrip != null && (compact || page != 0 || threadOpen)) hideUpdateStrip();
        if (keyboardOpen && page == 0 && threadOpen && chatScroll != null)
            chatScroll.post(() -> { if (chatScroll != null) chatScroll.fullScroll(View.FOCUS_DOWN); });
    }

    private void refresh() {
        updateVisibleConversation();
        refreshUnreadBadges();
        if (mesh != null) nodes = mesh.store.nodes();
        if (refreshContactProfile != null) refreshContactProfile.run();
        int connected = 0;
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession radio = radio(net);
            if (radio != null && radio.ready) connected++;
        }
        subtitle.setText(getString(R.string.setup_radios_connected, connected));
        reconnectPrompt();
        pinPrompt();
        setupPrompt();
        supportPrompt();
        updatePrompt();
        renderRadioActivity();
        if (page == 0) {
            if (listPaneWidth > 0) refreshThreads();
            if (threadOpen) { refreshChat(); updateComposer(); }
            else if (listPaneWidth == 0) refreshThreads();
        }
        else if (page == 1) refreshContacts();
        else if (page == 4) devices();
        else if (page == 2 && map != null) updateMap();
        else if (page == 3) settingsStatus();
    }

    private RadioSession radio(Wire.Network net) { return mesh == null ? null : mesh.session(net); }

    private AlertDialog reconnectDialog;
    private Wire.Network reconnectDialogNet;

    /**
     * When the reconnection tried as the app opened fails, asks once whether to try again. The dialog closes by itself
     * if the radio connects meanwhile (the service keeps retrying in the background).
     */
    private void reconnectPrompt() {
        if (mesh == null) return;
        if (reconnectDialog != null && reconnectDialog.isShowing()) {
            if (mesh.openFailure(reconnectDialogNet) == null) reconnectDialog.dismiss();
            return;
        }
        if (!started || isFinishing()) return;
        for (Wire.Network net : Wire.Network.values()) {
            String why = mesh.openFailure(net);
            if (why == null) continue;
            String radio = mesh.lastEndpointLabel(net);
            reconnectDialogNet = net;
            reconnectDialog = new FitDialog(this).setTitle(getString(R.string.setup_reconnect_failed))
                    .setMessage(getString(R.string.setup_reconnect_message, net.title, (radio.isEmpty() ? "" : " (" + radio + ")"), why))
                    .setPositiveButton(getString(R.string.action_retry), (dialog, which) -> {
                        mesh.retryOpenReconnect(net);
                        say(getString(R.string.msg_reconnecting_to, net.title));
                    })
                    // "Agora não" (or closing the dialog) gives up on this radio until the app starts again.
                    .setNegativeButton(getString(R.string.action_not_now), (dialog, which) -> { mesh.dismissOpenFailure(net); mesh.cancelReconnect(net); })
                    .setOnCancelListener(dialog -> { mesh.dismissOpenFailure(net); mesh.cancelReconnect(net); })
                    .show();
            return;
        }
    }

    // ---- Support reminder: a thin one-line strip at the top of the home screen ----

    private static final long SUPPORT_DAY = 24L * 60 * 60 * 1000;
    private View supportStrip;
    private boolean supportChecked;

    /**
     * Checked once each time the app opens, on the home screen: after 7 days of use and 10 messages delivered (✓✓),
     * the strip shows at most twice, 60 days apart, and never again once "Apoie com Pix" was tapped. Nothing leaves the phone.
     */
    private void supportPrompt() {
        if (supportChecked || mesh == null || !started || isFinishing()) return;
        supportChecked = true;
        if (!prefs.getBoolean("support-strip", true) || prefs.getBoolean("support-done", false)) return;
        int shown = prefs.getInt("support-shown", 0);
        long now = System.currentTimeMillis();
        if (shown >= 2 || now < prefs.getLong("support-next", 0) || page != 0 || threadOpen || keyboardOpen) return;
        long installed;
        try { installed = getPackageManager().getPackageInfo(getPackageName(), 0).firstInstallTime; }
        catch (PackageManager.NameNotFoundException unknown) { return; }
        if (now - installed < 7 * SUPPORT_DAY || mesh.store.deliveredCount() < 10) return;
        prefs.edit().putInt("support-shown", shown + 1).putLong("support-next", now + 60 * SUPPORT_DAY).apply();
        showSupportStrip();
    }

    private void showSupportStrip() {
        LinearLayout strip = row();
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(12), 0, 0, 0);
        GradientDrawable look = new GradientDrawable();
        look.setColor(blend(PANEL, ACCENT, .12f));
        look.setStroke(dp(1), (0x73 << 24) | (ACCENT & 0xffffff));
        look.setCornerRadius(dp(17));
        strip.setBackground(look);
        android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder("♥  " + getString(R.string.setup_support_liking) + " ");
        words.setSpan(new android.text.style.ForegroundColorSpan(0xffe5484d), 0, 1, 0);
        int start = words.length();
        words.append(getString(R.string.setup_support_pix));
        words.setSpan(new android.text.style.ForegroundColorSpan(ACCENT), start, words.length(), 0);
        words.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, words.length(), 0);
        TextView text = label("", 13, TEXT, false);
        text.setText(words);
        text.setSingleLine(true);
        text.setGravity(Gravity.CENTER_VERTICAL);
        shrinkToFit(text, 9);
        text.setContentDescription(getString(R.string.setup_support_cd));
        text.setOnClickListener(v -> {
            prefs.edit().putBoolean("support-done", true).apply();
            hideSupportStrip();
            aboutScreen(true);
        });
        strip.addView(text, new LinearLayout.LayoutParams(0, -1, 1));
        TextView close = label("✕", 13, DIM, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(getString(R.string.setup_support_close));
        close.setOnClickListener(v -> hideSupportStrip());
        strip.addView(close, new LinearLayout.LayoutParams(dp(40), -1));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(34));
        size.setMargins(dp(12), dp(6), dp(12), 0);
        strip.setAlpha(0f);
        root.addView(strip, 0, size);
        strip.animate().alpha(1f).setDuration(250).start();
        supportStrip = strip;
        // Leaves by itself after 15 seconds; that counts as "not now" (the next try is 60 days away).
        strip.postDelayed(() -> { if (supportStrip == strip) hideSupportStrip(); }, 15000);
    }

    private void hideSupportStrip() {
        View strip = supportStrip;
        if (strip == null) return;
        supportStrip = null;
        strip.animate().alpha(0f).setDuration(200).withEndAction(() -> root.removeView(strip)).start();
    }

    // ---- New versions: GitHub Releases of the project (tag build-N), checked at most every 12 hours ----

    private static final long UPDATE_GAP = 12L * 60 * 60 * 1000;
    private View updateStrip;
    private boolean updateChecked;
    private Updater.Release updateFound;
    private File pendingUpdate;

    private long installedBuild() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); }
        catch (PackageManager.NameNotFoundException unknown) { return 0; }
    }

    /** Once each time the app opens, when the notice is on and the last check is 12 hours old or more. */
    private void updatePrompt() {
        if (updateChecked || mesh == null || !started || isFinishing()) return;
        updateChecked = true;
        if (!prefs.getBoolean("update-check", true)) return;
        long now = System.currentTimeMillis();
        if (now < prefs.getLong("update-next", 0)) return;
        prefs.edit().putLong("update-next", now + UPDATE_GAP).apply();
        checkForUpdate(false);
    }

    /** {@code asked}: the person tapped "Atualizações", so every answer is shown; otherwise only a newer version is. */
    private void checkForUpdate(boolean asked) {
        if (asked) say(getString(R.string.update_checking));
        new Thread(() -> {
            Updater.Release release;
            try { release = Updater.latest(); }
            catch (IOException failed) {
                if (asked) runOnUiThread(() -> say(getString(R.string.update_check_failed)));
                return;
            }
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (release == null || release.build <= installedBuild()) {
                    updateFound = null;
                    prefs.edit().remove("update-build").apply();
                    File[] old = new File(getCacheDir(), "updates").listFiles();
                    if (old != null) for (File file : old) file.delete();
                    if (asked) say(getString(R.string.update_latest, appVersion()));
                } else {
                    updateFound = release;
                    prefs.edit().putInt("update-build", release.build).apply();
                    if (asked) updateDialog(release);
                    else if (prefs.getInt("update-skip", 0) != release.build && page == 0 && !threadOpen && !keyboardOpen)
                        showUpdateStrip(release);
                }
                if (page == 3) drawPage();
            });
        }).start();
    }

    /** The same thin strip as the support reminder, which gives way to it. Stays until closed or the home screen is left. */
    private void showUpdateStrip(Updater.Release release) {
        if (updateStrip != null) return;
        hideSupportStrip();
        LinearLayout strip = row();
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(dp(12), 0, 0, 0);
        GradientDrawable look = new GradientDrawable();
        look.setColor(blend(PANEL, ACCENT, .12f));
        look.setStroke(dp(1), (0x73 << 24) | (ACCENT & 0xffffff));
        look.setCornerRadius(dp(17));
        strip.setBackground(look);
        String build = "Build " + release.build;
        android.text.SpannableStringBuilder words = new android.text.SpannableStringBuilder("⬇  ");
        words.setSpan(new android.text.style.ForegroundColorSpan(ACCENT), 0, 1, 0);
        words.append(getString(R.string.update_strip, build));
        int start = words.length();
        words.append(getString(R.string.update_strip_action));
        words.setSpan(new android.text.style.ForegroundColorSpan(ACCENT), start, words.length(), 0);
        words.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, words.length(), 0);
        TextView text = label("", 13, TEXT, false);
        text.setText(words);
        text.setSingleLine(true);
        text.setGravity(Gravity.CENTER_VERTICAL);
        shrinkToFit(text, 9);
        text.setContentDescription(getString(R.string.update_strip_description, build));
        text.setOnClickListener(v -> {
            hideUpdateStrip();
            updateDialog(release);
        });
        strip.addView(text, new LinearLayout.LayoutParams(0, -1, 1));
        TextView close = label("✕", 13, DIM, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(getString(R.string.update_strip_close));
        close.setOnClickListener(v -> hideUpdateStrip());
        strip.addView(close, new LinearLayout.LayoutParams(dp(40), -1));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(34));
        size.setMargins(dp(12), dp(6), dp(12), 0);
        strip.setAlpha(0f);
        root.addView(strip, 0, size);
        strip.animate().alpha(1f).setDuration(250).start();
        updateStrip = strip;
    }

    private void hideUpdateStrip() {
        View strip = updateStrip;
        if (strip == null) return;
        updateStrip = null;
        strip.animate().alpha(0f).setDuration(200).withEndAction(() -> root.removeView(strip)).start();
    }

    /** What is new, the download size, and the choice: update now, not now, or skip this version. */
    private void updateDialog(Updater.Release release) {
        String build = "Build " + release.build;
        String notes = Updater.notes(release.notes, getResources().getConfiguration().getLocales().get(0).getLanguage());
        String size = release.apkSize > 0 ? android.text.format.Formatter.formatShortFileSize(this, release.apkSize) : "APK";
        new FitDialog(this).setTitle(getString(R.string.update_title, build))
                .setMessage(getString(R.string.update_message, appVersion(), size, notes).trim())
                .setPositiveButton(getString(R.string.update_strip_action), (d, w) -> startUpdate(release))
                .setNegativeButton(getString(R.string.action_not_now), null)
                .setNeutralButton(getString(R.string.update_skip), (d, w) -> {
                    prefs.edit().putInt("update-skip", release.build).apply();
                    hideUpdateStrip();
                })
                .show();
    }

    /** Downloads the APK with a progress dialog that can cancel it, then hands it to the installer. */
    private void startUpdate(Updater.Release release) {
        File ready = Updater.apkFile(this, release.build);
        if (ready.exists() && Updater.newer(this, ready)) {
            if (Updater.sameSigner(this, ready)) installUpdate(ready);
            else say(getString(R.string.update_install_conflict));
            return;
        }
        LinearLayout box = column();
        box.setPadding(dp(24), dp(8), dp(24), 0);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setIndeterminate(true);
        box.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        TextView status = label(getString(R.string.update_progress_start), 14, DIM, false);
        status.setSingleLine(true);
        status.setPadding(0, dp(8), 0, 0);
        box.addView(status, new LinearLayout.LayoutParams(-1, -2));
        boolean[] stop = {false};
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.update_downloading, "Build " + release.build))
                .setView(box).setCancelable(false)
                .setNegativeButton(getString(R.string.action_cancel), (d, w) -> stop[0] = true)
                .show();
        long[] shown = {0};
        new Thread(() -> {
            File apk;
            try {
                apk = Updater.download(this, release, (done, total) -> {
                    long now = SystemClock.uptimeMillis();
                    if (now - shown[0] >= 250 || done == total) {
                        shown[0] = now;
                        runOnUiThread(() -> {
                            if (total <= 0) return;
                            bar.setIndeterminate(false);
                            bar.setProgress((int) (done * 1000 / total));
                            status.setText(getString(R.string.update_progress, (int) (done * 100 / total),
                                    android.text.format.Formatter.formatShortFileSize(this, done),
                                    android.text.format.Formatter.formatShortFileSize(this, total)));
                        });
                    }
                    return !stop[0];
                });
            } catch (IOException failed) {
                runOnUiThread(() -> {
                    dialog.dismiss();
                    if (!stop[0]) say(getString(failed instanceof Updater.HashMismatch ? R.string.update_bad_hash : R.string.update_download_failed));
                });
                return;
            }
            runOnUiThread(() -> {
                dialog.dismiss();
                if (apk == null || isFinishing()) return;
                if (!Updater.newer(this, apk)) {
                    apk.delete();
                    say(getString(R.string.update_bad_file));
                    return;
                }
                if (!Updater.sameSigner(this, apk)) {
                    say(getString(R.string.update_install_conflict));
                    return;
                }
                installUpdate(apk);
            });
        }).start();
    }

    /** Android asks once for "install unknown apps" for Mesh Unity; after that its own installer confirms the update. */
    private void installUpdate(File apk) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            pendingUpdate = apk;
            new FitDialog(this).setTitle(getString(R.string.update_allow_title))
                    .setMessage(getString(R.string.update_allow_message))
                    .setNegativeButton(getString(R.string.action_cancel), (d, w) -> pendingUpdate = null)
                    .setPositiveButton(getString(R.string.update_allow_open), (d, w) -> startActivity(new Intent(
                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))))
                    .show();
            return;
        }
        try { Updater.install(this, apk); }
        catch (IOException failed) { say(getString(R.string.update_install_failed)); }
    }

    private AlertDialog pinDialog;

    /**
     * The radio refused the Bluetooth pairing (wrong PIN, or a PIN changed on the radio): asks for the PIN, removes the
     * old pairing and pairs again, answering Android's request with the PIN typed here.
     */
    // ---- Setup assistant for a radio straight from the factory ----

    private android.app.Dialog setupDialog;

    /** Marks a radio as already offered the assistant: its node id, or its address while the id is unknown. */
    private String setupKey(RadioSession device) {
        String id = device.self.isEmpty() ? prefs.getString(device.network.name() + ":endpoint", "") : device.self;
        return "setup-seen:" + device.network.name() + ":" + id;
    }

    /**
     * A radio never configured. MeshCore names a new radio after the first 4 bytes of its public key (firmware
     * MyMesh::begin; "NONAME" before that); Meshtastic comes without a LoRa region and does not transmit until it gets one.
     */
    private static boolean needsSetup(RadioSession device) {
        if (device.network == Wire.Network.MESHCORE) {
            if (device.publicKey.length != 32) return false;
            String name = device.deviceName.trim();
            return name.isEmpty() || name.equalsIgnoreCase("NONAME") || name.equalsIgnoreCase(Wire.hex(device.publicKey, 0, 4));
        }
        return device.mtHas(6) && device.mtSection(6).number(7) == 0;
    }

    /** Opens the assistant once for each new radio that connects (skipping it, or closing it, counts as seen). */
    private void setupPrompt() {
        if (mesh == null || !started || isFinishing() || setupDialog != null && setupDialog.isShowing()
                || pinDialog != null && pinDialog.isShowing()) return;
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession device = radio(net);
            if (device == null || !device.ready || !needsSetup(device) || prefs.getBoolean(setupKey(device), false)) continue;
            setupWizard(device);
            return;
        }
    }

    /**
     * Step by step, like the official apps. MeshCore: welcome, node name, radio settings of the region, done.
     * Meshtastic: LoRa region, long and short name, modem preset, done. Each step writes to the radio as it goes.
     */
    private void setupWizard(RadioSession device) {
        Wire.Network net = device.network;
        boolean core = net == Wire.Network.MESHCORE;
        inPalette(net, () -> screen(getString(R.string.setup_configure_radio)));
        Screen screen = lastScreen;
        setupDialog = screen.dialog;
        String key = setupKey(device);
        screen.dialog.setOnDismissListener(d -> {
            prefs.edit().putBoolean(key, true).apply();
            setupDialog = null;
            if (page == 3 && !isDestroyed()) refreshSettingsInPlace();
        });
        int[] step = {0}, mcChoice = {0}, region = {LoraPlans.BR_ANZ}, preset = {LoraPlans.BR_ANZ_PRESET};
        boolean[] allRegions = {false}, allPlans = {false};
        String[] longName = {core ? "" : device.deviceName}, shortTitle = {device.shortName};
        Runnable[] draw = new Runnable[1];
        Runnable next = () -> { step[0]++; draw[0].run(); ((View) screen.body.getParent()).scrollTo(0, 0); };
        Runnable finish = () -> { screen.dialog.dismiss(); openPage(0); };
        draw[0] = () -> inPalette(net, () -> {
            LinearLayout body = screen.body;
            body.removeAllViews();
            String radioName = prefs.getString(net.name() + ":endpoint-name", "").isEmpty() ? getString(R.string.setup_the_radio) : prefs.getString(net.name() + ":endpoint-name", "");
            switch (step[0]) {
                case 0: {
                    if (core) {
                        LinearLayout middle = setupStep(screen, networkLogo(net), getString(R.string.setup_mc_new_title),
                                getString(R.string.setup_mc_new_text, radioName), 0);
                        middle.addView(action(getString(R.string.setup_start), true, next), spaced(dp(48)));
                        break;
                    }
                    LinearLayout middle = setupStep(screen, R.drawable.ic_location, getString(R.string.setup_lora_region),
                            getString(R.string.setup_lora_region_text, radioName), 0);
                    LinearLayout list = column();
                    for (int value : LoraPlans.regionOrder()) {
                        if (value == 0 || !LoraPlans.hasBand(value) || !allRegions[0] && value != LoraPlans.BR_ANZ && value != region[0]) continue;
                        LoraPlans.Region r = LoraPlans.region(value);
                        setupChoice(list, r.title(), value == LoraPlans.BR_ANZ ? getString(R.string.plan_region_br_anz_detail) : r.band(), region[0] == value, () -> {
                            region[0] = value;
                            preset[0] = r.defaultPreset;
                            draw[0].run();
                        });
                    }
                    middle.addView(list);
                    if (!allRegions[0]) {
                        TextView more = label(getString(R.string.setup_more_regions), 14, ACCENT, true);
                        more.setPadding(0, dp(4), 0, dp(14));
                        more.setOnClickListener(v -> { allRegions[0] = true; draw[0].run(); });
                        middle.addView(more);
                    }
                    middle.addView(action(getString(R.string.action_continue), true, next), spaced(dp(48)));
                    break;
                }
                case 1: {
                    LinearLayout middle = setupStep(screen, R.drawable.ic_tab_contacts, core ? getString(R.string.setup_node_name) : getString(R.string.setup_radio_names),
                            core ? getString(R.string.setup_node_name_text, device.deviceName)
                                    : getString(R.string.setup_names_text), 1);
                    EditText name = field(core ? getString(R.string.setup_your_mesh_name) : getString(R.string.setup_long_name), longName[0]);
                    middle.addView(name, spaced(-2));
                    EditText small = field(getString(R.string.setup_short_name), shortTitle[0]);
                    if (!core) middle.addView(small, spaced(-2));
                    middle.addView(label(getString(R.string.setup_change_later), 13, DIM, false), spaced(-2));
                    Button go = action(getString(R.string.action_continue), true, null);
                    go.setOnClickListener(v -> {
                        String value = name.getText().toString().trim(), letters = small.getText().toString().trim();
                        int limit = core ? 31 : 24;
                        if (Wire.utf(value).length == 0 || Wire.utf(value).length > limit) { say(getString(R.string.setup_name_bytes, limit)); return; }
                        if (!core && Wire.utf(letters).length > 4) { say(getString(R.string.setup_short_name_limit)); return; }
                        longName[0] = value;
                        shortTitle[0] = letters;
                        if (value.equals(device.deviceName) && (core || letters.equals(device.shortName))) { next.run(); return; }
                        if (!stillReady(device)) return;
                        go.setEnabled(false);
                        go.setText(getString(R.string.setup_writing));
                        device.rename(value, core ? null : letters, ok -> runOnUiThread(() -> {
                            if (!screen.dialog.isShowing()) return;
                            if (ok) next.run();
                            else { say(getString(R.string.setup_name_not_confirmed)); go.setEnabled(true); go.setText(getString(R.string.action_continue)); }
                        }));
                    });
                    middle.addView(go, spaced(dp(48)));
                    break;
                }
                case 2: {
                    LinearLayout middle;
                    LinearLayout list = column();
                    if (core) {
                        middle = setupStep(screen, R.drawable.ic_antenna, getString(R.string.setup_radio_setting),
                                getString(R.string.setup_radio_setting_text), 2);
                        for (int i = 0; i < LoraPlans.MC_PRESETS.length; i++) {
                            LoraPlans.McPreset plan = LoraPlans.MC_PRESETS[i];
                            int index = i;
                            if (!allPlans[0] && i != 0 && i != mcChoice[0]) continue;
                            setupChoice(list, plan.title(), LoraPlans.mhz(plan.frequency) + " MHz · SF" + plan.sf + " · BW "
                                    + LoraPlans.mhz(plan.bandwidth) + " · CR " + plan.cr, mcChoice[0] == i, () -> { mcChoice[0] = index; draw[0].run(); });
                        }
                    } else {
                        LoraPlans.Region r = LoraPlans.region(region[0]);
                        middle = setupStep(screen, R.drawable.ic_antenna, getString(R.string.setup_modem_preset),
                                getString(R.string.setup_modem_preset_text), 2);
                        for (int value : LoraPlans.presetsOf(r.profile)) {
                            LoraPlans.Preset p = LoraPlans.preset(value);
                            if (p.deprecated || !allPlans[0] && value != r.defaultPreset && value != preset[0]) continue;
                            setupChoice(list, value == r.defaultPreset ? getString(R.string.setup_preset_default, p.title) : p.title, p.detail(r.wideLora),
                                    preset[0] == value, () -> { preset[0] = value; draw[0].run(); });
                        }
                    }
                    middle.addView(list);
                    if (!allPlans[0]) {
                        TextView more = label(core ? getString(R.string.setup_more_countries) : getString(R.string.setup_more_presets), 14, ACCENT, true);
                        more.setPadding(0, dp(4), 0, dp(14));
                        more.setOnClickListener(v -> { allPlans[0] = true; draw[0].run(); });
                        middle.addView(more);
                    }
                    middle.addView(label(core ? getString(R.string.setup_values_in_lora) : getString(R.string.setup_restart_note),
                            13, DIM, false), spaced(-2));
                    Button go = action(core ? getString(R.string.action_continue) : getString(R.string.setup_save_restart), true, null);
                    go.setOnClickListener(v -> {
                        if (!stillReady(device)) return;
                        go.setEnabled(false);
                        go.setText(getString(R.string.setup_writing));
                        Consumer<Boolean> done = ok -> runOnUiThread(() -> {
                            if (!screen.dialog.isShowing()) return;
                            if (ok) next.run();
                            else { say(getString(R.string.setup_setting_not_confirmed)); go.setEnabled(true); go.setText(core ? getString(R.string.action_continue) : getString(R.string.setup_save_restart)); }
                        });
                        if (core) {
                            LoraPlans.McPreset plan = LoraPlans.MC_PRESETS[mcChoice[0]];
                            // The power stays as it is (same value: the firmware is not asked to change it).
                            device.setMeshCoreRadio((int) Math.round(plan.frequency * 1000), (int) Math.round(plan.bandwidth * 1000),
                                    plan.sf, plan.cr, device.mcTxPower, done);
                        } else {
                            Wire.Proto changes = new Wire.Proto().value(1, 1).value(2, preset[0]).value(7, LoraPlans.region(region[0]).value);
                            if (region[0] == LoraPlans.BR_ANZ) {
                                // Slot 20 is the Long Fast one; another preset goes back to the automatic slot.
                                changes.value(11, preset[0] == LoraPlans.BR_ANZ_PRESET ? LoraPlans.BR_ANZ_SLOT : 0);
                                device.setMeshtasticConfig(6, changes, new int[]{1, 2, 7, 11}, done);
                            } else device.setMeshtasticConfig(6, changes, new int[]{1, 2, 7}, done);
                        }
                    });
                    middle.addView(go, spaced(dp(48)));
                    break;
                }
                default: {
                    LinearLayout middle = setupStep(screen, R.drawable.ic_select, getString(R.string.setup_done_title), core
                            ? getString(R.string.setup_done_mc)
                            : getString(R.string.setup_done_mt), 3);
                    if (core) middle.addView(action(getString(R.string.setup_advertise), false, () -> mesh.sendAdvert(net,
                            ok -> runOnUiThread(() -> say(ok ? getString(R.string.setup_advert_sent) : getString(R.string.setup_advert_not_confirmed))))), spaced(dp(48)));
                    middle.addView(action(getString(R.string.setup_go_chats), true, finish), spaced(dp(48)));
                }
            }
        });
        draw[0].run();
    }

    /** One page of the assistant: icon, title and text centred; returns the column for the step's own content. */
    private LinearLayout setupStep(Screen screen, int icon, String title, String text, int index) {
        LinearLayout body = screen.body;
        LinearLayout page = column();
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(0, dp(24), 0, 0);
        ImageView badge = new ImageView(this);
        badge.setImageResource(icon);
        badge.setColorFilter(ACCENT);
        badge.setPadding(dp(18), dp(18), dp(18), dp(18));
        badge.setBackground(shape(RAISED, LINE, 36));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        page.addView(badge, new LinearLayout.LayoutParams(dp(72), dp(72)));
        TextView heading = label(title, 20, TEXT, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, dp(14), 0, dp(6));
        page.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        TextView about = label(text, 14, DIM, false);
        about.setGravity(Gravity.CENTER);
        about.setPadding(0, 0, 0, dp(18));
        page.addView(about, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout middle = column();
        page.addView(middle, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout foot = row();
        foot.setPadding(0, dp(8), 0, 0);
        TextView skip = label(index < 3 ? getString(R.string.setup_skip) : "", 14, ACCENT, true);
        skip.setPadding(0, dp(12), dp(12), dp(12));
        if (index < 3) skip.setOnClickListener(v -> screen.dialog.dismiss());
        foot.addView(skip, new LinearLayout.LayoutParams(0, -2, 1));
        for (int i = 0; i < 4; i++) {
            View dot = new View(this);
            dot.setBackground(shape(i == index ? ACCENT : LINE, i == index ? ACCENT : LINE, 4));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(8), dp(8));
            size.setMarginStart(dp(6));
            foot.addView(dot, size);
        }
        foot.setContentDescription(getString(R.string.setup_step_of, index + 1));
        page.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        body.addView(page, new LinearLayout.LayoutParams(-1, -2));
        return middle;
    }

    /** A choice of the assistant (region, preset): outlined in the accent colour when chosen. */
    private void setupChoice(LinearLayout list, String title, String detail, boolean chosen, Runnable pick) {
        LinearLayout line = column();
        line.setPadding(dp(14), dp(10), dp(14), dp(10));
        line.setBackground(ripple(shape(chosen ? RAISED : PANEL, chosen ? ACCENT : LINE, 12)));
        line.addView(label(title, 15, TEXT, chosen));
        if (detail != null && !detail.isEmpty()) line.addView(label(detail, 12, DIM, false));
        line.setSelected(chosen);
        line.setContentDescription(chosen ? getString(R.string.setup_chosen, title) : title);
        line.setOnClickListener(v -> pick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        list.addView(line, lp);
    }

    private void pinPrompt() {
        if (mesh == null || !started || isFinishing() || pinDialog != null && pinDialog.isShowing()) return;
        for (Wire.Network net : Wire.Network.values()) {
            MeshService.PinFailure failure = mesh.pinFailure(net);
            if (failure == null || failure.handedToSystem) continue;
            LinearLayout fields = formFields();
            fields.addView(label(failure.stale
                    ? getString(R.string.setup_pin_stale, net.title, failure.radio)
                    : getString(R.string.setup_pin_refused, net.title, failure.radio),
                    14, TEXT, false));
            if (failure.detail != null && !failure.detail.isEmpty()) fields.addView(label(getString(R.string.setup_pin_cause, failure.detail), 12, DIM, false));
            fields.addView(label(net == Wire.Network.MESHTASTIC
                    ? getString(R.string.setup_pin_where_mt)
                    : getString(R.string.setup_pin_where_mc),
                    12, DIM, false));
            fields.addView(label(getString(R.string.setup_pin_how), 12, DIM, false));
            EditText pin = field(getString(R.string.setup_pin_hint), "");
            pin.setInputType(InputType.TYPE_CLASS_NUMBER);
            pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
            fields.addView(pin);
            pinDialog = new FitDialog(this).setTitle(getString(R.string.setup_pin_title)).setView(scroll(fields))
                    .setPositiveButton(getString(R.string.setup_pin_pair_again), null)
                    .setNeutralButton(getString(R.string.setup_pin_reset), (d, w) -> resetPin(net))
                    .setNegativeButton(getString(R.string.action_not_now), (d, w) -> mesh.dismissPinFailure(net))
                    .setOnCancelListener(d -> mesh.dismissPinFailure(net)).create();
            pinDialog.show();
            pinDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String typed = pin.getText().toString().trim();
                if (!typed.matches("\\d{6}")) { say(getString(R.string.setup_pin_digits)); return; }
                pinDialog.dismiss();
                mesh.retryPin(net, typed);
                say(getString(R.string.setup_pin_pairing, net.title));
            });
            return;
        }
    }

    /**
     * "Redefinir PIN": the service forgets the app's PIN and Android's pairing with the radio, then Android's pairing
     * screen opens, where the user picks the radio and types the PIN; the app connects once it is paired.
     */
    private void resetPin(Wire.Network net) {
        if (mesh == null) return;
        mesh.resetPairing(net);
        String name = mesh.lastEndpointLabel(net).replace("Bluetooth · ", "");
        Intent pairing = new Intent("android.settings.BLUETOOTH_PAIRING_SETTINGS");
        try {
            startActivity(pairing);
        } catch (RuntimeException missing) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); }
            catch (RuntimeException none) { say(getString(R.string.setup_open_bt_settings)); return; }
        }
        Toast.makeText(this, getString(R.string.setup_pin_tap, name.isEmpty() ? getString(R.string.setup_your_radio, net.title) : name),
                Toast.LENGTH_LONG).show();
    }
    /** Width of the conversation list beside an open conversation (tablets, wide windows); 0 on phones. */
    private int listPaneWidth;

    /** Tablets and wide windows: conversation list and conversation side by side, wider pages in columns. */
    private boolean wideLayout() { return getResources().getConfiguration().screenWidthDp >= 720; }

    /** Side padding that keeps a page's content at most {@code maxDp} wide, centred on large screens. */
    private int sidePadding(int maxDp) { return Math.max(0, (getResources().getDisplayMetrics().widthPixels - dp(maxDp)) / 2); }

    /**
     * Keeps a one-line label whole: after each layout its text shrinks (down to {@code minSp}, scaled by the
     * system font size) until it fits its width; if it still does not fit, a leading logo gives up its room.
     */
    /**
     * Keeps a short line (a message footer with its icons and checks) on one line inside {@code maxPx}: the
     * text shrinks, down to {@code minSp}, until its whole width fits. Only a line that does not fit even at
     * the smallest size may still wrap, so nothing is ever cut off.
     */
    private void fitOneLine(TextView view, int maxPx, float minSp) {
        CharSequence text = view.getText();
        int room = maxPx - view.getPaddingLeft() - view.getPaddingRight();
        if (room <= 0) return;
        android.text.TextPaint paint = new android.text.TextPaint(view.getPaint());
        float size = view.getTextSize(), min = minSp * getResources().getDisplayMetrics().scaledDensity;
        // getDesiredWidth counts the icon spans too, so the checks at the end are part of the measure.
        while (size > min && android.text.Layout.getDesiredWidth(text, paint) > room) paint.setTextSize(size -= .5f);
        if (android.text.Layout.getDesiredWidth(text, paint) > room) return;
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        view.setMaxLines(1);
    }

    private void shrinkToFit(TextView view, float minSp) {
        float largest = view.getTextSize();
        android.graphics.drawable.Drawable[] logos = view.getCompoundDrawablesRelative();
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && view.getTag(R.id.fit_text) != null && view.getTag(R.id.fit_text).equals(view.getText().toString())) return;
            view.setTag(R.id.fit_text, view.getText().toString());
            String text = view.getText().toString();
            float min = minSp * getResources().getDisplayMetrics().scaledDensity, size = largest;
            android.text.TextPaint paint = new android.text.TextPaint(view.getPaint());
            int room = r - l - view.getTotalPaddingLeft() - view.getTotalPaddingRight();
            if (room <= 0) return;
            paint.setTextSize(size);
            while (size > min && paint.measureText(text) > room) paint.setTextSize(size -= 1);
            boolean dropLogo = false;
            if (paint.measureText(text) > room && logos[0] != null && view.getCompoundDrawablesRelative()[0] != null) {
                // Without the logo the label gets the logo's width and its spacing back.
                room += logos[0].getIntrinsicWidth() + view.getCompoundDrawablePadding();
                size = largest;
                paint.setTextSize(size);
                while (size > min && paint.measureText(text) > room) paint.setTextSize(size -= 1);
                dropLogo = true;
            }
            float chosen = size;
            boolean drop = dropLogo;
            if (Math.abs(chosen - view.getTextSize()) >= .5f || drop) view.post(() -> {
                view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, chosen);
                if (drop) view.setCompoundDrawablesRelative(null, logos[1], logos[2], logos[3]);
            });
        });
    }

    /** A segment of a selector: its label shrinks (down to 9 sp) to stay on one line. */
    private void fitSegment(Button segment) {
        shrinkToFit(segment, 9);
        segment.setPadding(dp(6), dp(5), dp(6), dp(5));
    }

    /**
     * Conversas. On a phone the list and an open conversation take turns on the screen; on a tablet (or any window
     * at least 720 dp wide) the list stays on the left and the conversation opens beside it.
     */
    private void conversation() {
        if (!wideLayout()) { listPaneWidth = 0; conversationPane(); return; }
        int listY = threadArea != null ? threadArea.getScrollY() : 0;
        LinearLayout whole = body;
        LinearLayout split = new LinearLayout(this);
        LinearLayout left = column(), right = column();
        listPaneWidth = Math.max(dp(320), Math.min(dp(430), (int) (getResources().getDisplayMetrics().widthPixels * .36f)));
        split.addView(left, new LinearLayout.LayoutParams(listPaneWidth, -1));
        View line = new View(this);
        line.setBackgroundColor(LINE);
        split.addView(line, new LinearLayout.LayoutParams(dp(1), -1));
        split.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
        whole.addView(split, new LinearLayout.LayoutParams(-1, 0, 1));
        boolean open = threadOpen;
        try {
            body = left;
            threadOpen = false;
            conversationPane();
            View list = threadArea, selector = networkArea;
            body = right;
            threadOpen = open;
            if (open) conversationPane();
            else emptyConversation(right);
            threadArea = list;
            networkArea = selector;
        } finally {
            body = whole;
            threadOpen = open;
        }
        View list = threadArea;
        if (listY > 0 && list != null) list.post(() -> list.scrollTo(0, listY));
    }

    /** Right pane with no conversation chosen yet. */
    private void emptyConversation(LinearLayout pane) {
        pane.setGravity(Gravity.CENTER);
        pane.setPadding(dp(32), 0, dp(32), 0);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_tab_chat);
        icon.setColorFilter(withAlpha(DIM, .6f));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(56), dp(56));
        iconSize.gravity = Gravity.CENTER_HORIZONTAL;
        pane.addView(icon, iconSize);
        TextView title = label(getString(R.string.conv_empty_title), 18, TEXT, true);
        title.setGravity(Gravity.CENTER);
        pane.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = label(getString(R.string.conv_empty_hint), 14, DIM, false);
        hint.setGravity(Gravity.CENTER);
        pane.addView(hint, new LinearLayout.LayoutParams(-1, -2));
    }

    private void conversationPane() {
        LinearLayout top = column();
        top.setPadding(dp(14), 0, dp(14), dp(7));
        networkArea = null;
        threadArea = null;
        if (!threadOpen) {
            top.setClipChildren(false);
            top.setPadding(dp(14), dp(6), dp(14), dp(7));
            top.addView(networkSwitch());
            // No "Conversas" title: the tab bar already names the page; a little air takes its place.
            top.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(16)));
            networkArea = top;
            LinearLayout kind = row();
            chatTab(kind, getString(R.string.conv_tab_direct), false);
            chatTab(kind, getString(R.string.conv_tab_groups), true);
            top.addView(kind);
            LinearLayout searchRow = row();
            searchRow.setGravity(Gravity.CENTER_VERTICAL);
            EditText search = field(groupThreads ? getString(R.string.conv_search_groups) : getString(R.string.conv_search_threads), threadSearch);
            search.setBackground(shape(PANEL, LINE, 13));
            search.setSingleLine(true);
            searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
            if (groupThreads) {
                // Create a group: same stroke and color as "Adicionar contato" in Contatos.
                ImageButton newGroup = iconAction(R.drawable.ic_group_add, getString(R.string.conv_new_group), ACCENT, PANEL, this::createGroup);
                newGroup.setBackground(ripple(shape(PANEL, LINE, 13)));
                newGroup.setScaleType(ImageView.ScaleType.FIT_CENTER);
                newGroup.setPadding(dp(5), dp(5), dp(5), dp(5));
                LinearLayout.LayoutParams groupSize = new LinearLayout.LayoutParams(dp(44), -1);
                groupSize.setMarginStart(dp(8));
                searchRow.addView(newGroup, groupSize);
            }
            LinearLayout.LayoutParams searchSize = new LinearLayout.LayoutParams(-1, -2);
            searchSize.setMargins(0, dp(7), 0, 0);
            top.addView(searchRow, searchSize);
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    threadSearch = text.toString(); refreshThreads();
                }
                @Override public void afterTextChanged(Editable text) { }
            });
            body.addView(top);
            threadRows = formFields();
            ScrollView threadScroll = scroll(threadRows);
            threadScroll.setFillViewport(true);
            threadArea = threadScroll;
            body.addView(threadScroll, new LinearLayout.LayoutParams(-1, 0, 1));
            threadSignature = "";
            return;
        }

        // One thin line: back, network mark, name with status and signal, menu.
        top.setPadding(dp(4), dp(2), dp(4), 0);
        LinearLayout destination = row();
        destination.setGravity(Gravity.CENTER_VERTICAL);
        destination.addView(iconAction(R.drawable.ic_back, getString(R.string.conv_back_to_threads), TEXT, BG, this::closeThread),
                new LinearLayout.LayoutParams(dp(42), dp(42)));
        ImageView mark = new ImageView(this);
        mark.setImageResource(networkLogo(network));
        mark.setColorFilter(networkColor(network));
        mark.setContentDescription(network.title);
        destination.addView(mark, new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout identification = column();
        identification.setPadding(dp(10), 0, dp(6), 0);
        chatHeading = label("", 16, TEXT, true);
        chatHeading.setMaxLines(1);
        chatHeading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        peerStatus = label("", 11, DIM, false);
        peerSignal = label("", 11, DIM, false);
        peerStatus.setMaxLines(1);
        peerSignal.setMaxLines(1);
        peerSignal.setPadding(dp(6), 0, 0, 0);
        identification.addView(chatHeading);
        LinearLayout status = row();
        status.addView(peerStatus);
        status.addView(peerSignal, new LinearLayout.LayoutParams(0, -2, 1));
        identification.addView(status);
        identification.setOnClickListener(view -> {
            if (BROADCAST.equals(peer)) groupOptions();
            else contactDetails(network, peer);
        });
        identification.setFocusable(true);
        destination.addView(identification, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = label("⋯", 22, TEXT, true);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription(getString(R.string.conv_options));
        more.setBackground(ripple(shape(BG, BG, 20)));
        more.setOnClickListener(v -> conversationOptions());
        destination.addView(more, new LinearLayout.LayoutParams(dp(42), dp(42)));
        top.addView(destination);
        platformBanner = row();
        platformBanner.setVisibility(View.GONE);
        LinearLayout.LayoutParams bannerSpace = new LinearLayout.LayoutParams(-1, -2);
        bannerSpace.setMargins(dp(10), dp(4), dp(10), dp(2));
        top.addView(platformBanner, bannerSpace);
        addDivider(top, 8, 2, 0);
        body.addView(top);

        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatItems = column();
        chatItems.setPadding(dp(14), dp(5), dp(14), dp(10));
        chatScroll.addView(chatItems);
        FrameLayout chatFrame = new FrameLayout(this);
        chatFrame.addView(chatScroll, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams jumpPlace = new FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM | Gravity.END);
        jumpPlace.setMargins(0, 0, dp(12), dp(10));
        chatFrame.addView(jumpButton(), jumpPlace);
        body.addView(chatFrame, new LinearLayout.LayoutParams(-1, 0, 1));
        chatScroll.setOnScrollChangeListener((v, x, y, px, py) -> {
            chatScrollY = y;
            chatAutoScroll = chatItems.getHeight() - chatScroll.getHeight() - y < dp(100);
            markVisibleRead();
        });
        // When the keyboard, header or tab bar change the conversation's height, what was at its bottom edge stays
        // there (as in messaging apps), instead of the top staying put and the newest messages going under the composer.
        chatScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int before = ob - ot, after = b - t;
            if (before <= 0 || before == after || chatItems == null) return;
            boolean atEnd = chatItems.getHeight() - before - chatScrollY < dp(100) || v.getScrollY() >= chatItems.getHeight() - after;
            v.scrollTo(0, atEnd ? chatItems.getHeight() : Math.max(0, chatScrollY + before - after));
            chatScrollY = v.getScrollY();
        });
        chatSignature = "";

        LinearLayout editor = row();
        editor.setGravity(Gravity.BOTTOM);
        editor.setPadding(dp(14), dp(9), dp(14), dp(10));
        editor.setBackgroundColor(PANEL);
        composer = field(getString(R.string.conv_message_hint), "");
        composer.setSingleLine(false);
        composer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        composer.setMaxLines(4);
        composer.setMinHeight(dp(50));
        composer.setPadding(dp(16), dp(12), dp(16), dp(12));
        composer.setBackground(shape(BG, LINE, 24));
        emojiButton = iconAction(R.drawable.ic_emoji, getString(R.string.conv_emojis), DIM, PANEL, () -> { });
        emojiButton.setPadding(dp(9), dp(12), dp(9), dp(12));
        emojiButton.setOnClickListener(this::showEmojis);
        editor.addView(emojiButton, new LinearLayout.LayoutParams(dp(42), dp(50)));
        editor.addView(composer, new LinearLayout.LayoutParams(0, -2, 1));
        locationButton = iconAction(R.drawable.ic_location, getString(R.string.conv_share_location), DIM, PANEL, this::locationSource);
        locationButton.setPadding(dp(9), dp(12), dp(9), dp(12));
        editor.addView(locationButton, new LinearLayout.LayoutParams(dp(42), dp(50)));
        imageButton = iconAction(R.drawable.ic_image, getString(R.string.conv_send_image), DIM, PANEL, this::imageSource);
        imageButton.setPadding(dp(9), dp(12), dp(9), dp(12));
        editor.addView(imageButton, new LinearLayout.LayoutParams(dp(42), dp(50)));
        editorRow = composerEditor(editor);
        composeButton = iconAction(R.drawable.ic_mic, getString(R.string.conv_record_audio), ON_ACCENT, ACCENT, this::compose);
        composeButton.setTooltipText(null);
        composeButton.setOnLongClickListener(view -> holdToRecord());
        composeButton.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (holdingMic && (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL)) {
                view.getParent().requestDisallowInterceptTouchEvent(false);
                if (action == android.view.MotionEvent.ACTION_UP) view.setPressed(false);
                stopCapture();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams composeSize = new LinearLayout.LayoutParams(dp(50), dp(50));
        composeSize.setMarginStart(dp(8));
        editor.addView(composeButton, composeSize);
        previewPanel = buildPreviewPanel();
        composer.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { updateComposer(); mentionSuggestions(); }
            @Override public void afterTextChanged(Editable text) { }
        });
        replyBar = row();
        replyBar.setPadding(dp(14), 0, dp(10), 0);
        replyBar.setBackgroundColor(RAISED);
        replyText = label("", 12, ACCENT, true);
        replyText.setMaxLines(2);
        replyBar.addView(replyText, new LinearLayout.LayoutParams(0, -2, 1));
        replyBar.addView(iconAction(R.drawable.ic_cancel, getString(R.string.conv_cancel_reply), DIM, RAISED, () -> {
            replying = null;
            refreshReply();
        }), new LinearLayout.LayoutParams(dp(48), dp(48)));
        body.addView(replyBar);
        refreshReply();
        body.addView(previewPanel);
        selectionBar = buildSelectionBar();
        body.addView(selectionBar);
        codecMenu = column();
        codecMenu.setPadding(dp(10), dp(8), dp(10), dp(4));
        codecMenu.setBackgroundColor(PANEL);
        codecMenu.setVisibility(View.GONE);
        body.addView(codecMenu);
        chatEditor = editor;
        openBanner = column();
        openBanner.setVisibility(View.GONE);
        openBanner.setTag("");
        body.addView(openBanner);
        offlineBar = column();
        offlineBar.setVisibility(View.GONE);
        offlineBar.setTag("");
        body.addView(offlineBar);
        body.addView(editor);
        renderSendState();
        updateComposer();
        refreshSelectionBar();
        if (capture != null) handler.post(recordingTick);
    }

    /**
     * Messages to a contact leave only through the radio of its protocol. With that radio away the composer gives way
     * to "Rádio X desconectado · envio indisponível" with Reconectar; "Escrever para a fila" brings the composer back
     * for messages that wait and leave when the radio returns.
     */
    private void renderSendState() {
        if (offlineBar == null || chatEditor == null || !threadOpen) return;
        boolean ready = radioReady(network), configured = radioConfigured(network);
        RadioSession session = radio(network);
        boolean connecting = !ready && session != null && !session.stopped;
        String state = ready ? "ready" : (queueAnyway ? "queue" : "off") + connecting + configured + network;
        if (!state.equals(offlineBar.getTag())) {
            offlineBar.setTag(state);
            offlineBar.removeAllViews();
            offlineBar.setVisibility(ready ? View.GONE : View.VISIBLE);
            if (!ready) {
                offlineBar.setBackgroundColor(PANEL);
                offlineBar.setPadding(dp(14), dp(10), dp(14), dp(queueAnyway ? 0 : 12));
                LinearLayout line = row();
                line.setGravity(Gravity.CENTER_VERTICAL);
                ImageView logo = new ImageView(this);
                logo.setImageResource(networkLogo(network));
                logo.setColorFilter(networkColor(network));
                logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(16), dp(16));
                logoSize.setMarginEnd(dp(8));
                line.addView(logo, logoSize);
                String title = connecting ? getString(R.string.conv_radio_reconnecting, network.title)
                        : getString(R.string.conv_radio_disconnected, network.title);
                TextView text = label(queueAnyway ? getString(R.string.conv_offline_queued, title)
                        : getString(R.string.conv_offline_unavailable, title), 13, queueAnyway ? DIM : TEXT, !queueAnyway);
                text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                line.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                if (queueAnyway) {
                    TextView again = label(configured ? getString(R.string.conv_reconnect) : getString(R.string.conv_connect), 13, ACCENT, true);
                    again.setPadding(dp(10), dp(8), dp(4), dp(8));
                    again.setBackground(ripple(shape(PANEL, PANEL, 10)));
                    again.setOnClickListener(v -> reconnectRadio(network));
                    line.addView(again);
                }
                offlineBar.addView(line);
                if (!queueAnyway) {
                    TextView why = label(getString(R.string.conv_offline_why, network.title), 12, DIM, false);
                    why.setPadding(0, dp(4), 0, dp(8));
                    offlineBar.addView(why);
                    LinearLayout buttons = row();
                    Button again = action(configured ? getString(R.string.conv_reconnect) : getString(R.string.conv_connect_radio), true, () -> reconnectRadio(network));
                    Button queue = action(getString(R.string.conv_write_to_queue), false, () -> {
                        queueAnyway = true;
                        renderSendState();
                        if (composer != null) composer.requestFocus();
                    });
                    weight(buttons, again);
                    weight(buttons, queue);
                    offlineBar.addView(buttons);
                }
            }
        }
        chatEditor.setVisibility(selectingMessages || !ready && !queueAnyway ? View.GONE : View.VISIBLE);
        renderOpenBanner();
    }

    /**
     * MeshCore private conversation with someone whose radio may not keep this one: asks to save a sender who wrote
     * through #meshunity, says when the conversation goes through that channel, or that the other app needs this radio
     * saved (both radios must keep each other).
     */
    private void renderOpenBanner() {
        if (openBanner == null) return;
        String kind = "";
        String name = peer == null ? "" : nodeName(network, peer);
        if (mesh != null && network == Wire.Network.MESHCORE && peer != null && !BROADCAST.equals(peer)
                && !prefs.getBoolean("open-hide:" + peer, false)) {
            int route = mesh.openRoute(network, peer);
            if (mesh.openRequest(network, peer) != null) kind = "ask";
            else if (mesh.openNote(network, peer) != null) kind = "note";
            else if (route == 1) kind = "open:" + mesh.openProblem(network);
            else if (route == 2) kind = "other";
        }
        String signature = kind + name;
        if (signature.equals(openBanner.getTag())) return;
        openBanner.setTag(signature);
        openBanner.removeAllViews();
        openBanner.setVisibility(kind.isEmpty() ? View.GONE : View.VISIBLE);
        if (kind.isEmpty()) return;
        LinearLayout box = column();
        box.setPadding(dp(12), dp(8), dp(6), dp(8));
        box.setBackground(shape(RAISED, LINE, 14));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        String title, detail;
        if (kind.equals("ask")) {
            title = getString(R.string.conv_open_ask_title, name);
            detail = getString(R.string.conv_open_ask_detail, name, OpenDirect.CHANNEL);
        } else if (kind.equals("note")) {
            title = getString(R.string.conv_open_note_title, name);
            detail = getString(R.string.conv_open_note_detail);
        } else if (kind.startsWith("open:")) {
            String problem = kind.substring(5);
            title = getString(R.string.conv_open_route_title);
            String through = getString(R.string.conv_open_route_detail, name, OpenDirect.CHANNEL);
            detail = "null".equals(problem) ? through : getString(R.string.conv_open_route_unavailable, through, problem);
        } else {
            title = getString(R.string.conv_open_other_title, name);
            detail = getString(R.string.conv_open_other_detail, name);
        }
        head.addView(label(title, 14, kind.equals("other") ? RECORDING : TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (!kind.equals("ask")) {
            head.addView(iconAction(R.drawable.ic_cancel, getString(R.string.conv_hide_notice), DIM, RAISED, () -> {
                prefs.edit().putBoolean("open-hide:" + peer, true).apply();
                renderOpenBanner();
            }), new LinearLayout.LayoutParams(dp(36), dp(36)));
        }
        box.addView(head);
        TextView text = label(detail, 12, DIM, false);
        text.setPadding(0, dp(2), dp(6), dp(4));
        box.addView(text);
        LinearLayout buttons = row();
        if (kind.equals("ask")) {
            weight(buttons, action(getString(R.string.conv_save_on_radio), true, () -> openAction(network, peer, "save")));
            weight(buttons, action(getString(R.string.action_not_now), false, () -> openAction(network, peer, "decline")));
        } else if (kind.equals("other")) {
            weight(buttons, action(getString(R.string.conv_send_advert), false, () -> openAction(network, peer, "advert")));
            weight(buttons, action(getString(R.string.conv_my_qr), false, () -> openAction(network, peer, "qr")));
        }
        if (buttons.getChildCount() > 0) box.addView(buttons);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.setMargins(dp(10), dp(4), dp(10), dp(4));
        openBanner.addView(box, place);
    }

    /** Answers of the MeshCore banner and notifications. */
    private void openAction(Wire.Network net, String target, String act) {
        if (mesh == null || target == null) return;
        switch (act) {
            case "save":
                mesh.acceptOpen(net, target);
                say(getString(R.string.conv_saving_on_radio, nodeName(net, target), net.title));
                break;
            case "decline":
                mesh.declineOpen(net, target);
                break;
            case "advert":
                mesh.sendAdvert(net, ok -> runOnUiThread(() -> say(ok ? getString(R.string.conv_advert_sent)
                        : getString(R.string.conv_advert_connect, net.title))));
                break;
            case "qr":
                radioIdentity(net);
                break;
            default:
                return;
        }
        if (openBanner != null) openBanner.setTag("");
        refresh();
    }

    private static final String[] EMOJIS = {
            "😀", "😂", "🙂", "😉", "😍", "😎", "🤔", "😅", "😢", "😡", "🙏", "👍", "👎", "👌", "👋", "👏",
            "💪", "🤝", "❤️", "🔥", "✅", "❌", "⚠️", "❓", "📍", "📡", "🔋", "📶", "🛰️", "🗺️", "🏠", "🚗",
            "⛰️", "🌧️", "☀️", "🌙", "⏰", "📞", "🆘", "🚑", "🍺", "☕", "🎉", "👀", "💬", "🤙", "🙌", "😴"};

    /** Emoji shortcut beside the text field; recently used emojis come first. */
    private void showEmojis(View anchor) {
        String[] recent = prefs.getString("recent-emoji", "").isEmpty() ? new String[0] : prefs.getString("recent-emoji", "").split(" ");
        java.util.LinkedHashSet<String> ordered = new java.util.LinkedHashSet<>(java.util.Arrays.asList(recent));
        ordered.addAll(java.util.Arrays.asList(EMOJIS));
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(8);
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        android.widget.PopupWindow popup = new android.widget.PopupWindow(this);
        for (String emoji : ordered) {
            TextView key = label(emoji, 24, TEXT, false);
            key.setGravity(Gravity.CENTER);
            key.setContentDescription(emoji);
            key.setBackground(ripple(shape(PANEL, PANEL, 10)));
            key.setOnClickListener(view -> {
                int start = Math.max(0, composer.getSelectionStart()), end = Math.max(0, composer.getSelectionEnd());
                composer.getText().replace(Math.min(start, end), Math.max(start, end), emoji);
                List<String> updated = new ArrayList<>();
                updated.add(emoji);
                for (String item : recent) if (!item.equals(emoji) && updated.size() < 8) updated.add(item);
                prefs.edit().putString("recent-emoji", String.join(" ", updated)).apply();
            });
            android.widget.GridLayout.LayoutParams size = new android.widget.GridLayout.LayoutParams();
            size.width = dp(42);
            size.height = dp(44);
            grid.addView(key, size);
        }
        ScrollView content = scroll(grid);
        content.setBackground(shape(PANEL, LINE, 18));
        popup.setContentView(content);
        popup.setWidth(dp(8 * 42 + 18));
        popup.setHeight(dp(5 * 44 + 18));
        popup.setFocusable(true);
        popup.setOutsideTouchable(true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        popup.setElevation(dp(8));
        popup.showAsDropDown(anchor, 0, -dp(5 * 44 + 18) - anchor.getHeight() - dp(6));
    }

    /** Meshtastic / MeshCore / Híbrido selector with each platform's mark, shared by Conversas and Contatos. */
    private LinearLayout networkSwitch() {
        // A segmented control: its labels shrink to fit instead of stacking like a row of buttons.
        LinearLayout networks = new LinearLayout(this);
        networks.setGravity(Gravity.CENTER_VERTICAL);
        networks.setPadding(dp(3), dp(3), dp(3), dp(3));
        networks.setBackground(shape(PANEL, LINE, 16));
        for (Wire.Network item : Wire.Network.values()) {
            Button view = action(item.title, false, () -> switchNetwork(item));
            boolean selected = !hybrid && network == item;
            view.setSelected(selected);
            view.setBackground(ripple(shape(selected ? RAISED : PANEL, selected ? LINE : PANEL, 12)));
            view.setTextColor(selected ? networkColor(item) : DIM);
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(networkLogo(item), 0, 0, 0);
            view.setCompoundDrawableTintList(ColorStateList.valueOf(selected ? networkColor(item) : DIM));
            view.setCompoundDrawablePadding(dp(6));
            view.setGravity(Gravity.CENTER);
            fitSegment(view);
            networkBadges.put(item, segmentWithBadge(networks, view));
        }
        // Both protocols in one list: the two marks side by side.
        Button both = action(getString(R.string.conv_hybrid), false, this::switchHybrid);
        both.setSelected(hybrid);
        both.setBackground(ripple(shape(hybrid ? RAISED : PANEL, hybrid ? LINE : PANEL, 12)));
        both.setTextColor(hybrid ? TEXT : DIM);
        android.graphics.drawable.LayerDrawable marks = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                getDrawable(networkLogo(Wire.Network.MESHTASTIC)).mutate(), getDrawable(networkLogo(Wire.Network.MESHCORE)).mutate()});
        marks.getDrawable(0).setTint(hybrid ? MESHTASTIC_GREEN : DIM);
        marks.getDrawable(1).setTint(hybrid ? MESHCORE_BLUE : DIM);
        marks.setLayerSize(0, dp(14), dp(14));
        marks.setLayerSize(1, dp(14), dp(14));
        marks.setLayerInsetStart(1, dp(12));
        marks.setBounds(0, 0, dp(26), dp(14));
        both.setCompoundDrawablesRelative(marks, null, null, null);
        both.setCompoundDrawablePadding(dp(6));
        both.setGravity(Gravity.CENTER);
        both.setContentDescription(getString(R.string.conv_hybrid_desc));
        fitSegment(both);
        hybridBadge = segmentWithBadge(networks, both);
        // The badges sit on the segments' corners, over the selector's edge.
        networks.setClipChildren(false);
        networks.setClipToPadding(false);
        refreshUnreadBadges();
        return networks;
    }

    private void switchHybrid() {
        if (hybrid) return;
        pauseVoice();
        hybrid = true;
        prefs.edit().putBoolean("hybrid-view", true).apply();
        threadOpen = false;
        replying = null;
        drawPage();
        refresh();
        slideIn(1);
    }

    private void switchNetwork(Wire.Network item) {
        if (network == item && !hybrid) return;
        if (hybrid) {
            hybrid = false;
            prefs.edit().putBoolean("hybrid-view", false).apply();
        }
        pauseVoice();
        network = item;
        threadOpen = false;
        replying = null;
        drawPage();
        refresh();
        slideIn(item.ordinal() > 0 ? 1 : -1);
    }

    private int networkColor(Wire.Network net) { return net == Wire.Network.MESHTASTIC ? MESHTASTIC_GREEN : MESHCORE_BLUE; }

    private static int networkLogo(Wire.Network net) {
        return net == Wire.Network.MESHTASTIC ? R.drawable.ic_logo_meshtastic : R.drawable.ic_logo_meshcore;
    }

    /** Adds the "recording" strip that replaces the text field while the microphone is open. */
    private LinearLayout composerEditor(LinearLayout editor) {
        recordingRow = row();
        recordingRow.setMinimumHeight(dp(50));
        recordingRow.setPadding(dp(6), 0, dp(4), 0);
        ImageButton discard = iconAction(R.drawable.ic_delete, getString(R.string.conv_discard_recording), RECORDING, PANEL, this::discardVoice);
        recordingRow.addView(discard, new LinearLayout.LayoutParams(dp(44), dp(44)));
        recordingTimer = label("", 15, RECORDING, true);
        recordingTimer.setPadding(dp(8), 0, dp(8), 0);
        recordingTimer.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        recordingRow.addView(recordingTimer, new LinearLayout.LayoutParams(0, -2, 1));
        TextView codec = label("", 12, ACCENT, true);
        codec.setPadding(dp(10), dp(6), dp(10), dp(6));
        codec.setBackground(ripple(shape(RAISED, LINE, 12)));
        codec.setTag("codec");
        recordingRow.addView(codec);
        editor.addView(recordingRow, 1, new LinearLayout.LayoutParams(0, -2, 1));
        return editor;
    }

    /** Preview after recording, as in messaging apps: play/pause, seek bar, time; delete, continue, send. */
    private LinearLayout buildPreviewPanel() {
        LinearLayout panel = column();
        panel.setPadding(dp(14), dp(10), dp(14), dp(12));
        panel.setBackgroundColor(PANEL);
        previewInfo = label("", 12, DIM, false);
        previewInfo.setBackground(ripple(shape(PANEL, PANEL, 10)));
        previewInfo.setPadding(dp(4), dp(2), dp(4), dp(6));
        previewInfo.setOnClickListener(view -> chooseDraftCodec());
        panel.addView(previewInfo);
        LinearLayout playback = row();
        previewPlay = iconAction(R.drawable.ic_play_voice, getString(R.string.conv_play_preview), TEXT, PANEL, this::togglePreview);
        playback.addView(previewPlay, new LinearLayout.LayoutParams(dp(48), dp(48)));
        previewSeek = new VoiceWave(this, ACCENT, withAlpha(TEXT, 0.35f));
        previewSeek.setContentDescription(getString(R.string.conv_preview_position));
        previewSeek.onSeek(fraction -> {
            int value = (int) (fraction * draftMillis());
            if (previewPlayer != null) previewPlayer.seekTo(value);
            previewTime.setText(Pcm.clock(value) + "/" + Pcm.clock(draftMillis()));
        });
        LinearLayout.LayoutParams waveSize = new LinearLayout.LayoutParams(0, dp(34), 1);
        waveSize.setMargins(dp(6), 0, dp(6), 0);
        playback.addView(previewSeek, waveSize);
        previewTime = label("00:00/00:00", 15, TEXT, true);
        previewTime.setPadding(dp(6), 0, dp(4), 0);
        playback.addView(previewTime);
        panel.addView(playback);
        LinearLayout actions = row();
        actions.setPadding(0, dp(8), 0, 0);
        ImageButton delete = iconAction(R.drawable.ic_delete, getString(R.string.conv_delete_recording), RECORDING, RAISED, this::discardVoice);
        actions.addView(delete, new LinearLayout.LayoutParams(dp(52), dp(52)));
        Button resume = action(getString(R.string.action_continue), false, this::continueRecording);
        resume.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_mic, 0, 0, 0);
        resume.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
        resume.setContentDescription(getString(R.string.conv_continue_recording));
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(0, dp(52), 1);
        middle.setMargins(dp(10), 0, dp(10), 0);
        actions.addView(resume, middle);
        ImageButton send = iconAction(R.drawable.ic_send, getString(R.string.conv_send_audio), ON_ACCENT, ACCENT, this::sendDraft);
        actions.addView(send, new LinearLayout.LayoutParams(dp(52), dp(52)));
        panel.addView(actions);
        return panel;
    }

    /**
     * Send button tap: sends text, stops a recording, or opens the codec menu above the text field, where a pick
     * only changes the default codec. Holding the button records with that default ({@link #holdToRecord}).
     */
    private void compose() {
        if (isRecording()) stopCapture();
        else if (composer.length() != 0) sendText();
        else if (codecMenu != null && codecMenu.getVisibility() == View.VISIBLE) closeCodecMenu();
        else openCodecMenu();
    }

    /** Long press on the microphone: records with the default codec until the finger is lifted. */
    private boolean holdToRecord() {
        if (isRecording() || composer.length() != 0) return false;
        closeCodecMenu();
        if (!startCapture()) return true;
        holdingMic = true;
        composeButton.getParent().requestDisallowInterceptTouchEvent(true);
        composeButton.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        updateComposer();
        return true;
    }

    private boolean isRecording() { return capture != null; }

    private boolean draftHere() {
        return draftPcm != null && draftNetwork == network && peer.equals(draftPeer) && channel == draftChannel;
    }

    /** True when the radio's energy plan keeps voice on the most efficient codec only (Economia profile). */
    private boolean lightVoice(Wire.Network net) {
        return mesh != null && net != null && mesh.plan(net).lightVoice;
    }

    /** The ready codec that sends the fewest bytes per second (Codec2 700 on any phone that loads Codec2). */
    private VoiceCodec lightestCodec() {
        VoiceCodec best = VoiceCodec.CODEC2_700;
        int bestRate = Integer.MAX_VALUE;
        for (VoiceCodec codec : VoiceCodec.SENDABLE) {
            if (!modelReady(codec)) continue;
            int rate = codec.byteRate();
            if (rate < bestRate) { best = codec; bestRate = rate; }
        }
        return best;
    }

    private void closeCodecMenu() {
        if (codecMenu == null) return;
        codecMenu.setVisibility(View.GONE);
        codecMenu.removeAllViews();
    }

    /** Horizontal codec menu above the text field. */
    private void openCodecMenu() {
        if (codecMenu == null) return;
        RadioSession active = radio(network);
        if (mesh == null || active == null || !active.ready) { say(getString(R.string.conv_connect_before_recording)); return; }
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null && composer != null) keyboard.hideSoftInputFromWindow(composer.getWindowToken(), 0);
        codecMenu.removeAllViews();
        boolean light = lightVoice(network);
        VoiceCodec lightest = light ? lightestCodec() : null;
        VoiceCodec chosen = light ? lightest : preferredCodec();
        LinearLayout codecs = row();
        VoiceCodec[] all = VoiceCodec.SENDABLE;
        for (int i = 0; i < all.length; i++) {
            VoiceCodec codec = all[i];
            boolean installed = modelReady(codec), blocked = light && codec != lightest;
            int byteRate = codec.byteRate();
            LinearLayout chip = column();
            chip.setGravity(Gravity.CENTER_HORIZONTAL);
            chip.setPadding(dp(4), dp(8), dp(4), dp(8));
            boolean selected = codec == chosen;
            chip.setBackground(ripple(shape(selected ? RAISED : BG, selected ? ACCENT : LINE, 14)));
            TextView title = label(codec.title, 13, selected ? ACCENT : TEXT, true);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setGravity(Gravity.CENTER);
            chip.addView(title, new LinearLayout.LayoutParams(-1, -2));
            String detail = blocked ? getString(R.string.conv_economy_profile) : !installed ? getString(R.string.conv_not_installed)
                    : codec == VoiceCodec.LYRA ? getString(R.string.conv_rate_lyra)
                    : codec == VoiceCodec.MIMI ? getString(R.string.conv_rate_mimi)
                    : codec == VoiceCodec.CODEC2 ? getString(R.string.conv_rate_codec2) : getString(R.string.conv_rate_codec2_700);
            TextView info = label(detail, 11, installed && !blocked ? DIM : RECORDING, false);
            info.setSingleLine(true);
            info.setGravity(Gravity.CENTER);
            chip.addView(info, new LinearLayout.LayoutParams(-1, -2));
            chip.setAlpha(blocked ? 0.4f : installed ? 1f : 0.7f);
            chip.setContentDescription(codec.title + ", " + detail + (selected ? ", " + getString(R.string.conv_default) : ""));
            chip.setOnClickListener(view -> {
                if (blocked) { say(getString(R.string.conv_economy_only, lightest.title)); return; }
                if (!installed) { codecMissing(codec); return; }
                prefs.edit().putString("voice-codec", codec.name()).apply();
                chooseCodec(codec);
            });
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) size.setMarginStart(dp(6));
            codecs.addView(chip, size);
        }
        codecMenu.addView(codecs, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = label(getString(R.string.conv_codec_menu_hint), 11, DIM, false);
        hint.setPadding(dp(2), dp(6), 0, 0);
        codecMenu.addView(hint);
        codecMenu.setVisibility(View.VISIBLE);
    }

    private void codecMissing(VoiceCodec codec) {
        if (codec != VoiceCodec.LYRA && codec != VoiceCodec.MIMI) { modelOptions(codec); return; }
        new FitDialog(this).setTitle(getString(R.string.conv_codec_missing_title))
                .setMessage(getString(R.string.conv_codec_missing_message, codec.title))
                .setPositiveButton(getString(R.string.conv_install), (dialog, which) -> { closeCodecMenu(); modelOptions(codec); })
                .setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    /** Makes the codec the default for the next recordings, without recording. */
    private void chooseCodec(VoiceCodec codec) {
        prefs.edit().putString("voice-codec", codec.name()).apply();
        closeCodecMenu();
        say(getString(R.string.conv_default_codec_set, codec.title));
    }

    private VoiceCodec preferredCodec() {
        return VoiceCodec.of(prefs.getString("voice-codec", VoiceCodec.CODEC2.name()));
    }

    private boolean modelReady(VoiceCodec codec) {
        if (codec == VoiceCodec.LYRA) return lyra.installed();
        if (codec == VoiceCodec.MIMI) return mimi.installed();
        if (codec == VoiceCodec.CODEC2 || codec == VoiceCodec.CODEC2_700) return Codec2.available();
        return false;
    }

    private void modelOptions(VoiceCodec codec) {
        if (codec == VoiceCodec.LYRA) lyraOptions();
        else if (codec == VoiceCodec.MIMI) mimiOptions();
        else if (codec.sendable) say(getString(R.string.conv_codec2_unavailable));
        else say(codec.title + ": " + codec.detail());
    }

    /** Longest clip, in seconds, the codec can send in one Voicetastic transfer on the conversation's link. */
    private int voiceLimit(VoiceCodec codec, Wire.Network net, String to) {
        RadioSession active = radio(net);
        if (mesh == null || active == null) return codec.maxSeconds;
        int frameLimit = mesh.voiceFrameLimit(active, BROADCAST.equals(to));
        if (frameLimit < Voice.HEADER + 16) return 0;
        return codec.linkLimit(frameLimit);
    }

    private boolean startCapture() {
        if (isRecording()) return false;
        if (draftPcm != null && !draftHere()) discardDraft();
        RadioSession active = radio(network);
        if (mesh == null || active == null || !active.ready) { say(getString(R.string.conv_connect_before_recording)); return false; }
        boolean group = BROADCAST.equals(peer);
        if (group && channel >= ManagedGroups.FIRST_CHANNEL) { say(getString(R.string.conv_closed_group_text_only)); return false; }
        if (group && !active.meshCoreGroupVoice()) { say(getString(R.string.conv_no_channel_datagrams)); return false; }
        VoiceCodec codec = draftPcm != null ? draftCodec : lightVoice(network) ? lightestCodec() : preferredCodec();
        if (!modelReady(codec)) {
            if (draftPcm == null) {
                say(getString(R.string.conv_model_missing_using_codec2, codec.title));
                codec = VoiceCodec.CODEC2;
            } else { modelOptions(codec); return false; }
        }
        int seconds = voiceLimit(codec, network, peer);
        if (seconds < 1) { say(getString(R.string.conv_link_too_small)); return false; }
        long remaining = seconds * 1000L - draftMillis();
        if (remaining < 500) { say(getString(R.string.conv_recording_at_max, seconds)); return false; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_PERMISSION);
            return false;
        }
        int source = prefs.getBoolean("voice-noise", false) ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : MediaRecorder.AudioSource.MIC;
        try {
            capture = new VoiceCapture(source, (int) remaining);
        } catch (IOException | RuntimeException error) {
            say(error instanceof IOException ? error.getMessage() : getString(R.string.conv_mic_unavailable));
            return false;
        }
        if (draftPcm == null) {
            draftNetwork = network;
            draftPeer = peer;
            draftChannel = channel;
            draftCodec = codec;
        }
        captureLimit = seconds * 1000L;
        pausePreview();
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null && composer != null) keyboard.hideSoftInputFromWindow(composer.getWindowToken(), 0);
        updateComposer();
        handler.removeCallbacks(recordingTick);
        handler.post(recordingTick);
        return true;
    }

    /** Stops the microphone and keeps what was recorded as a draft, shown in the preview panel. */
    private void stopCapture() {
        VoiceCapture current = capture;
        if (current == null) return;
        capture = null;
        holdingMic = false;
        lockedRecording = false;
        handler.removeCallbacks(recordingTick);
        short[] pcm;
        try { pcm = current.finish(); }
        catch (IOException error) { say(error.getMessage()); pcm = new short[0]; }
        if (draftPcm == null) draftRate = current.rate;
        else if (current.rate != draftRate) pcm = Pcm.resample(pcm, current.rate, draftRate);
        short[] merged = pcm;
        if (draftPcm != null) {
            merged = java.util.Arrays.copyOf(draftPcm, draftPcm.length + pcm.length);
            System.arraycopy(pcm, 0, merged, draftPcm.length, pcm.length);
        }
        if (merged.length < draftRate * 3 / 10) {
            discardDraft();
            say(getString(R.string.conv_recording_too_short));
        } else {
            draftPcm = merged;
            preparePreview();
        }
        updateComposer();
    }

    private void tickRecording() {
        VoiceCapture current = capture;
        if (current == null) return;
        if (current.full()) {
            stopCapture();
            say(getString(R.string.conv_max_time_reached));
            return;
        }
        if (recordingTimer != null) {
            recordingTimer.setText("●  " + Pcm.clock(draftMillis() + current.elapsedMillis()) + "/" + Pcm.clock(captureLimit)
                    + (lockedRecording ? "" : "   " + getString(R.string.conv_release_to_review)));
        }
        handler.postDelayed(recordingTick, 200);
    }

    private long draftMillis() { return draftPcm == null || draftRate == 0 ? 0 : draftPcm.length * 1000L / draftRate; }

    private void discardVoice() {
        VoiceCapture current = capture;
        capture = null;
        holdingMic = false;
        lockedRecording = false;
        handler.removeCallbacks(recordingTick);
        if (current != null) current.stop();
        discardDraft();
        updateComposer();
    }

    private void discardDraft() {
        releasePreview();
        draftPcm = null;
        draftNetwork = null;
        draftPeer = null;
        draftCodec = null;
    }

    /** Leaving the conversation keeps the draft, as messaging apps do; an open microphone is stopped. */
    private void pauseVoice() {
        stopCapture();
        pausePreview();
    }

    private void continueRecording() {
        if (!draftHere()) return;
        if (startCapture()) { lockedRecording = true; updateComposer(); }
    }

    private void sendDraft() {
        if (isRecording()) stopCapture();
        if (draftPcm == null || mesh == null) return;
        RadioSession active = radio(draftNetwork);
        if (active == null || !active.ready) { say(getString(R.string.conv_connect_before_sending, draftNetwork.title)); return; }
        if (mesh.encodingVoice()) { say(getString(R.string.conv_wait_compression)); return; }
        VoiceCodec codec = draftCodec;
        if (!modelReady(codec)) { modelOptions(codec); return; }
        short[] pcm = draftPcm;
        int rate = draftRate, ch = draftChannel;
        String to = draftPeer;
        LyraModel lyraModel = lyra;
        MimiModel mimiModel = mimi;
        int silence = prefs.getInt("voice-silence", VoiceAudio.SILENCE_PAUSES);
        discardDraft();
        updateComposer();
        followSent();
        say(getString(R.string.conv_sending_notice));
        mesh.sendEncoded(() -> VoiceAudio.encode(codec, pcm, rate, lyraModel, mimiModel, silence), active, to, ch);
    }

    private static String etaText(long millis) {
        long seconds = Math.max(1, (millis + 999) / 1000);
        return seconds < 60 ? seconds + " s" : seconds / 60 + " min " + (seconds % 60 < 10 ? "0" : "") + seconds % 60 + " s";
    }

    private void chooseDraftCodec() {
        if (draftPcm == null) return;
        VoiceCodec[] codecs = VoiceCodec.SENDABLE;
        String[] names = new String[codecs.length];
        int selected = 0;
        for (int i = 0; i < codecs.length; i++) {
            VoiceCodec codec = codecs[i];
            names[i] = codec.title + " · " + codec.detail() + (modelReady(codec) ? "" : " (" + getString(R.string.conv_not_installed) + ")");
            if (codec == draftCodec) selected = i;
        }
        new FitDialog(this).setTitle(getString(R.string.conv_draft_codec_title)).setSingleChoiceItems(names, selected, (dialog, which) -> {
            dialog.dismiss();
            VoiceCodec codec = codecs[which];
            if (lightVoice(draftNetwork) && codec != lightestCodec()) { say(getString(R.string.conv_economy_only, lightestCodec().title)); return; }
            if (!modelReady(codec)) { codecMissing(codec); return; }
            int seconds = voiceLimit(codec, draftNetwork, draftPeer);
            if (draftMillis() > seconds * 1000L + 250) {
                say(getString(R.string.conv_codec_link_limit, codec.title, seconds));
                return;
            }
            draftCodec = codec;
            prefs.edit().putString("voice-codec", codec.name()).apply();
            updatePreview();
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private String draftInfo() {
        if (draftPcm == null) return "";
        VoiceCodec codec = draftCodec;
        StringBuilder info = new StringBuilder(codec.title);
        int byteRate = codec.byteRate();
        info.append(" · ").append(String.format(Locale.ROOT, "%.1f", byteRate * 8 / 1000d).replace('.', ',')).append(" kbps");
        RadioSession active = radio(draftNetwork);
        if (mesh != null && active != null) {
            int frameLimit = mesh.voiceFrameLimit(active, BROADCAST.equals(draftPeer));
            if (frameLimit > Voice.HEADER) {
                int packets = Voice.fragments((int) (draftMillis() * byteRate / 1000) + 12, frameLimit);
                info.append(" · ").append(getResources().getQuantityString(R.plurals.conv_up_to_packets, packets, packets));
                // Compression on the phone (AI codecs run at a few times real time) plus one fragment per pacing slot.
                long encode = codec == VoiceCodec.LYRA ? draftMillis() / 2 + 500 : 300;
                info.append(" · ").append(getString(R.string.conv_send_in_about, etaText(encode + (long) packets * active.pacingMs())));
            }
        }
        return info.append("  ▾").toString();
    }

    private void preparePreview() {
        releasePreview();
        if (draftPcm == null) return;
        try {
            previewFile = File.createTempFile("draft-", ".wav", getCacheDir());
            Files.write(previewFile.toPath(), Pcm.wav(draftPcm, draftRate));
            MediaPlayer created = new MediaPlayer();
            try {
                created.setDataSource(previewFile.getPath());
                created.setOnCompletionListener(p -> { p.seekTo(0); updatePreview(); });
                created.prepare();
            } catch (IOException | RuntimeException error) {
                created.release();
                throw error;
            }
            previewPlayer = created;
            previewSeek.setPcm(draftPcm);
        } catch (IOException | RuntimeException error) {
            releasePreview();
        }
        updatePreview();
    }

    private void releasePreview() {
        handler.removeCallbacks(previewTick);
        if (previewPlayer != null) previewPlayer.release();
        previewPlayer = null;
        if (previewFile != null) previewFile.delete();
        previewFile = null;
    }

    private void pausePreview() {
        if (previewPlayer != null && previewPlayer.isPlaying()) previewPlayer.pause();
        handler.removeCallbacks(previewTick);
        updatePreview();
    }

    private void togglePreview() {
        if (previewPlayer == null) preparePreview();
        if (previewPlayer == null) { say(getString(R.string.conv_preview_unavailable)); return; }
        if (previewPlayer.isPlaying()) pausePreview();
        else {
            playRequest++;
            closePlayer();
            previewPlayer.start();
            handler.post(previewTick);
        }
        updatePreview();
    }

    private void tickPreview() {
        updatePreview();
        if (previewPlayer != null && previewPlayer.isPlaying()) handler.postDelayed(previewTick, 100);
    }

    private void updatePreview() {
        if (previewPanel == null || draftPcm == null) return;
        long total = draftMillis();
        boolean playingNow = previewPlayer != null && previewPlayer.isPlaying();
        int position = previewPlayer == null ? 0 : Math.min((int) total, previewPlayer.getCurrentPosition());
        previewSeek.setPcm(draftPcm);
        previewSeek.setProgress(total <= 0 ? 0 : position / (float) total);
        // At rest the timer shows the length against the codec limit (00:05/00:20); while playing, the position.
        long limit = voiceLimit(draftCodec, draftNetwork, draftPeer) * 1000L;
        previewTime.setText(playingNow || position > 0 ? Pcm.clock(position) + "/" + Pcm.clock(total)
                : Pcm.clock(total) + "/" + Pcm.clock(limit));
        previewPlay.setImageResource(playingNow ? R.drawable.ic_pause : R.drawable.ic_play_voice);
        previewPlay.setContentDescription(playingNow ? getString(R.string.conv_pause_preview) : getString(R.string.conv_play_preview));
        previewInfo.setText(draftInfo());
    }

    private void updateComposer() {
        if (composeButton == null) return;
        boolean recordingNow = isRecording();
        boolean draft = !recordingNow && draftHere();
        boolean text = composer.length() != 0;
        boolean closed = BROADCAST.equals(peer) && channel >= ManagedGroups.FIRST_CHANNEL;
        ManagedGroups.Group group = closed ? managedGroup(network, channel) : null;
        boolean writable = !closed || (group != null && group.state == ManagedGroups.ACTIVE);
        composeButton.setVisibility(closed && !text ? View.INVISIBLE : View.VISIBLE);
        composer.setEnabled(writable);
        composer.setHint(writable ? getString(R.string.conv_message_hint) : getString(R.string.conv_group_no_send));
        composer.setVisibility(recordingNow ? View.GONE : View.VISIBLE);
        if (emojiButton != null) emojiButton.setVisibility(recordingNow ? View.GONE : View.VISIBLE);
        if (locationButton != null) locationButton.setVisibility(recordingNow || text || !writable ? View.GONE : View.VISIBLE);
        if (imageButton != null) imageButton.setVisibility(recordingNow || text || !writable ? View.GONE : View.VISIBLE);
        if (recordingRow != null) {
            recordingRow.setVisibility(recordingNow ? View.VISIBLE : View.GONE);
            View chip = recordingRow.findViewWithTag("codec");
            if (chip instanceof TextView && draftCodec != null) ((TextView) chip).setText(draftCodec.title);
        }
        if (text || recordingNow || draft) closeCodecMenu();
        if (editorRow != null) editorRow.setVisibility(draft ? View.GONE : View.VISIBLE);
        if (previewPanel != null) previewPanel.setVisibility(draft && !selectingMessages ? View.VISIBLE : View.GONE);
        if (draft) updatePreview();
        int icon = recordingNow ? (holdingMic ? R.drawable.ic_mic : R.drawable.ic_stop) : text ? R.drawable.ic_send : R.drawable.ic_mic;
        String description = recordingNow ? getString(R.string.conv_stop_recording) : text ? getString(R.string.conv_send_message) : getString(R.string.conv_mic_hint);
        if (description.equals(composeButton.getContentDescription()) && icon == composeIcon) return;
        composeIcon = icon;
        composeButton.setImageResource(icon);
        composeButton.setContentDescription(description);
    }

    private void refreshChat() {
        if (chatHeading == null || chatItems == null) return;
        RadioSession radio = radio(network);
        boolean group = BROADCAST.equals(peer);
        String name = radio == null ? "" : radio.channels.getOrDefault(channel, "");
        String destination = group ? (channel >= ManagedGroups.FIRST_CHANNEL ? channelName(network, channel)
                : getString(R.string.conv_channel_number, channel) + (name.isEmpty() ? "" : " · " + name)) : nodeName(network, peer);
        chatHeading.setText(destination);
        renderPeerStatus();
        renderSendState();
        List<Store.Chat> list = mesh == null ? Collections.emptyList() : mesh.store.recent(network, peer, channel);
        List<String> ids = new ArrayList<>();
        for (Store.Chat chat : list) ids.add(chat.id);
        chatReactions = mesh == null ? Collections.emptyMap() : mesh.store.reactions(ids);
        chatBridged = mesh == null || !group ? Collections.emptyMap() : mesh.store.bridged(ids);
        StringBuilder signature = new StringBuilder(network.name()).append(peer).append(channel)
                .append(radio != null && radio.ready);
        for (Store.Chat chat : list) {
            String via = chatBridged.get(chat.id);
            if (via != null) signature.append("↪").append(via);
            signature.append(chat.id).append(chat.state).append(chat.delivery).append(chat.hops)
                    .append(nodeName(chat.net, chat.author)).append(chat.flags).append(chat.reaction).append(chat.rssi);
            List<String[]> others = chatReactions.get(chat.id);
            if (others != null) for (String[] other : others) signature.append(other[0]).append(other[1]);
        }
        // Closed group: member tags and the pins the group shares.
        ManagedGroups.Group closedGroup = mesh != null && group ? mesh.managed.at(network, channel) : null;
        groupTags = closedGroup == null ? Collections.emptyMap() : mesh.managed.tags(closedGroup);
        List<ManagedGroups.Pin> groupPins = closedGroup == null ? Collections.emptyList() : mesh.managed.pins(closedGroup);
        signature.append(groupTags);
        for (ManagedGroups.Pin shared : groupPins) signature.append(shared.chatId).append(shared.time);
        signature.append(selectingMessages).append(selectedMessages);
        if (signature.toString().equals(chatSignature)) { renderJump(); return; }
        chatSignature = signature.toString();
        progressViews.clear();
        String conversationKey = MessageNotifier.key(network, peer, channel);
        if (!conversationKey.equals(unreadKey) && mesh != null) {
            // The band marks what was unread when the conversation was opened and stays there while it is open.
            unreadKey = conversationKey;
            unreadAnchor = mesh.store.readMark(network, peer, channel);
            readUpTo = unreadAnchor;
            unreadPositioned = false;
            unreadAtOpen = 0;
            java.util.Set<String> writers = new java.util.HashSet<>();
            for (Store.Chat chat : list) if (!chat.outgoing && chat.time > unreadAnchor) { unreadAtOpen++; writers.add(chat.author); }
            unreadWriters = writers.size();
        }
        boolean following = System.currentTimeMillis() < followSentUntil;
        boolean scroll = chatAutoScroll || following;
        int previousY = chatScroll.getScrollY();
        chatItems.removeAllViews();
        voiceViews.clear();
        if (list.isEmpty()) {
            LinearLayout empty = card();
            empty.addView(label(getString(R.string.conv_no_messages), 17, TEXT, true));
            String[] gateway = mesh == null || group ? null : mesh.viaGateway(network, peer);
            empty.addView(label(radio != null && radio.ready ? getString(R.string.conv_empty_ready)
                    : gateway != null ? getString(R.string.conv_empty_via_gateway, network.title, gatewayName(gateway))
                    : getString(R.string.conv_empty_connect), 14, DIM, false));
            if ((radio == null || !radio.ready) && gateway == null) empty.addView(action(getString(R.string.conv_open_connections), false, () -> openPage(4)));
            chatItems.addView(empty, spaced(-2));
        }
        Collections.reverse(list);
        visibleChats.clear();
        Store.Chat pinned = null;
        for (Store.Chat chat : list) {
            visibleChats.put(chat.id, chat);
            if (chat.pinned()) pinned = chat;
        }
        selectedMessages.retainAll(visibleChats.keySet());
        Map<String, View> rows = new java.util.HashMap<>();
        if (pinned != null && !selectingMessages) {
            Store.Chat target = pinned;
            LinearLayout banner = row();
            banner.setGravity(Gravity.CENTER_VERTICAL);
            banner.setPadding(dp(12), dp(8), dp(12), dp(8));
            banner.setBackground(neonPanel(PANEL, 14));
            ImageView pin = new ImageView(this);
            pin.setImageResource(R.drawable.ic_pin);
            pin.setColorFilter(neonColor());
            banner.addView(pin, new LinearLayout.LayoutParams(dp(18), dp(18)));
            TextView pinText = label(getString(R.string.conv_pinned_banner, snippet(pinned.body, 90)), 13, TEXT, false);
            pinText.setMaxLines(1);
            pinText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            pinText.setPadding(dp(8), 0, 0, 0);
            banner.addView(pinText, new LinearLayout.LayoutParams(0, -2, 1));
            banner.setOnClickListener(v -> {
                View row = rows.get(target.id);
                if (row != null) { chatAutoScroll = false; chatScroll.smoothScrollTo(0, Math.max(0, row.getTop() - dp(12))); }
            });
            chatItems.addView(banner, spaced(-2));
        }
        if (!groupPins.isEmpty() && !selectingMessages) {
            // Pinned by the group (owner or admins): the same for every member, newest first.
            LinearLayout shared = column();
            shared.setPadding(dp(12), dp(8), dp(12), dp(8));
            shared.setBackground(neonPanel(PANEL, 14));
            for (ManagedGroups.Pin item : groupPins) {
                LinearLayout line = row();
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(0, dp(3), 0, dp(3));
                ImageView pin = new ImageView(this);
                pin.setImageResource(R.drawable.ic_pin);
                pin.setColorFilter(ACCENT);
                line.addView(pin, new LinearLayout.LayoutParams(dp(16), dp(16)));
                String who = item.author.isEmpty() ? "" : nodeName(network, item.author) + ": ";
                TextView words = label(who + item.excerpt, 13, TEXT, false);
                words.setMaxLines(1);
                words.setEllipsize(android.text.TextUtils.TruncateAt.END);
                words.setPadding(dp(8), 0, 0, 0);
                line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
                line.setContentDescription(getString(R.string.conv_pinned_in_group_desc, who + item.excerpt));
                line.setOnClickListener(v -> {
                    View row = rows.get(item.chatId);
                    if (row != null) { chatAutoScroll = false; chatScroll.smoothScrollTo(0, Math.max(0, row.getTop() - dp(12))); }
                    else new FitDialog(this).setTitle(getString(R.string.conv_pinned_in_group)).setMessage(who + item.excerpt)
                            .setNegativeButton(getString(R.string.action_close), null).show();
                });
                shared.addView(line);
            }
            chatItems.addView(shared, spaced(-2));
        }
        boolean groupThread = BROADCAST.equals(peer);
        // Beside the list (tablets) the conversation has only its own pane; very wide bubbles read badly.
        int max = Math.min((int) ((getResources().getDisplayMetrics().widthPixels - listPaneWidth) * .80), dp(640));
        // Opening a conversation: the newest messages are built first so the screen appears at once; the
        // older ones follow right after the opening animation, inserted above without moving the view.
        int generation = ++chatGeneration;
        String firstUnread = null;
        if (unreadAtOpen > 0) for (Store.Chat chat : list) if (!chat.outgoing && chat.time > unreadAnchor) { firstUnread = chat.id; break; }
        // With unread messages the whole conversation is built at once, so the view can open at the band.
        int deferred = firstUnread == null && scroll && list.size() > FIRST_MESSAGES ? list.size() - FIRST_MESSAGES : 0;
        unreadBand = null;
        int insertAt = chatItems.getChildCount();
        // The footer shows only the time; a separator names the day where it changes.
        java.util.Set<String> dayStarts = new java.util.HashSet<>();
        long previousDay = Long.MIN_VALUE;
        for (Store.Chat chat : list) {
            long day = dayOf(chat.time);
            if (day != previousDay) dayStarts.add(chat.id);
            previousDay = day;
        }
        for (int i = deferred; i < list.size(); i++) {
            if (dayStarts.contains(list.get(i).id)) chatItems.addView(daySeparator(list.get(i).time), spaced(-2));
            if (list.get(i).id.equals(firstUnread)) {
                unreadBand = unreadBand(groupThread);
                LinearLayout.LayoutParams edge = new LinearLayout.LayoutParams(-1, -2);
                edge.setMargins(-dp(14), dp(6), -dp(14), dp(8));
                chatItems.addView(unreadBand, edge);
            }
            chatItems.addView(messageRow(list.get(i), groupThread, max, rows), spaced(-2));
        }
        chatRows = rows;
        // Positioned before the first frame is drawn: the conversation never shows its top and then jumps. On opening
        // with unread messages it starts at the band, like other messaging apps; later rebuilds keep the place.
        View band = unreadBand;
        if (following) unreadPositioned = true;
        boolean toBand = band != null && !unreadPositioned;
        if (toBand) { unreadPositioned = true; chatAutoScroll = false; }
        scrollChatBeforeDraw(() -> toBand ? band.getTop() - dp(8) : scroll ? chatItems.getHeight() : previousY);
        chatScroll.post(this::markVisibleRead);
        if (deferred == 0) return;
        // A few older messages per frame, newest first, each batch inserted above the ones already shown.
        int[] pending = {deferred};
        Runnable batch = new Runnable() {
            @Override public void run() {
                if (generation != chatGeneration || chatItems == null || chatScroll == null) return;
                int fromBottom = chatItems.getHeight() - chatScroll.getScrollY();
                int end = pending[0], start = Math.max(0, end - 6);
                for (int i = end - 1; i >= start; i--) {
                    chatItems.addView(messageRow(list.get(i), groupThread, max, rows), insertAt, spaced(-2));
                    if (dayStarts.contains(list.get(i).id)) chatItems.addView(daySeparator(list.get(i).time), insertAt, spaced(-2));
                }
                pending[0] = start;
                scrollChatBeforeDraw(() -> generation == chatGeneration ? chatItems.getHeight() - fromBottom : chatScroll.getScrollY());
                if (start > 0) handler.postDelayed(this, 16);
            }
        };
        handler.postDelayed(batch, 260);
    }

    /**
     * Scrolls the conversation in the frame being prepared (after layout, before drawing), so rebuilt or newly
     * inserted messages appear already in place instead of being drawn once and then moved.
     */
    private void scrollChatBeforeDraw(java.util.function.IntSupplier target) {
        ScrollView view = chatScroll;
        if (view == null) return;
        view.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (view.getViewTreeObserver().isAlive()) view.getViewTreeObserver().removeOnPreDrawListener(this);
                if (chatScroll == view && chatItems != null) view.scrollTo(0, Math.max(0, target.getAsInt()));
                return true;
            }
        });
        view.invalidate();
    }

    // ---- Não lidas: faixa na conversa, botão de descer e marca de leitura ------------------------------------

    /** Conversation whose unread band was computed, the read mark when it was opened and what it held then. */
    private String unreadKey;
    private long unreadAnchor, readUpTo;
    private int unreadAtOpen, unreadWriters;
    private boolean unreadPositioned;
    private View unreadBand;
    private Map<String, View> chatRows = new java.util.HashMap<>();
    private View jump;
    private TextView jumpCount;

    /** Full-width strip before the first unread message: "3 mensagens não lidas" (· "2 pessoas" in groups). */
    private View unreadBand(boolean groupThread) {
        String text = unreadText(unreadAtOpen) + (groupThread && unreadWriters > 1 ? " · " + getResources().getQuantityString(R.plurals.conv_people, unreadWriters, unreadWriters) : "");
        TextView band = label(text, 12, ACCENT, true);
        band.setGravity(Gravity.CENTER);
        band.setPadding(0, dp(6), 0, dp(6));
        band.setBackground(shape(PANEL, LINE, 0));
        return band;
    }

    /** Round "go to the end" button over the conversation, with the count of unread messages below the screen. */
    private View jumpButton() {
        FrameLayout box = new FrameLayout(this);
        ImageView arrow = new ImageView(this);
        arrow.setImageResource(R.drawable.ic_back);
        arrow.setRotation(-90);
        arrow.setColorFilter(TEXT);
        arrow.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(PANEL);
        circle.setStroke(dp(1), LINE);
        arrow.setBackground(circle);
        box.addView(arrow, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.BOTTOM | Gravity.START));
        jumpCount = unreadBadge(1, false);
        box.addView(jumpCount, new FrameLayout.LayoutParams(-2, dp(20), Gravity.TOP | Gravity.END));
        box.setContentDescription(getString(R.string.conv_jump_latest));
        box.setOnClickListener(v -> {
            chatAutoScroll = true;
            if (chatScroll != null && chatItems != null) chatScroll.smoothScrollTo(0, chatItems.getHeight());
        });
        box.setVisibility(View.GONE);
        jump = box;
        return box;
    }

    /** Received messages of the open conversation that are still unread. */
    private int unreadBelow() {
        int count = 0;
        for (Store.Chat chat : visibleChats.values()) if (!chat.outgoing && chat.time > readUpTo) count++;
        return count;
    }

    private void renderJump() {
        if (jump == null || chatScroll == null || chatItems == null) return;
        boolean atEnd = chatScroll.getScrollY() + chatScroll.getHeight() >= chatItems.getHeight() - dp(24);
        int below = unreadBelow();
        jump.setVisibility(atEnd ? View.GONE : View.VISIBLE);
        jumpCount.setVisibility(below > 0 ? View.VISIBLE : View.GONE);
        jumpCount.setText(below > 99 ? "99+" : Integer.toString(below));
        jump.setContentDescription(below > 0 ? getString(R.string.conv_jump_latest_unread, unreadText(below)) : getString(R.string.conv_jump_latest));
    }

    /**
     * Messages count as read when they appear on screen (with the app in front), not merely when the conversation
     * opens: the mark moves to the newest received message whose top is visible, and the counters follow it.
     */
    private void markVisibleRead() {
        if (mesh == null || chatScroll == null || chatItems == null || !started || page != 0 || !threadOpen) { renderJump(); return; }
        int visibleBottom = chatScroll.getScrollY() + chatScroll.getHeight();
        long newest = readUpTo;
        for (Store.Chat chat : visibleChats.values()) {
            if (chat.outgoing || chat.time <= newest) continue;
            View row = chatRows.get(chat.id);
            if (row != null && row.getHeight() > 0 && row.getTop() + Math.min(row.getHeight(), dp(36)) <= visibleBottom) newest = chat.time;
        }
        if (newest > readUpTo) {
            readUpTo = newest;
            mesh.store.markRead(network, peer, channel, newest);
            if (unreadBelow() == 0) mesh.notifier.clear(MessageNotifier.key(network, peer, channel));
        }
        renderJump();
    }

    /** "1 mensagem não lida" / "5 mensagens não lidas". */
    private String unreadText(int count) {
        return getResources().getQuantityString(R.plurals.conv_unread_messages, count, count);
    }

    /** Round counter of unread messages: accent colour, grey when the conversation is muted; "99+" above 99. */
    private TextView unreadBadge(int count, boolean muted) {
        TextView badge = label(count > 99 ? "99+" : Integer.toString(count), 11, muted ? TEXT : ON_ACCENT, true);
        badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11);
        badge.setIncludeFontPadding(false);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(dp(20));
        badge.setPadding(dp(6), 0, dp(6), 0);
        badge.setBackground(shape(muted ? withAlpha(DIM, 0.45f) : ACCENT, muted ? withAlpha(DIM, 0.45f) : ACCENT, 10));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return badge;
    }

    /** Local calendar day of a time, as yyyymmdd. */
    private static long dayOf(long time) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(time);
        return c.get(java.util.Calendar.YEAR) * 10000L + (c.get(java.util.Calendar.MONTH) + 1) * 100L + c.get(java.util.Calendar.DAY_OF_MONTH);
    }

    /** What follows the first "•" of a stored message state, in the app's language ("12/40 fragmentos • faltam cerca de 30 s"). */
    private String stateDetail(String state) {
        String shown = StateText.show(this, state);
        int bullet = shown == null ? -1 : shown.indexOf('•');
        return bullet < 0 ? "" : shown.substring(bullet + 1).trim();
    }

    /** Weekday, day and month (this year) or day, month and year, in the app's language; Portuguese keeps its own patterns. */
    private java.text.SimpleDateFormat dayFormat(boolean thisYear) {
        return thisYear ? localDate("EEE, d 'de' MMM", "EEEdMMM") : localDate("d 'de' MMM 'de' yyyy", "dMMMyyyy");
    }

    /** Portuguese keeps the app's own pattern; other languages get Android's best pattern for the same fields. */
    private java.text.SimpleDateFormat localDate(String portuguese, String skeleton) {
        Locale here = getResources().getConfiguration().getLocales().get(0);
        if ("pt".equals(here.getLanguage())) return new java.text.SimpleDateFormat(portuguese, PT_BR);
        return new java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(here, skeleton), here);
    }

    /** "Hoje", "Ontem" or "seg., 7 de dez." centred between the messages of two days. */
    private View daySeparator(long time) {
        long day = dayOf(time), today = dayOf(System.currentTimeMillis());
        String text = day == today ? getString(R.string.conv_today) : day == dayOf(System.currentTimeMillis() - 86_400_000L) ? getString(R.string.conv_yesterday)
                : dayFormat(day / 10000 == today / 10000).format(new Date(time));
        LinearLayout holder = row();
        holder.setGravity(Gravity.CENTER);
        holder.setPadding(0, dp(6), 0, dp(4));
        TextView chip = label(text, 11, DIM, true);
        chip.setPadding(dp(10), dp(3), dp(10), dp(3));
        chip.setBackground(shape(PANEL, LINE, 10));
        holder.addView(chip);
        return holder;
    }

    /** Last scroll position of the conversation, read before a size change moves it. */
    private int chatScrollY;

    private static final int FIRST_MESSAGES = 10;
    private int chatGeneration;

    /** One message: bubble with text or voice, its actions, the reaction chip and the footer. */
    private LinearLayout messageRow(Store.Chat chat, boolean groupThread, int max, Map<String, View> rows) {
        LinearLayout outer = row();
        // Found by the drag that replies (replySwipe).
        outer.setTag(R.id.reply_chat, chat);
        outer.setGravity((chat.outgoing ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
        boolean picked = selectedMessages.contains(chat.id);
        Runnable toggle = () -> {
            if (!selectedMessages.remove(chat.id)) selectedMessages.add(chat.id);
            if (selectedMessages.isEmpty()) setSelecting(false);
            else { chatSignature = ""; refreshChat(); refreshSelectionBar(); }
        };
        if (selectingMessages) {
            ImageView box = new ImageView(this);
            box.setImageResource(picked ? R.drawable.ic_select : R.drawable.ic_square);
            box.setColorFilter(picked ? neonColor() : LINE);
            box.setAlpha(picked ? 1f : .8f);
            box.setContentDescription(picked ? getString(R.string.msg_selected) : getString(R.string.msg_not_selected));
            LinearLayout.LayoutParams boxSize = new LinearLayout.LayoutParams(dp(26), dp(26));
            boxSize.setMarginEnd(dp(8));
            if (chat.outgoing) outer.addView(box, boxSize);
            else outer.addView(box, 0, boxSize);
            outer.setOnClickListener(v -> toggle.run());
        }
        LinearLayout stack = column();
        stack.setGravity(chat.outgoing ? Gravity.END : Gravity.START);
        // Carried by a bridge from the other network ("↪ Ana (Meshtastic): text"): Ana is shown as the author, in
        // the colour of her network, and the radio of the bridge after her name.
        String[] carried = groupThread && chat.audio == null ? BridgeText.parse(chat.body) : null;
        String body = carried != null ? carried[2] : chat.body;
        if (groupThread && chat.outgoing && carried != null) {
            // Sent by this phone's bridge: whose message it carried, above the bubble.
            TextView author = label(getString(R.string.msg_bridge_author, carried[0], carried[1]), 12, DIM, false);
            author.setPadding(dp(6), 0, dp(6), dp(2));
            author.setMaxWidth(max);
            author.setSingleLine(true);
            author.setEllipsize(android.text.TextUtils.TruncateAt.END);
            stack.addView(author, new LinearLayout.LayoutParams(-2, -2));
        }
        if (groupThread && !chat.outgoing) {
            String memberTag = groupTags.get(chat.author);
            CharSequence who = memberTag == null ? nodeName(chat.net, chat.author) : nodeName(chat.net, chat.author) + " · " + memberTag;
            int whoColor = networkColor(chat.net);
            if (carried != null) {
                Wire.Network origin = carried[1].equals(Wire.Network.MESHCORE.title) ? Wire.Network.MESHCORE : Wire.Network.MESHTASTIC;
                android.text.SpannableStringBuilder named = new android.text.SpannableStringBuilder(carried[0]);
                int from = named.length();
                named.append("  ").append(getString(R.string.msg_bridge_via, nodeName(chat.net, chat.author)));
                named.setSpan(new android.text.style.ForegroundColorSpan(DIM), from, named.length(), 0);
                who = named;
                whoColor = networkColor(origin);
            }
            TextView author = label(who, 12, whoColor, true);
            author.setPadding(dp(6), 0, dp(6), dp(2));
            author.setMaxWidth(max);
            author.setSingleLine(true);
            author.setEllipsize(android.text.TextUtils.TruncateAt.END);
            stack.addView(author, new LinearLayout.LayoutParams(-2, -2));
        }
        LinearLayout bubble = card();
        // Rounded bubbles: received on the panel colour with a fine border, sent in blue without one.
        int fill = chat.outgoing ? OUTGOING : PANEL;
        bubble.setBackground(picked ? neonPanel(fill, 22) : shape(fill, chat.outgoing ? fill : LINE, 22));
        bubble.setPadding(dp(16), dp(10), dp(16), dp(10));
        CharSequence messageText = Mentions.clean(body);
        int quoteEnd = body.indexOf('\n');
        View quoteBlock = null;
        if (chat.audio == null && body.startsWith("> ") && quoteEnd > 2) {
            // A reply: the quote ("> excerpt" on the first line, as it travels) becomes a block at the top of the
            // bubble with who wrote the original, as in other messaging apps.
            quoteBlock = quoteBlock(chat, body.substring(2, quoteEnd).trim(), max - dp(32));
            messageText = Mentions.clean(body.substring(quoteEnd + 1));
            body = body.substring(quoteEnd + 1);
        }
        java.util.regex.Matcher invite = GROUP_LINK.matcher(body);
        String inviteLink = chat.audio == null && invite.find() ? invite.group() : null;
        // A contact link (both directions) is shown as a contact card; the raw link only when it cannot be read.
        java.util.regex.Matcher contact = ContactLink.IN_TEXT.matcher(messageText);
        String contactLink = chat.audio == null && inviteLink == null && contact.find() ? ContactLink.extract(messageText.toString(), contact) : null;
        ContactLink sharedContact = null;
        if (contactLink != null) {
            try { sharedContact = ContactLink.parse(contactLink, chat.net, "", ""); }
            catch (IOException | RuntimeException unreadable) { sharedContact = null; }
            int linkEnd = contact.start() + contactLink.length();
            if (sharedContact != null) {
                messageText = ContactLink.around(messageText.toString(), contact.start(), linkEnd, sharedContact);
            } else {
                android.text.SpannableString linked = new android.text.SpannableString(messageText);
                linked.setSpan(new android.text.style.ForegroundColorSpan(chat.outgoing ? ACCENT : BLUE), contact.start(), linkEnd, 0);
                linked.setSpan(new android.text.style.UnderlineSpan(), contact.start(), linkEnd, 0);
                messageText = linked;
            }
        }
        if (inviteLink != null) {
            // Closed-group invite: shown as a link that the app itself opens.
            android.text.SpannableString linked = new android.text.SpannableString(messageText);
            linked.setSpan(new android.text.style.ForegroundColorSpan(chat.outgoing ? ACCENT : BLUE), invite.start(), invite.end(), 0);
            linked.setSpan(new android.text.style.UnderlineSpan(), invite.start(), invite.end(), 0);
            messageText = linked;
        }
        messageText = mentionSpans(messageText, chat);
        if (quoteBlock != null) {
            LinearLayout.LayoutParams quoteSize = new LinearLayout.LayoutParams(-2, -2);
            quoteSize.bottomMargin = dp(6);
            bubble.addView(quoteBlock, quoteSize);
            bindMessageTouch(quoteBlock, chat, bubble, toggle);
        }
        TextView message = label(messageText, 16, TEXT, false);
        message.setMaxWidth(max - dp(32));
        double[] spot = chat.audio == null && inviteLink == null ? RadioPackets.location(chat.body) : null;
        if (spot != null) {
            View place = locationCard(chat, spot, max - dp(32));
            bubble.addView(place);
            bindMessageTouch(place, chat, bubble, toggle);
        } else if (!chat.outgoing && chat.audio == null && (chat.state.startsWith("Recebendo voz") || chat.state.startsWith("Voz incompleta"))) { // chave interna
            View arriving = arrivingVoice(chat);
            bubble.addView(arriving);
            bindMessageTouch(arriving, chat, bubble, toggle);
        } else if (chat.audio == null) {
            if (sharedContact == null || messageText.length() > 0) {
                bubble.addView(message);
                bindMessageTouch(message, chat, bubble, toggle);
            }
            if (inviteLink != null) {
                Button join = action(getString(R.string.msg_join_group), true, () -> joinGroup(inviteLink));
                join.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_person_add, 0, 0, 0);
                join.setCompoundDrawablePadding(dp(6));
                join.setCompoundDrawableTintList(ColorStateList.valueOf(ON_ACCENT));
                LinearLayout.LayoutParams joinSize = new LinearLayout.LayoutParams(-2, -2);
                joinSize.setMargins(0, dp(6), 0, 0);
                bubble.addView(join, joinSize);
            }
            if (sharedContact != null) {
                View card = contactCard(chat, sharedContact);
                LinearLayout.LayoutParams cardSize = new LinearLayout.LayoutParams(Math.min(max - dp(32), dp(300)), -2);
                if (messageText.length() > 0) cardSize.topMargin = dp(8);
                bubble.addView(card, cardSize);
                bindMessageTouch(card, chat, bubble, toggle);
            } else if (contactLink != null) {
                TextView invalid = label(getString(R.string.msg_contact_link_invalid), 12, RECORDING, false);
                invalid.setPadding(0, dp(6), 0, 0);
                bubble.addView(invalid);
            }
        } else {
            View voice = isImage(chat) ? imageBubble(chat, max - dp(32)) : voiceBubble(chat, max - dp(32));
            bubble.addView(voice);
            View progress = chat.outgoing && mesh != null && chat.delivery < 2 ? sendProgress(chat.id) : null;
            if (progress != null) bubble.addView(progress, new LinearLayout.LayoutParams(Math.min(max - dp(32), dp(280)), -2));
            bindMessageTouch(voice, chat, bubble, toggle);
        }
        bindMessageTouch(bubble, chat, bubble, toggle);

        boolean sending = chat.outgoing && chat.audio != null && mesh != null && mesh.sendingVoice(chat.id);
        boolean canRetry = chat.outgoing && deliveryFailed(chat);
        boolean offline = chat.outgoing && !canRetry && !sending && chat.delivery == 0 && radioOffline(chat);
        if (!selectingMessages) {
            // The state of the sending is in the footer under the bubble; only the audio's cancel stays inside.
            if (sending) bubble.addView(flatAccent(action(getString(R.string.msg_cancel_sending), false, () -> {
                mesh.stopVoice(chat);
                new FitDialog(this).setTitle(getString(R.string.msg_sending_cancelled))
                        .setMessage(getString(isImage(chat) ? R.string.msg_cancelled_image : R.string.msg_cancelled_audio))
                        .setPositiveButton(getString(R.string.action_remove), (dialog, which) -> mesh.deleteMessages(java.util.Collections.singletonList(chat.id)))
                        .setNegativeButton(getString(R.string.action_close), null).show();
            })));
        }
        stack.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        List<String[]> others = chatReactions.getOrDefault(chat.id, Collections.emptyList());
        if (!chat.reaction.isEmpty() || !others.isEmpty()) {
            // Everyone's reactions in one chip, the own one first: "👍 2  ❤️"; the border marks that you reacted.
            Map<String, Integer> counts = new java.util.LinkedHashMap<>();
            if (!chat.reaction.isEmpty()) counts.put(chat.reaction, 1);
            for (String[] other : others) counts.merge(other[1], 1, Integer::sum);
            StringBuilder shown = new StringBuilder();
            for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                if (shown.length() > 0) shown.append("  ");
                shown.append(entry.getKey());
                if (entry.getValue() > 1) shown.append(" ").append(entry.getValue());
            }
            TextView reaction = label(shown.toString(), 15, TEXT, false);
            reaction.setPadding(dp(7), dp(1), dp(7), dp(2));
            reaction.setBackground(shape(PANEL, chat.reaction.isEmpty() ? LINE : ACCENT, 12));
            reaction.setElevation(dp(2));
            reaction.setContentDescription(getString(R.string.msg_cd_reactions, shown));
            reaction.setOnClickListener(v -> reactionsOf(chat, others));
            LinearLayout.LayoutParams chip = new LinearLayout.LayoutParams(-2, -2);
            chip.setMargins(dp(10), -dp(9), dp(10), 0);
            stack.addView(reaction, chip);
        }
        TextView footer = label("", 11, DIM, false);
        footer.setText(messageFooter(chat));
        footer.setPadding(dp(6), dp(3), dp(6), 0);
        footer.setMaxWidth(max);
        fitOneLine(footer, max, 8);
        footer.setContentDescription(footer.getText().toString().replace("​", "").replace("✓✓", getString(R.string.msg_cd_delivered)).replace("✓", getString(R.string.msg_cd_sent))
                .replace("📌", getString(R.string.msg_cd_pinned)).replace("★", getString(R.string.msg_cd_favorite)).replace("−", getString(R.string.msg_cd_minus) + " ") + (chat.outgoing && chat.delivery == 0 && !deliveryFailed(chat) ? ", " + getString(R.string.msg_cd_pending) : ""));
        if (!selectingMessages && (!chat.outgoing || chat.delivery == 2)) {
            // The footer opens the path sheet: map from sender to recipient with the relays as stops.
            footer.setBackground(ripple(shape(0, 0, 8)));
            footer.setOnClickListener(v -> messagePathSheet(chat));
            footer.setContentDescription(getString(R.string.msg_cd_tap_path, footer.getContentDescription()));
        }
        if (!selectingMessages && !canRetry && receipts(chat)[1] > 0) {
            // Channel or group text with app receipts: the "👥 1/3" footer lists who confirmed and who did not.
            footer.setBackground(ripple(shape(0, 0, 8)));
            footer.setOnClickListener(v -> showReceipts(chat));
            footer.setContentDescription(getString(R.string.msg_cd_tap_receipts, footer.getContentDescription().toString().replace("​", "")));
        }
        if (!selectingMessages && (canRetry || offline)) {
            // The red legend explains itself when tapped.
            footer.setBackground(ripple(shape(0, 0, 8)));
            footer.setOnClickListener(v -> deliveryDetail(chat));
            footer.setContentDescription(getString(R.string.msg_cd_tap_reason, footer.getContentDescription()));
        }
        // Its own width: as a match_parent child of a wrap_content column it would be cut to the bubble's width.
        stack.addView(footer, new LinearLayout.LayoutParams(-2, -2));
        if (!selectingMessages && (canRetry || offline)) {
            // Option B: the action is a quiet link on its own line under the footer, not a button in the bubble.
            TextView retry = label(canRetry ? getString(R.string.msg_retry_link) : getString(R.string.msg_reconnect_link), 12, ACCENT, true);
            retry.setGravity(Gravity.CENTER_VERTICAL);
            retry.setMinHeight(dp(36));
            retry.setPadding(dp(6), 0, dp(6), 0);
            retry.setBackground(ripple(shape(0, 0, 8)));
            retry.setContentDescription(canRetry ? getString(R.string.msg_cd_retry) : getString(R.string.msg_reconnect_radio));
            retry.setOnClickListener(v -> {
                if (canRetry) { retryMessage(chat); return; }
                Wire.Network transmitter = chat.id.startsWith(chat.net.name() + ":gw:")
                        ? (chat.net == Wire.Network.MESHTASTIC ? Wire.Network.MESHCORE : Wire.Network.MESHTASTIC) : chat.net;
                if (mesh != null) mesh.retryOpenReconnect(transmitter);
                say(getString(R.string.msg_reconnecting_to, transmitter.title));
            });
            stack.addView(retry, new LinearLayout.LayoutParams(-2, -2));
        }
        outer.addView(stack, new LinearLayout.LayoutParams(-2, -2));
        rows.put(chat.id, outer);
        return outer;
    }

    private void addDivider(LinearLayout parent, int inset, int before, int after) {
        LinearLayout raster = column();
        for (int alpha : new int[]{24, 64, 232, 64, 24}) {
            View strip = new View(this);
            int color = (alpha << 24) | (ACCENT & 0xffffff);
            int soft = (alpha / 3 << 24) | (ACCENT & 0xffffff);
            strip.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0, soft, color, soft, 0}));
            raster.addView(strip, new LinearLayout.LayoutParams(-1, dp(1)));
        }
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.setMargins(dp(inset), dp(before), dp(inset), dp(after));
        parent.addView(raster, space);
    }

    // ---- Unread badges: red count of direct messages, a red dot when only groups wait, grey count on the Grupos tab ----

    private TextView navChatBadge, directTabBadge, groupsTabBadge, hybridBadge;
    private View navChatTab;
    private final Map<Wire.Network, TextView> networkBadges = new java.util.EnumMap<>(Wire.Network.class);
    private static final int ALERT_RED = 0xffe24b4a;

    /** Unread received messages of a network outside muted conversations: {direct, groups}. */
    private int[] unreadSummary(Wire.Network net) {
        int[] out = new int[2];
        if (mesh == null) return out;
        for (Map.Entry<String, Integer> entry : mesh.store.unreadCounts(net).entrySet()) {
            String key = entry.getKey();
            int cut = key.lastIndexOf(':');
            String peer = key.substring(0, cut);
            int channel = Integer.parseInt(key.substring(cut + 1));
            if (mesh.notifier.muted(MessageNotifier.key(net, peer, channel))) continue;
            out[BROADCAST.equals(peer) ? 1 : 0] += entry.getValue();
        }
        return out;
    }

    /** An unread badge, hidden until there is something to show; {@code ring} is the colour around it. */
    private TextView alertBadge(int ring) {
        TextView badge = new TextView(this);
        badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setIncludeFontPadding(false);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setTag(ring);
        badge.setVisibility(View.GONE);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Above the raised buttons it sits on (they draw over lower siblings), without a shadow of its own.
        badge.setOutlineProvider(null);
        badge.setTranslationZ(dp(12));
        return badge;
    }

    /** Place of a badge on a corner: top-right of its holder, moved by {@code dx}, {@code dy}. */
    private android.widget.FrameLayout.LayoutParams alertPlace(int dx, int dy) {
        android.widget.FrameLayout.LayoutParams place = new android.widget.FrameLayout.LayoutParams(-2, dp(18), Gravity.TOP | Gravity.END);
        place.setMargins(0, dy, -dx, 0);
        return place;
    }

    /** A segment of the network selector with a badge on its top-right corner. */
    private TextView segmentWithBadge(LinearLayout networks, Button segment) {
        android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
        holder.setClipChildren(false);
        holder.addView(segment, new android.widget.FrameLayout.LayoutParams(-1, -2));
        TextView badge = alertBadge(BG);
        holder.addView(badge, alertPlace(dp(3), -dp(9)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        networks.addView(holder, lp);
        return badge;
    }

    /** Shows {@code count} (red, or grey when {@code quiet}); a red dot when {@code dot} and the count is 0; else hides. */
    private void showAlert(TextView badge, int count, boolean dot, boolean quiet) {
        if (badge == null) return;
        if (count <= 0 && !dot) { badge.setVisibility(View.GONE); return; }
        int ring = badge.getTag() instanceof Integer ? (Integer) badge.getTag() : BG;
        int fill = quiet ? withAlpha(DIM, 0.45f) : ALERT_RED;
        GradientDrawable face = shape(fill, quiet ? fill : ring, 10);
        if (!quiet) face.setStroke(dp(2), ring);
        badge.setBackground(face);
        ViewGroup.LayoutParams lp = badge.getLayoutParams();
        if (count > 0) {
            badge.setText(count > 99 ? "99+" : Integer.toString(count));
            badge.setTextColor(quiet ? TEXT : 0xffffffff);
            badge.setMinWidth(dp(18));
            badge.setPadding(dp(5), 0, dp(5), 0);
            if (lp != null) { lp.width = -2; lp.height = dp(18); }
        } else {
            badge.setText("");
            badge.setMinWidth(0);
            badge.setPadding(0, 0, 0, 0);
            if (lp != null) { lp.width = dp(12); lp.height = dp(12); }
        }
        if (lp != null) badge.setLayoutParams(lp);
        badge.setVisibility(View.VISIBLE);
    }

    /** Recounts the unread messages and updates the badges of the tab bar, the network selector and the list tabs. */
    private void refreshUnreadBadges() {
        Map<Wire.Network, int[]> byNet = new java.util.EnumMap<>(Wire.Network.class);
        int direct = 0, groups = 0;
        for (Wire.Network net : Wire.Network.values()) {
            int[] summary = unreadSummary(net);
            byNet.put(net, summary);
            direct += summary[0];
            groups += summary[1];
        }
        showAlert(navChatBadge, direct, groups > 0, false);
        if (navChatTab != null) {
            navChatTab.setContentDescription(getString(R.string.tab_chats) + (direct + groups > 0 ? ", " + unreadText(direct + groups) : ""));
        }
        for (Map.Entry<Wire.Network, TextView> entry : networkBadges.entrySet()) {
            int[] summary = byNet.get(entry.getKey());
            showAlert(entry.getValue(), summary[0], summary[1] > 0, false);
        }
        showAlert(hybridBadge, direct, groups > 0, false);
        int[] shown = hybrid ? new int[]{direct, groups} : byNet.get(network);
        showAlert(directTabBadge, shown[0], false, false);
        showAlert(groupsTabBadge, shown[1], false, true);
    }

    private void chatTab(LinearLayout tabs, String name, boolean groups) {
        boolean selected = groupThreads == groups;
        LinearLayout tab = column();
        tab.setSelected(selected);
        tab.setContentDescription(name);
        tab.setFocusable(true);
        tab.setBackground(ripple(shape(BG, BG, 4)));
        tab.setOnClickListener(view -> switchThreadKind(groups));
        TextView title = label(name, 15, selected ? ACCENT : DIM, selected);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(dp(4), 0, dp(4), 0);
        shrinkToFit(title, 11);
        // Unread count beside the name: red for direct messages, grey for groups (many senders, less urgent).
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER);
        heading.addView(title, new LinearLayout.LayoutParams(-2, -2));
        TextView badge = alertBadge(BG);
        LinearLayout.LayoutParams badgeSize = new LinearLayout.LayoutParams(-2, dp(18));
        badgeSize.setMarginStart(dp(2));
        heading.addView(badge, badgeSize);
        if (groups) groupsTabBadge = badge; else directTabBadge = badge;
        tab.addView(heading, new LinearLayout.LayoutParams(-1, dp(42)));
        View indicator = new View(this);
        indicator.setBackgroundColor(selected ? ACCENT : LINE);
        tab.addView(indicator, new LinearLayout.LayoutParams(-1, dp(selected ? 3 : 1)));
        tabs.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
    }

    /** Opens the reply bar for this message, with the keyboard (menu "Responder" or the drag to the right). */
    private void startReply(Store.Chat chat) {
        if (isRecording()) discardVoice();
        replying = chat;
        refreshReply();
        composer.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(composer, InputMethodManager.SHOW_IMPLICIT);
    }

    // A message dragged from left to right: it follows the finger up to a point, a reply mark appears beside it and,
    // let go past 64 dp (the phone ticks there), the reply opens. A drag from the screen's left edge, or from outside
    // the messages, still goes back to the list (threadSwipe).
    private View replyRow;
    private Store.Chat replyChat;
    private boolean replyDrag, replyArmed;
    private android.graphics.drawable.GradientDrawable replyDisc;
    private android.graphics.drawable.Drawable replyGlyph;
    private android.graphics.drawable.LayerDrawable replyMark;
    private ViewGroup replyOverlayHost;

    private boolean replySwipe(android.view.MotionEvent event) {
        int action = event.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            replyRow = null;
            replyChat = null;
            replyDrag = false;
            replyArmed = false;
            if (!(page == 0 && threadOpen) || selectingMessages || holdingMic || lockedRecording || chatItems == null || body == null) return false;
            int[] at = new int[2];
            body.getLocationOnScreen(at);
            if (event.getRawX() - at[0] < dp(28)) return false;
            android.graphics.Rect bounds = new android.graphics.Rect();
            for (int i = 0; i < chatItems.getChildCount(); i++) {
                View child = chatItems.getChildAt(i);
                Object tag = child.getTag(R.id.reply_chat);
                if (tag instanceof Store.Chat && child.getGlobalVisibleRect(bounds) && bounds.contains((int) event.getRawX(), (int) event.getRawY())) {
                    replyRow = child;
                    replyChat = (Store.Chat) tag;
                    break;
                }
            }
            return false;
        }
        if (replyRow == null) return false;
        float dx = event.getX() - tabTouchX, dy = event.getY() - tabTouchY;
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop(), reach = dp(64);
        switch (action) {
            case android.view.MotionEvent.ACTION_MOVE: {
                if (!replyDrag) {
                    // Scrolling the conversation: not a reply.
                    if (Math.abs(dy) > slop * 2 && Math.abs(dy) > Math.abs(dx)) { replyRow = null; return false; }
                    if (!(dx > slop * 2 && dx > Math.abs(dy) * 2)) return false;
                    replyDrag = true;
                    cancelTouch(event);
                    showReplyMark();
                }
                float shift = Math.max(0, dx < reach ? dx : reach + (dx - reach) * .25f);
                shift = Math.min(shift, dp(96));
                replyRow.setTranslationX(shift);
                boolean armed = shift >= reach;
                if (armed && !replyArmed) replyRow.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                replyArmed = armed;
                placeReplyMark(replyRow, shift, armed);
                return true;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL: {
                View row = replyRow;
                Store.Chat chat = replyChat;
                boolean was = replyDrag, reply = action == android.view.MotionEvent.ACTION_UP && replyArmed;
                replyRow = null;
                replyDrag = false;
                replyArmed = false;
                if (!was) return false;
                hideReplyMark();
                row.animate().translationX(0).setDuration(170).start();
                if (reply && chat != null) startReply(chat);
                return true;
            }
            default:
                return replyDrag;
        }
    }

    private void showReplyMark() {
        hideReplyMark();
        replyDisc = new android.graphics.drawable.GradientDrawable();
        replyDisc.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        replyGlyph = getDrawable(R.drawable.ic_reply).mutate();
        replyMark = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{replyDisc, replyGlyph});
        replyMark.setLayerInset(1, dp(7), dp(7), dp(7), dp(7));
        replyOverlayHost = chatItems;
        replyOverlayHost.getOverlay().add(replyMark);
    }

    /** The mark sits in the gap the message leaves on its left, growing clearer as the drag nears the reply point. */
    private void placeReplyMark(View row, float shift, boolean armed) {
        if (replyMark == null) return;
        int size = dp(32), x = row.getLeft() + Math.max(dp(4), (int) (shift / 2) - size / 2), y = row.getTop() + row.getHeight() / 2 - size / 2;
        replyMark.setBounds(x, y, x + size, y + size);
        replyDisc.setColor(armed ? ACCENT : RAISED);
        replyGlyph.setTint(armed ? ON_ACCENT : ACCENT);
        replyMark.setAlpha((int) (255 * Math.min(1f, shift / dp(64))));
        replyMark.invalidateSelf();
        replyOverlayHost.invalidate();
    }

    private void hideReplyMark() {
        if (replyMark != null && replyOverlayHost != null) replyOverlayHost.getOverlay().remove(replyMark);
        replyMark = null;
    }

    // Open conversation dragged from left to right: the page follows the finger and goes back to the list.
    private boolean threadDrag, threadDragOff;
    private float threadDragSpeed, threadDragLastX;
    private long threadDragLastTime;

    private boolean threadSwipe(android.view.MotionEvent event) {
        // Beside the list (tablets) the conversation does not slide away: the list is already in view.
        if (listPaneWidth > 0) { threadDrag = false; return false; }
        int action = event.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            threadDrag = false;
            threadDragSpeed = 0;
            threadDragLastX = event.getX();
            threadDragLastTime = event.getEventTime();
            android.graphics.Rect bounds = new android.graphics.Rect();
            threadDragOff = !(page == 0 && threadOpen) || selectingMessages || holdingMic || lockedRecording || body == null
                    || !body.getGlobalVisibleRect(bounds) || !bounds.contains((int) event.getRawX(), (int) event.getRawY())
                    || SwipeBackLayout.horizontalControl(body, (int) event.getRawX(), (int) event.getRawY())
                    // Started on a message: that drag replies to it (replySwipe).
                    || replyRow != null;
            return false;
        }
        if (threadDragOff || body == null) return false;
        float dx = event.getX() - tabTouchX, dy = event.getY() - tabTouchY;
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        switch (action) {
            case android.view.MotionEvent.ACTION_MOVE:
                if (!threadDrag) {
                    if (!(dx > slop * 2 && dx > Math.abs(dy) * 2)) return false;
                    threadDrag = true;
                    cancelTouch(event);
                }
                long dt = Math.max(1, event.getEventTime() - threadDragLastTime);
                threadDragSpeed = (event.getX() - threadDragLastX) / dt;
                threadDragLastX = event.getX();
                threadDragLastTime = event.getEventTime();
                body.setTranslationX(Math.max(0, dx));
                return true;
            case android.view.MotionEvent.ACTION_UP:
                if (!threadDrag) return false;
                threadDrag = false;
                float moved = body.getTranslationX();
                if (moved > body.getWidth() / 3f || threadDragSpeed > 1.2f && moved > slop * 3) {
                    body.animate().translationX(body.getWidth()).setDuration(150).withEndAction(() -> {
                        body.setTranslationX(0);
                        if (page == 0 && threadOpen) closeThread();
                    }).start();
                } else body.animate().translationX(0).setDuration(160).start();
                return true;
            case android.view.MotionEvent.ACTION_CANCEL:
                if (!threadDrag) return false;
                threadDrag = false;
                body.animate().translationX(0).setDuration(160).start();
                return true;
            default:
                return threadDrag;
        }
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            tabTouchX = event.getX();
            tabTouchY = event.getY();
            replySwipe(event);
            threadSwipe(event);
        } else if (replySwipe(event) || threadSwipe(event)) {
            return true;
        } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP && page == 3 && settingsContent != null
                && settingsContent.isShown() && settingsQuery.trim().isEmpty()) {
            android.graphics.Rect bounds = new android.graphics.Rect();
            float x = event.getX() - tabTouchX, y = event.getY() - tabTouchY;
            View area = (View) settingsContent.getParent();
            int next = settingsTab + (x < 0 ? 1 : -1);
            if (area.getGlobalVisibleRect(bounds) && bounds.contains((int) tabTouchX, (int) tabTouchY)
                    && Math.abs(x) > dp(62) && Math.abs(x) > Math.abs(y) * 1.7 && next >= TAB_MESHTASTIC && next <= TAB_APP) {
                android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
                cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                openSettingsTab(next);
                return true;
            }
        } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP && (page == 0 && !threadOpen || page == 1)) {
            // Swipes: on the network selector and heading, Meshtastic ⇄ MeshCore; on the conversation list,
            // Mensagens Diretas ⇄ Grupos.
            android.graphics.Rect bounds = new android.graphics.Rect();
            float x = event.getX() - tabTouchX, y = event.getY() - tabTouchY;
            boolean sideways = Math.abs(x) > dp(62) && Math.abs(x) > Math.abs(y) * 1.7;
            // The selector's segments, left to right: Meshtastic, MeshCore, Híbrido. A swipe moves one segment.
            int current = hybrid ? 2 : network == Wire.Network.MESHTASTIC ? 0 : 1;
            int next = Math.max(0, Math.min(2, current + (x < 0 ? 1 : -1)));
            if (sideways && networkArea != null && networkArea.isShown() && networkArea.getGlobalVisibleRect(bounds)
                    && bounds.contains((int) tabTouchX, (int) tabTouchY) && next != current) {
                cancelTouch(event);
                if (next == 2) switchHybrid();
                else switchNetwork(next == 0 ? Wire.Network.MESHTASTIC : Wire.Network.MESHCORE);
                return true;
            }
            if (sideways && page == 0 && threadArea != null && threadArea.isShown() && threadArea.getGlobalVisibleRect(bounds)
                    && bounds.contains((int) tabTouchX, (int) tabTouchY) && (x < 0) != groupThreads) {
                cancelTouch(event);
                switchThreadKind(x < 0);
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private static final java.util.regex.Pattern GROUP_LINK = java.util.regex.Pattern.compile("meshunity://group/[A-Za-z0-9_/-]+");
    private String contactTypeName(ContactLink link) {
        if (link.net != Wire.Network.MESHCORE) return getString(R.string.msg_type_contact);
        switch (link.type) {
            case 2: return getString(R.string.msg_type_repeater);
            case 3: return getString(R.string.msg_type_room);
            case 4: return getString(R.string.msg_type_sensor);
            default: return getString(R.string.msg_type_contact);
        }
    }

    /**
     * A shared contact inside a conversation: name, protocol, type and key, with the action that fits it (add, open
     * or, for this radio's own link, its identity) and "Conversar" once the contact is saved.
     */
    private View contactCard(Store.Chat chat, ContactLink shared) {
        boolean own = isSelf(shared.net, shared.id);
        Store.Node known = own ? null : contact(shared.net, shared.id);
        boolean saved = known != null && known.saved;
        String title = !shared.name.isEmpty() ? shared.name : known != null ? known.label()
                : shared.net == Wire.Network.MESHTASTIC ? "!" + shared.id : shared.id;
        LinearLayout card = column();
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(shape(RAISED, LINE, 16));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView photo = avatar(title, 40, false);
        photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(photo, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout copy = column();
        copy.setPadding(dp(10), 0, 0, 0);
        TextView name = label(title, 15, TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(name);
        LinearLayout kind = row();
        kind.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(networkLogo(shared.net));
        logo.setColorFilter(networkColor(shared.net));
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(12), dp(12));
        logoSize.setMarginEnd(dp(5));
        kind.addView(logo, logoSize);
        String id = shared.net == Wire.Network.MESHTASTIC ? "!" + shared.id : shared.id;
        kind.addView(label(shared.net.title + " · " + contactTypeName(shared) + " · " + id, 12, DIM, false),
                new LinearLayout.LayoutParams(0, -2, 1));
        copy.addView(kind);
        head.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(head);
        String keyText = shared.key.length == 32
                ? getString(R.string.msg_key_short, Wire.hex(shared.key, 0, 4), Wire.hex(shared.key, 28, 4)) : getString(R.string.msg_no_public_key);
        TextView key = label(keyText, 11, DIM, false);
        key.setTypeface(Typeface.MONOSPACE);
        key.setPadding(0, dp(6), 0, 0);
        card.addView(key);
        if (own || saved) {
            card.addView(label(own ? getString(R.string.msg_own_radio, shared.net.title) : getString(R.string.msg_already_contact), 12,
                    own ? DIM : ACCENT, false));
        }
        LinearLayout buttons = row();
        buttons.setPadding(0, dp(8), 0, 0);
        String main = own ? getString(R.string.msg_view_identity) : saved ? getString(R.string.msg_open_contact) : chat.outgoing ? getString(R.string.msg_save_contact) : getString(R.string.msg_add_contact);
        Button act = action(main, !own && !saved, () -> {
            if (own) radioIdentity(shared.net);
            else if (saved) contactDetails(shared.net, shared.id);
            else importContact(shared);
        });
        act.setCompoundDrawablesRelativeWithIntrinsicBounds(own ? R.drawable.ic_qr : R.drawable.ic_person_add, 0, 0, 0);
        act.setCompoundDrawablePadding(dp(6));
        act.setCompoundDrawableTintList(ColorStateList.valueOf(!own && !saved ? ON_ACCENT : ACCENT));
        weight(buttons, act);
        if (saved) weight(buttons, action(getString(R.string.msg_chat_action), false, () -> startConversation(shared.net, shared.id)));
        card.addView(buttons);
        card.setContentDescription(getString(R.string.msg_cd_shared_contact, title, shared.net.title, contactTypeName(shared))
                + (own ? getString(R.string.msg_cd_suffix_own) : saved ? getString(R.string.msg_cd_suffix_saved) : ""));
        return card;
    }

    /** Opens the private conversation with a contact from anywhere: closes the pages on top and goes to Conversas. */
    private void startConversation(Wire.Network net, String id) {
        if (isSelf(net, id)) { say(getString(R.string.msg_own_radio_self)); return; }
        for (android.app.Dialog open : new ArrayList<>(openScreens)) if (open.isShowing()) open.dismiss();
        openScreens.clear();
        if (hybrid || network != net) network = net;
        choose(id, 0);
    }

    /** Full-screen pages now open (contact properties may sit on top of others). */
    private final List<android.app.Dialog> openScreens = new ArrayList<>();

    /** An icon at the right end of a page's top bar. */
    private void screenAction(Screen screen, int icon, String description, Runnable run) {
        if (screen.bar == null) return;
        ImageButton button = iconAction(icon, description, ACCENT, BG, run);
        button.setTooltipText(description);
        screen.bar.addView(button, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private void cancelTouch(android.view.MotionEvent event) {
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
        cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void switchThreadKind(boolean groups) {
        if (groupThreads == groups) return;
        groupThreads = groups;
        drawPage();
        refresh();
        slideIn(groups ? 1 : -1);
    }

    private void closeThread() {
        pauseVoice();
        replying = null;
        threadOpen = false;
        selectingMessages = false;
        selectedMessages.clear();
        drawPage();
        refresh();
        if (listPaneWidth == 0) slideIn(-1);
    }

    @Override public void onBackPressed() {
        if (page == 0 && threadOpen && selectingMessages) setSelecting(false);
        else if (page == 0 && threadOpen) closeThread();
        else if (page == 1 && discoveredOpen) showDiscovered(false);
        else if (page != 0) openPage(0);
        else super.onBackPressed();
    }

    /** "Reconectar ao abrir conversas ou ajustes": brings back a radio the energy plan or a lost link left away. */
    private void wakeForAccess(Wire.Network net) {
        if (mesh != null && net != null && mesh.wakeOnOpen(net)) mesh.reconnectNow(net);
    }

    private void choose(String value, int selectedChannel) {
        wakeForAccess(network);
        if (!value.equals(peer) || selectedChannel != channel) queueAnyway = false;
        peer = value;
        channel = selectedChannel;
        groupThreads = BROADCAST.equals(value);
        threadOpen = true;
        replying = null;
        selectingMessages = false;
        selectedMessages.clear();
        int from = page;
        page = 0;
        discoveredOpen = false;
        chatAutoScroll = true;
        unreadKey = null;
        drawPage();
        refresh();
        if (listPaneWidth == 0 || from != 0) slideIn(from == 0 ? 1 : Integer.compare(0, from));
    }

    private boolean reliableFor(String id, int channelIndex) {
        return BROADCAST.equals(id) ? mesh.group(network, channelIndex) != null : prefs.getBoolean("private-receipts", false);
    }

    private void sendText() {
        if (mesh == null) return;
        try {
            String text = composer.getText().toString();
            if (text.trim().isEmpty()) return;
            if (replying != null) text = "> " + snippet(replying.body, 17) + "\n" + text;
            ManagedGroups.Group closed = BROADCAST.equals(peer) ? mesh.managed.at(network, channel) : null;
            RadioSession own = radio(network);
            if (closed != null && Mentions.everyone(text) && (own == null || !mesh.managed.canEditMeta(closed, own.self))) {
                say(getString(R.string.msg_everyone_admins_only));
                return;
            }
            mesh.sendText(network, peer, channel, text, reliableFor(peer, channel));
            // Answering means the conversation was read.
            long now = System.currentTimeMillis();
            if (mesh.store.markRead(network, peer, channel, now)) readUpTo = now;
            composer.setText("");
            replying = null;
            refreshReply();
            followSent();
        } catch (IllegalArgumentException | IllegalStateException err) { say(err.getMessage()); }
    }

    /** Until when each rebuild of the conversation goes to its end, so a message just sent is seen. */
    private long followSentUntil;

    /**
     * After sending, the conversation goes down to the new message even when it was read further up (a reply to
     * an old message): the reply bar closing and the keyboard moving the view would otherwise keep the old place.
     */
    private void followSent() {
        chatAutoScroll = true;
        followSentUntil = System.currentTimeMillis() + 4000;
        if (chatScroll != null && chatItems != null) chatScroll.post(() -> {
            if (chatScroll != null && chatItems != null) chatScroll.smoothScrollTo(0, chatItems.getHeight());
        });
    }

    /** Tags of the members of the closed group on screen (node ID to tag), read with the conversation. */
    private Map<String, String> groupTags = Collections.emptyMap();

    /** "@todos" and "@[Nome]" in the accent colour; bold when they call you. */
    private CharSequence mentionSpans(CharSequence text, Store.Chat chat) {
        if (text.toString().indexOf('@') < 0) return text;
        RadioSession own = radio(chat.net);
        android.text.SpannableString styled = text instanceof android.text.SpannableString
                ? (android.text.SpannableString) text : new android.text.SpannableString(text);
        java.util.regex.Matcher m = Mentions.TOKEN.matcher(text);
        while (m.find()) {
            String token = m.group();
            if (!token.startsWith("@[") && !Mentions.everyone(token)) continue;
            boolean me = own != null && Mentions.mentions(token, own.deviceName, own.shortName);
            styled.setSpan(new android.text.style.ForegroundColorSpan(chat.outgoing ? ACCENT : BLUE), m.start(), m.end(), 0);
            if (me) styled.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), m.start(), m.end(), 0);
        }
        return styled;
    }

    private android.widget.ListPopupWindow mentionPopup;

    /**
     * Typing "@" in a group offers "@todos" (closed groups: owner and admins) and the people of the group: the roster
     * of a closed group, or the recent authors and saved contacts of an open channel. Picking one writes "@[Nome] ".
     */
    private void mentionSuggestions() {
        if (composer == null || mesh == null || !BROADCAST.equals(peer)) { hideMentions(); return; }
        int cursor = composer.getSelectionStart();
        String text = composer.getText().toString();
        if (cursor < 0 || cursor > text.length()) { hideMentions(); return; }
        int at = text.lastIndexOf('@', Math.max(0, cursor - 1));
        if (at < 0 || at > 0 && !Character.isWhitespace(text.charAt(at - 1))) { hideMentions(); return; }
        String typed = text.substring(at + 1, cursor);
        if (typed.contains(" ") && !typed.startsWith("[") || typed.length() > 30) { hideMentions(); return; }
        String query = typed.replace("[", "").toLowerCase(Locale.getDefault());
        RadioSession own = radio(network);
        ManagedGroups.Group closed = mesh.managed.at(network, channel);
        List<String> names = new ArrayList<>();
        boolean everyone = closed == null || own != null && mesh.managed.canEditMeta(closed, own.self);
        if (everyone && "todos".startsWith(query)) names.add(Mentions.EVERYONE); // protocolo
        java.util.LinkedHashSet<String> people = new java.util.LinkedHashSet<>();
        if (closed != null) {
            for (ManagedGroups.Member member : mesh.managed.roster(closed)) if (!member.revoked && (own == null || !member.id.equals(own.self))) people.add(nodeName(network, member.id));
        } else {
            for (Store.Chat chat : mesh.store.recent(network, BROADCAST, channel)) if (!chat.outgoing) people.add(nodeName(network, chat.author));
            for (Store.Node node : nodes) if (node.net == network && node.saved && !isSelf(network, node.id)) people.add(node.label());
        }
        for (String person : people) {
            if (names.size() >= 8) break;
            if (query.isEmpty() || person.toLowerCase(Locale.getDefault()).contains(query)) names.add(Mentions.of(person));
        }
        if (names.isEmpty()) { hideMentions(); return; }
        if (mentionPopup == null) {
            mentionPopup = new android.widget.ListPopupWindow(this);
            mentionPopup.setAnchorView(composer);
            mentionPopup.setModal(false);
            mentionPopup.setInputMethodMode(android.widget.ListPopupWindow.INPUT_METHOD_NEEDED);
        }
        List<String> shown = names;
        mentionPopup.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_list_item_1, shown));
        mentionPopup.setWidth(Math.min(composer.getWidth() > 0 ? composer.getWidth() : dp(260), dp(320)));
        mentionPopup.setOnItemClickListener((parent, view, position, id) -> {
            String pick = shown.get(position) + " ";
            int end = composer.getSelectionStart();
            String current = composer.getText().toString();
            int start = current.lastIndexOf('@', Math.max(0, end - 1));
            if (start >= 0 && end >= start) {
                composer.getText().replace(start, end, pick);
                composer.setSelection(Math.min(composer.getText().length(), start + pick.length()));
            }
            hideMentions();
        });
        mentionPopup.show();
    }

    private void hideMentions() { if (mentionPopup != null && mentionPopup.isShowing()) mentionPopup.dismiss(); }

    private void refreshReply() {
        if (replyBar == null) return;
        replyBar.setVisibility(replying == null ? View.GONE : View.VISIBLE);
        if (replying != null) replyText.setText(getString(R.string.msg_replying_to, nodeName(replying.net, replying.author), snippet(replying.body, 80)));
    }

    private static String snippet(String text, int bytes) {
        text = RadioPackets.readable(text).replace('\n', ' ').trim();
        if (Wire.utf(text).length <= bytes) return text;
        int end = 0;
        while (end < text.length()) {
            int next = end + Character.charCount(text.codePointAt(end));
            if (Wire.utf(text.substring(0, next)).length > bytes - 3) break;
            end = next;
        }
        return text.substring(0, end) + "…";
    }

    private int neonColor() { return lightTheme ? 0xff00b8d4 : 0xff00e5ff; }

    /** A text sent through a gateway: its state comes from the gateway, not from the local radio. */
    private static boolean gatewayState(String state) {
        return state.startsWith("Enviando pelo gateway") || state.startsWith("Com o gateway") || gatewayFailed(state); // chave interna
    }

    private static boolean gatewayFailed(String state) {
        return state.startsWith("Recusada pelo gateway") || state.equals("O gateway não respondeu") // chave interna
                || state.startsWith("O gateway ") && state.endsWith("não confirmou a entrega"); // chave interna
    }

    /** The sending gave up (or was cancelled): no clock, the bubble offers "Tentar novamente". */
    private static boolean deliveryFailed(Store.Chat chat) {
        // Confirmed by the destination radio: not a failure, even if the app there never sent its receipt.
        if (chat.delivery == 2) return false;
        if (gatewayFailed(chat.state)) return true;
        return chat.state.contains("encerradas") || chat.state.contains("interrompido") || chat.state.contains("incompleto") // chave interna
                || chat.state.equals("Envio cancelado") || chat.state.equals("Envio sem confirmação") // chave interna
                || chat.state.startsWith("Não entregue · o contato precisa salvar você"); // chave interna
    }

    /**
     * "14:28 • Direta • 📶 -54dBm • 🗺" under every message. Received: route and signal of the packet (a "—" when
     * the radio did not report them). Sent: route and signal of the confirmation, then the state: a clock while
     * waiting, ✓ once the radio sent it, a blue ✓✓ once it was confirmed.
     */
    private final Map<Integer, android.graphics.drawable.Drawable.ConstantState> footerIcons = new java.util.HashMap<>();
    private DateFormat footerTime;

    private CharSequence messageFooter(Store.Chat chat) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
        if (footerTime == null) footerTime = DateFormat.getTimeInstance(DateFormat.SHORT);
        text.append(footerTime.format(new Date(chat.time)));
        boolean confirmed = chat.outgoing && chat.delivery == 2;
        boolean channelMessage = BROADCAST.equals(chat.peer);
        boolean sending = chat.outgoing && chat.audio != null && mesh != null && mesh.sendingVoice(chat.id);
        int[] channelReceipts = receipts(chat);
        if (chat.outgoing && channelMessage) {
            // Sent to a channel or group: which channel, then what the mesh did with it. Who confirmed is the
            // compact "👥 1/3" count before the checks, which opens the list.
            text.append(" · ").append(getString(R.string.msg_footer_channel, Integer.toString(chat.channel)));
            String via = chatBridged.get(chat.id);
            Wire.Network across = chat.net == Wire.Network.MESHCORE ? Wire.Network.MESHTASTIC : Wire.Network.MESHCORE;
            // Carried to the other network by a bridge: this phone's own ("↪ MeshCore") or another radio's ("via B8C2").
            if (via != null) text.append(" · ↪ ").append(across.title).append(via.isEmpty() ? "" : " " + getString(R.string.msg_footer_via, via));
            else if (confirmed) text.append(" · ").append(getString(R.string.msg_footer_repeated));
        }
        if (!chat.outgoing || confirmed && !channelMessage) {
            // Route and signal: of the packet received, or of the confirmation of the one sent.
            text.append(" · ").append(chat.hops == 0 ? getString(R.string.msg_hops_direct) : chat.hops > 0 ? getResources().getQuantityString(R.plurals.msg_hops, chat.hops, chat.hops) : getString(R.string.msg_hops_unknown));
            text.append(" · ");
            footerIcon(text, R.drawable.ic_signal_bars, signalInk(chat.rssi, chat.snr));
            text.append(" ").append(signalText(chat.rssi, chat.snr));
            if (!selectingMessages) {
                text.append(" · ");
                footerIcon(text, R.drawable.ic_map, lightTheme ? 0xff1a73e8 : 0xff4fa3ff);
            }
            // Private receipts: the destination radio confirmed, but the app there never answered (another app, or closed).
            if (confirmed && chat.state.contains("sem confirmação")) text.append(" · ").append(getString(R.string.msg_footer_no_app_receipt)); // chave interna
        }
        if (chat.outgoing && !confirmed) {
            boolean failed = deliveryFailed(chat);
            boolean offline = !failed && !sending && chat.delivery == 0 && radioOffline(chat);
            long eta = sending ? mesh.voiceEta(chat.id) : -1;
            String state = failed ? failureLegend(chat)[0]
                    : offline ? getString(R.string.msg_state_offline)
                    : gatewayState(chat.state) ? gatewayProgress(chat.state)
                    : sending ? getString(isImage(chat) ? R.string.msg_state_sending_image : R.string.msg_state_sending_audio) + (eta > 0 ? " · " + getString(R.string.msg_state_about, etaText(eta)) : "")
                    : chat.delivery == 1 && channelMessage && channelReceipts[1] > 0 ? getString(R.string.msg_state_awaiting_receipts)
                    : chat.delivery == 1 && channelMessage && chat.group.isEmpty() ? getString(R.string.msg_state_sent_channel)
                    : chat.delivery == 1 ? getString(R.string.msg_state_sent_radio)
                    : chat.state.contains("tentativa") ? getString(R.string.msg_state_retry_scheduled) : getString(R.string.msg_state_queued); // chave interna
            int start = text.length() + 3;
            text.append(" · ").append(state);
            if (failed || offline) text.setSpan(new android.text.style.ForegroundColorSpan(RECORDING), start, text.length(), 0);
        }
        if (chat.pinned()) text.append(" · 📌");
        if (chat.favorite()) text.append(" · ★");
        if (!chat.outgoing || deliveryFailed(chat)) return text;
        if (channelReceipts[1] > 0) {
            // Option B: "👥 1/3" — how many of the expected app receipts arrived; the footer opens the list.
            int ink = channelReceipts[0] >= channelReceipts[1] ? (lightTheme ? 0xff1a73e8 : 0xff4fa3ff) : DIM;
            text.append(" · ");
            footerIcon(text, R.drawable.ic_people, ink);
            int start = text.length();
            text.append(" ").append(Integer.toString(channelReceipts[0])).append("/").append(Integer.toString(channelReceipts[1]));
            text.setSpan(new android.text.style.ForegroundColorSpan(ink), start, text.length(), 0);
        }
        text.append("  ");
        if (chat.delivery > 0) {
            int start = text.length();
            text.append(confirmed ? "✓✓" : "✓");
            int ink = confirmed ? (lightTheme ? 0xff1a73e8 : 0xff4fa3ff) : (lightTheme ? 0xff000000 : 0xffffffff);
            text.setSpan(new android.text.style.ForegroundColorSpan(ink), start, text.length(), 0);
            text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, text.length(), 0);
        } else footerIcon(text, R.drawable.ic_clock_pending, lightTheme ? 0xff1c1e21 : 0xfff3f4f6);
        return text;
    }

    /** App receipts of a sent channel or group text: {confirmed, expected}; {0, 0} for anything else. */
    private int[] receipts(Store.Chat chat) {
        return chat.outgoing && BROADCAST.equals(chat.peer) && chat.audio == null && mesh != null
                ? mesh.store.receiptCount(chat.id) : new int[]{0, 0};
    }

    /** The radio that transmits this message (the other network's, for a text sent through a gateway) is not connected. */
    private boolean radioOffline(Store.Chat chat) {
        Wire.Network transmitter = chat.net;
        if (chat.id.startsWith(chat.net.name() + ":gw:"))
            transmitter = chat.net == Wire.Network.MESHTASTIC ? Wire.Network.MESHCORE : Wire.Network.MESHTASTIC;
        RadioSession radio = radio(transmitter);
        return radio == null || !radio.ready;
    }

    /** Short name of a node for a footer: the gateway "Jacson - e5d0" becomes "e5d0". */
    private static String shortNode(String name) {
        String trimmed = name.trim();
        int dash = trimmed.lastIndexOf(" - ");
        if (dash >= 0 && dash + 3 < trimmed.length()) trimmed = trimmed.substring(dash + 3).trim();
        return trimmed.length() > 12 ? trimmed.substring(0, 11) + "…" : trimmed;
    }

    /** Name inside a gateway state ("O gateway X não confirmou…", "Com o gateway X • …", "Recusada pelo gateway X"). */
    private static String gatewayName(String state) {
        String name = state;
        for (String head : new String[]{"O gateway ", "Com o gateway ", "Recusada pelo gateway ", "Enviando pelo gateway ", "Entregue pelo gateway "}) // chave interna
            if (name.startsWith(head)) { name = name.substring(head.length()); break; }
        for (String tail : new String[]{" não confirmou a entrega", " • aguardando entrega"}) // chave interna
            if (name.endsWith(tail)) name = name.substring(0, name.length() - tail.length());
        int cut = name.indexOf(" • ");
        return (cut >= 0 ? name.substring(0, cut) : name).trim();
    }

    /** A gateway text still on its way, in plain words: "via e5d0 · aguardando entrega". */
    private String gatewayProgress(String state) {
        String name = gatewayName(state);
        if (name.isEmpty()) return getString(R.string.msg_gw_sending_other);
        return getString(state.startsWith("Com o gateway") ? R.string.msg_gw_awaiting : R.string.msg_gw_sending, shortNode(name)); // chave interna
    }

    /**
     * Red legend of a failed sending and the explanation shown when it is tapped: {legend, title, detail}.
     * It says what the app knows — a missing confirmation, not that the message did not arrive.
     */
    private String[] failureLegend(Store.Chat chat) {
        String state = chat.state;
        if (state.startsWith("O gateway ") && state.endsWith("não confirmou a entrega")) { // chave interna
            String name = gatewayName(state);
            return new String[]{getString(R.string.msg_fail_gw_legend, shortNode(name)), getString(R.string.msg_fail_gw_title),
                    getString(R.string.msg_fail_gw_detail, name)};
        }
        if (state.startsWith("Recusada pelo gateway")) { // chave interna
            String name = gatewayName(state);
            return new String[]{getString(R.string.msg_fail_refused_legend, shortNode(name)), getString(R.string.msg_fail_refused_title),
                    getString(R.string.msg_fail_refused_detail, name)};
        }
        if (state.equals("O gateway não respondeu")) // chave interna
            return new String[]{getString(R.string.msg_fail_no_reply_legend), getString(R.string.msg_fail_no_reply_title),
                    getString(R.string.msg_fail_no_reply_detail)};
        if (state.startsWith("Não entregue · o contato precisa salvar você")) // chave interna
            return new String[]{getString(R.string.msg_fail_not_saved_legend), getString(R.string.msg_fail_no_confirmation_title),
                    getString(R.string.msg_fail_not_saved_detail)};
        if (state.contains("o contato não voltou")) // chave interna
            return new String[]{getString(R.string.msg_fail_not_back_legend), getString(R.string.msg_fail_no_confirmation_title),
                    getString(R.string.msg_fail_not_back_detail)};
        if (state.equals("Envio cancelado")) // chave interna
            return new String[]{getString(R.string.msg_fail_cancelled_legend), getString(R.string.msg_sending_cancelled), getString(R.string.msg_fail_cancelled_detail)};
        if (state.contains("interrompido") || state.contains("incompleto")) // chave interna
            return new String[]{getString(R.string.msg_fail_interrupted_legend), getString(R.string.msg_fail_interrupted_title),
                    getString(R.string.msg_fail_interrupted_detail)};
        int tries = state.contains("encerradas") ? 3 : 1; // chave interna
        return new String[]{getString(R.string.msg_fail_legend), getString(R.string.msg_fail_no_confirmation_title),
                getString(tries > 1 ? R.string.msg_fail_detail_all_tries : R.string.msg_fail_detail)};
    }

    /** What the failed or waiting message's footer explains when tapped, with the next step. */
    private void deliveryDetail(Store.Chat chat) {
        boolean failed = deliveryFailed(chat);
        if (!failed) {
            Wire.Network net = chat.net;
            if (chat.id.startsWith(chat.net.name() + ":gw:"))
                net = chat.net == Wire.Network.MESHTASTIC ? Wire.Network.MESHCORE : Wire.Network.MESHTASTIC;
            Wire.Network transmitter = net;
            new FitDialog(this).setTitle(getString(R.string.msg_not_sent_title))
                    .setMessage(getString(R.string.msg_not_sent_detail, transmitter.title))
                    .setPositiveButton(getString(R.string.msg_reconnect), (d, w) -> { if (mesh != null) mesh.retryOpenReconnect(transmitter); })
                    .setNegativeButton(getString(R.string.action_close), null).show();
            return;
        }
        String[] legend = failureLegend(chat);
        new FitDialog(this).setTitle(legend[1]).setMessage(legend[2])
                .setPositiveButton(getString(R.string.action_retry), (d, w) -> retryMessage(chat))
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    /** A small tinted icon inside the footer text. */
    private void footerIcon(android.text.SpannableStringBuilder text, int icon, int ink) {
        // Inflating a vector drawable costs a few milliseconds; each icon is inflated once and then copied.
        android.graphics.drawable.Drawable.ConstantState state = footerIcons.get(icon);
        if (state == null) {
            android.graphics.drawable.Drawable inflated = getDrawable(icon);
            if (inflated == null) return;
            state = inflated.getConstantState();
            if (state == null) return;
            footerIcons.put(icon, state);
        }
        android.graphics.drawable.Drawable drawable = state.newDrawable(getResources()).mutate();
        drawable.setTint(ink);
        drawable.setBounds(0, 0, dp(13), dp(13));
        int start = text.length();
        text.append("​");
        text.setSpan(new android.text.style.ImageSpan(drawable, android.text.style.DynamicDrawableSpan.ALIGN_BASELINE), start, text.length(), 0);
    }

    /** "−48 dBm · SNR 9,5", or "—" when the radio did not report the signal. */
    private static String signalText(Integer rssi, Float snr) {
        List<String> parts = new ArrayList<>();
        if (signalKnown(rssi)) parts.add(dbm(rssi));
        if (snr != null && Float.isFinite(snr)) {
            String value = snr == Math.rint(snr) ? Integer.toString(Math.round(Math.abs(snr)))
                    : String.format(PT_BR, "%.1f", Math.abs(snr));
            parts.add("SNR " + (snr < 0 ? "−" : "") + value);
        }
        return parts.isEmpty() ? "—" : String.join(" · ", parts);
    }

    /** Green for a good signal, orange for a weak one, red near the noise floor; grey when unknown. */
    private int signalInk(Integer rssi, Float snr) {
        int grade = -1;
        if (snr != null && Float.isFinite(snr)) grade = snr >= 0 ? 2 : snr >= -10 ? 1 : 0;
        else if (signalKnown(rssi)) grade = rssi >= -90 ? 2 : rssi >= -115 ? 1 : 0;
        if (grade == 2) return lightTheme ? 0xff1f9a52 : 0xff4ade80;
        if (grade == 1) return lightTheme ? 0xffd97706 : 0xfff59e0b;
        if (grade == 0) return lightTheme ? 0xffc62f45 : 0xffff6b7a;
        return DIM;
    }

    /** Long press opens the side menu; while selecting, a tap marks or unmarks the message. */
    private void bindMessageTouch(View view, Store.Chat chat, View bubble, Runnable toggle) {
        if (selectingMessages) {
            view.setOnLongClickListener(null);
            view.setLongClickable(false);
            view.setOnClickListener(v -> toggle.run());
        } else {
            view.setOnLongClickListener(v -> { messageMenu(chat, bubble); return true; });
            if (isImage(chat)) view.setOnClickListener(v -> showImage(chat));
            // A reply: a tap goes to the message it quotes, as in other messaging apps.
            if (quotedText(chat) != null) view.setOnClickListener(v -> jumpToQuoted(chat));
        }
    }

    /**
     * The block at the top of a reply: a coloured bar, who wrote the original ("Você" for this phone) and what it
     * said, or its kind (location, image, audio). Without the original on the phone, only the excerpt that came.
     */
    private View quoteBlock(Store.Chat reply, String quote, int max) {
        Store.Chat original = quotedOriginal(reply, quote);
        int ink = original == null ? DIM : original.outgoing ? ACCENT : networkColor(original.net);
        LinearLayout block = row();
        block.setBackground(shape(withAlpha(ink, lightTheme ? .12f : .20f), withAlpha(ink, 0f), 12));
        block.setMinimumWidth(Math.min(max, dp(160)));
        View bar = new View(this);
        bar.setBackground(shape(ink, ink, 2));
        block.addView(bar, new LinearLayout.LayoutParams(dp(4), -1));
        LinearLayout copy = column();
        copy.setPadding(dp(9), dp(5), dp(10), dp(6));
        if (original != null) {
            String who = original.outgoing ? getString(R.string.group_you) : nodeName(original.net, original.author);
            TextView name = label(who, 13, ink, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setMaxWidth(max - dp(24));
            copy.addView(name);
        }
        String text = quote;
        int icon = 0;
        if (original != null) {
            if (isImage(original)) { text = getString(R.string.msg_quote_image); icon = R.drawable.ic_image; }
            else if (original.audio != null) { text = getString(R.string.msg_quote_audio); icon = R.drawable.ic_mic; }
            else if (RadioPackets.location(original.body) != null) { text = getString(R.string.msg_quote_location); icon = R.drawable.ic_location; }
            else {
                String said = original.body;
                int line = said.indexOf('\n');
                if (said.startsWith("> ") && line > 2) said = said.substring(line + 1);
                text = snippet(Mentions.clean(said).toString(), 160);
            }
        }
        TextView said = label(text, 14, DIM, false);
        said.setSingleLine(true);
        said.setEllipsize(android.text.TextUtils.TruncateAt.END);
        said.setMaxWidth(max - dp(24));
        if (icon != 0) {
            android.graphics.drawable.Drawable glyph = getDrawable(icon).mutate();
            glyph.setBounds(0, 0, dp(16), dp(16));
            glyph.setTint(DIM);
            said.setCompoundDrawablesRelative(glyph, null, null, null);
            said.setCompoundDrawablePadding(dp(5));
        }
        copy.addView(said);
        block.addView(copy, new LinearLayout.LayoutParams(-2, -2));
        block.setContentDescription(getString(R.string.msg_cd_quote, ((TextView) copy.getChildAt(0)).getText(), text));
        return block;
    }

    /** The message a reply quotes: the newest earlier one of the conversation whose start matches the excerpt. */
    private Store.Chat quotedOriginal(Store.Chat reply, String quote) {
        if (quote == null) return null;
        String start = quote.endsWith("…") ? quote.substring(0, quote.length() - 1).trim() : quote;
        Store.Chat found = null;
        for (Store.Chat chat : visibleChats.values()) {
            if (chat.id.equals(reply.id) || chat.time > reply.time) continue;
            String text = RadioPackets.readable(chat.body).replace('\n', ' ').trim();
            if (snippet(chat.body, 17).equals(quote) || !start.isEmpty() && text.startsWith(start)) {
                if (found == null || chat.time >= found.time) found = chat;
            }
        }
        return found;
    }

    /** A reply without its quote line, for the conversation list: what was said, not what it answered. */
    private static String withoutQuote(String text) {
        int line = text == null ? -1 : text.indexOf('\n');
        return text != null && text.startsWith("> ") && line > 2 ? text.substring(line + 1) : text;
    }

    /** The quote a reply starts with ("> excerpt" on the first line), or null when the message is no reply. */
    private static String quotedText(Store.Chat chat) {
        int end = chat.body.indexOf('\n');
        return chat.body.startsWith("> ") && end > 2 ? chat.body.substring(2, end).trim() : null;
    }

    /**
     * The quote travels as text (it must read well over the radio and in other apps), so the original is found
     * by its start: the newest earlier message of the conversation whose excerpt matches.
     */
    private void jumpToQuoted(Store.Chat reply) {
        String quote = quotedText(reply);
        if (quote == null) return;
        Store.Chat found = quotedOriginal(reply, quote);
        View row = found == null ? null : chatRows.get(found.id);
        if (row == null) {
            say(getString(found == null ? R.string.chat_quoted_gone : R.string.chat_quoted_loading));
            return;
        }
        chatAutoScroll = false;
        chatScroll.smoothScrollTo(0, Math.max(0, row.getTop() - chatScroll.getHeight() / 3));
        flashRow(row);
    }

    /** Briefly tints a message row, so the eye finds it after the jump. */
    private void flashRow(View row) {
        android.graphics.drawable.ColorDrawable tint = new android.graphics.drawable.ColorDrawable(withAlpha(ACCENT, .28f));
        android.graphics.drawable.Drawable before = row.getBackground();
        row.setBackground(tint);
        android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofInt(255, 0);
        fade.setStartDelay(450);
        fade.setDuration(1100);
        fade.addUpdateListener(a -> tint.setAlpha((int) a.getAnimatedValue()));
        fade.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) { row.setBackground(before); }
        });
        fade.start();
    }

    private void setSelecting(boolean on) {
        selectingMessages = on;
        if (!on) selectedMessages.clear();
        chatSignature = "";
        refreshChat();
        refreshSelectionBar();
    }

    private void refreshSelectionBar() {
        if (selectionBar == null) return;
        selectionBar.setVisibility(selectingMessages ? View.VISIBLE : View.GONE);
        if (chatEditor != null) chatEditor.setVisibility(selectingMessages ? View.GONE : View.VISIBLE);
        if (!selectingMessages) renderSendState();
        if (selectingMessages && previewPanel != null) previewPanel.setVisibility(View.GONE);
        if (!selectingMessages && chatEditor != null) updateComposer();
        if (selectionCount != null) {
            int n = selectedMessages.size();
            selectionCount.setText(getResources().getQuantityString(R.plurals.chat_selected_count, n, n));
        }
    }

    /** Action bar of the multi-select mode: forward, copy or delete the marked messages at once. */
    private LinearLayout buildSelectionBar() {
        LinearLayout bar = row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(10));
        bar.setBackgroundColor(PANEL);
        bar.addView(iconAction(R.drawable.ic_cancel, getString(R.string.chat_exit_selection), DIM, PANEL, () -> setSelecting(false)),
                new LinearLayout.LayoutParams(dp(44), dp(44)));
        selectionCount = label("", 15, TEXT, true);
        selectionCount.setPadding(dp(6), 0, dp(6), 0);
        bar.addView(selectionCount, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(iconAction(R.drawable.ic_copy, getString(R.string.chat_copy_selected), TEXT, PANEL, () -> {
            List<Store.Chat> chosen = selectedChats();
            if (chosen.isEmpty()) return;
            StringBuilder all = new StringBuilder();
            for (Store.Chat chat : chosen) {
                if (all.length() > 0) all.append('\n');
                all.append('[').append(DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(chat.time))).append("] ")
                        .append(chat.outgoing ? getString(R.string.chat_you) : nodeName(chat.net, chat.author)).append(": ").append(chat.body);
            }
            copy(getString(R.string.app_messages), all.toString());
            setSelecting(false);
        }), new LinearLayout.LayoutParams(dp(44), dp(44)));
        bar.addView(iconAction(R.drawable.ic_forward, getString(R.string.chat_forward_selected), TEXT, PANEL, () -> {
            List<Store.Chat> chosen = selectedChats();
            if (!chosen.isEmpty()) forwardTargets(chosen);
        }), new LinearLayout.LayoutParams(dp(44), dp(44)));
        bar.addView(iconAction(R.drawable.ic_delete, getString(R.string.chat_delete_selected), RECORDING, PANEL, () -> {
            if (selectedMessages.isEmpty()) return;
            confirmDelete(new ArrayList<>(selectedMessages), false);
        }), new LinearLayout.LayoutParams(dp(44), dp(44)));
        return bar;
    }

    private List<Store.Chat> selectedChats() {
        List<Store.Chat> chosen = new ArrayList<>();
        for (Store.Chat chat : visibleChats.values()) if (selectedMessages.contains(chat.id)) chosen.add(chat);
        return chosen;
    }

    private static final String[] QUICK_REACTIONS = {"👍", "❤️", "😂", "😮", "😢", "🙏"};

    /**
     * Message menu as a popover beside the message (not over it), in the app palette with a thin glowing
     * light-blue border: quick reactions on top, then the actions in groups.
     */
    private void messageMenu(Store.Chat chat, View bubble) {
        if (mesh == null || isFinishing()) return;
        android.widget.PopupWindow popup = new android.widget.PopupWindow(this);
        LinearLayout content = column();
        content.setPadding(dp(8), dp(8), dp(8), dp(8));
        content.setBackground(neonPanel(PANEL, 18));

        LinearLayout reactions = row();
        reactions.setGravity(Gravity.CENTER_VERTICAL);
        for (String emoji : QUICK_REACTIONS) {
            TextView key = label(emoji, 21, TEXT, false);
            key.setGravity(Gravity.CENTER);
            key.setContentDescription(getString(R.string.chat_react_with, emoji));
            boolean current = emoji.equals(chat.reaction);
            key.setBackground(ripple(shape(current ? RAISED : PANEL, current ? neonColor() : PANEL, 14)));
            key.setOnClickListener(v -> {
                popup.dismiss();
                react(chat, current ? "" : emoji);
            });
            reactions.addView(key, new LinearLayout.LayoutParams(0, dp(38), 1));
        }
        TextView more = label("+", 20, DIM, true);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription(getString(R.string.chat_more_reactions));
        more.setBackground(ripple(shape(RAISED, RAISED, 14)));
        more.setOnClickListener(v -> { popup.dismiss(); reactionPicker(chat); });
        reactions.addView(more, new LinearLayout.LayoutParams(0, dp(34), 1));
        content.addView(reactions);

        menuDivider(content);
        menuItem(content, popup, R.drawable.ic_info, getString(R.string.chat_message_data), TEXT, () -> messageData(chat));
        menuItem(content, popup, R.drawable.ic_reply, getString(R.string.chat_reply), TEXT, () -> startReply(chat));
        menuDivider(content);
        menuItem(content, popup, R.drawable.ic_react, getString(R.string.chat_react), TEXT, () -> reactionPicker(chat));
        menuItem(content, popup, R.drawable.ic_select, getString(R.string.chat_select_message), TEXT, () -> {
            selectedMessages.clear();
            selectedMessages.add(chat.id);
            setSelecting(true);
        });
        menuDivider(content);
        menuItem(content, popup, R.drawable.ic_copy, getString(R.string.action_copy), TEXT, () -> copyMessage(chat));
        menuItem(content, popup, R.drawable.ic_download, getString(R.string.chat_download), TEXT, () -> downloadMessage(chat));
        menuItem(content, popup, R.drawable.ic_forward, getString(R.string.chat_forward), TEXT, () -> selectForward(chat));
        menuDivider(content);
        menuItem(content, popup, R.drawable.ic_pin, getString(chat.pinned() ? R.string.chat_unpin : R.string.chat_pin), TEXT,
                () -> mesh.flagMessage(chat.id, Store.PINNED, !chat.pinned()));
        ManagedGroups.Group closedMenu = mesh != null && BROADCAST.equals(chat.peer) ? mesh.managed.at(chat.net, chat.channel) : null;
        RadioSession ownMenu = radio(chat.net);
        if (closedMenu != null && ownMenu != null && ownMenu.ready && mesh.managed.canEditMeta(closedMenu, ownMenu.self)) {
            boolean sharedPin = mesh.managed.pinned(closedMenu, chat.id);
            menuItem(content, popup, R.drawable.ic_pin, getString(sharedPin ? R.string.chat_unpin_group : R.string.chat_pin_group), TEXT, () -> {
                try {
                    mesh.managed.pin(ownMenu, closedMenu, chat, !sharedPin);
                    say(getString(sharedPin ? R.string.chat_unpinned_group : R.string.chat_pinned_group));
                    chatSignature = "";
                    refresh();
                } catch (RuntimeException e) { say(e.getMessage()); }
            });
        }
        menuItem(content, popup, R.drawable.ic_star, getString(chat.favorite() ? R.string.chat_unfavorite : R.string.chat_favorite_action), TEXT,
                () -> mesh.flagMessage(chat.id, Store.FAVORITE, !chat.favorite()));
        menuDivider(content);
        menuItem(content, popup, R.drawable.ic_delete, getString(R.string.action_delete), RECORDING,
                () -> confirmDelete(Collections.singletonList(chat.id), false));

        int width = dp(236);
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        android.graphics.Rect frame = new android.graphics.Rect();
        getWindow().getDecorView().getWindowVisibleDisplayFrame(frame);
        int height = Math.min(content.getMeasuredHeight(), frame.height() - dp(24));
        ScrollView holder = new ScrollView(this);
        holder.setVerticalScrollBarEnabled(false);
        holder.addView(content);
        popup.setContentView(holder);
        popup.setWidth(width);
        popup.setHeight(height);
        popup.setFocusable(true);
        popup.setOutsideTouchable(true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        popup.setElevation(dp(12));
        popup.setAnimationStyle(android.R.style.Animation_Dialog);

        // Beside the bubble: right of incoming messages, left of outgoing ones, clamped to the screen.
        int[] at = new int[2];
        bubble.getLocationOnScreen(at);
        int x = chat.outgoing ? at[0] - width - dp(6) : at[0] + bubble.getWidth() + dp(6);
        x = Math.max(frame.left + dp(6), Math.min(x, frame.right - width - dp(6)));
        int y = Math.max(frame.top + dp(8), Math.min(at[1], frame.bottom - height - dp(8)));
        android.graphics.drawable.Drawable previous = bubble.getBackground();
        bubble.setBackground(neonPanel(chat.outgoing ? OUTGOING : PANEL, 16));
        popup.setOnDismissListener(() -> bubble.setBackground(previous));
        popup.showAtLocation(getWindow().getDecorView(), Gravity.NO_GRAVITY, x, y);
    }

    private void menuItem(LinearLayout parent, android.widget.PopupWindow popup, int icon, String text, int ink, Runnable click) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(10), 0, dp(10), 0);
        item.setBackground(ripple(shape(PANEL, PANEL, 10)));
        item.setContentDescription(text);
        item.setFocusable(true);
        ImageView glyph = new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(ink == TEXT ? DIM : ink);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(glyph, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView name = label(text, 15, ink, false);
        name.setPadding(dp(14), 0, 0, 0);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        item.setOnClickListener(v -> { popup.dismiss(); click.run(); });
        parent.addView(item, new LinearLayout.LayoutParams(-1, dp(42)));
    }

    private void menuDivider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2 + 1));
        lp.setMargins(dp(8), dp(5), dp(8), dp(5));
        parent.addView(line, lp);
    }

    /** Applies the own reaction and sends it to the conversation; says why when it could not go out. */
    private void react(Store.Chat chat, String emoji) {
        if (mesh == null) return;
        String note = mesh.reactMessage(chat.id, emoji);
        if (note != null) say(note);
    }

    /** Who reacted to a message, with the own reaction first and a way to change or remove it. */
    private void reactionsOf(Store.Chat chat, List<String[]> others) {
        LinearLayout fields = formFields();
        if (!chat.reaction.isEmpty()) fields.addView(label(chat.reaction + "   " + getString(R.string.chat_you), 16, TEXT, true));
        for (String[] other : others) fields.addView(label(other[1] + "   " + nodeName(chat.net, other[0]), 16, TEXT, false));
        fields.addView(label(chat.net == Wire.Network.MESHTASTIC
                ? getString(R.string.chat_reaction_note_meshtastic)
                : getString(R.string.chat_reaction_note_meshcore), 12, DIM, false));
        AlertDialog.Builder builder = new FitDialog(this).setTitle(getString(R.string.chat_reactions)).setView(scroll(fields))
                .setNeutralButton(getString(R.string.action_close), null).setPositiveButton(getString(chat.reaction.isEmpty() ? R.string.chat_react : R.string.chat_change_reaction), (d, i) -> reactionPicker(chat));
        if (!chat.reaction.isEmpty()) builder.setNegativeButton(getString(R.string.chat_remove_mine), (d, i) -> react(chat, ""));
        builder.show();
    }

    /** Full emoji grid for a reaction (the "+" of the menu and "Reagir"); the reaction is sent to the conversation. */
    private void reactionPicker(Store.Chat chat) {
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(8);
        grid.setPadding(dp(8), dp(8), dp(8), dp(8));
        AlertDialog[] dialog = new AlertDialog[1];
        for (String emoji : EMOJIS) {
            TextView key = label(emoji, 24, TEXT, false);
            key.setGravity(Gravity.CENTER);
            key.setContentDescription(emoji);
            key.setBackground(ripple(shape(PANEL, PANEL, 10)));
            key.setOnClickListener(v -> {
                react(chat, emoji.equals(chat.reaction) ? "" : emoji);
                if (dialog[0] != null) dialog[0].dismiss();
            });
            android.widget.GridLayout.LayoutParams size = new android.widget.GridLayout.LayoutParams();
            size.width = dp(38);
            size.height = dp(42);
            grid.addView(key, size);
        }
        dialog[0] = new FitDialog(this).setTitle(getString(R.string.chat_react)).setView(scroll(grid))
                .setNegativeButton(getString(chat.reaction.isEmpty() ? R.string.action_close : R.string.chat_remove_reaction), (d, i) -> {
                    if (!chat.reaction.isEmpty()) react(chat, "");
                }).show();
    }

    /** "Dados da mensagem": time, network, hops, signal and path, with the path on the map. */
    private void messageData(Store.Chat chat) {
        LinearLayout fields = formFields();
        boolean group = BROADCAST.equals(chat.peer);
        String author = chat.outgoing ? getString(R.string.chat_you) : nodeName(chat.net, chat.author);
        fields.addView(label(chat.outgoing ? getString(R.string.chat_sent) : getString(R.string.chat_received_from, author), 16, TEXT, true));
        fields.addView(label(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(new Date(chat.time)), 14, DIM, false));
        fields.addView(label(group ? getString(R.string.chat_data_network_group, chat.net.title, channelName(chat.net, chat.channel))
                : getString(R.string.chat_data_network_private, chat.net.title, nodeName(chat.net, chat.peer)), 14, TEXT, false));
        if (!chat.outgoing && !chat.author.equals(author)) fields.addView(label(getString(R.string.chat_author_id, chat.author), 13, DIM, false));
        String hops = chat.hops < 0 ? getString(R.string.chat_hops_unknown) : chat.hops == 0 ? getString(R.string.chat_hops_direct)
                : getResources().getQuantityString(R.plurals.chat_hops_count, chat.hops, chat.hops);
        fields.addView(label(getString(chat.outgoing ? R.string.chat_ack_hops : R.string.chat_hops, hops), 14, TEXT, false));
        if (!chat.outgoing) {
            String signal = (signalKnown(chat.rssi) ? "RSSI " + chat.rssi + " dBm" : "RSSI —")
                    + "   ·   " + (chat.snr != null ? String.format(Locale.getDefault(), "SNR %.1f dB", chat.snr) : "SNR —");
            fields.addView(label(getString(R.string.chat_last_hop_signal, signal), 14, TEXT, false));
        }
        if (!chat.route.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String token : chat.route.split(",")) {
                Store.Node hop = resolveHop(chat.net, token);
                names.add(hop == null ? token.substring(token.indexOf(':') + 1) + "?" : hop.label());
            }
            fields.addView(label(getString(R.string.chat_repeaters, String.join(" → ", names)), 13, DIM, false));
        }
        fields.addView(label(getString(R.string.chat_state, StateText.show(this, chat.state)), 13, DIM, false));
        if (chat.reaction.length() > 0) fields.addView(label(getString(R.string.chat_your_reaction, chat.reaction), 13, DIM, false));
        addOption(fields, action(getString(R.string.chat_view_path_map), true, () -> showMessagePath(chat)));
        String target = chat.outgoing ? chat.peer : chat.author;
        RadioSession radio = radio(chat.net);
        if (chat.net == Wire.Network.MESHTASTIC && !BROADCAST.equals(target) && node(chat.net, target) != null
                && radio != null && radio.ready && !isSelf(chat.net, target)) {
            addOption(fields, action(getString(R.string.chat_trace_route_now), false, () -> {
                say(getString(R.string.chat_traceroute_sent, nodeName(chat.net, target)));
                try {
                    mesh.traceRoute(chat.net, target, chat.outgoing ? null : chat.id, route -> runOnUiThread(() -> {
                        if (route == null) { say(getString(R.string.chat_traceroute_no_reply)); return; }
                        Store.Chat fresh = mesh.store.chat(chat.id);
                        Store.Node far = node(chat.net, target);
                        if (chat.outgoing || fresh == null) showRoute(getString(R.string.chat_current_route, nodeName(chat.net, target)),
                                chat.net, far, route, selfNode(chat.net), route.size(), false);
                        else showMessagePath(fresh);
                    }));
                } catch (IllegalStateException e) { say(e.getMessage()); }
            }));
        }
        fields.addView(label("ID · " + chat.id, 11, DIM, false));
        new FitDialog(this).setTitle(getString(R.string.chat_message_data)).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    /** "Baixar": saves the text (.txt) or the voice clip (.wav, or .amr for Voicetastic) where the user picks. */
    private void downloadMessage(Store.Chat chat) {
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date(chat.time));
        String name, type;
        if (chat.audio == null) { name = "MeshUnity-" + stamp + ".txt"; type = "text/plain"; }
        else {
            Store.Chat original = audioMessage(chat);
            if (original == null) return;
            boolean amr = codecOf(original.audio) == VoiceCodec.VOICETASTIC, image = ImageClip.matches(original.audio);
            if (image && !ImageClip.complete(original.audio)) { say(getString(R.string.chat_image_incomplete)); return; }
            name = "MeshUnity-" + stamp + (image ? ".webp" : amr ? ".amr" : ".wav");
            type = image ? "image/webp" : amr ? "audio/amr" : "audio/wav";
        }
        savingMessage = chat;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type).putExtra(Intent.EXTRA_TITLE, name), SAVE_MESSAGE);
    }

    private void writeSavedMessage(Uri uri) {
        Store.Chat chat = savingMessage;
        savingMessage = null;
        if (chat == null) return;
        tasks.execute(() -> {
            try {
                byte[] bytes;
                if (chat.audio == null) {
                    String who = chat.outgoing ? getString(R.string.chat_you) : nodeName(chat.net, chat.author);
                    bytes = Wire.utf(who + " · " + DateFormat.getDateTimeInstance().format(new Date(chat.time)) + "\n" + chat.body + "\n");
                } else {
                    Store.Chat original = mesh == null ? null : mesh.store.chat(chat.id);
                    if (original == null || original.audio == null) throw new IOException(getString(R.string.chat_audio_unavailable));
                    bytes = ImageClip.matches(original.audio) ? ImageClip.decode(original.audio).webp
                            : codecOf(original.audio) == VoiceCodec.VOICETASTIC ? original.audio : playable(original.audio);
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException(getString(R.string.chat_file_unavailable));
                    out.write(bytes);
                }
                runOnUiThread(() -> say(getString(R.string.chat_message_saved)));
            } catch (IOException | RuntimeException e) { runOnUiThread(() -> say(e.getMessage())); }
        });
    }

    private void copy(String label, String value) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        say(getString(R.string.chat_copied));
    }

    private void copyMessage(Store.Chat chat) {
        if (chat.audio == null) { copy(getString(R.string.group_message), chat.body); return; }
        if (isImage(chat)) { say(getString(R.string.chat_use_download_image)); return; }
        Store.Chat original = audioMessage(chat);
        if (original == null) return;
        if (codecOf(original.audio) != VoiceCodec.VOICETASTIC) {
            tasks.execute(() -> {
                try {
                    byte[] wav = playable(original.audio);
                    runOnUiThread(() -> copyAudio(wav, true));
                } catch (IOException e) { runOnUiThread(() -> say(e.getMessage())); }
            });
        } else copyAudio(original.audio, false);
    }

    private void copyAudio(byte[] bytes, boolean wav) {
        if (isDestroyed()) return;
        try {
            Uri uri = ClipboardAudio.save(this, bytes, wav);
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newUri(getContentResolver(), getString(R.string.misc_clip_voice_message), uri));
            say(getString(R.string.chat_audio_copied));
        } catch (IOException e) { say(e.getMessage()); }
    }

    private void selectForward(Store.Chat message) {
        if (!message.group.isEmpty()) {
            new FitDialog(this).setMessage(getString(R.string.chat_forward_note))
                    .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.chat_choose_destination), (dialog, which) -> forwardTargets(message)).show();
        } else forwardTargets(message);
    }

    private void forwardTargets(Store.Chat message) { forwardTargets(Collections.singletonList(message)); }

    /** A place a message can be forwarded to: a conversation of either network. */
    private static final class ForwardTarget {
        final Wire.Network net; final String peer; final int channel; final String title, detail; final long time; final boolean saved;
        ForwardTarget(Wire.Network net, String peer, int channel, String title, String detail, long time, boolean saved) {
            this.net = net; this.peer = peer; this.channel = channel; this.title = title; this.detail = detail;
            this.time = time; this.saved = saved;
        }
        String key() { return net.name() + ":" + peer + ":" + (peer.equals(BROADCAST) ? channel : 0); }
    }

    /** Forward picker: the in-app share popup, sending the messages to the place chosen. */
    private void forwardTargets(List<Store.Chat> messages) {
        boolean audio = false;
        for (Store.Chat message : messages) audio |= message.audio != null;
        Wire.Network from = messages.isEmpty() ? network : messages.get(0).net;
        pickTarget(messages.size() > 1 ? getResources().getQuantityString(R.plurals.chat_forward_count, messages.size(), messages.size()) : getString(R.string.chat_forward_to), from, audio,
                target -> forward(messages, target.net, target.peer, target.channel));
    }

    /**
     * Share popup for anything sent inside the app, over the screen with a thin rounded border: recent conversations,
     * favourites and saved contacts in sections that open and close (as in Contatos), then "Contatos próximos" with the
     * nodes the radios have heard. The search also finds every channel. A place on the other network is marked
     * "Meshtastic → MeshCore" (or the reverse): Mesh Unity sends it through the other radio.
     */
    private void pickTarget(String title, Wire.Network from, boolean voice, Consumer<ForwardTarget> chosen) {
        if (mesh == null || isFinishing()) return;
        List<ForwardTarget> recent = new ArrayList<>(), favorites = new ArrayList<>(), saved = new ArrayList<>(),
                nearby = new ArrayList<>(), channels = new ArrayList<>();
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (Wire.Network net : Wire.Network.values()) {
            for (Store.ThreadRow thread : mesh.store.threads(net)) {
                boolean group = BROADCAST.equals(thread.peer);
                if (!group && isSelf(net, thread.peer)) continue;
                if (voice && group && thread.channel >= ManagedGroups.FIRST_CHANNEL) continue;
                String name = group ? channelName(net, thread.channel) : nodeName(net, thread.peer);
                recent.add(new ForwardTarget(net, thread.peer, thread.channel, name,
                        getString(group ? R.string.chat_target_channel_time : R.string.chat_target_conversation_time, relativeTime(thread.time)), thread.time, false));
            }
        }
        recent.sort((a, b) -> Long.compare(b.time, a.time));
        if (recent.size() > 12) recent = new ArrayList<>(recent.subList(0, 12));
        for (ForwardTarget target : recent) listed.add(target.key());
        java.text.Collator collator = java.text.Collator.getInstance(PT_BR);
        collator.setStrength(java.text.Collator.PRIMARY);
        for (Store.Node node : nodes) {
            if (!node.saved || isSelf(node.net, node.id)) continue;
            // Favourites and saved contacts always have their own section, even when also among the recent ones.
            ForwardTarget target = new ForwardTarget(node.net, node.id, 0, node.label(), getString(node.favorite ? R.string.chat_favorite : R.string.chat_saved_contact), node.heard, true);
            listed.add(target.key());
            (node.favorite ? favorites : saved).add(target);
        }
        favorites.sort((a, b) -> collator.compare(a.title, b.title));
        saved.sort((a, b) -> collator.compare(a.title, b.title));
        List<Store.Node> heard = new ArrayList<>();
        for (Store.Node node : nodes) if (!node.saved && !isSelf(node.net, node.id) && node.heard > 0) heard.add(node);
        heard.sort((a, b) -> Long.compare(b.heard, a.heard));
        for (Store.Node node : heard) {
            ForwardTarget target = new ForwardTarget(node.net, node.id, 0, node.label(), getString(R.string.chat_seen, relativeTime(node.heard)), node.heard, false);
            if (listed.add(target.key())) nearby.add(target);
        }
        for (Wire.Network net : Wire.Network.values()) {
            for (int ch : knownChannels(net)) {
                if (voice && ch >= ManagedGroups.FIRST_CHANNEL) continue;
                ForwardTarget target = new ForwardTarget(net, BROADCAST, ch, channelName(net, ch), getString(R.string.chat_channel), 0, false);
                if (listed.add(target.key())) channels.add(target);
            }
        }

        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout frame = column();
        frame.setPadding(dp(14), dp(12), dp(14), dp(12));
        frame.setBackground(thinPanel(PANEL, 20));
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(label(title, 18, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = label("✕", 18, DIM, false);
        close.setPadding(dp(10), dp(4), dp(6), dp(4));
        close.setContentDescription(getString(R.string.action_close));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close);
        frame.addView(header);
        EditText search = field(getString(R.string.chat_search_targets), "");
        frame.addView(search);
        LinearLayout list = column();
        ScrollView scroller = new ScrollView(this);
        scroller.addView(list);
        frame.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1));
        Consumer<ForwardTarget> pick = target -> { dialog.dismiss(); chosen.accept(target); };
        Runnable[] fill = new Runnable[1];
        List<ForwardTarget> recentFinal = recent;
        fill[0] = () -> {
            list.removeAllViews();
            String query = search.getText().toString().trim().toLowerCase(Locale.getDefault());
            targetSection(list, "recent", getString(R.string.chat_section_recent), recentFinal, query, from, pick, fill[0]);
            targetSection(list, "favorites", getString(R.string.chat_section_favorites), favorites, query, from, pick, fill[0]);
            targetSection(list, "saved", getString(R.string.chat_section_saved), saved, query, from, pick, fill[0]);
            targetSection(list, "nearby", getString(R.string.chat_section_nearby), nearby, query, from, pick, fill[0]);
            if (!query.isEmpty()) targetSection(list, "channels", getString(R.string.chat_section_channels), channels, query, from, pick, fill[0]);
            if (list.getChildCount() == 0) {
                TextView empty = label(getString(query.isEmpty() ? R.string.chat_targets_empty : R.string.chat_nothing_found), 13, DIM, false);
                empty.setPadding(dp(4), dp(12), dp(4), dp(12));
                list.addView(empty);
            }
        };
        onType(search, fill[0]);
        fill[0].run();
        dialog.setContentView(frame);
        dialog.show();
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            window.setLayout(Math.min(metrics.widthPixels - dp(24), dp(520)), (int) (metrics.heightPixels * 0.78));
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
    }

    /** One section of the share popup; its header opens and closes it (kept between uses). Searching opens all. */
    private void targetSection(LinearLayout list, String key, String title, List<ForwardTarget> targets, String query,
                               Wire.Network from, Consumer<ForwardTarget> pick, Runnable redraw) {
        List<ForwardTarget> shown = new ArrayList<>();
        for (ForwardTarget target : targets) {
            if (query.isEmpty() || (target.title + " " + target.net.title + " " + target.peer).toLowerCase(Locale.getDefault()).contains(query)) shown.add(target);
        }
        if (shown.isEmpty()) return;
        boolean open = !query.isEmpty() || prefs.getBoolean("share-open-" + key, true);
        LinearLayout box = column();
        box.setPadding(dp(4), dp(2), dp(4), dp(open ? 6 : 2));
        box.setBackground(shape(RAISED, LINE, 14));
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(10), dp(9), dp(8), dp(9));
        heading.setBackground(ripple(shape(0x00000000, 0x00000000, 12)));
        heading.addView(label(title + " · " + shown.size(), 14, BLUE, true), new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(label(open ? "▾" : "▸", 18, DIM, false));
        heading.setContentDescription(getString(open ? R.string.chat_section_hide_desc : R.string.chat_section_show_desc, title, shown.size()));
        if (query.isEmpty()) heading.setOnClickListener(v -> {
            prefs.edit().putBoolean("share-open-" + key, !open).apply();
            redraw.run();
        });
        box.addView(heading);
        if (open) for (ForwardTarget target : shown) box.addView(targetRow(target, from, pick));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, -2);
        gap.setMargins(0, dp(8), 0, 0);
        list.addView(box, gap);
    }

    private View targetRow(ForwardTarget target, Wire.Network from, Consumer<ForwardTarget> pick) {
        int ink = networkColor(target.net);
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(6), dp(8), dp(6), dp(8));
        line.setBackground(ripple(shape(0x00000000, 0x00000000, 12)));
        ImageView logo = new ImageView(this);
        logo.setImageResource(BROADCAST.equals(target.peer) ? R.drawable.ic_tab_chat : networkLogo(target.net));
        logo.setColorFilter(ink);
        logo.setPadding(dp(7), dp(7), dp(7), dp(7));
        GradientDrawable halo = new GradientDrawable();
        halo.setShape(GradientDrawable.OVAL);
        halo.setStroke(Math.max(1, dp(1.5f)), withAlpha(ink, .6f));
        logo.setBackground(halo);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(logo, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout texts = column();
        texts.setPadding(dp(10), 0, dp(6), 0);
        TextView name = label(target.title, 14, TEXT, true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        texts.addView(label(target.net.title + " · " + target.detail, 11, DIM, false));
        line.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        boolean cross = from != null && target.net != from;
        if (cross) {
            TextView bridge = label(from.title + " → " + target.net.title, 10, ink, true);
            bridge.setPadding(dp(7), dp(2), dp(7), dp(3));
            bridge.setBackground(shape(withAlpha(ink, .12f), withAlpha(ink, .12f), 9));
            line.addView(bridge);
        }
        line.setContentDescription(target.title + ", " + target.net.title + ", " + target.detail + (cross ? ", " + getString(R.string.chat_via_other_network) : ""));
        line.setOnClickListener(v -> pick.accept(target));
        return line;
    }
    /**
     * Sends the messages to a conversation of either network. Text that came from someone else carries who wrote it
     * and, across networks, where it came from ("↪ Ana (Meshtastic): …"); a text longer than the target network takes
     * goes in numbered parts; a location goes as a location (Meshtastic waypoint or MeshCore geo: text); voice as voice.
     */
    private void forward(List<Store.Chat> messages, Wire.Network net, String target, int ch) {
        if (mesh == null) return;
        RadioSession radio = radio(net);
        if (radio == null || !radio.ready) {
            say(getString(R.string.chat_forward_queued, net.title));
        }
        int sent = 0;
        try {
            for (Store.Chat message : messages) {
                if (message.audio != null) {
                    Store.Chat original = audioMessage(message);
                    if (original == null) continue;
                    mesh.sendVoice(net, target, ch, original.audio);
                    sent++;
                    continue;
                }
                double[] spot = RadioPackets.location(message.body);
                if (spot != null) {
                    String place = RadioPackets.locationName(message.body);
                    if (!message.outgoing) place = clipWords(nodeName(message.net, message.author) + " · " + place, 28);
                    mesh.sendLocation(net, target, ch, spot[0], spot[1], place);
                    sent++;
                    continue;
                }
                String body = message.body;
                if (!message.outgoing) {
                    body = "↪ " + nodeName(message.net, message.author) + (message.net != net ? " (" + message.net.title + ")" : "") + ": " + body;
                }
                boolean reliable = BROADCAST.equals(target) ? mesh.group(net, ch) != null : prefs.getBoolean("private-receipts", false);
                for (String part : forwardParts(body, net, BROADCAST.equals(target))) {
                    mesh.sendText(net, target, ch, part, reliable);
                }
                sent++;
            }
            network = net;
            choose(target, ch);
            if (sent > 0 && messages.get(0).net != net) say(getString(R.string.chat_forwarded_across, messages.get(0).net.title, net.title));
        } catch (IOException | RuntimeException e) { say(e.getMessage()); }
    }

    private static String clipWords(String text, int max) { return text.length() <= max ? text : text.substring(0, max - 1) + "…"; }

    /**
     * Splits a text for the byte limit of the target network (MeshCore 100 on channels and 145 in private, Meshtastic
     * 200), between words where it can, and numbers the parts "(1/2)".
     */
    static List<String> forwardParts(String text, Wire.Network net, boolean group) {
        int max = net == Wire.Network.MESHCORE ? (group ? 100 : 145) : 200;
        text = text.trim();
        if (Wire.utf(text).length <= max) return Collections.singletonList(text);
        int room = max - 8;
        List<String> parts = new ArrayList<>();
        StringBuilder piece = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            if (Wire.utf(piece + ch).length > room) {
                int cut = piece.lastIndexOf(" ");
                if (cut > room / 2) {
                    parts.add(piece.substring(0, cut).trim());
                    piece.delete(0, cut + 1);
                } else {
                    parts.add(piece.toString().trim());
                    piece.setLength(0);
                }
            }
            piece.append(ch);
            i += Character.charCount(cp);
        }
        if (piece.toString().trim().length() > 0) parts.add(piece.toString().trim());
        List<String> numbered = new ArrayList<>();
        for (int n = 0; n < parts.size(); n++) numbered.add(parts.get(n) + " (" + (n + 1) + "/" + parts.size() + ")");
        return numbered;
    }
    private void conversationOptions() {
        boolean group = BROADCAST.equals(peer);
        String conversation = MessageNotifier.key(network, peer, channel);
        boolean muted = mesh != null && mesh.notifier.muted(conversation);
        // The location goes from the pin beside the message box, a group's members are added in its details and
        // contacts in the Contacts tab.
        String[] options = {getString(group ? R.string.chat_group_settings : R.string.chat_contact_details),
                getString(muted ? R.string.chat_unmute : R.string.chat_mute), getString(R.string.chat_clear_history)};
        new FitDialog(this).setTitle(getString(R.string.chat_conversation)).setItems(options, (d, i) -> {
            if (i == 0) { if (group) groupOptions(); else contactDetails(network, peer); }
            else if (i == 1) {
                if (mesh == null) return;
                mesh.notifier.setMuted(conversation, !muted);
                say(getString(muted ? R.string.chat_notifications_on : R.string.chat_conversation_muted));
            }
            else if (mesh != null) confirmDelete(mesh.store.threadIds(network, peer, channel), true);
        }).setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void confirmDelete(List<String> ids, boolean thread) {
        if (ids.isEmpty()) { say(getString(R.string.chat_history_empty)); return; }
        new FitDialog(this).setTitle(getString(thread ? R.string.chat_clear_history_title : R.string.chat_delete_message_title))
                .setMessage(getString(R.string.chat_delete_local)).setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.chat_delete_confirm), (d, i) -> {
                    if (mesh == null) return;
                    if (replying != null && ids.contains(replying.id)) { replying = null; refreshReply(); }
                    mesh.deleteMessages(ids);
                    if (selectingMessages) setSelecting(false);
                }).show();
    }

    private void retryMessage(Store.Chat chat) {
        if (mesh == null) return;
        if (chat.audio != null) { chooseVoiceRetry(chat); return; }
        try { mesh.retryText(chat); }
        catch (IllegalStateException e) { say(e.getMessage()); }
    }

    private Store.Chat audioMessage(Store.Chat summary) {
        Store.Chat original = mesh == null ? null : mesh.store.chat(summary.id);
        if (original == null || original.audio == null) { say(getString(R.string.chat_audio_unavailable)); return null; }
        return original;
    }

    /** Sends the same clip again, as it is; AudioDec clips are an old format that is no longer sent. */
    private void chooseVoiceRetry(Store.Chat summary) {
        Store.Chat chat = audioMessage(summary);
        if (chat == null) return;
        if (AudioDecClip.matches(chat.audio)) { say(getString(R.string.chat_audiodec_unsupported)); return; }
        queueVoiceAgain(chat, chat.audio);
    }

    private void queueVoiceAgain(Store.Chat chat, byte[] audio) {
        if (mesh == null || isDestroyed()) return;
        try { mesh.resendVoice(chat, audio); }
        catch (IOException | RuntimeException e) { say(e.getMessage()); }
    }

    private void tickPresence() {
        renderRadioActivity();
        if (refreshContactProfile != null) refreshContactProfile.run();
        if (page == 0 && threadOpen) { renderPeerStatus(); scanPresence(); }
        else if (page == 0) refreshThreads();
        else if (page == 1) refreshContacts();
        else if (page == 4) devices();
        else if (page == 3) settingsStatus();
        handler.postDelayed(presenceClock, page == 3 ? 1000 : 3000);
    }

    private String settingsStatusShown = "";

    /** What the radio cards at the top of Ajustes show: link state, reconnection, name and battery. */
    private String settingsStatusSignature() {
        StringBuilder signature = new StringBuilder();
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession device = radio(net);
            signature.append(net).append(device == null ? "-" : device.ready + ":" + device.stopped + ":" + device.deviceName + ":" + device.model
                    + ":" + device.firmware);
            if (mesh != null) signature.append(mesh.reconnectStatus(net)).append(mesh.autoReconnect(net));
        }
        return signature.toString();
    }

    private String settingsVolatileShown = "";

    /** Battery and voltage of the radio cards: they change often and redraw only those cards. */
    private String settingsVolatileSignature() {
        StringBuilder signature = new StringBuilder();
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession device = radio(net);
            signature.append(net).append(device == null ? "-" : device.voltage + ":" + device.battery);
            if (mesh != null) signature.append(mesh.batteryPercent(net));
        }
        return signature.toString();
    }

    /** Redraws Ajustes as soon as a radio connects, drops or changes its reconnection state, keeping the scroll. */
    private void settingsStatus() {
        if (page != 3 || settingsContent == null) return;
        if (!settingsStatusSignature().equals(settingsStatusShown)) { refreshSettingsInPlace(); return; }
        String readings = settingsVolatileSignature();
        if (readings.equals(settingsVolatileShown)) return;
        settingsVolatileShown = readings;
        refreshRadioHeaders();
    }

    /**
     * Rebuilds the rows of Ajustes inside the views already on screen and puts the scroll back before the next frame
     * (as the conversation does): no blank frame, no jump to the top.
     */
    private void refreshSettingsInPlace() {
        if (page != 3) return;
        if (settingsContent == null || !(settingsContent.getParent() instanceof ScrollView)) { drawPage(); return; }
        ScrollView scroller = (ScrollView) settingsContent.getParent();
        int y = scroller.getScrollY();
        fillSettings();
        scrollBeforeDraw(scroller, () -> y);
    }

    /** Only the radio card at the top of each tab: new battery or voltage, same list and scroll. */
    private void refreshRadioHeaders() {
        for (Map.Entry<Wire.Network, View> entry : new ArrayList<>(settingsHeaders.entrySet())) {
            View old = entry.getValue();
            if (!(old.getParent() instanceof android.view.ViewGroup)) continue;
            android.view.ViewGroup parent = (android.view.ViewGroup) old.getParent();
            int at = parent.indexOfChild(old);
            Wire.Network net = entry.getKey();
            inPalette(net, () -> {
                View fresh = radioHeader(net, radio(net));
                parent.removeViewAt(at);
                parent.addView(fresh, at, old.getLayoutParams());
                settingsHeaders.put(net, fresh);
            });
        }
    }

    /** Same pattern as the conversation: the scroll position is applied in the pre-draw pass of the next frame. */
    private void scrollBeforeDraw(ScrollView view, java.util.function.IntSupplier target) {
        view.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (view.getViewTreeObserver().isAlive()) view.getViewTreeObserver().removeOnPreDrawListener(this);
                view.scrollTo(0, Math.max(0, target.getAsInt()));
                return true;
            }
        });
        view.invalidate();
    }

    private boolean activityShown;

    /** Charge of a radio: the reported percent, or one estimated from the voltage (marked "≈"). */
    private String radioCharge(RadioSession radio) {
        if (radio.externalPower) return getString(R.string.chat_plugged_in);
        boolean appCalc = mesh != null && mesh.batteryProfile(radio.network).appCalc;
        if (!appCalc && radio.battery != null && radio.battery >= 0 && radio.battery <= 100) return radio.battery + "%";
        int estimate = mesh == null ? -1 : mesh.batteryPercent(radio.network);
        return estimate < 0 ? "—%" : "≈" + estimate + "%";
    }

    /** Charts under a connected radio in Conexões: charge over the last 24 hours and packets per hour. */
    private void usageCharts(LinearLayout card, RadioSession radio, int networkColor) {
        long now = System.currentTimeMillis();
        UsageHistory history = mesh.usage(radio.network);
        List<UsageHistory.Sample> samples = history.samples(now);
        int[] hourly = history.hourly(now);
        int peak = 0;
        for (int i = 1; i < hourly.length; i++) if (hourly[i] > hourly[peak]) peak = i;
        long firstHour = now - Math.floorMod(now, UsageHistory.HOUR) - 23 * UsageHistory.HOUR;

        double drop = history.dropPerHour(now);
        card.addView(chartHeading(getString(R.string.conn_chart_charge),
                Double.isNaN(drop) ? "" : String.format(Locale.getDefault(), drop >= 0 ? "−%.1f%%/h" : "+%.1f%%/h", Math.abs(drop))), chartTop(10));
        UsageChart charge = new UsageChart(true, samples, hourly, peak, firstHour, now, networkColor);
        charge.setContentDescription(getString(R.string.conn_chart_charge));
        card.addView(charge, new LinearLayout.LayoutParams(-1, dp(96)));

        int packets = hourly[peak];
        card.addView(chartHeading(getString(R.string.conn_chart_usage), packets == 0 ? ""
                : getResources().getQuantityString(R.plurals.conn_chart_peak, packets, hourLabel(firstHour + peak * UsageHistory.HOUR), packets)), chartTop(8));
        UsageChart usage = new UsageChart(false, samples, hourly, peak, firstHour, now, networkColor);
        usage.setContentDescription(getString(R.string.conn_chart_usage));
        card.addView(usage, new LinearLayout.LayoutParams(-1, dp(72)));
        boolean plugged = false;
        for (UsageHistory.Sample sample : samples) plugged |= sample.plugged;
        if (packets > 0 || plugged) {
            android.text.SpannableStringBuilder legend = new android.text.SpannableStringBuilder();
            if (packets > 0) legendItem(legend, networkColor, getString(R.string.conn_chart_peak_hour));
            if (plugged) legendItem(legend, withAlpha(BLUE, .6f), getString(R.string.chat_plugged_in));
            TextView key = label(legend, 11, DIM, false);
            key.setSingleLine(true);
            key.setPadding(0, dp(2), 0, 0);
            card.addView(key);
        }
        if (samples.size() < 2 && packets == 0) {
            TextView empty = label(getString(R.string.conn_chart_empty), 12, DIM, false);
            empty.setPadding(0, dp(4), 0, dp(2));
            card.addView(empty);
        }
    }

    private static void legendItem(android.text.SpannableStringBuilder legend, int color, String name) {
        if (legend.length() > 0) legend.append("     ");
        int at = legend.length();
        legend.append("■ ");
        legend.setSpan(new android.text.style.ForegroundColorSpan(color), at, at + 1, 0);
        legend.append(name);
    }

    private LinearLayout.LayoutParams chartTop(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        return params;
    }

    /** Chart title on the left and its summary on the right, on one line. */
    private LinearLayout chartHeading(String title, String summary) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(title, 13, TEXT, true);
        name.setSingleLine(true);
        line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (!summary.isEmpty()) {
            TextView detail = label(summary, 11, DIM, false);
            detail.setSingleLine(true);
            detail.setPadding(dp(8), 0, 0, 0);
            line.addView(detail);
        }
        return line;
    }

    /** Hour of the day for the charts: "13h", or "13:00" in English. */
    private String hourLabel(long time) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTimeInMillis(time);
        return getString(R.string.conn_chart_hour, calendar.get(java.util.Calendar.HOUR_OF_DAY));
    }

    /** One of the two charts in Conexões, drawn with the app's colours. */
    private final class UsageChart extends View {
        private final boolean chargeChart;
        private final List<UsageHistory.Sample> samples;
        private final int[] hourly;
        private final int peak, color;
        private final long start, now;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        UsageChart(boolean chargeChart, List<UsageHistory.Sample> samples, int[] hourly, int peak, long start, long now, int color) {
            super(MainActivity.this);
            this.chargeChart = chargeChart; this.samples = samples; this.hourly = hourly;
            this.peak = peak; this.start = start; this.now = now; this.color = color;
        }

        @Override protected void onDraw(android.graphics.Canvas canvas) {
            float w = getWidth(), h = getHeight(), text = dp(10), left = chargeChart ? dp(24) : 0, bottom = h - text - dp(5);
            float top = dp(4), span = 24f * UsageHistory.HOUR;
            paint.setTextSize(text);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(DIM);
            for (int i = 0; i < 24; i += 6) canvas.drawText(hourLabel(start + i * UsageHistory.HOUR), left + (w - left) * i / 24f, h - dp(2), paint);
            if (chargeChart) drawCharge(canvas, w, left, top, bottom, span);
            else drawBars(canvas, w, top, bottom);
        }

        private float x(long time, float w, float left, float span) { return left + (w - left) * Math.max(0f, Math.min(1f, (time - start) / span)); }

        private void drawCharge(android.graphics.Canvas canvas, float w, float left, float top, float bottom, float span) {
            float height = bottom - top;
            for (int level : new int[]{100, 50, 0}) {
                float y = top + height * (100 - level) / 100f;
                paint.setColor(LINE);
                paint.setStrokeWidth(dp(1));
                canvas.drawLine(left, y, w, y, paint);
                paint.setColor(DIM);
                canvas.drawText(String.valueOf(level), 0, y + dp(3.5f), paint);
            }
            for (int i = 0; i < samples.size(); i++) {
                UsageHistory.Sample s = samples.get(i);
                if (!s.plugged) continue;
                long end = i + 1 < samples.size() ? samples.get(i + 1).time : now;
                if (end - s.time > 30 * 60_000L) end = s.time + 30 * 60_000L;
                paint.setColor(withAlpha(BLUE, .16f));
                canvas.drawRect(x(s.time, w, left, span), top, Math.max(x(end, w, left, span), x(s.time, w, left, span) + dp(2)), bottom, paint);
            }
            boolean light = android.graphics.Color.red(BG) > 0x80;
            int low = light ? 0xffc62f45 : 0xffff8a8f;
            paint.setColor(low);
            paint.setStrokeWidth(dp(1));
            paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(3), dp(3)}, 0));
            float y20 = top + height * .8f;
            canvas.drawLine(left, y20, w, y20, paint);
            paint.setPathEffect(null);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            paint.setColor(color);
            android.graphics.Path line = new android.graphics.Path();
            UsageHistory.Sample previous = null;
            for (UsageHistory.Sample s : samples) {
                float px = x(s.time, w, left, span), py = top + height * (100 - s.percent) / 100f;
                // More than half an hour without readings (radio away): the line breaks there.
                if (previous == null || s.time - previous.time > 30 * 60_000L) line.moveTo(px, py);
                else line.lineTo(px, py);
                previous = s;
            }
            canvas.drawPath(line, paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            if (previous != null) canvas.drawCircle(x(previous.time, w, left, span), top + height * (100 - previous.percent) / 100f, dp(2.5f), paint);
        }

        private void drawBars(android.graphics.Canvas canvas, float w, float top, float bottom) {
            paint.setColor(LINE);
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(0, bottom, w, bottom, paint);
            int most = 0;
            for (int count : hourly) most = Math.max(most, count);
            if (most == 0) return;
            float slot = w / 24f, gap = Math.max(dp(1), slot * .18f);
            for (int i = 0; i < 24; i++) {
                if (hourly[i] == 0) continue;
                float barTop = bottom - Math.max(dp(2), (bottom - top) * hourly[i] / (float) most);
                paint.setColor(i == peak ? color : withAlpha(color, .45f));
                canvas.drawRect(i * slot + gap / 2, barTop, (i + 1) * slot - gap / 2, bottom, paint);
            }
        }
    }

    /** Charge 0-100 of a radio (reported, else estimated from the voltage), or -1 when unknown. */
    private int chargeLevel(RadioSession radio) {
        boolean appCalc = mesh != null && mesh.batteryProfile(radio.network).appCalc;
        if (!appCalc && radio.battery != null && radio.battery >= 0 && radio.battery <= 100) return radio.battery;
        return mesh == null ? -1 : mesh.batteryPercent(radio.network);
    }

    /** Read-only battery reading of a connected radio for its card in Conexões, coloured by charge; blue with a bolt when plugged in. */
    private TextView batteryChip(RadioSession radio) {
        boolean light = android.graphics.Color.red(BG) > 0x80;
        int level = chargeLevel(radio);
        int color = radio.externalPower ? BLUE : level < 0 ? DIM
                : level >= 50 ? (light ? 0xff1f9a52 : 0xff67ea94) : level >= 20 ? (light ? 0xffb26a00 : 0xfffbc94a) : (light ? 0xffc62f45 : 0xffff8a8f);
        String charge = radioCharge(radio);
        String voltage = radio.voltage == null ? "— V" : String.format(Locale.getDefault(), "%.2f V", radio.voltage);
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(charge);
        text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, charge.length(), 0);
        text.append(" · ").append(voltage);
        text.setSpan(new android.text.style.ForegroundColorSpan(DIM), charge.length(), text.length(), 0);
        TextView chip = label(text, 12, color, false);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(9), dp(4), dp(10), dp(5));
        chip.setBackground(shape(withAlpha(color, .14f), withAlpha(color, .14f), 14));
        BatteryIcon icon = new BatteryIcon(color, radio.externalPower ? -1 : level, dp(1));
        icon.setBounds(0, 0, dp(22), dp(12));
        chip.setCompoundDrawables(icon, null, null, null);
        chip.setCompoundDrawablePadding(dp(6));
        chip.setContentDescription(getString(R.string.chat_card_battery_desc, radio.network.title, charge, voltage));
        return chip;
    }

    /** Battery outline filled to the charge; a bolt instead of the fill when plugged in (level -1). */
    private static final class BatteryIcon extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int color, level;
        private final float stroke;

        BatteryIcon(int color, int level, float stroke) { this.color = color; this.level = level; this.stroke = stroke * 1.4f; }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height(), nub = w * .1f, r = h * .22f;
            android.graphics.RectF body = new android.graphics.RectF(b.left + stroke / 2, b.top + stroke / 2, b.left + w - nub - stroke / 2, b.bottom - stroke / 2);
            paint.setColor(color);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            canvas.drawRoundRect(body, r, r, paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            canvas.drawRoundRect(new android.graphics.RectF(body.right + stroke / 2, b.top + h * .3f, b.right, b.bottom - h * .3f), r / 2, r / 2, paint);
            if (level < 0) {
                android.graphics.Path bolt = new android.graphics.Path();
                float cx = body.centerX(), top = body.top + stroke, bottom = body.bottom - stroke, half = (bottom - top) * .45f;
                bolt.moveTo(cx + half * .35f, top);
                bolt.lineTo(cx - half * .9f, (top + bottom) / 2 + half * .1f);
                bolt.lineTo(cx - half * .05f, (top + bottom) / 2 + half * .1f);
                bolt.lineTo(cx - half * .35f, bottom);
                bolt.lineTo(cx + half * .9f, (top + bottom) / 2 - half * .1f);
                bolt.lineTo(cx + half * .05f, (top + bottom) / 2 - half * .1f);
                bolt.close();
                canvas.drawPath(bolt, paint);
            } else if (level > 0) {
                float inset = stroke * 1.4f;
                float full = body.width() - 2 * inset;
                canvas.drawRoundRect(new android.graphics.RectF(body.left + inset, body.top + inset,
                        body.left + inset + full * Math.max(.08f, Math.min(1f, level / 100f)), body.bottom - inset), r / 2, r / 2, paint);
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** The connected radio the header shows: the open network's, else (Híbrido too) the first connected one. */
    private RadioSession headerSession() {
        RadioSession selected = hybrid ? null : radio(network);
        if (selected == null || !selected.ready) {
            for (Wire.Network other : Wire.Network.values()) {
                RadioSession candidate = radio(other);
                if (candidate != null && candidate.ready) { selected = candidate; break; }
            }
        }
        return selected;
    }

    /** Activity level 0-100 of a radio: full right after traffic, empty about 7.5 s later. */
    private static int activityLevel(RadioSession radio) {
        long age = Math.max(0L, System.currentTimeMillis() - radio.lastActivity);
        return (int) Math.max(0L, 100L - age / 75L);
    }

    private void renderRadioActivity() {
        RadioSession selected = headerSession();
        boolean show = selected != null && selected.ready;
        int ready = 0;
        for (Wire.Network net : Wire.Network.values()) if (radio(net) != null && radio(net).ready) ready++;
        boolean cards = show && ready > 1;
        radioCards.setVisibility(cards ? View.VISIBLE : View.GONE);
        radioTelemetry.setVisibility(show && !cards ? View.VISIBLE : View.GONE);
        radioActivity.setVisibility(show && !cards ? View.VISIBLE : View.GONE);
        if (cards) { renderRadioCards(); return; }
        java.util.Arrays.fill(cardShown, false);
        if (!show) return;
        String battery = radioCharge(selected);
        String voltage = selected.voltage == null ? "— V" : String.format(Locale.getDefault(), "%.2f V", selected.voltage);
        radioTelemetry.setText(selected.network.title + "   ·   " + battery + "   ·   " + voltage);
        int level = activityLevel(selected), current = radioActivity.getProgress();
        // Animated only when new activity raises it; screen and tab changes must not restart the bar.
        if (level != current) radioActivity.setProgress(level, activityShown && level > current + 5);
        activityShown = true;
    }

    private void renderRadioCards() {
        activityShown = false;
        for (Wire.Network net : Wire.Network.values()) {
            int i = net.ordinal();
            RadioSession radio = radio(net);
            String charge = radioCharge(radio);
            String voltage = radio.voltage == null ? "— V" : String.format(Locale.getDefault(), "%.2f V", radio.voltage);
            android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(charge);
            text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, charge.length(), 0);
            text.setSpan(new android.text.style.ForegroundColorSpan(TEXT), 0, charge.length(), 0);
            text.append(" · ").append(voltage);
            if (!text.toString().equals(cardText[i].getText().toString())) cardText[i].setText(text);
            ((View) cardText[i].getParent()).setContentDescription(getString(R.string.chat_card_battery_desc, net.title, charge, voltage));
            int level = activityLevel(radio), current = cardBar[i].getProgress();
            if (level != current) cardBar[i].setProgress(level, cardShown[i] && level > current + 5);
            cardShown[i] = true;
        }
    }

    private void renderPeerStatus() {
        if (peerStatus == null) return;
        if (BROADCAST.equals(peer)) {
            renderPublicBanner();
            peerStatus.setText(groupStatus(network, channel));
            peerStatus.setTextColor(DIM);
            String members = groupPresence(network, channel);
            peerSignal.setVisibility(members.isEmpty() ? View.GONE : View.VISIBLE);
            peerSignal.setText(members);
            return;
        }
        peerSignal.setVisibility(View.VISIBLE);
        renderContactStatus(peerStatus, peerSignal, contact(network, peer));
        renderPlatformBanner();
    }

    private long lastGroupProbe;

    /** Known participants of a group: closed-group roster or registered members, else who wrote in the open thread. */
    private List<String> groupMembers(Wire.Network net, int ch) {
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        if (mesh != null) {
            ManagedGroups.Group managed = managedGroup(net, ch);
            if (managed != null) for (ManagedGroups.Member member : mesh.managed.roster(managed)) { if (!member.revoked) ids.add(member.id); }
            else {
                MeshService.Group group = mesh.group(net, ch);
                if (group != null) ids.addAll(group.members);
            }
        }
        if (ids.isEmpty()) for (Store.Chat chat : visibleChats.values()) if (!chat.outgoing && contact(net, chat.author) != null) ids.add(chat.author);
        ids.removeIf(id -> isSelf(net, id));
        return new ArrayList<>(ids);
    }

    /** "3 de 5 online · sinal de −92 a −71 dBm" for the open group. */
    private String groupPresence(Wire.Network net, int ch) {
        List<String> members = groupMembers(net, ch);
        if (members.isEmpty()) return "";
        int online = 0;
        Integer weakest = null, strongest = null;
        for (String id : members) {
            Store.Node node = contact(net, id);
            if (!isOnline(node)) continue;
            online++;
            if (signalKnown(node.rssi)) {
                weakest = weakest == null ? node.rssi : Math.min(weakest, node.rssi);
                strongest = strongest == null ? node.rssi : Math.max(strongest, node.rssi);
            }
        }
        if (weakest == null) return getString(R.string.chat_group_online, online, members.size());
        return weakest.equals(strongest) ? getString(R.string.chat_group_online_signal, online, members.size(), weakest)
                : getString(R.string.chat_group_online_range, online, members.size(), weakest, strongest);
    }

    /**
     * Presence scan while a conversation is open: a contact not heard within the plan's interval is asked for
     * telemetry, so its answer refreshes "online" and the signal. In groups, one quiet member at a time, at most
     * once a minute, to keep the channel free.
     */
    private void scanPresence() {
        if (mesh == null) return;
        RadioSession session = radio(network);
        if (session == null || !session.ready) return;
        PowerPolicy.Plan plan = mesh.plan(network);
        if (!livePresence(network)) return;
        long interval = plan.presenceMinutes * 60_000L, now = System.currentTimeMillis();
        if (!BROADCAST.equals(peer)) {
            Store.Node node = contact(network, peer);
            if (node == null || now - node.heard > interval) mesh.probe(network, peer, interval);
            return;
        }
        if (android.os.SystemClock.elapsedRealtime() - lastGroupProbe < 60_000L) return;
        String target = null;
        long oldest = Long.MAX_VALUE;
        for (String id : groupMembers(network, channel)) {
            Store.Node node = contact(network, id);
            long heard = node == null ? 0 : node.heard;
            if (now - heard < interval || heard >= oldest) continue;
            oldest = heard;
            target = id;
        }
        if (target != null && mesh.probe(network, target, interval)) lastGroupProbe = android.os.SystemClock.elapsedRealtime();
    }

    /** A contact counts as online when heard within twice the plan's presence interval (at least 5 minutes). */
    private long onlineWindow(Wire.Network net) {
        if (mesh == null) return 5 * 60_000L;
        return Math.max(5, mesh.plan(net).presenceMinutes * 2) * 60_000L;
    }

    /** Live presence (with probes) runs in the Equilibrado, Desempenho and custom plans, not in Economia. */
    private boolean livePresence(Wire.Network net) {
        if (mesh == null) return false;
        PowerPolicy.Plan plan = mesh.plan(net);
        return plan.presenceMinutes > 0 && plan.profile != PowerPolicy.Profile.SAVER && !plan.forced;
    }

    private boolean isOnline(Store.Node node) {
        if (node == null || node.heard <= 0) return false;
        RadioSession session = radio(node.net);
        long age = System.currentTimeMillis() - node.heard;
        return session != null && session.ready && age >= 0 && age < onlineWindow(node.net);
    }

    /** "há 25 min", "há 3 h", "há 2 d" or "agora". */
    private String ago(long time) {
        long minute = Math.max(0L, System.currentTimeMillis() - time) / 60_000L;
        return minute == 0 ? getString(R.string.chat_ago_now) : minute < 60 ? getString(R.string.chat_ago_minutes, minute)
                : minute < 1440 ? getString(R.string.chat_ago_hours, minute / 60) : getString(R.string.chat_ago_days, minute / 1440);
    }

    /** "(−84 dBm)", "(SNR 5,5 dB)" or "". */
    private String signalNote(Store.Node node) {
        if (node == null) return "";
        if (signalKnown(node.rssi)) return "(" + node.rssi + " dBm)";
        if (node.snr != null) return String.format(Locale.getDefault(), "(SNR %.1f dB)", node.snr);
        return "";
    }

    /** {via network, gateway id} from MeshService.viaGateway → the gateway node's name on that network. */
    private String gatewayName(String[] gateway) {
        try { return nodeName(Wire.Network.valueOf(gateway[0]), gateway[1]); }
        catch (IllegalArgumentException unknown) { return gateway[1]; }
    }

    /** "● Online (−84 dBm)" or "Visto há 25 min (−97 dBm)", as in messaging apps. */
    private String presence(Store.Node node) {
        if (node == null || node.heard <= 0 || node.heard > System.currentTimeMillis() + 60_000L) return getString(R.string.chat_presence_unknown);
        String signal = signalNote(node);
        String suffix = signal.isEmpty() ? "" : " " + signal;
        RadioSession session = radio(node.net);
        if (session == null || !session.ready) {
            String[] gateway = mesh == null ? null : mesh.viaGateway(node.net, node.id);
            return gateway != null ? getString(R.string.chat_presence_gateway, gatewayName(gateway), ago(node.heard))
                    : getString(R.string.chat_presence_radio_off, ago(node.heard));
        }
        if (isOnline(node)) return getString(R.string.chat_online) + suffix;
        return getString(R.string.chat_seen, ago(node.heard)) + suffix + (livePresence(node.net) ? "" : " · " + getString(R.string.chat_saver_profile));
    }

    private String lastSignal(Store.Node node) {
        if (node != null && signalKnown(node.rssi)) return "Último sinal · RSSI " + node.rssi + " dBm"; // chave interna
        if (node != null && node.snr != null) return String.format(Locale.getDefault(), "Último sinal · SNR %.1f dB", node.snr); // chave interna
        return "Sinal ainda sem medição"; // chave interna
    }

    private void renderContactStatus(TextView status, TextView signal, Store.Node node) {
        status.setText(presence(node));
        status.setTextColor(isOnline(node) ? ACCENT : DIM);
        signal.setVisibility(View.GONE);
    }

    private void addContactStatus(LinearLayout parent, Store.Node node) {
        parent.addView(label(presence(node), 12, isOnline(node) ? ACCENT : DIM, false));
    }
    private Store.Node contact(Wire.Network net, String id) {
        for (Store.Node node : nodes) if (node.net == net && node.id.equals(id)) return node;
        return null;
    }

    private boolean isSelf(Wire.Network net, String id) {
        RadioSession session = radio(net);
        return id.equals(session != null && !session.self.isEmpty() ? session.self : prefs.getString(net.name() + ":last-self", ""));
    }

    private TreeSet<Integer> knownChannels(Wire.Network net) {
        TreeSet<Integer> list = new TreeSet<>();
        list.add(0);
        RadioSession session = radio(net);
        if (session != null) list.addAll(session.channels.keySet());
        if (mesh != null) {
            for (Store.ThreadRow thread : mesh.store.threads(net)) if (BROADCAST.equals(thread.peer)) list.add(thread.channel);
            for (ManagedGroups.Group group : mesh.managed.list(net)) list.add(group.channel);
        }
        return list;
    }

    private ManagedGroups.Group managedGroup(Wire.Network net, int ch) {
        return ch < ManagedGroups.FIRST_CHANNEL || mesh == null ? null : mesh.managed.at(net, ch);
    }

    private String groupStatus(Wire.Network net, int ch) {
        ManagedGroups.Group managed = managedGroup(net, ch);
        if (managed != null) {
            switch (managed.state) {
                case ManagedGroups.PENDING: return mesh.managed.admissionExpired(managed)
                        ? getString(R.string.chat_group_request_unanswered) : getString(R.string.chat_group_waiting_admin);
                case ManagedGroups.REVOKED: return getString(R.string.chat_group_revoked);
                case ManagedGroups.ARCHIVE: return getString(R.string.chat_group_local_history);
                default: return getString(managed.administrator() ? R.string.chat_group_closed_admin : R.string.chat_group_closed_member);
            }
        }
        MeshService.Group group = mesh == null ? null : mesh.group(net, ch);
        if (group != null) return getResources().getQuantityString(R.plurals.chat_group_registered, group.members.size(), group.members.size());
        return ch == 0 ? getString(R.string.chat_default_public_channel, net.title) : getString(R.string.chat_network_channel);
    }

    private String channelName(Wire.Network net, int ch) {
        ManagedGroups.Group group = managedGroup(net, ch);
        if (group != null) return group.title();
        RadioSession session = radio(net);
        String name = session == null ? "" : session.channels.getOrDefault(ch, "");
        if (!name.isEmpty()) return name;
        if (ch == 0) return defaultChannelName(net, session);
        return getString(R.string.chat_channel_number, ch);
    }


    /**
     * The public channel each platform ships with: Meshtastic names an unnamed primary channel after the modem
     * preset (LongFast by default); MeshCore's first channel is "Public".
     */
    private static String defaultChannelName(Wire.Network net, RadioSession session) {
        if (net == Wire.Network.MESHCORE) return "Public";
        int preset = session == null ? 0 : session.modemPreset;
        return preset < 0 ? "Custom" : LoraPlans.preset(preset).name;
    }

    private boolean radioReady(Wire.Network net) { RadioSession session = radio(net); return session != null && session.ready; }

    private boolean radioConfigured(Wire.Network net) { return !prefs.getString(net.name() + ":endpoint", "").isEmpty(); }

    /** Reconnects a radio set up before, or opens Conexões to set one up. */
    private void reconnectRadio(Wire.Network net) {
        if (mesh == null) return;
        if (!radioConfigured(net)) { openPage(4); return; }
        mesh.reconnectNow(net);
        say(getString(R.string.chat_reconnecting, net.title));
    }

    /** "Rádio MeshCore desconectado · envio indisponível", with Reconectar, at the top of a list. */
    private void offlineCard(LinearLayout parent, Wire.Network net) {
        LinearLayout card = row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(8), dp(6), dp(8));
        card.setBackground(shape(PANEL, LINE, 14));
        ImageView logo = new ImageView(this);
        logo.setImageResource(networkLogo(net));
        logo.setColorFilter(networkColor(net));
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(logo, new LinearLayout.LayoutParams(dp(16), dp(16)));
        LinearLayout copy = column();
        copy.setPadding(dp(10), 0, dp(6), 0);
        copy.addView(label(getString(R.string.chat_radio_disconnected, net.title), 14, TEXT, true));
        copy.addView(label(getString(R.string.chat_offline_queue, net.title), 12, DIM, false));
        card.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        Button again = action(getString(radioConfigured(net) ? R.string.chat_reconnect : R.string.chat_connect), false, () -> reconnectRadio(net));
        card.addView(again);
        parent.addView(card, spaced(-2));
    }

    /** Híbrido: conversations of both protocols in one list, newest first, each row with its network's mark. */
    private void refreshHybridThreads() {
        StringBuilder signature = new StringBuilder("hybrid").append(groupThreads).append(threadSearch);
        List<Object[]> rows = new ArrayList<>();
        java.util.EnumSet<Wire.Network> present = java.util.EnumSet.noneOf(Wire.Network.class);
        for (Wire.Network net : Wire.Network.values()) {
            List<Store.ThreadRow> list = mesh == null ? Collections.<Store.ThreadRow>emptyList() : mesh.store.threads(net);
            signature.append(net).append(radioReady(net));
            TreeSet<Integer> silent = groupThreads ? knownChannels(net) : new TreeSet<>();
            for (Store.ThreadRow thread : list) {
                if (BROADCAST.equals(thread.peer) != groupThreads) continue;
                silent.remove(thread.channel);
                rows.add(new Object[]{net, thread, thread.channel});
                present.add(net);
                signature.append(thread.peer).append(thread.channel).append(thread.time).append(thread.text);
            }
            // As in the single-network list: the public channel, the radio's channels and the closed groups are offered
            // even before their first message (the public one only with that radio set up).
            if (groupThreads) {
                if (!radioConfigured(net) && !radioReady(net)) silent.remove(0);
                for (int ch : silent) { rows.add(new Object[]{net, null, ch}); present.add(net); }
                for (int ch : knownChannels(net)) signature.append(net).append(ch).append(channelName(net, ch)).append(groupStatus(net, ch));
            }
            Map<String, Integer> unread = mesh == null ? Collections.<String, Integer>emptyMap() : mesh.store.unreadCounts(net);
            hybridUnread.put(net, unread);
            signature.append(unread);
        }
        for (Store.Node node : nodes) {
            signature.append(node.net).append(node.id).append(node.label()).append(node.favorite).append(presence(node))
                    .append(lastSignal(node)).append(usesApp(node.net, node.id)).append(invitedAt(node.net, node.id) > 0);
        }
        if (signature.toString().equals(threadSignature)) return;
        threadSignature = signature.toString();
        threadRows.removeAllViews();
        for (Wire.Network net : Wire.Network.values()) if (!radioReady(net) && (radioConfigured(net) || present.contains(net))) offlineCard(threadRows, net);
        // Each network's public channel leads the groups (Meshtastic, then MeshCore), as in the single-network list;
        // then the newest first, and channels without messages last.
        rows.sort((a, b) -> {
            boolean pa = groupThreads && (Integer) a[2] == 0, pb = groupThreads && (Integer) b[2] == 0;
            if (pa != pb) return pa ? -1 : 1;
            if (pa) return ((Wire.Network) a[0]).compareTo((Wire.Network) b[0]);
            return Long.compare(b[1] == null ? 0 : ((Store.ThreadRow) b[1]).time, a[1] == null ? 0 : ((Store.ThreadRow) a[1]).time);
        });
        int shown = 0;
        for (Object[] item : rows) {
            Wire.Network net = (Wire.Network) item[0];
            Store.ThreadRow thread = (Store.ThreadRow) item[1];
            if (groupThreads) {
                int ch = (Integer) item[2];
                String title = channelName(net, ch);
                if (!matchesSearch(title, thread == null ? "" : thread.text)) continue;
                threadRow(title, thread == null ? groupStatus(net, ch) : snippet(withoutQuote(thread.text), 76), thread == null ? 0 : thread.time, false,
                        () -> { network = net; choose(BROADCAST, ch); }, null, net, null, BROADCAST, ch);
            } else {
                if (!matchesSearch(nodeName(net, thread.peer), thread.text, thread.peer)) continue;
                Store.Node node = contact(net, thread.peer);
                LinearLayout summary = threadRow(nodeName(net, thread.peer), snippet(withoutQuote(thread.text), 76), thread.time,
                        node != null && node.favorite, () -> { network = net; choose(thread.peer, thread.channel); },
                        () -> contactDetails(net, thread.peer), net, thread.peer, thread.peer, 0);
                addContactStatus(summary, node);
            }
            shown++;
        }
        if (shown == 0) {
            LinearLayout empty = card();
            empty.addView(label(getString(threadSearch.trim().isEmpty() ? (groupThreads ? R.string.chat_no_groups : R.string.chat_no_direct) : R.string.chat_no_results), 16, TEXT, true));
            if (threadSearch.trim().isEmpty()) {
                empty.addView(label(getString(R.string.chat_hybrid_empty_hint), 13, DIM, false));
                if (!groupThreads) addOption(empty, action(getString(R.string.chat_open_contacts), false, () -> openPage(1)));
            }
            threadRows.addView(empty);
        }
        if (groupThreads) {
            threadRows.addView(action(getString(R.string.chat_join_by_invite), false, () -> joinGroup("")));
            threadRows.addView(action(getString(R.string.chat_open_channel_number), false, () -> {
                withNetwork(getString(R.string.chat_open_channel_which_network), net -> {
                    EditText number = number(getString(R.string.chat_channel_range), 0);
                    form(getString(R.string.chat_open_channel_on, net.title), number, getString(R.string.action_open), () -> { network = net; choose(BROADCAST, bounded(number.getText().toString(), 0, 255)); });
                });
            }));
        }
    }

    private void refreshThreads() {
        if (threadRows == null) return;
        if (hybrid) { refreshHybridThreads(); return; }
        List<Store.ThreadRow> conversations = mesh == null ? Collections.emptyList() : mesh.store.threads(network);
        StringBuilder signature = new StringBuilder(network.name()).append(groupThreads).append(threadSearch).append(radioReady(network));
        for (Store.ThreadRow thread : conversations) signature.append(thread.peer).append(thread.channel).append(thread.time).append(thread.text);
        TreeSet<Integer> groups = groupThreads ? knownChannels(network) : new TreeSet<>();
        for (int ch : groups) signature.append(channelName(network, ch)).append(groupStatus(network, ch));
        for (Store.Node node : nodes) if (node.net == network) {
            signature.append(node.id).append(node.label()).append(node.favorite).append(presence(node)).append(lastSignal(node))
                    .append(usesApp(node.net, node.id)).append(invitedAt(node.net, node.id) > 0);
        }
        java.util.Map<String, Integer> unread = mesh == null ? Collections.emptyMap() : mesh.store.unreadCounts(network);
        signature.append(unread);
        if (signature.toString().equals(threadSignature)) return;
        threadSignature = signature.toString();
        threadRows.removeAllViews();
        threadUnread = unread;
        if (!radioReady(network) && (radioConfigured(network) || !conversations.isEmpty())) offlineCard(threadRows, network);
        if (groupThreads) {
            // The platform's default public channel always leads the list, even before any message.
            if (matchesSearch(channelName(network, 0))) {
                Store.ThreadRow publicThread = null;
                for (Store.ThreadRow thread : conversations) if (BROADCAST.equals(thread.peer) && thread.channel == 0) { publicThread = thread; break; }
                threadRow(channelName(network, 0), publicThread == null ? groupStatus(network, 0) : snippet(withoutQuote(publicThread.text), 76),
                        publicThread == null ? 0 : publicThread.time, false, () -> choose(BROADCAST, 0), null, network, null, BROADCAST, 0);
            }
            groups.remove(0);
            for (Store.ThreadRow thread : conversations) {
                if (BROADCAST.equals(thread.peer) && thread.channel == 0) continue;
                if (!BROADCAST.equals(thread.peer) || !matchesSearch(channelName(network, thread.channel), thread.text)) continue;
                threadRow(channelName(network, thread.channel), snippet(withoutQuote(thread.text), 76), thread.time, false,
                        () -> choose(BROADCAST, thread.channel), null, network, null, BROADCAST, thread.channel);
                groups.remove(thread.channel);
            }
            for (int ch : groups) if (matchesSearch(channelName(network, ch))) threadRow(channelName(network, ch), groupStatus(network, ch), 0, false, () -> choose(BROADCAST, ch), null, network, null, BROADCAST, ch);
            threadRows.addView(action(getString(R.string.chat_join_by_invite), false, () -> joinGroup("")));
            threadRows.addView(action(getString(R.string.chat_open_channel_number), false, () -> {
                EditText number = number(getString(R.string.chat_channel_range), 0);
                form(getString(R.string.chat_open_channel), number, getString(R.string.action_open), () -> choose(BROADCAST, bounded(number.getText().toString(), 0, 255)));
            }));
        } else {
            java.util.Set<String> displayed = new java.util.HashSet<>();
            for (Store.ThreadRow thread : conversations) {
                if (BROADCAST.equals(thread.peer) || !matchesSearch(nodeName(network, thread.peer), thread.text, thread.peer)) continue;
                displayed.add(thread.peer);
                Store.Node node = contact(network, thread.peer);
                LinearLayout summary = threadRow(nodeName(network, thread.peer), snippet(withoutQuote(thread.text), 76),
                        thread.time, node != null && node.favorite, () -> choose(thread.peer, thread.channel),
                        () -> contactDetails(network, thread.peer), network, thread.peer, thread.peer, 0);
                addContactStatus(summary, node);
            }
            if (displayed.isEmpty()) {
                LinearLayout empty = card();
                empty.addView(label(getString(threadSearch.trim().isEmpty() ? R.string.chat_no_direct : R.string.chat_no_results), 16, TEXT, true));
                if (threadSearch.trim().isEmpty()) {
                    empty.addView(label(getString(R.string.chat_direct_empty_hint), 13, DIM, false));
                    addOption(empty, action(getString(R.string.chat_open_contacts), false, () -> openPage(1)));
                }
                threadRows.addView(empty);
            }
        }
    }

    private boolean matchesSearch(String... values) {
        String search = threadSearch.trim().toLowerCase(Locale.ROOT);
        if (search.isEmpty()) return true;
        for (String value : values) if (value.toLowerCase(Locale.ROOT).contains(search)) return true;
        return false;
    }

    private LinearLayout threadRow(String title, String preview, long time, boolean favorite, Runnable open, Runnable details) {
        return threadRow(title, preview, time, favorite, open, details, null, null, null, 0);
    }

    /** Unread counts of the conversation list being drawn, keyed "peer:channel" (see {@link Store#unreadCounts}). */
    private java.util.Map<String, Integer> threadUnread = Collections.emptyMap();

    /** A conversation row; for a private one ({@code peerId} set) also the network logo, the Mesh Unity mark and the invite. */
    private LinearLayout threadRow(String title, String preview, long time, boolean favorite, Runnable open, Runnable details,
                                   Wire.Network net, String peerId, String conversationPeer, int conversationChannel) {
        LinearLayout line = row();
        line.setPadding(dp(10), dp(8), dp(10), dp(8));
        // Beside the open conversation (tablets), its row in the list is marked.
        boolean current = listPaneWidth > 0 && threadOpen && net == network && conversationPeer != null && conversationPeer.equals(peer)
                && (!BROADCAST.equals(peer) || conversationChannel == channel);
        line.setBackground(ripple(shape(current ? RAISED : PANEL, current ? ACCENT : LINE, 14)));
        line.setOnClickListener(view -> open.run());
        line.setFocusable(true);
        TextView avatar = avatar(title, 46, false);
        if (details != null) {
            avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            avatar.setContentDescription(getString(R.string.chat_details_of, title));
            avatar.setOnClickListener(view -> details.run());
        }
        boolean app = peerId != null && usesApp(net, peerId);
        if (app) {
            FrameLayout holder = new FrameLayout(this);
            holder.addView(avatar, new FrameLayout.LayoutParams(dp(48), dp(48)));
            holder.addView(appMark(), new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.BOTTOM | Gravity.END));
            line.addView(holder, new LinearLayout.LayoutParams(dp(50), dp(50)));
        } else line.addView(avatar, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout copy = column();
        copy.setPadding(dp(10), 0, dp(4), 0);
        TextView name = label(favorite ? title + " ★" : title, 16, TEXT, true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        // Híbrido: a row whose radio is away is faded (its messages would only wait in the queue).
        if (hybrid && net != null && !radioReady(net)) line.setAlpha(.55f);
        if (peerId != null || hybrid && net != null) {
            LinearLayout heading = row();
            heading.setGravity(Gravity.CENTER_VERTICAL);
            ImageView logo = new ImageView(this);
            logo.setImageResource(networkLogo(net));
            logo.setColorFilter(networkColor(net));
            logo.setContentDescription(net.title);
            LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(12), dp(12));
            logoSize.setMarginEnd(dp(5));
            heading.addView(logo, logoSize);
            heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            copy.addView(heading);
        } else copy.addView(name);
        if (!preview.isEmpty()) {
            TextView text = label(preview, 12, DIM, false);
            text.setMaxLines(1);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(text);
        }
        line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        // Fixed right column: time on top, invite under it, so every row lines up.
        LinearLayout side = column();
        side.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        Map<String, Integer> counts = hybrid && net != null && hybridUnread.containsKey(net) ? hybridUnread.get(net) : threadUnread;
        int unread = conversationPeer == null ? 0 : counts.getOrDefault(conversationPeer + ":" + (BROADCAST.equals(conversationPeer) ? conversationChannel : 0), 0);
        if (time > 0) {
            TextView clock = label(DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(time)), 11, unread > 0 ? ACCENT : DIM, false);
            clock.setGravity(Gravity.END);
            side.addView(clock);
        }
        if (unread > 0) {
            boolean muted = mesh != null && mesh.notifier.muted(MessageNotifier.key(net, conversationPeer, conversationChannel));
            TextView count = unreadBadge(unread, muted);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, dp(20));
            size.topMargin = dp(2);
            side.addView(count, size);
            line.setContentDescription(title + ", " + unreadText(unread));
        }
        Store.Node node = peerId == null ? null : contact(net, peerId);
        if (!app && node != null && canInvite(node)) {
            LinearLayout invite = inviteChip(node, true);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(30), dp(20));
            size.topMargin = dp(3);
            side.addView(invite, size);
        }
        line.addView(side, new LinearLayout.LayoutParams(dp(56), -2));
        threadRows.addView(line, spaced(-2));
        return copy;
    }

    // ---- Contatos -------------------------------------------------------------------------------------------

    private void contactsPage() {
        LinearLayout top = column();
        top.setPadding(dp(14), 0, dp(14), dp(7));
        top.addView(networkSwitch());
        networkArea = top;
        threadArea = null;
        LinearLayout heading = row();
        heading.setPadding(0, dp(10), 0, dp(4));
        if (discoveredOpen) {
            heading.addView(action("‹", false, () -> showDiscovered(false)));
            TextView title = label(getString(R.string.contact_discovered), 21, TEXT, true);
            title.setPadding(dp(10), 0, 0, 0);
            heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            heading.addView(label(getString(R.string.contact_title), 23, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            heading.addView(iconAction(R.drawable.ic_person_add, getString(R.string.contact_add), ACCENT, BG, this::addContact),
                    new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        top.addView(heading);
        EditText search = field(discoveredOpen ? getString(R.string.contact_search_heard) : getString(R.string.contact_search), contactSearch);
        search.setBackground(shape(PANEL, LINE, 13));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                contactSearch = text.toString();
                refreshContacts();
            }
            @Override public void afterTextChanged(Editable text) { }
        });
        top.addView(search, new LinearLayout.LayoutParams(-1, -2));
        body.addView(top);
        contactRows = column();
        contactRows.setPadding(dp(14), dp(4), dp(14), dp(14));
        body.addView(scroll(contactRows), new LinearLayout.LayoutParams(-1, 0, 1));
        contactSignature = "";
        refreshContacts();
    }

    private void showDiscovered(boolean open) {
        discoveredOpen = open;
        contactSearch = "";
        drawPage();
        refresh();
        slideIn(open ? 1 : -1);
    }

    private boolean contactMatches(Store.Node node) {
        String search = contactSearch.trim().toLowerCase(Locale.ROOT);
        return search.isEmpty() || node.label().toLowerCase(Locale.ROOT).contains(search)
                || node.id.toLowerCase(Locale.ROOT).contains(search) || node.name.toLowerCase(Locale.ROOT).contains(search);
    }

    /** Nodes heard on the mesh that are not saved contacts; the radio's own node never appears. */
    private List<Store.Node> discoveredNodes() {
        List<Store.Node> found = new ArrayList<>();
        for (Store.Node node : nodes) {
            if (shows(node.net) && !node.saved && !isSelf(node.net, node.id)) found.add(node);
        }
        found.sort((a, b) -> Long.compare(b.heard, a.heard));
        return found;
    }

    private void refreshContacts() {
        if (page != 1 || contactRows == null) return;
        StringBuilder signature = new StringBuilder(hybrid ? "hybrid" : network.name()).append(discoveredOpen).append(contactSearch)
                .append(discovering);
        radioRows = new java.util.HashMap<>();
        radioKnown.clear();
        for (Wire.Network net : shownNetworks()) {
            signature.append(net).append(radioReady(net));
            if (mesh == null) continue;
            String key = mesh.radioKey(net);
            if (!key.isEmpty()) radioKnown.add(net);
            for (Store.RadioContact row : mesh.store.radioContacts(net, key).values()) {
                radioRows.put(net.name() + ":" + row.id, row);
                signature.append(row.id).append(row.state).append(row.pending()).append(row.radioFavorite).append(row.error);
            }
            signature.append(java.util.Arrays.toString(mesh.radioSlots(net))).append(java.util.Arrays.toString(mesh.radioPending(net)));
        }
        for (Store.Node node : nodes) if (shows(node.net)) {
            signature.append(node.id).append(node.label()).append(node.saved).append(node.favorite).append(presence(node))
                    .append(isOnline(node)).append(node.rssi).append(node.snr).append(shortSeen(node))
                    .append(usesApp(node.net, node.id)).append(invitedAt(node.net, node.id) > 0);
        }
        signature.append(isSelfKnown(network));
        if (signature.toString().equals(contactSignature)) return;
        contactSignature = signature.toString();
        contactRows.removeAllViews();
        if (discoveredOpen) discoveredList();
        else savedList();
    }

    private boolean isSelfKnown(Wire.Network net) { RadioSession session = radio(net); return session != null && session.ready; }

    private void savedList() {
        List<Store.Node> discovered = discoveredNodes();
        LinearLayout shortcuts = card();
        shortcuts.setPadding(dp(6), dp(6), dp(6), dp(6));
        shortcut(shortcuts, R.drawable.ic_radar, BLUE, getString(R.string.contact_discovered),
                discovered.isEmpty() ? getString(R.string.contact_no_new_node) : getResources().getQuantityString(R.plurals.contact_heard_on_mesh, discovered.size(), discovered.size()),
                () -> showDiscovered(true));
        shortcut(shortcuts, R.drawable.ic_person_add, ACCENT, getString(R.string.contact_add), getString(R.string.contact_add_detail), this::addContact);
        contactRows.addView(shortcuts, spaced(-2));
        for (Wire.Network net : shownNetworks()) {
            if (!radioReady(net) && radioConfigured(net)) offlineCard(contactRows, net);
            LinearLayout memory = radioMemoryCard(net);
            if (memory != null) contactRows.addView(memory, spaced(-2));
        }

        List<Store.Node> saved = new ArrayList<>();
        for (Store.Node node : nodes) {
            if (shows(node.net) && node.saved && !isSelf(node.net, node.id) && contactMatches(node)) saved.add(node);
        }
        java.text.Collator collator = java.text.Collator.getInstance(PT_BR);
        collator.setStrength(java.text.Collator.PRIMARY);
        saved.sort((a, b) -> collator.compare(sortKey(a.label()), sortKey(b.label())));
        List<Store.Node> favorites = new ArrayList<>();
        for (Store.Node node : saved) if (node.favorite) favorites.add(node);
        saved.removeAll(favorites);
        if (!favorites.isEmpty()) {
            boolean open = prefs.getBoolean("contacts-favorites-open", true);
            LinearLayout box = card();
            box.setPadding(dp(6), dp(4), dp(6), dp(open ? 8 : 4));
            LinearLayout header = row();
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(14), dp(8), dp(10), dp(8));
            header.setBackground(ripple(shape(PANEL, PANEL, 12)));
            header.setFocusable(true);
            header.addView(label(getString(R.string.contact_favorites_count, favorites.size()), 14, BLUE, true), new LinearLayout.LayoutParams(0, -2, 1));
            header.addView(label(open ? "▾" : "▸", 18, DIM, false));
            header.setContentDescription(getString(open ? R.string.contact_favorites_hide_desc : R.string.contact_favorites_show_desc, favorites.size()));
            header.setOnClickListener(v -> {
                prefs.edit().putBoolean("contacts-favorites-open", !open).apply();
                contactSignature = "";
                refreshContacts();
            });
            box.addView(header);
            if (open) for (Store.Node node : favorites) addInColumns(box, contactLine(node, "", false));
            contactRows.addView(box, spaced(-2));
        }
        if (saved.isEmpty() && !favorites.isEmpty()) return;
        LinearLayout list = card();
        list.setPadding(dp(6), dp(10), dp(6), dp(8));
        TextView heading = label(favorites.isEmpty() ? getString(R.string.contact_listed_by_name) : getString(R.string.contact_other_contacts), 14, BLUE, true);
        heading.setPadding(dp(14), 0, 0, dp(4));
        list.addView(heading);
        if (saved.isEmpty()) {
            TextView empty = label(contactSearch.trim().isEmpty()
                    ? getString(R.string.contact_none_saved)
                    : getString(R.string.contact_none_found), 14, DIM, false);
            empty.setPadding(dp(14), dp(6), dp(14), dp(10));
            list.addView(empty);
        }
        String previous = null;
        for (Store.Node node : saved) {
            String letter = indexLetter(node.label());
            LinearLayout line = contactLine(node, letter.equals(previous) ? "" : letter, false);
            previous = letter;
            addInColumns(list, line);
        }
        contactRows.addView(list, spaced(-2));
    }

    /** Large screens: contacts two by two; phones: one per line. */
    private void addInColumns(LinearLayout list, View item) {
        if (!wideLayout()) { list.addView(item); return; }
        View last = list.getChildCount() == 0 ? null : list.getChildAt(list.getChildCount() - 1);
        LinearLayout pair = last instanceof LinearLayout && "pair".equals(last.getTag()) && ((LinearLayout) last).getChildCount() < 2
                ? (LinearLayout) last : null;
        if (pair == null) {
            pair = new LinearLayout(this);
            pair.setTag("pair");
            pair.setWeightSum(2);
            list.addView(pair, new LinearLayout.LayoutParams(-1, -2));
        }
        pair.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void discoveredList() {
        boolean ready = false, busy = false;
        for (Wire.Network net : shownNetworks()) { ready |= radioReady(net); busy |= discovering.contains(net); }
        LinearLayout intro = card();
        intro.addView(label(hybrid ? getString(R.string.contact_discovered_intro_hybrid)
                : getString(R.string.contact_discovered_intro, network.title), 13, DIM, false));
        Button find = action(busy ? getString(R.string.contact_searching_new) : getString(R.string.contact_search_new), true, this::discoverContacts);
        find.setEnabled(ready && !busy);
        find.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_radar, 0, 0, 0);
        find.setCompoundDrawableTintList(ColorStateList.valueOf(ON_ACCENT));
        find.setCompoundDrawablePadding(dp(8));
        addOption(intro, find);
        if (!ready) {
            intro.addView(label(hybrid ? getString(R.string.contact_connect_any_to_search) : getString(R.string.contact_connect_to_search, network.title), 13, RECORDING, false));
            addOption(intro, action(getString(R.string.contact_open_connections), false, () -> openPage(4)));
        } else if (busy) {
            ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            progress.setIndeterminate(true);
            progress.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            addOption(intro, progress);
        }
        contactRows.addView(intro, spaced(-2));
        List<Store.Node> found = new ArrayList<>();
        for (Store.Node node : discoveredNodes()) if (contactMatches(node)) found.add(node);
        LinearLayout list = card();
        list.setPadding(dp(6), dp(10), dp(6), dp(8));
        TextView heading = label(getString(R.string.contact_recently_heard, found.size()), 14, BLUE, true);
        heading.setPadding(dp(14), 0, 0, dp(4));
        list.addView(heading);
        if (found.isEmpty()) {
            TextView empty = label(getString(R.string.contact_no_new_nodes_hint), 14, DIM, false);
            empty.setPadding(dp(14), dp(6), dp(14), dp(10));
            list.addView(empty);
        }
        for (Store.Node node : found) addInColumns(list, contactLine(node, null, true));
        contactRows.addView(list, spaced(-2));
    }

    private final java.util.Set<Wire.Network> discovering = java.util.EnumSet.noneOf(Wire.Network.class);
    private final java.util.Map<Wire.Network, Long> lastDiscovery = new java.util.EnumMap<>(Wire.Network.class);

    /** One discovery request per minute and network: each one is a LoRa transmission, and answers cost airtime too. */
    /** Networks the Contatos list shows: the selected one, or both in Híbrido. */
    private List<Wire.Network> shownNetworks() {
        return hybrid ? java.util.Arrays.asList(Wire.Network.values()) : Collections.singletonList(network);
    }

    private boolean shows(Wire.Network net) { return hybrid || net == network; }

    private void discoverContacts() {
        if (!hybrid) { discoverContacts(network); return; }
        boolean any = false;
        for (Wire.Network net : Wire.Network.values()) if (radioReady(net)) { discoverContacts(net); any = true; }
        if (!any) say(getString(R.string.contact_connect_any_search));
    }

    private void discoverContacts(Wire.Network net) {
        RadioSession active = radio(net);
        if (active == null || !active.ready) { say(getString(R.string.contact_connect_radio, net.title)); return; }
        long now = SystemClock.elapsedRealtime();
        Long last = lastDiscovery.get(net);
        if (last != null && now - last < 60_000) {
            say(getString(R.string.contact_wait_search, (60_000 - (now - last)) / 1000 + 1));
            return;
        }
        lastDiscovery.put(net, now);
        discovering.add(net);
        refreshContacts();
        active.discoverNodes(ok -> {
            if (isDestroyed()) return;
            say(ok ? getString(R.string.contact_search_sent) : getString(R.string.contact_search_refused));
            // Answers keep arriving for a while; the indicator only shows that the request is recent.
            handler.postDelayed(() -> {
                discovering.remove(net);
                if (mesh != null) nodes = mesh.store.nodes();
                refreshContacts();
            }, ok ? 20_000 : 0);
        });
    }

    /** A contact row in the reference style: index letter, coloured initials, name and "visto às…". */
    private LinearLayout contactLine(Store.Node node, String letter, boolean discovered) {
        LinearLayout line = row();
        line.setPadding(dp(4), dp(7), dp(8), dp(7));
        line.setBackground(ripple(shape(PANEL, PANEL, 12)));
        line.setFocusable(true);
        if (letter != null) {
            TextView index = label(letter, 17, DIM, false);
            index.setGravity(Gravity.CENTER);
            index.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            line.addView(index, new LinearLayout.LayoutParams(dp(30), -2));
        }
        line.addView(avatar(node.label(), 46, isOnline(node)), new LinearLayout.LayoutParams(dp(50), dp(50)));
        LinearLayout copy = column();
        copy.setPadding(dp(12), 0, dp(4), 0);
        TextView name = label(node.favorite ? node.label() + " ★" : node.label(), 16, TEXT, true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String where = discovered ? null : radioWhere(node);
        if (where == null && !hybrid) copy.addView(name);
        else {
            LinearLayout title = row();
            title.setGravity(Gravity.CENTER_VERTICAL);
            if (hybrid) {
                // Híbrido: the protocol of each contact, before the name.
                ImageView logo = new ImageView(this);
                logo.setImageResource(networkLogo(node.net));
                logo.setColorFilter(networkColor(node.net));
                logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(13), dp(13));
                logoSize.setMarginEnd(dp(6));
                title.addView(logo, logoSize);
                if (!radioReady(node.net)) line.setAlpha(.55f);
            }
            title.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (where != null) title.addView(radioMark(node), new LinearLayout.LayoutParams(dp(18), dp(18)));
            copy.addView(title, new LinearLayout.LayoutParams(-1, -2));
        }
        copy.addView(platformChips(node));
        if (discovered) {
            String signal = signalKnown(node.rssi) ? node.rssi + " dBm"
                    : node.snr != null ? String.format(Locale.getDefault(), "SNR %.1f dB", node.snr) : "";
            copy.addView(label(node.id + (signal.isEmpty() ? "" : " · " + signal), 11, DIM, false));
        }
        line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        // Fixed right column with "online" or the last time heard, aligned in every row.
        boolean online = isOnline(node);
        TextView seen = label(online ? getString(R.string.contact_online) : shortSeen(node), 11, online ? ACCENT : DIM, online);
        seen.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        seen.setSingleLine(true);
        shrinkToFit(seen, 8);
        line.addView(seen, new LinearLayout.LayoutParams(dp(58), -2));
        if (discovered) {
            line.addView(iconAction(R.drawable.ic_person_add, getString(R.string.contact_save_desc, node.label()), ACCENT, PANEL,
                    () -> saveContact(node, true)), new LinearLayout.LayoutParams(dp(44), dp(44)));
        }
        // A tap opens the private conversation; details stay in the long-press menu.
        line.setContentDescription(getString(R.string.contact_line_desc, node.label() + ", " + node.net.title
                + (usesApp(node.net, node.id) ? ", " + getString(R.string.contact_uses_app_lower) : "")
                + (where == null ? "" : ", " + where) + ", " + seenLabel(node)));
        line.setOnClickListener(view -> {
            network = node.net;
            choose(node.id, 0);
        });
        line.setOnLongClickListener(view -> {
            String[] options = {getString(R.string.contact_private_chat), node.saved ? getString(R.string.contact_remove_from_contacts) : getString(R.string.contact_save_to_contacts), getString(R.string.contact_details)};
            new FitDialog(this).setTitle(node.label()).setItems(options, (d, i) -> {
                if (i == 0) { network = node.net; choose(node.id, 0); }
                else if (i == 1) saveContact(node, !node.saved);
                else contactDetails(node.net, node.id);
            }).show();
            return true;
        });
        return line;
    }

    // ---- Contatos na memória do rádio ----------------------------------------------------------------------------

    /** Rows of the shown network's radio, read with the contact list. */
    private Map<String, Store.RadioContact> radioRows = new java.util.HashMap<>();
    /** Networks whose radio connected at least once (its contact memory is known); rows are keyed "NET:id". */
    private final java.util.EnumSet<Wire.Network> radioKnown = java.util.EnumSet.noneOf(Wire.Network.class);

    private static String nameOr(String id, String name) { return name == null || name.isEmpty() ? id : name; }

    /** "no rádio", "só no app" or what is waiting; null before any radio of the network connected. */
    private String radioWhere(Store.Node node) {
        Store.RadioContact row = radioRows.get(node.net.name() + ":" + node.id);
        if (row == null && !radioKnown.contains(node.net)) return null;
        if (row != null && row.pending()) {
            if (!row.error.isEmpty()) return getString(R.string.contact_where_failed);
            return row.state == Store.RADIO_PENDING_REMOVE ? getString(R.string.contact_where_pending_remove)
                    : row.state == Store.RADIO_PENDING_ADD ? getString(R.string.contact_where_pending_add) : getString(R.string.contact_where_pending_favorite);
        }
        if (row != null && row.state == Store.RADIO_ON) return row.radioFavorite ? getString(R.string.contact_where_radio_favorite) : getString(R.string.contact_where_radio);
        return getString(R.string.contact_where_app_only);
    }

    /** Small mark after the name: antenna (in the radio), faded antenna (only here), clock (waiting) or red clock (failed). */
    private View radioMark(Store.Node node) {
        Store.RadioContact row = radioRows.get(node.net.name() + ":" + node.id);
        ImageView mark = new ImageView(this);
        boolean pending = row != null && row.pending();
        mark.setImageResource(pending ? R.drawable.ic_clock_pending : R.drawable.ic_antenna);
        int tint = pending ? (row.error.isEmpty() ? BLUE : RECORDING)
                : row != null && row.state == Store.RADIO_ON ? ACCENT : withAlpha(DIM, .45f);
        mark.setImageTintList(ColorStateList.valueOf(tint));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return mark;
    }

    /** Contatos: slots of the radio and the changes waiting for it, with "Tentar de novo" after failures. */
    private LinearLayout radioMemoryCard(Wire.Network net) {
        if (mesh == null) return null;
        int[] slots = mesh.radioSlots(net), pending = mesh.radioPending(net);
        if (slots == null && pending[0] == 0) return null;
        LinearLayout card = card();
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_antenna);
        icon.setImageTintList(ColorStateList.valueOf(ACCENT));
        head.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        String text = slots == null ? getString(R.string.contact_memory_connect, net.title)
                : getString(net == Wire.Network.MESHTASTIC ? R.string.contact_memory_nodes : R.string.contact_memory_contacts, net.title, slots[0],
                (slots[2] == 1 ? "≈" : "") + slots[1], Math.max(0, slots[1] - slots[0]));
        TextView title = label(text, 14, TEXT, true);
        title.setPadding(dp(10), 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(head);
        if (slots != null && slots[2] == 1) card.addView(label(getString(R.string.contact_memory_estimated), 12, DIM, false));
        if (pending[0] > 0) {
            boolean connected = slots != null;
            card.addView(label(getResources().getQuantityString(R.plurals.contact_pending_changes, pending[0], pending[0])
                    + (connected ? "" : " · " + getString(R.string.contact_applied_on_connect)), 13, BLUE, false));
            if (pending[1] > 0) {
                card.addView(label(getResources().getQuantityString(R.plurals.contact_changes_failed, pending[1], pending[1], mesh.radioPendingError(net)), 13, RECORDING, false));
                addOption(card, action(getString(R.string.contact_try_again), false, () -> { mesh.retryRadioChanges(net); say(getString(R.string.contact_trying_again)); }));
            }
        }
        return card;
    }

    /** "Cadastrar no rádio" with the memory check: when it is full, suggests whom to remove first. */
    private void writeToRadio(Wire.Network net, String id, String name, String prefix) {
        if (mesh == null) return;
        if (mesh.store.publicKey(net, id).length() != 64) {
            say(prefix + getString(R.string.contact_key_missing_lower));
            return;
        }
        if (mesh.radioFull(net)) { roomDialog(net, id, name); return; }
        mesh.radioAdd(net, id);
        say(prefix + getString(mesh.radioContactsKnown(net) ? R.string.contact_writing_to_radio : R.string.contact_will_write_to_radio, net.title));
    }

    /** Memory full: the radio's contacts least recently heard (never favourites or members of closed groups). */
    private void roomDialog(Wire.Network net, String id, String name) {
        List<Store.Node> candidates = mesh.roomCandidates(net, 8);
        int[] slots = mesh.radioSlots(net);
        boolean meshtastic = net == Wire.Network.MESHTASTIC;
        String intro = slots == null ? getString(R.string.contact_memory_full_intro, net.title, name)
                : getString(R.string.contact_memory_full_intro_count, net.title, name, slots[0], slots[1]);
        AlertDialog.Builder dialog = new FitDialog(this).setTitle(getString(R.string.contact_memory_full_title)).setNegativeButton(getString(R.string.action_cancel), null);
        if (meshtastic) dialog.setNeutralButton(getString(R.string.contact_write_anyway), (d, i) -> {
            mesh.radioAdd(net, id);
            say(getString(R.string.contact_writing_oldest_dropped));
        });
        if (candidates.isEmpty()) {
            dialog.setMessage(intro + "\n\n" + getString(R.string.contact_no_room_suggestions)).show();
            return;
        }
        String[] items = new String[candidates.size()];
        boolean[] chosen = new boolean[candidates.size()];
        for (int i = 0; i < items.length; i++) items[i] = candidates.get(i).label() + " · " + seenLabel(candidates.get(i));
        chosen[0] = true;
        TextView header = label(intro, 14, TEXT, false);
        header.setPadding(dp(22), dp(14), dp(22), dp(4));
        dialog.setCustomTitle(header).setMultiChoiceItems(items, chosen, (d, which, on) -> chosen[which] = on)
                .setPositiveButton(getString(R.string.contact_remove_and_write), (d, i) -> {
                    int removed = 0;
                    for (int k = 0; k < chosen.length; k++) if (chosen[k]) { mesh.radioRemove(net, candidates.get(k).id); removed++; }
                    if (removed == 0) { say(getString(R.string.contact_choose_one_to_remove)); return; }
                    mesh.radioAdd(net, id);
                    say(getResources().getQuantityString(R.plurals.contact_removed_and_written, removed, removed, name));
                }).show();
    }

    /** Contact page: where the contact is in the radio's memory and what can be done there. Updates itself while open. */
    private void fillRadioSection(LinearLayout box, Wire.Network net, Store.Node node) {
        if (mesh == null) return;
        box.removeAllViews();
        box.addView(label(getString(R.string.contact_radio_memory, net.title), 15, TEXT, true));
        Store.RadioContact row = mesh.radioContact(net, node.id);
        boolean known = mesh.radioContactsKnown(net), meshtastic = net == Wire.Network.MESHTASTIC;
        String state;
        int color = DIM;
        if (row == null || row.state == Store.RADIO_APP_ONLY) {
            state = known || row != null ? getString(R.string.contact_state_app_only) : getString(R.string.contact_state_connect_to_check, net.title);
            if (row != null && !row.error.isEmpty() && !row.pending()) state += ". " + row.error + ".";
        } else if (row.state == Store.RADIO_ON) {
            state = getString(R.string.contact_state_on_radio) + (row.radioFavorite ? " · " + getString(R.string.contact_state_radio_favorite) : "")
                    + (row.seen > 0 ? " · " + getString(R.string.contact_state_checked_at, localDate("dd/MM HH:mm", "ddMMHHmm").format(new Date(row.seen))) : "");
            color = ACCENT;
        } else state = row.state == Store.RADIO_PENDING_ADD ? getString(R.string.contact_state_pending_add) : getString(R.string.contact_state_pending_remove);
        if (row != null && row.wantFavorite >= 0 && (row.wantFavorite == 1) != row.radioFavorite) {
            state += " · " + getString(row.wantFavorite == 1 ? R.string.contact_where_pending_favorite : R.string.contact_unfavorite_pending);
        }
        boolean pending = row != null && row.pending();
        if (pending) {
            color = BLUE;
            if (!known) state += " · " + getString(R.string.contact_applied_when_radio_connects);
        }
        box.addView(label(state, 13, color, false));
        if (pending && !row.error.isEmpty()) {
            box.addView(label(getString(row.tries >= 3 ? R.string.contact_last_try_failed_stopped : R.string.contact_last_try_failed_retry, row.error),
                    13, RECORDING, false));
        }
        Runnable redraw = () -> fillRadioSection(box, net, node);
        if (pending) {
            if (!row.error.isEmpty()) addOption(box, action(getString(R.string.contact_try_again), false, () -> { mesh.retryRadioChanges(net); redraw.run(); }));
            addOption(box, action(getString(R.string.contact_cancel_pending), false, () -> { mesh.cancelRadioChange(net, node.id); redraw.run(); }));
        } else if (row != null && row.state == Store.RADIO_ON) {
            if (meshtastic) addOption(box, action(row.radioFavorite ? getString(R.string.contact_radio_unfavorite) : getString(R.string.contact_radio_favorite), true, () -> {
                mesh.radioFavorite(net, node.id, !row.radioFavorite);
                redraw.run();
            }));
            Button remove = action(getString(R.string.contact_remove_from_radio), false, () -> new FitDialog(this).setTitle(getString(R.string.contact_remove_from_radio_title, node.label()))
                    .setMessage(getString(meshtastic ? R.string.contact_remove_from_radio_msg_mt : R.string.contact_remove_from_radio_msg, net.title))
                    .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.action_remove), (d, i) -> {
                        mesh.radioRemove(net, node.id);
                        redraw.run();
                    }).show());
            remove.setTextColor(RECORDING);
            addOption(box, remove);
        } else {
            addOption(box, action(getString(R.string.contact_write_to_radio), true, () -> { writeToRadio(net, node.id, node.label(), ""); redraw.run(); }));
            if (meshtastic) addOption(box, action(getString(R.string.contact_radio_favorite), false, () -> {
                if (mesh.store.publicKey(net, node.id).length() != 64) { say(getString(R.string.contact_key_missing)); return; }
                mesh.radioFavorite(net, node.id, true);
                redraw.run();
            }));
        }
        // Follows the radio while the page is open: a pending change ends with its answer.
        Object token = new Object();
        box.setTag(token);
        String shown = radioShown(net, node.id);
        Runnable[] watch = new Runnable[1];
        watch[0] = () -> {
            if (!box.isAttachedToWindow() || mesh == null || box.getTag() != token) return;
            if (!radioShown(net, node.id).equals(shown)) fillRadioSection(box, net, node);
            else handler.postDelayed(watch[0], 1500);
        };
        handler.postDelayed(watch[0], 1500);
    }

    private String radioShown(Wire.Network net, String id) {
        Store.RadioContact now = mesh.radioContact(net, id);
        return (now == null ? "-" : now.state + "/" + now.pending() + "/" + now.radioFavorite + "/" + now.error) + "/" + mesh.radioContactsKnown(net);
    }
    // ---- Plataforma dos contatos (Meshtastic / MeshCore / Mesh Unity) e convite ---------------------------------

    private long[] platform(Wire.Network net, String id) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (mesh != null && now - platformsRead > 2_000L) {
            platforms = mesh.store.platforms();
            platformsRead = now;
        }
        long[] known = platforms.get(net.name() + ":" + id);
        return known == null ? new long[2] : known;
    }

    /** The node was seen sending Mesh Unity envelopes or app receipts. */
    private boolean usesApp(Wire.Network net, String id) { return platform(net, id)[0] > 0; }

    private long invitedAt(Wire.Network net, String id) { return platform(net, id)[1]; }

    /** Only people (client nodes) are invited; never routers, repeaters, sensors or the own radio. */
    private boolean canInvite(Store.Node node) {
        return node != null && node.kind == Store.KIND_CLIENT && !isSelf(node.net, node.id) && !usesApp(node.net, node.id);
    }

    /** A 20 dp chip: 12 dp tinted icon and a short name; outlined when it is an action. Empty text = icon only. */
    private LinearLayout badge(int icon, String text, int color, boolean outline) {
        LinearLayout chip = row();
        chip.setGravity(Gravity.CENTER);
        boolean iconOnly = text.isEmpty();
        chip.setPadding(dp(iconOnly ? 0 : 6), 0, dp(iconOnly ? 0 : 6), 0);
        GradientDrawable fill = shape(outline ? withAlpha(color, 0.06f) : withAlpha(color, 0.14f),
                withAlpha(color, outline ? 0.75f : 0.32f), 10);
        chip.setBackground(outline ? ripple(fill) : fill);
        ImageView glyph = new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(color);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.addView(glyph, new LinearLayout.LayoutParams(dp(12), dp(12)));
        if (!iconOnly) {
            TextView name = label(text, 11, color, true);
            // Badges keep their 20 dp size even with large system fonts, where the label used to wrap and be cut.
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11);
            // 2 dp at the end: Samsung fonts draw the medium weight a little wider than measured and lost the last letter.
            name.setPadding(dp(4), 0, dp(2), 0);
            name.setIncludeFontPadding(false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.addView(name);
            chip.setContentDescription(text);
            // Never a cut name ("Conv…"): without room for it whole, the chip keeps only its icon.
            name.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                android.text.Layout lines = name.getLayout();
                if (lines != null && lines.getLineCount() > 0 && lines.getEllipsisCount(0) > 0) name.post(() -> {
                    name.setVisibility(View.GONE);
                    chip.setPadding(dp(5), 0, dp(5), 0);
                });
            });
        }
        return chip;
    }

    /** Network chip, then "Mesh Unity" or the invite, under the contact's name. */
    private LinearLayout platformChips(Store.Node node) {
        LinearLayout chips = row();
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chips.setPadding(0, dp(3), 0, dp(2));
        chips.addView(badge(networkLogo(node.net), node.net.title, networkColor(node.net), false), chipSpace());
        if (usesApp(node.net, node.id)) chips.addView(badge(R.drawable.ic_mesh, "Mesh Unity", ACCENT, false), chipSpace());
        else if (canInvite(node)) chips.addView(inviteChip(node, false), chipSpace());
        // No gap after the last chip: on enlarged display zoom every dp counts.
        ((LinearLayout.LayoutParams) chips.getChildAt(chips.getChildCount() - 1).getLayoutParams()).setMarginEnd(0);
        return chips;
    }

    private LinearLayout.LayoutParams chipSpace() {
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-2, dp(20));
        space.setMarginEnd(dp(5));
        return space;
    }

    /** "Convidar" (or "Convidado" once sent, to send again); {@code iconOnly} for the conversation list. */
    private LinearLayout inviteChip(Store.Node node, boolean iconOnly) {
        boolean sent = invitedAt(node.net, node.id) > 0;
        LinearLayout invite = badge(R.drawable.ic_send, iconOnly ? "" : sent ? getString(R.string.contact_invited) : getString(R.string.contact_invite), sent ? DIM : ACCENT, true);
        invite.setFocusable(true);
        invite.setContentDescription(getString(sent ? R.string.contact_invite_again_desc : R.string.contact_invite_desc, node.label()));
        invite.setOnClickListener(view -> inviteDialog(node));
        return invite;
    }

    /** Small Mesh Unity mark on the avatar corner. */
    private ImageView appMark() {
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_mesh);
        mark.setColorFilter(ON_ACCENT);
        mark.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(ACCENT);
        circle.setStroke(dp(2), PANEL);
        mark.setBackground(circle);
        mark.setContentDescription(getString(R.string.contact_uses_app));
        return mark;
    }

    /** "online", "agora", "25 min", "14:32" today, "ontem" or "12/03": short, for the fixed right column. */
    private String shortSeen(Store.Node node) {
        long now = System.currentTimeMillis();
        if (node.heard <= 0 || node.heard > now + 60_000L) return "—";
        long age = now - node.heard;
        if (age < 60_000L) return getString(R.string.contact_seen_now);
        if (age < 3_600_000L) return age / 60_000L + " min";
        java.util.Calendar today = java.util.Calendar.getInstance(), then = java.util.Calendar.getInstance();
        then.setTimeInMillis(node.heard);
        if (today.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR)) {
            int days = today.get(java.util.Calendar.DAY_OF_YEAR) - then.get(java.util.Calendar.DAY_OF_YEAR);
            if (days == 0) return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(node.heard));
            if (days == 1) return getString(R.string.contact_seen_yesterday_short);
        }
        return localDate("dd/MM", "ddMM").format(new Date(node.heard));
    }

    /** Above an open private conversation with someone who does not use Mesh Unity: what is missing, and the invite. */
    private void renderPlatformBanner() {
        if (platformBanner == null) return;
        Store.Node node = contact(network, peer);
        String hiddenKey = "invite-banner-hidden:" + network.name() + ":" + peer;
        boolean show = canInvite(node) && !prefs.getBoolean(hiddenKey, false);
        String signature = show ? network.name() + peer + invitedAt(network, peer) : "";
        if (signature.equals(platformBanner.getTag())) return;
        platformBanner.setTag(signature);
        platformBanner.removeAllViews();
        platformBanner.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        platformBanner.setGravity(Gravity.CENTER_VERTICAL);
        platformBanner.setPadding(dp(10), dp(5), dp(4), dp(5));
        platformBanner.setBackground(shape(PANEL, LINE, 12));
        TextView note = label(getString(R.string.contact_banner_needs_app), 11, DIM, false);
        // Wraps as far as it needs: with a large system font two lines cut the end of the sentence.
        platformBanner.addView(note, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout invite = inviteChip(node, false);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, dp(20));
        size.setMarginStart(dp(8));
        platformBanner.addView(invite, size);
        TextView close = label("×", 16, DIM, false);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, 0, 0, 0);
        close.setContentDescription(getString(R.string.contact_hide_notice));
        close.setBackground(ripple(shape(PANEL, PANEL, 14)));
        close.setOnClickListener(view -> {
            prefs.edit().putBoolean(hiddenKey, true).apply();
            renderPlatformBanner();
        });
        platformBanner.addView(close, new LinearLayout.LayoutParams(dp(30), dp(30)));
    }

    /**
     * Above an open group whose channel key anyone can know (Meshtastic default key or no key, MeshCore Public or
     * hashtag channel): every radio of that network reads it. Closed groups add their own encryption and get no
     * notice. The × hides it for that channel.
     */
    private void renderPublicBanner() {
        if (platformBanner == null) return;
        String hiddenKey = "public-banner-hidden:" + network.name() + ":" + channel;
        MeshService.Group group = mesh == null ? null : mesh.group(network, channel);
        boolean show = publicChannel(network, channel) && (group == null || !group.closed()) && !prefs.getBoolean(hiddenKey, false);
        String signature = show ? "public:" + network.name() + channel : "";
        if (signature.equals(platformBanner.getTag())) return;
        platformBanner.setTag(signature);
        platformBanner.removeAllViews();
        platformBanner.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        platformBanner.setGravity(Gravity.CENTER_VERTICAL);
        platformBanner.setPadding(dp(10), dp(5), dp(4), dp(5));
        platformBanner.setBackground(shape(PANEL, LINE, 12));
        TextView note = label("⚠  " + getString(R.string.conv_public_channel, network.title), 11, DIM, false);
        platformBanner.addView(note, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = label("×", 16, DIM, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(getString(R.string.contact_hide_notice));
        close.setBackground(ripple(shape(PANEL, PANEL, 14)));
        close.setOnClickListener(view -> {
            prefs.edit().putBoolean(hiddenKey, true).apply();
            renderPublicBanner();
        });
        platformBanner.addView(close, new LinearLayout.LayoutParams(dp(30), dp(30)));
    }

    /** True when the radio's key for this channel is one anyone can know; false when unknown. */
    private boolean publicChannel(Wire.Network net, int index) {
        RadioSession radio = radio(net);
        if (radio == null) return false;
        if (net == Wire.Network.MESHCORE) return PublicChannel.meshcore(radio.channels.get(index), radio.mcSecrets.get(index));
        byte[] stored = radio.mtChannels.get(index);
        if (stored == null) return false;
        try {
            return PublicChannel.meshtastic(Wire.Proto.parse(stored).sub(2).bytes(2));
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    /** Editable invite sent as a private text over the mesh; the byte counter follows the network's limit. */
    private void inviteDialog(Store.Node node) {
        if (mesh == null) return;
        int limit = node.net == Wire.Network.MESHCORE ? 145 : 200;
        String text = "Oi! Uso o Mesh Unity com rádio " + node.net.title // protocolo
                + ": áudio, grupos e mapa pela malha. Baixe: " + PROJECT_URL.replace("https://", ""); // protocolo
        LinearLayout box = formFields();
        EditText message = field(getString(R.string.contact_invite_message), text);
        message.setSingleLine(false);
        message.setMaxLines(5);
        message.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        message.setBackground(shape(PANEL, LINE, 12));
        box.addView(message);
        TextView counter = label("", 11, DIM, false);
        counter.setGravity(Gravity.END);
        box.addView(counter);
        Runnable count = () -> {
            int used = Wire.utf(message.getText().toString().trim()).length;
            counter.setText(used + " / " + limit + " bytes");
            counter.setTextColor(used > limit ? RECORDING : DIM);
        };
        message.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int c, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int c) { count.run(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        count.run();
        form(getString(R.string.contact_invite_desc, node.label()), box, getString(R.string.contact_send_invite), () -> {
            String body = message.getText().toString().trim();
            if (body.isEmpty()) throw new IllegalArgumentException(getString(R.string.contact_write_invite));
            if (Wire.utf(body).length > limit) throw new IllegalArgumentException(getString(R.string.contact_byte_limit, limit));
            mesh.sendText(node.net, node.id, 0, body, false);
            mesh.store.invited(node.net, node.id, System.currentTimeMillis());
            platformsRead = -10_000L;
            say(getString(R.string.contact_invite_sent, node.label()));
            contactSignature = "";
            threadSignature = "";
            refresh();
        });
    }

    private void saveContact(Store.Node node, boolean saved) {
        if (mesh == null) return;
        mesh.store.node(node);
        mesh.store.save(node.net, node.id, saved);
        say(saved ? getString(R.string.contact_saved_toast, node.label()) : getString(R.string.contact_removed_toast, node.label()));
        refresh();
    }

    private void shortcut(LinearLayout parent, int icon, int color, String title, String detail, Runnable open) {
        LinearLayout line = row();
        line.setPadding(dp(10), dp(9), dp(10), dp(9));
        line.setBackground(ripple(shape(PANEL, PANEL, 12)));
        line.setOnClickListener(view -> open.run());
        line.setFocusable(true);
        line.setContentDescription(title + ". " + detail);
        ImageView glyph = new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(0xffffffff);
        glyph.setPadding(dp(8), dp(8), dp(8), dp(8));
        glyph.setBackground(shape(color, color, 12));
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(glyph, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout copy = column();
        copy.setPadding(dp(14), 0, 0, 0);
        copy.addView(label(title, 16, TEXT, false));
        copy.addView(label(detail, 12, DIM, false));
        line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(label("›", 22, DIM, false));
        parent.addView(line);
    }

    private static final Locale PT_BR = new Locale("pt", "BR");
    private static final int[] AVATAR_COLORS = {0xffe56b6f, 0xfff29e4c, 0xff9b7be0, 0xff5fb56e, 0xff4cb5c4, 0xff5b9be0, 0xffe0729f};

    /** Round avatar with up to two initials, coloured by name, as in the reference contact list. */
    private TextView avatar(String title, int sizeDp, boolean online) {
        TextView avatar = label(initials(title), sizeDp >= 44 ? 17 : 15, 0xffffffff, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setPadding(0, 0, 0, 0);
        int color = AVATAR_COLORS[Math.floorMod(title.hashCode(), AVATAR_COLORS.length)];
        GradientDrawable circle = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{blend(color, 0xffffffff, 0.18f), color});
        circle.setShape(GradientDrawable.OVAL);
        if (online) circle.setStroke(dp(2), ACCENT);
        avatar.setBackground(circle);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return avatar;
    }

    private static int blend(int from, int to, float amount) {
        int r = (int) (((from >> 16) & 255) * (1 - amount) + ((to >> 16) & 255) * amount);
        int g = (int) (((from >> 8) & 255) * (1 - amount) + ((to >> 8) & 255) * amount);
        int b = (int) ((from & 255) * (1 - amount) + (to & 255) * amount);
        return 0xff000000 | r << 16 | g << 8 | b;
    }

    static String initials(String title) {
        List<String> words = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < title.length();) {
            int cp = title.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) current.appendCodePoint(cp);
            else if (current.length() > 0) { words.add(current.toString()); current.setLength(0); }
        }
        if (current.length() > 0) words.add(current.toString());
        if (words.isEmpty()) return title.isEmpty() ? "?" : new String(Character.toChars(title.codePointAt(0)));
        StringBuilder out = new StringBuilder();
        out.appendCodePoint(words.get(0).codePointAt(0));
        if (words.size() > 1) out.appendCodePoint(words.get(1).codePointAt(0));
        return out.toString().toUpperCase(Locale.ROOT);
    }

    /** Sort and index key: accents and leading punctuation do not move a name out of its letter. */
    private static String sortKey(String title) {
        String plain = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        int start = 0;
        while (start < plain.length() && !Character.isLetterOrDigit(plain.charAt(start))) start++;
        return plain.substring(start);
    }

    private static String indexLetter(String title) {
        String key = sortKey(title);
        if (key.isEmpty()) return "•";
        char first = Character.toUpperCase(key.charAt(0));
        return Character.isLetter(first) ? String.valueOf(first) : "#";
    }

    /** "visto às 13:59", "visto ontem às 08:10", "visto 05 de nov., 16:30" or "visto 11.08.25, 09:18". */
    private String seenLabel(Store.Node node) {
        if (isOnline(node)) return presence(node);
        long heard = node.heard;
        if (heard <= 0) return getString(R.string.contact_seen_long_ago);
        if (System.currentTimeMillis() - heard < 12 * 3_600_000L) return presence(node);
        java.util.Calendar now = java.util.Calendar.getInstance(), then = java.util.Calendar.getInstance();
        then.setTimeInMillis(heard);
        String time = new java.text.SimpleDateFormat("HH:mm", PT_BR).format(new Date(heard));
        boolean sameYear = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR);
        int days = now.get(java.util.Calendar.DAY_OF_YEAR) - then.get(java.util.Calendar.DAY_OF_YEAR);
        if (sameYear && days == 0) return getString(R.string.contact_seen_at, time);
        if (sameYear && days == 1) return getString(R.string.contact_seen_yesterday_at, time);
        if (sameYear) return getString(R.string.contact_seen_on, localDate("dd 'de' MMM, HH:mm", "ddMMMHHmm").format(new Date(heard)));
        return getString(R.string.contact_seen_on, localDate("dd.MM.yy, HH:mm", "ddMMyyHHmm").format(new Date(heard)));
    }

    /**
     * Contact properties: a full page with the node's status and actions on top, then cards of LoRa readings
     * (signal, radio, device, position, environment, identity); a value that never arrived reads "desconhecido".
     * The cards redraw when new data comes in; the editable fields at the bottom keep what is being typed.
     */
    private void contactDetails(Wire.Network net, String id) {
        Store.Node found = contact(net, id);
        Store.Node node = found == null ? new Store.Node(net,id,"",Double.NaN,Double.NaN,0L,0L) : found;
        Screen screen = screen(getString(R.string.contact_properties), 1180);
        // Top right: start the private conversation with the contact, from wherever these properties were opened.
        if (!isSelf(net, id)) screenAction(screen, R.drawable.ic_tab_chat, getString(R.string.contact_chat_with, node.label()), () -> startConversation(net, id));
        LinearLayout live = column();
        // Large screens: what the radio reports on the left, what you edit on the right.
        LinearLayout side = screen.body;
        if (wideLayout()) {
            LinearLayout columns = new LinearLayout(this);
            side = column();
            columns.addView(live, new LinearLayout.LayoutParams(0, -2, 1));
            columns.addView(new View(this), new LinearLayout.LayoutParams(dp(20), 1));
            columns.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
            screen.body.addView(columns);
        } else screen.body.addView(live);
        String[] shown = {""};
        Runnable render = () -> {
            Store.Node current = contact(net, id);
            if (current == null) current = node;
            Map<String, String[]> extra = mesh == null ? Collections.emptyMap() : mesh.store.metrics(net, id);
            RadioSession own = radio(net);
            Map<String, String[]> mine = mesh == null || own == null || own.self.isEmpty() ? Collections.emptyMap()
                    : mesh.store.metrics(net, own.self);
            StringBuilder signature = new StringBuilder().append(current.label()).append(current.heard).append(current.rssi)
                    .append(current.snr).append(current.hops).append(current.battery).append(current.voltage)
                    .append(current.lat).append(current.lon).append(current.positionTime).append(current.model)
                    .append(current.kind).append(isOnline(current)).append(System.currentTimeMillis() / 30_000)
                    .append(own != null && own.ready);
            for (Map.Entry<String, String[]> e : extra.entrySet()) signature.append(e.getKey()).append(e.getValue()[0]);
            for (Map.Entry<String, String[]> e : mine.entrySet()) signature.append(e.getKey()).append(e.getValue()[0]);
            if (signature.toString().equals(shown[0])) return;
            shown[0] = signature.toString();
            live.removeAllViews();
            renderContactProperties(live, current, extra, mine, own);
        };
        render.run();

        // Editable part: names, favourite, the radio's contact list and removal.
        LinearLayout edit = card();
        edit.addView(label(getString(R.string.contact_section), 15, TEXT, true));
        if (mesh != null) {
            List<String> memberships = mesh.contactGroups(net, id);
            edit.addView(label(memberships.isEmpty() ? getString(R.string.contact_no_groups) : getString(R.string.contact_groups_list, String.join(", ", memberships)),
                    13, DIM, false));
        }
        EditText name = field(getString(R.string.contact_custom_name), node.ownName);
        EditText alias = field(getString(R.string.contact_nickname), node.alias);
        CheckBox favorite = check(getString(R.string.contact_favorite), node.favorite);
        String savedNotes = mesh == null ? "" : mesh.store.notes(net, id);
        EditText notes = field(getString(R.string.contact_notes), savedNotes);
        notes.setSingleLine(false);
        notes.setMinLines(2);
        notes.setMaxLines(6);
        notes.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        addOption(edit, name);
        addOption(edit, alias);
        addOption(edit, favorite);
        addOption(edit, notes);
        // Writes the names and the favourite; a saved contact keeps its edits when the page closes.
        boolean[] removed = {false};
        java.util.function.Consumer<Boolean> store = save -> {
            if (mesh == null || removed[0]) return;
            Store.Node now = contact(net, id);
            boolean saved = now != null && now.saved;
            if (!save && !saved) return;
            String own = name.getText().toString().trim(), nick = alias.getText().toString().trim();
            String note = notes.getText().toString().trim();
            if (!save && now.ownName.equals(own) && now.alias.equals(nick) && now.favorite == favorite.isChecked()
                    && mesh.store.notes(net, id).equals(note)) return;
            mesh.store.node(node);
            ContentValues values = new ContentValues();
            values.put("own_name", own);
            values.put("alias", nick);
            values.put("favorite", favorite.isChecked() ? 1 : 0);
            values.put("notes", note);
            values.put("saved", 1);
            mesh.store.contact(net, id, values);
        };
        if (!node.publicKey.isEmpty()) {
            ContactLink address = new ContactLink(net, node.id, node.name, Wire.fromHex(node.publicKey),
                    net == Wire.Network.MESHCORE && mesh != null ? mesh.store.mcType(net, node.id) : 1);
            addOption(edit, action(getString(R.string.contact_key_and_qr), false, () -> showKey(address)));
        }
        side.addView(edit, spaced(-2));
        if (mesh != null && !isSelf(net, node.id)) {
            LinearLayout memory = card();
            fillRadioSection(memory, net, node);
            side.addView(memory, spaced(-2));
        }

        // Two actions at the ends of the page: close on the left; on the right "Salvar contato", or "Excluir" when
        // the contact is already saved (it leaves the contact list; edits of a saved contact save themselves).
        LinearLayout ends = row();
        ends.setPadding(0, dp(4), 0, dp(8));
        Button close = action(getString(R.string.action_close), false, screen.dialog::dismiss);
        ends.addView(close, new LinearLayout.LayoutParams(0, -2, 1));
        View gap = new View(this);
        ends.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        Button right;
        if (node.saved && !isSelf(net, id)) {
            right = action(getString(R.string.contact_delete), false, () -> new FitDialog(this).setTitle(getString(R.string.contact_delete_title, node.label()))
                    .setMessage(getString(R.string.contact_delete_msg))
                    .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.contact_delete), (d, i) -> {
                        removed[0] = true;
                        saveContact(node, false);
                        screen.dialog.dismiss();
                    }).show());
            right.setTextColor(RECORDING);
            right.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x2fff5a6a),
                    shape(lightTheme ? RAISED : 0x00000000, withAlpha(RECORDING, .55f), 11), shape(0xffffffff, 0xffffffff, 11)));
        } else if (!node.saved) {
            right = action(getString(R.string.contact_save), true, () -> {
                store.accept(true);
                say(getString(R.string.contact_saved_toast, node.label()));
                screen.dialog.dismiss();
            });
        } else right = null;
        if (right != null) ends.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
        side.addView(ends, spaced(-2));

        refreshContactProfile = render;
        screen.dialog.setOnDismissListener(d -> {
            store.accept(false);
            if (refreshContactProfile == render) refreshContactProfile = null;
            if (page == 3 && !isDestroyed()) refreshSettingsInPlace();
            else if (!isDestroyed()) refresh();
        });
    }

    private void renderContactProperties(LinearLayout into, Store.Node node, Map<String, String[]> extra,
                                         Map<String, String[]> mine, RadioSession own) {
        Wire.Network net = node.net;
        boolean self = isSelf(net, node.id);
        int color = networkColor(net);
        RadioSession.LoRa lora = own == null ? new RadioSession.LoRa() : own.lora();

        // Header: avatar in the network colour, name, network and id, status chips.
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(2), dp(4), 0, dp(10));
        String label = node.label();
        String initials = label.replaceAll("[^\\p{L}\\p{N} ]", "").trim();
        String[] words = initials.isEmpty() ? new String[0] : initials.split("\\s+");
        initials = words.length == 0 ? "?" : words.length == 1 ? words[0].substring(0, Math.min(2, words[0].length()))
                : words[0].substring(0, 1) + words[1].substring(0, 1);
        TextView avatar = label(initials.toUpperCase(Locale.getDefault()), 18, color, true);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(withAlpha(color, lightTheme ? .10f : .14f));
        ring.setStroke(dp(1.5f), color);
        avatar.setBackground(ring);
        head.addView(avatar, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout titles = column();
        titles.setPadding(dp(12), 0, 0, 0);
        TextView title = label(self ? getString(R.string.contact_you_suffix, label) : label, 18, TEXT, true);
        title.setMaxLines(2);
        titles.addView(title);
        titles.addView(label(net.title + " · " + (net == Wire.Network.MESHTASTIC && !node.id.startsWith("!") ? "!" : "") + node.id, 12, DIM, false));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(4), 0, 0);
        boolean online = isOnline(node);
        chips.addView(chip((online ? "● " : "○ ") + (node.heard <= 0 ? getString(R.string.contact_never_heard) : online ? getString(R.string.contact_online_ago, relativeTime(node.heard))
                : getString(R.string.contact_heard_ago, relativeTime(node.heard))), online ? color : DIM));
        if (!self) chips.addView(chip(node.hops == 0 ? getString(R.string.contact_direct) : node.hops > 0 ? getResources().getQuantityString(R.plurals.contact_hops, node.hops, node.hops)
                : getString(R.string.contact_hops_unknown), ACCENT));
        if (platform(net, node.id)[0] > 0) chips.addView(chip("Mesh Unity", ACCENT));
        android.widget.HorizontalScrollView chipScroll = new android.widget.HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chips);
        titles.addView(chipScroll);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        into.addView(head);

        // Actions, as in the map panel.
        LinearLayout actions = row();
        actions.setPadding(0, 0, 0, dp(10));
        if (node.hasPosition()) weight(actions, panelButton(getString(R.string.contact_view_on_map), () -> { if (lastScreen != null) lastScreen.dialog.dismiss(); showOnMap(node); }));
        if (!self) weight(actions, panelButton(getString(R.string.contact_telemetry), () -> requestNodeTelemetry(node)));
        if (!self) weight(actions, panelButton(getString(R.string.contact_route), () -> nodeRoute(node)));
        into.addView(actions);

        // Signal of the last packet heard.
        LinearLayout signal = propertyCard(into, getString(R.string.contact_card_signal));
        LinearLayout grid = propertyGrid(signal);
        String bars = node.rssi == null ? "" : node.rssi > -80 ? "▂▄▆█" : node.rssi > -95 ? "▂▄▆" : node.rssi > -105 ? "▂▄" : node.rssi > -115 ? "▂" : "·";
        propertyTile(grid, "RSSI", !signalKnown(node.rssi) ? null : node.rssi + " dBm", bars);
        String margin = null;
        if (node.snr != null && lora.spreading != null) {
            double floor = -2.5 * (lora.spreading - 4);
            double over = node.snr - floor;
            margin = String.format(Locale.getDefault(), "%s (SF%d ≥ %.1f)", over >= 10 ? getString(R.string.contact_margin_great) : over >= 5 ? getString(R.string.contact_margin_good)
                    : over >= 0 ? getString(R.string.contact_margin_weak) : getString(R.string.contact_margin_limit), lora.spreading, floor);
        }
        propertyTile(grid, "SNR", node.snr == null ? null : String.format(Locale.getDefault(), "%.1f dB", node.snr), margin);
        String noise = value(mine, "noise");
        propertyTile(grid, getString(R.string.contact_noise), noise == null ? null : noise + " dBm", null);
        String hopText = self ? getString(R.string.contact_this_radio) : node.hops < 0 ? null : lora.hopLimit == null ? String.valueOf(node.hops) : getString(R.string.contact_n_of_m, node.hops, lora.hopLimit);
        propertyTile(grid, getString(R.string.contact_hops_title), hopText, node.hops == 0 ? getString(R.string.contact_heard_direct) : null);
        double[] me = phonePosition();
        propertyTile(grid, getString(R.string.contact_distance), self ? getString(R.string.contact_this_radio) : me == null || !node.hasPosition() ? null : kmText(km(me[0], me[1], node.lat, node.lon)), null);
        String packets = value(extra, "packets");
        String first = value(extra, "first");
        propertyTile(grid, getString(R.string.contact_packets_received), packets, first == null ? null : getString(R.string.contact_since, shortDate(Long.parseLong(first))));
        flushGrid(signal, grid);

        // The LoRa parameters of this radio, which a node has to share to be heard.
        LinearLayout radioCard = propertyCard(into, getString(R.string.contact_card_radio));
        grid = propertyGrid(radioCard);
        propertyTile(grid, getString(R.string.contact_frequency), lora.frequency == null ? null : String.format(Locale.getDefault(), "%.3f MHz", lora.frequency), null);
        propertyTile(grid, "Preset", net == Wire.Network.MESHCORE ? getString(R.string.contact_not_applicable) : lora.preset, null);
        propertyTile(grid, "Spreading factor", lora.spreading == null ? null : "SF" + lora.spreading, null);
        propertyTile(grid, getString(R.string.contact_bandwidth), lora.bandwidth == null ? null
                : (lora.bandwidth == Math.rint(lora.bandwidth) ? String.valueOf(lora.bandwidth.intValue())
                : String.format(Locale.getDefault(), "%.2f", lora.bandwidth)) + " kHz", null);
        propertyTile(grid, "Coding rate", lora.coding == null ? null : "4/" + lora.coding, null);
        propertyTile(grid, getString(R.string.contact_tx_power), lora.power == null ? (own != null && own.ready && net == Wire.Network.MESHTASTIC
                ? getString(R.string.contact_region_default) : null) : lora.power + " dBm", null);
        flushGrid(radioCard, grid);
        radioCard.addView(label(own == null || !own.ready
                ? getString(R.string.contact_connect_for_params, net.title)
                : getString(R.string.contact_params_note), 11, DIM, false));

        // Device telemetry.
        LinearLayout device = propertyCard(into, getString(R.string.contact_card_device));
        grid = propertyGrid(device);
        String battery = node.battery == null ? null : node.battery > 100 ? getString(R.string.contact_battery_external) : node.battery + " %";
        int estimate = node.battery == null || ownAppCalc(node) ? estimatedCharge(node) : -1;
        if (estimate >= 0) battery = "≈" + estimate + " %";
        propertyTile(grid, getString(R.string.contact_battery), battery, estimate >= 0 ? getString(R.string.contact_battery_estimated) : null);
        propertyTile(grid, getString(R.string.contact_voltage), node.voltage == null ? null : String.format(Locale.getDefault(), "%.2f V", node.voltage), null);
        String chutil = value(extra, "chutil");
        propertyTile(grid, getString(R.string.contact_channel_use), chutil == null ? null : percent(chutil), null);
        String airtx = value(extra, "airtx");
        propertyTile(grid, "Airtime TX (1 h)", airtx == null ? null : percent(airtx), null);
        String uptime = value(extra, "uptime");
        propertyTile(grid, getString(R.string.contact_uptime), uptime == null ? null : duration(Long.parseLong(uptime)), null);
        propertyTile(grid, getString(R.string.contact_role), node.kind == Store.KIND_ROUTER ? getString(R.string.contact_role_router) : node.kind == Store.KIND_TRACKER ? getString(R.string.contact_role_tracker) : getString(R.string.contact_role_client), null);
        flushGrid(device, grid);
        propertyLine(device, "Hardware", node.model.isEmpty() ? null : node.model);
        propertyLine(device, "Firmware", self && own != null && !own.firmware.isEmpty() ? own.firmware : null);

        // Position.
        LinearLayout position = propertyCard(into, getString(R.string.contact_card_position));
        propertyLine(position, getString(R.string.contact_coordinates), node.hasPosition() ? String.format(Locale.ROOT, "%.5f, %.5f", node.lat, node.lon) : null);
        String alt = value(extra, "alt");
        propertyLine(position, getString(R.string.contact_altitude), alt == null ? null : alt + " m");
        String precision = value(extra, "precision");
        propertyLine(position, getString(R.string.contact_precision), precision == null ? null : "0".equals(precision) ? getString(R.string.contact_precision_exact)
                : "± " + kmText(Long.parseLong(precision) / 1000d));
        propertyLine(position, getString(R.string.contact_satellites), value(extra, "sats"));
        propertyLine(position, getString(R.string.contact_position_time), node.positionTime > 0 ? shortDate(node.positionTime) : null);
        if (node.hasPosition()) addOption(position, action(getString(R.string.contact_open_in_maps), false, () -> openInMaps(node.label(), node.lat, node.lon)));

        // Environment sensors.
        LinearLayout environment = propertyCard(into, getString(R.string.contact_card_environment));
        grid = propertyGrid(environment);
        String temp = value(extra, "temp");
        propertyTile(grid, getString(R.string.contact_temperature), temp == null ? null : decimal(temp, 1) + " °C", null);
        String hum = value(extra, "hum");
        propertyTile(grid, getString(R.string.contact_humidity), hum == null ? null : decimal(hum, 0) + " %", null);
        String press = value(extra, "press");
        propertyTile(grid, getString(R.string.contact_pressure), press == null ? null : decimal(press, 0) + " hPa", null);
        propertyTile(grid, getString(R.string.contact_air_quality), value(extra, "iaq") == null ? null : "IAQ " + value(extra, "iaq"), null);
        flushGrid(environment, grid);

        // Identity.
        LinearLayout identity = propertyCard(into, getString(R.string.contact_card_identity));
        propertyLine(identity, "ID", node.id);
        propertyLine(identity, getString(R.string.contact_public_name), node.name.isEmpty() ? null : node.name);
        String key = node.publicKey.length() >= 16 ? node.publicKey.substring(0, 8) + "…" + node.publicKey.substring(node.publicKey.length() - 8) : null;
        TextView keyLine = propertyLine(identity, getString(R.string.contact_public_key), key == null ? null : key + "  ⧉");
        if (key != null) keyLine.setOnClickListener(v -> copy(getString(R.string.contact_public_key), node.publicKey));
        propertyLine(identity, getString(R.string.contact_first_contact), first == null ? null : shortDate(Long.parseLong(first)));
        propertyLine(identity, getString(R.string.contact_last_activity), node.heard > 0 ? shortDate(node.heard) : null);
    }

    /**
     * Charge estimated from the voltage when the node reports none (MeshCore reports only millivolts): the own radio
     * uses the battery type chosen in Ajustes, other nodes a Li-ion cell. -1 without a voltage.
     */
    /** True for this phone's own radio when its battery screen asks the app to compute the percent. */
    private boolean ownAppCalc(Store.Node node) {
        RadioSession own = radio(node.net);
        return own != null && node.id.equals(own.self) && mesh != null && mesh.batteryProfile(node.net).appCalc
                && (node.battery == null || node.battery <= 100);
    }

    private int estimatedCharge(Store.Node node) {
        if (node.voltage == null || node.voltage <= 0.5) return -1;
        RadioSession own = radio(node.net);
        if (own != null && node.id.equals(own.self) && mesh != null) return mesh.batteryPercent(node.net);
        return PowerPolicy.Battery.of("LI_ION").percent(node.voltage);
    }

    private static String value(Map<String, String[]> extra, String key) {
        String[] found = extra.get(key);
        return found == null || found[0].isEmpty() ? null : found[0];
    }

    private static String percent(String raw) { return decimal(raw, 1) + " %"; }

    private static String decimal(String raw, int places) {
        try { return String.format(Locale.getDefault(), "%." + places + "f", Double.parseDouble(raw)); }
        catch (NumberFormatException bad) { return raw; }
    }

    private static String duration(long seconds) {
        long days = seconds / 86_400, hours = seconds % 86_400 / 3600, minutes = seconds % 3600 / 60;
        return days > 0 ? days + " d " + hours + " h" : hours > 0 ? hours + " h " + minutes + " min" : minutes + " min";
    }

    private TextView chip(String text, int ink) {
        TextView chip = label(text, 11, ink, false);
        chip.setPadding(dp(8), dp(2), dp(8), dp(3));
        chip.setBackground(shape(withAlpha(ink, lightTheme ? .10f : .14f), withAlpha(ink, lightTheme ? .10f : .14f), 10));
        chip.setMaxLines(1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(5));
        chip.setLayoutParams(lp);
        return chip;
    }

    /** A card of the properties page with its small title in the accent colour. */
    private LinearLayout propertyCard(LinearLayout into, String title) {
        LinearLayout card = column();
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        card.setBackground(shape(lightTheme ? 0xffffffff : PANEL, LINE, 16));
        TextView head = label(title, 11, ACCENT, true);
        head.setLetterSpacing(.04f);
        head.setPadding(0, 0, 0, dp(6));
        card.addView(head);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(10));
        into.addView(card, lp);
        return card;
    }

    /** Tiles go two per row; the grid is a column of rows. */
    private LinearLayout propertyGrid(LinearLayout card) { return column(); }

    private void propertyTile(LinearLayout grid, String title, String value, String detail) {
        LinearLayout last = grid.getChildCount() == 0 ? null : (LinearLayout) grid.getChildAt(grid.getChildCount() - 1);
        if (last == null || last.getChildCount() == 2) {
            last = row();
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, dp(6));
            grid.addView(last, lp);
        }
        LinearLayout tile = column();
        tile.setPadding(dp(9), dp(7), dp(9), dp(8));
        tile.setBackground(shape(lightTheme ? 0xfff1f4f9 : RAISED, lightTheme ? 0xfff1f4f9 : RAISED, 11));
        tile.addView(label(title, 11, DIM, false));
        TextView big = value == null ? label(getString(R.string.contact_unknown), 13, DIM, false) : label(value, 15, TEXT, true);
        if (value == null) big.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
        big.setMaxLines(1);
        big.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(big);
        if (detail != null && !detail.isEmpty()) {
            TextView small = label(detail, 10, DIM, false);
            small.setMaxLines(2);
            tile.addView(small);
        }
        tile.setContentDescription(title + ": " + (value == null ? getString(R.string.contact_unknown) : value) + (detail == null ? "" : ", " + detail));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        if (last.getChildCount() == 1) lp.setMarginStart(dp(6));
        last.addView(tile, lp);
    }

    private void flushGrid(LinearLayout card, LinearLayout grid) { card.addView(grid); }

    /** A label and value line; returns the value so it can be made tappable. */
    private TextView propertyLine(LinearLayout card, String title, String value) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(2), dp(6), dp(2), dp(6));
        line.addView(label(title, 13, DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView shown = value == null ? label(getString(R.string.contact_unknown), 13, DIM, false) : label(value, 13, TEXT, false);
        if (value == null) shown.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
        shown.setGravity(Gravity.END);
        shown.setTextIsSelectable(value != null);
        line.addView(shown, new LinearLayout.LayoutParams(-2, -2));
        card.addView(line);
        return shown;
    }
    private void addContact() {
        String[] actions = {getString(R.string.contact_add_by_key), getString(R.string.contact_add_by_camera), getString(R.string.contact_add_by_image), getString(R.string.contact_discovered)};
        new FitDialog(this).setTitle(getString(R.string.contact_add)).setItems(actions, (dialog, chosen) -> {
            // A bare key says nothing of its network: in Híbrido the user picks it before typing or scanning.
            if (hybrid && chosen <= 2) withNetwork(getString(R.string.contact_add_which_network), net -> { network = net; addContactBy(chosen); });
            else addContactBy(chosen);
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private void addContactBy(int chosen) {
        if (chosen == 0) contactInput();
        else if (chosen == 1) {
            try { startActivityForResult(new Intent(MediaStore.ACTION_IMAGE_CAPTURE), CONTACT_CAMERA); }
            catch (android.content.ActivityNotFoundException e) { say(getString(R.string.contact_camera_unavailable)); }
        } else if (chosen == 2) {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), CONTACT_IMAGE);
        } else {
            if (page != 1) openPage(1);
            showDiscovered(true);
        }
    }

    private void contactInput() {
        LinearLayout fields = formFields();
        EditText key = field(getString(R.string.contact_key_or_link), "");
        EditText id = field(getString(R.string.contact_node_id_hint), "");
        EditText name = field(getString(R.string.contact_name_hint), "");
        fields.addView(key); fields.addView(id); fields.addView(name);
        form(getString(R.string.contact_add_in, network.title), fields, getString(R.string.contact_add_button), () -> {
            try { importContact(ContactLink.parse(key.getText().toString(), network, id.getText().toString(), name.getText().toString())); }
            catch (IOException e) { throw new IllegalArgumentException(e.getMessage()); }
        });
    }

    private void importContact(ContactLink address) {
        if (mesh == null) { say(getString(R.string.contact_service_unavailable)); return; }
        if (isSelf(address.net, address.id)) { say(getString(R.string.contact_key_is_yours)); return; }
        String hex = Wire.hex(address.key, 0, address.key.length);
        Store.Node existing = contact(address.net, address.id);
        if (!hex.isEmpty() && existing != null && !existing.publicKey.isEmpty() && !existing.publicKey.equalsIgnoreCase(hex)) {
            say(getString(R.string.contact_key_conflict));
            return;
        }
        mesh.store.node(new Store.Node(address.net,address.id,address.name,Double.NaN,Double.NaN,0L,0L));
        ContentValues values = new ContentValues();
        // A link without a key (Meshtastic without PKC) never erases a key already known.
        if (!hex.isEmpty()) values.put("pubkey", hex.toLowerCase(Locale.ROOT));
        values.put("saved", 1);
        if (address.net == Wire.Network.MESHCORE) values.put("mc_type", address.type);
        mesh.store.contact(address.net, address.id, values);
        Store.RadioContact there = mesh.radioContact(address.net, address.id);
        refresh();
        contactDetails(address.net, address.id);
        if (hex.isEmpty()) say(getString(R.string.contact_saved_no_key, address.net.title));
        else if (there != null && there.state == Store.RADIO_ON) say(getString(R.string.contact_saved_already_on_radio, address.net.title));
        else writeToRadio(address.net, address.id, nameOr(address.id, address.name), getString(R.string.contact_kept_on_phone) + " · ");
    }

    private void readContactImage(Uri uri, Bitmap captured, Wire.Network preferred) {
        tasks.execute(() -> {
            try {
                Bitmap bitmap = captured;
                if (bitmap == null && uri != null) {
                    android.graphics.BitmapFactory.Options size = new android.graphics.BitmapFactory.Options();
                    size.inJustDecodeBounds = true;
                    try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                        android.graphics.BitmapFactory.decodeStream(in, null, size);
                    }
                    size.inJustDecodeBounds = false;
                    size.inSampleSize = 1;
                    while (Math.max(size.outWidth, size.outHeight) / size.inSampleSize > 2000) size.inSampleSize *= 2;
                    try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                        bitmap = android.graphics.BitmapFactory.decodeStream(in, null, size);
                    }
                }
                ContactLink link = ContactLink.parse(QrCodes.read(bitmap), preferred, "", "");
                runOnUiThread(() -> { if (!isDestroyed()) importContact(link); });
            } catch (IOException | RuntimeException e) { runOnUiThread(() -> say(e.getMessage())); }
        });
    }

    private void showKey(ContactLink address) {
        LinearLayout fields = formFields();
        TextView key = label(Wire.hex(address.key, 0, address.key.length), 13, TEXT, false);
        key.setTextIsSelectable(true);
        fields.addView(key);
        addOption(fields, action(getString(R.string.contact_copy_public_key), false, () -> copy(getString(R.string.contact_public_key), key.getText().toString())));
        addOption(fields, action(getString(R.string.contact_share_public_key), false, () -> share(getString(R.string.contact_public_key), key.getText().toString())));
        addOption(fields, action(getString(R.string.contact_view_qr), true, () -> showContactQr(address)));
        new FitDialog(this).setTitle(getString(R.string.contact_public_key_title, address.net.title)).setView(scroll(fields))
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void showContactQr(ContactLink address) {
        try {
            String link = address.url();
            ImageView image = new ImageView(this);
            image.setImageBitmap(QrCodes.render(link));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setPadding(dp(24), dp(12), dp(24), dp(12));
            image.setContentDescription(getString(R.string.contact_qr_of, address.name));
            LinearLayout fields = column();
            fields.addView(image, new LinearLayout.LayoutParams(-1, dp(245)));
            new FitDialog(this).setTitle(getString(R.string.contact_qr_title)).setView(fields)
                    .setPositiveButton(getString(R.string.contact_share_outside), (dialog, i) -> share(getString(R.string.contact_share_chooser, address.net.title), link))
                    .setNeutralButton(getString(R.string.contact_send_in_app), (dialog, i) -> pickTarget(getString(R.string.contact_send_to), address.net, false,
                            target -> sendContactLink(target.net, target.peer, target.channel, address)))
                    .setNegativeButton(getString(R.string.action_close), null).show();
        } catch (IOException e) { say(e.getMessage()); }
    }

    private void share(String title, String text) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, title));
    }

    private void radioIdentity(Wire.Network net) {
        RadioSession device = radio(net);
        if (device == null || !device.ready) { say(getString(R.string.contact_connect_radio, net.title)); return; }
        LinearLayout fields = formFields();
        fields.addView(label(device.model.isEmpty() ? device.self : device.model + " · " + device.self, 14, DIM, false));
        if (!device.firmware.isEmpty()) fields.addView(label(device.firmware, 13, DIM, false));
        final EditText name = field(getString(R.string.contact_public_name), device.deviceName);
        addOption(fields, name);
        if (device.publicKey.length == 32) {
            // Public key as a QR code (the contact link both apps read) and written below, with a share button.
            // The private key stays in Ajustes › Segurança.
            ContactLink myself = new ContactLink(net, device.self, device.deviceName, device.publicKey);
            String hex = Wire.hex(device.publicKey, 0, device.publicKey.length);
            try {
                String link = myself.url();
                ImageView qr = new ImageView(this);
                qr.setImageBitmap(QrCodes.render(link));
                qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
                qr.setPadding(dp(10), dp(10), dp(10), dp(10));
                qr.setBackground(shape(0xffffffff, networkColor(net), 16));
                qr.setContentDescription(getString(R.string.contact_radio_key_qr, net.title));
                LinearLayout.LayoutParams qrSize = new LinearLayout.LayoutParams(dp(210), dp(210));
                qrSize.gravity = Gravity.CENTER_HORIZONTAL;
                qrSize.setMargins(0, dp(10), 0, dp(8));
                fields.addView(qr, qrSize);
            } catch (IOException e) { fields.addView(label(getString(R.string.contact_qr_unavailable), 13, DIM, false)); }
            caption(fields, getString(R.string.contact_public_key));
            LinearLayout keyRow = row();
            keyRow.setGravity(Gravity.CENTER_VERTICAL);
            keyRow.setPadding(dp(12), dp(8), dp(4), dp(8));
            keyRow.setBackground(shape(RAISED, LINE, 12));
            TextView key = label(hex, 13, TEXT, false);
            key.setTypeface(Typeface.MONOSPACE);
            key.setTextIsSelectable(true);
            keyRow.addView(key, new LinearLayout.LayoutParams(0, -2, 1));
            ImageButton shareKey = iconAction(R.drawable.ic_share, getString(R.string.contact_share_contact), networkColor(net), RAISED,
                    () -> shareIdentity(myself, hex));
            keyRow.addView(shareKey, new LinearLayout.LayoutParams(dp(40), dp(40)));
            fields.addView(keyRow);
        } else fields.addView(label(getString(R.string.contact_key_not_yet), 13, DIM, false));
        // Cancelar on the left, Salvar nome on the right (the neutral button sits at the start of the bar).
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.contact_radio_identity, net.title)).setView(scroll(fields))
                .setNeutralButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.contact_save_name), null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = name.getText().toString().trim();
            int bytes = Wire.utf(value).length;
            if (bytes == 0 || bytes > (net == Wire.Network.MESHTASTIC ? 24 : 31)) {
                say(getString(R.string.contact_name_limit, net == Wire.Network.MESHTASTIC ? "24" : "31"));
                return;
            }
            device.rename(value, ok -> say(ok ? getString(R.string.contact_name_updated) : getString(R.string.contact_name_not_confirmed)));
            dialog.dismiss();
        });
    }

    /**
     * Share button of the radio identity: the contact link (the one in the QR code, which Mesh Unity and the official
     * apps open as "add contact") goes to a conversation or group of the app, or out through Android.
     */
    private void shareIdentity(ContactLink myself, String hex) {
        String link;
        try { link = myself.url(); } catch (IOException e) { say(e.getMessage()); return; }
        String[] options = {getString(R.string.contact_send_to_chat), getString(R.string.contact_share_outside), getString(R.string.contact_copy_public_key)};
        new FitDialog(this).setTitle(getString(R.string.contact_share_contact)).setItems(options, (d, i) -> {
            if (i == 0) pickTarget(getString(R.string.contact_send_to), myself.net, false, target -> sendContactLink(target.net, target.peer, target.channel, myself));
            else if (i == 1) share(getString(R.string.contact_share_chooser, myself.net.title), myself.name + " · " + myself.net.title + "\n" + link + "\n\nChave pública: " + hex); // protocolo
            else copy(getString(R.string.contact_public_key), hex);
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    /**
     * Sends a contact link in a conversation of the app. When the complete link does not fit the conversation's
     * message limit (a MeshCore channel takes 100 bytes), it goes without the name, then also without the type.
     */
    private void sendContactLink(Wire.Network net, String target, int ch, ContactLink contact) {
        if (mesh == null) return;
        List<String> links;
        try { links = contact.urls(); } catch (IOException e) { say(e.getMessage()); return; }
        boolean reliable = BROADCAST.equals(target) ? mesh.group(net, ch) != null : prefs.getBoolean("private-receipts", false);
        String limit = null;
        for (int i = 0; i < links.size(); i++) {
            try {
                mesh.sendText(net, target, ch, links.get(i), reliable);
                say(i == 0 ? getString(R.string.contact_sent) : getString(R.string.contact_sent_without_name));
                return;
            } catch (IllegalArgumentException e) {
                if (e.getMessage() == null || !e.getMessage().startsWith("Limite")) { say(e.getMessage()); return; } // chave interna
                limit = e.getMessage();
            } catch (RuntimeException e) {
                say(e.getMessage());
                return;
            }
        }
        say(getString(R.string.contact_link_too_long, limit == null ? "" : limit.toLowerCase(PT_BR)));
    }

    private void revealPrivateKey(RadioSession radio) {
        new FitDialog(this).setTitle(getString(R.string.contact_your_private_key))
                .setMessage(getString(R.string.contact_private_key_warning))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.contact_reveal), (dialog, which) ->
                        radio.readPrivateKey(bytes -> {
                            if (bytes == null) { say(getString(R.string.contact_private_key_unavailable)); return; }
                            String hex = Wire.hex(bytes, 0, bytes.length);
                            java.util.Arrays.fill(bytes, (byte) 0);
                            if (!isDestroyed() && radio(radio.network) == radio) showPrivateKey(radio.network, hex);
                        })).show();
    }

    private void showPrivateKey(Wire.Network net, String value) {
        LinearLayout fields = formFields();
        TextView key = label(value, 13, TEXT, false);
        key.setTypeface(Typeface.MONOSPACE);
        fields.addView(key);
        addOption(fields, action(getString(R.string.contact_copy_private_key), false, () -> {
            ClipData clip = ClipData.newPlainText(getString(R.string.contact_radio_private_key), value);
            android.os.PersistableBundle extras = new android.os.PersistableBundle();
            extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(extras);
            getSystemService(ClipboardManager.class).setPrimaryClip(clip);
            say(getString(R.string.contact_private_key_copied));
        }));
        addOption(fields, action(getString(R.string.contact_share_private_key), false, () ->
                new FitDialog(this).setTitle(getString(R.string.contact_share_private_key_title))
                        .setMessage(getString(R.string.contact_share_private_key_msg))
                        .setNegativeButton(getString(R.string.action_cancel), null)
                        .setPositiveButton(getString(R.string.contact_choose_app), (dialog, which) -> share(getString(R.string.contact_radio_private_key), value)).show()));
        addOption(fields, action(getString(R.string.contact_save_private_key), false, () -> choosePrivateKeyFile(net, value)));
        AlertDialog secure = new FitDialog(this).setTitle(getString(R.string.contact_radio_private_key)).setView(scroll(fields))
                .setNegativeButton(getString(R.string.action_close), null).create();
        if (secure.getWindow() != null) secure.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        secure.show();
    }

    private void choosePrivateKeyFile(Wire.Network net, String value) {
        if (pendingPrivateKey != null) return;
        pendingPrivateKey = Wire.utf(value + "\n");
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE, getString(R.string.contact_private_key_file, net.title)), SAVE_PRIVATE_KEY);
        } catch (android.content.ActivityNotFoundException e) {
            savePrivateKey(null);
            say(getString(R.string.contact_file_picker_unavailable));
        }
    }

    private void savePrivateKey(Uri destination) {
        byte[] key = pendingPrivateKey;
        pendingPrivateKey = null;
        if (key == null) {
            if (destination != null) say(getString(R.string.contact_reveal_again_to_save));
            return;
        }
        if (destination == null) {
            java.util.Arrays.fill(key, (byte) 0);
            return;
        }
        tasks.execute(() -> {
            boolean saved = false;
            try (OutputStream out = getContentResolver().openOutputStream(destination, "wt")) {
                if (out == null) throw new IOException("Arquivo indisponível"); // chave interna
                out.write(key);
                out.flush();
                saved = true;
            } catch (IOException | RuntimeException e) {
                saved = false;
            } finally {
                java.util.Arrays.fill(key, (byte) 0);
            }
            String message = saved ? getString(R.string.contact_private_key_saved) : getString(R.string.contact_private_key_save_failed);
            runOnUiThread(() -> { if (!isDestroyed()) say(message); });
        });
    }

    /** Decodes Lyra clips with the installed model and Codec2 clips to WAV; AMR-NB plays as it is. */
    private byte[] playable(byte[] audio) throws IOException {
        if (AudioDecClip.matches(audio)) throw new IOException(getString(R.string.media_audiodec_unsupported));
        if (LyraClip.matches(audio)) return Pcm.wav(lyra.decode(audio), LyraClip.RATE);
        if (MimiClip.matches(audio)) {
            // Mimi takes seconds to decode on simple phones: the last few clips stay ready to play again.
            String key;
            try {
                key = java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(audio));
            } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
            synchronized (mimiPlayed) {
                byte[] ready = mimiPlayed.get(key);
                if (ready != null) return ready;
            }
            byte[] wav = Pcm.wav(mimi.decode(audio), MimiClip.RATE);
            synchronized (mimiPlayed) { mimiPlayed.put(key, wav); }
            return wav;
        }
        if (Codec2Clip.matches(audio)) return Pcm.wav(Codec2.decodeClip(audio), Codec2Clip.RATE);
        return audio;
    }

    private VoiceCodec codecOf(byte[] audio) {
        if (Codec2Clip.matches(audio)) return Codec2Clip.profileOf(audio) == Codec2Clip.MODE_700C ? VoiceCodec.CODEC2_700 : VoiceCodec.CODEC2;
        return AudioDecClip.matches(audio) ? VoiceCodec.AUDIODEC : LyraClip.matches(audio) ? VoiceCodec.LYRA : MimiClip.matches(audio) ? VoiceCodec.MIMI : VoiceCodec.VOICETASTIC;
    }

    /** Views of one voice bubble: play/pause, waveform and "00:03/00:08". */
    private static final class VoiceRow {
        ImageButton button;
        VoiceWave wave;
        TextView time;
        long millis;
    }

    /** The clip (full bytes) and its length for a voice message; the chat list only carries a marker. */
    private Object[] voiceClip(Store.Chat chat) {
        String key = chat.id + "|" + chat.state;
        Object[] clip = voiceClips.get(key);
        if (clip == null) {
            Store.Chat full = mesh == null ? null : mesh.store.chat(chat.id);
            byte[] audio = full == null || full.audio == null ? new byte[0] : full.audio;
            clip = new Object[]{audio, VoiceWave.millis(audio)};
            if (voiceClips.size() > 300) voiceClips.clear();
            voiceClips.put(key, clip);
        }
        return clip;
    }

    private static boolean isImage(Store.Chat chat) {
        return chat.audio != null && MeshService.IMAGE_LABEL.equals(chat.body);
    }

    private Wire.Network imageNetwork;
    private String imagePeer;
    private int imageChannel;

    /** Image button: a photo from the camera (small, straight from it) or a picture from the gallery. */
    private void imageSource() {
        RadioSession active = radio(network);
        if (mesh == null || peer == null || active == null || !active.ready) { say(getString(R.string.media_connect_radio_send)); return; }
        boolean group = BROADCAST.equals(peer);
        if (group && channel >= ManagedGroups.FIRST_CHANNEL) { say(getString(R.string.media_closed_groups_text_only)); return; }
        if (group && !active.meshCoreGroupVoice()) { say(getString(R.string.media_meshcore_no_channel_datagrams)); return; }
        imageNetwork = network;
        imagePeer = peer;
        imageChannel = channel;
        String[] sources = {getString(R.string.media_take_photo), getString(R.string.media_pick_gallery)};
        new FitDialog(this).setTitle(getString(R.string.media_send_image)).setItems(sources, (dialog, which) -> {
            if (which == 0) {
                try { startActivityForResult(new Intent(MediaStore.ACTION_IMAGE_CAPTURE), IMAGE_CAMERA); }
                catch (android.content.ActivityNotFoundException e) { say(getString(R.string.media_camera_unavailable)); }
            } else {
                startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), IMAGE_PICK);
            }
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    /** Compresses the picture at the three sizes off the main thread, then lets the user pick one and send. */
    /** Ajustes → "Imagens enviadas": 0 colorida, 1 tons de cinza, 2 perguntar. */
    /** The app's preset is grey: lighter and faster, with text and edges as sharp. Ajustes can change it. */
    private int imageColorMode() { return prefs.getInt("image-color", 1); }

    private static byte[][] encodeSizes(Bitmap source, boolean gray) throws IOException {
        byte[][] clips = new byte[ImagePrep.SIZES.length][];
        for (int i = 0; i < clips.length; i++) clips[i] = ImagePrep.encode(source, ImagePrep.SIZES[i][0], ImagePrep.SIZES[i][1], gray);
        return clips;
    }

    private void prepareImage(Uri uri, Bitmap captured) {
        Wire.Network net = imageNetwork;
        String to = imagePeer;
        int ch = imageChannel;
        if (net == null || to == null) return;
        boolean gray = imageColorMode() == 1;
        say(getString(R.string.media_preparing_image, ImagePrep.ALGORITHM));
        tasks.execute(() -> {
            try {
                Bitmap source = captured != null ? captured : ImagePrep.load(this, uri);
                byte[][][] modes = new byte[2][][];
                modes[gray ? 1 : 0] = encodeSizes(source, gray);
                runOnUiThread(() -> { if (!isDestroyed()) chooseImageSize(source, modes, gray, net, to, ch); });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                runOnUiThread(() -> say(e.getMessage() == null ? getString(R.string.media_image_open_failed) : e.getMessage()));
            }
        });
    }

    private void chooseImageSize(Bitmap source, byte[][][] modes, boolean startGray, Wire.Network net, String to, int ch) {
        RadioSession active = radio(net);
        if (mesh == null || active == null || !active.ready) { say(getString(R.string.media_connect_radio_net_send, net.title)); return; }
        int frameLimit = mesh.voiceFrameLimit(active, BROADCAST.equals(to));
        boolean light = lightVoice(net);
        int[] chosen = {light ? 0 : 1};
        boolean[] gray = {startGray};
        LinearLayout fields = formFields();
        // Colour or grey: a two-part switch above the picture.
        LinearLayout segment = row();
        segment.setPadding(dp(4), dp(4), dp(4), dp(4));
        segment.setBackground(shape(BG, LINE, 12));
        TextView colour = label(getString(R.string.media_colour), 14, TEXT, true), grey = label(getString(R.string.media_grayscale), 14, TEXT, true);
        for (TextView part : new TextView[]{colour, grey}) {
            part.setGravity(Gravity.CENTER);
            part.setPadding(0, dp(8), 0, dp(8));
            segment.addView(part, new LinearLayout.LayoutParams(0, -2, 1));
        }
        fields.addView(segment);
        if (imageColorMode() == 2) {
            TextView ask = label(getString(R.string.media_colour_hint), 12, ACCENT, false);
            ask.setPadding(0, dp(4), 0, 0);
            fields.addView(ask);
        }
        // Warning: what the radio does to a picture, and which pictures survive it.
        LinearLayout warning = row();
        warning.setGravity(Gravity.TOP);
        warning.setPadding(dp(12), dp(10), dp(12), dp(10));
        int warningInk = lightTheme ? 0xff854f0b : 0xfffac775;
        warning.setBackground(shape(lightTheme ? 0xfffaeeda : 0x26ef9f27, withAlpha(warningInk, 0.35f), 12));
        TextView sign = label("⚠", 18, warningInk, false);
        sign.setPadding(0, 0, dp(10), 0);
        warning.addView(sign);
        TextView notice = label("", 13, TEXT, false);
        notice.setSingleLine(false);
        android.text.SpannableStringBuilder noticeText = new android.text.SpannableStringBuilder(getString(R.string.media_quality_title));
        noticeText.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, noticeText.length(), 0);
        int noticeStart = noticeText.length();
        noticeText.append("\n" + getString(R.string.media_quality_body));
        noticeText.setSpan(new android.text.style.ForegroundColorSpan(DIM), noticeStart, noticeText.length(), 0);
        notice.setText(noticeText);
        warning.addView(notice, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams warningSize = new LinearLayout.LayoutParams(-1, -2);
        warningSize.topMargin = dp(10);
        fields.addView(warning, warningSize);
        ImageView picture = new ImageView(this);
        picture.setAdjustViewBounds(true);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams pictureSize = new LinearLayout.LayoutParams(-1, dp(200));
        pictureSize.topMargin = dp(8);
        fields.addView(picture, pictureSize);
        TextView about = label("", 12, DIM, false);
        about.setPadding(0, dp(6), 0, dp(6));
        fields.addView(about);
        List<TextView> options = new ArrayList<>();
        Runnable[] paint = new Runnable[1];
        for (int i = 0; i < ImagePrep.SIZES.length; i++) {
            int index = i;
            boolean blocked = light && i > 0;
            TextView option = label("", 14, TEXT, false);
            option.setPadding(dp(12), dp(10), dp(12), dp(10));
            option.setSingleLine(true);
            shrinkToFit(option, 9);
            option.setAlpha(blocked ? 0.4f : 1f);
            option.setOnClickListener(v -> {
                if (blocked) { say(getString(R.string.media_economy_light_only)); return; }
                chosen[0] = index;
                paint[0].run();
            });
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = dp(6);
            fields.addView(option, size);
            options.add(option);
        }
        paint[0] = () -> {
            colour.setBackground(shape(gray[0] ? BG : ACCENT, gray[0] ? BG : ACCENT, 9));
            colour.setTextColor(gray[0] ? DIM : 0xff04201c);
            grey.setBackground(shape(gray[0] ? ACCENT : BG, gray[0] ? ACCENT : BG, 9));
            grey.setTextColor(gray[0] ? 0xff04201c : DIM);
            byte[][] clips = modes[gray[0] ? 1 : 0];
            if (clips == null) {
                about.setText(getString(gray[0] ? R.string.media_preparing_gray : R.string.media_preparing_colour));
                for (TextView option : options) option.setText("…");
                return;
            }
            try { picture.setImageBitmap(ImagePrep.bitmap(clips[chosen[0]])); } catch (IOException ignored) { }
            for (int i = 0; i < options.size(); i++) {
                int bytes = clips[i].length - Integer.BYTES;
                int packets = Voice.fragments(bytes, frameLimit);
                long millis = (long) packets * active.pacingMs();
                String kb = String.format(Locale.ROOT, "%.1f", bytes / 1024d).replace('.', ',');
                TextView option = options.get(i);
                option.setText(getResources().getQuantityString(R.plurals.media_size_option, packets, getString(new int[]{R.string.media_size_light, R.string.media_size_normal, R.string.media_size_detailed}[i]), kb, packets, etaText(millis)));
                boolean on = i == chosen[0];
                option.setBackground(ripple(shape(on ? RAISED : BG, on ? ACCENT : LINE, 12)));
                option.setTextColor(on ? ACCENT : TEXT);
            }
            try {
                ImageClip clip = ImageClip.decode(clips[chosen[0]]);
                about.setText(getString(gray[0] ? R.string.media_image_about_gray : R.string.media_image_about, clip.width, clip.height, ImagePrep.ALGORITHM));
            } catch (IOException ignored) { }
        };
        Runnable[] switchTo = new Runnable[1];
        switchTo[0] = () -> {
            int mode = gray[0] ? 1 : 0;
            paint[0].run();
            if (modes[mode] != null) return;
            boolean wantGray = gray[0];
            tasks.execute(() -> {
                try {
                    byte[][] clips = encodeSizes(source, wantGray);
                    runOnUiThread(() -> { modes[mode] = clips; paint[0].run(); });
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    runOnUiThread(() -> say(e.getMessage() == null ? getString(R.string.media_image_prepare_failed) : e.getMessage()));
                }
            });
        };
        colour.setOnClickListener(v -> { gray[0] = false; switchTo[0].run(); });
        grey.setOnClickListener(v -> { gray[0] = true; switchTo[0].run(); });
        paint[0].run();
        new FitDialog(this).setTitle(getString(R.string.media_send_image)).setView(scroll(fields))
                .setPositiveButton(getString(R.string.action_send), (dialog, which) -> {
                    byte[][] clips = modes[gray[0] ? 1 : 0];
                    if (clips == null) { say(getString(R.string.media_image_still_preparing)); return; }
                    try {
                        followSent();
                        say(getString(R.string.conv_sending_notice));
                        mesh.sendVoice(net, to, ch, clips[chosen[0]]);
                    } catch (IOException | RuntimeException e) { say(e.getMessage()); }
                })
                .setNegativeButton(getString(R.string.action_cancel), null).show();
    }
    private final Map<String, Object[]> imageViews = new java.util.HashMap<>();

    /** The picture and its full clip for a bubble, cached by message and state (a picture still arriving changes). */
    private Object[] imageOf(Store.Chat chat) {
        String key = chat.id + "|" + chat.state;
        Object[] cached = imageViews.get(key);
        if (cached != null) return cached;
        Store.Chat full = mesh == null ? null : mesh.store.chat(chat.id);
        byte[] bytes = full == null || full.audio == null ? new byte[0] : full.audio;
        Bitmap picture = null;
        try { picture = ImagePrep.bitmap(bytes); } catch (IOException | RuntimeException unreadable) { picture = null; }
        Bitmap enhanced = null;
        if (!chat.outgoing && ImageClip.complete(bytes) && prefs.getBoolean("image-ai", true)) {
            File done = enhancedFile(chat.id);
            if (done.isFile()) enhanced = android.graphics.BitmapFactory.decodeFile(done.getPath());
            else if (upscaler.installed()) upscaleLater(chat.id, picture);
        }
        cached = new Object[]{bytes, picture, enhanced};
        if (imageViews.size() > 120) imageViews.clear();
        imageViews.put(key, cached);
        return cached;
    }

    private File enhancedFile(String chatId) {
        File dir = new File(getFilesDir(), "melhoradas"); // chave interna
        return new File(dir, chatId.replaceAll("[^A-Za-z0-9_-]", "_") + (prefs.getInt("image-ai-mode", 0) == 0 ? "-fiel" : "") + ".jpg"); // chave interna
    }

    /** Enlarges a received picture 4x with the AI model, one at a time, and shows it when ready. */
    private void upscaleLater(String chatId, Bitmap picture) {
        if (picture == null || !upscalePending.add(chatId)) return;
        upscaling.execute(() -> {
            try {
                Bitmap big = upscaler.upscale(picture);
                if (prefs.getInt("image-ai-mode", 0) == 0) big = UpscaleModel.faithful(big, picture);
                File target = enhancedFile(chatId), dir = target.getParentFile();
                if (dir != null && !dir.isDirectory()) dir.mkdirs();
                File part = new File(target.getPath() + ".part");
                try (OutputStream out = new java.io.FileOutputStream(part)) { big.compress(Bitmap.CompressFormat.JPEG, 92, out); }
                if (!part.renameTo(target)) part.delete();
            } catch (IOException | RuntimeException | OutOfMemoryError failed) {
                runOnUiThread(() -> say(getString(R.string.media_ai_upscale_failed, failed.getMessage())));
            } finally {
                upscalePending.remove(chatId);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    imageViews.keySet().removeIf(key -> key.startsWith(chatId + "|"));
                    chatSignature = "";
                    refresh();
                });
            }
        });
    }

    private void upscaleOptions() {
        String state = upscaler.installed() ? getString(R.string.media_model_installed) : getString(R.string.media_model_import_hint);
        new FitDialog(this).setTitle("Real-ESRGAN")
                .setMessage(getString(R.string.media_upscale_about, state))
                .setPositiveButton(upscaler.installed() ? getString(R.string.media_change_model) : getString(R.string.media_import_model), (dialog, which) ->
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), UPSCALE_FILE))
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void importUpscaler(Uri uri) {
        if (importingModel) return;
        importingModel = true;
        say(getString(R.string.media_importing_model));
        tasks.execute(() -> {
            String result;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException(getString(R.string.media_file_unavailable));
                upscaler.install(input);
                result = getString(R.string.media_model_install_done);
            } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError error) {
                result = getString(R.string.media_model_install_failed, error.getMessage());
            }
            String message = result;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                importingModel = false;
                say(message);
                imageViews.clear();
                chatSignature = "";
                if (upscaleButton != null && upscaler.installed()) upscaleButton.setText(getString(R.string.media_real_esrgan_installed));
            });
        });
    }

    /** Picture bubble: the image (blurred preview while it arrives) over a line with size or progress. */    private View imageBubble(Store.Chat chat, int width) {
        Object[] image = imageOf(chat);
        byte[] bytes = (byte[]) image[0];
        Bitmap picture = image[2] != null ? (Bitmap) image[2] : (Bitmap) image[1];
        boolean enhanced = image[2] != null;
        LinearLayout box = column();
        ImageView view = new ImageView(this);
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setContentDescription(getString(R.string.media_image));
        int shown = Math.min(width, dp(240));
        int height = picture == null ? dp(120) : Math.max(dp(60), Math.min(dp(320), shown * picture.getHeight() / Math.max(1, picture.getWidth())));
        if (picture != null) view.setImageBitmap(picture);
        view.setBackground(shape(withAlpha(TEXT, 0.08f), withAlpha(TEXT, 0.08f), 14));
        view.setClipToOutline(true);
        box.addView(view, new LinearLayout.LayoutParams(shown, height));
        boolean whole = ImageClip.complete(bytes);
        String info;
        if (whole) {
            try {
                ImageClip clip = ImageClip.decode(bytes);
                info = getString(R.string.media_image_info, clip.width, clip.height,
                        String.format(Locale.ROOT, "%.1f", (bytes.length - Integer.BYTES) / 1024d).replace('.', ','))
                        + (enhanced ? "\n" + getString(R.string.media_ai_enhanced) : upscalePending.contains(chat.id) ? "\n" + getString(R.string.media_ai_enhancing) : "");
            } catch (IOException e) { info = getString(R.string.media_image); }
        } else if (chat.state.startsWith("Imagem chegando")) { // chave interna
            info = getString(R.string.media_image_receiving, stateDetail(chat.state).replace(" • ", "\n"));
        } else if (chat.state.startsWith("Imagem incompleta")) { // chave interna
            info = getString(R.string.media_image_incomplete, stateDetail(chat.state).replace(" • ", "\n"));
        } else info = getString(R.string.media_image);
        int[] part = chat.state.startsWith("Imagem chegando") ? fraction(chat.state) : null; // chave interna
        if (part != null) {
            LinearLayout.LayoutParams barSize = new LinearLayout.LayoutParams(shown, dp(6));
            barSize.topMargin = dp(6);
            box.addView(progressBar(part[0] / (float) part[1], incomingInk()), barSize);
        }
        TextView caption = label(info.replace(" • ", " · "), 11, DIM, false);
        caption.setSingleLine(false);
        caption.setPadding(dp(2), dp(4), 0, 0);
        box.addView(caption);
        return box;
    }

    // ---- Delivery progress: a bar and the stages in sent bubbles, a bar with the time left in arriving ones ----

    private final Map<String, View[]> progressViews = new java.util.HashMap<>();
    private boolean progressTicking;
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            if (mesh == null || progressViews.isEmpty() || isDestroyed() || chatItems == null) { progressTicking = false; return; }
            for (Map.Entry<String, View[]> entry : progressViews.entrySet()) {
                MeshService.VoiceProgress progress = mesh.voiceProgress(entry.getKey());
                if (progress != null) paintSendProgress(entry.getValue(), progress);
            }
            chatItems.postDelayed(this, 1000);
        }
    };

    private int incomingInk() { return lightTheme ? 0xff1a73e8 : 0xff4fa3ff; }

    private static int[] fraction(String state) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)/(\\d+)").matcher(state);
        if (!m.find()) return null;
        int done = Integer.parseInt(m.group(1)), total = Integer.parseInt(m.group(2));
        return total > 0 ? new int[]{Math.min(done, total), total} : null;
    }

    private View progressBar(float fraction, int color) {
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(shape(withAlpha(TEXT, 0.12f), withAlpha(TEXT, 0.12f), 4));
        View fill = new View(this);
        fill.setBackground(shape(color, color, 4));
        bar.addView(fill, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1));
        setBar(bar, fraction);
        return bar;
    }

    private static void setBar(View view, float fraction) {
        LinearLayout bar = (LinearLayout) view;
        float f = Math.max(0.001f, Math.min(1f, fraction));
        ((LinearLayout.LayoutParams) bar.getChildAt(0).getLayoutParams()).weight = f;
        ((LinearLayout.LayoutParams) bar.getChildAt(1).getLayoutParams()).weight = Math.max(0.001f, 1f - f);
        bar.requestLayout();
    }

    private View sendProgress(String id) {
        MeshService.VoiceProgress progress = mesh.voiceProgress(id);
        if (progress == null) return null;
        LinearLayout box = column();
        box.setPadding(0, dp(8), 0, 0);
        View bar = progressBar(0, ACCENT);
        box.addView(bar, new LinearLayout.LayoutParams(-1, dp(6)));
        TextView steps = label("", 11, DIM, false);
        steps.setSingleLine(false);
        steps.setPadding(0, dp(4), 0, 0);
        TextView info = label("", 11, DIM, false);
        info.setSingleLine(false);
        box.addView(steps);
        box.addView(info);
        View[] views = {bar, steps, info};
        progressViews.put(id, views);
        paintSendProgress(views, progress);
        if (!progressTicking && chatItems != null) {
            progressTicking = true;
            chatItems.postDelayed(progressTick, 1000);
        }
        return box;
    }

    private void paintSendProgress(View[] views, MeshService.VoiceProgress p) {
        setBar(views[0], p.stage == 2 ? 1f : p.total == 0 ? 0f : p.done / (float) p.total);
        String[] names = {getString(R.string.media_stage_queued), p.stage == 3 ? getString(R.string.media_stage_resending, p.done, p.total) : p.stage == 1 ? getString(R.string.media_stage_sending_count, p.done, p.total) : getString(R.string.media_stage_sending),
                getString(R.string.media_stage_confirming), getString(R.string.media_stage_delivered)};
        int on = p.stage == 3 ? 1 : p.stage;
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
        for (int i = 0; i < names.length; i++) {
            if (i > 0) text.append("  ›  ");
            int start = text.length();
            text.append(names[i]);
            if (i == on) {
                text.setSpan(new android.text.style.ForegroundColorSpan(ACCENT), start, text.length(), 0);
                text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, text.length(), 0);
            }
        }
        ((TextView) views[1]).setText(text);
        long seconds = (p.millis + 999) / 1000;
        String info = p.stage == 0 ? getString(R.string.media_progress_waiting_other)
                : p.stage == 1 ? getString(R.string.media_progress_eta, etaText(p.millis))
                : p.stage == 3 ? getString(R.string.media_progress_resending_missing)
                : p.probes == 0 ? getString(R.string.media_progress_awaiting_retry, seconds)
                : seconds > 2 ? getString(R.string.media_progress_try_next, p.probes, seconds) : getString(R.string.media_progress_try_asking, p.probes);
        if (p.asked > 0) info = getResources().getQuantityString(R.plurals.media_progress_asked, p.asked, info, p.asked);
        ((TextView) views[2]).setText(info);
    }

    /** A voice message still arriving (or that stopped arriving): a bar, the count of fragments and the time left. */
    private View arrivingVoice(Store.Chat chat) {
        LinearLayout box = column();
        boolean stopped = chat.state.startsWith("Voz incompleta"); // chave interna
        String codec = chat.body.startsWith("Mensagem de voz ") ? " · " + chat.body.substring("Mensagem de voz ".length()) : ""; // chave interna
        box.addView(label(getString(stopped ? R.string.media_voice_incomplete : R.string.media_voice_receiving) + codec, 14, TEXT, true));
        int[] part = fraction(chat.state);
        if (part != null) {
            LinearLayout.LayoutParams barSize = new LinearLayout.LayoutParams(dp(220), dp(6));
            barSize.topMargin = dp(6);
            box.addView(progressBar(part[0] / (float) part[1], stopped ? RECORDING : incomingInk()), barSize);
        }
        String detail = stateDetail(chat.state).replace(" • ", " · ");
        if (part != null && !chat.state.contains("fragmentos")) detail = detail.replaceFirst("(\\d+/\\d+)", getString(R.string.media_pieces_count, "$1")); // chave interna
        TextView info = label(stopped ? (detail.isEmpty() ? getString(R.string.media_sender_can_resend) : getString(R.string.media_detail_sender_can_resend, detail)) : detail, 12, DIM, false);
        info.setSingleLine(false);
        info.setPadding(0, dp(4), 0, 0);
        box.addView(info);
        return box;
    }

    /** The picture across the screen; with an AI version, a button switches to the original. A tap closes it. */
    private void showImage(Store.Chat chat) {
        Object[] image = imageOf(chat);
        Bitmap original = (Bitmap) image[1], enhanced = (Bitmap) image[2];
        if (original == null) { say(getString(R.string.media_image_unavailable)); return; }
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setBackgroundColor(0xff000000);
        ImageView view = new ImageView(this);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setImageBitmap(enhanced != null ? enhanced : original);
        frame.addView(view, new android.widget.FrameLayout.LayoutParams(-1, -1));
        android.app.Dialog full = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        if (enhanced != null) {
            boolean[] showingAi = {true};
            TextView badge = label(getString(R.string.media_ai_enhanced), 13, 0xffffffff, true);
            badge.setPadding(dp(12), dp(6), dp(12), dp(6));
            badge.setBackground(shape(0x99000000, 0x99000000, 14));
            android.widget.FrameLayout.LayoutParams top = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            top.topMargin = dp(24);
            frame.addView(badge, top);
            Button toggle = action(getString(R.string.media_view_original), true, () -> { });
            toggle.setOnClickListener(v -> {
                showingAi[0] = !showingAi[0];
                view.setImageBitmap(showingAi[0] ? enhanced : original);
                badge.setText(showingAi[0] ? getString(R.string.media_ai_enhanced) : getString(R.string.media_original_as_received));
                toggle.setText(showingAi[0] ? getString(R.string.media_view_original) : getString(R.string.media_view_enhanced));
            });
            android.widget.FrameLayout.LayoutParams bottom = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            bottom.bottomMargin = dp(40);
            frame.addView(toggle, bottom);
        }
        full.setContentView(frame);
        view.setOnClickListener(v -> full.dismiss());
        full.show();
    }

    /** Voice message as in messaging apps: round play button, waveform with a dot, position/length and codec. */    private View voiceBubble(Store.Chat chat, int width) {
        Object[] clip = voiceClip(chat);
        byte[] audio = (byte[]) clip[0];
        VoiceRow row = new VoiceRow();
        row.millis = (long) clip[1];
        LinearLayout line = row();
        line.setPadding(0, dp(2), 0, dp(2));
        row.button = iconAction(R.drawable.ic_play_voice, getString(R.string.media_play_voice), ON_ACCENT, ACCENT, () -> toggleVoice(chat, -1));
        row.button.setPadding(dp(11), dp(11), dp(11), dp(11));
        line.addView(row.button, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout side = column();
        side.setPadding(dp(8), 0, 0, 0);
        row.wave = new VoiceWave(this, ACCENT, withAlpha(TEXT, 0.35f));
        row.wave.setBytes(audio);
        row.wave.setContentDescription(getString(R.string.media_audio_position));
        row.wave.onSeek(fraction -> toggleVoice(chat, fraction));
        side.addView(row.wave, new LinearLayout.LayoutParams(Math.min(dp(190), Math.max(dp(120), width - dp(60))), dp(30)));
        String codec = chat.body.equals("Mensagem de voz AudioDec") ? getString(R.string.media_codec_audiodec_old) // chave interna
                : chat.body.equals("Mensagem de voz Lyra") ? "Lyra" // chave interna
                : chat.body.equals("Mensagem de voz Mimi") ? "Mimi" // chave interna
                : chat.body.equals("Mensagem de voz Codec2") ? (Codec2Clip.matches(audio) && Codec2Clip.profileOf(audio) == Codec2Clip.MODE_700C ? "Codec2 700" : "Codec2") // chave interna
                : "Voicetastic";
        LinearLayout meta = row();
        row.time = label("00:00/" + Pcm.clock(row.millis), 12, DIM, true);
        meta.addView(row.time, new LinearLayout.LayoutParams(0, -2, 1));
        meta.addView(label(codec, 11, DIM, false));
        side.addView(meta);
        line.addView(side);
        voiceViews.put(chat.id, row);
        if (chat.id.equals(playingId)) showVoiceState(row);
        return line;
    }

    private static int withAlpha(int color, float alpha) {
        return (Math.round(alpha * 255) << 24) | (color & 0xFFFFFF);
    }

    /** Play, pause or resume a voice bubble; {@code fraction} >= 0 seeks there (and starts it when stopped). */
    private void toggleVoice(Store.Chat chat, float fraction) {
        if (chat.id.equals(playingId) && player != null) {
            if (!playerReady) { if (fraction >= 0) pendingSeek = fraction; return; }
            if (fraction >= 0) {
                player.seekTo((int) (fraction * Math.max(1, player.getDuration())));
                if (!player.isPlaying()) player.start();
            } else if (player.isPlaying()) player.pause();
            else player.start();
            handler.removeCallbacks(voiceTick);
            handler.post(voiceTick);
            return;
        }
        Store.Chat original = audioMessage(chat);
        if (original == null) return;
        play(original.audio, chat.id, Math.max(0, fraction));
    }

    private void tickVoicePlayback() {
        VoiceRow row = playingId == null ? null : voiceViews.get(playingId);
        if (row != null) showVoiceState(row);
        if (player != null && playingId != null) handler.postDelayed(voiceTick, 100);
    }

    private void showVoiceState(VoiceRow row) {
        boolean now = false;
        int position = 0, duration = (int) row.millis;
        if (player != null && !playerReady) now = true;
        else if (player != null) {
            now = player.isPlaying();
            position = player.getCurrentPosition();
            if (player.getDuration() > 0) duration = player.getDuration();
        }
        row.wave.setProgress(duration <= 0 ? 0 : position / (float) duration);
        row.time.setText(Pcm.clock(position) + "/" + Pcm.clock(duration));
        row.button.setImageResource(now ? R.drawable.ic_pause : R.drawable.ic_play_voice);
        row.button.setContentDescription(now ? getString(R.string.media_pause_voice) : getString(R.string.media_play_voice));
    }

    private void resetVoiceRow(String id) {
        VoiceRow row = id == null ? null : voiceViews.get(id);
        if (row == null) return;
        row.wave.setProgress(0);
        row.time.setText("00:00/" + Pcm.clock(row.millis));
        row.button.setImageResource(R.drawable.ic_play_voice);
        row.button.setContentDescription(getString(R.string.media_play_voice));
    }

    private void play(byte[] audio, String id, float startAt) {
        int request = ++playRequest;
        closePlayer();
        pausePreview();
        playingId = id;
        pendingSeek = startAt;
        VoiceCodec codec = codecOf(audio);
        if (codec == VoiceCodec.VOICETASTIC) { playFile(audio, ".amr"); return; }
        if (codec == VoiceCodec.AUDIODEC) { playingId = null; say(getString(R.string.media_audiodec_unsupported)); return; }
        if (!modelReady(codec)) { playingId = null; modelOptions(codec); return; }
        VoiceRow row = id == null ? null : voiceViews.get(id);
        if (row != null) row.time.setText(getString(R.string.media_decoding));
        tasks.execute(() -> {
            try {
                byte[] wav = playable(audio);
                runOnUiThread(() -> {
                    if (!isDestroyed() && request == playRequest) playFile(wav, ".wav");
                });
            } catch (IOException error) {
                runOnUiThread(() -> {
                    if (isDestroyed() || request != playRequest) return;
                    resetVoiceRow(playingId);
                    playingId = null;
                    say(error.getMessage());
                });
            }
        });
    }

    private void playFile(byte[] audio, String extension) {
        try {
            playing = File.createTempFile("voice-", extension, getCacheDir());
            Files.write(playing.toPath(), audio);
            player = new MediaPlayer();
            player.setDataSource(playing.getPath());
            playerReady = false;
            player.setOnPreparedListener(p -> {
                playerReady = true;
                if (pendingSeek > 0) p.seekTo((int) (pendingSeek * p.getDuration()));
                pendingSeek = 0;
                p.start();
                handler.removeCallbacks(voiceTick);
                handler.post(voiceTick);
            });
            player.setOnCompletionListener(p -> closePlayer());
            player.setOnErrorListener((p, event, extra) -> { closePlayer(); say(getString(R.string.media_playback_failed)); return true; });
            player.prepareAsync();
            handler.removeCallbacks(voiceTick);
            handler.post(voiceTick);
        } catch (IOException | RuntimeException e) { closePlayer(); say(getString(R.string.media_audio_unavailable)); }
    }

    private void closePlayer() {
        handler.removeCallbacks(voiceTick);
        if (player != null) player.release();
        if (playing != null) playing.delete();
        player = null; playing = null;
        playerReady = false;
        String id = playingId;
        playingId = null;
        resetVoiceRow(id);
    }

    private void showReceipts(Store.Chat chat) {
        List<String> received = mesh.store.receipts(chat.id, true);
        List<String> pending = mesh.store.receipts(chat.id, false);
        String content = getString(R.string.media_receipts_content, received.size(), names(chat.net, received), pending.size(), names(chat.net, pending));
        if (received.isEmpty() && pending.isEmpty()) content += "\n\n" + getString(R.string.media_receipts_none);
        new FitDialog(this).setTitle(chat.group.isEmpty() ? getString(R.string.media_receipts_channel) : getString(R.string.media_receipts_group)).setMessage(content).setPositiveButton(getString(R.string.action_close), null).show();
    }

    private String names(Wire.Network network, List<String> ids) {
        List<String> names = new ArrayList<>();
        for (String id : ids) names.add(nodeName(network, id));
        return names.isEmpty() ? "—" : String.join("\n", names);
    }

    private void groupOptions() {
        if (mesh == null) return;
        if (channel >= ManagedGroups.FIRST_CHANNEL) {
            ManagedGroups.Group group = managedGroup(network, channel);
            if (group != null) managedOptions(group);
            return;
        }
        MeshService.Group configured = mesh.group(network, channel);
        String[] options = configured == null ? new String[]{getString(R.string.group_setup_receipts)} : new String[]{getString(R.string.group_setup_receipts), getString(R.string.group_request_history)};
        new FitDialog(this).setTitle(getString(R.string.group_channel_title, network.title, channel)).setItems(options, (dialog, index) -> {
            if (index == 0) groupSettings();
            else {
                ArrayList<String> peers = new ArrayList<>(configured.members);
                RadioSession active = radio(network);
                if (active != null) peers.remove(active.self);
                if (peers.isEmpty()) { say(getString(R.string.group_add_member_ids_first)); return; }
                new FitDialog(this).setTitle(getString(R.string.group_request_pending))
                        .setItems(names(network, peers).split("\n"), (d, item) -> {
                            try { mesh.requestHistory(network, channel, peers.get(item)); say(getString(R.string.group_request_queued)); }
                            catch (IllegalStateException | IllegalArgumentException e) { say(e.getMessage()); }
                        }).setNegativeButton(getString(R.string.action_cancel), null).show();
            }
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private RadioSession groupRadio(Wire.Network net) {
        RadioSession device = radio(net);
        if (mesh == null || device == null || !device.ready) throw new IllegalArgumentException(getString(R.string.group_connect_radio, net.title));
        return device;
    }

    /** Híbrido has no selected network: asks which one (noting a radio that is away); otherwise the selected one. */
    private void withNetwork(String question, java.util.function.Consumer<Wire.Network> then) {
        if (!hybrid) { then.accept(network); return; }
        Wire.Network[] nets = Wire.Network.values();
        String[] names = new String[nets.length];
        for (int i = 0; i < nets.length; i++) names[i] = radioReady(nets[i]) ? nets[i].title : getString(R.string.group_net_radio_disconnected, nets[i].title);
        new FitDialog(this).setTitle(question).setItems(names, (d, which) -> then.accept(nets[which]))
                .setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private void createGroup() {
        withNetwork(getString(R.string.group_create_which_network), this::createGroup);
    }

    private void createGroup(Wire.Network net) {
        EditText name = field(getString(R.string.group_closed_name), "");
        form(hybrid ? getString(R.string.group_new_closed_net, net.title) : getString(R.string.group_new_closed), name, getString(R.string.group_create), () -> {
            RadioSession radio = groupRadio(net);
            ManagedGroups.Group group = mesh.managed.create(radio, name.getText().toString());
            mesh.update();
            network = net;
            choose(BROADCAST, group.channel);
            managedOptions(group);
        });
    }

    private void joinGroup(String initial) {
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.group_join_hint), 14, DIM, false));
        EditText address = field(getString(R.string.group_invite_link_hint), initial);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        fields.addView(address);
        form(getString(R.string.group_join_closed), fields, getString(R.string.group_send_request), () -> {
            GroupInvite invite = GroupInvite.parse(address.getText().toString());
            RadioSession radio = groupRadio(invite.network);
            Store.Node known = contact(invite.network, invite.admin);
            String key = Wire.hex(invite.publicKey, 0, invite.publicKey.length);
            if (known != null && !known.publicKey.isEmpty() && !known.publicKey.equals(key)) {
                throw new IllegalArgumentException(getString(R.string.group_admin_key_mismatch));
            }
            if (known != null && key.equals(known.publicKey) && known.heard > 0) requestGroupAccess(radio, invite);
            else radio.addContact(invite.admin, "Administrador", invite.publicKey, ok -> { // protocolo
                if (isDestroyed() || radio(invite.network) != radio) return;
                if (!ok) { say(getString(R.string.group_admin_not_added)); return; }
                mesh.store.node(new Store.Node(invite.network, invite.admin, "Administrador", Double.NaN, Double.NaN, 0, 0)); // chave interna
                ContentValues identity = new ContentValues();
                identity.put("pubkey", key);
                mesh.store.contact(invite.network, invite.admin, identity);
                try { requestGroupAccess(radio, invite); }
                catch (IllegalArgumentException e) { say(e.getMessage()); }
            });
        });
    }

    private void requestGroupAccess(RadioSession radio, GroupInvite invite) {
        ManagedGroups.Group group = mesh.managed.join(radio, invite);
        mesh.update();
        network = invite.network;
        choose(BROADCAST, group.channel);
        if (group.state == ManagedGroups.PENDING) say(getString(R.string.group_request_queued));
    }

    private static final int OWNER_BADGE = 0xff9b7be0, ADMIN_BADGE = 0xff4caf6a;

    /** Group details in the reference layout: header, quick actions, invite link and the member list with roles. */
    private void managedOptions(ManagedGroups.Group requested) {
        if (mesh == null) return;
        ManagedGroups.Group group = mesh.managed.at(requested.net, requested.channel);
        if (group == null) return;
        if (group.state != ManagedGroups.ACTIVE) { managedStatus(group); return; }
        android.app.Dialog screen = new android.app.Dialog(this, lightTheme ? R.style.AppThemeLight : R.style.AppTheme);
        groupScreen = screen;
        // Dragging from left to right goes back, as in the settings pages.
        LinearLayout page = new SwipeBackLayout(this, () -> { if (screen.isShowing()) screen.dismiss(); });
        page.setBackgroundColor(BG);
        LinearLayout bar = row();
        bar.setPadding(dp(4), dp(6), dp(8), dp(4));
        bar.addView(iconAction(R.drawable.ic_back, getString(R.string.action_back), TEXT, BG, screen::dismiss), new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView heading = label(getString(R.string.group_details), 18, TEXT, true);
        heading.setPadding(dp(8), 0, 0, 0);
        bar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout body = column();
        body.setPadding(dp(16), dp(2), dp(16), dp(28));
        Runnable[] render = new Runnable[1];
        render[0] = () -> renderGroupDetails(screen, body, group.net, group.channel, render[0]);
        if (!group.administrator()) bar.addView(iconAction(R.drawable.ic_radar, getString(R.string.group_refresh_members), DIM, BG, () -> {
            try {
                mesh.managed.requestRoster(groupRadio(group.net), group);
                say(getString(R.string.group_roster_requested));
            } catch (IllegalArgumentException error) { say(error.getMessage()); }
        }), new LinearLayout.LayoutParams(dp(48), dp(48)));
        page.addView(bar);
        page.addView(scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
        screen.setContentView(page);
        if (screen.getWindow() != null) {
            screen.getWindow().setStatusBarColor(BG);
            screen.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        }
        render[0].run();
        screen.show();
        // A member that has not received the roster yet asks for it once when opening the screen.
        if (!group.administrator() && mesh.managed.roster(group).size() <= 1) {
            RadioSession device = radio(group.net);
            if (device != null && device.ready) mesh.managed.requestRoster(device, group);
        }
    }

    private void renderGroupDetails(android.app.Dialog screen, LinearLayout body, Wire.Network net, int ch, Runnable again) {
        body.removeAllViews();
        ManagedGroups.Group group = mesh == null ? null : mesh.managed.at(net, ch);
        if (group == null || group.state != ManagedGroups.ACTIVE) { screen.dismiss(); return; }
        String self = group.owner;
        List<ManagedGroups.Member> roster = mesh.managed.roster(group);
        int selfRole = mesh.managed.role(group, self);
        int active = 0, online = 0;
        for (ManagedGroups.Member member : roster) {
            if (member.revoked) continue;
            active++;
            Store.Node node = contact(net, member.id);
            if (member.id.equals(self) || node != null && isOnline(node)) online++;
        }

        LinearLayout header = column();
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(0, dp(6), 0, dp(14));
        LinearLayout.LayoutParams photo = new LinearLayout.LayoutParams(dp(92), dp(92));
        photo.gravity = Gravity.CENTER_HORIZONTAL;
        TextView picture = avatar(group.name, 92, false);
        picture.setTextSize(30);
        header.addView(picture, photo);
        TextView title = label(group.name, 22, TEXT, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView summary = label(getResources().getQuantityString(R.plurals.group_summary, active, active, online, net.title), 14, DIM, false);
        summary.setGravity(Gravity.CENTER);
        header.addView(summary, new LinearLayout.LayoutParams(-1, -2));
        body.addView(header);

        String conversation = MessageNotifier.key(net, BROADCAST, ch);
        boolean muted = mesh.notifier.muted(conversation);
        LinearLayout quick = row();
        weight(quick, groupTile(R.drawable.ic_tab_chat, getString(R.string.group_message), ACCENT, () -> {
            screen.dismiss();
            network = net;
            choose(BROADCAST, ch);
        }));
        weight(quick, groupTile(muted ? R.drawable.ic_bell : R.drawable.ic_bell_off, muted ? getString(R.string.group_unmute) : getString(R.string.group_mute), ACCENT, () -> {
            mesh.notifier.setMuted(conversation, !muted);
            again.run();
        }));
        if (!group.administrator()) weight(quick, groupTile(R.drawable.ic_exit, getString(R.string.group_leave), RECORDING, () ->
                new FitDialog(this).setTitle(getString(R.string.group_leave_title, group.name))
                        .setMessage(getString(R.string.group_leave_message))
                        .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.group_leave), (d, i) -> {
                            try {
                                mesh.managed.leave(groupRadio(net), group);
                                mesh.update();
                                screen.dismiss();
                                say(getString(R.string.group_left));
                            } catch (IllegalArgumentException error) { say(error.getMessage()); }
                        }).show()));
        body.addView(quick);

        // What this radio may do in the group, so an admin knows the limits before trying.
        LinearLayout roleCard = card();
        LinearLayout.LayoutParams roleSpacing = new LinearLayout.LayoutParams(-1, -2);
        roleSpacing.topMargin = dp(14);
        String roleName = selfRole == ManagedGroups.OWNER ? getString(R.string.group_role_owner) : selfRole == ManagedGroups.ADMIN ? getString(R.string.group_role_admin) : getString(R.string.group_role_member);
        roleCard.addView(label(getString(R.string.group_your_role, roleName), 15, selfRole == ManagedGroups.OWNER ? OWNER_BADGE
                : selfRole == ManagedGroups.ADMIN ? ADMIN_BADGE : TEXT, true));
        roleCard.addView(label(selfRole == ManagedGroups.OWNER
                ? getString(R.string.group_role_owner_info)
                : selfRole == ManagedGroups.ADMIN
                ? getString(R.string.group_role_admin_info)
                : getString(R.string.group_role_member_info), 12, DIM, false));
        body.addView(roleCard, roleSpacing);

        if (selfRole == ManagedGroups.OWNER || selfRole == ManagedGroups.ADMIN) {
            LinearLayout invites = card();
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
            spacing.topMargin = dp(14);
            body.addView(invites, spacing);
            shortcut(invites, R.drawable.ic_qr, BLUE_BADGE, getString(R.string.group_invite_link), getString(R.string.group_invite_link_summary),
                    () -> shareGroupInvite(group, null));
            shortcut(invites, R.drawable.ic_person_add, ADMIN_BADGE, getString(R.string.group_add_members), getString(R.string.group_add_members_summary),
                    () -> inviteInApp(group));
            shortcut(invites, R.drawable.ic_minus, RECORDING, getString(R.string.group_remove_member), getString(R.string.group_remove_member_summary),
                    () -> pickMember(group, getString(R.string.group_choose_member_remove), getString(R.string.group_no_member_to_remove),
                            member -> mesh.managed.canRemove(group, group.owner, member.id),
                            (member, name) -> confirmRemoveMember(group, member, name, again)));
            shortcut(invites, R.drawable.ic_admin, OWNER_BADGE, getString(R.string.group_make_admin), getString(R.string.group_make_admin_summary),
                    () -> pickMember(group, getString(R.string.group_choose_member_admin), getString(R.string.group_no_member_to_promote),
                            member -> member.role == ManagedGroups.MEMBER,
                            (member, name) -> promoteMember(group, member, name, false, again)));
        }

        TextView section = label(getResources().getQuantityString(R.plurals.group_members_header, active, active), 13, ACCENT, true);
        section.setPadding(dp(4), dp(18), 0, dp(6));
        body.addView(section);
        LinearLayout list = card();
        list.setPadding(dp(4), dp(4), dp(4), dp(4));
        body.addView(list);
        for (ManagedGroups.Member member : roster) list.addView(groupMemberLine(group, member, selfRole, again));
        if (roster.size() <= 1) {
            list.addView(label(group.administrator() ? getString(R.string.group_no_members_yet)
                    : getString(R.string.group_roster_from_owner), 13, DIM, false));
        }
        TextView note = label(getString(R.string.group_encryption_note), 12, DIM, false);
        note.setPadding(dp(4), dp(12), dp(4), 0);
        body.addView(note);
    }

    private static final int BLUE_BADGE = 0xff5b9be0;

    private LinearLayout groupTile(int icon, String title, int ink, Runnable click) {
        LinearLayout tile = column();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(4), dp(10), dp(4), dp(8));
        tile.setBackground(ripple(shape(PANEL, PANEL, 14)));
        tile.setFocusable(true);
        tile.setContentDescription(title);
        tile.setOnClickListener(view -> click.run());
        ImageView glyph = new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(ink);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(glyph, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView text = label(title, 13, ink, false);
        text.setGravity(Gravity.CENTER);
        tile.addView(text);
        return tile;
    }

    private View groupMemberLine(ManagedGroups.Group group, ManagedGroups.Member member, int selfRole, Runnable again) {
        Wire.Network net = group.net;
        Store.Node found = contact(net, member.id);
        Store.Node node = found == null ? new Store.Node(net, member.id, "", Double.NaN, Double.NaN, 0L, 0L) : found;
        boolean self = member.id.equals(group.owner);
        String name = self ? getString(R.string.group_you) : node.label().isEmpty() ? member.id : node.label();
        LinearLayout line = row();
        line.setPadding(dp(8), dp(7), dp(6), dp(7));
        line.setBackground(ripple(shape(PANEL, PANEL, 12)));
        line.setFocusable(true);
        line.addView(avatar(name, 44, !self && isOnline(node)), new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout copy = column();
        copy.setPadding(dp(12), 0, dp(4), 0);
        TextView title = label(name, 16, member.revoked ? DIM : TEXT, true);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(title);
        String tag = mesh == null ? null : mesh.managed.tags(group).get(member.id);
        if (tag != null && !member.revoked) {
            TextView chip = chip(tag, ACCENT);
            LinearLayout.LayoutParams chipSize = new LinearLayout.LayoutParams(-2, -2);
            chipSize.topMargin = dp(2);
            chipSize.bottomMargin = dp(2);
            copy.addView(chip, chipSize);
        }
        String state = member.revoked ? getString(R.string.group_access_revoked) : member.keyChanged ? getString(R.string.group_key_changed)
                : self ? getString(R.string.group_online) : seenLabel(node);
        copy.addView(label(state, 13, member.keyChanged ? RECORDING : !self && isOnline(node) || self ? ACCENT : DIM, false));
        line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        if (member.role != ManagedGroups.MEMBER && !member.revoked) {
            int color = member.role == ManagedGroups.OWNER ? OWNER_BADGE : ADMIN_BADGE;
            TextView badge = label(member.role == ManagedGroups.OWNER ? getString(R.string.group_role_owner) : getString(R.string.group_role_admin), 12, color, true);
            badge.setPadding(dp(8), dp(2), dp(8), dp(2));
            line.addView(badge);
        }
        if (!self) line.addView(iconAction(R.drawable.ic_tab_chat, getString(R.string.group_private_chat_with, name), DIM, PANEL, () -> {
            network = net;
            choose(member.id, 0);
        }), new LinearLayout.LayoutParams(dp(42), dp(42)));
        line.setContentDescription(name + (tag == null ? "" : ", " + tag) + ". " + state);
        line.setOnClickListener(view -> contactDetails(net, member.id));
        boolean tagger = selfRole == ManagedGroups.OWNER || selfRole == ManagedGroups.ADMIN;
        if (!self) line.setOnLongClickListener(view -> { memberActions(group, member, name, selfRole, again); return true; });
        else if (tagger) line.setOnLongClickListener(view -> { memberTag(group, member.id, name, again); return true; });
        return line;
    }

    private static final String[] TAG_SUGGESTIONS = {"Técnico", "Analista", "Supervisor", "Secretário", "Coordenador", "Operador", "Gerente", "Suporte"}; // protocolo

    /**
     * Tag of a member ("Técnico", "Supervisor"…), set by the owner or an admin and shown to every Mesh Unity member of
     * the group next to the name. Up to 24 bytes; a suggestion fills the field.
     */
    private void memberTag(ManagedGroups.Group group, String member, String name, Runnable again) {
        LinearLayout fields = formFields();
        String current = mesh.managed.tags(group).getOrDefault(member, "");
        EditText tag = field(getString(R.string.group_tag), current);
        tag.setFilters(new android.text.InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            String next = dest.subSequence(0, dstart) + source.subSequence(start, end).toString() + dest.subSequence(dend, dest.length());
            return Wire.utf(next).length <= GroupPacket.TAG_LIMIT ? null : "";
        }});
        fields.addView(tag);
        android.widget.HorizontalScrollView strip = new android.widget.HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setPadding(0, dp(8), 0, dp(4));
        for (String suggestion : TAG_SUGGESTIONS) {
            TextView option = chip(suggestion, ACCENT);
            option.setPadding(dp(11), dp(5), dp(11), dp(6));
            option.setOnClickListener(v -> { tag.setText(suggestion); tag.setSelection(suggestion.length()); });
            chips.addView(option);
        }
        strip.addView(chips);
        fields.addView(strip);
        fields.addView(label(getString(R.string.group_tag_visible), 12, DIM, false));
        AlertDialog.Builder builder = new FitDialog(this).setTitle(getString(R.string.group_tag_of, name)).setView(fields)
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.action_save), (d, i) -> applyTag(group, member, tag.getText().toString(), again));
        if (!current.isEmpty()) builder.setNeutralButton(getString(R.string.action_remove), (d, i) -> applyTag(group, member, "", again));
        builder.show();
    }

    private void applyTag(ManagedGroups.Group group, String member, String tag, Runnable again) {
        try {
            mesh.managed.setTag(groupRadio(group.net), group, member, tag.trim());
            mesh.update();
            say(tag.trim().isEmpty() ? getString(R.string.group_tag_removed) : group.administrator() ? getString(R.string.group_tag_sent_group) : getString(R.string.group_tag_sent_owner));
            again.run();
        } catch (RuntimeException error) { say(error.getMessage()); }
    }

    /** Actions on one member, limited by the hierarchy: owner > admin > member. */
    private void memberActions(ManagedGroups.Group group, ManagedGroups.Member member, String name, int selfRole, Runnable again) {
        List<String> labels = new ArrayList<>();
        List<Runnable> runs = new ArrayList<>();
        labels.add(getString(R.string.group_view_profile)); runs.add(() -> contactDetails(group.net, member.id));
        boolean owner = group.administrator();
        if (!member.revoked && (selfRole == ManagedGroups.OWNER || selfRole == ManagedGroups.ADMIN)) {
            labels.add(getString(R.string.group_set_tag)); runs.add(() -> memberTag(group, member.id, name, again));
        }
        if (!member.revoked && mesh.managed.canRemove(group, group.owner, member.id)) {
            labels.add(getString(R.string.group_remove_from_group));
            runs.add(() -> confirmRemoveMember(group, member, name, again));
        }
        boolean admin = member.role == ManagedGroups.ADMIN;
        if (!member.revoked && (owner || selfRole == ManagedGroups.ADMIN && member.role == ManagedGroups.MEMBER)) {
            labels.add(admin ? getString(R.string.group_remove_admin) : getString(R.string.group_make_admin));
            runs.add(() -> promoteMember(group, member, name, admin, again));
        }
        if (owner && member.keyChanged) {
            labels.add(getString(R.string.group_accept_new_key));
            runs.add(() -> new FitDialog(this).setTitle(getString(R.string.group_accept_key_title, name))
                    .setMessage(getString(R.string.group_accept_key_msg))
                    .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.group_accept), (d, i) -> {
                        try { mesh.managed.acceptKey(groupRadio(group.net), group, member.id); again.run(); }
                        catch (IllegalArgumentException error) { say(error.getMessage()); }
                    }).show());
        }
        if (owner && member.revoked) {
            labels.add(getString(R.string.group_new_invite)); runs.add(() -> shareGroupInvite(group, member.id));
        }
        new FitDialog(this).setTitle(name).setItems(labels.toArray(new String[0]), (d, i) -> runs.get(i).run())
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void confirmRemoveMember(ManagedGroups.Group group, ManagedGroups.Member member, String name, Runnable again) {
        boolean owner = group.administrator();
        new FitDialog(this).setTitle(getString(R.string.group_remove_title, name))
                .setMessage(owner ? getString(R.string.group_remove_owner_msg) : getString(R.string.group_remove_admin_msg))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.action_remove), (d, i) -> {
                    try {
                        mesh.managed.revoke(groupRadio(group.net), group, member.id);
                        mesh.update();
                        say(owner ? getString(R.string.group_member_removed) : getString(R.string.group_removal_requested));
                        again.run();
                    } catch (IllegalArgumentException error) { say(error.getMessage()); }
                }).show();
    }

    /** The owner promotes or demotes at once; an admin's promotion goes to the owner's radio, which applies it. */
    private void promoteMember(ManagedGroups.Group group, ManagedGroups.Member member, String name, boolean demote, Runnable again) {
        try {
            mesh.managed.setRole(groupRadio(group.net), group, member.id, demote ? ManagedGroups.MEMBER : ManagedGroups.ADMIN);
            mesh.update();
            say(!group.administrator() ? getString(R.string.group_promotion_requested)
                    : demote ? getString(R.string.group_now_member, name) : getString(R.string.group_now_admin, name));
            again.run();
        } catch (IllegalArgumentException error) { say(error.getMessage()); }
    }

    /** Members of the group that an action may reach, in a list to pick one from. */
    private void pickMember(ManagedGroups.Group group, String title, String none, java.util.function.Predicate<ManagedGroups.Member> allowed,
                            java.util.function.BiConsumer<ManagedGroups.Member, String> chosen) {
        if (mesh == null) return;
        List<ManagedGroups.Member> members = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (ManagedGroups.Member member : mesh.managed.roster(group)) {
            if (member.revoked || member.role == ManagedGroups.OWNER || member.id.equals(group.owner) || !allowed.test(member)) continue;
            Store.Node node = contact(group.net, member.id);
            members.add(member);
            names.add(node == null || node.label().isEmpty() ? member.id : node.label());
        }
        if (members.isEmpty()) { say(none); return; }
        new FitDialog(this).setTitle(title).setItems(names.toArray(new String[0]), (d, i) -> chosen.accept(members.get(i), names.get(i)))
                .setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private void managedStatus(ManagedGroups.Group group) {
        LinearLayout fields = formFields();
        fields.addView(label(groupStatus(group.net, group.channel), 15, ACCENT, true));
        if (!group.admin.isEmpty()) fields.addView(label(getString(R.string.group_admin_line, nodeName(group.net, group.admin)), 14, TEXT, false));
        if (group.state == ManagedGroups.PENDING) {
            if (mesh.managed.admissionExpired(group)) fields.addView(action(getString(R.string.action_retry), true, () -> {
                try {
                    mesh.managed.retryAdmission(groupRadio(group.net), group);
                    mesh.update();
                    say(getString(R.string.group_request_queued));
                } catch (IllegalArgumentException error) { say(error.getMessage()); }
            }));
            fields.addView(action(getString(R.string.group_enter_other_invite), false, () -> joinGroup("")));
        }
        if (group.state == ManagedGroups.REVOKED || group.state == ManagedGroups.ARCHIVE) {
            fields.addView(label(getString(R.string.group_no_longer_receives), 14, DIM, false));
        }
        new FitDialog(this).setTitle(group.title()).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    /** New single-use invite: created on the owner's radio, or registered there by an admin's request. */
    private GroupInvite groupInvite(ManagedGroups.Group group, String member) {
        try {
            RadioSession radio = groupRadio(group.net);
            if (group.administrator()) return mesh.managed.invite(radio, group, member);
            String ownerKey = mesh.store.publicKey(group.net, group.admin);
            return mesh.managed.adminInvite(radio, group, ownerKey.isEmpty() ? null : Wire.fromHex(ownerKey));
        } catch (IllegalArgumentException error) {
            say(error.getMessage());
            return null;
        }
    }

    /** The group details page over the conversation, closed when an invite goes to a conversation. */
    private android.app.Dialog groupScreen;

    private void leaveGroupScreen() {
        if (groupScreen != null && groupScreen.isShowing()) groupScreen.dismiss();
        groupScreen = null;
    }

    private void shareGroupInvite(ManagedGroups.Group group, String member) {
        GroupInvite invite = groupInvite(group, member);
        if (invite == null) return;
        String link = invite.link();
        LinearLayout fields = formFields();
        try {
            ImageView image = new ImageView(this);
            image.setImageBitmap(QrCodes.render(link));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setPadding(dp(16), dp(8), dp(16), dp(8));
            image.setContentDescription(getString(R.string.group_invite_qr_desc, group.name));
            fields.addView(image, new LinearLayout.LayoutParams(-1, dp(245)));
        } catch (IOException ignored) { }
        fields.addView(label(member == null ? getString(R.string.group_single_use) :
                getString(R.string.group_single_use_for, nodeName(group.net, member)), 14, DIM, false));
        if (!group.administrator()) fields.addView(label(getString(R.string.group_owner_must_register), 13, DIM, false));
        TextView url = label(link, 12, TEXT, false);
        url.setTextIsSelectable(true);
        fields.addView(url);
        android.app.Dialog[] open = new android.app.Dialog[1];
        // In the app first, as for a contact's QR code: the link goes in a conversation the user picks.
        addOption(fields, action(getString(R.string.group_send_in_app), true, () -> {
            if (open[0] != null) open[0].dismiss();
            pickTarget(getString(R.string.group_send_invite_to), group.net, false, target -> {
                leaveGroupScreen();
                network = target.net;
                choose(target.peer, target.channel);
                if (composer != null) {
                    composer.setText(link);
                    composer.setSelection(composer.length());
                }
            });
        }));
        addOption(fields, action(getString(R.string.group_copy_invite), false, () -> copy(getString(R.string.group_invite_clip), link)));
        addOption(fields, action(getString(R.string.group_share_outside), false, () -> share(getString(R.string.group_invite_for, group.name), link)));
        open[0] = new FitDialog(this).setTitle(getString(R.string.group_invite_link)).setView(scroll(fields))
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    /**
     * "Adicionar Membros": the user picks a conversation in the app and a one-use invite waits in its composer, ready
     * to send. (An invite bound to one member exists only to readmit a revoked member: see the member's menu.)
     */
    private void inviteInApp(ManagedGroups.Group group) {
        pickTarget(getString(R.string.group_invite_to, group.name), group.net, false, target -> {
            GroupInvite invite = groupInvite(group, null);
            if (invite == null) return;
            leaveGroupScreen();
            network = target.net;
            choose(target.peer, target.channel);
            if (composer != null) {
                composer.setText(invite.link());
                composer.setSelection(composer.length());
            }
        });
    }

    private void groupSettings() {
        if (mesh == null) return;
        MeshService.Group current = mesh.group(network, channel);
        String prefix = network.name() + ":group:" + channel + ":";
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.group_receipts_hint), 14, DIM, false));
        EditText code = field(getString(R.string.group_shared_code), current == null ? "" : current.code);
        EditText secret = field(getString(R.string.group_closed_secret), current == null ? "" : current.secret);
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText members = field(getString(R.string.group_ids_hint), current == null ? "" : String.join(", ", current.members));
        members.setSingleLine(false);
        CheckBox confirm = check(getString(R.string.group_send_my_receipts), current == null || current.confirm);
        CheckBox relay = check(getString(R.string.group_store_history), current != null && current.relay);
        CheckBox auto = check(getString(R.string.group_fetch_history), current != null && current.auto);
        fields.addView(code); fields.addView(secret);
        fields.addView(action(getString(R.string.group_generate_secret), false, () -> {
            byte[] bytes = new byte[24];
            new java.security.SecureRandom().nextBytes(bytes);
            secret.setText(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
        }));
        fields.addView(members); fields.addView(confirm); fields.addView(relay); fields.addView(auto);
        List<Store.Node> available = new ArrayList<>();
        for (Store.Node node : nodes) if (node.net == network) available.add(node);
        if (!available.isEmpty()) fields.addView(action(getString(R.string.group_add_known_node), false, () -> {
            String[] labels = new String[available.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = available.get(i).label() + " · " + available.get(i).id;
            new FitDialog(this).setTitle(getString(R.string.group_members)).setItems(labels, (d, i) -> {
                String previous = members.getText().toString().trim();
                members.setText(previous + (previous.isEmpty() ? "" : ", ") + available.get(i).id);
            }).show();
        }));
        form(getString(R.string.media_receipts_group), scroll(fields), getString(R.string.action_save), () -> {
            String value = code.getText().toString().trim();
            String password = secret.getText().toString();
            if (!password.isEmpty() && password.length() < 16) throw new IllegalArgumentException(getString(R.string.group_secret_too_short));
            String input = members.getText().toString().trim().toLowerCase(Locale.ROOT).replace("!", "");
            TreeSet<String> ids = new TreeSet<>();
            for (String id : input.split("[,\\s]+")) {
                if (id.isEmpty()) continue;
                if (!id.matches(network == Wire.Network.MESHTASTIC ? "[a-f0-9]{8}" : "[a-f0-9]{12}")) {
                    throw new IllegalArgumentException(getString(R.string.group_incompatible_id, id));
                }
                ids.add(id);
            }
            prefs.edit().putString(prefix + "code", value).putString(prefix + "secret", password)
                    .putString(prefix + "members", String.join(",", ids)).putBoolean(prefix + "confirm", confirm.isChecked())
                    .putBoolean(prefix + "relay", relay.isChecked()).putBoolean(prefix + "auto", auto.isChecked()).apply();
            say(getString(R.string.group_prefs_saved));
        });
    }

    private void devices() {
        if (page != 4) return;
        StringBuilder signature = new StringBuilder();
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession radio = radio(net);
            if (radio != null) signature.append(net).append(radio.status).append(radio.deviceName).append(radio.channels).append(radio.firmware)
                    .append(radio.ready ? radioCharge(radio) + chargeLevel(radio) + (radio.voltage == null ? "" : String.format(Locale.ROOT, "%.2f", radio.voltage)) : "");
            if (radio != null && radio.ready && mesh != null) {
                // The charts change with each charge sample and each hour's packet count.
                long now = System.currentTimeMillis();
                UsageHistory history = mesh.usage(net);
                signature.append(history.samples(now).size()).append(java.util.Arrays.toString(history.hourly(now)));
            }
            if (mesh != null) signature.append(mesh.reconnectStatus(net));
        }
        if (signature.toString().equals(lastDevices)) return;
        lastDevices = signature.toString();
        int previousY = body.getChildCount() != 0 && body.getChildAt(0) instanceof ScrollView ? body.getChildAt(0).getScrollY() : 0;
        body.removeAllViews();
        LinearLayout content = formFields();
        content.addView(label(getString(R.string.tab_connections), 23, TEXT, true));
        content.addView(label(getString(R.string.conn_intro), 13, DIM, false));
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession connected = radio(net);
            LinearLayout card = card();
            int networkColor = networkColor(net);
            LinearLayout radioHeading = row();
            ImageView icon = new ImageView(this);
            icon.setImageResource(networkLogo(net));
            icon.setColorFilter(networkColor);
            icon.setPadding(dp(6), dp(6), dp(6), dp(6));
            icon.setBackground(shape(RAISED, LINE, 12));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(38), dp(38));
            iconSize.setMarginEnd(dp(10));
            radioHeading.addView(icon, iconSize);
            radioHeading.setGravity(Gravity.CENTER_VERTICAL);
            radioHeading.addView(label(net.title, 18, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            if (connected != null && connected.ready) radioHeading.addView(batteryChip(connected));
            card.addView(radioHeading);
            String text = connected == null ? getString(R.string.conn_disconnected) : connected.status;
            if (connected != null && !connected.deviceName.isEmpty()) text += " · " + connected.deviceName;
            if (connected != null && !connected.firmware.isEmpty()) text += " · " + connected.firmware;
            card.addView(label(text, 14, connected == null ? DIM : connected.stopped ? RECORDING : networkColor, false));
            if (connected != null && connected.link != null && !connected.stopped) card.addView(label(connected.link.label, 13, DIM, false));
            if (connected != null && connected.ready && mesh != null) usageCharts(card, connected, networkColor);
            MeshService.PinFailure pinFailure = mesh == null ? null : mesh.pinFailure(net);
            if (pinFailure != null) {
                card.addView(label(pinFailure.handedToSystem
                        ? getString(R.string.conn_pairing_deleted)
                        : getString(R.string.conn_pin_stopped, pinFailure.stale ? getString(R.string.conn_pairing_mismatch) : getString(R.string.conn_pin_refused),
                                pinFailure.detail == null || pinFailure.detail.isEmpty() || connected != null && pinFailure.detail.equals(connected.status)
                                        ? "" : ": " + pinFailure.detail), 13, RECORDING, false));
                addOption(card, action(getString(R.string.setup_pin_reset), true, () -> resetPin(net)));
            }
            String reconnect = mesh == null ? null : mesh.reconnectStatus(net);
            if (reconnect != null) {
                LinearLayout waiting = row();
                ProgressBar spinner = new ProgressBar(this);
                spinner.setIndeterminateTintList(ColorStateList.valueOf(networkColor));
                waiting.addView(spinner, new LinearLayout.LayoutParams(dp(18), dp(18)));
                TextView detail = label(reconnect + "\n" + mesh.lastEndpointLabel(net), 13, TEXT, false);
                detail.setPadding(dp(8), 0, dp(8), 0);
                waiting.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
                waiting.addView(action(getString(R.string.conn_stop), false, () -> mesh.cancelReconnect(net)));
                card.addView(waiting);
            }
            // Segmented transport selector with symbols only, as in the reference; the last one used is marked.
            String endpoint = prefs.getString(net.name() + ":endpoint", "");
            LinearLayout transports = row();
            transports.setBackground(shape(PANEL, LINE, 24));
            transports.setPadding(dp(3), dp(3), dp(3), dp(3));
            transport(transports, R.drawable.ic_bluetooth, "Bluetooth", endpoint.startsWith("ble|"), networkColor, () -> scan(net));
            transport(transports, R.drawable.ic_wifi, "Wi-Fi", endpoint.startsWith("tcp|"), networkColor, () -> tcp(net));
            transport(transports, R.drawable.ic_usb, "USB", endpoint.startsWith("usb|"), networkColor, () -> usb(net));
            addOption(card, transports);
            if (connected != null && !connected.stopped) {
                addOption(card, action(getString(R.string.conn_disconnect), false, () -> {
                    mesh.disconnect(net);
                    say(getString(R.string.conn_disconnected_toast, net.title));
                }));
            } else if (reconnect == null && mesh != null && !mesh.lastEndpointLabel(net).isEmpty()) {
                addOption(card, action(getString(R.string.conn_reconnect_to, mesh.lastEndpointLabel(net)), false, () -> mesh.reconnectByUser(net)));
            }
            if (connected != null && connected.ready) addOption(card, action(getString(R.string.conn_identity), false, () -> radioIdentity(net)));
            if (mesh != null) {
                int[] slots = mesh.radioSlots(net), pending = mesh.radioPending(net);
                if (slots != null) card.addView(label(getString(R.string.conn_radio_contacts, slots[0], (slots[2] == 1 ? "≈" : ""), slots[1],
                        (pending[0] > 0 ? " · " + getString(R.string.conn_awaiting_write, pending[0]) : "")), 13, DIM, false));
                else if (pending[0] > 0) card.addView(label(getResources().getQuantityString(R.plurals.conn_changes_waiting, pending[0], pending[0]), 13, BLUE, false));
                if (pending[1] > 0) card.addView(label(getResources().getQuantityString(R.plurals.conn_changes_failed, pending[1], pending[1], mesh.radioPendingError(net)), 13, RECORDING, false));
            }
            content.addView(card, spaced(-2));
        }
        LinearLayout moved = card();
        moved.addView(label(getString(R.string.conn_discovered_moved), 13, DIM, false));
        addOption(moved, action(getString(R.string.conn_open_discovered), false, () -> { openPage(1); showDiscovered(true); }));
        content.addView(moved, spaced(-2));
        ScrollView view = scroll(content);
        body.addView(view, new LinearLayout.LayoutParams(-1, -1));
        view.post(() -> view.scrollTo(0, previousY));
    }

    private void transport(LinearLayout parent, int icon, String name, boolean last, int color, Runnable open) {
        ImageButton button = iconAction(icon, name, last ? color : TEXT, last ? RAISED : PANEL, open);
        button.setContentDescription(last ? getString(R.string.conn_last_used, name) : name);
        button.setBackground(ripple(shape(last ? RAISED : PANEL, last ? LINE : PANEL, 20)));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(46), 1);
        size.setMargins(dp(2), 0, dp(2), 0);
        parent.addView(button, size);
    }

    private void beginSession() {
        if (mesh == null) throw new IllegalStateException(getString(R.string.conn_service_loading));
        startForegroundService(new Intent(this, MeshService.class));
    }

    /**
     * Wi-Fi: the phone and the radio on the same network. Meshtastic radios announce themselves over mDNS as
     * _meshtastic._tcp, so they are listed while the dialog is open; any radio can also be reached by IP.
     */
    private void tcp(Wire.Network net) {
        LinearLayout fields = formFields();
        fields.addView(label(net == Wire.Network.MESHTASTIC
                ? getString(R.string.conn_tcp_mt)
                : getString(R.string.conn_tcp_mc), 14, DIM, false));
        EditText host = field(getString(R.string.conn_host_hint), prefs.getString(net.name() + ":host", ""));
        EditText port = number(getString(R.string.conn_tcp_port), prefs.getInt(net.name() + ":port", net == Wire.Network.MESHTASTIC ? 4403 : 5000));
        android.net.nsd.NsdManager nsd = net == Wire.Network.MESHTASTIC ? getSystemService(android.net.nsd.NsdManager.class) : null;
        android.net.nsd.NsdManager.DiscoveryListener[] listener = new android.net.nsd.NsdManager.DiscoveryListener[1];
        if (nsd != null) {
            TextView note = label(getString(R.string.conn_searching_wifi), 13, DIM, false);
            fields.addView(note);
            LinearLayout found = column();
            fields.addView(found);
            java.util.Set<String> seen = new java.util.HashSet<>();
            listener[0] = new android.net.nsd.NsdManager.DiscoveryListener() {
                @Override public void onServiceFound(android.net.nsd.NsdServiceInfo service) {
                    runOnUiThread(() -> {
                        if (isDestroyed() || !seen.add(service.getServiceName())) return;
                        note.setText(getString(R.string.conn_tap_radio_fill));
                        found.addView(action("📶  " + service.getServiceName(), false, () -> resolveRadio(nsd, service, host, port)));
                    });
                }
                @Override public void onServiceLost(android.net.nsd.NsdServiceInfo service) { }
                @Override public void onDiscoveryStarted(String type) { }
                @Override public void onDiscoveryStopped(String type) { }
                @Override public void onStartDiscoveryFailed(String type, int error) {
                    runOnUiThread(() -> note.setText(getString(R.string.conn_search_unavailable_code, error)));
                }
                @Override public void onStopDiscoveryFailed(String type, int error) { }
            };
            try { nsd.discoverServices("_meshtastic._tcp", android.net.nsd.NsdManager.PROTOCOL_DNS_SD, listener[0]); }
            catch (RuntimeException error) { note.setText(getString(R.string.conn_search_unavailable)); listener[0] = null; }
        }
        fields.addView(host); fields.addView(port);
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.conn_via_wifi, net.title)).setView(scroll(fields))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.conn_connect), null).create();
        dialog.setOnDismissListener(d -> {
            if (nsd != null && listener[0] != null) {
                try { nsd.stopServiceDiscovery(listener[0]); } catch (RuntimeException ignored) { }
            }
        });
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String address = host.getText().toString().trim();
                if (address.isEmpty()) throw new IllegalArgumentException(getString(R.string.conn_enter_host));
                int selected = bounded(port.getText().toString(), 1, 65535);
                beginSession();
                prefs.edit().putString(net.name() + ":host", address).putInt(net.name() + ":port", selected).apply();
                mesh.connectTcp(net, address, selected);
                dialog.dismiss();
            } catch (RuntimeException error) { say(error.getMessage()); }
        }));
        dialog.show();
    }

    @SuppressWarnings("deprecation")
    private void resolveRadio(android.net.nsd.NsdManager nsd, android.net.nsd.NsdServiceInfo service, EditText host, EditText port) {
        try {
            nsd.resolveService(service, new android.net.nsd.NsdManager.ResolveListener() {
                @Override public void onResolveFailed(android.net.nsd.NsdServiceInfo info, int error) {
                    runOnUiThread(() -> say(getString(R.string.conn_resolve_failed, error)));
                }
                @Override public void onServiceResolved(android.net.nsd.NsdServiceInfo info) {
                    runOnUiThread(() -> {
                        if (isDestroyed() || info.getHost() == null) return;
                        host.setText(info.getHost().getHostAddress());
                        port.setText(Integer.toString(info.getPort()));
                    });
                }
            });
        } catch (RuntimeException error) { say(getString(R.string.conn_resolve_busy)); }
    }

    private void usb(Wire.Network net) {
        UsbManager manager = getSystemService(UsbManager.class);
        List<UsbDevice> devices = new ArrayList<>();
        for (UsbDevice device : manager.getDeviceList().values()) if (RadioLink.Usb.supported(device)) devices.add(device);
        if (devices.isEmpty()) { say(getString(R.string.conn_no_usb)); return; }
        String[] titles = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            UsbDevice dev = devices.get(i);
            titles[i] = (dev.getProductName() == null ? "USB serial" : dev.getProductName()) + " · " + dev.getDeviceId();
        }
        new FitDialog(this).setTitle("USB · " + net.title).setItems(titles, (dialog, index) -> {
            EditText baud = number(getString(R.string.conn_serial_speed), prefs.getInt(net.name() + ":baud", 115200));
            form(getString(R.string.conn_baud_title), baud, getString(R.string.conn_connect), () -> {
                UsbDevice device = devices.get(index);
                int value = bounded(baud.getText().toString(), 1200, 2000000);
                prefs.edit().putInt(net.name() + ":baud", value).apply();
                if (manager.hasPermission(device)) {
                    beginSession();
                    mesh.connectUsb(net, device, value);
                } else {
                    usbNetwork = net; usbBaud = value; expectedUsb = device;
                    PendingIntent reply = PendingIntent.getBroadcast(this, 1, new Intent(USB_PERMISSION).setPackage(getPackageName()),
                            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
                    manager.requestPermission(device, reply);
                }
            });
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!USB_PERMISSION.equals(intent.getAction()) || usbNetwork == null || expectedUsb == null) return;
            UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (!expectedUsb.equals(device)) return;
            try {
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                    beginSession();
                    mesh.connectUsb(usbNetwork, device, usbBaud);
                } else say(getString(R.string.conn_usb_denied));
            } catch (RuntimeException error) { say(error.getMessage()); }
            usbNetwork = null;
            expectedUsb = null;
        }
    };

    private void scan(Wire.Network net) {
        String[] permissions = Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        for (String permission : permissions) if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            permissionNetwork = net;
            requestPermissions(permissions, BLE_PERMISSION);
            return;
        }
        BluetoothAdapter adapter = getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null || !adapter.isEnabled()) { say(getString(R.string.conn_enable_bt)); return; }
        stopScan();
        ArrayList<BluetoothDevice> found = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>();
        ArrayAdapter<String> labels = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        LinearLayout content = formFields();
        TextView note = label(getString(R.string.conn_searching_ble), 14, DIM, false);
        content.addView(note);
        ListView choices = new ListView(this);
        choices.setAdapter(labels);
        content.addView(choices, new LinearLayout.LayoutParams(-1, dp(235)));
        AlertDialog dialog = new FitDialog(this).setTitle("BLE · " + net.title).setView(content)
                .setNeutralButton(getString(R.string.conn_manual_address), (d, i) -> {
                    EditText address = field("AA:BB:CC:DD:EE:FF", "");
                    form(getString(R.string.conn_ble_address), address, getString(R.string.conn_connect), () -> connectBle(net, adapter.getRemoteDevice(address.getText().toString().trim().toUpperCase(Locale.ROOT)), null));
                }).setNegativeButton(getString(R.string.action_cancel), null).create();
        choices.setOnItemClickListener((parent, view, index, id) -> {
            dialog.dismiss();
            try { connectBle(net, found.get(index), names.get(index)); } catch (RuntimeException e) { say(e.getMessage()); }
        });
        dialog.setOnDismissListener(d -> stopScan());
        dialog.show();
        activeScanner = adapter.getBluetoothLeScanner();
        if (activeScanner == null) { note.setText(getString(R.string.conn_bt_unavailable)); return; }
        activeScan = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult result) {
                if (!dialog.isShowing()) return;
                BluetoothDevice device = result.getDevice();
                if (found.contains(device)) return;
                android.bluetooth.le.ScanRecord details = result.getScanRecord();
                String title = details == null ? null : details.getDeviceName();
                if (title == null) title = device.getName();
                if (!isLoraRadio(net, details, title)) return;
                found.add(device);
                names.add(title == null ? "" : title);
                labels.add((title == null ? net.title : title) + "\n" + device.getAddress()
                        + (result.getRssi() != 0 ? " · " + result.getRssi() + " dBm" : ""));
            }

            @Override public void onScanFailed(int code) { note.setText(getString(R.string.conn_ble_failed, code)); }
        };
        // The hardware filter keeps phones, headsets and watches out; isLoraRadio() checks again in software.
        List<android.bluetooth.le.ScanFilter> filters = new ArrayList<>();
        filters.add(new android.bluetooth.le.ScanFilter.Builder()
                .setServiceUuid(new android.os.ParcelUuid(BleProfile.forNetwork(net).service)).build());
        android.bluetooth.le.ScanSettings settings = new android.bluetooth.le.ScanSettings.Builder()
                .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        try {
            if (net == Wire.Network.MESHTASTIC) activeScanner.startScan(filters, settings, activeScan);
            else activeScanner.startScan(null, settings, activeScan);
        }
        catch (RuntimeException e) { note.setText(getString(R.string.conn_ble_unavailable)); }
        ScanCallback scan = activeScan;
        handler.postDelayed(() -> {
            if (activeScan == scan) {
                stopScan();
                note.setText(found.isEmpty() ? getString(R.string.conn_none_found) : getString(R.string.conn_select_radio));
            }
        }, 12000);
    }

    /**
     * Accepts only radios of the chosen protocol. Meshtastic always advertises its service UUID. MeshCore
     * Companion advertises the Nordic UART service and names itself "MeshCore-…"; some builds send only one of them.
     */
    static boolean isLoraRadio(Wire.Network net, android.bluetooth.le.ScanRecord details, String title) {
        List<android.os.ParcelUuid> services = details == null ? null : details.getServiceUuids();
        boolean meshtastic = services != null && services.contains(new android.os.ParcelUuid(BleProfile.MESHTASTIC.service));
        if (net == Wire.Network.MESHTASTIC) return meshtastic;
        if (meshtastic) return false;
        boolean uart = services != null && services.contains(new android.os.ParcelUuid(BleProfile.MESHCORE.service));
        return uart || (title != null && title.toLowerCase(Locale.ROOT).startsWith("meshcore"));
    }

    private void stopScan() {
        if (activeScanner != null && activeScan != null) {
            try { activeScanner.stopScan(activeScan); } catch (RuntimeException ignored) { }
        }
        activeScanner = null;
        activeScan = null;
    }

    private void connectBle(Wire.Network net, BluetoothDevice device, String name) {
        beginSession();
        mesh.connectBle(net, device);
        mesh.rememberBleName(net, name);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == STARTUP_PERMISSIONS) {
            int denied = 0;
            for (int state : grants) if (state != PackageManager.PERMISSION_GRANTED) denied++;
            if (mesh != null) { mesh.powerSettingsChanged(); mesh.resumeSessions(); }
            if (denied > 0) say(getResources().getQuantityString(R.plurals.conn_permissions_denied, denied, denied));
            nextStartupStep();
            if (page == 3) drawPage();
            return;
        }
        if (request == MAP_LOCATION_PERMISSION) {
            if (page == 2) {
                if (canShowMapLocation()) showMyLocation();
                else mapMessage(getString(R.string.conn_allow_location_show));
            }
            return;
        }
        if (request == SHARE_LOCATION_PERMISSION) {
            if (canShowMapLocation()) locationSource();
            else say(getString(R.string.conn_allow_location_share));
            return;
        }
        if (request == GPS_PERMISSION) {
            if (mesh != null) mesh.powerSettingsChanged();
            if (!canShowMapLocation()) say(getString(R.string.conn_gps_not_sent));
            return;
        }
        if (request != BLE_PERMISSION && request != MIC_PERMISSION) return;
        if (grants.length == 0) return;
        for (int state : grants) if (state != PackageManager.PERMISSION_GRANTED) {
            say(getString(R.string.conn_permission_needed));
            return;
        }
        if (request == BLE_PERMISSION && permissionNetwork != null) scan(permissionNetwork);
        if (request == MIC_PERMISSION) say(getString(R.string.conn_mic_allowed));
    }

    private void mapPage() {
        if (map == null) {
            map = new MeshMap(this, prefs.getString("map-style", "liberty"), savedCamera());
            map.locationSelected = this::locationDetails;
            map.nodeSelected = this::showNodePanel;
            map.remoteSelected = this::showRemoteNode;
            map.emptyTap = this::hideNodePanel;
            map.placeSelected = place -> placeDetails(place.lat, place.lon, place.label);
            map.cameraIdle = position -> prefs.edit().putFloat("map-lat", (float) position.target.getLatitude())
                    .putFloat("map-lon", (float) position.target.getLongitude()).putFloat("map-zoom", (float) position.zoom).apply();
            // Markers fade when the node was not heard for 2 hours.
            map.online = node -> node.heard > 0 && System.currentTimeMillis() - node.heard < 2 * 3_600_000L;
        } else if (map.getParent() instanceof ViewGroup) ((ViewGroup) map.getParent()).removeView(map);
        if (started) map.resume();
        map.theme(!lightTheme, mapColor(Wire.Network.MESHTASTIC), mapColor(Wire.Network.MESHCORE), ACCENT);
        updateMap();
        loadOnlineNodes(false);
        FrameLayout surface = new FrameLayout(this);
        mapSurface = surface;
        surface.addView(map, new FrameLayout.LayoutParams(-1, -1));

        // Floating toolbar over the map: round accent buttons on a dark pill (as in the offline maps example).
        LinearLayout top = column();
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout tools = row();
        tools.setPadding(dp(6), dp(6), dp(6), dp(6));
        tools.setBackground(shape(lightTheme ? 0xf2ffffff : 0xeb101820, lightTheme ? 0xffdbe2ec : 0xff22303f, 30));
        tools.setElevation(dp(6));
        mapTool(tools, R.drawable.ic_navigation, 0xffe5484d, getString(R.string.map_show_all_nodes), () -> {
            if (!map.fit(mapVisibleNodes())) say(getString(R.string.map_waiting_positions));
        });
        mapTool(tools, R.drawable.ic_tune, ON_ACCENT, getString(R.string.map_filter_nodes), this::mapFilters);
        mapTool(tools, R.drawable.ic_layers, ON_ACCENT, getString(R.string.map_layers_title), this::mapLayers);
        mapTool(tools, R.drawable.ic_download, ON_ACCENT, getString(R.string.map_offline_areas), this::mapAreasScreen);
        mapTool(tools, R.drawable.ic_antenna, ON_ACCENT, getString(R.string.map_find_node), this::mapNodes);
        mapTool(tools, R.drawable.ic_gps, ON_ACCENT, getString(R.string.map_my_location), this::showMyLocation);
        top.addView(tools, new LinearLayout.LayoutParams(-2, -2));

        // Source of the nodes, as in MeshCore Open: the own radios, the internet maps, or both.
        LinearLayout sources = row();
        sources.setPadding(dp(4), dp(4), dp(4), dp(4));
        sources.setBackground(shape(lightTheme ? 0xf2ffffff : 0xeb101820, lightTheme ? 0xffdbe2ec : 0xff22303f, 22));
        sources.setElevation(dp(6));
        String mode = prefs.getString("map-source", "both");
        String[][] choices = {{"local", getString(R.string.map_source_local)}, {"online", getString(R.string.map_source_online)}, {"both", getString(R.string.map_source_both)}};
        for (String[] choice : choices) {
            boolean active = choice[0].equals(mode);
            TextView chip = label(choice[1], 13, active ? ON_ACCENT : TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), dp(7), dp(16), dp(7));
            chip.setBackground(active ? shape(ACCENT, ACCENT, 18) : ripple(shape(0, 0, 18)));
            chip.setContentDescription(getString(R.string.map_show_nodes_cd, choice[1]));
            chip.setOnClickListener(v -> {
                prefs.edit().putString("map-source", choice[0]).apply();
                loadOnlineNodes(false);
                drawPage();
            });
            sources.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        }
        LinearLayout.LayoutParams sourceSize = new LinearLayout.LayoutParams(-2, -2);
        sourceSize.setMargins(0, dp(8), 0, 0);
        top.addView(sources, sourceSize);
        FrameLayout.LayoutParams topSize = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        topSize.setMargins(dp(8), dp(10), dp(8), 0);
        surface.addView(top, topSize);

        routeCard = column();
        routeCard.setPadding(dp(14), dp(10), dp(8), dp(10));
        routeCard.setBackground(neonPanel(PANEL, 18));
        routeCard.setElevation(dp(8));
        FrameLayout.LayoutParams routeSize = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        routeSize.setMargins(dp(12), dp(128), dp(12), 0);
        surface.addView(routeCard, routeSize);
        renderRouteCard();

        mapZoom = column();
        mapZoom.setPadding(dp(5), dp(5), dp(5), dp(5));
        mapZoom.setBackground(shape(lightTheme ? 0xf2ffffff : 0xeb101820, lightTheme ? 0xffdbe2ec : 0xff22303f, 28));
        mapZoom.setElevation(dp(6));
        mapTool(mapZoom, R.drawable.ic_plus, ON_ACCENT, getString(R.string.map_zoom_in), () -> map.zoomBy(1));
        mapTool(mapZoom, R.drawable.ic_minus, ON_ACCENT, getString(R.string.map_zoom_out), () -> map.zoomBy(-1));
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.BOTTOM);
        position.setMargins(0, 0, dp(12), dp(40));
        surface.addView(mapZoom, position);

        mapStatus = label("", 12, DIM, false);
        mapLegend();
        mapStatus.setPadding(dp(12), dp(6), dp(12), dp(6));
        mapStatus.setBackground(shape(lightTheme ? 0xe6ffffff : 0xd9151f2e, lightTheme ? 0xe6ffffff : 0xd9151f2e, 16));
        FrameLayout.LayoutParams status = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.BOTTOM);
        status.setMargins(dp(10), 0, dp(90), dp(40));
        surface.addView(mapStatus, status);

        TextView credits = label(MeshMap.ATTRIBUTION, 9, lightTheme ? 0xff4b5563 : 0xffb8c4d2, false);
        credits.setPadding(dp(6), dp(1), dp(6), dp(1));
        credits.setBackground(shape(lightTheme ? 0xb3ffffff : 0xb3101418, lightTheme ? 0xb3ffffff : 0xb3101418, 6));
        FrameLayout.LayoutParams creditSize = new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.BOTTOM);
        creditSize.setMargins(0, 0, dp(4), dp(4));
        surface.addView(credits, creditSize);

        mapPanel = column();
        mapPanel.setPadding(dp(16), dp(14), dp(16), dp(12));
        mapPanel.setBackground(neonPanel(PANEL, 20));
        mapPanel.setElevation(dp(10));
        mapPanel.setClickable(true);
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        panel.setMargins(dp(10), 0, dp(10), dp(10));
        surface.addView(mapPanel, panel);
        renderNodePanel();
        addPickOverlay(surface);
        body.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private org.maplibre.android.camera.CameraPosition savedCamera() {
        if (!prefs.contains("map-zoom")) return null;
        return new org.maplibre.android.camera.CameraPosition.Builder()
                .target(new org.maplibre.android.geometry.LatLng(prefs.getFloat("map-lat", 0), prefs.getFloat("map-lon", 0)))
                .zoom(prefs.getFloat("map-zoom", 3)).build();
    }

    /** Meshtastic in green, MeshCore in light blue (#00e5ff), darker in the light theme for contrast. */
    private int mapColor(Wire.Network net) {
        if (net == Wire.Network.MESHTASTIC) return lightTheme ? 0xff16a34a : 0xff67ea94;
        return lightTheme ? 0xff00a3bf : 0xff00e5ff;
    }

    private void mapLegend() {
        if (mapStatus == null) return;
        String extra = map != null && map.remoteCount() > 0 ? "   ·  " + getString(R.string.map_online_count, map.remoteCount()) : "";
        android.text.SpannableString legend = new android.text.SpannableString("●  Meshtastic   ●  MeshCore" + extra);
        legend.setSpan(new android.text.style.ForegroundColorSpan(mapColor(Wire.Network.MESHTASTIC)), 0, 1, 0);
        int lastDot = legend.toString().lastIndexOf('●');
        legend.setSpan(new android.text.style.ForegroundColorSpan(mapColor(Wire.Network.MESHCORE)), lastDot, lastDot + 1, 0);
        mapStatus.setOnClickListener(null);
        mapStatus.setClickable(false);
        mapStatus.setTextColor(DIM);
        mapStatus.setText(legend);
    }

    /** Round button filled with the accent color, icon in the color given. */
    private void mapTool(LinearLayout parent, int icon, int ink, String description, Runnable click) {
        ImageButton button = iconAction(icon, description, ink, ACCENT, click);
        button.setPadding(dp(11), dp(11), dp(11), dp(11));
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(ACCENT);
        button.setBackground(ripple(fill));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        parent.addView(button, lp);
    }

    // ---- Nodes from the internet maps ----

    private boolean loadingOnline;

    private boolean onlineWanted() { return !prefs.getString("map-source", "both").equals("local"); }

    private boolean unmeteredNetwork() {
        android.net.ConnectivityManager connectivity = getSystemService(android.net.ConnectivityManager.class);
        return connectivity != null && !connectivity.isActiveNetworkMetered();
    }

    /**
     * Shows the cached lists at once, then refreshes them in the background: Meshtastic (meshmap.net, about 1 MB)
     * every 10 minutes; MeshCore (map.meshcore.dev, about 20 MB) every 6 hours and only on Wi-Fi unless forced.
     */
    private void loadOnlineNodes(boolean force) {
        if (map == null) return;
        if (!onlineWanted()) { map.setRemotes(null); mapLegend(); return; }
        if (loadingOnline) return;
        loadingOnline = true;
        File cache = getCacheDir();
        boolean wifi = unmeteredNetwork();
        tasks.execute(() -> {
            List<MeshMap.Remote> all = new ArrayList<>();
            String problem = null;
            for (Wire.Network net : Wire.Network.values()) {
                if (!prefs.getBoolean(net == Wire.Network.MESHTASTIC ? "map-web-mt" : "map-web-mc", true)) continue;
                List<MeshMap.Remote> list = OnlineNodes.cached(cache, net);
                long age = System.currentTimeMillis() - OnlineNodes.fetched(cache, net);
                boolean stale = net == Wire.Network.MESHTASTIC ? age > 10 * 60_000L : age > 6 * 3_600_000L;
                boolean allowed = net == Wire.Network.MESHTASTIC || wifi || force;
                if ((stale || force) && allowed) {
                    try { list = OnlineNodes.download(cache, net); }
                    catch (IOException | RuntimeException failed) { problem = getString(R.string.map_online_unavailable, net.title); }
                }
                all.addAll(list);
            }
            String message = problem;
            runOnUiThread(() -> {
                loadingOnline = false;
                if (map == null) return;
                if (onlineWanted()) map.setRemotes(all);
                if (page == 2) mapLegend();
                if (message != null && force) say(message);
            });
        });
    }

    private void showRemoteNode(MeshMap.Remote node) {
        LinearLayout fields = formFields();
        fields.addView(label(node.net.title + " · " + node.id, 14, DIM, false));
        if (!node.detail.isEmpty()) fields.addView(label(node.detail, 14, TEXT, false));
        fields.addView(label(getString(R.string.map_seen_source, relativeTime(node.seen), node.net == Wire.Network.MESHTASTIC
                ? "meshmap.net (MQTT)" : "map.meshcore.dev"), 13, DIM, false));
        fields.addView(label(getString(R.string.map_remote_note), 12, DIM, false));
        addLocationActions(fields, node.name, node.lat, node.lon);
        new FitDialog(this).setTitle(node.name).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    /**
     * Panel with the app palette and a thin glowing light-blue border (as suggested for the message menu and
     * the map cards): a soft outer halo, then the 1 dp neon line around the rounded fill.
     */
    private android.graphics.drawable.Drawable neonPanel(int fill, int radius) {
        int neon = lightTheme ? 0xff00b8d4 : 0xff00e5ff;
        GradientDrawable glowOuter = new GradientDrawable();
        glowOuter.setCornerRadius(dp(radius + 3));
        glowOuter.setStroke(dp(3), neon & 0x00ffffff | 0x1f000000);
        GradientDrawable glowInner = new GradientDrawable();
        glowInner.setCornerRadius(dp(radius + 1.5f));
        glowInner.setStroke(dp(2), neon & 0x00ffffff | 0x40000000);
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(dp(radius));
        face.setColor(fill);
        face.setStroke(Math.max(1, dp(1.2f)), neon);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{glowOuter, glowInner, face});
        layers.setLayerInset(1, dp(1.5f), dp(1.5f), dp(1.5f), dp(1.5f));
        layers.setLayerInset(2, dp(3), dp(3), dp(3), dp(3));
        return layers;
    }

    @Override public int[] dialogColors() {
        return new int[]{PANEL, RAISED, TEXT, DIM, ACCENT, ON_ACCENT, lightTheme ? 1 : 0};
    }

    /** Rounded panel with a plain thin (1 dp) accent border and no halo, for the share popup. */
    private android.graphics.drawable.Drawable thinPanel(int fill, int radius) {
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(dp(radius));
        face.setColor(fill);
        face.setStroke(Math.max(1, dp(1)), lightTheme ? 0x8000b8d4 : 0x9900e5ff);
        return face;
    }

    /** Nodes shown on the map after the filters chosen in the toolbar. */
    private List<Store.Node> mapVisibleNodes() {
        boolean meshtastic = prefs.getBoolean("map-mt", true), meshCore = prefs.getBoolean("map-mc", true);
        boolean online = prefs.getBoolean("map-online", false), saved = prefs.getBoolean("map-saved", false);
        boolean webOnly = prefs.getString("map-source", "both").equals("online");
        List<Store.Node> visible = new ArrayList<>();
        for (Store.Node node : nodes) {
            if (node.net == Wire.Network.MESHTASTIC ? !meshtastic : !meshCore) continue;
            if (webOnly && !isSelf(node.net, node.id)) continue;
            if (online && !isOnline(node) && !isSelf(node.net, node.id)) continue;
            if (saved && !node.saved && !isSelf(node.net, node.id)) continue;
            visible.add(node);
        }
        return visible;
    }

    private void updateMap() {
        if (map == null) return;
        List<Store.Node> visible = mapVisibleNodes();
        Set<String> selves = new java.util.HashSet<>();
        for (Wire.Network net : Wire.Network.values()) {
            Store.Node self = selfNode(net);
            if (self != null) selves.add(MeshMap.key(self));
        }
        map.setNodes(visible, selves);
        map.setLabels(prefs.getBoolean("map-labels", true));
        map.setLinks(prefs.getBoolean("map-links", true) ? mapLinks(visible) : Collections.emptyList());
        renderNodePanel();
    }

    private Store.Node selfNode(Wire.Network net) {
        for (Store.Node node : nodes) if (node.net == net && isSelf(net, node.id)) return node;
        return null;
    }

    private Store.Node node(Wire.Network net, String id) {
        for (Store.Node node : nodes) if (node.net == net && node.id.equals(id)) return node;
        return null;
    }

    /**
     * Dashed links: own radio to every node it hears directly (0 hops), and each MeshCore contact route
     * (out_path) the radio reported, segment by segment.
     */
    private List<MeshMap.Link> mapLinks(List<Store.Node> visible) {
        List<MeshMap.Link> links = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (Wire.Network net : Wire.Network.values()) {
            Store.Node self = selfNode(net);
            if (self == null || !self.hasPosition()) continue;
            for (Store.Node node : visible) {
                if (node.net != net || node == self || node.hops != 0 || !node.hasPosition()) continue;
                addLink(links, seen, self, node);
            }
            RadioSession radio = radio(net);
            if (radio == null || net != Wire.Network.MESHCORE) continue;
            for (Map.Entry<String, String> entry : new java.util.HashMap<>(radio.mcPaths).entrySet()) {
                Store.Node previous = self;
                for (String token : entry.getValue().split(",")) {
                    Store.Node hop = resolveHop(net, token);
                    if (hop == null) { previous = null; continue; }
                    if (previous != null) addLink(links, seen, previous, hop);
                    previous = hop;
                }
                Store.Node end = node(net, entry.getKey());
                if (previous != null && end != null) addLink(links, seen, previous, end);
            }
        }
        return links;
    }

    private static void addLink(List<MeshMap.Link> links, Set<String> seen, Store.Node a, Store.Node b) {
        if (a == null || b == null || a == b || !a.hasPosition() || !b.hasPosition()) return;
        String key = MeshMap.key(a).compareTo(MeshMap.key(b)) < 0 ? MeshMap.key(a) + "|" + MeshMap.key(b) : MeshMap.key(b) + "|" + MeshMap.key(a);
        if (seen.add(key)) links.add(new MeshMap.Link(a.lat, a.lon, b.lat, b.lon));
    }

    /** Node behind a path token (see Store.Chat.route); the most recently heard one when several match. */
    private Store.Node resolveHop(Wire.Network net, String token) {
        token = token.trim().toLowerCase(Locale.ROOT);
        if (token.isEmpty()) return null;
        boolean prefix = token.startsWith("p:"), suffix = token.startsWith("s:");
        String part = prefix || suffix ? token.substring(2) : token;
        Store.Node best = null;
        for (Store.Node node : nodes) {
            if (node.net != net) continue;
            String id = node.id.toLowerCase(Locale.ROOT);
            boolean match = prefix ? id.startsWith(part) || node.publicKey.startsWith(part) : suffix ? id.endsWith(part) : id.equals(part);
            if (!match) continue;
            if (best == null || node.hasPosition() && !best.hasPosition()
                    || node.hasPosition() == best.hasPosition() && node.heard > best.heard) best = node;
        }
        return best;
    }

    private void mapFilters() {
        String[] names = {getString(R.string.map_filter_meshtastic), getString(R.string.map_filter_meshcore), getString(R.string.map_filter_online), getString(R.string.map_filter_saved)};
        String[] keys = {"map-mt", "map-mc", "map-online", "map-saved"};
        boolean[] values = {prefs.getBoolean(keys[0], true), prefs.getBoolean(keys[1], true), prefs.getBoolean(keys[2], false), prefs.getBoolean(keys[3], false)};
        new FitDialog(this).setTitle(getString(R.string.map_filter_title)).setMultiChoiceItems(names, values, (d, i, checked) -> values[i] = checked)
                .setItemIcons(new int[]{R.drawable.ic_logo_meshtastic, R.drawable.ic_logo_meshcore, R.drawable.ic_wifi, R.drawable.ic_star},
                        new int[]{MESHTASTIC_GREEN, MESHCORE_BLUE, 0, 0})
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.map_apply), (d, i) -> {
                    SharedPreferences.Editor edit = prefs.edit();
                    for (int k = 0; k < keys.length; k++) edit.putBoolean(keys[k], values[k]);
                    edit.apply();
                    updateMap();
                }).show();
    }

    private void mapLayers() {
        Screen screen = screen(getString(R.string.map_layers_title));
        LinearLayout styles = section(screen, getString(R.string.map_style_section));
        String current = prefs.getString("map-style", "liberty");
        android.widget.RadioGroup group = new android.widget.RadioGroup(this);
        for (int i = 0; i < MeshMap.STYLES.length; i++) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(MeshMap.STYLES[i][1]);
            option.setTextColor(TEXT);
            option.setTextSize(15);
            option.setButtonTintList(ColorStateList.valueOf(ACCENT));
            option.setChecked(MeshMap.STYLES[i][0].equals(current));
            String id = MeshMap.STYLES[i][0];
            option.setOnCheckedChangeListener((button, checked) -> {
                if (!checked) return;
                prefs.edit().putString("map-style", id).apply();
                if (map != null) map.setStyle(id);
            });
            group.addView(option);
        }
        styles.addView(group);
        styles.addView(label(getString(R.string.map_style_note), 12, DIM, false));

        LinearLayout layers = section(screen, getString(R.string.map_layers_section));
        CheckBox links = check(getString(R.string.map_layer_links), prefs.getBoolean("map-links", true));
        CheckBox names = check(getString(R.string.map_layer_names), prefs.getBoolean("map-labels", true));
        layers.addView(links);
        layers.addView(names);
        links.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean("map-links", on).apply(); updateMap(); });
        names.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean("map-labels", on).apply(); updateMap(); });

        LinearLayout web = section(screen, getString(R.string.map_web_section));
        CheckBox mt = check(getString(R.string.map_web_meshtastic), prefs.getBoolean("map-web-mt", true));
        CheckBox mc = check(getString(R.string.map_web_meshcore), prefs.getBoolean("map-web-mc", true));
        web.addView(mt);
        web.addView(mc);
        mt.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean("map-web-mt", on).apply(); loadOnlineNodes(false); });
        mc.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean("map-web-mc", on).apply(); loadOnlineNodes(false); });
        long mtTime = OnlineNodes.fetched(getCacheDir(), Wire.Network.MESHTASTIC), mcTime = OnlineNodes.fetched(getCacheDir(), Wire.Network.MESHCORE);
        web.addView(label(getString(R.string.map_web_updated, mtTime == 0 ? getString(R.string.map_never) : relativeTime(mtTime),
                mcTime == 0 ? getString(R.string.map_never) : relativeTime(mcTime)), 12, DIM, false));
        addOption(web, action(getString(R.string.map_update_now), false, () -> {
            if (!unmeteredNetwork() && prefs.getBoolean("map-web-mc", true)) {
                new FitDialog(this).setTitle(getString(R.string.map_mobile_data_title))
                        .setMessage(getString(R.string.map_mobile_data_message))
                        .setPositiveButton(getString(R.string.map_download), (d, i) -> { loadOnlineNodes(true); say(getString(R.string.map_updating_online)); })
                        .setNegativeButton(getString(R.string.action_cancel), null).show();
                return;
            }
            loadOnlineNodes(true);
            say(getString(R.string.map_updating_online));
        }));

        LinearLayout cache = section(screen, getString(R.string.map_cache_section));
        cache.addView(label(getString(R.string.map_cache_note), 12, DIM, false));
        addOption(cache, action(getString(R.string.map_clear_cache), false, () -> MeshMap.clearCache(this,
                error -> runOnUiThread(() -> say(error == null ? getString(R.string.map_cache_cleared) : getString(R.string.map_clear_failed, error))))));
    }

    // ---- Offline areas ----

    private static final int AREA_EXPORT = 41, AREA_IMPORT = 42, IMAGE_PICK = 43, IMAGE_CAMERA = 44, UPSCALE_FILE = 45;
    private long exportAreaId = -1;
    private final Map<Long, String> areaProgress = new java.util.HashMap<>();

    private void mapAreasScreen() {
        Screen screen = screen(getString(R.string.map_offline_areas));
        LinearLayout add = section(screen, getString(R.string.map_new_area));
        add.addView(label(getString(R.string.map_new_area_note), 13, DIM, false));
        addOption(add, action(getString(R.string.map_download_visible), true, () -> { screen.dialog.dismiss(); newMapArea(); }));
        addOption(add, action(getString(R.string.map_import_area), false, () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), AREA_IMPORT)));
        LinearLayout saved = section(screen, getString(R.string.map_saved_areas));
        TextView loading = label(getString(R.string.map_loading), 13, DIM, false);
        saved.addView(loading);
        MapAreas.manager(this).listOfflineRegions(new org.maplibre.android.offline.OfflineManager.ListOfflineRegionsCallback() {
            @Override public void onList(org.maplibre.android.offline.OfflineRegion[] regions) {
                saved.removeView(loading);
                if (regions == null || regions.length == 0) {
                    saved.addView(label(getString(R.string.map_no_areas), 14, DIM, false));
                    return;
                }
                for (org.maplibre.android.offline.OfflineRegion region : regions) areaRow(screen, saved, new MapAreas.Area(region));
            }
            @Override public void onError(String error) { loading.setText(getString(R.string.map_list_failed, error)); }
        });
    }

    private void areaRow(Screen screen, LinearLayout parent, MapAreas.Area area) {
        LinearLayout card = column();
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(shape(RAISED, LINE, 14));
        card.addView(label(area.name, 16, TEXT, true));
        TextView detail = label((area.created > 0 ? shortDate(area.created) + " · " : "") + "zoom " + area.minZoom + "–" + area.maxZoom
                + " · " + styleTitle(area.style), 12, DIM, false);
        card.addView(detail);
        TextView state = label(areaProgress.containsKey(area.region.getId()) ? areaProgress.get(area.region.getId()) : getString(R.string.map_calculating_size), 13, DIM, false);
        card.addView(state);
        area.region.getStatus(new org.maplibre.android.offline.OfflineRegion.OfflineRegionStatusCallback() {
            @Override public void onStatus(org.maplibre.android.offline.OfflineRegionStatus status) {
                if (areaProgress.containsKey(area.region.getId()) && !status.isComplete()) return;
                state.setText(areaState(status));
            }
            @Override public void onError(String error) { state.setText(getString(R.string.map_status_unavailable)); }
        });
        LinearLayout actions = row();
        weight(actions, panelButton(getString(R.string.map_view), () -> {
            screen.dialog.dismiss();
            if (page != 2) openPage(2);
            if (area.bounds != null && map != null) map.fitBounds(area.bounds);
        }));
        weight(actions, panelButton(getString(R.string.map_rename), () -> renameArea(area, screen)));
        weight(actions, panelButton(getString(R.string.map_export), () -> {
            exportAreaId = area.region.getId();
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "MeshUnity-area-" + area.name.replaceAll("[^\\w-]+", "_") + ".db"), AREA_EXPORT);
        }));
        weight(actions, panelButton(getString(R.string.action_delete), () -> new FitDialog(this).setTitle(getString(R.string.map_area_delete_title, area.name))
                .setMessage(getString(R.string.map_area_delete_message))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.action_delete), (d, i) -> {
                    area.region.setDownloadState(org.maplibre.android.offline.OfflineRegion.STATE_INACTIVE);
                    area.region.delete(new org.maplibre.android.offline.OfflineRegion.OfflineRegionDeleteCallback() {
                        @Override public void onDelete() { say(getString(R.string.map_area_deleted)); screen.dialog.dismiss(); mapAreasScreen(); }
                        @Override public void onError(String error) { say(getString(R.string.map_delete_failed, error)); }
                    });
                }).show()));
        card.addView(actions);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(6));
        parent.addView(card, lp);
    }

    private String styleTitle(String url) {
        for (String[] style : MeshMap.STYLES) if (url.endsWith("/" + style[0])) return style[1].replaceFirst(" ·.*", "");
        return getString(R.string.map_custom_style);
    }

    private String areaState(org.maplibre.android.offline.OfflineRegionStatus status) {
        String size = String.format(Locale.getDefault(), "%.1f MB", status.getCompletedResourceSize() / 1048576.0);
        if (status.isComplete()) return getString(R.string.map_area_complete, size);
        long required = Math.max(1, status.getRequiredResourceCount());
        return getString(R.string.map_area_incomplete, (100 * status.getCompletedResourceCount() / required), size);
    }

    private void renameArea(MapAreas.Area area, Screen screen) {
        EditText name = field(getString(R.string.map_area_name), area.name);
        LinearLayout form = formFields();
        form.addView(name);
        form(getString(R.string.map_rename_area), form, getString(R.string.action_save), () -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) { say(getString(R.string.map_enter_name)); return; }
            area.region.updateMetadata(MapAreas.metadata(value, area.style, area.created > 0 ? area.created : System.currentTimeMillis()),
                    new org.maplibre.android.offline.OfflineRegion.OfflineRegionUpdateMetadataCallback() {
                        @Override public void onUpdate(byte[] metadata) { say(getString(R.string.map_area_renamed)); screen.dialog.dismiss(); mapAreasScreen(); }
                        @Override public void onError(String error) { say(getString(R.string.map_rename_failed, error)); }
                    });
        });
    }

    /** Download of the visible area: name, zoom range and an estimate first; refused above MapAreas.MAX_TILES. */
    private void newMapArea() {
        if (page != 2) openPage(2);
        org.maplibre.android.geometry.LatLngBounds bounds = map == null ? null : map.visibleBounds();
        if (bounds == null) { say(getString(R.string.map_wait_load)); return; }
        int from = Math.max(0, Math.min(MapAreas.MAX_ZOOM, (int) Math.floor(map.zoom()) - 2));
        LinearLayout form = formFields();
        EditText name = field(getString(R.string.map_area_name), getString(R.string.map_area_default_name, DateFormat.getDateInstance(DateFormat.SHORT).format(new Date())));
        form.addView(name);
        caption(form, getString(R.string.map_max_detail_zoom));
        String[] levels = new String[MapAreas.MAX_ZOOM - from + 1];
        for (int i = 0; i < levels.length; i++) levels[i] = String.valueOf(from + i)
                + " · " + getString(from + i >= 14 ? R.string.map_detail_streets_numbers : from + i >= 12 ? R.string.map_detail_streets : from + i >= 9 ? R.string.map_detail_cities : R.string.map_detail_regions);
        android.widget.Spinner top = spinner(getString(R.string.map_max_detail), levels, levels.length - 1);
        form.addView(top);
        TextView estimate = label("", 14, TEXT, true);
        form.addView(estimate);
        form.addView(label(getString(R.string.map_area_limit_note, styleTitle(map.styleUrl()), MapAreas.MAX_TILES), 12, DIM, false));
        Runnable recalc = () -> {
            int to = from + top.getSelectedItemPosition();
            long tiles = MapAreas.tiles(bounds, from, to);
            estimate.setText(getString(R.string.map_estimate, tiles,
                    MapAreas.estimateBytes(tiles) / 1048576.0));
            estimate.setTextColor(tiles > MapAreas.MAX_TILES ? RECORDING : TEXT);
        };
        top.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { recalc.run(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        recalc.run();
        form(getString(R.string.map_download_visible_title), form, getString(R.string.map_download), () -> {
            int to = from + top.getSelectedItemPosition();
            long tiles = MapAreas.tiles(bounds, from, to);
            if (tiles > MapAreas.MAX_TILES) { say(getString(R.string.map_area_too_big)); return; }
            String title = name.getText().toString().trim().isEmpty() ? getString(R.string.map_area_default) : name.getText().toString().trim();
            say(getString(R.string.map_downloading, title));
            MapAreas.download(this, title, map.styleUrl(), bounds, from, to, region -> areaProgress.put(region.getId(), getString(R.string.map_starting)),
                    new MapAreas.Progress() {
                        private long shown;
                        @Override public void update(org.maplibre.android.offline.OfflineRegionStatus status) {
                            runOnUiThread(() -> {
                                long required = Math.max(1, status.getRequiredResourceCount());
                                long percent = 100 * status.getCompletedResourceCount() / required;
                                if (status.isComplete()) {
                                    areaProgress.clear();
                                    say(getString(R.string.map_area_ready, title));
                                } else if (percent >= shown + 10) {
                                    shown = percent;
                                    mapMessage(getString(R.string.map_downloading_percent, title, percent));
                                }
                            });
                        }
                        @Override public void failed(String message) { runOnUiThread(() -> say(getString(R.string.map_download_failed, message))); }
                    });
        });
    }

    private void exportArea(Uri target) {
        long id = exportAreaId;
        exportAreaId = -1;
        if (id < 0 || target == null) return;
        say(getString(R.string.map_exporting));
        tasks.execute(() -> {
            File temp = new File(getCacheDir(), "area-out.db");
            try {
                MapAreas.export(this, id, temp);
                try (java.io.InputStream in = new java.io.FileInputStream(temp); OutputStream out = getContentResolver().openOutputStream(target)) {
                    if (out == null) throw new IOException(getString(R.string.map_destination_unavailable));
                    byte[] buffer = new byte[64 * 1024];
                    for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
                }
                runOnUiThread(() -> say(getString(R.string.map_area_exported, temp.length() / 1048576.0)));
            } catch (IOException | RuntimeException failed) {
                runOnUiThread(() -> say(getString(R.string.map_export_failed, failed.getMessage())));
            } finally {
                temp.delete();
            }
        });
    }

    private void importArea(Uri source) {
        say(getString(R.string.map_importing));
        tasks.execute(() -> {
            File temp = new File(getCacheDir(), "area-in-" + System.currentTimeMillis() + ".db");
            try (java.io.InputStream in = getContentResolver().openInputStream(source); OutputStream out = Files.newOutputStream(temp.toPath())) {
                if (in == null) throw new IOException(getString(R.string.map_file_unavailable));
                byte[] header = new byte[16];
                int read = in.read(header);
                if (read < 16 || !new String(header, 0, 15, StandardCharsets.US_ASCII).equals("SQLite format 3")) throw new IOException(getString(R.string.map_not_an_area));
                out.write(header, 0, read);
                byte[] buffer = new byte[64 * 1024];
                for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
            } catch (IOException | RuntimeException failed) {
                temp.delete();
                runOnUiThread(() -> say(getString(R.string.map_import_failed, failed.getMessage())));
                return;
            }
            runOnUiThread(() -> MapAreas.merge(this, temp,
                    regions -> say(regions.length == 1 ? getString(R.string.map_area_imported) : getResources().getQuantityString(R.plurals.map_areas_imported, regions.length, regions.length)),
                    error -> say(getString(R.string.map_import_failed, error))));
        });
    }

    private void showOnMap(Store.Node node) {
        if (page != 2) openPage(2);
        if (map == null) return;
        if (node.hasPosition()) map.center(node);
        showNodePanel(node);
    }

    private void showNodePanel(Store.Node node) {
        mapSelected = MeshMap.key(node);
        if (map != null) map.select(node);
        renderNodePanel();
    }

    private void hideNodePanel() {
        mapSelected = "";
        if (map != null) map.select(null);
        renderNodePanel();
    }

    /** Bottom card of the selected node with its latest telemetry, refreshed whenever new data arrives. */
    private void renderNodePanel() {
        if (mapPanel == null) return;
        Store.Node node = null;
        for (Store.Node item : nodes) if (MeshMap.key(item).equals(mapSelected)) node = item;
        boolean show = node != null && page == 2;
        mapPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (mapZoom != null) mapZoom.setVisibility(show ? View.GONE : View.VISIBLE);
        if (mapStatus != null) mapStatus.setVisibility(show ? View.GONE : View.VISIBLE);
        if (!show) return;
        String signature = mapSelected + node.label() + node.heard + node.battery + node.voltage + node.rssi + node.snr
                + node.hops + node.kind + node.lat + node.lon + isOnline(node) + (System.currentTimeMillis() / 30_000);
        if (signature.equals(mapPanelSignature)) return;
        mapPanelSignature = signature;
        mapPanel.removeAllViews();
        Store.Node current = node;
        int color = mapColor(node.net);
        boolean self = isSelf(node.net, node.id);

        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = label(node.kind == Store.KIND_ROUTER ? "📡" : node.kind == Store.KIND_TRACKER ? "🏷" : "📱", 20, TEXT, false);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(PANEL);
        ring.setStroke(dp(2.5f), color);
        badge.setBackground(ring);
        head.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout titles = column();
        titles.setPadding(dp(12), 0, dp(6), 0);
        TextView name = label(self ? getString(R.string.map_node_you, node.label()) : node.label(), 17, TEXT, true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(name);
        String kind = node.kind == Store.KIND_ROUTER ? getString(R.string.map_kind_router) : node.kind == Store.KIND_TRACKER ? getString(R.string.map_kind_tracker) : getString(R.string.map_kind_client);
        String seen = node.heard <= 0 ? getString(R.string.map_no_activity) : isOnline(node) ? getString(R.string.map_online_now) : getString(R.string.map_seen_lower, relativeTime(node.heard));
        TextView sub = label(node.net.title + " · " + kind + " · " + seen, 12, DIM, false);
        sub.setMaxLines(2);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(iconAction(R.drawable.ic_cancel, getString(R.string.action_close), DIM, PANEL, this::hideNodePanel), new LinearLayout.LayoutParams(dp(40), dp(40)));
        mapPanel.addView(head);

        LinearLayout stats = row();
        stats.setPadding(0, dp(12), 0, dp(4));
        int estimate = node.battery == null || ownAppCalc(node) ? estimatedCharge(node) : -1;
        String battery = node.battery != null && node.battery > 100 ? getString(R.string.map_battery_external)
                : estimate >= 0 ? "≈" + estimate + " %" : node.battery != null ? node.battery + " %" : "—";
        String volts = node.voltage == null ? getString(R.string.map_no_voltage) : String.format(Locale.getDefault(), "%.2f V", node.voltage);
        mapStat(stats, getString(R.string.map_stat_battery), battery, volts);
        String rssi = signalKnown(node.rssi) ? node.rssi + " dBm" : "—";
        String snr = node.snr != null ? String.format(Locale.getDefault(), "SNR %.1f dB", node.snr) : "SNR —";
        mapStat(stats, getString(R.string.map_stat_last_packet), rssi, snr);
        String hops = self ? getString(R.string.map_this_radio) : node.hops == 0 ? getString(R.string.map_direct) : node.hops > 0 ? getResources().getQuantityString(R.plurals.map_hops, node.hops, node.hops) : "—";
        mapStat(stats, getString(R.string.map_stat_distance), hops, node.hasPosition() ? positionAge(node) : getString(R.string.map_no_position));
        mapPanel.addView(stats);

        LinearLayout actions = row();
        actions.setPadding(0, dp(6), 0, 0);
        if (!self) weight(actions, panelButton(getString(R.string.map_chat), () -> {
            network = current.net;
            choose(current.id, 0);
        }));
        if (!self) weight(actions, panelButton(getString(R.string.map_telemetry), () -> requestNodeTelemetry(current)));
        if (!self) weight(actions, panelButton(getString(R.string.map_route), () -> nodeRoute(current)));
        weight(actions, panelButton(getString(R.string.map_more), () -> nodeMore(current)));
        mapPanel.addView(actions);
    }

    private void mapStat(LinearLayout parent, String title, String value, String detail) {
        LinearLayout cell = column();
        cell.setPadding(dp(10), dp(8), dp(8), dp(8));
        cell.setBackground(shape(RAISED, RAISED, 12));
        cell.addView(label(title, 11, DIM, false));
        TextView big = label(value, 15, TEXT, true);
        big.setMaxLines(1);
        cell.addView(big);
        TextView small = label(detail, 11, DIM, false);
        small.setMaxLines(1);
        cell.addView(small);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(3), 0, dp(3), 0);
        parent.addView(cell, lp);
    }

    private Button panelButton(String text, Runnable click) {
        Button button = action(text, false, click);
        button.setTextSize(13);
        button.setAllCaps(false);
        // Four buttons share the row: one line always; less side padding, and the text shrinks (down to 10 sp)
        // only where "Conversar" or "Telemetria" would otherwise break in two.
        button.setPadding(dp(4), dp(5), dp(4), dp(5));
        button.setMaxLines(1);
        button.setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        return button;
    }

    private String positionAge(Store.Node node) {
        return node.positionTime > 0 ? getString(R.string.map_position_age, relativeTime(node.positionTime)) : getString(R.string.map_position_no_time);
    }

    private String relativeTime(long time) {
        long minutes = Math.max(0, (System.currentTimeMillis() - time) / 60_000);
        if (minutes < 1) return getString(R.string.map_time_now);
        if (minutes < 60) return getString(R.string.map_time_minutes, minutes);
        if (minutes < 48 * 60) return getString(R.string.map_time_hours, minutes / 60);
        return getResources().getQuantityString(R.plurals.map_time_days, (int) (minutes / 1440), minutes / 1440);
    }

    /** "dados de telemetria de nós on-line": asks the node over the mesh for fresh battery data. */
    private void requestNodeTelemetry(Store.Node node) {
        if (mesh == null) return;
        try {
            mesh.requestTelemetry(node.net, node.id, ok -> runOnUiThread(() -> say(ok
                    ? getString(R.string.map_telemetry_requested, node.label())
                    : node.net == Wire.Network.MESHCORE && mesh.store.publicKey(node.net, node.id).length() != 64
                    ? getString(R.string.map_telemetry_no_key) : getString(R.string.map_telemetry_failed))));
        } catch (IllegalStateException e) { say(e.getMessage()); }
    }

    /** Route from the own radio to a node: Meshtastic traceroute, MeshCore out_path from the contact list. */
    private void nodeRoute(Store.Node node) {
        if (mesh == null) return;
        Store.Node self = selfNode(node.net);
        if (node.net == Wire.Network.MESHCORE) {
            RadioSession radio = radio(node.net);
            String path = radio == null ? null : radio.mcPaths.get(node.id);
            if (path == null) {
                say(node.hops == 0 ? getString(R.string.map_heard_directly) : getString(R.string.map_no_known_route));
                if (node.hops != 0) return;
                path = "";
            }
            List<String> tokens = path.isEmpty() ? new ArrayList<>() : new ArrayList<>(java.util.Arrays.asList(path.split(",")));
            showRoute(getString(R.string.map_route_to, node.label()), node.net, self, tokens, node, tokens.size(), true);
            return;
        }
        say(getString(R.string.map_tracing_route, node.label()));
        try {
            mesh.traceRoute(node.net, node.id, null, route -> runOnUiThread(() -> {
                if (route == null) { say(getString(R.string.map_traceroute_no_answer_from, node.label())); return; }
                // route = relays from the node back to this radio
                showRoute(getString(R.string.map_route_from, node.label()), node.net, node, route, self, route.size(), false);
            }));
        } catch (IllegalStateException e) { say(e.getMessage()); }
    }

    private void nodeMore(Store.Node node) {
        LinearLayout fields = formFields();
        fields.addView(label(node.net.title + " · " + node.id, 14, DIM, false));
        if (!node.model.isEmpty()) fields.addView(label(getString(R.string.map_device, node.model), 13, DIM, false));
        if (!node.hasPosition()) {
            fields.addView(label(getString(R.string.map_node_no_position), 14, DIM, false));
        } else {
            fields.addView(label(node.positionTime > 0 ? getString(R.string.map_position_recorded, shortDate(node.positionTime))
                    : getString(R.string.map_position_time_unavailable), 13, DIM, false));
            addLocationActions(fields, node.label(), node.lat, node.lon);
            addOption(fields, action(getString(R.string.map_export_cot), false, () -> {
                cotNode = node;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/xml").putExtra(Intent.EXTRA_TITLE, "MeshUnity-" + node.id + ".cot"), COT_FILE);
            }));
            addOption(fields, action(getString(R.string.map_send_cot_lan), false, () -> multicast(node)));
        }
        if (!isSelf(node.net, node.id)) addOption(fields, action(getString(R.string.map_contact_details), false, () -> contactDetails(node.net, node.id)));
        AlertDialog[] shown = {null};
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(22), dp(16), dp(10), dp(4));
        TextView title = label(node.label(), 19, TEXT, true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (!isSelf(node.net, node.id)) {
            ImageButton talk = iconAction(R.drawable.ic_tab_chat, getString(R.string.map_chat_with, node.label()), ACCENT, PANEL, () -> {
                if (shown[0] != null) shown[0].dismiss();
                startConversation(node.net, node.id);
            });
            talk.setTooltipText(getString(R.string.map_chat_with, node.label()));
            heading.addView(talk, new LinearLayout.LayoutParams(dp(44), dp(44)));
        }
        shown[0] = new FitDialog(this).setCustomTitle(heading).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    /** Node that wrote a message: an id, or (MeshCore channels) the name before ": ". */
    private Store.Node authorNode(Wire.Network net, String author) {
        Store.Node byId = node(net, author);
        if (byId != null) return byId;
        for (Store.Node node : nodes) if (node.net == net && (author.equals(node.name) || author.equals(node.label()))) return node;
        return null;
    }

    /**
     * "Ver percurso": draws where a message went. Incoming: author → relays → this radio. Outgoing direct:
     * this radio → known route → contact. The header shows hops and what each hop costs on air.
     */
    private void showMessagePath(Store.Chat chat) {
        boolean group = BROADCAST.equals(chat.peer);
        Store.Node self = selfNode(chat.net);
        List<String> tokens = new ArrayList<>();
        boolean contactRoute = false;
        if (!chat.route.isEmpty()) tokens.addAll(java.util.Arrays.asList(chat.route.split(",")));
        RadioSession radio = radio(chat.net);
        if (tokens.isEmpty() && !group && chat.net == Wire.Network.MESHCORE && radio != null) {
            String path = radio.mcPaths.get(chat.outgoing ? chat.peer : chat.author);
            if (path != null && !path.isEmpty()) {
                tokens.addAll(java.util.Arrays.asList(path.split(",")));
                if (!chat.outgoing) Collections.reverse(tokens);
                contactRoute = true;
            }
        }
        Store.Node origin = chat.outgoing ? self : authorNode(chat.net, chat.author);
        Store.Node destination = chat.outgoing ? (group ? null : node(chat.net, chat.peer)) : self;
        int hops = chat.hops >= 0 ? chat.hops : tokens.size();
        String title = chat.outgoing ? (group ? getString(R.string.map_sent_to_group) : getString(R.string.map_sent_to, nodeName(chat.net, chat.peer)))
                : getString(R.string.map_message_from, chat.net == Wire.Network.MESHCORE && group ? chat.author : nodeName(chat.net, chat.author));
        if (contactRoute) title = getString(R.string.map_title_contact_route, title);
        showRoute(title, chat.net, origin, tokens, destination, hops, false);
    }

    // ---- Message path sheet: map from sender to recipient with the relays as stops, and the sending details ----

    /** One stop of a message path: the node when it is known, its name, and the SNR it was heard with. */
    private static final class Stop {
        final Store.Node node;
        final String name;
        final Float snr;
        Stop(Store.Node node, String name, Float snr) { this.node = node; this.name = name; this.snr = snr; }
        boolean placed() { return node != null && node.hasPosition() && !(node.lat == 0 && node.lon == 0); }
    }

    private Stop stop(Wire.Network net, Store.Node known, String token, String fallback, Float snr) {
        Store.Node node = known != null ? known : token == null ? null : resolveHop(net, token);
        String name = node != null ? node.label() : token != null ? getString(R.string.map_unknown_node, token.substring(token.indexOf(':') + 1)) : fallback;
        return new Stop(node, name, snr);
    }

    private static Float at(List<Float> values, int index) { return values != null && index < values.size() ? values.get(index) : null; }

    /**
     * Stops of a message, from where it left to where it arrived. Sent: this radio → relays → recipient ("Ida"),
     * or the way back of the traceroute ("Volta"). Received: author → relays → this radio.
     */
    private List<Stop> pathStops(Store.Chat chat, RadioSession.Trace trace, boolean back) {
        boolean group = BROADCAST.equals(chat.peer);
        Store.Node self = selfNode(chat.net);
        String selfName = self != null ? getString(R.string.map_self_name, self.label()) : getString(R.string.map_your_radio);
        List<Stop> stops = new ArrayList<>();
        if (!chat.outgoing) {
            Store.Node author = authorNode(chat.net, chat.author);
            stops.add(stop(chat.net, author, null, chat.author, null));
            List<String> tokens = new ArrayList<>();
            if (!chat.route.isEmpty()) tokens.addAll(java.util.Arrays.asList(chat.route.split(",")));
            RadioSession radio = radio(chat.net);
            if (tokens.isEmpty() && !group && chat.net == Wire.Network.MESHCORE && radio != null) {
                String path = radio.mcPaths.get(chat.author);
                if (path != null && !path.isEmpty()) { tokens.addAll(java.util.Arrays.asList(path.split(","))); Collections.reverse(tokens); }
            }
            for (String token : tokens) if (!token.trim().isEmpty()) stops.add(stop(chat.net, null, token.trim(), null, null));
            stops.add(new Stop(self, selfName, chat.snr));
            return stops;
        }
        Store.Node peer = group ? null : node(chat.net, chat.peer);
        String peerName = group ? getString(R.string.map_group_name, channelName(chat.net, chat.channel)) : nodeName(chat.net, chat.peer);
        List<String> relays = new ArrayList<>();
        List<Float> snr = null;
        if (trace != null) {
            relays.addAll(back ? trace.back : trace.towards);
            snr = back ? trace.snrBack : trace.snrTowards;
        } else if (!back) {
            RadioSession radio = radio(chat.net);
            String path = chat.net == Wire.Network.MESHCORE && radio != null && !group ? radio.mcPaths.get(chat.peer) : null;
            if (path != null && !path.isEmpty()) relays.addAll(java.util.Arrays.asList(path.split(",")));
            // Ids without a prefix came from an earlier traceroute of this message (the way there).
            else if (!chat.route.isEmpty() && !chat.route.contains(":")) relays.addAll(java.util.Arrays.asList(chat.route.split(",")));
        }
        Stop from = back ? new Stop(peer, peerName, null) : new Stop(self, selfName, null);
        stops.add(from);
        for (int i = 0; i < relays.size(); i++) stops.add(stop(chat.net, null, relays.get(i).trim(), null, at(snr, i)));
        stops.add(back ? new Stop(self, selfName, at(snr, relays.size())) : new Stop(peer, peerName, at(snr, relays.size())));
        return stops;
    }

    /** Great-circle distance in km. */
    private static double km(Store.Node a, Store.Node b) { return km(a.lat, a.lon, b.lat, b.lon); }

    private static double km(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double h = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
    }

    private static String kmText(double km) {
        return km < 1 ? Math.round(km * 1000) + " m" : String.format(Locale.getDefault(), km < 10 ? "%.1f km" : "%.0f km", km);
    }

    /** Bottom sheet opened from the footer of a received or confirmed message. */
    private void messagePathSheet(Store.Chat chat) { messagePathSheet(chat, false); }

    private void messagePathSheet(Store.Chat chat, boolean back) {
        boolean group = BROADCAST.equals(chat.peer);
        RadioSession.Trace trace = mesh == null ? null : mesh.messageTraces.get(chat.id);
        List<Stop> stops = pathStops(chat, trace, back);

        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout sheet = column();
        sheet.setPadding(dp(18), dp(10), dp(18), dp(18));
        ScrollView scroller = scroll(sheet);
        scroller.setBackground(shape(PANEL, LINE, 22));
        dialog.setContentView(scroller);
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(-1, Math.round(getResources().getDisplayMetrics().heightPixels * 0.86f));
            window.setWindowAnimations(android.R.style.Animation_InputMethod);
        }

        View handle = new View(this);
        handle.setBackground(shape(LINE, LINE, 3));
        LinearLayout.LayoutParams handleSize = new LinearLayout.LayoutParams(dp(40), dp(4));
        handleSize.gravity = Gravity.CENTER_HORIZONTAL;
        handleSize.bottomMargin = dp(10);
        sheet.addView(handle, handleSize);

        int hops = Math.max(0, stops.size() - 2);
        int counted = chat.hops >= 0 && (trace == null || chat.net == Wire.Network.MESHCORE) && !chat.outgoing ? chat.hops : hops;
        String subtitle = (counted == 0 ? getString(R.string.map_direct_path) : getResources().getQuantityString(R.plurals.map_hops, counted, counted))
                + (chat.outgoing && chat.acked > 0 ? " · " + getString(R.string.map_delivered_in, Math.max(1, Math.round((chat.acked - chat.time) / 1000.0))) : "");
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = column();
        titles.addView(label(chat.outgoing ? getString(R.string.map_path_message) : getString(R.string.map_path_received), 18, TEXT, true));
        titles.addView(label(subtitle, 13, DIM, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        if (chat.outgoing && trace != null) {
            for (int i = 0; i < 2; i++) {
                boolean way = i == 1, chosen = way == back;
                TextView chip = label(way ? getString(R.string.map_way_back) : getString(R.string.map_way_there), 13, chosen ? ON_ACCENT : DIM, chosen);
                chip.setPadding(dp(12), dp(5), dp(12), dp(5));
                chip.setBackground(shape(chosen ? ACCENT : RAISED, chosen ? ACCENT : LINE, 14));
                chip.setOnClickListener(v -> { if (way != back) { dialog.dismiss(); messagePathSheet(chat, way); } });
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
                gap.leftMargin = dp(6);
                head.addView(chip, gap);
            }
        }
        sheet.addView(head);

        // The map: dashed path with arrows, origin green, relays numbered, destination blue. Tap a stop for its details.
        List<MeshMap.RoutePoint> points = new ArrayList<>();
        for (Stop s : stops) points.add(s.placed() ? new MeshMap.RoutePoint(s.node.lat, s.node.lon, s.name) : new MeshMap.RoutePoint(Double.NaN, Double.NaN, s.name));
        int placed = 0;
        for (Stop s : stops) if (s.placed()) placed++;
        MeshMap[] pathMap = {null};
        if (placed > 0) {
            FrameLayout box = new FrameLayout(this) {
                @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return false;
                }
            };
            pathMap[0] = new MeshMap(this, prefs.getString("map-style", "liberty"), null);
            pathMap[0].usePathLook();
            pathMap[0].theme(!lightTheme, mapColor(Wire.Network.MESHTASTIC), mapColor(Wire.Network.MESHCORE), ACCENT);
            pathMap[0].routeStopSelected = index -> { if (index >= 0 && index < stops.size()) stopDetails(chat.net, stops.get(index)); };
            box.addView(pathMap[0], new FrameLayout.LayoutParams(-1, -1));
            box.setClipToOutline(true);
            box.setBackground(shape(RAISED, LINE, 14));
            LinearLayout.LayoutParams mapSize = new LinearLayout.LayoutParams(-1, dp(250));
            mapSize.setMargins(0, dp(12), 0, dp(8));
            sheet.addView(box, mapSize);
            pathMap[0].start();
            pathMap[0].resume();
            pathMap[0].setRoute(points);
        } else {
            TextView none = label(getString(R.string.map_path_no_map), 13, DIM, false);
            none.setPadding(0, dp(12), 0, dp(8));
            sheet.addView(none);
        }
        dialog.setOnDismissListener(d -> { if (pathMap[0] != null) pathMap[0].destroy(); });

        // Stops: tap one to see its coordinates, copy or share them.
        for (int i = 0; i < stops.size(); i++) {
            Stop s = stops.get(i);
            boolean first = i == 0, last = i == stops.size() - 1;
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(7), 0, dp(7));
            line.setBackground(ripple(shape(PANEL, PANEL, 8)));
            TextView dot = label(first ? "●" : last ? "✉" : String.valueOf(i), 12, first || last ? 0xffffffff : TEXT, true);
            dot.setGravity(Gravity.CENTER);
            dot.setBackground(shape(first ? 0xff1f9a52 : last ? 0xff2563eb : PANEL, first ? 0xff1f9a52 : last ? 0xff2563eb : DIM, 12));
            line.addView(dot, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView name = label(s.name, 14, TEXT, false);
            name.setPadding(dp(10), 0, dp(8), 0);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            List<String> facts = new ArrayList<>();
            if (s.snr != null) facts.add(String.format(Locale.getDefault(), "SNR %.2f", s.snr).replaceAll("[.,]?0+$", ""));
            if (i > 0 && s.placed() && stops.get(i - 1).placed()) facts.add(kmText(km(stops.get(i - 1).node, s.node)));
            if (first && chat.outgoing && !back) facts.add(getString(R.string.map_departure, DateFormat.getTimeInstance(DateFormat.MEDIUM).format(new Date(chat.time))));
            if (!s.placed()) facts.add(getString(R.string.map_no_position));
            TextView factLine = label(String.join(" · ", facts), 12, DIM, false);
            factLine.setSingleLine(true);
            line.addView(factLine);
            line.setContentDescription(getString(R.string.map_stop_cd, s.name, String.join(", ", facts)));
            line.setOnClickListener(v -> stopDetails(chat.net, s));
            sheet.addView(line);
        }

        // Sending details.
        LinearLayout details = column();
        details.setPadding(0, dp(10), 0, 0);
        // Day and month only, as in "06/12 17:56:02": the year adds width and nothing to a message path.
        DateFormat full = localDate("dd/MM HH:mm:ss", "ddMMHHmmss");
        double total = 0;
        boolean measured = false;
        for (int i = 1; i < stops.size(); i++) if (stops.get(i).placed() && stops.get(i - 1).placed()) { total += km(stops.get(i - 1).node, stops.get(i).node); measured = true; }
        String signal = signalKnown(chat.rssi) ? chat.rssi + " dBm" + (chat.snr != null ? String.format(Locale.getDefault(), " · SNR %.1f", chat.snr) : "")
                : chat.snr != null ? String.format(Locale.getDefault(), "SNR %.1f", chat.snr) : getString(R.string.map_not_informed);
        if (chat.outgoing) {
            int[] tries = mesh == null ? null : mesh.store.tries(chat.id);
            detailRow(details, getString(R.string.map_sent), full.format(new Date(chat.time)) + (tries != null && tries[0] > 0 ? " · " + getString(R.string.map_attempt_of, tries[0], tries[1]) : ""));
            if (chat.acked > 0) detailRow(details, getString(R.string.map_confirmed), DateFormat.getTimeInstance(DateFormat.MEDIUM).format(new Date(chat.acked))
                    + " · " + Math.max(1, Math.round((chat.acked - chat.time) / 1000.0)) + " s");
            detailRow(details, getString(R.string.map_ack_heard), signal);
            String hopText = trace != null ? getString(R.string.map_hops_there_back, trace.towards.size(), trace.back.size())
                    : chat.hops >= 0 ? (chat.hops == 0 ? getString(R.string.map_direct_lower) : getString(R.string.map_hops_on_ack, chat.hops)) : getString(R.string.map_not_informed_plural);
            detailRow(details, getString(R.string.map_hops_title), hopText);
        } else {
            detailRow(details, getString(R.string.map_received), full.format(new Date(chat.time)));
            detailRow(details, getString(R.string.map_signal), signal);
            detailRow(details, getString(R.string.map_hops_title), chat.hops == 0 ? getString(R.string.map_direct_lower) : chat.hops > 0 ? String.valueOf(chat.hops) : getString(R.string.map_not_informed_plural));
        }
        detailRow(details, getString(R.string.map_network), chat.net.title + (group ? " · " + channelName(chat.net, chat.channel) : ""));
        if (measured) detailRow(details, getString(R.string.map_total_distance), "≈ " + kmText(total));
        sheet.addView(details);

        List<String> notes = new ArrayList<>();
        int unknown = 0;
        for (Stop s : stops) if (!s.placed()) unknown++;
        if (unknown > 0) notes.add(unknown == 1 ? getString(R.string.map_unplaced_one)
                : getResources().getQuantityString(R.plurals.map_unplaced_points, unknown, unknown));
        if (chat.outgoing && trace == null && hops == 0 && chat.hops > 0)
            notes.add(getString(R.string.map_ack_no_relays));
        if (!chat.outgoing && chat.hops > 0 && stops.size() == 2) notes.add(getString(R.string.map_no_relays_period));
        if (!notes.isEmpty()) {
            TextView note = label(String.join("\n", notes), 12, DIM, false);
            note.setPadding(dp(10), dp(8), dp(10), dp(8));
            note.setBackground(shape(RAISED, RAISED, 10));
            LinearLayout.LayoutParams noteGap = new LinearLayout.LayoutParams(-1, -2);
            noteGap.topMargin = dp(10);
            sheet.addView(note, noteGap);
        }

        boolean traceable = chat.outgoing && !group && chat.net == Wire.Network.MESHTASTIC;
        if (traceable) addOption(sheet, action(trace == null ? getString(R.string.map_discover_path) : getString(R.string.map_discover_again), trace == null, () -> {
            if (mesh == null) return;
            say(getString(R.string.map_traceroute_sent, nodeName(chat.net, chat.peer)));
            try {
                mesh.traceMessage(chat.net, chat.peer, chat.id, found -> runOnUiThread(() -> {
                    if (found == null) { say(getString(R.string.map_traceroute_no_answer)); return; }
                    if (dialog.isShowing()) dialog.dismiss();
                    Store.Chat fresh = mesh.store.chat(chat.id);
                    messagePathSheet(fresh != null ? fresh : chat, false);
                }));
            } catch (IllegalStateException e) { say(e.getMessage()); }
        }));
        addOption(sheet, action(getString(R.string.map_open_on_map), false, () -> { dialog.dismiss(); showMessagePath(chat); }));
        dialog.show();
    }

    private void detailRow(LinearLayout parent, String name, String value) {
        LinearLayout line = row();
        line.setPadding(0, dp(7), 0, dp(7));
        // Always one line on any phone: the name keeps its width, the value takes the rest and shrinks its text to fit.
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(name, 13, DIM, false);
        title.setSingleLine(true);
        line.addView(title, new LinearLayout.LayoutParams(-2, -2));
        TextView text = label(value, 13, TEXT, false);
        text.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        text.setMaxLines(1);
        text.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        LinearLayout.LayoutParams valueSize = new LinearLayout.LayoutParams(0, dp(22), 1);
        valueSize.setMarginStart(dp(12));
        line.addView(text, valueSize);
        parent.addView(line);
        View rule = new View(this);
        rule.setBackgroundColor(LINE);
        parent.addView(rule, new LinearLayout.LayoutParams(-1, 1));
    }

    /** Degrees, minutes and seconds: 23°33'01.8"S 46°37'59.9"W. */
    private String dms(double lat, double lon) {
        return dmsPart(lat, lat >= 0 ? "N" : "S") + " " + dmsPart(lon, lon >= 0 ? getString(R.string.map_dir_east) : getString(R.string.map_dir_west));
    }

    private static String dmsPart(double value, String side) {
        double a = Math.abs(value);
        int d = (int) a;
        double m = (a - d) * 60;
        int mi = (int) m;
        double s = (m - mi) * 60;
        return String.format(Locale.getDefault(), "%d°%02d'%04.1f\"%s", d, mi, s, side);
    }

    /** A stop of the path: its coordinates (when known), copy, open in a maps app, the Mesh Unity map, a chat, or share. */
    private void stopDetails(Wire.Network net, Stop s) {
        LinearLayout body = column();
        body.setPadding(dp(22), dp(8), dp(22), dp(4));
        Store.Node node = s.node;
        if (node != null) body.addView(label(net.title + " · !" + node.id, 13, DIM, false));
        AlertDialog[] shown = {null};
        if (!s.placed()) {
            body.addView(label(getString(R.string.map_stop_no_position), 14, TEXT, false));
        } else {
            String coords = String.format(Locale.ROOT, "%.5f, %.5f", node.lat, node.lon);
            TextView decimal = label(coords, 18, TEXT, true);
            decimal.setTextIsSelectable(true);
            decimal.setPadding(0, dp(8), 0, 0);
            body.addView(decimal);
            body.addView(label(dms(node.lat, node.lon), 13, DIM, false));
            if (node.positionTime > 0) body.addView(label(getString(R.string.map_position_of, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(new Date(node.positionTime))), 12, DIM, false));
            String link = mapsLink(node.lat, node.lon);
            addOption(body, action(getString(R.string.map_copy_coordinates), true, () -> {
                android.content.ClipboardManager clip = getSystemService(android.content.ClipboardManager.class);
                if (clip != null) clip.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.map_coordinates), coords));
                say(getString(R.string.map_coordinates_copied));
            }));
            addOption(body, action(getString(R.string.map_open_in_maps), false, () -> openInMaps(s.name, node.lat, node.lon)));
            addOption(body, action(getString(R.string.map_view_on_mesh_map), false, () -> {
                if (shown[0] != null) shown[0].dismiss();
                showOnMap(node);
            }));
            addOption(body, action(getString(R.string.map_send_in_conversation), false, () -> {
                if (shown[0] != null) shown[0].dismiss();
                // The location format (pin + geo:), so the conversation shows it as a location card.
                sendToConversation(net, RadioPackets.locationText(s.name, node.lat, node.lon));
            }));
            addOption(body, action(getString(R.string.map_share_ellipsis), false, () -> shareLocationOut(s.name, node.lat, node.lon)));
        }
        shown[0] = new FitDialog(this).setTitle(s.name).setView(scroll(body)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    /** Puts a text in the composer of a conversation the user picks in the share popup, ready to send. */
    private void sendToConversation(Wire.Network net, String text) {
        pickTarget(getString(R.string.map_send_to), net, false, target -> {
            network = target.net;
            choose(target.peer, target.channel);
            if (composer != null) {
                composer.setText(text);
                composer.setSelection(composer.length());
            }
        });
    }
    private void showRoute(String title, Wire.Network net, Store.Node origin, List<String> tokens, Store.Node destination,
                           int hops, boolean fromSelf) {
        List<MeshMap.RoutePoint> points = new ArrayList<>();
        points.add(routePoint(origin, getString(R.string.map_origin, origin == null ? getString(R.string.map_unknown_fem) : origin.label())));
        int unknown = 0, hashBytes = 0;
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i).trim();
            if (token.isEmpty()) continue;
            if (token.startsWith("p:")) hashBytes = Math.max(hashBytes, (token.length() - 2) / 2);
            Store.Node hop = resolveHop(net, token);
            if (hop == null) unknown++;
            String name = hop == null ? getString(R.string.map_unknown_node, token.substring(token.indexOf(':') + 1)) : hop.label();
            points.add(routePoint(hop, getString(R.string.map_hop_n, (i + 1), name)));
        }
        if (destination != null) points.add(routePoint(destination, getString(R.string.map_destination, destination.label())));
        activeRoute = points;
        routeTitle = title;
        String count = hops == 0 ? getString(R.string.map_direct_zero_hops) : hops > 0 ? getResources().getQuantityString(R.plurals.map_hops, hops, hops) : getString(R.string.map_hops_unknown);
        String cost = net == Wire.Network.MESHCORE ? getResources().getQuantityString(R.plurals.map_bytes_per_hop, Math.max(1, hashBytes), Math.max(1, hashBytes))
                : getString(R.string.map_fixed_header);
        List<String> notes = new ArrayList<>();
        if (origin == null || !origin.hasPosition()) notes.add(getString(R.string.map_origin_no_position));
        if (destination != null && !destination.hasPosition()) notes.add(getString(R.string.map_destination_no_position));
        if (unknown > 0) notes.add(getResources().getQuantityString(R.plurals.map_unknown_relays, unknown, unknown));
        if (hops > 0 && tokens.isEmpty()) notes.add(getString(R.string.map_no_relays));
        routeDetail = count + " • " + cost;
        routeWarnings = String.join("\n", notes);
        if (page != 2) openPage(2);
        if (map != null) map.setRoute(points);
        renderRouteCard();
    }

    private MeshMap.RoutePoint routePoint(Store.Node node, String label) {
        return node == null ? new MeshMap.RoutePoint(Double.NaN, Double.NaN, label) : new MeshMap.RoutePoint(node.lat, node.lon, label);
    }

    private void renderRouteCard() {
        if (routeCard == null) return;
        routeCard.removeAllViews();
        routeCard.setVisibility(activeRoute == null ? View.GONE : View.VISIBLE);
        if (activeRoute == null) return;
        if (map != null && !map.hasRoute()) map.setRoute(activeRoute);
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = column();
        TextView title = label(routeTitle, 15, TEXT, true);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(title);
        texts.addView(label(routeDetail, 12, lightTheme ? 0xff0089a3 : 0xff00e5ff, true));
        if (!routeWarnings.isEmpty()) texts.addView(label("⚠ " + routeWarnings.replace("\n", "\n⚠ "), 12, 0xffd97706, false));
        head.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(iconAction(R.drawable.ic_cancel, getString(R.string.map_close_route), DIM, PANEL, () -> {
            activeRoute = null;
            if (map != null) map.setRoute(null);
            renderRouteCard();
        }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        routeCard.addView(head);
    }

    private boolean canShowMapLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void showMyLocation() {
        if (!canShowMapLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION},
                    MAP_LOCATION_PERMISSION);
            return;
        }
        stopMapLocation();
        LocationManager manager = getSystemService(LocationManager.class);
        if (manager == null) {
            mapMessage(getString(R.string.map_location_unavailable_device));
            return;
        }
        boolean fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        List<String> providers = new ArrayList<>(manager.getProviders(true));
        providers.remove(LocationManager.PASSIVE_PROVIDER);
        if (!fine) providers.remove(LocationManager.GPS_PROVIDER);
        if (providers.isEmpty()) {
            mapMessage(getString(R.string.map_enable_location));
            return;
        }

        Location recent = null;
        long now = SystemClock.elapsedRealtimeNanos();
        for (String provider : providers) {
            try {
                Location fix = manager.getLastKnownLocation(provider);
                if (fix != null && now - fix.getElapsedRealtimeNanos() <= 30_000_000_000L
                        && (recent == null || fix.getElapsedRealtimeNanos() > recent.getElapsedRealtimeNanos())) {
                    recent = fix;
                }
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
        if (recent != null) {
            displayMapLocation(recent);
            return;
        }

        mapLocationListener = new LocationListener() {
            @Override public void onLocationChanged(Location fix) {
                if (mapLocationListener != this) return;
                stopMapLocation();
                if (page == 2) displayMapLocation(fix);
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        boolean requested = false;
        for (String provider : providers) {
            try {
                manager.requestLocationUpdates(provider, 0, 0, mapLocationListener, Looper.getMainLooper());
                requested = true;
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
        if (requested) {
            mapMessage(getString(R.string.map_finding_location));
            handler.postDelayed(mapLocationTimeout, 45_000);
        } else {
            stopMapLocation();
            mapMessage(getString(R.string.map_location_unavailable_now));
        }
    }

    private void displayMapLocation(Location fix) {
        map.showMyLocation(fix);
        mapMessage(fix.hasAccuracy() ? getString(R.string.map_view_coordinates_accuracy, Math.round(fix.getAccuracy())) : getString(R.string.map_view_coordinates));
        mapStatus.setTextColor(ACCENT);
        mapStatus.setOnClickListener(v -> locationDetails(fix));
        mapStatus.setFocusable(true);
    }

    private void stopMapLocation() {
        handler.removeCallbacks(mapLocationTimeout);
        if (mapLocationListener == null) return;
        LocationListener listener = mapLocationListener;
        mapLocationListener = null;
        LocationManager manager = getSystemService(LocationManager.class);
        if (manager != null) {
            try { manager.removeUpdates(listener); }
            catch (SecurityException ignored) { }
        }
    }

    private void mapMessage(String value) {
        if (page == 2 && mapStatus != null) {
            mapStatus.setOnClickListener(null);
            mapStatus.setClickable(false);
            mapStatus.setFocusable(false);
            mapStatus.setTextColor(DIM);
            mapStatus.setText(value);
        } else say(value);
    }

    private void mapNodes() {
        List<Store.Node> known = new ArrayList<>();
        for (Store.Node node : nodes) if (node.hasPosition()) known.add(node);
        if (known.isEmpty()) { say(getString(R.string.map_waiting_positions)); return; }
        String[] labels = new String[known.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = known.get(i).label() + " · " + known.get(i).net.title;
        new FitDialog(this).setTitle(getString(R.string.map_last_positions)).setItems(labels, (dialog, item) -> map.center(known.get(item)))
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void locationDetails(Location fix) {
        LinearLayout fields = formFields();
        if (fix.hasAccuracy()) fields.addView(label(getString(R.string.map_estimated_accuracy, Math.round(fix.getAccuracy())), 13, DIM, false));
        addLocationActions(fields, "Minha localização", fix.getLatitude(), fix.getLongitude()); // protocolo
        new FitDialog(this).setTitle(getString(R.string.map_my_location)).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    // ---- Shared locations: Meshtastic waypoint or MeshCore text with geo: ----

    /** Composer pin: sends the phone's position to this conversation as a location card. */
    /** A fresh phone fix for the open conversation (asks for permission and waits up to 25 s), then {@code got}. */
    private void phoneLocation(java.util.function.Consumer<Location> got) {
        if (mesh == null || peer == null) return;
        if (!canShowMapLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION},
                    SHARE_LOCATION_PERMISSION);
            return;
        }
        LocationManager manager = getSystemService(LocationManager.class);
        if (manager == null) { say(getString(R.string.map_location_unavailable_device)); return; }
        boolean fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        List<String> providers = new ArrayList<>(manager.getProviders(true));
        providers.remove(LocationManager.PASSIVE_PROVIDER);
        if (!fine) providers.remove(LocationManager.GPS_PROVIDER);
        Location best = null;
        for (String provider : manager.getProviders(true)) {
            try {
                Location fix = manager.getLastKnownLocation(provider);
                if (fix != null && (best == null || fix.getTime() > best.getTime())) best = fix;
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 2 * 60_000L) { got.accept(best); return; }
        if (providers.isEmpty()) {
            if (best != null) got.accept(best);
            else say(getString(R.string.map_enable_location));
            return;
        }
        stopShareLocation();
        Location older = best;
        Wire.Network net = network;
        String target = peer;
        int ch = channel;
        LocationListener listener = new LocationListener() {
            @Override public void onLocationChanged(Location fix) {
                if (shareLocationListener != this) return;
                stopShareLocation();
                if (net == network && target.equals(peer) && ch == channel) got.accept(fix);
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        shareLocationListener = listener;
        boolean requested = false;
        for (String provider : providers) {
            try {
                manager.requestLocationUpdates(provider, 0, 0, listener, Looper.getMainLooper());
                requested = true;
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
        if (!requested) {
            stopShareLocation();
            if (older != null) got.accept(older);
            else say(getString(R.string.map_location_unavailable_now));
            return;
        }
        say(getString(R.string.map_finding_location));
        handler.postDelayed(() -> {
            if (shareLocationListener != listener) return;
            stopShareLocation();
            if (older != null && net == network && target.equals(peer) && ch == channel) got.accept(older);
            else if (older == null) say(getString(R.string.map_no_location_signal));
        }, 25_000);
    }

    private void stopShareLocation() {
        if (shareLocationListener == null) return;
        LocationListener listener = shareLocationListener;
        shareLocationListener = null;
        LocationManager manager = getSystemService(LocationManager.class);
        if (manager != null) {
            try { manager.removeUpdates(listener); }
            catch (SecurityException ignored) { }
        }
    }

    /**
     * "Compartilhar localização": choose the source — the phone's GPS, the radio's GPS or a point picked on the map —
     * each with its accuracy, satellites and age, name the point and send. Outline icons in the source colours.
     */
    private void locationSource() {
        if (mesh == null || peer == null) return;
        Wire.Network net = network;
        String target = peer;
        int ch = channel;
        LinearLayout fields = formFields();

        // Phone: the last fix the system has (no request yet); a fresh one is fetched on "Enviar" when this is old.
        Location phone = null;
        if (canShowMapLocation()) {
            LocationManager manager = getSystemService(LocationManager.class);
            if (manager != null) for (String provider : manager.getProviders(true)) {
                try {
                    Location fix = manager.getLastKnownLocation(provider);
                    if (fix != null && (phone == null || fix.getTime() > phone.getTime())) phone = fix;
                } catch (IllegalArgumentException | SecurityException ignored) { }
            }
        }
        // Radio: the position of the own node, as the radio last reported it.
        RadioSession radio = radio(net);
        Store.Node own = radio != null && radio.ready && !radio.self.isEmpty() ? contact(net, radio.self) : null;
        int gps = radioGps(radio);
        // Only a radio with a GPS module that is on offers its own fix: without one, the own node's position is the
        // phone's (sent in the advert or set as fixed position), not a reading of the radio.
        boolean radioFix = own != null && own.hasPosition() && gps == GPS_ENABLED;
        Map<String, String[]> ownExtra = radioFix && mesh != null ? mesh.store.metrics(net, own.id) : Collections.emptyMap();

        int[] chosen = {0};
        List<LinearLayout> options = new ArrayList<>();
        List<View> marks = new ArrayList<>();
        Runnable paint = () -> {
            for (int i = 0; i < options.size(); i++) {
                boolean on = chosen[0] == i;
                options.get(i).setBackground(ripple(shape(on ? withAlpha(ACCENT, .07f) : 0x00000000, on ? ACCENT : LINE, 13)));
                marks.get(i).setBackground(on ? new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring(ACCENT), centerDot(ACCENT)}) : ring(LINE));
            }
        };

        String phoneAge = phone == null ? null : relativeTime(phone.getTime());
        sourceOption(fields, options, marks, R.drawable.ic_gps_phone, ACCENT, getString(R.string.map_phone_gps), true,
                phone != null && phone.hasAccuracy() ? "± " + Math.round(phone.getAccuracy()) + " m" : null, null,
                phone == null ? (canShowMapLocation() ? getString(R.string.map_fetch_on_send) : getString(R.string.map_ask_permission_on_send)) : phoneAge,
                () -> { chosen[0] = 0; paint.run(); });
        String precision = value(ownExtra, "precision");
        String sats = value(ownExtra, "sats");
        String radioNote = gps == GPS_OFFLINE ? getString(R.string.map_radio_disconnected, net.title)
                : gps == GPS_ABSENT ? getString(R.string.map_radio_no_gps)
                : gps == GPS_DISABLED ? getString(R.string.map_radio_gps_off)
                : radioFix ? (own.positionTime > 0 ? relativeTime(own.positionTime) : getString(R.string.map_time_unknown))
                : getString(R.string.map_waiting_gps);
        sourceOption(fields, options, marks, R.drawable.ic_gps_radio, networkColor(net),
                getString(R.string.map_radio_gps) + (radio != null && !radio.model.isEmpty() ? " · " + radio.model : ""), radioFix,
                precision == null ? null : "0".equals(precision) ? getString(R.string.map_exact) : "± " + kmText(Long.parseLong(precision) / 1000d),
                sats, radioNote, () -> { chosen[0] = 1; paint.run(); });
        if (!radioFix && gps == GPS_DISABLED) {
            // A quiet link under the option: asks the firmware to turn the GPS module on.
            TextView enable = label(getString(R.string.map_reenable_gps_link), 13, ACCENT, true);
            enable.setGravity(Gravity.CENTER_VERTICAL);
            enable.setMinHeight(dp(40));
            enable.setPadding(dp(12), 0, dp(12), 0);
            enable.setBackground(ripple(shape(0, 0, 8)));
            enable.setContentDescription(getString(R.string.map_reenable_gps_cd, net.title));
            enable.setOnClickListener(v -> enableRadioGps(net, enable));
            LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-2, -2);
            under.setMargins(dp(4), -dp(4), 0, dp(6));
            fields.addView(enable, fields.indexOfChild(options.get(1)) + 1, under);
        }
        sourceOption(fields, options, marks, R.drawable.ic_map_pick, BLUE, getString(R.string.map_pick_on_map), true, null, null,
                getString(R.string.map_mark_point), () -> { chosen[0] = 2; paint.run(); });
        if (phone == null && radioFix) chosen[0] = 1;
        paint.run();

        EditText name = field(getString(R.string.map_place_name), "Minha localização"); // protocolo
        name.setFilters(new android.text.InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            String next = dest.subSequence(0, dstart) + source.subSequence(start, end).toString() + dest.subSequence(dend, dest.length());
            return Wire.utf(next).length <= RadioPackets.WAYPOINT_NAME_BYTES ? null : "";
        }});
        addOption(fields, name);
        boolean waypoint = net == Wire.Network.MESHTASTIC && !(BROADCAST.equals(target) && ch >= ManagedGroups.FIRST_CHANNEL);
        fields.addView(label(waypoint
                ? getString(R.string.map_waypoint_note)
                : getString(R.string.map_meshcore_no_waypoint),
                11, DIM, false));

        Location phoneFix = phone;
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.map_share_location)).setView(scroll(fields))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.map_send_location), null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String label = name.getText().toString();
            if (chosen[0] == 1) {
                if (!radioFix) { say(radioNote); return; }
                dialog.dismiss();
                sendLocationNow(net, target, ch, own.lat, own.lon, label);
            } else if (chosen[0] == 2) {
                dialog.dismiss();
                pickOnMap(net, target, ch, label);
            } else {
                dialog.dismiss();
                if (phoneFix != null && System.currentTimeMillis() - phoneFix.getTime() < 2 * 60_000L)
                    sendLocationNow(net, target, ch, phoneFix.getLatitude(), phoneFix.getLongitude(), label);
                else phoneLocation(fix -> sendLocationNow(net, target, ch, fix.getLatitude(), fix.getLongitude(), label));
            }
        });
    }

    private GradientDrawable ring(int color) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(2), color);
        return ring;
    }

    private android.graphics.drawable.Drawable centerDot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return new android.graphics.drawable.InsetDrawable(dot, dp(4));
    }

    /** One source of the location sheet: outline icon in a thin ring, title, detail with small icons, radio mark. */
    static final int GPS_OFFLINE = 0, GPS_ABSENT = 1, GPS_DISABLED = 2, GPS_ENABLED = 3;

    /**
     * State of the radio's GPS module as its configuration says. Meshtastic: Config.position.gps_mode (0 disabled,
     * 1 enabled, 2 not present). MeshCore: the "gps" variable, which only boards with a GPS module report.
     * A board the hardware detection finds without GPS is absent. Otherwise, before the configuration is read it
     * counts as enabled, so nothing is offered too early.
     */
    private int radioGps(RadioSession radio) {
        if (radio == null || !radio.ready) return GPS_OFFLINE;
        // The same detection as Ajustes → Hardware (which, until the radio answers, keeps the last one seen).
        if (!hardware(radio.network, radio).gps) return GPS_ABSENT;
        if (radio.network == Wire.Network.MESHTASTIC) {
            if (!radio.mtHas(2)) return GPS_ENABLED;
            int mode = radio.mtSection(2).number(13);
            return mode == 2 ? GPS_ABSENT : mode == 1 ? GPS_ENABLED : GPS_DISABLED;
        }
        if (!radio.mcVarsRead) return GPS_ENABLED;
        String value = radio.mcVars.get("gps");
        return value == null ? GPS_ABSENT : "0".equals(value.trim()) ? GPS_DISABLED : GPS_ENABLED;
    }

    /**
     * "Religar o GPS do rádio": asks the firmware to turn the GPS on (Meshtastic gps_mode ENABLED, which restarts the
     * radio; MeshCore the "gps" variable). Once the firmware confirms, the user is told and the app's position settings
     * follow: the radio becomes the position source, keeping the interval already chosen.
     */
    private void enableRadioGps(Wire.Network net, TextView link) {
        RadioSession device = radio(net);
        if (device == null || !device.ready) { say(getString(R.string.map_connect_radio_for_gps, net.title)); return; }
        new FitDialog(this).setTitle(getString(R.string.map_reenable_gps_title))
                .setMessage(net == Wire.Network.MESHTASTIC
                        ? getString(R.string.map_gps_enable_message_mt)
                        : getString(R.string.map_gps_enable_message_mc))
                .setPositiveButton(getString(R.string.map_reenable), (d, w) -> {
                    link.setText(getString(R.string.map_gps_turning_on));
                    link.setEnabled(false);
                    Consumer<Boolean> done = ok -> runOnUiThread(() -> {
                        if (!ok) {
                            link.setText(getString(R.string.map_reenable_gps_link));
                            link.setEnabled(true);
                            new FitDialog(this).setTitle(getString(R.string.map_gps_not_enabled_title))
                                    .setMessage(getString(R.string.map_gps_not_confirmed, net.title))
                                    .setPositiveButton(getString(R.string.action_close), null).show();
                            return;
                        }
                        String p = net.name() + ":";
                        prefs.edit().putString(p + "gps-source", "radio").apply();
                        if (mesh != null) mesh.powerSettingsChanged();
                        link.setText(getString(R.string.map_gps_on_waiting));
                        new FitDialog(this).setTitle(getString(R.string.map_gps_enabled_title))
                                .setMessage(getString(R.string.map_gps_enabled_message, net.title))
                                .setPositiveButton(getString(R.string.map_got_it), null).show();
                    });
                    if (net == Wire.Network.MESHTASTIC) {
                        // The position change restarts the radio, often before its answer arrives: without one, the app
                        // waits for the radio to come back and reads gps_mode from the configuration it sends again.
                        device.setMeshtasticConfig(2, new Wire.Proto().value(13, 1), new int[]{13}, ok -> {
                            if (ok) { done.accept(true); return; }
                            runOnUiThread(() -> link.setText(getString(R.string.map_waiting_radio_restart)));
                            long deadline = SystemClock.elapsedRealtime() + 90_000L;
                            Runnable[] check = new Runnable[1];
                            check[0] = () -> {
                                RadioSession now = radio(net);
                                boolean back = now != null && now.ready && now != device && now.mtHas(2);
                                if (back || (now == device && device.ready && device.mtSection(2).number(13) == 1)) {
                                    done.accept(radioGps(now) == GPS_ENABLED);
                                } else if (SystemClock.elapsedRealtime() > deadline) {
                                    done.accept(false);
                                } else link.postDelayed(check[0], 2000);
                            };
                            link.postDelayed(check[0], 3000);
                        });
                    } else {
                        device.setMeshCoreVariable("gps", "1", ok -> {
                            if (ok) device.mcVars.put("gps", "1");
                            done.accept(ok);
                        });
                    }
                })
                .setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private void sourceOption(LinearLayout into, List<LinearLayout> options, List<View> marks, int icon, int ink, String title,
                              boolean enabled, String accuracy, String satellites, String age, Runnable pick) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(10), dp(9), dp(10), dp(9));
        ImageView glyph = new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(enabled ? ink : DIM);
        glyph.setPadding(dp(7), dp(7), dp(7), dp(7));
        GradientDrawable halo = new GradientDrawable();
        halo.setShape(GradientDrawable.OVAL);
        halo.setStroke(Math.max(1, dp(1.5f)), enabled ? ink : LINE);
        glyph.setBackground(halo);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(glyph, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout texts = column();
        texts.setPadding(dp(11), 0, dp(8), 0);
        texts.addView(label(title, 14, enabled ? TEXT : DIM, true));
        LinearLayout detail = row();
        detail.setGravity(Gravity.CENTER_VERTICAL);
        if (accuracy != null) detailPart(detail, R.drawable.ic_accuracy, accuracy);
        if (satellites != null) detailPart(detail, R.drawable.ic_satellite, satellites);
        if (age != null) detailPart(detail, accuracy == null && satellites == null && !enabled ? 0 : R.drawable.ic_clock, age);
        texts.addView(detail);
        line.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        View mark = new View(this);
        line.addView(mark, new LinearLayout.LayoutParams(dp(18), dp(18)));
        line.setContentDescription(title + ". " + (accuracy == null ? "" : getString(R.string.map_accuracy_cd, accuracy) + " ")
                + (satellites == null ? "" : getString(R.string.map_satellites_cd, satellites) + " ") + (age == null ? "" : age));
        if (enabled) line.setOnClickListener(v -> pick.run());
        else line.setAlpha(.55f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(7));
        into.addView(line, lp);
        options.add(line);
        marks.add(mark);
    }

    private void detailPart(LinearLayout detail, int icon, String text) {
        if (detail.getChildCount() > 0) detail.addView(label(" · ", 11, DIM, false));
        if (icon != 0) {
            ImageView small = new ImageView(this);
            small.setImageResource(icon);
            small.setColorFilter(DIM);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(12), dp(12));
            lp.setMarginEnd(dp(3));
            detail.addView(small, lp);
        }
        TextView words = label(text, 11, DIM, false);
        words.setMaxLines(1);
        detail.addView(words);
    }

    private void sendLocationNow(Wire.Network net, String target, int ch, double lat, double lon, String name) {
        if (mesh == null) return;
        try { mesh.sendLocation(net, target, ch, lat, lon, name); }
        catch (RuntimeException e) { say(e.getMessage()); return; }
        if (net == network && target.equals(peer) && ch == channel) {
            followSent();
            long now = System.currentTimeMillis();
            if (mesh.store.markRead(net, target, ch, now)) readUpTo = now;
        }
    }

    /** Point picking on the map: conversation and name of the location being shared, or null. */
    private Object[] mapPick;

    private void pickOnMap(Wire.Network net, String target, int ch, String name) {
        mapPick = new Object[]{net, target, ch, name};
        openPage(2);
        hideNodePanel();
    }

    /** Crosshair pin in the middle of the map and a bar to send that point or cancel. */
    private void addPickOverlay(FrameLayout surface) {
        if (mapPick == null) return;
        ImageView pin = new ImageView(this);
        pin.setImageResource(R.drawable.ic_location);
        pin.setColorFilter(ACCENT);
        pin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // The tip of the drop sits on the centre of the map.
        FrameLayout.LayoutParams pinSize = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER);
        pinSize.bottomMargin = dp(40);
        surface.addView(pin, pinSize);
        LinearLayout bar = column();
        bar.setPadding(dp(14), dp(12), dp(14), dp(12));
        bar.setBackground(neonPanel(PANEL, 20));
        bar.setElevation(dp(10));
        bar.setClickable(true);
        bar.addView(label(getString(R.string.map_move_to_point), 15, TEXT, true));
        bar.addView(label((String) mapPick[3], 12, DIM, false));
        LinearLayout buttons = row();
        buttons.setPadding(0, dp(8), 0, 0);
        weight(buttons, action(getString(R.string.action_cancel), false, () -> { mapPick = null; drawPage(); }));
        weight(buttons, action(getString(R.string.map_send_this_point), true, () -> {
            double[] point = map == null ? null : map.cameraTarget();
            Object[] pick = mapPick;
            mapPick = null;
            if (point == null || pick == null) { drawPage(); return; }
            network = (Wire.Network) pick[0];
            choose((String) pick[1], (Integer) pick[2]);
            sendLocationNow((Wire.Network) pick[0], (String) pick[1], (Integer) pick[2], point[0], point[1], (String) pick[3]);
        }));
        bar.addView(buttons);
        FrameLayout.LayoutParams barSize = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        barSize.setMargins(dp(10), 0, dp(10), dp(10));
        surface.addView(bar, barSize);
    }
    /** Phone position for the "x km daqui" of location cards: last known fix, read at most every 30 s. */
    private double[] phonePosition() {
        long now = SystemClock.elapsedRealtime();
        if (now - phoneFixChecked < 30_000) return phoneFix;
        phoneFixChecked = now;
        phoneFix = null;
        if (!canShowMapLocation()) return null;
        LocationManager manager = getSystemService(LocationManager.class);
        Location best = null;
        if (manager != null) for (String provider : manager.getProviders(true)) {
            try {
                Location fix = manager.getLastKnownLocation(provider);
                if (fix != null && (best == null || fix.getTime() > best.getTime())) best = fix;
            } catch (IllegalArgumentException | SecurityException ignored) { }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 6 * 3_600_000L) phoneFix = new double[]{best.getLatitude(), best.getLongitude()};
        return phoneFix;
    }

    /** Location message in a bubble: pin, name, distance and coordinates, and "Ver no mapa". */
    private View locationCard(Store.Chat chat, double[] spot, int width) {
        int ink = chat.outgoing ? ACCENT : BLUE;
        String name = RadioPackets.locationName(chat.body);
        String coordinates = String.format(Locale.ROOT, "%.5f, %.5f", spot[0], spot[1]);
        double[] me = chat.outgoing ? null : phonePosition();
        String detail = (me == null ? "" : getString(R.string.map_from_here, kmText(km(me[0], me[1], spot[0], spot[1]))) + " · ") + coordinates;

        LinearLayout card = column();
        card.setMinimumWidth(Math.min(width, dp(230)));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView pin = new ImageView(this);
        pin.setImageResource(R.drawable.ic_location);
        pin.setColorFilter(ink);
        pin.setPadding(dp(8), dp(8), dp(8), dp(8));
        pin.setBackground(shape(withAlpha(ink, .16f), withAlpha(ink, .16f), 20));
        pin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(pin, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout texts = column();
        texts.setPadding(dp(10), 0, 0, 0);
        TextView title = label(name, 15, TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setMaxWidth(width - dp(50));
        texts.addView(title);
        TextView sub = label(detail, 12, DIM, false);
        sub.setMaxWidth(width - dp(50));
        texts.addView(sub);
        head.addView(texts, new LinearLayout.LayoutParams(-2, -2));
        card.addView(head);
        Button open = action(getString(R.string.map_view_on_map), true, () -> showOnMap(spot[0], spot[1], name));
        open.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_tab_map, 0, 0, 0);
        open.setCompoundDrawablePadding(dp(6));
        open.setCompoundDrawableTintList(ColorStateList.valueOf(ON_ACCENT));
        // "Ver no mapa" (the Mesh Unity map) and, beside it, the phone's maps app through the geo: intent.
        LinearLayout buttons = row();
        buttons.setPadding(0, dp(8), 0, 0);
        buttons.addView(open, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton external = iconAction(R.drawable.ic_navigation, getString(R.string.map_open_in_maps), ink, RAISED,
                () -> openInMaps(name, spot[0], spot[1]));
        LinearLayout.LayoutParams externalSize = new LinearLayout.LayoutParams(dp(44), dp(44));
        externalSize.setMarginStart(dp(8));
        buttons.addView(external, externalSize);
        ImageButton out = iconAction(R.drawable.ic_share, getString(R.string.map_share_location), ink, RAISED,
                () -> shareLocationOut(name, spot[0], spot[1]));
        LinearLayout.LayoutParams outSize = new LinearLayout.LayoutParams(dp(44), dp(44));
        outSize.setMarginStart(dp(6));
        buttons.addView(out, outSize);
        card.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        card.setContentDescription(getString(R.string.map_location_cd, name, detail));
        return card;
    }

    /** Opens the map on a shared location, with a pin and its name. */
    private void showOnMap(double lat, double lon, String name) {
        if (composer != null) {
            android.view.inputmethod.InputMethodManager keyboard = getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(composer.getWindowToken(), 0);
        }
        openPage(2);
        if (map != null) map.showPlace(lat, lon, name);
        hideNodePanel();
    }

    private void placeDetails(double lat, double lon, String name) {
        LinearLayout fields = formFields();
        double[] me = phonePosition();
        if (me != null) fields.addView(label(getString(R.string.map_from_here, kmText(km(me[0], me[1], lat, lon))), 13, DIM, false));
        addLocationActions(fields, name, lat, lon);
        addOption(fields, action(getString(R.string.map_remove_marker), false, () -> { if (map != null) map.clearPlace(); }));
        new FitDialog(this).setTitle(name).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void addLocationActions(LinearLayout fields, String name, double latitude, double longitude) {
        String coordinates = String.format(Locale.ROOT, "%.6f, %.6f", latitude, longitude);
        TextView text = label(coordinates, 16, TEXT, true);
        text.setTextIsSelectable(true);
        addOption(fields, text);
        // In the app first, as for an invite: the location goes, as a location, to a conversation the user picks.
        Button inApp = action(getString(R.string.group_send_in_app), true, null);
        inApp.setOnClickListener(v -> {
            android.app.Dialog open = dialogOf(v);
            pickTarget(getString(R.string.map_send_location_to), network, false, target -> {
                if (open != null) open.dismiss();
                leaveGroupScreen();
                network = target.net;
                choose(target.peer, target.channel);
                sendLocationNow(target.net, target.peer, target.channel, latitude, longitude, clipWords(name, 28));
            });
        });
        addOption(fields, inApp);
        addOption(fields, action(getString(R.string.map_open_in_maps), false, () -> openInMaps(name, latitude, longitude)));
        addOption(fields, action(getString(R.string.map_copy_coordinates), false, () -> copy(getString(R.string.map_coordinates_gps), coordinates)));
        addOption(fields, action(getString(R.string.group_share_outside), false, () -> shareLocationOut(name, latitude, longitude)));
    }

    /** The dialog a view sits in, from the tag FitDialog leaves on its content. */
    private static android.app.Dialog dialogOf(View view) {
        for (Object at = view; at instanceof View; at = ((View) at).getParent())
            if (((View) at).getTag() instanceof android.app.Dialog) return (android.app.Dialog) ((View) at).getTag();
        return null;
    }

    /**
     * The standard Android location intent, "geo:lat,lon?q=lat,lon(name)": every maps app (Google Maps, Waze,
     * OsmAnd, Organic Maps, HERE…) registers for it, and the name becomes the label of the pin.
     */
    private static Intent geoIntent(String name, double latitude, double longitude) {
        String label = name == null || name.trim().isEmpty() ? "" : "(" + android.net.Uri.encode(name.trim()) + ")";
        return new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.ROOT,
                "geo:%.6f,%.6f?q=%.6f,%.6f%s", latitude, longitude, latitude, longitude, label)));
    }

    /**
     * A link for other people: the cross-platform Google Maps URL, which Android hands to the maps app (and any
     * messenger turns into a tappable link; geo: links are not linked by most of them).
     */
    private static String mapsLink(double latitude, double longitude) {
        return String.format(Locale.ROOT, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", latitude, longitude); // chave interna
    }

    /** Opens the point in a maps app the user picks (or the default one). */
    private void openInMaps(String name, double latitude, double longitude) {
        try { startActivity(Intent.createChooser(geoIntent(name, latitude, longitude), getString(R.string.map_open_with))); }
        catch (android.content.ActivityNotFoundException none) { openLink(mapsLink(latitude, longitude)); }
    }

    /**
     * Shares a location out of the app: the text carries the name, the coordinates and the maps link, and the maps
     * apps are offered first in the sheet through the geo: intent.
     */
    private void shareLocationOut(String name, double latitude, double longitude) {
        String coordinates = String.format(Locale.ROOT, "%.6f, %.6f", latitude, longitude);
        String title = name == null || name.trim().isEmpty() ? "Localização" : name.trim(); // protocolo
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title)
                .putExtra(Intent.EXTRA_TEXT, "📍 " + title + "\n" + coordinates + "\n" + mapsLink(latitude, longitude));
        Intent chooser = Intent.createChooser(send, getString(R.string.map_share_location));
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{geoIntent(title, latitude, longitude)});
        startActivity(chooser);
    }

    private void multicast(Store.Node node) {
        LinearLayout form = formFields();
        form.addView(label(getString(R.string.map_cot_note), 14, DIM, false));
        EditText host = field(getString(R.string.map_multicast_address), prefs.getString("cot-host", "239.2.3.1"));
        EditText port = number(getString(R.string.map_udp_port), prefs.getInt("cot-port", 6969));
        form.addView(host); form.addView(port);
        form(getString(R.string.map_share_cot), form, getString(R.string.action_send), () -> {
            String address = host.getText().toString().trim();
            int val = bounded(port.getText().toString(), 1, 65535);
            prefs.edit().putString("cot-host", address).putInt("cot-port", val).apply();
            new Thread(() -> {
                try {
                    Cot.multicast(node, address, val);
                    runOnUiThread(() -> say(getString(R.string.map_cot_sent)));
                }
                catch (IOException e) { runOnUiThread(() -> say(e.getMessage())); }
            }, "cot-multicast").start();
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SAVE_PRIVATE_KEY) {
            savePrivateKey(result == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        if (request == AREA_EXPORT && (result != RESULT_OK || data == null)) { exportAreaId = -1; return; }
        if (result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (request == AREA_EXPORT) { exportArea(uri); return; }
        if (request == AREA_IMPORT) { if (uri != null) importArea(uri); return; }
        if (request == IMAGE_CAMERA) {
            Bitmap capture = data.getExtras() == null ? null : (Bitmap) data.getExtras().get("data");
            if (capture != null || uri != null) prepareImage(uri, capture);
            return;
        }
        if (request == CONTACT_CAMERA) {
            Bitmap capture = data.getExtras() == null ? null : (Bitmap) data.getExtras().get("data");
            readContactImage(uri, capture, network);
            return;
        }
        if (uri == null) return;
        if (request == CONTACT_IMAGE) { readContactImage(uri, null, network); return; }
        if (request == SAVE_MESSAGE) { writeSavedMessage(uri); return; }
        if (request == IMAGE_PICK) { prepareImage(uri, null); return; }
        if (request == UPSCALE_FILE) { importUpscaler(uri); return; }
        if (request == LYRA_FILE) { importModel(uri, false); return; }
        if (request == MIMI_FILE) { importModel(uri, true); return; }
        if (request == BACKUP_EXPORT) { exportBackup(uri); return; }
        if (request == BACKUP_IMPORT) { restoreBackup(uri); return; }
        if (request == KEY_FILE) { readKeyFile(uri); return; }

        if (request == COT_FILE && cotNode != null) {
            Store.Node snapshot = cotNode;
            cotNode = null;
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException(getString(R.string.media_file_unavailable));
                Cot.point(snapshot, out);
                say(getString(R.string.radio_cot_exported));
            } catch (IOException e) { say(e.getMessage()); }
        }
    }

    private void mimiOptions() {
        modelDialog(getString(R.string.radio_mimi_title), getString(R.string.radio_mimi_about,
                getString(mimi.installed() ? R.string.media_model_installed : R.string.radio_mimi_import_hint)), mimi.installed(), MIMI_FILE);
    }

    private void lyraOptions() {
        modelDialog("Lyra v2", getString(R.string.radio_lyra_about,
                getString(lyra.installed() ? R.string.media_model_installed : R.string.radio_lyra_import_hint)), lyra.installed(), LYRA_FILE);
    }

    private void modelDialog(String title, String message, boolean installed, int request) {
        if (importingModel) { say(getString(R.string.radio_importing_voice_model)); return; }
        new FitDialog(this).setTitle(title).setMessage(message)
                .setPositiveButton(getString(installed ? R.string.media_change_model : R.string.media_import_model), (dialog, which) ->
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip")
                                .addCategory(Intent.CATEGORY_OPENABLE), request))
                .setNegativeButton(getString(R.string.action_close), null).show();
    }

    private void importModel(Uri uri, boolean isMimi) {
        if (importingModel) return;
        importingModel = true;
        String name = isMimi ? "Mimi" : "Lyra";
        say(getString(R.string.radio_importing_model, name));
        tasks.execute(() -> {
            String result;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException(getString(R.string.media_file_unavailable));
                if (isMimi) mimi.install(input);
                else lyra.install(input);
                result = getString(R.string.radio_model_installed, name);
            } catch (IOException | RuntimeException | LinkageError error) {
                result = getString(R.string.radio_model_not_installed, name, error.getMessage());
            }
            String message = result;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                importingModel = false;
                say(message);
                if (page == 3) openPage(3);
                else updatePreview();
            });
        });
    }

    private SeekBar settingSlider(LinearLayout fields, String title, int min, int max, int current) {
        TextView name = label(title + " · " + current + " s", 14, TEXT, false);
        fields.addView(name);
        SeekBar slider = new SeekBar(this);
        slider.setMax(max - min);
        slider.setProgress(current - min);
        slider.setContentDescription(title);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int progress, boolean fromUser) { name.setText(title + " · " + (min + progress) + " s"); }
            @Override public void onStartTrackingTouch(SeekBar view) { }
            @Override public void onStopTrackingTouch(SeekBar view) { }
        });
        fields.addView(slider);
        return slider;
    }

    /** Idioma do app: automatic or one of the translated languages (res/values/languages.xml). */
    private void pickLanguage() {
        String[] codes = Lang.codes(this);
        String[] names = new String[codes.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = codes[i].isEmpty() ? getString(R.string.language_auto) : Lang.name(this, codes[i]);
        }
        int selected = java.util.Arrays.asList(codes).indexOf(Lang.picked(this));
        new FitDialog(this).setTitle(getString(R.string.settings_language)).setSingleChoiceItems(names, selected, (dialog, i) -> {
            dialog.dismiss();
            if (i != selected) Lang.pick(this, codes[i]);
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    private void pickTheme() {
        String[] values = {"system", "light", "dark"};
        String[] names = {getString(R.string.radio_theme_system), getString(R.string.radio_theme_light), getString(R.string.radio_theme_dark)};
        int selected = java.util.Arrays.asList(values).indexOf(prefs.getString("theme", "dark"));
        new FitDialog(this).setTitle(getString(R.string.radio_appearance)).setSingleChoiceItems(names, selected, (dialog, i) -> {
            dialog.dismiss();
            if (i == selected) return;
            prefs.edit().putString("theme", values[i]).apply();
            recreate();
        }).setNegativeButton(getString(R.string.action_cancel), null).show();
    }

    // ---- Settings: sections in the reference layout ------------------------------------------------------

    private Wire.Network settingsNetwork;
    private static final int DANGER = 0xffe5737a;

    private static final class Screen {
        final android.app.Dialog dialog;
        final LinearLayout body;
        /** Top bar: back arrow, title and any icons added at its right end. */
        LinearLayout bar;
        Screen(android.app.Dialog dialog, LinearLayout body) { this.dialog = dialog; this.body = body; }
    }

    /** Full-screen sub-page with a back arrow; closing it redraws the settings list. */
    private Screen screen(String title) { return screen(title, 780); }

    /** {@code maxDp}: the widest the content gets on a large screen, centred (phones keep the usual margins). */
    private Screen screen(String title, int maxDp) {
        // The app's own theme, so the menus, dropdowns and dialogs opened from this page get its colours.
        android.app.Dialog dialog = new android.app.Dialog(this, lightTheme ? R.style.AppThemeLight : R.style.AppTheme);
        // Dragging the page from left to right goes back, as the arrow does.
        LinearLayout root = new SwipeBackLayout(this, () -> { if (dialog.isShowing()) dialog.dismiss(); });
        root.setBackgroundColor(BG);
        LinearLayout bar = row();
        bar.setPadding(dp(4), dp(6), dp(8), dp(4));
        bar.addView(iconAction(R.drawable.ic_back, getString(R.string.action_back), TEXT, BG, dialog::dismiss), new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView heading = label(title, 19, TEXT, true);
        heading.setPadding(dp(8), 0, 0, 0);
        bar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);
        LinearLayout content = column();
        int side = Math.max(dp(16), sidePadding(maxDp));
        content.setPadding(side, dp(4), side, dp(28));
        root.addView(scroll(content), new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setStatusBarColor(BG);
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        // Back from a sub-page: the list is refreshed in place, at the same place and tab (no page redraw).
        dialog.setOnDismissListener(d -> { if (page == 3 && !isDestroyed()) refreshSettingsInPlace(); });
        dialog.show();
        openScreens.removeIf(open -> !open.isShowing());
        openScreens.add(dialog);
        lastScreen = new Screen(dialog, content);
        lastScreen.bar = bar;
        return lastScreen;
    }

    private Screen lastScreen;

    /**
     * Opens a page that reads and writes one radio. Some changes make the radio restart (the owner's name, LoRa…):
     * the Bluetooth link drops and comes back as a new session. The page then follows it, reopening itself on the
     * new connection instead of keeping a dead one whose buttons no longer reach the radio.
     */
    private void radioScreen(RadioSession device, Consumer<RadioSession> open) {
        // In the radio's colours also when reopened by the watcher below, outside the settings list.
        inPalette(device.network, () -> open.accept(device));
        Screen shown = lastScreen;
        if (shown == null || !shown.dialog.isShowing()) return;
        boolean[] warned = {false};
        Runnable[] watch = new Runnable[1];
        watch[0] = () -> {
            if (!shown.dialog.isShowing() || isDestroyed()) return;
            RadioSession live = radio(device.network);
            if (live != device && live != null && live.ready && live.self.equals(device.self)) {
                shown.dialog.dismiss();
                say(getString(R.string.radio_reconnected_screen_updated));
                radioScreen(live, open);
                return;
            }
            if (!warned[0] && (live != device || !device.ready)) {
                warned[0] = true;
                say(getString(R.string.radio_disconnected_screen_waits));
            }
            shown.body.postDelayed(watch[0], 500);
        };
        shown.body.postDelayed(watch[0], 500);
    }

    // ---- Settings: one tab per radio plus the app's own tab -------------------------------------------------

    private static final int TAB_MESHTASTIC = 0, TAB_MESHCORE = 1, TAB_APP = 2;
    private int settingsTab = -1;
    private String settingsQuery = "";
    private final int[] settingsScrollY = new int[3];
    private LinearLayout settingsContent;
    private int[] appPalette;

    private static Wire.Network tabNetwork(int tab) {
        return tab == TAB_MESHTASTIC ? Wire.Network.MESHTASTIC : tab == TAB_MESHCORE ? Wire.Network.MESHCORE : null;
    }

    private String tabTitle(int tab) { return tab == TAB_APP ? getString(R.string.radio_tab_app) : tabNetwork(tab).title; }

    /**
     * Colours of a radio tab, after the protocols' own sites: meshtastic.org (green #67EA94 on near-black and
     * graphite surfaces) and meshcore.io (blue #2563EB/#3B82F6 on slate). Order: BG, PANEL, RAISED, LINE, TEXT,
     * ACCENT, DIM, ON_ACCENT. The Aplicativo tab keeps the app's own colours.
     */
    private int[] palette(Wire.Network net) {
        if (net == null) return appPalette;
        if (!lightTheme) {
            // Dark theme: the app's dark blue surfaces, text and lines on every tab (no graphite or slate grey);
            // each network keeps only its accent (Meshtastic green, MeshCore blue).
            int[] blue = appPalette.clone();
            blue[5] = net == Wire.Network.MESHTASTIC ? 0xff67ea94 : 0xff3b82f6;
            blue[7] = net == Wire.Network.MESHTASTIC ? 0xff06210f : 0xffffffff;
            return blue;
        }
        if (net == Wire.Network.MESHTASTIC) return new int[]{0xfff5f6f7, 0xffffffff, 0xffebedf0, 0xffdadde1, 0xff1c1e21, 0xff1f9a52, 0xff5f6670, 0xffffffff};
        return new int[]{0xfff9fafb, 0xffffffff, 0xfff3f4f6, 0xffe5e7eb, 0xff111827, 0xff2563eb, 0xff6b7280, 0xffffffff};
    }

    private int[] currentPalette() { return new int[]{BG, PANEL, RAISED, LINE, TEXT, ACCENT, DIM, ON_ACCENT}; }

    private void usePalette(int[] colors) {
        BG = colors[0]; PANEL = colors[1]; RAISED = colors[2]; LINE = colors[3];
        TEXT = colors[4]; ACCENT = colors[5]; DIM = colors[6]; ON_ACCENT = colors[7];
    }

    /** Builds views with a tab's colours, then puts the app's colours back. */
    private void inPalette(Wire.Network net, Runnable build) {
        int[] previous = currentPalette();
        usePalette(palette(net));
        try { build.run(); } finally { usePalette(previous); }
    }

    /** The connected radio's tab; with both connected (or none), the last tab used. */
    private int defaultSettingsTab() {
        boolean mt = radio(Wire.Network.MESHTASTIC) != null && radio(Wire.Network.MESHTASTIC).ready;
        boolean mc = radio(Wire.Network.MESHCORE) != null && radio(Wire.Network.MESHCORE).ready;
        int last = prefs.getInt("settings-tab", network == Wire.Network.MESHCORE ? TAB_MESHCORE : TAB_MESHTASTIC);
        if (mt && !mc) return TAB_MESHTASTIC;
        if (mc && !mt) return TAB_MESHCORE;
        return Math.max(0, Math.min(TAB_APP, last));
    }

    private void openSettingsTab(int tab) {
        if (tab < 0 || tab > TAB_APP || tab == settingsTab) return;
        int direction = Integer.compare(tab, settingsTab);
        settingsTab = tab;
        prefs.edit().putInt("settings-tab", tab).apply();
        Wire.Network net = tabNetwork(tab);
        if (net != null) {
            settingsNetwork = net;
            if (mesh != null && mesh.wakeOnOpen(net)) mesh.reconnectNow(net);
        }
        drawPage();
        slideIn(direction);
    }

    /** Ajustes stays built between tab changes: the same views come back with their scroll, tab and search. */
    private LinearLayout settingsRoot;
    private int settingsRootTab = -2;
    private String settingsRootQuery = "";
    private final Map<Wire.Network, View> settingsHeaders = new java.util.EnumMap<>(Wire.Network.class);

    private void settings() {
        if (settingsTab < 0) settingsTab = defaultSettingsTab();
        if (tabNetwork(settingsTab) != null) settingsNetwork = tabNetwork(settingsTab);
        if (settingsRoot != null && settingsRootTab == settingsTab && settingsRootQuery.equals(settingsQuery)) {
            if (settingsRoot.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) settingsRoot.getParent()).removeView(settingsRoot);
            body.addView(settingsRoot, new LinearLayout.LayoutParams(-1, 0, 1));
            // Same views back: the rows are refreshed inside them (summaries may have changed elsewhere) and the
            // scroll is put back before the first frame, so nothing blinks or jumps.
            refreshSettingsInPlace();
            return;
        }
        settingsRoot = column();
        settingsRootTab = settingsTab;
        settingsRootQuery = settingsQuery;
        body.addView(settingsRoot, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout top = column();
        top.setPadding(dp(14), 0, dp(14), dp(4));
        top.addView(label(getString(R.string.tab_settings), 23, TEXT, true));
        EditText search = field(getString(R.string.radio_search_all_tabs), settingsQuery);
        search.setBackground(shape(PANEL, PANEL, 24));
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawableTintList(ColorStateList.valueOf(DIM));
        search.setCompoundDrawablePadding(dp(10));
        search.setPadding(dp(16), dp(11), dp(16), dp(11));
        LinearLayout.LayoutParams searchSpace = new LinearLayout.LayoutParams(-1, -2);
        searchSpace.setMargins(0, dp(8), 0, dp(8));
        top.addView(search, searchSpace);
        LinearLayout tabs = row();
        for (int tab = TAB_MESHTASTIC; tab <= TAB_APP; tab++) settingsTabChip(tabs, tab);
        top.addView(tabs);
        settingsRoot.addView(top);
        settingsContent = column();
        ScrollView scroller = scroll(settingsContent);
        settingsRoot.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1));
        fillSettings();
        // A tab built again opens where the user left it, applied before the first frame.
        int tab = Math.max(0, Math.min(2, settingsTab));
        if (settingsQuery.isEmpty() && settingsScrollY[tab] > 0) {
            int y = settingsScrollY[tab];
            scrollBeforeDraw(scroller, () -> y);
        }
        scroller.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            if (settingsQuery.isEmpty()) settingsScrollY[Math.max(0, Math.min(2, settingsTab))] = y;
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                settingsQuery = s.toString();
                settingsRootQuery = settingsQuery;
                fillSettings();
            }
        });
    }

    private void settingsTabChip(LinearLayout tabs, int tab) {
        boolean chosen = tab == settingsTab && settingsQuery.trim().isEmpty();
        Wire.Network net = tabNetwork(tab);
        int[] colors = palette(net);
        int brand = colors[5];
        LinearLayout chip = row();
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(6), dp(9), dp(6), dp(9));
        chip.setBackground(ripple(shape(chosen ? colors[1] : PANEL, chosen ? brand : PANEL, 20)));
        chip.setContentDescription(getString(R.string.radio_settings_tab_desc, tabTitle(tab)));
        chip.setSelected(chosen);
        chip.setOnClickListener(v -> {
            if (!settingsQuery.trim().isEmpty()) { settingsQuery = ""; settingsTab = -1; }
            if (settingsTab < 0) { settingsTab = tab; drawPage(); }
            else openSettingsTab(tab);
        });
        ImageView logo = new ImageView(this);
        logo.setImageResource(net == null ? R.drawable.ic_mesh_emblem : networkLogo(net));
        // The protocol logos are drawn white; tint them with the protocol colour so they show on light themes too.
        if (net != null) logo.setColorFilter(networkColor(net));
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.addView(logo, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView name = label(tabTitle(tab), 13, chosen ? colors[4] : DIM, chosen);
        name.setMaxLines(1);
        name.setPadding(dp(6), 0, 0, 0);
        chip.addView(name);
        weight(tabs, chip);
    }

    /** Rows of one settings tab, or the rows of every tab that match the search. */
    private final class SettingsList {
        final LinearLayout list;
        final String query;
        final Wire.Network net;
        int count;

        SettingsList(LinearLayout list, String query, Wire.Network net) { this.list = list; this.query = query; this.net = net; }

        boolean searching() { return !query.isEmpty(); }

        void header(String title) { if (!searching()) settingsHeader(list, new ArrayList<>(), title); }

        void view(View view) { if (!searching()) list.addView(view, spaced(-2)); }

        void row(int icon, int ink, String title, String detail, boolean enabled, Runnable open) {
            if (searching() && !sortKey(title + " " + detail + " " + (net == null ? getString(R.string.radio_tab_app) : net.title))
                    .toLowerCase(PT_BR).contains(query)) return;
            count++;
            settingRow(list, net, icon, ink, title, detail, enabled, () -> inPalette(net, open));
        }
    }

    private void fillSettings() {
        if (settingsContent == null) return;
        settingsStatusShown = settingsStatusSignature();
        settingsVolatileShown = settingsVolatileSignature();
        settingsHeaders.clear();
        settingsContent.removeAllViews();
        String query = sortKey(settingsQuery.trim()).toLowerCase(PT_BR);
        View scroller = (View) settingsContent.getParent();
        int[] tabs = query.isEmpty() ? new int[]{settingsTab} : new int[]{TAB_MESHTASTIC, TAB_MESHCORE, TAB_APP};
        scroller.setBackgroundColor(query.isEmpty() ? palette(tabNetwork(settingsTab))[0] : BG);
        for (int tab : tabs) {
            Wire.Network net = tabNetwork(tab);
            inPalette(net, () -> {
                LinearLayout list = formFields();
                SettingsList entries = new SettingsList(list, query, net);
                if (!query.isEmpty()) list.addView(label(tabTitle(tab), 14, ACCENT, true));
                if (net == null) appSettingsTab(entries); else radioSettingsTab(entries, net);
                if (!query.isEmpty() && entries.count == 0) return;
                if (!query.isEmpty()) {
                    list.setBackground(shape(BG, LINE, 16));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.setMargins(dp(10), dp(4), dp(10), dp(8));
                    settingsContent.addView(list, lp);
                } else settingsContent.addView(list);
            });
        }
        if (settingsContent.getChildCount() == 0) {
            TextView none = label(getString(R.string.radio_no_setting_found), 14, DIM, false);
            none.setPadding(dp(20), dp(16), dp(20), dp(16));
            settingsContent.addView(none);
        }
    }

    private void radioSettingsTab(SettingsList entries, Wire.Network net) {
        RadioSession device = radio(net);
        boolean connected = device != null && device.ready;
        boolean meshtastic = net == Wire.Network.MESHTASTIC;
        String p = net.name() + ":";
        Hardware hw = hardware(net, device);
        if (connected) rememberRadioConfig(net, device);
        View header = radioHeader(net, device);
        if (!entries.searching()) settingsHeaders.put(net, header);
        entries.view(header);
        if (!connected && !entries.searching()) {
            String last = prefs.getString(p + "last-config", "");
            if (!last.isEmpty()) {
                LinearLayout card = card();
                card.addView(label(getString(R.string.radio_last_config_title), 14, ACCENT, true));
                card.addView(label(last, 13, DIM, false));
                card.addView(label(getString(R.string.radio_last_config_hint), 12, DIM, false));
                entries.view(card);
            }
        }

        // Only what is written to the radio, changes what it sends on the mesh, or describes its hardware.
        // How the app itself behaves with this radio (reconnection, audio relay, node list) is in Aplicativo.
        entries.header(getString(R.string.radio_header_identity));
        entries.row(R.drawable.ic_tab_contacts, TEXT, getString(R.string.radio_row_user), getString(meshtastic ? R.string.radio_row_user_detail_mt
                : R.string.radio_row_user_detail_mc), connected, () -> radioScreen(device, this::userSettings));
        // SecurityConfig and the node keys (PKC) exist from Meshtastic firmware 2.5 on.
        boolean security = !meshtastic || hw.firmware(2, 5, 0);
        entries.row(R.drawable.ic_shield, TEXT, getString(R.string.radio_row_security), !security ? getString(R.string.radio_row_security_old_firmware, hw.firmware)
                : meshtastic && !hw.show(hw.pkc) ? getString(R.string.radio_row_security_no_keys)
                : getString(R.string.radio_row_security_detail), connected && security, () -> radioScreen(device, this::securitySettings));

        entries.header(getString(R.string.radio_header_radio_mesh));
        entries.row(R.drawable.ic_antenna, TEXT, "LoRa", getString(meshtastic ? R.string.radio_row_lora_detail_mt
                : R.string.radio_row_lora_detail_mc), connected, () -> radioScreen(device, this::loraSettings));
        if (meshtastic) entries.row(R.drawable.ic_route, TEXT, getString(R.string.radio_row_hops), getString(R.string.radio_row_hops_detail,
                prefs.getInt(p + "hop-min", 1), prefs.getInt(p + "hop-max", 3)), true, () -> hopScreen(net));
        entries.row(R.drawable.ic_list, TEXT, getString(R.string.radio_row_channels), getString(R.string.radio_row_channels_detail), connected, () -> radioScreen(device, this::channelSettings));
        if (meshtastic) entries.row(R.drawable.ic_device, TEXT, getString(R.string.radio_row_role), getString(R.string.radio_row_role_detail),
                connected, () -> radioScreen(device, this::deviceSettings));
        else entries.row(R.drawable.ic_device, TEXT, getString(R.string.radio_row_adverts), getString(R.string.radio_row_adverts_detail),
                connected, () -> radioScreen(device, this::deviceSettings));
        if (!meshtastic) entries.row(R.drawable.ic_route, TEXT, getString(R.string.admin_tuning_title), getString(R.string.radio_row_tuning_detail),
                connected, () -> radioScreen(device, this::meshCoreTuning));

        // Everything about consumption in one place: the app's energy profile, the radio's own power saving and its battery.
        entries.header(getString(R.string.radio_header_energy));
        PowerPolicy.Plan plan = mesh != null ? mesh.plan(net) : PowerPolicy.Plan.load(MeshService.settings(prefs), p, false);
        entries.row(R.drawable.ic_battery, TEXT, getString(R.string.radio_row_energy_profile), getString(plan.forced
                ? R.string.radio_row_energy_profile_detail_forced : R.string.radio_row_energy_profile_detail, plan.profile.title()), true, () -> energyScreen(net));
        if (meshtastic) entries.row(R.drawable.ic_power, TEXT, getString(R.string.radio_row_saving), connected
                ? getString(hw.known && !hw.esp32 && !hw.forced ? R.string.radio_row_saving_detail_no_sleep : R.string.radio_row_saving_detail,
                getString(device.mtSection(3).number(1) != 0 ? R.string.radio_saving_mode_on : R.string.radio_saving_mode_off))
                : getString(R.string.radio_row_saving_detail_off), connected, () -> radioScreen(device, this::radioPowerSettings));
        if (hw.show(hw.battery)) {
            PowerPolicy.BatteryProfile profile = mesh != null ? mesh.batteryProfile(net) : PowerPolicy.BatteryProfile.load(MeshService.settings(prefs), p, "");
            String mismatch = mesh == null ? null : mesh.batteryMismatch(net);
            entries.row(R.drawable.ic_power, mismatch != null ? DANGER : TEXT, getString(R.string.radio_row_radio_battery), (mismatch != null ? getString(R.string.radio_battery_check_technology) + " · " : "")
                    + PowerPolicy.BatteryProfile.shortName(profile.type)
                    + (profile.custom ? String.format(Locale.getDefault(), " · %.2f–%.2f V", profile.emptyVolts(), profile.fullVolts()) : "")
                    + " · " + getString(R.string.radio_battery_minimum, prefs.getInt(p + "battery-min", 15)), true, () -> batteryScreen(net));
        }
        entries.row(R.drawable.ic_battery, TEXT, getString(R.string.radio_row_phone_battery), phoneSaverSummary(), true, this::phoneSaverScreen);

        entries.header(getString(R.string.radio_header_device));
        // MeshCore offers LED and buzzer only through firmware variables: with none, there is nothing to open.
        boolean alerts = meshtastic || !connected || !device.mcVarsRead || hw.forced
                || !mcAlertVars(device, "led").isEmpty() || !mcAlertVars(device, "buzz").isEmpty();
        entries.row(R.drawable.ic_bell, TEXT, getString(R.string.radio_row_alerts), alertsSummary(net, device, hw), connected && alerts, () -> radioScreen(device, this::deviceAlerts));
        entries.row(R.drawable.ic_gps, TEXT, getString(R.string.radio_row_position), gpsSummary(net), true, () -> positionSettings(net));

        if (meshtastic) {
            List<String> modules = new ArrayList<>();
            if (hw.module(EXCL_TELEMETRY)) modules.add(getString(R.string.radio_module_telemetry));
            if (hw.module(EXCL_STOREFORWARD)) modules.add(hw.esp32 || !hw.known || hw.forced ? "Store & Forward" : getString(R.string.radio_module_sf_unavailable));
            if (hw.module(EXCL_NEIGHBORINFO)) modules.add(getString(R.string.radio_module_neighbors));
            entries.header(getString(R.string.radio_header_modules));
            entries.row(R.drawable.ic_puzzle, TEXT, getString(R.string.radio_row_modules), modules.isEmpty() ? getString(R.string.radio_row_modules_none)
                    : String.join(", ", modules), connected && !modules.isEmpty(), () -> radioScreen(device, this::moduleSettings));
        }

        entries.header(getString(R.string.radio_header_maintenance));
        entries.row(R.drawable.ic_radar, TEXT, getString(R.string.radio_row_hardware), hw.summary(), true, () -> hardwareScreen(net));
        entries.row(R.drawable.ic_admin, DANGER, getString(R.string.admin_title), getString(meshtastic ? (hw.show(hw.shutdown) ? R.string.radio_row_admin_detail_full : R.string.radio_row_admin_detail_mt) : R.string.admin_reboot_radio),
                connected, () -> radioScreen(device, this::adminSettings));
        if (meshtastic) entries.row(R.drawable.ic_database, TEXT, getString(R.string.admin_clear_nodes), getString(R.string.radio_row_clear_nodes_detail),
                connected, () -> clearNodeDatabase(net, true));
        if (!entries.searching()) {
            TextView elsewhere = label(getString(R.string.radio_tab_elsewhere), 12, DIM, false);
            elsewhere.setPadding(dp(6), dp(14), dp(6), dp(6));
            entries.view(elsewhere);
        }
    }

    /** Card at the top of a radio tab: identity, link state, battery and the connect button. */
    private View radioHeader(Wire.Network net, RadioSession device) {
        LinearLayout card = card();
        LinearLayout top = row();
        ImageView logo = new ImageView(this);
        logo.setImageResource(networkLogo(net));
        logo.setColorFilter(networkColor(net));
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        top.addView(logo, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout copy = column();
        copy.setPadding(dp(12), 0, 0, 0);
        boolean connected = device != null && device.ready;
        String name = connected ? (device.deviceName.isEmpty() ? device.self : device.deviceName) : mesh == null ? "" : mesh.lastEndpointLabel(net);
        copy.addView(label(net.title + (name.isEmpty() ? "" : " · " + name), 16, TEXT, true));
        String model = connected ? device.model : prefs.getString(net.name() + ":last-model", "");
        String firmware = connected ? device.firmware : "";
        if (!model.isEmpty() || !firmware.isEmpty()) copy.addView(label(firmware.isEmpty() ? model : getString(R.string.radio_model_firmware, model, firmware), 12, DIM, false));
        top.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(top);
        String state;
        String waiting = mesh == null ? null : mesh.reconnectStatus(net);
        if (connected) {
            int charge = mesh == null ? -1 : mesh.batteryPercent(net);
            state = (charge >= 0 ? getString(R.string.radio_state_connected_battery, charge) : getString(R.string.radio_state_connected))
                    + (device.voltage == null ? "" : String.format(Locale.getDefault(), " · %.2f V", device.voltage));
        } else if (waiting != null) state = waiting;
        else if (device != null && !device.stopped) state = getString(R.string.radio_state_connecting);
        else state = mesh != null && mesh.autoReconnect(net) ? getString(R.string.radio_state_disconnected) : getString(R.string.radio_state_none_yet, net.title);
        TextView status = label(state, 13, connected ? ACCENT : DIM, connected);
        status.setPadding(0, dp(8), 0, 0);
        card.addView(status);
        LinearLayout buttons = row();
        if (connected) {
            weight(buttons, action(getString(R.string.radio_disconnect), false, () -> new FitDialog(this).setTitle(getString(R.string.radio_disconnect_title, net.title))
                    .setMessage(getString(R.string.radio_disconnect_message)).setNegativeButton(getString(R.string.action_cancel), null)
                    .setPositiveButton(getString(R.string.radio_disconnect), (d, i) -> { if (mesh != null) mesh.disconnect(net); drawPage(); }).show()));
        } else if (mesh != null && mesh.autoReconnect(net)) {
            weight(buttons, action(getString(R.string.radio_reconnect_now), true, () -> { mesh.reconnectNow(net); say(getString(R.string.msg_reconnecting_to, net.title)); }));
        } else {
            weight(buttons, action(getString(R.string.radio_connect_a_radio), true, () -> { network = net; openPage(4); }));
        }
        card.addView(buttons);
        return card;
    }

    // ---- Hardware detection ----

    /** What the radio has, as detected on connection and kept for when it is away. */
    private final class Hardware {
        boolean known, forced, bluetooth, wifi, usb, gps, screen, battery, shutdown, led, buzzer, vibra, pkc, esp32;
        /** Meshtastic excluded_modules bits (EXCL_*): what this firmware build left out. */
        int excluded;
        /** Firmware version as the radio reports it, kept for when it is away ("" when unknown). */
        String firmware = "";

        boolean show(boolean feature) { return forced || !known || feature; }

        /** A Meshtastic module or capability present in this firmware build (see EXCL_*). */
        boolean module(int bit) { return forced || !known || (excluded & bit) == 0; }

        /** The firmware is at least this version; an unknown version allows everything. */
        boolean firmware(int major, int minor, int patch) {
            return forced || firmware.isEmpty() || firmwareAtLeast(firmware, major, minor, patch);
        }

        int bits() {
            return (bluetooth ? 1 : 0) | (wifi ? 2 : 0) | (usb ? 4 : 0) | (gps ? 8 : 0) | (screen ? 16 : 0) | (battery ? 32 : 0) | (shutdown ? 64 : 0)
                    | (led ? 128 : 0) | (buzzer ? 256 : 0) | (vibra ? 512 : 0) | (pkc ? 1024 : 0) | (esp32 ? 2048 : 0);
        }

        void bits(int value) {
            bluetooth = (value & 1) != 0; wifi = (value & 2) != 0; usb = (value & 4) != 0; gps = (value & 8) != 0;
            screen = (value & 16) != 0; battery = (value & 32) != 0; shutdown = (value & 64) != 0;
            led = (value & 128) != 0; buzzer = (value & 256) != 0; vibra = (value & 512) != 0;
            pkc = (value & 1024) != 0; esp32 = (value & 2048) != 0;
        }

        /** Names of the modules this firmware build left out, among those the app configures. */
        List<String> missingModules() {
            List<String> names = new ArrayList<>();
            if ((excluded & EXCL_EXTNOTIF) != 0) names.add(getString(R.string.radio_module_ext_notification));
            if ((excluded & EXCL_TELEMETRY) != 0) names.add(getString(R.string.radio_module_telemetry_lc));
            if ((excluded & EXCL_STOREFORWARD) != 0) names.add("Store & Forward");
            if ((excluded & EXCL_NEIGHBORINFO) != 0) names.add(getString(R.string.radio_module_neighbors));
            if ((excluded & EXCL_BLUETOOTH) != 0) names.add("Bluetooth");
            if ((excluded & EXCL_NETWORK) != 0) names.add(getString(R.string.radio_module_network));
            return names;
        }

        String summary() {
            if (!known) return getString(R.string.radio_hw_not_detected_all_visible);
            List<String> parts = new ArrayList<>();
            if (bluetooth) parts.add("Bluetooth");
            if (wifi) parts.add("Wi-Fi");
            if (usb) parts.add("USB");
            if (gps) parts.add("GPS");
            if (screen) parts.add(getString(R.string.radio_hw_screen_lc));
            if (battery) parts.add(getString(R.string.radio_hw_battery_lc));
            if (led) parts.add("LED");
            if (buzzer) parts.add(getString(R.string.radio_hw_buzzer_lc));
            if (vibra) parts.add(getString(R.string.radio_hw_vibra_lc));
            String found = parts.isEmpty() ? getString(R.string.radio_hw_no_extras) : String.join(", ", parts);
            List<String> missing = missingModules();
            return found + (missing.isEmpty() ? "" : " · " + getString(R.string.radio_hw_out_of_firmware, String.join(", ", missing))) + (forced ? " · " + getString(R.string.radio_hw_forced) : "");
        }
    }

    /** Meshtastic DeviceMetadata.ExcludedModules bits for the modules and capabilities the app configures. */
    static final int EXCL_EXTNOTIF = 0x4, EXCL_STOREFORWARD = 0x8, EXCL_TELEMETRY = 0x20, EXCL_NEIGHBORINFO = 0x200,
            EXCL_BLUETOOTH = 0x2000, EXCL_NETWORK = 0x4000;

    /** Meshtastic boards without a screen; any other model is assumed to have one. */
    private static boolean screenless(String model) {
        String name = model.toUpperCase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "");
        for (String board : new String[]{"T1000", "RAK4631", "RAK11", "XIAO", "PROMICRO", "HT62", "WIOE5", "SENSECAP", "STATIONG1", "RPIPICO", "NRF52840DK"}) {
            if (name.contains(board)) return true;
        }
        return false;
    }

    /**
     * The radio is an ESP32 (its firmware build has Wi-Fi). Store & Forward and the light sleep of the power saving
     * mode exist only on ESP32 in the Meshtastic firmware; nRF52 and RP2040 lack them. Ethernet says nothing: the RAK
     * nRF52 builds report it for the RAK13800 module.
     */
    private static boolean esp32Radio(RadioSession device) {
        String model = device.model.toUpperCase(Locale.ROOT);
        return device.hasWifi && !model.contains("PICO") && !model.contains("RP2040");
    }

    /**
     * The primary channel uses the public default key (AQ==). With it the firmware raises telemetry to at least 30 min
     * (12 h for routers), position to 1 h and does not send the neighbor list over LoRa.
     */
    private static boolean defaultPrimaryChannel(RadioSession device) {
        byte[] channel = device.mtChannels.get(0);
        if (channel == null) return false;
        try {
            byte[] psk = Wire.Proto.parse(channel).sub(2).bytes(2);
            return psk != null && psk.length == 1 && psk[0] == 1;
        } catch (IOException | RuntimeException unreadable) { return false; }
    }

    /** Meshtastic boards that ship with a buzzer (when the config does not name its pin). */
    static boolean buzzerBoard(String model) {
        String name = model.toUpperCase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "");
        for (String board : new String[]{"TDECK", "TWATCHS3", "T1000", "STATIONG2", "SENSECAP", "WISMESHTAP", "WISMESHTAG", "TLORAPAGER", "THINKNODEM1"}) {
            if (name.contains(board)) return true;
        }
        return false;
    }

    /** Meshtastic boards whose buzzer needs PWM (passive piezo) or not (I2S speaker); null when the app does not know. */
    static Boolean pwmBoard(String model) {
        String name = model.toUpperCase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "");
        for (String board : new String[]{"WISMESHTAG", "WISMESHTAP", "T1000", "SENSECAP", "THINKNODEM1"}) if (name.contains(board)) return true;
        for (String board : new String[]{"TDECK", "TWATCHS3"}) if (name.contains(board)) return false;
        return null;
    }

    /** On/off switch in the theme colours, for the simple settings. */
    private android.widget.Switch toggle(String text) {
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setText(text);
        toggle.setTextColor(TEXT);
        toggle.setTextSize(16);
        toggle.setMinHeight(dp(48));
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, DIM}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{withAlpha(ACCENT, .45f), LINE}));
        return toggle;
    }

    private Hardware hardware(Wire.Network net, RadioSession device) {
        String p = net.name() + ":";
        Hardware hw = new Hardware();
        hw.forced = prefs.getBoolean(p + "hw-force", false);
        if (device != null && device.ready) {
            Hardware previous = new Hardware();
            previous.bits(prefs.getInt(p + "hw-bits", 0));
            String endpoint = prefs.getString(p + "endpoint", "");
            hw.known = true;
            hw.usb = endpoint.startsWith("usb");
            if (net == Wire.Network.MESHTASTIC) {
                hw.excluded = device.excludedModules;
                hw.bluetooth = device.hasBluetooth && (hw.excluded & EXCL_BLUETOOTH) == 0 || endpoint.startsWith("ble");
                // Wi-Fi settings need Wi-Fi in the build: Ethernet alone does not count (RAK nRF52 builds report it).
                hw.wifi = device.hasWifi && (hw.excluded & EXCL_NETWORK) == 0 || endpoint.startsWith("tcp");
                hw.pkc = device.hasPkc || device.publicKey.length == 32;
                hw.esp32 = esp32Radio(device);
                hw.gps = device.mtSection(2).number(13) != 2;
                hw.screen = !screenless(device.model);
                hw.shutdown = device.canShutdown || !device.metadataRead;
                Wire.Proto config = device.mtSection(1), notify = device.mtModule(3);
                // Nearly every Meshtastic board has a status LED; a buzzer or a vibration motor shows in the
                // config (buzzer_gpio, output_buzzer, I2S buzzer, output_vibra) or comes with known boards.
                hw.led = true;
                hw.buzzer = config.number(5) != 0 || notify.number(9) != 0 || notify.number(15) != 0 || buzzerBoard(device.model);
                hw.vibra = notify.number(8) != 0 || device.model.toUpperCase(Locale.ROOT).replace("-", "").contains("TWATCH");
            } else {
                hw.bluetooth = endpoint.startsWith("ble");
                hw.wifi = endpoint.startsWith("tcp");
                hw.gps = device.mcVars.containsKey("gps") || (!device.mcVarsRead && previous.gps);
                hw.led = !mcAlertVars(device, "led").isEmpty() || (!device.mcVarsRead && previous.led);
                hw.buzzer = !mcAlertVars(device, "buzz").isEmpty() || (!device.mcVarsRead && previous.buzzer);
            }
            // The voltage arrives a little after the connection: until then the last detection stands.
            hw.battery = device.voltage != null ? device.voltage > 0.5 && (device.battery == null || device.battery <= 100)
                    : device.battery != null ? device.battery <= 100 : previous.battery || !prefs.contains(p + "hw-bits");
            hw.firmware = device.firmware;
            if (hw.bits() != prefs.getInt(p + "hw-bits", -1) || !prefs.getBoolean(p + "hw-known", false)
                    || hw.excluded != prefs.getInt(p + "hw-excluded", 0) || !hw.firmware.equals(prefs.getString(p + "hw-firmware", ""))) {
                prefs.edit().putInt(p + "hw-bits", hw.bits()).putBoolean(p + "hw-known", true)
                        .putInt(p + "hw-excluded", hw.excluded).putString(p + "hw-firmware", hw.firmware).apply();
            }
        } else {
            hw.known = prefs.getBoolean(p + "hw-known", false);
            hw.bits(prefs.getInt(p + "hw-bits", 0));
            hw.excluded = prefs.getInt(p + "hw-excluded", 0);
            hw.firmware = prefs.getString(p + "hw-firmware", "");
        }
        return hw;
    }

    /** Keeps a short read-only copy of the radio's configuration for when it is disconnected. */
    private void rememberRadioConfig(Wire.Network net, RadioSession device) {
        List<String> lines = new ArrayList<>();
        if (!device.model.isEmpty()) lines.add(getString(R.string.radio_cfg_model, device.model));
        if (!device.firmware.isEmpty()) lines.add("Firmware · " + device.firmware);
        lines.add(getString(R.string.radio_cfg_node_id, device.self));
        if (net == Wire.Network.MESHTASTIC) {
            Wire.Proto lora = device.mtSection(6), config = device.mtSection(1);
            int region = lora.number(7), preset = lora.number(2);
            lines.add(getString(R.string.radio_cfg_region, LoraPlans.region(region).title(), LoraPlans.region(region).band()));
            lines.add("Preset · " + (lora.has(1) && lora.number(1) == 0 ? "manual" : LoraPlans.preset(preset).title));
            lines.add(getString(R.string.radio_cfg_power_hops, lora.number(10) <= 0 ? getString(R.string.radio_cfg_region_max) : lora.number(10) + " dBm",
                    lora.number(8) > 0 ? lora.number(8) : 3));
            int role = config.number(1);
            lines.add(getString(R.string.radio_cfg_role, role >= 0 && role < mtRoles().length ? mtRoles()[role] : String.valueOf(role)));
            lines.add(getString(R.string.radio_cfg_saving, getString(device.mtSection(3).number(1) != 0 ? R.string.radio_cfg_saving_on : R.string.radio_cfg_saving_off)));
        } else {
            lines.add(String.format(Locale.getDefault(), getString(R.string.radio_cfg_mc_radio), device.mcFrequency / 1000d,
                    java.text.NumberFormat.getNumberInstance(PT_BR).format(device.mcBandwidth()), device.mcSpreading(), device.mcCoding()));
            lines.add(getString(R.string.radio_cfg_mc_power, device.mcTxPower, device.mcMaxTxPower));
        }
        lines.add(getString(R.string.radio_cfg_channels, device.channels.size()));
        String text = String.join("\n", lines);
        String p = net.name() + ":";
        if (!text.equals(prefs.getString(p + "last-config", "")) || !device.model.equals(prefs.getString(p + "last-model", ""))) {
            prefs.edit().putString(p + "last-config", text).putString(p + "last-model", device.model).apply();
        }
    }

    private void hardwareScreen(Wire.Network net) {
        Screen screen = screen("Hardware · " + net.title);
        String p = net.name() + ":";
        RadioSession device = radio(net);
        Hardware hw = hardware(net, device);
        LinearLayout found = section(screen, getString(hw.known ? R.string.radio_hw_detected : R.string.radio_hw_not_detected));
        String[] names = {"Bluetooth", "Wi-Fi", getString(R.string.radio_hw_usb), getString(R.string.radio_hw_gps), getString(R.string.radio_hw_screen),
                getString(R.string.radio_hw_battery), getString(R.string.radio_hw_shutdown), "LED", getString(R.string.radio_hw_buzzer), getString(R.string.radio_hw_vibra)};
        boolean[] values = {hw.bluetooth, hw.wifi, hw.usb, hw.gps, hw.screen, hw.battery, hw.shutdown, hw.led, hw.buzzer, hw.vibra};
        for (int i = 0; i < names.length; i++) {
            if (net == Wire.Network.MESHCORE && (i == 4 || i == 6 || i == 9)) continue;
            found.addView(label((hw.known ? values[i] ? "✓  " : "—  " : "?  ") + names[i], 15, hw.known && values[i] ? TEXT : DIM, false));
        }
        if (net == Wire.Network.MESHTASTIC && hw.known) {
            LinearLayout build = section(screen, "Firmware");
            build.addView(label(getString(R.string.radio_hw_version, hw.firmware.isEmpty() ? getString(R.string.radio_hw_version_unknown) : hw.firmware), 15, TEXT, false));
            build.addView(label((hw.esp32 ? "✓  " : "—  ") + getString(R.string.radio_hw_esp32), 15, hw.esp32 ? TEXT : DIM, false));
            build.addView(label((hw.pkc ? "✓  " : "—  ") + getString(R.string.radio_hw_pkc), 15, hw.pkc ? TEXT : DIM, false));
            List<String> missing = hw.missingModules();
            build.addView(label(missing.isEmpty() ? getString(R.string.radio_hw_none_left_out)
                    : getString(R.string.radio_hw_left_out, String.join(", ", missing)), 13, missing.isEmpty() ? DIM : TEXT, false));
            build.addView(label(getString(R.string.radio_hw_options_hidden), 12, DIM, false));
        }
        found.addView(label(getString(net == Wire.Network.MESHTASTIC
                ? R.string.radio_hw_source_mt
                : R.string.radio_hw_source_mc), 12, DIM, false));
        LinearLayout force = section(screen, getString(R.string.radio_hw_force_title));
        CheckBox all = check(getString(R.string.radio_hw_force_all), hw.forced);
        all.setOnCheckedChangeListener((view, checked) -> prefs.edit().putBoolean(p + "hw-force", checked).apply());
        force.addView(all);
        force.addView(label(getString(R.string.radio_hw_force_hint), 12, DIM, false));
        addOption(force, action(getString(R.string.radio_hw_detect_again), false, () -> {
            prefs.edit().remove(p + "hw-bits").remove(p + "hw-known").apply();
            if (mesh != null && mesh.autoReconnect(net)) {
                mesh.reload(net);
                say(getString(R.string.radio_hw_reconnecting_to_read));
            } else say(getString(R.string.radio_hw_connect_to_detect));
            screen.dialog.dismiss();
        }));
    }

    private void settingsHeader(LinearLayout parent, List<View> headers, String title) {
        TextView header = label(title, 15, ACCENT, true);
        header.setPadding(dp(6), dp(20), 0, dp(6));
        parent.addView(header);
        headers.add(header);
    }

    private void settingRow(LinearLayout parent, Wire.Network net, int icon, int ink, String title, String detail, boolean enabled, Runnable open) {
        LinearLayout line = row();
        line.setPadding(dp(6), dp(11), dp(4), dp(11));
        line.setBackground(ripple(shape(BG, BG, 12)));
        line.setFocusable(true);
        line.setAlpha(enabled ? 1f : 0.45f);
        line.setContentDescription(title + ". " + detail);
        line.setOnClickListener(v -> {
            if (enabled) open.run();
            else say(getString(R.string.radio_connect_to_use, net == null ? "" : net.title, title));
        });
        ImageView glyph = new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(ink);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(glyph, new LinearLayout.LayoutParams(dp(26), dp(26)));
        LinearLayout copy = column();
        copy.setPadding(dp(18), 0, dp(6), 0);
        copy.addView(label(title, 16, ink, false));
        copy.addView(label(detail, 12, DIM, false));
        line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(label("›", 22, ink == TEXT ? DIM : ink, false));
        parent.addView(line);
    }
    /** Spinner items that wrap instead of being cut ("Austrália, Brasil e Nova Zelândia (ANZ 915) · 915–928 MHz"). */
    private ArrayAdapter<String> wrapping(String[] items) {
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            private View wrap(View view) {
                if (view instanceof TextView) {
                    TextView text = (TextView) view;
                    text.setSingleLine(false);
                    text.setMaxLines(3);
                    text.setEllipsize(null);
                }
                return view;
            }
            @Override public View getView(int position, View convert, android.view.ViewGroup parent) { return wrap(super.getView(position, convert, parent)); }
            @Override public View getDropDownView(int position, View convert, android.view.ViewGroup parent) {
                // Own row: the system one is forced to a single line of fixed height.
                TextView row = convert instanceof TextView && "wrap".equals(convert.getTag()) ? (TextView) convert : label("", 16, TEXT, false);
                row.setTag("wrap");
                // The chosen item stands out, since a long dialog list opens scrolled to it with nothing above in view.
                boolean chosen = parent instanceof android.widget.ListView && ((android.widget.ListView) parent).isItemChecked(position);
                row.setText(chosen ? "✓  " + getItem(position) : getItem(position));
                row.setTextColor(chosen ? ACCENT : TEXT);
                row.setTypeface(Typeface.DEFAULT, chosen ? Typeface.BOLD : Typeface.NORMAL);
                row.setBackgroundColor(chosen ? RAISED : 0);
                row.setMinHeight(dp(48));
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(10), dp(16), dp(10));
                row.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                return row;
            }
        };        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private android.widget.Spinner spinner(String description, String[] items, int selected) {
        return spinner(description, items, selected, false);
    }

    /** A list with long or many items opens as a dialog, where each one wraps over the full width. */
    private android.widget.Spinner spinner(String description, String[] items, int selected, boolean dialog) {
        android.widget.Spinner choice = new android.widget.Spinner(this, dialog ? android.widget.Spinner.MODE_DIALOG : android.widget.Spinner.MODE_DROPDOWN);
        choice.setContentDescription(description);
        choice.setPrompt(description);
        ArrayAdapter<String> adapter = wrapping(items);
        choice.setAdapter(adapter);
        choice.setSelection(Math.max(0, Math.min(items.length - 1, selected)));
        return choice;
    }

    /** Label above a control inside a settings card. */
    private void caption(LinearLayout parent, String text) {
        TextView title = label(text, 13, DIM, false);
        title.setPadding(0, dp(10), 0, 0);
        parent.addView(title);
    }

    private LinearLayout section(Screen screen, String title) {
        LinearLayout card = card();
        card.addView(label(title, 17, TEXT, true));
        screen.body.addView(card, spaced(-2));
        return card;
    }

    private Consumer<Boolean> result(String done, String failed) {
        return ok -> {
            applyingAnswer(ok, failed);
            if (!isDestroyed()) say(ok ? done : failed);
        };
    }

    /** Like result(), telling apart a refusal from no answer, which the service checks after the radio reconnects. */
    private Consumer<Boolean> result(String done, String failed, RadioSession device) {
        return ok -> {
            // Unanswered may still have been applied: the window then waits for the check after the reconnection.
            applyingAnswer(ok || device.adminUnanswered(), failed);
            if (isDestroyed()) return;
            if (!ok && device.adminUnanswered()) say(getString(R.string.radio_no_answer_check_later));
            else say(ok ? done : failed);
        };
    }

    // ---- "Salvar e aplicar": one button per screen, active only while the screen differs from what is stored ----

    /**
     * Pairs each control of a settings screen with the value stored where it takes effect: the radio's copy of its
     * configuration (re-read after a restart, so a change made on the radio itself shows up) or the app's preferences.
     */
    private final class Sync {
        private final RadioSession device;
        private final List<java.util.function.Supplier<Object>> wanted = new ArrayList<>();
        private final List<java.util.function.Function<RadioSession, Object>> stored = new ArrayList<>();
        private final List<java.util.function.BooleanSupplier> extra = new ArrayList<>();
        private boolean last = true;

        Sync(RadioSession device) { this.device = device; }

        Sync bind(java.util.function.Supplier<Object> want, java.util.function.Function<RadioSession, Object> have) {
            wanted.add(want);
            stored.add(have);
            return this;
        }

        Sync box(CheckBox box, java.util.function.Predicate<RadioSession> have) { return bind(box::isChecked, r -> have.test(r)); }

        Sync pick(android.widget.Spinner spinner, java.util.function.ToIntFunction<RadioSession> have) {
            return bind(spinner::getSelectedItemPosition, r -> Math.max(0, Math.min(spinner.getCount() - 1, have.applyAsInt(r))));
        }

        Sync num(EditText field, java.util.function.ToIntFunction<RadioSession> have) { return bind(() -> typed(field), r -> have.applyAsInt(r)); }

        Sync text(EditText field, java.util.function.Function<RadioSession, String> have) {
            return bind(() -> field.getText().toString().trim(), r -> { String v = have.apply(r); return v == null ? "" : v.trim(); });
        }

        Sync when(java.util.function.BooleanSupplier same) { extra.add(same); return this; }

        boolean inSync() {
            RadioSession r = device;
            if (device != null) {
                RadioSession live = radio(device.network);
                // While the radio reconnects (after a save that restarts it) its configuration is not known yet.
                if (live == null || !live.ready) return last;
                r = live;
            }
            try {
                for (int i = 0; i < wanted.size(); i++) {
                    if (!String.valueOf(wanted.get(i).get()).equals(String.valueOf(stored.get(i).apply(r)))) return last = false;
                }
                for (java.util.function.BooleanSupplier same : extra) if (!same.getAsBoolean()) return last = false;
                return last = true;
            } catch (RuntimeException unreadable) { return last = false; }
        }
    }

    /** A number field's value for comparisons: the number when it parses, otherwise the text as typed. */
    private static Object typed(EditText field) {
        String text = field.getText().toString().trim();
        try { return Integer.parseInt(text); } catch (NumberFormatException notNumber) { return text; }
    }

    private final class ApplyButton {
        final Button button;
        final java.util.function.BooleanSupplier inSync;
        boolean busy, applied;

        ApplyButton(Button button, java.util.function.BooleanSupplier inSync) { this.button = button; this.inSync = inSync; }

        /** Wraps the radio's answer: the button waits while it comes and shows the result. */
        Consumer<Boolean> track(Consumer<Boolean> answer) {
            busy = true;
            applied = false;
            refresh();
            return ok -> runOnUiThread(() -> {
                busy = false;
                applied = ok;
                answer.accept(ok);
                refresh();
            });
        }

        /** For values kept in the app, in effect as soon as they are saved. */
        void saved() { applied = true; refresh(); }

        void refresh() {
            boolean same = !busy && inSync.getAsBoolean();
            if (!same && !busy) applied = false;
            boolean on = !busy && !same;
            button.setEnabled(on);
            button.setAlpha(on ? 1f : 0.45f);
            button.setText(getString(busy ? R.string.radio_applying : same && applied ? R.string.radio_saved_applied : R.string.radio_save_apply));
        }
    }

    /**
     * "Salvar e aplicar": inactive while the screen matches what is stored (in the radio or in the app); a change on
     * the screen, or on the radio by other means, turns it on again. Checked twice a second while the screen is open.
     */
    private ApplyButton applyButton(LinearLayout parent, Screen screen, java.util.function.BooleanSupplier inSync, Consumer<ApplyButton> save) {
        ApplyButton[] holder = new ApplyButton[1];
        Button button = action(getString(R.string.radio_save_apply), true, () -> { if (!holder[0].busy) save.accept(holder[0]); });
        holder[0] = new ApplyButton(button, inSync);
        addOption(parent, button);
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!screen.dialog.isShowing()) return;
            holder[0].refresh();
            button.postDelayed(tick[0], 500);
        };
        holder[0].refresh();
        button.post(tick[0]);
        return holder[0];
    }

    private SeekBar percentSlider(LinearLayout fields, String title, int min, int max, int current, String unit) {
        TextView name = label(title + " · " + current + unit, 14, TEXT, false);
        fields.addView(name);
        SeekBar slider = new SeekBar(this);
        slider.setMax(max - min);
        slider.setProgress(Math.max(0, Math.min(max - min, current - min)));
        slider.setContentDescription(title);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int progress, boolean fromUser) { name.setText(title + " · " + (min + progress) + unit); }
            @Override public void onStartTrackingTouch(SeekBar view) { }
            @Override public void onStopTrackingTouch(SeekBar view) { }
        });
        fields.addView(slider);
        return slider;
    }

    private int parseNumber(EditText field, int min, int max, String what) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(getString(R.string.radio_value_between, what, min, max));
    }

    /** MeshCore writes radio parameters and applies them at once: no restart, the link stays up. */
    private void confirmMeshCore(String title, Runnable apply) {
        new FitDialog(this).setTitle(title)
                .setMessage(getString(R.string.radio_confirm_meshcore))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.map_apply), (d, i) -> apply.run()).show();
    }

    private void confirmRestart(String title, Runnable apply) {
        new FitDialog(this).setTitle(title)
                .setMessage(getString(R.string.radio_confirm_restart))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.map_apply), (d, i) -> {
                    // Every change confirmed here goes to a Meshtastic radio (set_config), which restarts to apply it.
                    Wire.Network net = Wire.Network.MESHTASTIC;
                    showApplying(net);
                    apply.run();
                    RadioSession device = radio(net);
                    // Nothing was sent (the radio had disconnected): the window has nothing to wait for.
                    if (!applyingAcked && applyingFailure == null && (device == null || !device.ready)) closeApplying();
                }).show();
    }

    // ---- "Aplicando as mudanças no rádio": a window kept open until the radio confirms a change that restarts it ----

    private AlertDialog applyingDialog;
    private Wire.Network applyingNet;
    private long applyingSince;
    private boolean applyingAcked, applyingDone;
    private String applyingFailure;
    private TextView applyingText, applyingStep;
    private ProgressBar applyingSpinner;

    /**
     * Opens the waiting window: it follows the change being written, the restart and the reconnection, and closes with
     * the check of the values the radio kept (or the reason it could not be confirmed).
     */
    private void showApplying(Wire.Network net) {
        closeApplying();
        applyingNet = net;
        applyingSince = SystemClock.elapsedRealtime();
        applyingAcked = false;
        applyingDone = false;
        applyingFailure = null;
        LinearLayout box = column();
        box.setPadding(dp(22), dp(20), dp(22), dp(6));
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        applyingSpinner = new ProgressBar(this);
        applyingSpinner.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams spin = new LinearLayout.LayoutParams(dp(32), dp(32));
        spin.setMarginEnd(dp(14));
        line.addView(applyingSpinner, spin);
        applyingText = label(getString(R.string.radio_applying_wait), 16, TEXT, true);
        applyingText.setSingleLine(false);
        applyingText.setEllipsize(null);
        line.addView(applyingText, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(line);
        applyingStep = label(getString(R.string.radio_applying_sending), 13, DIM, false);
        applyingStep.setSingleLine(false);
        applyingStep.setPadding(0, dp(12), 0, 0);
        box.addView(applyingStep);
        applyingDialog = new FitDialog(this).setView(scroll(box)).setCancelable(false)
                .setPositiveButton(getString(R.string.action_ok), (d, w) -> closeApplying())
                .setNegativeButton(getString(R.string.radio_hide), (d, w) -> closeApplying()).create();
        applyingDialog.setCanceledOnTouchOutside(false);
        applyingDialog.show();
        // "OK" only with the result; "Ocultar" only after a while, for a radio that takes long to come back.
        applyingDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE);
        applyingDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(View.GONE);
        handler.removeCallbacks(applyingTick);
        handler.postDelayed(applyingTick, 700);
    }

    /** The radio answered the write: accepted (or sent without an answer, checked later) or refused. */
    private void applyingAnswer(boolean accepted, String refused) {
        if (applyingDialog == null || !applyingDialog.isShowing() || applyingDone) return;
        if (accepted) applyingAcked = true;
        else if (applyingFailure == null) applyingFailure = refused;
    }

    private void closeApplying() {
        handler.removeCallbacks(applyingTick);
        if (applyingDialog != null && applyingDialog.isShowing()) applyingDialog.dismiss();
        applyingDialog = null;
    }

    private void finishApplying(String text, boolean ok) {
        applyingDone = true;
        applyingSpinner.setVisibility(View.GONE);
        applyingText.setText((ok ? "✓ " : "⚠ ") + text);
        applyingText.setTextColor(ok ? ACCENT : RECORDING);
        applyingStep.setVisibility(View.GONE);
        applyingDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(View.GONE);
        applyingDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
    }

    private final Runnable applyingTick = new Runnable() {
        @Override public void run() {
            if (applyingDialog == null || !applyingDialog.isShowing() || applyingDone) return;
            long elapsed = SystemClock.elapsedRealtime() - applyingSince;
            if (applyingFailure != null) { finishApplying(applyingFailure, false); return; }
            MeshService.ConfigOutcome outcome = mesh == null ? null : mesh.configOutcome(applyingNet);
            if (outcome != null && outcome.at >= applyingSince) { finishApplying(outcome.text, outcome.ok); return; }
            boolean pending = mesh != null && mesh.configPending(applyingNet);
            RadioSession device = radio(applyingNet);
            if (!applyingAcked && !pending) {
                if (elapsed > 25_000L) { finishApplying(getString(R.string.radio_applying_not_confirmed), false); return; }
                applyingStep.setText(getString(R.string.radio_applying_sending));
            } else if (device == null || !device.ready) {
                applyingStep.setText(getString(R.string.radio_applying_restarting));
            } else {
                applyingStep.setText(getString(R.string.radio_applying_checking));
            }
            if (elapsed > 6 * 60_000L) {
                finishApplying(getString(R.string.radio_applying_timeout), false);
                return;
            }
            if (elapsed > 30_000L) applyingDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(View.VISIBLE);
            handler.postDelayed(this, 700);
        }
    };

    private boolean stillReady(RadioSession device) {
        if (device != null && device.ready && radio(device.network) == device) return true;
        say(getString(R.string.radio_disconnected_reopen));
        return false;
    }

    // ---- Radio sections ----

    private void userSettings(RadioSession device) {
        Screen screen = screen(getString(R.string.cfg_user));
        boolean meshtastic = device.network == Wire.Network.MESHTASTIC;
        LinearLayout info = section(screen, device.network.title);
        info.addView(label(getString(R.string.cfg_node_id_line, device.self), 14, DIM, false));
        if (!device.model.isEmpty()) info.addView(label(getString(R.string.cfg_model_line, device.model), 14, DIM, false));
        if (!device.firmware.isEmpty()) info.addView(label("Firmware · " + device.firmware, 14, DIM, false));
        LinearLayout names = section(screen, getString(R.string.cfg_node_name));
        caption(names, meshtastic ? getString(R.string.cfg_public_name_24) : getString(R.string.cfg_advert_name_31));
        EditText longName = field(getString(R.string.contact_public_name), device.deviceName);
        names.addView(longName);
        EditText shortName = field(getString(R.string.cfg_short_name_hint), device.shortName);
        if (meshtastic) { caption(names, getString(R.string.cfg_short_name_caption)); names.addView(shortName); }
        Sync sync = new Sync(device).text(longName, r -> r.deviceName);
        if (meshtastic) sync.text(shortName, r -> r.shortName);
        applyButton(names, screen, sync::inSync, apply -> {
            String value = longName.getText().toString().trim(), small = shortName.getText().toString().trim();
            int limit = meshtastic ? 24 : 31;
            if (Wire.utf(value).length == 0 || Wire.utf(value).length > limit) { say(getString(R.string.cfg_name_limit, limit)); return; }
            if (meshtastic && Wire.utf(small).length > 4) { say(getString(R.string.cfg_short_name_limit)); return; }
            if (!stillReady(device)) return;
            device.rename(value, meshtastic ? small : null, apply.track(result(getString(R.string.cfg_name_updated), getString(R.string.cfg_not_confirmed))));
        });
    }

    private static final double[] MC_BANDWIDTHS = {7.8, 10.4, 15.6, 20.8, 31.25, 41.7, 62.5, 125, 250, 500};
    /** Manual bandwidths as LoRaConfig.bandwidth stores them (31, 62, 200, 400, 800 and 1600 stand for the fractional ones). */
    private static final int[] MT_BANDWIDTHS = {31, 62, 125, 250, 500, 200, 400, 800, 1600};

    private void setItems(android.widget.Spinner spinner, String[] items, int selected) {
        spinner.setAdapter(wrapping(items));
        spinner.setSelection(Math.max(0, Math.min(items.length - 1, selected)));
    }

    private static void onPick(android.widget.Spinner spinner, Runnable changed) {
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { changed.run(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
    }

    private static void onType(EditText field, Runnable changed) {
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) { changed.run(); }
        });
    }

    /** A decimal typed with a comma or a point; NaN when it does not parse. */
    private static double decimal(EditText field) {
        String text = field.getText().toString().trim().replace(',', '.');
        if (text.isEmpty()) return 0;
        try { return Double.parseDouble(text); } catch (NumberFormatException typing) { return Double.NaN; }
    }

    private static float storedFloat(Wire.Proto proto, int field) {
        float value = proto.has(field) ? Float.intBitsToFloat(proto.number(field)) : 0f;
        return Float.isFinite(value) ? value : 0f;
    }

    private static String floatText(float value) {
        return value == 0f ? "" : new java.math.BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    private void loraSettings(RadioSession device) {
        Screen screen = screen("LoRa");
        if (device.network == Wire.Network.MESHTASTIC) { meshtasticLora(screen, device); return; }
        LinearLayout radio = section(screen, getString(R.string.cfg_meshcore_radio));
        radio.addView(label(getString(R.string.cfg_mc_lora_intro), 13, DIM, false));
        caption(radio, getString(R.string.cfg_region_preset));
        String[] regionNames = new String[LoraPlans.MC_PRESETS.length + 1];
        regionNames[0] = getString(R.string.cfg_custom_below);
        for (int i = 0; i < LoraPlans.MC_PRESETS.length; i++) regionNames[i + 1] = LoraPlans.MC_PRESETS[i].label();
        int current = device.mcFrequency > 0 ? LoraPlans.mcPreset(device.mcFrequency / 1000d, device.mcBandwidth(), device.mcSpreading(), device.mcCoding()) : -1;
        android.widget.Spinner regionPreset = spinner(getString(R.string.cfg_region_preset), regionNames, current + 1, true);
        radio.addView(regionPreset);
        caption(radio, getString(R.string.cfg_frequency_mhz));
        EditText frequency = field(getString(R.string.cfg_frequency_in_mhz), device.mcFrequency > 0
                ? String.format(Locale.ROOT, "%.3f", device.mcFrequency / 1000d) : "");
        frequency.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        radio.addView(frequency);
        String[] widths = new String[MC_BANDWIDTHS.length];
        int width = 7;
        for (int i = 0; i < widths.length; i++) {
            widths[i] = java.text.NumberFormat.getNumberInstance(PT_BR).format(MC_BANDWIDTHS[i]) + " kHz";
            if (Math.abs(MC_BANDWIDTHS[i] - device.mcBandwidth()) < 0.2) width = i;
        }
        caption(radio, getString(R.string.contact_bandwidth));
        android.widget.Spinner bandwidth = spinner(getString(R.string.contact_bandwidth), widths, width);
        radio.addView(bandwidth);
        caption(radio, getString(R.string.cfg_spreading_sf));
        String[] factors = {"5", "6", "7", "8", "9", "10", "11", "12"};
        android.widget.Spinner spreading = spinner(getString(R.string.cfg_spreading), factors, device.mcSpreading() - 5);
        radio.addView(spreading);
        caption(radio, getString(R.string.cfg_coding_cr));
        String[] rates = {"5", "6", "7", "8"};
        android.widget.Spinner coding = spinner(getString(R.string.cfg_coding), rates, device.mcCoding() - 5);
        radio.addView(coding);
        // A preset fills the four fields; typing different values shows "Personalizado" (or the preset they match).
        boolean[] filling = {false};
        java.util.function.IntConsumer[] presetPicked = {position -> { }};
        onPick(regionPreset, () -> {
            int position = regionPreset.getSelectedItemPosition();
            presetPicked[0].accept(position);
            if (filling[0] || position == 0) return;
            LoraPlans.McPreset plan = LoraPlans.MC_PRESETS[position - 1];
            filling[0] = true;
            frequency.setText(String.format(Locale.ROOT, "%.3f", plan.frequency));
            bandwidth.setSelection(mcBandwidthIndex(plan.bandwidth));
            spreading.setSelection(plan.sf - 5);
            coding.setSelection(plan.cr - 5);
            frequency.post(() -> filling[0] = false);
        });
        Runnable matchPreset = () -> {
            if (filling[0]) return;
            double typed = decimal(frequency);
            int found = Double.isNaN(typed) ? -1 : LoraPlans.mcPreset(typed, MC_BANDWIDTHS[bandwidth.getSelectedItemPosition()],
                    spreading.getSelectedItemPosition() + 5, coding.getSelectedItemPosition() + 5);
            int now = regionPreset.getSelectedItemPosition();
            boolean same = now > 0 && LoraPlans.MC_PRESETS[now - 1].matches(typed, MC_BANDWIDTHS[bandwidth.getSelectedItemPosition()],
                    spreading.getSelectedItemPosition() + 5, coding.getSelectedItemPosition() + 5);
            if (!same && now != found + 1) { filling[0] = true; regionPreset.setSelection(found + 1); regionPreset.post(() -> filling[0] = false); }
        };
        onType(frequency, matchPreset);
        onPick(bandwidth, matchPreset);
        onPick(spreading, matchPreset);
        onPick(coding, matchPreset);
        // The board maximum the firmware reports in SELF_INFO; 20 dBm is the firmware default when it is unknown.
        int maximum = device.mcMaxTxPower > 0 ? device.mcMaxTxPower : 20;
        int shownPower = device.mcTxPower == RadioSession.MC_POWER_UNKNOWN ? maximum : device.mcTxPower;
        caption(radio, getString(R.string.cfg_tx_power_range, RadioSession.MC_POWER_MIN, maximum));
        EditText power = number(getString(R.string.cfg_power_dbm), shownPower);
        power.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        radio.addView(power);
        // Path hash size of the flood messages this radio sends (firmware protocol 10+); absent on older firmware.
        caption(radio, getString(R.string.cfg_path_hash));
        final android.widget.Spinner pathHash = device.mcPathHashKnown() ? spinner(getString(R.string.cfg_path_hash), new String[]{
                getString(R.string.cfg_path_hash_1), getString(R.string.cfg_path_hash_2), getString(R.string.cfg_path_hash_3)}, device.mcPathHashMode) : null;
        if (pathHash != null) {
            radio.addView(pathHash);
            for (int id : new int[]{R.string.cfg_path_hash_info_1, R.string.cfg_path_hash_info_2, R.string.cfg_path_hash_info_3}) {
                radio.addView(oneLine("\u2022  " + getString(id), id == R.string.cfg_path_hash_info_2 ? TEXT : DIM));
            }
            radio.addView(oneLine("\u26a0  " + getString(R.string.cfg_path_hash_old), warning()));
        } else radio.addView(label(getString(R.string.cfg_path_hash_unknown), 12, DIM, false));
        // Switching to Brazil also suggests its path hash of 2 bytes. The spinner reports its first selection when the
        // screen opens: that one is the radio's own preset, not a choice, and keeps the radio's hash.
        int[] shownPreset = {regionPreset.getSelectedItemPosition()};
        if (pathHash != null) presetPicked[0] = position -> {
            boolean changed = position != shownPreset[0];
            shownPreset[0] = position;
            if (changed && !filling[0] && position - 1 == LoraPlans.MC_BRAZIL) pathHash.setSelection(LoraPlans.BR_PATH_HASH_MODE);
        };
        Sync sync = new Sync(device)
                .bind(() -> {
                    String text = frequency.getText().toString().trim().replace(',', '.');
                    try { return (int) Math.round(Double.parseDouble(text) * 1000); } catch (NumberFormatException typing) { return text; }
                }, r -> r.mcFrequency)
                .pick(bandwidth, r -> mcBandwidthIndex(r.mcBandwidth()))
                .pick(spreading, r -> r.mcSpreading() - 5)
                .pick(coding, r -> r.mcCoding() - 5)
                .num(power, r -> r.mcTxPower == RadioSession.MC_POWER_UNKNOWN ? maximum : r.mcTxPower);
        if (pathHash != null) sync.pick(pathHash, r -> r.mcPathHashMode);
        ApplyButton formApply = applyButton(radio, screen, sync::inSync, apply -> {
            try {
                double mhz = Double.parseDouble(frequency.getText().toString().trim().replace(',', '.'));
                // Same check as the firmware (CMD_SET_RADIO_PARAMS): 150 to 2500 MHz.
                if (mhz < RadioSession.MC_FREQ_MIN || mhz > RadioSession.MC_FREQ_MAX) {
                    throw new IllegalArgumentException(getString(R.string.cfg_mc_freq_range));
                }
                int dbm = parseNumber(power, RadioSession.MC_POWER_MIN, maximum, getString(R.string.cfg_power));
                // MeshCore applies the radio parameters at once, without restarting.
                confirmMeshCore(getString(R.string.cfg_apply_lora_q), () -> {
                    if (!stillReady(device)) return;
                    Consumer<Boolean> done = apply.track(result(getString(R.string.cfg_radio_params_applied), getString(R.string.cfg_firmware_refused_params)));
                    int hashMode = pathHash == null ? -1 : pathHash.getSelectedItemPosition();
                    device.setMeshCoreRadio((int) Math.round(mhz * 1000), (int) Math.round(MC_BANDWIDTHS[bandwidth.getSelectedItemPosition()] * 1000),
                            spreading.getSelectedItemPosition() + 5, coding.getSelectedItemPosition() + 5, dbm, ok -> {
                                if (!ok || hashMode < 0) done.accept(ok); else device.setMeshCorePathHash(hashMode, done);
                            });
                });
            } catch (NumberFormatException e) { say(getString(R.string.cfg_enter_frequency)); }
            catch (IllegalArgumentException e) { say(e.getMessage()); }
        });
        // The Brazil standard on top: fills this form with the reference and applies it at once.
        Runnable fillBrazil = () -> {
            filling[0] = true;
            regionPreset.setSelection(LoraPlans.MC_BRAZIL + 1);
            LoraPlans.McPreset plan = LoraPlans.MC_PRESETS[LoraPlans.MC_BRAZIL];
            frequency.setText(String.format(Locale.ROOT, "%.3f", plan.frequency));
            bandwidth.setSelection(mcBandwidthIndex(plan.bandwidth));
            spreading.setSelection(plan.sf - 5);
            coding.setSelection(plan.cr - 5);
            power.setText(String.valueOf(Math.min(LoraPlans.BR_POWER, maximum)));
            if (pathHash != null) pathHash.setSelection(LoraPlans.BR_PATH_HASH_MODE);
            frequency.post(() -> filling[0] = false);
        };
        screen.body.addView(brazilCard(screen, device, Math.min(LoraPlans.BR_POWER, maximum), fillBrazil, formApply), 0, spaced(-2));
        screen.body.addView(repeaterCard(), spaced(-2));
    }

    /** A line of small text kept on one line: it shrinks instead of wrapping. */
    private TextView oneLine(String text, int color) {
        TextView line = label(text, 12, color, false);
        line.setPadding(0, dp(1), 0, dp(1));
        line.setSingleLine(true);
        shrinkToFit(line, 9);
        return line;
    }

    /** Amber of the warnings, readable on the light and the dark theme. */
    private int warning() { return lightTheme ? 0xffb26a00 : 0xfffbc94a; }

    private int success() { return lightTheme ? 0xff1f9a52 : 0xff67ea94; }

    /** A row of the Brazil card: the item on the left, its value (or "now → reference") on the right. */
    /**
     * A received signal strength worth showing. Meshtastic leaves 0 for "not measured" and is filtered where it is read;
     * MeshCore measures every packet, and two radios close together at full power read 0 dBm or a little above.
     */
    static boolean signalKnown(Integer rssi) { return rssi != null && rssi >= -150 && rssi <= 20; }

    /** "−8 dBm", "0 dBm", "+3 dBm". */
    static String dbm(int rssi) { return (rssi < 0 ? "\u2212" + -rssi : rssi > 0 ? "+" + rssi : "0") + " dBm"; }

    private TextView[] brazilRow(LinearLayout card, String name) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView left = label(name, 13, DIM, false), right = label("", 13, TEXT, false);
        left.setSingleLine(true);
        right.setSingleLine(true);
        right.setGravity(Gravity.END);
        row.addView(left, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -2, 1);
        rightLp.setMarginStart(dp(10));
        row.addView(right, rightLp);
        shrinkToFit(right, 9);
        View rule = new View(this);
        rule.setBackgroundColor(LINE);
        card.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
        card.addView(row);
        return new TextView[]{left, right};
    }

    /**
     * "Padrão Brasil": compares the radio with the Brazilian reference (radio, power, path hash and multiple ACKs) and
     * applies what differs in one go. Redrawn twice a second while the screen is open, so it follows the radio.
     */
    private LinearLayout brazilCard(Screen screen, RadioSession device, int power, Runnable fillForm, ApplyButton formApply) {
        LinearLayout card = card();
        card.setBackground(shape(PANEL, withAlpha(ACCENT, .55f), 17));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(getString(R.string.cfg_br_title), 17, TEXT, true);
        title.setSingleLine(true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = chip("", warning());
        head.addView(badge);
        card.addView(head);
        TextView source = label(getString(R.string.cfg_br_source), 12, DIM, false);
        source.setSingleLine(true);
        shrinkToFit(source, 9);
        card.addView(source);
        TextView[] frequency = brazilRow(card, getString(R.string.cfg_br_row_frequency));
        TextView[] modem = brazilRow(card, getString(R.string.cfg_br_row_modem));
        TextView[] txPower = brazilRow(card, getString(R.string.cfg_br_row_power));
        TextView[] hash = brazilRow(card, getString(R.string.cfg_br_row_hash));
        TextView[] acks = brazilRow(card, getString(R.string.cfg_br_row_acks));
        LoraPlans.McPreset plan = LoraPlans.MC_PRESETS[LoraPlans.MC_BRAZIL];
        Button apply = action(getString(R.string.cfg_br_apply), true, () -> confirmMeshCore(getString(R.string.cfg_br_apply_q), () -> {
            if (!stillReady(device)) return;
            fillForm.run();
            Consumer<Boolean> done = formApply.track(result(getString(R.string.cfg_br_applied), getString(R.string.cfg_br_failed)));
            Runnable multiAcks = () -> {
                if (device.mcMultiAcks == LoraPlans.BR_MULTI_ACKS) done.accept(true);
                else device.setMeshCoreOptions(device.mcManualAdd, device.mcTelemetry, device.mcLocationPolicy, LoraPlans.BR_MULTI_ACKS, done);
            };
            device.setMeshCoreRadio((int) Math.round(plan.frequency * 1000), (int) Math.round(plan.bandwidth * 1000), plan.sf, plan.cr, power, ok -> {
                if (!ok) { done.accept(false); return; }
                if (!device.mcPathHashKnown()) { multiAcks.run(); return; }
                device.setMeshCorePathHash(LoraPlans.BR_PATH_HASH_MODE, hashed -> { if (hashed) multiAcks.run(); else done.accept(false); });
            });
        }));
        addOption(card, apply);
        TextView note = label(getString(R.string.cfg_br_power_note), 11, DIM, false);
        card.addView(note);
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!screen.dialog.isShowing()) return;
            RadioSession live = radio(device.network);
            RadioSession r = live != null && live.ready ? live : device;
            int differences = 0;
            double mhz = r.mcFrequency / 1000d;
            differences += brazilValue(frequency[1], Math.abs(mhz - plan.frequency) < 0.0006,
                    r.mcFrequency > 0 ? LoraPlans.mhz(mhz) + " MHz" : getString(R.string.cfg_br_unknown), LoraPlans.mhz(plan.frequency) + " MHz");
            String wantModem = LoraPlans.mhz(plan.bandwidth) + " kHz · " + plan.sf + " · 4/" + plan.cr;
            differences += brazilValue(modem[1], Math.abs(r.mcBandwidth() - plan.bandwidth) < 0.2 && r.mcSpreading() == plan.sf && r.mcCoding() == plan.cr,
                    LoraPlans.mhz(r.mcBandwidth()) + " kHz · " + r.mcSpreading() + " · 4/" + r.mcCoding(), wantModem);
            differences += brazilValue(txPower[1], r.mcTxPower == power,
                    r.mcTxPower == RadioSession.MC_POWER_UNKNOWN ? getString(R.string.cfg_br_unknown) : r.mcTxPower + " dBm", power + " dBm");
            if (r.mcPathHashKnown()) {
                differences += brazilValue(hash[1], r.mcPathHashMode == LoraPlans.BR_PATH_HASH_MODE, bytes(r.mcPathHashMode + 1), bytes(LoraPlans.BR_PATH_HASH_MODE + 1));
            } else { hash[1].setText(getString(R.string.cfg_br_unknown)); hash[1].setTextColor(DIM); }
            differences += brazilValue(acks[1], r.mcMultiAcks == LoraPlans.BR_MULTI_ACKS,
                    getString(r.mcMultiAcks == 1 ? R.string.cfg_br_on : R.string.cfg_br_off), getString(R.string.cfg_br_on));
            int ink = differences == 0 ? success() : warning();
            badge.setText(differences == 0 ? getString(R.string.cfg_br_ok) : getResources().getQuantityString(R.plurals.cfg_br_diffs, differences, differences));
            badge.setTextColor(ink);
            badge.setBackground(shape(withAlpha(ink, lightTheme ? .10f : .14f), withAlpha(ink, lightTheme ? .10f : .14f), 10));
            boolean on = differences > 0 && !formApply.busy;
            apply.setEnabled(on);
            apply.setAlpha(on ? 1f : 0.45f);
            apply.postDelayed(tick[0], 500);
        };
        apply.post(tick[0]);
        return card;
    }

    /** Sets a Brazil row: the value with a check when it matches, otherwise "now → reference"; 1 when it differs. */
    private int brazilValue(TextView view, boolean same, String now, String wanted) {
        view.setText(same ? now + "  \u2713" : now + " \u2192 " + wanted);
        view.setTextColor(same ? success() : warning());
        return same ? 0 : 1;
    }

    private static String bytes(int count) { return count + (count == 1 ? " byte" : " bytes"); }

    /**
     * "Para repetidores": the reference's CLI commands for a repeater, to paste in its remote management (the app
     * talks to the radio connected to it, not to repeaters); the transmit delay follows the repeater's site.
     */
    private LinearLayout repeaterCard() {
        LinearLayout card = card();
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(getString(R.string.cfg_rep_title), 17, TEXT, true);
        title.setSingleLine(true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView copy = label(getString(R.string.cfg_rep_copy), 14, ACCENT, true);
        copy.setPadding(dp(12), dp(8), 0, dp(8));
        head.addView(copy);
        card.addView(head);
        card.addView(label(getString(R.string.cfg_rep_intro), 12, DIM, false));
        int[] notes = {R.string.cfg_rep_note_hash, R.string.cfg_rep_note_zero, R.string.cfg_rep_note_hours, R.string.cfg_rep_note_site,
                R.string.cfg_rep_note_test, 0, 0, R.string.cfg_rep_note_agc, R.string.cfg_rep_note_region, 0};
        LinearLayout list = column();
        card.addView(list);
        caption(card, getString(R.string.cfg_rep_site));
        LinearLayout sites = row();
        card.addView(sites);
        int[] site = {1};
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            list.removeAllViews();
            String[] commands = LoraPlans.repeaterCommands(LoraPlans.BR_TX_DELAYS[site[0]]);
            for (int i = 0; i < commands.length; i++) {
                LinearLayout line = new LinearLayout(this);
                line.setGravity(Gravity.CENTER_VERTICAL);
                TextView command = label(commands[i], 12, TEXT, false);
                command.setTypeface(Typeface.MONOSPACE);
                command.setSingleLine(true);
                shrinkToFit(command, 8);
                line.addView(command, new LinearLayout.LayoutParams(0, -2, 1));
                if (notes[i] != 0) {
                    TextView note = label(getString(notes[i]), 11, DIM, false);
                    note.setSingleLine(true);
                    note.setPadding(dp(8), 0, 0, 0);
                    line.addView(note);
                }
                View rule = new View(this);
                rule.setBackgroundColor(LINE);
                list.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
                list.addView(line);
            }
            sites.removeAllViews();
            int[] names = {R.string.cfg_rep_roof, R.string.cfg_rep_building, R.string.cfg_rep_peak};
            for (int i = 0; i < names.length; i++) {
                int chosen = i;
                weight(sites, action(getString(names[i]), i == site[0], () -> { site[0] = chosen; draw[0].run(); }));
            }
        };
        draw[0].run();
        copy.setOnClickListener(v -> copy(getString(R.string.cfg_rep_clip), String.join("\n", LoraPlans.repeaterCommands(LoraPlans.BR_TX_DELAYS[site[0]]))));
        return card;
    }

    /** use_preset as the radio keeps it: proto3 leaves a false value out, so an absent field means manual parameters. */
    private static boolean mtPreset(Wire.Proto lora) { return lora.number(1) != 0 || lora.encode().length == 0; }

    /**
     * Meshtastic LoRaConfig with every field the firmware reads: region (band, power limit and duty cycle from the
     * firmware's table), preset or manual modem, coding rate, frequency slot, fixed frequency and offset, and the
     * transmission options. The frequency shown is computed the way the firmware does (RadioInterface.cpp).
     */
    private void meshtasticLora(Screen screen, RadioSession device) {
        Wire.Proto lora = device.mtSection(6);
        Hardware hw = hardware(device.network, device);
        boolean recent = hw.firmware(2, 8, 0);

        // ---- Region ----
        LinearLayout where = section(screen, getString(R.string.cfg_region));
        where.addView(label(getString(R.string.cfg_region_intro), 12, DIM, false));
        int storedRegion = lora.number(7);
        boolean onBrazilAnz = LoraPlans.isBrazilAnz(storedRegion, mtPreset(lora), lora.number(2), lora.number(11));
        List<Integer> regionValues = new ArrayList<>();
        for (int value : LoraPlans.regionOrder()) {
            boolean allowed = LoraPlans.hasBand(value) && (value != 15 || !recent || hw.forced) && (value < 27 || value == LoraPlans.BR_ANZ || recent);
            if (value == storedRegion || allowed) regionValues.add(value);
        }
        if (!regionValues.contains(0)) regionValues.add(0, 0);
        if (!onBrazilAnz && !regionValues.contains(storedRegion) && LoraPlans.hasBand(storedRegion)) regionValues.add(storedRegion);
        String[] regionNames = new String[regionValues.size()];
        for (int i = 0; i < regionNames.length; i++) {
            LoraPlans.Region r = LoraPlans.region(regionValues.get(i));
            regionNames[i] = r.value == 0 ? getString(R.string.cfg_region_no_tx, r.title())
                    : regionValues.get(i) == LoraPlans.BR_ANZ ? r.title() + " · " + getString(R.string.plan_region_br_anz_detail) : r.title() + " · " + r.band();
        }
        android.widget.Spinner region = spinner(getString(R.string.cfg_region), regionNames,
                Math.max(0, regionValues.indexOf(onBrazilAnz ? LoraPlans.BR_ANZ : storedRegion)), true);
        where.addView(region);
        TextView limits = label("", 12, DIM, false);
        where.addView(limits);

        // ---- Modem ----
        LinearLayout modem = section(screen, "Modem");
        modem.addView(label(getString(R.string.cfg_modem_intro), 12, DIM, false));
        android.widget.Spinner mode = spinner(getString(R.string.cfg_mode), new String[]{getString(R.string.cfg_modem_preset), getString(R.string.cfg_manual_params)}, mtPreset(lora) ? 0 : 1);
        modem.addView(mode);
        LinearLayout presetBox = column();
        caption(presetBox, getString(R.string.cfg_preset_allowed));
        android.widget.Spinner preset = spinner("Preset", new String[]{""}, 0, true);
        presetBox.addView(preset);
        modem.addView(presetBox);
        LinearLayout manualBox = column();
        int storedBw = lora.number(3);
        List<Integer> widths = new ArrayList<>();
        for (int value : MT_BANDWIDTHS) widths.add(value);
        if (storedBw > 0 && !widths.contains(storedBw)) widths.add(storedBw);
        String[] widthNames = new String[widths.size()];
        for (int i = 0; i < widthNames.length; i++) {
            widthNames[i] = widths.get(i) >= 200 && widths.get(i) % 100 == 0 ? getString(R.string.cfg_khz_24ghz_only, LoraPlans.mhz(LoraPlans.manualBandwidth(widths.get(i))))
                    : LoraPlans.mhz(LoraPlans.manualBandwidth(widths.get(i))) + " kHz";
        }
        caption(manualBox, getString(R.string.contact_bandwidth));
        android.widget.Spinner bandwidth = spinner(getString(R.string.contact_bandwidth), widthNames, Math.max(0, widths.indexOf(storedBw > 0 ? storedBw : 250)));
        manualBox.addView(bandwidth);
        caption(manualBox, getString(R.string.cfg_spreading_5_12));
        String[] factors = {"5", "6", "7", "8", "9", "10", "11", "12"};
        int storedSf = lora.number(4);
        android.widget.Spinner spreading = spinner(getString(R.string.cfg_spreading), factors, (storedSf >= 5 && storedSf <= 12 ? storedSf : 11) - 5);
        manualBox.addView(spreading);
        modem.addView(manualBox);
        caption(modem, getString(R.string.cfg_coding_preset_caption));
        int[] codingValues = {0, 5, 6, 7, 8};
        String[] codingNames = {getString(R.string.cfg_default), "4/5", "4/6", "4/7", "4/8"};
        int storedCr = lora.number(5);
        int crPosition = 0;
        for (int i = 0; i < codingValues.length; i++) if (codingValues[i] == storedCr) crPosition = i;
        android.widget.Spinner coding = spinner(getString(R.string.cfg_coding), codingNames, crPosition);
        modem.addView(coding);

        // ---- Frequency slot ----
        LinearLayout slotBox = section(screen, getString(R.string.contact_frequency));
        slotBox.addView(label(getString(R.string.cfg_slot_intro), 12, DIM, false));
        caption(slotBox, getString(R.string.cfg_frequency_slot));
        android.widget.Spinner slot = spinner(getString(R.string.cfg_frequency_slot), new String[]{""}, 0, true);
        slotBox.addView(slot);
        caption(slotBox, getString(R.string.cfg_fixed_freq_caption));
        EditText override = field(getString(R.string.cfg_fixed_freq_hint), floatText(storedFloat(lora, 14)));
        override.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        slotBox.addView(override);
        caption(slotBox, getString(R.string.cfg_offset_caption));
        EditText offset = field(getString(R.string.cfg_offset_hint), floatText(storedFloat(lora, 6)));
        offset.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        slotBox.addView(offset);
        TextView inUse = label("", 15, ACCENT, true);
        inUse.setPadding(0, dp(10), 0, 0);
        slotBox.addView(inUse);

        // ---- Transmission ----
        LinearLayout radio = section(screen, getString(R.string.cfg_transmission));
        caption(radio, getString(R.string.cfg_hop_limit));
        String[] hops = {"1", "2", "3", "4", "5", "6", "7"};
        android.widget.Spinner hop = spinner(getString(R.string.cfg_hop_limit), hops, (lora.has(8) && lora.number(8) > 0 ? lora.number(8) : 3) - 1);
        radio.addView(hop);
        caption(radio, getString(R.string.cfg_tx_power_region));
        EditText power = number(getString(R.string.cfg_power_dbm), lora.number(10));
        radio.addView(power);
        CheckBox transmit = check(getString(R.string.cfg_lora_tx_on), !lora.has(9) || lora.number(9) != 0);
        CheckBox duty = check(getString(R.string.cfg_ignore_duty), lora.number(12) != 0);
        CheckBox boosted = check(getString(R.string.cfg_boosted_rx), lora.number(13) != 0);
        CheckBox fan = check(getString(R.string.cfg_fan_off), lora.number(15) != 0);
        CheckBox ignoreMqtt = check(getString(R.string.cfg_ignore_mqtt), lora.number(104) != 0);
        CheckBox okToMqtt = check(getString(R.string.cfg_ok_to_mqtt), lora.number(105) != 0);
        for (CheckBox box : new CheckBox[]{transmit, duty, boosted, fan, ignoreMqtt, okToMqtt}) radio.addView(box);

        // ---- Live recomputation: presets the region allows, slots of the band, frequency in use ----
        int[][] presetValues = {new int[0]};
        int[][] slotValues = {new int[0]};
        boolean[] first = {true};
        java.util.function.IntSupplier regionChoice = () -> regionValues.get(Math.max(0, Math.min(regionValues.size() - 1, region.getSelectedItemPosition())));
        java.util.function.IntSupplier regionValue = () -> LoraPlans.region(regionChoice.getAsInt()).value;
        java.util.function.IntSupplier presetValue = () -> presetValues[0].length == 0 ? lora.number(2)
                : presetValues[0][Math.max(0, Math.min(presetValues[0].length - 1, preset.getSelectedItemPosition()))];
        java.util.function.IntSupplier slotValue = () -> slotValues[0].length == 0 ? 0
                : slotValues[0][Math.max(0, Math.min(slotValues[0].length - 1, slot.getSelectedItemPosition()))];
        java.util.function.DoubleSupplier bwNow = () -> mode.getSelectedItemPosition() == 0
                ? LoraPlans.preset(presetValue.getAsInt()).bandwidth(LoraPlans.region(regionValue.getAsInt()).wideLora)
                : LoraPlans.manualBandwidth(widths.get(bandwidth.getSelectedItemPosition()));
        Runnable[] rebuildSlots = new Runnable[1];
        Runnable showFrequency = () -> {
            LoraPlans.Region r = LoraPlans.region(regionValue.getAsInt());
            double fixed = decimal(override), shift = decimal(offset);
            if (Double.isNaN(shift)) shift = 0;
            String text;
            if (!Double.isNaN(fixed) && fixed > 0) text = getString(R.string.cfg_freq_in_use_fixed, LoraPlans.mhz(fixed + shift));
            else if (r.value == 0) text = getString(R.string.cfg_no_region);
            else {
                double bw = bwNow.getAsDouble();
                int count = LoraPlans.slots(r, bw);
                String name = mode.getSelectedItemPosition() == 0 ? LoraPlans.preset(presetValue.getAsInt()).name : "Custom";
                int used = LoraPlans.slot(r, bw, slotValue.getAsInt(), device.channels.getOrDefault(0, ""), name);
                text = getString(R.string.cfg_freq_in_use_slot, LoraPlans.mhz(LoraPlans.slotFrequency(r, bw, used - 1) + shift), used, count,
                        LoraPlans.mhz(bw));
            }
            inUse.setText(text);
        };
        rebuildSlots[0] = () -> {
            LoraPlans.Region r = LoraPlans.region(regionValue.getAsInt());
            double bw = bwNow.getAsDouble();
            int count = LoraPlans.slots(r, bw);
            int keep = first[0] ? lora.number(11) : slotValue.getAsInt();
            String name = mode.getSelectedItemPosition() == 0 ? LoraPlans.preset(presetValue.getAsInt()).name : "Custom";
            int auto = LoraPlans.slot(r, bw, 0, device.channels.getOrDefault(0, ""), name);
            int total = Math.min(count, 400);
            int extra = keep > total ? 1 : 0;
            int[] values = new int[total + 1 + extra];
            String[] names = new String[values.length];
            values[0] = 0;
            names[0] = count == 0 ? getString(R.string.language_auto) : getString(R.string.cfg_auto_slot, auto, LoraPlans.mhz(LoraPlans.slotFrequency(r, bw, auto - 1)));
            for (int i = 1; i <= total; i++) {
                values[i] = i;
                names[i] = getString(R.string.cfg_slot_line, i, LoraPlans.mhz(LoraPlans.slotFrequency(r, bw, i - 1)));
            }
            if (extra == 1) { values[total + 1] = keep; names[total + 1] = getString(R.string.cfg_slot_out_of_band, keep); }
            slotValues[0] = values;
            int position = 0;
            for (int i = 0; i < values.length; i++) if (values[i] == keep) position = i;
            setItems(slot, names, position);
            showFrequency.run();
        };
        Runnable rebuildPresets = () -> {
            LoraPlans.Region r = LoraPlans.region(regionValue.getAsInt());
            int keep = presetValue.getAsInt();
            List<Integer> allowed = new ArrayList<>();
            for (int value : LoraPlans.presetsOf(r.profile)) {
                // Very Long Slow is deprecated since 2.6.5 and Long Slow since 2.7.
                boolean gone = value == 2 && hw.firmware(2, 6, 5) && !hw.forced || value == 1 && hw.firmware(2, 7, 0) && !hw.forced;
                if (!gone || first[0] && value == lora.number(2)) allowed.add(value);
            }
            if (first[0] && !allowed.contains(lora.number(2))) allowed.add(lora.number(2));
            if (!allowed.contains(keep)) keep = allowed.contains(r.defaultPreset) ? r.defaultPreset : allowed.get(0);
            int[] values = new int[allowed.size()];
            String[] names = new String[values.length];
            int position = 0;
            for (int i = 0; i < values.length; i++) {
                LoraPlans.Preset item = LoraPlans.preset(allowed.get(i));
                values[i] = item.value;
                String entry = item.title + " · " + item.detail(r.wideLora);
                if (item.value == r.defaultPreset) entry = getString(R.string.cfg_preset_region_default, entry);
                if (item.deprecated) entry = getString(R.string.cfg_preset_deprecated, entry);
                names[i] = entry;
                if (item.value == keep) position = i;
            }
            presetValues[0] = values;
            setItems(preset, names, position);
            limits.setText(r.value == 0 ? getString(R.string.cfg_choose_region) : r.audio() ? r.limits()
                    : getString(R.string.cfg_limits_no_voice, r.limits()));
        };
        rebuildPresets.run();
        presetBox.setVisibility(mode.getSelectedItemPosition() == 0 ? View.VISIBLE : View.GONE);
        manualBox.setVisibility(mode.getSelectedItemPosition() == 1 ? View.VISIBLE : View.GONE);
        rebuildSlots[0].run();
        first[0] = false;
        // Listeners after the first build, so setting the lists up does not count as a change.
        region.post(() -> {
            onPick(region, () -> {
                if (regionChoice.getAsInt() == LoraPlans.BR_ANZ) {
                    // The Brazilian default fills the modem and the slot too: Long Fast by preset, slot 20.
                    mode.setSelection(0);
                    presetBox.setVisibility(View.VISIBLE);
                    manualBox.setVisibility(View.GONE);
                    rebuildPresets.run();
                    for (int i = 0; i < presetValues[0].length; i++) if (presetValues[0][i] == LoraPlans.BR_ANZ_PRESET) preset.setSelection(i);
                    rebuildSlots[0].run();
                    for (int i = 0; i < slotValues[0].length; i++) if (slotValues[0][i] == LoraPlans.BR_ANZ_SLOT) slot.setSelection(i);
                    showFrequency.run();
                    return;
                }
                rebuildPresets.run(); rebuildSlots[0].run();
            });
            onPick(preset, rebuildSlots[0]);
            onPick(mode, () -> {
                presetBox.setVisibility(mode.getSelectedItemPosition() == 0 ? View.VISIBLE : View.GONE);
                manualBox.setVisibility(mode.getSelectedItemPosition() == 1 ? View.VISIBLE : View.GONE);
                rebuildSlots[0].run();
            });
            onPick(bandwidth, rebuildSlots[0]);
            onPick(slot, showFrequency);
        });
        onType(override, showFrequency);
        onType(offset, showFrequency);

        java.util.function.Function<EditText, Object> floatWanted = field -> {
            double value = decimal(field);
            return Double.isNaN(value) ? field.getText().toString() : (Object) Float.floatToIntBits((float) value);
        };
        Sync sync = new Sync(device)
                .bind(regionValue::getAsInt, r -> r.mtSection(6).number(7))
                .bind(() -> mode.getSelectedItemPosition() == 0, r -> mtPreset(r.mtSection(6)))
                .bind(presetValue::getAsInt, r -> r.mtSection(6).number(2))
                .bind(() -> mode.getSelectedItemPosition() == 0 ? -1 : widths.get(bandwidth.getSelectedItemPosition()),
                        r -> mtPreset(r.mtSection(6)) ? -1 : r.mtSection(6).number(3))
                .bind(() -> mode.getSelectedItemPosition() == 0 ? -1 : spreading.getSelectedItemPosition() + 5,
                        r -> mtPreset(r.mtSection(6)) ? -1 : r.mtSection(6).number(4))
                .bind(() -> codingValues[coding.getSelectedItemPosition()], r -> r.mtSection(6).number(5))
                .bind(slotValue::getAsInt, r -> r.mtSection(6).number(11))
                .bind(() -> floatWanted.apply(override), r -> Float.floatToIntBits(storedFloat(r.mtSection(6), 14)))
                .bind(() -> floatWanted.apply(offset), r -> Float.floatToIntBits(storedFloat(r.mtSection(6), 6)))
                .pick(hop, r -> (r.mtSection(6).has(8) && r.mtSection(6).number(8) > 0 ? r.mtSection(6).number(8) : 3) - 1)
                .num(power, r -> r.mtSection(6).number(10))
                .box(transmit, r -> !r.mtSection(6).has(9) || r.mtSection(6).number(9) != 0)
                .box(duty, r -> r.mtSection(6).number(12) != 0)
                .box(boosted, r -> r.mtSection(6).number(13) != 0)
                .box(fan, r -> r.mtSection(6).number(15) != 0)
                .box(ignoreMqtt, r -> r.mtSection(6).number(104) != 0)
                .box(okToMqtt, r -> r.mtSection(6).number(105) != 0);
        applyButton(radio, screen, sync::inSync, apply -> {
            int dbm;
            double fixed = decimal(override), shift = decimal(offset);
            try {
                dbm = parseNumber(power, 0, 36, getString(R.string.cfg_power));
                if (Double.isNaN(fixed) || fixed != 0 && (fixed < 100 || fixed > 3000)) throw new IllegalArgumentException(getString(R.string.cfg_fixed_freq_invalid));
                if (Double.isNaN(shift) || Math.abs(shift) >= 1) throw new IllegalArgumentException(getString(R.string.cfg_offset_invalid));
            } catch (IllegalArgumentException e) { say(e.getMessage()); return; }
            boolean usePreset = mode.getSelectedItemPosition() == 0;
            confirmRestart(getString(R.string.cfg_apply_lora_q), () -> {
                if (!stillReady(device)) return;
                Wire.Proto changes = new Wire.Proto().value(1, usePreset ? 1 : 0).value(2, presetValue.getAsInt())
                        .value(5, codingValues[coding.getSelectedItemPosition()]).fixed(6, Float.floatToIntBits((float) shift))
                        .value(7, regionValue.getAsInt()).value(8, hop.getSelectedItemPosition() + 1)
                        .value(9, transmit.isChecked() ? 1 : 0).value(10, dbm).value(11, slotValue.getAsInt())
                        .value(12, duty.isChecked() ? 1 : 0).value(13, boosted.isChecked() ? 1 : 0)
                        .fixed(14, Float.floatToIntBits((float) fixed)).value(15, fan.isChecked() ? 1 : 0)
                        .value(104, ignoreMqtt.isChecked() ? 1 : 0).value(105, okToMqtt.isChecked() ? 1 : 0);
                int[] fields = usePreset ? new int[]{1, 2, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 104, 105}
                        : new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 104, 105};
                if (!usePreset) changes.value(3, widths.get(bandwidth.getSelectedItemPosition())).value(4, spreading.getSelectedItemPosition() + 5);
                device.setMeshtasticConfig(6, changes, fields, apply.track(result(getString(R.string.cfg_lora_updated), getString(R.string.cfg_not_confirmed), device)));
            });
        });
    }
    private static int mcBandwidthIndex(double khz) {
        for (int i = 0; i < MC_BANDWIDTHS.length; i++) if (Math.abs(MC_BANDWIDTHS[i] - khz) < 0.2) return i;
        return 7;
    }

    private static final String MC_PUBLIC_KEY = "8b3387e9c5cdea6ac9e5edbaa115cd72";

    private void channelSettings(RadioSession device) {
        Screen screen = screen(getString(R.string.chat_section_channels));
        renderChannels(device, screen.body);
    }

    private void renderChannels(RadioSession device, LinearLayout content) {
        content.removeAllViews();
        boolean meshtastic = device.network == Wire.Network.MESHTASTIC;
        content.addView(label(meshtastic ? getString(R.string.cfg_channels_intro_mt)
                : getString(R.string.cfg_channels_intro_mc), 13, DIM, false));
        // MeshCore: as many slots as DEVICE_INFO reports (MAX_GROUP_CHANNELS), the same ones read at connection.
        int slots = meshtastic ? 8 : Math.max(1, Math.min(device.maxChannels == 0 ? 8 : device.maxChannels, 40));
        LinearLayout list = card();
        list.setPadding(dp(4), dp(4), dp(4), dp(4));
        content.addView(list, spaced(-2));
        for (int index = 0; index < slots; index++) {
            int slot = index;
            String name = device.channels.get(index);
            boolean active = name != null || (!meshtastic && index == 0 && device.mcSecrets.containsKey(0));
            if (meshtastic && device.mtChannels.containsKey(index)) {
                try { active = Wire.Proto.parse(device.mtChannels.get(index)).number(3) != 0; } catch (IOException ignored) { }
            }
            String title = name == null || name.isEmpty() ? (index == 0 ? defaultChannelName(device.network, device) : getString(R.string.chat_channel_number, index)) : name;
            LinearLayout line = row();
            line.setPadding(dp(10), dp(10), dp(10), dp(10));
            line.setBackground(ripple(shape(PANEL, PANEL, 12)));
            line.addView(label(Integer.toString(index), 15, DIM, true), new LinearLayout.LayoutParams(dp(30), -2));
            LinearLayout copy = column();
            copy.addView(label(active ? title : getString(R.string.cfg_channel_free), 16, active ? TEXT : DIM, false));
            copy.addView(label(!active ? getString(R.string.cfg_channel_tap_create) : index == 0 ? getString(R.string.cfg_channel_primary) : getString(R.string.cfg_channel_secondary), 12, DIM, false));
            line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(label("›", 22, DIM, false));
            boolean enabled = active;
            line.setOnClickListener(v -> editChannel(device, slot, enabled, content));
            list.addView(line);
        }
    }

    private void editChannel(RadioSession device, int index, boolean active, LinearLayout content) {
        boolean meshtastic = device.network == Wire.Network.MESHTASTIC;
        String name = "";
        byte[] key = new byte[0];
        if (meshtastic) {
            try {
                byte[] raw = device.mtChannels.get(index);
                if (raw != null) {
                    Wire.Proto settings = Wire.Proto.parse(raw).sub(2);
                    name = Wire.str(settings.bytes(3));
                    key = settings.bytes(2);
                }
            } catch (IOException ignored) { }
        } else {
            name = device.channels.getOrDefault(index, "");
            key = device.mcSecrets.getOrDefault(index, new byte[0]);
        }
        LinearLayout fields = formFields();
        fields.addView(label(meshtastic ? getString(R.string.cfg_channel_help_mt)
                : getString(R.string.cfg_channel_help_mc), 13, DIM, false));
        EditText title = field(getString(R.string.cfg_channel_name), name);
        EditText secret = field(meshtastic ? getString(R.string.cfg_key_base64) : getString(R.string.cfg_key_hex),
                key.length == 0 ? "" : meshtastic ? java.util.Base64.getEncoder().encodeToString(key) : Wire.hex(key, 0, key.length));
        addOption(fields, title);
        addOption(fields, secret);
        addOption(fields, action(getString(R.string.cfg_random_key), false, () -> {
            byte[] random = new byte[meshtastic ? 32 : 16];
            new java.security.SecureRandom().nextBytes(random);
            secret.setText(meshtastic ? java.util.Base64.getEncoder().encodeToString(random) : Wire.hex(random, 0, random.length));
        }));
        if (index == 0) addOption(fields, action(getString(R.string.cfg_public_default_key), false, () -> secret.setText(meshtastic ? "AQ==" : MC_PUBLIC_KEY)));
        CheckBox enabled = check(getString(R.string.cfg_channel_active), active || index == 0);
        if (index == 0) enabled.setEnabled(false);
        addOption(fields, enabled);
        new FitDialog(this).setTitle(getString(R.string.chat_channel_number, index)).setView(scroll(fields)).setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.action_save), (d, i) -> {
                    try {
                        String text = secret.getText().toString().trim();
                        byte[] value = meshtastic ? java.util.Base64.getDecoder().decode(text) : Wire.fromHex(text.toLowerCase(Locale.ROOT));
                        if (!enabled.isChecked()) value = meshtastic ? new byte[0] : new byte[16];
                        else if (meshtastic ? !(value.length == 1 || value.length == 16 || value.length == 32) : value.length != 16) {
                            throw new IllegalArgumentException(meshtastic ? getString(R.string.cfg_key_size_mt) : getString(R.string.cfg_key_size_mc));
                        }
                        String channelName = title.getText().toString().trim();
                        if (Wire.utf(channelName).length > (meshtastic ? 11 : 31)) throw new IllegalArgumentException(getString(R.string.cfg_name_too_long));
                        if (!meshtastic && enabled.isChecked() && channelName.isEmpty()) throw new IllegalArgumentException(getString(R.string.cfg_channel_needs_name));
                        if (!stillReady(device)) return;
                        device.setChannel(index, channelName, value, enabled.isChecked(), ok -> {
                            if (isDestroyed()) return;
                            say(ok ? getString(R.string.cfg_channel_saved) : getString(R.string.cfg_channel_not_confirmed));
                            if (ok) renderChannels(device, content);
                        });
                    } catch (IllegalArgumentException e) { say(e.getMessage() == null ? getString(R.string.cfg_invalid_key) : e.getMessage()); }
                }).show();
    }

    private void securitySettings(RadioSession device) {
        Screen screen = screen(getString(R.string.cfg_security));
        LinearLayout keys = section(screen, getString(R.string.cfg_node_keys));
        Hardware hw = hardware(device.network, device);
        if (device.network == Wire.Network.MESHTASTIC && !hw.show(hw.pkc)) {
            keys.addView(label(getString(R.string.cfg_no_pkc), 13, DIM, false));
        } else if (device.publicKey.length == 32) {
            TextView key = label(Wire.hex(device.publicKey, 0, 32), 13, TEXT, false);
            key.setTextIsSelectable(true);
            keys.addView(key);
            ContactLink myself = new ContactLink(device.network, device.self, device.deviceName, device.publicKey);
            addOption(keys, action(getString(R.string.cfg_key_copy_share_qr), false, () -> showKey(myself)));
        } else keys.addView(label(getString(R.string.contact_key_not_yet), 13, DIM, false));
        if (device.network != Wire.Network.MESHTASTIC || hw.show(hw.pkc)) addOption(keys, action(getString(R.string.cfg_reveal_private_key), false, () -> revealPrivateKey(device)));
        keys.addView(label(getString(R.string.cfg_identity_note), 12, DIM, false));
        if (device.network != Wire.Network.MESHTASTIC) { meshCorePin(screen, device); return; }
        if (hw.module(EXCL_BLUETOOTH) && hw.show(hw.bluetooth)) meshtasticPin(screen, device);
        Wire.Proto security = device.mtSection(8);
        LinearLayout access = section(screen, getString(R.string.cfg_radio_access));
        CheckBox serial = check(getString(R.string.cfg_serial_console), !security.has(5) || security.number(5) != 0);
        CheckBox legacy = check(getString(R.string.cfg_legacy_admin), security.number(8) != 0);
        access.addView(serial);
        access.addView(legacy);
        if (security.number(4) != 0) access.addView(label(getString(R.string.cfg_managed_mode), 13, RECORDING, false));
        Sync sync = new Sync(device).box(serial, r -> !r.mtSection(8).has(5) || r.mtSection(8).number(5) != 0)
                .box(legacy, r -> r.mtSection(8).number(8) != 0);
        applyButton(access, screen, sync::inSync, apply -> confirmRestart(getString(R.string.cfg_apply_security_q), () -> {
            if (!stillReady(device)) return;
            device.setMeshtasticConfig(8, new Wire.Proto().value(5, serial.isChecked() ? 1 : 0).value(8, legacy.isChecked() ? 1 : 0),
                    new int[]{5, 8}, apply.track(result(getString(R.string.cfg_security_updated), getString(R.string.cfg_not_confirmed), device)));
        }));
    }

    /** Meshtastic roles (Config.DeviceConfig.Role) in enum order, in the app language. */
    private String[] mtRoles() {
        return new String[]{getString(R.string.cfg_role_client), getString(R.string.cfg_role_client_mute), getString(R.string.cfg_role_router), getString(R.string.cfg_role_router_client),
                getString(R.string.cfg_role_repeater), getString(R.string.cfg_role_tracker), getString(R.string.cfg_role_sensor), "TAK",
                getString(R.string.cfg_role_client_hidden), getString(R.string.cfg_role_lost_found), getString(R.string.cfg_role_tak_tracker),
                getString(R.string.cfg_role_router_late), getString(R.string.cfg_role_client_base)};
    }

    /**
     * Roles this firmware accepts (Config.DeviceConfig.Role): Roteador-cliente is deprecated since 2.3.15 and
     * Repetidor since 2.7.11; Cliente base (12) is offered from 2.7 on.
     */
    private Choices roleChoices(Hardware hw, int current) {
        return new Choices(mtRoles(), current, role -> role == 3 ? !hw.firmware(2, 3, 15) || hw.forced
                : role == 4 ? !hw.firmware(2, 7, 11) || hw.forced
                : role != 12 || hw.firmware(2, 7, 0));
    }


    /** Roles the firmware treats as router for its interval floors: Roteador, Repetidor, Roteador tardio. */
    private static boolean isRouterRole(int role) { return role == 2 || role == 4 || role == 11; }

    /** Firmware floors (Default.h): node announcement every hour at most, neighbor list every 4 h. */
    private static final int MIN_NODEINFO_MINUTES = 60, MIN_NEIGHBOR_MINUTES = 240;

    /** Meshtastic rebroadcast modes (Config.DeviceConfig.RebroadcastMode) in enum order, in the app language. */
    private String[] mtRebroadcast() {
        return new String[]{getString(R.string.cfg_rebroadcast_all), getString(R.string.cfg_rebroadcast_all_skip), getString(R.string.cfg_rebroadcast_local),
                getString(R.string.cfg_rebroadcast_known), getString(R.string.cfg_rebroadcast_none), getString(R.string.cfg_rebroadcast_core)};
    }

    private void deviceSettings(RadioSession device) {
        boolean meshtastic = device.network == Wire.Network.MESHTASTIC;
        Screen screen = screen(meshtastic ? getString(R.string.cfg_mesh_role) : getString(R.string.cfg_adverts_contacts));
        if (meshtastic) {
            Wire.Proto config = device.mtSection(1);
            LinearLayout node = section(screen, getString(R.string.cfg_mesh_role));
            caption(node, getString(R.string.cfg_node_role));
            Hardware hw = hardware(device.network, device);
            Choices roles = roleChoices(hw, config.number(1));
            android.widget.Spinner role = spinner(getString(R.string.cfg_node_role), roles.names, roles.position(config.number(1)));
            node.addView(role);
            node.addView(label(hw.firmware.isEmpty() ? getString(R.string.cfg_role_hint)
                    : getString(R.string.cfg_role_hint_firmware, hw.firmware), 12, DIM, false));
            caption(node, getString(R.string.cfg_rebroadcast));
            // "Todos, sem decodificar" only served the Repetidor role, deprecated since 2.7.11.
            Choices modes = new Choices(mtRebroadcast(), config.number(6), mode -> mode != 1 || !hw.firmware(2, 7, 11) || hw.forced);
            android.widget.Spinner rebroadcast = spinner(getString(R.string.cfg_rebroadcast), modes.names, modes.position(config.number(6)));
            node.addView(rebroadcast);
            caption(node, getString(R.string.cfg_nodeinfo_interval, MIN_NODEINFO_MINUTES));
            EditText nodeInfo = number(getString(R.string.cfg_minutes), config.number(7) > 0 ? Math.max(MIN_NODEINFO_MINUTES, config.number(7) / 60) : 180);
            node.addView(nodeInfo);
            node.addView(label(getString(R.string.cfg_nodeinfo_floor), 12, DIM, false));
            Sync sync = new Sync(device).pick(role, r -> roles.position(r.mtSection(1).number(1))).pick(rebroadcast, r -> modes.position(r.mtSection(1).number(6)))
                    .num(nodeInfo, r -> r.mtSection(1).number(7) > 0 ? Math.max(MIN_NODEINFO_MINUTES, r.mtSection(1).number(7) / 60) : 180);
            applyButton(screen.body, screen, sync::inSync, apply -> {
                int minutes;
                try { minutes = parseNumber(nodeInfo, MIN_NODEINFO_MINUTES, 1440, getString(R.string.cfg_announce_interval)); }
                catch (IllegalArgumentException e) { say(e.getMessage()); return; }
                confirmRestart(getString(R.string.cfg_apply_role_q), () -> {
                    if (!stillReady(device)) return;
                    device.setMeshtasticConfig(1, new Wire.Proto().value(1, roles.value(role))
                            .value(6, modes.value(rebroadcast)).value(7, minutes * 60), new int[]{1, 6, 7},
                            apply.track(result(getString(R.string.cfg_role_updated), getString(R.string.cfg_not_confirmed), device)));
                });
            });
            return;
        }
        LinearLayout options = section(screen, getString(R.string.cfg_contacts_adverts));
        CheckBox manual = check(getString(R.string.cfg_manual_add), (device.mcManualAdd & 1) != 0);
        CheckBox location = check(getString(R.string.cfg_location_in_adverts), device.mcLocationPolicy != 0);
        options.addView(manual);
        options.addView(location);
        options.addView(label(getString(R.string.cfg_location_auto_note), 12, DIM, false));
        Sync sync = new Sync(device).box(manual, r -> (r.mcManualAdd & 1) != 0).box(location, r -> r.mcLocationPolicy != 0);
        applyButton(options, screen, sync::inSync, apply -> {
            if (!stillReady(device)) return;
            // Bit 0 is "manual add" for the firmware; the other bits are kept as the radio has them.
            device.setMeshCoreOptions((device.mcManualAdd & ~1) | (manual.isChecked() ? 1 : 0), device.mcTelemetry, location.isChecked() ? 1 : 0,
                    apply.track(result(getString(R.string.cfg_prefs_saved), getString(R.string.cfg_firmware_refused_change))));
        });
        meshCoreAutoAdd(screen, device);
        LinearLayout advert = section(screen, getString(R.string.cfg_advert_now));
        advert.addView(label(getString(R.string.cfg_advert_now_note), 13, DIM, false));
        addOption(advert, action(getString(R.string.cfg_send_advert_now), false, () -> {
            if (stillReady(device)) device.discoverNodes(result(getString(R.string.cfg_advert_sent), getString(R.string.cfg_advert_not_sent)));
        }));
    }

    /** Meshtastic power config written to the radio: power saving and shutdown on battery. */
    private void radioPowerSettings(RadioSession device) {
        Screen screen = screen(getString(R.string.cfg_radio_saving));
        Wire.Proto power = device.mtSection(3);
        LinearLayout energy = section(screen, getString(R.string.cfg_radio_energy));
        CheckBox saving = check(getString(R.string.cfg_power_saving_check), power.number(1) != 0);
        energy.addView(saving);
        energy.addView(label(getString(R.string.cfg_power_saving_note), 12, DIM, false));
        if (!esp32Radio(device)) energy.addView(label(getString(R.string.cfg_no_light_sleep), 12, ACCENT, false));
        caption(energy, getString(R.string.cfg_shutdown_caption));
        // Rounded up: a value under a minute (30 s) must not show as 0, which reads as "never".
        EditText shutdown = number(getString(R.string.cfg_minutes), (power.number(2) + 59) / 60);
        energy.addView(shutdown);
        Sync sync = new Sync(device).box(saving, r -> r.mtSection(3).number(1) != 0).num(shutdown, r -> (r.mtSection(3).number(2) + 59) / 60);
        applyButton(screen.body, screen, sync::inSync, apply -> {
            int off;
            try { off = parseNumber(shutdown, 0, 10080, getString(R.string.cfg_shutdown)); }
            catch (IllegalArgumentException e) { say(e.getMessage()); return; }
            confirmRestart(getString(R.string.cfg_apply_saving_q), () -> {
                if (!stillReady(device)) return;
                device.setMeshtasticConfig(3, new Wire.Proto().value(1, saving.isChecked() ? 1 : 0).value(2, off * 60), new int[]{1, 2},
                        apply.track(result(getString(R.string.cfg_saving_updated), getString(R.string.cfg_not_confirmed), device)));
            });
        });
        shutdownCheck(screen, device);
    }

    /**
     * "O rádio desliga sozinho": the radio settings that make a Meshtastic radio turn itself off with a charged
     * battery, read from the radio, with a warning on each one that can do it.
     */
    private void shutdownCheck(Screen screen, RadioSession device) {
        LinearLayout box = section(screen, getString(R.string.cfg_turns_off_q));
        box.addView(label(getString(R.string.cfg_turns_off_intro), 12, DIM, false));
        Wire.Proto power = device.mtSection(3), config = device.mtSection(1);
        int problems = 0;
        int after = power.number(2);
        problems += checkLine(box, after > 0, getString(R.string.cfg_shutdown_after, after == 0 ? getString(R.string.map_never) : after < 60 ? after + " s" : after / 60 + " min" + (after % 60 == 0 ? "" : " " + after % 60 + " s")),
                getString(R.string.cfg_shutdown_after_detail));
        int role = config.number(1);
        boolean sleeper = role == 5 || role == 6 || role == 9 || role == 10;
        boolean saving = power.number(1) != 0;
        problems += checkLine(box, saving, saving ? getString(R.string.cfg_saving_mode_on) : getString(R.string.cfg_saving_mode_off),
                power.number(7) > 0 ? getString(R.string.cfg_saving_detail_light, power.number(7)) : getString(R.string.cfg_saving_detail));
        String[] roleNames = mtRoles();
        problems += checkLine(box, sleeper && saving, getString(R.string.cfg_role_line, roleNames[Math.max(0, Math.min(roleNames.length - 1, role))]),
                getString(R.string.cfg_sleeper_detail));
        float multiplier = power.has(3) ? Float.intBitsToFloat(power.number(3)) : 0f;
        problems += checkLine(box, multiplier != 0f, multiplier == 0f ? getString(R.string.cfg_adc_default)
                        : getString(R.string.cfg_adc_manual, String.format(PT_BR, "%.3f", multiplier)),
                getString(R.string.cfg_adc_detail));
        Double volts = device.voltage;
        problems += checkLine(box, volts != null && volts > 0 && volts < 3.4, volts == null ? getString(R.string.cfg_voltage_unknown)
                        : getString(R.string.cfg_voltage_now, String.format(PT_BR, "%.2f V", volts)),
                getString(R.string.cfg_voltage_detail));
        box.addView(label(problems == 0 ? getString(R.string.cfg_no_shutdown_setting) : getString(R.string.cfg_fix_marked), 12, problems == 0 ? DIM : RECORDING, false));
        if (after > 0) addOption(box, action(getString(R.string.cfg_never_off_battery), false, () -> confirmRestart(getString(R.string.cfg_never_off_battery_q), () -> {
            if (!stillReady(device)) return;
            device.setMeshtasticConfig(3, new Wire.Proto().value(2, 0), new int[]{2},
                    result(getString(R.string.cfg_never_off_done), getString(R.string.cfg_not_confirmed), device));
        })));
        if (multiplier != 0f) addOption(box, action(getString(R.string.cfg_adc_reset), false, () -> confirmRestart(getString(R.string.cfg_adc_reset_q), () -> {
            if (!stillReady(device)) return;
            device.setMeshtasticConfig(3, new Wire.Proto().fixed(3, 0), new int[]{3},
                    result(getString(R.string.cfg_adc_reset_done), getString(R.string.cfg_not_confirmed), device));
        })));
    }

    private int checkLine(LinearLayout box, boolean warn, String title, String detail) {
        box.addView(label((warn ? "⚠ " : "✓ ") + title, 14, warn ? RECORDING : TEXT, warn));
        if (warn) {
            TextView why = label(detail, 12, DIM, false);
            why.setPadding(dp(20), 0, 0, dp(4));
            box.addView(why);
        }
        return warn ? 1 : 0;
    }

    // ---- Avisos no dispositivo: LED, buzzer and vibration of the radio itself ----------------------------

    /** DeviceConfig.BuzzerMode (field 13, since_firmware 2.7.0 in the protobufs), in enum order. */
    private String[] mtBuzzerModes() {
        return new String[]{getString(R.string.cfg_buzzer_all), getString(R.string.cfg_buzzer_off), getString(R.string.cfg_buzzer_notifications),
                getString(R.string.cfg_buzzer_system), getString(R.string.cfg_buzzer_dm)};
    }

    /** True when a Meshtastic firmware string ("2.6.11.60ec05e") is at least major.minor. */
    static boolean firmwareAtLeast(String firmware, int major, int minor) { return firmwareAtLeast(firmware, major, minor, 0); }

    /** True when a Meshtastic firmware string ("2.6.11.60ec05e") is at least major.minor.patch. */
    static boolean firmwareAtLeast(String firmware, int major, int minor, int patch) {
        String[] parts = firmware.split("\\.");
        try {
            int a = Integer.parseInt(parts[0].replaceAll("\\D", ""));
            int b = parts.length > 1 ? Integer.parseInt(parts[1].replaceAll("\\D", "")) : 0;
            int c = parts.length > 2 && !parts[2].replaceAll("\\D", "").isEmpty() ? Integer.parseInt(parts[2].replaceAll("\\D", "")) : 0;
            return a != major ? a > major : b != minor ? b > minor : c >= patch;
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException unknown) { return false; }
    }

    /**
     * The choices of a settings list that this firmware accepts, keeping the enum value of each: deprecated or
     * not-yet-existing values are left out, except the one the radio uses now, so the screen never hides it.
     */
    private static final class Choices {
        final String[] names;
        final int[] values;

        Choices(String[] all, int current, java.util.function.IntPredicate allowed) {
            List<Integer> kept = new ArrayList<>();
            for (int i = 0; i < all.length; i++) if (i == current || allowed.test(i)) kept.add(i);
            names = new String[kept.size()];
            values = new int[kept.size()];
            for (int i = 0; i < values.length; i++) { values[i] = kept.get(i); names[i] = all[values[i]]; }
        }

        /** Position in the list of an enum value; values outside it fall on the first choice. */
        int position(int value) {
            for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
            return 0;
        }

        int value(android.widget.Spinner spinner) { return values[Math.max(0, Math.min(values.length - 1, spinner.getSelectedItemPosition()))]; }
    }

    /** MeshCore firmware variables that switch a LED or a buzzer, by name. */
    private static List<String> mcAlertVars(RadioSession device, String kind) {
        List<String> names = new ArrayList<>();
        for (String name : device.mcVars.keySet()) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (kind.equals("led") ? lower.contains("led") : lower.contains("buzz") || lower.contains("beep")) names.add(name);
        }
        return names;
    }

    private static boolean varOn(String value) {
        String v = value.trim().toLowerCase(Locale.ROOT);
        return !(v.isEmpty() || v.equals("0") || v.equals("off") || v.equals("false") || v.equals("no")); // chave interna
    }

    private String alertsSummary(Wire.Network net, RadioSession device, Hardware hw) {
        if (device == null || !device.ready) return getString(net == Wire.Network.MESHTASTIC ? R.string.alert_summary_off_mt : R.string.alert_summary_off_mc);
        if (net == Wire.Network.MESHTASTIC) {
            Wire.Proto config = device.mtSection(1);
            String led = getString(config.number(12) != 0 ? R.string.alert_led_no_heartbeat : R.string.alert_led_pulsing);
            if (!hw.module(EXCL_EXTNOTIF) && !(hw.show(hw.buzzer) && hw.firmware(2, 7, 0))) return getString(R.string.alert_summary_no_extnotif, led);
            if (!hw.show(hw.buzzer)) return getString(R.string.alert_summary_no_buzzer, led);
            String buzzer = firmwareAtLeast(device.firmware, 2, 7) ? mtBuzzerModes()[Math.max(0, Math.min(4, config.number(13)))].toLowerCase(getResources().getConfiguration().getLocales().get(0))
                    : device.mtModule(3).number(11) != 0 ? getString(R.string.alert_buzzer_on_messages) : getString(R.string.alert_buzzer_silent);
            return getString(R.string.alert_summary_buzzer, led, buzzer);
        }
        if (!device.mcVarsRead) return getString(R.string.alert_summary_reading);
        boolean any = !mcAlertVars(device, "led").isEmpty() || !mcAlertVars(device, "buzz").isEmpty();
        return any ? getString(R.string.alert_summary_firmware) : getString(R.string.alert_not_supported);
    }

    private void deviceAlerts(RadioSession device) {
        if (device.network == Wire.Network.MESHCORE) { meshCoreAlerts(device); return; }
        Screen screen = screen(getString(R.string.alert_screen_title));
        Hardware hw = hardware(device.network, device);
        Wire.Proto config = device.mtSection(1), notify = device.mtModule(3);
        boolean modes = hw.firmware(2, 7, 0);
        // Message alerts (LED, buzzer, vibration, melody) belong to the External Notification module, which some builds
        // leave out; the heartbeat LED and the buzzer mode are device settings and stay.
        boolean extnotif = hw.module(EXCL_EXTNOTIF);

        // The boxes below hold exactly the values that go to the radio (as before); the simple switches of the main
        // section only read and write these boxes, so nothing changes in what is saved.
        CheckBox heartbeat = check(getString(R.string.alert_heartbeat_check), config.number(12) == 0);
        CheckBox ledMessage = check(getString(R.string.alert_led_message), notify.number(5) != 0);
        CheckBox ledBell = check(getString(R.string.alert_led_bell), notify.number(6) != 0);
        android.widget.Spinner mode = spinner(getString(R.string.alert_buzzer_sounds), mtBuzzerModes(), config.number(13));
        CheckBox buzzMessage = check(getString(R.string.alert_buzz_message), notify.number(11) != 0);
        CheckBox buzzBell = check(getString(R.string.alert_buzz_bell), notify.number(13) != 0);
        CheckBox vibeMessage = check(getString(R.string.alert_vibe_message), notify.number(10) != 0);
        CheckBox vibeBell = check(getString(R.string.alert_vibe_bell), notify.number(12) != 0);
        CheckBox pwm = check(getString(R.string.alert_pwm_check), notify.number(7) != 0);
        boolean showLed = extnotif && hw.show(hw.led), showSound = extnotif && hw.show(hw.buzzer), showVibra = extnotif && hw.show(hw.vibra);

        // Tested on a WisMesh Tag (2.7.26): with PWM on, the firmware plays its ringtone for any message alert,
        // the LED one included. With no buzzer option checked, PWM goes off so the LED only blinks; it comes
        // back as it was when a buzzer option is checked again.
        String pwmParked = "pwm-parked:" + device.network.name() + ":" + device.self;
        Boolean boardPwm = pwmBoard(device.model);
        boolean[] pwmWanted = {boardPwm != null ? boardPwm : notify.number(7) != 0 || prefs.getBoolean(pwmParked, false)
                || hw.show(hw.buzzer) && notify.number(9) == 0 && notify.number(15) == 0};
        TextView pwmNote = label("", 12, DIM, false);
        Runnable pwmFollow = () -> {
            boolean sound = buzzMessage.isChecked() || buzzBell.isChecked();
            if (!sound && pwm.isEnabled()) pwmWanted[0] = pwm.isChecked();
            pwm.setEnabled(sound);
            pwm.setChecked(sound && pwmWanted[0]);
            boolean bellOnly = sound && !buzzMessage.isChecked() && pwm.isChecked() && ledMessage.isChecked();
            pwmNote.setText(bellOnly ? getString(R.string.alert_pwm_note_bell)
                    : getString(R.string.alert_pwm_note_off));
            pwmNote.setVisibility(!sound || bellOnly ? View.VISIBLE : View.GONE);
        };
        pwm.setOnCheckedChangeListener((view, on) -> { if (pwm.isEnabled()) pwmWanted[0] = on; pwmNote.post(pwmFollow); });

        // Melody (AdminMessage ringtone) and "play N times", which the firmware does as "repeat until read" seconds.
        EditText nag = number(getString(R.string.alert_seconds), notify.number(14));
        EditText ring = field(getString(R.string.alert_rtttl_hint), device.ringtone == null ? "" : device.ringtone);
        ring.setTypeface(android.graphics.Typeface.MONOSPACE);
        ring.setTextSize(13);
        ring.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        String[] melodyNames = java.util.Arrays.copyOf(Rtttl.presetNames(), Rtttl.PRESETS.length + 1);
        melodyNames[melodyNames.length - 1] = getString(R.string.alert_melody_custom);
        android.widget.Spinner melody = spinner(getString(R.string.alert_melody), melodyNames, melodyNames.length - 1);
        // First choice: the app's default, a brief alert of MeshService.ALERT_SECONDS; then "play N times".
        String[] timesNames = {getString(R.string.alert_times_brief, MeshService.ALERT_SECONDS),
                getResources().getQuantityString(R.plurals.alert_times, 1, 1), getResources().getQuantityString(R.plurals.alert_times, 2, 2),
                getResources().getQuantityString(R.plurals.alert_times, 3, 3), getResources().getQuantityString(R.plurals.alert_times, 5, 5),
                getResources().getQuantityString(R.plurals.alert_times, 10, 10), getString(R.string.alert_times_custom)};
        int[] timesValues = {0, 1, 2, 3, 5, 10};
        android.widget.Spinner times = spinner(getString(R.string.alert_play_melody), timesNames, timesNames.length - 1);
        TextView melodyInfo = label("", 12, DIM, false);
        boolean[] quiet = {false};
        Runnable melodyShow = () -> {
            String text = ring.getText().toString().trim();
            int ms = Rtttl.millis(text);
            int seconds;
            try { seconds = Integer.parseInt(nag.getText().toString().trim()); } catch (NumberFormatException e) { seconds = 0; }
            quiet[0] = true;
            int preset = Rtttl.preset(text);
            melody.setSelection(preset >= 0 ? preset : melodyNames.length - 1);
            int match = timesNames.length - 1;
            if (seconds == MeshService.ALERT_SECONDS) match = 0;
            else for (int i = 1; i < timesValues.length; i++) if (ms > 0 && Rtttl.repeatSeconds(text, timesValues[i]) == seconds) match = i;
            times.setSelection(match);
            quiet[0] = false;
            if (text.isEmpty()) melodyInfo.setText(device.ringtone == null ? getString(R.string.alert_melody_reading) : getString(R.string.alert_melody_none));
            else if (ms < 0) {
                String why;
                try { Rtttl.parse(text); why = ""; } catch (IllegalArgumentException e) { why = e.getMessage(); }
                melodyInfo.setText(getString(R.string.alert_melody_invalid_warn, why));
            } else melodyInfo.setText(getResources().getQuantityString(R.plurals.alert_melody_info, Rtttl.timesIn(text, seconds),
                    ms / 1000.0, seconds, Rtttl.timesIn(text, seconds))
                    + (Wire.utf(text).length > Rtttl.MAX_BYTES ? " " + getString(R.string.alert_melody_over, Rtttl.MAX_BYTES) : ""));
        };
        melody.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (quiet[0] || position >= Rtttl.PRESETS.length) return;
                ring.setText(Rtttl.PRESETS[position]);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        times.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (quiet[0] || position >= timesValues.length) return;
                int seconds = position == 0 ? MeshService.ALERT_SECONDS : Rtttl.repeatSeconds(ring.getText().toString().trim(), timesValues[position]);
                if (seconds > 0) nag.setText(String.valueOf(seconds));
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        TextWatcher melodyWatch = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { melodyShow.run(); }
        };
        ring.addTextChangedListener(melodyWatch);
        nag.addTextChangedListener(melodyWatch);
        Button listen = action(getString(R.string.alert_listen_phone), false, () -> playMelody(ring.getText().toString().trim()));
        if (device.ringtone == null) {
            device.requestRingtone();
            // The answer comes as an admin packet; fill the field once if the user has not typed meanwhile.
            int[] tries = {0};
            Runnable wait = new Runnable() {
                @Override public void run() {
                    if (isDestroyed() || !ring.isAttachedToWindow() && tries[0] > 2) return;
                    if (device.ringtone != null) {
                        if (ring.getText().toString().trim().isEmpty()) ring.setText(device.ringtone);
                        melodyShow.run();
                    } else if (++tries[0] < 20) handler.postDelayed(this, 500);
                    else melodyShow.run();
                }
            };
            handler.postDelayed(wait, 500);
        }
        EditText duration = number(getString(R.string.alert_milliseconds), notify.number(2) > 0 ? notify.number(2) : 1000);

        // ---- Main section: one switch per output the radio has, "urgent only", heartbeat LED ----
        LinearLayout main = section(screen, getString(R.string.alert_radio_alerts));
        List<android.widget.Switch> outputs = new ArrayList<>();
        List<CheckBox[]> pairs = new ArrayList<>();
        android.widget.Switch urgent = toggle(getString(R.string.alert_urgent_only));
        TextView custom = label(getString(R.string.alert_custom_see_advanced), 14, ACCENT, true);
        custom.setPadding(0, dp(6), 0, dp(6));
        boolean[] syncing = {false};
        // "Only urgent" with every output off cannot be read from the boxes: the switch keeps the user's choice.
        boolean[] urgentWanted = {false};
        Runnable fromBoxes = () -> {
            if (syncing[0]) return;
            syncing[0] = true;
            boolean anyMessage = false, anyBell = false;
            for (CheckBox[] pair : pairs) { anyMessage |= pair[0].isChecked(); anyBell |= pair[1].isChecked(); }
            boolean urgentMode = anyMessage ? false : anyBell || urgentWanted[0];
            if (anyMessage || anyBell) urgentWanted[0] = urgentMode;
            // Simple means: each output on for message and bell together (or bell only, in urgent mode), or off.
            boolean simple = true;
            for (CheckBox[] pair : pairs) simple &= urgentMode ? !pair[0].isChecked() : pair[0].isChecked() == pair[1].isChecked();
            urgent.setChecked(urgentMode);
            for (int i = 0; i < outputs.size(); i++) {
                CheckBox[] pair = pairs.get(i);
                outputs.get(i).setChecked(urgentMode ? pair[1].isChecked() : pair[0].isChecked() && pair[1].isChecked());
                outputs.get(i).setEnabled(simple);
                outputs.get(i).setAlpha(simple ? 1f : .45f);
            }
            urgent.setEnabled(simple);
            urgent.setAlpha(simple ? 1f : .45f);
            custom.setVisibility(simple ? View.GONE : View.VISIBLE);
            syncing[0] = false;
        };
        Runnable boxChanged = () -> { pwmFollow.run(); fromBoxes.run(); };
        for (CheckBox box : new CheckBox[]{ledMessage, ledBell, buzzMessage, buzzBell, vibeMessage, vibeBell}) {
            box.setOnCheckedChangeListener((view, on) -> boxChanged.run());
        }

        if (extnotif) {
            caption(main, getString(R.string.alert_on_message));
            String[] titles = {getString(R.string.alert_sound), "LED", getString(R.string.alert_vibration)};
            boolean[] shown = {showSound, showLed, showVibra};
            CheckBox[][] boxes = {{buzzMessage, buzzBell}, {ledMessage, ledBell}, {vibeMessage, vibeBell}};
            for (int i = 0; i < titles.length; i++) {
                if (!shown[i]) continue;
                android.widget.Switch output = toggle(titles[i]);
                CheckBox[] pair = boxes[i];
                output.setOnCheckedChangeListener((view, on) -> {
                    if (syncing[0]) return;
                    syncing[0] = true;
                    pair[0].setChecked(on && !urgent.isChecked());
                    pair[1].setChecked(on);
                    syncing[0] = false;
                    boxChanged.run();
                });
                outputs.add(output);
                pairs.add(pair);
                main.addView(output);
            }
            if (outputs.isEmpty()) main.addView(label(getString(R.string.alert_no_outputs), 13, DIM, false));
            else {
                urgent.setOnCheckedChangeListener((view, on) -> {
                    if (syncing[0]) return;
                    urgentWanted[0] = on;
                    syncing[0] = true;
                    for (int i = 0; i < outputs.size(); i++) {
                        if (!outputs.get(i).isChecked()) continue;
                        pairs.get(i)[0].setChecked(!on);
                        pairs.get(i)[1].setChecked(true);
                    }
                    syncing[0] = false;
                    boxChanged.run();
                });
                main.addView(urgent);
                main.addView(label(getString(R.string.alert_urgent_help),
                        12, DIM, false));
                main.addView(custom);
            }
            if (!hw.show(hw.buzzer)) main.addView(label(getString(R.string.alert_no_buzzer_detected), 12, DIM, false));
        } else {
            caption(main, getString(R.string.alert_on_message));
            main.addView(label(getString(modes && hw.show(hw.buzzer) ? R.string.alert_no_extnotif_buzzer : R.string.alert_no_extnotif),
                    13, DIM, false));
        }
        caption(main, getString(R.string.alert_heartbeat_led));
        main.addView(heartbeat);
        main.addView(label(getString(R.string.alert_heartbeat_help), 12, DIM, false));

        // ---- Avançado: collapsed; every setting of the radio, as before ----
        LinearLayout advancedCard = card();
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(label(getString(R.string.alert_advanced), 17, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = label("▸", 18, DIM, false);
        header.addView(arrow);
        header.setMinimumHeight(dp(40));
        header.setBackground(ripple(shape(0, 0, 10)));
        advancedCard.addView(header);
        LinearLayout advanced = column();
        advanced.setVisibility(View.GONE);
        advancedCard.addView(advanced);
        Runnable toggleAdvanced = () -> {
            boolean open = advanced.getVisibility() != View.VISIBLE;
            advanced.setVisibility(open ? View.VISIBLE : View.GONE);
            arrow.setText(open ? "▾" : "▸");
            header.setContentDescription(getString(open ? R.string.alert_advanced_collapse_desc : R.string.alert_advanced_expand_desc));
        };
        header.setContentDescription(getString(R.string.alert_advanced_expand_desc));
        header.setOnClickListener(v -> toggleAdvanced.run());
        custom.setOnClickListener(v -> {
            if (advanced.getVisibility() != View.VISIBLE) toggleAdvanced.run();
            advancedCard.post(() -> advancedCard.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, advancedCard.getWidth(), advancedCard.getHeight()), false));
        });

        if (extnotif) {
            caption(advanced, getString(R.string.alert_message_bell_separate));
            if (showLed) { advanced.addView(ledMessage); advanced.addView(ledBell); }
            if (showSound) { advanced.addView(buzzMessage); advanced.addView(buzzBell); }
            if (showVibra) { advanced.addView(vibeMessage); advanced.addView(vibeBell); }
            advanced.addView(label(getString(R.string.alert_bell_help), 12, DIM, false));
        }
        if (hw.show(hw.buzzer) && modes) {
            caption(advanced, getString(R.string.alert_buzzer_sounds));
            advanced.addView(mode);
            advanced.addView(label(getString(R.string.alert_buzzer_mode_help), 12, DIM, false));
        } else if (showSound) {
            advanced.addView(label(getString(R.string.alert_buzzer_mode_old_fw), 12, DIM, false));
        }
        if (showSound) {
            caption(advanced, getString(R.string.alert_buzzer_melody));
            advanced.addView(melody);
            advanced.addView(ring);
            addOption(advanced, listen);
            caption(advanced, getString(R.string.alert_play_melody));
            advanced.addView(times);
            advanced.addView(melodyInfo);
            advanced.addView(label(getString(R.string.alert_melody_volume_help),
                    12, DIM, false));

            caption(advanced, getString(R.string.alert_pwm_caption));
            advanced.addView(pwm);
            advanced.addView(pwmNote);
            advanced.addView(label(boardPwm == null
                    ? getString(R.string.alert_pwm_unknown_model)
                    : getString(boardPwm ? R.string.alert_pwm_model_passive : R.string.alert_pwm_model_i2s, device.model),
                    12, DIM, false));
            advanced.addView(label(getString(R.string.alert_pwm_warning),
                    12, RECORDING, false));
        }
        // Without the module the alert timings have nothing to drive: they are built but not shown.
        LinearLayout timing = extnotif ? advanced : card();
        caption(timing, getString(R.string.alert_signal_duration));
        timing.addView(duration);
        caption(timing, getString(R.string.alert_alert_duration, MeshService.ALERT_SECONDS));
        timing.addView(nag);
        timing.addView(label(getString(R.string.alert_duration_help), 12, DIM, false));
        timing.addView(label(getString(R.string.alert_extnotif_help), 12, DIM, false));
        if (advanced.getChildCount() > 0) screen.body.addView(advancedCard, spaced(-2));

        pwm.setEnabled(buzzMessage.isChecked() || buzzBell.isChecked());
        pwmFollow.run();
        melodyShow.run();
        fromBoxes.run();

        Sync sync = new Sync(device).box(heartbeat, r -> r.mtSection(1).number(12) == 0)
                .box(ledMessage, r -> r.mtModule(3).number(5) != 0).box(ledBell, r -> r.mtModule(3).number(6) != 0)
                .box(buzzMessage, r -> r.mtModule(3).number(11) != 0).box(buzzBell, r -> r.mtModule(3).number(13) != 0)
                .box(pwm, r -> r.mtModule(3).number(7) != 0)
                .box(vibeMessage, r -> r.mtModule(3).number(10) != 0).box(vibeBell, r -> r.mtModule(3).number(12) != 0)
                .num(duration, r -> r.mtModule(3).number(2) > 0 ? r.mtModule(3).number(2) : 1000)
                .num(nag, r -> r.mtModule(3).number(14))
                .text(ring, r -> r.ringtone == null ? ring.getText().toString() : r.ringtone);
        if (modes) sync.pick(mode, r -> r.mtSection(1).number(13));
        applyButton(screen.body, screen, sync::inSync, apply -> {
            int ms, repeat;
            try {
                ms = parseNumber(duration, 50, 60_000, getString(R.string.alert_what_duration));
                repeat = parseNumber(nag, 0, 3600, getString(R.string.alert_what_repeat));
            } catch (IllegalArgumentException e) { say(e.getMessage()); return; }
            String song = ring.getText().toString().trim();
            boolean newSong = !song.isEmpty() && !song.equals(device.ringtone == null ? "" : device.ringtone.trim());
            if (newSong) {
                try { Rtttl.parse(song); } catch (IllegalArgumentException e) { say(getString(R.string.alert_melody_invalid, e.getMessage())); return; }
                if (Wire.utf(song).length > Rtttl.MAX_BYTES) { say(getString(R.string.alert_melody_too_long, Rtttl.MAX_BYTES)); return; }
            }
            boolean any = ledMessage.isChecked() || ledBell.isChecked() || buzzMessage.isChecked() || buzzBell.isChecked()
                    || vibeMessage.isChecked() || vibeBell.isChecked();
            confirmRestart(getString(R.string.alert_confirm_apply), () -> {
                if (!stillReady(device)) return;
                // PWM switched off only because no sound option is checked comes back on with them.
                prefs.edit().putBoolean(pwmParked, !pwm.isEnabled() && pwmWanted[0]).apply();
                List<Consumer<Consumer<Boolean>>> steps = new ArrayList<>();
                if (newSong && extnotif) steps.add(done -> device.setRingtone(song, done));
                Wire.Proto device1 = new Wire.Proto().value(12, heartbeat.isChecked() ? 0 : 1);
                if (modes) device1.value(13, mode.getSelectedItemPosition());
                int[] deviceFields = modes ? new int[]{12, 13} : new int[]{12};
                steps.add(done -> device.setMeshtasticConfig(1, device1, deviceFields, done));
                if (extnotif) steps.add(done -> device.setMeshtasticModule(3, new Wire.Proto().value(1, any ? 1 : 0).value(2, ms)
                        .value(5, ledMessage.isChecked() ? 1 : 0).value(6, ledBell.isChecked() ? 1 : 0).value(7, pwm.isChecked() ? 1 : 0)
                        .value(10, vibeMessage.isChecked() ? 1 : 0).value(11, buzzMessage.isChecked() ? 1 : 0)
                        .value(12, vibeBell.isChecked() ? 1 : 0).value(13, buzzBell.isChecked() ? 1 : 0).value(14, repeat),
                        new int[]{1, 2, 5, 6, 7, 10, 11, 12, 13, 14}, done));
                device.meshtasticTransaction(steps, apply.track(result(getString(R.string.alert_updated_restart), getString(R.string.alert_not_confirmed), device)));
            });
        });
    }

    /** MeshCore has no standard LED/buzzer command: only firmware variables with those names can be switched. */
    private void meshCoreAlerts(RadioSession device) {
        Screen screen = screen(getString(R.string.alert_screen_title));
        List<String> leds = mcAlertVars(device, "led"), buzzers = mcAlertVars(device, "buzz");
        if (leds.isEmpty() && buzzers.isEmpty()) {
            LinearLayout none = section(screen, getString(R.string.alert_not_supported));
            none.addView(label(device.mcVarsRead
                    ? (device.mcVars.isEmpty() ? getString(R.string.alert_mc_no_control)
                    : getString(R.string.alert_mc_no_control_vars, String.join(", ", device.mcVars.keySet())))
                    : getString(R.string.alert_mc_reading), 13, DIM, false));
            none.addView(label(getString(R.string.alert_mc_future), 12, DIM, false));
            CheckBox led = check(getString(R.string.alert_notification_led), false), buzzer = check(getString(R.string.alert_buzzer), false);
            led.setEnabled(false);
            buzzer.setEnabled(false);
            none.addView(led);
            none.addView(buzzer);
            return;
        }
        List<String> names = new ArrayList<>(leds);
        names.addAll(buzzers);
        List<CheckBox> boxes = new ArrayList<>();
        LinearLayout options = section(screen, getString(R.string.alert_summary_off_mc));
        for (String name : names) {
            String value = device.mcVars.getOrDefault(name, "0");
            CheckBox box = check((leds.contains(name) ? "LED" : getString(R.string.alert_buzzer)) + " · " + name, varOn(value));
            options.addView(box);
            boxes.add(box);
        }
        options.addView(label(getString(R.string.alert_mc_vars_help), 12, DIM, false));
        Sync sync = new Sync(device);
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            sync.box(boxes.get(i), r -> varOn(r.mcVars.getOrDefault(name, "0")));
        }
        applyButton(screen.body, screen, sync::inSync, apply -> {
            if (!stillReady(device)) return;
            List<Consumer<Consumer<Boolean>>> steps = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i), old = device.mcVars.getOrDefault(name, "0").trim().toLowerCase(Locale.ROOT);
                boolean on = boxes.get(i).isChecked();
                if (on == varOn(old)) continue;
                boolean words = old.equals("on") || old.equals("off");
                String value = words ? (on ? "on" : "off") : (on ? "1" : "0");
                steps.add(done -> device.setMeshCoreVariable(name, value, ok -> {
                    if (ok) device.mcVars.put(name, value);
                    done.accept(ok);
                }));
            }
            if (steps.isEmpty()) { say(getString(R.string.alert_nothing_changed)); return; }
            runChain(steps, 0, apply.track(result(getString(R.string.alert_saved), getString(R.string.alert_fw_rejected))));
        });
    }

    private static void runChain(List<Consumer<Consumer<Boolean>>> steps, int index, Consumer<Boolean> result) {
        if (index == steps.size()) { result.accept(true); return; }
        steps.get(index).accept(ok -> { if (ok) runChain(steps, index + 1, result); else result.accept(false); });
    }

    private void moduleSettings(RadioSession device) {
        Screen screen = screen(getString(R.string.alert_modules_title));
        Wire.Proto telemetry = device.mtModule(6), store = device.mtModule(4), neighbors = device.mtModule(10);
        Hardware hw = hardware(device.network, device);
        // Modules left out of this firmware build are not shown (their controls are built detached and not saved).
        boolean hasTelemetry = hw.module(EXCL_TELEMETRY), hasStore = hw.module(EXCL_STOREFORWARD), hasNeighbors = hw.module(EXCL_NEIGHBORINFO);
        List<String> absent = new ArrayList<>();
        if (!hasTelemetry) absent.add(getString(R.string.alert_telemetry));
        if (!hasStore) absent.add("Store & Forward");
        if (!hasNeighbors) absent.add(getString(R.string.alert_neighbor_info));
        if (!absent.isEmpty()) {
            LinearLayout missing = section(screen, getString(R.string.alert_modules_missing));
            missing.addView(label(getResources().getQuantityString(R.plurals.alert_modules_absent, absent.size(), String.join(", ", absent)),
                    13, DIM, false));
        }
        LinearLayout metrics = hasTelemetry ? section(screen, getString(R.string.alert_telemetry)) : card();
        boolean publicChannel = defaultPrimaryChannel(device), router = isRouterRole(device.mtSection(1).number(1));
        // With the public default key the firmware raises the interval at boot: asking for less only leaves it out of sync.
        int telemetryFloor = publicChannel ? (router ? 720 : 30) : 1;
        caption(metrics, telemetryFloor > 1 ? getString(R.string.alert_device_metrics_min, telemetryFloor) : getString(R.string.alert_device_metrics));
        // Pre-filled with the value the user chose last (20 min until then), which survives reinstalls with the data copy.
        int radioMinutes = telemetry.number(1) > 0 ? telemetry.number(1) / 60 : 0;
        int wantedMinutes = Math.max(telemetryFloor, prefs.getInt(device.network.name() + ":telemetry-minutes", 20));
        EditText deviceInterval = number(getString(R.string.alert_minutes), wantedMinutes);
        metrics.addView(deviceInterval);
        if (radioMinutes > 0 && radioMinutes != wantedMinutes)
            metrics.addView(label(getString(R.string.alert_radio_now, radioMinutes), 12, DIM, false));
        CheckBox environment = check(getString(R.string.alert_env_sensors), telemetry.number(3) != 0);
        metrics.addView(environment);
        caption(metrics, getString(R.string.alert_env_interval));
        EditText environmentInterval = number(getString(R.string.alert_minutes), telemetry.number(2) > 0 ? telemetry.number(2) / 60 : 30);
        metrics.addView(environmentInterval);
        if (publicChannel) metrics.addView(label(getString(R.string.alert_public_telemetry, router ? "12 h" : "30 min"), 12, DIM, false));
        LinearLayout saf = hasStore ? section(screen, "Store & Forward") : card();
        boolean esp32 = hw.esp32, forced = hw.forced;
        CheckBox storeForward = check(getString(R.string.alert_saf_enabled), store.number(1) != 0);
        if (esp32) {
            saf.addView(label(getString(R.string.alert_saf_help), 13, DIM, false));
        } else {
            saf.addView(label(getString(R.string.alert_saf_unavailable, device.model.isEmpty() ? getString(R.string.alert_this_radio) : device.model)
                    + (forced ? " " + getString(R.string.alert_saf_forced) : ""), 13, DIM, false));
            // Kept only to switch off a value already on, unless the user freed every setting in Hardware detectado.
            storeForward.setEnabled(forced || storeForward.isChecked());
        }
        saf.addView(storeForward);
        LinearLayout near = hasNeighbors ? section(screen, getString(R.string.alert_neighbor_info)) : card();
        CheckBox neighbor = check(getString(R.string.alert_send_neighbors), neighbors.number(1) != 0);
        near.addView(neighbor);
        CheckBox overLora = check(getString(R.string.alert_neighbors_lora), neighbors.number(3) != 0);
        near.addView(overLora);
        caption(near, getString(R.string.alert_neighbor_interval, MIN_NEIGHBOR_MINUTES));
        EditText neighborInterval = number(getString(R.string.alert_minutes), neighbors.number(2) > 0 ? Math.max(MIN_NEIGHBOR_MINUTES, neighbors.number(2) / 60) : 360);
        near.addView(neighborInterval);
        near.addView(label(publicChannel
                ? getString(R.string.alert_neighbors_public)
                : getString(R.string.alert_neighbors_min), 12, DIM, false));
        Sync sync = new Sync(device).num(deviceInterval, r -> r.mtModule(6).number(1) / 60)
                .box(environment, r -> r.mtModule(6).number(3) != 0)
                .num(environmentInterval, r -> r.mtModule(6).number(2) > 0 ? r.mtModule(6).number(2) / 60 : 30)
                .box(storeForward, r -> r.mtModule(4).number(1) != 0)
                .box(neighbor, r -> r.mtModule(10).number(1) != 0)
                .box(overLora, r -> r.mtModule(10).number(3) != 0)
                .num(neighborInterval, r -> r.mtModule(10).number(2) > 0 ? Math.max(MIN_NEIGHBOR_MINUTES, r.mtModule(10).number(2) / 60) : 360);
        applyButton(screen.body, screen, sync::inSync, apply -> {
            int telemetryMinutes, environmentMinutes, neighborMinutes;
            try {
                telemetryMinutes = parseNumber(deviceInterval, telemetryFloor, 1440, getString(R.string.alert_telemetry));
                prefs.edit().putInt(device.network.name() + ":telemetry-minutes", telemetryMinutes).apply();
                environmentMinutes = parseNumber(environmentInterval, 1, 1440, getString(R.string.alert_what_environment));
                neighborMinutes = parseNumber(neighborInterval, MIN_NEIGHBOR_MINUTES, 10080, getString(R.string.alert_what_neighbors));
            } catch (IllegalArgumentException e) { say(e.getMessage()); return; }
            confirmRestart(getString(R.string.alert_modules_confirm), () -> {
                if (!stillReady(device)) return;
                List<Consumer<Consumer<Boolean>>> steps = new ArrayList<>();
                if (hasTelemetry) steps.add(done -> device.setMeshtasticModule(6, new Wire.Proto().value(1, telemetryMinutes * 60).value(2, environmentMinutes * 60)
                        .value(3, environment.isChecked() ? 1 : 0), new int[]{1, 2, 3}, done));
                if (hasStore) steps.add(done -> device.setMeshtasticModule(4, new Wire.Proto().value(1, storeForward.isChecked() ? 1 : 0), new int[]{1}, done));
                if (hasNeighbors) steps.add(done -> device.setMeshtasticModule(10, new Wire.Proto().value(1, neighbor.isChecked() ? 1 : 0).value(2, neighborMinutes * 60)
                        .value(3, overLora.isChecked() ? 1 : 0), new int[]{1, 2, 3}, done));
                device.meshtasticTransaction(steps, apply.track(result(getString(R.string.alert_modules_updated), getString(R.string.alert_not_confirmed), device)));
            });
        });
    }

    private void adminSettings(RadioSession device) {
        Screen screen = screen(getString(R.string.admin_title));
        LinearLayout actions = section(screen, getString(R.string.admin_radio_section, device.network.title));
        if (device.network == Wire.Network.MESHTASTIC) {
            addOption(actions, action(getString(R.string.admin_reboot_radio), false, () -> adminAction(device, getString(R.string.admin_reboot_radio_title), getString(R.string.admin_reboot_message), 97, 5)));
            // Only boards whose firmware can cut their own power (DeviceMetadata.canShutdown) offer it.
            boolean canShutdown = hardware(device.network, device).show(device.canShutdown || !device.metadataRead);
            if (canShutdown) {
                addOption(actions, action(getString(R.string.admin_power_off_radio), false, () -> adminAction(device, getString(R.string.admin_power_off_title), getString(R.string.admin_power_off_message), 98, 5)));
            }
            addOption(actions, action(getString(R.string.admin_clear_nodes), false, () -> adminAction(device, getString(R.string.admin_clear_nodes_short_title),
                    getString(R.string.admin_clear_nodes_message), 100, 1)));
            Button reset = action(getString(R.string.admin_factory_reset), false, () -> adminAction(device, getString(R.string.admin_factory_reset_title),
                    getString(R.string.admin_factory_reset_message), 99, 1));
            reset.setTextColor(DANGER);
            addOption(actions, reset);
            if (!canShutdown) actions.addView(label(getString(R.string.admin_no_power_off_note), 12, DIM, false));
        } else {
            addOption(actions, action(getString(R.string.admin_reboot_radio), false, () -> new FitDialog(this).setTitle(getString(R.string.admin_reboot_radio_title))
                    .setMessage(getString(R.string.admin_reboot_message)).setNegativeButton(getString(R.string.action_cancel), null)
                    .setPositiveButton(getString(R.string.admin_reboot), (d, i) -> { if (stillReady(device)) device.rebootMeshCore(ok -> { }); say(getString(R.string.admin_reboot_requested)); }).show()));
            boolean cli = device.meshCoreCli();
            Button off = action(getString(R.string.admin_power_off_radio), false, () -> meshCorePowerOff(device));
            off.setEnabled(cli);
            off.setAlpha(cli ? 1f : 0.5f);
            addOption(actions, off);
            addOption(actions, action(getString(R.string.admin_clear_nodes), false, () -> meshCoreClearContacts(device)));
            Button reset = action(getString(R.string.admin_factory_reset), false, () -> meshCoreFactoryReset(device));
            reset.setTextColor(DANGER);
            addOption(actions, reset);
            if (!cli) actions.addView(label(getString(R.string.admin_power_off_needs_firmware,
                    (device.version > 0 ? device.version : getString(R.string.admin_unknown))), 12, DIM, false));
        }
    }

    /**
     * MeshCore "poweroff" (CLI command, firmware 1.19+). The board sleeps until its button or a reset; boards without
     * a power-off in the firmware answer and keep running, which is reported. After it goes quiet, the app stops
     * trying to reconnect, as after "Desconectar".
     */
    private void meshCorePowerOff(RadioSession device) {
        new FitDialog(this).setTitle(getString(R.string.admin_mc_power_off_title))
                .setMessage(getString(R.string.admin_mc_power_off_message))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.admin_power_off), (d, i) -> {
                    if (!stillReady(device)) return;
                    Wire.Network net = device.network;
                    boolean[] answered = {false};
                    Runnable quiet = () -> {
                        if (answered[0] || mesh == null) return;
                        answered[0] = true;
                        mesh.disconnect(net);
                        say(getString(R.string.admin_radio_powered_off, net.title));
                    };
                    device.powerOffMeshCore(outcome -> runOnUiThread(() -> {
                        if (outcome == RadioSession.POWER_OFF_SILENT) { quiet.run(); return; }
                        if (answered[0]) return;
                        answered[0] = true;
                        say(outcome == RadioSession.POWER_OFF_IGNORED
                                ? getString(R.string.admin_power_off_ignored)
                                : getString(R.string.admin_power_off_refused));
                    }));
                    handler.postDelayed(quiet, 8000);
                    say(getString(R.string.admin_power_off_requested));
                }).show();
    }

    /**
     * MeshCore has no node database separate from its contacts: clearing removes the contacts the radio keeps, one
     * by one through the contact sync. The app keeps them, and they can be written back from Contatos.
     */
    private void meshCoreClearContacts(RadioSession device) {
        if (mesh == null || !stillReady(device)) return;
        int[] slots = mesh.radioSlots(device.network);
        if (slots == null) { say(getString(R.string.admin_wait_contacts_read)); return; }
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.admin_clear_contacts_info, slots[0]), 13, TEXT, false));
        CheckBox keep = check(getString(R.string.admin_keep_favorites), true);
        fields.addView(keep);
        new FitDialog(this).setTitle(getString(R.string.admin_clear_nodes_title)).setView(scroll(fields)).setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.admin_clear), (d, i) -> {
                    int queued = mesh.clearRadioContacts(device.network, keep.isChecked());
                    if (queued < 0) say(getString(R.string.admin_connect_wait_contacts));
                    else if (queued == 0) say(getString(R.string.admin_no_contacts_to_remove));
                    else say(getResources().getQuantityString(R.plurals.admin_contacts_removed, queued, queued));
                    refresh();
                }).show();
    }

    /**
     * MeshCore CMD_FACTORY_RESET formats the radio's storage: contacts, channels, settings and the node's key pair.
     * Two confirmations, the second one typed, because the node comes back with a new identity.
     */
    private void meshCoreFactoryReset(RadioSession device) {
        new FitDialog(this).setTitle(getString(R.string.admin_mc_factory_reset_title))
                .setMessage(getString(R.string.admin_mc_factory_reset_message))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.action_continue), (d, i) -> {
                    LinearLayout fields = formFields();
                    fields.addView(label(getString(R.string.admin_type_to_confirm, getString(R.string.admin_reset_word)), 13, DIM, false));
                    EditText typed = field(getString(R.string.admin_reset_word), "");
                    fields.addView(typed);
                    new FitDialog(this).setTitle(getString(R.string.admin_confirm_reset_title)).setView(fields).setNegativeButton(getString(R.string.action_cancel), null)
                            .setPositiveButton(getString(R.string.admin_restore), (d2, i2) -> {
                                if (!typed.getText().toString().trim().equalsIgnoreCase(getString(R.string.admin_reset_word))) { say(getString(R.string.admin_reset_cancelled)); return; }
                                if (!stillReady(device)) return;
                                device.factoryResetMeshCore(result(getString(R.string.admin_mc_reset_done), getString(R.string.admin_mc_reset_failed)));
                            }).show();
                }).show();
    }

    private static String sixDigits(long pin) { return String.format(Locale.ROOT, "%06d", pin); }

    /** The PIN field of a "PIN fixo" choice: six digits, shown only while that choice is picked. */
    private EditText pinField(String value) {
        EditText pin = field(getString(R.string.admin_fixed_pin_hint), value);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER);
        pin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        return pin;
    }

    /**
     * Meshtastic BluetoothConfig: pairing mode (RANDOM_PIN 0, FIXED_PIN 1, NO_PIN 2) and fixed_pin. The firmware
     * restarts to apply it; with a fixed PIN the app keeps it and answers the next pairing by itself.
     */
    private void meshtasticPin(Screen screen, RadioSession device) {
        Wire.Proto bluetooth = device.mtSection(7);
        LinearLayout box = section(screen, getString(R.string.admin_bluetooth_pin));
        box.addView(label(getString(R.string.admin_mt_pin_info), 12, DIM, false));
        String[] modes = {getString(R.string.admin_mt_pin_random), getString(R.string.admin_fixed_pin), getString(R.string.admin_no_pin)};
        android.widget.Spinner mode = spinner(getString(R.string.admin_pairing_mode), modes, Math.max(0, Math.min(2, bluetooth.number(2))));
        box.addView(mode);
        long stored = bluetooth.number(3) > 0 ? Integer.toUnsignedLong(bluetooth.number(3)) : 123456;
        EditText pin = pinField(sixDigits(stored));
        box.addView(pin);
        Runnable visible = () -> pin.setVisibility(mode.getSelectedItemPosition() == 1 ? View.VISIBLE : View.GONE);
        visible.run();
        onPick(mode, visible);
        Sync sync = new Sync(device).pick(mode, r -> r.mtSection(7).number(2))
                .bind(() -> mode.getSelectedItemPosition() == 1 ? pin.getText().toString().trim() : "-",
                        r -> r.mtSection(7).number(2) == 1 ? sixDigits(r.mtSection(7).number(3) > 0 ? Integer.toUnsignedLong(r.mtSection(7).number(3)) : 123456) : "-");
        applyButton(box, screen, sync::inSync, apply -> {
            int chosen = mode.getSelectedItemPosition();
            String typed = pin.getText().toString().trim();
            if (chosen == 1 && !typed.matches("\\d{6}")) { say(getString(R.string.admin_pin_six_digits)); return; }
            confirmRestart(getString(R.string.admin_save_pin_mode_title), () -> {
                if (!stillReady(device)) return;
                Wire.Proto changes = new Wire.Proto().value(2, chosen);
                if (chosen == 1) changes.value(3, Integer.parseInt(typed));
                device.setMeshtasticConfig(7, changes, chosen == 1 ? new int[]{2, 3} : new int[]{2}, apply.track(ok -> {
                    if (ok && mesh != null) mesh.rememberPin(device.network, chosen == 1 ? typed : null);
                    result(getString(R.string.admin_pin_saved_restart), getString(R.string.admin_radio_not_confirmed_change), device).accept(ok);
                }));
            });
        });
    }

    /**
     * MeshCore BLE PIN (CMD_SET_DEVICE_PIN): 0 lets the firmware pick (a new random PIN at each start on boards with a
     * screen, the board's default, usually 123456, on the others) or a fixed one from 100000 to 999999.
     */
    private void meshCorePin(Screen screen, RadioSession device) {
        LinearLayout box = section(screen, getString(R.string.admin_bluetooth_pin));
        if (device.mcBlePin < 0) {
            box.addView(label(getString(R.string.admin_mc_pin_not_reported), 13, DIM, false));
            return;
        }
        box.addView(label(getString(R.string.admin_mc_pin_info), 12, DIM, false));
        String[] modes = {getString(R.string.admin_mc_pin_random), getString(R.string.admin_fixed_pin)};
        android.widget.Spinner mode = spinner(getString(R.string.admin_pin_mode), modes, device.mcBlePin == 0 ? 0 : 1);
        box.addView(mode);
        EditText pin = pinField(device.mcBlePin == 0 ? "" : sixDigits(device.mcBlePin));
        box.addView(pin);
        TextView note = label(getString(R.string.admin_mc_pin_default_note), 12, DIM, false);
        box.addView(note);
        Runnable visible = () -> {
            pin.setVisibility(mode.getSelectedItemPosition() == 1 ? View.VISIBLE : View.GONE);
            note.setVisibility(mode.getSelectedItemPosition() == 0 ? View.VISIBLE : View.GONE);
        };
        visible.run();
        onPick(mode, visible);
        Sync sync = new Sync(device).bind(() -> mode.getSelectedItemPosition() == 0 ? "0" : pin.getText().toString().trim(),
                r -> r.mcBlePin <= 0 ? "0" : sixDigits(r.mcBlePin));
        applyButton(box, screen, sync::inSync, apply -> {
            long value;
            if (mode.getSelectedItemPosition() == 0) value = 0;
            else {
                try { value = Long.parseLong(pin.getText().toString().trim()); } catch (NumberFormatException e) { value = -1; }
                if (value < 100000 || value > 999999) { say(getString(R.string.admin_pin_range)); return; }
            }
            if (!stillReady(device)) return;
            long chosen = value;
            device.setMeshCorePin(value, apply.track(ok -> {
                if (ok && mesh != null) mesh.rememberPin(device.network, chosen == 0 ? null : sixDigits(chosen));
                result(getString(R.string.admin_pin_saved_after_restart), getString(R.string.admin_firmware_refused_pin)).accept(ok);
            }));
        });
    }
    private static final int[] MC_AUTOADD_TYPES = {R.string.admin_autoadd_people, R.string.admin_autoadd_repeaters, R.string.admin_autoadd_rooms, R.string.admin_autoadd_sensors};

    /** Which kinds of node the radio still adds by itself when "only manually" is on (CMD_SET_AUTOADD_CONFIG). */
    private void meshCoreAutoAdd(Screen screen, RadioSession device) {
        if (device.mcAutoAdd < 0) return;
        LinearLayout box = section(screen, getString(R.string.admin_auto_added));
        box.addView(label(getString(R.string.admin_auto_added_info), 12, DIM, false));
        List<CheckBox> kinds = new ArrayList<>();
        Sync sync = new Sync(device);
        for (int i = 0; i < MC_AUTOADD_TYPES.length; i++) {
            int bit = 2 << i;
            CheckBox kind = check(getString(MC_AUTOADD_TYPES[i]), (device.mcAutoAdd & bit) != 0);
            box.addView(kind);
            kinds.add(kind);
            sync.box(kind, r -> (r.mcAutoAdd & bit) != 0);
        }
        CheckBox overwrite = check(getString(R.string.admin_overwrite_oldest), (device.mcAutoAdd & 1) != 0);
        box.addView(overwrite);
        sync.box(overwrite, r -> (r.mcAutoAdd & 1) != 0);
        caption(box, getString(R.string.admin_max_hops));
        EditText hops = number(getString(R.string.admin_hops), Math.max(0, device.mcAutoAddHops));
        box.addView(hops);
        sync.num(hops, r -> Math.max(0, r.mcAutoAddHops));
        applyButton(box, screen, sync::inSync, apply -> {
            int limit;
            try { limit = parseNumber(hops, 0, 64, getString(R.string.admin_hops)); } catch (IllegalArgumentException e) { say(e.getMessage()); return; }
            int config = overwrite.isChecked() ? 1 : 0;
            for (int i = 0; i < kinds.size(); i++) if (kinds.get(i).isChecked()) config |= 2 << i;
            if (!stillReady(device)) return;
            device.setMeshCoreAutoAdd(config, limit, apply.track(result(getString(R.string.admin_autoadd_saved), getString(R.string.admin_firmware_refused_change))));
        });
    }

    /** Fine tuning kept by the companion firmware: airtime factor, receive delay and extra ACKs. Applied without restarting. */
    private void meshCoreTuning(RadioSession device) {
        Screen screen = screen(getString(R.string.admin_tuning_title));
        LinearLayout box = section(screen, getString(R.string.admin_airtime_section));
        box.addView(label(getString(R.string.admin_tuning_warning), 12, RECORDING, false));
        if (device.mcAirtime < 0) {
            box.addView(label(getString(R.string.admin_tuning_not_reported), 13, DIM, false));
        } else {
            caption(box, getString(R.string.admin_airtime_factor_range));
            EditText airtime = decimal(getString(R.string.admin_airtime_factor), device.mcAirtime / 1000d);
            box.addView(airtime);
            box.addView(label(getString(R.string.admin_airtime_info), 12, DIM, false));
            caption(box, getString(R.string.admin_rx_delay_range));
            EditText rxDelay = decimal(getString(R.string.admin_rx_delay), device.mcRxDelay / 1000d);
            box.addView(rxDelay);
            box.addView(label(getString(R.string.admin_rx_delay_info), 12, DIM, false));
            Sync sync = new Sync(device).bind(() -> thousandths(airtime), r -> r.mcAirtime).bind(() -> thousandths(rxDelay), r -> r.mcRxDelay);
            applyButton(box, screen, sync::inSync, apply -> {
                Object af = thousandths(airtime), rx = thousandths(rxDelay);
                if (!(af instanceof Integer) || (Integer) af < 0 || (Integer) af > 9000) { say(getString(R.string.admin_airtime_invalid)); return; }
                if (!(rx instanceof Integer) || (Integer) rx < 0 || (Integer) rx > 20000) { say(getString(R.string.admin_rx_delay_invalid)); return; }
                if (!stillReady(device)) return;
                device.setMeshCoreTuning((Integer) rx, (Integer) af, apply.track(result(getString(R.string.admin_tuning_saved), getString(R.string.admin_firmware_refused_change))));
            });
        }
        LinearLayout acks = section(screen, getString(R.string.admin_delivery_acks));
        caption(acks, getString(R.string.admin_extra_acks_caption));
        String[] counts = {getString(R.string.admin_acks_none), getResources().getQuantityString(R.plurals.admin_acks_extra, 1, 1),
                getResources().getQuantityString(R.plurals.admin_acks_extra, 2, 2), getResources().getQuantityString(R.plurals.admin_acks_extra, 3, 3)};
        android.widget.Spinner extra = spinner(getString(R.string.admin_extra_acks), counts, Math.min(3, device.mcMultiAcks));
        acks.addView(extra);
        acks.addView(label(getString(R.string.admin_extra_acks_info), 12, DIM, false));
        Sync ackSync = new Sync(device).pick(extra, r -> Math.min(3, r.mcMultiAcks));
        applyButton(acks, screen, ackSync::inSync, apply -> {
            if (!stillReady(device)) return;
            device.setMeshCoreOptions(device.mcManualAdd, device.mcTelemetry, device.mcLocationPolicy, extra.getSelectedItemPosition(),
                    apply.track(result(getString(R.string.admin_acks_saved), getString(R.string.admin_firmware_refused_change))));
        });
    }

    private EditText decimal(String hint, double value) {
        EditText input = field(hint, String.format(Locale.ROOT, "%.3f", value).replaceAll("0+$", "").replaceAll("\\.$", ""));
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return input;
    }

    /** Decimal field as thousandths (the firmware's unit), or the raw text while it is not a number. */
    private static Object thousandths(EditText field) {
        String text = field.getText().toString().trim().replace(',', '.');
        try { return (int) Math.round(Double.parseDouble(text) * 1000); } catch (NumberFormatException typing) { return text; }
    }

    private void adminAction(RadioSession device, String title, String message, int field, int value) {
        new FitDialog(this).setTitle(title).setMessage(message).setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.admin_confirm), (d, i) -> {
                    if (!stillReady(device)) return;
                    Consumer<Boolean> report = result(getString(R.string.admin_command_accepted), getString(R.string.admin_command_not_confirmed));
                    device.meshtasticAction(field, value, ok -> {
                        report.accept(ok);
                        // shutdown_seconds: once the radio is off, stop the reconnection attempts, as after "Desconectar".
                        if (ok && field == 98) handler.postDelayed(() -> { if (mesh != null) mesh.disconnect(device.network); }, (value + 3) * 1000L);
                    });
                }).show();
    }

    /** Forgets the nodes kept on the phone; with {@code inRadio} (Meshtastic, connected) the radio resets its own node DB too. */
    private void clearNodeDatabase(Wire.Network net, boolean inRadio) {
        if (mesh == null) return;
        RadioSession device = radio(net);
        boolean radioToo = inRadio && net == Wire.Network.MESHTASTIC && device != null && device.ready;
        if (inRadio && !radioToo) { say(getString(R.string.admin_connect_to_clear, net.title)); return; }
        new FitDialog(this).setTitle(radioToo ? getString(R.string.admin_clear_nodes_title) : getString(R.string.admin_clear_phone_nodes_title, net.title))
                .setMessage(radioToo ? getString(R.string.admin_clear_nodes_radio_too) : getString(R.string.admin_clear_nodes_phone_only))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.admin_clear), (d, i) -> {
                    int removed = mesh.store.forgetDiscovered(net);
                    if (radioToo) device.meshtasticAction(100, 1, ok -> { });
                    say(getResources().getQuantityString(R.plurals.admin_nodes_removed, removed, removed));
                    refresh();
                }).show();
    }

    // ---- Position, energy and connection of each radio ----

    private String gpsSummary(Wire.Network net) {
        String source = prefs.getString(net.name() + ":gps-source", "off");
        int minutes = prefs.getInt(net.name() + ":gps-interval", 15);
        return source.equals("phone") ? getString(R.string.admin_gps_phone_every, minutes)
                : source.equals("radio") ? getString(R.string.admin_radio_gps) : getString(R.string.admin_no_position_sharing);
    }

    private static final int[] GPS_INTERVALS = {5, 10, 15, 30, 60, 120};

    private void positionSettings(Wire.Network net) {
        Screen screen = screen(getString(R.string.admin_position_title, net.title));
        String p = net.name() + ":";
        Hardware hw = hardware(net, radio(net));
        LinearLayout source = section(screen, getString(R.string.admin_position_source, net.title));
        android.widget.RadioGroup group = new android.widget.RadioGroup(this);
        List<String> values = new ArrayList<>(java.util.Arrays.asList("off", "phone"));
        List<String> titles = new ArrayList<>(java.util.Arrays.asList(getString(R.string.admin_no_position), getString(R.string.admin_phone_gps)));
        List<String> details = new ArrayList<>(java.util.Arrays.asList(getString(R.string.admin_no_position_detail),
                net == Wire.Network.MESHTASTIC ? getString(R.string.admin_phone_gps_detail_mt)
                        : getString(R.string.admin_phone_gps_detail_mc)));
        String current = prefs.getString(p + "gps-source", "off");
        if (hw.show(hw.gps) || current.equals("radio")) {
            values.add("radio");
            titles.add(getString(R.string.admin_radio_gps));
            details.add(hw.gps ? getString(R.string.admin_radio_gps_detail) : getString(R.string.admin_radio_gps_forced));
        }
        for (int i = 0; i < values.size(); i++) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(titles.get(i) + "\n" + details.get(i));
            option.setTextColor(TEXT);
            option.setTag(values.get(i));
            option.setPadding(dp(6), dp(8), 0, dp(8));
            group.addView(option);
            if (values.get(i).equals(current)) group.check(option.getId());
        }
        source.addView(group);
        if (net == Wire.Network.MESHCORE) {
            TextView shared = label(getString(R.string.admin_mc_position_shared_info), 12, DIM, false);
            shared.setPadding(0, dp(4), 0, dp(8));
            source.addView(shared);
        }
        caption(source, getString(R.string.admin_send_interval));
        String[] intervals = new String[GPS_INTERVALS.length];
        int chosen = 2;
        for (int i = 0; i < intervals.length; i++) {
            intervals[i] = GPS_INTERVALS[i] < 60 ? getResources().getQuantityString(R.plurals.admin_minutes, GPS_INTERVALS[i], GPS_INTERVALS[i])
                    : getResources().getQuantityString(R.plurals.admin_hours, GPS_INTERVALS[i] / 60, GPS_INTERVALS[i] / 60);
            if (GPS_INTERVALS[i] == prefs.getInt(p + "gps-interval", 15)) chosen = i;
        }
        android.widget.Spinner interval = spinner(getString(R.string.admin_send_interval), intervals, chosen);
        source.addView(interval);
        CheckBox smart = check(getString(R.string.admin_smart_position), true);
        if (net == Wire.Network.MESHTASTIC) source.addView(smart);
        source.addView(label(getString(R.string.admin_short_interval_info), 12, DIM, false));
        Sync sync = new Sync(null)
                .bind(() -> {
                    android.widget.RadioButton picked = group.findViewById(group.getCheckedRadioButtonId());
                    return picked == null ? "off" : String.valueOf(picked.getTag());
                }, r -> prefs.getString(p + "gps-source", "off"))
                .bind(() -> GPS_INTERVALS[interval.getSelectedItemPosition()], r -> prefs.getInt(p + "gps-interval", 15));
        applyButton(source, screen, sync::inSync, apply -> {
            android.widget.RadioButton picked = group.findViewById(group.getCheckedRadioButtonId());
            String value = picked == null ? "off" : String.valueOf(picked.getTag());
            int minutes = GPS_INTERVALS[interval.getSelectedItemPosition()];
            prefs.edit().putString(p + "gps-source", value).putInt(p + "gps-interval", minutes).apply();
            if (value.equals("phone") && !canShowMapLocation()) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, GPS_PERMISSION);
            } else if (mesh != null) mesh.powerSettingsChanged();
            if (value.equals("radio")) applyRadioGps(net, minutes, smart.isChecked());
            say(getString(R.string.admin_position_saved, net.title, gpsSummary(net)));
            apply.saved();
        });
        LinearLayout now = section(screen, getString(R.string.admin_send_now));
        now.addView(label(getString(R.string.admin_send_now_info, net.title), 13, DIM, false));
        addOption(now, action(getString(R.string.admin_send_my_position), false, () -> sendPhonePositionNow(net)));
    }

    private void applyRadioGps(Wire.Network net, int minutes, boolean smart) {
        RadioSession device = radio(net);
        if (device == null || !device.ready) { say(getString(R.string.admin_connect_to_enable_gps, net.title)); return; }
        if (net == Wire.Network.MESHTASTIC) {
            // gps_mode ENABLED, no fixed position, broadcast interval and smart broadcast.
            device.setMeshtasticConfig(2, new Wire.Proto().value(1, minutes * 60).value(2, smart ? 1 : 0).value(3, 0).value(13, 1),
                    new int[]{1, 2, 3, 13}, result(getString(R.string.admin_mt_gps_enabled), getString(R.string.admin_mt_gps_not_confirmed)));
        } else {
            Consumer<Boolean> done = result(getString(R.string.admin_mc_gps_enabled), getString(R.string.admin_mc_gps_unsupported));
            device.setMeshCoreOptions(device.mcManualAdd, device.mcTelemetry, 1, ok ->
                    device.setMeshCoreVariable("gps", "1", gps -> {
                        // gps_interval exists on boards built with GPS; the firmware limits it to 0..86400 s.
                        if (gps && device.mcVars.containsKey("gps_interval")) {
                            device.setMeshCoreVariable("gps_interval", Integer.toString(Math.min(86400, minutes * 60)), done);
                        } else done.accept(gps);
                    }));
        }
    }

    private void sendPhonePositionNow(Wire.Network net) {
        if (mesh == null) return;
        if (!canShowMapLocation()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, MAP_LOCATION_PERMISSION);
            return;
        }
        LocationManager manager = getSystemService(LocationManager.class);
        Location best = null;
        if (manager != null) for (String provider : manager.getProviders(true)) {
            try {
                Location fix = manager.getLastKnownLocation(provider);
                if (fix != null && (best == null || fix.getTime() > best.getTime())) best = fix;
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }
        if (best == null || System.currentTimeMillis() - best.getTime() > 15 * 60_000L) {
            say(getString(R.string.admin_no_recent_position));
            return;
        }
        say(mesh.sendPositionNow(best, net) ? getString(R.string.admin_position_sent) : getString(R.string.admin_connect_to_send_position, net.title));
    }

    private String[] linkNames() {
        return new String[]{getString(R.string.energy_link_low), getString(R.string.energy_link_balanced), getString(R.string.energy_link_high)};
    }
    private static final int[] PRESENCE_MINUTES = {0, 2, 5, 15, 30};
    private String[] wifiNames() {
        return new String[]{getString(R.string.energy_wifi_keep), getString(R.string.energy_wifi_off), getString(R.string.energy_wifi_on)};
    }

    /** Widgets of one energy plan; disabled (read-only) for the fixed presets, editable for Personalizado. */
    private final class PlanForm {
        final CheckBox sleep, radioSaving, adaptive, lightVoice;
        final EditText quiet, wake, cap, screenOn, position, gps, telemetry, tx, powerMin, powerMax;
        final android.widget.Spinner link, presence, wifi;
        final List<View> inputs = new ArrayList<>();

        PlanForm(LinearLayout parent, Wire.Network net, Hardware hw, PowerPolicy.Plan plan) {
            boolean meshtastic = net == Wire.Network.MESHTASTIC;
            LinearLayout app = card();
            app.addView(label(getString(R.string.energy_in_app), 15, ACCENT, true));
            sleep = check(getString(R.string.energy_sleep), plan.sleep);
            app.addView(sleep);
            quiet = labeled(app, getString(R.string.energy_quiet_minutes), plan.quietMinutes);
            wake = labeled(app, getString(R.string.energy_wake_minutes), plan.wakeMinutes);
            cap = labeled(app, getString(R.string.energy_reconnect_cap), plan.reconnectCapSeconds);
            caption(app, getString(R.string.energy_link_priority));
            link = spinner(getString(R.string.energy_link_priority), linkNames(), plan.linkPriority);
            app.addView(link);
            if (!hw.show(hw.bluetooth)) { link.setVisibility(View.GONE); app.getChildAt(app.getChildCount() - 2).setVisibility(View.GONE); }
            caption(app, getString(R.string.energy_presence_caption));
            String[] presenceNames = new String[PRESENCE_MINUTES.length];
            int presenceIndex = 0;
            for (int i = 0; i < PRESENCE_MINUTES.length; i++) {
                presenceNames[i] = PRESENCE_MINUTES[i] == 0 ? getString(R.string.energy_presence_off) : getString(R.string.energy_presence_every, PRESENCE_MINUTES[i]);
                if (PRESENCE_MINUTES[i] <= plan.presenceMinutes) presenceIndex = i;
            }
            presence = spinner(getString(R.string.energy_presence), presenceNames, presenceIndex);
            app.addView(presence);
            lightVoice = check(getString(R.string.energy_light_voice), plan.lightVoice);
            app.addView(lightVoice);
            app.addView(label(getString(R.string.energy_app_note), 12, DIM, false));
            parent.addView(app, spaced(-2));

            LinearLayout radio = card();
            radio.addView(label(getString(R.string.energy_on_radio), 15, ACCENT, true));
            radioSaving = check(meshtastic ? (hw.show(hw.esp32) ? getString(R.string.energy_radio_saving_esp32)
                    : getString(R.string.energy_radio_saving_screen))
                    : getString(R.string.energy_radio_saving), plan.radioSaving);
            if (meshtastic) radio.addView(radioSaving);
            screenOn = labeled(radio, getString(R.string.energy_screen_on), plan.screenSeconds);
            if (!meshtastic || !hw.show(hw.screen)) hideLast(radio, 2);
            position = labeled(radio, getString(R.string.energy_position), plan.positionMinutes);
            if (!meshtastic || !hw.show(hw.gps)) hideLast(radio, 2);
            gps = labeled(radio, getString(R.string.energy_gps), plan.gpsSeconds);
            if (!meshtastic || !hw.show(hw.gps)) hideLast(radio, 2);
            telemetry = labeled(radio, getString(R.string.energy_telemetry), plan.telemetryMinutes);
            if (!meshtastic || !hw.module(EXCL_TELEMETRY)) hideLast(radio, 2);
            caption(radio, getString(R.string.energy_radio_wifi));
            wifi = spinner(getString(R.string.energy_radio_wifi), wifiNames(), plan.wifi + 1 == 0 ? 0 : plan.wifi == 0 ? 1 : 2);
            radio.addView(wifi);
            if (!meshtastic || !hw.show(hw.wifi)) hideLast(radio, 2);
            tx = labeled(radio, getString(R.string.energy_tx_power_field), plan.txPower);
            adaptive = check(getString(R.string.energy_adaptive), plan.adaptivePower);
            radio.addView(adaptive);
            powerMin = labeled(radio, getString(R.string.energy_power_min_dbm), plan.powerMin);
            powerMax = labeled(radio, getString(R.string.energy_power_max_dbm), plan.powerMax);
            radio.addView(label(getString(R.string.energy_power_note)
                    + " " + (meshtastic ? getString(R.string.energy_power_note_mt) : getString(R.string.energy_power_note_mc)),
                    12, DIM, false));
            parent.addView(radio, spaced(-2));
            java.util.Collections.addAll(inputs, sleep, quiet, wake, cap, link, presence, lightVoice, radioSaving, screenOn, position, gps, telemetry, wifi, tx,
                    adaptive, powerMin, powerMax);
        }

        private EditText labeled(LinearLayout parent, String title, int value) {
            caption(parent, title);
            EditText input = number(title, value);
            parent.addView(input);
            return input;
        }

        private void hideLast(LinearLayout parent, int count) {
            for (int i = 0; i < count; i++) parent.getChildAt(parent.getChildCount() - 1 - i).setVisibility(View.GONE);
        }

        void editable(boolean on) { for (View input : inputs) { input.setEnabled(on); input.setAlpha(on ? 1f : 0.6f); } }

        PowerPolicy.Plan read() {
            PowerPolicy.Plan plan = new PowerPolicy.Plan();
            plan.profile = PowerPolicy.Profile.CUSTOM;
            plan.sleep = sleep.isChecked();
            plan.quietMinutes = parseNumber(quiet, 2, 240, getString(R.string.energy_n_quiet));
            plan.wakeMinutes = parseNumber(wake, 5, 720, getString(R.string.energy_n_wake));
            plan.reconnectCapSeconds = parseNumber(cap, 5, 600, getString(R.string.energy_n_cap));
            plan.linkPriority = link.getSelectedItemPosition();
            plan.presenceMinutes = PRESENCE_MINUTES[presence.getSelectedItemPosition()];
            plan.radioSaving = radioSaving.isChecked();
            plan.screenSeconds = parseNumber(screenOn, 0, 3600, getString(R.string.energy_n_screen));
            plan.positionMinutes = parseNumber(position, 1, 1440, getString(R.string.energy_n_position));
            plan.gpsSeconds = parseNumber(gps, 30, 86400, getString(R.string.energy_gps_update));
            plan.telemetryMinutes = parseNumber(telemetry, 1, 1440, getString(R.string.contact_telemetry));
            plan.wifi = wifi.getSelectedItemPosition() - 1 < 0 ? PowerPolicy.KEEP : wifi.getSelectedItemPosition() == 1 ? 0 : 1;
            plan.txPower = parseNumber(tx, 0, 30, getString(R.string.energy_n_power));
            plan.adaptivePower = adaptive.isChecked();
            plan.lightVoice = lightVoice.isChecked();
            plan.powerMin = parseNumber(powerMin, 1, 30, getString(R.string.energy_n_power_min));
            plan.powerMax = parseNumber(powerMax, plan.powerMin, 30, getString(R.string.energy_n_power_max));
            return plan;
        }
    }

    private void energyScreen(Wire.Network net) {
        Screen screen = screen(getString(R.string.energy_title, net.title));
        String p = net.name() + ":";
        RadioSession device = radio(net);
        Hardware hw = hardware(net, device);
        PowerPolicy.Profile saved = PowerPolicy.Profile.of(prefs.getString(p + "power-profile", "BALANCED"));
        LinearLayout profiles = section(screen, getString(R.string.energy_profile_of, net.title));
        if (mesh != null && mesh.phoneSaverActive()) {
            profiles.addView(label(getString(R.string.energy_phone_low), 13, RECORDING, false));
        }
        android.widget.RadioGroup group = new android.widget.RadioGroup(this);
        for (PowerPolicy.Profile profile : PowerPolicy.Profile.values()) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(profile.title() + "\n" + profile.detail());
            option.setTextColor(TEXT);
            option.setTag(profile.name());
            option.setPadding(dp(6), dp(8), 0, dp(8));
            group.addView(option);
            if (profile == saved) group.check(option.getId());
        }
        profiles.addView(group);
        LinearLayout details = column();
        screen.body.addView(details);
        PlanForm[] form = new PlanForm[1];
        PowerPolicy.Profile[] selected = {saved};
        Runnable render = () -> {
            details.removeAllViews();
            PowerPolicy.Plan plan;
            if (selected[0] == PowerPolicy.Profile.CUSTOM) plan = customPlan(p);
            else plan = PowerPolicy.Plan.preset(selected[0]);
            form[0] = new PlanForm(details, net, hw, plan);
            form[0].editable(selected[0] == PowerPolicy.Profile.CUSTOM);
        };
        group.setOnCheckedChangeListener((radioGroup, id) -> {
            android.widget.RadioButton picked = radioGroup.findViewById(id);
            if (picked == null) return;
            PowerPolicy.Profile next = PowerPolicy.Profile.of(String.valueOf(picked.getTag()));
            if (next == PowerPolicy.Profile.CUSTOM && !prefs.contains(p + "custom:quiet") && selected[0] != PowerPolicy.Profile.CUSTOM) {
                // Personalizado starts from the profile that was selected, so the user changes only what matters.
                SharedPreferences.Editor edit = prefs.edit();

                PowerPolicy.Plan.preset(selected[0]).saveCustom(MeshService.editor(edit), p);
                edit.apply();
            }
            selected[0] = next;
            inPalette(net, render);
        });
        render.run();

        LinearLayout actions = column();
        screen.body.addView(actions);
        // In sync when the app already uses the chosen profile (with the same custom values) and the connected radio
        // already holds what the profile writes to it.
        java.util.function.BooleanSupplier same = () -> {
            if (selected[0] != PowerPolicy.Profile.of(prefs.getString(p + "power-profile", "BALANCED"))) return false;
            if (selected[0] == PowerPolicy.Profile.CUSTOM) {
                try { if (!planKey(form[0].read()).equals(planKey(customPlan(p)))) return false; }
                catch (IllegalArgumentException typing) { return false; }
            }
            RadioSession live = radio(net);
            if (live == null || !live.ready) return true;
            return radioEdit(net, live, activePlan(net), hardware(net, live)).changes.isEmpty();
        };
        applyButton(actions, screen, same, apply -> {
            if (!savePlan(net, selected[0], form[0])) return;
            RadioSession live = radio(net);
            if (live == null || !live.ready) {
                say(getString(R.string.energy_saved_connect, net.title, selected[0].title()));
                apply.saved();
                return;
            }
            applyRadioPlan(net, live, activePlan(net), hardware(net, live), apply);
        });
        if (!prefs.getString(p + "restore", "").isEmpty()) {
            addOption(actions, action(getString(R.string.energy_restore_action), false, () -> restoreRadioPlan(net)));
        }
        actions.addView(label(getString(net == Wire.Network.MESHTASTIC ? R.string.energy_apply_note_mt : R.string.energy_apply_note), 12, DIM, false));
    }

    private PowerPolicy.Plan activePlan(Wire.Network net) {
        return mesh == null ? PowerPolicy.Plan.load(MeshService.settings(prefs), net.name() + ":", false) : mesh.plan(net);
    }

    /** The values a custom plan keeps, to tell whether the screen differs from what is saved. */
    private static String planKey(PowerPolicy.Plan plan) {
        return plan.sleep + "," + plan.quietMinutes + "," + plan.wakeMinutes + "," + plan.reconnectCapSeconds + "," + plan.linkPriority + ","
                + plan.presenceMinutes + "," + plan.radioSaving + "," + plan.screenSeconds + "," + plan.positionMinutes + "," + plan.gpsSeconds + ","
                + plan.telemetryMinutes + "," + plan.wifi + "," + plan.txPower + "," + plan.adaptivePower + "," + plan.lightVoice + ","
                + plan.powerMin + "," + plan.powerMax;
    }

    private PowerPolicy.Plan customPlan(String prefix) {
        java.util.Map<String, Object> copy = new java.util.HashMap<>(prefs.getAll());
        copy.put(prefix + "power-profile", "CUSTOM");
        return PowerPolicy.Plan.load(new PowerPolicy.Settings() {
            @Override public String text(String key, String fallback) { Object v = copy.get(key); return v instanceof String ? (String) v : fallback; }
            @Override public int number(String key, int fallback) { Object v = copy.get(key); return v instanceof Integer ? (Integer) v : fallback; }
            @Override public boolean flag(String key, boolean fallback) { Object v = copy.get(key); return v instanceof Boolean ? (Boolean) v : fallback; }
        }, prefix, false);
    }

    /** Saves the chosen profile (and the custom values) of one radio; false when a value is out of range. */
    private boolean savePlan(Wire.Network net, PowerPolicy.Profile profile, PlanForm form) {
        String p = net.name() + ":";
        SharedPreferences.Editor edit = prefs.edit().putString(p + "power-profile", profile.name());
        if (profile == PowerPolicy.Profile.CUSTOM) {
            try { form.read().saveCustom(MeshService.editor(edit), p); }
            catch (IllegalArgumentException e) { say(e.getMessage()); return false; }
        }
        edit.apply();
        if (mesh != null) mesh.powerSettingsChanged();
        return true;
    }

    /** Changes a plan makes to the radio, with the old values kept for "Restaurar". */
    private static final class RadioEdit {
        final List<String> changes = new ArrayList<>(), restore = new ArrayList<>();
        final java.util.Map<String, Wire.Proto> protos = new java.util.LinkedHashMap<>();
        final java.util.Map<String, List<Integer>> fields = new java.util.LinkedHashMap<>();
        /** MeshCore: the transmit power the plan asks for. */
        int mcTarget;
        /** A change the plan asks for but that is kept on purpose (Wi-Fi in use by the app). */
        String note;

        /** kind "c" = config section, "m" = module section. */
        void set(String kind, int section, Wire.Proto current, int field, int value, String title, java.util.function.IntFunction<String> describe) {
            int old = current.number(field);
            if (old == value) return;
            String key = kind + ":" + section;
            protos.computeIfAbsent(key, k -> new Wire.Proto()).value(field, value);
            fields.computeIfAbsent(key, k -> new ArrayList<>()).add(field);
            if (title != null) changes.add(title + ": " + describe.apply(old) + " → " + describe.apply(value));
            restore.add(key + ":" + field + ":" + old);
        }
    }

    private String onOff(int value) { return getString(value != 0 ? R.string.energy_on : R.string.energy_off); }

    /** What a plan changes in the radio (empty when the radio already holds it). */
    private RadioEdit radioEdit(Wire.Network net, RadioSession device, PowerPolicy.Plan plan, Hardware hw) {
        String p = net.name() + ":";
        RadioEdit edit = new RadioEdit();
        if (net == Wire.Network.MESHCORE) {
            int max = device.mcMaxTxPower > 0 ? device.mcMaxTxPower : 30;
            edit.mcTarget = plan.txPower <= 0 ? max : Math.min(plan.txPower, max);
            if (edit.mcTarget != device.mcTxPower) edit.changes.add(getString(R.string.energy_change_tx_mc, device.mcTxPower, edit.mcTarget));
            return edit;
        }
        java.util.function.IntFunction<String> seconds = v -> v + " s", minutes = v -> v / 60 + " min";
        Wire.Proto power = device.mtSection(3);
        edit.set("c", 3, power, 1, plan.radioSaving ? 1 : 0, getString(R.string.energy_radio_saving), this::onOff);
        if (plan.radioSaving) {
            edit.set("c", 3, power, 4, 60, getString(R.string.energy_bt_awake), seconds);
            // Light sleep exists only on ESP32: on nRF52 and RP2040 the firmware ignores these two.
            if (hw.show(hw.esp32)) {
                edit.set("c", 3, power, 7, 300, getString(R.string.energy_light_sleep), seconds);
                edit.set("c", 3, power, 8, 10, getString(R.string.energy_min_wake), seconds);
            }
        }
        if (hw.show(hw.screen)) edit.set("c", 5, device.mtSection(5), 1, plan.screenSeconds, getString(R.string.energy_screen_on_for), v -> v == 0 ? getString(R.string.conv_default) : v + " s");
        if (hw.show(hw.gps)) {
            Wire.Proto position = device.mtSection(2);
            edit.set("c", 2, position, 1, plan.positionMinutes * 60, getString(R.string.energy_gps_position), minutes);
            edit.set("c", 2, position, 5, plan.gpsSeconds, getString(R.string.energy_gps_update), seconds);
        }
        if (hw.show(hw.wifi) && plan.wifi != PowerPolicy.KEEP) {
            if (plan.wifi == 0 && prefs.getString(p + "endpoint", "").startsWith("tcp")) edit.note = getString(R.string.energy_wifi_kept);
            else edit.set("c", 4, device.mtSection(4), 1, plan.wifi, "Wi-Fi", this::onOff);
        }
        // The firmware's floor with the public default key (30 min, 12 h for routers); below it the radio would never match.
        int telemetryFloor = defaultPrimaryChannel(device) ? (isRouterRole(device.mtSection(1).number(1)) ? 720 : 30) : 0;
        if (hw.module(EXCL_TELEMETRY)) edit.set("m", 6, device.mtModule(6), 1, Math.max(telemetryFloor, plan.telemetryMinutes) * 60, getString(R.string.energy_device_telemetry), minutes);
        edit.set("c", 6, device.mtSection(6), 10, plan.txPower, getString(R.string.energy_tx_power), v -> v <= 0 ? getString(R.string.energy_region_max) : v + " dBm");
        return edit;
    }

    /** Shows what the plan changes in the radio and writes it after confirmation; "apply" follows the answer. */
    private void applyRadioPlan(Wire.Network net, RadioSession device, PowerPolicy.Plan plan, Hardware hw, ApplyButton apply) {
        String p = net.name() + ":";
        RadioEdit edit = radioEdit(net, device, plan, hw);
        String profile = getString(R.string.energy_profile_saved, net.title);
        if (edit.changes.isEmpty()) {
            say(profile + " · " + (edit.note != null ? edit.note : getString(R.string.energy_radio_same)));
            apply.saved();
            return;
        }
        if (net == Wire.Network.MESHCORE) {
            int target = edit.mcTarget;
            new FitDialog(this).setTitle(getString(R.string.energy_apply_mc_title))
                    .setMessage(getString(R.string.energy_apply_mc_message, edit.changes.get(0)))
                    .setNegativeButton(getString(R.string.action_cancel), (d, i) -> say(profile + " · " + getString(R.string.energy_radio_unchanged)))
                    .setPositiveButton(getString(R.string.map_apply), (d, i) -> {
                        int old = device.mcTxPower;
                        if (!stillReady(device)) return;
                        device.setMeshCoreTxPower(target, apply.track(ok -> {
                            if (ok) prefs.edit().putString(p + "restore", "mc:tx:" + old).apply();
                            if (!isDestroyed()) say(ok ? getString(R.string.energy_mc_power_saved) : getString(R.string.energy_mc_power_unconfirmed));
                        }));
                    }).show();
            return;
        }
        StringBuilder message = new StringBuilder();
        for (String change : edit.changes) message.append("• ").append(change).append('\n');
        if (edit.note != null) message.append("• ").append(edit.note).append('\n');
        message.append('\n').append(getString(R.string.energy_apply_mt_note));
        new FitDialog(this).setTitle(getString(R.string.energy_apply_mt_title)).setMessage(message.toString())
                .setNegativeButton(getString(R.string.action_cancel), (d, i) -> say(profile + " · " + getString(R.string.energy_radio_unchanged)))
                .setPositiveButton(getString(R.string.map_apply), (d, i) -> {
                    if (!stillReady(device)) return;
                    String previous = String.join(",", edit.restore);
                    device.meshtasticTransaction(radioSteps(device, edit.protos, edit.fields), apply.track(ok -> {
                        if (ok) prefs.edit().putString(p + "restore", previous).apply();
                        result(getString(R.string.energy_mt_saved), getString(R.string.energy_change_unconfirmed), device).accept(ok);
                    }));
                }).show();
    }

    private static List<Consumer<Consumer<Boolean>>> radioSteps(RadioSession device, java.util.Map<String, Wire.Proto> protos,
                                                                java.util.Map<String, List<Integer>> fields) {
        List<Consumer<Consumer<Boolean>>> steps = new ArrayList<>();
        for (java.util.Map.Entry<String, Wire.Proto> entry : protos.entrySet()) {
            String[] key = entry.getKey().split(":");
            int section = Integer.parseInt(key[1]);
            List<Integer> list = fields.get(entry.getKey());
            int[] numbers = new int[list.size()];
            for (int i = 0; i < numbers.length; i++) numbers[i] = list.get(i);
            Wire.Proto changes = entry.getValue();
            if (key[0].equals("m")) steps.add(done -> device.setMeshtasticModule(section, changes, numbers, done));
            else steps.add(done -> device.setMeshtasticConfig(section, changes, numbers, done));
        }
        return steps;
    }

    private void restoreRadioPlan(Wire.Network net) {
        String p = net.name() + ":";
        RadioSession device = radio(net);
        if (device == null || !device.ready) { say(getString(R.string.energy_connect_to_restore, net.title)); return; }
        String[] entries = prefs.getString(p + "restore", "").split(",");
        new FitDialog(this).setTitle(getString(R.string.energy_restore_title))
                .setMessage(getResources().getQuantityString(R.plurals.energy_restore_message, entries.length, entries.length)
                        + (net == Wire.Network.MESHTASTIC ? " " + getString(R.string.energy_restarts_at_end) : ""))
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.energy_restore), (d, i) -> {
                    if (!stillReady(device)) return;
                    Consumer<Boolean> done = ok -> {
                        if (ok) prefs.edit().remove(p + "restore").apply();
                        if (!isDestroyed()) say(ok ? getString(R.string.energy_restored) : getString(R.string.energy_restore_unconfirmed));
                    };
                    if (net == Wire.Network.MESHCORE) {
                        try { device.setMeshCoreTxPower(Integer.parseInt(entries[0].split(":")[2]), done); }
                        catch (RuntimeException invalid) { done.accept(false); }
                        return;
                    }
                    java.util.Map<String, Wire.Proto> protos = new java.util.LinkedHashMap<>();
                    java.util.Map<String, List<Integer>> fields = new java.util.LinkedHashMap<>();
                    try {
                        for (String entry : entries) {
                            String[] part = entry.split(":");
                            String key = part[0] + ":" + part[1];
                            protos.computeIfAbsent(key, k -> new Wire.Proto()).value(Integer.parseInt(part[2]), Integer.parseInt(part[3]));
                            fields.computeIfAbsent(key, k -> new ArrayList<>()).add(Integer.parseInt(part[2]));
                        }
                    } catch (RuntimeException invalid) { done.accept(false); return; }
                    device.meshtasticTransaction(radioSteps(device, protos, fields), done);
                }).show();
    }

    private void batteryScreen(Wire.Network net) {
        Screen screen = screen(getString(R.string.energy_battery_title, net.title));
        String p = net.name() + ":";
        RadioSession device = radio(net);
        Hardware hw = hardware(net, device);
        String radioId = device != null && device.self != null ? device.self : "";
        java.util.function.Supplier<PowerPolicy.BatteryProfile> stored =
                () -> PowerPolicy.BatteryProfile.load(MeshService.settings(prefs), p, radioId);
        PowerPolicy.BatteryProfile saved = stored.get();
        LinearLayout battery = section(screen, getString(R.string.energy_battery_section, net.title));
        battery.addView(label(radioId.isEmpty() ? getString(R.string.energy_battery_no_radio, net.title)
                : getString(R.string.energy_battery_this_radio, (device.deviceName == null || device.deviceName.isEmpty() ? radioId : device.deviceName)), 12, DIM, false));
        PowerPolicy.Battery[] types = PowerPolicy.Battery.values();
        String[] names = new String[types.length];
        for (int i = 0; i < types.length; i++) names[i] = types[i].title();
        caption(battery, getString(R.string.energy_battery_type_caption));
        android.widget.Spinner type = spinner(getString(R.string.energy_battery_type), names, saved.type.ordinal());
        battery.addView(type);

        caption(battery, getString(R.string.energy_voltage_range));
        android.widget.Spinner range = spinner(getString(R.string.energy_voltage_range), new String[]{getString(R.string.energy_range_default), getString(R.string.energy_range_custom)}, saved.custom ? 1 : 0);
        battery.addView(range);
        LinearLayout customBox = new LinearLayout(this);
        customBox.setOrientation(LinearLayout.VERTICAL);
        // Equalizer: the voltage of each 5 %, dragged on its bar or nudged 10 mV at a time.
        caption(customBox, getString(R.string.energy_curve_caption));
        BatteryCurveView curve = new BatteryCurveView(this, ACCENT, PANEL, DIM, LINE);
        java.util.function.ToIntFunction<PowerPolicy.Battery> lowMv = chem -> (int) Math.round(chem.lowest() * 1000);
        java.util.function.ToIntFunction<PowerPolicy.Battery> highMv = chem -> (int) Math.round(chem.highest() * 1000);
        curve.set(saved.custom && saved.points != null ? saved.points : PowerPolicy.BatteryProfile.curvePoints(saved.type),
                lowMv.applyAsInt(saved.type), highMv.applyAsInt(saved.type));
        customBox.addView(curve, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout nudge = new LinearLayout(this);
        nudge.setOrientation(LinearLayout.HORIZONTAL);
        nudge.setGravity(Gravity.CENTER_VERTICAL);
        TextView pointText = label("", 15, ACCENT, true);
        pointText.setGravity(Gravity.CENTER);
        Runnable showPoint = () -> pointText.setText(getString(R.string.energy_curve_point, curve.selected() * 5,
                curve.points()[curve.selected()] / 1000d));
        Button down = action("−", false, () -> curve.nudge(-1));
        Button up = action("+", false, () -> curve.nudge(1));
        down.setContentDescription(getString(R.string.energy_curve_down));
        up.setContentDescription(getString(R.string.energy_curve_up));
        down.setTextSize(22);
        up.setTextSize(22);
        nudge.addView(down, new LinearLayout.LayoutParams(dp(64), dp(48)));
        nudge.addView(pointText, new LinearLayout.LayoutParams(0, -2, 1));
        nudge.addView(up, new LinearLayout.LayoutParams(dp(64), dp(48)));
        LinearLayout.LayoutParams nudgeLp = new LinearLayout.LayoutParams(-1, -2);
        nudgeLp.topMargin = dp(6);
        customBox.addView(nudge, nudgeLp);
        curve.setListener(showPoint::run);
        showPoint.run();
        LinearLayout shapes = row();
        weight(shapes, action(getString(R.string.energy_shape_curve_short), false, () -> {
            PowerPolicy.Battery chem = types[type.getSelectedItemPosition()];
            curve.set(PowerPolicy.BatteryProfile.curvePoints(chem), lowMv.applyAsInt(chem), highMv.applyAsInt(chem));
            showPoint.run();
        }));
        weight(shapes, action(getString(R.string.energy_shape_linear_short), false, () -> {
            PowerPolicy.Battery chem = types[type.getSelectedItemPosition()];
            int[] now = curve.points();
            curve.set(PowerPolicy.BatteryProfile.linePoints(now[0], now[now.length - 1]), lowMv.applyAsInt(chem), highMv.applyAsInt(chem));
            showPoint.run();
        }));
        customBox.addView(shapes);
        customBox.addView(label(getString(R.string.energy_curve_note), 12, DIM, false));
        battery.addView(customBox);

        android.widget.Spinner source = null;
        if (net == Wire.Network.MESHTASTIC) {
            caption(battery, getString(R.string.energy_source));
            source = spinner(getString(R.string.energy_source), new String[]{getString(R.string.energy_source_firmware), getString(R.string.energy_source_app)}, saved.appCalc ? 1 : 0);
            battery.addView(source);
            battery.addView(label(getString(R.string.energy_source_note), 12, DIM, false));
        }
        android.widget.Spinner sourceChoice = source;

        caption(battery, getString(R.string.energy_offset_caption));
        EditText offsetField = voltsField(getString(R.string.energy_offset), saved.offsetMv / 1000d);
        offsetField.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        if (saved.offsetMv == 0) offsetField.setText("0");
        battery.addView(offsetField);
        Button calibrate = action(getString(R.string.energy_calibrate), false, () -> {
            RadioSession now = radio(net);
            PowerPolicy.BatteryProfile form = batteryForm(types, type, range, curve, sourceChoice, offsetField, saved);
            if (now == null || now.voltage == null) { say(getString(R.string.energy_no_voltage)); return; }
            Double average = now.voltages.average(System.currentTimeMillis());
            double measured = average != null ? average : now.voltage;
            double offset = form.fullVolts() - measured;
            if (Math.abs(offset) > 0.5) { say(getString(R.string.energy_calibrate_far)); return; }
            new FitDialog(this).setTitle(getString(R.string.energy_calibrate_title))
                    .setMessage(getString(R.string.energy_calibrate_message, measured, form.fullVolts(), offset))
                    .setPositiveButton(getString(R.string.energy_apply_offset), (d, w) -> offsetField.setText(String.format(Locale.getDefault(), "%.2f", offset)))
                    .setNegativeButton(getString(R.string.action_cancel), null).show();
        });
        addOption(battery, calibrate);

        TextView preview = label("", 14, TEXT, false);
        preview.setPadding(0, dp(10), 0, 0);
        battery.addView(preview);
        TextView warning = label("", 12, DANGER, false);
        battery.addView(warning);

        SeekBar minimum = percentSlider(battery, getString(R.string.energy_min_limit), 0, 50, prefs.getInt(p + "battery-min", 15), "%");
        CheckBox shutdown = check(getString(R.string.energy_shutdown), prefs.getBoolean(p + "battery-shutdown", false));
        boolean canShutdown = net == Wire.Network.MESHTASTIC && hw.show(hw.shutdown);
        if (canShutdown) battery.addView(shutdown);
        SeekBar maximum = percentSlider(battery, getString(R.string.energy_max_limit), 50, 100, prefs.getInt(p + "battery-max", 100), "%");
        battery.addView(label(getString(canShutdown ? R.string.energy_limits_note_shutdown
                : net == Wire.Network.MESHCORE ? R.string.energy_limits_note_mc : R.string.energy_limits_note), 12, DIM, false));
        Sync sync = new Sync(null)
                .bind(() -> batteryForm(types, type, range, curve, sourceChoice, offsetField, saved).signature(),
                        r -> stored.get().signature())
                .bind(minimum::getProgress, r -> prefs.getInt(p + "battery-min", 15))
                .bind(maximum::getProgress, r -> prefs.getInt(p + "battery-max", 100) - 50);
        if (canShutdown) sync.box(shutdown, r -> prefs.getBoolean(p + "battery-shutdown", false));
        applyButton(battery, screen, sync::inSync, apply -> {
            PowerPolicy.BatteryProfile form = batteryForm(types, type, range, curve, sourceChoice, offsetField, saved);
            String problem = form.custom ? form.problem() : null;
            if (problem != null) { say(problem); return; }
            SharedPreferences.Editor edit = prefs.edit();
            form.save(MeshService.editor(edit), p, radioId);
            edit.putInt(p + "battery-min", minimum.getProgress()).putInt(p + "battery-max", maximum.getProgress() + 50)
                    .putBoolean(p + "battery-shutdown", canShutdown && shutdown.isChecked()).apply();
            if (mesh != null) mesh.powerSettingsChanged();
            say(getString(R.string.energy_battery_saved, net.title));
            apply.saved();
        });

        // Live preview: the reading with the form's values, the minimum in volts, and readings that do not fit the chemistry.
        int[] lastType = {type.getSelectedItemPosition()};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!screen.dialog.isShowing()) return;
            customBox.setVisibility(range.getSelectedItemPosition() == 1 ? View.VISIBLE : View.GONE);
            int chosen = type.getSelectedItemPosition();
            if (chosen != lastType[0]) {
                lastType[0] = chosen;
                PowerPolicy.Battery now = types[chosen];
                if (range.getSelectedItemPosition() == 1) {
                    new FitDialog(this).setTitle(getString(R.string.energy_voltage_range))
                            .setMessage(getString(R.string.energy_use_default_range,
                                    PowerPolicy.BatteryProfile.shortName(now), now.empty(), now.full()))
                            .setPositiveButton(getString(R.string.energy_use_default), (d, w) -> {
                                curve.set(PowerPolicy.BatteryProfile.curvePoints(now), lowMv.applyAsInt(now), highMv.applyAsInt(now));
                                showPoint.run();
                            })
                            .setNegativeButton(getString(R.string.energy_keep_mine), (d, w) ->
                                    curve.set(curve.points(), lowMv.applyAsInt(now), highMv.applyAsInt(now))).show();
                } else {
                    curve.set(PowerPolicy.BatteryProfile.curvePoints(now), lowMv.applyAsInt(now), highMv.applyAsInt(now));
                    showPoint.run();
                }
            }
            PowerPolicy.BatteryProfile form = batteryForm(types, type, range, curve, sourceChoice, offsetField, saved);
            String problem = form.custom ? form.problem() : null;
            StringBuilder text = new StringBuilder(getString(R.string.energy_range_used,
                    form.emptyVolts(), form.fullVolts()));
            RadioSession live = radio(net);
            String mismatch = null;
            if (problem == null && live != null && live.voltage != null) {
                Double average = live.voltages.average(System.currentTimeMillis());
                double volts = average != null ? average : live.voltage;
                boolean firmware = live.battery != null && live.battery >= 0 && live.battery <= 100 && !form.appCalc;
                text.append('\n').append(getString(R.string.energy_now_volts, volts));
                if (form.offsetMv != 0) text.append(" ").append(getString(R.string.energy_corrected, form.corrected(volts)));
                text.append(live.externalPower ? " · " + getString(R.string.energy_external_power)
                        : firmware ? " → " + getString(R.string.energy_firmware_percent, live.battery)
                        : " → ≈" + form.percent(volts) + " %");
                if (!live.externalPower) mismatch = form.mismatch(live.voltage, live.voltages.highest(System.currentTimeMillis()));
            }
            if (problem == null && minimum.getProgress() > 0)
                text.append('\n').append(getString(R.string.energy_min_volts, minimum.getProgress(), form.voltageFor(minimum.getProgress())));
            preview.setText(text);
            String alert = problem != null ? problem : mismatch;
            warning.setText(alert == null ? "" : "⚠ " + alert);
            warning.setVisibility(alert == null ? View.GONE : View.VISIBLE);
            preview.postDelayed(tick[0], 400);
        };
        preview.post(tick[0]);
    }

    /** A voltage field (accepts "3,35" or "3.35"). */
    private EditText voltsField(String hint, double value) {
        EditText input = field(hint, String.format(Locale.getDefault(), "%.2f", value));
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.,-"));
        return input;
    }

    /** Millivolts typed in a voltage field, or {@code fallback} when empty or not a number. */
    private static int millivolts(EditText field, int fallback) {
        String text = field.getText().toString().trim().replace(',', '.');
        if (text.isEmpty() || text.equals("-")) return fallback;
        try { return (int) Math.round(Double.parseDouble(text) * 1000); } catch (NumberFormatException bad) { return fallback; }
    }

    /** The battery profile the Bateria screen's fields describe. */
    private static PowerPolicy.BatteryProfile batteryForm(PowerPolicy.Battery[] types, android.widget.Spinner type, android.widget.Spinner range,
                                                          BatteryCurveView curve, android.widget.Spinner source, EditText offset,
                                                          PowerPolicy.BatteryProfile saved) {
        PowerPolicy.BatteryProfile form = PowerPolicy.BatteryProfile.defaults(types[type.getSelectedItemPosition()]);
        form.custom = range.getSelectedItemPosition() == 1;
        if (form.custom) form.usePoints(curve.points());
        form.appCalc = source == null ? saved.appCalc : source.getSelectedItemPosition() == 1;
        form.offsetMv = Math.max(-500, Math.min(500, millivolts(offset, 0)));
        return form;
    }

    private String airtimeSummary() {
        List<String> parts = new ArrayList<>();
        long now = SystemClock.elapsedRealtime();
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession radio = mesh == null ? null : mesh.session(net);
            if (radio == null) continue;
            parts.add(getString(R.string.energy_air_of_hour, net.title, airPercent(radio.airtime.used(now, null, false))));
        }
        return parts.isEmpty() ? getString(R.string.energy_auto_up_to, (mesh == null ? AirtimeBudget.DEFAULT_PERCENT : mesh.airtimePercent(Wire.Network.MESHTASTIC)))
                : String.join(" · ", parts);
    }

    private static String airPercent(long ms) {
        return String.format(Locale.getDefault(), ms * 100.0 / AirtimeBudget.HOUR < 10 ? "%.1f %%" : "%.0f %%", ms * 100.0 / AirtimeBudget.HOUR);
    }

    private static String airSeconds(long ms) {
        return ms < 60_000 ? String.format(Locale.getDefault(), "%.1f s", ms / 1000.0)
                : String.format(Locale.getDefault(), "%d min %02d s", ms / 60_000, ms / 1000 % 60);
    }

    /**
     * "Tempo de ar": how long this phone's radios transmitted in the last hour, by kind, and the share of the hour the
     * app may use by itself (receipts, presence, retries, automatic position, gateway, group control).
     */
    private void airtimeScreen() {
        Screen screen = screen(getString(R.string.energy_airtime));
        LinearLayout intro = section(screen, getString(R.string.energy_shared_channel));
        intro.addView(label(getString(R.string.energy_airtime_intro, (int) AirtimeBudget.BUSY_CHANNEL), 12, DIM, false));
        long now = SystemClock.elapsedRealtime();
        for (Wire.Network net : Wire.Network.values()) {
            LinearLayout box = section(screen, net.title);
            RadioSession radio = mesh == null ? null : mesh.session(net);
            if (radio == null) box.addView(label(getString(R.string.energy_radio_not_connected, net.title), 13, DIM, false));
            else {
                long all = radio.airtime.used(now, null, false), auto = radio.airtime.used(now, null, true);
                box.addView(label(getString(R.string.energy_last_hour, airSeconds(all), airPercent(all),
                        airSeconds(auto), airPercent(auto)), 14, TEXT, true));
                for (AirtimeBudget.Kind kind : AirtimeBudget.Kind.values()) {
                    long used = radio.airtime.used(now, kind, false);
                    if (used > 0) box.addView(label("• " + kind.title() + ": " + airSeconds(used), 13, DIM, false));
                }
                int held = radio.airtime.held(now);
                if (held > 0) box.addView(label(getResources().getQuantityString(R.plurals.energy_held, held, held), 13, ACCENT, false));
                if (net == Wire.Network.MESHTASTIC && radio.channelUse != null) box.addView(label(getString(R.string.energy_channel_use,
                        radio.channelUse), 13,
                        radio.channelUse > AirtimeBudget.BUSY_CHANNEL ? RECORDING : DIM, false));
            }
            String key = net.name() + ":airtime-percent";
            int current = mesh != null ? mesh.airtimePercent(net) : AirtimeBudget.DEFAULT_PERCENT;
            String[] levels = new String[AirtimeBudget.MAX_PERCENT - AirtimeBudget.MIN_PERCENT + 1];
            for (int i = 0; i < levels.length; i++) {
                int percent = AirtimeBudget.MIN_PERCENT + i;
                levels[i] = getString(R.string.energy_auto_level, percent, percent * 36)
                        + (percent == AirtimeBudget.DEFAULT_PERCENT ? " · " + getString(R.string.conv_default) : "");
            }
            android.widget.Spinner limit = spinner(getString(R.string.energy_auto_limit, net.title), levels, current - AirtimeBudget.MIN_PERCENT);
            limit.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    prefs.edit().putInt(key, AirtimeBudget.MIN_PERCENT + position).apply();
                }
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            });
            box.addView(limit);
        }
        LinearLayout rules = section(screen, getString(R.string.energy_good_practice));
        rules.addView(label(getString(R.string.energy_rules_note, 1, 10), 12, DIM, false));
    }

    private String relaySummary() {
        List<String> on = new ArrayList<>();
        for (Wire.Network net : Wire.Network.values()) if (prefs.getBoolean(net.name() + ":relay-voice", false)) on.add(net.title);
        return on.isEmpty() ? getString(R.string.energy_relay_off) : getString(R.string.energy_relay_on, String.join(" " + getString(R.string.energy_and) + " ", on));
    }

    /** "Retransmitir áudios": the app keeps unconfirmed direct clips and resends them, one switch per network. */
    private void relayScreen() {
        Screen screen = screen(getString(R.string.energy_relay_title));
        LinearLayout box = section(screen, getString(R.string.energy_relay_section));
        box.addView(label(getString(R.string.energy_relay_note), 12, DIM, false));
        for (Wire.Network net : Wire.Network.values()) {
            String key = net.name() + ":relay-voice";
            CheckBox relay = check(net.title, prefs.getBoolean(key, false));
            relay.setOnCheckedChangeListener((view, checked) -> prefs.edit().putBoolean(key, checked).apply());
            box.addView(relay);
        }
    }

    private String linkSummary(Wire.Network net) {
        boolean message = prefs.getBoolean(net.name() + ":wake-message", true), open = prefs.getBoolean(net.name() + ":wake-open", true);
        if (message && open) return getString(R.string.energy_link_both);
        if (message) return getString(R.string.energy_link_message);
        if (open) return getString(R.string.energy_link_open);
        return getString(R.string.energy_link_interval);
    }

    private void linkScreen(Wire.Network net) {
        Screen screen = screen(getString(R.string.energy_link_title, net.title));
        String p = net.name() + ":";
        LinearLayout box = section(screen, getString(R.string.energy_auto_reconnect));
        CheckBox message = check(getString(R.string.energy_wake_message), prefs.getBoolean(p + "wake-message", true));
        message.setOnCheckedChangeListener((view, checked) -> { prefs.edit().putBoolean(p + "wake-message", checked).apply(); if (mesh != null) mesh.update(); });
        box.addView(message);
        box.addView(label(getString(net == Wire.Network.MESHTASTIC ? R.string.energy_link_note_mt : R.string.energy_link_note_mc), 12, DIM, false));
        CheckBox open = check(getString(R.string.energy_wake_open), prefs.getBoolean(p + "wake-open", true));
        open.setOnCheckedChangeListener((view, checked) -> prefs.edit().putBoolean(p + "wake-open", checked).apply());
        box.addView(open);
        box.addView(label(getString(R.string.energy_link_open_note), 12, DIM, false));
        String status = mesh == null ? null : mesh.reconnectStatus(net);
        if (status != null) box.addView(label(status, 13, ACCENT, false));
        if (mesh != null && mesh.autoReconnect(net)) addOption(box, action(getString(R.string.energy_reconnect_now), false, () -> { mesh.reconnectNow(net); say(getString(R.string.msg_reconnecting_to, net.title)); }));
    }

    private void hopScreen(Wire.Network net) {
        Screen screen = screen(getString(R.string.energy_hops_title, net.title));
        String p = net.name() + ":";
        LinearLayout box = section(screen, getString(R.string.energy_hops_section));
        box.addView(label(getString(R.string.energy_hops_note), 12, DIM, false));
        String[] hops = {"1", "2", "3", "4", "5", "6", "7"};
        caption(box, getString(R.string.energy_hop_min));
        android.widget.Spinner min = spinner(getString(R.string.energy_hop_min), hops, prefs.getInt(p + "hop-min", 1) - 1);
        box.addView(min);
        caption(box, getString(R.string.energy_hop_max));
        android.widget.Spinner max = spinner(getString(R.string.energy_hop_max), hops, prefs.getInt(p + "hop-max", 3) - 1);
        box.addView(max);
        Sync sync = new Sync(null).pick(min, r -> prefs.getInt(p + "hop-min", 1) - 1).pick(max, r -> prefs.getInt(p + "hop-max", 3) - 1);
        applyButton(box, screen, sync::inSync, apply -> {
            int low = min.getSelectedItemPosition() + 1, high = max.getSelectedItemPosition() + 1;
            if (low > high) { say(getString(R.string.energy_hop_min_over)); return; }
            prefs.edit().putInt(p + "hop-min", low).putInt(p + "hop-max", high).apply();
            say(getString(R.string.energy_hops_saved, low, high));
            apply.saved();
        });
    }

    /** Sound, vibration, priority and light of one kind of notification; each change recreates its channel. */
    private void notificationStyle(Screen screen, String type) {
        LinearLayout box = section(screen, NotifyStyle.title(this, type));
        caption(box, getString(R.string.energy_sound));
        Button sound = action(NotifyStyle.soundTitle(this, prefs, type), false, null);
        sound.setOnClickListener(v -> pickNotificationSound(type, sound));
        addOption(box, sound);
        caption(box, getString(R.string.energy_vibration));
        Button vibe = action(NotifyStyle.vibeNames(this)[NotifyStyle.vibe(prefs, type)], false, null);
        vibe.setOnClickListener(v -> pickVibration(type, vibe));
        addOption(box, vibe);
        if (!type.equals(NotifyStyle.ALERTS)) box.addView(label(getString(R.string.energy_follow_mode), 12, DIM, false));
        CheckBox high = check(getString(R.string.energy_high_priority), NotifyStyle.high(prefs, type));
        high.setOnCheckedChangeListener((view, checked) -> {
            prefs.edit().putBoolean("notify-" + type + "-high", checked).apply();
            NotifyStyle.changed(this, prefs, type);
        });
        box.addView(high);
        CheckBox light = check(getString(R.string.energy_light), NotifyStyle.light(prefs, type));
        light.setOnCheckedChangeListener((view, checked) -> {
            prefs.edit().putBoolean("notify-" + type + "-light", checked).apply();
            NotifyStyle.changed(this, prefs, type);
        });
        box.addView(light);
        addOption(box, action(getString(R.string.energy_android_settings), false, () -> {
            String id = NotifyStyle.ensure(this, prefs, type);
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())
                        .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, id));
            } catch (android.content.ActivityNotFoundException missing) { say(getString(R.string.energy_no_channel_settings)); }
        }));
        box.addView(label(getString(R.string.energy_override_note), 12, DIM, false));
    }

    /** Lists the phone's own notification sounds (RingtoneManager) with a preview on each tap. */
    private void pickNotificationSound(String type, Button shown) {
        android.media.RingtoneManager manager = new android.media.RingtoneManager(this);
        manager.setType(android.media.RingtoneManager.TYPE_NOTIFICATION);
        List<String> titles = new ArrayList<>(), uris = new ArrayList<>();
        titles.add(getString(R.string.energy_silent)); uris.add(NotifyStyle.SILENT);
        titles.add(getString(R.string.energy_system_default)); uris.add(NotifyStyle.DEFAULT);
        try (android.database.Cursor cursor = manager.getCursor()) {
            while (cursor.moveToNext()) {
                titles.add(cursor.getString(android.media.RingtoneManager.TITLE_COLUMN_INDEX));
                uris.add(manager.getRingtoneUri(cursor.getPosition()).toString());
            }
        } catch (RuntimeException unreadable) { say(getString(R.string.energy_sounds_unlisted)); }
        int current = Math.max(0, uris.indexOf(NotifyStyle.sound(prefs, type)));
        int[] chosen = {current};
        android.media.Ringtone[] playing = {null};
        Runnable stop = () -> { if (playing[0] != null) playing[0].stop(); playing[0] = null; };
        new FitDialog(this).setTitle(getString(R.string.energy_sound_of, NotifyStyle.title(this, type)))
                .setSingleChoiceItems(titles.toArray(new String[0]), current, (d, which) -> {
                    chosen[0] = which;
                    stop.run();
                    if (which == 0) return;
                    android.net.Uri uri = which == 1 ? android.provider.Settings.System.DEFAULT_NOTIFICATION_URI : android.net.Uri.parse(uris.get(which));
                    playing[0] = android.media.RingtoneManager.getRingtone(this, uri);
                    if (playing[0] != null) playing[0].play();
                })
                .setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.energy_use), (d, i) -> {
                    prefs.edit().putString("notify-" + type + "-sound", uris.get(chosen[0]))
                            .putString("notify-" + type + "-sound-title", titles.get(chosen[0])).apply();
                    NotifyStyle.changed(this, prefs, type);
                    shown.setText(NotifyStyle.soundTitle(this, prefs, type));
                })
                .setOnDismissListener(d -> stop.run()).show();
    }

    private android.media.AudioTrack melodyTrack;

    /** Plays a buzzer melody on the phone as a square wave, close to what a passive buzzer sounds like. */
    private void playMelody(String text) {
        short[] pcm;
        try { pcm = Rtttl.pcm(text, 22050); } catch (IllegalArgumentException e) { say(getString(R.string.energy_bad_melody, e.getMessage())); return; }
        if (pcm.length == 0) return;
        if (melodyTrack != null) { try { melodyTrack.stop(); } catch (IllegalStateException ignored) { } melodyTrack.release(); }
        melodyTrack = new android.media.AudioTrack.Builder()
                .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(22050).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.length * 2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build();
        melodyTrack.write(pcm, 0, pcm.length);
        melodyTrack.play();
    }

    private void pickVibration(String type, Button shown) {
        int current = NotifyStyle.vibe(prefs, type);
        int[] chosen = {current};
        android.os.Vibrator vibrator = getSystemService(android.os.Vibrator.class);
        new FitDialog(this).setTitle(getString(R.string.energy_vibration_of, NotifyStyle.title(this, type)))
                .setSingleChoiceItems(NotifyStyle.vibeNames(this), current, (d, which) -> {
                    chosen[0] = which;
                    if (vibrator == null || !vibrator.hasVibrator()) return;
                    vibrator.cancel();
                    long[] pattern = NotifyStyle.VIBES[which];
                    if (pattern != null) vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
                    else if (which == 1 && Build.VERSION.SDK_INT >= 29)
                        vibrator.vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_DOUBLE_CLICK));
                })
                .setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.energy_use), (d, i) -> {
                    prefs.edit().putInt("notify-" + type + "-vibe", chosen[0]).apply();
                    NotifyStyle.changed(this, prefs, type);
                    shown.setText(NotifyStyle.vibeNames(this)[chosen[0]]);
                })
                .setOnDismissListener(d -> { if (vibrator != null) vibrator.cancel(); }).show();
    }

    private void notificationSettings() {
        Screen screen = screen(getString(R.string.energy_notifications_title));
        soundGrid(screen);
        LinearLayout background = section(screen, getString(R.string.energy_messages));
        CheckBox notify = check(getString(R.string.energy_notify_new), prefs.getBoolean("notify", true));
        notify.setOnCheckedChangeListener((view, checked) -> {
            if (mesh != null) mesh.notifier.setEnabled(checked);
            else prefs.edit().putBoolean("notify", checked).apply();
            if (checked && Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION);
            }
        });
        background.addView(notify);
        background.addView(label(getString(R.string.energy_mute_note), 13, DIM, false));
        android.app.NotificationManager system = getSystemService(android.app.NotificationManager.class);
        if (system != null && system.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
            background.addView(label(getString(R.string.energy_dnd_on), 13, RECORDING, false));

        for (String type : NotifyStyle.TYPES) notificationStyle(screen, type);

        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        boolean exempt = power != null && power.isIgnoringBatteryOptimizations(getPackageName());
        LinearLayout keep = section(screen, getString(R.string.energy_background));
        keep.addView(label(exempt ? getString(R.string.energy_unrestricted)
                : getString(R.string.energy_restricted), 13, exempt ? DIM : RECORDING, false));
        if (!exempt) addOption(keep, action(getString(R.string.energy_allow_unrestricted), true, this::requestUnrestricted));
    }

    // ---- Notificações e sons: one grid for the phone and both radios ----

    private static final int SOUND = 0, VIBRA = 1, LIGHT = 2, URGENT = 3;
    private String[] soundRows() {
        return new String[]{getString(R.string.pref_row_sound), getString(R.string.pref_row_vibration), getString(R.string.pref_row_light),
                getString(R.string.pref_row_alerts_only)};
    }

    private String[] soundColumns() {
        return new String[]{getString(R.string.pref_column_phone), "Meshtastic", "MeshCore"};
    }
    /** External Notification fields per output: {message, bell}. */
    private static final int[][] MT_ALERT_FIELDS = {{11, 13}, {10, 12}, {5, 6}};

    /** What each cell of the grid is now, read where it takes effect: the phone's channels and the radios. */
    private boolean[][] soundNow() {
        boolean[][] now = new boolean[3][4];
        String d = NotifyStyle.DIRECT, g = NotifyStyle.GROUP;
        now[0][SOUND] = !NotifyStyle.SILENT.equals(NotifyStyle.sound(prefs, d)) || !NotifyStyle.SILENT.equals(NotifyStyle.sound(prefs, g));
        now[0][VIBRA] = NotifyStyle.vibe(prefs, d) != 0 || NotifyStyle.vibe(prefs, g) != 0;
        now[0][LIGHT] = NotifyStyle.light(prefs, d) || NotifyStyle.light(prefs, g);
        RadioSession mt = radio(Wire.Network.MESHTASTIC), mc = radio(Wire.Network.MESHCORE);
        if (mt != null && mt.ready) {
            Wire.Proto notify = mt.mtModule(3);
            boolean anyMessage = false, anyBell = false;
            for (int r = 0; r < 3; r++) {
                boolean message = notify.number(MT_ALERT_FIELDS[r][0]) != 0, bell = notify.number(MT_ALERT_FIELDS[r][1]) != 0;
                now[1][r] = message || bell;
                anyMessage |= message;
                anyBell |= bell;
            }
            now[1][URGENT] = !anyMessage && anyBell;
        }
        now[2][SOUND] = mc != null && mc.ready && Boolean.TRUE.equals(mc.mcBuzzer);
        return now;
    }

    private void soundGrid(Screen screen) {
        LinearLayout card = section(screen, getString(R.string.pref_sounds_alerts));
        RadioSession mt = radio(Wire.Network.MESHTASTIC), mc = radio(Wire.Network.MESHCORE);
        boolean mtReady = mt != null && mt.ready, mcReady = mc != null && mc.ready;
        Hardware hw = hardware(Wire.Network.MESHTASTIC, mt);
        boolean extnotif = mtReady && hw.module(EXCL_EXTNOTIF);
        boolean mcBuzzer = mcReady && mc.mcBuzzer != null;
        boolean[][] has = {
                {true, true, true, false},
                {extnotif && hw.show(hw.buzzer), extnotif && hw.show(hw.vibra), extnotif && hw.show(hw.led), extnotif},
                {mcBuzzer, false, false, false}};
        String[] status = {
                getString(R.string.pref_this_device),
                !mtReady ? getString(R.string.pref_disconnected) : !extnotif ? getString(R.string.pref_no_fw_alerts) : getString(R.string.pref_connected),
                !mcReady ? getString(R.string.pref_disconnected) : !mc.meshCoreCli() ? getString(R.string.pref_old_firmware) : !mc.mcBuzzerRead ? getString(R.string.pref_reading) : mcBuzzer ? getString(R.string.pref_connected) : getString(R.string.pref_no_buzzer)};
        // The buzzer of a MeshCore radio is known only after asking it; the screen is redrawn when the answer comes.
        if (mcReady && mc.meshCoreCli() && !mc.mcBuzzerRead) mc.meshCoreBuzzer(state -> runOnUiThread(() -> {
            if (screen.dialog.isShowing()) { screen.dialog.dismiss(); notificationSettings(); }
        }));

        card.addView(label(getString(R.string.pref_sound_grid_intro), 13, DIM, false));
        boolean[][] now = soundNow();
        CheckBox[][] cells = new CheckBox[3][4];
        CheckBox[] links = new CheckBox[3];
        boolean[] syncing = {false};

        LinearLayout head = gridRow();
        head.addView(new View(this), gridCell(true));
        for (int c = 0; c < 3; c++) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView title = label(soundColumns()[c], 14, TEXT, true);
            title.setGravity(Gravity.CENTER);
            TextView state = label(status[c], 11, DIM, false);
            state.setGravity(Gravity.CENTER);
            column.addView(title);
            column.addView(state);
            head.addView(column, gridCell(false));
        }
        card.addView(head);

        for (int r = 0; r < 4; r++) {
            LinearLayout line = gridRow();
            line.addView(label(soundRows()[r], 14, TEXT, false), gridCell(true));
            for (int c = 0; c < 3; c++) {
                if (!has[c][r]) {
                    TextView none = label("—", 15, DIM, false);
                    none.setGravity(Gravity.CENTER);
                    line.addView(none, gridCell(false));
                    continue;
                }
                CheckBox cell = new CheckBox(this);
                cell.setChecked(now[c][r]);
                cell.setContentDescription(soundRows()[r] + " · " + soundColumns()[c]);
                cells[c][r] = cell;
                int column = c, row = r;
                cell.setOnCheckedChangeListener((view, on) -> {
                    if (syncing[0] || links[column] == null || !links[column].isChecked()) return;
                    syncing[0] = true;
                    for (int other = 0; other < 3; other++) {
                        if (other != column && links[other] != null && links[other].isChecked() && cells[other][row] != null) {
                            cells[other][row].setChecked(on);
                        }
                    }
                    syncing[0] = false;
                });
                line.addView(centered(cell), gridCell(false));
            }
            card.addView(line);
        }

        // ---- Aplicar a todos: the links sit under the columns they belong to ----
        caption(card, getString(R.string.pref_apply_to_all));
        LinearLayout linkRow = gridRow();
        linkRow.addView(label(getString(R.string.pref_link), 14, TEXT, false), gridCell(true));
        for (int c = 0; c < 3; c++) {
            boolean usable = has[c][SOUND] || has[c][VIBRA] || has[c][LIGHT];
            if (!usable) {
                TextView none = label("—", 15, DIM, false);
                none.setGravity(Gravity.CENTER);
                linkRow.addView(none, gridCell(false));
                continue;
            }
            CheckBox link = new CheckBox(this);
            String key = "sound-link-" + c;
            link.setChecked(prefs.getBoolean(key, true));
            link.setContentDescription(getString(R.string.pref_link_column, soundColumns()[c]));
            link.setOnCheckedChangeListener((view, on) -> prefs.edit().putBoolean(key, on).apply());
            links[c] = link;
            linkRow.addView(centered(link), gridCell(false));
        }
        card.addView(linkRow);

        // Presets: {sound, vibration, light, urgent} for the phone and for the radios; null keeps the cell as it is.
        String[] presetNames = {getString(R.string.pref_preset_all), getString(R.string.pref_preset_alerts), getString(R.string.pref_preset_silence)};
        Boolean[][][] presets = {
                {{true, true, true, false}, {true, true, true, false}},
                {{false, true, true, null}, {true, true, true, true}},
                {{false, false, null, null}, {false, false, null, null}}};
        LinearLayout presetRow = row();
        for (int p = 0; p < presetNames.length; p++) {
            Boolean[][] preset = presets[p];
            Button button = action(presetNames[p], false, () -> {
                boolean anyLinked = false;
                for (CheckBox link : links) anyLinked |= link != null && link.isChecked();
                syncing[0] = true;
                for (int c = 0; c < 3; c++) {
                    if (anyLinked && (links[c] == null || !links[c].isChecked())) continue;
                    Boolean[] values = preset[c == 0 ? 0 : 1];
                    for (int r = 0; r < 4; r++) if (cells[c][r] != null && values[r] != null) cells[c][r].setChecked(values[r]);
                }
                syncing[0] = false;
            });
            presetRow.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        card.addView(presetRow);
        card.addView(label(getString(R.string.pref_presets_help), 12, DIM, false));

        android.widget.Switch auto = toggle(getString(R.string.pref_sound_auto));
        auto.setChecked(prefs.getBoolean(MeshService.SOUND_AUTO, false));
        auto.setOnCheckedChangeListener((view, on) -> prefs.edit().putBoolean(MeshService.SOUND_AUTO, on).apply());
        card.addView(auto);
        card.addView(label(getString(R.string.pref_sound_auto_help),
                12, DIM, false));
        for (RadioSession radio : new RadioSession[]{mt, mc}) {
            if (radio != null && radio.ready && prefs.getString(MeshService.autoMutedKey(radio), null) != null) {
                card.addView(label(getString(R.string.pref_sound_auto_now, radio.network.title), 12, ACCENT, false));
            }
        }
        if (mtReady && firmwareAtLeast(mt.firmware, 2, 7) && mt.mtSection(1).number(13) != 0) {
            card.addView(label(getString(R.string.pref_mt_buzzer_mode, mtBuzzerModes()[Math.max(0, Math.min(4, mt.mtSection(1).number(13)))]), 12, DIM, false));
        }
        if (mcReady && mc.mcBuzzerRead && !mcBuzzer) {
            card.addView(label(getString(R.string.pref_mc_no_buzzer),
                    12, DIM, false));
        }

        Sync sync = new Sync(null);
        for (int c = 0; c < 3; c++) for (int r = 0; r < 4; r++) {
            if (cells[c][r] == null) continue;
            int column = c, row = r;
            sync.box(cells[c][r], ignored -> soundNow()[column][row]);
        }
        applyButton(card, screen, sync::inSync, apply -> {
            boolean[][] stored = soundNow(), want = new boolean[3][4];
            boolean[] changed = new boolean[3];
            for (int c = 0; c < 3; c++) for (int r = 0; r < 4; r++) {
                want[c][r] = cells[c][r] != null ? cells[c][r].isChecked() : stored[c][r];
                changed[c] |= want[c][r] != stored[c][r];
            }
            if (changed[0]) applyPhoneSound(want[0]);
            if (changed[2] && mcReady) {
                prefs.edit().remove(MeshService.autoMutedKey(mc)).apply();
                mc.setMeshCoreBuzzer(want[2][SOUND], ok -> runOnUiThread(() ->
                        say(ok ? getString(want[2][SOUND] ? R.string.pref_mc_buzzer_on : R.string.pref_mc_buzzer_off) : getString(R.string.pref_mc_buzzer_refused))));
            }
            if (!changed[1] || !mtReady) {
                apply.saved();
                if (changed[0]) say(getString(R.string.pref_phone_notifs_updated));
                return;
            }
            confirmRestart(getString(R.string.pref_confirm_mt_sound), () -> {
                if (!stillReady(mt)) return;
                prefs.edit().remove(MeshService.autoMutedKey(mt)).apply();
                Wire.Proto notify = mt.mtModule(3);
                boolean[] w = want[1];
                Wire.Proto changes = new Wire.Proto();
                List<Integer> fields = new ArrayList<>();
                boolean any = false;
                for (int r = 0; r < 3; r++) {
                    if (!has[1][r]) continue;
                    changes.value(MT_ALERT_FIELDS[r][0], w[r] && !w[URGENT] ? 1 : 0).value(MT_ALERT_FIELDS[r][1], w[r] ? 1 : 0);
                    fields.add(MT_ALERT_FIELDS[r][0]);
                    fields.add(MT_ALERT_FIELDS[r][1]);
                    any |= w[r];
                }
                changes.value(1, any ? 1 : 0);
                fields.add(1);
                // As in Avisos no dispositivo: with PWM on the firmware plays its melody for LED alerts too, so PWM
                // goes off with the sound and comes back with it.
                String parked = "pwm-parked:" + mt.network.name() + ":" + mt.self;
                boolean sound = has[1][SOUND] && w[SOUND];
                if (!sound && notify.number(7) != 0) {
                    changes.value(7, 0);
                    fields.add(7);
                    prefs.edit().putBoolean(parked, true).apply();
                } else if (sound && notify.number(7) == 0 && prefs.getBoolean(parked, false)) {
                    changes.value(7, 1);
                    fields.add(7);
                    prefs.edit().putBoolean(parked, false).apply();
                }
                int[] written = new int[fields.size()];
                for (int i = 0; i < written.length; i++) written[i] = fields.get(i);
                List<Consumer<Consumer<Boolean>>> steps = new ArrayList<>();
                steps.add(done -> mt.setMeshtasticModule(3, changes, written, done));
                // Buzzer mode "Desligado" (firmware 2.7) silences every beep: turning the sound on brings it to notifications.
                if (sound && firmwareAtLeast(mt.firmware, 2, 7) && mt.mtSection(1).number(13) == 1) {
                    steps.add(done -> mt.setMeshtasticConfig(1, new Wire.Proto().value(13, 2), new int[]{13}, done));
                }
                mt.meshtasticTransaction(steps, apply.track(result(getString(R.string.pref_mt_sound_updated),
                        getString(R.string.pref_radio_not_confirmed), mt)));
            });
        });
    }

    /** Phone column: sound and vibration off keep the earlier choice, which comes back when switched on again. */
    private void applyPhoneSound(boolean[] want) {
        for (String type : new String[]{NotifyStyle.DIRECT, NotifyStyle.GROUP}) {
            String p = "notify-" + type;
            SharedPreferences.Editor edit = prefs.edit();
            boolean changed = false;
            String sound = NotifyStyle.sound(prefs, type);
            if (!want[SOUND] && !NotifyStyle.SILENT.equals(sound)) {
                edit.putString(p + "-sound-last", sound).putString(p + "-sound-last-title", prefs.getString(p + "-sound-title", ""))
                        .putString(p + "-sound", NotifyStyle.SILENT);
                changed = true;
            } else if (want[SOUND] && NotifyStyle.SILENT.equals(sound)) {
                edit.putString(p + "-sound", prefs.getString(p + "-sound-last", NotifyStyle.DEFAULT))
                        .putString(p + "-sound-title", prefs.getString(p + "-sound-last-title", ""));
                changed = true;
            }
            int vibe = NotifyStyle.vibe(prefs, type);
            if (!want[VIBRA] && vibe != 0) {
                edit.putInt(p + "-vibe-last", vibe).putInt(p + "-vibe", 0);
                changed = true;
            } else if (want[VIBRA] && vibe == 0) {
                edit.putInt(p + "-vibe", prefs.getInt(p + "-vibe-last", type.equals(NotifyStyle.DIRECT) ? NotifyStyle.CALL : 1));
                changed = true;
            }
            if (want[LIGHT] != NotifyStyle.light(prefs, type)) {
                edit.putBoolean(p + "-light", want[LIGHT]);
                changed = true;
            }
            edit.apply();
            if (changed) NotifyStyle.changed(this, prefs, type);
        }
    }

    private LinearLayout gridRow() {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(44));
        return line;
    }

    private static LinearLayout.LayoutParams gridCell(boolean title) { return new LinearLayout.LayoutParams(0, -2, title ? 1.35f : 1f); }

    private View centered(View view) {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.addView(view);
        return box;
    }

    private void deliverySettings() {
        Screen screen = screen(getString(R.string.pref_private_delivery));
        LinearLayout retries = section(screen, getString(R.string.pref_retries));
        retries.addView(label(getString(R.string.pref_retries_resume), 14, DIM, false));
        EditText max = number(getString(R.string.pref_total_tries), prefs.getInt("tries", 4));
        EditText period = number(getString(R.string.pref_interval_seconds), prefs.getInt("period", 45));
        CheckBox receipts = check(getString(R.string.pref_receipts_private), prefs.getBoolean("private-receipts", false));
        retries.addView(receipts);
        CheckBox channelReceipts = check(getString(R.string.pref_receipts_channels), prefs.getBoolean("channel-receipts", true));
        retries.addView(channelReceipts);
        retries.addView(label(getString(R.string.pref_channel_receipts_help), 12, DIM, false));
        caption(retries, getString(R.string.pref_total_tries)); retries.addView(max);
        caption(retries, getString(R.string.pref_min_interval)); retries.addView(period);
        Sync sync = new Sync(null).box(receipts, r -> prefs.getBoolean("private-receipts", false))
                .box(channelReceipts, r -> prefs.getBoolean("channel-receipts", true))
                .num(max, r -> prefs.getInt("tries", 4)).num(period, r -> prefs.getInt("period", 45));
        applyButton(retries, screen, sync::inSync, apply -> {
            try {
                prefs.edit().putInt("tries", bounded(max.getText().toString(), 1, 12))
                        .putInt("period", bounded(period.getText().toString(), 15, 3600))
                        .putBoolean("private-receipts", receipts.isChecked())
                        .putBoolean("channel-receipts", channelReceipts.isChecked()).apply();
                say(getString(R.string.pref_delivery_saved));
                apply.saved();
            } catch (IllegalArgumentException error) { say(error.getMessage()); }
        });
    }

    private void voiceSettings() {
        Screen screen = screen(getString(R.string.pref_audio_images));
        LinearLayout voice = section(screen, getString(R.string.pref_recording_codec));
        voice.addView(label(getString(R.string.pref_voice_help), 14, DIM, false));
        VoiceCodec[] codecs = VoiceCodec.SENDABLE;
        String[] codecNames = new String[codecs.length];
        for (int i = 0; i < codecs.length; i++) {
            codecNames[i] = codecs[i].title + " · " + codecs[i].detail() + (modelReady(codecs[i]) ? "" : " " + getString(R.string.pref_not_installed));
        }
        caption(voice, getString(R.string.pref_default_codec));
        android.widget.Spinner codecChoice = spinner(getString(R.string.pref_default_codec), codecNames, java.util.Arrays.asList(codecs).indexOf(preferredCodec()));
        voice.addView(codecChoice);
        SeekBar receive = settingSlider(voice, getString(R.string.pref_fragment_wait), 15, 180, prefs.getInt("voice-timeout", 30));
        caption(voice, getString(R.string.pref_silence_cut));
        String[] silenceNames = {getString(R.string.pref_silence_none), getString(R.string.pref_silence_ends), getString(R.string.pref_silence_pauses)};
        android.widget.Spinner silenceChoice = spinner(getString(R.string.pref_silence_cut), silenceNames,
                prefs.getInt("voice-silence", VoiceAudio.SILENCE_PAUSES));
        voice.addView(silenceChoice);
        voice.addView(label(getString(R.string.pref_silence_help), 12, DIM, false));
        CheckBox partial = check(getString(R.string.pref_partial_audio), prefs.getBoolean("voice-partial", true));
        CheckBox noise = check(getString(R.string.pref_noise_suppression), prefs.getBoolean("voice-noise", false));
        voice.addView(partial);
        voice.addView(noise);
        Sync sync = new Sync(null).pick(codecChoice, r -> java.util.Arrays.asList(codecs).indexOf(preferredCodec()))
                .pick(silenceChoice, r -> prefs.getInt("voice-silence", VoiceAudio.SILENCE_PAUSES))
                .bind(receive::getProgress, r -> prefs.getInt("voice-timeout", 30) - 15)
                .box(partial, r -> prefs.getBoolean("voice-partial", true)).box(noise, r -> prefs.getBoolean("voice-noise", false));
        applyButton(voice, screen, sync::inSync, apply -> {
            VoiceCodec codec = codecs[codecChoice.getSelectedItemPosition()];
            if (!modelReady(codec)) { modelOptions(codec); return; }
            prefs.edit().putString("voice-codec", codec.name())
                    .putInt("voice-timeout", receive.getProgress() + 15).putBoolean("voice-partial", partial.isChecked())
                    .putBoolean("voice-noise", noise.isChecked())
                    .putInt("voice-silence", silenceChoice.getSelectedItemPosition()).apply();
            say(getString(R.string.pref_audio_saved));
            apply.saved();
        });
        LinearLayout models = section(screen, getString(R.string.pref_ai_voice_models));
        addOption(models, action(lyra.installed() ? getString(R.string.pref_lyra_installed) : getString(R.string.pref_lyra_install), false, this::lyraOptions));
        addOption(models, action(mimi.installed() ? getString(R.string.pref_mimi_installed) : getString(R.string.pref_mimi_install), false, this::mimiOptions));
        LinearLayout sent = section(screen, getString(R.string.pref_sent_images));
        sent.addView(label(getString(R.string.pref_image_algorithm, ImagePrep.ALGORITHM), 14, DIM, false));
        android.widget.RadioGroup colourGroup = new android.widget.RadioGroup(this);
        String[][] colourNames = {
                {getString(R.string.media_colour), getString(R.string.pref_colour_help)},
                {getString(R.string.pref_gray_recommended), getString(R.string.pref_gray_help, ImagePrep.GRAY_PERCENT)},
                {getString(R.string.pref_ask_each_send), getString(R.string.pref_ask_each_send_help)}};
        for (int i = 0; i < colourNames.length; i++) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setId(View.generateViewId());
            android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(colourNames[i][0]);
            text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, text.length(), 0);
            int start = text.length();
            text.append("\n").append(colourNames[i][1]);
            text.setSpan(new android.text.style.ForegroundColorSpan(DIM), start, text.length(), 0);
            text.setSpan(new android.text.style.RelativeSizeSpan(0.85f), start, text.length(), 0);
            option.setText(text);
            option.setTextColor(TEXT);
            option.setTextSize(15);
            option.setPadding(dp(4), dp(6), 0, dp(6));
            option.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            option.setChecked(i == imageColorMode());
            int mode = i;
            option.setOnCheckedChangeListener((button, on) -> { if (on) prefs.edit().putInt("image-color", mode).apply(); });
            colourGroup.addView(option);
        }
        sent.addView(colourGroup);
        LinearLayout images = section(screen, getString(R.string.pref_received_images));
        images.addView(label(getString(R.string.pref_received_images_help), 14, DIM, false));
        CheckBox ai = check(getString(R.string.pref_ai_enhance), prefs.getBoolean("image-ai", true));
        ai.setOnCheckedChangeListener((button, on) -> {
            prefs.edit().putBoolean("image-ai", on).apply();
            imageViews.clear();
            chatSignature = "";
            say(on ? getString(R.string.pref_ai_enhance_on) : getString(R.string.pref_ai_enhance_off));
        });
        images.addView(ai);
        android.widget.RadioGroup aiGroup = new android.widget.RadioGroup(this);
        String[] aiNames = {getString(R.string.pref_ai_faithful), getString(R.string.pref_ai_max)};
        for (int i = 0; i < aiNames.length; i++) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(aiNames[i]);
            option.setTextColor(TEXT);
            option.setTextSize(15);
            option.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            option.setChecked(i == prefs.getInt("image-ai-mode", 0));
            int mode = i;
            option.setOnCheckedChangeListener((button, on) -> {
                if (!on) return;
                prefs.edit().putInt("image-ai-mode", mode).apply();
                imageViews.clear();
                chatSignature = "";
            });
            aiGroup.addView(option);
        }
        images.addView(aiGroup);
        upscaleButton = action(upscaler.installed() ? getString(R.string.media_real_esrgan_installed) : getString(R.string.pref_esrgan_install), false, this::upscaleOptions);
        addOption(images, upscaleButton);
    }

    private String[] bridgeWays() { return new String[]{"Meshtastic → MeshCore", "MeshCore → Meshtastic", getString(R.string.pref_bridge_both_ways)}; }

    /**
     * Ponte entre redes: links between a Meshtastic channel and a MeshCore channel. Each message leaves only through
     * the radio of the network it goes to; while that radio is away it waits in its queue.
     */
    private void bridgeSettings() {
        Screen screen = screen(getString(R.string.pref_bridge_title));
        renderBridge(screen);
    }

    private void renderBridge(Screen screen) {
        screen.body.removeAllViews();
        LinearLayout bridge = section(screen, "Meshtastic ⇄ MeshCore");
        bridge.addView(label(getString(R.string.pref_bridge_intro), 13, DIM, false));
        android.widget.Switch enabled = toggle(getString(R.string.pref_bridge_on));
        enabled.setChecked(prefs.getBoolean("bridge", false));
        enabled.setOnCheckedChangeListener((v, on) -> { prefs.edit().putBoolean("bridge", on).apply(); say(on ? getString(R.string.pref_bridge_on) : getString(R.string.pref_bridge_off)); });
        bridge.addView(enabled);

        LinearLayout links = section(screen, getString(R.string.pref_bridge_links));
        List<MeshService.BridgeLink> list = MeshService.bridgeLinks(prefs);
        if (list.isEmpty()) links.addView(label(getString(R.string.pref_bridge_none), 13, DIM, false));
        for (int i = 0; i < list.size(); i++) {
            MeshService.BridgeLink link = list.get(i);
            int index = i;
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(6), dp(8), dp(4), dp(8));
            LinearLayout copy = column();
            String arrow = link.ways == 3 ? " ⇄ " : link.ways == 1 ? " → " : " ← ";
            copy.addView(label(channelName(Wire.Network.MESHTASTIC, link.meshtastic) + arrow + channelName(Wire.Network.MESHCORE, link.meshcore), 15, TEXT, true));
            copy.addView(label(getString(R.string.pref_bridge_link_detail, link.meshtastic, arrow, link.meshcore), 12, DIM, false));
            line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(iconAction(R.drawable.ic_delete, getString(R.string.pref_bridge_remove), DANGER, PANEL, () -> {
                List<MeshService.BridgeLink> next = MeshService.bridgeLinks(prefs);
                if (index < next.size()) next.remove(index);
                MeshService.saveBridgeLinks(prefs, next);
                renderBridge(screen);
            }), new LinearLayout.LayoutParams(dp(40), dp(40)));
            line.setOnClickListener(v -> editBridgeLink(screen, index));
            links.addView(line);
        }
        addOption(links, action(getString(R.string.pref_bridge_add), false, () -> editBridgeLink(screen, -1)));

        LinearLayout how = section(screen, getString(R.string.pref_bridge_how));
        how.addView(label(getString(R.string.pref_bridge_how_text), 12, DIM, false));
    }

    private String[] gatewayWho() { return new String[]{getString(R.string.pref_gw_who_anyone), getString(R.string.pref_gw_who_contacts)}; }

    /**
     * Gateway entre redes: this phone with both radios carries private texts for Mesh Unity users who have only one
     * network; or this phone uses such a gateway to talk to nodes of the network it has no radio for.
     */
    private void gatewaySettings() {
        Screen screen = screen(getString(R.string.pref_gw_title));
        renderGateway(screen);
    }

    private void renderGateway(Screen screen) {
        screen.body.removeAllViews();
        RadioSession mt = radio(Wire.Network.MESHTASTIC), mc = radio(Wire.Network.MESHCORE);
        boolean both = mt != null && mt.ready && mc != null && mc.ready;

        LinearLayout serve = section(screen, getString(R.string.pref_gw_serve));
        serve.addView(label(getString(R.string.pref_gw_serve_help), 12, DIM, false));
        android.widget.Switch on = toggle(getString(R.string.pref_gw_act));
        on.setChecked(prefs.getBoolean("gateway", false));
        on.setOnCheckedChangeListener((v, checked) -> { prefs.edit().putBoolean("gateway", checked).apply(); renderGateway(screen); });
        serve.addView(on);
        if (prefs.getBoolean("gateway", false)) {
            caption(serve, getString(R.string.pref_gw_accept_from));
            android.widget.Spinner who = spinner(getString(R.string.pref_gw_accept_from), gatewayWho(), prefs.getInt("gateway-who", 0));
            who.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int position, long id) { prefs.edit().putInt("gateway-who", position).apply(); }
                @Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
            });
            serve.addView(who);
            serve.addView(label(getString(both ? R.string.pref_gw_status_ready : R.string.pref_gw_status_waiting, prefs.getInt("gw-relayed", 0)), 12, both ? DIM : RECORDING, false));
            addOption(serve, action(getString(R.string.pref_gw_announce), false, () -> {
                if (mesh == null) return;
                int told = mesh.announceGateway();
                say(told == 0 ? getString(R.string.pref_gw_none_2h) : getResources().getQuantityString(R.plurals.pref_gw_announced, told, told));
            }));
        }

        LinearLayout use = section(screen, getString(R.string.pref_gw_use));
        use.addView(label(getString(R.string.pref_gw_use_help), 12, DIM, false));
        addOption(use, action(getString(R.string.pref_gw_search), true, () -> {
            if (mesh == null) return;
            int asked = mesh.discoverGateways();
            say(asked == 0 ? getString(R.string.pref_gw_none_6h) : getResources().getQuantityString(R.plurals.pref_gw_asked, asked, asked));
            // The answers come over the radio: the list is redrawn while the screen stays open.
            for (long wait : new long[]{8_000, 20_000, 45_000}) handler.postDelayed(() -> {
                if (screen.dialog.isShowing() && !isDestroyed()) renderGateway(screen);
            }, wait);
        }));
        List<Gateway.Info> list = Gateway.gateways(prefs);
        if (list.isEmpty()) use.addView(label(getString(R.string.pref_gw_none_known), 13, DIM, false));
        for (Gateway.Info info : list) {
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(6), dp(9), dp(6), dp(9));
            line.setBackground(ripple(shape(PANEL, PANEL, 12)));
            ImageView logo = new ImageView(this);
            logo.setImageResource(networkLogo(info.target));
            logo.setColorFilter(networkColor(info.target));
            logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            line.addView(logo, new LinearLayout.LayoutParams(dp(28), dp(28)));
            LinearLayout copy = column();
            copy.setPadding(dp(12), 0, 0, 0);
            copy.addView(label(info.name + " · " + info.via.title + " → " + info.target.title, 15, TEXT, true));
            copy.addView(label((info.accepting ? getString(R.string.pref_gw_accepting) : getString(R.string.pref_gw_no_radio, info.target.title)) + " · "
                    + getResources().getQuantityString(R.plurals.pref_gw_contacts, info.contacts, info.contacts) + " · " + relativeTime(info.time), 12, info.accepting ? ACCENT : DIM, false));
            line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
            line.setOnClickListener(v -> gatewayContacts(screen, info));
            use.addView(line, spaced(-2));
        }
        LinearLayout rules = section(screen, getString(R.string.pref_how_it_works));
        rules.addView(label(getString(R.string.pref_gw_rules), 12, DIM, false));
    }

    private void gatewayContacts(Screen screen, Gateway.Info info) {
        List<Gateway.Contact> contacts = Gateway.contacts(prefs, info.via, info.id);
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.pref_gw_contacts_intro, info.target.title, info.name), 13, DIM, false));
        AlertDialog[] shown = {null};
        if (contacts.isEmpty()) fields.addView(label(getString(R.string.pref_gw_no_contacts), 13, DIM, false));
        for (Gateway.Contact contact : contacts) {
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(4), dp(8), dp(4), dp(8));
            line.addView(avatar(contact.name.isEmpty() ? contact.id : contact.name, 36, false), new LinearLayout.LayoutParams(dp(38), dp(38)));
            LinearLayout copy = column();
            copy.setPadding(dp(10), 0, 0, 0);
            copy.addView(label(contact.name.isEmpty() ? contact.id : contact.name, 15, TEXT, true));
            copy.addView(label(contact.net.title + " · " + (contact.heard <= 0 ? getString(R.string.pref_heard_none) : getString(R.string.contact_heard_ago, relativeTime(contact.heard))), 12, DIM, false));
            line.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
            line.setOnClickListener(v -> {
                if (shown[0] != null) shown[0].dismiss();
                screen.dialog.dismiss();
                network = contact.net;
                if (page != 0) openPage(0);
                choose(contact.id, 0);
            });
            fields.addView(line);
        }
        shown[0] = new FitDialog(this).setTitle(info.name).setView(scroll(fields)).setNegativeButton(getString(R.string.action_close), null)
                .setNeutralButton(getString(R.string.update_strip_action), (d, i) -> {
                    try { mesh.askGateway(info.via, info.id); say(getString(R.string.pref_gw_contacts_asked, info.name)); }
                    catch (RuntimeException error) { say(error.getMessage()); }
                })
                .setPositiveButton(getString(R.string.pref_forget), (d, i) -> {
                    prefs.edit().remove("gw:" + Gateway.key(info.via, info.id)).remove("gwc:" + Gateway.key(info.via, info.id)).apply();
                    renderGateway(screen);
                }).show();
    }

    private void editBridgeLink(Screen screen, int index) {
        List<MeshService.BridgeLink> list = MeshService.bridgeLinks(prefs);
        MeshService.BridgeLink current = index >= 0 && index < list.size() ? list.get(index) : new MeshService.BridgeLink(0, 0, 3);
        LinearLayout fields = formFields();
        List<Integer> mtChannels = new ArrayList<>(knownChannels(Wire.Network.MESHTASTIC)), mcChannels = new ArrayList<>(knownChannels(Wire.Network.MESHCORE));
        mtChannels.removeIf(ch -> ch >= ManagedGroups.FIRST_CHANNEL);
        mcChannels.removeIf(ch -> ch >= ManagedGroups.FIRST_CHANNEL);
        if (!mtChannels.contains(current.meshtastic)) mtChannels.add(current.meshtastic);
        if (!mcChannels.contains(current.meshcore)) mcChannels.add(current.meshcore);
        String[] mtNames = new String[mtChannels.size()], mcNames = new String[mcChannels.size()];
        for (int i = 0; i < mtNames.length; i++) mtNames[i] = mtChannels.get(i) + " · " + channelName(Wire.Network.MESHTASTIC, mtChannels.get(i));
        for (int i = 0; i < mcNames.length; i++) mcNames[i] = mcChannels.get(i) + " · " + channelName(Wire.Network.MESHCORE, mcChannels.get(i));
        caption(fields, getString(R.string.pref_mt_channel));
        android.widget.Spinner mt = spinner(getString(R.string.pref_mt_channel), mtNames, mtChannels.indexOf(current.meshtastic));
        fields.addView(mt);
        caption(fields, getString(R.string.pref_mc_channel));
        android.widget.Spinner mc = spinner(getString(R.string.pref_mc_channel), mcNames, mcChannels.indexOf(current.meshcore));
        fields.addView(mc);
        caption(fields, getString(R.string.pref_direction));
        android.widget.Spinner ways = spinner(getString(R.string.pref_direction), bridgeWays(), current.ways - 1);
        fields.addView(ways);
        new FitDialog(this).setTitle(index < 0 ? getString(R.string.pref_bridge_new) : getString(R.string.pref_bridge_edit)).setView(fields)
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.action_save), (d, i) -> {
                    MeshService.BridgeLink link = new MeshService.BridgeLink(mtChannels.get(mt.getSelectedItemPosition()),
                            mcChannels.get(mc.getSelectedItemPosition()), ways.getSelectedItemPosition() + 1);
                    List<MeshService.BridgeLink> next = MeshService.bridgeLinks(prefs);
                    if (index >= 0 && index < next.size()) next.set(index, link); else next.add(link);
                    MeshService.saveBridgeLinks(prefs, next);
                    renderBridge(screen);
                    say(getString(R.string.pref_bridge_saved));
                }).show();
    }
    // ---- Aplicativo tab ----

    private void appSettingsTab(SettingsList entries) {
        entries.header(getString(R.string.app_general));
        String theme = prefs.getString("theme", "dark");
        entries.row(R.drawable.ic_palette, TEXT, getString(R.string.app_appearance), getString(theme.equals("system") ? R.string.app_theme_system : theme.equals("light") ? R.string.app_theme_light : R.string.app_theme_dark),
                true, this::pickTheme);
        String language = Lang.picked(this);
        entries.row(R.drawable.ic_language, TEXT, getString(R.string.settings_language), language.isEmpty()
                ? getString(R.string.language_auto_now, Lang.name(this, getResources().getConfiguration().getLocales().get(0).getLanguage()))
                : Lang.name(this, language), true, this::pickLanguage);
        int missing = missingPermissions().size() + (unrestricted() ? 0 : 1) + (Build.VERSION.SDK_INT >= 30 && !Mirror.canAccess(this) ? 1 : 0);
        entries.row(R.drawable.ic_shield, missing == 0 ? TEXT : RECORDING, getString(R.string.app_permissions), missing == 0 ? getString(R.string.app_permissions_all_granted)
                : getResources().getQuantityString(R.plurals.app_permissions_pending, missing, missing), true, this::permissionsScreen);

        entries.header(getString(R.string.app_notifications));
        entries.row(R.drawable.ic_bell, TEXT, getString(R.string.app_notifications_sounds), !prefs.getBoolean("notify", true) ? getString(R.string.app_off_plural)
                : prefs.getBoolean(MeshService.SOUND_AUTO, false) ? getString(R.string.app_notify_auto_sound)
                : getString(R.string.app_notify_full), true, this::notificationSettings);

        entries.header(getString(R.string.app_messages));
        entries.row(R.drawable.ic_send, TEXT, getString(R.string.app_private_delivery), getString(R.string.app_private_delivery_summary), true, this::deliverySettings);
        entries.row(R.drawable.ic_mic, TEXT, getString(R.string.app_audio_images), getString(R.string.app_audio_images_summary), true, this::voiceSettings);
        entries.row(R.drawable.ic_mic, TEXT, getString(R.string.app_relay_audio), relaySummary(), true, this::relayScreen);
        entries.row(R.drawable.ic_bridge, TEXT, getString(R.string.app_bridge), prefs.getBoolean("bridge", false)
                ? getResources().getQuantityString(R.plurals.app_bridge_on_links, MeshService.bridgeLinks(prefs).size(), MeshService.bridgeLinks(prefs).size()) : getString(R.string.app_disabled_f), true, this::bridgeSettings);
        int gateways = Gateway.gateways(prefs).size();
        entries.row(R.drawable.ic_bridge, TEXT, getString(R.string.app_gateway), (prefs.getBoolean("gateway", false) ? getString(R.string.app_gateway_this_phone) : getString(R.string.app_gateway_private))
                + (gateways > 0 ? " · " + getResources().getQuantityString(R.plurals.app_gateways_known, gateways, gateways) : ""), true, this::gatewaySettings);
        entries.row(R.drawable.ic_send, TEXT, getString(R.string.app_airtime), airtimeSummary(), true, this::airtimeScreen);

        entries.header(getString(R.string.app_energy));
        for (Wire.Network net : Wire.Network.values()) {
            PowerPolicy.Plan plan = mesh != null ? mesh.plan(net) : PowerPolicy.Plan.load(MeshService.settings(prefs), net.name() + ":", false);
            entries.row(R.drawable.ic_battery, TEXT, getString(R.string.app_energy_profile_of, net.title), plan.forced
                    ? getString(R.string.app_profile_forced, plan.profile.title()) : plan.profile.title(), true, () -> energyScreen(net));
        }
        entries.row(R.drawable.ic_battery, TEXT, getString(R.string.app_phone_battery), phoneSaverSummary(), true, this::phoneSaverScreen);

        entries.header(getString(R.string.app_radio_connection));
        for (Wire.Network net : Wire.Network.values()) {
            entries.row(R.drawable.ic_bluetooth, TEXT, getString(R.string.app_reconnect_of, net.title), linkSummary(net), true, () -> linkScreen(net));
        }
        entries.row(R.drawable.ic_power, TEXT, getString(R.string.app_end_sessions), getString(R.string.app_end_sessions_summary), true, () -> {
            if (mesh != null) mesh.stopRadios();
            say(getString(R.string.app_sessions_ended));
        });

        entries.header(getString(R.string.app_data));
        boolean storage = Mirror.canAccess(this);
        long mirrored = prefs.getLong("mirror-saved", 0);
        boolean sealedCopy = prefs.contains(Mirror.KEY);
        entries.row(R.drawable.ic_download, storage && sealedCopy ? TEXT : RECORDING, getString(R.string.app_phone_data), !storage ? getString(R.string.app_no_storage_tap)
                : !sealedCopy ? getString(R.string.app_copy_off_no_password)
                : mirrored > 0 ? getString(R.string.app_mirror_auto_at, shortDate(mirrored)) : getString(R.string.app_mirror_auto), true, this::storageScreen);
        entries.row(R.drawable.ic_upload, TEXT, getString(R.string.backup_restore), getString(R.string.backup_restore_summary), true, this::backupRestoreScreen);
        for (Wire.Network net : Wire.Network.values()) {
            entries.row(R.drawable.ic_database, TEXT, getString(R.string.app_clear_nodes_of, net.title), getString(R.string.app_clear_nodes_summary, net.title), true, () -> clearNodeDatabase(net, false));
        }

        entries.header(getString(R.string.app_about));
        entries.row(R.drawable.ic_info, TEXT, getString(R.string.app_about_title), getString(R.string.app_about_summary, appVersion()), true, () -> aboutScreen(false));
        int found = prefs.getInt("update-build", 0);
        boolean notice = prefs.getBoolean("update-check", true);
        entries.row(R.drawable.ic_download, found > installedBuild() ? ACCENT : TEXT, getString(R.string.settings_updates),
                found > installedBuild() ? getString(R.string.settings_updates_ready, "Build " + found)
                        : getString(notice ? R.string.settings_updates_auto : R.string.settings_updates_manual), true, () -> {
            if (updateFound != null && updateFound.build > installedBuild()) updateDialog(updateFound);
            else checkForUpdate(true);
        });
        entries.row(R.drawable.ic_bell, TEXT, getString(R.string.settings_update_notice),
                getString(notice ? R.string.settings_update_notice_on : R.string.settings_off), true, () -> {
            prefs.edit().putBoolean("update-check", !notice).remove("update-next").apply();
            say(getString(notice ? R.string.update_notice_off : R.string.update_notice_on));
            drawPage();
        });
        boolean reminder = prefs.getBoolean("support-strip", true);
        entries.row(R.drawable.ic_bell, TEXT, getString(R.string.app_support_reminder), reminder ? getString(R.string.app_support_reminder_on_summary)
                : getString(R.string.settings_off), true, () -> {
            prefs.edit().putBoolean("support-strip", !reminder).apply();
            say(getString(reminder ? R.string.app_support_reminder_off : R.string.app_support_reminder_on));
            drawPage();
        });
        entries.row(R.drawable.ic_power, RECORDING, getString(R.string.app_quit), getString(R.string.app_quit_summary), true, this::quitApp);
    }

    /** "Encerrar aplicativo": confirms, shuts the radio service down cleanly, closes every screen and ends the process. */
    private void quitApp() {
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.app_quit_title))
                .setMessage(getString(R.string.app_quit_message))
                .setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.app_quit_button), (d, which) -> {
                    if (mesh != null) {
                        mesh.unsubscribe(redraw);
                        mesh.shutdown();
                    }
                    stopService(new Intent(this, MeshService.class));
                    finishAndRemoveTask();
                    // After the service and this screen have run their onDestroy (database closed, preferences and
                    // data copy written) on the main thread, the process ends.
                    new android.os.Handler(Looper.getMainLooper()).postDelayed(
                            () -> android.os.Process.killProcess(android.os.Process.myPid()), 1500);
                }).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(RECORDING);
    }

    /** "Bateria do celular": the automatic switch to economy when the phone's battery runs low. */
    private String phoneSaverSummary() {
        int threshold = prefs.getInt("phone-saver", 0);
        return threshold == 0 ? getString(R.string.app_saver_off)
                : getString(mesh != null && mesh.phoneSaverActive() ? R.string.app_saver_below_active : R.string.app_saver_below, threshold);
    }

    private String appVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException unknown) { return ""; }
    }

    private static final String PROJECT_URL = "https://github.com/Mesh-Unity/MeshUnity"; // chave interna

    /** Icon, name and version of the app, a link to the project page and a note asking for support. */
    /** {@code toSupport}: opened from the support strip, the page scrolls to the Pix card. */
    private void aboutScreen(boolean toSupport) {
        Screen screen = screen(getString(R.string.app_about_title));
        LinearLayout body = screen.body;
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean glow = Build.VERSION.SDK_INT >= 28;

        // The launcher icon with a soft halo in the accent colour behind it.
        FrameLayout halo = new FrameLayout(this);
        GradientDrawable light = new GradientDrawable();
        light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        light.setGradientRadius(dp(105));
        light.setColors(new int[]{(0x55 << 24) | (ACCENT & 0xffffff), (0x18 << 24) | (ACCENT & 0xffffff), 0});
        halo.setBackground(light);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setContentDescription(getString(R.string.app_icon_desc));
        FrameLayout.LayoutParams iconSize = new FrameLayout.LayoutParams(dp(132), dp(132), Gravity.CENTER);
        halo.addView(icon, iconSize);
        LinearLayout.LayoutParams haloSize = new LinearLayout.LayoutParams(dp(220), dp(220));
        haloSize.setMargins(0, dp(12), 0, 0);
        body.addView(halo, haloSize);

        TextView name = label("Mesh Unity", 36, TEXT, false);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        name.setGravity(Gravity.CENTER);
        body.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView version = label(getString(R.string.app_version, appVersion()), 15, DIM, false);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, dp(2), 0, dp(28));
        body.addView(version, new LinearLayout.LayoutParams(-1, -2));

        TextView project = label(getString(R.string.app_project_page), 16, ACCENT, true);
        project.setGravity(Gravity.CENTER);
        project.setPadding(dp(28), dp(14), dp(28), dp(14));
        project.setBackground(ripple(shape(PANEL, ACCENT, 28)));
        project.setContentDescription(getString(R.string.app_project_page_desc, PROJECT_URL));
        project.setFocusable(true);
        project.setOnClickListener(v -> openLink(PROJECT_URL));
        if (glow) neonGlow(project, dp(10));
        LinearLayout.LayoutParams projectSize = new LinearLayout.LayoutParams(-2, -2);
        projectSize.setMargins(0, 0, 0, dp(34));
        body.addView(project, projectSize);

        LinearLayout support = column();
        support.setPadding(dp(18), dp(16), dp(18), dp(18));
        support.setBackground(shape(PANEL, ACCENT, 14));
        if (glow) neonGlow(support, dp(8));
        support.addView(label(getString(R.string.app_support_title), 18, ACCENT, true));
        TextView text = label(getString(R.string.app_support_text), 14, TEXT, false);
        text.setPadding(0, dp(8), 0, 0);
        text.setLineSpacing(dp(2), 1f);
        support.addView(text);
        supportPix(support);
        LinearLayout.LayoutParams supportSize = new LinearLayout.LayoutParams(-1, -2);
        supportSize.setMargins(dp(4), 0, dp(4), dp(18));
        body.addView(support, supportSize);
        if (toSupport) support.post(() -> {
            if (body.getParent() instanceof ScrollView) ((ScrollView) body.getParent()).smoothScrollTo(0, Math.max(0, support.getTop() - dp(12)));
        });

        TextView license = label(getString(R.string.app_license), 12, DIM, false);
        license.setGravity(Gravity.CENTER);
        body.addView(license, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Pix block of the support card: QR code, copy key, "pay in my bank" link and the key in full. */
    private void supportPix(LinearLayout card) {
        String code = Pix.copyAndPaste();
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(10), dp(10), dp(10), dp(10));
        box.setBackground(shape(lightTheme ? RAISED : withAlpha(ACCENT, .07f), 0x00000000, 12));
        ImageView qr = new ImageView(this);
        try { qr.setImageBitmap(QrCodes.render(code, com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.Q)); }
        catch (IOException e) { qr.setVisibility(View.GONE); }
        qr.setBackgroundColor(0xffffffff);
        qr.setPadding(dp(4), dp(4), dp(4), dp(4));
        qr.setContentDescription(getString(R.string.app_pix_qr_desc_tap));
        qr.setOnClickListener(v -> pixQrFull(code));
        box.addView(qr, new LinearLayout.LayoutParams(dp(112), dp(112)));
        LinearLayout side = column();
        side.setPadding(dp(12), 0, 0, 0);
        side.addView(label("Pix", 16, TEXT, true));
        TextView free = label(getString(R.string.app_pix_any_amount), 12, DIM, false);
        free.setSingleLine(true);
        side.addView(free);
        side.addView(action(getString(R.string.app_pix_copy_key), true, () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Chave Pix", Pix.KEY));
            say(getString(R.string.app_pix_key_copied));
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(side, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams boxSize = new LinearLayout.LayoutParams(-1, -2);
        boxSize.setMargins(0, dp(12), 0, 0);
        card.addView(box, boxSize);

        TextView bank = label(getString(R.string.app_pix_pay_in_bank), 14, ACCENT, true);
        bank.setGravity(Gravity.CENTER);
        bank.setPadding(0, dp(12), 0, dp(8));
        bank.setFocusable(true);
        bank.setBackground(ripple(shape(0x00000000, 0x00000000, 8)));
        bank.setOnClickListener(v -> pixBankChooser(code));
        card.addView(bank, new LinearLayout.LayoutParams(-1, -2));

        TextView key = label(getString(R.string.app_pix_random_key, Pix.KEY), 11, DIM, false);
        key.setGravity(Gravity.CENTER);
        key.setSingleLine(true);
        key.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        key.setTextIsSelectable(true);
        card.addView(key, new LinearLayout.LayoutParams(-1, -2));
        TextView fine = label(getString(R.string.app_pix_fine_print), 11, DIM, false);
        fine.setPadding(0, dp(8), 0, 0);
        card.addView(fine);
    }

    /** Copies the Pix copy-and-paste code and asks which installed bank app to open. */
    private void pixBankChooser(String code) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Pix copia e cola", code));
        PackageManager pm = getPackageManager();
        java.util.List<String[]> found = new java.util.ArrayList<>();
        for (String[] bank : Pix.BANKS) if (pm.getLaunchIntentForPackage(bank[0]) != null) found.add(bank);
        String[] names = new String[found.size() + 1];
        for (int i = 0; i < found.size(); i++) names[i] = found.get(i)[1];
        names[found.size()] = getString(R.string.app_pix_other_app);
        new FitDialog(this).setTitle(getString(R.string.app_pix_which_bank))
                .setItems(names, (d, which) -> {
                    if (which == found.size()) { share(getString(R.string.app_pix_share_title), code); return; }
                    Intent open = pm.getLaunchIntentForPackage(found.get(which)[0]);
                    if (open == null) { say(getString(R.string.app_pix_bank_unavailable)); return; }
                    startActivity(open);
                    Toast.makeText(this, getString(R.string.app_pix_code_copied_open), Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(getString(R.string.action_cancel), null).show();
        say(getString(found.isEmpty() ? R.string.app_pix_code_copied_no_bank : R.string.app_pix_code_copied));
    }

    /** The Pix QR code in a large dialog, for someone else to scan with their bank app. */
    private void pixQrFull(String code) {
        try {
            ImageView image = new ImageView(this);
            image.setImageBitmap(QrCodes.render(code, com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.Q));
            image.setBackgroundColor(0xffffffff);
            image.setAdjustViewBounds(true);
            image.setContentDescription(getString(R.string.app_pix_qr_desc));
            LinearLayout fields = column();
            fields.setPadding(dp(16), dp(8), dp(16), dp(8));
            fields.addView(image, new LinearLayout.LayoutParams(-1, -2));
            new FitDialog(this).setTitle("Pix · Mesh Unity").setView(fields).setNegativeButton(getString(R.string.action_close), null).show();
        } catch (IOException e) { say(e.getMessage()); }
    }

    /** The accent-coloured shadow that gives buttons and cards the neon look (Android 9+). */
    @android.annotation.TargetApi(28)
    private void neonGlow(View view, int depth) {
        view.setElevation(depth);
        view.setOutlineAmbientShadowColor(ACCENT);
        view.setOutlineSpotShadowColor(ACCENT);
    }

    private void openLink(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (android.content.ActivityNotFoundException none) { say(getString(R.string.app_no_browser, url)); }
    }

    private void phoneSaverScreen() {
        Screen screen = screen(getString(R.string.app_phone_battery));
        LinearLayout box = section(screen, getString(R.string.app_saver_section));
        box.addView(label(getString(R.string.app_saver_explain), 12, DIM, false));
        int[] limits = {0, 10, 15, 20, 30};
        String[] names = {getString(R.string.app_off_f), getString(R.string.app_below_percent, 10), getString(R.string.app_below_percent, 15),
                getString(R.string.app_below_percent, 20), getString(R.string.app_below_percent, 30)};
        int current = 0;
        for (int i = 0; i < limits.length; i++) if (limits[i] == prefs.getInt("phone-saver", 0)) current = i;
        android.widget.Spinner choice = spinner(getString(R.string.app_saver_limit), names, current);
        box.addView(choice);
        if (mesh != null) {
            int phone = mesh.phoneBattery();
            if (phone >= 0) box.addView(label(getString(mesh.phoneSaverActive() ? R.string.app_phone_now_saver : R.string.app_phone_now, phone), 13, TEXT, false));
        }
        Sync sync = new Sync(null).bind(() -> limits[choice.getSelectedItemPosition()], r -> prefs.getInt("phone-saver", 0));
        applyButton(box, screen, sync::inSync, apply -> {
            prefs.edit().putInt("phone-saver", limits[choice.getSelectedItemPosition()]).apply();
            if (mesh != null) mesh.powerSettingsChanged();
            say(getString(limits[choice.getSelectedItemPosition()] == 0 ? R.string.app_saver_switch_off : R.string.app_saver_switch_saved));
            apply.saved();
        });
    }

    // ---- Permissions ----

    private static final int STARTUP_PERMISSIONS = 38, BACKUP_EXPORT = 39, BACKUP_IMPORT = 40;

    /** Every runtime permission the app uses. */
    private List<String> wantedPermissions() {
        List<String> list = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            list.add(Manifest.permission.BLUETOOTH_SCAN);
            list.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        list.add(Manifest.permission.ACCESS_FINE_LOCATION);
        list.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        list.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT < 30) {
            list.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            list.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        return list;
    }

    // ---- Copy of the data in the shared storage ----

    private boolean awaitingFilesAccess;

    /** After the runtime permissions: "Acesso a todos os arquivos" (Android 11+), then unrestricted background. */
    private void nextStartupStep() {
        if (Build.VERSION.SDK_INT >= 30 && !Mirror.canAccess(this) && !prefs.getBoolean("asked-files", false)) {
            prefs.edit().putBoolean("asked-files", true).apply();
            askFilesAccess();
            return;
        }
        checkMirror();
        if (!unrestricted() && !prefs.getBoolean("asked-unrestricted", false)) {
            prefs.edit().putBoolean("asked-unrestricted", true).apply();
            requestUnrestricted();
        }
    }

    private void askFilesAccess() {
        new FitDialog(this).setTitle(getString(R.string.app_files_title))
                .setMessage(getString(R.string.app_files_message))
                .setPositiveButton(getString(R.string.action_open), (d, i) -> openFilesAccess())
                .setNegativeButton(getString(R.string.action_not_now), (d, i) -> nextStartupStep()).show();
    }

    private void openFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, STARTUP_PERMISSIONS);
            return;
        }
        awaitingFilesAccess = true;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException unavailable) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
            catch (RuntimeException none) { awaitingFilesAccess = false; say(getString(R.string.app_open_settings_files)); }
        }
    }

    /**
     * First start with storage access: restores the copy of a previous install. Automatic when this install is
     * still empty; asked when it already holds data. Until this is decided the copy is never overwritten.
     */
    private void checkMirror() {
        if (!Mirror.canAccess(this)) return;
        if (prefs.getBoolean(Mirror.DECIDED, false)) { offerMirrorPassword(); return; }
        tasks.execute(() -> {
            Mirror.Info info = Mirror.found(this);
            boolean pristine;
            try (Store database = new Store(getApplicationContext())) { pristine = Mirror.pristine(database); }
            runOnUiThread(() -> decideMirror(info, pristine));
        });
    }

    private void decideMirror(Mirror.Info info, boolean pristine) {
        if (isFinishing() || prefs.getBoolean(Mirror.DECIDED, false)) return;
        if (info == null) {
            prefs.edit().putBoolean(Mirror.DECIDED, true).apply();
            offerMirrorPassword();
            return;
        }
        String origin = info.versionName.isEmpty() ? getString(R.string.app_copy_of, shortDate(info.time))
                : getString(R.string.app_copy_of_version, shortDate(info.time), info.versionName);
        if (info.schema > Store.VERSION) {
            new FitDialog(this).setTitle(getString(R.string.app_newer_data_title))
                    .setMessage(getString(R.string.app_newer_data_message, origin))
                    .setPositiveButton(getString(R.string.action_not_now), null)
                    .setNegativeButton(getString(R.string.app_discard_copy), (d, i) -> { prefs.edit().putBoolean(Mirror.DECIDED, true).apply(); offerMirrorPassword(); }).show();
            return;
        }
        if (info.sealed) {
            askSealedCopy(info, origin, pristine, null);
            return;
        }
        if (pristine) {
            restoreMirror(info, origin, null);
            return;
        }
        new FitDialog(this).setTitle(getString(R.string.app_previous_data_title))
                .setMessage(getString(R.string.app_previous_data_message, origin))
                .setPositiveButton(getString(R.string.app_restore), (d, i) -> restoreMirror(info, origin, null))
                .setNegativeButton(getString(R.string.app_keep_current), (d, i) -> {
                    prefs.edit().putBoolean(Mirror.DECIDED, true).apply();
                    offerMirrorPassword();
                }).show();
    }

    /**
     * "Dados anteriores encontrados" for a sealed copy: restoring needs its password. "Agora não" asks again at the
     * next start; "Descartar" leaves it to be replaced by this install's own copy.
     */
    private void askSealedCopy(Mirror.Info info, String origin, boolean pristine, String problem) {
        if (isFinishing()) return;
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.app_sealed_copy_message, origin), 14, TEXT, false));
        if (!pristine) fields.addView(label(getString(R.string.app_sealed_copy_replaces), 13, DIM, false));
        if (problem != null) fields.addView(label(problem, 13, RECORDING, false));
        EditText password = passwordField(getString(R.string.app_copy_password));
        fields.addView(password);
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.app_previous_data_title)).setView(scroll(fields))
                .setPositiveButton(getString(R.string.app_restore), null)
                .setNegativeButton(getString(R.string.action_not_now), null)
                .setNeutralButton(getString(R.string.app_discard_copy), (d, i) -> {
                    prefs.edit().putBoolean(Mirror.DECIDED, true).apply();
                    offerMirrorPassword();
                }).create();
        dialog.show();
        fitDialogButtons(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            char[] typed = passwordOf(password);
            if (typed.length == 0) { say(getString(R.string.app_type_password)); return; }
            dialog.dismiss();
            restoreMirror(info, origin, typed);
        });
    }

    /** Stages the copy and restarts the app; MeshApp puts it in place before the database opens. */
    private void restoreMirror(Mirror.Info info, String origin, char[] password) {
        say(getString(R.string.app_restoring, origin));
        tasks.execute(() -> {
            try {
                Mirror.stage(this, info, password);
                runOnUiThread(this::restartApp);
            } catch (Seal.WrongPassword wrong) {
                runOnUiThread(() -> askSealedCopy(info, origin, true, wrong.getMessage()));
            } catch (IOException | RuntimeException failed) {
                runOnUiThread(() -> say(getString(R.string.app_restore_failed, failed.getMessage())));
            } finally {
                if (password != null) java.util.Arrays.fill(password, '\0');
            }
        });
    }

    /** Once the copy is decided: asks for its password, unless it already has one or the user said not now. */
    private void offerMirrorPassword() {
        if (isFinishing() || prefs.contains(Mirror.KEY) || prefs.getBoolean(Mirror.DECLINED, false) || !Mirror.canAccess(this)) return;
        askMirrorPassword(false);
    }

    /** "Proteger a cópia no celular": the key derived from the password seals every later copy. */
    private void askMirrorPassword(boolean change) {
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.app_protect_copy_message), 14, TEXT, false));
        EditText first = passwordField(getString(R.string.app_password_min, Seal.MIN_PASSWORD));
        EditText second = passwordField(getString(R.string.app_password_repeat));
        fields.addView(first);
        fields.addView(second);
        fields.addView(label(getString(change ? R.string.app_protect_copy_change_note : R.string.app_protect_copy_note), 12, DIM, false));
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.app_protect_copy_title)).setView(scroll(fields))
                .setPositiveButton(getString(R.string.app_protect), null)
                .setNegativeButton(getString(change ? R.string.action_cancel : R.string.action_not_now),
                        change ? null : (d, i) -> prefs.edit().putBoolean(Mirror.DECLINED, true).apply()).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            char[] password = newPassword(first, second);
            if (password == null) return;
            dialog.dismiss();
            say(getString(R.string.app_protecting_copy));
            tasks.execute(() -> {
                try {
                    Seal.Key key = Seal.newKey(password);
                    prefs.edit().putString(Mirror.KEY, key.encode()).remove(Mirror.DECLINED).commit();
                    runOnUiThread(() -> {
                        if (mesh != null) mesh.saveMirror();
                        say(getString(R.string.app_copy_protected));
                        if (!isDestroyed()) drawPage();
                    });
                } catch (IOException | RuntimeException failed) {
                    runOnUiThread(() -> say(failed.getMessage()));
                } finally {
                    java.util.Arrays.fill(password, '\0');
                }
            });
        });
    }

    private EditText passwordField(String hint) {
        EditText edit = field(hint, "");
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        // Android gives password fields a monospaced font; the hint keeps the app's own.
        edit.setTypeface(android.graphics.Typeface.DEFAULT);
        return edit;
    }

    private static char[] passwordOf(EditText field) {
        android.text.Editable text = field.getText();
        char[] value = new char[text.length()];
        text.getChars(0, value.length, value, 0);
        return value;
    }

    /** The new password when both fields agree and it is long enough; otherwise says why and returns null. */
    private char[] newPassword(EditText first, EditText second) {
        char[] a = passwordOf(first), b = passwordOf(second);
        if (a.length < Seal.MIN_PASSWORD) { say(getString(R.string.app_password_short, Seal.MIN_PASSWORD)); return null; }
        if (!java.util.Arrays.equals(a, b)) { java.util.Arrays.fill(a, '\0'); say(getString(R.string.app_password_mismatch)); return null; }
        java.util.Arrays.fill(b, '\0');
        return a;
    }

    /** Three buttons on one line: their labels shrink (never below 9 sp) instead of stacking or leaving the box. */
    private void fitDialogButtons(AlertDialog dialog) {
        Button[] buttons = {dialog.getButton(AlertDialog.BUTTON_NEUTRAL), dialog.getButton(AlertDialog.BUTTON_NEGATIVE), dialog.getButton(AlertDialog.BUTTON_POSITIVE)};
        View panel = (View) buttons[2].getParent();
        panel.post(() -> {
            int room = panel.getWidth() - panel.getPaddingLeft() - panel.getPaddingRight();
            if (room <= 0) return;
            float size = buttons[2].getTextSize(), min = 9 * getResources().getDisplayMetrics().scaledDensity;
            for (; size >= min; size -= 1) {
                int need = 0;
                for (Button button : buttons) {
                    if (button == null || button.getVisibility() != View.VISIBLE) continue;
                    android.text.TextPaint paint = new android.text.TextPaint(button.getPaint());
                    paint.setTextSize(size);
                    String text = button.getText().toString();
                    if (button.isAllCaps()) text = text.toUpperCase(Locale.getDefault());
                    need += (int) Math.ceil(paint.measureText(text)) + button.getPaddingLeft() + button.getPaddingRight() + dp(4);
                }
                if (need <= room) break;
            }
            for (Button button : buttons) {
                if (button == null) continue;
                button.setSingleLine(true);
                button.setMinWidth(0);
                button.setMinimumWidth(0);
                button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(size, min));
            }
        });
    }

    private void restartApp() {
        if (mesh != null) mesh.stopRadios();
        stopService(new Intent(this, MeshService.class));
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(launch);
        }
        finishAffinity();
        handler.postDelayed(() -> Runtime.getRuntime().exit(0), 400);
    }

    private void storageScreen() {
        Screen screen = screen(getString(R.string.app_phone_data));
        LinearLayout box = section(screen, getString(R.string.app_auto_copy));
        boolean access = Mirror.canAccess(this);
        box.addView(label(getString(R.string.app_folder, Mirror.root().getPath()), 13, DIM, false));
        box.addView(label(access ? "✓  " + getString(R.string.app_storage_granted) : "✗  " + getString(R.string.app_storage_denied),
                14, access ? TEXT : RECORDING, false));
        long saved = prefs.getLong("mirror-saved", 0), restored = prefs.getLong("mirror-restored", 0);
        box.addView(label(saved > 0 ? getString(R.string.app_last_copy, shortDate(saved)) : getString(R.string.app_no_copy_yet), 14, TEXT, false));
        if (restored > 0) box.addView(label(getString(R.string.app_restored_on, shortDate(restored)), 13, DIM, false));
        String error = prefs.getString("mirror-error", "");
        if (!error.isEmpty()) box.addView(label(getString(R.string.app_last_error, error), 13, RECORDING, false));
        boolean sealedCopy = prefs.contains(Mirror.KEY);
        box.addView(label(sealedCopy ? "✓  " + getString(R.string.app_copy_sealed) : "✗  " + getString(R.string.app_copy_off_no_password),
                14, sealedCopy ? TEXT : RECORDING, false));
        box.addView(label(getString(R.string.app_copy_explain), 12, DIM, false));
        if (access) addOption(box, action(getString(sealedCopy ? R.string.app_change_copy_password : R.string.app_protect_with_password), !sealedCopy, () -> {
            screen.dialog.dismiss();
            if (!prefs.getBoolean(Mirror.DECIDED, false)) { checkMirror(); return; }
            askMirrorPassword(sealedCopy);
        }));
        if (!access) addOption(box, action(getString(R.string.app_allow_access), true, () -> { screen.dialog.dismiss(); openFilesAccess(); }));
        else if (sealedCopy) addOption(box, action(getString(R.string.app_copy_now), false, () -> {
            if (!prefs.getBoolean(Mirror.DECIDED, false)) { checkMirror(); return; }
            if (mesh != null) mesh.saveMirror();
            say(getString(R.string.app_copy_in_progress));
        }));
    }

    private List<String> missingPermissions() {
        List<String> missing = new ArrayList<>();
        for (String permission : wantedPermissions()) if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) missing.add(permission);
        return missing;
    }

    private boolean unrestricted() {
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        return power != null && power.isIgnoringBatteryOptimizations(getPackageName());
    }

    /**
     * On start, asks at once for every permission still missing (after a short explanation), then for unrestricted
     * background execution. "Não perguntar de novo" stops the prompt; the Permissões row in Ajustes asks again.
     */
    private void askStartupPermissions(boolean fromSettings) {
        List<String> missing = missingPermissions();
        boolean exempt = unrestricted();
        boolean files = Mirror.canAccess(this);
        if (missing.isEmpty() && exempt && (files || !fromSettings && prefs.getBoolean("asked-files", false))) {
            if (fromSettings) say(getString(R.string.app_all_permissions_granted));
            checkMirror();
            return;
        }
        if (missing.isEmpty() && exempt && fromSettings) {
            openFilesAccess();
            return;
        }
        if (!fromSettings && prefs.getBoolean("permissions-quiet", false)) { checkMirror(); return; }
        if (missing.isEmpty()) {
            // Storage and battery optimization are asked once on start; afterwards only from Ajustes › Aplicativo › Permissões.
            if (fromSettings) prefs.edit().remove("asked-files").remove("asked-unrestricted").apply();
            nextStartupStep();
            return;
        }
        AlertDialog.Builder dialog = new FitDialog(this).setTitle(getString(R.string.app_permissions_title))
                .setMessage(getString(R.string.app_permissions_message))
                .setPositiveButton(getString(R.string.action_continue), (d, i) -> requestPermissions(missing.toArray(new String[0]), STARTUP_PERMISSIONS))
                .setNegativeButton(getString(R.string.action_not_now), null);
        if (!fromSettings) dialog.setNeutralButton(getString(R.string.app_dont_ask_again), (d, i) -> prefs.edit().putBoolean("permissions-quiet", true).apply());
        dialog.show();
    }

    private void permissionsScreen() {
        Screen screen = screen(getString(R.string.app_permissions));
        LinearLayout list = section(screen, getString(R.string.app_status));
        String[][] items = {
                {Build.VERSION.SDK_INT >= 31 ? Manifest.permission.BLUETOOTH_CONNECT : Manifest.permission.ACCESS_FINE_LOCATION, "Bluetooth", getString(R.string.app_perm_connect_radios)},
                {Build.VERSION.SDK_INT >= 31 ? Manifest.permission.BLUETOOTH_SCAN : Manifest.permission.ACCESS_FINE_LOCATION, getString(R.string.app_perm_bt_scan), getString(R.string.app_perm_bt_scan_summary)},
                {Manifest.permission.ACCESS_FINE_LOCATION, getString(R.string.app_perm_location), getString(R.string.app_perm_location_summary)},
                {Manifest.permission.RECORD_AUDIO, getString(R.string.app_perm_mic), getString(R.string.app_perm_mic_summary)},
                {Build.VERSION.SDK_INT >= 33 ? Manifest.permission.POST_NOTIFICATIONS : null, getString(R.string.app_notifications), getString(R.string.app_perm_notify_summary)}};
        for (String[] item : items) {
            boolean granted = item[0] == null || checkSelfPermission(item[0]) == PackageManager.PERMISSION_GRANTED;
            list.addView(label((granted ? "✓  " : "✗  ") + item[1] + " · " + item[2], 14, granted ? TEXT : RECORDING, false));
        }
        boolean exempt = unrestricted();
        list.addView(label((exempt ? "✓  " : "✗  ") + getString(R.string.app_perm_unrestricted), 14, exempt ? TEXT : RECORDING, false));
        boolean files = Mirror.canAccess(this);
        list.addView(label((files ? "✓  " : "✗  ") + getString(R.string.app_perm_storage), 14, files ? TEXT : RECORDING, false));
        if (!files) addOption(list, action(getString(R.string.app_allow_files_access), false, () -> { screen.dialog.dismiss(); openFilesAccess(); }));
        addOption(list, action(getString(R.string.app_ask_missing_permissions), true, () -> { screen.dialog.dismiss(); askStartupPermissions(true); }));
        if (!exempt) addOption(list, action(getString(R.string.app_allow_unrestricted), false, this::requestUnrestricted));
        addOption(list, action(getString(R.string.app_open_android_permissions), false, () -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
            catch (RuntimeException unavailable) { say(getString(R.string.app_open_settings_app)); }
        }));
        list.addView(label(getString(R.string.app_permissions_denied_twice), 12, DIM, false));
    }

    // ---- Backup e restauração: the app's backup and each radio's private key ----

    /** The field of the open Importar chave privada dialog, filled by a key file chosen from it. */
    private EditText keyField;

    private void backupRestoreScreen() {
        Screen screen = screen(getString(R.string.backup_restore));
        LinearLayout app = section(screen, getString(R.string.backup_app_section));
        settingRow(app, null, R.drawable.ic_upload, TEXT, getString(R.string.app_backup), getString(R.string.app_backup_summary), true, () -> backupScreen(null));
        settingRow(app, null, R.drawable.ic_download, TEXT, getString(R.string.app_restore_backup), getString(R.string.app_restore_backup_summary), true, this::chooseRestore);
        settingRow(app, null, R.drawable.ic_shield, TEXT, getString(R.string.app_phone_data), getString(R.string.backup_auto_copy_summary), true, this::storageScreen);
        for (Wire.Network net : Wire.Network.values()) {
            RadioSession radio = radio(net);
            boolean on = radio != null && radio.ready;
            if (!on && !radioUsed(net)) continue;
            LinearLayout box = section(screen, getString(R.string.backup_radio_section, net.title,
                    getString(on ? R.string.backup_connected : R.string.backup_disconnected)));
            settingRow(box, null, R.drawable.ic_upload, TEXT, getString(R.string.backup_export_key), getString(R.string.backup_export_key_summary), on, () -> {
                RadioSession now = radio(net);
                if (now == null || !now.ready) { say(getString(R.string.backup_connect_first, net.title)); return; }
                revealPrivateKey(now);
            });
            settingRow(box, null, R.drawable.ic_download, TEXT, getString(R.string.backup_import_key), getString(R.string.backup_import_key_summary), on,
                    () -> importKeyDialog(net));
            String preset = net == Wire.Network.MESHTASTIC ? BackupJson.PRESETS_MT : BackupJson.PRESETS_MC;
            settingRow(box, null, R.drawable.ic_tune, TEXT, getString(R.string.backup_preset_title), getString(R.string.backup_preset_summary), true,
                    () -> { screen.dialog.dismiss(); backupScreen(preset); });
        }
        LinearLayout note = section(screen, getString(R.string.backup_keys_section));
        note.addView(label(getString(R.string.contact_private_key_warning), 12, DIM, false));
        note.addView(label(getString(R.string.app_backup_never), 12, DIM, false));
    }

    /** Hex (the file Exportar chave privada saves) or base64, as the Meshtastic apps show it; null when it isn't one. */
    static byte[] parsePrivateKey(String text, Wire.Network net) {
        int size = net == Wire.Network.MESHCORE ? 64 : 32;
        String value = text == null ? "" : text.replaceAll("\\s+", "");
        if (value.regionMatches(true, 0, "base64:", 0, 7)) value = value.substring(7);
        else if (value.regionMatches(true, 0, "0x", 0, 2)) value = value.substring(2);
        byte[] key = null;
        if (value.length() == size * 2) {
            try { key = Wire.fromHex(value); } catch (IllegalArgumentException notHex) { key = null; }
        }
        if (key == null) {
            try { key = android.util.Base64.decode(value, android.util.Base64.DEFAULT); }
            catch (IllegalArgumentException notBase64) { return null; }
        }
        if (key == null || key.length != size) return null;
        boolean zero = true;
        for (byte b : key) if (b != 0) { zero = false; break; }
        if (zero) return null;
        // MeshCore keeps the Ed25519 scalar already clamped (orlp ed25519): a seed or a stray value isn't its key.
        if (net == Wire.Network.MESHCORE && ((key[0] & 7) != 0 || (key[31] & 0xc0) != 0x40)) return null;
        return key;
    }

    private static String keyStart(byte[] pub) { return Wire.hex(pub, 0, 4); }

    private void importKeyDialog(Wire.Network net) {
        RadioSession radio = radio(net);
        if (radio == null || !radio.ready) { say(getString(R.string.backup_connect_first, net.title)); return; }
        LinearLayout fields = formFields();
        fields.addView(label(getString(net == Wire.Network.MESHCORE ? R.string.backup_key_format_mc : R.string.backup_key_format_mt), 13, DIM, false));
        EditText input = field(getString(R.string.backup_key_hint), "");
        input.setSingleLine(false);
        input.setMinLines(3);
        input.setTextSize(13);
        input.setTypeface(Typeface.MONOSPACE);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        fields.addView(input);
        addOption(fields, action(getString(R.string.backup_paste), false, () -> {
            ClipboardManager board = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData clip = board == null ? null : board.getPrimaryClip();
            CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
            if (text != null) input.setText(text);
        }));
        addOption(fields, action(getString(R.string.backup_open_file), false, () -> {
            keyField = input;
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), KEY_FILE);
            } catch (RuntimeException unavailable) { keyField = null; say(getString(R.string.backup_file_unreadable)); }
        }));
        TextView preview = label(getString(R.string.backup_key_current, radio.publicKey.length == 32 ? keyStart(radio.publicKey) : "—"), 13, TEXT, false);
        fields.addView(preview);
        fields.addView(label(getString(net == Wire.Network.MESHCORE ? R.string.backup_key_warning_mc : R.string.backup_key_warning_mt), 12, RECORDING, false));
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                RadioSession now = radio(net);
                String current = getString(R.string.backup_key_current, now != null && now.publicKey.length == 32 ? keyStart(now.publicKey) : "—");
                byte[] key = parsePrivateKey(s.toString(), net);
                if (key == null) {
                    preview.setText(s.length() == 0 ? current : getString(R.string.backup_key_invalid, net.title) + "\n" + current);
                    return;
                }
                byte[] pub = OpenDirect.publicOf(key, net == Wire.Network.MESHCORE);
                java.util.Arrays.fill(key, (byte) 0);
                boolean same = now != null && OpenDirect.samePublic(now.publicKey, pub);
                preview.setText(getString(R.string.backup_key_new, keyStart(pub)) + "\n" + (same ? getString(R.string.backup_key_same) : current));
            }
        });
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.backup_import_title, net.title)).setView(scroll(fields))
                .setNegativeButton(getString(R.string.action_cancel), null)
                .setPositiveButton(getString(R.string.backup_write_key), null).create();
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(gone -> { if (keyField == input) keyField = null; input.setText(""); });
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(click -> {
            byte[] key = parsePrivateKey(input.getText().toString(), net);
            if (key == null) { say(getString(R.string.backup_key_invalid, net.title)); return; }
            RadioSession now = radio(net);
            if (now == null || !now.ready) { java.util.Arrays.fill(key, (byte) 0); say(getString(R.string.backup_connect_first, net.title)); return; }
            byte[] pub = OpenDirect.publicOf(key, net == Wire.Network.MESHCORE);
            if (OpenDirect.samePublic(now.publicKey, pub)) { java.util.Arrays.fill(key, (byte) 0); say(getString(R.string.backup_key_same)); return; }
            dialog.dismiss();
            now.importPrivateKey(key, pub, result -> {
                java.util.Arrays.fill(key, (byte) 0);
                if (result == RadioSession.KEY_WRITTEN) {
                    say(getString(R.string.backup_key_written));
                    long until = SystemClock.elapsedRealtime() + 120_000;
                    handler.postDelayed(() -> checkImportedKey(net, pub, until), 4000);
                } else say(getString(result == RadioSession.KEY_DISABLED ? R.string.backup_key_disabled : R.string.backup_key_refused));
            });
        }));
        dialog.show();
    }

    /** After the write the radio restarts and reconnects: the new public key it reports confirms the import. */
    private void checkImportedKey(Wire.Network net, byte[] pub, long until) {
        if (isDestroyed()) return;
        RadioSession radio = radio(net);
        if (radio != null && radio.ready && OpenDirect.samePublic(radio.publicKey, pub)) {
            say(getString(R.string.backup_key_confirmed, net.title));
            return;
        }
        if (SystemClock.elapsedRealtime() > until) { say(getString(R.string.backup_key_unconfirmed)); return; }
        handler.postDelayed(() -> checkImportedKey(net, pub, until), 3000);
    }

    private void readKeyFile(Uri uri) {
        EditText target = keyField;
        keyField = null;
        if (target == null) return;
        byte[] data = new byte[4096];
        int length = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            for (int n; length < data.length && (n = in.read(data, length, data.length - length)) > 0; ) length += n;
            target.setText(new String(data, 0, length, java.nio.charset.StandardCharsets.UTF_8).trim());
        } catch (IOException | RuntimeException unreadable) {
            say(getString(R.string.backup_file_unreadable));
        } finally {
            java.util.Arrays.fill(data, (byte) 0);
        }
    }

    // ---- Backup by category ----

    private static final String[] BACKUP_KEYS = {BackupJson.SETTINGS, BackupJson.PRESETS_MT, BackupJson.PRESETS_MC, BackupJson.CONTACTS, BackupJson.MESSAGES, BackupJson.GROUPS};
    private static final int[] BACKUP_TITLES = {R.string.app_backup_settings, R.string.app_backup_preset_mt, R.string.app_backup_preset_mc, R.string.app_backup_contacts,
            R.string.app_backup_messages, R.string.app_backup_groups};
    private static final int[] BACKUP_DETAILS = {R.string.app_backup_settings_detail,
            R.string.app_backup_preset_mt_detail,
            R.string.app_backup_preset_mc_detail,
            R.string.app_backup_contacts_detail, R.string.app_backup_messages_detail,
            R.string.app_backup_groups_detail};
    private java.util.Set<String> backupChoice = new java.util.HashSet<>();
    /** Password of the backup being exported, until the file is written; key of the sealed backup being restored. */
    private char[] backupPassword;
    private Seal.Key restoreKey;

    private void backupScreen() { backupScreen(null); }

    /** {@code only}: the one category ticked at first (a radio's preset, from Backup e restauração); null ticks all. */
    private void backupScreen(String only) {
        Screen screen = screen(getString(R.string.app_backup));
        LinearLayout box = section(screen, getString(R.string.app_backup_what));
        List<CheckBox> boxes = new ArrayList<>();
        for (int i = 0; i < BACKUP_KEYS.length; i++) {
            Wire.Network radioKey = BACKUP_KEYS[i].equals(BackupJson.PRESETS_MT) ? Wire.Network.MESHTASTIC
                    : BACKUP_KEYS[i].equals(BackupJson.PRESETS_MC) ? Wire.Network.MESHCORE : null;
            // A radio's preset is offered only for a radio this phone has used; with both, the user picks one or both.
            if (radioKey != null && !radioUsed(radioKey)) { boxes.add(check("", false)); continue; }
            CheckBox item = check(getString(BACKUP_TITLES[i]), only == null || only.equals(BACKUP_KEYS[i]));
            box.addView(item);
            TextView detail = label(getString(BACKUP_DETAILS[i]), 12, DIM, false);
            detail.setPadding(dp(32), 0, 0, dp(6));
            box.addView(detail);
            boxes.add(item);
        }
        box.addView(label(getString(R.string.app_backup_never), 12, DIM, false));
        LinearLayout lock = section(screen, getString(R.string.app_backup_password, Seal.MIN_PASSWORD));
        EditText first = passwordField(getString(R.string.app_password));
        EditText second = passwordField(getString(R.string.app_password_repeat));
        lock.addView(first);
        lock.addView(second);
        lock.addView(label(getString(R.string.app_backup_password_note), 12, DIM, false));
        addOption(lock, action(getString(R.string.map_export), true, () -> {
            java.util.Set<String> chosen = new java.util.HashSet<>();
            for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isChecked()) chosen.add(BACKUP_KEYS[i]);
            if (chosen.isEmpty()) { say(getString(R.string.app_choose_one_category)); return; }
            char[] password = newPassword(first, second);
            if (password == null) return;
            backupChoice = chosen;
            if (backupPassword != null) java.util.Arrays.fill(backupPassword, '\0');
            backupPassword = password;
            screen.dialog.dismiss();
            String day = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE, "Mesh-Unity-backup-" + day + ".enc"), BACKUP_EXPORT);
        }));
    }

    private boolean radioUsed(Wire.Network net) {
        String p = net.name() + ":";
        return !prefs.getString(p + "last-self", "").isEmpty() || !prefs.getString(p + "endpoint", "").isEmpty() || prefs.getBoolean(p + "hw-known", false);
    }

    private void chooseRestore() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), BACKUP_IMPORT);
    }

    /** Writes the backup sealed with the password typed in Fazer backup. */
    private void exportBackup(Uri uri) {
        java.util.Set<String> chosen = new java.util.HashSet<>(backupChoice);
        char[] password = backupPassword;
        backupPassword = null;
        if (password == null) { say(getString(R.string.app_type_password)); return; }
        say(getString(R.string.app_backup_sealing));
        tasks.execute(() -> {
            try (Store database = new Store(getApplicationContext());
                 OutputStream output = getContentResolver().openOutputStream(uri)) {
                if (output == null) throw new IOException(getString(R.string.app_destination_unavailable));
                Seal.Key key = Seal.newKey(password);
                try (JsonWriter json = new JsonWriter(new OutputStreamWriter(Seal.output(output, key), StandardCharsets.UTF_8))) {
                    BackupJson.export(database, prefs, json, chosen);
                }
                runOnUiThread(() -> say(getResources().getQuantityString(R.plurals.app_backup_saved, chosen.size(), chosen.size())));
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> say(e.getMessage()));
            } finally {
                java.util.Arrays.fill(password, '\0');
            }
        });
    }

    /** The backup's contents: opened with the key of a sealed backup, or as is for a plain one (Build 111 or older). */
    private java.io.InputStream openBackup(Uri uri, Seal.Key key) throws IOException {
        java.io.InputStream source = getContentResolver().openInputStream(uri);
        if (source == null) throw new IOException(getString(R.string.app_backup_unavailable));
        java.io.BufferedInputStream buffered = new java.io.BufferedInputStream(source);
        try {
            if (!Seal.sealed(buffered)) return buffered;
            Seal.Header header = Seal.header(buffered);
            if (key == null) throw new Seal.WrongPassword();
            return Seal.input(buffered, header, key);
        } catch (IOException | RuntimeException failed) {
            buffered.close();
            throw failed;
        }
    }

    /** Asks the password of a sealed backup, then reads which categories it has. */
    private void askBackupPassword(Uri uri, Seal.Header header, String problem) {
        if (isDestroyed()) return;
        LinearLayout fields = formFields();
        fields.addView(label(getString(R.string.app_backup_sealed_message), 14, TEXT, false));
        if (problem != null) fields.addView(label(problem, 13, RECORDING, false));
        EditText password = passwordField(getString(R.string.app_password));
        fields.addView(password);
        AlertDialog dialog = new FitDialog(this).setTitle(getString(R.string.app_restore_from_backup)).setView(scroll(fields))
                .setPositiveButton(getString(R.string.action_open), null)
                .setNegativeButton(getString(R.string.action_cancel), null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            char[] typed = passwordOf(password);
            if (typed.length == 0) { say(getString(R.string.app_type_password)); return; }
            dialog.dismiss();
            say(getString(R.string.app_backup_opening));
            tasks.execute(() -> {
                try {
                    Seal.Key key = Seal.keyFor(header, typed);
                    java.util.Set<String> present;
                    try (java.io.InputStream source = openBackup(uri, key)) { present = BackupJson.sections(source); }
                    runOnUiThread(() -> { if (!isDestroyed()) { restoreKey = key; pickRestore(uri, present); } });
                } catch (Seal.WrongPassword wrong) {
                    runOnUiThread(() -> askBackupPassword(uri, header, wrong.getMessage()));
                } catch (IOException | RuntimeException e) {
                    runOnUiThread(() -> { if (!isDestroyed()) say(e.getMessage()); });
                } finally {
                    java.util.Arrays.fill(typed, '\0');
                }
            });
        });
    }

    /** Reads which categories a backup has, then lets the user pick what to restore. */
    private void restoreBackup(Uri uri) {
        restoreKey = null;
        tasks.execute(() -> {
            try (java.io.InputStream source = getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IOException(getString(R.string.app_backup_unavailable));
                java.io.BufferedInputStream buffered = new java.io.BufferedInputStream(source);
                if (Seal.sealed(buffered)) {
                    Seal.Header header = Seal.header(buffered);
                    runOnUiThread(() -> askBackupPassword(uri, header, null));
                    return;
                }
                java.util.Set<String> present = BackupJson.sections(buffered);
                runOnUiThread(() -> { if (!isDestroyed()) pickRestore(uri, present); });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { if (!isDestroyed()) say(e.getMessage()); });
            }
        });
    }

    private void pickRestore(Uri uri, java.util.Set<String> present) {
        List<String> keys = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < BACKUP_KEYS.length; i++) if (present.contains(BACKUP_KEYS[i])) { keys.add(BACKUP_KEYS[i]); names.add(getString(BACKUP_TITLES[i])); }
        if (keys.isEmpty()) { say(getString(R.string.app_file_no_data)); return; }
        boolean[] checked = new boolean[keys.size()];
        java.util.Arrays.fill(checked, true);
        new FitDialog(this).setTitle(getString(R.string.app_restore_from_backup))
                .setMultiChoiceItems(names.toArray(new String[0]), checked, (d, which, on) -> checked[which] = on)
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(getString(R.string.app_restore), (d, i) -> {
                    java.util.Set<String> wanted = new java.util.HashSet<>();
                    for (int k = 0; k < keys.size(); k++) if (checked[k]) wanted.add(keys.get(k));
                    if (!wanted.isEmpty()) runRestore(uri, wanted);
                }).show();
    }

    private void runRestore(Uri uri, java.util.Set<String> wanted) {
        String theme = prefs.getString("theme", "dark");
        Seal.Key key = restoreKey;
        tasks.execute(() -> {
            try (Store database = new Store(getApplicationContext());
                 java.io.InputStream source = openBackup(uri, key)) {
                java.util.Map<String, Integer> counts = BackupJson.restore(database, prefs, source, wanted);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    List<String> parts = new ArrayList<>();
                    for (int i = 0; i < BACKUP_KEYS.length; i++) {
                        Integer count = counts.get(BACKUP_KEYS[i]);
                        if (count != null) parts.add(getString(BACKUP_TITLES[i]) + " (" + count + ")");
                    }
                    say(getString(R.string.app_restored_list, String.join(", ", parts)));
                    if (mesh != null) mesh.powerSettingsChanged();
                    if (!theme.equals(prefs.getString("theme", "dark"))) recreate();
                    else { drawPage(); refresh(); }
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> { if (!isDestroyed()) say(e.getMessage()); });
            }
        });
    }

    /** Asks Android to exempt the app from battery optimization, as messaging apps do to keep their connection. */
    private void requestUnrestricted() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException unavailable) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (RuntimeException ignored) { say(getString(R.string.app_open_battery_settings)); }
        }
    }

    private static String shortDate(long timestamp) { return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(timestamp)); }

    private String nodeName(Wire.Network target, String id) {
        for (Store.Node node : nodes) if (node.net == target && node.id.equals(id)) return node.label();
        return id;
    }

    private int dp(float pixels) { return Math.round(pixels * getResources().getDisplayMetrics().density); }

    private int bounded(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(getString(R.string.app_value_between, min, max));
    }

    /** Shown right after the user confirms sending a voice clip or a picture, while it is encoded and queued. */

    private void say(String text) { Toast.makeText(this, text == null ? getString(R.string.app_operation_unavailable) : text, Toast.LENGTH_SHORT).show(); }

    /** A horizontal row; buttons side by side stack when they would not fit on one line each (see FitRow). */
    private LinearLayout row() { return new FitRow(this); }
    private LinearLayout column() { LinearLayout value = new LinearLayout(this); value.setOrientation(LinearLayout.VERTICAL); return value; }

    private LinearLayout formFields() {
        LinearLayout view = column();
        view.setPadding(dp(14), dp(8), dp(14), dp(12));
        return view;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(shape(PANEL, LINE, 17));
        return card;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private android.graphics.drawable.RippleDrawable ripple(GradientDrawable background) {
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x2f8bdcd8), background, null);
    }

    private TextView label(CharSequence content, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(content);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setPadding(0, dp(3), 0, dp(3));
        return text;
    }

    private Button action(String title, boolean prominent, Runnable run) {
        Button button = new Button(this);
        button.setMinWidth(0); button.setMinimumWidth(0);
        button.setMinHeight(dp(48)); button.setMinimumHeight(dp(48));
        button.setPadding(dp(12), dp(5), dp(12), dp(5));
        button.setAllCaps(false);
        button.setTextSize(13);
        // One line, never broken in two nor over the border: a row of buttons that does not fit stacks them
        // (FitRow); a single button wider than its place ends in "…".
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        button.setText(title);
        button.setTextColor(prominent ? ON_ACCENT : TEXT);
        if (prominent) button.setBackground(ripple(shape(ACCENT, ACCENT, 11)));
        else {
            // Secondary buttons: light theme keeps its grey fill with a thin accent outline (28 %); dark theme is an
            // outline only (no fill) in the accent at 30 %. The accent follows the tab's palette.
            GradientDrawable face = shape(lightTheme ? RAISED : 0x00000000, withAlpha(ACCENT, lightTheme ? .28f : .30f), 11);
            button.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x2f8bdcd8), face,
                    shape(0xffffffff, 0xffffffff, 11)));
            // An outline-only button has no surface to cast a shadow.
            if (!lightTheme) { button.setStateListAnimator(null); button.setElevation(0); }
        }
        button.setOnClickListener(v -> run.run());
        return button;
    }

    /** Flat button (no Material shadow) outlined in the theme accent, the color of the selected tab's line. */
    private Button flatAccent(Button button) {
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x2f8bdcd8),
                shape(lightTheme ? RAISED : 0x00000000, ACCENT, 11), shape(0xffffffff, 0xffffffff, 11)));
        return button;
    }

    private ImageButton iconAction(int glyph, String description, int ink, int fill, Runnable click) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(glyph);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(13), dp(13), dp(13), dp(13));
        button.setColorFilter(ink);
        button.setContentDescription(description);
        button.setTooltipText(description);
        button.setBackground(ripple(shape(fill, fill, 25)));
        button.setOnClickListener(view -> click.run());
        return button;
    }

    private EditText field(String hint, String value) {
        EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setTextColor(TEXT);
        edit.setHintTextColor(DIM);
        edit.setTextSize(15);
        edit.setHint(hint);
        edit.setText(value);
        edit.setPadding(dp(11), dp(9), dp(11), dp(9));
        edit.setMinHeight(dp(43));
        return edit;
    }

    private EditText number(String hint, int value) {
        EditText edit = field(hint, Integer.toString(value));
        edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        return edit;
    }

    private CheckBox check(String label, boolean value) {
        CheckBox check = new CheckBox(this);
        check.setText(label);
        check.setTextColor(TEXT);
        check.setChecked(value);
        return check;
    }

    private LinearLayout.LayoutParams spaced(int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, height);
        lp.setMargins(0, 0, 0, dp(12));
        return lp;
    }

    private void addOption(LinearLayout parent, View option) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(option, lp);
    }

    private void weight(LinearLayout parent, View view) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        parent.addView(view, lp);
    }

    private ScrollView scroll(View view) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(view);
        return scroll;
    }

    private void form(String title, View content, String submit, Runnable save) {
        if (content instanceof EditText) {
            LinearLayout wrapper = formFields();
            wrapper.addView(content);
            content = wrapper;
        }
        AlertDialog dialog = new FitDialog(this).setTitle(title).setView(content)
                .setNegativeButton(getString(R.string.action_cancel), null).setPositiveButton(submit, null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try { save.run(); dialog.dismiss(); }
            catch (RuntimeException err) { say(err.getMessage()); }
        });
    }
}
