// Wolf RPG Editor 데이터 파일 파서
// 구조 참고: wolftrans(elizagamedev), WolfTL(Sinflower) 의 공개 포맷 분석
import { Reader, unpackBlock, decryptV2, isProEncrypted } from './reader.js';

const WOLF_MAGIC9 = [0x57, 0x00, 0x00, 0x4F, 0x4C, 0x00, 0x46, null, 0x00]; // "W..OL.F?."

export class ProtectedError extends Error {}

function checkPro(u8, name) {
  if (isProEncrypted(u8)) throw new ProtectedError(`${name}: 프로 버전 암호화 파일입니다. 지원하지 않습니다.`);
}

// ---------------- 명령어 / 이동 루트 ----------------
export function readRoute(r) {
  const id = r.byte();
  const n = r.byte();
  const args = [];
  for (let i = 0; i < n; i++) args.push(r.int());
  r.verify([0x01, 0x00], 'route terminator');
  return { id, args };
}

export function readCommand(r, v35) {
  const argc = r.byte() - 1;
  const code = r.int();
  const args = [];
  for (let i = 0; i < argc; i++) args.push(r.int());
  const indent = r.byte();
  const sc = r.byte();
  const strs = [];
  for (let i = 0; i < sc; i++) strs.push(r.str());
  const term = r.byte();
  const cmd = { code, args, indent, strs };
  if (term === 0x01) {
    cmd.moveUnknown = Array.from(r.bytes(5));
    cmd.moveFlags = r.byte();
    const rc = r.int();
    cmd.route = [];
    for (let i = 0; i < rc; i++) cmd.route.push(readRoute(r));
  } else if (term !== 0x00) {
    throw new Error(`명령어 종료 바이트 이상: ${term} (code ${code})`);
  }
  if (v35) { const n = r.byte(); if (n) r.bytes(n); }
  return cmd;
}

function readCommands(r, v35) {
  const n = r.int();
  const list = new Array(n);
  for (let i = 0; i < n; i++) list[i] = readCommand(r, v35);
  return list;
}

// ---------------- 맵 (.mps) ----------------
export function parseMap(u8) {
  checkPro(u8, 'Map');
  if (!(u8[10] === 0x57 && u8[11] === 0x4F && u8[12] === 0x4C && u8[13] === 0x46 && u8[14] === 0x4D))
    throw new Error('MPS 매직 넘버 불일치 (WOLFM)');
  const utf8 = u8[16] === 0x55;
  let r = new Reader(u8, utf8, 20);
  const version = r.int();
  r.byte(); // unknown
  if (version >= 0x65) {
    const data = unpackBlock(u8, 25);
    r = new Reader(data, utf8, 0);
  }
  const memo = r.str();
  const tilesetId = r.int();
  const width = r.int();
  const height = r.int();
  const eventCount = r.int();
  let layers = 3;
  const v35 = version >= 0x67;
  if (v35) { r.int(); layers = r.int(); }
  let tiles = new Int32Array(width * height * layers);
  let readTiles = true;
  if (utf8 && r.remaining >= 4) {
    const save = r.pos;
    if (r.int() === -1) readTiles = false; else r.pos = save;
  }
  if (readTiles && r.remaining > 1) {
    const b = r.bytes(width * height * layers * 4);
    tiles = new Int32Array(b.slice().buffer);
  }
  const events = [];
  let ind;
  while (!r.eof() && (ind = r.byte()) === 0x6F) events.push(readMapEvent(r, v35));
  return { version, memo, tilesetId, width, height, layers, tiles, events, eventCount, utf8 };
}

function readMapEvent(r, v35) {
  r.verify([0x39, 0x30, 0x00, 0x00], 'event magic');
  const ev = { id: r.int(), name: r.str(), x: r.int(), y: r.int(), pages: [] };
  r.int(); // page count
  r.verify([0, 0, 0, 0], 'event magic2');
  let ind;
  while ((ind = r.byte()) === 0x79) ev.pages.push(readPage(r, v35));
  if (ind !== 0x70) throw new Error(`이벤트 페이지 종료 바이트 이상: ${ind}`);
  return ev;
}

function readPage(r, v35) {
  const p = {};
  p.chipGraphic = r.int();
  p.graphic = r.str();
  p.direction = r.byte();
  p.frame = r.byte();
  p.opacity = r.byte();
  p.renderMode = r.byte();
  const c = r.bytes(1 + 4 + 16 + 16);
  const cdv = new DataView(c.buffer, c.byteOffset, c.byteLength);
  p.trigger = c[0];
  p.conditions = [];
  for (let i = 0; i < 4; i++) {
    p.conditions.push({ op: c[1 + i], variable: cdv.getInt32(5 + i * 4, true), value: cdv.getInt32(21 + i * 4, true) });
  }
  const m = r.bytes(4);
  p.moveType = m[0]; p.moveSpeed = m[1]; p.moveFreq = m[2]; p.moveExtra = m[3];
  p.flags = r.byte();
  p.routeFlags = r.byte();
  const rc = r.int();
  p.route = [];
  for (let i = 0; i < rc; i++) p.route.push(readRoute(r));
  p.commands = readCommands(r, v35);
  const features = r.int();
  p.shadow = r.byte();
  p.collisionW = r.byte();
  p.collisionH = r.byte();
  if (features > 3) r.byte();
  const t = r.byte();
  if (t !== 0x7A) throw new Error(`페이지 종료 바이트 이상: ${t}`);
  return p;
}

