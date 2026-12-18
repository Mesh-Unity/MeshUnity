// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

/**
 * Energy profiles, the per-radio plan they expand to, and battery estimates. Pure Java so the rules are
 * checked by the JVM tests.
 *
 * Each radio (Meshtastic and MeshCore) has its own plan: one part rules the link between the app and the radio
 * (disconnecting on a quiet mesh, reconnection pace, Bluetooth priority, presence scans) and takes effect at once;
 * the other part is the radio's own configuration (power saving, screen, GPS, telemetry, Wi-Fi, transmit power),
 * which the app writes to the radio only when the user confirms it.
 */
final class PowerPolicy {
    enum Profile {
        SAVER(R.string.plan_profile_saver, R.string.plan_profile_saver_detail),
        BALANCED(R.string.plan_profile_balanced, R.string.plan_profile_balanced_detail),
        PERFORMANCE(R.string.plan_profile_performance, R.string.plan_profile_performance_detail),
        CUSTOM(R.string.plan_profile_custom, R.string.plan_profile_custom_detail);

        private final int titleId, detailId;

        Profile(int titleId, int detailId) { this.titleId = titleId; this.detailId = detailId; }

        /** Name and description shown in the app, in the screens' language. */
        String title() { return Text.get(titleId); }
        String detail() { return Text.get(detailId); }

        static Profile of(String name) {
            for (Profile profile : values()) if (profile.name().equals(name)) return profile;
            return BALANCED;
        }
    }

    enum Battery {
        LI_ION(R.string.plan_battery_li_ion, new double[]{3.00, 3.30, 3.40, 3.50, 3.60, 3.70, 3.80, 3.90, 4.00, 4.10, 4.20},
                new int[]{0, 2, 5, 10, 20, 35, 50, 65, 80, 90, 100}),
        LIPO(R.string.plan_battery_lipo, new double[]{3.00, 3.45, 3.68, 3.74, 3.77, 3.79, 3.82, 3.87, 3.92, 3.98, 4.06, 4.20},
                new int[]{0, 5, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100}),
        LIFEPO4(R.string.plan_battery_lifepo4, new double[]{2.50, 3.00, 3.20, 3.27, 3.30, 3.33, 3.40, 3.65},
                new int[]{0, 5, 15, 30, 50, 70, 90, 100}),
        NIMH_3(R.string.plan_battery_nimh_3, new double[]{3.00, 3.30, 3.60, 3.75, 3.90, 4.20},
                new int[]{0, 10, 25, 50, 80, 100}),
        LEAD_12(R.string.plan_battery_lead_12, new double[]{11.50, 11.80, 12.00, 12.20, 12.40, 12.50, 12.70},
                new int[]{0, 10, 25, 50, 75, 90, 100});

        private final int titleId;
        private final double[] volts;
        private final int[] percent;

        Battery(int titleId, double[] volts, int[] percent) { this.titleId = titleId; this.volts = volts; this.percent = percent; }

        /** Name shown in the app, in the screens' language; the part before " (" is the short name. */
        String title() { return Text.get(titleId); }

        static Battery of(String name) {
            for (Battery battery : values()) if (battery.name().equals(name)) return battery;
            return LI_ION;
        }

        /** Charge estimated from the resting voltage, interpolated on the chemistry's discharge curve. */
        int percent(double voltage) {
            if (!(voltage > 0)) return -1;
            return (int) Math.round(curve(voltage));
        }

        /** The discharge curve itself (0–100, not rounded). */
        double curve(double voltage) {
            if (voltage <= volts[0]) return 0;
            for (int i = 1; i < volts.length; i++) {
                if (voltage <= volts[i]) {
                    double part = (voltage - volts[i - 1]) / (volts[i] - volts[i - 1]);
                    return percent[i - 1] + part * (percent[i] - percent[i - 1]);
                }
            }
            return 100;
        }

        /** Voltage of 0 % and of 100 % on the chemistry's own curve. */
        double empty() { return volts[0]; }
        double full() { return volts[volts.length - 1]; }

        /** Range a custom 0 % / 100 % voltage may take for this chemistry. */
        double lowest() { return this == LEAD_12 ? 10.5 : this == NIMH_3 ? 2.7 : 2.5; }
        double highest() { return this == LEAD_12 ? 14.8 : this == NIMH_3 ? 4.8 : 4.4; }

