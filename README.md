<img src="logo.png" width="96" alt="유니런 로고" />

# 유니런 (UniRun)

PC(Windows)용 유니티 게임을 안드로이드 폰에서 실행하는 앱입니다.
[Winlator](https://github.com/brunodev85/winlator) 11.3을 기반으로, 유니티 게임을 자동으로 찾아 설정하고 실행하는 기능을 더했습니다.

## 사용 방법

1. APK를 설치하고 실행한 뒤 저장소 권한을 허용합니다. 처음 한 번 시스템 파일이 설치됩니다.
2. PC용 게임 **폴더 전체**를 폰의 `Download` 폴더에 복사합니다. `게임.exe`와 `게임_Data` 폴더가 함께 있어야 하고, 압축 파일은 먼저 풀어야 합니다.
3. **유니티 게임** 화면에서 게임의 실행 버튼을 누릅니다. 목록에 없으면 **다시 찾기**를 누릅니다.

게임 중 뒤로 가기를 누르거나 네 손가락으로 탭하면 메뉴(키보드, 조작 버튼, 버튼 추가·편집, 화면 깜빡임 고치기, 종료)가 열립니다.

## 조작

| 손동작 | 게임에서 |
| --- | --- |
| 누르기, 누른 채 움직이기 | 그 자리를 왼쪽 클릭, 끌기 |
| 두 손가락으로 동시에 짧게 누르기 | 오른쪽 클릭 |
| 두 손가락으로 밀기, 벌리기, 오므리기 | 마우스 휠 |
| 네 손가락으로 짧게 누르기 | 메뉴 |

- 마우스로 시점을 돌리는 게임이 커서를 붙잡고 있는 동안에는 저절로 터치패드처럼 동작합니다. 화면을 밀면 시점이 돌아가고, 짧게 누르면 클릭됩니다.
- 항상 터치패드처럼 쓰려면 메뉴의 **조작 버튼**에서 **터치 방식**을 바꿉니다. 게임마다 저장됩니다. 모든 게임의 기본값은 앱 설정에 있습니다.
- S펜은 손가락과 같고, 펜의 버튼을 누른 채 누르면 오른쪽 클릭입니다. 연결한 마우스는 그대로 씁니다.

### 내 버튼 만들기

1. 게임 중 메뉴에서 **버튼 추가·편집**을 누릅니다.
2. **버튼 추가**를 누르고 키나 마우스 버튼을 고릅니다. 이동 스틱(WASD), 방향키 패드, 마우스 이동 패드도 있습니다.
3. 버튼을 끌어 자리를 옮깁니다. 버튼을 누른 다음 **변경**에서 모양, 크기, 투명도, 글자를 바꾸고 **삭제**로 지웁니다.
4. **완료**를 누릅니다. 이 게임을 다음에 실행해도 그대로입니다. 다른 게임의 버튼은 바뀌지 않습니다.

## 시작 시간

게임마다 처음 실행이 가장 오래 걸립니다. 그때 변환한 코드를 게임을 끌 때 저장해 두므로, 두 번째부터는 더 빨리 시작됩니다.

- 시작 화면에 지금 단계(1/3 시스템 파일, 2/3 Windows, 3/3 게임)와 걸린 시간이 나옵니다.
- 다른 앱을 쓰거나 화면을 꺼도 시작은 계속되고, 준비가 끝나면 알림이 바뀝니다. 앱 설정의 **백그라운드 보호 사용**을 끄면 돌아올 때까지 멈춥니다.
- 1분 넘게 아무 진행이 없거나 게임이 불러오는 중에 오류로 꺼지면 앱이 더 안전한 설정으로 다시 시도합니다(1단계: 변환 설정, 2단계: 그래픽 드라이버). 그래도 안 되면 안내 창이 뜹니다. 창의 **정보 복사**로 원인을 찾는 데 필요한 정보(기기, 설정, 멈춘 곳, 게임이 남긴 오류 기록)를 복사할 수 있습니다.
- 안전한 설정이 두 번 연속 필요했던 게임은 다음부터 그 설정으로 시작합니다. 게임 설정 창에서 **확인**을 누르면 처음 설정으로 돌아갑니다.
- 게임의 종료 버튼, 앱 메뉴의 **종료**, 최근 앱 목록에서 밀어서 닫기 중 무엇으로 꺼도 저장됩니다. 안드로이드 설정의 **강제 중지**로 끄면 저장되지 않습니다.
- 밀어서 닫을 때도 저장하려고 게임 중에는 알림이 표시됩니다. 앱 설정의 **백그라운드 보호 사용**을 끄면 알림이 사라지지만, 밀어서 닫으면 저장되지 않습니다.
- 호환성이 `안정성 우선`이면 변환한 코드를 저장하지 않습니다.

## 설치가 안 될 때

APK는 먼저 기기에 저장한 뒤 **내 파일**(또는 Files) 앱의 다운로드 폴더에서 눌러 설치하세요.

| 화면에 나온 말 | 해결 |
| --- | --- |
| 눌러도 아무 반응이 없음 | 파일을 연 앱에 설치 권한이 없으면 안드로이드가 안내 없이 설치를 취소합니다. 위처럼 **내 파일** 앱에서 엽니다. |
| 보안 위험 자동 차단 (삼성 폰·태블릿) | 설정에서 `보안 위험 자동 차단`을 검색해 끄고 설치한 뒤 다시 켭니다. |
| 이 소스의 알 수 없는 앱을 설치할 수 없습니다 | 그 화면의 **설정**을 눌러 설치를 허용합니다. |
| Play 프로텍트가 차단함 | **세부정보 더보기 → 무시하고 설치하기**를 누릅니다. 실행 환경이 Android 9용 앱에서만 동작해 뜨는 경고입니다. |
| 기존 패키지와 충돌 | 다른 컴퓨터에서 빌드한 유니런이 깔려 있는 경우입니다. 기존 유니런을 지우고 설치합니다. |
| 패키지가 잘못되어, 파싱하는 중 문제 | 덜 받아진 파일입니다. APK(약 162MB)를 다시 받습니다. |
| 휴대전화(태블릿)와 호환되지 않아서 | 안드로이드 8.0 미만이거나 64비트 ARM이 아닌 기기입니다. |

## 잘 안 될 때

게임 옆 메뉴 버튼에서 게임별 설정을 바꿀 수 있습니다.

| 증상 | 해 볼 것 |
| --- | --- |
| 시작이 끝나지 않음 | 11.3.5 이상으로 업데이트. 11.3.3 이하는 시작 중에 안드로이드가 앱을 잠깐 얼리면 영원히 기다립니다. |
| 보안 폴더, 업무 프로필, 듀얼 앱 안에서 시작되지 않음 | 11.3.5 이상으로 업데이트. 11.3.4 이하는 기본 사용자 공간에서만 동작합니다. 그래도 안 되면 그 공간 밖에 설치하고 게임 폴더도 밖으로 옮깁니다. |
| 폴더나 파일 이름에 한글·한자가 있는 게임이 시작되지 않음 | 11.3.5 이상으로 업데이트하거나 이름을 영문으로 바꿉니다. |
| 불러오는 중에 멈추거나 꺼짐 | 11.3.7 이상으로 업데이트. 11.3.6 이하는 App UI 2 이상의 패키지(`AppUINativePlugin.dll`)가 든 게임이 항상 꺼지고, 11.3.5 이하는 Mono를 쓰는 게임이 메모리를 정리할 때 영원히 멈출 수 있습니다. |
| 화면이 깜빡이거나 일부가 검게 빠짐 | 11.3.8 이상으로 업데이트. 11.3.7 이하는 아드레노 7xx·8xx 칩에 맞춘 그리기 설정이 실제로는 적용되지 않았고, 기기 자체 드라이버(Vortek)를 쓸 때는 다 그려지지 않은 화면을 보여 줄 수 있었습니다. 그래도 깜빡이면 게임 중 메뉴의 **화면 깜빡임 고치기**로 그리기 방식을 바꿉니다(자동 → 안전하게 그리기 → 기기 자체 드라이버). 게임 설정 창의 **화면 그리기 방식**에서도 바꿀 수 있습니다. |
| 기기 자체 드라이버(Vortek)로 하는 게임이 해상도를 키우면 멈춤 | 11.3.8 이상으로 업데이트. |
| 컨테이너로 연 Windows 화면에서 한글이나 일본어가 네모(□)로 나옴 | 11.4.0 이상으로 업데이트. 11.3.9 이하는 Windows 안에 영문 글꼴만 있었습니다. 이미 만든 컨테이너에도 다음에 열 때 글꼴이 들어갑니다. 한국어와 일본어 글꼴만 있으므로 중국어에서만 쓰는 한자는 네모로 나올 수 있습니다. |
| 오래된 한국어·일본어 프로그램이나 텍스트 파일이 이상한 기호로 보임 | 게임 설정이나 컨테이너 편집 화면의 **Windows 언어**를 그 언어로 바꿉니다. Windows 언어를 따르는 게임도 그 언어로 나옵니다. 메모장에서 UTF-8로 저장된 파일만 깨지면 **파일 → 열기** 창에서 인코딩을 `UTF-8`로 고릅니다. |
| 느림 | 호환성을 `성능 우선`으로 변경, 해상도 낮추기, 실행 인자의 `-force-gfx-direct` 삭제 |
| 튕김, 멈춤 | 호환성을 `안정성 우선`으로 변경, 실행 인자에 `-force-gfx-direct` 유지 |
| 클릭이 안 됨 | 11.3.9 이상으로 업데이트. 11.3.8 이하는 새 입력 방식을 쓰는 Unity 6 게임에 마우스가 전혀 전달되지 않았고, 화면에 왼쪽 클릭 버튼이 있으면 화면을 눌러도 클릭되지 않았습니다. |
| 조작이 안 됨 | 조작 버튼을 `FPS`(키보드+마우스), `Virtual Gamepad`, 터치 마우스 중에서 변경하거나 **버튼 추가·편집**으로 필요한 키를 추가 |

그 밖의 모든 옵션은 **바로가기** 화면의 게임 설정과 **컨테이너** 화면에 있습니다.

## 한계

- 64비트 ARM(arm64-v8a), 안드로이드 8.0 이상 기기가 필요합니다.
- PC용 코드를 변환해 실행하므로 모든 게임이 되지는 않으며, 고사양 게임은 느릴 수 있습니다.
- 안티치트가 있는 온라인 게임은 대부분 실행되지 않습니다.
- 11.3.1 이하는 앱 ID가 원본 Winlator와 같았습니다(`com.winlator`). 11.3.2부터는 `com.unirunkr`이라 원본과 함께 설치할 수 있지만, 옛 유니런의 설정은 넘어오지 않습니다.

## 빌드

JDK 17 이상과 Android SDK(플랫폼 35, NDK 24.0.8215888, CMake 3.22.1)가 필요합니다.

```
./gradlew testDebugUnitTest
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

- 앱 ID는 `com.winlator`와 같은 12글자여야 합니다. 미리 빌드된 실행 파일에 박힌 `/data/data/com.winlator/` 경로를 압축을 풀 때 같은 길이로 바꾸기 때문입니다(`DataDirPatcher`). 보안 폴더 같은 다른 사용자 공간에서는 데이터 폴더가 `/data/user/150/...`처럼 더 길어서, 그 안에 만든 `rootfs` 링크를 거치는 경로로 바꿉니다.
- `libsigfix.so`는 Box64와 함께 glibc 환경에서 동작하므로 NDK로 빌드하지 않습니다. `app/src/main/cpp/sigfix/build.sh`로 만들어 `app/src/main/assets/box64`에 넣습니다.
- `unirun.ui.dll`은 Windows용 라이브러리라서 MinGW로 빌드합니다. `app/src/main/cpp/uisettings/build.sh`로 만들어 `app/src/main/assets/uisettings`에 넣습니다. Wine 10.10에 비어 있는 Windows 설정 클래스(`UISettings`, `AccessibilitySettings`)를 대신합니다.
- `uniruninput.dll`도 MinGW로 빌드합니다. `app/src/main/cpp/mouseinput/build.sh`로 만들어 `app/src/main/assets/mouseinput`에 넣습니다. Wine 10.10에 비어 있는 마우스 포인터 함수(`EnableMouseInPointer`, `GetPointerInfo`, `IsMouseInPointerEnabled`)를 대신합니다. `user32.dll`이 이 함수들을 넘기도록 앱이 몇 바이트를 바꾸는데(`DllPatcher`), 바꿀 곳을 적은 `user32.json`은 같은 폴더의 `user32.py`로 만듭니다. `rootfs.tzst`의 Wine을 바꾸면 다시 만들어야 합니다.
- 한국어·일본어 글꼴은 `app/src/main/assets/asianfonts/fonts.tzst`에 원본 그대로 들어 있습니다. 컨테이너에 넣을 때 Windows 프로그램이 찾는 이름(`MS Gothic`, `Malgun Gothic` 등)의 글꼴 파일로 바꿉니다(`AsianFonts`, `FontCollection`).
- APK는 빌드한 컴퓨터의 디버그 키로 서명됩니다. 다른 컴퓨터에서 빌드한 APK로는 업데이트할 수 없습니다.

## 라이선스

LGPL-2.1 ([LICENSE](LICENSE)). 원본은 [winlator-app](https://github.com/brunodev85/winlator-app) 커밋 `94a5a4e`이며, 2026년 12월 25일부터 2027년 1월 1일까지 다음을 변경했습니다.

- 추가: `com.winlator.unity` 패키지, `UnityGamesFragment`, `UnityGameSettingsDialog`, `DataDirPatcher`, 관련 화면과 테스트, 한국어 번역
- 수정: `MainActivity`, `LocaleHelper`, `TarCompressorUtils`, 메인 메뉴, 언어 목록, 앱 ID, 앱 이름과 로고
- 시작 시간 단축(12월 27일): `ParallelFileWriter`, `Signals` 추가, `WineRegistryEditor`를 자바로 다시 작성, `ContainerManager`, `RootFSInstaller`, `ProcessHelper`, `WineUtils`, `GPUHelper`(`gpu_helper.c`), `PreloaderDialog`, `Box64Preset`, `Box64PresetManager`, `GuestProgramLauncherComponent`, `XServerDisplayActivity`, `WinHandler`, `ForegroundService`, `NotificationUtils`, `SettingsFragment` 수정
- 끝나지 않는 시작 해결(12월 27일): `ErrorLog`, `StartMonitor`, `StartReport`, `StartFailedDialog`, `SafeStart`, `UnityPlayerLog` 추가, `xconnector_epoll.c`, Vortek(`vk_context.c`, `vk_context.h`, `main.c`), `XConnectorEpoll`, `XOutputStream`, `XClientRequestHandler`, `XServer`, `DrawableManager`, `GLXExtension`, `VortekRendererComponent`, `GuestProgramLauncherComponent`, `GeneralComponents`, `ProcessHelper`, `WinHandler`, `PreloaderDialog`, `ForegroundService`, `ShortcutSettingsDialog`, `XServerDisplayActivity` 수정
- 보안 폴더와 다른 프로필 지원(12월 28일): `DataDirPatcher`, `RootFS`, `Container`, `AppUtils`, `TarCompressorUtils`, `ParallelFileWriter`, `ElfHelper`, `ProcessHelper`, `GuestProgramLauncherComponent`, `StartFailedDialog`, `XServerDisplayActivity`, `winlator.h`, `gpu_helper.c`, `texture_decoder.c`, `shader_inspector.c`, `debug_utils.h` 수정
- 한글·한자 이름의 게임 실행(12월 28일): `winhandler.exe.manifest` 추가, `XServerDisplayActivity` 수정
- 불러오는 중의 멈춤과 오류(12월 28일): `sigfix.c`(`libsigfix.so`), `UnityGraphicsAPI`, `UnityCrashHandler`, `MiniDump` 추가, `UnityPlayerLog`, `UnityLauncher`, `UnityGameScanner`, `Box64PresetManager`, `GuestProgramLauncherComponent`, `SafeStart`, `StartReport`, `StartFailedDialog`, `XServerDisplayActivity` 수정
- App UI 패키지가 든 게임의 오류(12월 28일): `uisettings.c`(`unirun.ui.dll`, Wine 12.0-rc3의 `dlls/windows.ui`를 바탕으로 작성), `UnityCrashMonitor` 추가, `WineUtils`, `UnityPlayerLog`, `StartReport`, `XServerDisplayActivity` 수정
- 깜빡이는 화면(12월 28일): `TurnipOptions`, `PictureMode` 추가, `TurnipConfigDialog`, `UnityGameSettingsDialog`, `SafeStart`, `XServerDisplayActivity`, `VortekRendererComponent`, `WindowManager`, `vortekrenderer`(`xwindow_swapchain.c`, `request_handler.c`, `texture_decoder.c`, `vk_context.c`, `vulkan_helper.c`, `vortek.h`) 수정
- 클릭과 내 버튼(12월 29일): `mouseinput.c`(`uniruninput.dll`, Wine 12.0-rc3의 `dlls/win32u`를 바탕으로 작성), `DllPatcher`, `InputSender`, `ControlElementSettings`, `ControlsEditorToolbar`, `KeyPickerDialog` 추가, `TouchpadView`를 다시 작성, `InputControlsView`, `ControlElement`, `Binding`, `ControlsProfile`, `InputControlsManager`, `ControlsEditorActivity`, `ExternalControllerBindingsActivity`, `XServerDisplayActivity`, `SettingsFragment`, `AppUtils`, `WineUtils`, `GLRenderer`, X 서버(`XServer`, `Pointer`, `GrabManager`, `InputDeviceManager`, `GrabRequests`, `WindowRequests`) 수정
- 한국어·일본어 글꼴과 Windows 언어(1월 1일): `AsianFonts`, `FontCollection` 추가, `WineUtils`, `WineRegistryEditor`, `LocaleHelper`, `Container`, `ContainerManager`, `Shortcut`, `ContainerDetailFragment`, `ShortcutSettingsDialog`, `UnityGameSettingsDialog`, `XServerDisplayActivity` 수정

포함된 오픈소스: Wine, Box64([ptitSeb](https://github.com/ptitSeb/box64)), Mesa, DXVK, VKD3D, CNC DDraw, [Termux Pacman](https://github.com/termux-pacman/glibc-packages)의 GLIBC 패치.

포함된 글꼴: BIZ UDGothic·BIZ UDPGothic(The BIZ UDGothic Project Authors), 나눔고딕·나눔고딕코딩(NAVER Corporation). SIL Open Font License 1.1 ([전문](app/src/main/assets/asianfonts/LICENSE.txt)).

Unity는 Unity Technologies의 상표이며, 이 앱은 Unity Technologies와 관련이 없습니다.
