// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Gateway entre redes for Mesh Unity users. A phone with both radios connected (the gateway) carries private texts
 * between a user who has only one of the networks and the nodes of the other one. Each hop obeys the bridge policy:
 * the user's radio sends a Meshtastic (or MeshCore) message to the gateway's node, and the gateway sends the message
 * for the other network through its own radio of that network.
 *
 * Packets travel as Mesh Unity envelopes (Reliable), always private and authenticated:
 * HELLO (user → gateway: "are you a gateway?"), OFFER (gateway → user: what it reaches, in pages of contacts),
 * SEND (user → gateway: a text for a node of the other network), STATUS (gateway → user: accepted, delivered, failed,
 * refused; user → gateway: reply received), DELIVER (gateway → user: what that node answered).
 */
final class Gateway {
    static final int HELLO = 20, OFFER = 21, SEND = 22, STATUS = 23, DELIVER = 24;
    static final int ACCEPTED = 1, DELIVERED = 2, FAILED = 3, REFUSED = 4, RECEIVED = 5;
    /** Content limit: the envelope must still fit a MeshCore private text once in base64. */
    static final int MAX = 84, NAME = 12, PAGE = 4, PAGES = 3;
    static final long REPLY_WINDOW = 24 * 3_600_000L;

    private Gateway() { }

    static boolean handles(int type) { return type >= HELLO && type <= DELIVER; }

    static boolean validSize(int type, int size) {
        switch (type) {
            case HELLO: return size == 1;
            case OFFER: return size >= 4 && size <= MAX;
            case SEND: return size >= 8 && size <= MAX;
            case STATUS: return size == 2;
            case DELIVER: return size >= 9 && size <= MAX;
            default: return false;
        }
    }

    static int code(Wire.Network net) { return net == Wire.Network.MESHTASTIC ? 1 : 2; }

    static Wire.Network network(int code) {
        return code == 1 ? Wire.Network.MESHTASTIC : code == 2 ? Wire.Network.MESHCORE : null;
    }

    static Wire.Network other(Wire.Network net) {
        return net == Wire.Network.MESHTASTIC ? Wire.Network.MESHCORE : Wire.Network.MESHTASTIC;
    }

    /** Node ID in 6 bytes (Meshtastic uses the first 4). */
    static byte[] id(String hex) {
        byte[] raw = Wire.fromHex(hex);
        if (raw.length != 4 && raw.length != 6) throw new IllegalArgumentException("ID de nó inválido");
        return Arrays.copyOf(raw, 6);
    }

    static String id(Wire.Network net, byte[] bytes, int at) {
        return Wire.hex(bytes, at, net == Wire.Network.MESHTASTIC ? 4 : 6);
    }

    static byte[] clip(String text, int limit) {
        byte[] bytes = Wire.utf(text == null ? "" : text.replace(';', ',').replace('\n', ' ').trim());
        if (bytes.length <= limit) return bytes;
        int end = limit;
        while (end > 0 && (bytes[end] & 0xc0) == 0x80) end--;
        return Arrays.copyOf(bytes, end);
    }

    // ---- Packets ------------------------------------------------------------------------------------------

    static byte[] send(Wire.Network target, String node, String text) {
        byte[] body = Wire.utf(text);
        if (body.length == 0 || body.length > MAX - 7) throw new IllegalArgumentException("Texto via gateway: até " + (MAX - 7) + " bytes por parte");
        return Wire.join(Wire.join(new byte[]{(byte) code(target)}, id(node)), body);
    }

    static byte[] status(Wire.Network target, int status) { return new byte[]{(byte) code(target), (byte) status}; }

    static byte[] deliver(Wire.Network source, String node, String name, String text) {
        byte[] label = clip(name, NAME);
        return Wire.join(Wire.join(Wire.join(new byte[]{(byte) code(source)}, id(node)), new byte[]{(byte) label.length}),
                Wire.join(label, Wire.utf(text)));
    }

    /** Room for the text of a DELIVER that carries this name. */
    static int deliverRoom(String name) { return MAX - 8 - clip(name, NAME).length; }

