#!/usr/bin/env python3
"""공부용 미니 VPN (리눅스 전용, IPv4).

    앱 -> 커널 -> [TUN] -> vpn.py -> 암호화 -> UDP -> 상대 vpn.py -> 복호화 -> [TUN] -> 커널

패킷 형식 (모두 UDP 페이로드, 빅엔디안)
    HELLO  클라->서버 | 1 | client_id 8 | 시각(ns) 8 | 임시 공개키 32 | HMAC 32 |
    REPLY  서버->클라 | 2 | session_id 4 | 임시 공개키 32 | 할당 IP 4 | prefix 1 | HMAC 32 |
    DATA   양방향     | 3 | session_id 4 | 카운터 8 | 암호문 + 인증 태그 16 |
DATA의 평문은 IP 패킷 하나이며, 비어 있으면 keepalive다.

주의: 보안 감사를 받지 않은 학습용 코드다. 실제 용도에는 WireGuard를 쓰자.
"""
import argparse
import base64
import fcntl
import hashlib
import hmac
import ipaddress
import os
import secrets
import select
import signal
import socket
import struct
import subprocess
import sys
import time

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey, X25519PublicKey
from cryptography.hazmat.primitives.ciphers.aead import ChaCha20Poly1305
from cryptography.hazmat.primitives.hashes import SHA256
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

HELLO, REPLY, DATA = 1, 2, 3
HELLO_FMT = struct.Struct("!B8sQ32s")
REPLY_FMT = struct.Struct("!BI32s4sB")
DATA_FMT = struct.Struct("!BIQ")
MAC_LEN = 32

MTU = 1400              # 1500 - IP 20 - UDP 8 - DATA 헤더 13 - 태그 16 = 1443 이하면 된다
BUF = 65535
MAX_CLOCK_SKEW = 60     # HELLO 시각의 허용 오차(초)
KEEPALIVE = 10          # 클라이언트가 keepalive를 보내는 간격
DEAD_AFTER = 30         # 이만큼 응답이 없으면 다시 핸드셰이크
REKEY_AFTER = 600       # 세션 키 교체 주기
PEER_TIMEOUT = 180      # 서버가 조용한 클라이언트를 잊는 시간 (MAX_CLOCK_SKEW보다 커야 한다)
HELLO_RETRY = 2


def log(*args):
    print(time.strftime("%H:%M:%S"), *args, flush=True)


# ---------------------------------------------------------------- 암호화

def mac(psk, *parts):
    return hmac.new(psk, b"".join(parts), hashlib.sha256).digest()


def public_bytes(private):
    return private.public_key().public_bytes_raw()


class Session:
    """핸드셰이크 한 번으로 만들어진 암호화 채널. 방향마다 다른 키를 쓴다."""

    WINDOW = 1024

    def __init__(self, sid, private, peer_public, psk, transcript, is_server):
        shared = private.exchange(X25519PublicKey.from_public_bytes(peer_public))
        keys = HKDF(SHA256(), 64, salt=psk,
                    info=b"mini-vpn v1" + hashlib.sha256(transcript).digest()).derive(shared)
        c2s, s2c = ChaCha20Poly1305(keys[:32]), ChaCha20Poly1305(keys[32:])
        self.sid = sid
        self.tx, self.rx = (s2c, c2s) if is_server else (c2s, s2c)
        self.tx_counter = 0
        self.rx_highest = -1
        self.rx_seen = 0    # 비트 i = 카운터 (rx_highest - i)를 이미 받았는지

    @staticmethod
    def _nonce(counter):
        return b"\0\0\0\0" + counter.to_bytes(8, "big")

    def seal(self, plaintext):
        # 같은 키로 같은 nonce를 두 번 쓰면 암호가 깨지므로 카운터는 증가만 한다.
        header = DATA_FMT.pack(DATA, self.sid, self.tx_counter)
        box = self.tx.encrypt(self._nonce(self.tx_counter), plaintext, header)
        self.tx_counter += 1
        return header + box

    def open(self, packet):
        """평문을 돌려준다. 위조됐거나 재전송된 패킷이면 None."""
        if len(packet) < DATA_FMT.size + 16:
            return None
        header = packet[:DATA_FMT.size]
        _, sid, counter = DATA_FMT.unpack(header)
        age = self.rx_highest - counter
        if sid != self.sid or age >= self.WINDOW or (age >= 0 and self.rx_seen >> age & 1):
            return None
        try:
            plaintext = self.rx.decrypt(self._nonce(counter), packet[DATA_FMT.size:], header)
        except InvalidTag:
            return None
        # 인증에 성공한 다음에만 재전송 방지 상태를 바꾼다.
        if age < 0:
            shift = min(-age, self.WINDOW)
            self.rx_seen = (self.rx_seen << shift | 1) & ((1 << self.WINDOW) - 1)
            self.rx_highest = counter
        else:
            self.rx_seen |= 1 << age
        return plaintext


