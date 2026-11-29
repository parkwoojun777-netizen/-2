// 데모 게임 생성: node tools/make-sample.mjs  →  sample/wolf-demo.zip
import fs from 'node:fs';
import path from 'node:path';
import { writeMap, writeCommonEvents, writeDatabase, writeGameDat, writeTilesets, png, zip } from './wolfwriter.mjs';

const T = 16;
const files = [];
const add = (name, data) => files.push({ name: `WolfDemo/Data/${name}`, data });

// ---------- 그래픽 ----------
const noise = (x, y, s = 1) => ((Math.sin(x * 12.9898 + y * 78.233 + s) * 43758.5453) % 1 + 1) % 1;
function tilePixel(id, x, y) {
  switch (id) {
    case 0: return [0, 0, 0, 0];
    case 1: { const n = noise(x, y) * 30; return [60 + n, 140 + n, 60, 255]; }             // 풀
    case 2: { const n = noise(x, y, 2) * 25; return [170 + n, 135 + n, 90, 255]; }         // 흙길
    case 3: { const edge = x % 8 === 0 || y % 8 === 0 || (y % 16 >= 8 && x % 8 === 4); return edge ? [70, 70, 80, 255] : [130, 130, 145, 255]; } // 돌벽
    case 4: { const d = Math.hypot(x - 7.5, y - 6); if (d < 6) return [30, 100 + noise(x, y) * 40, 40, 255]; if (x >= 6 && x <= 9 && y > 10) return [100, 70, 40, 255]; return [0, 0, 0, 0]; } // 나무
    case 5: { const f = (x % 6 === 2 && y % 6 === 2); const n = noise(x, y) * 30; return f ? [240, 90, 120, 255] : [60 + n, 140 + n, 60, 255]; } // 꽃
    case 6: { return y < 8 ? [150, 60, 50, 255] : [120, 50, 40, 255]; }                      // 지붕(위층 표시)
    case 7: { return (x > 2 && x < 13 && y > 3 && y < 12) ? (y === 4 || y === 11 || x === 3 || x === 12 ? [90, 60, 30, 255] : [200, 170, 110, 255]) : [0, 0, 0, 0]; } // 표지판
    case 8: { const n = noise(x, y, 3) * 20; return [60 + n, 55 + n, 60 + n, 255]; }         // 동굴 바닥
    case 9: { const n = noise(x, y, 4) * 30; return [30 + n, 25 + n, 35, 255]; }             // 동굴 벽
    case 10: { const d = Math.hypot(x - 7.5, y - 7.5); return d < 7 ? [20 + d * 10, 20 + d * 5, 80 + d * 20, 255] : [0, 0, 0, 0]; } // 워프
    default: return [255, 0, 255, 255];
  }
}
add('MapChip/base.png', png(8 * T, 2 * T, (x, y) => tilePixel(Math.floor(y / T) * 8 + Math.floor(x / T), x % T, y % T)));
// 오토타일(물): 1칩 폭 × 5행. 행0=단독, 1=십자(내부 모서리), 2=세로 경계, 3=가로 경계, 4=내부
add('MapChip/water.png', png(T * 2, T * 5, (x, y) => {
  const row = Math.floor(y / T), lx = x % T, ly = y % T, frame = Math.floor(x / T);
  const wave = (Math.sin((lx + ly + frame * 4) * 0.8) + 1) * 15;
  const deep = [40, 90 + wave, 200, 255], shore = [200, 220, 240, 255];
  const edgeH = lx < 2 || lx > T - 3, edgeV = ly < 2 || ly > T - 3;
  if (row === 0 && (edgeH || edgeV)) return shore;
  if (row === 2 && edgeH) return shore;
  if (row === 3 && edgeV) return shore;
  if (row === 1 && ((lx < 2 && ly < 2) || (lx > T - 3 && ly < 2) || (lx < 2 && ly > T - 3) || (lx > T - 3 && ly > T - 3))) return shore;
  return deep;
}));
function charSheet(body, hair) {
  const cw = 16, ch = 24;
  return png(cw * 3, ch * 4, (x, y) => {
    const col = Math.floor(x / cw), row = Math.floor(y / ch), lx = x % cw, ly = y % ch;
    const leg = col === 0 ? -1 : col === 2 ? 1 : 0;
    if (ly >= 3 && ly < 11 && lx >= 4 && lx < 12) { // 머리
      if (ly < 6 || (row === 3)) return hair;
      if (row === 0 && ly === 7 && (lx === 6 || lx === 9)) return [20, 20, 20, 255];
      if (row === 1 && ly === 7 && lx === 5) return [20, 20, 20, 255];
      if (row === 2 && ly === 7 && lx === 10) return [20, 20, 20, 255];
      return [250, 210, 170, 255];
    }
    if (ly >= 11 && ly < 19 && lx >= 3 && lx < 13) return body;
    if (ly >= 19 && ly < 23 && ((lx >= 4 + leg && lx < 7 + leg) || (lx >= 9 - leg && lx < 12 - leg))) return [60, 50, 40, 255];
    return [0, 0, 0, 0];
  });
}
add('CharaChip/hero.png', charSheet([50, 90, 200, 255], [90, 50, 20, 255]));
add('CharaChip/elder.png', charSheet([120, 60, 140, 255], [220, 220, 220, 255]));
add('CharaChip/girl.png', charSheet([220, 90, 110, 255], [240, 200, 60, 255]));
add('CharaChip/cat.png', png(48, 96, (x, y) => {
  const lx = x % 16, ly = y % 24;
  return (ly > 12 && ly < 22 && lx > 2 && lx < 14) || (ly > 8 && ly <= 12 && (lx === 4 || lx === 5 || lx === 10 || lx === 11)) ? [240, 160, 60, 255] : [0, 0, 0, 0];
}));
add('Picture/title.png', png(200, 40, (x, y) => (x < 2 || y < 2 || x > 197 || y > 37 ? [255, 220, 120, 255] : [20, 20, 40, 200])));

