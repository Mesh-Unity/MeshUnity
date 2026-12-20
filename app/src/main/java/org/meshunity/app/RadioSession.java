// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.os.Handler;
import android.os.SystemClock;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.BiFunction;

import static org.meshunity.app.RadioPackets.*;

final class RadioSession implements RadioLink.Listener {
    interface Sink {
        void changed(RadioSession session);
        void node(RadioSession session, String id, String name, double lat, double lon, long seen, long positionTime);
        void payload(RadioSession session, String sender, String peer, int channel, int port, int packetId,
                     boolean authenticatedDirect, byte[] payload);
        void ack(RadioSession session, int token, boolean ok);
        default void identity(RadioSession session, String id, byte[] key, String model) { }
        default void metrics(RadioSession session, String id, Integer rssi, Float snr, Integer battery,
                             Double voltage, long heard) { }
        /**
         * Other readings of a node for its properties page, as text in fixed units: "chutil" and "airtx" (%),
         * "uptime" (s), "alt" (m), "sats", "precision" (m), "temp" (°C), "hum" (%), "press" (hPa), "iaq".
         */
        default void extra(RadioSession session, String id, java.util.Map<String, String> values) { }
        /** Node kind (KIND_*) and hop distance; null keeps the stored value. */
        default void topology(RadioSession session, String id, Integer kind, Integer hops) { }
        /**
         * Meshtastic config written (or sent without an answer, as when the radio restarts before acknowledging).
         * {@code confirmed} is false when part of it went unanswered; the receiver checks what the radio kept.
         */
        default void configWritten(RadioSession session, java.util.List<ConfigWrite> writes, boolean confirmed) { }
        /** The radio's whole contact list (MeshCore) or node database (Meshtastic) was read: see {@link #radioContacts}. */
        default void contactsRead(RadioSession session) { }
        /** The radio reported, between full reads, that it now keeps ({@code present}) or dropped a contact. */
        default void contactOnRadio(RadioSession session, String id, boolean present) { }
        /** MeshCore: a datagram of a private message between Mesh Unity apps, on the given channel (see OpenDirect). */
        default void openDatagram(RadioSession session, int channel, byte[] frame) { }
        /** MeshCore: the advert type of a contact (1 chat, 2 repeater, 3 room, 4 sensor), from the radio's record. */
        default void contactType(RadioSession session, String id, int type) { }
    }

    /** One Meshtastic set_config / set_module_config: the fields changed and the values sent. */
    static final class ConfigWrite {
        final boolean module;
        final int section;
        final byte[] changes;
        final int[] fields;
        ConfigWrite(boolean module, int section, byte[] changes, int[] fields) {
            this.module = module; this.section = section; this.changes = changes; this.fields = fields;
        }
    }

    interface Result { void sent(boolean accepted, int ackToken, long suggestedDelay); }

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long MT_CONFIG_IDLE_MS = 16_000L;
    private static final long MT_CONFIG_LIMIT_MS = 120_000L;
    final Wire.Network network;
    final Handler handler;
    final Sink sink;
    private int configNonce;
    private int configAttempts;
    private boolean configReceived;
    private final ArrayDeque<Command> commands = new ArrayDeque<>();
    private final Map<Integer, Result> mtWaiting = new HashMap<>();
    private final Map<Integer, Runnable> mtTimeouts = new HashMap<>();
    private Command pending;
    RadioLink link;
    String status = Text.get(R.string.sess_connecting);
    String self = "";
    String deviceName = "";
    String firmware = "";
    String model = "";
    byte[] publicKey = new byte[0];
    private byte[] mtPrivateKey;
    private byte[] mcPrivateKeyReply;
    private boolean readingPrivateKey;
    Integer battery;
    Double voltage;
    /** Recent voltage readings of this radio, averaged for the charge (a dip while transmitting does not count alone). */
    final PowerPolicy.VoltageWindow voltages = new PowerPolicy.VoltageWindow();
    /** Time on air of what this radio transmitted in the last hour; {@link #as} names the kind of the next send. */
    final AirtimeBudget airtime = new AirtimeBudget();
    private AirtimeBudget.Kind nextKind = AirtimeBudget.Kind.USER;
    /** Channel utilisation the own Meshtastic radio last reported (%), or null. */
    volatile Float channelUse;
    /** Meshtastic: the firmware reports external power (battery level above 100, on the charger or USB). */
    boolean externalPower;
    long lastActivity;
    /** The last 24 hours of this radio for the charts in Conexões (set by MeshService; null in tests). */
    UsageHistory usage;
    int packetHops = -1;
    /** Signal and relays of the packet being handled (see Store.Chat.route), like {@link #packetHops}. */
    Integer packetRssi;
    Float packetSnr;
    String packetRoute = "";
    /** MeshCore: last raw packet pushed by the radio (0x88), matched to the message decoded right after it. */
    private long mcRxTime;
    private Integer mcRxRssi;
    private Float mcRxSnr;
    private String mcRxRoute = "";
    /** Signal and path of the last ACK or PATH packet heard (MeshCore): the confirmation of a direct message. */
    private long mcAckTime;
    private Integer mcAckRssi;
    private Float mcAckSnr;
    private String mcAckRoute = "";
    private int mcAckHops = -1;
    private int mcRxHops = -1;
    /** MeshCore: out_path of each contact (route from this radio to it), as path tokens. */
    final Map<String, String> mcPaths = new HashMap<>();
    /** MeshCore: hops of each contact's known path (out_path_len), for messages that arrive along it without a count. */
    private final Map<String, Integer> mcPathLengths = new java.util.HashMap<>();
    private final Map<String, Consumer<java.util.List<String>>> traces = new HashMap<>();
    private long lastBatteryPoll;
    private Consumer<Boolean> adminResult;
    private BiFunction<Wire.Proto, byte[], byte[]> adminCommand;
    private int adminToken;
    private final Runnable adminTimeout = () -> adminDone(false, true);
    /**
     * Each admin change waits this long for the radio, counted again after the session key arrives: with slow
     * presets and a busy queue the get_owner round trip alone can take most of the old 12 s.
     */
    private static final long ADMIN_WAIT_MS = 30_000L;
    /** The firmware keeps a session passkey for 300 s; reuse it for a bit less, so steps skip get_owner. */
    private static final long PASSKEY_FRESH_MS = 240_000L;
    private byte[] mtPasskey;
    private long mtPasskeyAt;
    /** RTTTL melody the radio plays on its buzzer with PWM (AdminMessage ringtone), or null before it answered. */
    volatile String ringtone;
    /** Command sent with the cached passkey, sent again with a fresh one if the radio refuses it. */
    private BiFunction<Wire.Proto, byte[], byte[]> adminRetry;
    /** The last admin change ended without an answer (timeout or link lost), not with a refusal. */
    private boolean adminUnanswered;
    /** Writes of the open transaction; null outside one. */
    private java.util.List<ConfigWrite> transactionWrites;
    final Map<Integer, String> channels = new java.util.TreeMap<>();
    boolean ready, stopped, historyScheduled;
    int version, free = 255, maxChannels;
    private long lastQueue, lastPoll;
    private int meshCoreSeconds;
    private int mtPacing = 900, mtFrameLimit = 112;
    private static final int MT_NODES_ONLY = 69421;
    private byte[] mtSelfUser;
    /**
     * Contacts the radio keeps (node ids, without this radio): the last full read plus what it reported since.
     * MeshCore: its contact table. Meshtastic: its node database, where the firmware keeps every node it hears.
     */
    final java.util.Set<String> radioContacts = new java.util.HashSet<>();
    /** Meshtastic: nodes marked as favourite in the radio (the firmware never drops them when its database fills). */
    final java.util.Set<String> mtFavorites = new java.util.HashSet<>();
    private final java.util.Set<String> contactListing = new java.util.HashSet<>(), favoriteListing = new java.util.HashSet<>();
    /** The list above came from a complete read in this session. */
    boolean contactsComplete;
    /** MeshCore: contact slots of the firmware (DEVICE_INFO, version 3+); 0 when unknown. */
    int contactCapacity;
    /** MeshCore: error code of the last ERR answer (2 not found, 3 table full); 0 otherwise. */
    int lastError;
    /** Meshtastic modem preset of the primary channel (LONG_FAST = 0), or -1 before the LoRa config arrives. */
    int modemPreset = -1;
    /** Meshtastic Config sections as sent by the radio, keyed by the oneof field (6 = LoRa, 2 = position…). */
    final Map<Integer, byte[]> mtConfig = new java.util.TreeMap<>();
    /** Meshtastic ModuleConfig sections, keyed by the oneof field (6 = telemetry, 4 = store and forward…). */
    final Map<Integer, byte[]> mtModules = new java.util.TreeMap<>();
    /** Meshtastic Channel messages by index, including disabled slots. */
    final Map<Integer, byte[]> mtChannels = new java.util.TreeMap<>();
    /** MeshCore channel secrets by index (16 bytes). */
    final Map<Integer, byte[]> mcSecrets = new java.util.TreeMap<>();
    String shortName = "";
    /** MeshCore SELF_INFO radio fields; frequency and bandwidth in kHz. */
    /** Hop limit of each Meshtastic packet for a destination; the service sets it from the radio's plan. */
    java.util.function.ToIntFunction<String> hopLimit = peer -> 3;
    /** Hardware reported by the Meshtastic DeviceMetadata. */
    boolean canShutdown, hasWifi, hasBluetooth, hasEthernet, hasPkc, metadataRead;
    /** Meshtastic DeviceMetadata.excluded_modules: modules and capabilities left out of this firmware build. */
    int excludedModules;
    /** MeshCore firmware variables (GET_CUSTOM_VARS), such as gps. */
    final Map<String, String> mcVars = new java.util.TreeMap<>();
    boolean mcVarsRead;
    /** MeshCore transmit power in dBm (signed: the firmware accepts -9 up to its maximum); unknown until SELF_INFO. */
    static final int MC_POWER_UNKNOWN = Integer.MIN_VALUE, MC_POWER_MIN = -9;
    /** Size of a MeshCore advert on air: public key, timestamp, signature and app data (name, position). */
    static final int MC_ADVERT_BYTES = 120;
    /** MeshCore BLE PIN (DEVICE_INFO), tuning in thousandths (TUNING_PARAMS) and auto-add filter (AUTOADD_CONFIG); -1 = not read. */
    long mcBlePin = -1;
    int mcRxDelay = -1, mcAirtime = -1, mcAutoAdd = -1, mcAutoAddHops = -1;
    /** MeshCore path hash mode (DEVICE_INFO byte 81, firmware protocol 10+): 0 = 1 byte, 1 = 2 bytes, 2 = 3 bytes; -1 = not reported. */
    int mcPathHashMode = -1;
    int mcTxPower = MC_POWER_UNKNOWN, mcMaxTxPower = -1, mcFrequency, mcLocationPolicy, mcTelemetry, mcManualAdd, mcMultiAcks;
    double mcLat = Double.NaN, mcLon = Double.NaN;
    private double meshCoreBandwidth = 125;
    private int meshCoreSpreading = 10, meshCoreCoding = 5;
    private final Runnable clock = this::tick;
    private final Runnable handshakeTimeout = this::checkHandshake;
    private final Runnable configDeadline = this::finishHandshakeWithError;
    private final Runnable configRead = this::readMeshtasticConfig;
    private final Runnable commandTimeout = () -> {
        if (pending != null) {
            complete(false, 0, 0);
            if (link != null) link.failed(Text.get(R.string.sess_mc_no_answer));
        }
    };

    RadioSession(Handler handler, Wire.Network network, Sink sink) {
        this.handler = handler;
        this.network = network;
        this.sink = sink;
    }

    private void checkHandshake() {
        if (ready || stopped) return;
        if (network == Wire.Network.MESHTASTIC && configAttempts < 2) {
            status = Text.get(R.string.sess_sync_retry);
            sink.changed(this);
            requestMeshtasticConfig();
        } else {
            finishHandshakeWithError();
        }
    }

    private void finishHandshakeWithError() {
        if (ready || stopped) return;
        String reason;
        if (network == Wire.Network.MESHTASTIC) {
            reason = configReceived ? Text.get(R.string.sess_mt_sync_incomplete) : Text.get(R.string.sess_mt_no_config);
        } else {
            reason = Text.get(R.string.sess_handshake_unfinished);
        }
        closed(reason);
    }

    /** MeshCore: the radio's channel list was read since the connection (a free slot is really free). */
    boolean channelsRead;
    private int channelReads;

    /** MeshCore: slot of the #meshunity channel, or null. */
    Integer openChannel() {
        for (Map.Entry<Integer, String> entry : channels.entrySet()) {
            if (OpenDirect.CHANNEL.equalsIgnoreCase(entry.getValue().trim())) return entry.getKey();
        }
        return null;
    }

    /** MeshCore: first unused channel slot after the public one, or -1 when all are taken. */
    int freeChannel() {
        int slots = Math.min(maxChannels == 0 ? 8 : maxChannels, 40);
        for (int i = 1; i < slots; i++) if (!channels.containsKey(i)) return i;
        return -1;
    }

    boolean meshCoreGroupVoice() { return network != Wire.Network.MESHCORE || version >= 14; }

    int voiceLimit() { return mtFrameLimit; }

