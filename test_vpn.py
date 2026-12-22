"""프로토콜 단위 테스트 (root 불필요): python3 -m unittest"""
import ipaddress
import struct
import unittest
from unittest import mock

import vpn

PSK = b"k" * 32
ADDR = ("192.0.2.1", 1234)


def ip_packet(src, dst="10.8.0.1"):
    return (b"\x45" + bytes(11) + ipaddress.IPv4Address(src).packed
            + ipaddress.IPv4Address(dst).packed + b"payload")


class VpnTest(unittest.TestCase):
    def setUp(self):
        self.server = vpn.Server(PSK, ipaddress.IPv4Interface("10.8.0.1/29"))

    def connect(self, cid=b"client01"):
        private, hello = vpn.make_hello(PSK, cid)
        reply = self.server.on_hello(hello, ADDR)
        session, iface = vpn.parse_reply(PSK, private, hello, reply)
        return session, iface, hello

    def test_round_trip_both_ways(self):
        client, iface, _ = self.connect()
        packet = ip_packet(iface.ip)
        sealed = client.seal(packet)
        self.assertNotIn(b"payload", sealed)
        peer, plaintext = self.server.on_data(sealed, ADDR)
        self.assertEqual(plaintext, packet)
        back = ip_packet("10.8.0.1", iface.ip)
        self.assertIs(self.server.route(back), peer)
        self.assertEqual(client.open(peer.session.seal(back)), back)

    def test_wrong_psk_rejected(self):
        _, hello = vpn.make_hello(b"x" * 32, b"client01")
        self.assertIsNone(self.server.on_hello(hello, ADDR))
        private, hello = vpn.make_hello(PSK, b"client01")
        reply = self.server.on_hello(hello, ADDR)
        self.assertIsNone(vpn.parse_reply(b"x" * 32, private, hello, reply))

    def test_replayed_or_stale_hello_rejected(self):
        _, _, hello = self.connect()
        self.assertIsNone(self.server.on_hello(hello, ADDR))
        with mock.patch("vpn.time.time_ns", return_value=1), mock.patch("vpn.log"):
            _, old = vpn.make_hello(PSK, b"client02")
        with mock.patch("vpn.log"):
            self.assertIsNone(self.server.on_hello(old, ADDR))

    def test_tampering_rejected_everywhere(self):
        client, _, _ = self.connect()
        sealed = client.seal(b"")
        for i in range(len(sealed)):
            bad = bytearray(sealed)
            bad[i] ^= 1
            self.assertIsNone(self.server.on_data(bytes(bad), ADDR))
        self.assertIsNotNone(self.server.on_data(sealed, ADDR))

    def test_replay_and_reordering(self):
        client, _, _ = self.connect()
        packets = [client.seal(b"") for _ in range(vpn.Session.WINDOW + 5)]
        for i in (2, 0, 1):
            self.assertIsNotNone(self.server.on_data(packets[i], ADDR))
        for i in (2, 0, 1):
            self.assertIsNone(self.server.on_data(packets[i], ADDR))
        self.assertIsNotNone(self.server.on_data(packets[-1], ADDR))
        self.assertIsNone(self.server.on_data(packets[3], ADDR))     # 창 밖
        self.assertIsNotNone(self.server.on_data(packets[-2], ADDR))

    def test_spoofed_inner_source_dropped(self):
        client, _, _ = self.connect()
        self.assertIsNone(self.server.on_data(client.seal(ip_packet("10.8.0.6")), ADDR))

    def test_rekey_keeps_ip_and_old_session_until_confirmed(self):
        old, iface, _ = self.connect()
        self.server.on_data(old.seal(b""), ADDR)
        new, iface2, _ = self.connect()
        self.assertEqual(iface, iface2)
        self.assertIsNotNone(self.server.on_data(old.seal(b""), ADDR))
        self.assertIsNotNone(self.server.on_data(new.seal(b""), ADDR))
        self.assertIsNone(self.server.on_data(old.seal(b""), ADDR))
        self.assertEqual(len(self.server.by_sid), 1)

    def test_pool_exhaustion_and_expiry(self):
        ips = {self.connect(struct.pack("!Q", i))[1].ip for i in range(5)}
        self.assertEqual(len(ips), 5)
        _, hello = vpn.make_hello(PSK, b"onemore!")
        with mock.patch("vpn.log"), mock.patch("vpn.PEER_TIMEOUT", -1):
            self.assertIsNone(self.server.on_hello(hello, ADDR))
            self.server.expire()
        self.assertFalse(self.server.by_id or self.server.by_ip or self.server.by_sid)
        self.connect()

    def test_garbage_ignored(self):
        for n in range(120):
            for kind in (1, 3):
                self.assertIsNone(self.server.on_hello(bytes([kind]) * n, ADDR))
                self.assertIsNone(self.server.on_data(bytes([kind]) * n, ADDR))


if __name__ == "__main__":
    unittest.main()
