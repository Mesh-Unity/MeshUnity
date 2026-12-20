// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

final class ProtocolTest {
    public static void main(String[] args) throws Exception {
        contactLinks();
        voiceDelivery();
        bleProfiles();
        streamFraming();
        voiceHeader();
        voiceAcrossNetworks();
        audioDecAcrossNetworks();
        lyraAcrossNetworks();
        codec2AcrossNetworks();
        mimiAcrossNetworks();
        importedKeys();
        imagesAcrossNetworks();
        parityRecovery();
        reliableMessaging();
        groupInvites();
        radioSettingsAndEnergy();
        airtimeAndConformance();
        bridgeAcrossNetworks();
        usageHistory();
        sealedFiles();
        keyAgreementAndPublicChannels();
        HostSessionTest.run();
        System.out.println("21 suites OK: radio private key import, contact links, voice delivery, BLE profiles, transport, Voicetastic v3, dual-network audio, AudioDec, Codec2, Mimi, images, FEC, receipts and closed groups (invites, v2 encryption, roles), radio settings and energy, airtime and network conformance, network bridge, usage history, password-sealed files, constant-time X25519 and public channels, message paths and telemetry");
    }

    /** Backups and the phone copy sealed with a password: round trip, wrong password, tampering and cut files. */
    private static void sealedFiles() throws IOException {
        char[] password = "senha-de-teste".toCharArray();
        Seal.Key key = Seal.derive(password, new byte[16], 10_000);
        for (int size : new int[]{0, 1, 65_535, 65_536, 65_537, 200_000}) {
            byte[] data = new byte[size];
            new java.util.Random(size).nextBytes(data);
            byte[] sealed = Seal.seal(data, key);
            check(!Arrays.equals(Arrays.copyOfRange(sealed, Math.min(36, sealed.length), sealed.length), data) || size == 0, "sealed bytes differ from the data");
            java.io.InputStream raw = new java.io.BufferedInputStream(new java.io.ByteArrayInputStream(sealed));
            check(Seal.sealed(raw), "sealed file recognized");
            Seal.Header header = Seal.header(raw);
            Seal.Key again = Seal.keyFor(header, password);
            check(Arrays.equals(again.secret.getEncoded(), key.secret.getEncoded()), "key derived again from the header");
            check(Arrays.equals(Seal.input(raw, header, again).readAllBytes(), data), "round trip of " + size + " bytes");
        }
        byte[] sealed = Seal.seal(new byte[100_000], key);
        java.io.ByteArrayInputStream raw = new java.io.ByteArrayInputStream(sealed);
        Seal.Header header = Seal.header(raw);
        try { Seal.input(raw, header, Seal.keyFor(header, "outra-senha".toCharArray())); check(false, "wrong password refused"); }
        catch (Seal.WrongPassword expected) { }
        byte[] changed = sealed.clone();
        changed[changed.length - 5] ^= 1;
        check(fails(changed, password), "changed last chunk refused");
        check(fails(Arrays.copyOf(sealed, sealed.length - 30), password), "cut file refused");
        check(fails(Arrays.copyOf(sealed, 36 + 5 + 65_536 + 16), password), "file without its last chunk refused");
        check(!Seal.sealed(new java.io.BufferedInputStream(new java.io.ByteArrayInputStream("{\"format\":2}".getBytes()))), "plain backup still recognized");
        check(Seal.Key.decode(key.encode()) != null && Arrays.equals(Seal.Key.decode(key.encode()).secret.getEncoded(), key.secret.getEncoded()), "saved key read back");
    }