    int pacingMs() {
        if (network == Wire.Network.MESHTASTIC) return mtPacing;
        int sf = Math.max(5, Math.min(12, meshCoreSpreading));
        double bw = Math.max(7.8, meshCoreBandwidth);
        int symbols = 8 + (int) Math.ceil((8.0 * 205 - 4 * sf + 44) / (4 * (sf - (sf >= 11 && bw <= 125 ? 2 : 0)))) * Math.max(5, meshCoreCoding);
        return Math.max(950, (int) ((symbols + 12.25) * (1 << sf) / bw * 1.4));
    }

    /** Marks the next transmission (send, position, telemetry request) as automatic traffic of this kind. */
    RadioSession as(AirtimeBudget.Kind kind) {
        nextKind = kind == null ? AirtimeBudget.Kind.USER : kind;
        return this;
    }

    private AirtimeBudget.Kind takeKind() {
        AirtimeBudget.Kind kind = nextKind;
        nextKind = AirtimeBudget.Kind.USER;
        return kind;
    }

    /** Estimated time on air (ms) of a packet carrying {@code payloadBytes}, with this radio's LoRa parameters. */
    int airtimeMs(int payloadBytes) {
        LoRa lora = lora();
        boolean mt = network == Wire.Network.MESHTASTIC;
        int sf = lora.spreading != null ? lora.spreading : mt ? 11 : meshCoreSpreading;
        double bw = lora.bandwidth != null ? lora.bandwidth : mt ? 250 : meshCoreBandwidth;
        int cr = lora.coding != null ? lora.coding : mt ? 5 : meshCoreCoding;
        return AirtimeBudget.packetMillis(payloadBytes + AirtimeBudget.overhead(network), sf, bw, cr, AirtimeBudget.preamble(network));
    }

    private void spent(AirtimeBudget.Kind kind, int payloadBytes) {
        airtime.record(kind, airtimeMs(payloadBytes), SystemClock.elapsedRealtime());
        if (usage != null) usage.packet(System.currentTimeMillis());
    }

    /** A packet heard on the air: the header's activity bar and the hourly chart. */
    private void heardActivity() {
        lastActivity = System.currentTimeMillis();
        if (usage != null) usage.packet(lastActivity);
    }


    boolean busy() {
        if (!ready) return true;
        if (network == Wire.Network.MESHCORE) return pending != null || !commands.isEmpty();
        return free <= 2 && SystemClock.elapsedRealtime() - lastQueue < 2400;
    }

    @Override public void ready() {
        if (stopped) return;
        status = Text.get(R.string.sess_syncing);
        if (network == Wire.Network.MESHTASTIC) {
            handler.postDelayed(configDeadline, MT_CONFIG_LIMIT_MS);
            requestMeshtasticConfig();
        } else {
            handler.postDelayed(handshakeTimeout, 16000);
            enqueue(new byte[]{22, 14}, 13, null);
            enqueue(Wire.join(new byte[]{1, 0, 0, 0, 0, 0, 0, 0}, Wire.utf("Mesh Unity")), 5, null);
        }
        sink.changed(this);
    }

    private void requestMeshtasticConfig() {
        handler.removeCallbacks(configRead);
        handler.removeCallbacks(handshakeTimeout);
        configAttempts++;
        int nonce;
        do {
            // Small values are reserved by the firmware for partial config requests.
            nonce = 1_000_000 + RANDOM.nextInt(Integer.MAX_VALUE - 1_000_000);
        } while (nonce == configNonce);
        configNonce = nonce;
        int requestId = nonce;
        handler.postDelayed(handshakeTimeout, MT_CONFIG_IDLE_MS);
        link.write(new Wire.Proto().value(3, requestId).encode(), success -> {
            if (stopped || ready || configNonce != requestId) return;
            if (success) {
                // The configuration stream is pulled through FromRadio, even without a FromNum wake-up.
                handler.removeCallbacks(configRead);
                handler.postDelayed(configRead, 150L);
            } else if (configAttempts < 2) {
                handler.removeCallbacks(handshakeTimeout);
                handler.postDelayed(handshakeTimeout, 250L);
            } else {
                closed(Text.get(R.string.sess_mt_config_request_failed));
            }
        });
    }

    private void readMeshtasticConfig() {
        if (ready || stopped) return;
        link.readAvailable();
        if (!ready && !stopped) handler.postDelayed(configRead, 900L);
    }

    @Override public void received(byte[] frame) {
        if (stopped) return;
        try {
            if (network == Wire.Network.MESHTASTIC) meshtastic(frame);
            else meshCore(frame);
        } catch (IOException | IllegalArgumentException ignored) {
            // Ignore malformed frames and keep the session usable.
        }
    }

    @Override public void closed(String reason) {
        if (stopped) return;
        close();
        status = reason == null ? Text.get(R.string.sess_connection_closed) : reason;
        sink.changed(this);
    }

    void close() {
        if (stopped) return;
        stopped = true;
        ready = false;
        handler.removeCallbacks(clock);
        handler.removeCallbacks(commandTimeout);
        handler.removeCallbacks(handshakeTimeout);
        handler.removeCallbacks(configDeadline);
        handler.removeCallbacks(configRead);
        // A change in flight when the link drops (the radio restarting to apply it) is unanswered, not refused.
        adminDone(false, true);
        mtPasskey = null;
        if (mtPrivateKey != null) Arrays.fill(mtPrivateKey, (byte) 0);
        mtPrivateKey = null;
        for (Runnable timeout : mtTimeouts.values()) handler.removeCallbacks(timeout);
        mtTimeouts.clear();
        Map<Integer, Result> all = new HashMap<>(mtWaiting);
        mtWaiting.clear();
        for (Result result : all.values()) result.sent(false, 0, 0);
        Command current = pending;
        pending = null;
        if (current != null && current.result != null) current.result.sent(false, 0, 0);
        for (Command command : commands) if (command.result != null) command.result.sent(false, 0, 0);
        commands.clear();
        if (link != null) link.close();
    }

    static final int KEY_WRITTEN = 0, KEY_REFUSED = 1, KEY_DISABLED = 2;

    /**
     * Writes a private key to the radio, which becomes another node. MeshCore: CMD_IMPORT_PRIVATE_KEY with the 64-byte
     * Ed25519 key, then a restart so the new identity is used and announced. Meshtastic: Config.security with the
     * 32-byte X25519 private key and its public key; the firmware restarts to apply it.
     */
    void importPrivateKey(byte[] key, byte[] pub, Consumer<Integer> result) {
        if (!ready || stopped) { result.accept(KEY_REFUSED); return; }
        if (network == Wire.Network.MESHCORE) {
            if (key.length != 64) { result.accept(KEY_REFUSED); return; }
            byte[] frame = new byte[65];
            frame[0] = 24;
            System.arraycopy(key, 0, frame, 1, 64);
            enqueue(frame, 0, (ok, token, delay) -> {
                Arrays.fill(frame, (byte) 0);
                if (!ok) { result.accept(lastError < 0 ? KEY_DISABLED : KEY_REFUSED); return; }
                result.accept(KEY_WRITTEN);
                rebootMeshCore(restarted -> { });
            });
            return;
        }
        if (key.length != 32 || pub.length != 32) { result.accept(KEY_REFUSED); return; }
        Wire.Proto changes = new Wire.Proto().blob(1, pub).blob(2, key);
        setMeshtastic(34, 8, mtConfig, changes, new int[]{1, 2}, false, ok -> result.accept(ok ? KEY_WRITTEN : KEY_REFUSED));
    }

    void readPrivateKey(Consumer<byte[]> result) {
        if (!ready || stopped || readingPrivateKey) { result.accept(null); return; }
        if (network == Wire.Network.MESHTASTIC) {
            result.accept(mtPrivateKey == null ? null : mtPrivateKey.clone());
            return;
        }
        readingPrivateKey = true;
        enqueue(new byte[]{23}, 14, (ok, token, delay) -> {
            byte[] key = mcPrivateKeyReply;
            mcPrivateKeyReply = null;
            readingPrivateKey = false;
            result.accept(ok ? key : null);
        });
    }

    /** Packet id of the last Meshtastic packet that send() wrote (0 when it wrote none): reactions point at it. */
    int lastPacketId;

    void send(String peer, int channel, int port, byte[] data, boolean ack, Result result) {
        send(peer, channel, port, data, ack, 0, 0, result);
    }

    /** MeshCore private text: {@code time} (seconds, 0 = now) and {@code attempt} keep a retry the same message. */
    void send(String peer, int channel, int port, byte[] data, boolean ack, int time, int attempt, Result result) {
        lastPacketId = 0;
        AirtimeBudget.Kind kind = takeKind();
        if (!ready || stopped) { result.sent(false, 0, 0); return; }
        boolean group = BROADCAST.equals(peer);
        // Requests to the own node (its telemetry, admin) stay on the Bluetooth link: no time on air.
        boolean onAir = !peer.equals(self) && port != ADMIN;
        if (port == TEXT || port == VOICE || port == UNITY || port == TEXT_RECEIPT || port == WAYPOINT || port == REACTION) lastActivity = System.currentTimeMillis();
        try {
            if (network == Wire.Network.MESHTASTIC) {
                if (data.length == 0 || data.length > 231) throw new IOException("Payload inválido"); // chave interna
                int id = RANDOM.nextInt() | 1;
                lastPacketId = id;
                byte[] packet = mtPacket(peer, channel, port == UNITY ? VOICE : port, data, id, ack && !group,
                        (port == UNITY || port == TEXT_RECEIPT) && !group,
                        hopLimit.applyAsInt(peer));
                // A channel text with receipts also needs its packet id: each app's receipt names it.
                mtWaiting.put(id, (ok, token, delay) -> result.sent(ok, ack && !group || port == TEXT_RECEIPT ? token : 0, delay));
                Runnable timeout = () -> mtComplete(id, false);
                mtTimeouts.put(id, timeout);
                handler.postDelayed(timeout, 5500);
                link.write(packet, written -> { if (!written) mtComplete(id, false); });
                if (onAir) spent(kind, data.length);
                return;
            }
            byte[] command;
            boolean confirmedDirect = !group;
            if (port == OPEN) {
                Integer slot = openChannel();
                if (slot == null || !meshCoreGroupVoice()) throw new IOException("Canal " + OpenDirect.CHANNEL + " ausente"); // chave interna
                command = mcOpen(self, slot, data);
                confirmedDirect = false;
            } else if (port == VOICE) {
                if (group && !meshCoreGroupVoice()) throw new IOException("Firmware MeshCore sem datagramas de canal"); // chave interna
                command = group ? mcVoice(self, channel, data) : mcTextVoice(peer, data, nextMeshCoreTime());
            } else if (port == UNITY) {
                byte[] encoded = Wire.join(Wire.utf(MC_CONTROL_PREFIX),
                        java.util.Base64.getUrlEncoder().withoutPadding().encode(data));
                command = group ? mcText(channel, encoded, nextMeshCoreTime()) : mcDirect(peer, encoded, time != 0 ? time : nextMeshCoreTime(), attempt);
            } else {
                command = group ? mcText(channel, data, nextMeshCoreTime()) : mcDirect(peer, data, time != 0 ? time : nextMeshCoreTime(), attempt);
            }
            enqueue(command, confirmedDirect ? 6 : 0, (ok, token, delay) -> result.sent(ok, ack ? token : 0, delay));
            if (onAir) spent(kind, command.length);
        } catch (IOException | IllegalArgumentException ignored) {
            result.sent(false, 0, 0);
        }
    }

    private int nextMeshCoreTime() {
        // Native duplicate suppression needs a distinct timestamp for consecutive channel frames.
        int now = (int) (System.currentTimeMillis() / 1000);
        meshCoreSeconds = Math.max(meshCoreSeconds + 1, now);
        return meshCoreSeconds;
    }

    private void mtComplete(int id, boolean success) {
        Runnable timeout = mtTimeouts.remove(id);
        if (timeout != null) handler.removeCallbacks(timeout);
        Result result = mtWaiting.remove(id);
        if (result != null) result.sent(success, id, 22000);
    }

