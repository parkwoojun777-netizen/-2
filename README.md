<img src="logo.png" width="96" alt="유니런 로고" />

# 유니런 (UniRun)

PC(Windows)용 유니티 게임을 안드로이드 폰에서 실행하는 앱입니다.
[Winlator](https://github.com/brunodev85/winlator) 11.3을 기반으로, 유니티 게임을 자동으로 찾아 설정하고 실행하는 기능을 더했습니다.

## 사용 방법

1. APK를 설치하고 실행한 뒤 저장소 권한을 허용합니다. 처음 한 번 시스템 파일이 설치됩니다.
2. PC용 게임 **폴더 전체**를 폰의 `Download` 폴더에 복사합니다. `게임.exe`와 `게임_Data` 폴더가 함께 있어야 하고, 압축 파일은 먼저 풀어야 합니다.
3. **유니티 게임** 화면에서 게임의 실행 버튼을 누릅니다. 목록에 없으면 **다시 찾기**를 누릅니다.

게임 중 뒤로 가기를 누르거나 네 손가락으로 탭하면 메뉴(키보드, 조작 버튼, 종료)가 열립니다.

## 잘 안 될 때

게임 옆 메뉴 버튼에서 게임별 설정을 바꿀 수 있습니다.

| 증상 | 해 볼 것 |
| --- | --- |
| 느림 | 호환성을 `중간`이나 `성능 우선`으로 변경, 해상도 낮추기, 실행 인자의 `-force-gfx-direct` 삭제 |
| 튕김, 멈춤 | 호환성을 `안정성 우선`으로 변경, 실행 인자에 `-force-gfx-direct` 유지 |
| 조작이 안 됨 | 조작 버튼을 `FPS`(키보드+마우스), `Virtual Gamepad`, 터치 마우스 중에서 변경 |

그 밖의 모든 옵션은 **바로가기** 화면의 게임 설정과 **컨테이너** 화면에 있습니다.

## 한계

- 64비트 ARM(arm64-v8a), 안드로이드 8.0 이상 기기가 필요합니다.
- PC용 코드를 변환해 실행하므로 모든 게임이 되지는 않으며, 고사양 게임은 느릴 수 있습니다.
- 안티치트가 있는 온라인 게임은 대부분 실행되지 않습니다.
- 실행 환경 파일에 경로가 고정되어 있어 패키지 이름이 `com.winlator`입니다. 그래서 원본 Winlator와 함께 설치할 수 없습니다.

## 빌드

JDK 17 이상과 Android SDK(플랫폼 35, NDK 24.0.8215888, CMake 3.22.1)가 필요합니다.

```
./gradlew testDebugUnitTest
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

## 라이선스

LGPL-2.1 ([LICENSE](LICENSE)). 원본은 [winlator-app](https://github.com/brunodev85/winlator-app) 커밋 `94a5a4e`이며, 2026년 12월 25일에 다음을 변경했습니다.

- 추가: `com.winlator.unity` 패키지, `UnityGamesFragment`, `UnityGameSettingsDialog`, 관련 화면과 테스트, 한국어 번역
- 수정: `MainActivity`, `LocaleHelper`, 메인 메뉴, 언어 목록, 앱 이름과 로고

포함된 오픈소스: Wine, Box64([ptitSeb](https://github.com/ptitSeb/box64)), Mesa, DXVK, VKD3D, CNC DDraw, [Termux Pacman](https://github.com/termux-pacman/glibc-packages)의 GLIBC 패치.

Unity는 Unity Technologies의 상표이며, 이 앱은 Unity Technologies와 관련이 없습니다.
