# 7. 바닐라 기준 (테라리아 1.4.4)

기준일: 2026-12-31. 바닐라 수치는 [테라리아 위키](https://terraria.wiki.gg/wiki/Sentry-summoning_weapons) 검색 요약으로 읽었다. 위키는 최신 1.4.5를 다루므로 1.4.4와 다른 값이 섞였을 수 있다. 칼라미티가 바꾼 값은 [공개 소스 2.2.2](https://github.com/CalamityTeam/CalamityModPublic)의 `Items/CalamityGlobalItemTweaks.cs`에서 확인했다.

공학자의 포탑이 "바닐라 센트리보다 얼마나 좋은가"를 정할 때 쓰는 기준이다.

## 센트리의 기본 규칙

- 한 번에 1개만 설치할 수 있고, 10분 뒤 사라진다. 개수를 넘기면 가장 오래된 것부터 없어진다.
- 플레이어를 따라다니지 않는다. 적에게 부서지지 않고, 플레이어가 죽어도 남는다.
- **이미 설치한 센트리의 피해도 계속 다시 계산된다.** 장비나 버프를 바꾸면 바로 반영된다(tModLoader의 `originalDamage`). 스킬트리로 피해를 올려도 포탑을 다시 놓을 필요가 없다.
- 소환 피해라서 기본적으로 치명타가 나지 않는다. Monk 방어구를 입었을 때의 Lightning Aura처럼 예외가 있다.
- Old One's Army 이벤트 중에는 Tavernkeep 센트리에 개수 제한 대신 에테리아 마나가 든다.

## 센트리 수는 최대 6

| 출처 | 추가 | 비고 |
|---|---|---|
| 기본 | 1 | |
| War Table | +1 | 가구를 눌러 얻는 버프 |
| 장신구 | +1 | Apprentice's Scarf, Huntress's Buckler, Monk's Belt, Squire's Shield 중 하나. 서로 겹치지 않는다. 소환 피해 +10% |
| Tavernkeep 2단계 방어구 | +2 | 투구 +1, 세트 +1. 기계 보스 하나를 잡은 뒤 |
| Tavernkeep 3단계 방어구 | +3 | 투구 +2, 세트 +1. 골렘 이후 |
| Stardust Helmet | +1 | 위 방어구와 함께 입을 수 없음 |

칼라미티의 Fragments of Another World(+2)까지 끼면 계산상 8개다. 하드모드 전에는 최대 3개다.

## 바닐라 센트리 무기 17종

| 시기 | 무기 | 피해 | 얻는 법 |
|---|---|---|---|
| 하드모드 전 | Lightning Aura Rod | 4 | Tavernkeep |
| 하드모드 전 | Flameburst Rod | 17 | Tavernkeep |
| 하드모드 전 | Explosive Trap Rod | 24 | Tavernkeep |
| 하드모드 전 | Houndius Shootius | 24 | Deerclops |
| 하드모드 전 | Ballista Rod | 30 | Tavernkeep |
| 하드모드 | Queen Spider Staff | 26 | 제작 |
| 기계 보스 이후 | Lightning Aura / Flameburst / Explosive Trap / Ballista Cane | 11 / 42 / 59 / 74 | Tavernkeep |
| 골렘 이후 | Lightning Aura / Flameburst / Explosive Trap / Ballista Staff | 34 / 88 / 126 / 156 | Tavernkeep |
| 하드모드 | Staff of the Frost Hydra | 100 | 던전 얼음 상자 |
| 문로드 | Lunar Portal Staff | 100 (칼라미티 **50**) | Moon Lord |
| 문로드 | Rainbow Crystal Staff | 130 | Moon Lord |

칼라미티의 센트리 17종은 [4번 노트](04-machine-content.md)에 있다. 바닐라와 합쳐도 문로드 이후의 선택지가 적다.

## 기계 느낌의 바닐라 무기와 칼라미티가 바꾼 값

| 무기 | 바닐라 | 칼라미티 |
|---|---|---|
| Space Gun | 피해 17 | 피해 23 |
| Laser Rifle | 피해 29 | 피해 46 |
| Clockwork Assault Rifle | 피해 17 | 피해 24 |
| Flamethrower | 피해 35, 속도 7 | 피해 21, 속도 +3 |
| Phasesaber | 피해 48 | 피해 132 |
| Drax | 피해 35 | 피해 62 |
| Deadly Sphere Staff | 피해 40 | 피해 50 |
| Grenade Launcher | 피해 60 | 피해 105 |
| Rocket Launcher | 피해 55, 속도 5 | 피해 60, 속도 9 |
| Stynger | 피해 45 | 피해 75 |
| Nail Gun | 피해 85 | 피해 77 |
| Chain Gun | 피해 31 | 피해 35 |
| Influx Waver | 피해 100, useTime 20 | 피해 80, useTime 25 |
| Laser Machinegun | 피해 60 | 피해 49 |
| Celebration | 피해 25, useTime 30 | 피해 50, useTime 25 |

칼라미티는 바닐라 무기 224개, 도구 94개, 방어구 6개의 수치를 바꾼다. 전체 목록은 [data/vanilla_item_changes.csv](data/vanilla_item_changes.csv)에 있다. 여기에 없으면 기본 수치는 바닐라와 같다. 다만 방어구 세트 효과는 따로 바꾼 것이 많다(`Items/VanillaArmorChanges/`).

## 기계와 관련된 바닐라 NPC

공학자 NPC를 새로 만들지 않는다면 이들의 상점에 물건을 넣을 수 있다.

| NPC | 만나는 때 | 칼라미티가 상점에 더한 것 |
|---|---|---|
| Goblin Tinkerer | 고블린 침공 이후 동굴 | Stat Meter, Toolbox |
| Mechanic | 던전 (스켈레트론 이후) | Combat Wrench(15골드), Builder Potion |
| Steampunker | 기계 보스 처치 후 | 오염 용액, 치장 세트 |
| Cyborg | 플랜테라 처치 후 | Martian Distress Remote(골렘 이후), Lion Heart(폴터가스트 이후) |

[Mechanic](https://terraria.wiki.gg/wiki/Mechanic)은 렌치 4색(각 2골드), 철사, Actuator 같은 배선 부품을 판다. 공학자 무기를 렌치로 정하면 이 NPC와 자연스럽게 이어진다.

## 1.4.5에서 달라지는 것

지금 만들 애드온에는 영향이 없다. 나중에 1.4.5로 옮길 때 볼 내용이다.

- 센트리 무기 Barnacle Staff가 추가됐다. ([위키](https://terraria.wiki.gg/wiki/Sentry-summoning_weapons))
- 1.4.5.7의 장신구 [Heavy Sling](https://terraria.wiki.gg/wiki/Heavy_Sling)을 끼면 **센트리 하나를 몸에 지고 다닐 수 있다**. 한 번 들면 다시 내려놓을 수 없고, 한 번에 하나만 된다. "들고 다니는 포탑"을 공학자의 특징으로 삼는다면 1.4.4에서는 아직 새로운 기능이다. 칼라미티의 Atlas Munitions Beacon이 비슷한 예다.
- 채찍 9종과 소환 무기가 늘었고 미니언 수가 화면에 표시된다. ([Nodecraft](https://nodecraft.com/support/games/terraria/terraria-1-4-5-summoner-updates))
