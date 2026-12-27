# See-through 안드로이드 앱

애니메이션 캐릭터 그림 한 장을 머리카락, 얼굴, 옷 같은 부위별 레이어로 나눠 PSD로 저장하는 앱입니다.
오픈소스 연구 프로젝트 [See-through](https://github.com/shitagaki-lab/see-through)(SIGGRAPH 2026)를
휴대폰에서 쓰기 위한 **비공식** 앱입니다.

## 설치하기

휴대폰에서 [see-through-1.0.0.apk](apk/see-through-1.0.0.apk?raw=true)를 받아 엽니다. Android 8.0 이상이 필요합니다.
Play 스토어를 거치지 않은 앱이라 처음에 ‘출처를 알 수 없는 앱’ 설치를 허용할지 묻습니다.

## AI는 휴대폰이 아니라 서버에서 돌아갑니다

See-through의 AI 모델은 GPU 메모리를 8~16GB 쓰기 때문에 휴대폰에서는 실행할 수 없습니다.
그래서 앱이 그림을 서버로 보내고 결과를 받아 옵니다. 서버는 앱에서 고릅니다.

| 서버 | 준비할 것 | 알아 둘 점 |
|---|---|---|
| 공식 데모 | 없음. Hugging Face 토큰을 넣으면 내 계정의 무료 사용량으로 실행 | 그림이 Hugging Face로 전송됩니다. 원본 프로젝트 설명으로는 가입한 계정에서 하루 1~2장 정도 쓸 수 있습니다. |
| 내 PC | NVIDIA GPU가 있는 PC | 그림이 내 PC로만 갑니다. 횟수 제한이 없습니다. [설치 방법](server/README.md) |

레이어 보기, 좌우 나누기, 내보내기는 휴대폰에서 처리하므로 인터넷이 없어도 됩니다.

## 쓰는 방법

1. **그림 고르기**를 누르거나, 갤러리에서 그림을 이 앱으로 공유합니다. 캐릭터 한 명이 또렷한 그림이 좋습니다.
2. 서버를 고르고 **나누기 시작**을 누릅니다. 다른 앱을 써도 계속 진행되고, 끝나면 알림이 옵니다.
3. 레이어를 눌러 확인합니다. 눈 모양을 누르면 숨겨지고, **좌우로 나누기**로 팔이나 신발을 한 짝씩 떼어 낼 수 있습니다.
4. **내보내기**로 PSD, 깊이 PSD, 레이어별 PNG(ZIP), 합친 PNG를 저장합니다.

공식 데모에 바로 연결되지 않으면 **웹 데모 열기**를 누르세요. 데모 페이지가 앱 안에서 열리고,
거기서 내려받은 PSD가 앱에 바로 들어옵니다. 다른 곳에서 만든 See-through PSD도 **PSD 열기**로 볼 수 있습니다.

## 직접 빌드하기

JDK 17 이상과 Android SDK 36이 필요합니다.

```bash
./gradlew :app:assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest     # 테스트. 화면 캡처는 app/build/screens에 저장됩니다
```

배포용 APK(`:app:assembleRelease`)는 저장소 맨 위에 `keystore.properties`가 있어야 서명됩니다.
이미 설치된 앱 위에 업데이트하려면 처음과 같은 키로 서명해야 합니다.

```properties
storeFile=/경로/키.jks
storePassword=…
keyAlias=…
keyPassword=…
```

## 출처와 라이선스

- See-through: Jian Lin, Chengze Li 외, *Single-image Layer Decomposition for Anime Characters*, ACM SIGGRAPH 2026.
  [Apache License 2.0](third_party/see-through/LICENSE). 이 앱은 원작자와 관계가 없습니다.
- `app/src/main/java/app/seethrough/mobile/layers/LeftRightSplit.kt`는 원본의 `part_lr_split`을 Kotlin으로 옮기고 고친 것입니다.
- AndroidX, Kotlin, OkHttp: Apache License 2.0.
