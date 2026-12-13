// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.os.Handler;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;

final class HostSessionTest {
    static void run() throws Exception {
        Sink sink = new Sink();
        RadioSession mt = new RadioSession(new Handler(), Wire.Network.MESHTASTIC, sink);
        RadioSession mc = new RadioSession(new Handler(), Wire.Network.MESHCORE, sink);
        Link mtLink = new Link(), mcLink = new Link();
        mt.link = mtLink;
        mc.link = mcLink;

        mt.ready();
        mc.ready();
        int nonce = Wire.Proto.parse(mtLink.take()).number(3);
        check(Arrays.equals(mcLink.take(), new byte[]{22, 14}), "Companion negotiates supported protocol");
        mc.received(new byte[]{13, 14, 8, 1});
        check(mcLink.take()[0] == 1, "Companion APP_START");
        byte[] info = new byte[58];
        info[0] = 5;
        System.arraycopy(Wire.fromHex("010203040506"), 0, info, 4, 6);
        System.arraycopy(Wire.le(125000), 0, info, 52, 4);
        info[56] = 7; info[57] = 5;
        mc.received(info);
        check(mcLink.take()[0] == 6, "Companion time sync");
        mc.received(new byte[]{0});
        check(mcLink.take()[0] == 4, "Companion contacts");
        mc.received(new byte[]{4});
        check(Arrays.equals(mcLink.take(), new byte[]{31, 0}), "Companion channel list");
        byte[] channel = new byte[50];
        channel[0] = 18;
        channel[2] = 'P';
        mc.received(channel);
        check(Arrays.equals(mcLink.take(), new byte[]{40}), "Companion hardware variables");
        mc.received(Wire.join(new byte[]{21}, Wire.utf("gps:1,bme:0")));
        check(mc.mcVarsRead && "1".equals(mc.mcVars.get("gps")) && "0".equals(mc.mcVars.get("bme")), "GPS module found in the custom variables");
        // Older firmware answers ERR to the tuning and auto-add reads; the session goes on.
        check(Arrays.equals(mcLink.take(), new byte[]{43}), "Companion tuning parameters");
        mc.received(new byte[]{1, 1});
        check(Arrays.equals(mcLink.take(), new byte[]{59}), "Companion auto-add configuration");
        mc.received(new byte[]{1, 1});
        if (!mcLink.frames.isEmpty()) {
            check(mcLink.take()[0] == 10, "Companion poll");
            mc.received(new byte[]{10});
        }
        mt.received(new Wire.Proto().blob(3, new Wire.Proto().value(1, 0x12345678).encode()).encode());
        mt.received(new Wire.Proto().value(7, nonce).encode());
        check(mt.ready && mc.ready && mc.meshCoreGroupVoice() && sink.connected.size() == 2, "independent simultaneous sessions");

        byte[] fakeMtKey = new byte[32], fakeMcKey = new byte[64];
        Arrays.fill(fakeMtKey, (byte) 3);
        Arrays.fill(fakeMcKey, (byte) 7);
        byte[][] keys = new byte[2][];
        Wire.Proto security = new Wire.Proto().blob(1, new byte[32]).blob(2, fakeMtKey);
        mt.received(new Wire.Proto().blob(5, new Wire.Proto().blob(8, security.encode()).encode()).encode());
        mt.readPrivateKey(key -> keys[0] = key);
        mc.readPrivateKey(key -> keys[1] = key);
        check(Arrays.equals(mcLink.take(), new byte[]{23}), "Companion private key only on an explicit local request");
        mc.received(Wire.join(new byte[]{14}, fakeMcKey));
        check(Arrays.equals(keys[0], fakeMtKey) && Arrays.equals(keys[1], fakeMcKey), "both local key formats");
        mc.readPrivateKey(key -> keys[1] = key);
        check(mcLink.take()[0] == 23, "Companion local key request");
        mc.received(new byte[]{15});
        check(keys[1] == null, "disabled key export does not reuse a previous reply");

        // Path hash mode: DEVICE_INFO byte 81 (protocol 10+), set with CMD_SET_PATH_HASH_MODE [61, 0, mode].
        check(mc.mcPathHashMode == -1 && !mc.mcPathHashKnown(), "short DEVICE_INFO leaves the path hash unknown");
        byte[] deviceInfo = new byte[82];
        deviceInfo[0] = 13; deviceInfo[1] = 9; deviceInfo[81] = 1;
        mc.received(deviceInfo);
        check(mc.mcPathHashMode == -1, "protocol 9 has no path hash mode");
        boolean[] hashed = {false};
        mc.setMeshCorePathHash(1, ok -> hashed[0] = ok);
        check(!hashed[0] && mcLink.frames.isEmpty(), "path hash not sent to a firmware that does not report it");
        deviceInfo[1] = 14; deviceInfo[81] = 0;
        mc.received(deviceInfo);
        check(mc.mcPathHashMode == 0 && mc.mcPathHashKnown(), "DEVICE_INFO reports a 1-byte path hash");
        mc.setMeshCorePathHash(1, ok -> hashed[0] = ok);
        check(Arrays.equals(mcLink.take(), new byte[]{61, 0, 1}), "CMD_SET_PATH_HASH_MODE for 2 bytes");
        mc.received(new byte[]{0});
        check(hashed[0] && mc.mcPathHashMode == 1, "path hash of 2 bytes kept after OK");
        hashed[0] = false;
        mc.setMeshCorePathHash(3, ok -> hashed[0] = ok);
        check(!hashed[0] && mcLink.frames.isEmpty(), "path hash mode above 2 refused before sending");
        String[] commands = LoraPlans.repeaterCommands(2.0);
        check(commands.length == 10 && "set txdelay 2.0".equals(commands[3]) && "set path.hash.mode 1".equals(commands[0]), "repeater reference commands");

        // Power-off: CLI "poweroff" through CMD_RUN_CLI_COMMAND (firmware 14+); a CLI reply means the board kept running.
        int[] powerOff = {-1};
        check(mc.meshCoreCli(), "Companion protocol 14 offers the CLI command");
        mc.powerOffMeshCore(outcome -> powerOff[0] = outcome);
        check(Arrays.equals(mcLink.take(), Wire.join(new byte[]{66}, Wire.utf("poweroff"))), "Companion power-off command");
        mc.received(new byte[]{29});
        check(powerOff[0] == RadioSession.POWER_OFF_IGNORED, "a board without power-off is reported");
        mc.powerOffMeshCore(outcome -> powerOff[0] = outcome);
        mcLink.take();
        mc.received(new byte[]{1, 1});
        check(powerOff[0] == RadioSession.POWER_OFF_REFUSED, "a refused power-off is reported");

        Reliable direct = Reliable.text("entrega");
        final String[] accepted = {""};
        mt.send("abcdef01", 0, RadioPackets.UNITY, direct.encode(), true,
                (ok, token, delay) -> accepted[0] = ok ? Integer.toString(token) : "error");
        Wire.Proto packet = Wire.Proto.parse(mtLink.take()).sub(1);
        check(packet.sub(4).number(1) == 256 && packet.number(17) == 1, "enhanced message shares private app port with voice");
        int token = packet.number(6);
        mt.received(new Wire.Proto().blob(11, new Wire.Proto().value(2, 8).value(4, token).encode()).encode());
        check(accepted[0].equals(Integer.toString(token)), "app observes actual Meshtastic queue acceptance");
        byte[] receipt = Reliable.receipt(direct.id).encode();
        mt.received(new Wire.Proto().blob(2, new Wire.Proto().fixed(1, 0xabcdef01).fixed(2, 0x12345678).value(17, 1)
                .blob(4, new Wire.Proto().value(1, 256).blob(2, receipt).encode()).encode()).encode());
        check(sink.port == RadioPackets.UNITY && sink.auth && Arrays.equals(sink.last, receipt), "Meshtastic application receipt routing");

        Wire.Proto heard = new Wire.Proto().fixed(1, 0xabcdef01).fixed(2, 0x12345678).value(12, -88);
        mt.received(new Wire.Proto().blob(2, heard.encode()).encode());
        check("abcdef01".equals(sink.measuredPeer) && Integer.valueOf(-88).equals(sink.rssi) && sink.heard > 0,
                "Meshtastic RF contact activity and RSSI");
        mt.received(new Wire.Proto().blob(2, heard.value(7, 1).value(14, 1).encode()).encode());
        check(sink.rssi == null && sink.snr == null, "MQTT reception is not a local signal measurement");
        Wire.Proto snrOnly = new Wire.Proto().fixed(1, 0xabcdef01).fixed(2, 0x12345678)
                .fixed(8, Float.floatToIntBits(-6.5f));
        mt.received(new Wire.Proto().blob(2, snrOnly.encode()).encode());
        check(sink.rssi == null && Float.valueOf(-6.5f).equals(sink.snr) && sink.heard > 0,
                "Meshtastic contact activity can be measured from SNR without RSSI");

        // Native reaction on a channel: what this app writes is what another app reads back as a reaction.
        byte[] reaction = Wire.join(new byte[]{(byte) 0xde, (byte) 0xad, (byte) 0xbe, (byte) 0xef}, Wire.utf("👍"));
        mt.send(RadioPackets.BROADCAST, 0, RadioPackets.REACTION, reaction, false, (ok, t, delay) -> { });
        Wire.Proto sentReaction = Wire.Proto.parse(mtLink.take()).sub(1);
        Wire.Proto reactionData = sentReaction.sub(4);
        check(sentReaction.number(2) == -1 && reactionData.number(1) == RadioPackets.TEXT && reactionData.number(7) == 0xdeadbeef
                && reactionData.number(8) == 1 && "👍".equals(Wire.str(reactionData.bytes(2))), "native reaction on the air: text, reply_id, emoji flag");
        mt.received(new Wire.Proto().blob(2, new Wire.Proto().fixed(1, 0xabcdef01).fixed(2, -1).value(3, 0)
                .blob(4, sentReaction.bytes(4)).fixed(6, 0x1234).encode()).encode());
        check(sink.port == RadioPackets.REACTION && Arrays.equals(sink.last, reaction), "native reaction from a channel reaches the app");

        byte[] amr = Arrays.copyOf(Voice.AMR, 19);
        amr[6] = 4;
        byte[] clip = Voice.split(amr, Voice.MC_DIRECT_FRAME, 123, 4, false).get(0).encode();
        mc.send("a1a2a3a4a5a6", 0, RadioPackets.VOICE, clip, false, (ok, ack, delay) -> {
            check(ok, "MeshCore radio accepted voice");
        });
        byte[] dm = mcLink.take();
        byte[] text = Arrays.copyOfRange(dm, 13, dm.length);
        check(dm[0] == 2 && Wire.str(text).startsWith(RadioPackets.MC_VOICE_PREFIX), "MeshCore native private carrier");
        mc.received(new byte[]{6, 0, 1, 0, 0, 0, 1, 0, 0, 0});
        byte[] inbound = Wire.join(new byte[]{16, -32, 0, 0}, Wire.fromHex("a1a2a3a4a5a6"));
        mc.received(Wire.join(Wire.join(inbound, new byte[]{0, 0, 1, 0, 0, 0}), text));
        check(sink.port == RadioPackets.VOICE && sink.auth && Arrays.equals(sink.last, clip), "MeshCore private host frame unwrapping");
        check("a1a2a3a4a5a6".equals(sink.measuredPeer) && sink.rssi == null && Float.valueOf(-8.0f).equals(sink.snr),
                "MeshCore contact signal uses signed SNR in dB");
        // Raw packet push (0x88) right before a flood DM: its RSSI and relay hashes go with the message.
        mc.received(new byte[]{(byte) 0x88, 40, -90, 9, 2, (byte) 0xa3, 0x5f, 1, 2, 3});
        byte[] flooded = Wire.join(Wire.join(inbound, new byte[]{2, 0, 2, 0, 0, 0}), Wire.utf("oi"));
        mc.received(flooded);
        check(mc.packetHops == 2 && Integer.valueOf(-90).equals(mc.packetRssi) && Float.valueOf(10f).equals(mc.packetSnr)
                && "p:a3,p:5f".equals(mc.packetRoute), "MeshCore message keeps RSSI, SNR and relays of its raw packet");
        check(Integer.valueOf(-90).equals(sink.rssi), "MeshCore contact RSSI from the raw packet");
        mc.received(new byte[]{(byte) 0x88, 40, -70, 9, 1, (byte) 0xa3, 1, 2, 3});
        mc.received(Wire.join(Wire.join(inbound, new byte[]{2, 0, 3, 0, 0, 0}), Wire.utf("oi")));
        check(mc.packetRssi == null && mc.packetRoute.isEmpty() && Float.valueOf(-8f).equals(mc.packetSnr),
                "a raw packet with another hop count is not attributed to the message");
        // A direct DM (path_len 0xff) from a contact whose known path has 2 hops: the message shows those 2 hops.
        byte[] listed = new byte[148];
        System.arraycopy(Wire.fromHex("a1a2a3a4a5a6"), 0, listed, 1, 6);
        listed[0] = 3; listed[33] = 1; listed[35] = 2; listed[36] = (byte) 0xc1; listed[37] = (byte) 0xc2;
        mc.received(listed);
        mc.received(Wire.join(Wire.join(inbound, new byte[]{(byte) 0xff, 0, 2, 0, 0, 0}), Wire.utf("oi")));
        check(mc.packetHops == 2, "MeshCore direct DM takes the hop count of the contact's known path: " + mc.packetHops);
        // ACK packet logged (0x88, flood, 1 relay) right before PUSH_CODE_SEND_CONFIRMED: the delivery keeps its signal and path.
        mc.received(new byte[]{(byte) 0x88, 24, -80, 13, 1, (byte) 0xb7, 9, 8, 7, 6});
        mc.received(new byte[]{(byte) 0x82, 1, 0, 0, 0, 0, 0, 0, 0});
        check(mc.packetHops == 1 && Integer.valueOf(-80).equals(mc.packetRssi) && Float.valueOf(6f).equals(mc.packetSnr)
                && "p:b7".equals(mc.packetRoute), "MeshCore delivery confirmation keeps the ACK's signal and relays");
        mc.received(new byte[]{(byte) 0x82, 2, 0, 0, 0, 0, 0, 0, 0});
        check(mc.packetHops == -1 && mc.packetRssi == null && mc.packetSnr == null,
                "a confirmation without its ACK packet shows no stale signal");
        // Multiple ACKs: the first copy is a MULTIPART packet (type 10, here direct), heard at 0 dBm by a radio close by.
        mc.received(new byte[]{(byte) 0x88, 52, 0, 0x2a, 0, 0x13, (byte) 0x84, 0x29, 0x2c});
        mc.received(new byte[]{(byte) 0x82, 3, 0, 0, 0, 0, 0, 0, 0});
        check(Integer.valueOf(0).equals(mc.packetRssi) && Float.valueOf(13f).equals(mc.packetSnr),
                "MeshCore delivery confirmed by a MULTIPART ACK keeps its signal, 0 dBm included");

        mc.send(RadioPackets.BROADCAST, 0, RadioPackets.VOICE, clip, false, (ok, ack, delay) -> check(ok, "MeshCore broadcast accepted"));
        byte[] broadcast = mcLink.take();
        check(broadcast[0] == 62, "MeshCore group uses Companion data datagram");
        mc.received(new byte[]{0});
        String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(clip);
        check(b64.equals(Wire.str(text).substring(5)), "same audio despite different carriers");
        System.out.println("2 adapter sessions OK: simultaneous negotiation, MT receipt, MC voice DM and group");
        meshtasticReadHandshake();
        meshtasticRetryHandshake();
    }

