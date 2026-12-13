// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;

final class GroupInvite {
    private static final SecureRandom RANDOM = new SecureRandom();
    final Wire.Network network;
    final String group, admin;
    final byte[] token, publicKey;

    GroupInvite(Wire.Network network, String group, String admin, byte[] token, byte[] publicKey) {
        if (!group.matches("[0-9a-f]{16}") || !admin.matches(network == Wire.Network.MESHTASTIC ? "[0-9a-f]{8}" : "[0-9a-f]{12}")
                || token.length != 16 || publicKey.length != 32
                || (network == Wire.Network.MESHCORE && !admin.equals(Wire.hex(publicKey, 0, 6)))) throw new IllegalArgumentException("Convite de grupo inválido");
        this.network = network;
        this.group = group;
        this.admin = admin;
        this.token = token.clone();
        this.publicKey = publicKey.clone();
    }

    static byte[] newSecret() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    String link() {
        return "meshunity://group/1/" + network.name() + "/" + group + "/" + admin + "/"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(token) + "/"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(publicKey);
    }

    static GroupInvite parse(String link) {
        try {
            if (link.length() > 256) throw new IllegalArgumentException();
            URI uri = URI.create(link.trim());
            if (!"meshunity".equals(uri.getScheme()) || !"group".equals(uri.getRawAuthority())
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) throw new IllegalArgumentException();
            String[] segments = uri.getRawPath().split("/", -1);
            if (segments.length != 7 || !"1".equals(segments[1]) || !segments[5].matches("[A-Za-z0-9_-]{22}")
                    || !segments[6].matches("[A-Za-z0-9_-]{43}")) {
                throw new IllegalArgumentException();
            }
            return new GroupInvite(Wire.Network.valueOf(segments[2]), segments[3], segments[4],
                    Base64.getUrlDecoder().decode(segments[5]), Base64.getUrlDecoder().decode(segments[6]));
        } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Link de convite inválido"); }
    }
}