// ---------- 타일셋 ----------
const flags = new Array(16 + 16).fill(0);
flags[1] = 0x0F;          // 오토타일1(물) 통행 불가
flags[16 + 3] = 0x0F;     // 돌벽
flags[16 + 4] = 0x0F;     // 나무
flags[16 + 6] = 0x10;     // 지붕: 캐릭터 위에 표시
flags[16 + 7] = 0x0F;     // 표지판
flags[16 + 9] = 0x0F;     // 동굴 벽
add('BasicData/TileSetData.dat', writeTilesets([{ name: '기본', baseChip: 'MapChip/base.png', autoTiles: ['MapChip/water.png'], flags }]));

// ---------- 맵 ----------
function makeTiles(w, h, fn) {
  const t = new Array(w * h * 3).fill(0);
  for (let x = 0; x < w; x++) for (let y = 0; y < h; y++) {
    const [a, b, c] = fn(x, y);
    t[0 * w * h + x * h + y] = a || 0; t[1 * w * h + x * h + y] = b || 0; t[2 * w * h + x * h + y] = c || 0;
  }
  return t;
}
const VW = 26, VH = 20;
const pond = (x, y) => x >= 16 && x <= 21 && y >= 10 && y <= 14;
function waterPattern(x, y) {
  const n = (dx, dy) => pond(x + dx, y + dy);
  const q = (vx, vy) => { // 각 사분면: 수평 이웃 vx, 수직 이웃 vy
    const h = n(vx, 0), v = n(0, vy), d = n(vx, vy);
    if (h && v && d) return 4; if (h && v) return 1; if (h) return 3; if (v) return 2; return 0;
  };
  return 100000 + q(-1, -1) * 1000 + q(1, -1) * 100 + q(-1, 1) * 10 + q(1, 1);
}
const village = makeTiles(VW, VH, (x, y) => {
  const border = x === 0 || y === 0 || x === VW - 1 || y === VH - 1;
  let base = (x === 12 || y === 8) ? 2 : ((x * 7 + y * 3) % 11 === 0 ? 5 : 1);
  if (pond(x, y)) base = waterPattern(x, y);
  let l1 = 0;
  if (border && !(x === 12 && y === VH - 1)) l1 = 3;
  if (!border && !pond(x, y) && x !== 12 && y !== 8 && ((x + y * 5) % 13 === 0) && y > 2) l1 = 4;
  const l2 = (x >= 3 && x <= 6 && y === 3) ? 6 : 0;
  return [base, l1, l2];
});
const V = 2000000; // 일반 변수 0
const villageEvents = [
  { id: 0, name: '촌장', x: 8, y: 6, pages: [{ graphic: 'CharaChip/elder.png', commands: [
    { code: 101, strs: ['안녕하세요! 여기는 \\c[4]Wolf Mobile Player\\c[0] 데모 마을입니다.\n방향 패드로 움직이고 A 버튼으로 대화하세요.'] },
    { code: 102, args: [2], strs: ['변수 테스트', '커먼 이벤트 호출', '괜찮아요'] },
    { code: 401, args: [1], indent: 0 },
    { code: 121, args: [V, 1, 0, 0x0100], indent: 1 },
    { code: 101, strs: ['대화 횟수 변수가 1 증가했습니다. 현재: \\v[0]'], indent: 1 },
    { code: 111, args: [0x11, V, 3, 1], indent: 1 },
    { code: 401, args: [1], indent: 1 },
    { code: 101, strs: ['3번 이상 대화했네요! 오른쪽 소녀의 대사가 바뀌었을 거예요.'], indent: 2 },
    { code: 420, indent: 1 },
    { code: 101, strs: ['3번 대화하면 무언가 바뀝니다.'], indent: 2 },
    { code: 499, indent: 1 },
    { code: 401, args: [2], indent: 0 },
    { code: 210, args: [500000, 1, 42], indent: 1 },
    { code: 401, args: [3], indent: 0 },
    { code: 101, strs: ['또 봐요!'], indent: 1 },
    { code: 499, indent: 0 },
  ] }] },
  { id: 1, name: '소녀', x: 14, y: 6, pages: [
    { graphic: 'CharaChip/girl.png', commands: [{ code: 101, strs: ['촌장님과 세 번 이야기해 보세요.'] }] },
    { graphic: 'CharaChip/girl.png', conditions: [{ op: 0x11, variable: V, value: 3 }], commands: [
      { code: 101, strs: ['페이지 조건 테스트 성공! (변수0 ≥ 3)'] },
      { code: 179, args: [3] },
      { code: 121, args: [V + 1, 10, 0, 0x0100], indent: 1 },
      { code: 498 },
      { code: 101, strs: ['루프로 변수1에 10을 3번 더했습니다: \\v[1]'] },
    ] },
  ] },
  { id: 2, name: '표지판', x: 13, y: 9, pages: [{ chip: 7, commands: [{ code: 101, strs: ['↓ 남쪽: 동굴\n← 서쪽: 지붕 아래를 지나가 보세요'] }] }] },
  { id: 3, name: '고양이', x: 6, y: 13, pages: [{ graphic: 'CharaChip/cat.png', moveType: 2, speed: 2, freq: 3, commands: [{ code: 101, strs: ['야옹~'] }] }] },
  { id: 4, name: '워프', x: 12, y: VH - 1, pages: [{ chip: 10, trigger: 3, flags: 0x08, commands: [
    { code: 130, args: [-2, 1, 7, 2, 0] },
  ] }] },
];
add('MapData/Village.mps', writeMap({ width: VW, height: VH, tiles: village, events: villageEvents }));