    private static void meshtasticReadHandshake() throws Exception {
        Handler handler = new Handler();
        RadioSession session = new RadioSession(handler, Wire.Network.MESHTASTIC, new Sink());
        Link link = new Link();
        session.link = link;
        session.ready();
        int nonce = Wire.Proto.parse(link.take()).number(3);
        link.nextRead = () -> session.received(localInfo());
        handler.advanceBy(149);
        check(link.reads == 0 && session.self.isEmpty(), "no premature read");
        handler.advanceBy(1);
        check(link.reads == 1 && session.self.equals("12345678"), "initial config read without a FromNum notification");
        handler.advanceBy(14_900);
        session.received(new Wire.Proto().blob(5, new byte[0]).encode());
        handler.advanceBy(12_000);
        check(!session.stopped && link.frames.isEmpty(), "progress extends the handshake beyond its initial timeout");
        session.received(new Wire.Proto().value(7, nonce).encode());
        check(session.ready, "sync completes from the matching sentinel");
        int reads = link.reads;
        handler.advanceBy(130_000);
        check(link.reads == reads && session.ready, "startup timers stop on completion");
        System.out.println("Meshtastic sync OK: first read without notification and slow config stream");
    }

    private static void meshtasticRetryHandshake() throws Exception {
        Handler handler = new Handler();
        RadioSession session = new RadioSession(handler, Wire.Network.MESHTASTIC, new Sink());
        Link link = new Link();
        session.link = link;
        session.ready();
        int first = Wire.Proto.parse(link.take()).number(3);
        handler.advanceBy(16_000);
        int retry = Wire.Proto.parse(link.take()).number(3);
        check(first != retry, "retry uses a fresh configuration ID");
        session.received(localInfo());
        session.received(new Wire.Proto().value(7, first).encode());
        check(!session.ready, "late sentinel from the first request is ignored");
        session.received(new Wire.Proto().value(7, retry).encode());
        check(session.ready, "configuration retry succeeds");
        System.out.println("Meshtastic sync retry OK: stale request ID ignored");
    }