# ---------------------------------------------------------------- 핸드셰이크

def make_hello(psk, client_id):
    private = X25519PrivateKey.generate()
    body = HELLO_FMT.pack(HELLO, client_id, time.time_ns(), public_bytes(private))
    return private, body + mac(psk, body)


def parse_hello(psk, packet):
    """(client_id, 시각, 공개키) 또는 None."""
    if len(packet) != HELLO_FMT.size + MAC_LEN:
        return None
    body, tag = packet[:-MAC_LEN], packet[-MAC_LEN:]
    if not hmac.compare_digest(tag, mac(psk, body)):
        return None
    _, client_id, stamp, public = HELLO_FMT.unpack(body)
    if abs(time.time_ns() - stamp) > MAX_CLOCK_SKEW * 10**9:
        log("HELLO 거부: 양쪽 시계가 60초 넘게 다르거나 재전송된 패킷")
        return None
    return client_id, stamp, public


def make_reply(psk, hello, client_public, sid, ip, prefix):
    private = X25519PrivateKey.generate()
    body = REPLY_FMT.pack(REPLY, sid, public_bytes(private), ip.packed, prefix)
    # MAC에 hello를 포함해, 이 응답이 바로 그 요청의 답임을 보장한다.
    reply = body + mac(psk, hello, body)
    return reply, Session(sid, private, client_public, psk, hello + reply, True)


def parse_reply(psk, private, hello, packet):
    """(Session, IPv4Interface) 또는 None."""
    if len(packet) != REPLY_FMT.size + MAC_LEN:
        return None
    body, tag = packet[:-MAC_LEN], packet[-MAC_LEN:]
    if not hmac.compare_digest(tag, mac(psk, hello, body)):
        return None
    _, sid, public, ip, prefix = REPLY_FMT.unpack(body)
    session = Session(sid, private, public, psk, hello + packet, False)
    return session, ipaddress.IPv4Interface((ip, prefix))


# ---------------------------------------------------------------- 리눅스 네트워크 설정

def run(*cmd, check=True):
    result = subprocess.run(cmd, capture_output=True, text=True)
    if check and result.returncode:
        raise RuntimeError(f"{' '.join(cmd)}: {result.stderr.strip()}")
    return result.stdout


def open_tun(name):
    """TUN 장치를 만든다. read()는 커널이 내보내는 IP 패킷, write()는 커널로 들어가는 패킷."""
    TUNSETIFF, IFF_TUN, IFF_NO_PI = 0x400454CA, 0x0001, 0x1000
    fd = os.open("/dev/net/tun", os.O_RDWR | os.O_NONBLOCK)
    fcntl.ioctl(fd, TUNSETIFF, struct.pack("16sH22x", name.encode(), IFF_TUN | IFF_NO_PI))
    run("ip", "link", "set", name, "mtu", str(MTU), "up")
    return fd


def is_ipv4(packet):
    return len(packet) >= 20 and packet[0] >> 4 == 4