    private void meshtastic(byte[] bytes) throws IOException {
        Wire.Proto msg = Wire.Proto.parse(bytes);
        resetPacket();
        if (!ready && (msg.has(3) || msg.has(4) || msg.has(5) || msg.has(9) || msg.has(10)
                || msg.has(13) || msg.has(15) || msg.has(17) || msg.has(19))) {
            if (!configReceived) {
                configReceived = true;
                status = Text.get(R.string.sess_mt_receiving_config);
                sink.changed(this);
            }
            handler.removeCallbacks(handshakeTimeout);
            handler.postDelayed(handshakeTimeout, MT_CONFIG_IDLE_MS);
        }
        if (msg.has(3)) {
            int nodeNumber = msg.sub(3).number(1);
            if (nodeNumber != 0) self = mtAddress(nodeNumber);
        } else if (msg.has(13)) {
            Wire.Proto metadata = msg.sub(13);
            firmware = Wire.str(metadata.bytes(1));
            if (metadata.number(9) > 0) model = HardwareNames.of(metadata.number(9));
            canShutdown = metadata.number(3) != 0;
            hasWifi = metadata.number(4) != 0;
            hasBluetooth = metadata.number(5) != 0;
            hasEthernet = metadata.number(6) != 0;
            hasPkc = metadata.number(11) != 0;
            excludedModules = metadata.number(12);
            metadataRead = true;
        } else if (msg.has(4)) {
            Wire.Proto node = msg.sub(4);
            String id = mtAddress(node.number(1));
            Wire.Proto user = node.sub(2);
            String name = Wire.str(user.bytes(2));
            long heard = Integer.toUnsignedLong(node.number(5)) * 1000;
            if (id.equals(self) && node.has(2)) mtSelfUser = node.bytes(2);
            if (!id.equals(self) && !id.equals("00000000")) {
                contactListing.add(id);
                if (node.number(10) != 0) favoriteListing.add(id);
            }
            mtNode(id, name, node.sub(3), heard);
            mtIdentity(id, user);
            if (!id.equals(self)) sink.topology(this, id, node.has(2) ? mtKind(user.number(7)) : null,
                    node.has(9) ? node.number(9) : null);
            mtMetrics(id, node.sub(6), null, node.has(4) ? Float.intBitsToFloat(node.number(4)) : null, heard);
        } else if (msg.has(5)) {
            Wire.Proto config = msg.sub(5);
            for (int section = 1; section <= 12; section++) if (config.has(section)) {
                mtConfig.put(section, config.bytes(section));
                sectionRead.put("c" + section, SystemClock.elapsedRealtime());
            }
            if (config.has(6)) configureMeshtasticPacing(config.sub(6));
            if (config.has(8)) {
                Wire.Proto security = config.sub(8);
                byte[] pub = security.bytes(1);
                if (pub.length == 32 && !self.isEmpty()) {
                    publicKey = pub;
                    sink.identity(this, self, pub, model);
                }
                byte[] key = security.bytes(2);
                if (mtPrivateKey != null) Arrays.fill(mtPrivateKey, (byte) 0);
                mtPrivateKey = key.length == 32 && !Arrays.equals(key, new byte[32]) ? key : null;
            }
        } else if (msg.has(7) && msg.number(7) == configNonce && !self.isEmpty()) {
            mtContactsDone();
            online();
        } else if (msg.has(7) && msg.number(7) == MT_NODES_ONLY) {
            mtContactsDone();
        } else if (msg.has(9)) {
            Wire.Proto modules = msg.sub(9);
            for (int section = 1; section <= 16; section++) if (modules.has(section)) {
                mtModules.put(section, modules.bytes(section));
                sectionRead.put("m" + section, SystemClock.elapsedRealtime());
            }
        } else if (msg.has(10)) {
            Wire.Proto channel = msg.sub(10);
            mtChannels.put(channel.number(1), msg.bytes(10));
            if (channel.number(3) == 0) channels.remove(channel.number(1));
            else {
                channels.put(channel.number(1), Wire.str(channel.sub(2).bytes(3)));
            }
        } else if (msg.has(11)) {
            Wire.Proto queue = msg.sub(11);
            free = queue.number(2);
            lastQueue = SystemClock.elapsedRealtime();
            mtComplete(queue.number(4), queue.number(1) == 0);
        } else if (msg.has(2)) {
            Wire.Proto packet = msg.sub(2);
            Wire.Proto data = packet.sub(4);
            int port = data.number(1);
            if (port == VOICE && data.bytes(2).length > 0 && data.bytes(2)[0] == 'M') port = UNITY;
            int address = packet.number(2);
            String sender = mtAddress(packet.number(1));
            String peer = address == -1 ? BROADCAST : mtAddress(address);
            boolean radioPacket = !sender.equals(self) && packet.number(14) == 0;
            Integer rssi = radioPacket && packet.has(12) && packet.number(12) < 0 ? packet.number(12) : null;
            Float snr = radioPacket && packet.has(8) ? Float.intBitsToFloat(packet.number(8)) : null;
            if (snr != null && !Float.isFinite(snr)) snr = null;
            boolean onAir = rssi != null || snr != null;
            packetHops = packet.number(15) > 0 && packet.number(15) >= packet.number(9)
                    && packet.number(14) == 0 ? packet.number(15) - packet.number(9) : -1;
            packetRssi = rssi;
            packetSnr = snr;
            // relay_node (firmware 2.6+) is the last byte of the node that put the packet on the air for us.
            int relay = packet.number(19) & 0xff;
            if (relay != 0 && packetHops > 0) packetRoute = String.format(java.util.Locale.ROOT, "s:%02x", relay);
            long heard = onAir ? System.currentTimeMillis() : Integer.toUnsignedLong(packet.number(7)) * 1000;
            if (!sender.equals("00000000") && (onAir || heard > 0)) {
                sink.metrics(this, sender, rssi, snr, null, null, heard);
            }
            if (packetHops >= 0 && !sender.equals(self) && !sender.equals("00000000")) sink.topology(this, sender, null, packetHops);
            if (onAir) heardActivity();
            // The firmware adds every node it hears to its database.
            if (onAir && ready && contactsComplete && !sender.equals(self) && !sender.equals("00000000")
                    && radioContacts.add(sender)) sink.contactOnRadio(this, sender, true);
            if (port == ROUTING && data.has(6)) {
                int token = data.number(6);
                boolean ok = data.sub(2).number(3) == 0;
                if (ok) mtComplete(token, true);
                if (token != 0 && token == adminToken && adminResult != null && adminCommand == null) {
                    if (!ok && adminRetry != null) {
                        // The cached passkey expired (or the radio restarted): ask for a fresh one and send again.
                        BiFunction<Wire.Proto, byte[], byte[]> again = adminRetry;
                        mtPasskey = null;
                        adminRetry = null;
                        adminToken = 0;
                        handler.removeCallbacks(adminTimeout);
                        handler.postDelayed(adminTimeout, ADMIN_WAIT_MS);
                        requestOwner(again);
                    } else adminDone(ok, false);
                }
                sink.ack(this, token, ok);
            } else if (port == ADMIN && sender.equals(self)) {
                mtAdmin(data.sub(2));
            } else if (port == TRACEROUTE && peer.equals(self)) {
                Consumer<java.util.List<String>> trace = traces.remove(sender);
                lastDiscovery = data.sub(2);
                if (trace != null) trace.accept(mtRoute(sender, lastDiscovery));
            } else if (port == TELEMETRY) {
                Wire.Proto telemetry = data.sub(2);
                if (telemetry.has(2)) mtMetrics(sender, telemetry.sub(2), rssi, snr, heard);
                if (telemetry.has(3)) mtEnvironment(sender, telemetry.sub(3));
                if (telemetry.has(6) && sender.equals(self) && telemetry.sub(6).has(15)) {
                    java.util.Map<String, String> stats = new java.util.HashMap<>();
                    stats.put("noise", Integer.toString(telemetry.sub(6).number(15)));
                    sink.extra(this, self, stats);
                }
            } else if (port == POSITION) {
                mtNode(sender, "", data.sub(2), heard);
            } else if (port == NODE) {
                Wire.Proto user = data.sub(2);
                sink.node(this, sender, Wire.str(user.bytes(2)), Double.NaN, Double.NaN, heard, 0);
                mtIdentity(sender, user);
            } else if ((port == TEXT || port == VOICE || port == UNITY || port == WAYPOINT) && !sender.equals(self)
                    && (peer.equals(self) || BROADCAST.equals(peer))) {
                // A text with want_response (private or on a channel) comes from a Mesh Unity app that waits for a receipt.
                int kind = port == TEXT && data.number(3) != 0 ? TEXT_RECEIPT : port;
                byte[] payload = data.bytes(2);
                if (port == TEXT && data.number(8) != 0 && data.has(7)) {
                    // Native reaction: the reply id goes in front of the emoji.
                    int reply = data.number(7);
                    kind = REACTION;
                    payload = Wire.join(new byte[]{(byte) (reply >>> 24), (byte) (reply >>> 16), (byte) (reply >>> 8), (byte) reply}, payload);
                }
                sink.payload(this, sender, peer, packet.number(3), kind, packet.number(6),
                        peer.equals(self) && packet.number(17) != 0, payload);
            }
        }
    }

    /**
     * "Buscar novos contatos": announces this node and asks the network to answer. Meshtastic sends the own
     * NodeInfo with want_response and reloads the radio's node database; MeshCore floods a self advert and
     * reloads the contacts the radio has heard. One request costs a single LoRa packet.
     */
    void discoverNodes(Consumer<Boolean> result) {
        if (!ready || stopped) { result.accept(false); return; }
        if (network == Wire.Network.MESHCORE) {
            spent(takeKind(), MC_ADVERT_BYTES);
            enqueue(new byte[]{7, 1}, 0, (ok, token, delay) -> {
                enqueue(new byte[]{4}, 4, null);
                result.accept(ok);
            });
            return;
        }
        if (mtSelfUser == null) { result.accept(false); return; }
        send(BROADCAST, 0, NODE, mtSelfUser, false, (ok, token, delay) -> {
            // 69421 asks firmware 2.6+ for the node database only; older firmware sends the full configuration.
            if (link != null && !stopped) link.write(new Wire.Proto().value(3, MT_NODES_ONLY).encode(), written -> {
                // Like the initial sync, the node stream is pulled from FromRadio.
                if (written) for (long wait : new long[]{300, 1500, 4000}) handler.postDelayed(() -> {
                    if (!stopped && link != null) link.readAvailable();
                }, wait);
            });
            result.accept(ok);
        });
    }

    private void resetPacket() {
        packetHops = -1;
        packetRssi = null;
        packetSnr = null;
        packetRoute = "";
    }

    /** Meshtastic Config.DeviceConfig.Role → KIND_*. */
    static int mtKind(int role) {
        switch (role) {
            case 2: case 3: case 4: case 11: return KIND_ROUTER;     // ROUTER, ROUTER_CLIENT, REPEATER, ROUTER_LATE
            case 5: case 6: case 9: case 10: return KIND_TRACKER;    // TRACKER, SENSOR, LOST_AND_FOUND, TAK_TRACKER
            default: return KIND_CLIENT;
        }
    }

    /** MeshCore contact type (1 chat, 2 repeater, 3 room server, 4 sensor) → KIND_*. */
    static int mcKind(int type) {
        return type == 2 || type == 3 ? KIND_ROUTER : type == 4 ? KIND_TRACKER : KIND_CLIENT;
    }

    /**
     * RouteDiscovery answered by {@code destination}: the relays from the destination back to this radio
     * (route_back, firmware 2.5+), or the forward route reversed on older firmware.
     */
    /** RouteDiscovery of the last traceroute answer, read by the caller inside the callback (SNR of each hop). */
    Wire.Proto lastDiscovery;

    /**
     * A traceroute answer with both directions: relays from this radio to the destination (route, 1) with the
     * SNR each one heard (snr_towards, 2; the last value is the destination's), and the way back (3 and 4).
     */
    static final class Trace {
        final java.util.List<String> towards, back;
        final java.util.List<Float> snrTowards, snrBack;
        Trace(java.util.List<String> towards, java.util.List<Float> snrTowards, java.util.List<String> back, java.util.List<Float> snrBack) {
            this.towards = towards; this.snrTowards = snrTowards; this.back = back; this.snrBack = snrBack;
        }
    }

    static Trace mtTrace(String destination, Wire.Proto discovery) {
        java.util.List<String> towards = fixedList(discovery, 1), back = fixedList(discovery, 3);
        towards.removeIf(id -> id.equals("ffffffff") || id.equals(destination));
        back.removeIf(id -> id.equals("ffffffff") || id.equals(destination));
        return new Trace(towards, snrList(discovery, 2), back, snrList(discovery, 4));
    }

    /** Packed int32 SNR values in quarters of dB; -128 means unknown. */
    private static java.util.List<Float> snrList(Wire.Proto message, int field) {
        java.util.List<Float> values = new java.util.ArrayList<>();
        byte[] packed = message.bytes(field);
        int at = 0;
        while (at < packed.length) {
            long value = 0;
            int shift = 0;
            while (at < packed.length) {
                int b = packed[at++] & 0xff;
                value |= (long) (b & 0x7f) << shift;
                shift += 7;
                if ((b & 0x80) == 0 || shift >= 70) break;
            }
            int snr = (int) value;
            values.add(snr == -128 ? null : snr / 4f);
        }
        if (packed.length == 0 && message.has(field)) values.add(message.number(field) == -128 ? null : message.number(field) / 4f);
        return values;
    }

    static java.util.List<String> mtRoute(String destination, Wire.Proto discovery) {
        java.util.List<String> back = fixedList(discovery, 3);
        if (back.isEmpty()) {
            back = fixedList(discovery, 1);
            java.util.Collections.reverse(back);
        }
        back.removeIf(id -> id.equals("ffffffff") || id.equals(destination));
        return back;
    }

    private static java.util.List<String> fixedList(Wire.Proto message, int field) {
        java.util.List<String> ids = new java.util.ArrayList<>();
        byte[] packed = message.bytes(field);
        for (int i = 0; i + 4 <= packed.length; i += 4) ids.add(mtAddress(Wire.i32(packed, i)));
        if (packed.length == 0 && message.has(field)) ids.add(mtAddress(message.number(field)));
        return ids;
    }