// ---------------- 커먼 이벤트 (CommonEvent.dat) ----------------
export function parseCommonEvents(u8) {
  checkPro(u8, 'CommonEvent.dat');
  const utf8 = u8[1 + 5] === 0x55;
  let r = new Reader(u8, utf8, 0);
  if (r.byte() !== 0) throw new Error('CommonEvent.dat: 암호화되었거나 형식이 다릅니다');
  r.verify(WOLF_MAGIC9.map((v, i) => (i === 5 ? null : v)), 'CommonEvent magic');
  const version = r.byte();
  let v35 = false;
  if (version === 0x93 || version === 0xCC) {
    v35 = true;
    r = new Reader(unpackBlock(u8, 11), utf8, 0);
  }
  const n = r.int();
  const events = [];
  for (let i = 0; i < n; i++) events.push(readCommonEvent(r, v35));
  return events;
}

function readCommonEvent(r, v35) {
  if (r.byte() !== 0x8E) throw new Error('CommonEvent 헤더 이상');
  const ce = { id: r.int() };
  ce.condVar = r.int();
  const b = r.bytes(7);
  const dv = new DataView(b.buffer, b.byteOffset, 7);
  ce.condRaw = Array.from(b);
  ce.trigger = (b[0] >> 4) & 0x0F; // 0:호출만 1:자동 2:병렬 3:병렬(상시) (추정)
  ce.condOp = b[0] & 0x0F;
  ce.condValue = dv.getInt32(1, true);
  ce.name = r.str();
  ce.commands = readCommands(r, v35);
  ce.memo2 = r.str();
  ce.description = r.str();
  if (r.byte() !== 0x8F) throw new Error('CommonEvent 데이터 표시자 이상');
  const cnt3 = r.int(); for (let i = 0; i < cnt3; i++) r.str();
  const cnt4 = r.int(); r.bytes(cnt4);
  const cnt5 = r.int(); for (let i = 0; i < cnt5; i++) { const k = r.int(); for (let j = 0; j < k; j++) r.str(); }
  const cnt6 = r.int(); for (let i = 0; i < cnt6; i++) { const k = r.int(); for (let j = 0; j < k; j++) r.int(); }
  r.bytes(0x1D);
  ce.cselfNames = [];
  for (let i = 0; i < 100; i++) ce.cselfNames.push(r.str());
  let ind = r.byte();
  if (ind !== 0x91) throw new Error('CommonEvent 0x91 표시자 이상');
  r.str();
  ind = r.byte();
  ce.returnVar = -1;
  if (ind === 0x92) {
    r.str();
    ce.returnVar = r.int();
    if (r.byte() !== 0x92) throw new Error('CommonEvent 0x92 표시자 이상');
  } else if (ind !== 0x91) throw new Error('CommonEvent 종료 표시자 이상');
  return ce;
}

// ---------------- 데이터베이스 (.project + .dat) ----------------
export function parseDatabase(projU8, datU8) {
  checkPro(datU8, 'Database');
  // .project (UTF-8 여부는 .dat 헤더로 판단)
  const projUtf8 = datU8[0] === 0 && datU8[1 + 5] === 0x55;
  const pr = new Reader(projU8, projUtf8, 0);
  const types = [];
  const tcount = pr.int();
  for (let t = 0; t < tcount; t++) {
    const type = { name: pr.str(), fields: [], data: [] };
    const fc = pr.int();
    for (let i = 0; i < fc; i++) type.fields.push({ name: pr.str() });
    const dc = pr.int();
    for (let i = 0; i < dc; i++) type.data.push({ name: pr.str(), ints: [], strs: [] });
    type.description = pr.str();
    const ftl = pr.int();
    for (let i = 0; i < ftl; i++) { const b = pr.byte(); if (type.fields[i]) type.fields[i].type = b; }
    let k = pr.int(); for (let i = 0; i < k; i++) pr.str();
    k = pr.int(); for (let i = 0; i < k; i++) { const n = pr.int(); for (let j = 0; j < n; j++) pr.str(); }
    k = pr.int(); for (let i = 0; i < k; i++) { const n = pr.int(); for (let j = 0; j < n; j++) pr.int(); }
    k = pr.int(); for (let i = 0; i < k; i++) { const v = pr.int(); if (type.fields[i]) type.fields[i].def = v; }
    types.push(type);
  }
  // .dat
  let r;
  if (datU8[0] !== 0) {
    const data = decryptV2(datU8, [0, 3, 9]);
    r = new Reader(data, false, 0);
    r.byte();
  } else {
    const utf8 = datU8[1 + 5] === 0x55;
    r = new Reader(datU8, utf8, 1);
    r.verify(WOLF_MAGIC9.map((v, i) => (i === 5 ? null : v)), 'DB magic');
    const version = r.byte();
    if (version === 0xC4) r = new Reader(unpackBlock(datU8, 11), utf8, 0);
  }
  const n = r.int();
  if (n !== types.length) throw new Error(`DB 타입 수 불일치 ${n} vs ${types.length}`);
  for (const type of types) {
    r.verify([0xFE, 0xFF, 0xFF, 0xFF], 'DB type separator');
    const u1 = r.int();
    const fsize = r.int();
    if (u1 === 0x1D4C0) r.str();
    const infos = [];
    for (let i = 0; i < fsize; i++) infos.push(r.int());
    const dsize = r.int();
    if (type.data.length > dsize) type.data.length = dsize;
    type.fields.length = Math.min(type.fields.length, fsize);
    let ic = 0, sc = 0;
    infos.forEach((info, i) => {
      const isStr = info >= 0x7D0;
      if (!type.fields[i]) type.fields[i] = { name: '' };
      type.fields[i].isStr = isStr;
      type.fields[i].slot = isStr ? sc++ : ic++;
    });
    for (const d of type.data) {
      for (let i = 0; i < ic; i++) d.ints.push(r.int());
      for (let i = 0; i < sc; i++) d.strs.push(r.str());
    }
  }
  return { types };
}

