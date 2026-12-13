package org.meshunity.app;

/**
 * Time on air of this phone's transmissions, per network, over the last hour — and the limit for the traffic the app
 * sends by itself (receipts, presence probes, audio resends, automatic adverts...). Messages the user sends are never
 * held back, only counted. The meshes are shared: an app that keeps the channel busy hurts every node around it, so
 * the automatic traffic stops at a share of the hour and also when the radio reports a busy channel.
 */
final class AirtimeBudget {
    /** What a transmission is, for the limit and for the breakdown shown in Ajustes. */
    enum Kind {
        USER(R.string.plan_airtime_user),
        RECEIPT(R.string.plan_airtime_receipt),
        PRESENCE(R.string.plan_airtime_presence),
        RESEND(R.string.plan_airtime_resend),
        POSITION(R.string.plan_airtime_position),
        ADVERT(R.string.plan_airtime_advert),
        GATEWAY(R.string.plan_airtime_gateway),
        GROUP(R.string.plan_airtime_group);

        private final int titleId;

        Kind(int titleId) { this.titleId = titleId; }

        /** Name shown in Ajustes, in the screens' language. */
        String title() { return Text.get(titleId); }

        boolean automatic() { return this != USER; }
    }

    static final long HOUR = 3600_000L;
    /** Default share of the hour for automatic traffic, in percent, and the range offered in Ajustes. */
    static final int DEFAULT_PERCENT = 3, MIN_PERCENT = 1, MAX_PERCENT = 10;
    /** Channel utilisation (percent, as Meshtastic reports it) above which automatic traffic waits. */
    static final float BUSY_CHANNEL = 25f;
    private static final int SIZE = 512;

    private final long[] times = new long[SIZE];
    private final int[] millis = new int[SIZE];
    private final Kind[] kinds = new Kind[SIZE];
    private int next, count;
    private final long[] heldAt = new long[SIZE];
    private final Kind[] heldKinds = new Kind[SIZE];
    private int heldNext, heldCount;

    /**
     * LoRa time on air of one packet (Semtech AN1200.13): explicit header, CRC on, low data rate optimisation when a
     * symbol lasts 16 ms or more. {@code codingRate} is the denominator (5..8 for 4/5..4/8).
     */
    static int packetMillis(int payloadBytes, int spreadingFactor, double bandwidthKhz, int codingRate, int preamble) {
        int sf = Math.max(6, Math.min(12, spreadingFactor));
        int cr = Math.max(1, Math.min(4, codingRate - 4));
        double symbol = Math.pow(2, sf) / (bandwidthKhz * 1000d);
        int lowRate = symbol >= 0.016 ? 1 : 0;
        double numerator = 8d * payloadBytes - 4d * sf + 28 + 16;
        double symbols = 8 + Math.max(Math.ceil(numerator / (4d * (sf - 2 * lowRate))) * (cr + 4), 0);
        double seconds = (preamble + 4.25) * symbol + symbols * symbol;
        return (int) Math.ceil(seconds * 1000);
    }

    /** Bytes the firmware adds around the app's payload: Meshtastic's 16-byte header and protobuf, MeshCore's header and path. */
    static int overhead(Wire.Network network) { return network == Wire.Network.MESHTASTIC ? 30 : 12; }

    /** Preamble length the firmware uses: 16 symbols in Meshtastic, 8 in MeshCore. */
    static int preamble(Wire.Network network) { return network == Wire.Network.MESHTASTIC ? 16 : 8; }

    synchronized void record(Kind kind, int ms, long now) {
        if (ms <= 0) return;
        times[next] = now;
        millis[next] = ms;
        kinds[next] = kind;
        next = (next + 1) % SIZE;
        count = Math.min(SIZE, count + 1);
    }

    /** An automatic transmission that waited (or was dropped) because the share of the hour was used up. */
    synchronized void hold(Kind kind, long now) {
        heldAt[heldNext] = now;
        heldKinds[heldNext] = kind;
        heldNext = (heldNext + 1) % SIZE;
        heldCount = Math.min(SIZE, heldCount + 1);
    }

    /** Automatic transmissions held back in the last hour. */
    synchronized int held(long now) {
        int total = 0;
        for (int i = 0; i < heldCount; i++) if (now - heldAt[(heldNext - 1 - i + SIZE) % SIZE] <= HOUR) total++;
        return total;
    }

    /** Milliseconds on air in the last hour: all of them ({@code kind} null), only automatic ones, or of one kind. */
    synchronized long used(long now, Kind kind, boolean automaticOnly) {
        long total = 0;
        for (int i = 0; i < count; i++) {
            int at = (next - 1 - i + SIZE) % SIZE;
            if (now - times[at] > HOUR) continue;
            if (kind != null && kinds[at] != kind) continue;
            if (automaticOnly && !kinds[at].automatic()) continue;
            total += millis[at];
        }
        return total;
    }

    /**
     * Whether an automatic transmission of about {@code ms} may go now: the automatic traffic of the last hour plus this
     * one stays under {@code percent} of the hour, and the channel is not busy. User messages always go.
     */
    synchronized boolean allows(Kind kind, int ms, int percent, Float channelUtilisation, long now) {
        if (!kind.automatic()) return true;
        if (channelUtilisation != null && channelUtilisation > BUSY_CHANNEL) return false;
        long limit = HOUR * Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, percent)) / 100;
        return used(now, null, true) + Math.max(0, ms) <= limit;
    }
}
