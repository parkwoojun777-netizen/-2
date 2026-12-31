# 4. 기계 콘텐츠 (공학자와 겹치거나 이어질 것들)

기준: [공개 소스 2.2.2](https://github.com/CalamityTeam/CalamityModPublic)(커밋 `1a8cebd`). 괄호 안은 소스 파일 경로입니다. 피해와 useTime은 소스에 적힌 기본값이고, 실제 초당 피해는 발사 수와 관통에 따라 달라집니다.

## 핵심

- 칼라미티에는 기계 무기가 많다. 하지만 다섯 직업에 흩어져 있고, 기계를 중심에 둔 직업은 없다.
- 땅에 설치하는 터렛 7종은 **보스가 살아 있으면 멈춘다**. 보스전에서 싸우는 터렛 자리가 비어 있다.
- 센트리 무기는 17종이지만 티어 3, 4, 9, 10, 14, 15, 16에는 하나도 없다.
- 센트리 수를 늘리는 칼라미티 아이템은 **하나뿐**이다.
- 무기 충전 기능은 코드에 남아 있는데 지금은 무기가 쓰지 않는다. 공학자의 전력으로 되살릴 수 있다.
- 정비공이나 공학자 NPC도 없다. 바닐라 Mechanic과 Cyborg가 물건 몇 개를 더 팔 뿐이다.

## 드레이돈 병기

드레이돈 연구소의 도면을 해독해 만드는 무기 26종이다. 단계가 게임 진행과 맞물려 있어 공학자 장비의 뼈대로 쓰기 좋다.

### 여는 순서

도면은 연구소 상자에 있다. 1단계 도면은 바로 배우고, 나머지는 Codebreaker에 전력 셀을 넣어 해독한다. (`TileEntities/TECodebreaker.cs`)

| 단계 | 도면이 있는 연구소 | 해독 비용(전력 셀) | Codebreaker에 필요한 부품 | 해독 후 만드는 부품 |
|---|---|---|---|---|
| 1 | 가라앉은 바다 | 없음 | – | Decryption Computer |
| 2 | 플래네토이드 | 500 | Decryption Computer | Long Ranged Sensor Array |
| 3 | 정글 | 950 | + Long Ranged Sensor Array | Advanced Display |
| 4 | 지하 세계 | 1750 | + Advanced Display | Voltage Regulation System |
| 5 | 얼음 | 5000 | + Voltage Regulation System | Auric Quantum Cooling Cell |

- 해독에는 2분이 걸린다. Auric Quantum Cooling Cell을 달면 15초로 줄고, 드레이돈을 불러 엑소 메크와 싸울 수 있다.
- 한 번 얻은 도면은 Mysterious Circuitry 10, Dubious Plating 10, 유리 50으로 복사한다. 멀티플레이에서 나눠 줄 때 쓴다.
- 애드온 제작법에 같은 조건을 걸려면 `ArsenalTierGatedRecipe.ConstructRecipeCondition(단계, out Func<bool> condition)`을 쓴다. 해독 여부는 `RecipeUnlockHandler`에 있다. (`CustomRecipes/`)

### 재료

모든 무기는 Mysterious Circuitry와 Dubious Plating을 합쳐 12~40개 쓰고, 단계마다 아래 재료를 더한다.

| 단계 | 티어 | 추가 재료 | 제작대 |
|---|---|---|---|
| 1 | 3 | Aerialite Bar 4, Sea Prism 7 | 모루 |
| 2 | 5 | 미스릴/오리칼쿰 주괴 10, 기계 보스 영혼 20 | 미스릴 모루 |
| 3 | 8 | Life Alloy 5, Infected Armor Plating 10 | 미스릴 모루 |
| 4 | 12 | Uelibloom Bar 8, Luminite Bar 4 | 미스릴 모루 |
| 5 | 14 | Cosmilite Bar 8, Ascendant Spirit Essence 2 | Cosmic Anvil |

### 무기 26종

| 단계 | 무기 | 직업 | 피해 | useTime | 비고 |
|---|---|---|---|---|---|
| 1단계 | Auger | 트루 밀리 | 55 | 12 |  |
| 1단계 | Aerial Tracker | 로그 | 16 | 40 |  |
| 1단계 | Pulse Pistol | 마법 | 42 | 64 |  |
| 1단계 | Aqueous Hunter Drone | 소환 | 18 | 36 | 미니언 슬롯 4칸 |
| 1단계 | Short Circuit | 원거리 | 11 | 8 |  |
| 2단계 | Hydraulic Volt Crasher | 트루 밀리 | 75 | 4 |  |
| 2단계 | Mounted Scanner | 소환 | 24 | 36 | 미니언 1칸, 머리 위에서 레이저 |
| 2단계 | Vulcan | 마법 | 42 | 11 |  |
| 2단계 | Pulse Grenade | 로그 | 123 | 75 |  |
| 2단계 | Holofibre Immolator | 원거리 | 30 | 14 |  |
| 3단계 | Nidhogg | 원거리 | 69 | 8 |  |
| 3단계 | Countermeasure Mitt | 마법 | 45 | 11 |  |
| 3단계 | Galvanizing Glaive | 근접 | 130 | 21 |  |
| 3단계 | Pulse Turret Remote | 소환 | 150 | 30 | 센트리, 하나만 설치 가능 |
| 3단계 | System Bane | 로그 | 45 | 15 |  |
| 4단계 | Plasma Caster | 마법 | 705 | 45 |  |
| 4단계 | Pulse Dragon | 근접 | 300 | 20 |  |
| 4단계 | Snake Eyes | 소환 | 160 | 24 | 미니언 1칸, 빔을 반사하는 드론 |
| 4단계 | Phalanx Surge | 원거리 | 175 | 30 |  |
| 4단계 | Wave Pounder | 로그 | 75 | 56 |  |
| 5단계 | Pulse Rifle | 원거리 | 530 | 55 |  |
| 5단계 | Phaseslayer | 근접 | 1350 | 24 |  |
| 5단계 | Plasma Grenade | 로그 | 860 | 30 |  |
| 5단계 | Pole Warper | 소환 | 207 | 24 | 자석 한 쌍, 하나당 0.5칸 |
| 5단계 | Tesla Cannon | 마법 | 1200 | 90 |  |
| 5단계 | The Anomaly's Nanogun | 원거리 | 1600 | 139 | 플라스마 모드. 충전과 연사를 합친 주기 |

- 이름 앞 글자는 단계를 뜻한다. P, R, B, W, A 순서로 1~5단계다(예: P-PLS는 1단계 Pulse Pistol).
- Auger, Short Circuit, Vulcan, Nidhogg, Countermeasure Mitt, Phalanx Surge는 오른쪽 클릭 기술이 있고, 하나의 대기 시간(`arsenalCooldown`)을 함께 쓴다.

## 전력 셀과 충전

전력 셀(Draedon Power Cell)은 연구소의 Power Cell Factory에서 **15초에 1개**씩 나온다. 연구소의 로봇 Repair Unit도 떨어뜨린다. Power Cell Factory와 Charging Station은 제작할 수 없고 연구소에서 뜯어 온다.

아이템에 충전량을 붙이는 기능은 `CalamityGlobalItem`에 있다. 켜는 값은 `UsesCharge`, `MaxCharge`, `ChargePerUse`, `ChargePerAltUse`이고 Mod.Call로도 바꿀 수 있다.

| 충전 비율 | 피해 |
|---|---|
| 44% 이상 | 100% |
| 20% | 92.6% |
| 10% | 83% |

- 한 번 쓸 충전량이 모자라면 무기를 쓸 수 없다.
- **소환 피해 무기는 충전 비율이 낮아도 피해가 줄지 않는다.** 쓸 때 충전량만 소모한다.
- Charging Station은 8프레임마다 전력 셀 1개를 충전량 1로 바꾼다.
- 2.2.2에서 이 기능을 켠 아이템은 연구소를 찾는 Seeking Mechanism 6종뿐이다. 드레이돈 병기는 쓰지 않는다.

충전 창 코드(`UI/DraedonsArsenal/ChargeMeterUI.cs`)도 남아 있어 게이지 화면을 만들 때 참고할 수 있다.

## 설치형 터렛 7종

땅에 놓는 가구형 터렛이다. 피해가 고정이고 직업 보너스를 받지 않는다. 모두 Mysterious Circuitry 14와 Dubious Plating 20이 들어간다. (`TileEntities/TEPlayer*Turret.cs`)

| 터렛 | 병기 단계 | 피해 | useTime | 사거리(px) | 추가 재료 |
|---|---|---|---|---|---|
| Lab | 1 | 40 | 55 | 600 | – |
| Water | 1 | 14 | 25 | 300 | Navyplate 10 |
| Onyx | 1 | 20 | 55 | 300 | Onyxplate 10, Blighted Gel 50 |
| Laser | 2 | 60 | 60 | 1000 | Cinderplate 10, Essence of Sunlight 12 |
| Fire | 2 | 21 | 6 | 300 | Havocplate 10, Essence of Havoc 12 |
| Ice | 2 | 80 | 45 | 450 | Elumplate 10, Essence of Eleum 12 |
| Plague | 3 | 100 | 50 | 900 | Plagueplate 10, Infected Armor Plating 12 |

- 보스가 있으면 표적을 고르지 않는다. 코드에서 `CalamityUtils.AnyBossNPCS()`로 막아 둔 것이다.
- 이 제한이 불편해서 나온 [Turrets Target Bosses](https://steamcommunity.com/sharedfiles/filedetails/?id=3412377382) 같은 모드도 있다.
- 묘지에서는 플레이어를 공격하는 함정용 터렛도 만들 수 있다.

## 센트리 무기 17종

바닐라의 센트리 규칙을 따른다. 기본 1개를 설치하고 10분 동안 남는다.

| 티어 | 무기 | 피해 | 탐지 거리(px) | 얻는 법 |
|---|---|---|---|---|
| 0 | Squirrel Squire Staff | 8 | 960 | 제작, 시작 가방 |
| 1 | Rusty Beacon Prototype | 7 | 1000 | 유황 바다 상자, 낚시 상자 |
| 2 | Caustic Croaker Staff | 8 | 96 | Nuclear Toad (Aquatic Scourge 이후) |
| 2 | Polyp Launcher | 12 | 400 | Sea King 판매 |
| 2 | Harvest Staff | 27 | 160 (추격 1200) | 제작 (나무, 호박) |
| 5 | Orthocera Shell | 42 | 850 | Orthocera 드롭 |
| 6 | Cryogenic Staff | 30 | 1000 | Archmage 판매 (기계 보스 3종 이후) |
| 7 | Dreadmine Staff | 40 | 조준 없이 기뢰를 뿌림 | 제작 (심연 재료) |
| 7 | Hive Pod | 75 | 800 | Astraglomerate 드롭 (Astrum Aureus 이후) |
| 8 | Spikecrag Staff | 25 | 1000 | Ravager 드롭 |
| 8 | Pulse Turret Remote | 150 | 850 | 드레이돈 병기 3단계 |
| 11 | Sanctified Spark | 100 | 500 | Impious Immolator 드롭 |
| 12 | Aqua's Scepter | 65 | 700 | 제작 (Armored Shell) |
| 12 | Guidelight of Oblivion | 75 | 700 | Scryllar 드롭 (Providence 이후) |
| 13 | Cadaverous Carrion | 384 | 845 | The Old Duke 드롭 |
| 17 | Atlas Munitions Beacon | 200 | 2400 | 엑소 메크 드롭 |
| 17 | Perdition | 375 | 2200 | Supreme Calamitas 드롭 |

- 하드모드 이전 5종, 하드모드 6종, 문로드 이후 6종이다.
- Atlas Munitions Beacon이 공학자 느낌에 가장 가깝다. 하늘에서 포탑이 떨어지고, 가까이 가면 과부하로 더 세게 쏘며, 100발을 쏘면 과열되어 3초 식는다. 포를 직접 들고 쏠 수도 있다.
- Pulse Turret Remote, Atlas Munitions Beacon, Perdition은 센트리 수와 상관없이 하나만 설치된다. 강한 센트리는 개수를 막아 두는 것이 칼라미티 방식이다.

## 소환수와 센트리 수를 늘리는 장신구

| 장신구 | 티어 | 센트리 | 미니언 | 소환 피해 |
|---|---|---|---|---|
| Fragments of Another World | 11 | **+2** | – | – |
| Wulfrum Battery | 1 | – | – | +7% |
| Voltaic Jelly | 2 | – | +1 | – |
| Jelly-Charged Battery | 4 | – | +1 | +7% |
| Nuclear Fuel Rod | 5 | – | +1 | – |
| Starbuster Core | 7 | – | +1 | – |
| Star-Tainted Generator | 8 | – | +2 | +7% |
| Statis' Blessing | 8 | – | +2 | +12% |
| Statis' Curse | 10 | – | +3 | +12% |
| Nucleogenesis | 14 | – | +4 | +15% |

칼라미티 방어구에도 센트리 수를 늘리는 세트는 없다. 센트리 수를 늘리는 방어구는 바닐라의 Tavernkeep 방어구와 Stardust Helmet뿐이고, 그중 Monk와 Shinobi Infiltrator는 칼라미티에서 소환·로그 겸용으로 바뀐다(`Items/VanillaArmorChanges/`). 센트리를 쓰는 직업이라면 이 자리를 애드온이 채워야 한다. 바닐라 쪽 최대치는 [7번 노트](07-vanilla-baseline.md)에 있다.

## Wulfrum: 가장 이른 기계 장비

낮의 지상에 나오는 고철 로봇(Wulfrum Drone, Gyrator, Hovercraft, Rover, Amplifier)이 Wulfrum Metal Scrap과 Energy Core를 떨어뜨린다. 공학자의 첫 장비 재료로 자연스럽다.

- 무기 5종(각 고철 10개): Wulfrum Controller(소환, 드론), Prosthesis(마법), Blunderbuss(원거리), Knife(로그), Screwdriver(트루 밀리)
- Controller의 드론은 오른쪽 클릭하면 공격을 멈추고 주인을 돕는다. 하나당 방어력 +2와 체력 재생이 붙는다.
- 방어구: 세트 기술로 30초 동안 동력 갑옷을 입는다. 방어력 +12, 피해 감소 +10%, 팔은 포로 바뀐다. 맞을 때마다 2초씩 줄고, 끝나면 20초 기다린다.
- 도구: Digging Turtle, Treasure Pinger, Scaffold Kit, Drill
- 장신구: Acrobatics Pack(갈고리), Rover Drive(체력 20짜리 보호막)

## 그 밖의 기계 무기와 장비

| 티어 | 이름 | 분류 | 특징 |
|---|---|---|---|
| 4 | Black Hawk Remote | 소환 | 전투기. 인벤토리의 총알을 쓴다 |
| 6 | SHPC | 마법 | 연구소에서 찾은 Prototype Plasma Drive로 제작 |
| 8 | Fuel Cell Bundle, Infected Remote | 소환 | Plaguebringer Goliath가 떨어뜨리는 역병 기계 |
| 11 | Tactical Plague Engine | 소환 | Black Hawk Remote의 상위 |
| 12 | Freedom Star | 원거리 | 짧게 누르면 구체 연사, 길게 누르면 충전 빔 |
| 13 | Tau Cannon | 원거리 | 3단계로 충전하는 포 |
| 14 | Karasawa | 원거리 | 한 발이 강한 포 |
| 14 | Cosmic Viper Engine | 소환 | Tactical Plague Engine의 상위. 총알과 로켓을 번갈아 쏜다 |
| 15 | Midnight Sun Beacon | 소환 | UFO |
| 16 | Flamsteed Ring | 소환 | 거대 로봇을 직접 조종. 조종판에서 기능 3개 중 2개에 전력을 보낸다 |
| 16 | Universe Splitter | 소환 | 커서 위치에 에너지장을 만들고 몇 초 뒤 거대한 레이저. 대기 30초 |
| 17 | Ares' Exoskeleton | 소환 | 등에 단 팔 4개에 플라스마, 테슬라, 레이저, 가우스 포를 골라 장착 |

- 장신구: Marnite Repulsion Shield(1), Unstable Granite Core(3), Tesla's Amulet(3, 전기 오라), Electrician's Glove(5, 로그), The Sponge(14, 체력 120짜리 보호막), Nanotech(14, 로그), Draedon's Heart(17)
- 방어구: Lunic Corps(9, 체력 50짜리 충전 보호막), Prismatic(12, 레이저 포격)
- 탈것: Exo Box(드레이돈의 의자), Exo Armaments Kit(전차). 둘 다 엑소 메크 드롭이다.

## 기계 적과 NPC

- 연구소: Repair Unit, Nanodroid, Androomba(로봇 청소기). Androomba는 마을 애완동물로 들일 수 있다.
- 정글: 골렘 이후의 역병(Plague) 적. 드레이돈의 나노머신에 감염된 생물이다.
- 동굴: Burrower. 드물게 나오고 드레이돈 기술 재료를 4~8개씩 떨어뜨린다.
- 보스: 바닐라 기계 보스 3종, Plaguebringer Goliath, 엑소 메크(Ares, Artemis와 Apollo, Thanatos)
- 마을: 기계를 다루는 칼라미티 NPC는 없다. 바닐라 NPC가 파는 칼라미티 물건은 [data/town_npc_shops.csv](data/town_npc_shops.csv)에 있다.

## 기계 재료

| 재료 | 얻는 곳 | 쓰임 |
|---|---|---|
| Wulfrum Metal Scrap, Energy Core | Wulfrum 로봇 | 1티어 장비 |
| Mysterious Circuitry, Dubious Plating | 연구소 상자, Burrower, 추출기에 전력 셀을 넣기(각 2.5%) | 드레이돈 병기와 터렛 |
| Suspicious Scrap | 연구소 | SHPC |
| Infected Armor Plating | Plaguebringer Goliath | 병기 3단계, 역병 장비 |
| Exo Prism | 엑소 메크 | 최종 장비 |
| Miracle Matter | 제작 | 최종 무기 |

## 설정

이야기에 맞춰 넣고 싶다면 두 갈래가 있다. ([위키 Lore](https://calamitymod.wiki.gg/wiki/Lore) 검색 요약과 게임 안 기록 기준)

- **드레이돈**: 야림 편에서 무기를 만든 천재 기술자. 바닐라 기계 보스 3종, 역병, 엑소 메크를 만들었다. 공학자는 그의 도면을 되살리는 사람으로 둘 수 있다.
- **Azafure**: Brimstone Crags에 있던 공업 도시다. 이 도시의 매연이 유황 바다를 산성으로 만들었다. 무너진 도시의 기술자라는 설정도 가능하다.

칼라미티의 인물과 이름은 저작물이다. 새 인물을 만들고 원작 인물은 언급만 하는 편이 안전하다. 허용 범위는 [1번 노트](01-status-and-rules.md)에 있다.