        /** Voltage that gives {@code target} percent on the curve (inverse of {@link #curve}). */
        double voltageAt(double target) {
            if (target <= percent[0]) return volts[0];
            for (int i = 1; i < volts.length; i++) {
                if (target <= percent[i]) {
                    double part = (target - percent[i - 1]) / (double) (percent[i] - percent[i - 1]);
                    return volts[i - 1] + part * (volts[i] - volts[i - 1]);
                }
            }
            return full();
        }
    }

    /**
     * How one radio's charge is computed: the chemistry, an optional custom 0 % / 100 % voltage range,
     * the shape between them (the chemistry's curve rescaled, or a straight line), whether a Meshtastic
     * radio's own percent is shown or replaced by the app's estimate, and a correction added to every reading.
     * Saved per radio ("NET:battery@<id>:…"); a radio never set falls back to the network's chosen type.
     */
    static final class BatteryProfile {
        Battery type = Battery.LI_ION;
        boolean custom;
        int emptyMv, fullMv;
        boolean linear;
        /**
         * Custom curve: the voltage (mV) of 0, 5, 10 ... 100 % — {@link #POINTS} values, each above the previous
         * one. Set whenever {@link #custom} is; emptyMv and fullMv are its ends.
         */
        int[] points;
        /** Meshtastic only: ignore the firmware's percent and compute it from the voltage. */
        boolean appCalc;
        int offsetMv;

        /** Points of a custom curve: 0 to 100 % in steps of 5. */
        static final int POINTS = 21, STEP_MV = 10;

        /** The chemistry's own curve as points, rounded to 10 mV and kept rising. */
        static int[] curvePoints(Battery type) {
            int[] out = new int[POINTS];
            for (int i = 0; i < POINTS; i++) out[i] = (int) Math.round(type.voltageAt(i * 5) * 100) * 10;
            return rising(out);
        }

        /** A straight line from {@code emptyMv} to {@code fullMv}, as points. */
        static int[] linePoints(int emptyMv, int fullMv) {
            int[] out = new int[POINTS];
            for (int i = 0; i < POINTS; i++) out[i] = (int) Math.round((emptyMv + (fullMv - emptyMv) * i / (double) (POINTS - 1)) / STEP_MV) * STEP_MV;
            return rising(out);
        }

        /** Each point at least 10 mV above the previous one (flat stretches of a curve are lifted). */
        static int[] rising(int[] values) {
            for (int i = 1; i < values.length; i++) if (values[i] < values[i - 1] + STEP_MV) values[i] = values[i - 1] + STEP_MV;
            return values;
        }

        /** Points of a curve saved before the equalizer: the old 0 % / 100 % range, curved or straight. */
        private static int[] legacyPoints(Battery type, int emptyMv, int fullMv, boolean linear) {
            if (linear) return linePoints(emptyMv, fullMv);
            double empty = emptyMv / 1000d, full = fullMv / 1000d, low = type.curve(empty), high = type.curve(full);
            if (high - low < 1) return linePoints(emptyMv, fullMv);
            int[] out = new int[POINTS];
            for (int i = 0; i < POINTS; i++) out[i] = (int) Math.round(type.voltageAt(low + (high - low) * i * 5 / 100d) * 100) * 10;
            out[0] = (int) Math.round(empty * 100) * 10;
            out[POINTS - 1] = (int) Math.round(full * 100) * 10;
            return rising(out);
        }

        static String pointsText(int[] values) {
            StringBuilder text = new StringBuilder();
            for (int value : values) text.append(text.length() == 0 ? "" : ",").append(value);
            return text.toString();
        }

        static int[] parsePoints(String text) {
            if (text == null || text.isEmpty()) return null;
            String[] parts = text.split(",");
            if (parts.length != POINTS) return null;
            int[] out = new int[POINTS];
            try { for (int i = 0; i < POINTS; i++) out[i] = Integer.parseInt(parts[i].trim()); }
            catch (NumberFormatException bad) { return null; }
            return out;
        }

        /** Sets a custom curve and its ends. */
        void usePoints(int[] values) {
            points = values.clone();
            emptyMv = points[0];
            fullMv = points[POINTS - 1];
        }

        static BatteryProfile defaults(Battery type) {
            BatteryProfile profile = new BatteryProfile();
            profile.type = type;
            profile.emptyMv = (int) Math.round(type.empty() * 1000);
            profile.fullMv = (int) Math.round(type.full() * 1000);
            return profile;
        }

