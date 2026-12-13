// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.util.Xml;

import org.xmlpull.v1.XmlSerializer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

final class Cot {
    static void point(Store.Node node, OutputStream output) throws IOException {
        if (!node.hasPosition()) throw new IOException("Posição indisponível");
        Instant now = Instant.now();
        Instant recorded = node.positionTime > 0 ? Instant.ofEpochMilli(node.positionTime) : now;
        XmlSerializer xml = Xml.newSerializer();
        xml.setOutput(output, StandardCharsets.UTF_8.name());
        xml.startDocument("UTF-8", true);
        xml.startTag(null, "event");
        xml.attribute(null, "version", "2.0");
        xml.attribute(null, "uid", "MeshUnity-" + node.net.name() + "-" + node.id);
        xml.attribute(null, "type", "a-f-G-U-C");
        xml.attribute(null, "how", "m-g");
        xml.attribute(null, "time", recorded.toString());
        xml.attribute(null, "start", recorded.toString());
        xml.attribute(null, "stale", now.plusSeconds(300).toString());
        xml.startTag(null, "point");
        xml.attribute(null, "lat", Double.toString(node.lat));
        xml.attribute(null, "lon", Double.toString(node.lon));
        xml.attribute(null, "hae", "9999999");
        xml.attribute(null, "ce", "9999999");
        xml.attribute(null, "le", "9999999");
        xml.endTag(null, "point");
        xml.startTag(null, "detail");
        xml.startTag(null, "contact").attribute(null, "callsign", node.label()).endTag(null, "contact");
        xml.startTag(null, "remarks").text("Última posição conhecida • " + node.net.title).endTag(null, "remarks");
        xml.endTag(null, "detail");
        xml.endTag(null, "event");
        xml.endDocument();
    }

    static void multicast(Store.Node node, String host, int port) throws IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        point(node, output);
        multicast(output.toByteArray(), host, port);
    }

    static void multicastChat(Store.Chat chat, String host, int port) throws IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        String sender = "MeshUnity-" + chat.net.name() + "-" + chat.author;
        String message = java.util.UUID.randomUUID().toString();
        String room = "All Chat Rooms";
        Instant now = Instant.now();
        XmlSerializer xml = Xml.newSerializer();
        xml.setOutput(output, StandardCharsets.UTF_8.name());
        xml.startDocument("UTF-8", true);
        xml.startTag(null, "event").attribute(null, "version", "2.0")
                .attribute(null, "uid", "GeoChat." + sender + "." + room + "." + message)
                .attribute(null, "type", "b-t-f").attribute(null, "how", "h-g-i-g-o")
                .attribute(null, "time", now.toString()).attribute(null, "start", now.toString())
                .attribute(null, "stale", now.plusSeconds(300).toString());
        xml.startTag(null, "point").attribute(null, "lat", "0").attribute(null, "lon", "0")
                .attribute(null, "hae", "9999999").attribute(null, "ce", "9999999")
                .attribute(null, "le", "9999999").endTag(null, "point");
        xml.startTag(null, "detail");
        xml.startTag(null, "__chat").attribute(null, "chatroom", room).attribute(null, "id", room)
                .attribute(null, "messageId", message).attribute(null, "senderCallsign", chat.author)
                .attribute(null, "groupOwner", "false");
        xml.startTag(null, "chatgrp").attribute(null, "id", room)
                .attribute(null, "uid0", sender).attribute(null, "uid1", room).endTag(null, "chatgrp");
        xml.endTag(null, "__chat");
        xml.startTag(null, "remarks").attribute(null, "source", "BAO.F.ATAK." + sender)
                .attribute(null, "to", room).attribute(null, "time", now.toString()).text(chat.body).endTag(null, "remarks");
        xml.endTag(null, "detail");
        xml.endTag(null, "event");
        xml.endDocument();
        multicast(output.toByteArray(), host, port);
    }

    private static void multicast(byte[] payload, String host, int port) throws IOException {
        InetAddress address = InetAddress.getByName(host);
        if (!address.isMulticastAddress() || port < 1 || port > 65535) throw new IOException("Endereço multicast ou porta inválida");
        try (java.net.MulticastSocket socket = new java.net.MulticastSocket()) {
            socket.setTimeToLive(1);
            socket.send(new DatagramPacket(payload, payload.length, address, port));
        }
    }

    private Cot() { }
}
