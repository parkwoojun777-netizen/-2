# 내 PC를 서버로 쓰기

NVIDIA GPU가 있는 PC에서 See-through를 실행하고 휴대폰 앱이 거기에 연결합니다.
원본 프로그램을 그대로 실행해 주는 작은 서버라서, 원본이 먼저 설치되어 있어야 합니다.

## 처음 한 번

1. 원본의 [설치 안내](https://github.com/shitagaki-lab/see-through#environment-setup)대로 See-through를 설치합니다.
2. 같은 Python 환경에 Gradio를 설치합니다.

   ```bash
   conda activate see_through
   pip install gradio
   ```

3. GPU 메모리가 8GB 정도라면 하나 더 설치합니다. 없어도 되지만 더 느린 방식으로 실행됩니다.

   ```bash
   pip install -r requirements-inference-bnb.txt
   ```

4. 이 폴더의 `seethrough_server.py`를 See-through 폴더에 복사합니다.

## 쓸 때마다

See-through 폴더에서 실행합니다.

```bash
conda activate see_through
python seethrough_server.py
```

처음에는 AI 모델 약 13GB(`--mode nf4`는 약 5GB)를 내려받느라 오래 걸립니다. 준비가 끝나면 주소가 나옵니다.

```
준비됐어요. 앱의 설정에서 ‘내 PC’를 고르고 이 주소를 입력하세요.
  같은 Wi-Fi에서: http://192.168.0.5:7860
```

앱의 **설정 → 내 PC**에 주소를 입력하고 **연결 확인**을 누르세요.

## 옵션

| 옵션 | 하는 일 |
|---|---|
| `--mode normal` | GPU 메모리 12~16GB. 가장 빠름 |
| `--mode offload` | 약 10GB |
| `--mode nf4` | 약 8GB. `bitsandbytes` 필요 |
| `--mode blockswap` | 약 8GB. `bitsandbytes` 없이 실행 |
| `--share` | 집 밖에서도 쓸 수 있는 임시 인터넷 주소를 만듭니다. 주소를 아는 사람은 누구나 쓸 수 있으니 조심하세요. |
| `--port 7900` | 포트 번호를 정합니다. |

`--mode`를 쓰지 않으면 GPU 메모리에 맞춰 고릅니다.

## 연결이 안 될 때

- 휴대폰과 PC가 같은 Wi-Fi에 있어야 합니다. ‘게스트’ Wi-Fi는 기기끼리 연결을 막는 경우가 많습니다.
- Windows 방화벽 창이 뜨면 Python을 **개인 네트워크**에서 허용하세요. 이미 닫았다면
  ‘방화벽에서 앱 허용’에서 Python을 찾아 켭니다.
- 휴대폰 브라우저로 같은 주소를 열어 보세요. 페이지가 보이면 앱에서도 연결됩니다.
- ‘GPU 메모리가 부족해요’가 나오면 앱의 **세부 설정**에서 해상도를 1024로 낮추거나 `--mode nf4`로 실행하세요.

이 서버는 비밀번호가 없습니다. 같은 Wi-Fi에 있는 사람은 누구나 쓸 수 있습니다.