        static String radioPrefix(String prefix, String radio) {
            return radio == null || radio.isEmpty() ? prefix : prefix + "battery@" + radio + ":";
        }

        static BatteryProfile load(Settings settings, String prefix, String radio) {
            String own = radioPrefix(prefix, radio);
            boolean set = !own.equals(prefix) && settings.flag(own + "set", false);
            Battery type = Battery.of(settings.text(set ? own + "type" : prefix + "battery-type", "LI_ION"));
            BatteryProfile profile = defaults(type);
            if (!set) return profile;
            profile.custom = settings.flag(own + "custom", false);
            profile.linear = settings.flag(own + "linear", false);
            if (profile.custom) {
                int[] values = parsePoints(settings.text(own + "points", ""));
                if (values == null) values = legacyPoints(type, settings.number(own + "empty-mv", profile.emptyMv),
                        settings.number(own + "full-mv", profile.fullMv), profile.linear);
                profile.usePoints(values);
                if (profile.problem() != null) {
                    profile.custom = false;
                    profile.points = null;
                    profile.emptyMv = defaults(type).emptyMv;
                    profile.fullMv = defaults(type).fullMv;
                }
            }
            profile.appCalc = settings.flag(own + "app-calc", false);
            profile.offsetMv = Math.max(-500, Math.min(500, settings.number(own + "offset-mv", 0)));
            return profile;
        }

        /** Saves for one radio; the chemistry also becomes the network's default for radios never set. */
        void save(Editor editor, String prefix, String radio) {
            String own = radioPrefix(prefix, radio);
            editor.text(prefix + "battery-type", type.name());
            if (own.equals(prefix)) return;
            editor.flag(own + "set", true);
            editor.text(own + "type", type.name());
            editor.flag(own + "custom", custom);
            editor.number(own + "empty-mv", emptyMv);
            editor.number(own + "full-mv", fullMv);
            editor.flag(own + "linear", linear);
            editor.text(own + "points", custom && points != null ? pointsText(points) : "");
            editor.flag(own + "app-calc", appCalc);
            editor.number(own + "offset-mv", offsetMv);
        }


        double emptyVolts() { return (custom ? emptyMv : defaults(type).emptyMv) / 1000d; }
        double fullVolts() { return (custom ? fullMv : defaults(type).fullMv) / 1000d; }

        /** Why the custom range cannot be used, or null. */
        String problem() {
            double empty = emptyMv / 1000d, full = fullMv / 1000d;
            if (empty < type.lowest() || full > type.highest())
                return Text.get(R.string.plan_battery_range,
                        type.lowest(), type.highest(), shortName(type));
            if (full - empty < 0.3 - 1e-9) return Text.get(R.string.plan_battery_gap, 100, 0);
            if (points != null) for (int i = 1; i < points.length; i++)
                if (points[i] <= points[i - 1]) return Text.get(R.string.plan_battery_points_order, i * 5, (i - 1) * 5);
            return null;
        }

        /** Compact text of everything that changes the result, to compare a form with what is saved. */
        String signature() {
            return type.name() + (custom ? "|" + (points != null ? pointsText(points) : emptyMv + "|" + fullMv + "|" + (linear ? "L" : "C")) : "|default") + "|" + (appCalc ? "app" : "fw") + "|" + offsetMv;
        }

        /** The reading with the correction applied. */
        double corrected(double measured) { return measured + offsetMv / 1000d; }

        /** Charge from a measured voltage (0–100), or -1 without one. */
        int percent(double measured) {
            if (!(measured > 0)) return -1;
            double volts = corrected(measured), empty = emptyVolts(), full = fullVolts();
            if (volts <= empty) return 0;
            if (volts >= full) return 100;
            if (custom && points != null) {
                for (int i = 1; i < POINTS; i++) {
                    double top = points[i] / 1000d;
                    if (volts <= top) {
                        double bottom = points[i - 1] / 1000d;
                        return (int) Math.round((i - 1) * 5 + (volts - bottom) / (top - bottom) * 5);
                    }
                }
                return 100;
            }
            double low = type.curve(empty), high = type.curve(full);
            if (linear || high - low < 1) return (int) Math.round((volts - empty) / (full - empty) * 100);
            return (int) Math.round(Math.max(0, Math.min(100, (type.curve(volts) - low) / (high - low) * 100)));
        }

