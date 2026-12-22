#!/usr/bin/env bash
# 서버 없이 컴퓨터 한 대에서 VPN 전체를 시험한다 (root 필요).
# 네트워크 네임스페이스로 가상 컴퓨터 4대를 만든다. 호스트의 네트워크 설정은 바꾸지 않는다.
#
#   mv-c1, mv-c2 (클라이언트) --- mv-srv (VPN 서버) --- mv-web (인터넷 역할)
set -euo pipefail
cd "$(dirname "$0")"
PY=${PYTHON:-python3}
TMP=$(mktemp -d)
PIDS=()

cleanup() {
  status=$?
  if [ $status -ne 0 ]; then echo "== 실패, 로그:"; tail -n 20 "$TMP"/*.log || true; fi
  kill "${PIDS[@]}" 2>/dev/null || true
  wait 2>/dev/null || true
  for ns in mv-c1 mv-c2 mv-srv mv-web; do ip netns del $ns 2>/dev/null || true; done
  rm -rf "$TMP"
  exit $status
}
trap cleanup EXIT

in_ns() { local ns=$1; shift; ip netns exec "$ns" "$@"; }
start() { local ns=$1 name=$2; shift 2; ip netns exec "$ns" "$@" >"$TMP/$name.log" 2>&1 & PIDS+=($!); LAST=$!; }
wait_for() { for _ in $(seq 100); do grep -q "$1" "$2" 2>/dev/null && return; sleep 0.1; done; echo "시간 초과: $1"; return 1; }
link() { # 네임스페이스 이름 서버쪽IP 상대IP
  ip link add "$2" netns mv-srv type veth peer name eth0 netns "$1"
  in_ns mv-srv ip addr add "$3/24" dev "$2"; in_ns mv-srv ip link set "$2" up
  in_ns "$1" ip addr add "$4/24" dev eth0; in_ns "$1" ip link set eth0 up
}

for ns in mv-c1 mv-c2 mv-srv mv-web; do ip netns add $ns; in_ns $ns ip link set lo up; done
link mv-c1 v1 192.168.1.1 192.168.1.2
link mv-c2 v2 192.168.2.1 192.168.2.2
link mv-web v3 203.0.113.1 203.0.113.2
in_ns mv-c1 ip route add default via 192.168.1.1

"$PY" vpn.py genkey "$TMP/key"
start mv-srv server "$PY" vpn.py server --key "$TMP/key" --nat
SERVER=$LAST
wait_for "서버 시작" "$TMP/server.log"
start mv-c1 c1 "$PY" vpn.py client 192.168.1.1 --key "$TMP/key" --full-tunnel
C1=$LAST
wait_for "연결됨" "$TMP/c1.log"
start mv-c2 c2 "$PY" vpn.py client 192.168.2.1 --key "$TMP/key"
wait_for "연결됨" "$TMP/c2.log"
sleep 0.5

echo "== 1. 클라이언트 -> 서버 ping"
in_ns mv-c1 ping -c 3 -i 0.2 -W 2 10.8.0.1 | tail -2
echo "== 2. 클라이언트1 -> 클라이언트2 ping"
in_ns mv-c1 ping -c 3 -i 0.2 -W 2 10.8.0.3 | tail -2

echo "== 3. '인터넷'으로 5MB 다운로드 (full-tunnel + NAT)"
mkdir "$TMP/www"; head -c 5000000 /dev/urandom >"$TMP/www/file"
start mv-web web "$PY" -u -m http.server 80 --directory "$TMP/www"
wait_for "Serving" "$TMP/web.log"
# 클라이언트1의 실제 회선을 엿본다. UDP 5555 말고 다른 IPv4가 보이면 유출이다.
start mv-c1 leak "$PY" -c '
import socket, struct, signal, sys
s = socket.socket(socket.AF_PACKET, socket.SOCK_DGRAM, socket.htons(3)); s.bind(("eth0", 0))
vpn = leak = plain = 0
def done(*_): print(f"VPN={vpn} LEAK={leak} PLAINTEXT={plain}", flush=True); sys.exit()
signal.signal(signal.SIGTERM, done); print("ready", flush=True)
while True:
    p, a = s.recvfrom(65535)
    if a[1] != 0x0800: continue
    plain += b"GET /file" in p
    h = (p[0] & 15) * 4
    if p[9] == 17 and 5555 in struct.unpack("!HH", p[h:h+4]): vpn += 1
    else: leak += 1
'
LEAK=$LAST
wait_for ready "$TMP/leak.log"
in_ns mv-c1 env -u http_proxy "$PY" -c '
import sys, urllib.request, time
t = time.time(); d = urllib.request.build_opener(urllib.request.ProxyHandler({})).open("http://203.0.113.2/file", timeout=20).read()
open(sys.argv[1], "wb").write(d); print(f"{len(d)*8/1e6/(time.time()-t):.0f} Mbit/s")' "$TMP/got"
cmp "$TMP/www/file" "$TMP/got" && echo "내용 일치"
grep -q '^203.0.113.1 .*GET /file' "$TMP/web.log" && echo "웹 서버가 본 접속 IP: 203.0.113.1 (VPN 서버)"

echo "== 4. 실제 회선에는 암호화된 VPN 패킷만 보이는가"
kill $LEAK; wait $LEAK || true
tail -1 "$TMP/leak.log"
grep -q 'LEAK=0 PLAINTEXT=0' "$TMP/leak.log"

echo "== 5. 종료하면 네트워크 설정이 원래대로 돌아오는가"
kill $C1 $SERVER; wait $C1 $SERVER || true
[ "$(in_ns mv-c1 ip route | wc -l)" = 2 ]
if in_ns mv-c1 ip route | grep -E 'mvpn0|/1 |^192\.168\.1\.1 '; then echo "경로가 남아 있음"; exit 1; fi
if in_ns mv-c1 ip -6 route | grep unreachable; then echo "IPv6 차단이 남아 있음"; exit 1; fi
if in_ns mv-srv iptables-save | grep -E 'mvpn0|MASQUERADE'; then echo "방화벽 규칙이 남아 있음"; exit 1; fi
echo "복구됨"
echo "== 모두 통과"
