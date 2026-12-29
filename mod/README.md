# 丰穣喵(무료판) 한글 패치 + 가스 참기 모드

- `src/` 모드 코드, `lang/` 번역, `HoldGas.ini` 참기 설정의 기본값, `package/` 안내문
- `embed/` 모드를 게임에 원래 있는 `丰穣_Data/Managed/Unity.AI.Navigation.dll` 안에 넣는 도구. 바뀌는 게임 파일은 이것 하나뿐이다.
- 게임 파일은 이 저장소에 넣지 않는다.

만들기 (.NET SDK, Python 3 필요):

    # 모드가 든 DLL 하나 → <출력 폴더>/Unity.AI.Navigation.dll
    mod/build.sh <모드 없는 게임 폴더> <Harmony 2.4.2의 lib/net472/0Harmony.dll> <Jua-Regular.ttf와 OFL.txt 폴더> <출력 폴더>

    # 그 DLL을 넣은 게임 전체 압축
    mod/package.py <원본 게임.zip> <출력 폴더>/Unity.AI.Navigation.dll <OFL.txt> <출력.zip>

게임을 이미 가진 사람에게는 이 DLL 하나만 주면 된다. `丰穣_Data/Managed`에 덮어쓰는 것으로 설치가 끝난다(전체 압축은 1.35GB).

## 켜지는 순서

1. 게임이 첫 씬 전에 `NavMeshLink.ClearTrackedList`를 부르면, 거기 심은 코드가 DLL 안의 `YuhanMod.Core.dll`을 메모리에 올리고 `Boot.Init`을 부른다.
2. `Boot`가 역시 안에 들어 있는 Harmony를 찾게 해 주고, `Entry`가 한글 패치(`Korean`), 가스 참기(`HoldGas`), 참는 몸짓(`HoldPose`)을 켠다.
3. 글꼴과 설정 파일만 처음 한 번 게임 폴더의 `Mods/YuhanMod`에 꺼내 쓴다.

## 시험할 때

게임 폴더 이름이 `丰穣喵免费版`이므로 반드시 그 이름의 폴더와 한국어 문자 설정(Wine은 `LANG=ko_KR.UTF-8`)에서 시험한다.
영문 폴더에서는 메모리에서 불러온 어셈블리의 `GetName()`이 예외를 내는 문제가 드러나지 않는다(`embed/Program.cs` 설명 참고).
