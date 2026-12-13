// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;

final class RadioPackets {
    static final int TEXT = 1, POSITION = 3, NODE = 4, ROUTING = 5, VOICE = 256, UNITY = -1;
    /**
     * Meshtastic private text that asks the Mesh Unity app on the other side for a receipt. On the air it is an
     * ordinary text (port 1) with want_response set: any app reads it and the radio's buzzer, LED and vibration
     * go off on arrival, which the Mesh Unity envelope on port 256 never triggered. The receipt names the packet.
     */
    static final int TEXT_RECEIPT = -2;
    /**
     * Meshtastic native reaction ("tapback"): a text packet whose Data has emoji = 1 and reply_id = the packet id of
     * the message. Inside the app its payload is the 4-byte reply id (big-endian) followed by the emoji in UTF-8.
     */
    static final int REACTION = -3;
    /** First half of the 8-byte id of a receipt for a TEXT_RECEIPT; the second half is the packet id. */
    static final byte[] TEXT_RECEIPT_MARK = {'M', 'U', 'T', '1'};
    static final int MC_VOICE_TYPE = 0xfffb;
    /** MeshCore channel datagram of a private message between Mesh Unity apps (see OpenDirect). */
    static final int MC_OPEN_TYPE = 0xfffa;
    /** Job port of such a message: its payload is the sealed OpenDirect frame, sent on the #meshunity channel. */
    static final int OPEN = 0x4d5501;
    static final String MC_VOICE_PREFIX = "~MU3:";
    static final String MC_CONTROL_PREFIX = "~MU1:";
    static final String BROADCAST = "*";
    private static final byte[] MC_MAGIC = {'M', 'U'};

    static final int ADMIN = 6, WAYPOINT = 8, TELEMETRY = 67, TRACEROUTE = 70;

    // ---- Shared locations ----
    // A location travels as a Meshtastic waypoint (port 8: the official app shows it on its map) or, on MeshCore,
    // which has no waypoint, as a text with "geo:lat,lon". Both are stored in the chat as that text, and Mesh Unity
    // draws any text with a geo: link as a location card.

    private static final java.util.regex.Pattern GEO =
            java.util.regex.Pattern.compile("geo:(-?\\d{1,2}(?:\\.\\d+)?),(-?\\d{1,3}(?:\\.\\d+)?)");
    static final int WAYPOINT_NAME_BYTES = 30;

    static String locationText(String name, double lat, double lon) {
        name = name == null ? "" : name.trim().replace('\n', ' ');
        return "📍 " + (name.isEmpty() ? "Localização" : name) + " "
                + String.format(java.util.Locale.ROOT, "geo:%.6f,%.6f", lat, lon);
    }

