// Wolf RPG 변수 호출값(Variable Call Value) 해석
// 0~999999: 상수 / 1000000+: 각종 변수 참조
const KEYS = {
  OK: 1, CANCEL: 2, SUB: 3, // 키 입력 결과 (기본 키) - 추정값
};
export { KEYS };

export class Vars {
  constructor() {
    this.normal = new Map();   // 2000000+
    this.spare = new Map();    // 2100000~2999999 : key = 변수호출값 그대로
    this.str = new Map();      // 3000000+ 문자열 변수
    this.sys = new Map();      // 9000000+
    this.sysStr = new Map();   // 9900000+
    this.mapSelf = new Map();  // `${mapId}:${evId}` -> Int32Array(10)
    this.ceSelf = new Map();   // ceId -> Array(100) (숫자/문자 혼용)
  }
  toJSON() {
    const o = (m) => [...m.entries()];
    return {
      normal: o(this.normal), spare: o(this.spare), str: o(this.str), sys: o(this.sys), sysStr: o(this.sysStr),
      mapSelf: [...this.mapSelf.entries()].map(([k, v]) => [k, [...v]]),
      ceSelf: o(this.ceSelf),
    };
  }
  static fromJSON(j) {
    const v = new Vars();
    v.normal = new Map(j.normal); v.spare = new Map(j.spare); v.str = new Map(j.str);
    v.sys = new Map(j.sys); v.sysStr = new Map(j.sysStr);
    v.mapSelf = new Map(j.mapSelf.map(([k, a]) => [k, Int32Array.from(a)]));
    v.ceSelf = new Map(j.ceSelf);
    return v;
  }
  selfOf(mapId, evId) {
    const k = `${mapId}:${evId}`;
    let a = this.mapSelf.get(k);
    if (!a) { a = new Int32Array(10); this.mapSelf.set(k, a); }
    return a;
  }
  cselfOf(ceId) {
    let a = this.ceSelf.get(ceId);
    if (!a) { a = new Array(100).fill(0); for (let i = 5; i <= 9; i++) a[i] = ''; this.ceSelf.set(ceId, a); }
    return a;
  }
}

/**
 * ctx: { game, mapId, evId, ceId }
 * 반환: { kind, get(), set(v) } 형태의 참조 객체 또는 null(상수)
 */
export function ref(game, ctx, code) {
  const V = game.vars;
  const c = code | 0;
  if (c >= 1000000000) return dbRef(game, c);
  if (c >= 15000000 && c < 16000000) { // 다른 커먼 이벤트의 셀프 변수
    const ce = Math.floor((c - 15000000) / 100), i = (c - 15000000) % 100;
    const a = V.cselfOf(ce);
    return { kind: (i >= 5 && i <= 9) ? 'str' : 'num', get: () => a[i], set: (v) => { a[i] = v; } };
  }
  if (c >= 9900000 && c < 10000000) { const i = c - 9900000; return { kind: 'str', get: () => V.sysStr.get(i) ?? '', set: (v) => V.sysStr.set(i, String(v)) }; }
  if (c >= 9180000 && c < 9200000) {
    const info = (c - 9180000) % 100;
    const target = c >= 9190000 ? game.findEvent(ctx.evId) : game.hero;
    return { kind: 'num', get: () => game.charInfo(target, info), set: () => {} };
  }
  if (c >= 9100000 && c < 9180000) {
    const ev = Math.floor((c - 9100000) / 100), info = (c - 9100000) % 100;
    return { kind: 'num', get: () => game.charInfo(game.findEvent(ev), info), set: () => {} };
  }
  if (c >= 9000000 && c < 9100000) { const i = c - 9000000; return { kind: 'num', get: () => game.getSys(i), set: (v) => V.sys.set(i, v | 0) }; }
  if (c >= 8000000 && c < 9000000) { const n = c - 8000000; return { kind: 'num', get: () => Math.floor(Math.random() * (n + 1)), set: () => {} }; }
  if (c >= 3000000 && c < 4000000) { const i = c - 3000000; return { kind: 'str', get: () => V.str.get(i) ?? '', set: (v) => V.str.set(i, String(v)) }; }
  if (c >= 2100000 && c < 3000000) return { kind: 'num', get: () => V.spare.get(c) ?? 0, set: (v) => V.spare.set(c, v | 0) };
  if (c >= 2000000 && c < 2100000) { const i = c - 2000000; return { kind: 'num', get: () => V.normal.get(i) ?? 0, set: (v) => V.normal.set(i, v | 0) }; }
  if (c >= 1600000 && c < 1700000) {
    const i = c - 1600000;
    const a = V.cselfOf(ctx.ceId ?? -1);
    return { kind: (i >= 5 && i <= 9) ? 'str' : 'num', get: () => a[i], set: (v) => { a[i] = (i >= 5 && i <= 9) ? String(v) : v | 0; } };
  }
  if (c >= 1100000 && c < 1100010) {
    const a = V.selfOf(ctx.mapId, ctx.evId ?? -1), i = c - 1100000;
    return { kind: 'num', get: () => a[i], set: (v) => { a[i] = v | 0; } };
  }
  if (c >= 1000000 && c < 1100000) {
    const ev = Math.floor((c - 1000000) / 10), i = (c - 1000000) % 10;
    const a = V.selfOf(ctx.mapId, ev);
    return { kind: 'num', get: () => a[i], set: (v) => { a[i] = v | 0; } };
  }
  return null;
}

function dbRef(game, c) {
  let base, db;
  if (c >= 1300000000) { base = 1300000000; db = game.sdb; }
  else if (c >= 1100000000) { base = 1100000000; db = game.cdb; }
  else { base = 1000000000; db = game.udb; }
  const rem = c - base;
  const t = Math.floor(rem / 100000), d = Math.floor((rem % 100000) / 100), f = rem % 100;
  return {
    kind: dbFieldIsStr(db, t, f) ? 'str' : 'num',
    get: () => dbGet(db, t, d, f),
    set: (v) => dbSet(db, t, d, f, v),
  };
}

export function dbFieldIsStr(db, t, f) { return !!db?.types[t]?.fields[f]?.isStr; }
export function dbGet(db, t, d, f) {
  const type = db?.types[t]; if (!type) return 0;
  const field = type.fields[f]; const row = type.data[d];
  if (!field || !row) return field?.isStr ? '' : 0;
  return field.isStr ? (row.strs[field.slot] ?? '') : (row.ints[field.slot] ?? 0);
}
export function dbSet(db, t, d, f, v) {
  const type = db?.types[t]; if (!type) return;
  const field = type.fields[f]; if (!field) return;
  while (type.data.length <= d) type.data.push({ name: '', ints: [], strs: [] });
  const row = type.data[d];
  if (field.isStr) row.strs[field.slot] = String(v); else row.ints[field.slot] = v | 0;
}

/** 값 읽기: 상수면 그대로, 참조면 값 */
export function val(game, ctx, code) {
  const r = ref(game, ctx, code);
  return r ? r.get() : code | 0;
}
export function num(game, ctx, code) {
  const v = val(game, ctx, code);
  return typeof v === 'number' ? v : (parseInt(v, 10) || 0);
}
