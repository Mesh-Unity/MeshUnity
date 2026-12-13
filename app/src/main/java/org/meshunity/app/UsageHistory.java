// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The last 24 hours of one radio, for the charts in Conexões: its charge (a sample every few minutes,
 * with whether it was plugged in) and how many packets it sent and heard in each hour.
 * Kept as one line of text in the app's preferences.
 */
final class UsageHistory {
    static final long HOUR = 3600_000L, DAY = 24 * HOUR;
    /** A new charge sample at most this often, unless the charge or the plug changes. */
    static final long SAMPLE = 5 * 60_000L;

    /** One charge reading: time, percent (0-100) and whether the radio was plugged in. */
    static final class Sample {
        final long time;
        final int percent;
        final boolean plugged;

        Sample(long time, int percent, boolean plugged) { this.time = time; this.percent = percent; this.plugged = plugged; }
    }

    private final List<Sample> samples = new ArrayList<>();
    private final long[] hourStart = new long[24];
    private final int[] counts = new int[24];
    private boolean dirty;

    /** Records the charge; returns true when a sample was kept. */
    synchronized boolean battery(long now, int percent, boolean plugged) {
        if (percent < 0 || percent > 100) return false;
        trim(now);
        if (!samples.isEmpty()) {
            Sample last = samples.get(samples.size() - 1);
            if (now < last.time) return false;
            boolean changed = last.plugged != plugged || Math.abs(last.percent - percent) >= 3;
            if (now - last.time < SAMPLE && !changed) return false;
        }
        samples.add(new Sample(now, percent, plugged));
        dirty = true;
        return true;
    }

    /** Counts one packet sent or heard by the radio. */
    synchronized void packet(long now) {
        long start = now - Math.floorMod(now, HOUR);
        int slot = (int) Math.floorMod(start / HOUR, 24L);
        if (hourStart[slot] != start) { hourStart[slot] = start; counts[slot] = 0; }
        counts[slot]++;
        dirty = true;
    }

    /** Charge samples of the last 24 hours, oldest first. */
    synchronized List<Sample> samples(long now) {
        trim(now);
        return new ArrayList<>(samples);
    }

    /** Packets per hour for the last 24 hours, oldest first; the last one is the current hour. */
    synchronized int[] hourly(long now) {
        long current = now - Math.floorMod(now, HOUR);
        int[] out = new int[24];
        for (int i = 0; i < 24; i++) {
            long start = current - (23 - i) * HOUR;
            int slot = (int) Math.floorMod(start / HOUR, 24L);
            out[i] = hourStart[slot] == start ? counts[slot] : 0;
        }
        return out;
    }

    /**
     * Charge lost per hour while on battery, from the last stretch without the plug that lasts at
     * least an hour; NaN when there is no such stretch.
     */
    synchronized double dropPerHour(long now) {
        trim(now);
        Sample end = null, begin = null;
        for (int i = samples.size() - 1; i >= 0; i--) {
            Sample s = samples.get(i);
            if (s.plugged) { if (end != null) break; continue; }
            if (end == null) end = s;
            begin = s;
        }
        if (end == null || begin == null || end.time - begin.time < HOUR) return Double.NaN;
        return (begin.percent - end.percent) * (double) HOUR / (end.time - begin.time);
    }

    /** True once since the last call when something new was recorded (to save it). */
    synchronized boolean takeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }

    synchronized String save() {
        StringBuilder out = new StringBuilder("1");
        for (Sample s : samples) out.append(';').append(s.time).append(',').append(s.percent).append(',').append(s.plugged ? 1 : 0);
        out.append('|');
        boolean first = true;
        for (int i = 0; i < 24; i++) {
            if (counts[i] == 0) continue;
            if (!first) out.append(';');
            out.append(hourStart[i]).append(',').append(counts[i]);
            first = false;
        }
        return out.toString();
    }

    static UsageHistory load(String text, long now) {
        UsageHistory history = new UsageHistory();
        if (text == null || !text.startsWith("1")) return history;
        try {
            String[] parts = text.split("\\|", -1);
            for (String item : parts[0].split(";")) {
                String[] f = item.split(",");
                if (f.length != 3) continue;
                history.samples.add(new Sample(Long.parseLong(f[0]), Integer.parseInt(f[1]), "1".equals(f[2])));
            }
            if (parts.length > 1 && !parts[1].isEmpty()) {
                for (String item : parts[1].split(";")) {
                    String[] f = item.split(",");
                    long start = Long.parseLong(f[0]);
                    int slot = (int) Math.floorMod(start / HOUR, 24L);
                    history.hourStart[slot] = start;
                    history.counts[slot] = Integer.parseInt(f[1]);
                }
            }
        } catch (RuntimeException damaged) {
            return new UsageHistory();
        }
        history.trim(now);
        return history;
    }

    private void trim(long now) {
        while (!samples.isEmpty() && now - samples.get(0).time > DAY) samples.remove(0);
    }
}
