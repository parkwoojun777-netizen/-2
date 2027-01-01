# 칼라미티 공학자 애드온 조사 자료

테라리아 칼라미티 모드에 **공학자 직업, 스킬트리, 새 무기**를 더하는 애드온을 만들기 전에 모은 자료다. 모드 코드는 아직 없다.

조사일: 2026-12-31(9번과 10번 노트는 2027-01-01). 칼라미티 [공개 소스 2.2.2](https://github.com/CalamityTeam/CalamityModPublic)(커밋 `1a8cebd`)를 기준으로 했다. 마지막 버전은 2.2.4다.

## 먼저 볼 것

1. **칼라미티 개발은 2026-08-10에 끝났다.** 애드온은 허용되지만 칼라미티를 다시 올리거나 포크하는 것은 안 된다. ([1번](01-status-and-rules.md))
2. **테라리아 1.4.4용 tModLoader로 만든다.** 칼라미티가 1.4.5용으로 나오지 않았다. ([2번](02-dev-environment.md))
3. **공학자 자리는 비어 있다.** 설치형 터렛은 보스전에서 멈추고, 센트리 무기는 7개 티어에 하나도 없다. ([4번](04-machine-content.md))
4. **전기가 공학자에게 잘 맞는다.** 전기에 저항하는 보스가 거의 없다. ([3번](03-calamity-systems.md))
5. **가장 많이 겹치는 모드는 Calamity Overhaul이다.** 공장, 신체 개조, 해킹이 이미 있다. ([6번](06-prior-art.md))
6. 만들기 전에 정할 것은 [8번](08-engineer-design-notes.md), 무기 아이디어 51개는 [10번](10-engineer-weapon-ideas.md)에 모았다.

## 문서

| 번호 | 내용 |
|---|---|
| [1. 현황과 규정](01-status-and-rules.md) | 개발 종료, 버전, 허용되는 것과 안 되는 것 |
| [2. 제작 환경](02-dev-environment.md) | 필요한 도구, 칼라미티 연결, 예제 코드 위치, 스프라이트 규격, 한국어 |
| [3. 칼라미티 시스템](03-calamity-systems.md) | 직업, 은신, 속성, 방어구, 난이도, Mod.Call, 티어표 |
| [4. 기계 콘텐츠](04-machine-content.md) | 드레이돈 병기, 충전, 터렛, 센트리, Wulfrum |
| [5. 진행과 밸런스](05-progression-and-balance.md) | 보스 순서와 체력, 단계별 무기 피해 |
| [6. 비슷한 모드](06-prior-art.md) | 공학자 모드, 스킬트리 모드, 참고할 공개 소스 |
| [7. 바닐라 기준](07-vanilla-baseline.md) | 센트리 규칙과 수치, 칼라미티가 바꾼 값 |
| [8. 설계에 쓸 조사 결과](08-engineer-design-notes.md) | 빈자리, 정해야 할 것, 위험 |
| [9. 보스 체력과 필요 DPS](09-boss-hp-and-dps.md) | 바닐라와 칼라미티 보스 45종의 난이도별 체력, 목표 처치 시간, 필요 DPS |
| [10. 공학자 무기 아이디어](10-engineer-weapon-ideas.md) | 티어별 포탑, 드론, 공구 51개와 공통 규칙, 조합 |

## 데이터 표

`data/` 폴더의 CSV 19개다. 엑셀이나 구글 스프레드시트로 바로 열 수 있다.

| 파일 | 행 | 내용 |
|---|---|---|
| [weapons.csv](data/weapons.csv) | 744 | 무기: 직업, 티어, 피해, 속도, 재료, 입수처 |
| [weapon_benchmark.csv](data/weapon_benchmark.csv) | 97 | 티어와 직업별 피해 중앙값, 최소, 최대 |
| [accessories.csv](data/accessories.csv) | 226 | 장신구 |
| [armor.csv](data/armor.csv) | 186 | 방어구 부위별 |
| [materials.csv](data/materials.csv) | 62 | 재료 |
| [draedon_items.csv](data/draedon_items.csv) | 17 | 드레이돈 관련 재료와 도구 |
| [tools.csv](data/tools.csv) | 55 | 곡괭이, 도끼, 망치 등 |
| [ammo.csv](data/ammo.csv) | 21 | 탄약 |
| [potions.csv](data/potions.csv) | 60 | 물약과 음식 |
| [permanent_boosters.csv](data/permanent_boosters.csv) | 14 | 영구 강화 아이템 |
| [mounts.csv](data/mounts.csv) | 9 | 탈것 |
| [boss_summons.csv](data/boss_summons.csv) | 31 | 보스와 이벤트 소환 아이템 |
| [bosses.csv](data/bosses.csv) | 43 | 보스와 이벤트: 순서, 난이도별 체력, 약점 |
| [boss_hp_dps.csv](data/boss_hp_dps.csv) | 65 | 모든 보스의 난이도별 체력과 필요 DPS, 미니보스와 이벤트 보스의 체력 |
| [npcs.csv](data/npcs.csv) | 241 | 칼라미티 NPC 전체 |
| [town_npc_shops.csv](data/town_npc_shops.csv) | 138 | 마을 NPC가 파는 물건과 조건 |
| [debuffs.csv](data/debuffs.csv) | 52 | 지속 피해 상태이상 |
| [vanilla_item_changes.csv](data/vanilla_item_changes.csv) | 324 | 칼라미티가 바꾼 바닐라 무기, 도구, 방어구 |
| [mod_calls.csv](data/mod_calls.csv) | 92 | 다른 모드가 부를 수 있는 칼라미티 기능 |

표를 볼 때 알아둘 점:

- **티어와 단계는 희귀도로 정했다.** 보스 가면처럼 실제로 얻는 시점과 다른 아이템이 있다.
- **피해는 소스의 기본값이다.** 발사 수, 관통, 치명타가 빠져 있어 초당 피해와 다르다.
- **빈칸은 소스에서 값을 찾지 못한 것이다.** 다른 아이템의 값을 복사해 쓰는 무기 등이 그렇다.
- "제니스 시드 전용"은 Get fixed boi 월드에서만 나온다는 뜻이다. "처치 후", "하드모드"는 얻는 조건이다.
- `npcs.csv`의 체력은 소스 값이다. 전문가 이상에서는 배율이 더 붙는다. `bosses.csv`에는 난이도별 실제 체력이 따로 있고, 부위까지 더한 체력은 `boss_hp_dps.csv`에 있다.

## 조사 방법과 한계

- 게임 수치와 구조는 공개 소스에서 직접 읽었다. **게임 안에서 확인하지는 않았다.**
- 소스는 2.2.2이고 마지막 버전은 2.2.4다. 두 버전의 차이는 소스로 비교하지 못했다.
- 뉴스, 위키, 창작마당은 원문을 직접 열지 못해 검색 결과 요약으로 읽었다. 인용하기 전에 링크를 확인해야 한다.
- 창작마당에서 칼라미티를 받을 수 있는지는 바뀔 수 있다.

## 저작권

Calamity Mod의 권리는 Azafure, LLC에 있다. 표의 이름과 수치는 [공개 소스](https://github.com/CalamityTeam/CalamityModPublic)에서 참고용으로 정리한 것이고, 칼라미티의 이미지, 소리, 설명문, 코드는 이 폴더에 넣지 않았다. 사용 조건은 [LICENSE.md](https://github.com/CalamityTeam/CalamityModPublic/blob/1.4.4/LICENSE.md)를 따른다. 이 자료는 칼라미티 팀과 관계없는 팬 자료다.