def tun_write(fd, packet):
    try:
        os.write(fd, packet)
    except OSError as e:
        log("TUN 쓰기 실패:", e)


def udp_send(sock, packet, addr=None):
    # UDP는 원래 손실될 수 있으므로 일시적인 오류는 패킷 손실로 취급한다.
    try:
        sock.sendto(packet, addr) if addr else sock.send(packet)
    except OSError:
        pass


def enable_nat(subnet, dev, undo):
    """클라이언트가 서버를 거쳐 인터넷으로 나가게 한다."""
    forward = "/proc/sys/net/ipv4/ip_forward"
    with open(forward) as f:
        previous = f.read().strip()
    if previous != "1":
        with open(forward, "w") as f:
            f.write("1")
        undo.append(("sh", "-c", f"echo {previous} > {forward}"))
    for table, chain, rule in [
        ("nat", "POSTROUTING", ("-s", str(subnet), "!", "-o", dev, "-j", "MASQUERADE")),
        ("filter", "FORWARD", ("-i", dev, "-j", "ACCEPT")),
        ("filter", "FORWARD", ("-o", dev, "-m", "conntrack", "--ctstate",
                               "RELATED,ESTABLISHED", "-j", "ACCEPT")),
    ]:
        run("iptables", "-w", "-t", table, "-I", chain, *rule)
        undo.append(("iptables", "-w", "-t", table, "-D", chain, *rule))


def route_everything(server_ip, dev, undo):
    """모든 트래픽을 터널로 보낸다."""
    # VPN 패킷 자체는 원래 경로로 나가야 한다. 아니면 터널 안으로 무한히 되돌아간다.
    words = run("ip", "-4", "route", "get", server_ip).split()
    path = [w for key in ("via", "dev") if key in words
            for w in (key, words[words.index(key) + 1])]
    if dev not in path:     # 재설정 때는 이미 등록되어 있다
        run("ip", "route", "replace", f"{server_ip}/32", *path)
        undo.append(("ip", "route", "del", f"{server_ip}/32", *path))
    # 기본 경로를 지우지 않고, 더 구체적인 /1 두 개로 덮는다.
    for half in ("0.0.0.0/1", "128.0.0.0/1"):
        run("ip", "route", "replace", half, "dev", dev)
    # 이 VPN은 IPv4만 지원하므로 IPv6가 터널 밖으로 새지 않게 막는다.
    for half in ("::/1", "8000::/1"):
        cmd = ("ip", "-6", "route", "add", "unreachable", half)
        if subprocess.run(cmd, capture_output=True).returncode == 0:
            undo.append(("ip", "-6", "route", "del", "unreachable", half))


# ---------------------------------------------------------------- 서버

class Peer:
    def __init__(self, client_id, ip):
        self.client_id, self.ip = client_id, ip
        self.addr = None
        self.session = None     # 사용 중인 세션
        self.pending = None     # 클라이언트가 아직 키를 증명하지 않은 새 세션
        self.last_stamp = 0
        self.last_seen = time.monotonic()


