# 3. 칼라미티 시스템 (애드온이 맞물릴 부분)

기준: [공개 소스 2.2.2](https://github.com/CalamityTeam/CalamityModPublic)(커밋 `1a8cebd`). 괄호 안은 소스 파일 경로입니다. 수치는 소스에서 읽었고 게임 안에서 재 보지는 않았습니다.

## 직업과 피해 종류

칼라미티의 직업은 다섯이다. 바닐라의 근접, 원거리, 마법, 소환에 **로그**(투척)를 더했다. (`DamageClasses/`)

| 이름 | 보너스를 받는 방식 | 무기 수 |
|---|---|---|
| Rogue | 투척 보너스와 공용 보너스를 전부 | 148 |
| Stealth | 로그 보너스를 전부 (은신 공격용) | – |
| True Melee | 근접 보너스를 전부 (직접 닿는 근접) | 31 |
| Average | 다섯 직업 보너스를 각 20% | 6 |
| Melee/Ranged Hybrid | 근접과 원거리를 각 50% | 1 |
| All Class | 모든 직업 보너스를 전부 | 1 |

나머지 무기 수는 원거리 167, 마법 145, 근접 140, 소환 102, 무직업 3이다.

## 새 직업은 "최고 직업" 계산에서 빠진다

칼라미티에는 직업과 무관하게 피해를 주는 장신구와 탈것이 많다. 이들은 플레이어의 다섯 직업 피해 보너스 중 가장 높은 값을 쓴다(`Utilities/PlayerUtils.cs`의 `GetBestClass`, `GetBestClassDamage`). 이 함수는 다섯 직업만 확인하고, 소환은 75%만 쳐준다.

그래서 **공학자 전용 피해 보너스는 이 함수에 잡히지 않는다**. 소환 보너스를 물려받는 직업으로 만들어도 마찬가지다. 물려받기는 소환 보너스를 공학자에게 주는 것이지, 공학자 보너스를 소환에 더하는 것이 아니기 때문이다. 영향을 받는 콘텐츠는 예를 들면 다음과 같다.

- 장신구: Fungal Clump, Warbanner of the Righteous, Void of Calamity, Soul of Cryogen, Yharim's Gift, Nebulous Core, Amidias' Pendant, The Camper, Divine Providence, Flame-Licked Shell
- 탈것: Exo Tank
- 돌진: God Slayer, Elysian Aegis, Asgardian Aegis

피하는 방법은 둘이다.

1. 공학자 장비와 스킬이 소환 피해를 올리게 하고, 공학자가 그 보너스를 물려받는다. 이 함수에서는 그 값의 75%만 인정된다.
2. 애드온에서 이 함수를 후킹해 공학자를 추가한다.

## 소환 피해 감소 규칙

근접·원거리·마법·투척 무기를 든 채로는 소환 피해가 **25% 줄어든다**. (`CalPlayer/CalamityPlayerHitHurt.cs`, 판정은 `ShouldTriggerSummonPenalty`)

- 공학자 무기가 위 네 직업으로 분류되지 않으면 이 감소는 걸리지 않는다.
- 도구, 장신구, 탄약을 들고 있을 때도 걸리지 않는다.
- 예외로 등록하는 목록이 있다: `CalamityItemSets.ItemWhichDisablesSummonerNerf`, `CalamityProjectileSets.MinionWhichIgnoresSummonerNerf`.
- 포탑을 소환 피해로 만들고 렌치를 근접 피해로 만들면 포탑이 약해진다. 렌치도 공학자 피해로 만들어야 한다.

## 은신: 직업 자원의 본보기

로그의 은신은 "직업 전용 자원"을 칼라미티가 어떻게 만들었는지 보여 준다. (`CalPlayer/CalamityPlayer.cs`의 Rogue Stealth 구역, `UI/StealthUI.cs`)

- 로그 방어구를 입어야 게이지가 생긴다.
- 가만히 있으면 2초에 가득 찬다. 움직이면 절반 속도라 4초가 걸린다.
- 아이템을 쓰는 동안에는 차지 않고, 공격하면 소모된다.
- 가득 찬 상태의 공격은 은신 공격이 된다. 필요량을 90%, 75%, 50%로 줄이는 장비가 있다.
- 무기 사용 시간이 길수록, 은신이 천천히 찰수록 추가 피해가 커진다.

공학자의 전력도 같은 뼈대(방어구로 최대치를 열고, 조건에 따라 차고, 강한 행동에 쓰는 방식)로 설계할 수 있다.

## 전용 접두사

로그 무기에는 전용 재련 접두사가 16종 있다. 가장 좋은 Flawless는 피해 +15%, 사용 시간 −10%, 치명타 +5%, 투사체 속도 +10%, 은신 피해 +15%다. 장신구용으로 은신 회복 +8%인 Silent도 있다. (`Prefixes/RogueWeaponPrefix.cs`, `Prefixes/RogueAccessoryPrefix.cs`)

## 쿨다운 표시

칼라미티는 화면에 쿨다운 아이콘을 모아 보여 준다. `CooldownHandler`를 상속한 클래스를 만들면 자동으로 등록되고, 아이콘·외곽선·덮개 이미지 3장이 필요하다. 플레이어에게는 `AddCooldown`으로 건다. (`Cooldowns/CooldownHandler.cs`)

## 속성과 지속 피해

칼라미티의 지속 피해는 열, 냉기, 질병, 전기, 물의 다섯 속성으로 나뉜다. 적마다 속성별로 약점, 보통, 저항이 정해져 있다. (`DataStructures/DebuffData.cs`, `NPCs/CalamityGlobalNPC.cs`)

| 상태 | 지속 피해 배율 |
|---|---|
| 약점 | 2배 (벌레형 보스와 슬라임 신은 1.5배) |
| 저항 | 0.5배 |
| 젖은 적에게 전기 | 배율 +100%p |
| 젖은 적에게 냉기 / 열 | 배율 +100%p / −50%p |
| 젤이 묻은 적(Slimed)에게 열 | 배율 +100%p |
| 방사능에 걸린 적(Irradiated)에게 질병 | 배율 +100%p |
| 벌레형 보스와 Creeper | 모든 지속 피해가 4분의 1 |

벌레형 보스는 Desert Scourge, Eater of Worlds, The Perforators의 벌레, Aquatic Scourge, Astrum Deus, Storm Weaver다. The Destroyer는 들어 있지 않다.

**전기가 공학자에게 가장 잘 맞는다.**

- 전기 지속 피해는 좌우로 움직이는 적에게 4배로 들어간다.
- 보스와 미니보스 표의 개체 중 전기 약점은 15개, 전기 저항은 2개(Dragonfolly, Storm Weaver)뿐이다.
- 전체 NPC 241종에서는 약점 83, 저항 7이다. 질병은 약점 76에 저항 123, 열은 75에 103이다.
- 냉기도 비슷하게 좋다. 보스와 미니보스 표에서 약점 14, 저항 1이고 전체에서는 약점 79, 저항 11이다. 냉각이나 냉동 기계를 보조로 쓸 만하다.
- 전기 상태이상은 단계별로 이미 있다.

| 상태이상 | 정지한 적 초당 피해 | 움직이는 적 초당 피해 |
|---|---|---|
| Static Discharge | 2.5 | 10 |
| Electrified (바닐라) | 15 | 60 |
| Vermillion Flux | 37.5 | 150 |
| Auric Rebuke | 100 | 400 |
| Galvanic Corrosion | 피해 없음. 적을 느리게 함 | – |

전체 목록은 [data/debuffs.csv](data/debuffs.csv)에 있다.

## 방어구 구조

칼라미티의 주요 세트는 **상의와 하의를 공유하고 투구만 직업별로 나눈다**. 그래서 애드온은 세트마다 "공학자용 투구"만 더하면 된다. Ragnarok과 Unofficial Calamity Bard & Healer가 토륨 모드 직업에 이미 이 방식을 썼다.

| 세트 | 티어 | 상의 | 하의 | 투구 방어력 (마법/근접/원거리/로그/소환) |
|---|---|---|---|---|
| Victide | 2 | 5 | 4 | 2 / 4 / 3 / 3 / 1 |
| Aerospec | 3 | 7 | 6 | 3 / 7 / 5 / 4 / 2 |
| Statigel | 4 | 10 | 8 | 5 / 9 / 7 / 6 / 4 |
| Daedalus | 5 | 19 | 15 | 8 / 22 / 14 / 10 / 3 |
| Hydrothermic | 8 | 20 | 14 | 9 / 33 / 15 / 12 / 6 |
| Tarragon | 12 | 36 | 24 | 16 / 40 / 28 / 24 / 10 |
| Bloodflare | 13 | 36 | 28 | 18 / 44 / 30 / 26 / 12 |
| God Slayer | 14 | 40 | 30 | – / 50 / 35 / 30 / – |
| Silva | 14 | 38 | 28 | 24 / – / – / – / 18 |
| Auric Tesla | 15 | 44 | 42 | 24 / 54 / 39 / 34 / 18 |

기계 분위기의 단독 세트로는 Wulfrum(1티어 소환, 30초 동안 동력 갑옷으로 변신), Marnite Architect(1티어 건축), Lunic Corps(9티어, 충전식 보호막), Prismatic(12티어, 레이저 포격)이 있다. 전체 목록은 [data/armor.csv](data/armor.csv)에 있다.

## 난이도와 게이지

| 난이도 | 바탕 | 특징 |
|---|---|---|
| Revengeance | 전문가 | 보스 AI 강화, 분노(Rage)와 아드레날린 사용 가능 |
| Death | 마스터 | 더 강한 보스와 환경 |
| Malice | 마스터 | For the Worthy 월드 전용. 가장 어려움 |

- 분노: 가득 차면 9초 동안 피해 +35%
- 아드레날린: 가득 차면 피해 +150%, 피해 감소 50%. 맞으면 최소 25%를 잃는다.
- 새 난이도는 `DifficultyMode`를 상속하고 Mod.Call `AddDifficultyToUI`로 등록한다. (`Systems/Mechanic/DifficultyModeSystem.cs`)

## 마녀의 마법부여

Brimstone Witch NPC는 무기에 마법을 부여하거나, 특정 무기를 다른 무기로 바꿔 준다(Exhume). 애드온은 Mod.Call로 둘 다 추가할 수 있다. (`UI/CalamitasEnchantments/EnchantmentManager.cs`)

- `CreateEnchantment`: 이름, 설명, 번호, 적용 조건, 아이콘 경로, 효과를 넘긴다.
- `MakeItemExhumable`: 원본 아이템과 결과 아이템 번호를 넘긴다.

## Mod.Call

다른 모드가 칼라미티 기능을 쓰는 공식 통로다. 92가지 기능이 있고 별칭까지 세면 619개다. 전체 목록은 [data/mod_calls.csv](data/mod_calls.csv)에 있다. 공학자와 관계 깊은 것만 고르면 다음과 같다.

- 진행 확인: `Downed`, `Zone`, `Difficulty`
- 충전: `GetMaxCharge`, `SetMaxCharge`, `GetCharge`, `SetCharge`, `SetChargePerUse`, `SetChargeable`
- 마우스 추적: `SetMouseWorldListener`, `GetMouseWorld`, `GetMouseRight` (다른 플레이어의 커서 위치를 동기화해 원격 조종 무기에 쓴다)
- 드레이돈 대화: `CreateCodebreakerDialogOption`
- 상태이상 표시: `RegisterDebuff`
- 상점 알림: `RegisterNPCShop`, `SetNewShopVariable`

강한 참조(`modReferences`)를 쓰면 이 통로 없이 칼라미티의 public 클래스를 직접 쓸 수도 있다. 이미 만들어진 조건식 `CalamityConditions`(예: `DownedProvidence`, `DownedExoMechs`, `InSunken`, `InRevengeanceMode`)를 제작법과 상점에 그대로 넣을 수 있다.

## 밸런스 상수

(`Balancing/BalancingConstants.cs`)

| 항목 | 값 |
|---|---|
| 피해 변동 폭 | ±5% (바닐라 ±15%) |
| 공격 속도 범위 | 0.25배 ~ 10배 |
| 방어 피해 비율 | 받은 피해의 33.33% |
| 돌진 대기 시간 | 30프레임 (0.5초) |
| 회피 대기 시간 | 최대 90초 |
| 2인 / 3인 전문가 보스 체력 | 1.75배 / 2.25배 |

### 관통 피해 감소

몸체가 여러 개인 보스(벌레형 보스, Destroyer, Ravager, Ares, Thanatos 등)는 관통 투사체에 저항한다. 투사체가 한 번 맞을 때마다 피해가 12%씩, 최대 80%까지 줄어든다. **소환 피해로 분류되는 투사체는 이 감소가 쌓이지 않는다.** 손에 들고 있는 투사체(`heldProj`)도 예외다. 그 밖의 투사체는 `PierceResistException` 속성을 붙이면 예외가 된다. (`NPCs/CalamityPierceResistance.cs`)

## 희귀도, 가격, 단계

데이터 표의 "티어"는 이 번호다. 가격은 구매가이고 판매가는 5분의 1이다.

| 티어 | 희귀도 | 단계 | 구매가 |
|---|---|---|---|
| 0 | White | 시작 | 50실버 |
| 1 | Blue | 프리하드 초반 | 1골드 |
| 2 | Green | 프리하드 초중반 | 2골드 |
| 3 | Orange | 프리하드 후반 | 5골드 |
| 4 | LightRed | 하드모드 초반 | 10골드 |
| 5 | Pink | 기계 보스 전후 | 20골드 |
| 6 | LightPurple | 플랜테라 이전 | 35골드 |
| 7 | Lime | 플랜테라 전후 | 45골드 |
| 8 | Yellow | 골렘 이후 | 60골드 |
| 9 | Cyan | 컬티스트·별 구역 | 80골드 |
| 10 | Red | 문로드 | 1플래티넘 |
| 11 | Purple | 문로드 직후 | 1플래티넘 20골드 |
| 12 | Turquoise | 프로비던스 이후 | 1플래티넘 50골드 |
| 13 | PureGreen | 폴터가스트 이후 | 1플래티넘 75골드 |
| 14 | CosmicPurple | 신을 먹는 자 이후 | 2플래티넘 |
| 15 | BurnishedAuric | 야론 이후 | 2플래티넘 40골드 |
| 16 | HotPink | 개발자 아이템 | 2플래티넘 80골드 |
| 17 | CalamityRed, ExoticRainbow | 엑소 메크·칼라미타스 이후 | 3플래티넘 20골드 |

드레이돈 기술 재료는 이 순서 밖의 DarkOrange를 쓴다.

## 세계

생물군계 (이름과 구역은 소스, 위치는 [위키 Biomes](https://calamitymod.wiki.gg/wiki/Biomes) 검색 요약):

| 생물군계 | 위치 | 생기는 때 |
|---|---|---|
| Sunken Sea | 지하 사막 아래. 세부 구역 6개(Timeless Shores, Radiant Reefs, Polyp Forest, Gleaming Burrows, Basalt Gully, Clam Den) | 월드 생성 |
| Sulphurous Sea | 던전 쪽 바다를 대신함. 물에 독이 있음 | 월드 생성 |
| Abyss | 유황 바다 아래 4개 층(Sulphuric Depths, Murky Waters, Thermal Vents, The Void) | 월드 생성 |
| Brimstone Crags | 지하 세계의 던전 쪽 | 월드 생성 |
| Vernal Pass | 지하 정글의 큰 동굴 | 월드 생성 |
| Planetoids | 우주에 떠 있는 작은 행성 | 월드 생성 |
| Astral Infection | 운석이 떨어진 곳 | 하드모드 시작 또는 Astrum Aureus 처치 |

드레이돈 구조물은 연구소 6곳(가라앉은 바다, 플래네토이드, 정글, 얼음, 지하 세계, 동굴)과 작은 작업장, 연구 시설이다. 작업장은 소형 월드 4개, 보통 7개, 대형 9개이고 연구 시설은 2개, 4개, 5개다. 눈 지대에는 Mechanic Shed라는 정비공 오두막도 생긴다.

광석:

| 광석 | 필요한 곡괭이 위력 | 얻는 때와 곳 |
|---|---|---|
| Sea Prism | 55% | 가라앉은 바다 |
| Aerialite | 65% (활성화 전 110%) | 하늘. Hive Mind나 Perforators를 잡으면 활성화 |
| Infernal Suevite | 150% | Brimstone Crags |
| Cryonic | 180% | Cryogen 처치 후 얼음 지대 |
| Hallowed | 180% | 기계 보스 3종 처치 후 지하 신성 지대 |
| Perennial | 200% | 플랜테라 처치 후 |
| Scoria | 210% | 심연 |
| Astral | 210% | Astrum Deus 처치 후 |
| Exodium | 225% | 문로드 처치 후 우주 |
| Uelibloom | 225% | Providence 처치 후 정글 진흙 |
| Auric | 250% | Yharon 처치 후 동굴 |

하드모드 광석 순서도 다르다. 코발트와 팔라듐은 하드모드 시작, 미스릴과 오리칼쿰은 기계 보스 하나, 아다만타이트와 티타늄은 둘을 잡은 뒤에 생긴다(설정 `EarlyHardmodeProgressionRework`).

칼라미티 제작대: Ashen Altar, Void Condenser, Plague Infuser, Profaned Crucible, Cosmic Anvil(신을 먹는 자 이후), Draedon's Forge(엑소 메크 이후, 여러 제작대를 겸함).
