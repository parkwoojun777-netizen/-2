# 2. 제작 환경 (tModLoader)

기준: tModLoader 안정판 v2026.10.3.1(2026-12-01 커밋)과 [공식 위키](https://github.com/tModLoader/tModLoader/wiki)(2026-12-24 기준).

## 어느 버전용으로 만드나

**테라리아 1.4.4용 tModLoader 안정판**이 답이다. 칼라미티가 여기에만 있다.

| 항목 | 1.4.4 (안정판) | 1.4.5 (개발판) |
|---|---|---|
| 상태 | 매달 갱신 | 이식 작업 중, 출시일 미정 ([이슈 #5070](https://github.com/tModLoader/tModLoader/issues/5070)) |
| 칼라미티 | 있음 | 없음 |
| 개발 도구 | .NET 8 SDK, Visual Studio 2022 17.8 이상 | .NET 10 SDK, Visual Studio 2026 |
| 한국어 로케일 | 없음 | 있음 (`ko-KR`) |

1.4.4용 모드는 1.4.5에서 그대로 돌아가지 않는다. 크게 바뀌는 것은 월드 아이템 분리(`WorldItem`), 아이템 생성 함수, 장비 세트 공유, 방어구 세트 보너스 방식, 채찍 표식, 마을 NPC 대화 버튼이다. 근거는 tModLoader 저장소의 `MigrationGuide_1.4.5.md`.

## 필요한 것

1. 스팀에서 테라리아와 tModLoader 설치
2. 창작마당에서 Calamity Mod와 Calamity Mod Music 구독
3. [.NET 8 SDK](https://dotnet.microsoft.com/en-us/download/dotnet/8.0)
4. 편집기: Visual Studio 2022, Rider, VS Code 중 하나 ([개발자 안내](https://github.com/tModLoader/tModLoader/wiki/tModLoader-guide-for-developers))
5. 그림 도구: Aseprite, Piskel, GIMP, LibreSprite, paint.NET 중 하나

## 칼라미티에 연결하기

애드온은 칼라미티가 꼭 필요하므로 강한 참조를 쓴다. ([Expert Cross Mod Content](https://github.com/tModLoader/tModLoader/wiki/Expert-Cross-Mod-Content))

1. `build.txt`에 `modReferences = CalamityMod@2.2.2`처럼 최소 버전을 적는다.
2. 게임 안에서 Workshop → Manage Mods → Calamity의 More Info → Extract를 누른다.
3. `ModSources/ModAssemblies`에 생긴 `CalamityMod_v….dll`을 프로젝트의 `Reference`로 건다.

칼라미티의 `build.txt`에 `hideCode = false`라고 되어 있어 DLL을 꺼낼 수 있다. 꺼낸 파일은 내 PC에서 빌드할 때만 쓰고, 저장소나 배포본에 넣지 않는다.

`build.txt`에서 자주 쓰는 항목: `displayName`, `author`, `version`, `modReferences`, `weakReferences`, `sortAfter`, `homepage`, `playableOnPreview`, `translationMod`. ([build.txt 문서](https://github.com/tModLoader/tModLoader/wiki/build.txt))

## 기능별 참고 자료

ExampleMod는 tModLoader 저장소에 들어 있는 공식 예제 모드다.

| 만들 것 | ExampleMod 파일 | 위키 문서 |
|---|---|---|
| 공학자 피해 직업 | `Content/DamageClasses/ExampleDamageClass.cs` | – |
| 전력 같은 자원과 게이지 | `Common/Players/ExampleResourcePlayer.cs`, `Common/UI/ExampleResourceUI/`, `Content/Items/Weapons/ExampleCustomResourceWeapon.cs` | [ModPlayer](https://github.com/tModLoader/tModLoader/wiki/ModPlayer) |
| 스킬 상태 저장 | `Common/Players/ExampleStatIncreasePlayer.cs` | [TagCompound 저장](https://github.com/tModLoader/tModLoader/wiki/Saving-and-loading-using-TagCompound) |
| 스킬트리 화면 | `Common/UI/ExampleFullscreenUI/` | [Advanced guide to custom UI](https://github.com/tModLoader/tModLoader/wiki/Advanced-guide-to-custom-UI) |
| 스킬트리 여는 단축키 | `Common/Systems/KeybindSystem.cs` | – |
| 포탑(센트리) | `Content/Projectiles/Minions/ExampleSentry*.cs` | [Basic Minion Guide](https://github.com/tModLoader/tModLoader/wiki/Basic-Minion-Guide) |
| 드론(미니언) | `Content/Projectiles/Minions/ExampleSimpleMinion.cs` | 위와 같음 |
| 설치형 기계 | `Content/TileEntities/BasicTileEntity.cs` | [Basic Tile Entity](https://github.com/tModLoader/tModLoader/wiki/Basic-Tile-Entity) |
| 전용 접두사 | `Content/Prefixes/` | – |
| 방어구 세트 효과 | `Common/Players/ExampleArmorSetBonusPlayer.cs` | – |
| 공학자 NPC | `Content/NPCs/ExamplePerson.cs` | – |
| 멀티플레이 동기화 | – | [Basic Netcode](https://github.com/tModLoader/tModLoader/wiki/Basic-Netcode), [Intermediate Netcode](https://github.com/tModLoader/tModLoader/wiki/Intermediate-netcode) |
| 다른 모드 동작 바꾸기 | `Common/Systems/ModIntegrationsSystem.cs` | [Patching Other Mods](https://github.com/tModLoader/tModLoader/wiki/Patching-Other-Mods-Using-MonoMod) |

### 새 피해 직업에서 정할 수 있는 것

- `GetModifierInheritance`: 다른 직업의 능력치 보너스(피해, 치명타, 공속, 방어 관통, 넉백)를 몇 %나 받을지
- `GetEffectInheritance`: 다른 직업용 효과를 발동시킬지
- `GetPrefixInheritance`: 다른 직업의 접두사를 받을지
- `SetDefaultStats`: 기본 치명타나 관통 같은 기본값

## 스프라이트 규격

출처: [Spriting 위키](https://github.com/tModLoader/tModLoader/wiki/Spriting)

- 형식은 `.png`. 테라리아 그림은 2×2 픽셀이 점 하나다. 1배로 그린 뒤 200%로 확대한다(최근접 이웃 방식).
- 크기가 다른 점을 섞지 않는다.
- 확대한 뒤 최대 2048×2048.
- 애니메이션은 프레임마다 아래에 2픽셀을 띄운다. 마지막 프레임도 마찬가지다. 타일은 오른쪽과 아래를 띄운다.
- NPC는 왼쪽, 화살은 위쪽, 지팡이는 오른쪽 위를 보게 그린다.
- 빛나는 부분은 별도 글로우마스크 이미지로 만든다.
- 필요한 이미지 수: 무기 하나에 아이템 1장 + 투사체 1장 이상. 포탑은 받침, 포신, 투사체, 글로우마스크까지 보통 4장이 든다.

AI로 만든 스프라이트를 금지하는 tModLoader 전용 규정은 찾지 못했다. 창작마당 규정은 스팀 약관과 테라리아 규정을 따르며, 커뮤니티 반응은 대체로 부정적이다.

## 한국어 표시

1.4.4용 tModLoader가 지원하는 언어는 영어, 독일어, 이탈리아어, 프랑스어, 중국어 간체, 스페인어, 러시아어, 브라질 포르투갈어, 폴란드어다. 한국어는 1.4.5부터다. ([Localization 위키](https://github.com/tModLoader/tModLoader/wiki/Localization))

1.4.4에서 한국어를 보여 주는 방법:

| 방법 | 장점 | 단점 |
|---|---|---|
| `en-US.hjson`에 한국어를 바로 적기 | 가장 간단 | 외국 이용자가 못 읽음, 한글 글꼴 모드 필요 |
| 본체는 영어, 번역 모드를 따로 배포(`translationMod = true`) | 두 언어 모두 지원 | 모드를 하나 더 관리, 한글 글꼴 모드 필요 |

## 창작마당에 올리기

출처: [Workshop 위키](https://github.com/tModLoader/tModLoader/wiki/Workshop), [업로드 규칙](https://github.com/tModLoader/tModLoader/blob/stable/ModUploadRules.md), [이용 약관](https://github.com/tModLoader/tModLoader/blob/stable/TERMS_OF_USE.md)

- 스팀판 tModLoader와 제한이 풀린 스팀 계정(보통 5달러 이상 사용)이 필요하다.
- 준비 파일: `icon.png`(80×80), `icon_workshop.png`(최대 512×512), `description_workshop.txt`, `changelog.txt`.
- 내부 이름은 창작마당에서 유일해야 한다. 올린 뒤에는 바꾸지 않는 편이 좋다.
- 모드 이름에 "Terraria"를 넣지 않는다.
- 금지된 것:
  - 이용자 몰래 플레이를 망치는 기능
  - tModLoader 저장·설정 폴더 밖의 파일을 읽거나 바꾸기, 외부 프로그램 실행
  - 코드 난독화, 네이티브 라이브러리 사용
  - 이용자 대신 스팀 기능 호출
  - 표절, PC판이 아닌 테라리아의 콘텐츠 이식
