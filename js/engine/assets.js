// 이미지 로더: Wolf 규칙(256색 이미지의 팔레트 0번 = 투명색) 적용
function pngColorKey(u8) {
  if (u8[0] !== 0x89 || u8[1] !== 0x50) return null;
  let p = 8, colorType = -1, plte = null, trns = false;
  const dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength);
  while (p + 8 <= u8.length) {
    const len = dv.getUint32(p);
    const type = String.fromCharCode(u8[p + 4], u8[p + 5], u8[p + 6], u8[p + 7]);
    if (type === 'IHDR') colorType = u8[p + 8 + 9];
    else if (type === 'PLTE') plte = [u8[p + 8], u8[p + 9], u8[p + 10]];
    else if (type === 'tRNS') trns = true;
    else if (type === 'IDAT' || type === 'IEND') break;
    p += 12 + len;
  }
  if (colorType === 3 && plte && !trns) return plte;
  return null;
}
function bmpColorKey(u8) {
  if (u8[0] !== 0x42 || u8[1] !== 0x4D) return null;
  const dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength);
  const hdr = dv.getUint32(14, true);
  const bpp = dv.getUint16(28, true);
  if (bpp > 8) return null;
  const pal = 14 + hdr;
  return [u8[pal + 2], u8[pal + 1], u8[pal]];
}

export class Assets {
  constructor(vfs) {
    this.vfs = vfs;
    this.cache = new Map();
    this.missing = new Set();
  }
  /** 이미지 → canvas (없으면 null) */
  image(path) {
    if (!path) return Promise.resolve(null);
    const key = path.toLowerCase();
    if (!this.cache.has(key)) this.cache.set(key, this.load(path).catch((e) => { console.warn(e); this.missing.add(path); return null; }));
    return this.cache.get(key);
  }
  /** 동기 조회 (로드 완료된 것만) */
  peek(path) {
    const e = this.cache.get((path || '').toLowerCase());
    return e && e.done ? e.value : null;
  }
  async load(path) {
    if (!this.vfs.has(path)) { this.missing.add(path); return null; }
    const bytes = await this.vfs.read(path);
    const key = pngColorKey(bytes) || bmpColorKey(bytes);
    const url = await this.vfs.url(path);
    const img = await new Promise((res, rej) => {
      const im = new Image();
      im.onload = () => res(im);
      im.onerror = () => rej(new Error(`이미지 디코드 실패: ${path}`));
      im.src = url;
    });
    const c = document.createElement('canvas');
    c.width = img.naturalWidth; c.height = img.naturalHeight;
    const g = c.getContext('2d');
    g.drawImage(img, 0, 0);
    if (key) {
      const d = g.getImageData(0, 0, c.width, c.height);
      const px = d.data;
      for (let i = 0; i < px.length; i += 4) {
        if (px[i] === key[0] && px[i + 1] === key[1] && px[i + 2] === key[2]) px[i + 3] = 0;
      }
      g.putImageData(d, 0, 0);
    }
    return c;
  }
  /** 캐시에 즉시 접근 가능하도록 래핑 */
  track(path) {
    const key = (path || '').toLowerCase();
    const p = this.image(path);
    if (!p.tracked) {
      p.tracked = true;
      p.then((v) => { p.done = true; p.value = v; });
    }
    return p;
  }
}

export class Audio2 {
  constructor(vfs, game) {
    this.vfs = vfs; this.game = game;
    this.bgm = null; this.bgs = null;
    this.enabled = true;
    this.volume = 0.8;
  }
  async play(type, file, vol = 100) {
    if (!this.enabled || !file) return;
    const url = await this.vfs.url(file);
    if (!url) { this.game.log(`사운드 없음: ${file}`); return; }
    if (/\.midi?$/i.test(file)) { this.game.log(`MIDI 재생 미지원: ${file}`); return; }
    const a = new Audio(url);
    a.volume = Math.max(0, Math.min(1, (vol / 100) * this.volume));
    if (type === 0 || type === 1) {
      const slot = type === 0 ? 'bgm' : 'bgs';
      if (this[slot] && this[slot]._file === file) return;
      this.stop(type);
      a.loop = true;
      a._file = file;
      this[slot] = a;
    }
    a.play().catch(() => {});
  }
  stop(type) {
    const slot = type === 0 ? 'bgm' : type === 1 ? 'bgs' : null;
    if (slot && this[slot]) { this[slot].pause(); this[slot] = null; }
  }
  stopAll() { this.stop(0); this.stop(1); }
  /** 시스템 DB 의 사운드 리스트에서 번호로 재생 */
  playDB(type, id) {
    const sdb = this.game.sdb;
    if (!sdb) return;
    const re = type === 0 ? /BGM/i : type === 1 ? /BGS/i : /SE|効果音/i;
    const t = sdb.types.find((tp) => re.test(tp.name));
    const row = t?.data[id];
    const file = row?.strs.find((s) => /\.(ogg|mp3|wav|mid)$/i.test(s));
    if (file) this.play(type, file);
  }
}