// ---------------- Game.dat ----------------
export function parseGameDat(u8) {
  checkPro(u8, 'Game.dat');
  let r;
  if (u8[0] !== 0) {
    r = new Reader(decryptV2(u8, [0, 8, 6]), false, 0);
  } else {
    r = new Reader(u8, false, 1);
    r.verify(WOLF_MAGIC9.map((v, i) => (i === 5 || i === 7 ? null : v)), 'Game.dat magic');
  }
  const out = { title: '', font: '', defaultPC: '' };
  try {
    r.byteArray();
    const sc = r.int();
    out.title = r.str();
    r.str(); // "0000-0000"
    r.byteArray();
    out.font = r.str();
    for (let i = 0; i < 3; i++) r.str();
    out.defaultPC = r.str();
    if (sc >= 9) out.titlePlus = r.str();
  } catch (e) {
    out.error = String(e.message || e);
  }
  return out;
}

// ---------------- TileSetData.dat (휴리스틱) ----------------
// 공개 문서가 없어 구조를 추정해 읽음: 이름, 기본칩, 오토타일 15개, 태그 배열, 통행 플래그 배열
export function parseTilesets(u8) {
  checkPro(u8, 'TileSetData.dat');
  const utf8 = u8[6] === 0x55;
  try {
    return parseTilesetBody(u8, 11, utf8);
  } catch (e1) {
    try { return parseTilesetBody(unpackBlock(u8, 11), 0, utf8); } catch { throw e1; }
  }
}

function parseTilesetBody(data, start, utf8) {
  const r = new Reader(data, utf8, start);
  const count = r.int();
  if (count < 0 || count > 10000) throw new Error('타일셋 개수 이상');
  const sets = [];
  const readI = (pos) => (pos + 4 <= data.length ? new DataView(data.buffer, data.byteOffset + pos, 4).getInt32(0, true) : -1);
  const plausibleStr = (pos) => {
    const L = readI(pos);
    return L >= 1 && L <= 1024 && pos + 4 + L <= data.length && data[pos + 4 + L - 1] === 0;
  };
  for (let t = 0; t < count; t++) {
    const ts = { name: r.str(), baseChip: r.str(), autoTiles: [] };
    for (let i = 0; i < 15; i++) ts.autoTiles.push(r.str());
    // 태그 배열(byte) + 통행 플래그 배열(int) 위치를 탐색
    let found = null;
    const isLast = t === count - 1;
    outer: for (let a = 0; a <= 2; a++) {
      const p0 = r.pos + a;
      const n = readI(p0);
      if (n < 0 || n > 200000 || p0 + 4 + n > data.length) continue;
      for (let b = 0; b <= 2; b++) {
        const p1 = p0 + 4 + n + b;
        const m = readI(p1);
        if (m < 0 || m > 200000 || p1 + 4 + m * 4 > data.length) continue;
        const end = p1 + 4 + m * 4;
        const ok = isLast ? data.length - end <= 2 : plausibleStr(end);
        if (ok) { found = { p0, n, p1, m, end }; if (n === m) break outer; }
      }
    }
    if (!found) throw new Error(`타일셋 ${t} 해석 실패`);
    ts.tags = Array.from(data.subarray(found.p0 + 4, found.p0 + 4 + found.n));
    ts.flags = [];
    for (let i = 0; i < found.m; i++) ts.flags.push(readI(found.p1 + 4 + i * 4));
    r.pos = found.end;
    sets.push(ts);
  }
  return sets;
}