    /**
     * Meshtastic traceroute: asks {@code destination} for the path (one packet each way). The callback gets
     * the relays from the destination to this radio, or null after 60 s without an answer.
     */
    void traceRoute(String destination, Consumer<java.util.List<String>> result) {
        if (!ready || stopped || network != Wire.Network.MESHTASTIC || BROADCAST.equals(destination)) {
            result.accept(null);
            return;
        }
        int id = RANDOM.nextInt() | 1;
        Consumer<java.util.List<String>> once = new Consumer<java.util.List<String>>() {
            boolean done;
            @Override public void accept(java.util.List<String> route) {
                if (done) return;
                done = true;
                result.accept(route);
            }
        };
        traces.put(destination, once);
        handler.postDelayed(() -> { if (traces.remove(destination, once)) once.accept(null); }, 60_000);
        byte[] packet = mtPacket(destination, 0, TRACEROUTE, new byte[0], id, false, false);
        link.write(packet, written -> { if (!written && traces.remove(destination, once)) once.accept(null); });
        spent(AirtimeBudget.Kind.USER, 24);
    }

    /**
     * Asks a node for fresh telemetry over the mesh (battery, voltage). Meshtastic: Telemetry with
     * device_metrics and want_response; MeshCore: CMD_SEND_TELEMETRY_REQ, answered with push 0x8B.
     */
    void requestTelemetry(String id, byte[] meshCoreKey, Consumer<Boolean> result) {
        if (!ready || stopped || BROADCAST.equals(id)) { takeKind(); result.accept(false); return; }
        if (network == Wire.Network.MESHTASTIC) {
            send(id, 0, TELEMETRY, new Wire.Proto().blob(2, new byte[0]).encode(), false, (ok, token, delay) -> result.accept(ok));
            return;
        }
        if (meshCoreKey == null || meshCoreKey.length != 32) { takeKind(); result.accept(false); return; }
        spent(takeKind(), 40);
        enqueue(Wire.join(new byte[]{39, 0, 0, 0}, meshCoreKey), 6, (ok, token, delay) -> result.accept(ok));
    }

    /** Cayenne LPP from a MeshCore telemetry answer: voltage (type 116) and percentage (type 120) of channel 1. */
    static double[] lppBattery(byte[] data, int start) {
        double volts = Double.NaN, percent = Double.NaN;
        int p = start;
        while (p + 2 <= data.length) {
            int channel = Wire.u(data[p]), type = Wire.u(data[p + 1]);
            int size = lppSize(type);
            if (size < 0 || p + 2 + size > data.length) break;
            int v = p + 2;
            if (type == 116 && channel == 1) volts = (Wire.u(data[v]) << 8 | Wire.u(data[v + 1])) / 100.0;
            if (type == 120 && channel == 1) percent = Wire.u(data[v]);
            p = v + size;
        }
        return new double[]{volts, percent};
    }

    /** Cayenne LPP sensors: temperature (103), humidity (104), pressure (115) and the altitude of a GPS (136). */
    static java.util.Map<String, String> lppSensors(byte[] data, int start) {
        java.util.Map<String, String> found = new java.util.HashMap<>();
        int p = start;
        while (p + 2 <= data.length) {
            int type = Wire.u(data[p + 1]);
            int size = lppSize(type);
            if (size < 0 || p + 2 + size > data.length) break;
            int v = p + 2;
            if (type == 103) found.put("temp", String.format(java.util.Locale.ROOT, "%.1f", (short) (Wire.u(data[v]) << 8 | Wire.u(data[v + 1])) / 10.0));
            if (type == 104) found.put("hum", String.format(java.util.Locale.ROOT, "%.1f", Wire.u(data[v]) / 2.0));
            if (type == 115) found.put("press", String.format(java.util.Locale.ROOT, "%.1f", (Wire.u(data[v]) << 8 | Wire.u(data[v + 1])) / 10.0));
            if (type == 136) {
                int alt = Wire.u(data[v + 6]) << 16 | Wire.u(data[v + 7]) << 8 | Wire.u(data[v + 8]);
                if ((alt & 0x800000) != 0) alt |= 0xff000000;
                found.put("alt", Integer.toString(Math.round(alt / 100f)));
            }
            p = v + size;
        }
        return found;
    }

    private static int lppSize(int type) {
        switch (type) {
            case 0: case 1: case 102: case 104: case 120: case 142: return 1;
            case 2: case 3: case 101: case 103: case 115: case 116: case 117: case 121: case 125: case 128: case 132: return 2;
            case 135: return 3;
            case 118: case 130: case 131: case 133: return 4;
            case 113: case 134: return 6;
            case 136: return 9;
            default: return -1;
        }
    }

    /**
     * MeshCore path field: the low 6 bits count hops, the top 2 bits give the hash size minus one (1 byte on
     * older firmware). Returns tokens "p:xx", in the order the relays were crossed.
     */
    static String mcPathTokens(byte[] bytes, int lengthAt) {
        if (lengthAt >= bytes.length) return "";
        int raw = Wire.u(bytes[lengthAt]);
        if (raw == 0xff) return "";
        int count = raw & 0x3f, size = (raw >> 6) + 1;
        StringBuilder route = new StringBuilder();
        for (int i = 0; i < count && lengthAt + 1 + (i + 1) * size <= bytes.length; i++) {
            if (route.length() > 0) route.append(',');
            route.append("p:").append(Wire.hex(bytes, lengthAt + 1 + i * size, size));
        }
        return route.toString();
    }

    /** PUSH_CODE_LOG_RX_DATA: [0x88, snr×4, rssi, raw packet]. Keeps signal and path for the next message. */
    private void mcRawPacket(byte[] bytes) {
        if (bytes.length < 5) return;
        int header = Wire.u(bytes[3]);
        int routeType = header & 3, payloadType = header >> 2 & 15;
        if (payloadType == 3 || payloadType == 8 || payloadType == 10) {
            // 3 = ACK, 8 = PATH (a flood message's reply carries the ACK), 10 = MULTIPART (the first copies of an ACK
            // when the sender has multiple ACKs on, which confirm the delivery before the last plain ACK arrives):
            // kept for PUSH_CODE_SEND_CONFIRMED.
            int ackPathAt = 4 + (routeType == 0 || routeType == 3 ? 4 : 0);
            if (ackPathAt >= bytes.length) return;
            boolean ackFlood = routeType == 0 || routeType == 1;
            mcAckTime = SystemClock.elapsedRealtime();
            mcAckSnr = bytes[1] / 4f;
            mcAckRssi = (int) bytes[2];
            mcAckRoute = ackFlood ? mcPathTokens(bytes, ackPathAt) : "";
            mcAckHops = ackFlood ? Wire.u(bytes[ackPathAt]) & 0x3f : -1;
            return;
        }
        // 2 = TXT_MSG, 5 = GRP_TXT, 6 = GRP_DATA, 15 = RAW_CUSTOM (voice datagrams)
        if (payloadType != 2 && payloadType != 5 && payloadType != 6 && payloadType != 15) return;
        int pathAt = 4 + (routeType == 0 || routeType == 3 ? 4 : 0);
        if (pathAt >= bytes.length) return;
        boolean flood = routeType == 0 || routeType == 1;
        mcRxTime = SystemClock.elapsedRealtime();
        mcRxSnr = bytes[1] / 4f;
        mcRxRssi = (int) bytes[2];
        mcRxRoute = flood ? mcPathTokens(bytes, pathAt) : "";
        mcRxHops = flood ? Wire.u(bytes[pathAt]) & 0x3f : -1;
    }

    /** Signal and path of the message being decoded, when the raw packet pushed just before it matches. */
    private void mcApplyRawPacket() {
        if (SystemClock.elapsedRealtime() - mcRxTime > 4000 || mcRxHops != packetHops) return;
        packetRssi = mcRxRssi;
        packetSnr = mcRxSnr;
        packetRoute = mcRxRoute;
        mcRxTime = 0;
    }

    private void mtIdentity(String id, Wire.Proto user) {
        byte[] key = user.bytes(8);
        String hardware = user.number(5) > 0 ? HardwareNames.of(user.number(5)) : "";
        if (id.equals(self)) {
            if (key.length == 32) publicKey = key;
            if (!hardware.isEmpty()) model = hardware;
            if (user.has(3)) shortName = Wire.str(user.bytes(3));
        }
        if (key.length == 32 || !hardware.isEmpty()) sink.identity(this, id, key, hardware);
    }

    private void mtMetrics(String id, Wire.Proto metric, Integer rssi, Float snr, long heard) {
        Integer percent = metric.has(1) && metric.number(1) >= 0 && metric.number(1) <= 100 ? metric.number(1) : null;
        Double volts = metric.has(2) ? (double) Float.intBitsToFloat(metric.number(2)) : null;
        if (volts != null && (!Double.isFinite(volts) || volts <= 0)) volts = null;
        if (id.equals(self)) {
            if (percent != null) battery = percent;
            if (metric.has(1)) externalPower = metric.number(1) > 100;
            if (volts != null) { voltage = volts; voltages.add(volts, System.currentTimeMillis()); }
        }
        if (percent != null || volts != null || rssi != null || snr != null) {
            sink.metrics(this, id, rssi, snr, percent, volts, heard);
        }
        java.util.Map<String, String> extra = new java.util.HashMap<>();
        putFloat(extra, "chutil", metric, 3, 0, 100);
        if (id.equals(self) && extra.containsKey("chutil")) channelUse = Float.parseFloat(extra.get("chutil"));
        putFloat(extra, "airtx", metric, 4, 0, 100);
        if (metric.has(5) && metric.number(5) > 0) extra.put("uptime", Long.toString(Integer.toUnsignedLong(metric.number(5))));
        if (!extra.isEmpty()) sink.extra(this, id, extra);
    }

    /** A float field of a Meshtastic message, kept when it is finite and in range. */
    private static void putFloat(java.util.Map<String, String> into, String key, Wire.Proto message, int field, double min, double max) {
        if (!message.has(field)) return;
        float value = Float.intBitsToFloat(message.number(field));
        if (Float.isFinite(value) && value >= min && value <= max) into.put(key, String.format(java.util.Locale.ROOT, "%.2f", value));
    }

    /** Meshtastic EnvironmentMetrics: temperature, relative humidity, barometric pressure and IAQ. */
    private void mtEnvironment(String id, Wire.Proto environment) {
        java.util.Map<String, String> extra = new java.util.HashMap<>();
        putFloat(extra, "temp", environment, 1, -60, 100);
        putFloat(extra, "hum", environment, 2, 0, 100);
        putFloat(extra, "press", environment, 3, 300, 1200);
        if (environment.has(7) && environment.number(7) > 0) extra.put("iaq", Integer.toString(environment.number(7)));
        if (!extra.isEmpty()) sink.extra(this, id, extra);
    }

    private void withMtOwner(BiFunction<Wire.Proto, byte[], byte[]> command, Consumer<Boolean> result) {
        if (adminResult != null) { result.accept(false); return; }
        adminResult = result;
        adminRetry = null;
        adminToken = 0;
        handler.postDelayed(adminTimeout, ADMIN_WAIT_MS);
        if (mtPasskey != null && SystemClock.elapsedRealtime() - mtPasskeyAt < PASSKEY_FRESH_MS) {
            adminRetry = command;
            sendAdmin(command.apply(new Wire.Proto(), mtPasskey));
        } else requestOwner(command);
    }

    /** get_owner: its answer carries the session passkey the change needs. */
    private void requestOwner(BiFunction<Wire.Proto, byte[], byte[]> command) {
        adminCommand = command;
        send(self, 0, ADMIN, new Wire.Proto().value(3, 1).encode(), true,
                // A write lost with the link (the radio restarting) may have arrived: unanswered, checked later.
                (ok, token, delay) -> { if (!ok) adminDone(false, true); });
    }

    private void sendAdmin(byte[] frame) {
        send(self, 0, ADMIN, frame, true, (ok, token, delay) -> {
            // Seen on a WisMesh Tag: the commit write was in flight when the radio restarted to apply it, and
            // the failed write is no refusal. The service reads the config back after the reconnection.
            if (!ok) adminDone(false, true);
            else adminToken = token;
        });
    }

    private void mtAdmin(Wire.Proto message) throws IOException {
        byte[] passkey = message.bytes(101);
        if (passkey.length > 0) { mtPasskey = passkey; mtPasskeyAt = SystemClock.elapsedRealtime(); }
        // get_config_response / get_module_config_response: what the radio really keeps (see refreshMeshtastic).
        long now = SystemClock.elapsedRealtime();
        if (message.has(6)) {
            Wire.Proto config = message.sub(6);
            for (int section = 1; section <= 12; section++) if (config.has(section)) {
                mtConfig.put(section, config.bytes(section));
                sectionRead.put("c" + section, now);
            }
            if (config.has(6)) configureMeshtasticPacing(config.sub(6));
        }
        if (message.has(8)) {
            Wire.Proto modules = message.sub(8);
            for (int section = 1; section <= 16; section++) if (modules.has(section)) {
                mtModules.put(section, modules.bytes(section));
                sectionRead.put("m" + section, now);
            }
        }
        if (message.has(15)) {
            ringtone = Wire.str(message.bytes(15));
            sink.changed(this);
        }
        if (!message.has(4)) return;
        Wire.Proto owner = message.sub(4);
        mtIdentity(self, owner);
        if (adminCommand == null || adminResult == null) return;
        byte[] frame = adminCommand.apply(owner, passkey);
        adminCommand = null;
        // A fresh window for the change itself, now that the key arrived.
        handler.removeCallbacks(adminTimeout);
        handler.postDelayed(adminTimeout, ADMIN_WAIT_MS);
        sendAdmin(frame);
    }

