// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * RTTTL melodies ("nome:d=4,o=5,b=120:c,e,g") as the Meshtastic firmware plays them on a PWM buzzer: parsing,
 * total length (to turn "play N times" into the repeat time) and a square-wave preview for the phone.
 */
final class Rtttl {
    /** Names of the ready melodies below, in the screens' language; only the melody itself is saved and sent. */
    static String[] presetNames() {
        return new String[]{Text.get(R.string.codec_melody_default), Text.get(R.string.codec_melody_short_beep),
                Text.get(R.string.codec_melody_double_beep), Text.get(R.string.codec_melody_alert),
                Text.get(R.string.codec_melody_bell), Text.get(R.string.codec_melody_rise), Text.get(R.string.codec_melody_soft)};
    }

    /** Ready melodies; the firmware keeps at most 230 characters. The first is the firmware's own default. */
    static final String[] PRESETS = {
            "24:d=32,o=5,b=565:f6,p,f6,4p,p,f6,p,f6,2p,p,b6,p,b6,p,b6,p,b6,p,b,p,b,p,b,p,b,p,b,p,b,p,b,p,b,1p.,2p.,p",
            "Bipe:d=16,o=7,b=140:c,8p",
            "Duplo:d=16,o=7,b=160:e,p,e,4p",
            "Alerta:d=16,o=6,b=200:a,e7,a,e7,a,e7,4p",
            "Campainha:d=8,o=6,b=160:e7,c7,4p",
            "Subida:d=16,o=6,b=180:c,e,g,c7,4p",
            "Suave:d=8,o=5,b=140:c,e,g,4p",
    };
    static final int MAX_BYTES = 230;

    /** One note: frequency in Hz (0 = pause) and length in milliseconds. */
    static final class Note {
        final double hz;
        final int ms;
        Note(double hz, int ms) { this.hz = hz; this.ms = ms; }
    }

    private static final String[] NAMES = {"c", "c#", "d", "d#", "e", "f", "f#", "g", "g#", "a", "a#", "b"};

    private Rtttl() { }

    /** Parses a melody; throws IllegalArgumentException with a readable reason. */
    static List<Note> parse(String text) {
        String[] parts = text.trim().split(":");
        if (parts.length != 3) throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_format));
        int duration = 4, octave = 6, bpm = 63;
        for (String setting : parts[1].split(",")) {
            String[] kv = setting.trim().toLowerCase(Locale.ROOT).split("=");
            if (kv.length != 2) continue;
            int value;
            try { value = Integer.parseInt(kv[1].trim()); } catch (NumberFormatException e) { throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_bad_value, setting)); }
            if (kv[0].trim().equals("d")) duration = value;
            else if (kv[0].trim().equals("o")) octave = value;
            else if (kv[0].trim().equals("b")) bpm = value;
        }
        if (bpm <= 0 || duration <= 0) throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_tempo));
        double whole = 60_000.0 / bpm * 4;
        List<Note> notes = new ArrayList<>();
        for (String raw : parts[2].split(",")) {
            String token = raw.trim().toLowerCase(Locale.ROOT);
            if (token.isEmpty()) continue;
            int i = 0, length = 0;
            while (i < token.length() && Character.isDigit(token.charAt(i))) length = length * 10 + (token.charAt(i++) - '0');
            if (length == 0) length = duration;
            if (i >= token.length()) throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_unnamed_note, raw.trim()));
            String name = String.valueOf(token.charAt(i++));
            if (i < token.length() && token.charAt(i) == '#') name += token.charAt(i++);
            boolean dotted = false;
            if (i < token.length() && token.charAt(i) == '.') { dotted = true; i++; }
            int noteOctave = octave;
            if (i < token.length() && Character.isDigit(token.charAt(i))) noteOctave = token.charAt(i++) - '0';
            if (i < token.length() && token.charAt(i) == '.') { dotted = true; i++; }
            if (i != token.length()) throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_bad_note, raw.trim()));
            double ms = whole / length * (dotted ? 1.5 : 1);
            if (name.equals("p")) { notes.add(new Note(0, (int) ms)); continue; }
            if (name.equals("h")) name = "b";
            int index = java.util.Arrays.asList(NAMES).indexOf(name);
            if (index < 0) throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_bad_note, raw.trim()));
            // A4 = 440 Hz is note 9 of octave 4.
            double hz = 440.0 * Math.pow(2, (noteOctave - 4) + (index - 9) / 12.0);
            notes.add(new Note(hz, (int) ms));
        }
        if (notes.isEmpty()) throw new IllegalArgumentException(Text.get(R.string.codec_rtttl_no_notes));
        return notes;
    }

    /** Total length in milliseconds, or -1 for an invalid melody. */
    static int millis(String text) {
        try {
            int total = 0;
            for (Note note : parse(text)) total += note.ms;
            return total;
        } catch (IllegalArgumentException invalid) { return -1; }
    }

    /** Index in PRESETS of the same melody, or -1. */
    static int preset(String text) {
        String clean = text == null ? "" : text.replace(" ", "").trim();
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i].equals(clean)) return i;
        return -1;
    }

    /**
     * Pause the firmware leaves before playing the melody again while the alert repeats: measured with a microphone
     * on a WisMesh Tag (2.7.26), the 1.7 s default melody came back every ~2.2 s.
     */
    static final int LOOP_GAP_MS = 500;

    /** Seconds of "repetir até ser lido" that let the melody play about {@code times} times (at least 1). */
    static int repeatSeconds(String text, int times) {
        int ms = millis(text);
        if (ms <= 0) return 0;
        return Math.max(1, (int) Math.ceil((ms * (double) times + LOOP_GAP_MS * (times - 1)) / 1000));
    }

    /** How many whole times the melody fits in {@code seconds}; 1 when the radio does not repeat (0). */
    static int timesIn(String text, int seconds) {
        int ms = millis(text);
        if (ms <= 0) return 0;
        return seconds <= 0 ? 1 : Math.max(1, (int) Math.floor((seconds * 1000.0 + LOOP_GAP_MS) / (ms + LOOP_GAP_MS)));
    }

    /** 16-bit mono PCM of a square wave, like a passive buzzer, at {@code rate} Hz. */
    static short[] pcm(String text, int rate) {
        List<Note> notes = parse(text);
        int total = 0;
        for (Note note : notes) total += note.ms * rate / 1000;
        short[] out = new short[total];
        int at = 0;
        for (Note note : notes) {
            int samples = note.ms * rate / 1000;
            for (int s = 0; s < samples && at < out.length; s++, at++) {
                if (note.hz <= 0 || s > samples - rate / 200) { out[at] = 0; continue; }  // a short gap between notes
                double phase = (s * note.hz / rate) % 1.0;
                out[at] = (short) (phase < 0.5 ? 7000 : -7000);
            }
        }
        return out;
    }
}
