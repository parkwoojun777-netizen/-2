/* =====================================================================
   😣 예시 게임: 「샬럿의 방구 참기 대작전」 (코미디)
   노벨 공방 메뉴 → [+ 예시: 방구 참기] 로 열어서 고쳐 볼 수 있어요.

   이 예시에서 볼 수 있는 기능
   · 📊 게이지 2개: 방구 게이지(세로 통, 표시점 70 / 90) · 의심(아이콘 👀)
   · ⚡ 자동 시그널: 방구가 100 이 되는 순간 → 대폭발!
   · 🗺 장소 고르기: 쉬는 시간 10분, 두 곳만 들를 수 있어요 (잠긴 장소 · 한 번만 하는 일)
   · 🕺 캐릭터 움직임 · 🔊 효과음 9개 · 💨 입자 효과 · 🎞 이벤트 그림 5장 · 배경 3장 · 엔딩 6개
   · 그림 · 소리는 examples/fart/ 폴더에 있어요
   ===================================================================== */
(window.EXAMPLES = window.EXAMPLES || []).push({
  id: "fart",
  label: "방구 참기 (코미디)",
  project: {
    title: "샬럿의 방구 참기 대작전",
    subtitle: "조용한 교실, 고구마 세 개, 그리고 한 소녀의 사투",
    titleBg: "classroom",
    start: "5교시",

    vars: { 방구: 0, 의심: 0, 음악실열쇠: false },

    gauges: {
      방구: { label: "방구", icon: "💨", style: "tank", color: "#b9c95a", min: 0, max: 100, always: true, ticks: true, zoneColor: true,
        markers: [
          { at: 70, icon: "!", color: "#ffb03a", fx: "shake" },
          { at: 90, icon: "‼", color: "#ff4d4d", fx: "flash" },
        ] },
      의심: { label: "친구들의 의심", style: "icons", icon: "👀", min: 0, max: 3, always: true, pos: "tr" },
    },

    // 방구가 100 이 되는 순간 저절로 터져요
    watches: [{ if: "방구 >= 100", signal: "한계 돌파", once: true }],

    effects: {
      방구구름: { shape: "circle", colors: ["#c8d46b", "#a9b94a", "#e3e8a0"], sizeMin: 18, sizeMax: 40, dir: 0, spread: 160,
        speedMin: 30, speedMax: 110, gravity: -20, drag: 0.8, lifeMin: 1.4, lifeMax: 2.6, alpha: 0.55, fadeIn: 0.15, fadeOut: 0.8,
        grow: 1.2, spin: 0, twinkle: false, glow: false, count: 40, rate: 18, area: 14 },
    },

    backgrounds: {
      classroom: "examples/fart/img/bg_classroom.jpg",
      복도: "examples/fart/img/bg_hallway.jpg",
      화장실: "examples/fart/img/bg_restroom.jpg",
    },
    cgs: {
      꾹참기: "examples/fart/img/cg_class1.jpg",
      태연한척: "examples/fart/img/cg_class2.jpg",
      엎드리기: "examples/fart/img/cg_desk.jpg",
      창가: "examples/fart/img/cg_window.jpg",
      벽에기대기: "examples/fart/img/cg_corner.jpg",
    },
    pics: {},
    sounds: {
      꾸르륵: "examples/fart/snd/belly1.mp3",
      꾸르르륵: "examples/fart/snd/belly2.mp3",
      뿡: "examples/fart/snd/pu.mp3",
      뿌붕: "examples/fart/snd/pupu.mp3",
      뿌우웅: "examples/fart/snd/puuung.mp3",
      피시식: "examples/fart/snd/pssh.mp3",
      종소리: "examples/fart/snd/chime.ogg",
      웅성웅성: "examples/fart/snd/crowd.mp3",
      문열기: "examples/fart/snd/door.ogg",
    },
    items: {},
    characters: {
      charlotte: {
        name: "샬럿", color: "#8fd3ff",
        faces: {
          normal: "examples/fart/img/ch_normal.webp",
          smile: "examples/fart/img/ch_smile.webp",
          shy: "examples/fart/img/ch_flustered.webp",
          pout: "examples/fart/img/ch_ache.webp",
        },
      },
    },
    nameColors: { 선생님: "#ffd27a", 민수: "#9be38f", 반장: "#f6a5ff" },
    memories: [
      { scene: "엔딩_튜바", title: "완전범죄의 오후" },
      { scene: "엔딩_생존", title: "인내의 여왕" },
    ],

    story: {
      // ⚡ 시그널 ---------------------------------------------------------
      "⚡뿡": [
        { sound: "뿡", volume: 0.9 },
        { act: "charlotte", motion: "jolt" },
        { particles: "방구구름", mode: "burst", x: 50, y: 82 },
        { set: { 의심: +1 } },
      ],
      "⚡한계 돌파": [
        { goto: "엔딩_대폭발" },
      ],

      // 본편 -------------------------------------------------------------
      "5교시": [
        { bg: "classroom" },
        "5교시 수학 시간. 교실은 바늘 떨어지는 소리도 들릴 만큼 조용하다.",
        { cg: "태연한척" },
        { say: "샬럿", text: "(……큰일 났다.)" },
        { set: { 방구: 40 } },
        "점심에 먹은 군고구마 세 개가 지금, 샬럿의 뱃속에서 반란을 일으키고 있다.",
        { sound: "꾸르륵" },
        { cg: "꾹참기", speed: "fast" },
        { say: "샬럿", text: "(참아야 해. 샬럿, 넌 할 수 있어. 넌 우아한 숙녀야.)" },
        { sound: "꾸르르륵" },
        "꾸르르륵……",
        { set: { 방구: +10 } },
        { cg: "" },
        { show: "charlotte", face: "pout" },
        { act: "charlotte", motion: "tremble" },
        { choice: [
          { text: "엉덩이에 온 힘을 준다", goto: "힘주기", set: { 방구: -5 } },
          { text: "의자를 끌어서 소리를 덮는다", goto: "의자" },
          { text: "아무 일 없다는 듯 창밖을 본다", goto: "창밖", set: { 방구: +15 } },
        ] },
      ],
      힘주기: [
        { act: "charlotte", motion: "shiver" },
        "샬럿: (흐읍……!!)",
        { cg: "엎드리기" },
        "샬럿은 책상에 엎드려 온몸으로 버텼다. 어깨가 부들부들 떨린다.",
        { say: "민수", text: "……샬럿, 너 괜찮아? 얼굴이 토마토 같은데." },
        { cg: "" },
        { say: "샬럿", face: "shy", act: "nod", text: "괘, 괜찮아! 수학이 너무 재밌어서 그래!" },
        { set: { 의심: +1 } },
        { act: "charlotte", motion: "stop" },
        { goto: "발표" },
      ],
      의자: [
        "샬럿은 의자를 힘껏 뒤로 끌었다.",
        { shake: true },
        "끼이이이익—!!",
        { say: "선생님", text: "누구야! 의자 끄는 소리!" },
        { say: "샬럿", face: "shy", text: "죄, 죄송합니다……" },
        "하지만 그 틈에 아주 살짝, 압력을 빼는 데 성공했다.",
        { set: { 방구: -15 } },
        { say: "샬럿", face: "smile", text: "(후…… 완벽한 위장이었어.)" },
        { goto: "발표" },
      ],
      창밖: [
        "샬럿은 우아하게 턱을 괴고 창밖을 바라보았다.",
        { say: "샬럿", face: "normal", act: "sway", text: "(나는 지금 아무 생각도 없는 평범한 소녀……)" },
        { sound: "꾸르르륵", volume: 1 },
        { shake: true },
        "꾸르르르르륵!!!",
        "평범한 소녀의 배에서 평범하지 않은 소리가 났다.",
        { say: "민수", text: "……방금 천둥 쳤어?" },
        { goto: "발표" },
      ],
      발표: [
        { say: "선생님", text: "자, 그럼 이 문제는…… 샬럿! 나와서 풀어 볼래?" },
        { act: "charlotte", motion: "jolt" },
        { say: "샬럿", face: "shy", text: "(지, 지금……?!)" },
        "일어나는 순간이 가장 위험하다. 모든 방구 전문가가 아는 사실이다.",
        { choice: [
          { text: "아주아주 천천히 일어난다", goto: "천천히", set: { 방구: +15 } },
          { text: "벌떡 일어난다", goto: "벌떡" },
          { text: "배가 아프다고 한다", goto: "배아파" },
        ] },
      ],
      천천히: [
        { act: "charlotte", motion: "up" },
        "샬럿은 슬로모션처럼 천천히, 아주 천천히 일어났다.",
        { say: "선생님", text: "……샬럿? 오늘 안에 나올 수 있지?" },
        "반 아이들이 킥킥 웃었다. 그래도 아무 소리도 새지 않았다.",
        { act: "charlotte", motion: "reset" },
        { goto: "종" },
      ],
      벌떡: [
        { act: "charlotte", motion: "hop" },
        "샬럿이 벌떡 일어난 순간——",
        { signal: "뿡" },
        "뿡.",
        "작지만, 분명한 소리였다.",
        { say: "샬럿", face: "shy", act: "jolt", text: "……의자! 의자가 낸 소리야! 이 의자 원래 이래!" },
        { say: "민수", text: "아, 응…… 그 의자 원래 그렇지……" },
        "민수의 눈이 묘하게 따뜻했다.",
        { set: { 방구: -10 } },
        { goto: "종" },
      ],
      배아파: [
        { say: "샬럿", face: "pout", text: "선생님…… 배가 좀 아파서요……" },
        { say: "선생님", text: "5분만 있으면 쉬는 시간이니까 조금만 참아라." },
        { say: "샬럿", face: "shy", text: "(그 조금이 문제라고요……!)" },
        { set: { 방구: +10, 의심: +1 } },
        { goto: "종" },
      ],
      종: [
        { sound: "종소리" },
        "딩— 동— 댕— 동—",
        { say: "선생님", text: "자, 쉬는 시간 10분! 6교시 늦지 마라." },
        { say: "샬럿", face: "smile", act: "hop", text: "(지금이야!!)" },
        { bgm: "웅성웅성", volume: 0.25 },
        "쉬는 시간은 10분. 두 군데 정도는 들를 수 있다. 어디서 해결할까?",
        { places: [
          { name: "화장실", icon: "🚻", bg: "화장실", actions: [
            { text: "빈 칸을 찾는다", set: { 방구: +15 }, line: "모든 칸이 꽉 차 있다. 노크 소리만 쓸쓸하게 울린다. 똑똑……", once: true },
            { text: "줄을 선다", set: { 방구: +20 }, line: "줄이 복도 끝까지 이어져 있다. 이러다간 6교시가 끝나겠다." },
          ] },
          { name: "교무실", icon: "🏢", actions: [
            { text: "음악실 열쇠를 빌린다", set: { 음악실열쇠: "=true" }, say: "선생님", line: "음악실? 쉬는 시간에도 연습하다니 기특하구나! 여기 열쇠.", once: true },
            { text: "옥상 열쇠를 빌린다", set: { 의심: +1 }, say: "선생님", line: "옥상은 출입 금지야. ……근데 너 왜 그렇게 다리를 꼬고 서 있니?" },
          ] },
          { name: "음악실", icon: "🎺", if: "음악실열쇠 == true", lock: "lock", actions: [
            { text: "튜바를 힘껏 분다", then: "goto", goto: "엔딩_튜바" },
          ] },
          { name: "옥상", icon: "🌇", if: "방구 < 90", lock: "lock", actions: [
            { text: "바람을 등지고 선다", then: "goto", goto: "엔딩_옥상" },
          ] },
          { name: "복도", icon: "🏃", bg: "복도", actions: [
            { text: "뛰어다니며 기분을 전환한다", set: { 방구: +25 }, line: "역효과다!!! 뱃속이 흔들리면서 상황이 더 나빠졌다!" },
            { text: "반장에게 인사한다", say: "반장", line: "어, 샬럿! 왜 그렇게 엉거주춤 걸어? 다리 다쳤어?", set: { 의심: +1 } },
          ] },
        ], title: "쉬는 시간 10분! 어디서 해결할까?", hint: "🔒 잠긴 곳은 조건이 맞으면 열려요", turns: 2, goto: "6교시" },
      ],
      "6교시": [
        { bgm: "" },
        { bg: "classroom" },
        { sound: "종소리" },
        "딩— 동— 댕— 동— 결국 해결하지 못한 채, 6교시가 시작되었다.",
        { show: "charlotte", face: "pout" },
        { act: "charlotte", motion: "tremble" },
        { say: "샬럿", text: "(괜찮아…… 한 시간만…… 한 시간만 버티면……)" },
        { set: { 방구: +10 } },
        { if: "방구 >= 75", goto: "엔딩_누명", else: "엔딩_생존" },
      ],

      // 엔딩 -------------------------------------------------------------
      엔딩_튜바: [
        { bgm: "" },
        { sound: "문열기" },
        "음악실 문을 잠그고, 샬럿은 커다란 튜바를 품에 안았다.",
        { say: "샬럿", face: "smile", text: "(하나, 둘, 셋……!)" },
        { sound: "뿌우웅", volume: 1 },
        { shake: true },
        "뿌——우——웅——!!!",
        "웅장한 튜바 소리가 학교 전체에 울려 퍼졌다. 그 안에 무엇이 섞여 있었는지는 아무도 모른다.",
        { say: "선생님", text: "(교무실에서) 오…… 샬럿, 튜바 실력이 엄청 늘었는데?" },
        { cg: "창가", particles: "sparkle", mode: "spread", x: 50, y: 40 },
        { say: "샬럿", text: "……완벽한 범죄였어." },
        { cg: "" },
        { end: "🎺 완전범죄의 오후" },
      ],
      엔딩_옥상: [
        { bgm: "" },
        { sound: "문열기" },
        "옥상 문을 열자 시원한 바람이 불어왔다.",
        { say: "샬럿", face: "smile", text: "바람아, 나를 도와줘……!" },
        { sound: "뿌붕", volume: 0.9 },
        { particles: "방구구름", mode: "spread", x: 45, y: 80, dir: 90, spread: 40 },
        "바람이 모든 것을 멀리멀리 실어 갔다.",
        "……그날 오후, 옆 동네 비둘기 세 마리가 갑자기 날아오르다 휘청거렸다는 소문이 돌았다.",
        { particles: "off" },
        { say: "샬럿", face: "shy", text: "미안해, 비둘기들아……" },
        { end: "🌇 바람과 함께 사라지다" },
      ],
      엔딩_생존: [
        "6교시 내내 샬럿은 조각상처럼 움직이지 않았다.",
        { act: "charlotte", motion: "stop" },
        { cg: "벽에기대기" },
        "종이 울리고 모두가 나간 교실. 샬럿은 벽에 기대 길고 긴 숨을 내쉬었다.",
        { cg: "" },
        { say: "선생님", text: "샬럿, 오늘따라 자세가 아주 바르구나!" },
        "종이 울리자마자 샬럿은 바람처럼 화장실로 달려갔다.",
        { say: "샬럿", face: "smile", text: "(이겼다…… 나는 오늘, 나 자신을 이겼어.)" },
        { if: "의심 >= 2", goto: "엔딩_생존_의심", else: "엔딩_생존_끝" },
      ],
      엔딩_생존_의심: [
        { say: "민수", text: "근데 샬럿, 아까 그 의자 소리 말이야……" },
        { say: "샬럿", face: "pout", act: "shake", text: "아무 일도 없었어. 알았지?" },
        { end: "😅 아무 일도 없었다 (아마도)" },
      ],
      엔딩_생존_끝: [
        { end: "🏆 인내의 여왕" },
      ],
      엔딩_누명: [
        "더는 무리였다. 아주 조용히, 소리 없이…… 새어 나왔다.",
        { sound: "피시식", volume: 0.5 },
        { particles: "방구구름", mode: "spread", x: 50, y: 85 },
        "그리고 30초 뒤. 교실에 정체불명의 냄새가 퍼지기 시작했다.",
        { say: "반장", text: "윽, 이게 무슨 냄새야?!" },
        { say: "민수", text: "……어? 왜 다들 나를 봐?" },
        "모두의 시선이 민수에게 꽂혔다. 민수는 억울한 얼굴로 고개를 저었다.",
        { say: "샬럿", face: "shy", act: "down", text: "(미안해, 민수야…… 이 은혜는 꼭 갚을게……)" },
        { particles: "off" },
        { end: "🙏 민수의 억울한 하루" },
      ],
      엔딩_대폭발: [
        { bgm: "" },
        { bg: "classroom", instant: true },
        { particles: "off" },
        "더 이상은…… 무리였다.",
        { act: "charlotte", motion: "shiver" },
        { say: "샬럿", face: "shy", text: "아, 안 돼…… 안 돼애애——!!" },
        { sound: "뿌우웅", volume: 1 },
        { shake: true },
        { flash: "#e8f08a" },
        { cg: "창가", speed: "fast" },
        { particles: "방구구름", mode: "burst", x: 50, y: 80, amount: 3 },
        { particles: "smoke", mode: "spread", color: "#c8d46b", x: 50, y: 85 },
        "뿌——————웅!!!!!",
        "교실 창문이 흔들렸다. 칠판 지우개가 떨어졌다. 선생님의 안경이 살짝 기울어졌다.",
        { cg: "" },
        { act: "charlotte", motion: "stop" },
        "……",
        "정적.",
        { say: "선생님", text: "……자. 창문 좀 열자." },
        { cg: "엎드리기" },
        { say: "샬럿", text: "……오늘 일은 아무한테도 말하지 마." },
        { cg: "" },
        { particles: "off" },
        { end: "💥 전설이 된 날" },
      ],
    },
  },
});