    /** Constant-time X25519 against RFC 7748 and the earlier BigInteger ladder; channels with keys anyone knows. */
    private static void keyAgreementAndPublicChannels() {
        check(Arrays.equals(OpenDirect.x25519(Wire.fromHex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"),
                Wire.fromHex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")),
                Wire.fromHex("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")), "RFC 7748 vector 1");
        check(Arrays.equals(OpenDirect.x25519(Wire.fromHex("4b66e9d4d1b4673c5ad22691957d6af5c11b6421e0ea01d42ca4169e7918ba0d"),
                Wire.fromHex("e5210f12786811d3f4b7959d0538ae2c31dbe7106fc03c3efc4cd549c715a493")),
                Wire.fromHex("95cbde9476e8907d7aade45cb4b873f88b595a68799fa152e6f8f7647aac7957")), "RFC 7748 vector 2");
        byte[] nine = new byte[32];
        nine[0] = 9;
        check(Arrays.equals(OpenDirect.x25519(Wire.fromHex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a"), nine),
                Wire.fromHex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")), "RFC 7748 public key from the base point");
        java.util.Random random = new java.util.Random(7748);
        java.math.BigInteger p = java.math.BigInteger.ONE.shiftLeft(255).subtract(java.math.BigInteger.valueOf(19));
        for (int n = 0; n < 2000; n++) {
            byte[] scalar = new byte[32], u = new byte[32];
            random.nextBytes(scalar);
            random.nextBytes(u);
            java.math.BigInteger value = littleEndian(u).mod(p);
            check(Arrays.equals(OpenDirect.x25519(scalar, value), referenceX25519(scalar, value)), "same key as the earlier ladder (" + n + ")");
        }
        check(PublicChannel.meshtastic(new byte[]{1}), "Meshtastic AQ== is public");
        check(PublicChannel.meshtastic(new byte[0]), "Meshtastic without key is public");
        check(PublicChannel.meshtastic(Wire.fromHex("d4f1bb3a20290759f0bcffabcf4e6901")), "Meshtastic default key written out is public");
        check(PublicChannel.meshtastic(Wire.fromHex("d4f1bb3a20290759f0bcffabcf4e6905")), "Meshtastic simple key 5 is public");
        check(!PublicChannel.meshtastic(Wire.fromHex("00112233445566778899aabbccddeeff")), "Meshtastic own key is private");
        check(!PublicChannel.meshtastic(new byte[32]), "Meshtastic 256-bit key is private");
        check(PublicChannel.meshcore("Public", Wire.fromHex("8b3387e9c5cdea6ac9e5edbaa115cd72")), "MeshCore Public is public");
        check(PublicChannel.meshcore(OpenDirect.CHANNEL, OpenDirect.channelSecret()), "MeshCore hashtag channel is public");
        check(!PublicChannel.meshcore("#grupo", Wire.fromHex("00112233445566778899aabbccddeeff")), "MeshCore hashtag name with own key is private");
        check(!PublicChannel.meshcore("Familia", Wire.fromHex("00112233445566778899aabbccddeeff")), "MeshCore own key is private");
    }

    private static java.math.BigInteger littleEndian(byte[] bytes) {
        byte[] big = new byte[bytes.length + 1];
        for (int i = 0; i < bytes.length; i++) big[bytes.length - i] = bytes[i];
        return new java.math.BigInteger(big);
    }

    /** The BigInteger ladder used up to Build 112, kept here as the reference. */
    private static byte[] referenceX25519(byte[] scalar, java.math.BigInteger u) {
        java.math.BigInteger p = java.math.BigInteger.ONE.shiftLeft(255).subtract(java.math.BigInteger.valueOf(19));
        java.math.BigInteger a24 = java.math.BigInteger.valueOf(121665);
        byte[] k = scalar.clone();
        k[0] &= (byte) 248;
        k[31] &= 127;
        k[31] |= 64;
        java.math.BigInteger x1 = u, x2 = java.math.BigInteger.ONE, z2 = java.math.BigInteger.ZERO, x3 = u, z3 = java.math.BigInteger.ONE;
        int swap = 0;
        for (int t = 254; t >= 0; t--) {
            int bit = (k[t >>> 3] >>> (t & 7)) & 1;
            swap ^= bit;
            if (swap == 1) { java.math.BigInteger a = x2; x2 = x3; x3 = a; a = z2; z2 = z3; z3 = a; }
            swap = bit;
            java.math.BigInteger a = x2.add(z2).mod(p), aa = a.multiply(a).mod(p);
            java.math.BigInteger b = x2.subtract(z2).mod(p), bb = b.multiply(b).mod(p);
            java.math.BigInteger e = aa.subtract(bb).mod(p);
            java.math.BigInteger c = x3.add(z3).mod(p), d = x3.subtract(z3).mod(p);
            java.math.BigInteger da = d.multiply(a).mod(p), cb = c.multiply(b).mod(p);
            x3 = da.add(cb).pow(2).mod(p);
            z3 = x1.multiply(da.subtract(cb).pow(2)).mod(p);
            x2 = aa.multiply(bb).mod(p);
            z2 = e.multiply(aa.add(a24.multiply(e))).mod(p);
        }
        if (swap == 1) { x2 = x3; z2 = z3; }
        java.math.BigInteger result = x2.multiply(z2.modPow(p.subtract(java.math.BigInteger.valueOf(2)), p)).mod(p);
        byte[] big = result.toByteArray(), out = new byte[32];
        for (int i = 0; i < 32 && i < big.length; i++) out[i] = big[big.length - 1 - i];
        return out;
    }

    private static boolean fails(byte[] sealed, char[] password) {
        try {
            java.io.ByteArrayInputStream raw = new java.io.ByteArrayInputStream(sealed);
            Seal.Header header = Seal.header(raw);
            Seal.input(raw, header, Seal.keyFor(header, password)).readAllBytes();
            return false;
        } catch (IOException expected) {
            return true;
        }
    }

    /** Charge samples and packets per hour for the charts in Conexões, and their saved form. */
    private static void usageHistory() {
        long hour = UsageHistory.HOUR, base = 1_700_000_000_000L - Math.floorMod(1_700_000_000_000L, hour);
        UsageHistory history = new UsageHistory();
        check(history.battery(base, 90, false), "first charge sample kept");
        check(!history.battery(base + 60_000L, 89, false), "sample within five minutes skipped");
        check(history.battery(base + 60_000L, 80, false), "large change kept at once");
        check(history.battery(base + 2 * 60_000L, 80, true), "plugging in kept at once");
        check(!history.battery(base + 3 * 60_000L, 101, true), "percent above 100 ignored");
        for (int i = 0; i < 5; i++) history.packet(base + 10 * 60_000L);
        history.packet(base + 2 * hour + 1);
        int[] hours = history.hourly(base + 2 * hour + 5);
        check(hours[23] == 1 && hours[21] == 5 && hours[22] == 0, "packets counted in their hour: " + Arrays.toString(hours));
        check(history.hourly(base + 30 * hour)[23] == 0, "a day later the old hour is gone");

        UsageHistory drain = new UsageHistory();
        drain.battery(base, 50, true);
        drain.battery(base + 10 * 60_000L, 80, false);
        drain.battery(base + 2 * hour + 10 * 60_000L, 76, false);
        check(Math.abs(drain.dropPerHour(base + 3 * hour) - 2.0) < 1e-9, "charge lost per hour on battery");
        check(Double.isNaN(new UsageHistory().dropPerHour(base)), "no rate without an hour on battery");

        check(history.takeDirty() && !history.takeDirty(), "dirty flag taken once");
        UsageHistory loaded = UsageHistory.load(history.save(), base + 2 * hour + 5);
        check(loaded.samples(base + 2 * hour + 5).size() == 3, "samples survive saving");
        check(Arrays.equals(loaded.hourly(base + 2 * hour + 5), hours), "hourly counts survive saving");
        check(loaded.samples(base + 2 * hour + 5).get(2).plugged, "plug state survives saving");
        check(UsageHistory.load(history.save(), base + 25 * hour).samples(base + 25 * hour).isEmpty(), "samples older than a day dropped on load");
        check(UsageHistory.load("1;x,y|", base).samples(base).isEmpty(), "damaged history starts empty");
    }

    /** Meshtastic ⇄ MeshCore bridge: the carried line, the same content seen by two bridges and the echo of an own message. */
    private static void bridgeAcrossNetworks() {
        String line = BridgeText.compose("Jacson - 6b97", Wire.Network.MESHTASTIC, " Teste ");
        check(line.equals("↪ Jacson - 6b97 (Meshtastic): Teste"), "bridge line keeps author and origin");
        String[] carried = BridgeText.parse(line);
        check(carried != null && carried[0].equals("Jacson - 6b97") && carried[1].equals("Meshtastic") && carried[2].equals("Teste"),
                "bridge line read back as author, network and text");
        String[] quoted = BridgeText.parse(BridgeText.compose("Ana (casa)", Wire.Network.MESHCORE, "> Td certo?\nOk"));
        check(quoted != null && quoted[0].equals("Ana (casa)") && quoted[2].equals("> Td certo?\nOk"), "bridged reply keeps its quote");
        check(BridgeText.parse("↪ sem rede: texto") == null && BridgeText.parse("Teste") == null, "plain texts are not bridge lines");

        // A location renamed by each bridge is still the same place: the second bridge does not send it back.
        String original = RadioPackets.locationText("Minha localização", -29.381553, -50.871902);
        String renamed = RadioPackets.locationText("B8C2 · Minha localização", -29.381553, -50.871902);
        String twice = RadioPackets.locationText("Jacson - 6b97 · B8C2 · Minh…", -29.3815531, -50.8719019);
        check(BridgeText.fingerprint(original).equals(BridgeText.fingerprint(renamed)) && BridgeText.fingerprint(renamed).equals(BridgeText.fingerprint(twice)),
                "location known by its place, whatever the name");
        check(!BridgeText.fingerprint(original).equals(BridgeText.fingerprint(RadioPackets.locationText("Minha localização", -29.3826, -50.8719))),
                "another place is another location");
        check(BridgeText.fingerprint("Teste (2/2)").equals(BridgeText.fingerprint("  teste ")), "text fingerprint ignores case, spaces and part numbers");

        // Echo: the own message coming back from another bridge, whole or split for MeshCore.
        check(BridgeText.sameContent("Teste", "Teste") && !BridgeText.sameContent("Teste de novo", "Teste"), "whole echo matches only the same text");
        String longText = "Reunião amanhã às 18h no ponto B, levem rádio carregado e antena extra para o morro";
        java.util.List<String> parts = java.util.Arrays.asList(longText.substring(0, 40) + " (1/2)", longText.substring(41) + " (2/2)");
        check(BridgeText.sameContent(longText, parts.get(0)) && BridgeText.sameContent(longText, parts.get(1)), "split echo matches its parts");
        check(BridgeText.part(parts.get(1)) == 2 && BridgeText.part("Teste") == 0, "part number of a split text");
        check(BridgeText.sameContent(original, twice) && !BridgeText.sameContent(original, "Teste"), "location echo matches by place");
    }

    /** Time on air (Semtech formula), the hourly share of automatic traffic, and the app keeping to its own port and prefix. */
    private static void airtimeAndConformance() throws Exception {
        check(AirtimeBudget.packetMillis(20, 7, 125, 5, 8) == 57, "time on air SF7/125 kHz, 20 bytes (56.6 ms)");
        check(AirtimeBudget.packetMillis(20, 12, 125, 5, 8) == 1319, "time on air SF12/125 kHz with low data rate optimisation");
        int longFast = AirtimeBudget.packetMillis(50 + AirtimeBudget.overhead(Wire.Network.MESHTASTIC), 11, 250, 5, 16);
        check(longFast > 750 && longFast < 950, "Meshtastic LongFast packet of 50 bytes plus header, about 0.85 s: " + longFast);

        AirtimeBudget budget = new AirtimeBudget();
        long now = 10 * AirtimeBudget.HOUR;
        budget.record(AirtimeBudget.Kind.RECEIPT, 100_000, now - 1000);
        check(budget.allows(AirtimeBudget.Kind.PRESENCE, 5_000, 3, null, now), "automatic traffic under 3 % of the hour goes");
        check(!budget.allows(AirtimeBudget.Kind.PRESENCE, 9_000, 3, null, now), "automatic traffic over 3 % of the hour waits");
        check(budget.allows(AirtimeBudget.Kind.USER, 60_000, 3, null, now), "the user's messages never wait");
        check(budget.allows(AirtimeBudget.Kind.PRESENCE, 9_000, 10, null, now), "a larger share lets it go");
        check(!budget.allows(AirtimeBudget.Kind.RECEIPT, 10, 10, 40f, now), "busy channel holds automatic traffic");
        check(budget.allows(AirtimeBudget.Kind.RECEIPT, 9_000, 3, null, now + AirtimeBudget.HOUR), "the window forgets after an hour");
        budget.record(AirtimeBudget.Kind.USER, 2_000, now);
        check(budget.used(now, null, false) == 102_000 && budget.used(now, null, true) == 100_000
                && budget.used(now, AirtimeBudget.Kind.USER, false) == 2_000, "time on air by kind");
        budget.hold(AirtimeBudget.Kind.PRESENCE, now);
        check(budget.held(now) == 1 && budget.held(now + AirtimeBudget.HOUR + 1) == 0, "held transmissions counted for an hour");

        // Mesh Unity's own traffic: port 256 (PRIVATE_APP range, 256-511) on Meshtastic, "~MU" text on MeshCore, "MU" envelopes.
        check(RadioPackets.VOICE >= 256 && RadioPackets.VOICE <= 511, "Meshtastic private port in the PRIVATE_APP range");
        byte[] envelope = Reliable.receipt(new byte[8]).encode();
        check(envelope[0] == 'M' && envelope[1] == 'U', "Mesh Unity envelope starts with MU");
        Wire.Proto toRadio = Wire.Proto.parse(RadioPackets.mtPacket("c0ffee12", 0, RadioPackets.VOICE, envelope, 77, false, true));
        Wire.Proto data = Wire.Proto.parse(Wire.Proto.parse(toRadio.bytes(1)).bytes(4));
        check(data.number(1) == 256 && !data.has(3), "app envelope goes on port 256 without asking the node for a reply");
        Wire.Proto text = Wire.Proto.parse(Wire.Proto.parse(Wire.Proto.parse(RadioPackets.mtPacket(RadioPackets.BROADCAST, 0,
                RadioPackets.TEXT, Wire.utf("oi"), 78, false, false)).bytes(1)).bytes(4));
        check(text.number(1) == 1 && "oi".equals(Wire.str(text.bytes(2))), "plain text stays a standard TEXT_MESSAGE_APP packet");
        check(RadioPackets.MC_CONTROL_PREFIX.startsWith("~MU") && RadioPackets.MC_VOICE_PREFIX.startsWith("~MU"),
                "MeshCore app traffic carries the ~MU prefix");
    }

    private static void contactLinks() throws Exception {
        byte[] key = Wire.fromHex("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        ContactLink a = new ContactLink(Wire.Network.MESHTASTIC, "c0ffee12", "João <Rede>", key);
        ContactLink b = ContactLink.parse(a.url(), Wire.Network.MESHCORE, "", "");
        check(b.net == a.net && b.id.equals(a.id) && b.name.equals(a.name) && Arrays.equals(b.key, key), "Meshtastic contact QR round trip");
        ContactLink c = new ContactLink(Wire.Network.MESHCORE, "0123456789ab", "Campo + Base", key);
        ContactLink parsed = ContactLink.parse(c.url(), Wire.Network.MESHTASTIC, "", "");
        check(parsed.net == c.net && parsed.id.equals(c.id) && parsed.name.equals(c.name), "MeshCore contact QR round trip");
        reject(() -> ContactLink.parse(Wire.hex(key, 0, 32), Wire.Network.MESHTASTIC, "", ""), "missing Meshtastic node ID");
    }

    private static void voiceDelivery() throws Exception {
        Voice.Frame original = new Voice.Frame(Voice.DATA, 0x55667788, 0, 2, 2, 1, 4, 1, false, new byte[]{4});
        Voice.Frame receipt = Voice.parse(Voice.receipt(original).encode());
        check(receipt.type == Voice.NACK && receipt.id == original.id && receipt.index == 0 && receipt.body[2] == 0, "positive Voicetastic receipt");
        Reliable group = Reliable.parse(Reliable.groupVoiceFeedback(receipt.encode()).encode());
        check(group.type == Reliable.GROUP_VOICE_FEEDBACK && Arrays.equals(group.content, receipt.encode()), "private group voice feedback");
        check(Voice.recordingLimit(60, 12200, 64) == 7, "high rate clip is bounded by the available fragments");
        check(Voice.recordingLimit(4, 4750, 96) == 4, "short clips retain the requested duration");
    }

    private static void bleProfiles() {
        BleProfile meshtastic = BleProfile.forNetwork(Wire.Network.MESHTASTIC);
        check(meshtastic.service.toString().equals("6ba1b218-15a8-461f-9fa8-5dcae273eafd"), "Meshtastic GATT service");
        check(meshtastic.write.toString().equals("f75c76d2-129e-4dad-a1dd-7866124401e7"), "Meshtastic ToRadio write");
        check(meshtastic.read.toString().equals("2c55e69e-4993-11ed-b878-0242ac120002"), "Meshtastic FromRadio read");
        check(meshtastic.notification.toString().equals("ed9da18c-a800-4f66-a670-aa7547e34453"), "Meshtastic FromNum wake notification");
        BleProfile meshCore = BleProfile.forNetwork(Wire.Network.MESHCORE);
        check(meshCore.service.toString().equals("6e400001-b5a3-f393-e0a9-e50e24dcca9e"), "MeshCore GATT service");
        check(meshCore.write.toString().equals("6e400002-b5a3-f393-e0a9-e50e24dcca9e"), "MeshCore UART write");
        check(meshCore.read == null && meshCore.notification.toString().equals("6e400003-b5a3-f393-e0a9-e50e24dcca9e"),
                "MeshCore receives data directly from notifications");
    }

    private static void streamFraming() throws Exception {
        byte[] mt = RadioPackets.mtPacket("12345678", 2, RadioPackets.VOICE, new byte[]{3, 4}, -1, true, true);
        Wire.Proto packet = Wire.Proto.parse(mt).sub(1);
        check(packet.number(2) == 0x12345678 && packet.number(3) == 2 && packet.number(6) == -1, "Meshtastic envelope");
        check(packet.number(10) == 1 && packet.number(17) == 1 && packet.sub(4).number(1) == 256, "ACK, PKI and private port");
        byte[] meshtastic = Wire.Network.MESHTASTIC.frame(mt);
        List<byte[]> received = new ArrayList<>();
        Wire.Stream stream = new Wire.Stream(Wire.Network.MESHTASTIC, received::add);
        stream.accept(new byte[]{2, (byte) 0x94}, 2);
        stream.accept(Arrays.copyOf(meshtastic, 3), 3);
        stream.accept(Wire.join(Arrays.copyOfRange(meshtastic, 3, meshtastic.length), meshtastic),
                meshtastic.length * 2 - 3);
        check(received.size() == 2 && Arrays.equals(received.get(1), mt), "TCP/serial buffering");
        byte[] mc = Wire.Network.MESHCORE.frame(new byte[]{22, 14});
        check(Wire.hex(mc, 0, mc.length).equals("3c0200160e"), "MeshCore host framing");
        received.clear();
        new Wire.Stream(Wire.Network.MESHCORE, received::add).accept(new byte[]{0x3e, 2, 0, 13, 14}, 5);
        check(Arrays.equals(received.get(0), new byte[]{13, 14}), "MeshCore radio framing");
        reject(() -> Wire.Proto.parse(new byte[]{18, -1}), "truncated protobuf");
    }

    private static void voiceHeader() throws Exception {
        Voice.Frame hello = new Voice.Frame(Voice.DATA, 0x12345678, 0, 0, 7, 0, 1, 0, true, new byte[]{4});
        byte[] frame = hello.encode();
        check(Wire.hex(frame, 0, frame.length).equals("031012345678000007000100860f13bc04"), "v3 independent header vector");
        Voice.Frame decoded = Voice.parse(frame);
        check(decoded.id == hello.id && decoded.end && decoded.body[0] == 4, "v3 roundtrip");
        frame[8] ^= 1;
        reject(() -> Voice.parse(frame), "v3 SHA-256 tag");
    }

    private static void voiceAcrossNetworks() throws Exception {
        byte[] original = amr(42);
        int[] limits = {Voice.MT_FRAME, Voice.MT_DIRECT_FRAME, Voice.MC_GROUP_FRAME, Voice.MC_DIRECT_FRAME};
        for (int limit : limits) {
            List<Voice.Frame> shards = Voice.split(original, limit, 13, 80, false);
            Voice.Assembly list = new Voice.Assembly(shards.get(shards.size() - 1), 0);
            for (int i = shards.size() - 1; i >= 0; i--) {
                Voice.Frame frame = shards.get(i);
                byte[] inner = frame.encode();
                check(inner.length <= limit, "voice path size");
                if (limit == Voice.MC_GROUP_FRAME) {
                    byte[] host = RadioPackets.mcVoice("0a1b2c3d4e5f", 3, inner);
                    byte[] radio = Wire.join(new byte[]{27, 0, 0, 0, 3, 0, (byte) RadioPackets.MC_VOICE_TYPE,
                            (byte) (RadioPackets.MC_VOICE_TYPE >>> 8), (byte) (host.length - 5)},
                            Arrays.copyOfRange(host, 5, host.length));
                    RadioPackets.VoiceDatagram parsed = RadioPackets.mcReadVoice(radio);
                    check(parsed.channel == 3 && parsed.sender.equals("0a1b2c3d4e5f"), "MeshCore group envelope");
                    inner = parsed.frame;
                }
                if (limit == Voice.MC_DIRECT_FRAME) {
                    byte[] host = RadioPackets.mcTextVoice("0a1b2c3d4e5f", inner, 1_750_000_000);
                    String envelope = Wire.stringAt(host, 13, host.length);
                    check(host[0] == 2 && envelope.startsWith(RadioPackets.MC_VOICE_PREFIX) && host.length <= 176, "MeshCore DM envelope");
                    inner = Base64.getUrlDecoder().decode(envelope.substring(RadioPackets.MC_VOICE_PREFIX.length()));
                }
                boolean done = list.accept(Voice.parse(inner), i + 1);
                check(done == (i == 0), "out of order reassembly");
            }
            check(Arrays.equals(list.amr(), original), "same AMR bytes after each carrier");
        }

        List<Voice.Frame> chunks = Voice.split(amr(42), Voice.MC_DIRECT_FRAME, 66, 0, false);
        Voice.Assembly partial = new Voice.Assembly(chunks.get(0), 0);
        partial.accept(chunks.get(0), 1);
        partial.accept(chunks.get(0), 2);
        partial.accept(chunks.get(2), 3);
        Voice.Frame negative = Voice.parse(partial.nack().encode());
        check(partial.have == 2 && (negative.body[2] & 128) == 0 && (negative.body[2] & 64) == 64, "duplicates and NACK bitmap");
        check(partial.amr().length == 6 + 13 * 6, "partial playback stops before hole");
        check(partial.endSeen, "a fragment heard again marks the sender as finished");
        Voice.Frame gaps = Voice.parse(partial.gaps().encode());
        check((gaps.body[2] & 64) == 64 && (gaps.body[2] & 32) == 0, "midway report lists only gaps before the highest fragment");
        Voice.Assembly fresh = new Voice.Assembly(chunks.get(0), 0);
        fresh.accept(chunks.get(0), 1);
        fresh.accept(chunks.get(1), 2);
        check(fresh.gaps() == null && !fresh.endSeen, "no midway report without a gap");
    }

    private static void audioDecAcrossNetworks() throws Exception {
        for (int stages : new int[]{4, 8}) audioDecAcrossNetworks(stages);
    }

    private static void audioDecAcrossNetworks(int stages) throws Exception {
        int samples = 2 * AudioDecClip.RATE - 1;
        byte[] id = Wire.fromHex("0123456789abcdef");
        long[][] codes = new long[AudioDecClip.frames(samples)][stages];
        codes[0][0] = 1023; codes[0][1] = 0; codes[0][2] = 341; codes[0][3] = 682;
        for (int frame = 1; frame < codes.length; frame++) {
            for (int stage = 0; stage < stages; stage++) codes[frame][stage] = (frame * 37 + stage * 101) % 1024;
        }
        byte[] clip = AudioDecClip.encode(id, samples, codes);
        byte[] wire = AudioDecClip.toWire(clip);
        check(Wire.hex(clip, AudioDecClip.HEADER, 5).equals("ffc00556aa"), "10-bit network packing vector");
        AudioDecClip decoded = AudioDecClip.decode(clip);
        check(decoded.samples == samples && decoded.stages == stages && Arrays.equals(decoded.model, id)
                && Arrays.deepEquals(codes, decoded.codes), "sample-accurate duration, stages and model ID");
        check(wire.length == 16 + 160 * AudioDecClip.frameBytes(stages), stages * 800 + " bps over the air plus 16 metadata bytes");
        int profile = AudioDecClip.profileOf(clip);
        check(AudioDecClip.stages(profile) == stages, "profile byte carries the stage count");
        byte[] corrupted = clip.clone();
        corrupted[corrupted.length - 1] ^= 1;
        reject(() -> AudioDecClip.decode(corrupted), "AudioDec corruption never gets a receipt");
        reject(() -> AudioDecClip.decode(Arrays.copyOf(clip, clip.length - 5)), "incomplete AudioDec never gets a receipt");

        int[] limits = {Voice.MT_FRAME, Voice.MT_DIRECT_FRAME, Voice.MC_GROUP_FRAME, Voice.MC_DIRECT_FRAME};
        for (int limit : limits) {
            boolean group = limit == Voice.MT_FRAME || limit == Voice.MC_GROUP_FRAME;
            List<Voice.Frame> frames = Voice.split(clip, limit, 77, 8, group);
            if (stages == 4) check(frames.size() < Voice.split(amr(100), limit, 78, 8, group).size(), "fewer frames than AMR-NB");
            check(AudioDecClip.recordingLimit(20, limit, stages) == 20, "20 s fit in one transfer");
            Voice.Assembly received = new Voice.Assembly(frames.get(0), 0);
            for (Voice.Frame frame : frames) {
                if (group && frame.type == Voice.DATA && frame.index == 1) continue;
                check(frame.encode().length <= limit, "AudioDec respects the network budget");
                received.accept(Voice.parse(frame.encode()), 1);
            }
            check(received.have == received.shards.length, "AudioDec reassembly, including group parity after one loss");
            check(Arrays.equals(clip, AudioDecClip.fromWire(received.body(), received.first.bitrate)), "identical AudioDec after reassembly");
            Voice.Frame ack = Voice.parse(Voice.receipt(received.first).encode());
            check(ack.codec == AudioDecClip.CODEC && ack.bitrate == profile, "AudioDec receipt keeps codec and profile");
        }
    }

    private static void lyraAcrossNetworks() throws Exception {
        int samples = 3 * LyraClip.RATE + 17;
        byte[][] frames = new byte[LyraClip.frameCount(samples)][];
        for (int i = 0; i < frames.length; i++) {
            int[] indices = new int[16];
            for (int q = 0; q < indices.length; q++) indices[q] = (i * 7 + q * 3) & 15;
            frames[i] = LyraClip.pack(indices);
            check(Arrays.equals(LyraClip.unpack(frames[i]), indices), "Lyra 4-bit packing round trip");
        }
        check(Wire.hex(LyraClip.pack(new int[]{1, 2, 15, 0}), 0, 2).equals("12f0"), "Lyra packing vector, high nibble first");
        byte[] clip = LyraClip.encode(samples, frames);
        check(LyraClip.matches(clip) && !AudioDecClip.matches(clip), "Lyra magic is distinct");
        check(LyraClip.toWire(clip).length == 8 + frames.length * LyraClip.FRAME_BYTES, "3.2 kbps over the air plus 8 metadata bytes");
        check(LyraClip.recordingLimit(20, Voice.MC_DIRECT_FRAME) == 20, "20 s of Lyra fit the smallest link");
        byte[] corrupted = clip.clone();
        corrupted[corrupted.length - 1] ^= 1;
        reject(() -> LyraClip.decode(corrupted), "Lyra corruption never gets a receipt");
        for (int limit : new int[]{Voice.MT_FRAME, Voice.MC_DIRECT_FRAME}) {
            List<Voice.Frame> split = Voice.split(clip, limit, 91, 3, limit == Voice.MT_FRAME);
            Voice.Assembly received = new Voice.Assembly(split.get(0), 0);
            for (Voice.Frame frame : split) received.accept(Voice.parse(frame.encode()), 1);
            check(received.first.codec == LyraClip.CODEC && received.first.bitrate == LyraClip.PROFILE, "Lyra codec byte");
            check(Arrays.equals(clip, LyraClip.fromWire(received.body())), "identical Lyra after reassembly");
        }
    }

    private static void codec2AcrossNetworks() throws Exception {
        for (int mode : new int[]{Codec2Clip.MODE_1300, Codec2Clip.MODE_700C}) {
            int samples = 10 * Codec2Clip.RATE;
            byte[] bits = new byte[Codec2Clip.frames(samples) * Codec2Clip.frameBytes(mode)];
            for (int i = 0; i < bits.length; i++) bits[i] = (byte) (i * 31 + mode);
            byte[] clip = Codec2Clip.encode(mode, samples, bits);
            check(Codec2Clip.matches(clip) && !LyraClip.matches(clip) && !AudioDecClip.matches(clip), "Codec2 magic is distinct");
            check(Codec2Clip.profileOf(clip) == mode, "Codec2 mode in the clip");
            check(Codec2Clip.toWire(clip).length == 9 + bits.length, "Codec2 over the air plus 9 metadata bytes");
            check(Codec2Clip.byteRate(mode) == (mode == Codec2Clip.MODE_700C ? 100 : 175), "Codec2 bytes per second");
            check(bits.length + 9 <= (Voice.MT_FRAME - Voice.HEADER) * (mode == Codec2Clip.MODE_700C ? 5 : 9), "10 s of Codec2 in a few LongFast packets");
            byte[] corrupted = clip.clone();
            corrupted[corrupted.length - 1] ^= 1;
            reject(() -> Codec2Clip.decode(corrupted), "Codec2 corruption never gets a receipt");
            for (int limit : new int[]{Voice.MT_FRAME, Voice.MC_DIRECT_FRAME}) {
                List<Voice.Frame> split = Voice.split(clip, limit, 77, 4, limit == Voice.MT_FRAME);
                Voice.Assembly received = new Voice.Assembly(split.get(0), 0);
                for (Voice.Frame frame : split) received.accept(Voice.parse(frame.encode()), 1);
                check(received.first.codec == Codec2Clip.CODEC && received.first.bitrate == mode, "Codec2 codec byte and mode");
                check(Arrays.equals(clip, Codec2Clip.fromWire(received.body())), "identical Codec2 after reassembly");
            }
        }
        reject(() -> Codec2Clip.encode(5, 3200, new byte[70]), "unknown Codec2 mode refused");
    }
    /** Backup e restauração: the public key the app expects after writing a private key to each radio. */
    private static void importedKeys() throws Exception {
        // RFC 7748 6.1: Alice's X25519 key, as Meshtastic keeps it.
        byte[] mt = Wire.fromHex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a");
        check(Wire.hex(OpenDirect.publicOf(mt, false), 0, 32).equalsIgnoreCase("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a"),
                "Meshtastic public key from its private key");
        // RFC 8032 7.1 test 1: MeshCore keeps SHA-512 of the seed, clamped (orlp ed25519).
        byte[] expanded = java.security.MessageDigest.getInstance("SHA-512")
                .digest(Wire.fromHex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60"));
        expanded[0] &= (byte) 248;
        expanded[31] &= 63;
        expanded[31] |= 64;
        byte[] ed = Wire.fromHex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
        check(OpenDirect.samePublic(OpenDirect.publicOf(expanded, true), ed), "MeshCore public key from its private key");
        byte[] other = ed.clone();
        other[3] ^= 1;
        check(!OpenDirect.samePublic(OpenDirect.publicOf(expanded, true), other), "another MeshCore key differs");
    }

    private static void mimiAcrossNetworks() throws Exception {
        int[] frame = {0, 2047, 1, 1024, 777, 5, 2046, 1365};
        check(Arrays.equals(MimiClip.unpack(MimiClip.pack(frame)), frame) && MimiClip.pack(frame).length == 11, "Mimi frame: 8 codes of 11 bits in 11 bytes");
        reject(() -> MimiClip.pack(new int[]{2048, 0, 0, 0, 0, 0, 0, 0}), "Mimi code above 11 bits refused");
        int samples = 10 * MimiClip.RATE + 700;
        int[][] codes = new int[MimiClip.frameCount(samples)][MimiClip.CODEBOOKS];
        for (int f = 0; f < codes.length; f++) for (int q = 0; q < MimiClip.CODEBOOKS; q++) codes[f][q] = (f * 131 + q * 17) & 2047;
        byte[] clip = MimiClip.encode(samples, codes);
        check(MimiClip.matches(clip) && !LyraClip.matches(clip) && !Codec2Clip.matches(clip) && !ImageClip.matches(clip), "Mimi magic is distinct");
        check(MimiClip.byteRate() == 138 && MimiClip.toWire(clip).length == 8 + 126 * 11, "Mimi at 1.1 kbps: 126 frames for 10 s");
        check(Arrays.deepEquals(MimiClip.decode(clip).codes, codes), "Mimi codes survive the clip");
        byte[] corrupted = clip.clone();
        corrupted[corrupted.length - 1] ^= 1;
        reject(() -> MimiClip.decode(corrupted), "Mimi corruption never gets a receipt");
        for (int limit : new int[]{Voice.MT_FRAME, Voice.MC_DIRECT_FRAME}) {
            List<Voice.Frame> split = Voice.split(clip, limit, 91, 6, limit == Voice.MT_FRAME);
            Voice.Assembly received = new Voice.Assembly(split.get(0), 0);
            for (Voice.Frame f : split) received.accept(Voice.parse(f.encode()), 1);
            check(received.first.codec == MimiClip.CODEC && received.first.bitrate == MimiClip.PROFILE, "Mimi codec byte and profile");
            check(Arrays.equals(clip, MimiClip.fromWire(received.body())), "identical Mimi after reassembly");
        }
    }
    private static void imagesAcrossNetworks() throws Exception {
        int[] rgb = new int[24];
        for (int i = 0; i < rgb.length; i++) rgb[i] = (i * 0x0a1b2c) & 0xf0f0f0;
        byte[] preview = ImageClip.packPreview(rgb);
        check(preview.length == 36 && Arrays.equals(ImageClip.unpackPreview(preview, 24), Arrays.stream(rgb).map(c -> c | c >>> 4).toArray()),
                "image preview at 12 bits a pixel");
        check(Arrays.equals(ImageClip.previewSize(160, 120), new int[]{6, 5}) && Arrays.equals(ImageClip.previewSize(90, 160), new int[]{3, 6}),
                "image preview grid follows the picture");
        byte[] webp = new byte[1700];
        for (int i = 0; i < webp.length; i++) webp[i] = (byte) (i * 13);
        byte[] clip = ImageClip.encode(160, 120, 6, 4, preview, webp);
        check(ImageClip.matches(clip) && !Codec2Clip.matches(clip) && !LyraClip.matches(clip), "image magic is distinct");
        check(ImageClip.toWire(clip).length == 9 + 36 + webp.length, "image over the air plus 45 header and preview bytes");
        byte[] corrupted = clip.clone();
        corrupted[corrupted.length - 1] ^= 1;
        reject(() -> ImageClip.decode(corrupted), "image corruption never gets a receipt");
        reject(() -> ImageClip.encode(160, 120, 6, 4, preview, new byte[ImageClip.MAX_BYTES + 1]), "image above the limit refused");
        for (int limit : new int[]{Voice.MT_FRAME, Voice.MC_DIRECT_FRAME}) {
            List<Voice.Frame> split = Voice.split(clip, limit, 55, 9, limit == Voice.MT_FRAME);
            Voice.Assembly received = new Voice.Assembly(split.get(0), 0);
            received.accept(Voice.parse(split.get(0).encode()), 1);
            byte[] early = ImageClip.partial(received.shards[0]);
            check(early != null && !ImageClip.complete(early) && Arrays.equals(ImageClip.header(early).preview, preview),
                    "image preview readable from the first fragment");
            for (Voice.Frame frame : split) received.accept(Voice.parse(frame.encode()), 1);
            check(received.first.codec == ImageClip.CODEC && received.first.bitrate == ImageClip.WEBP, "image codec byte");
            check(Arrays.equals(clip, ImageClip.fromWire(received.body())) && ImageClip.complete(clip), "identical image after reassembly");
        }
    }
    private static void parityRecovery() throws Exception {
        byte[][] data = {{1}, {2}, {3}};
        check(ReedSolomon.parity(data, 0, 1)[0] == 0, "independent GF256 parity vector");
        byte[] original = amr(120);
        List<Voice.Frame> frames = Voice.split(original, Voice.MC_GROUP_FRAME, 70, 0, true);
        Voice.Assembly input = new Voice.Assembly(frames.get(0), 0);
        for (Voice.Frame frame : frames) {
            if (frame.type == Voice.DATA && (frame.index == 1 || frame.index == 4)) continue;
            input.accept(Voice.parse(frame.encode()), 1);
        }
        check(input.have == input.shards.length && Arrays.equals(input.amr(), original), "recover two losses by FEC");
        Voice.Assembly finalMissing = new Voice.Assembly(frames.get(0), 0);
        for (Voice.Frame frame : frames) {
            if (frame.type != Voice.DATA || frame.index != frame.total - 1) finalMissing.accept(frame, 1);
        }
        check(finalMissing.have == finalMissing.shards.length - 1, "never infer trimmed last shard");
    }

    private static void groupInvites() throws Exception {
        byte[] publicKey = new byte[32];
        System.arraycopy(Wire.fromHex("a1a2a3a4a5a6"), 0, publicKey, 0, 6);
        GroupInvite link = new GroupInvite(Wire.Network.MESHCORE, "f16f9456c2310012", "a1a2a3a4a5a6",
                GroupInvite.newSecret(), publicKey);
        GroupInvite decoded = GroupInvite.parse(link.link());
        check(decoded.group.equals(link.group) && Arrays.equals(link.token, decoded.token)
                && Arrays.equals(link.publicKey, decoded.publicKey), "invite round trip");
        try { GroupInvite.parse(link.link() + "?x=y"); throw new AssertionError("malformed invite accepted"); }
        catch (IllegalArgumentException expected) { }
        Reliable join = Reliable.parse(GroupPacket.join(decoded).encode());
        byte[] credential = GroupInvite.newSecret();
        byte[] grant = Wire.join(credential, Wire.utf("Grupo de teste"));
        Reliable response = Reliable.parse(GroupPacket.signed(GroupPacket.GRANT, join.id, link.group, grant, link.token).encode());
        check(response.key().equals(join.key()) && Arrays.equals(GroupPacket.body(response, link.token), grant),
                "admission proof binds the invitation and request");
        reject(() -> GroupPacket.body(response, GroupInvite.newSecret()), "wrong invitation cannot accept an admission");
        byte[] message = GroupPacket.signed(GroupPacket.POST, Reliable.id(), link.group,
                Wire.join(GroupPacket.author("a1a2a3a4a5a6"), new byte[GroupPacket.TEXT_LIMIT]), credential).encode();
        check(RadioPackets.mcDirect(link.admin, Wire.join(Wire.utf(RadioPackets.MC_CONTROL_PREFIX),
                Base64.getUrlEncoder().withoutPadding().encode(message)), 1).length <= 165, "group relay fits MeshCore direct transport");
        message[message.length - 1] ^= 1;
        reject(() -> GroupPacket.body(Reliable.parse(message), credential), "forged group post rejected");
        closedGroupRoles(link.group, credential);
    }

    // Mirrors ManagedGroups, which needs Android and is not compiled here.
    private static final int GROUP_MEMBER = 0, GROUP_ADMIN = 1, ACT_REMOVE = 1, ACT_INVITE = 2;

    /** Protocol v2: encrypted bodies, roster pages and member requests to the owner's radio. */
    private static void closedGroupRoles(String group, byte[] credential) throws Exception {
        byte[] text = Wire.join(GroupPacket.author("0a1b2c3d4e5f"), Wire.utf("reunião às 18h no ponto B"));
        byte[] post = GroupPacket.signed(GroupPacket.POST, Reliable.id(), group, text, credential).encode();
        check(!Wire.str(post).contains("reunião") && !Wire.str(post).contains("ponto B"), "group post body is encrypted");
        check(Arrays.equals(GroupPacket.body(Reliable.parse(post), credential), text), "group post decrypts for the member");
        reject(() -> GroupPacket.body(Reliable.parse(post), GroupInvite.newSecret()), "another member's credential cannot read it");
        byte[] id = Reliable.id();
        byte[] first = GroupPacket.signed(GroupPacket.POST, id, group, text, credential).encode();
        byte[] second = GroupPacket.signed(GroupPacket.POST, Reliable.id(), group, text, credential).encode();
        check(!Arrays.equals(Arrays.copyOfRange(first, 20, first.length - 16), Arrays.copyOfRange(second, 20, second.length - 16)),
                "each message id gives a fresh keystream");

        for (Wire.Network net : Wire.Network.values()) {
            int length = GroupPacket.idLength(net);
            List<String> ids = new ArrayList<>();
            List<Integer> roles = new ArrayList<>();
            for (int i = 0; i < GroupPacket.ROSTER_PAGE; i++) {
                byte[] raw = new byte[length];
                Arrays.fill(raw, (byte) (0x11 * (i + 1)));
                ids.add(Wire.hex(raw, 0, length));
                roles.add(i == 2 ? GROUP_ADMIN : GROUP_MEMBER);
            }
            byte[] page = GroupPacket.rosterPage(net, 7, 1, 2, ids, roles);
            Reliable roster = Reliable.parse(GroupPacket.signed(GroupPacket.ROSTER, Reliable.id(), group, page, credential).encode());
            byte[] body = GroupPacket.body(roster, credential);
            check(body[0] == 7 && body[1] == 1 && body[2] == 2, net.title + " roster page header");
            check(GroupPacket.author(net, body, 3 + 2 * (length + 1)).equals(ids.get(2)) && body[3 + 2 * (length + 1) + length] == GROUP_ADMIN,
                    net.title + " roster entry keeps ID and role");
            byte[] wire = roster.encode();
            check(RadioPackets.mcDirect("0a1b2c3d4e5f", Wire.join(Wire.utf(RadioPackets.MC_CONTROL_PREFIX),
                    Base64.getUrlEncoder().withoutPadding().encode(wire)), 1).length <= 165, net.title + " full roster page fits MeshCore DM");
        }
        check(!GroupPacket.validSize(GroupPacket.ROSTER, 27 + GroupPacket.ROSTER_PAGE * 7 + 1), "oversized roster rejected");

        byte[] remove = GroupPacket.manage(ACT_REMOVE, GroupPacket.author("a1b2c3d4"));
        Reliable request = Reliable.parse(GroupPacket.signed(GroupPacket.MANAGE, Reliable.id(), group, remove, credential).encode());
        byte[] decoded = GroupPacket.body(request, credential);
        check(decoded[0] == ACT_REMOVE && GroupPacket.author(Wire.Network.MESHTASTIC, decoded, 1).equals("a1b2c3d4"),
                "remove request carries the Meshtastic target");
        byte[] token = GroupInvite.newSecret();
        byte[] invite = GroupPacket.body(Reliable.parse(GroupPacket.signed(GroupPacket.MANAGE, Reliable.id(), group,
                GroupPacket.manage(ACT_INVITE, token), credential).encode()), credential);
        check(Arrays.equals(Arrays.copyOfRange(invite, 1, 17), token), "admin invite request carries the token");
        reject(() -> Reliable.parse(Arrays.copyOf(request.encode(), request.encode().length - 1)), "truncated manage request rejected");

        // Reactions: encrypted to the owner's radio and passed on; the longest one still fits a MeshCore DM.
        byte[] message = Reliable.id();
        for (Wire.Network net : Wire.Network.values()) {
            String author = net == Wire.Network.MESHTASTIC ? "a1b2c3d4" : "0a1b2c3d4e5f";
            for (String emoji : new String[]{"👍", "❤️", "", "🙏🏽🙏🏽🙏🏽🙏🏽🙏🏽"}) {
                Reliable react = Reliable.parse(GroupPacket.signed(GroupPacket.REACT, Reliable.id(), group,
                        GroupPacket.reaction(net, message, author, emoji), credential).encode());
                byte[] body = GroupPacket.body(react, credential);
                String back = GroupPacket.reactionEmoji(net, body);
                check(back != null && Wire.str(GroupPacket.clipUtf(emoji, GroupPacket.REACT_EMOJI)).equals(back)
                        && Arrays.equals(Arrays.copyOf(body, 8), message) && GroupPacket.author(net, body, 8).equals(author),
                        net.title + " group reaction keeps message, author and emoji " + emoji);
                check(RadioPackets.mcDirect("0a1b2c3d4e5f", Wire.join(Wire.utf(RadioPackets.MC_CONTROL_PREFIX),
                        Base64.getUrlEncoder().withoutPadding().encode(react.encode())), 1).length <= 165, net.title + " group reaction fits MeshCore DM");
            }
            check(!Wire.str(GroupPacket.signed(GroupPacket.REACT, Reliable.id(), group, GroupPacket.reaction(net, message, author, "😂"),
                    credential).encode()).contains("😂"), net.title + " group reaction is encrypted");
        }
        check(GroupPacket.reactionEmoji(Wire.Network.MESHCORE, new byte[13]) == null, "short reaction body rejected");
        check(!GroupPacket.validSize(GroupPacket.REACT, 24 + 8 + 6 + GroupPacket.REACT_EMOJI + 1), "oversized reaction rejected");
    }

    /** Editing one field of a radio config section keeps the rest; energy profiles and battery estimates. */
    private static void radioSettingsAndEnergy() throws Exception {
        // LoRa section with preset, region, hops, a 64-bit field (tag 1, wire type 1) and a repeated field.
        byte[] lora = Wire.join(new Wire.Proto().value(1, 1).value(2, 0).value(7, 26).value(8, 3).encode(),
                new byte[]{(byte) 0xf9, 0x06, 1, 2, 3, 4, 5, 6, 7, 8, (byte) 0x82, 0x07, 1, 9, (byte) 0x82, 0x07, 1, 10});
        byte[] edited = Wire.Proto.replace(lora, new Wire.Proto().value(2, 4).value(8, 5), 2, 8);
        Wire.Proto parsed = Wire.Proto.parse(edited);
        check(parsed.number(2) == 4 && parsed.number(8) == 5 && parsed.number(7) == 26 && parsed.number(1) == 1, "config edit changes only the chosen fields");
        check(Wire.hex(edited, 0, edited.length).contains("f906010203040506070882070109820701 0a".replace(" ", "")),
                "64-bit and repeated fields kept byte for byte");
        check(Wire.Proto.replace(new byte[0], new Wire.Proto().value(13, 1), 13).length == 2, "edit of a section the radio never sent");
        reject(() -> Wire.Proto.replace(new byte[]{0x0a, 5, 1}, new Wire.Proto(), 1), "truncated section rejected");

        PowerPolicy.Battery liIon = PowerPolicy.Battery.LI_ION;
        check(liIon.percent(4.2) == 100 && liIon.percent(3.7) == 35 && liIon.percent(2.9) == 0 && liIon.percent(3.75) == 43, "Li-ion curve");
        check(PowerPolicy.Battery.LEAD_12.percent(12.2) == 50 && PowerPolicy.Battery.LIFEPO4.percent(3.3) == 50, "lead-acid and LiFePO4 curves");
        int previous = -1;
        for (PowerPolicy.Battery type : PowerPolicy.Battery.values()) {
            previous = -1;
            for (double v = 2.0; v <= 13.5; v += 0.01) {
                int now = type.percent(v);
                if (now < previous) throw new AssertionError(type + " curve is not monotonic");
                previous = now;
            }
        }
        check(PowerPolicy.charge(77, 3.0, liIon) == 77 && PowerPolicy.charge(null, 4.0, liIon) == 80 && PowerPolicy.charge(null, null, liIon) == -1,
                "reported charge wins over the voltage estimate");
        PowerPolicy.Plan saver = PowerPolicy.Plan.preset(PowerPolicy.Profile.SAVER), balanced = PowerPolicy.Plan.preset(PowerPolicy.Profile.BALANCED);
        PowerPolicy.Plan performance = PowerPolicy.Plan.preset(PowerPolicy.Profile.PERFORMANCE);
        check(PowerPolicy.reconnectDelay(performance, 50) == 10_000 && PowerPolicy.reconnectDelay(balanced, 50) == 60_000
                && PowerPolicy.reconnectDelay(saver, 50) == 120_000 && PowerPolicy.reconnectDelay(balanced, 1) == 1500, "reconnection pace per profile");
        long quiet = 11 * 60_000L, awake = 2 * 60_000L;
        check(PowerPolicy.shouldSleep(saver, false, quiet, awake), "power saving sleeps on a quiet mesh");
        check(!PowerPolicy.shouldSleep(balanced, false, quiet, awake) && !PowerPolicy.shouldSleep(performance, false, quiet, awake),
                "balanced and performance keep the link");
        check(!PowerPolicy.shouldSleep(saver, true, quiet, awake), "pending messages keep the link");
        check(!PowerPolicy.shouldSleep(saver, false, 9 * 60_000L, awake) && !PowerPolicy.shouldSleep(saver, false, quiet, 30_000L),
                "quiet time and minimum wake window");
        check(saver.radioSaving && saver.txPower < balanced.txPower && performance.txPower == 0 && saver.wifi == 0 && balanced.wifi == PowerPolicy.KEEP
                && saver.linkPriority == PowerPolicy.LINK_LOW_POWER && performance.linkPriority == PowerPolicy.LINK_HIGH, "preset bundles");

        java.util.Map<String, Object> saved = new java.util.HashMap<>();
        PowerPolicy.Settings settings = new PowerPolicy.Settings() {
            @Override public String text(String key, String fallback) { Object v = saved.get(key); return v == null ? fallback : (String) v; }
            @Override public int number(String key, int fallback) { Object v = saved.get(key); return v == null ? fallback : (Integer) v; }
            @Override public boolean flag(String key, boolean fallback) { Object v = saved.get(key); return v == null ? fallback : (Boolean) v; }
        };
        PowerPolicy.Editor editor = new PowerPolicy.Editor() {
            @Override public void text(String key, String value) { saved.put(key, value); }
            @Override public void number(String key, int value) { saved.put(key, value); }
            @Override public void flag(String key, boolean value) { saved.put(key, value); }
        };
        check(PowerPolicy.Plan.load(settings, "MESHCORE:", false).profile == PowerPolicy.Profile.BALANCED, "balanced by default");
        PowerPolicy.Plan custom = PowerPolicy.Plan.preset(PowerPolicy.Profile.SAVER);
        custom.sleep = false; custom.quietMinutes = 3; custom.txPower = 99; custom.presenceMinutes = 7;
        custom.saveCustom(editor, "MESHCORE:");
        saved.put("MESHCORE:power-profile", "CUSTOM");
        PowerPolicy.Plan loaded = PowerPolicy.Plan.load(settings, "MESHCORE:", false);
        check(loaded.profile == PowerPolicy.Profile.CUSTOM && !loaded.sleep && loaded.quietMinutes == 3 && loaded.txPower == 30
                && loaded.presenceMinutes == 7 && loaded.radioSaving, "custom plan saved per radio and bounded");
        check(PowerPolicy.Plan.load(settings, "MESHTASTIC:", false).profile == PowerPolicy.Profile.BALANCED, "each radio keeps its own plan");
        PowerPolicy.Plan forced = PowerPolicy.Plan.load(settings, "MESHCORE:", true);
        check(forced.forced && forced.profile == PowerPolicy.Profile.SAVER && forced.sleep, "low phone battery forces the saver preset");
        check(PowerPolicy.phoneSaver(false, 15, false, 15) && !PowerPolicy.phoneSaver(false, 16, false, 15)
                && PowerPolicy.phoneSaver(true, 24, false, 15) && !PowerPolicy.phoneSaver(true, 25, false, 15)
                && !PowerPolicy.phoneSaver(true, 5, true, 15) && !PowerPolicy.phoneSaver(false, 5, false, 0), "phone battery rule with hysteresis");

        check(PowerPolicy.hopsFor(-1, 1, 3) == 3 && PowerPolicy.hopsFor(0, 1, 3) == 1 && PowerPolicy.hopsFor(1, 1, 3) == 2
                && PowerPolicy.hopsFor(5, 1, 3) == 3 && PowerPolicy.hopsFor(0, 2, 4) == 2 && PowerPolicy.hopsFor(2, 9, 4) == 4, "hop limit per message");
        check(PowerPolicy.adaptPower(20, -12f, 10, 22) == 22 && PowerPolicy.adaptPower(20, 9f, 10, 22) == 18
                && PowerPolicy.adaptPower(11, 9f, 10, 22) == 10 && PowerPolicy.adaptPower(0, 0f, 10, 22) == 22
                && PowerPolicy.adaptPower(17, null, 10, 14) == 14, "adaptive transmit power");
        check(PowerPolicy.Battery.LIPO.percent(4.2) == 100 && PowerPolicy.Battery.LIPO.percent(3.82) == 50, "LiPo curve");
        PowerPolicy.BatteryProfile range = PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LIPO);
        range.custom = true;
        range.emptyMv = 3350;
        range.fullMv = 4200;
        check(range.problem() == null && range.percent(3.74) == 17 && range.percent(3.30) == 0 && range.percent(4.25) == 100,
                "custom range rescales the LiPo curve");
        range.linear = true;
        check(range.percent(3.74) == 46, "custom range, linear");
        range.linear = false;
        check(Math.abs(range.voltageFor(0) - 3.35) < 0.005 && Math.abs(range.voltageFor(100) - 4.20) < 0.005
                && range.percent(range.voltageFor(15)) == 15, "voltage of a percent on the custom range");
        range.offsetMv = 80;
        check(range.percent(4.12) == 100 && Math.abs(range.corrected(4.12) - 4.20) < 1e-9, "reading correction");
        range.offsetMv = 0;
        check(PowerPolicy.charge(77, 3.74, range) == 77, "firmware percent kept by default");
        range.appCalc = true;
        check(PowerPolicy.charge(77, 3.74, range) == 17 && PowerPolicy.charge(77, null, range) == 77, "app computes the percent when asked");
        PowerPolicy.BatteryProfile narrow = PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LIPO);
        narrow.custom = true;
        narrow.emptyMv = 3350;
        narrow.fullMv = 3500;
        PowerPolicy.BatteryProfile low = PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LIPO);
        low.custom = true;
        low.emptyMv = 2000;
        low.fullMv = 4200;
        check(narrow.problem() != null && low.problem() != null, "custom range validation");
        range.save(editor, "MESHCORE:", "b8c2");
        PowerPolicy.BatteryProfile own = PowerPolicy.BatteryProfile.load(settings, "MESHCORE:", "b8c2");
        PowerPolicy.BatteryProfile other = PowerPolicy.BatteryProfile.load(settings, "MESHCORE:", "435e");
        // A range saved before the equalizer comes back as 21 points with the same ends and about the same reading.
        check(own.custom && own.points != null && own.emptyMv == 3350 && own.fullMv == 4200 && Math.abs(own.percent(3.74) - range.percent(3.74)) <= 1
                        && other.type == PowerPolicy.Battery.LIPO && !other.custom && !other.appCalc,
                "battery profile per radio, new radios take the last chemistry");
        own.save(editor, "MESHCORE:", "b8c2");
        check(PowerPolicy.BatteryProfile.load(settings, "MESHCORE:", "b8c2").signature().equals(own.signature()), "equalizer curve saved and loaded");
        int[] lipo = PowerPolicy.BatteryProfile.curvePoints(PowerPolicy.Battery.LIPO);
        boolean rising = lipo.length == 21 && lipo[0] == 3000 && lipo[20] == 4200;
        for (int i = 1; i < lipo.length; i++) rising &= lipo[i] > lipo[i - 1];
        PowerPolicy.BatteryProfile eq = PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LI_ION);
        eq.custom = true;
        eq.usePoints(PowerPolicy.BatteryProfile.linePoints(3200, 4200));
        check(rising && eq.problem() == null && eq.percent(3.70) == 50 && eq.percent(3.25) == 5 && Math.abs(eq.voltageFor(50) - 3.70) < 0.001,
                "equalizer points: rising, percent between points and the voltage of a percent");
        eq.points[10] = eq.points[9];
        check(eq.problem() != null, "equalizer points must rise");
        PowerPolicy.BatteryProfile lifepo = PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LIFEPO4);
        check(lifepo.percent(3.49) == 94 && lifepo.mismatch(3.49, 3.95) != null && lifepo.mismatch(3.49, 3.49) == null
                && PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LIPO).mismatch(3.49, 4.1) == null
                && PowerPolicy.BatteryProfile.defaults(PowerPolicy.Battery.LIPO).mismatch(2.5, 2.5) != null, "voltage that does not fit the chemistry");
        PowerPolicy.VoltageWindow window = new PowerPolicy.VoltageWindow();
        window.add(3.70, 0);
        window.add(3.60, 60_000);
        check(Math.abs(window.average(60_000) - 3.65) < 1e-9 && window.highest(60_000) == 3.70, "recent voltage average");
        window.add(3.80, 20 * 60_000);
        check(Math.abs(window.average(20 * 60_000) - 3.80) < 1e-9, "old readings leave the average");
        byte[] hopped = RadioPackets.mtPacket("12345678", 0, RadioPackets.TEXT, new byte[]{1}, 7, false, false, 2);
        check(Wire.Proto.parse(hopped).sub(1).number(9) == 2, "hop limit written in the Meshtastic packet");
    }
    private static void messagePaths() throws Exception {
        byte[] oneByte = {0, 0, 3, (byte) 0xa3, 0x5f, 0x07};
        check(RadioSession.mcPathTokens(oneByte, 2).equals("p:a3,p:5f,p:07"), "MeshCore 1-byte path hashes");
        byte[] twoBytes = {0x42, (byte) 0xa3, 0x01, 0x5f, 0x02};
        check(RadioSession.mcPathTokens(twoBytes, 0).equals("p:a301,p:5f02"), "MeshCore 2-byte path hashes");
        check(RadioSession.mcPathTokens(new byte[]{(byte) 0xff}, 0).isEmpty() && RadioSession.mcPathTokens(new byte[]{3, 1}, 0).equals("p:01"),
                "unknown and truncated MeshCore paths");
        // Cayenne LPP: channel 1 voltage 4.12 V, channel 1 percentage 87, channel 2 temperature.
        byte[] lpp = {0, 0, 0, 0, 0, 0, 0, 0, 1, 116, 0x01, (byte) 0x9c, 1, 120, 87, 2, 103, 0, (byte) 0xfa};
        double[] battery = RadioSession.lppBattery(lpp, 8);
        check(Math.abs(battery[0] - 4.12) < 1e-9 && battery[1] == 87, "MeshCore telemetry battery from LPP");
        check(Double.isNaN(RadioSession.lppBattery(new byte[]{1, 99, 5}, 0)[0]), "unknown LPP type stops parsing");
        byte[] forward = Wire.join(Wire.le(0x11111111), Wire.le(0x22222222));
        Wire.Proto oldFirmware = Wire.Proto.parse(new Wire.Proto().blob(1, forward).encode());
        check(RadioSession.mtRoute("33333333", oldFirmware).equals(Arrays.asList("22222222", "11111111")), "traceroute reversed on old firmware");
        Wire.Proto newFirmware = Wire.Proto.parse(new Wire.Proto().blob(1, forward).blob(3, Wire.le(0x44444444)).encode());
        check(RadioSession.mtRoute("33333333", newFirmware).equals(Arrays.asList("44444444")), "traceroute route_back");
        check(RadioSession.mtKind(2) == RadioPackets.KIND_ROUTER && RadioSession.mtKind(5) == RadioPackets.KIND_TRACKER
                && RadioSession.mtKind(0) == RadioPackets.KIND_CLIENT && RadioSession.mcKind(2) == RadioPackets.KIND_ROUTER
                && RadioSession.mcKind(4) == RadioPackets.KIND_TRACKER, "node kinds for map icons");
        Wire.Proto trace = Wire.Proto.parse(Wire.Proto.parse(RadioPackets.mtPacket("12345678", 0, RadioPackets.TRACEROUTE,
                new byte[0], 7, false, false)).bytes(1));
        Wire.Proto data = trace.sub(4);
        check(data.number(1) == 70 && data.number(3) == 1 && data.bytes(2).length == 0, "traceroute request asks for a response");
    }
    private static void reliableMessaging() throws Exception {
        Reliable direct = Reliable.text("entrega confirmada");
        Reliable decoded = Reliable.parse(direct.encode());
        check(decoded.key().equals(direct.key()) && "entrega confirmada".equals(decoded.displayText()), "private app envelope");
        check(Reliable.parse(Reliable.receipt(decoded.id).encode()).key().equals(direct.key()), "stable receipt identifier");
        String secret = "2a-MRN+Dyw11-Zgjp4qO";
        Reliable group = Reliable.group("Grupo A", secret, "0a1b2c3d4e5f", "texto fechado");
        Reliable received = Reliable.parse(group.encode());
        check(received.groupText(secret).equals("texto fechado") && received.author(Wire.Network.MESHCORE).equals("0a1b2c3d4e5f"), "group alias and ciphertext");
        check(!Wire.str(group.encode()).contains("texto fechado"), "closed-group plaintext absent");
        reject(() -> received.groupText("segredo alternativo"), "closed-group secret");
        byte[] altered = group.encode();
        altered[altered.length - 1] ^= 1;
        reject(() -> Reliable.parse(altered).groupText(secret), "closed-group corruption");
        check(Arrays.equals(Reliable.history("grupo A", java.util.Collections.emptyList()).content, Reliable.groupCode(" Grupo a ")), "history group identifier");
        Reliable sync = Reliable.parse(Reliable.history("Grupo A", java.util.Collections.singletonList(direct.key())).encode());
        check(sync.historyKnows(direct.key()) && !sync.historyKnows(group.key()), "history deduplication");
        Reliable longest = Reliable.group("Grupo A", "", "12345678", "1234567890123456789012345678901234567890");
        byte[] coded = Wire.join(Wire.utf(RadioPackets.MC_CONTROL_PREFIX), Base64.getUrlEncoder().withoutPadding().encode(longest.encode()));
        check(RadioPackets.mcText(0, coded, 42).length <= 107, "largest reliable group message fits MeshCore");
    }

    private static byte[] amr(int frames) {
        byte[] audio = Arrays.copyOf(Voice.AMR, 6 + 13 * frames);
        for (int i = 0; i < frames; i++) {
            int at = 6 + i * 13;
            audio[at] = 4;
            Arrays.fill(audio, at + 1, at + 13, (byte) i);
        }
        return audio;
    }

    private interface Checked { void run() throws Exception; }

    private static void reject(Checked op, String label) throws Exception {
        try { op.run(); } catch (IOException expected) { return; }
        throw new AssertionError(label);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
