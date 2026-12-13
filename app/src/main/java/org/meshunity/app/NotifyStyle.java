// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.provider.Settings;

/**
 * Sound, vibration, priority and light of each kind of notification (private messages, groups, battery and
 * connection alerts). Android fixes these when a channel is created, so a change deletes the channel and creates
 * it again under a new id ("messages-direct-3"); the user's own changes in the system settings for it are lost.
 */
final class NotifyStyle {
    static final String DIRECT = "direct", GROUP = "group", ALERTS = "alerts";
    static final String[] TYPES = {DIRECT, GROUP, ALERTS};

    static final String[] VIBE_NAMES = {"Sem vibração", "Padrão do sistema", "Curta", "Dupla", "Longa", "Pulsante", "Batimento", "SOS",
            "Chamada", "Chamada longa"};
    /** Waveforms (off, on, off, on… in ms); null = no vibration (0) or the system default (1). New ones go at the end. */
    static final long[][] VIBES = {
            null, null,
            {0, 150},
            {0, 150, 120, 150},
            {0, 700},
            {0, 100, 100, 100, 100, 100, 100, 100},
            {0, 120, 100, 260},
            {0, 150, 100, 150, 100, 150, 250, 450, 100, 450, 100, 450, 250, 150, 100, 150, 100, 150},
            {0, 1000, 800, 1000, 800, 1000},
            {0, 1000, 800, 1000, 800, 1000, 800, 1000, 800, 1000, 800, 1000},
    };
    static final int CALL = 8;

    static final String SILENT = "", DEFAULT = "default";

    private NotifyStyle() { }

    static String title(String type) {
        return type.equals(DIRECT) ? "Mensagens privadas" : type.equals(GROUP) ? "Mensagens de grupos" : "Bateria e conexão";
    }

    private static String description(String type) {
        return type.equals(DIRECT) ? "Novas mensagens recebidas em conversas privadas"
                : type.equals(GROUP) ? "Novas mensagens recebidas em grupos e canais"
                : "Bateria dos rádios, limites de carga e conferência de configuração";
    }

    /** Channel id before any change; kept so existing installs keep their channel until the user edits it. */
    private static String baseId(String type) {
        return type.equals(DIRECT) ? "messages-direct" : type.equals(GROUP) ? "messages-group" : "power";
    }

    static String channelId(SharedPreferences prefs, String type) {
        int version = prefs.getInt("notify-" + type + "-v", 0);
        return version == 0 ? baseId(type) : baseId(type) + "-" + version;
    }

    static String sound(SharedPreferences prefs, String type) { return prefs.getString("notify-" + type + "-sound", DEFAULT); }

    static String soundTitle(SharedPreferences prefs, String type) {
        String sound = sound(prefs, type);
        if (sound.equals(SILENT)) return "Silencioso";
        if (sound.equals(DEFAULT)) return "Padrão do sistema";
        return prefs.getString("notify-" + type + "-sound-title", "Som escolhido");
    }

    static int vibe(SharedPreferences prefs, String type) {
        return Math.max(0, Math.min(VIBES.length - 1, prefs.getInt("notify-" + type + "-vibe", type.equals(DIRECT) ? CALL : 1)));
    }

    static boolean high(SharedPreferences prefs, String type) { return prefs.getBoolean("notify-" + type + "-high", type.equals(DIRECT)); }

    static boolean light(SharedPreferences prefs, String type) { return prefs.getBoolean("notify-" + type + "-light", true); }

    /** Creates (or keeps) the channel of a kind with the chosen style and returns its id. */
    static String ensure(Context context, SharedPreferences prefs, String type) {
        String id = channelId(prefs, type);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel existing = manager.getNotificationChannel(id);
        // Up to 0.4.0-etapa7.4 "Padrão do sistema" left vibration off in the channel: Android then vibrates only in
        // vibrate mode. Such a channel is rebuilt once, unless the user changed it in the Android settings.
        String fixed = "notify-" + type + "-vibe-fix";
        if (existing != null && !existing.shouldVibrate() && vibe(prefs, type) != 0 && !prefs.getBoolean(fixed, false)
                && existing.getImportance() != NotificationManager.IMPORTANCE_NONE) {
            prefs.edit().putBoolean(fixed, true).apply();
            changed(context, prefs, type);
            return channelId(prefs, type);
        }
        if (existing != null) return id;
        prefs.edit().putBoolean(fixed, true).apply();
        NotificationChannel channel = new NotificationChannel(id, title(type),
                high(prefs, type) ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(description(type));
        String sound = sound(prefs, type);
        AudioAttributes audio = new AudioAttributes.Builder()
                .setUsage(type.equals(ALERTS) ? AudioAttributes.USAGE_NOTIFICATION : AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        if (sound.equals(SILENT)) channel.setSound(null, null);
        else if (!sound.equals(DEFAULT)) channel.setSound(Uri.parse(sound), audio);
        else channel.setSound(Settings.System.DEFAULT_NOTIFICATION_URI, audio);
        int vibe = vibe(prefs, type);
        // Android applies the phone's own policy to the channel: silent mode mutes both, vibrate mode keeps only
        // the vibration, and Do Not Disturb holds the notification back.
        if (vibe == 0) channel.enableVibration(false);
        else {
            channel.enableVibration(true);
            if (VIBES[vibe] != null) channel.setVibrationPattern(VIBES[vibe]);
        }
        channel.enableLights(light(prefs, type));
        if (light(prefs, type)) channel.setLightColor(0xff2ecc71);
        manager.createNotificationChannel(channel);
        return id;
    }

    /** Applies a change: the old channel goes away and a new one with the new style replaces it. */
    static void changed(Context context, SharedPreferences prefs, String type) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.deleteNotificationChannel(channelId(prefs, type));
        prefs.edit().putInt("notify-" + type + "-v", prefs.getInt("notify-" + type + "-v", 0) + 1).apply();
        ensure(context, prefs, type);
    }
}