    /** {lat, lon} of the first geo: link in a text, or null. */
    static double[] location(String text) {
        if (text == null) return null;
        java.util.regex.Matcher match = GEO.matcher(text);
        if (!match.find()) return null;
        try {
            double lat = Double.parseDouble(match.group(1)), lon = Double.parseDouble(match.group(2));
            if (Math.abs(lat) > 90 || Math.abs(lon) > 180 || lat == 0 && lon == 0) return null;
            return new double[]{lat, lon};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The text of a location message without the pin and the geo: link: its name and any note. */
    static String locationName(String text) {
        String name = GEO.matcher(text).replaceAll(" ").replace("📍", " ").replaceAll("\\s+", " ").trim();
        return name.isEmpty() ? "Localização" : name;
    }

    /** A message as previews and notifications show it: a location reads "📍 name", without the geo: link. */
    static String readable(String body) {
        if (location(body) != null) return "📍 " + locationName(body);
        String contact = ContactLink.summary(body);
        return contact == null ? body : contact;
    }

    static String clip(String text, int maxBytes) {
        String clipped = text;
        while (Wire.utf(clipped).length > maxBytes) {
            int end = clipped.length() - 1;
            if (end > 0 && Character.isLowSurrogate(clipped.charAt(end))) end--;
            clipped = clipped.substring(0, end);
        }
        return clipped;
    }

    /** Meshtastic Waypoint: id, latitude_i, longitude_i, expire, name, icon (📍). */
    static byte[] mtWaypoint(int id, double lat, double lon, String name, long expireMillis) {
        return new Wire.Proto()
                .value(1, id)
                .fixed(2, (int) Math.round(lat * 1e7))
                .fixed(3, (int) Math.round(lon * 1e7))
                .value(4, (int) (expireMillis / 1000))
                .blob(6, Wire.utf(clip(name, WAYPOINT_NAME_BYTES)))
                .fixed(8, 0x1F4CD)
                .encode();
    }
    /** Node kind on the map: client (phone/handheld), router or repeater, tracker or sensor. */
    static final int KIND_CLIENT = 0, KIND_ROUTER = 1, KIND_TRACKER = 2;

    static byte[] mtPacket(String peer, int channel, int port, byte[] data, int id, boolean ack, boolean privateKey) {
        return mtPacket(peer, channel, port, data, id, ack, privateKey, 3);
    }

    /** MeshPacket for the phone API; {@code hopLimit} is how many relays may repeat it (1 to 7). */
    static byte[] mtPacket(String peer, int channel, int port, byte[] data, int id, boolean ack, boolean privateKey, int hopLimit) {
        int address = BROADCAST.equals(peer) ? -1 : (int) Long.parseLong(peer, 16);
        if (port == REACTION) {
            if (data.length < 5) throw new IllegalArgumentException("Reação inválida");
            int reply = (data[0] & 0xff) << 24 | (data[1] & 0xff) << 16 | (data[2] & 0xff) << 8 | (data[3] & 0xff);
            data = Arrays.copyOfRange(data, 4, data.length);
            byte[] message = new Wire.Proto().value(1, TEXT).blob(2, data).fixed(7, reply).fixed(8, 1).encode();
            Wire.Proto packet = new Wire.Proto().fixed(2, address(peer)).value(3, channel).blob(4, message)
                    .fixed(6, id).value(9, Math.max(1, Math.min(7, hopLimit)));
            if (ack) packet.value(10, 1);
            if (privateKey) packet.value(17, 1);
            return new Wire.Proto().blob(1, packet.encode()).encode();
        }
        Wire.Proto decoded = new Wire.Proto().value(1, port == TEXT_RECEIPT ? TEXT : port).blob(2, data);
        if (port == ADMIN || port == TELEMETRY || port == NODE || port == TRACEROUTE || port == TEXT_RECEIPT) decoded.value(3, 1);
        byte[] message = decoded.encode();
        Wire.Proto packet = new Wire.Proto().fixed(2, address).value(3, channel).blob(4, message)
                .fixed(6, id).value(9, Math.max(1, Math.min(7, hopLimit)));
        if (ack) packet.value(10, 1);
        if (privateKey) packet.value(17, 1);
        return new Wire.Proto().blob(1, packet.encode()).encode();
    }

    private static int address(String peer) { return BROADCAST.equals(peer) ? -1 : (int) Long.parseLong(peer, 16); }

    static String mtAddress(int number) { return String.format(java.util.Locale.ROOT, "%08x", number); }

    static byte[] mcDirect(String peer, byte[] data, int time) throws IOException { return mcDirect(peer, data, time, 0); }

    /**
     * CMD_SEND_TXT_MSG. A retry of the same message keeps its timestamp and counts the attempt (0 to 3), as the
     * official app does: the timestamp names the message for the recipient (no duplicate), the attempt changes the ACK.
     */
    static byte[] mcDirect(String peer, byte[] data, int time, int attempt) throws IOException {
        byte[] key = Wire.fromHex(peer);
        if (key.length < 6 || data.length == 0 || data.length > 152) throw new IOException("DM MeshCore excede o limite ou destino inválido");
        byte[] prefix = Wire.join(new byte[]{2, 0, (byte) (attempt & 3)}, Wire.le(time));
        return Wire.join(Wire.join(prefix, Arrays.copyOf(key, 6)), data);
    }

    static byte[] mcText(int channel, byte[] text, int time) throws IOException {
        if (channel < 0 || channel > 255 || text.length == 0 || text.length > 100) {
            throw new IOException("Texto de canal MeshCore excede 100 bytes ou canal inválido");
        }
        return Wire.join(Wire.join(new byte[]{3, 0, (byte) channel}, Wire.le(time)), text);
    }

    static byte[] mcVoice(String self, int channel, byte[] frame) throws IOException {
        byte[] key = Wire.fromHex(self);
        if (key.length < 6 || frame.length > Voice.MC_GROUP_FRAME) throw new IOException("Voz MeshCore excede o limite");
        byte[] header = {62, (byte) channel, (byte) 255, (byte) MC_VOICE_TYPE, (byte) (MC_VOICE_TYPE >>> 8)};
        byte[] body = Wire.join(Wire.join(MC_MAGIC, Arrays.copyOf(key, 6)), frame);
        return Wire.join(header, body);
    }

    static byte[] mcTextVoice(String peer, byte[] frame, int time) throws IOException {
        if (frame.length > Voice.MC_DIRECT_FRAME) throw new IOException("Fragmento de voz privada muito grande");
        return mcDirect(peer, Wire.join(Wire.utf(MC_VOICE_PREFIX), Base64.getUrlEncoder().withoutPadding().encode(frame)), time);
    }

    static byte[] mcOpen(String self, int channel, byte[] frame) throws IOException {
        byte[] key = Wire.fromHex(self);
        if (key.length < 6 || frame.length > Voice.MC_GROUP_FRAME) throw new IOException("Envelope MeshCore excede o limite");
        byte[] header = {62, (byte) channel, (byte) 255, (byte) MC_OPEN_TYPE, (byte) (MC_OPEN_TYPE >>> 8)};
        return Wire.join(header, Wire.join(Wire.join(MC_MAGIC, Arrays.copyOf(key, 6)), frame));
    }

    /** A pushed channel datagram (27) of type MC_OPEN_TYPE: its frame, or null. */
    static byte[] mcReadOpen(byte[] packet) {
        if (packet.length <= 17 || Wire.u(packet[0]) != 27 || packet.length != 9 + Wire.u(packet[8])) return null;
        int type = Wire.u(packet[6]) | Wire.u(packet[7]) << 8;
        if (type != MC_OPEN_TYPE || packet[9] != MC_MAGIC[0] || packet[10] != MC_MAGIC[1]) return null;
        return Arrays.copyOfRange(packet, 17, packet.length);
    }

    static VoiceDatagram mcReadVoice(byte[] packet) throws IOException {
        if (packet.length <= 17 || Wire.u(packet[0]) != 27 || packet.length != 9 + Wire.u(packet[8])) return null;
        int type = Wire.u(packet[6]) | Wire.u(packet[7]) << 8;
        if (type != MC_VOICE_TYPE || packet[9] != MC_MAGIC[0] || packet[10] != MC_MAGIC[1]) return null;
        byte[] payload = Arrays.copyOfRange(packet, 17, packet.length);
        if (payload.length > Voice.MC_GROUP_FRAME) throw new IOException("Datagrama de voz inválido");
        return new VoiceDatagram(Wire.hex(packet, 11, 6), Wire.u(packet[4]), payload);
    }

    static final class VoiceDatagram {
        final String sender;
        final int channel;
        final byte[] frame;

        VoiceDatagram(String sender, int channel, byte[] frame) {
            this.sender = sender;
            this.channel = channel;
            this.frame = frame;
        }
    }
}
