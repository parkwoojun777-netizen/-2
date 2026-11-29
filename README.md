# Wolf Mobile Player

**WOLF RPG Editor(울프 RPG 에디터, ウディタ)** 로 만든 게임을 **안드로이드·iOS 휴대폰에서** 실행하는 플레이어입니다.
윈도우 에뮬레이션이 아니라, 게임 데이터 파일(맵·이벤트·DB)을 직접 읽어 실행하는 **HTML5 재구현 엔진**입니다.

- 설치 없이 휴대폰 브라우저에서 실행하거나, 홈 화면에 추가(PWA)하거나, APK로 빌드할 수 있습니다
- 화면 터치 패드(방향키 + A/B/C), 키보드, 블루투스 게임패드 지원
- 가로·세로 화면 모두 지원, 전체 화면 지원
- 게임은 기기(IndexedDB)에 저장되어 오프라인에서도 실행
- 세이브 슬롯 5개, 맵 이동/벽 통과 같은 디버그 기능

## 사용 방법

1. **PC에서 게임 준비**
   - 게임 폴더 안의 `Data` 폴더에 `BasicData`, `MapData`, `CharaChip` 등이 있어야 합니다.
   - `Data.wolf` 같은 `.wolf` 파일만 있다면 언팩 도구(예: [WolfDec](https://github.com/Sinflower/WolfDec))로 먼저 풉니다.
   - `Data` 폴더(또는 게임 폴더 전체)를 **ZIP으로 압축**해 휴대폰으로 옮깁니다.
2. **플레이어 열기** — 아래 중 하나
   - 이 저장소를 GitHub Pages 등에 올리고 휴대폰 브라우저로 접속 → 메뉴에서 "홈 화면에 추가"
   - PC에서 `npm run serve` 실행 → 같은 Wi-Fi의 휴대폰에서 표시되는 주소로 접속
   - APK 빌드(아래) 후 설치
3. **"ZIP으로 추가"** 를 누르고 ZIP을 고른 뒤 **플레이**를 누릅니다.
   "데모 게임" 버튼으로 내장된 데모를 먼저 체험해 볼 수 있습니다.

| 조작 | 터치 | 키보드 |
|---|---|---|
| 이동 | 왼쪽 원형 패드 | 방향키 / WASD |
| 결정·대화 | A | Z / Enter / Space |
| 취소 | B | X / Esc |
| 서브 | C | Shift / C |
| 메시지 넘기기 | 화면 또는 메시지 창 탭 | 결정 키 |

## APK 만들기 (안드로이드)

- **GitHub Actions**: 저장소의 Actions 탭 → "Android APK" → *Run workflow* → 완료 후 Artifacts에서 APK를 받습니다.
- **직접 빌드** (Node 20, JDK 21, Android SDK 필요):
  ```sh
  node tools/build-www.mjs
  npm install @capacitor/core@6 @capacitor/cli@6 @capacitor/android@6
  npx cap add android && npx cap sync android
  cd android && ./gradlew assembleDebug
  ```

## 지원 현황

울프 에디터의 파일 형식은 공개 명세가 없어서, 공개된 분석 자료(wolftrans, WolfTL)를 바탕으로 구현했습니다.
**구조가 확인된 부분**과 **추정으로 구현한 부분**이 섞여 있으므로 게임에 따라 동작이 다를 수 있습니다.

| 항목 | 상태 |
|---|---|
| 맵(.mps) 읽기: 구버전, LZ4 압축(2.2x+), 3.5 확장 레이어 | ✅ 구조 확인됨 |
| CommonEvent.dat / DB(.project+.dat) / Game.dat, v2 XOR 복호화, Shift-JIS·UTF-8 | ✅ 구조 확인됨 |
| 기본 칩·오토타일 그리기, 캐릭터 3×4 / 8방향 칩, 256색 이미지 투명색 | ✅ |
| 메시지(\v \s \self \cself \c \f \udb 등), 선택지, 조건 분기, 루프, 라벨 | ✅ |
| 변수 조작(대입·사칙연산·난수·일괄), 문자열 조작(기본), 커먼 이벤트 호출(인자·반환값) | ✅ |
| 이벤트 페이지 조건, 실행 조건(조사·자동·병렬·접촉), 이동 루트(기본), 장소 이동 | ✅ |
| TileSetData.dat, 통행 플래그 비트, 커먼 이벤트 실행 조건 | ⚠️ 추정 (안 맞으면 메뉴의 "벽 통과") |
| 피크처 표시(150)의 인자 배치, 키 입력(123) 결과값, 화면 효과 | ⚠️ 추정·간이 구현 |
| DB 조작 명령(250), 파티, 변수 조작+ 일부, 전투 등 복잡한 기본 시스템 | ❌ 미지원 (로그에 표시 후 건너뜀) |
| `.wolf` 아카이브 직접 열기, 프로 버전 암호화, MIDI | ❌ 미지원 |

미지원 명령을 만나면 게임은 멈추지 않고 해당 명령을 건너뛰며, 메뉴 → **로그**에서 어떤 명령이었는지 볼 수 있습니다.
추정값은 코드 한 곳에 모아 두었습니다: `js/engine/pictures.js`의 `LAYOUT`, `js/engine/input.js`의 `KEYMAP`, `js/engine/tilemap.js`의 플래그 처리.

## 개발

```sh
npm test          # 파서 단위 테스트
npm run e2e       # 모바일 뷰포트 브라우저 테스트 (Playwright 필요)
npm run sample    # sample/wolf-demo.zip 재생성
npm run serve     # http://localhost:8080
```

빌드 과정 없는 순수 ES 모듈입니다.

```
js/wolf/     reader.js(바이너리·LZ4·복호화) formats.js(맵·이벤트·DB·타일셋 파서)
js/fs/       zip.js(ZIP 해제) vfs.js(가상 파일시스템·IndexedDB 라이브러리)
js/engine/   game.js(본체) interpreter.js(이벤트 명령) vars.js(변수 호출값) chara.js tilemap.js
             pictures.js text.js ui.js input.js assets.js
tools/       make-sample.mjs(데모 생성) wolfwriter.mjs serve.mjs build-www.mjs
```

> 본인이 정당하게 소유한 게임에만 사용하세요. 이 프로젝트는 WOLF RPG Editor 및 SmokingWOLF 와 관련이 없습니다.
