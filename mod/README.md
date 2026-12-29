# 丰穣喵(무료판) 한글 패치 + 참기 모드

- `src/` 모드 코드, `lang/` 번역, `HoldUrge.ini` 참기 설정의 기본값, `package/` 안내문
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
2. `Boot`가 역시 안에 들어 있는 Harmony를 찾게 해 주고, `Entry`가 한글 패치(`Korean`)와 참기(`HoldUrge`)를 켠다.
3. 글꼴과 설정 파일만 처음 한 번 게임 폴더의 `Mods/YuhanMod`에 꺼내 쓴다.

## 참기

배설 게이지(`PlayerGutSystem.UrgeNormalized`) 하나로 움직이고, 누르는 키는 없다.

- `HoldUrge` 게이지를 참는 정도(`Level`)로 바꾸고, 가스를 조금씩 새게 하고, 가득 차면 배설 시퀀스를 강제로 시작한다. 시작 순서는 게임이 배탈일 때 쓰는 `BadStomachC.TryForce`와 같다.
- `HoldPose` 게임이 만든 자세 위에 뼈 각도를 덧씌우는 몸짓과 표정. 걸을 때는 발 위치를 고관절 쪽으로 모아 보폭을 줄인다.
- `HoldGait` 줄인 보폭만큼 걷기 애니메이션을 빨리 돌리고 나아가는 거리를 맞춰, 발이 미끄러지지 않게 한다.

강제로 시작하지 않는 때: 전투 중, 대화와 컷신, 메뉴, 공중, 다른 캐릭터가 볼일을 보는 중, 튜토리얼(정해진 곳에서 볼일을 보는 것까지 기다리는 이야기라 끼어들면 막힌다).
게임 설정에서 배설 콘텐츠를 끄면 참기 전체가 꺼진다.

## 시험할 때

게임 폴더 이름이 `丰穣喵免费版`이므로 반드시 그 이름의 폴더와 한국어 문자 설정(Wine은 `LANG=ko_KR.UTF-8`)에서 시험한다.
영문 폴더에서는 메모리에서 불러온 어셈블리의 `GetName()`이 예외를 내는 문제가 드러나지 않는다(`embed/Program.cs` 설명 참고).