class Server:
    """클라이언트 목록과 세션 관리. 소켓이나 TUN을 직접 건드리지 않아 테스트하기 쉽다."""

    def __init__(self, psk, interface):
        self.psk, self.interface = psk, interface
        self.by_id, self.by_ip, self.by_sid = {}, {}, {}

    def on_hello(self, packet, addr):
        """보낼 REPLY 또는 None."""
        parsed = parse_hello(self.psk, packet)
        if not parsed:
            return None
        client_id, stamp, public = parsed
        peer = self.by_id.get(client_id) or self._add_peer(client_id)
        if not peer or stamp <= peer.last_stamp:    # 주소 부족 또는 재전송된 HELLO
            return None
        peer.last_stamp = stamp
        sid = secrets.randbits(32)
        while sid in self.by_sid:
            sid = secrets.randbits(32)
        reply, session = make_reply(self.psk, packet, public, sid, peer.ip,
                                    self.interface.network.prefixlen)
        if peer.pending:
            del self.by_sid[peer.pending.sid]
        peer.pending = session
        self.by_sid[sid] = (peer, session)
        return reply

    def on_data(self, packet, addr):
        """(peer, 평문) 또는 None."""
        if len(packet) < DATA_FMT.size:
            return None
        peer, session = self.by_sid.get(DATA_FMT.unpack_from(packet)[1], (None, None))
        plaintext = session.open(packet) if session else None
        if plaintext is None:
            return None
        if session is peer.pending:     # 새 키로 암호화된 패킷이 왔으니 이제 교체한다
            if peer.session:
                del self.by_sid[peer.session.sid]
            else:
                log(f"연결됨: {peer.ip} <- {addr[0]}:{addr[1]}")
            peer.session, peer.pending = session, None
        peer.addr, peer.last_seen = addr, time.monotonic()  # 주소가 바뀌어도 따라간다
        # 다른 클라이언트의 IP로 위장한 내부 패킷은 버린다.
        if plaintext and not (is_ipv4(plaintext) and plaintext[12:16] == peer.ip.packed):
            return None
        return peer, plaintext

    def route(self, packet):
        """TUN에서 나온 패킷을 받을 peer 또는 None."""
        peer = self.by_ip.get(packet[16:20]) if is_ipv4(packet) else None
        return peer if peer and peer.session else None

    def _add_peer(self, client_id):
        for ip in self.interface.network.hosts():
            if ip != self.interface.ip and ip.packed not in self.by_ip:
                peer = self.by_id[client_id] = self.by_ip[ip.packed] = Peer(client_id, ip)
                return peer
        log("남은 IP가 없음")
        return None

    def expire(self):
        now = time.monotonic()
        for peer in [p for p in self.by_id.values() if now - p.last_seen > PEER_TIMEOUT]:
            log("연결 만료:", peer.ip)
            del self.by_id[peer.client_id], self.by_ip[peer.ip.packed]
            for session in (peer.session, peer.pending):
                if session:
                    del self.by_sid[session.sid]


def run_server(args, psk, undo):
    interface = ipaddress.IPv4Interface(args.address)
    server = Server(psk, interface)
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind((args.listen, args.port))
    sock.setblocking(False)
    tun = open_tun(args.dev)
    run("ip", "addr", "add", str(interface), "dev", args.dev)
    if args.nat:
        enable_nat(interface.network, args.dev, undo)
    log(f"서버 시작: UDP {args.listen}:{args.port}, 터널 {interface}, NAT {'켬' if args.nat else '끔'}")

    while True:
        ready, _, _ = select.select([sock, tun], [], [], 1)
        if sock in ready:
            try:
                packet, addr = sock.recvfrom(BUF)
            except OSError:
                packet = b""
            if packet[:1] == bytes([HELLO]):
                reply = server.on_hello(packet, addr)
                if reply:
                    udp_send(sock, reply, addr)
            elif packet[:1] == bytes([DATA]):
                result = server.on_data(packet, addr)
                if result:
                    peer, plaintext = result
                    if plaintext:
                        tun_write(tun, plaintext)
                    else:
                        udp_send(sock, peer.session.seal(b""), addr)
        if tun in ready:
            packet = os.read(tun, BUF)
            peer = server.route(packet)
            if peer:
                udp_send(sock, peer.session.seal(packet), peer.addr)
        server.expire()


# ---------------------------------------------------------------- 클라이언트

