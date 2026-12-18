// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class BackupJson {
    /** Backup categories: app settings, radio presets, contacts, conversations and closed groups. */
    static final String SETTINGS = "settings", PRESETS = "presets", PRESETS_MT = "presets:MESHTASTIC", PRESETS_MC = "presets:MESHCORE", CONTACTS = "contacts", MESSAGES = "messages", GROUPS = "groups";
    private static final int MAX_PREFERENCES = 2000;

    /** Category of a saved preference, or null for values that never leave the phone (paired radios, caches, prompts). */
    static String category(String key) {
        if (key.length() > 200) return null;
        if (key.startsWith("roster:")) return GROUPS;
        int colon = key.indexOf(':');
        String radio = colon > 0 ? key.substring(0, colon) : "";
        if (radio.equals("MESHTASTIC") || radio.equals("MESHCORE")) {
            String name = key.substring(colon + 1);
            if (name.equals("bridge")) return SETTINGS;
            if (name.startsWith("group:")) return GROUPS;
            if (name.startsWith("custom:") || name.startsWith("battery-") || name.startsWith("battery@") || name.startsWith("gps-") || name.startsWith("hop-")
                    || name.startsWith("wake-") || name.equals("power-profile") || name.equals("hw-force") || name.equals("restore") || name.equals("telemetry-minutes") || name.equals("relay-voice")) return PRESETS + ":" + radio;
            return null;
        }
        // Gateway answers waiting for a reply and the relayed count belong to this phone only.
        if (key.startsWith("gwreply:") || key.equals("gw-relayed")) return null;
        // The charts' history in Conexões describes this phone's radios over the last day only.
        if (key.startsWith("usage-history:")) return null;
        // The key of the copy in the shared storage and its state belong to this install.
        if (key.startsWith("mirror-")) return null;
        if (key.startsWith("asked-") || key.equals("energy-per-radio") || key.equals("permissions-quiet") || key.equals("settings-tab")) return null;
        return SETTINGS;
    }

    /** Writes a format 2 backup with the chosen categories. */
    static void export(Store store, SharedPreferences prefs, JsonWriter json, Set<String> chosen) throws IOException {
        json.beginObject().name("format").value(2).name("app").value("Mesh Unity").name("created").value(System.currentTimeMillis());
        if (chosen.contains(SETTINGS) || chosen.contains(PRESETS_MT) || chosen.contains(PRESETS_MC) || chosen.contains(GROUPS)) {
            json.name("preferences").beginObject();
            for (Map.Entry<String, ?> entry : new TreeMap<>(prefs.getAll()).entrySet()) {
                String category = category(entry.getKey());
                if (category == null || !chosen.contains(category)) continue;
                Object value = entry.getValue();
                if (value instanceof Boolean) json.name("b:" + entry.getKey()).value((Boolean) value);
                else if (value instanceof Integer) json.name("i:" + entry.getKey()).value((Integer) value);
                else if (value instanceof Long) json.name("l:" + entry.getKey()).value((Long) value);
                else if (value instanceof Float) json.name("f:" + entry.getKey()).value((Float) value);
                else if (value instanceof String) json.name("s:" + entry.getKey()).value((String) value);
            }
            json.endObject();
        }
        if (chosen.contains(GROUPS)) exportGroups(store.getReadableDatabase(), json);
        if (chosen.contains(CONTACTS)) store.exportContacts(json);
        if (chosen.contains(MESSAGES)) store.exportMessages(json);
        json.endObject();
    }

    /** Categories present in a backup file (format 1 files hold only contacts or only conversations). */
    static Set<String> sections(InputStream input) throws IOException {
        Set<String> found = new LinkedHashSet<>();
        try (JsonReader json = new JsonReader(new InputStreamReader(new BackupInput(input, Integer.MAX_VALUE - 1), StandardCharsets.UTF_8))) {
            int format = -1;
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (field.equals("format")) { format = json.nextInt(); continue; }
                if (field.equals("preferences")) {
                    json.beginObject();
                    while (json.hasNext()) {
                        String name = json.nextName();
                        String category = name.length() > 2 ? category(name.substring(2)) : null;
                        if (category != null) found.add(category);
                        json.skipValue();
                    }
                    json.endObject();
                    continue;
                }
                if (field.equals(CONTACTS) || field.equals(MESSAGES) || field.equals(GROUPS)) found.add(field);
                json.skipValue();
            }
            json.endObject();
            if (format != 1 && format != 2) throw new IOException(Text.get(R.string.link_backup_incompatible));
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            throw new IOException(Text.get(R.string.link_backup_not_backup), invalid);
        }
        return found;
    }

    /**
     * Restores the chosen categories. Database parts go in one transaction; preferences are written only after it
     * succeeds. Returns how many items of each category were processed.
     */
    static Map<String, Integer> restore(Store store, SharedPreferences prefs, InputStream input, Set<String> wanted) throws IOException {
        SQLiteDatabase database = store.getWritableDatabase();
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Object> preferences = new LinkedHashMap<>();
        database.beginTransaction();
        BackupInput bounded = new BackupInput(input, 256 * 1024);
        try (JsonReader json = new JsonReader(new InputStreamReader(bounded, StandardCharsets.UTF_8))) {
            int format = -1;
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (field.equals("format")) format = json.nextInt();
                else if (field.equals("preferences") && (wanted.contains(SETTINGS) || wanted.contains(PRESETS_MT) || wanted.contains(PRESETS_MC) || wanted.contains(GROUPS))) {
                    readPreferences(json, wanted, preferences, counts);
                } else if (field.equals(GROUPS) && wanted.contains(GROUPS)) {
                    counts.merge(GROUPS, restoreGroups(database, json, bounded), Integer::sum);
                } else if ((field.equals(CONTACTS) || field.equals(MESSAGES)) && wanted.contains(field)) {
                    boolean contacts = field.equals(CONTACTS);
                    int imported = 0;
                    json.beginArray();
                    while (json.hasNext()) {
                        imported += contacts ? contact(store, json) : message(store, json);
                        bounded.nextRecord();
                    }
                    json.endArray();
                    counts.merge(field, imported, Integer::sum);
                } else if ((field.equals(CONTACTS) || field.equals(MESSAGES)) && json.peek() == JsonToken.BEGIN_ARRAY) {
                    // Not chosen: skipped one record at a time so a large history stays within the per-record limit.
                    json.beginArray();
                    while (json.hasNext()) { json.skipValue(); bounded.nextRecord(); }
                    json.endArray();
                } else json.skipValue();
                bounded.nextRecord();
            }
            json.endObject();
            if ((format != 1 && format != 2) || json.peek() != JsonToken.END_DOCUMENT) throw new IOException(Text.get(R.string.link_backup_incompatible));
            if (counts.isEmpty()) throw new IOException(Text.get(R.string.link_backup_no_categories));
            database.setTransactionSuccessful();
        } catch (IllegalArgumentException | IllegalStateException | ClassCastException invalid) {
            throw new IOException(Text.get(R.string.link_backup_invalid_data), invalid);
        } finally {
            database.endTransaction();
        }
        if (!preferences.isEmpty()) {
            SharedPreferences.Editor edit = prefs.edit();
            for (Map.Entry<String, Object> entry : preferences.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof Boolean) edit.putBoolean(entry.getKey(), (Boolean) value);
                else if (value instanceof Integer) edit.putInt(entry.getKey(), (Integer) value);
                else if (value instanceof Long) edit.putLong(entry.getKey(), (Long) value);
                else if (value instanceof Float) edit.putFloat(entry.getKey(), (Float) value);
                else edit.putString(entry.getKey(), (String) value);
            }
            edit.apply();
        }
        return counts;
    }

    private static void readPreferences(JsonReader json, Set<String> wanted, Map<String, Object> out, Map<String, Integer> counts) throws IOException {
        json.beginObject();
        while (json.hasNext()) {
            String name = json.nextName();
            String key = name.length() > 2 ? name.substring(2) : "";
            String category = key.isEmpty() ? null : category(key);
            if (category == null || !wanted.contains(category) || out.size() >= MAX_PREFERENCES) { json.skipValue(); continue; }
            switch (name.charAt(0)) {
                case 'b': out.put(key, json.nextBoolean()); break;
                case 'i': out.put(key, json.nextInt()); break;
                case 'l': out.put(key, json.nextLong()); break;
                case 'f': out.put(key, (float) json.nextDouble()); break;
                case 's': out.put(key, string(json, 8192)); break;
                default: json.skipValue(); continue;
            }
            if (!category.equals(GROUPS)) counts.merge(category, 1, Integer::sum);
        }
        json.endObject();
    }

    // ---- Closed groups: their tables, copied row by row ----

    private static final String[][] GROUP_TABLES = {
            {"managed_group", "net", "gid", "ch", "name", "admin", "owner", "state", "secret", "request"},
            {"managed_member", "net", "gid", "peer", "secret", "revoked", "role", "pubkey"},
            {"managed_roster", "net", "gid", "peer", "role"},
            {"managed_invite", "net", "gid", "digest", "expires", "used_by", "target"}};

    private static void exportGroups(SQLiteDatabase db, JsonWriter json) throws IOException {
        json.name(GROUPS).beginObject();
        for (String[] table : GROUP_TABLES) {
            json.name(table[0]).beginArray();
            String columns = String.join(",", Arrays.copyOfRange(table, 1, table.length));
            try (Cursor c = db.rawQuery("SELECT " + columns + " FROM " + table[0], null)) {
                while (c.moveToNext()) {
                    json.beginObject();
                    for (int i = 0; i < c.getColumnCount(); i++) {
                        String column = table[i + 1];
                        switch (c.getType(i)) {
                            case Cursor.FIELD_TYPE_NULL: break;
                            case Cursor.FIELD_TYPE_INTEGER: json.name(column).value(c.getLong(i)); break;
                            case Cursor.FIELD_TYPE_BLOB: json.name(column + "Base64").value(Base64.getEncoder().encodeToString(c.getBlob(i))); break;
                            default: json.name(column).value(c.getString(i));
                        }
                    }
                    json.endObject();
                }
            }
            json.endArray();
        }
        json.endObject();
    }

    /**
     * Groups already on this phone keep their local channel number; a new group gets the next free one, as when it
     * is joined. Members, roster and invites are replaced row by row.
     */
    private static int restoreGroups(SQLiteDatabase db, JsonReader json, BackupInput bounded) throws IOException {
        int groups = 0;
        json.beginObject();
        while (json.hasNext()) {
            String tableName = json.nextName();
            String[] table = null;
            for (String[] candidate : GROUP_TABLES) if (candidate[0].equals(tableName)) table = candidate;
            if (table == null) { json.skipValue(); continue; }
            json.beginArray();
            while (json.hasNext()) {
                ContentValues values = new ContentValues();
                json.beginObject();
                while (json.hasNext()) {
                    String name = json.nextName();
                    boolean blob = name.endsWith("Base64");
                    String column = blob ? name.substring(0, name.length() - 6) : name;
                    if (!Arrays.asList(table).subList(1, table.length).contains(column)) { json.skipValue(); continue; }
                    if (json.peek() == JsonToken.NULL) { json.nextNull(); continue; }
                    if (blob) values.put(column, Base64.getDecoder().decode(string(json, 4096)));
                    else if (json.peek() == JsonToken.NUMBER) values.put(column, json.nextLong());
                    else values.put(column, string(json, 1024));
                }
                json.endObject();
                bounded.nextRecord();
                String net = values.getAsString("net"), gid = values.getAsString("gid");
                if (net == null || gid == null || !(net.equals("MESHTASTIC") || net.equals("MESHCORE")) || !gid.matches("[0-9a-f]{8,16}")) {
                    throw new IOException(Text.get(R.string.link_backup_invalid_group));
                }
                if (table[0].equals("managed_group")) {
                    groups++;
                    values.remove("ch");
                    int updated = db.update("managed_group", values, "net=? AND gid=?", new String[]{net, gid});
                    if (updated == 0) {
                        try (Cursor c = db.rawQuery("SELECT MAX(255,COALESCE(MAX(ch),0))+1 FROM managed_group WHERE net=?", new String[]{net})) {
                            values.put("ch", c.moveToFirst() ? c.getInt(0) : 256);
                        }
                        db.insertOrThrow("managed_group", null, values);
                    }
                } else db.insertWithOnConflict(table[0], null, values, SQLiteDatabase.CONFLICT_REPLACE);
            }
            json.endArray();
        }
        json.endObject();
        return groups;
    }
    private static final class BackupInput extends FilterInputStream {
        private final int limit;
        private int remaining;
        BackupInput(InputStream source, int limit) { super(source); this.limit = limit; nextRecord(); }
        void nextRecord() { remaining = limit; }
        @Override public int read(byte[] bytes, int start, int size) throws IOException {
            int count = in.read(bytes, start, Math.min(size, remaining + 1));
            if (count > 0 && (remaining -= count) < 0) throw new IOException(Text.get(R.string.link_backup_record_too_big));
            return count;
        }
    }

    private static int contact(Store store, JsonReader json) throws IOException {
        String id = "", published = "", key = "", model = "", name = "", alias = "", notes = "";
        Wire.Network network = null;
        boolean favorite = false, saved = false;
        long heard = 0;
        double latitude = Double.NaN, longitude = Double.NaN;
        json.beginObject();
        while (json.hasNext()) {
            switch (json.nextName()) {
                case "network": network = Wire.Network.valueOf(json.nextString()); break;
                case "id": id = string(json, 12); break;
                case "publicName": published = string(json, 128); break;
                case "name": name = string(json, 128); break;
                case "alias": alias = string(json, 128); break;
                case "notes": notes = string(json, 2000); break;
                case "favorite": favorite = json.nextBoolean(); break;
                case "saved": saved = json.nextBoolean(); break;
                case "publicKey": key = string(json, 64); break;
                case "device": model = string(json, 128); break;
                case "lastHeard": heard = json.nextLong(); break;
                case "latitude": latitude = json.nextDouble(); break;
                case "longitude": longitude = json.nextDouble(); break;
                default: json.skipValue();
            }
        }
        json.endObject();
        if (!validNode(network, id) || !key.isEmpty() && (!key.matches("[0-9a-fA-F]{64}")
                || network == Wire.Network.MESHCORE && !key.regionMatches(true, 0, id, 0, id.length()))
                || heard < 0 || !Double.isNaN(latitude) && Math.abs(latitude) > 90
                || !Double.isNaN(longitude) && Math.abs(longitude) > 180) throw new IOException(Text.get(R.string.link_backup_invalid_contact));
        ContentValues values = new ContentValues();
        if (!name.isEmpty()) values.put("own_name", name);
        if (!alias.isEmpty()) values.put("alias", alias);
        if (!notes.isEmpty()) values.put("notes", notes);
        if (favorite) values.put("favorite", 1);
        // Backups before 0.3 have no "saved" field: a name, alias or star marks a contact the owner kept.
        if (saved || favorite || !name.isEmpty() || !alias.isEmpty()) values.put("saved", 1);
        if (!key.isEmpty()) values.put("pubkey", key.toLowerCase(java.util.Locale.ROOT));
        if (!model.isEmpty()) values.put("model", model);
        store.restoreContact(new Store.Node(network, id, published, latitude, longitude, heard, heard), values);
        return 1;
    }

    private static int message(Store store, JsonReader json) throws IOException {
        String id = "", peer = "", author = "", text = "", group = "";
        Wire.Network network = null;
        boolean outgoing = false;
        long time = -1;
        int channel = -1, hops = -1, delivery = 0;
        byte[] audio = null;
        json.beginObject();
        while (json.hasNext()) {
            switch (json.nextName()) {
                case "network": network = Wire.Network.valueOf(json.nextString()); break;
                case "id": id = string(json, 256); break;
                case "peer": peer = string(json, 12); break;
                case "author": author = string(json, 128); break;
                case "text": text = string(json, 16384); break;
                case "outgoing": outgoing = json.nextBoolean(); break;
                case "time": time = json.nextLong(); break;
                case "channel": channel = json.nextInt(); break;
                case "hops": hops = json.nextInt(); break;
                case "delivery": delivery = json.nextInt(); break;
                case "group": group = string(json, 16); break;
                case "amrBase64":
                    audio = audio(audio, json);
                    Voice.split(audio, Voice.MT_FRAME, 0, 0, false);
                    if (AudioDecClip.matches(audio) || LyraClip.matches(audio) || MimiClip.matches(audio) || Codec2Clip.matches(audio) || ImageClip.matches(audio)) throw new IOException(Text.get(R.string.link_backup_invalid_amr));
                    break;
                case "audioDecBase64":
                    audio = audio(audio, json);
                    AudioDecClip.decode(audio);
                    break;
                case "lyraBase64":
                    audio = audio(audio, json);
                    LyraClip.decode(audio);
                    break;
                case "mimiBase64":
                    audio = audio(audio, json);
                    MimiClip.decode(audio);
                    break;
                case "codec2Base64":
                    audio = audio(audio, json);
                    Codec2Clip.decode(audio);
                    break;
                case "imageBase64":
                    audio = audio(audio, json);
                    ImageClip.header(audio);
                    break;
                default: json.skipValue();
            }
        }
        json.endObject();
        if (network == null || !id.startsWith(network.name() + ":") || author.isEmpty() || time < 0 || channel < 0
                || (!RadioPackets.BROADCAST.equals(peer) && !validNode(network, peer)) || delivery < 0 || delivery > 2
                || hops < -1 || hops > 64 || !group.matches("(?:[0-9a-f]{8}|[0-9a-f]{16})?")
                || (channel > 255 && (!RadioPackets.BROADCAST.equals(peer) || group.length() != 16))) {
            throw new IOException(Text.get(R.string.link_backup_invalid_chat));
        }
        if (channel > 255) channel = store.restoredGroupChannel(network, group);
        return store.put(new Store.Chat(id, network, peer, channel, author, text, audio, outgoing, time,
                "Importada do histórico", group, null, hops, delivery)) ? 1 : 0; // chave interna
    }

    private static byte[] audio(byte[] previous, JsonReader json) throws IOException {
        if (previous != null) throw new IOException(Text.get(R.string.link_backup_two_audios));
        return Base64.getDecoder().decode(string(json, 80000));
    }

    static boolean validNode(Wire.Network network, String id) {
        return network != null && id.matches(network == Wire.Network.MESHTASTIC ? "[0-9a-f]{8}" : "[0-9a-f]{12}");
    }

    private static String string(JsonReader json, int max) throws IOException {
        String value = json.nextString();
        if (value.length() > max) throw new IOException(Text.get(R.string.link_backup_field_too_long));
        return value;
    }
}
