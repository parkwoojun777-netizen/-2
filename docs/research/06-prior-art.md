# 6. 비슷한 모드 조사

기준일: 2026-12-31. 위키와 창작마당은 검색 결과 요약으로 읽었고, GitHub에 공개된 모드 두 개(Calamity Overhaul, Path of Terraria)는 소스를 직접 확인했다. 게임 안에서 해 보지는 않았다.

## 핵심

- 칼라미티 전용 "공학자 직업 + 스킬트리" 애드온은 **찾지 못했다**. 자리가 비어 있다.
- 부분적으로 겹치는 모드는 있다. 가장 가까운 것은 칼라미티에 공장과 전력망을 더한 **Calamity Overhaul**이다.
- 자원으로 포탑과 드론을 굴리는 직업은 다른 모드에 선례가 있다(Edorbis, TF2Mod, Cerebral Mod).

## 공학자나 포탑을 다룬 모드

| 모드 | 방식 | 눈여겨볼 점 |
|---|---|---|
| [Edorbis](https://terrariamods.wiki.gg/wiki/Edorbis) | Energy 자원으로 드론과 포탑을 움직이는 Engineer 직업 | 렌치 = 드론, 설계도 = 포탑으로 무기를 나눴다 ([무기 목록](https://terrariamods.wiki.gg/wiki/Edorbis/Weapons)). [Android 방어구](https://terrariamods.wiki.gg/wiki/Edorbis/Android_armor)는 Energy 20으로 15초짜리 포탑을 부른다 |
| [TF2Mod](https://terrariamods.wiki.gg/wiki/TF2Mod/Engineer) | 팀 포트리스 2의 엔지니어 | 금속으로 건설한다: 센트리 130, 디스펜서 100, 텔레포터 입구와 출구 각 50 ([건설 PDA](https://terrariamods.wiki.gg/wiki/TF2Mod/Construction_PDA)). 렌치로 때려 수리한다 |
| [Cerebral Mod](https://terrariamods.wiki.gg/wiki/Cerebral_Mod/Defender) | 센트리 무기를 소환에서 떼어 낸 Defender 직업 | 센트리 연사 속도와 사거리를 능력치로 만들었다. 센트리 수가 2 이상이면 화면에 표시한다. 다른 모드의 센트리도 바꿀지 설정으로 고른다 |
| [Calamity Overhaul](https://github.com/hocha113/CalamityOverhaul) | 칼라미티 애드온. 발전기, 배터리, 전력관, 자동화 기계, 포탑 | 아래 따로 정리 |
| [Turrets Target Bosses](https://steamcommunity.com/sharedfiles/filedetails/?id=3412377382) | 칼라미티 설치형 터렛이 보스도 쏘게 함 | 보스전에서 멈추는 터렛이 불편하다는 수요가 있다 |

Cerebral Mod 제작자는 칼라미티 전용 지원 계획이 없다고 했고, 다른 사람이 만든 확장판(Cerebral Calamity Expansion)은 지금 tModLoader에서 돌아가지 않는다고 한다. ([창작마당 댓글](https://steamcommunity.com/sharedfiles/filedetails/comments/2897788140))

검색에 한 번 나왔지만 다시 확인되지 않은 모드(Mechanica, Calamity Class Ascension)는 표에서 뺐다.

## Calamity Overhaul과 겹치지 않으려면

같은 칼라미티 애드온이고 기계를 다루므로 가장 신경 써야 할 상대다. 소스(MIT 라이선스, 2026-10-12 커밋)에서 확인한 내용:

| 항목 | 내용 |
|---|---|
| 전력 | "UE"라는 단위. 기계 하나의 기본 저장량 1000 (`Content/Industrials/MachineTP.cs`) |
| 발전기 | 화력, 바이오매스, 태양광, 풍력, 수력, 용암열 |
| 자동화 기계 | 자동 제작기, 낚시기, 채굴기, 벌목기, 분쇄기 등 약 30종 |
| 포탑 | 테슬라, 레이저, 화염, 냉동. 기본값은 사거리 700px, 한 발에 60 UE, 1초에 한 발, 개조 칸 2개, 보스 우선 조준 (`Content/Industrials/ElectricPowers/Turrets/BaseTurretTP.cs`) |
| 신체 개조와 해킹 | 몸에 장치를 이식하고, RAM이라는 자원으로 적을 해킹한다 (`Content/Cyberwares/`, `Content/HackTimes/`, `Content/RAMSystems/`) |

- 포탑은 발전기와 전력관을 이어야 움직인다. "포탑이 충전되지 않는다", "발전기가 뭔지 모르겠다"는 질문이 [토론](https://steamcommunity.com/workshop/filedetails/discussion/3161388997/595145072449744897)에 올라와 있다.
- 이 모드에는 공학자 같은 전투 직업이나 스킬트리가 없다.

공장 자동화, 신체 개조, 해킹은 이미 이 모드에 있다. 공학자를 **포탑과 드론을 부리며 싸우는 전투 직업**으로 잡으면 겹치지 않는다. 전력도 배선 없이 플레이어가 지니는 게이지로 두는 편이 쉽다.

## 스킬트리를 만든 모드

| 모드 | 규모 | 참고할 점 |
|---|---|---|
| [Path of Terraria](https://github.com/Path-of-Terraria/PathOfTerraria) | 노드 455개, 효과 216종, 연결 682개 | 아래 따로 정리. GPL-3.0이라 코드는 가져오지 않는다 |
| [AnRPG-Edited](https://github.com/mrshinx/AnRPG-Edited) | RPG 레벨과 스킬트리 | 라이선스 표시가 없다. 2022년 이후 갱신 없음 |
| [Item Passive Tree](https://steamcommunity.com/sharedfiles/filedetails/?id=3650579042) | 아이템마다 트리 | 창작마당 설명만 확인 |

### Path of Terraria의 구조

- 노드는 JSON 파일 하나에 모여 있다(`Common/Data/Passives/Passives.json`). 노드마다 종류, 고유 번호, 최대 단계, 수치, 연결된 노드, 화면 위치를 적는다. 배치를 바꿀 때 코드를 고치지 않아도 된다.
- 효과는 종류마다 클래스 하나다. 같은 종류의 노드를 여러 곳에 두고 수치만 바꾼다.
- 포인트는 "레벨 + 퀘스트 등으로 받은 추가 포인트"다.
- 저장은 "노드 번호 → 단계"만 한다. 트리가 바뀌어도 저장이 덜 깨진다.
- 적용은 `On_Player.UpdateEquips` 후킹으로 한다. 다른 모드의 장비 효과보다 먼저 적용하려는 것이다.
- 모든 노드의 최대 단계가 1이다. 단계를 올리는 대신 작은 노드를 여러 개 찍는 방식이다.

센트리 노드도 이미 있다. 공학자 트리에 어떤 종류를 넣을지 참고가 된다.

| 노드 | 효과 |
|---|---|
| Increased Sentry Damage / Knockback | 센트리 피해 / 넉백 +10% |
| Added Maximum Sentries | 센트리 수 +1 |
| Additional Sentry Projectile Chance | 10% 확률로 투사체를 하나 더 발사 |
| Tower Defense | 센트리가 일정 시간마다 주변에 무기 피해를 줌 |
| Swift Placements | 센트리를 놓으면 몇 초 동안 이동 속도 +25%, 소환 피해 +15% |
| Withering Bolts | 센트리에 맞은 적을 40%(보스는 15%) 느리게 함 |

## 칼라미티 세트에 새 직업을 얹은 모드

[Unofficial Calamity Bard & Healer](https://www.curseforge.com/terraria/mods/unofficial-calamity-bard-and-healer)는 토륨 모드의 두 직업을 칼라미티에 더한다. Aerospec, Statigel, Daedalus, Hydrothermic, Tarragon, Bloodflare, Auric Tesla 같은 칼라미티 세트마다 직업용 투구를 하나씩 추가하는 방식이다. 공학자도 같은 방식을 쓸 수 있다. 세트 구조는 [3번 노트](03-calamity-systems.md)에 있다.

이 모드의 댓글에는 토륨 장비의 보너스가 칼라미티 후반 방어구보다 강하다는 지적이 있다. 다른 모드의 장비와 섞일 때의 밸런스도 생각해야 한다.

## 코드를 참고할 만한 공개 모드

| 모드 | 라이선스 | 볼 부분 |
|---|---|---|
| [Calamity Overhaul](https://github.com/hocha113/CalamityOverhaul) | MIT | 칼라미티 애드온 구성, 포탑, 기계 화면 |
| [Infernum Mode](https://github.com/InfernumTeam/InfernumMode) | MIT | 칼라미티 후킹, 보스 AI |
| [The Extraordinary Additions](https://github.com/Resonetic/TheExtraordinaryAdditions) | MIT | 칼라미티 애드온의 무기 구성 |
| [Amulet of Many Minions](https://github.com/westphallm1/tModLoader_Minions) | MIT | 미니언 AI, 길 찾기 |
| [Clicker Class](https://github.com/SamsonAllen13/ClickerClass) | 표시 없음 | 새 직업 하나를 처음부터 끝까지 만든 예 |
| [TF2Mod](https://github.com/Pure-Epic/TF2Mod) | 표시 없음 | 건물 짓기와 수리 |
| [Orchid Mod](https://github.com/Veeveene/Orchid-Mod) | 표시 없음 | 직업 여러 개를 한 모드에 더한 예 |

MIT는 저작권 표시를 남기면 코드를 쓸 수 있다. GPL-3.0 코드를 쓰면 내 모드도 GPL로 공개해야 한다. 라이선스 표시가 없는 저장소는 읽기만 하고 코드를 가져오지 않는다.