def run_client(args, psk, undo):
    server_ip = socket.gethostbyname(args.server)
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.connect((server_ip, args.port))
    sock.setblocking(False)
    tun = open_tun(args.dev)
    client_id = secrets.token_bytes(8)
    session = private = hello = address = None
    established = last_rx = last_keepalive = last_hello = float("-inf")
    log(f"{server_ip}:{args.port} 에 연결 중...")

    while True:
        now = time.monotonic()
        if session and now - last_rx > DEAD_AFTER and private is None:
            log("서버 응답 없음, 다시 연결 중...")
        need_handshake = (session is None or now - last_rx > DEAD_AFTER
                          or now - established > REKEY_AFTER)
        if need_handshake and now - last_hello > HELLO_RETRY:
            private, hello = make_hello(psk, client_id)
            udp_send(sock, hello)
            last_hello = now
        if session and now - last_keepalive > KEEPALIVE:
            udp_send(sock, session.seal(b""))
            last_keepalive = now

        ready, _, _ = select.select([sock, tun], [], [], 1)
        if sock in ready:
            try:
                packet = sock.recv(BUF)
            except OSError:     # 서버 포트가 닫혀 있으면 ICMP 오류가 여기로 온다
                packet = b""
            if packet[:1] == bytes([REPLY]) and private:
                result = parse_reply(psk, private, hello, packet)
                if result:
                    session, new_address = result
                    private = None
                    established = last_rx = time.monotonic()
                    last_keepalive = float("-inf")  # 즉시 keepalive를 보내 새 키를 증명한다
                    if new_address != address:
                        address = new_address
                        run("ip", "addr", "flush", "dev", args.dev)
                        run("ip", "addr", "add", str(address), "dev", args.dev)
                        if args.full_tunnel:
                            route_everything(server_ip, args.dev, undo)
                    log(f"연결됨: 내 터널 IP {address}")
            elif packet[:1] == bytes([DATA]) and session:
                plaintext = session.open(packet)
                if plaintext is not None:
                    last_rx = time.monotonic()
                    if is_ipv4(plaintext):
                        tun_write(tun, plaintext)
        if tun in ready:
            packet = os.read(tun, BUF)
            if session and is_ipv4(packet):
                udp_send(sock, session.seal(packet))


# ---------------------------------------------------------------- 명령줄

def generate_key(path):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "wb") as f:
        f.write(base64.b64encode(secrets.token_bytes(32)) + b"\n")


def load_key(path):
    with open(path, "rb") as f:
        key = base64.b64decode(f.read().strip(), validate=True)
    if len(key) != 32:
        raise ValueError("키는 32바이트여야 합니다")
    return key


def main():
    parser = argparse.ArgumentParser(description="공부용 미니 VPN")
    sub = parser.add_subparsers(dest="command", required=True)
    p = sub.add_parser("genkey", help="공유 키 파일 생성")
    p.add_argument("path")
    common = argparse.ArgumentParser(add_help=False)
    common.add_argument("--key", required=True, help="공유 키 파일")
    common.add_argument("--port", type=int, default=5555)
    common.add_argument("--dev", default="mvpn0", help="TUN 장치 이름")
    p = sub.add_parser("server", parents=[common])
    p.add_argument("--listen", default="0.0.0.0")
    p.add_argument("--address", default="10.8.0.1/24", help="서버의 터널 IP/대역")
    p.add_argument("--nat", action="store_true", help="클라이언트의 인터넷 접속을 중계")
    p = sub.add_parser("client", parents=[common])
    p.add_argument("server", help="서버 IP 또는 도메인")
    p.add_argument("--full-tunnel", action="store_true", help="모든 트래픽을 VPN으로 전송")
    args = parser.parse_args()

    if args.command == "genkey":
        try:
            generate_key(args.path)
        except OSError as e:
            sys.exit(f"오류: {e}")
        return
    if os.geteuid() != 0:
        sys.exit("TUN 장치를 만들려면 root 권한이 필요합니다 (sudo)")

    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))
    undo = []   # 종료할 때 역순으로 실행할 복구 명령
    try:
        psk = load_key(args.key)
        (run_server if args.command == "server" else run_client)(args, psk, undo)
    except KeyboardInterrupt:
        pass
    except (OSError, RuntimeError, ValueError) as e:
        sys.exit(f"오류: {e}")
    finally:
        for cmd in reversed(undo):
            run(*cmd, check=False)
        log("종료")


if __name__ == "__main__":
    main()