    private void adminDone(boolean ok, boolean unanswered) {
        handler.removeCallbacks(adminTimeout);
        Consumer<Boolean> result = adminResult;
        adminResult = null;
        adminCommand = null;
        adminRetry = null;
        adminToken = 0;
        adminUnanswered = !ok && unanswered;
        if (result != null) result.accept(ok);
    }

    /** The last admin change got no answer at all (timeout or link lost), so the radio may have applied it. */
    boolean adminUnanswered() { return adminUnanswered; }

    /** When each section ("c6", "m4"…) last came from the radio itself, at the handshake or in a get_config answer. */
    private final Map<String, Long> sectionRead = new HashMap<>();

    /** Every section of these writes was read from the radio after {@code since} (elapsedRealtime). */
    boolean readSince(java.util.Collection<ConfigWrite> writes, long since) {
        for (ConfigWrite write : writes) {
            Long at = sectionRead.get((write.module ? "m" : "c") + write.section);
            if (at == null || at < since) return false;
        }
        return true;
    }

    /** Asks the radio again for the given sections (get_config / get_module_config); answers update mtSection. */
    void refreshMeshtastic(java.util.Collection<ConfigWrite> writes) {
        if (!ready || network != Wire.Network.MESHTASTIC) return;
        java.util.Set<Integer> asked = new java.util.HashSet<>();
        for (ConfigWrite write : writes) {
            // ConfigType / ModuleConfigType are the oneof field numbers minus one.
            if (!asked.add((write.module ? 1000 : 0) + write.section)) continue;
            send(self, 0, ADMIN, new Wire.Proto().value(write.module ? 7 : 5, write.section - 1).encode(), true, (ok, t, d) -> { });
        }
    }

    /** Readable name of a Meshtastic config field the app writes, for the check after saving. */
    static String fieldTitle(boolean module, int section, int field) {
        String key = (module ? "m" : "c") + section + ":" + field;
        switch (key) {
            case "c1:1": return Text.get(R.string.cfg_node_role);
            case "c1:6": return Text.get(R.string.cfg_rebroadcast);
            case "c1:7": return Text.get(R.string.sess_field_node_interval);
            case "c1:12": return Text.get(R.string.alert_heartbeat_led);
            case "c1:13": return Text.get(R.string.alert_buzzer_sounds);
            case "m3:1": return Text.get(R.string.sess_field_ext_notification);
            case "m3:2": return Text.get(R.string.sess_field_alert_duration);
            case "m3:5": return Text.get(R.string.sess_field_led_message);
            case "m3:6": return Text.get(R.string.sess_field_led_alert);
            case "m3:7": return Text.get(R.string.sess_field_pwm_buzzer);
            case "m3:10": return Text.get(R.string.alert_vibe_message);
            case "m3:11": return Text.get(R.string.sess_field_buzzer_message);
            case "m3:12": return Text.get(R.string.sess_field_vibrate_alert);
            case "m3:13": return Text.get(R.string.sess_field_buzzer_alert);
            case "m3:14": return Text.get(R.string.sess_field_alert_repeat);
            case "c2:1": return Text.get(R.string.energy_n_position);
            case "c2:2": return Text.get(R.string.sess_field_smart_position);
            case "c2:5": return Text.get(R.string.energy_gps_update);
            case "c2:13": return Text.get(R.string.sess_field_gps_mode);
            case "c3:1": return Text.get(R.string.energy_radio_saving);
            case "c3:2": return Text.get(R.string.sess_field_battery_shutdown);
            case "c3:4": return Text.get(R.string.energy_bt_awake);
            case "c3:7": return Text.get(R.string.energy_light_sleep);
            case "c3:8": return Text.get(R.string.energy_min_wake);
            case "c4:1": return "Wi-Fi";
            case "c5:1": return Text.get(R.string.energy_screen_on_for);
            case "c6:1": return Text.get(R.string.sess_field_use_preset);
            case "c6:2": return Text.get(R.string.sess_field_lora_preset);
            case "c6:7": return Text.get(R.string.cfg_region);
            case "c6:8": return Text.get(R.string.cfg_hop_limit);
            case "c6:9": return Text.get(R.string.sess_field_tx_enabled);
            case "c6:10": return Text.get(R.string.energy_tx_power);
            case "c6:12": return Text.get(R.string.sess_field_ignore_duty);
            case "c8:5": return Text.get(R.string.sess_field_serial_console);
            case "c8:8": return Text.get(R.string.sess_field_legacy_admin);
            case "m4:1": return "Store & Forward";
            case "m6:1": return Text.get(R.string.energy_device_telemetry);
            case "m6:2": return Text.get(R.string.sess_field_env_telemetry);
            case "m6:3": return Text.get(R.string.alert_env_sensors);
            case "m10:1": return Text.get(R.string.alert_neighbor_info);
            case "m10:2": return Text.get(R.string.sess_field_neighbor_interval);
            default: return module ? Text.get(R.string.sess_field_module, section, field) : Text.get(R.string.sess_field_section, section, field);
        }
    }

    /** get_ringtone_request: the answer (get_ringtone_response) fills {@link #ringtone}. */
    void requestRingtone() {
        if (!ready || network != Wire.Network.MESHTASTIC) return;
        send(self, 0, ADMIN, new Wire.Proto().value(14, 1).encode(), true, (ok, t, d) -> { });
    }

    /** set_ringtone_message: the RTTTL melody of the buzzer (at most 230 characters); the radio does not restart. */
    void setRingtone(String rtttl, Consumer<Boolean> result) {
        byte[] text = Wire.utf(rtttl);
        if (!ready || network != Wire.Network.MESHTASTIC || text.length == 0 || text.length > 230) { result.accept(false); return; }
        withMtOwner((owner, passkey) -> new Wire.Proto().blob(37, text).blob(101, passkey).encode(), ok -> {
            if (ok) { ringtone = rtttl; sink.changed(this); }
            result.accept(ok);
        });
    }

    void rename(String name, Consumer<Boolean> result) {
        byte[] text = Wire.utf(name);
        if (!ready || text.length == 0 || text.length > (network == Wire.Network.MESHTASTIC ? 24 : 31)) {
            result.accept(false); return;
        }
        Consumer<Boolean> renamed = ok -> {
            if (ok) {
                deviceName = name;
                sink.node(this, self, name, Double.NaN, Double.NaN, System.currentTimeMillis(), 0);
                sink.changed(this);
            }
            result.accept(ok);
        };
        if (network == Wire.Network.MESHCORE) {
            enqueue(Wire.join(new byte[]{8}, text), 0, (ok, token, delay) -> renamed.accept(ok));
        } else {
            withMtOwner((owner, passkey) -> {
                // set_owner updates fields that are present; changing the long name preserves the short name.
                byte[] user = new Wire.Proto().blob(2, text).encode();
                return new Wire.Proto().blob(32, user).blob(101, passkey).encode();
            }, renamed);
        }
    }

    void addContact(String id, String name, byte[] key, Consumer<Boolean> result) { addContact(id, name, key, 1, result); }

    /** {@code type}: MeshCore advert type kept with the contact (1 chat, 2 repeater, 3 room, 4 sensor). */
    void addContact(String id, String name, byte[] key, int type, Consumer<Boolean> result) {
        if (!ready || key.length != 32 || self.equals(id)) { result.accept(false); return; }
        if (network == Wire.Network.MESHCORE) {
            byte[] packet = new byte[148];
            packet[0] = 9;
            System.arraycopy(key, 0, packet, 1, 32);
            packet[33] = (byte) (type >= 1 && type <= 4 ? type : 1);
            packet[35] = (byte) 0xff;
            byte[] alias = Wire.utf(name);
            System.arraycopy(alias, 0, packet, 100, Math.min(alias.length, 31));
            enqueue(packet, 0, (ok, token, delay) -> {
                if (ok) radioContacts.add(id);
                result.accept(ok);
            });
        } else {
            int number = (int) Long.parseLong(id, 16);
            byte[] user = new Wire.Proto().blob(1, Wire.utf("!" + id)).blob(2, Wire.utf(name)).blob(8, key).encode();
            byte[] contact = new Wire.Proto().value(1, number).blob(2, user).encode();
            withMtOwner((owner, passkey) -> new Wire.Proto().blob(66, contact).blob(101, passkey).encode(), ok -> {
                if (ok) radioContacts.add(id);
                result.accept(ok);
            });
        }
    }

    /**
     * Removes a contact from the radio: CMD_REMOVE_CONTACT (MeshCore; "not found" counts as removed) or the admin
     * remove_by_nodenum (Meshtastic). The radio keeps it again if it hears it later (Meshtastic, MeshCore auto add).
     */
    void removeContact(String id, byte[] key, Consumer<Boolean> result) {
        if (!ready || self.equals(id)) { result.accept(false); return; }
        if (network == Wire.Network.MESHCORE) {
            if (key == null || key.length != 32) { result.accept(false); return; }
            enqueue(Wire.join(new byte[]{15}, key), 0, (ok, token, delay) -> {
                boolean gone = ok || lastError == 2;
                if (gone) radioContacts.remove(id);
                result.accept(gone);
            });
        } else {
            int number = (int) Long.parseLong(id, 16);
            withMtOwner((owner, passkey) -> new Wire.Proto().value(38, number).blob(101, passkey).encode(), ok -> {
                if (ok) { radioContacts.remove(id); mtFavorites.remove(id); }
                result.accept(ok);
            });
        }
    }