        /** Voltage (as the radio reports it, before the correction) that this profile shows as {@code target} percent. */
        double voltageFor(int target) {
            double empty = emptyVolts(), full = fullVolts(), volts;
            if (custom && points != null) {
                int at = Math.max(0, Math.min(100, target)), i = Math.min(POINTS - 2, at / 5);
                volts = (points[i] + (points[i + 1] - points[i]) * (at - i * 5) / 5d) / 1000d;
            } else if (linear) volts = empty + (full - empty) * target / 100d;
            else {
                double low = type.curve(empty), high = type.curve(full);
                volts = type.voltageAt(low + (high - low) * target / 100d);
            }
            return volts - offsetMv / 1000d;
        }

        /**
         * A warning when a reading does not fit the chemistry (a LiFePO4 profile seeing 3.9 V, a lithium cell
         * under 2.8 V...), or null. {@code highest} is the highest voltage seen lately, which catches a wrong
         * type even when the current reading alone looks plausible.
         */
        String mismatch(double measured, double highest) {
            double now = corrected(measured), top = corrected(Math.max(measured, highest));
            if (top > type.full() + 0.15)
                return Text.get(R.string.plan_battery_over,
                        top, shortName(type), type.full());
            if (now < type.empty() - 0.15)
                return Text.get(R.string.plan_battery_under,
                        now, shortName(type), type.empty());
            return null;
        }

        static String shortName(Battery type) {
            String title = type.title();
            int cut = title.indexOf(" (");
            return cut > 0 ? title.substring(0, cut) : title;
        }
    }

    /** Keeps the recent voltage readings of a radio so one dip while it transmits does not move the charge. */
    static final class VoltageWindow {
        static final long SPAN = 15 * 60_000L;
        static final int SIZE = 5;
        private final double[] values = new double[SIZE];
        private final long[] times = new long[SIZE];
        private int count, next;
        private double highest;
        private long highestAt;

        synchronized void add(double volts, long now) {
            values[next] = volts;
            times[next] = now;
            next = (next + 1) % SIZE;
            count = Math.min(SIZE, count + 1);
            if (volts >= highest || now - highestAt > 6 * 3600_000L) { highest = volts; highestAt = now; }
        }

        /** Average of the readings of the last 15 minutes (always including the newest), or null. */
        synchronized Double average(long now) {
            if (count == 0) return null;
            int newest = (next - 1 + SIZE) % SIZE;
            double sum = 0;
            int used = 0;
            for (int i = 0; i < count; i++) {
                int at = (newest - i + SIZE) % SIZE;
                if (i > 0 && now - times[at] > SPAN) continue;
                sum += values[at];
                used++;
            }
            return sum / used;
        }

        /** Highest reading of the last 6 hours (0 without one). */
        synchronized double highest(long now) { return now - highestAt > 6 * 3600_000L ? 0 : highest; }

        synchronized void clear() { count = 0; next = 0; highest = 0; highestAt = 0; }
    }

    /** Bluetooth connection priority requested for the link (Android connection interval). */
    static final int LINK_LOW_POWER = 0, LINK_BALANCED = 1, LINK_HIGH = 2;
    /** Wi-Fi value of a plan that leaves the radio's Wi-Fi as it is. */
    static final int KEEP = -1;

    /** Saved settings, read through SharedPreferences in the app and a map in the tests. */
    interface Settings {
        String text(String key, String fallback);
        int number(String key, int fallback);
        boolean flag(String key, boolean fallback);
    }

    interface Editor {
        void text(String key, String value);
        void number(String key, int value);
        void flag(String key, boolean value);
    }

    /** Everything a profile decides for one radio. */
    static final class Plan {
        Profile profile;
        /** True when the phone battery switched the radio to the power-saving preset for now. */
        boolean forced;
        // App and link
        boolean sleep;
        int quietMinutes, wakeMinutes, reconnectCapSeconds, linkPriority, presenceMinutes;
        // Radio configuration
        boolean radioSaving, adaptivePower;
        // Voice: only the codec that sends the fewest bytes per second
        boolean lightVoice;
        int screenSeconds, positionMinutes, gpsSeconds, telemetryMinutes, wifi, txPower, powerMin, powerMax;

