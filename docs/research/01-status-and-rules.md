# 1. 칼라미티 현황과 규정

기준일: 2026-12-31. 뉴스와 위키 원문은 직접 열지 못하고 검색 결과 요약으로 읽었습니다. 공식 발표를 인용할 때는 링크에서 원문을 확인하세요.

## 개발은 끝났다

- 칼라미티 팀은 **2026-08-10**에 개발 종료를 알렸다. 책임 개발자 Ozzatron에 대한 고발, "돌이킬 수 없이 훼손된 평판", 팀원 이탈과 피로가 이유로 보도됐다. ([GamesRadar](https://gamesradar.com/games/survival/terrarias-biggest-mod-calamity-is-shutting-down-after-10-years-over-what-the-makers-call-a-troubled-past-and-irrecoverably-tainted-reputation), [PC Gamer](https://pcgamer.com/games/survival-crafting/after-10-years-terrarias-biggest-mod-shuts-down-due-to-an-irrecoverably-tainted-reputation-and-grooming-allegations), [Dot Esports](https://dotesports.com/general/news/calamity-devs-pull-the-plug-on-terrarias-beloved-mod-after-troubled-past-controversy))
- 권리는 Ozzatron의 회사 Azafure, LLC가 갖고 있어 소유권 이전이 막혔다고 한다. ([Wikipedia](https://en.wikipedia.org/wiki/Calamity_Mod))
- 스트리머 xQc가 모드를 이어가겠다고 했지만 팀이 거절했다는 보도가 있다. ([Dexerto](https://www.dexerto.com/entertainment/terrarias-calamity-mod-devs-reject-xqcs-plan-to-save-it-after-shutdown-3397082/))
- 2026년 12월 말까지 후속 팀이나 1.4.5 이식 계획은 확인되지 않았다.

## 지금도 받을 수 있나

- 2026년 11월 자료까지는 스팀 창작마당에서 받을 수 있다고 나온다. ([folly.io](https://folly.io/articles/terraria-calamity-mod), [note.com](https://note.com/tokugame/n/n9f338b59d947))
- "배포를 중단했다"고 쓴 기사도 있어 자료끼리 어긋난다. ([allthings.how](https://allthings.how/terraria-s-calamity-mod-has-shut-down-after-a-decade-of-development/))
- 계속 남겨 둔다는 공식 약속은 찾지 못했다. 설치된 모드 파일을 개인 보관용으로 백업해 두는 편이 안전하다.

## 버전

| 버전 | 날짜 | 내용 |
|---|---|---|
| 2.2.0 "Hog Wild" | 2026-06-11 | Shady Salesman NPC, Horrible Hog, Divine Swine 추가 |
| 2.2.2 | 2026-08-08 | 공개 소스(GitHub)의 마지막 버전 |
| 2.2.4 "Maintenance's Harbinger" | 2026-08-09 | 마지막 버전. tModLoader 개발자들이 만든 긴급 수정판 |

출처: [2.2](https://calamitymod.wiki.gg/wiki/2.2), [2.2.2](https://calamitymod.wiki.gg/wiki/2.2.2), [2.2.4](https://calamitymod.wiki.gg/wiki/2.2.4), [버전 기록](https://calamitymod.wiki.gg/wiki/Version_history). 2.2.3의 기록은 찾지 못했다.

## 애드온은 되고, 포크와 재업로드는 안 된다

보도된 팀 공지 내용: 법적인 문제로 칼라미티를 다시 올리거나 포크할 수 없지만, Fables 같은 별도 모드나 애드온은 괜찮다. ([4Gamers](https://www.4gamers.com.tw/news/detail/81261/terraria-calamity-mod-development-ends-after-10-years))

공개 소스의 [LICENSE.md](https://github.com/CalamityTeam/CalamityModPublic/blob/1.4.4/LICENSE.md)와 [README.md](https://github.com/CalamityTeam/CalamityModPublic/blob/1.4.4/README.md)에서 애드온과 관련된 내용:

| 하려는 일 | 가능 여부 | 조건 |
|---|---|---|
| 소스를 참고해 다른 모드 만들기 | 가능 | 없음 |
| 소스 코드를 가져다 쓰기 | 가능 | "Azafure, LLC" 표기, 저장소나 LICENSE 링크 첨부 |
| 칼라미티 자체를 다시 배포 | 불가 | 형태와 장소를 가리지 않음. 공식 배포처는 스팀 창작마당뿐 |
| 칼라미티 이미지·소리·캐릭터·이름·로고 사용 | 허락 없음 | 모두 Azafure, LLC의 독점 자산이라고 명시. 스프라이트를 복사하거나 고쳐 쓰지 말 것 |
| 칼라미티 음악 사용 | 불가 | 권리는 각 작곡가에게 있음 |

애드온에서 지킬 것:

- 칼라미티는 의존 모드로만 걸고 파일을 함께 넣지 않는다.
- 아이콘과 스프라이트는 새로 만든다.
- 설명에 칼라미티 팀과 무관한 팬 애드온이라고 적는다.

## 위키 등재

칼라미티 위키의 [커뮤니티 모드 규정](https://calamitymod.wiki.gg/wiki/Community_modifications/Rules_and_guidelines)은 칼라미티와의 관련성을 요구한다. 토론 문서에는 구독자 약 10만 명 기준이 언급된다. 최종 판단은 위키 팀이 한다.

## 이 상황이 애드온에 주는 영향

- **좋은 점**: 칼라미티가 더 바뀌지 않으니 한 번 맞춘 호환이 깨질 일이 적다.
- **나쁜 점**: 칼라미티 버그는 고쳐지지 않는다. 필요하면 애드온에서 우회해야 한다.
- **수명**: 칼라미티는 테라리아 1.4.4용 tModLoader에만 있다. tModLoader가 1.4.5로 넘어간 뒤에는 이용자가 1.4.4 버전을 따로 골라 써야 할 수 있다.