    /**
     * MeshCore CMD_RESET_PATH: forgets the direct route the radio learned to a contact, so the next message floods
     * (and finds a new route) instead of following a route whose repeater may be gone.
     */
    void resetPath(byte[] key, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE || key == null || key.length != 32) { result.accept(false); return; }
        enqueue(Wire.join(new byte[]{13}, key), 0, (ok, token, delay) -> {
            if (ok) { mcPaths.remove(Wire.hex(key, 0, 6)); mcPathLengths.remove(Wire.hex(key, 0, 6)); }
            result.accept(ok);
        });
    }

    /** Meshtastic: set_favorite_node / remove_favorite_node. */
    void setFavorite(String id, boolean favorite, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHTASTIC || self.equals(id)) { result.accept(false); return; }
        int number = (int) Long.parseLong(id, 16);
        withMtOwner((owner, passkey) -> new Wire.Proto().value(favorite ? 39 : 40, number).blob(101, passkey).encode(), ok -> {
            if (ok) { if (favorite) mtFavorites.add(id); else mtFavorites.remove(id); }
            result.accept(ok);
        });
    }

    /**
     * Contact slots of the radio and whether the number is an estimate: MeshCore reports it; Meshtastic does not, so
     * it comes from the board (nRF52 firmware keeps 80 nodes, the others about 100). Never below what the radio keeps.
     */
    int contactSlots() {
        if (network == Wire.Network.MESHCORE) return contactCapacity;
        String board = model.toLowerCase(java.util.Locale.ROOT);
        boolean nrf = false;
        for (String mark : new String[]{"rak4631", "t-echo", "t1000", "nrf52", "wismesh", "xiao", "promicro", "pro-micro", "nano g2", "canary", "muzi", "4631"}) {
            if (board.contains(mark)) { nrf = true; break; }
        }
        return Math.max(nrf ? 80 : 100, radioContacts.size() + 1);
    }

    boolean slotsEstimated() { return network == Wire.Network.MESHTASTIC; }

    /** Meshtastic: the node database just read (want_config or the nodes-only reload) replaces the list. */
    private void mtContactsDone() {
        if (contactListing.isEmpty() && contactsComplete) return;
        radioContacts.clear();
        radioContacts.addAll(contactListing);
        mtFavorites.clear();
        mtFavorites.addAll(favoriteListing);
        contactListing.clear();
        favoriteListing.clear();
        contactsComplete = true;
        sink.contactsRead(this);
    }

    // ---- Radio settings ----------------------------------------------------------------------------------

    double mcBandwidth() { return meshCoreBandwidth; }
    int mcSpreading() { return meshCoreSpreading; }
    int mcCoding() { return meshCoreCoding; }

    /** Meshtastic Config section (6 = LoRa…), or an empty message before the radio sent it. */
    Wire.Proto mtSection(int section) {
        try { return Wire.Proto.parse(mtConfig.getOrDefault(section, new byte[0])); }
        catch (IOException malformed) { return new Wire.Proto(); }
    }

    /** The radio already sent this Meshtastic Config section (a zero region reads the same as one not sent yet). */
    boolean mtHas(int section) { return mtConfig.containsKey(section); }

    Wire.Proto mtModule(int section) {
        try { return Wire.Proto.parse(mtModules.getOrDefault(section, new byte[0])); }
        catch (IOException malformed) { return new Wire.Proto(); }
    }

    /**
     * Changes fields of one Meshtastic Config section (AdminMessage.set_config). The rest of the section is sent
     * back as the radio reported it. Changes to LoRa, device or position make the firmware restart.
     */
    void setMeshtasticConfig(int section, Wire.Proto changes, int[] fields, Consumer<Boolean> result) {
        setMeshtastic(34, section, mtConfig, changes, fields, true, result);
    }

    /** Without the check after saving: for the app's own background adjustments (adaptive power). */
    void setMeshtasticConfigQuietly(int section, Wire.Proto changes, int[] fields, Consumer<Boolean> result) {
        setMeshtastic(34, section, mtConfig, changes, fields, false, result);
    }

    void setMeshtasticModule(int section, Wire.Proto changes, int[] fields, Consumer<Boolean> result) {
        setMeshtastic(35, section, mtModules, changes, fields, true, result);
    }

    private void setMeshtastic(int admin, int section, Map<Integer, byte[]> known, Wire.Proto changes, int[] fields,
                               boolean check, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHTASTIC) { result.accept(false); return; }
        byte[] updated;
        try { updated = Wire.Proto.replace(known.getOrDefault(section, new byte[0]), changes, fields); }
        catch (IOException malformed) { result.accept(false); return; }
        byte[] wrapper = new Wire.Proto().blob(section, updated).encode();
        ConfigWrite write = new ConfigWrite(admin == 35, section, changes.encode(), fields.clone());
        java.util.List<ConfigWrite> transaction = transactionWrites;
        withMtOwner((owner, passkey) -> new Wire.Proto().blob(admin, wrapper).blob(101, passkey).encode(), ok -> {
            if (ok) known.put(section, updated);
            if (ok && admin == 34 && section == 6) {
                try { configureMeshtasticPacing(Wire.Proto.parse(updated)); } catch (IOException ignored) { }
            }
            // Sent but unanswered may still have been applied: keep it for the check either way.
            if (check && (ok || adminUnanswered)) {
                if (transaction != null) transaction.add(write);
                else sink.configWritten(this, java.util.Collections.singletonList(write), ok);
            }
            result.accept(ok);
        });
    }

    /** Writes a channel slot. An empty name and key with role 0 disables the slot. */
    void setChannel(int index, String name, byte[] key, boolean enabled, Consumer<Boolean> result) {
        if (!ready) { result.accept(false); return; }
        byte[] title = Wire.utf(name);
        if (network == Wire.Network.MESHCORE) {
            if (title.length > 31 || key.length != 16) { result.accept(false); return; }
            byte[] frame = new byte[50];
            frame[0] = 32;
            frame[1] = (byte) index;
            if (enabled) {
                System.arraycopy(title, 0, frame, 2, title.length);
                System.arraycopy(key, 0, frame, 34, 16);
            }
            enqueue(frame, 0, (ok, token, delay) -> {
                if (ok) {
                    if (enabled) { channels.put(index, name); mcSecrets.put(index, key); }
                    else { channels.remove(index); mcSecrets.remove(index); }
                    sink.changed(this);
                }
                result.accept(ok);
            });
            return;
        }
        if (title.length > 11 || !(key.length == 0 || key.length == 1 || key.length == 16 || key.length == 32)) { result.accept(false); return; }
        byte[] previous = mtChannels.get(index);
        byte[] settings;
        try {
            byte[] old = previous == null ? new byte[0] : Wire.Proto.parse(previous).bytes(2);
            settings = Wire.Proto.replace(old, new Wire.Proto().blob(2, key).blob(3, title), 2, 3);
        } catch (IOException malformed) { result.accept(false); return; }
        int role = !enabled ? 0 : index == 0 ? 1 : 2;
        byte[] channel = new Wire.Proto().value(1, index).blob(2, settings).value(3, role).encode();
        withMtOwner((owner, passkey) -> new Wire.Proto().blob(33, channel).blob(101, passkey).encode(), ok -> {
            if (ok) {
                mtChannels.put(index, channel);
                if (enabled) channels.put(index, name); else channels.remove(index);
                sink.changed(this);
            }
            result.accept(ok);
        });
    }

    /** Long and short name; MeshCore has only the advert name. */
    void rename(String name, String shortTitle, Consumer<Boolean> result) {
        if (network == Wire.Network.MESHCORE || shortTitle == null || shortTitle.isEmpty() || shortTitle.equals(shortName)) {
            rename(name, result);
            return;
        }
        byte[] text = Wire.utf(name), small = Wire.utf(shortTitle);
        if (!ready || text.length == 0 || text.length > 24 || small.length > 4) { result.accept(false); return; }
        withMtOwner((owner, passkey) -> new Wire.Proto().blob(32, new Wire.Proto().blob(2, text).blob(3, small).encode())
                .blob(101, passkey).encode(), ok -> {
            if (ok) {
                deviceName = name;
                shortName = shortTitle;
                sink.node(this, self, name, Double.NaN, Double.NaN, System.currentTimeMillis(), 0);
                sink.changed(this);
            }
            result.accept(ok);
        });
    }

    /** MeshCore radio parameters: frequency and bandwidth in kHz, spreading factor, coding rate and power. */
    void setMeshCoreRadio(int frequencyKhz, int bandwidthHz, int spreading, int coding, int power, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE) { result.accept(false); return; }
        byte[] radio = Wire.join(Wire.join(new byte[]{11}, Wire.le(frequencyKhz)), Wire.join(Wire.le(bandwidthHz), new byte[]{(byte) spreading, (byte) coding}));
        enqueue(radio, 0, (ok, token, delay) -> {
            if (!ok) { result.accept(false); return; }
            mcFrequency = frequencyKhz;
            meshCoreBandwidth = bandwidthHz / 1000d;
            meshCoreSpreading = spreading;
            meshCoreCoding = coding;
            if (power == mcTxPower) { result.accept(true); return; }
            enqueue(new byte[]{12, (byte) power}, 0, (powered, t, d) -> {
                if (powered) mcTxPower = power;
                result.accept(powered);
            });
        });
    }

    /** MeshCore transmit power alone (SET_RADIO_TX_POWER); applies without restarting the radio. */
    void setMeshCoreTxPower(int power, Consumer<Boolean> result) {
        // Same range the firmware checks (CMD_SET_RADIO_TX_POWER): -9 dBm up to the board maximum.
        if (!ready || network != Wire.Network.MESHCORE || power < MC_POWER_MIN || mcMaxTxPower > 0 && power > mcMaxTxPower) {
            result.accept(false); return;
        }
        enqueue(new byte[]{12, (byte) power}, 0, (ok, token, delay) -> {
            if (ok) mcTxPower = power;
            result.accept(ok);
        });
    }
    /** MeshCore preferences kept by the companion firmware (SET_OTHER_PARAMS). */
    /** MeshCore firmware limits checked by CMD_SET_RADIO_PARAMS: frequency in MHz, bandwidth in kHz. */
    static final double MC_FREQ_MIN = 150, MC_FREQ_MAX = 2500, MC_BW_MIN = 7, MC_BW_MAX = 500;

    void setMeshCoreOptions(int manualAdd, int telemetry, int locationPolicy, Consumer<Boolean> result) {
        setMeshCoreOptions(manualAdd, telemetry, locationPolicy, mcMultiAcks, result);
    }

    void setMeshCoreOptions(int manualAdd, int telemetry, int locationPolicy, int multiAcks, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE) { result.accept(false); return; }
        enqueue(new byte[]{38, (byte) manualAdd, (byte) telemetry, (byte) locationPolicy, (byte) multiAcks}, 0, (ok, token, delay) -> {
            if (ok) { mcManualAdd = manualAdd; mcTelemetry = telemetry; mcLocationPolicy = locationPolicy; mcMultiAcks = multiAcks; }
            result.accept(ok);
        });
    }

    /** True when the firmware reports its path hash mode and so takes CMD_SET_PATH_HASH_MODE. */
    boolean mcPathHashKnown() { return network == Wire.Network.MESHCORE && mcPathHashMode >= 0; }

    /** CMD_SET_PATH_HASH_MODE (61): [61, 0, mode], mode 0 to 2 (hash of 1 to 3 bytes); the firmware saves it. */
    void setMeshCorePathHash(int mode, Consumer<Boolean> result) {
        if (!ready || !mcPathHashKnown() || mode < 0 || mode > 2) { result.accept(false); return; }
        if (mode == mcPathHashMode) { result.accept(true); return; }
        enqueue(new byte[]{61, 0, (byte) mode}, 0, (ok, token, delay) -> {
            if (ok) mcPathHashMode = mode;
            result.accept(ok);
        });
    }

    /** CMD_SET_DEVICE_PIN: 0 or six digits (100000 to 999999), the only values the firmware accepts. */
    void setMeshCorePin(long pin, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE || !(pin == 0 || pin >= 100000 && pin <= 999999)) { result.accept(false); return; }
        enqueue(Wire.join(new byte[]{37}, Wire.le((int) pin)), 0, (ok, token, delay) -> {
            if (ok) mcBlePin = pin;
            result.accept(ok);
        });
    }

    /** CMD_SET_TUNING_PARAMS: rx_delay_base (0 to 20) and airtime_factor (0 to 9), both x1000, the ranges the firmware keeps. */
    void setMeshCoreTuning(int rxDelay, int airtime, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE || rxDelay < 0 || rxDelay > 20000 || airtime < 0 || airtime > 9000) { result.accept(false); return; }
        enqueue(Wire.join(new byte[]{21}, Wire.join(Wire.le(rxDelay), Wire.le(airtime))), 0, (ok, token, delay) -> {
            if (ok) { mcRxDelay = rxDelay; mcAirtime = airtime; }
            result.accept(ok);
        });
    }

    /** CMD_SET_AUTOADD_CONFIG: type bits (1 overwrite oldest, 2 chat, 4 repeater, 8 room, 16 sensor) and max hops (up to 64). */
    void setMeshCoreAutoAdd(int config, int hops, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE || hops < 0 || hops > 64) { result.accept(false); return; }
        enqueue(new byte[]{58, (byte) (config & 0x1f), (byte) hops}, 0, (ok, token, delay) -> {
            if (ok) { mcAutoAdd = config & 0x1f; mcAutoAddHops = hops; }
            result.accept(ok);
        });
    }

    /** CMD_FACTORY_RESET: the firmware formats its storage (contacts, channels, settings and identity) and restarts. */
    void factoryResetMeshCore(Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE) { result.accept(false); return; }
        enqueue(Wire.join(new byte[]{51}, Wire.utf("reset")), 0, (ok, token, delay) -> result.accept(ok));
    }

    /** MeshCore firmware variables such as "gps" on boards with a GPS module. */
    void setMeshCoreVariable(String name, String value, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE) { result.accept(false); return; }
        enqueue(Wire.join(new byte[]{41}, Wire.utf(name + ":" + value)), 0, (ok, token, delay) -> result.accept(ok));
    }

    /**
     * Shares a position taken from the phone. Meshtastic broadcasts a Position packet on the primary channel;
     * MeshCore stores the coordinates in the advert and sends one flood advert.
     */
    void sendPosition(double latitude, double longitude, int altitude, Consumer<Boolean> result) {
        if (!ready) { takeKind(); result.accept(false); return; }
        int lat = (int) Math.round(latitude * 1e7), lon = (int) Math.round(longitude * 1e7);
        if (network == Wire.Network.MESHCORE) {
            AirtimeBudget.Kind kind = takeKind();
            int mcLatI = (int) Math.round(latitude * 1e6), mcLonI = (int) Math.round(longitude * 1e6);
            enqueue(Wire.join(new byte[]{14}, Wire.join(Wire.le(mcLatI), Wire.le(mcLonI))), 0, (ok, token, delay) -> {
                if (!ok) { result.accept(false); return; }
                mcLat = latitude;
                mcLon = longitude;
                spent(kind, MC_ADVERT_BYTES);
                enqueue(new byte[]{7, 1}, 0, (sent, t, d) -> result.accept(sent));
            });
            return;
        }
        Wire.Proto position = new Wire.Proto().fixed(1, lat).fixed(2, lon);
        if (altitude != Integer.MIN_VALUE) position.value(3, altitude);
        // LOC_EXTERNAL: the coordinates came from a device attached to the node.
        position.fixed(4, (int) (System.currentTimeMillis() / 1000)).value(5, 3);
        send(BROADCAST, 0, POSITION, position.encode(), false, (ok, token, delay) -> result.accept(ok));
    }

    /** Meshtastic admin action with a single integer value: reboot (97), shutdown (98), node DB reset (100). */
    void meshtasticAction(int field, int value, Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHTASTIC) { result.accept(false); return; }
        withMtOwner((owner, passkey) -> new Wire.Proto().value(field, value).blob(101, passkey).encode(), result);
    }

    /**
     * Several Meshtastic changes inside begin/commit_edit_settings, so the firmware saves them together and
     * restarts once at the end instead of after the first change.
     */
    void meshtasticTransaction(java.util.List<Consumer<Consumer<Boolean>>> changes, Consumer<Boolean> result) {
        java.util.List<ConfigWrite> writes = new java.util.ArrayList<>();
        boolean[] commitUnanswered = {false};
        java.util.List<Consumer<Consumer<Boolean>>> steps = new java.util.ArrayList<>();
        steps.add(done -> meshtasticAction(64, 1, done));
        steps.addAll(changes);
        // commit_edit_settings saves and often restarts the radio before its acknowledgement reaches the app:
        // no answer there means "saved, probably restarting", checked after it reconnects.
        steps.add(done -> meshtasticAction(65, 1, ok -> {
            commitUnanswered[0] = !ok && adminUnanswered;
            done.accept(ok || commitUnanswered[0]);
        }));
        transactionWrites = writes;
        runSteps(steps, 0, ok -> {
            if (transactionWrites == writes) transactionWrites = null;
            if (!writes.isEmpty()) sink.configWritten(this, writes, ok && !commitUnanswered[0]);
            result.accept(ok);
        });
    }

    private void runSteps(java.util.List<Consumer<Consumer<Boolean>>> steps, int index, Consumer<Boolean> result) {
        if (index == steps.size()) { result.accept(true); return; }
        steps.get(index).accept(ok -> {
            if (ok) { runSteps(steps, index + 1, result); return; }
            // A step left unanswered (the radio restarted midway, as seen on a WisMesh Tag with the alerts module)
            // may have been applied: the close below must not erase that, or the screen reports a false refusal.
            boolean lost = adminUnanswered;
            // Close an open edit so the radio does not keep waiting for a commit.
            if (index > 0 && index < steps.size() - 1) meshtasticAction(65, 1, ignored -> { if (lost) adminUnanswered = true; });
            if (lost) adminUnanswered = true;
            result.accept(false);
        });
    }

    /** MeshCore CMD_RUN_CLI_COMMAND (66) exists from firmware version code 14 (v1.19). */
    boolean meshCoreCli() { return network == Wire.Network.MESHCORE && version >= 14; }

    static final int POWER_OFF_SILENT = 0, POWER_OFF_IGNORED = 1, POWER_OFF_REFUSED = 2;

    /**
     * MeshCore "poweroff" through CMD_RUN_CLI_COMMAND: board.powerOff() puts the chip in System OFF (nRF52) or
     * deep sleep (ESP32) and never answers. A CLI reply (RESP_CODE_CLI_REPLY 29) means the board has no power-off
     * and kept running; an error means the firmware refused the command.
     */
    void powerOffMeshCore(Consumer<Integer> result) {
        if (!ready || !meshCoreCli()) { result.accept(POWER_OFF_REFUSED); return; }
        enqueue(Wire.join(new byte[]{66}, Wire.utf("poweroff")), 29, (ok, token, delay) ->
                result.accept(ok ? POWER_OFF_IGNORED : lastError > 0 ? POWER_OFF_REFUSED : POWER_OFF_SILENT));
    }

    /** Text of the last RESP_CODE_CLI_REPLY (29). */
    private volatile String cliReply;
    /** The radio's buzzer as the CLI reported it: null = not asked yet or no buzzer on this board. */
    volatile Boolean mcBuzzer;
    volatile boolean mcBuzzerRead;
    /** The last CLI command and its reply, for the log. */
    volatile String lastCli;

    /** Runs a MeshCore CLI command (CMD_RUN_CLI_COMMAND 66); the reply text, or null when refused or unanswered. */
    void meshCoreCommand(String command, Consumer<String> reply) {
        if (!ready || !meshCoreCli()) { reply.accept(null); return; }
        cliReply = null;
        enqueue(Wire.join(new byte[]{66}, Wire.utf(command)), 29, (ok, token, delay) -> {
            String text = ok ? (cliReply == null ? "" : cliReply) : null;
            lastCli = command + " → " + (text == null ? "sem resposta (erro " + lastError + ")" : "\"" + text + "\""); // chave interna
            reply.accept(text);
        });
    }

    /**
     * Reads the buzzer through the CLI ("get buzzer" → "on"/"off"). Only boards built with a buzzer pin know the
     * command; on the others (a Heltec V4, for one) the reply is an error or unknown command and the result is null.
     */
    void meshCoreBuzzer(Consumer<Boolean> result) {
        meshCoreCommand("get buzzer", text -> {
            Boolean state = buzzerState(text);
            mcBuzzer = state;
            mcBuzzerRead = text != null;
            result.accept(state);
        });
    }

    /** "set buzzer on|off": true when the radio answered without an error. */
    void setMeshCoreBuzzer(boolean on, Consumer<Boolean> result) {
        meshCoreCommand("set buzzer " + (on ? "on" : "off"), text -> {
            boolean ok = text != null && !text.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(err|unknown|invalid).*");
            if (ok) mcBuzzer = on;
            result.accept(ok);
        });
    }

    static Boolean buzzerState(String reply) {
        if (reply == null) return null;
        String text = reply.toLowerCase(java.util.Locale.ROOT);
        if (text.matches("(?s).*(err|unknown|invalid).*")) return null;
        if (text.matches("(?s).*\\boff\\b.*")) return false;
        if (text.matches("(?s).*\\bon\\b.*")) return true;
        return null;
    }

    void rebootMeshCore(Consumer<Boolean> result) {
        if (!ready || network != Wire.Network.MESHCORE) { result.accept(false); return; }
        enqueue(Wire.join(new byte[]{19}, Wire.utf("reboot")), 0, (ok, token, delay) -> result.accept(ok));
    }

    /**
     * The LoRa parameters of this radio, which every node it hears shares: frequency (MHz), preset, spreading
     * factor, bandwidth (kHz), coding rate ("4/x"), transmit power (dBm) and hop limit. Null where unknown.
     */
    static final class LoRa {
        Double frequency; String preset; Integer spreading; Double bandwidth; Integer coding; Integer power, hopLimit;
    }

    LoRa lora() {
        LoRa info = new LoRa();
        if (network == Wire.Network.MESHCORE) {
            if (mcFrequency > 0) {
                info.frequency = mcFrequency / 1000d;
                info.bandwidth = meshCoreBandwidth;
                info.spreading = meshCoreSpreading;
                info.coding = meshCoreCoding;
            }
            if (mcTxPower != MC_POWER_UNKNOWN) info.power = mcTxPower;
            info.hopLimit = null;
            return info;
        }
        byte[] raw = mtConfig.get(6);
        if (raw == null) return info;
        Wire.Proto config;
        try { config = Wire.Proto.parse(raw); } catch (IOException bad) { return info; }
        boolean preset = config.number(1) != 0;
        LoraPlans.Region region = LoraPlans.region(config.number(7));
        LoraPlans.Preset modem = LoraPlans.preset(config.number(2));
        if (preset) {
            info.preset = modem.name;
            info.bandwidth = modem.bandwidth(region.wideLora);
            info.spreading = modem.sf;
            // coding_rate can only raise the preset's rate.
            info.coding = config.number(5) > modem.cr && config.number(5) <= 8 ? config.number(5) : modem.cr;
        } else {
            info.preset = Text.get(R.string.sess_preset_custom);
            int bw = config.number(3);
            if (bw > 0) info.bandwidth = LoraPlans.manualBandwidth(bw);
            if (config.number(4) > 0) info.spreading = config.number(4);
            if (config.number(5) > 0) info.coding = config.number(5);
        }
        if (config.has(10) && config.number(10) > 0) info.power = config.number(10);
        info.hopLimit = config.has(8) && config.number(8) > 0 ? config.number(8) : 3;
        float override = config.has(14) ? Float.intBitsToFloat(config.number(14)) : 0f;
        float offset = config.has(6) ? Float.intBitsToFloat(config.number(6)) : 0f;
        if (!Float.isFinite(offset)) offset = 0f;
        if (Float.isFinite(override) && override > 0) info.frequency = (double) override + offset;
        else if (info.bandwidth != null && LoraPlans.hasBand(region.value) && region.value != 0) {
            int slot = LoraPlans.slot(region, info.bandwidth, config.number(11), channels.getOrDefault(0, ""), preset ? modem.name : "Custom");
            info.frequency = LoraPlans.slotFrequency(region, info.bandwidth, slot - 1) + offset;
        }
        return info;
    }
    private void configureMeshtasticPacing(Wire.Proto config) {
        modemPreset = config.number(1) == 0 ? -1 : config.number(2);
        if (config.number(1) == 0) { mtPacing = 2400; mtFrameLimit = 64; return; }
        int preset = config.number(2);
        int[] rates = {900, 1800, 3000, 700, 500, 400, 250, 1200, 150, 900, 1000, 1800, 900, 1600, 3000, 5000, 300};
        mtPacing = preset >= 0 && preset < rates.length ? rates[preset] : 1600;
        if (preset == 2) mtFrameLimit = 64;
        else if (preset >= 5 && preset <= 6 || preset == 8) mtFrameLimit = 231;
        else if (preset == 3 || preset == 4) mtFrameLimit = 176;
        else mtFrameLimit = 112;
    }

    private void mtNode(String id, String name, Wire.Proto position, long heard) {
        double lat = position.has(1) && position.has(2) ? position.number(1) / 1e7 : Double.NaN;
        double lon = position.has(1) && position.has(2) ? position.number(2) / 1e7 : Double.NaN;
        long time = position.has(4) ? Integer.toUnsignedLong(position.number(4)) * 1000 : heard;
        if (id.equals(self) && !name.isEmpty()) deviceName = name;
        sink.node(this, id, name, lat, lon, heard, time);
        if (!Double.isNaN(lat)) {
            // Position quality: altitude, satellites in view and how coarse the shared position is
            // (precision_bits: 32 = exact, fewer bits round it to a cell of about 23.3 km / 2^(bits-10)).
            java.util.Map<String, String> extra = new java.util.HashMap<>();
            if (position.has(3) && Math.abs(position.number(3)) < 20000) extra.put("alt", Integer.toString(position.number(3)));
            if (position.has(19) && position.number(19) > 0) extra.put("sats", Integer.toString(position.number(19)));
            int bits = position.number(23);
            if (bits >= 32) extra.put("precision", "0");
            else if (bits >= 10) extra.put("precision", Long.toString(Math.round(23_300d / Math.pow(2, bits - 10))));
            else if (position.has(14) && position.number(14) > 0) extra.put("precision", Long.toString(Math.max(1, position.number(14) / 1000)));
            if (!extra.isEmpty()) sink.extra(this, id, extra);
        }
    }

    private void meshCore(byte[] bytes) throws IOException {
        if (bytes.length == 0) return;
        int code = Wire.u(bytes[0]);
        resetPacket();
        switch (code) {
            case 13:
                if (bytes.length >= 4) {
                    version = Wire.u(bytes[1]);
                    maxChannels = Wire.u(bytes[3]);
                    // max_contacts / 2 since protocol version 3.
                    if (version >= 3) contactCapacity = Wire.u(bytes[2]) * 2;
                    if (bytes.length >= 8) mcBlePin = Integer.toUnsignedLong(Wire.i32(bytes, 4));
                    if (bytes.length >= 80) {
                        firmware = Wire.stringAt(bytes, 60, 80);
                        model = Wire.stringAt(bytes, 20, 60);
                    }
                    // [80] client repeat (v9+), [81] path hash mode (v10+).
                    mcPathHashMode = version >= 10 && bytes.length >= 82 && Wire.u(bytes[81]) < 3 ? Wire.u(bytes[81]) : -1;
                }
                break;
            case 5:
                if (bytes.length >= 36) {
                    self = Wire.hex(bytes, 4, 6);
                    publicKey = Arrays.copyOfRange(bytes, 4, 36);
                    // tx_power_dbm is a signed byte in SELF_INFO (values down to -9 dBm).
                    mcTxPower = bytes[2];
                    mcMaxTxPower = Wire.u(bytes[3]);
                    if (bytes.length >= 58) {
                        int lat = Wire.i32(bytes, 36), lon = Wire.i32(bytes, 40);
                        mcLat = lat == 0 && lon == 0 ? Double.NaN : lat / 1e6;
                        mcLon = lat == 0 && lon == 0 ? Double.NaN : lon / 1e6;
                        mcMultiAcks = Wire.u(bytes[44]);
                        mcLocationPolicy = Wire.u(bytes[45]);
                        mcTelemetry = Wire.u(bytes[46]);
                        mcManualAdd = Wire.u(bytes[47]);
                        mcFrequency = Wire.i32(bytes, 48);
                        deviceName = Wire.stringAt(bytes, 58, bytes.length);
                        meshCoreBandwidth = Integer.toUnsignedLong(Wire.i32(bytes, 52)) / 1000d;
                        meshCoreSpreading = Wire.u(bytes[56]);
                        meshCoreCoding = Wire.u(bytes[57]);
                        mcNode(self, deviceName, Wire.i32(bytes, 36), Wire.i32(bytes, 40), System.currentTimeMillis());
                    }
                    sink.identity(this, self, publicKey, model);
                    int seconds = (int) (System.currentTimeMillis() / 1000);
                    enqueue(Wire.join(new byte[]{6}, Wire.le(seconds)), 0, null);
                    enqueue(new byte[]{4}, 4, null);
                    int channelTotal = Math.min(maxChannels == 0 ? 1 : maxChannels, 40);
                    channelsRead = false;
                    channelReads = 0;
                    for (int i = 0; i < channelTotal; i++) {
                        // Answered or not, each read completes: after the last one the channel list is known.
                        enqueue(new byte[]{31, (byte) i}, 18, (ok, token, delay) -> { if (++channelReads >= channelTotal) channelsRead = true; });
                    }
                    enqueue(new byte[]{40}, 21, null);
                    // Older firmware answers ERR to these: the options they feed stay hidden.
                    enqueue(new byte[]{43}, 23, null);
                    enqueue(new byte[]{59}, 25, null);
                    online();
                }
                break;
            case 21:
                // RESP_CODE_CUSTOM_VARS: "name:value,name:value", such as "gps:1" on boards with a GPS module.
                mcVars.clear();
                for (String pair : Wire.stringAt(bytes, 1, bytes.length).split(",")) {
                    int colon = pair.indexOf(':');
                    if (colon > 0) mcVars.put(pair.substring(0, colon).trim(), pair.substring(colon + 1).trim());
                }
                mcVarsRead = true;
                break;
            case 23:
                // RESP_CODE_TUNING_PARAMS: rx_delay_base and airtime_factor, both x1000.
                if (bytes.length >= 9) { mcRxDelay = Wire.i32(bytes, 1); mcAirtime = Wire.i32(bytes, 5); }
                break;
            case 25:
                // RESP_CODE_AUTOADD_CONFIG: type bits and max hops.
                if (bytes.length >= 2) mcAutoAdd = Wire.u(bytes[1]);
                if (bytes.length >= 3) mcAutoAddHops = Wire.u(bytes[2]);
                break;
            case 14:
                if (readingPrivateKey && pending != null && pending.expected == 14 && bytes.length == 65) {
                    mcPrivateKeyReply = Arrays.copyOfRange(bytes, 1, 65);
                }
                break;
            case 12:
                if (bytes.length >= 3) {
                    int mv = Wire.u(bytes[1]) | Wire.u(bytes[2]) << 8;
                    if (mv > 0) {
                        voltage = mv / 1000d;
                        voltages.add(voltage, System.currentTimeMillis());
                        sink.metrics(this, self, null, null, null, voltage, 0);
                    }
                }
                break;
            case 18:
                if (bytes.length >= 34) {
                    String name = Wire.stringAt(bytes, 2, 34);
                    if (!name.isEmpty()) channels.put(Wire.u(bytes[1]), name);
                    else channels.remove(Wire.u(bytes[1]));
                    if (bytes.length >= 50) mcSecrets.put(Wire.u(bytes[1]), Arrays.copyOfRange(bytes, 34, 50));
                }
                break;
            case 2:
                // RESP_CODE_CONTACTS_START: a full list follows.
                contactListing.clear();
                break;
            case 0x80:
                // PUSH_CODE_ADVERT: an advert of a contact the radio keeps (also one it just added by itself).
                if (bytes.length >= 33 && ready) {
                    String known = Wire.hex(bytes, 1, 6);
                    if (contactsComplete && radioContacts.add(known)) sink.contactOnRadio(this, known, true);
                }
                return;
            case 0x8f:
                // PUSH_CODE_CONTACT_DELETED: the firmware dropped a contact to make room (overwrite oldest).
                if (bytes.length >= 33 && ready) {
                    String dropped = Wire.hex(bytes, 1, 6);
                    if (radioContacts.remove(dropped)) sink.contactOnRadio(this, dropped, false);
                }
                return;
            case 3:
            case 0x8a:
                // 0x8a (new advert, manual add mode) is not kept by the radio until added.
                if (code == 3 && bytes.length >= 33) contactListing.add(Wire.hex(bytes, 1, 6));
                if (bytes.length >= 120) {
                    int name = bytes.length - 48;
                    long heard = Integer.toUnsignedLong(Wire.i32(bytes, name + 32)) * 1000;
                    mcNode(Wire.hex(bytes, 1, 6), Wire.stringAt(bytes, name, name + 32),
                            Wire.i32(bytes, name + 36), Wire.i32(bytes, name + 40), heard);
                    String contact = Wire.hex(bytes, 1, 6);
                    sink.identity(this, contact, Arrays.copyOfRange(bytes, 1, 33), "");
                    sink.contactType(this, contact, Wire.u(bytes[33]));
                    // [33] type, [35] out_path_len (0xff = unknown, flood), [36..] out_path
                    int pathLength = Wire.u(bytes[35]);
                    String path = mcPathTokens(bytes, 35);
                    if (path.isEmpty()) mcPaths.remove(contact); else mcPaths.put(contact, path);
                    if (pathLength == 0xff) mcPathLengths.remove(contact); else mcPathLengths.put(contact, pathLength & 0x3f);
                    sink.topology(this, contact, mcKind(Wire.u(bytes[33])), pathLength == 0xff ? null : pathLength & 0x3f);
                }
                if (code == 3 && pending != null && pending.expected == 4) {
                    handler.removeCallbacks(commandTimeout);
                    handler.postDelayed(commandTimeout, 12000);
                }
                break;
            case 6:
                if (pending != null && pending.expected == 6 && bytes.length >= 10) {
                    complete(true, Wire.i32(bytes, 2), Integer.toUnsignedLong(Wire.i32(bytes, 6)));
                }
                return;
            case 0x82:
                if (bytes.length >= 5) {
                    // The ACK packet logged just before: its signal and path describe the delivery (else unknown, never stale).
                    boolean heard = SystemClock.elapsedRealtime() - mcAckTime <= 4000;
                    packetHops = heard ? mcAckHops : -1;
                    packetRssi = heard ? mcAckRssi : null;
                    packetSnr = heard ? mcAckSnr : null;
                    packetRoute = heard ? mcAckRoute : "";
                    mcAckTime = 0;
                    sink.ack(this, Wire.i32(bytes, 1), true);
                }
                return;
            case 0x83:
                lastPoll = 0;
                if (pending == null && commands.isEmpty()) poll();
                return;
            case 7:
            case 8:
            case 16:
            case 17:
                mcMessage(code, bytes);
                break;
            case 27:
                byte[] open = mcReadOpen(bytes);
                if (open != null) {
                    heardActivity();
                    sink.openDatagram(this, Wire.u(bytes[4]), open);
                    break;
                }
                VoiceDatagram dg = mcReadVoice(bytes);
                if (dg != null && !dg.sender.equals(self)) {
                    packetHops = mcHops(Wire.u(bytes[5]));
                    mcApplyRawPacket();
                    if (packetSnr == null) packetSnr = bytes[1] / 4f;
                    heardActivity();
                    sink.metrics(this, dg.sender, null, bytes[1] / 4f, null, null, lastActivity);
                    sink.payload(this, dg.sender, BROADCAST, dg.channel, VOICE, 0, false, dg.frame);
                }
                break;
            case 0x88:
                mcRawPacket(bytes);
                return;
            case 0x8b:
                // PUSH_CODE_TELEMETRY_RESPONSE: [0x8b, reserved, pubkey prefix 6, Cayenne LPP]
                if (bytes.length >= 8) {
                    double[] battery = lppBattery(bytes, 8);
                    Integer percent = Double.isNaN(battery[1]) ? null : (int) battery[1];
                    Double volts = Double.isNaN(battery[0]) ? null : battery[0];
                    sink.metrics(this, Wire.hex(bytes, 2, 6), null, null, percent, volts, System.currentTimeMillis());
                    java.util.Map<String, String> sensors = lppSensors(bytes, 8);
                    if (!sensors.isEmpty()) sink.extra(this, Wire.hex(bytes, 2, 6), sensors);
                }
                return;
            default:
                break;
        }
        if (code == 4 && network == Wire.Network.MESHCORE) {
            // RESP_CODE_END_OF_CONTACTS
            radioContacts.clear();
            radioContacts.addAll(contactListing);
            radioContacts.remove(self);
            contactListing.clear();
            contactsComplete = true;
            sink.contactsRead(this);
        }
        if (code == 1) lastError = bytes.length >= 2 ? Wire.u(bytes[1]) : 0;
        // RESP_CODE_DISABLED: the firmware was built without the command (private key import or export).
        if (code == 15) lastError = -1;
        if (code == 29 && network == Wire.Network.MESHCORE) cliReply = Wire.stringAt(bytes, 1, bytes.length).trim();
        if (pending != null && (code == 1 || code == 15)) {
            complete(false, 0, 0);
        } else if (pending != null && pending.expected == code) {
            complete(true, 0, 0);
        } else if (pending != null && pending.expected == 10 && (code == 7 || code == 8 || code == 16 || code == 17 || code == 27)) {
            lastPoll = 0;
            complete(true, 0, 0);
            handler.post(this::poll);
        }
        if (code == 18 || code == 4) sink.changed(this);
    }

    private void mcNode(String id, String name, int lat, int lon, long heard) {
        sink.node(this, id, name, lat == 0 && lon == 0 ? Double.NaN : lat / 1e6,
                lat == 0 && lon == 0 ? Double.NaN : lon / 1e6, heard, heard);
    }

    private void mcMessage(int code, byte[] bytes) {
        boolean group = code == 8 || code == 17;
        int start = code >= 16 ? 4 : 1;
        int timeOffset = start + (group ? 3 : 8);
        if (bytes.length <= timeOffset + 4) return;
        int timestamp = Wire.i32(bytes, timeOffset);
        int textType = Wire.u(bytes[timeOffset - 1]);
        int dataOffset = timeOffset + 4 + (textType == 2 && !group ? 4 : 0);
        if (dataOffset >= bytes.length) return;
        String text = Wire.stringAt(bytes, dataOffset, bytes.length);
        int channel = group ? Wire.u(bytes[start]) : 0;
        String sender = group ? "Canal " + channel : Wire.hex(bytes, start, 6); // chave interna
        if (group) {
            int separator = text.indexOf(": ");
            if (separator > 0) {
                sender = text.substring(0, separator);
                text = text.substring(separator + 2);
            }
        }
        int port = TEXT;
        byte[] body = Wire.utf(text);
        if (!group && text.startsWith(MC_VOICE_PREFIX)) {
            try {
                body = java.util.Base64.getUrlDecoder().decode(text.substring(MC_VOICE_PREFIX.length()));
                port = VOICE;
            } catch (IllegalArgumentException invalid) { return; }
        } else if (text.startsWith(MC_CONTROL_PREFIX)) {
            try {
                body = java.util.Base64.getUrlDecoder().decode(text.substring(MC_CONTROL_PREFIX.length()));
                port = UNITY;
            } catch (IllegalArgumentException invalid) { return; }
        }
        packetHops = mcHops(Wire.u(bytes[start + (group ? 1 : 6)]));
        mcApplyRawPacket();
        // A direct message sent along a known path reports no hop count: the contact's path length is it.
        if (!group && packetHops < 0 && mcPathLengths.containsKey(sender)) packetHops = mcPathLengths.get(sender);
        if (packetSnr == null && code >= 16) packetSnr = bytes[1] / 4f;
        if (!group && packetHops >= 0) sink.topology(this, sender, null, packetHops);
        heardActivity();
        if (!group) sink.metrics(this, sender, packetRssi, packetSnr, null, null,
                Integer.toUnsignedLong(timestamp) * 1000);
        sink.payload(this, sender, group ? BROADCAST : self, channel, port, timestamp, !group && textType == 0, body);
    }

    private static int mcHops(int pathLength) { return pathLength == 0xff ? -1 : pathLength & 0x3f; }

    private void online() {
        if (ready) return;
        handler.removeCallbacks(handshakeTimeout);
        handler.removeCallbacks(configDeadline);
        handler.removeCallbacks(configRead);
        ready = true;
        if (network == Wire.Network.MESHTASTIC) lastBatteryPoll = SystemClock.elapsedRealtime() - 55_000;
        status = Text.get(R.string.sess_connected);
        sink.changed(this);
        handler.post(clock);
    }

    private void tick() {
        if (!ready) return;
        if (network == Wire.Network.MESHCORE) {
            long now = SystemClock.elapsedRealtime();
            if (!busy() && (lastBatteryPoll == 0 || now - lastBatteryPoll > 60_000)) {
                lastBatteryPoll = now;
                enqueue(new byte[]{20}, 12, null);
            }
            if (now - lastPoll > 3500) poll();
        } else if (SystemClock.elapsedRealtime() - lastBatteryPoll > 60_000 && !busy()) {
            lastBatteryPoll = SystemClock.elapsedRealtime();
            byte[] request = new Wire.Proto().blob(2, new byte[0]).encode();
            send(self, 0, TELEMETRY, request, false, (ok, token, delay) -> { });
        }
        handler.postDelayed(clock, 1000);
    }

    private void poll() {
        if (stopped || !ready || pending != null || !commands.isEmpty()) return;
        lastPoll = SystemClock.elapsedRealtime();
        enqueue(new byte[]{10}, 10, null);
    }

    private void enqueue(byte[] bytes, int expected, Result result) {
        if (stopped || commands.size() >= 64) {
            if (result != null) result.sent(false, 0, 0);
            return;
        }
        commands.add(new Command(bytes, expected, result));
        pump();
    }

    private void pump() {
        if (stopped || pending != null) return;
        pending = commands.poll();
        if (pending == null) return;
        Command next = pending;
        lastError = 0;
        handler.postDelayed(commandTimeout, 12000);
        link.write(next.bytes, success -> {
            if (pending == next && !success) complete(false, 0, 0);
        });
    }

    private void complete(boolean success, int token, long delay) {
        handler.removeCallbacks(commandTimeout);
        Command current = pending;
        pending = null;
        if (current != null && current.result != null) current.result.sent(success, token, delay);
        pump();
    }

    private static final class Command {
        final byte[] bytes;
        final int expected;
        final Result result;

        Command(byte[] bytes, int expected, Result result) {
            this.bytes = bytes;
            this.expected = expected;
            this.result = result;
        }
    }
}
