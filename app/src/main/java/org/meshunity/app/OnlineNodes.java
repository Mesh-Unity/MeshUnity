// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/**
 * Nodes published on the public internet maps: meshmap.net (Meshtastic, from MQTT, about 1 MB compressed) and
 * map.meshcore.dev (MeshCore, about 20 MB compressed). Only nodes with a position heard in the last days are
 * kept, in a compact file in the cache, so the map opens with the last list while a new one downloads.
 */
final class OnlineNodes {
    static final String MESHTASTIC_URL = "https://meshmap.net/nodes.json", MESHCORE_URL = "https://map.meshcore.dev/api/v1/nodes";
    private static final long MESHTASTIC_AGE = 3L * 86_400_000L, MESHCORE_AGE = 7L * 86_400_000L;

    private OnlineNodes() { }

    static File cacheFile(File cacheDir, Wire.Network net) {
        return new File(cacheDir, net == Wire.Network.MESHTASTIC ? "online-meshtastic.json" : "online-meshcore.json");
    }

    /** When the cached list was downloaded, or 0. */
    static long fetched(File cacheDir, Wire.Network net) {
        File file = cacheFile(cacheDir, net);
        return file.isFile() ? file.lastModified() : 0;
    }

    /** The cached list, or an empty one. */
    static List<MeshMap.Remote> cached(File cacheDir, Wire.Network net) {
        List<MeshMap.Remote> list = new ArrayList<>();
        File file = cacheFile(cacheDir, net);
        if (!file.isFile()) return list;
        try (JsonReader json = new JsonReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            json.beginArray();
            while (json.hasNext()) {
                json.beginArray();
                String id = json.nextString(), name = json.nextString(), detail = json.nextString();
                double lat = json.nextDouble(), lon = json.nextDouble();
                long seen = json.nextLong();
                int kind = json.nextInt();
                json.endArray();
                list.add(new MeshMap.Remote(net, id, name, detail, lat, lon, seen, kind));
            }
            json.endArray();
        } catch (IOException | RuntimeException damaged) {
            file.delete();
            list.clear();
        }
        return list;
    }