        static Plan preset(Profile profile) {
            Plan plan = new Plan();
            plan.profile = profile;
            switch (profile) {
                case SAVER:
                    plan.sleep = true; plan.quietMinutes = 10; plan.wakeMinutes = 15; plan.reconnectCapSeconds = 120;
                    plan.linkPriority = LINK_LOW_POWER; plan.presenceMinutes = 15;
                    plan.radioSaving = true; plan.screenSeconds = 15; plan.positionMinutes = 30; plan.gpsSeconds = 900;
                    plan.telemetryMinutes = 60; plan.wifi = 0; plan.txPower = 17;
                    plan.adaptivePower = true; plan.powerMin = 10; plan.powerMax = 20;
                    plan.lightVoice = true;
                    break;
                case PERFORMANCE:
                    plan.sleep = false; plan.quietMinutes = 30; plan.wakeMinutes = 15; plan.reconnectCapSeconds = 10;
                    plan.linkPriority = LINK_HIGH; plan.presenceMinutes = 2;
                    plan.radioSaving = false; plan.screenSeconds = 300; plan.positionMinutes = 5; plan.gpsSeconds = 60;
                    plan.telemetryMinutes = 15; plan.wifi = KEEP; plan.txPower = 0;
                    plan.adaptivePower = false; plan.powerMin = 20; plan.powerMax = 30;
                    break;
                default:
                    plan.sleep = false; plan.quietMinutes = 15; plan.wakeMinutes = 15; plan.reconnectCapSeconds = 60;
                    plan.linkPriority = LINK_BALANCED; plan.presenceMinutes = 5;
                    plan.radioSaving = false; plan.screenSeconds = 60; plan.positionMinutes = 15; plan.gpsSeconds = 300;
                    plan.telemetryMinutes = 30; plan.wifi = KEEP; plan.txPower = 20;
                    plan.adaptivePower = false; plan.powerMin = 14; plan.powerMax = 22;
                    break;
            }
            return plan;
        }

        /**
         * The plan saved for one radio ({@code prefix} is "MESHTASTIC:" or "MESHCORE:"). A custom plan starts from
         * the balanced values; {@code phoneSaver} applies the power-saving preset while the phone battery is low.
         */
        static Plan load(Settings settings, String prefix, boolean phoneSaver) {
            Profile chosen = Profile.of(settings.text(prefix + "power-profile", "BALANCED"));
            if (phoneSaver && chosen != Profile.SAVER) {
                Plan saver = preset(Profile.SAVER);
                saver.forced = true;
                return saver;
            }
            if (chosen != Profile.CUSTOM) return preset(chosen);
            Plan base = preset(Profile.BALANCED), plan = new Plan();
            String c = prefix + "custom:";
            plan.profile = Profile.CUSTOM;
            plan.sleep = settings.flag(c + "sleep", base.sleep);
            plan.quietMinutes = bound(settings.number(c + "quiet", base.quietMinutes), 2, 240);
            plan.wakeMinutes = bound(settings.number(c + "wake", base.wakeMinutes), 5, 720);
            plan.reconnectCapSeconds = bound(settings.number(c + "reconnect", base.reconnectCapSeconds), 5, 600);
            plan.linkPriority = bound(settings.number(c + "link", base.linkPriority), LINK_LOW_POWER, LINK_HIGH);
            plan.presenceMinutes = bound(settings.number(c + "presence", base.presenceMinutes), 0, 60);
            plan.radioSaving = settings.flag(c + "radio-saving", base.radioSaving);
            plan.screenSeconds = bound(settings.number(c + "screen", base.screenSeconds), 0, 3600);
            plan.positionMinutes = bound(settings.number(c + "position", base.positionMinutes), 1, 1440);
            plan.gpsSeconds = bound(settings.number(c + "gps", base.gpsSeconds), 30, 86400);
            plan.telemetryMinutes = bound(settings.number(c + "telemetry", base.telemetryMinutes), 1, 1440);
            plan.wifi = bound(settings.number(c + "wifi", base.wifi), KEEP, 1);
            plan.txPower = bound(settings.number(c + "tx", base.txPower), 0, 30);
            plan.adaptivePower = settings.flag(c + "adaptive", base.adaptivePower);
            plan.powerMin = bound(settings.number(c + "power-min", base.powerMin), 1, 30);
            plan.powerMax = bound(settings.number(c + "power-max", base.powerMax), plan.powerMin, 30);
            plan.lightVoice = settings.flag(c + "light-voice", base.lightVoice);
            return plan;
        }

