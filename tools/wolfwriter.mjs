// 테스트/데모용 Wolf 데이터 파일 작성기 (UTF-8 모드). 파서와 동일한 구조로 기록.
import zlib from 'node:zlib';

export class Writer {
  constructor() { this.parts = []; }
  byte(v) { this.parts.push(Buffer.from([v & 0xFF])); return this; }
  int(v) { const b = Buffer.alloc(4); b.writeInt32LE(v | 0); this.parts.push(b); return this; }
  bytes(arr) { this.parts.push(Buffer.from(arr)); return this; }
  str(s) { const b = Buffer.from(s, 'utf8'); this.int(b.length + 1); this.parts.push(b, Buffer.from([0])); return this; }
  buf() { return Buffer.concat(this.parts); }
}

export function cmd(w, code, args = [], strs = [], indent = 0, route = null) {
  w.byte(args.length + 1).int(code);
  args.forEach((a) => w.int(a));
  w.byte(indent).byte(strs.length);
  strs.forEach((s) => w.str(s));
  if (route) {
    w.byte(1).bytes([0, 0, 0, 0, 0]).byte(route.flags || 0).int(route.list.length);
    route.list.forEach((r) => { w.byte(r.id).byte(r.args.length); r.args.forEach((a) => w.int(a)); w.bytes([1, 0]); });
  } else w.byte(0);
}

/** commands: [{code,args,strs,indent,route}] */
export function writeCommands(w, commands) {
  w.int(commands.length);
  for (const c of commands) cmd(w, c.code, c.args, c.strs, c.indent, c.route);
}

export function writeMap({ tilesetId = 0, width, height, tiles, events }) {
  const w = new Writer();
  w.bytes([0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x57, 0x4F, 0x4C, 0x46, 0x4D, 0x00, 0x55, 0, 0, 0]); // 16번째 0x55 = UTF-8
  w.int(0x64).byte(0x65);
  w.str('').int(tilesetId).int(width).int(height).int(events.length);
  const t = Buffer.alloc(tiles.length * 4);
  tiles.forEach((v, i) => t.writeInt32LE(v, i * 4));
  w.bytes(t);
  for (const ev of events) {
    w.byte(0x6F).bytes([0x39, 0x30, 0, 0]).int(ev.id).str(ev.name || '').int(ev.x).int(ev.y).int(ev.pages.length).int(0);
    for (const p of ev.pages) {
      w.byte(0x79).int(p.chip || 0).str(p.graphic || '').byte(p.direction || 2).byte(1).byte(255).byte(0);
      const conds = p.conditions || [];
      w.byte(p.trigger || 0);
      for (let i = 0; i < 4; i++) w.byte(conds[i]?.op ?? 0);
      for (let i = 0; i < 4; i++) w.int(conds[i]?.variable ?? 0);
      for (let i = 0; i < 4; i++) w.int(conds[i]?.value ?? 0);
      w.bytes([p.moveType || 0, p.speed ?? 3, p.freq ?? 3, 0]).byte(p.flags || 0).byte(0);
      w.int(0); // route
      writeCommands(w, p.commands || []);
      w.int(3).byte(0).byte(0).byte(0).byte(0x7A);
    }
    w.byte(0x70);
  }
  w.byte(0x66);
  return w.buf();
}

export function writeCommonEvents(list) {
  const w = new Writer();
  w.byte(0).bytes([0x57, 0, 0, 0x4F, 0x4C, 0x55, 0x46, 0x43, 0]).byte(0x90);
  w.int(list.length);
  list.forEach((ce, i) => {
    w.byte(0x8E).int(i).int(ce.condVar || 0);
    w.bytes([((ce.trigger || 0) << 4) | (ce.condOp || 0), 0, 0, 0, 0, 0, 0]);
    w.str(ce.name || `CE${i}`);
    writeCommands(w, ce.commands || []);
    w.str('').str('').byte(0x8F);
    w.int(0).int(0).int(0).int(0);
    w.bytes(new Array(0x1D).fill(0));
    for (let k = 0; k < 100; k++) w.str('');
    w.byte(0x91).str('').byte(0x91);
  });
  w.byte(0x90);
  return w.buf();
}