const CW = 15, CH = 12;
const cave = makeTiles(CW, CH, (x, y) => [8, (x === 0 || y === 0 || x === CW - 1 || y === CH - 1) && !(x === 7 && y === 0) ? 9 : 0, 0]);
add('MapData/Cave.mps', writeMap({ width: CW, height: CH, tiles: cave, events: [
  { id: 0, name: '출구', x: 7, y: 0, pages: [{ chip: 10, trigger: 3, flags: 0x08, commands: [{ code: 130, args: [-2, 0, 12, VH - 2, 0] }] }] },
  { id: 1, name: '보물', x: 7, y: 7, pages: [
    { chip: 7, commands: [
      { code: 101, strs: ['상자를 열었다! 동굴 보물을 얻었다.'] },
      { code: 121, args: [1100000, 1, 0, 0] },
    ] },
    { chip: 0, conditions: [{ op: 0x12, variable: 1100000, value: 1 }], commands: [] },
  ] },
] }));

// ---------- 커먼 이벤트 ----------
add('BasicData/CommonEvent.dat', writeCommonEvents([
  { name: '인자 테스트', commands: [{ code: 101, strs: ['커먼 이벤트가 호출되었습니다.\n전달된 인자 = \\cself[0]'] }] },
]));

// ---------- 데이터베이스 ----------
const sys = writeDatabase([
  { name: 'マップ設定', fields: [{ name: 'ファイル名', isStr: true }], data: [
    { name: '마을', ints: [], strs: ['MapData/Village.mps'] }, { name: '동굴', ints: [], strs: ['MapData/Cave.mps'] }] },
  { name: 'システム設定', fields: [{ name: '値', isStr: false }], data: [
    { name: '開始マップ', ints: [0], strs: [] }, { name: '開始X', ints: [10], strs: [] }, { name: '開始Y', ints: [8], strs: [] }] },
]);
add('BasicData/SysDatabase.project', sys.project); add('BasicData/SysDatabase.dat', sys.dat);
const udb = writeDatabase([{ name: '主人公', fields: [{ name: 'HP', isStr: false }, { name: '名前', isStr: true }], data: [{ name: 'hero', ints: [100], strs: ['용사'] }] }]);
add('BasicData/DataBase.project', udb.project); add('BasicData/DataBase.dat', udb.dat);
const cdb = writeDatabase([{ name: '可変', fields: [{ name: 'v', isStr: false }], data: [{ name: 'a', ints: [7], strs: [] }] }]);
add('BasicData/CDataBase.project', cdb.project); add('BasicData/CDataBase.dat', cdb.dat);
add('Game.dat', writeGameDat({ title: 'Wolf Mobile Demo', defaultPC: 'CharaChip/hero.png' }));

const out = path.resolve('sample');
fs.mkdirSync(out, { recursive: true });
fs.writeFileSync(path.join(out, 'wolf-demo.zip'), zip(files));
// 테스트용 폴더 형태도 출력
const dir = process.argv[2];
if (dir) for (const f of files) { const p = path.join(dir, f.name); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, f.data); }
console.log(`sample/wolf-demo.zip (${files.length} files)`);
