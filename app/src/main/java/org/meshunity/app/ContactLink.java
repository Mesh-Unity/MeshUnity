// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contact link of a node, in the format of each platform's official app:
 * MeshCore {@code meshcore://contact/add?name=…&public_key=<64 hex>&type=<1-4>} and Meshtastic
 * {@code https://meshtastic.org/v/#<SharedContact, base64url>}.
 */
final class ContactLink {
    final Wire.Network net;
    final String id, name;
    /** 32 bytes; empty only for a Meshtastic node without a PKC key (older firmware). */
    final byte[] key;
    /** MeshCore advert type (1 chat, 2 repeater, 3 room, 4 sensor); 1 for Meshtastic. */
    final int type;

    /** Contact links inside a text, also with "+", "/" or "=" from apps that use standard base64. */
    static final Pattern IN_TEXT = Pattern.compile(
            "(?:https?://)?meshtastic\\.org/v/#[A-Za-z0-9_+/=-]+|meshcore://contact/add\\?[^\\s<>\"']+");

    ContactLink(Wire.Network net, String id, String name, byte[] key) { this(net, id, name, key, 1); }

    ContactLink(Wire.Network net, String id, String name, byte[] key, int type) {
        this.net = net;
        this.id = id;
        this.name = name == null ? "" : name;
        this.key = key == null ? new byte[0] : key;
        this.type = type >= 1 && type <= 4 ? type : 1;
    }

    String url() throws IOException { return url(true, true); }

    /**
     * The link; without the name (and without "type" when it is 1) it is shorter, for conversations with a small
     * message limit (a MeshCore channel takes 100 bytes: the bare MeshCore link has 98).
     */
    String url(boolean withName, boolean withType) throws IOException {
        if (net == Wire.Network.MESHCORE) {
            if (key.length != 32) throw new IOException("Contato MeshCore sem chave pública");
            StringBuilder link = new StringBuilder("meshcore://contact/add?");
            // %20, not "+": the official app decodes URI components, where "+" stays a plus sign.
            if (withName && !name.trim().isEmpty()) {
                link.append("name=").append(URLEncoder.encode(name.trim(), "UTF-8").replace("+", "%20")).append('&');
            }
            link.append("public_key=").append(Wire.hex(key, 0, 32));
            if (withType || type != 1) link.append("&type=").append(type);
            return link.toString();
        }
        int number = (int) Long.parseLong(id, 16);
        Wire.Proto user = new Wire.Proto().blob(1, Wire.utf("!" + id));
        if (withName && !name.trim().isEmpty()) user.blob(2, Wire.utf(name.trim()));
        if (key.length == 32) user.blob(8, key);
        return "https://meshtastic.org/v/#" + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(new Wire.Proto().value(1, number).blob(2, user.encode()).encode());
    }

    /** The link from its complete form down to the bare key, for conversations with a small message limit. */
    List<String> urls() throws IOException {
        List<String> all = new ArrayList<>();
        for (String link : new String[]{url(true, true), url(false, true), url(false, false)}) if (!all.contains(link)) all.add(link);
        return all;
    }

    /**
     * The text around a contact link, without the link and without the lines that the share sheet writes next to it
     * ("Nome · MeshCore", "Chave pública: …"): what the sender wrote, shown above the contact card.
     */
    static String around(String text, int start, int end, ContactLink contact) {
        String rest = text.substring(0, start) + text.substring(Math.min(end, text.length()));
        StringBuilder kept = new StringBuilder();
        for (String line : rest.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("Chave pública:")
                    || trimmed.equals(contact.name + " · " + contact.net.title) || trimmed.equals(contact.net.title)) continue;
            if (kept.length() > 0) kept.append('\n');
            kept.append(trimmed);
        }
        return kept.toString();
    }

    /** "📇 Contato: Nome" for a conversation list, a notification or a quote; null when the text has no valid link. */
    static String summary(String text) {
        Matcher found = IN_TEXT.matcher(text);
        if (!found.find()) return null;
        String link = extract(text, found);
        try {
            ContactLink contact = parse(link, Wire.Network.MESHCORE, "", "");
            String label = "📇 Contato " + contact.net.title + (contact.name.isEmpty() ? "" : ": " + contact.name);
            String rest = around(text, found.start(), found.start() + link.length(), contact);
            return rest.isEmpty() ? label : rest + " · " + label;
        } catch (IOException e) {
            return null;
        }
    }

    private static final Pattern KEY_FIELD = Pattern.compile("(?i)public_?key=[0-9a-f]{64}(&type=[1-4])?");

    /**
     * The link found at {@code found}, without trailing punctuation. A MeshCore link whose name another app left with
     * plain spaces ("name=Café Central&public_key=…") is followed along its line up to the key (and type).
     */
    static String extract(String text, Matcher found) {
        String link = trimLink(found.group());
        if (!link.startsWith("meshcore:") || KEY_FIELD.matcher(link).find()) return link;
        int lineEnd = text.indexOf('\n', found.start());
        String line = text.substring(found.start(), lineEnd < 0 ? text.length() : lineEnd);
        Matcher key = KEY_FIELD.matcher(line);
        return key.find() ? line.substring(0, key.end()) : link;
    }

    /** Trailing punctuation a sentence puts after a link (".", ")", "!"…) is not part of it. */
    static String trimLink(String link) {
        int end = link.length();
        while (end > 0 && ".,;:!?)]}*".indexOf(link.charAt(end - 1)) >= 0) end--;
        return link.substring(0, end);
    }

    static ContactLink parse(String input, Wire.Network preferred, String nodeId, String name) throws IOException {
        input = input.trim();
        if (input.length() > 1600) throw new IOException("Chave ou QR code muito longo");
        try {
            Matcher found = IN_TEXT.matcher(input);
            if (found.find()) {
                String link = extract(input, found);
                return link.startsWith("meshcore:") ? parseMeshCore(link) : parseMeshtastic(link);
            }
            return make(preferred, nodeId, name, decodeKey(input), 1);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new IOException("Chave pública ou QR code inválido", e);
        }
    }

    /** Reads the query by hand: names with spaces or accents that other apps left unencoded still work. */
    private static ContactLink parseMeshCore(String link) throws IOException {
        String query = link.substring(link.indexOf('?') + 1);
        int hash = query.indexOf('#');
        if (hash >= 0) query = query.substring(0, hash);
        String key = "", publicName = "";
        int type = 1;
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            if (equals <= 0) continue;
            String field = pair.substring(0, equals).trim().toLowerCase(Locale.ROOT);
            String value = decode(pair.substring(equals + 1));
            if (field.equals("public_key") || field.equals("publickey") || field.equals("pubkey")) key = value.trim();
            else if (field.equals("name")) publicName = value;
            else if (field.equals("type") && value.trim().matches("[1-4]")) type = Integer.parseInt(value.trim());
        }
        if (key.isEmpty()) throw new IOException("O link não traz a chave pública do contato");
        return make(Wire.Network.MESHCORE, "", publicName, decodeKey(key), type);
    }

    private static ContactLink parseMeshtastic(String link) throws IOException {
        String data = link.substring(link.indexOf('#') + 1).replace('+', '-').replace('/', '_').replace("=", "");
        Wire.Proto contact = Wire.Proto.parse(Base64.getUrlDecoder().decode(data));
        if (contact.number(1) == 0) throw new IOException("O link não contém o número do nó");
        if (!contact.has(2)) throw new IOException("O link não contém os dados do contato");
        Wire.Proto user = contact.sub(2);
        String id = RadioPackets.mtAddress(contact.number(1));
        String longName = Wire.str(user.bytes(2)).trim();
        if (longName.isEmpty()) longName = Wire.str(user.bytes(3)).trim();
        return make(Wire.Network.MESHTASTIC, id, longName, user.bytes(8), 1);
    }

    /**
     * URL decoding of a name. The official app writes spaces as %20 and keeps "+" as %2B; older Mesh Unity links wrote
     * spaces as "+". A lone "%" that starts no escape is kept as written.
     */
    private static String decode(String value) {
        boolean plusIsSpace = value.contains("+") && !value.contains("%20");
        String prepared = (plusIsSpace ? value : value.replace("+", "%2B")).replaceAll("%(?![0-9a-fA-F]{2})", "%25");
        try { return URLDecoder.decode(prepared, "UTF-8"); }
        catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) { return value; }
    }

    /** 64 hex digits, or base64 (standard or URL-safe, with or without padding). */
    private static byte[] decodeKey(String text) {
        text = text.trim();
        if (text.matches("[a-fA-F0-9]{64}")) return Wire.fromHex(text);
        return Base64.getDecoder().decode(text.replace('-', '+').replace('_', '/'));
    }

    private static ContactLink make(Wire.Network net, String inputId, String name, byte[] key, int type) throws IOException {
        if (key == null) key = new byte[0];
        // Meshtastic nodes on firmware without PKC have no key; MeshCore always needs one (the ID comes from it).
        if (key.length != 32 && !(net == Wire.Network.MESHTASTIC && key.length == 0)) {
            throw new IOException("A chave pública precisa ter 32 bytes");
        }
        if (key.length == 32 && blank(key)) throw new IOException("Chave pública inválida");
        String id = net == Wire.Network.MESHCORE ? Wire.hex(key, 0, 6)
                : inputId.trim().replaceFirst("^!", "").toLowerCase(Locale.ROOT);
        if (net == Wire.Network.MESHTASTIC && !id.matches("[a-f0-9]{8}")) {
            throw new IOException("Informe o ID Meshtastic de 8 caracteres além da chave");
        }
        return new ContactLink(net, id, name == null ? "" : name.trim(), key, type);
    }

    private static boolean blank(byte[] key) {
        for (byte b : key) if (b != 0) return false;
        return true;
    }
}
