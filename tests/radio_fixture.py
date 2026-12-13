#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""TCP companion fixtures for a local Android emulator. No RF hardware is required."""

import argparse
import base64
import hashlib
import socketserver
import struct
import threading
import time

MT_SELF = 0x12345678
MT_PEER = 0xabcdef01
MC_SELF = bytes.fromhex("010203040506")
MC_PEER = bytes.fromhex("a1a2a3a4a5a6")


def varint(value):
    answer = bytearray()
    while value > 127:
        answer.append((value & 127) | 128)
        value >>= 7
    return bytes(answer) + bytes([value])


def field(number, value):
    return varint(number << 3) + varint(value)


def fixed(number, value):
    return varint(number << 3 | 5) + struct.pack("<I", value & 0xffffffff)


def blob(number, value):
    return varint(number << 3 | 2) + varint(len(value)) + value


def unpack(data):
    def integer(index):
        result = 0
        for n, byte in enumerate(data[index:]):
            result |= (byte & 127) << (n * 7)
            if byte < 128:
                return result, index + n + 1
        raise ValueError("Truncated protobuf integer")

    values = {}
    index = 0
    while index < len(data):
        tag, index = integer(index)
        kind = tag & 7
        if kind == 0:
            value, index = integer(index)
        elif kind == 5:
            value = struct.unpack_from("<I", data, index)[0]
            index += 4
        elif kind == 2:
            length, index = integer(index)
            value = data[index:index + length]
            index += length
        else:
            raise ValueError(f"Unexpected wire type {kind}")
        values[tag >> 3] = value
    return values


def mt_payload(port, data, is_direct, packet_id):
    decoded = field(1, port) + blob(2, data)
    flags = field(17, 1) if is_direct else b""
    to_node = MT_SELF if is_direct else 0xffffffff
    return blob(2, fixed(1, MT_PEER) + fixed(2, to_node) + blob(4, decoded) + fixed(6, packet_id) + flags)


def unity_receipt(payload):
    return b"MU\x01\x02" + payload[4:12]


def voice_received(frame):
    assert len(frame) >= 17 and frame[0] == 3
    assert frame[12:16] == hashlib.sha256(frame[:12]).digest()[:4]
    return f"id={frame[2:6].hex()} index={frame[9]} total={frame[10]} bytes={len(frame)}"


class Firmware(socketserver.StreamRequestHandler):
    network = ""

    def exact(self, count):
        data = self.rfile.read(count)
        if len(data) != count:
            raise EOFError()
        return data

    def handle(self):
        print(f"{self.network} connected", flush=True)
        try:
            self.serve()
        except (EOFError, BrokenPipeError, ConnectionResetError):
            print(f"{self.network} closed", flush=True)


class Meshtastic(Firmware):
    network = "Meshtastic"

    def send(self, data):
        self.wfile.write(b"\x94\xc3" + struct.pack(">H", len(data)) + data)

    def serve(self):
        while True:
            assert self.exact(2) == b"\x94\xc3"
            frame = unpack(self.exact(struct.unpack(">H", self.exact(2))[0]))
            if 3 in frame:
                self.send(blob(3, field(1, MT_SELF)))
                now = int(time.time())
                location = fixed(1, -235501000) + fixed(2, -466333000) + fixed(4, now)
                self.send(blob(4, field(1, MT_PEER) + blob(2, blob(2, b"Remote MT")) + blob(3, location) + fixed(5, now)))
                self.send(blob(10, blob(2, blob(3, b"MT fixture")) + field(3, 1)))
                self.send(blob(5, blob(6, field(1, 1) + field(2, 4))))
                self.send(field(7, frame[3]))
                print("Meshtastic configured", flush=True)
                continue
            packet = unpack(frame[1])
            decoded = unpack(packet[4])
            port, payload, message_id = decoded[1], decoded[2], packet[6]
            direct = packet[2] != 0xffffffff
            self.send(blob(11, field(2, 12) + field(3, 16) + field(4, message_id)))
            if port == 1:
                print(f"Meshtastic native text {payload!r}", flush=True)
                self.send(mt_payload(1, b"MT reply: " + payload, direct, message_id))
            elif port == 256 and payload.startswith(b"MU\x01"):
                print("Meshtastic app receipt requested", flush=True)
                if payload[3] in (1, 3):
                    self.send(mt_payload(256, unity_receipt(payload), True, message_id))
            elif port == 256 and payload[0] == 3:
                print("Meshtastic voice " + voice_received(payload), flush=True)
                self.send(mt_payload(256, payload, direct, message_id))
            if packet.get(10):
                self.send(blob(2, fixed(1, MT_PEER) + fixed(2, MT_SELF)
                               + blob(4, field(1, 5) + blob(2, b"") + fixed(6, message_id))))


