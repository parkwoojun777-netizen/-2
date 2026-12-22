# 공부용 미니 VPN

TUN 장치, UDP, 최신 암호화로 VPN의 원리를 보여 주는 Python 구현입니다. (리눅스 전용, IPv4)

> 보안 감사를 받지 않은 학습용 코드입니다. 실제 용도에는 [WireGuard](https://www.wireguard.com/)를 쓰세요.

```
앱 → 커널 → [TUN] → vpn.py → 암호화 → UDP/인터넷 → vpn.py → 복호화 → [TUN] → 커널 → 목적지
```

## 컴퓨터 한 대로 체험하기

```bash
sudo apt install iproute2 iptables iputils-ping python3-cryptography
sudo ./demo.sh
```

네트워크 네임스페이스로 가상 컴퓨터 4대를 만들어 ping, 다운로드, NAT, 유출 여부, 종료 후 복구를 확인합니다.
호스트의 네트워크 설정은 바꾸지 않습니다.

## 실제 서버에서 써 보기

```bash
python3 vpn.py genkey vpn.key       # 한 번만. 클라이언트에는 scp 등 안전한 방법으로 복사

sudo python3 vpn.py server --key vpn.key --nat                      # 서버 (UDP 5555를 열어 둘 것)
sudo python3 vpn.py client <서버주소> --key vpn.key                 # 10.8.0.x끼리만 통신
sudo python3 vpn.py client <서버주소> --key vpn.key --full-tunnel   # 모든 IPv4를 VPN으로
```

Ctrl+C로 종료하면 바꾼 경로와 방화벽 규칙을 되돌립니다. `kill -9`로 끄면 되돌리지 못합니다.
SSH로 접속한 컴퓨터에서 `--full-tunnel`을 켜면 SSH가 끊길 수 있으니 주의하세요.

## 코드 읽는 순서 (`vpn.py`)

| 부분 | 배우는 것 |
|---|---|
| `open_tun` | 커널의 IP 패킷을 프로그램이 읽고 쓰는 방법 |
| `Session` | ChaCha20-Poly1305, nonce, 재전송 공격 방지 |
| `make_hello` ~ `parse_reply` | X25519 키 교환, 공유 키 인증, 순방향 비밀성 |
| `Server` | 여러 클라이언트 구분, IP 할당, 위장 패킷 차단 |
| `route_everything`, `enable_nat` | 라우팅과 NAT |

테스트: `python3 -m unittest` (root 불필요)

## 한계

- 모든 클라이언트가 키 하나를 공유합니다. 한 명만 차단할 수 없고, 키가 유출되면 전체를 바꿔야 합니다.
- 양쪽 시계가 60초 이내로 맞아야 합니다.
- IPv6는 지원하지 않습니다. `--full-tunnel`에서는 유출을 막기 위해 IPv6 인터넷 접속을 차단합니다.
- DNS 설정은 바꾸지 않습니다. 공유기 같은 내부망 DNS를 쓰면 DNS 질의는 VPN 밖으로 나갑니다.
- 프로그램이 종료되면 트래픽은 다시 일반 회선으로 나갑니다(킬 스위치 없음).
- 10분마다 키를 교체할 때 패킷이 한두 개 손실될 수 있습니다.