    private static byte[] localInfo() {
        return new Wire.Proto().blob(3, new Wire.Proto().value(1, 0x12345678).encode()).encode();
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static final class Link extends RadioLink {
        final ArrayDeque<byte[]> frames = new ArrayDeque<>();
        Runnable nextRead;
        int reads;
        @Override void write(byte[] frame, Written callback) { frames.add(frame); callback.result(true); }
        @Override void readAvailable() {
            reads++;
            Runnable action = nextRead;
            nextRead = null;
            if (action != null) action.run();
        }
        byte[] take() { return frames.remove(); }
    }

    private static final class Sink implements RadioSession.Sink {
        final java.util.Set<Wire.Network> connected = new java.util.HashSet<>();
        int port;
        boolean auth;
        byte[] last;
        String measuredPeer;
        Integer rssi;
        Float snr;
        long heard;

        @Override public void changed(RadioSession session) {
            if (session.ready) connected.add(session.network);
        }

        @Override public void node(RadioSession session, String id, String name, double lat, double lon, long seen, long time) { }

        @Override public void metrics(RadioSession session, String id, Integer rssi, Float snr, Integer battery,
                                      Double volts, long heard) {
            measuredPeer = id;
            this.rssi = rssi;
            this.snr = snr;
            this.heard = heard;
        }

        @Override public void payload(RadioSession session, String sender, String peer, int channel, int port, int id,
                                      boolean auth, byte[] data) {
            this.port = port; this.auth = auth; this.last = data;
        }

        @Override public void ack(RadioSession session, int token, boolean ok) { }
    }
}
