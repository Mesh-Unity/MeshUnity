// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.meshunity.app.RadioPackets.BROADCAST;

/** Message notifications for private chats and groups, with a global switch and one switch per conversation. */
final class MessageNotifier {
    static final String EXTRA_NET = "open-net", EXTRA_PEER = "open-peer", EXTRA_CHANNEL = "open-channel";
    private static final int LINES = 10;
    private static final String GROUP = "org.meshunity.app.MESSAGES", SUMMARY = "messages-summary";
    /** Conversation title shown in the bundle summary: the sender of a private chat or the group's name. */
    private final Map<String, String> titles = new HashMap<>();

    private final Context context;
    private final SharedPreferences prefs;
    private final NotificationManager manager;
    private final Map<String, ArrayDeque<Notification.MessagingStyle.Message>> recent = new HashMap<>();
    /** Conversation currently on screen; its messages are not notified. */
    volatile String visible;

    MessageNotifier(Context context, SharedPreferences prefs) {
        this.context = context;
        this.prefs = prefs;
        manager = context.getSystemService(NotificationManager.class);
        NotifyStyle.ensure(context, prefs, NotifyStyle.DIRECT);
        NotifyStyle.ensure(context, prefs, NotifyStyle.GROUP);
    }

    static String key(Wire.Network net, String peer, int channel) {
        return net.name() + ":" + peer + ":" + (BROADCAST.equals(peer) ? channel : 0);
    }

    boolean enabled() { return prefs.getBoolean("notify", true); }

    void setEnabled(boolean value) {
        prefs.edit().putBoolean("notify", value).apply();
        if (!value) clearAll();
    }

    boolean muted(String conversation) { return prefs.getBoolean("mute:" + conversation, false); }

    void setMuted(String conversation, boolean value) {
        prefs.edit().putBoolean("mute:" + conversation, value).apply();
        if (value) clear(conversation);
    }

    /**
     * A mention ("@todos" or "@[seu nome]") is notified even in a muted conversation, and says so; the global switch
     * still turns every notification off.
     */
    void show(Store.Chat chat, String author, String title, boolean mention) {
        String conversation = key(chat.net, chat.peer, chat.channel);
        boolean allowMention = mention && prefs.getBoolean("mention-bypass", true);
        if (!enabled() || muted(conversation) && !allowMention || conversation.equals(visible)) return;
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        boolean group = BROADCAST.equals(chat.peer);
        prune(null);
        ArrayDeque<Notification.MessagingStyle.Message> lines = recent.computeIfAbsent(conversation, unused -> new ArrayDeque<>());
        Person sender = new Person.Builder().setName(author).setKey(chat.net.name() + ":" + chat.author).build();
        lines.add(new Notification.MessagingStyle.Message(chat.audio == null ? RadioPackets.readable(chat.body)
                : MeshService.IMAGE_LABEL.equals(chat.body) ? "🖼️ " + context.getString(R.string.media_image)
                : chat.body.startsWith("Mensagem de voz") // chave interna
                ? "🎤 " + context.getString(R.string.svc_notify_voice, chat.body.substring("Mensagem de voz".length())) // chave interna
                : "🎤 " + chat.body, chat.time, sender));
        while (lines.size() > LINES) lines.poll();
        Notification.MessagingStyle style = new Notification.MessagingStyle(new Person.Builder().setName(context.getString(R.string.chat_you)).build())
                .setConversationTitle(group ? title : null).setGroupConversation(group);
        for (Notification.MessagingStyle.Message line : lines) style.addMessage(line);
        Intent open = new Intent(context, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_NET, chat.net.name()).putExtra(EXTRA_PEER, chat.peer).putExtra(EXTRA_CHANNEL, chat.channel);
        PendingIntent content = PendingIntent.getActivity(context, conversation.hashCode(), open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        // Mentions use the private-message channel, which alerts like a direct message.
        String channel = NotifyStyle.ensure(context, prefs, group && !mention ? NotifyStyle.GROUP : NotifyStyle.DIRECT);
        Notification notification = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_tab_chat).setStyle(style).setContentIntent(content).setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE).setShowWhen(true).setWhen(chat.time)
                .setGroup(GROUP).setSortKey(String.format(java.util.Locale.ROOT, "%019d", Long.MAX_VALUE - chat.time))
                .setSubText(mention ? context.getString(R.string.svc_notify_mentioned, chat.net.title) : chat.net.title).build();
        titles.put(conversation, group ? title : author);
        manager.notify(conversation, 2, notification);
        summary(conversation);
    }

    void clear(String conversation) {
        recent.remove(conversation);
        titles.remove(conversation);
        manager.cancel(conversation, 2);
        summary();
    }

    private void clearAll() {
        for (String conversation : recent.keySet()) manager.cancel(conversation, 2);
        recent.clear();
        titles.clear();
        manager.cancel(SUMMARY, 3);
    }

    /**
     * One bundle for all conversations, like other messaging apps: each sender or group is one card inside it with
     * its messages in chronological order, the most recent conversation on top. The summary itself stays quiet.
     */
    private void summary() { summary(null); }

    /** Conversations the user swiped away leave the bundle and start a fresh history with their next message. */
    private void prune(String posted) {
        java.util.Set<String> shown = new java.util.HashSet<>();
        try {
            for (android.service.notification.StatusBarNotification active : manager.getActiveNotifications())
                if (active.getId() == 2 && active.getTag() != null) shown.add(active.getTag());
        } catch (RuntimeException unknown) { return; }
        recent.keySet().removeIf(conversation -> !conversation.equals(posted) && !shown.contains(conversation));
        titles.keySet().retainAll(recent.keySet());
    }

    private void summary(String posted) {
        prune(posted);
        if (recent.isEmpty()) { manager.cancel(SUMMARY, 3); return; }
        List<Map.Entry<String, ArrayDeque<Notification.MessagingStyle.Message>>> conversations = new ArrayList<>(recent.entrySet());
        conversations.sort((a, b) -> Long.compare(last(b.getValue()), last(a.getValue())));
        Notification.InboxStyle inbox = new Notification.InboxStyle();
        int messages = 0;
        for (Map.Entry<String, ArrayDeque<Notification.MessagingStyle.Message>> entry : conversations) {
            messages += entry.getValue().size();
            Notification.MessagingStyle.Message newest = entry.getValue().peekLast();
            inbox.addLine(titles.getOrDefault(entry.getKey(), context.getString(R.string.chat_conversation)) + ": " + (newest == null ? "" : newest.getText()));
        }
        String text = context.getString(R.string.svc_notify_summary,
                context.getResources().getQuantityString(R.plurals.svc_notify_messages, messages, messages),
                context.getResources().getQuantityString(R.plurals.svc_notify_conversations, conversations.size(), conversations.size()));
        inbox.setSummaryText(text);
        Intent open = new Intent(context, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 3, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(SUMMARY, 3, new Notification.Builder(context, NotifyStyle.ensure(context, prefs, NotifyStyle.DIRECT))
                .setSmallIcon(R.drawable.ic_tab_chat).setStyle(inbox).setContentTitle("Mesh Unity").setContentText(text)
                .setContentIntent(content).setAutoCancel(true).setCategory(Notification.CATEGORY_MESSAGE)
                .setGroup(GROUP).setGroupSummary(true).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                .setShowWhen(true).setWhen(last(conversations.get(0).getValue())).build());
    }

    private static long last(ArrayDeque<Notification.MessagingStyle.Message> lines) {
        Notification.MessagingStyle.Message newest = lines.peekLast();
        return newest == null ? 0 : newest.getTimestamp();
    }
}