    /** Downloads the list of one network, keeps it in the cache and returns it. */
    static List<MeshMap.Remote> download(File cacheDir, Wire.Network net) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(net == Wire.Network.MESHTASTIC ? MESHTASTIC_URL : MESHCORE_URL).openConnection();
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(60_000);
        connection.setRequestProperty("User-Agent", "MeshUnity-Android");
        connection.setRequestProperty("Accept", "application/json");
        List<MeshMap.Remote> list;
        try {
            if (connection.getResponseCode() != 200) throw new IOException(Text.get(R.string.link_online_http, connection.getResponseCode()));
            try (InputStream in = new BufferedInputStream(connection.getInputStream());
                 JsonReader json = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                list = net == Wire.Network.MESHTASTIC ? meshtastic(json) : meshCore(json);
            }
        } catch (IllegalStateException | NumberFormatException invalid) {
            throw new IOException(Text.get(R.string.link_online_unexpected), invalid);
        } finally {
            connection.disconnect();
        }
        save(cacheFile(cacheDir, net), list);
        return list;
    }

    private static void save(File file, List<MeshMap.Remote> list) throws IOException {
        File temp = new File(file.getPath() + ".tmp");
        try (JsonWriter json = new JsonWriter(new OutputStreamWriter(Files.newOutputStream(temp.toPath()), StandardCharsets.UTF_8))) {
            json.beginArray();
            for (MeshMap.Remote node : list) {
                json.beginArray().value(node.id).value(node.name).value(node.detail).value(node.lat).value(node.lon)
                        .value(node.seen).value(node.kind).endArray();
            }
            json.endArray();
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** meshmap.net: {"nodeNum": {longName, shortName, hwModel, role, latitude, longitude (1e-7), seenBy {topic: unix}}}. */
    private static List<MeshMap.Remote> meshtastic(JsonReader json) throws IOException {
        List<MeshMap.Remote> list = new ArrayList<>();
        long oldest = System.currentTimeMillis() - MESHTASTIC_AGE;
        json.beginObject();
        while (json.hasNext()) {
            String num = json.nextName();
            String longName = "", shortName = "", model = "", role = "";
            Long lat = null, lon = null;
            long seen = 0;
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (json.peek() == JsonToken.NULL) { json.skipValue(); continue; }
                switch (field) {
                    case "longName": longName = json.nextString().trim(); break;
                    case "shortName": shortName = json.nextString().trim(); break;
                    case "hwModel": model = json.nextString(); break;
                    case "role": role = json.nextString(); break;
                    case "latitude": lat = json.nextLong(); break;
                    case "longitude": lon = json.nextLong(); break;
                    case "seenBy":
                        json.beginObject();
                        while (json.hasNext()) {
                            json.nextName();
                            if (json.peek() == JsonToken.NUMBER) seen = Math.max(seen, json.nextLong() * 1000);
                            else json.skipValue();
                        }
                        json.endObject();
                        break;
                    default: json.skipValue();
                }
            }
            json.endObject();
            if (lat == null || lon == null || lat == 0 && lon == 0 || seen < oldest) continue;
            String id;
            try { id = String.format(Locale.ROOT, "!%08x", Long.parseLong(num) & 0xffffffffL); }
            catch (NumberFormatException odd) { id = num; }
            String name = !longName.isEmpty() ? longName : !shortName.isEmpty() ? shortName : id;
            int kind = role.startsWith("ROUTER") || role.equals("REPEATER") ? Store.KIND_ROUTER
                    : role.contains("TRACKER") || role.equals("SENSOR") ? Store.KIND_TRACKER : Store.KIND_CLIENT;
            String detail = (model.isEmpty() ? "" : model.replace('_', ' ')) + (role.isEmpty() ? "" : (model.isEmpty() ? "" : " · ") + role.replace('_', ' '));
            list.add(new MeshMap.Remote(Wire.Network.MESHTASTIC, id, name, detail, lat / 1e7, lon / 1e7, seen, kind));
        }
        json.endObject();
        return list;
    }

    /** map.meshcore.dev: [{public_key, type, adv_name, last_advert, adv_lat, adv_lon, params {freq, bw, sf, cr}}]. */
    private static List<MeshMap.Remote> meshCore(JsonReader json) throws IOException {
        List<MeshMap.Remote> list = new ArrayList<>();
        long oldest = System.currentTimeMillis() - MESHCORE_AGE;
        json.beginArray();
        while (json.hasNext()) {
            String key = "", name = "", radio = "";
            int type = 0;
            double lat = 0, lon = 0;
            long seen = 0;
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (json.peek() == JsonToken.NULL) { json.skipValue(); continue; }
                switch (field) {
                    case "public_key": key = json.nextString(); break;
                    case "adv_name": name = json.nextString().trim(); break;
                    case "type": type = json.nextInt(); break;
                    case "adv_lat": lat = json.nextDouble(); break;
                    case "adv_lon": lon = json.nextDouble(); break;
                    case "last_advert":
                        try { seen = Instant.parse(json.nextString()).toEpochMilli(); } catch (RuntimeException odd) { seen = 0; }
                        break;
                    case "params": radio = params(json); break;
                    default: json.skipValue();
                }
            }
            json.endObject();
            if (key.length() < 12 || lat == 0 && lon == 0 || Math.abs(lat) > 90 || Math.abs(lon) > 180 || seen < oldest) continue;
            int kind = type == 2 || type == 3 ? Store.KIND_ROUTER : type == 4 ? Store.KIND_TRACKER : Store.KIND_CLIENT;
            String role = Text.get(type == 2 ? R.string.msg_type_repeater : type == 3 ? R.string.link_role_room : type == 4 ? R.string.msg_type_sensor : R.string.link_role_companion);
            String id = key.substring(0, 12).toLowerCase(Locale.ROOT);
            list.add(new MeshMap.Remote(Wire.Network.MESHCORE, id, name.isEmpty() ? id : name,
                    role + (radio.isEmpty() ? "" : " · " + radio), lat, lon, seen, kind));
        }
        json.endArray();
        return list;
    }

    private static String params(JsonReader json) throws IOException {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return ""; }
        String freq = "", bw = "", sf = "";
        json.beginObject();
        while (json.hasNext()) {
            String field = json.nextName();
            if (json.peek() == JsonToken.NULL) { json.skipValue(); continue; }
            switch (field) {
                case "freq": freq = String.format(Locale.ROOT, "%.3f MHz", json.nextDouble()); break;
                case "bw": bw = "BW " + trim(json.nextDouble()); break;
                case "sf": sf = "SF" + json.nextInt(); break;
                default: json.skipValue();
            }
        }
        json.endObject();
        return (freq + " " + sf + " " + bw).trim();
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
