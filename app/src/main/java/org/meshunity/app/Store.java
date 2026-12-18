// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.util.JsonWriter;
import java.io.IOException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Store extends SQLiteOpenHelper {
    private static final class Query {
        static final String CHAT = "id, net, peer, ch, author, body, audio, sent, time, state, group_key, packet, hops, delivery, "
                + "rssi, snr, flags, reaction, route, acked";
        static final String CHAT_SUMMARY = "id, net, peer, ch, author, body, CASE WHEN audio IS NULL THEN NULL ELSE X'' END, sent, time, state, group_key, NULL, hops, delivery, "
                + "rssi, snr, flags, reaction, route, acked";
        static final String JOB = "id, net, peer, ch, self, port, payload, mode, tries, max_tries, period, due";
    }

    static final int NATIVE = 0, APPLICATION = 1, SEND_ONCE = 2, TRACKED_GROUP = 3, MANAGED_CONFIRM = 4;

    /** Chat flags kept on this phone only. */
    static final int PINNED = 1, FAVORITE = 2;
    /** Node kind shown on the map: client (phone/handheld), router or repeater, tracker or sensor. */
    static final int KIND_CLIENT = RadioPackets.KIND_CLIENT, KIND_ROUTER = RadioPackets.KIND_ROUTER, KIND_TRACKER = RadioPackets.KIND_TRACKER;

    static final int VERSION = 16;

    Store(Context context) { super(context, "mesh-unity.db", null, VERSION); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE chat (id TEXT PRIMARY KEY, net TEXT NOT NULL, peer TEXT NOT NULL, ch INTEGER NOT NULL, "
                + "author TEXT NOT NULL, body TEXT NOT NULL, audio BLOB, sent INTEGER NOT NULL, time INTEGER NOT NULL, "
                + "state TEXT NOT NULL, group_key TEXT NOT NULL, packet BLOB)");
        db.execSQL("CREATE INDEX chat_recent ON chat(net, time)");
        db.execSQL("CREATE INDEX chat_group ON chat(net, group_key, time)");
        db.execSQL("CREATE TABLE job (id TEXT NOT NULL, net TEXT NOT NULL, peer TEXT NOT NULL, ch INTEGER NOT NULL, self TEXT NOT NULL, "
                + "port INTEGER NOT NULL, payload BLOB NOT NULL, mode INTEGER NOT NULL, tries INTEGER NOT NULL, "
                + "max_tries INTEGER NOT NULL, period INTEGER NOT NULL, due INTEGER NOT NULL, done INTEGER NOT NULL DEFAULT 0, "
                + "PRIMARY KEY(id, peer))");
        db.execSQL("CREATE INDEX job_due ON job(done, due)");
        db.execSQL("CREATE TABLE receipt (id TEXT NOT NULL, peer TEXT NOT NULL, time INTEGER NOT NULL, PRIMARY KEY(id, peer))");
        db.execSQL("CREATE TABLE node (net TEXT NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, "
                + "lat REAL, lon REAL, heard INTEGER NOT NULL, pos INTEGER NOT NULL, PRIMARY KEY(net, id))");
        upgradeTo2(db);
        upgradeTo3(db);
        upgradeTo4(db);
        upgradeTo5(db);
        upgradeTo6(db);
        upgradeTo7(db);
        upgradeTo8(db);
        upgradeTo9(db);
        upgradeTo10(db);
        upgradeTo11(db);
        upgradeTo12(db);
        upgradeTo13(db);
        upgradeTo14(db);
        upgradeTo15(db);
        upgradeTo16(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) upgradeTo2(db);
        if (oldVersion < 3) upgradeTo3(db);
        if (oldVersion < 4) upgradeTo4(db);
        if (oldVersion < 5) upgradeTo5(db);
        if (oldVersion < 6) upgradeTo6(db);
        if (oldVersion < 7) upgradeTo7(db);
        if (oldVersion < 8) upgradeTo8(db);
        if (oldVersion < 9) upgradeTo9(db);
        if (oldVersion < 10) upgradeTo10(db);
        if (oldVersion < 11) upgradeTo11(db);
        if (oldVersion < 12) upgradeTo12(db);
        if (oldVersion < 13) upgradeTo13(db);
        if (oldVersion < 14) upgradeTo14(db);
        if (oldVersion < 15) upgradeTo15(db);
        if (oldVersion < 16) upgradeTo16(db);
    }

    /**
     * Own channel messages that reached the other network through the bridge: the radio that carried them there
     * ("" when it was this phone's own bridge). The copy that comes back is not shown as a new message.
     */
    private void upgradeTo16(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE bridged (chat TEXT PRIMARY KEY, via TEXT NOT NULL, time INTEGER NOT NULL)");
    }

    /** How many messages this phone sent that the mesh confirmed (✓✓): text, audio or image, both networks. */
    int deliveredCount() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM chat WHERE sent=1 AND delivery=2", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    void markBridged(String chatId, String via, long time) {
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO bridged(chat, via, time) VALUES(?,?,?)", new Object[]{chatId, via, time});
    }

    /** Bridge marks of these messages: message id to the radio that carried it ("" for this phone). */
    Map<String, String> bridged(List<String> chatIds) {
        Map<String, String> found = new HashMap<>();
        if (chatIds.isEmpty()) return found;
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < chatIds.size(); i++) marks.append(i == 0 ? "?" : ",?");
        try (Cursor c = getReadableDatabase().rawQuery("SELECT chat, via FROM bridged WHERE chat IN (" + marks + ")",
                chatIds.toArray(new String[0]))) {
            while (c.moveToNext()) found.put(c.getString(0), c.getString(1));
        }
        return found;
    }

    /** {id, text} of the own channel messages of a network since a moment, newest first. */
    List<String[]> ownChannelTexts(Wire.Network net, long since) {
        List<String[]> found = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id, body FROM chat WHERE net=? AND peer=? AND sent=1 AND time>=? "
                + "AND audio IS NULL ORDER BY time DESC LIMIT 50", new String[]{net.name(), RadioPackets.BROADCAST, Long.toString(since)})) {
            while (c.moveToNext()) found.add(new String[]{c.getString(0), c.getString(1)});
        }
        return found;
    }

    /**
     * When a sent message was confirmed (0 = not yet). The confirmation's own signal and path go in the
     * rssi/snr/route columns of the sent message, which are otherwise empty for it.
     */
    private void upgradeTo7(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE chat ADD COLUMN acked INTEGER NOT NULL DEFAULT 0");
    }

    /**
     * Signal of each received message (footer "Direta • -54 dBm"), local pin/favourite/reaction, and the
     * path it took (hop tokens, see {@link Chat#route}); node kind and hop distance for the map markers.
     */
    private void upgradeTo6(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE chat ADD COLUMN rssi INTEGER");
        db.execSQL("ALTER TABLE chat ADD COLUMN snr REAL");
        db.execSQL("ALTER TABLE chat ADD COLUMN flags INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE chat ADD COLUMN reaction TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE chat ADD COLUMN route TEXT NOT NULL DEFAULT ''");
        db.execSQL("ALTER TABLE contact ADD COLUMN kind INTEGER");
        db.execSQL("ALTER TABLE contact ADD COLUMN hops INTEGER");
    }

    /** When a node was last seen running Mesh Unity (its app envelopes or receipts) and when it was invited to it (0 = never). */
    private void upgradeTo8(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE contact ADD COLUMN app_seen INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE contact ADD COLUMN invited INTEGER NOT NULL DEFAULT 0");
    }

    /**
     * How far each conversation was read: received messages newer than {@code time} are unread. Private
     * conversations use channel 0 (as the notification key does). Existing conversations start fully read.
     */
    /**
     * Reactions: the radio packet ids that carried each message (",id,id," - Meshtastic reactions point at a packet
     * id), and the reactions of other people, one per author and message. The own reaction stays in chat.reaction.
     */
    private void upgradeTo10(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE chat ADD COLUMN packets TEXT NOT NULL DEFAULT ''");
        db.execSQL("CREATE TABLE reaction (chat TEXT NOT NULL, author TEXT NOT NULL, emoji TEXT NOT NULL, time INTEGER NOT NULL, "
                + "PRIMARY KEY(chat, author))");
    }

    /**
     * Extra readings of a node for its properties page (telemetry, position quality, sensors, counters), one row
     * per key with when it was read. Keys: see MeshService#nodeExtra and MainActivity#contactDetails.
     */
    /** Closed-group metadata: "tag:<node>" member tags and "pin:<message id>" pinned messages. */
    private void upgradeTo12(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE managed_meta (net TEXT NOT NULL, gid TEXT NOT NULL, key TEXT NOT NULL, value TEXT NOT NULL, "
                + "time INTEGER NOT NULL, PRIMARY KEY(net, gid, key))");
    }

    /**
     * Contacts in each radio's memory: one row per contact and radio (the radio's own node id), with what the app
     * knows of it there (RADIO_*), the favourite the radio keeps and the one asked for (Meshtastic), when the radio
     * last listed it and the last failure of a pending change. Notes of a contact stay on this phone.
     */
    private void upgradeTo13(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE radio_contact (net TEXT NOT NULL, radio TEXT NOT NULL, id TEXT NOT NULL, "
                + "state INTEGER NOT NULL, radio_fav INTEGER NOT NULL DEFAULT 0, want_fav INTEGER NOT NULL DEFAULT -1, "
                + "seen INTEGER NOT NULL DEFAULT 0, error TEXT NOT NULL DEFAULT '', tries INTEGER NOT NULL DEFAULT 0, "
                + "PRIMARY KEY(net, radio, id))");
        db.execSQL("ALTER TABLE contact ADD COLUMN notes TEXT NOT NULL DEFAULT ''");
    }

    /**
     * MeshCore: the two radios keep each other as contacts, known from a direct message received from the node, one it
     * confirmed, or its app saying it saved this radio. Without it private messages may go through #meshunity.
     */
    private void upgradeTo14(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE contact ADD COLUMN mc_mutual INTEGER NOT NULL DEFAULT 0");
        db.execSQL("UPDATE contact SET mc_mutual=1 WHERE net='MESHCORE' AND EXISTS (SELECT 1 FROM chat WHERE chat.net=contact.net "
                + "AND chat.peer=contact.id AND (chat.sent=0 OR chat.delivery=2))");
    }

    /** The node was seen using Mesh Unity. */
    boolean usesApp(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT app_seen FROM contact WHERE net=? AND id=?", new String[]{net.name(), id})) {
            return c.moveToFirst() && c.getLong(0) > 0;
        }
    }

    /** MeshCore advert type of a contact (1 chat, 2 repeater, 3 room, 4 sensor), written to the radio with it. */
    private void upgradeTo15(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE contact ADD COLUMN mc_type INTEGER NOT NULL DEFAULT 1");
    }

    int mcType(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT mc_type FROM contact WHERE net=? AND id=?", new String[]{net.name(), id})) {
            int type = c.moveToFirst() ? c.getInt(0) : 1;
            return type >= 1 && type <= 4 ? type : 1;
        }
    }

    boolean mutual(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT mc_mutual FROM contact WHERE net=? AND id=?", new String[]{net.name(), id})) {
            return c.moveToFirst() && c.getInt(0) != 0;
        }
    }

    /** Returns whether it changed. */
    boolean setMutual(Wire.Network net, String id, boolean on) {
        if (mutual(net, id) == on) return false;
        ContentValues values = new ContentValues();
        values.put("mc_mutual", on ? 1 : 0);
        contact(net, id, values);
        return true;
    }

    /** Gives a job that ran out of tries a new way out (and new tries). */
    void convertJob(Job job, int port, byte[] payload, int mode, int maxTries, long due) {
        getWritableDatabase().execSQL("UPDATE job SET port=?, payload=?, mode=?, tries=0, max_tries=?, due=?, done=0 WHERE id=? AND peer=?",
                new Object[]{port, payload, mode, maxTries, due, job.id, job.peer});
    }

    /** Where a contact is, for one radio: kept by it, only on this phone, waiting to be written or removed. */
    static final int RADIO_ON = 0, RADIO_APP_ONLY = 1, RADIO_PENDING_ADD = 2, RADIO_PENDING_REMOVE = 3;

    static final class RadioContact {
        final String id, error;
        final int state, tries, wantFavorite;
        final boolean radioFavorite;
        final long seen;
        RadioContact(String id, int state, boolean radioFavorite, int wantFavorite, long seen, String error, int tries) {
            this.id = id; this.state = state; this.radioFavorite = radioFavorite; this.wantFavorite = wantFavorite;
            this.seen = seen; this.error = error; this.tries = tries;
        }
        boolean pending() {
            return state == RADIO_PENDING_ADD || state == RADIO_PENDING_REMOVE || (wantFavorite >= 0 && (wantFavorite == 1) != radioFavorite);
        }
    }

    /** Rows of one radio, by contact id. */
    Map<String, RadioContact> radioContacts(Wire.Network net, String radio) {
        Map<String, RadioContact> found = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,state,radio_fav,want_fav,seen,error,tries FROM radio_contact WHERE net=? AND radio=?",
                new String[]{net.name(), radio})) {
            while (c.moveToNext()) found.put(c.getString(0), new RadioContact(c.getString(0), c.getInt(1), c.getInt(2) != 0,
                    c.getInt(3), c.getLong(4), c.getString(5), c.getInt(6)));
        }
        return found;
    }

    RadioContact radioContact(Wire.Network net, String radio, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,state,radio_fav,want_fav,seen,error,tries FROM radio_contact WHERE net=? AND radio=? AND id=?",
                new String[]{net.name(), radio, id})) {
            return c.moveToFirst() ? new RadioContact(c.getString(0), c.getInt(1), c.getInt(2) != 0, c.getInt(3), c.getLong(4),
                    c.getString(5), c.getInt(6)) : null;
        }
    }

    /** Writes the given columns of a row, creating it in {@code state} when missing. */
    void putRadioContact(Wire.Network net, String radio, String id, int state, ContentValues values) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO radio_contact(net,radio,id,state) VALUES (?,?,?,?)", new Object[]{net.name(), radio, id, state});
        if (values.size() > 0) db.update("radio_contact", values, "net=? AND radio=? AND id=?", new String[]{net.name(), radio, id});
    }

    void deleteRadioContact(Wire.Network net, String radio, String id) {
        getWritableDatabase().execSQL("DELETE FROM radio_contact WHERE net=? AND radio=? AND id=?", new Object[]{net.name(), radio, id});
    }

    /** Changes asked before any radio of the network connected are filed under "" and adopted by the first one. */
    void adoptRadioContacts(Wire.Network net, String radio) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE OR IGNORE radio_contact SET radio=? WHERE net=? AND radio=''", new Object[]{radio, net.name()});
        db.execSQL("DELETE FROM radio_contact WHERE net=? AND radio=''", new Object[]{net.name()});
    }

    /** Starts the automatic retries of failed changes again. */
    void resetRadioTries(Wire.Network net, String radio) {
        getWritableDatabase().execSQL("UPDATE radio_contact SET tries=0 WHERE net=? AND radio=?", new Object[]{net.name(), radio});
    }

    /** The name the node announces, or "" when unknown. */
    String nodeName(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT name FROM node WHERE net=? AND id=?", new String[]{net.name(), id})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : "";
        }
    }

    String notes(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT notes FROM contact WHERE net=? AND id=?", new String[]{net.name(), id})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : "";
        }
    }

    private void upgradeTo11(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE node_metric (net TEXT NOT NULL, node TEXT NOT NULL, key TEXT NOT NULL, value TEXT NOT NULL, "
                + "time INTEGER NOT NULL, PRIMARY KEY(net, node, key))");
    }

    void putMetrics(Wire.Network net, String node, Map<String, String> values, long time) {
        SQLiteDatabase db = getWritableDatabase();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            db.execSQL("INSERT OR REPLACE INTO node_metric(net, node, key, value, time) VALUES(?,?,?,?,?)",
                    new Object[]{net.name(), node, entry.getKey(), entry.getValue(), time});
        }
    }

    /** Counts a packet heard from the node and keeps when it was first heard. */
    void countPacket(Wire.Network net, String node, long time) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO node_metric(net, node, key, value, time) VALUES(?,?,'first',?,?)",
                new Object[]{net.name(), node, String.valueOf(time), time});
        db.execSQL("INSERT OR IGNORE INTO node_metric(net, node, key, value, time) VALUES(?,?,'packets','0',?)",
                new Object[]{net.name(), node, time});
        db.execSQL("UPDATE node_metric SET value = CAST(value AS INTEGER) + 1, time = ? WHERE net=? AND node=? AND key='packets'",
                new Object[]{time, net.name(), node});
    }

    /** The node's extra readings: key to {value, time}. */
    Map<String, String[]> metrics(Wire.Network net, String node) {
        Map<String, String[]> found = new HashMap<>();
        try (android.database.Cursor c = getReadableDatabase().rawQuery(
                "SELECT key, value, time FROM node_metric WHERE net=? AND node=?", new String[]{net.name(), node})) {
            while (c.moveToNext()) found.put(c.getString(0), new String[]{c.getString(1), String.valueOf(c.getLong(2))});
        }
        return found;
    }

    /** Remembers a radio packet id that carried this message. */
    void addPacket(String chatId, int packet) {
        if (packet == 0) return;
        String mark = "," + Integer.toUnsignedString(packet) + ",";
        getWritableDatabase().execSQL("UPDATE chat SET packets = packets || ? WHERE id=? AND instr(packets, ?) = 0",
                new Object[]{mark, chatId, mark});
    }

    /** Newest message of the network carried by this packet id, or null. */
    String chatByPacket(Wire.Network net, int packet) {
        try (android.database.Cursor c = getReadableDatabase().rawQuery("SELECT id FROM chat WHERE net=? AND packets LIKE ? ORDER BY time DESC LIMIT 1",
                new String[]{net.name(), "%," + Integer.toUnsignedString(packet) + ",%"})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    /** Last packet id that carried this message (0 when none is known). */
    int lastPacket(String chatId) {
        try (android.database.Cursor c = getReadableDatabase().rawQuery("SELECT packets FROM chat WHERE id=?", new String[]{chatId})) {
            if (!c.moveToFirst()) return 0;
            String[] parts = c.getString(0).split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                if (parts[i].isEmpty()) continue;
                try { return Integer.parseUnsignedInt(parts[i]); } catch (NumberFormatException ignored) { }
            }
            return 0;
        }
    }

    /** Another person's reaction to a message; an empty emoji removes it. */
    void putReaction(String chatId, String author, String emoji, long time) {
        if (emoji.isEmpty()) getWritableDatabase().execSQL("DELETE FROM reaction WHERE chat=? AND author=?", new Object[]{chatId, author});
        else getWritableDatabase().execSQL("INSERT OR REPLACE INTO reaction(chat, author, emoji, time) VALUES(?,?,?,?)",
                new Object[]{chatId, author, emoji, time});
    }

    /** Other people's reactions to these messages: message id to {author, emoji} pairs, oldest first. */
    Map<String, List<String[]>> reactions(List<String> chatIds) {
        Map<String, List<String[]>> found = new HashMap<>();
        if (chatIds.isEmpty()) return found;
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < chatIds.size(); i++) marks.append(i == 0 ? "?" : ",?");
        try (android.database.Cursor c = getReadableDatabase().rawQuery("SELECT chat, author, emoji FROM reaction WHERE chat IN ("
                + marks + ") ORDER BY time", chatIds.toArray(new String[0]))) {
            while (c.moveToNext()) found.computeIfAbsent(c.getString(0), k -> new ArrayList<>()).add(new String[]{c.getString(1), c.getString(2)});
        }
        return found;
    }

    private void upgradeTo9(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE read_mark (net TEXT NOT NULL, peer TEXT NOT NULL, ch INTEGER NOT NULL, time INTEGER NOT NULL, "
                + "PRIMARY KEY(net,peer,ch))");
        db.execSQL("INSERT OR REPLACE INTO read_mark(net,peer,ch,time) SELECT net, peer, CASE WHEN peer='*' THEN ch ELSE 0 END, MAX(time) "
                + "FROM chat GROUP BY net, peer, CASE WHEN peer='*' THEN ch ELSE 0 END");
    }

    private static int markChannel(String peer, int channel) { return RadioPackets.BROADCAST.equals(peer) ? channel : 0; }

    /** Time up to which the conversation was read (0 = never opened). */
    long readMark(Wire.Network net, String peer, int channel) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT time FROM read_mark WHERE net=? AND peer=? AND ch=?",
                new String[]{net.name(), peer, Integer.toString(markChannel(peer, channel))})) {
            return c.moveToFirst() ? c.getLong(0) : 0L;
        }
    }

    /** Moves the read mark forward (never back). Returns whether it moved. */
    boolean markRead(Wire.Network net, String peer, int channel, long time) {
        if (time <= readMark(net, peer, channel)) return false;
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO read_mark(net,peer,ch,time) VALUES (?,?,?,?)",
                new Object[]{net.name(), peer, markChannel(peer, channel), time});
        return true;
    }

    /** Unread received messages per conversation of a network, keyed "peer:channel" (channel 0 for private ones). */
    java.util.Map<String, Integer> unreadCounts(Wire.Network net) {
        java.util.Map<String, Integer> out = new java.util.HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT c.peer, CASE WHEN c.peer='*' THEN c.ch ELSE 0 END AS k, COUNT(*) "
                + "FROM chat c LEFT JOIN read_mark r ON r.net=c.net AND r.peer=c.peer AND r.ch=(CASE WHEN c.peer='*' THEN c.ch ELSE 0 END) "
                + "WHERE c.net=? AND c.sent=0 AND c.time>IFNULL(r.time,0) GROUP BY c.peer, k", new String[]{net.name()})) {
            while (c.moveToNext()) out.put(c.getString(0) + ":" + c.getInt(1), c.getInt(2));
        }
        return out;
    }

    /** Records that a node runs Mesh Unity; written at most once an hour per node. */
    void appSeen(Wire.Network net, String id, long now) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO contact(net,id) VALUES (?,?)", new Object[]{net.name(), id});
        db.execSQL("UPDATE contact SET app_seen=? WHERE net=? AND id=? AND app_seen<?", new Object[]{now, net.name(), id, now - 3_600_000L});
    }

    void invited(Wire.Network net, String id, long now) {
        ContentValues values = new ContentValues();
        values.put("invited", now);
        contact(net, id, values);
    }

    /** Per "NET:id": {when last seen using Mesh Unity, when invited}, for nodes with either. */
    java.util.Map<String, long[]> platforms() {
        java.util.Map<String, long[]> out = new java.util.HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT net,id,app_seen,invited FROM contact WHERE app_seen>0 OR invited>0", null)) {
            while (c.moveToNext()) out.put(c.getString(0) + ":" + c.getString(1), new long[]{c.getLong(2), c.getLong(3)});
        }
        return out;
    }

    void flag(String id, int mask, boolean on) {
        getWritableDatabase().execSQL(on ? "UPDATE chat SET flags=flags|? WHERE id=?" : "UPDATE chat SET flags=flags&~? WHERE id=?",
                new Object[]{mask, id});
    }

    void react(String id, String emoji) {
        getWritableDatabase().execSQL("UPDATE chat SET reaction=? WHERE id=?", new Object[]{emoji, id});
    }

    void route(String id, String route) {
        getWritableDatabase().execSQL("UPDATE chat SET route=? WHERE id=?", new Object[]{route, id});
    }

    private void upgradeTo2(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE chat ADD COLUMN hops INTEGER NOT NULL DEFAULT -1");
        db.execSQL("ALTER TABLE chat ADD COLUMN delivery INTEGER NOT NULL DEFAULT 0");
        db.execSQL("UPDATE chat SET delivery=2 WHERE sent=1 AND state IN ('Confirmada pelo rádio de destino','Recebida pelo app')"); // chave interna
        db.execSQL("UPDATE chat SET delivery=1 WHERE sent=1 AND delivery=0 AND (state LIKE 'Aceita pelo rádio%' OR state='Fragmentos aceitos pelo rádio' OR state LIKE 'Confirmada pelo rádio%')"); // chave interna
        db.execSQL("CREATE TABLE contact (net TEXT NOT NULL, id TEXT NOT NULL, own_name TEXT NOT NULL DEFAULT '', alias TEXT NOT NULL DEFAULT '', "
                + "favorite INTEGER NOT NULL DEFAULT 0, pubkey TEXT DEFAULT '', model TEXT DEFAULT '', rssi INTEGER, snr REAL, "
                + "battery INTEGER, voltage REAL, PRIMARY KEY(net,id))");
        db.execSQL("CREATE TABLE hidden (id TEXT PRIMARY KEY, time INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX chat_thread ON chat(net,peer,ch,time)");
    }

    private void upgradeTo3(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE managed_group (net TEXT NOT NULL, gid TEXT NOT NULL, ch INTEGER NOT NULL, "
                + "name TEXT NOT NULL, admin TEXT NOT NULL, owner TEXT NOT NULL, state INTEGER NOT NULL, "
                + "secret BLOB, request TEXT, PRIMARY KEY(net,gid), UNIQUE(net,ch))");
        db.execSQL("CREATE TABLE managed_member (net TEXT NOT NULL, gid TEXT NOT NULL, peer TEXT NOT NULL, "
                + "secret BLOB NOT NULL, revoked INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(net,gid,peer))");
        db.execSQL("CREATE TABLE managed_invite (net TEXT NOT NULL, gid TEXT NOT NULL, digest TEXT NOT NULL, "
                + "expires INTEGER NOT NULL, used_by TEXT, target TEXT, PRIMARY KEY(net,gid,digest))");
    }

    /** Saved contacts (Contatos) versus nodes only heard on the mesh (Contatos descobertos). */
    private void upgradeTo4(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE contact ADD COLUMN saved INTEGER NOT NULL DEFAULT 0");
        db.execSQL("INSERT OR IGNORE INTO contact(net,id) SELECT DISTINCT net, peer FROM chat WHERE peer<>'*'");
        db.execSQL("UPDATE contact SET saved=1 WHERE own_name<>'' OR alias<>'' OR favorite=1 "
                + "OR EXISTS (SELECT 1 FROM chat WHERE chat.net=contact.net AND chat.peer=contact.id)");
    }

    /**
     * Closed groups v2: roles (member, admin) and the public key pinned at admission on the owner's radio;
     * members keep the roster the owner sends them.
     */
    private void upgradeTo5(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE managed_member ADD COLUMN role INTEGER NOT NULL DEFAULT 0");
        db.execSQL("ALTER TABLE managed_member ADD COLUMN pubkey TEXT NOT NULL DEFAULT ''");
        db.execSQL("CREATE TABLE managed_roster (net TEXT NOT NULL, gid TEXT NOT NULL, peer TEXT NOT NULL, "
                + "role INTEGER NOT NULL, PRIMARY KEY(net,gid,peer))");
    }

    /** The public key the radio reported for a node, lowercase hex, or "" when unknown. */
    String publicKey(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT pubkey FROM contact WHERE net=? AND id=?", new String[]{net.name(), id})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getString(0).toLowerCase(java.util.Locale.ROOT) : "";
        }
    }

    /** Hops between the own radio and a node (0 = heard directly), or -1 when unknown. */
    int hops(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT hops FROM contact WHERE net=? AND id=?", new String[]{net.name(), id})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getInt(0) : -1;
        }
    }

    /** Lowest SNR among nodes heard directly (0 hops) since {@code since}, or null without such a node. */
    Float weakestNeighbourSnr(Wire.Network net, long since) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT MIN(c.snr) FROM contact c JOIN node n ON n.net=c.net AND n.id=c.id "
                + "WHERE c.net=? AND c.hops=0 AND c.snr IS NOT NULL AND n.heard>=?", new String[]{net.name(), Long.toString(since)})) {
            return c.moveToFirst() && !c.isNull(0) ? c.getFloat(0) : null;
        }
    }
    /** "Limpar banco de dados de nós": forgets every node of a network that is not a saved contact. Conversations stay. */
    int forgetDiscovered(Wire.Network net) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            int removed = db.delete("node", "net=? AND id NOT IN (SELECT id FROM contact WHERE net=? AND saved=1)",
                    new String[]{net.name(), net.name()});
            db.delete("contact", "net=? AND saved=0", new String[]{net.name()});
            db.setTransactionSuccessful();
            return removed;
        } finally { db.endTransaction(); }
    }

    void save(Wire.Network net, String id, boolean saved) {
        ContentValues values = new ContentValues();
        values.put("saved", saved ? 1 : 0);
        contact(net, id, values);
    }

    int restoredGroupChannel(Wire.Network net, String key) {
        SQLiteDatabase db = getWritableDatabase();
        try (Cursor row = db.rawQuery("SELECT ch FROM managed_group WHERE net=? AND gid=?", new String[]{net.name(), key})) {
            if (row.moveToFirst()) return row.getInt(0);
        }
        db.execSQL("INSERT INTO managed_group(net,gid,ch,name,admin,owner,state) VALUES (?,?,"
                        + "(SELECT MAX(255,COALESCE(MAX(ch),0))+1 FROM managed_group WHERE net=?),?,'','',?)",
                new Object[]{net.name(), key, net.name(), Text.get(R.string.link_history_group, key.substring(0, 6)), ManagedGroups.ARCHIVE});
        try (Cursor row = db.rawQuery("SELECT ch FROM managed_group WHERE net=? AND gid=?", new String[]{net.name(), key})) {
            if (!row.moveToFirst()) throw new IllegalStateException(Text.get(R.string.link_group_not_found));
            return row.getInt(0);
        }
    }

    boolean put(Chat chat) {
        if (isHidden(chat.id)) return false;
        ContentValues v = new ContentValues();
        v.put("id", chat.id); v.put("net", chat.net.name()); v.put("peer", chat.peer); v.put("ch", chat.channel);
        v.put("author", chat.author); v.put("body", chat.body); v.put("audio", chat.audio);
        v.put("sent", chat.outgoing ? 1 : 0); v.put("time", chat.time); v.put("state", chat.state);
        v.put("group_key", chat.group); v.put("packet", chat.packet);
        v.put("hops", chat.hops); v.put("delivery", chat.delivery);
        if (chat.rssi != null) v.put("rssi", chat.rssi);
        if (chat.snr != null && Float.isFinite(chat.snr)) v.put("snr", chat.snr);
        v.put("flags", chat.flags); v.put("reaction", chat.reaction); v.put("route", chat.route);
        return getWritableDatabase().insertWithOnConflict("chat", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    interface IncomingListener { void incoming(Chat chat); }

    IncomingListener incomingListener;

    /** Stores a message that arrived from the mesh and reports it once, so backups never raise notifications. */
    boolean putIncoming(Chat chat) {
        boolean saved = put(chat);
        if (saved && !chat.outgoing && incomingListener != null) incomingListener.incoming(chat);
        return saved;
    }

    String label(Wire.Network net, String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT IFNULL(c.alias,''),IFNULL(c.own_name,''),IFNULL(n.name,'') "
                + "FROM (SELECT ? AS net, ? AS id) k LEFT JOIN node n ON n.net=k.net AND n.id=k.id "
                + "LEFT JOIN contact c ON c.net=k.net AND c.id=k.id", new String[]{net.name(), id})) {
            if (c.moveToFirst()) for (int i = 0; i < 3; i++) if (!c.getString(i).isEmpty()) return c.getString(i);
        }
        return id;
    }

    void queue(Chat chat, List<Job> jobs) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            put(chat);
            for (Job job : jobs) enqueue(job);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void enqueue(Job job) {
        ContentValues v = new ContentValues();
        v.put("id", job.id); v.put("net", job.net.name()); v.put("peer", job.peer); v.put("ch", job.channel);
        v.put("self", job.self); v.put("port", job.port); v.put("payload", job.payload);
        v.put("mode", job.mode); v.put("tries", job.tries); v.put("max_tries", job.maxTries);
        v.put("period", job.period); v.put("due", job.due);
        getWritableDatabase().insertWithOnConflict("job", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    List<Job> due(Wire.Network network, String self) {
        List<Job> jobs = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT " + Query.JOB
                + " FROM job WHERE done=0 AND due<=? AND net=? AND self=? ORDER BY due LIMIT 32", new String[]{Long.toString(System.currentTimeMillis()), network.name(), self})) {
            while (c.moveToNext()) jobs.add(new Job(c.getString(0), Wire.Network.valueOf(c.getString(1)), c.getString(2),
                    c.getInt(3), c.getString(4), c.getInt(5), c.getBlob(6), c.getInt(7), c.getInt(8),
                    c.getInt(9), c.getLong(10), c.getLong(11)));
        }
        return jobs;
    }

    void retry(Job job, long due) {
        getWritableDatabase().execSQL("UPDATE job SET tries=tries+1,due=? WHERE id=? AND peer=? AND done=0", new Object[]{due, job.id, job.peer});
    }

    void defer(Job job, long due) {
        getWritableDatabase().execSQL("UPDATE job SET due=MAX(due,?) WHERE id=? AND peer=? AND done=0",
                new Object[]{due, job.id, job.peer});
    }

    void failure(Job job) {
        getWritableDatabase().execSQL("UPDATE job SET done=1 WHERE id=? AND peer=? AND done=0", new Object[]{job.id, job.peer});
        status(job.id, job.mode == SEND_ONCE ? "Envio sem confirmação" : "Tentativas encerradas • sem confirmação"); // chave interna
    }

    void success(Job job, String state) {
        getWritableDatabase().execSQL("UPDATE job SET done=1 WHERE id=? AND peer=?", new Object[]{job.id, job.peer});
        status(job.id, state);
    }

    boolean receipt(String id, String peer, Wire.Network network, String self, long now) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            boolean channel;
            try (Cursor c = db.rawQuery("SELECT sent,peer,group_key FROM chat WHERE id=? AND net=? AND author=?",
                    new String[]{id, network.name(), self})) {
                if (!c.moveToFirst() || c.getInt(0) == 0) return false;
                channel = RadioPackets.BROADCAST.equals(c.getString(1)) && c.getString(2).isEmpty();
                if (channel) {
                    // Plain channel text: the nodes online at sending were expected; any other app that received it also counts.
                    try (Cursor seen = db.rawQuery("SELECT time FROM receipt WHERE id=? AND peer=?", new String[]{id, peer})) {
                        if (seen.moveToFirst() && seen.getLong(0) > 0) return false;
                    }
                } else if (c.getString(2).isEmpty()) {
                    if (!peer.equals(c.getString(1))) return false;
                    try (Cursor job = db.rawQuery("SELECT mode FROM job WHERE id=? AND peer=?", new String[]{id, peer})) {
                        if (!job.moveToFirst() || job.getInt(0) != APPLICATION) return false;
                    }
                    db.execSQL("UPDATE job SET done=1 WHERE id=? AND peer=?", new Object[]{id, peer});
                    status(id, "Recebida pelo app"); // chave interna
                    markDelivery(id, 2, -1);
                } else {
                    try (Cursor member = db.rawQuery("SELECT 1 FROM receipt WHERE id=? AND peer=?", new String[]{id, peer})) {
                        if (!member.moveToFirst()) return false;
                    }
                }
            }
            db.execSQL("INSERT OR REPLACE INTO receipt (id,peer,time) VALUES (?,?,?)", new Object[]{id, peer, now});
            if (channel) {
                int[] count = receiptCount(id);
                status(id, "Recebida por " + count[0] + " de " + count[1]); // chave interna
                if (count[0] >= count[1]) markDelivery(id, 2, -1);
            } else if (allConfirmed(id)) {
                db.execSQL("UPDATE job SET done=1 WHERE id=?", new Object[]{id});
                markDelivery(id, 2, -1);
            }
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    void expect(String id, String peer) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO receipt (id,peer,time) VALUES (?,?,0)", new Object[]{id, peer});
    }

    List<String> receipts(String id, boolean received) {
        List<String> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT peer FROM receipt WHERE id=? AND "
                + (received ? "time>0" : "time=0") + " ORDER BY peer", new String[]{id})) {
            while (cursor.moveToNext()) result.add(cursor.getString(0));
        }
        return result;
    }

    void status(String id, String state) {
        getWritableDatabase().execSQL("UPDATE chat SET state=? WHERE id=?", new Object[]{state, id});
    }

    List<Chat> recent(Wire.Network net, String peer, int channel) {
        String filter = RadioPackets.BROADCAST.equals(peer) ? "ch=?" : "? IS NOT NULL";
        return findChat(Query.CHAT_SUMMARY, "net=? AND peer=? AND " + filter,
                new String[]{net.name(), peer, Integer.toString(channel)}, 100);
    }

    List<Chat> history(Wire.Network network, String group, long since, int limit) {
        return findChat("net=? AND group_key=? AND packet IS NOT NULL AND time>=?",
                new String[]{network.name(), group, Long.toString(since)}, limit);
    }

    private List<Chat> findChat(String where, String[] args, int limit) {
        return findChat(Query.CHAT, where, args, limit);
    }

    private List<Chat> findChat(String projection, String where, String[] args, int limit) {
        List<Chat> rows = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT " + projection + " FROM chat WHERE " + where
                + " ORDER BY time DESC LIMIT " + limit, args)) {
            while (c.moveToNext()) rows.add(new Chat(c.getString(0), Wire.Network.valueOf(c.getString(1)), c.getString(2),
                    c.getInt(3), c.getString(4), c.getString(5), c.isNull(6) ? null : c.getBlob(6), c.getInt(7) != 0,
                    c.getLong(8), c.getString(9), c.getString(10), c.isNull(11) ? null : c.getBlob(11), c.getInt(12), c.getInt(13),
                    c.isNull(14) ? null : c.getInt(14), c.isNull(15) ? null : c.getFloat(15), c.getInt(16),
                    orEmpty(c.getString(17)), orEmpty(c.getString(18)), c.getLong(19)));
        }
        return rows;
    }

    void node(Node node) {
        ContentValues v = new ContentValues();
        v.put("net", node.net.name()); v.put("id", node.id); v.put("name", node.name);
        v.put("heard", node.heard); v.put("pos", node.positionTime);
        if (node.hasPosition()) { v.put("lat", node.lat); v.put("lon", node.lon); }
        SQLiteDatabase db = getWritableDatabase();
        if (db.insertWithOnConflict("node", null, v, SQLiteDatabase.CONFLICT_IGNORE) == -1) {
            db.execSQL("UPDATE node SET name=CASE WHEN ?='' THEN name ELSE ? END, heard=MAX(heard,?) WHERE net=? AND id=?",
                    new Object[]{node.name, node.name, node.heard, node.net.name(), node.id});
            if (node.hasPosition()) db.execSQL("UPDATE node SET lat=?,lon=?,pos=? WHERE net=? AND id=? AND pos<=?",
                    new Object[]{node.lat, node.lon, node.positionTime, node.net.name(), node.id, node.positionTime});
        }
    }

    Chat chat(String id) {
        List<Chat> matches = findChat("id=?", new String[]{id}, 1);
        return matches.isEmpty() ? null : matches.get(0);
    }

    void updateVoice(String id, byte[] audio, String status, int hops) {
        getWritableDatabase().execSQL("UPDATE chat SET audio=?,state=?,hops=? WHERE id=? AND sent=0",
                new Object[]{audio, status, hops, id});
    }

    boolean voiceReceipt(String id, String peer, Wire.Network net, String self, int hops) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Chat chat = chat(id);
            if (chat == null || !chat.outgoing || chat.audio == null || chat.net != net || !chat.author.equals(self)
                    || chat.state.equals("Envio cancelado") || chat.state.equals("Substituída por nova tentativa")) return false; // chave interna
            boolean group = RadioPackets.BROADCAST.equals(chat.peer);
            if (group) {
                try (Cursor c = db.rawQuery("SELECT 1 FROM receipt WHERE id=? AND peer=?", new String[]{id, peer})) {
                    if (!c.moveToFirst()) return false;
                }
            } else if (!chat.peer.equals(peer)) return false;
            db.execSQL("INSERT OR REPLACE INTO receipt VALUES (?,?,?)", new Object[]{id, peer, System.currentTimeMillis()});
            boolean all = allConfirmed(id);
            markDelivery(id, all ? 2 : 1, hops);
            String what = "Imagem".equals(chat.body) ? "Imagem entregue" : "Áudio entregue"; // chave interna
            if (all) status(id, what + (group ? " aos membros cadastrados" : " no destino")); // chave interna
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }

    void interruptVoices() {
        getWritableDatabase().execSQL("UPDATE chat SET state='Envio de voz interrompido' WHERE sent=1 AND audio IS NOT NULL "
                + "AND delivery<2 AND (state LIKE 'Enviando voz%' OR state LIKE 'Voz na fila%' OR state LIKE '%aguardando confirmação do áudio%' OR state LIKE 'Enviando imagem%' OR state LIKE 'Imagem na fila%' OR state LIKE '%aguardando confirmação da imagem%')"); // chave interna
        getWritableDatabase().execSQL("UPDATE chat SET state='Voz incompleta' WHERE sent=0 AND audio IS NULL AND state LIKE 'Recebendo voz%'");
    }

    void markDelivery(String id, int level, int hops) { markDelivery(id, level, hops, null, null, null); }

    /**
     * Raises the delivery level. At the first confirmation (level 2) it also keeps when it came and, for a sent
     * message, the signal and relays of the packet that confirmed it.
     */
    void markDelivery(String id, int level, int hops, Integer rssi, Float snr, String route) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE chat SET delivery=MAX(delivery,?),hops=CASE WHEN ?>=0 THEN ? ELSE hops END WHERE id=?",
                new Object[]{level, hops, hops, id});
        if (level < 2) return;
        db.execSQL("UPDATE chat SET acked=? WHERE id=? AND acked=0", new Object[]{System.currentTimeMillis(), id});
        if (rssi != null || snr != null || (route != null && !route.isEmpty())) {
            db.execSQL("UPDATE chat SET rssi=COALESCE(?,rssi),snr=COALESCE(?,snr),route=CASE WHEN ?<>'' THEN ? ELSE route END "
                    + "WHERE id=? AND sent=1", new Object[]{rssi, snr, route == null ? "" : route, route == null ? "" : route, id});
        }
    }

    /** Tries made and allowed for a sent message, or null when it has no delivery job. */
    int[] tries(String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT MAX(tries),MAX(max_tries) FROM job WHERE id=?", new String[]{id})) {
            return c.moveToFirst() && !c.isNull(0) ? new int[]{c.getInt(0), c.getInt(1)} : null;
        }
    }

    /** {confirmed, expected or confirmed}: receipts received, and everyone that was expected or answered. */
    int[] receiptCount(String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT SUM(CASE WHEN time>0 THEN 1 ELSE 0 END),COUNT(*) FROM receipt WHERE id=?", new String[]{id})) {
            return c.moveToFirst() ? new int[]{c.getInt(0), c.getInt(1)} : new int[]{0, 0};
        }
    }

    boolean allConfirmed(String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*),SUM(CASE WHEN time=0 THEN 1 ELSE 0 END) FROM receipt WHERE id=?", new String[]{id})) {
            return c.moveToFirst() && c.getInt(0) > 0 && c.getInt(1) == 0;
        }
    }

    boolean retryChat(String id) {
        ContentValues pending = new ContentValues();
        pending.put("done", 0); pending.put("tries", 0); pending.put("due", System.currentTimeMillis());
        boolean queued = getWritableDatabase().update("job", pending, "id=? AND done=1", new String[]{id}) > 0;
        if (queued) status(id, "Na fila • nova tentativa"); // chave interna
        return queued;
    }

    boolean isHidden(String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM hidden WHERE id=?", new String[]{id})) {
            return c.moveToFirst();
        }
    }

    void deleteChats(List<String> ids) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (String id : ids) {
                String[] row = {id};
                db.execSQL("INSERT OR REPLACE INTO hidden VALUES (?,?)", new Object[]{id, System.currentTimeMillis()});
                db.delete("job", "id=?", row);
                db.delete("receipt", "id=?", row);
                db.delete("reaction", "chat=?", row);
                db.delete("chat", "id=?", row);
            }
            db.execSQL("DELETE FROM hidden WHERE time<?", new Object[]{System.currentTimeMillis() - 7L * 86_400_000});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    List<String> threadIds(Wire.Network net, String peer, int channel) {
        ArrayList<String> ids = new ArrayList<>();
        boolean group = RadioPackets.BROADCAST.equals(peer);
        String where = group ? "net=? AND peer=? AND ch=?" : "net=? AND peer=?";
        String[] args = group ? new String[]{net.name(), peer, Integer.toString(channel)} : new String[]{net.name(), peer};
        try (Cursor c = getReadableDatabase().query("chat", new String[]{"id"}, where, args, null, null, null)) {
            while (c.moveToNext()) ids.add(c.getString(0));
        }
        return ids;
    }

    static final class ThreadRow {
        final String peer, text;
        final int channel;
        final long time;
        ThreadRow(String peer, String text, int channel, long time) {
            this.peer = peer; this.text = text; this.channel = channel; this.time = time;
        }
    }

    List<ThreadRow> threads(Wire.Network net) {
        ArrayList<ThreadRow> rows = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT peer, body, ch, MAX(time) AS time FROM chat WHERE net=? "
                + "GROUP BY peer, CASE WHEN peer='*' THEN ch ELSE 0 END ORDER BY time DESC LIMIT 250",
                new String[]{net.name()})) {
            while (c.moveToNext()) rows.add(new ThreadRow(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3)));
        }
        return rows;
    }

    void contact(Wire.Network net, String id, ContentValues values) {
        String[] args = {net.name(), id};
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO contact(net,id) VALUES (?,?)", args);
        if (values.size() != 0) db.update("contact", values, "net=? AND id=?", args);
    }

    void restoreContact(Node node, ContentValues fields) {
        node(node);
        ContentValues missing = new ContentValues(fields);
        try (Cursor c = getReadableDatabase().query("contact", null, "net=? AND id=?",
                new String[]{node.net.name(), node.id}, null, null, null)) {
            if (c.moveToFirst()) for (String column : fields.keySet()) {
                int index = c.getColumnIndexOrThrow(column);
                if (!c.isNull(index) && !c.getString(index).isEmpty() && !column.equals("favorite") && !column.equals("saved")) missing.remove(column);
            }
        }
        contact(node.net, node.id, missing);
    }

    List<Node> nodes() {
        List<Node> nodes = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT n.net,n.id,n.name,n.lat,n.lon,n.heard,n.pos,"
                + "c.own_name,c.alias,c.favorite,c.pubkey,c.model,c.rssi,c.snr,c.battery,c.voltage,c.saved,c.kind,c.hops "
                + "FROM node n LEFT JOIN contact c ON n.net=c.net AND n.id=c.id "
                + "ORDER BY c.favorite DESC,n.heard DESC LIMIT 2000", null)) {
            while (c.moveToNext()) nodes.add(new Node(Wire.Network.valueOf(c.getString(0)), c.getString(1), c.getString(2),
                    c.isNull(3) ? Double.NaN : c.getDouble(3), c.isNull(4) ? Double.NaN : c.getDouble(4), c.getLong(5), c.getLong(6),
                    orEmpty(c.getString(7)), orEmpty(c.getString(8)), c.getInt(9) != 0, orEmpty(c.getString(10)), orEmpty(c.getString(11)),
                    c.isNull(12) ? null : c.getInt(12), c.isNull(13) ? null : c.getFloat(13),
                    c.isNull(14) ? null : c.getInt(14), c.isNull(15) ? null : c.getDouble(15), !c.isNull(16) && c.getInt(16) != 0,
                    c.isNull(17) ? KIND_CLIENT : c.getInt(17), c.isNull(18) ? -1 : c.getInt(18)));
        }
        return nodes;
    }

    private static String orEmpty(String value) { return value == null ? "" : value; }

    void export(JsonWriter json, boolean contacts) throws IOException {
        json.beginObject().name("format").value(1);
        if (contacts) exportContacts(json); else exportMessages(json);
        json.endObject();
    }

    /** "contacts": [...] inside an open backup object. */
    void exportContacts(JsonWriter json) throws IOException {
        {
            json.name("contacts").beginArray();
            Map<String, String> notes = new HashMap<>();
            try (Cursor c = getReadableDatabase().rawQuery("SELECT net,id,notes FROM contact WHERE notes<>''", null)) {
                while (c.moveToNext()) notes.put(c.getString(0) + ":" + c.getString(1), c.getString(2));
            }
            for (Node node : nodes()) {
                json.beginObject().name("network").value(node.net.name()).name("id").value(node.id)
                        .name("publicName").value(node.name).name("name").value(node.ownName).name("alias").value(node.alias)
                        .name("favorite").value(node.favorite).name("saved").value(node.saved).name("publicKey").value(node.publicKey).name("device").value(node.model)
                        .name("lastHeard").value(node.heard);
                if (node.hasPosition()) json.name("latitude").value(node.lat).name("longitude").value(node.lon);
                String note = notes.get(node.net.name() + ":" + node.id);
                if (note != null) json.name("notes").value(note);
                json.endObject();
            }
            json.endArray();
        }
    }

    /** "messages": [...] inside an open backup object. */
    void exportMessages(JsonWriter json) throws IOException {
        {
            json.name("messages").beginArray();
            try (Cursor c = getReadableDatabase().rawQuery("SELECT "+Query.CHAT+" FROM chat ORDER BY time", null)) {
                while (c.moveToNext()) {
                    json.beginObject().name("id").value(c.getString(0)).name("network").value(c.getString(1))
                            .name("peer").value(c.getString(2)).name("channel").value(c.getInt(3)).name("author").value(c.getString(4))
                            .name("text").value(c.getString(5)).name("outgoing").value(c.getInt(7) != 0)
                            .name("time").value(c.getLong(8)).name("state").value(c.getString(9))
                            .name("hops").value(c.getInt(12)).name("delivery").value(c.getInt(13));
                    if (!c.getString(10).isEmpty()) json.name("group").value(c.getString(10));
                    if (!c.isNull(6)) {
                        byte[] audio = c.getBlob(6);
                        json.name(AudioDecClip.matches(audio) ? "audioDecBase64" : LyraClip.matches(audio) ? "lyraBase64" : MimiClip.matches(audio) ? "mimiBase64" : Codec2Clip.matches(audio) ? "codec2Base64" : ImageClip.matches(audio) ? "imageBase64" : "amrBase64")
                                .value(java.util.Base64.getEncoder().encodeToString(audio));
                    }
                    json.endObject();
                }
            }
            json.endArray();
        }
    }

    static final class Node {
        final Wire.Network net;
        final String id, name, ownName, alias, publicKey, model;
        final double lat, lon;
        final long heard, positionTime;
        final boolean favorite, saved;
        final Integer rssi, battery;
        final Float snr;
        final Double voltage;
        /** {@link #KIND_CLIENT}, {@link #KIND_ROUTER} or {@link #KIND_TRACKER}. */
        final int kind;
        /** Hops between this node and the own radio (0 = heard directly), or -1 when unknown. */
        final int hops;

        Node(Wire.Network net, String id, String name, double lat, double lon, long heard, long positionTime) {
            this(net,id,name,lat,lon,heard,positionTime,"","",false,"","",null,null,null,null,false);
        }

        Node(Wire.Network net, String id, String name, double lat, double lon, long heard, long positionTime,
             String ownName, String alias, boolean favorite, String publicKey, String model, Integer rssi,
             Float snr, Integer battery, Double voltage, boolean saved) {
            this(net, id, name, lat, lon, heard, positionTime, ownName, alias, favorite, publicKey, model, rssi, snr,
                    battery, voltage, saved, KIND_CLIENT, -1);
        }

        Node(Wire.Network net, String id, String name, double lat, double lon, long heard, long positionTime,
             String ownName, String alias, boolean favorite, String publicKey, String model, Integer rssi,
             Float snr, Integer battery, Double voltage, boolean saved, int kind, int hops) {
            this.net = net; this.id = id; this.name = name; this.lat = lat; this.lon = lon;
            this.heard = heard; this.positionTime = positionTime; this.ownName = ownName; this.alias = alias;
            this.favorite = favorite; this.publicKey = publicKey; this.model = model; this.rssi = rssi;
            this.snr = snr; this.battery = battery; this.voltage = voltage;
            this.saved = saved; this.kind = kind; this.hops = hops;
        }

        String label() { return !alias.isEmpty() ? alias : !ownName.isEmpty() ? ownName : name.isEmpty() ? id : name; }

        boolean hasPosition() { return Math.abs(lat) <= 90 && Math.abs(lon) <= 180; }
    }

    static final class Chat {
        final String id, peer, author, body, state, group;
        final Wire.Network net;
        final int channel, hops, delivery;
        final byte[] audio, packet;
        final long time;
        final boolean outgoing;
        /** Signal of the received packet; null for sent messages and when the radio did not report it. */
        final Integer rssi;
        final Float snr;
        /** {@link #PINNED} and {@link #FAVORITE}. */
        final int flags;
        final String reaction;
        /**
         * Relays the message went through, from the sender towards the receiver, separated by commas. A token is
         * a full node id, "p:xx" (MeshCore path hash = first bytes of the relay's key) or "s:xx" (Meshtastic
         * relay_node = last byte of the relay's node number).
         */
        final String route;
        /** When the sent message was confirmed (0 = not yet). */
        final long acked;

        Chat(String id, Wire.Network net, String peer, int channel, String author, String body, byte[] audio,
             boolean outgoing, long time, String state, String group, byte[] packet) {
            this(id,net,peer,channel,author,body,audio,outgoing,time,state,group,packet,-1,0);
        }

        Chat(String id, Wire.Network net, String peer, int channel, String author, String body, byte[] audio,
             boolean outgoing, long time, String state, String group, byte[] packet, int hops, int delivery) {
            this(id, net, peer, channel, author, body, audio, outgoing, time, state, group, packet, hops, delivery,
                    null, null, 0, "", "", 0);
        }

        Chat(String id, Wire.Network net, String peer, int channel, String author, String body, byte[] audio,
             boolean outgoing, long time, String state, String group, byte[] packet, int hops, int delivery,
             Integer rssi, Float snr, int flags, String reaction, String route, long acked) {
            this.id = id; this.net = net; this.peer = peer; this.channel = channel; this.author = author;
            this.body = body; this.audio = audio; this.outgoing = outgoing; this.time = time;
            this.state = state; this.group = group; this.packet = packet; this.hops = hops; this.delivery = delivery;
            this.rssi = rssi; this.snr = snr; this.flags = flags;
            this.reaction = reaction == null ? "" : reaction; this.route = route == null ? "" : route;
            this.acked = acked;
        }

        /** The same message with the signal and path of the packet that brought it. */
        Chat received(Integer rssi, Float snr, String route) {
            return new Chat(id, net, peer, channel, author, body, audio, outgoing, time, state, group, packet, hops,
                    delivery, rssi, snr, flags, reaction, route, acked);
        }

        boolean pinned() { return (flags & PINNED) != 0; }
        boolean favorite() { return (flags & FAVORITE) != 0; }
    }

    static final class Job {
        final String id, peer, self;
        final Wire.Network net;
        final int channel, port, mode, tries, maxTries;
        final byte[] payload;
        final long period, due;

        Job(String id, Wire.Network net, String peer, int channel, String self, int port, byte[] payload, int mode,
            int tries, int maxTries, long period, long due) {
            this.id = id; this.net = net; this.peer = peer; this.channel = channel; this.self = self;
            this.port = port; this.payload = payload; this.mode = mode; this.tries = tries;
            this.maxTries = maxTries; this.period = period; this.due = due;
        }
    }
}