        void saveCustom(Editor editor, String prefix) {
            String c = prefix + "custom:";
            editor.flag(c + "sleep", sleep);
            editor.number(c + "quiet", quietMinutes);
            editor.number(c + "wake", wakeMinutes);
            editor.number(c + "reconnect", reconnectCapSeconds);
            editor.number(c + "link", linkPriority);
            editor.number(c + "presence", presenceMinutes);
            editor.flag(c + "radio-saving", radioSaving);
            editor.number(c + "screen", screenSeconds);
            editor.number(c + "position", positionMinutes);
            editor.number(c + "gps", gpsSeconds);
            editor.number(c + "telemetry", telemetryMinutes);
            editor.number(c + "wifi", wifi);
            editor.number(c + "tx", txPower);
            editor.flag(c + "adaptive", adaptivePower);
            editor.number(c + "power-min", powerMin);
            editor.number(c + "power-max", powerMax);
            editor.flag(c + "light-voice", lightVoice);
        }
    }

    private static final long[] SAVER_DELAYS = {3000, 10_000, 30_000, 60_000, 120_000};
    private static final long[] BALANCED_DELAYS = {1500, 3000, 6000, 12_000, 20_000, 30_000, 60_000};
    private static final long[] PERFORMANCE_DELAYS = {1000, 2000, 4000, 8000, 10_000};

    private PowerPolicy() { }

    static int bound(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    /** Wait before reconnection attempt {@code attempt} (1 = first), capped by the plan. */
    static long reconnectDelay(Plan plan, int attempt) {
        long[] delays = plan.profile == Profile.SAVER ? SAVER_DELAYS : plan.profile == Profile.PERFORMANCE ? PERFORMANCE_DELAYS : BALANCED_DELAYS;
        long delay = delays[Math.max(0, Math.min(attempt - 2, delays.length - 1))];
        return Math.min(delay, Math.max(1, plan.reconnectCapSeconds) * 1000L);
    }

    /**
     * True when the app may close the radio link now: the plan allows it, nothing waits to be sent or reassembled,
     * the mesh has been quiet for the plan's minutes and the link has been up at least a minute (time for the radio
     * to hand over its queued messages).
     */
    static boolean shouldSleep(Plan plan, boolean pendingWork, long quietMillis, long awakeMillis) {
        return plan.sleep && !pendingWork && awakeMillis >= 60_000L && quietMillis >= Math.max(1, plan.quietMinutes) * 60_000L;
    }

    /**
     * Hop limit for one message: one more than the hops known to the destination, kept between the user's minimum
     * and maximum; the maximum when the route is unknown or the message goes to a channel.
     */
    static int hopsFor(int knownHops, int min, int max) {
        int low = bound(Math.min(min, max), 1, 7), high = bound(Math.max(min, max), 1, 7);
        if (knownHops < 0) return high;
        return bound(knownHops + 1, low, high);
    }

    /**
     * Adaptive transmit power: raises 3 dB when the weakest neighbour heard directly is near the LoRa noise floor,
     * lowers 2 dB when every neighbour arrives with a wide margin, and stays between {@code min} and {@code max}.
     * {@code current} 0 means the region's maximum; {@code weakestSnr} null keeps the power.
     */
    static int adaptPower(int current, Float weakestSnr, int min, int max) {
        int low = Math.min(min, max), high = Math.max(min, max);
        int base = current <= 0 ? high : current;
        if (weakestSnr == null) return bound(base, low, high);
        if (weakestSnr < -7f) return bound(base + 3, low, high);
        if (weakestSnr > 5f) return bound(base - 2, low, high);
        return bound(base, low, high);
    }

    /** Charge level of the radio: what the firmware reports, or an estimate from the voltage. */
    static int charge(Integer reported, Double voltage, Battery battery) {
        return charge(reported, voltage, BatteryProfile.defaults(battery));
    }

    /** Charge level with a radio's battery profile: the app's estimate replaces the firmware's percent when asked to. */
    static int charge(Integer reported, Double voltage, BatteryProfile profile) {
        boolean valid = reported != null && reported >= 0 && reported <= 100;
        if (valid && !profile.appCalc) return reported;
        if (voltage != null && voltage > 0) return profile.percent(voltage);
        return valid ? reported : -1;
    }

    /** Phone-battery rule: true below {@code threshold} while not charging; it ends 10 points above or on the charger. */
    static boolean phoneSaver(boolean active, int phonePercent, boolean charging, int threshold) {
        if (threshold <= 0 || phonePercent < 0 || charging) return false;
        return active ? phonePercent < threshold + 10 : phonePercent <= threshold;
    }
}