/** types: [{name, fields:[{name,isStr}], data:[{name, ints:[], strs:[]}]}] */
export function writeDatabase(types) {
  const p = new Writer();
  p.int(types.length);
  for (const t of types) {
    p.str(t.name).int(t.fields.length);
    t.fields.forEach((f) => p.str(f.name));
    p.int(t.data.length);
    t.data.forEach((d) => p.str(d.name));
    p.str('');
    p.int(100); for (let i = 0; i < 100; i++) p.byte(0);
    p.int(t.fields.length); t.fields.forEach(() => p.str(''));
    p.int(t.fields.length); t.fields.forEach(() => p.int(0));
    p.int(t.fields.length); t.fields.forEach(() => p.int(0));
    p.int(t.fields.length); t.fields.forEach(() => p.int(0));
  }
  const d = new Writer();
  d.byte(0).bytes([0x57, 0, 0, 0x4F, 0x4C, 0x55, 0x46, 0x4D, 0]).byte(0xC1);
  d.int(types.length);
  for (const t of types) {
    d.bytes([0xFE, 0xFF, 0xFF, 0xFF]).int(0).int(t.fields.length);
    let si = 0, ii = 0;
    t.fields.forEach((f) => d.int(f.isStr ? 0x7D0 + si++ : 0x3E8 + ii++));
    d.int(t.data.length);
    t.data.forEach((row) => { row.ints.forEach((v) => d.int(v)); row.strs.forEach((v) => d.str(v)); });
  }
  d.byte(0xC1);
  return { project: p.buf(), dat: d.buf() };
}

export function writeGameDat({ title, defaultPC }) {
  const w = new Writer();
  w.byte(0).bytes([0x57, 0, 0, 0x4F, 0x4C, 0, 0x46, 0x4D, 0]);
  w.int(0).int(9).str(title).str('0000-0000').int(0).str('').str('').str('').str('').str(defaultPC).str('');
  w.int(0).int(0).int(0).int(0).int(0);
  return w.buf();
}

export function writeTilesets(sets) {
  const w = new Writer();
  w.byte(0).bytes([0x57, 0, 0, 0x4F, 0x4C, 0x55, 0x46, 0x4D, 0]).byte(0xC1);
  w.int(sets.length);
  for (const s of sets) {
    w.str(s.name).str(s.baseChip);
    for (let i = 0; i < 15; i++) w.str(s.autoTiles[i] || '');
    w.int(s.flags.length).bytes(new Array(s.flags.length).fill(0));
    w.int(s.flags.length); s.flags.forEach((f) => w.int(f));
  }
  return w.buf();
}

// ---- 최소 PNG 인코더 (RGBA) ----
const CRC = (() => { const t = new Uint32Array(256); for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; } return t; })();
function crc32(b) { let c = 0xFFFFFFFF; for (const x of b) c = CRC[(c ^ x) & 0xFF] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0; }
function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type), data]);
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(td));
  return Buffer.concat([len, td, crc]);
}
export function png(width, height, pixel) {
  const raw = Buffer.alloc((width * 4 + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (width * 4 + 1)] = 0;
    for (let x = 0; x < width; x++) {
      const [r, g, b, a] = pixel(x, y);
      const o = y * (width * 4 + 1) + 1 + x * 4;
      raw[o] = r; raw[o + 1] = g; raw[o + 2] = b; raw[o + 3] = a;
    }
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4); ihdr[8] = 8; ihdr[9] = 6;
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]), chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

// ---- 무압축 ZIP 작성기 ----
export function zip(files) { // files: [{name, data:Buffer}]
  const locals = [], centrals = [];
  let off = 0;
  for (const f of files) {
    const name = Buffer.from(f.name, 'utf8');
    const crc = crc32(f.data);
    const lh = Buffer.alloc(30);
    lh.writeUInt32LE(0x04034b50, 0); lh.writeUInt16LE(20, 4); lh.writeUInt16LE(0x800, 6); lh.writeUInt16LE(0, 8);
    lh.writeUInt32LE(crc, 14); lh.writeUInt32LE(f.data.length, 18); lh.writeUInt32LE(f.data.length, 22); lh.writeUInt16LE(name.length, 26);
    const ch = Buffer.alloc(46);
    ch.writeUInt32LE(0x02014b50, 0); ch.writeUInt16LE(20, 4); ch.writeUInt16LE(20, 6); ch.writeUInt16LE(0x800, 8);
    ch.writeUInt32LE(crc, 16); ch.writeUInt32LE(f.data.length, 20); ch.writeUInt32LE(f.data.length, 24); ch.writeUInt16LE(name.length, 28);
    ch.writeUInt32LE(off, 42);
    locals.push(lh, name, f.data);
    centrals.push(ch, name);
    off += 30 + name.length + f.data.length;
  }
  const cd = Buffer.concat(centrals);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(files.length, 8); end.writeUInt16LE(files.length, 10);
  end.writeUInt32LE(cd.length, 12); end.writeUInt32LE(off, 16);
  return Buffer.concat([...locals, cd, end]);
}