class MeshCore(Firmware):
    network = "MeshCore"

    def send(self, data):
        self.wfile.write(b">" + struct.pack("<H", len(data)) + data)

    def serve(self):
        waiting = []
        while True:
            assert self.exact(1) == b"<"
            frame = self.exact(struct.unpack("<H", self.exact(2))[0])
            command = frame[0]
            if command == 22:
                self.send(bytes([13, 14, 16, 1]) + bytes(56) + b"fixture 14".ljust(20, b"\0"))
            elif command == 1:
                self.send(bytes([5, 1, 14, 22]) + MC_SELF + bytes(26) + bytes(12)
                          + struct.pack("<II", 915000, 125000) + bytes([7, 5]) + b"MC Fixture")
                print("MeshCore configured", flush=True)
            elif command == 6:
                self.send(bytes([0]))
            elif command == 4:
                self.send(bytes([2]) + struct.pack("<I", 1))
                contact = bytes([3]) + MC_PEER + bytes(26) + bytes([1, 0, 0xff]) + bytes(64)
                self.send(contact + b"Remote MC".ljust(32, b"\0")
                          + struct.pack("<IiiI", int(time.time()), -23551000, -46635000, int(time.time())))
                self.send(bytes([4]) + struct.pack("<I", int(time.time())))
            elif command == 31:
                self.send(bytes([18, frame[1]]) + b"MC fixture".ljust(32, b"\0") + bytes(16))
            elif command == 10:
                self.send(waiting.pop(0) if waiting else bytes([10]))
            elif command == 62:
                assert frame[2] == 255 and frame[5:7] == b"MU"
                print("MeshCore group voice " + voice_received(frame[13:]), flush=True)
                payload = frame[5:7] + MC_PEER + frame[13:]
                waiting.append(bytes([27, 0, 0, 0, frame[1], 0]) + frame[3:5] + bytes([len(payload)]) + payload)
                self.send(bytes([0]))
                self.send(bytes([0x83]))
            elif command in (2, 3):
                direct = command == 2
                timestamp = frame[3:7]
                body = frame[13:] if direct else frame[7:]
                if direct:
                    token = int.from_bytes(timestamp, "little")
                    self.send(bytes([6, 0]) + struct.pack("<II", token, 4000))
                    self.send(bytes([0x82]) + struct.pack("<II", token, 300))
                else:
                    self.send(bytes([0]))
                if body.startswith(b"~MU3:"):
                    encoded = body[5:]
                    clip = base64.urlsafe_b64decode(encoded + b"=" * (-len(encoded) % 4))
                    print("MeshCore direct voice " + voice_received(clip), flush=True)
                    out = body
                elif body.startswith(b"~MU1:"):
                    encoded = body[5:]
                    packet = base64.urlsafe_b64decode(encoded + b"=" * (-len(encoded) % 4))
                    if packet[3] not in (1, 3):
                        continue
                    print("MeshCore app receipt requested", flush=True)
                    out = b"~MU1:" + base64.urlsafe_b64encode(unity_receipt(packet)).rstrip(b"=")
                    direct = True
                else:
                    print(f"MeshCore native text {body!r}", flush=True)
                    out = b"MC reply: " + body
                if direct:
                    waiting.append(bytes([16, 0, 0, 0]) + MC_PEER + bytes([1, 0]) + timestamp + out)
                else:
                    waiting.append(bytes([17, 0, 0, 0, frame[2], 1, 0]) + timestamp + b"Remote MC: " + out)
                self.send(bytes([0x83]))
            else:
                self.send(bytes([1, 1]))


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--meshtastic-port", type=int, default=14403)
    parser.add_argument("--meshcore-port", type=int, default=15000)
    args = parser.parse_args()
    with Server(("127.0.0.1", args.meshtastic_port), Meshtastic) as mt, Server(
        ("127.0.0.1", args.meshcore_port), MeshCore
    ) as mc:
        threading.Thread(target=mt.serve_forever, daemon=True).start()
        print(f"TCP fixtures listening on loopback: {args.meshtastic_port}, {args.meshcore_port}", flush=True)
        mc.serve_forever()


if __name__ == "__main__":
    main()