    /** One page of the gateway's contacts on {@code target}: [net][page][pages][accepting] then [id 6][hours][len][name]. */
    static byte[] offer(Wire.Network target, int page, int pages, boolean accepting, List<Store.Node> nodes, long now) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(code(target)); out.write(page); out.write(pages); out.write(accepting ? 1 : 0);
        for (Store.Node node : nodes) {
            byte[] id = id(node.id), name = clip(node.label(), NAME);
            long hours = node.heard <= 0 ? 255 : Math.min(254, Math.max(0, (now - node.heard) / 3_600_000L));
            out.write(id, 0, 6); out.write((int) hours); out.write(name.length); out.write(name, 0, name.length);
        }
        return out.toByteArray();
    }

    /** Splits a text in parts that fit {@code room} bytes, numbered "(1/2)" when there are several. */
    static List<String> split(String text, int room) {
        text = text.trim();
        List<String> parts = new ArrayList<>();
        if (Wire.utf(text).length <= room) { parts.add(text); return parts; }
        int usable = room - 8;
        StringBuilder piece = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            if (Wire.utf(piece + ch).length > usable) {
                int cut = piece.lastIndexOf(" ");
                if (cut > usable / 2) { parts.add(piece.substring(0, cut).trim()); piece.delete(0, cut + 1); }
                else { parts.add(piece.toString().trim()); piece.setLength(0); }
            }
            piece.append(ch);
            i += Character.charCount(cp);
        }
        if (!piece.toString().trim().isEmpty()) parts.add(piece.toString().trim());
        List<String> numbered = new ArrayList<>();
        for (int n = 0; n < parts.size(); n++) numbered.add(parts.get(n) + " (" + (n + 1) + "/" + parts.size() + ")");
        return numbered;
    }

    // ---- What the user knows about gateways (kept in the preferences) ---------------------------------------

    /** A gateway heard by this phone: reached through {@code via}, node {@code id}, reaching {@code target}. */
    static final class Info {
        final Wire.Network via, target; final String id, name; final long time; final boolean accepting; final int contacts;
        Info(Wire.Network via, String id, String name, Wire.Network target, long time, boolean accepting, int contacts) {
            this.via = via; this.id = id; this.name = name; this.target = target; this.time = time; this.accepting = accepting; this.contacts = contacts;
        }
    }

    /** A node of the other network that a gateway reaches. */
    static final class Contact {
        final Wire.Network net; final String id, name; final long heard;
        Contact(Wire.Network net, String id, String name, long heard) { this.net = net; this.id = id; this.name = name; this.heard = heard; }
    }

    static String key(Wire.Network via, String gateway) { return via.name() + ":" + gateway; }

    static List<Info> gateways(SharedPreferences prefs) {
        List<Info> list = new ArrayList<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith("gw:") || !(entry.getValue() instanceof String)) continue;
            String[] key = entry.getKey().substring(3).split(":"), value = ((String) entry.getValue()).split("\\|", -1);
            if (key.length != 2 || value.length < 4) continue;
            try {
                Wire.Network via = Wire.Network.valueOf(key[0]), target = Wire.Network.valueOf(value[2]);
                list.add(new Info(via, key[1], value[0], target, Long.parseLong(value[1]), value[3].equals("1"),
                        contacts(prefs, via, key[1]).size()));
            } catch (RuntimeException ignored) { }
        }
        list.sort((a, b) -> Long.compare(b.time, a.time));
        return list;
    }

    static List<Contact> contacts(SharedPreferences prefs, Wire.Network via, String gateway) {
        List<Contact> list = new ArrayList<>();
        for (String item : prefs.getString("gwc:" + key(via, gateway), "").split(";")) {
            String[] f = item.split(",", 4);
            if (f.length < 4) continue;
            try { list.add(new Contact(Wire.Network.valueOf(f[0]), f[1], f[3], Long.parseLong(f[2]))); }
            catch (RuntimeException ignored) { }
        }
        return list;
    }

    /** The gateway that leads to a node of a network this phone has no radio for: {via, gateway id}, or null. */
    static String[] route(SharedPreferences prefs, Wire.Network net, String node) {
        String value = prefs.getString("gwr:" + net.name() + ":" + node, "");
        int colon = value.indexOf(':');
        return colon <= 0 ? null : new String[]{value.substring(0, colon), value.substring(colon + 1)};
    }
}
