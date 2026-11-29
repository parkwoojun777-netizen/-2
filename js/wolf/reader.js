// 바이너리 리더 + Wolf RPG 공통 디코더 (Shift-JIS/UTF-8, LZ4, v2 XOR 암호)
const SJIS = new TextDecoder('shift_jis');
const UTF8 = new TextDecoder('utf-8');

export class Reader {
  constructor(u8, utf8 = false, pos = 0) {
    this.u8 = u8;
    this.dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength);
    this.pos = pos;
    this.utf8 = utf8;
  }
  get length() { return this.u8.length; }
  get remaining() { return this.u8.length - this.pos; }
  eof() { return this.pos >= this.u8.length; }
  need(n) {
    if (this.pos + n > this.u8.length) throw new Error(`EOF: offset 0x${this.pos.toString(16)}에서 ${n}바이트 필요`);
  }
  byte() { this.need(1); return this.u8[this.pos++]; }
  int() { this.need(4); const v = this.dv.getInt32(this.pos, true); this.pos += 4; return v; }
  uint() { this.need(4); const v = this.dv.getUint32(this.pos, true); this.pos += 4; return v; }
  bytes(n) { this.need(n); const b = this.u8.subarray(this.pos, this.pos + n); this.pos += n; return b; }
  str() {
    const n = this.int();
    if (n <= 0 || n > this.remaining) throw new Error(`잘못된 문자열 길이 ${n} @0x${(this.pos - 4).toString(16)}`);
    const b = this.bytes(n);
    const end = b[n - 1] === 0 ? n - 1 : n;
    return decodeText(b.subarray(0, end), this.utf8);
  }
  intArray() { const n = this.int(); const a = new Array(n); for (let i = 0; i < n; i++) a[i] = this.int(); return a; }
  byteArray() { const n = this.int(); return Array.from(this.bytes(n)); }
  verify(arr, label = 'magic') {
    for (let i = 0; i < arr.length; i++) {
      const b = this.byte();
      if (arr[i] !== null && b !== arr[i]) throw new Error(`${label} 불일치 @${this.pos - 1}: ${b} != ${arr[i]}`);
    }
  }
}

export function decodeText(bytes, utf8) {
  return (utf8 ? UTF8 : SJIS).decode(bytes);
}

/** LZ4 block 압축 해제 (Wolf 2.2x+ / 3.x 의 맵·DB·커먼이벤트) */
export function lz4Decompress(src, dstSize) {
  const out = new Uint8Array(dstSize);
  let s = 0, d = 0;
  while (s < src.length) {
    const tok = src[s++];
    let lit = tok >> 4;
    if (lit === 15) { let b; do { b = src[s++]; lit += b; } while (b === 255); }
    out.set(src.subarray(s, s + lit), d); s += lit; d += lit;
    if (s >= src.length) break;
    const off = src[s] | (src[s + 1] << 8); s += 2;
    if (off === 0) throw new Error('LZ4: offset 0');
    let ml = tok & 15;
    if (ml === 15) { let b; do { b = src[s++]; ml += b; } while (b === 255); }
    ml += 4;
    let m = d - off;
    if (m < 0) throw new Error('LZ4: 잘못된 offset');
    for (let i = 0; i < ml; i++) out[d++] = out[m++];
  }
  if (d !== dstSize) throw new Error(`LZ4: 크기 불일치 ${d}/${dstSize}`);
  return out;
}

/** Wolf 형식 압축 블록: [u32 원본크기][u32 압축크기][lz4 데이터] */
export function unpackBlock(u8, offset) {
  const dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength);
  const decSize = dv.getUint32(offset, true);
  const encSize = dv.getUint32(offset + 4, true);
  return lz4Decompress(u8.subarray(offset + 8, offset + 8 + encSize), decSize);
}

/** Wolf 2.x 계열 Game.dat / DB .dat 의 단순 XOR 암호 (헤더 10바이트) */
export function decryptV2(u8, seedIndices) {
  const header = u8.subarray(0, 10);
  const data = u8.slice(10);
  const intervals = [1, 2, 5];
  seedIndices.forEach((idx, s) => {
    let seed = header[idx];
    for (let i = 0; i < data.length; i += intervals[s]) {
      seed = (Math.imul(seed, 0x343FD) + 0x269EC3) >>> 0;
      data[i] ^= (seed >>> 28) & 7;
    }
  });
  return data;
}

/** 프로 버전(3.1+)의 'P' 암호 헤더 감지 */
export function isProEncrypted(u8) {
  return u8.length > 6 && u8[1] === 0x50;
}
