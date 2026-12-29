# 丰穣喵(무료판) 한글 패치 + 가스 참기 모드

- `src/` 모드 코드, `lang/` 번역, `HoldGas.ini` 참기 설정, `package/` 설치 스크립트와 안내문
- 게임의 `RuntimeInitializeOnLoads.json`, `ScriptingAssemblies.json`에 `YuhanMod.dll`을 등록해 불러온다. `Assembly-CSharp.dll`은 고치지 않는다.
- 게임 파일은 이 저장소에 넣지 않는다.

만들기 (.NET SDK, Python 3 필요):

    mod/package.sh <모드 없는 게임 폴더> <Harmony 2.4.2의 lib/net472/0Harmony.dll> <Jua-Regular.ttf, OFL.txt 폴더> <출력.zip>
