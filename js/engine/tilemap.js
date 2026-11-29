// 타일맵 렌더링 (기본 칩 + 오토타일) 및 통행 판정
// 타일 값: 0~99999 = 기본 칩 번호(8열), 100000 이상 = 오토타일 (번호*100000 + 4분할 패턴 4자리)
const CHUNK = 16; // 청크 크기(타일)
const FLAG_ABOVE = 0x10; // ☆ 캐릭터보다 위에 표시 (추정)

export class Tilemap {
  constructor(game) {
    this.game = game;
    this.map = null;
    this.tileset = null;
    this.base = null;
    this.autos = [];
    this.ts = 16;
    this.chunks = new Map();
    this.animFrame = 0;
  }

  async setup(map, tileset) {
    this.map = map;
    this.tileset = tileset;
    this.chunks.clear();
    const A = this.game.assets;
    this.base = tileset ? await A.image(tileset.baseChip) : null;
    this.autos = tileset ? await Promise.all(tileset.autoTiles.map((f) => (f ? A.image(f) : null))) : [];
    if (this.base) this.ts = Math.max(8, Math.round(this.base.width / 8));
    this.animated = this.autos.some((im) => im && im.width >= this.ts * 2);
  }

  tile(layer, x, y) {
    const m = this.map;
    return m.tiles[layer * m.width * m.height + x * m.height + y] | 0;
  }
  setTile(layer, x, y, v) {
    const m = this.map;
    m.tiles[layer * m.width * m.height + x * m.height + y] = v;
    const k = `${Math.floor(x / CHUNK)},${Math.floor(y / CHUNK)}`;
    this.chunks.delete(`${k},0`); this.chunks.delete(`${k},1`);
  }

  flagOf(v) {
    const fl = this.tileset?.flags;
    if (!fl) return 0;
    if (v >= 100000) return fl[Math.floor(v / 100000)] | 0;
    return fl[v + 16] | 0;
  }

  /** (x,y) → (nx,ny) 이동 가능 여부 */
  passable(x, y, nx, ny, dir) {
    if (!this.map) return false;
    for (let l = this.map.layers - 1; l >= 0; l--) {
      const v = this.tile(l, nx, ny);
      if (v === 0) continue;
      const f = this.flagOf(v);
      if (f & FLAG_ABOVE) continue;
      if ((f & 0x0F) === 0x0F) return false;
      // 방향별 통행 제한 (진입 방향 기준, 추정): 1=아래 2=왼쪽 4=오른쪽 8=위
      const bit = { 2: 8, 8: 1, 4: 4, 6: 2 }[dir];
      if (bit && (f & bit)) return false;
      return true;
    }
    return true;
  }

  drawChip(g, v, dx, dy) {
    const ts = this.ts, h = ts / 2;
    if (v >= 100000) {
      const img = this.autos[Math.floor(v / 100000) - 1];
      if (!img) return;
      const frames = Math.max(1, Math.floor(img.width / ts));
      const fx = (this.animFrame % frames) * ts;
      const pat = v % 100000;
      const q = [Math.floor(pat / 1000) % 10, Math.floor(pat / 100) % 10, Math.floor(pat / 10) % 10, pat % 10];
      for (let i = 0; i < 4; i++) {
        const qx = (i & 1) * h, qy = (i >> 1) * h;
        g.drawImage(img, fx + qx, q[i] * ts + qy, h, h, dx + qx, dy + qy, h, h);
      }
    } else if (v > 0 && this.base) {
      const sx = (v % 8) * ts, sy = Math.floor(v / 8) * ts;
      if (sy + ts <= this.base.height) g.drawImage(this.base, sx, sy, ts, ts, dx, dy, ts, ts);
    }
  }

  renderChunk(cx, cy, above) {
    const ts = this.ts, m = this.map;
    const c = document.createElement('canvas');
    c.width = c.height = CHUNK * ts;
    const g = c.getContext('2d');
    let any = false;
    for (let l = 0; l < m.layers; l++) {
      for (let x = 0; x < CHUNK; x++) {
        const tx = cx * CHUNK + x; if (tx >= m.width) break;
        for (let y = 0; y < CHUNK; y++) {
          const ty = cy * CHUNK + y; if (ty >= m.height) break;
          const v = this.tile(l, tx, ty);
          if (!v) continue;
          const isAbove = (this.flagOf(v) & FLAG_ABOVE) !== 0;
          if (isAbove !== above) continue;
          this.drawChip(g, v, x * ts, y * ts);
          any = true;
        }
      }
    }
    return any ? c : null;
  }

  update(frameCount) {
    if (this.animated && frameCount % 30 === 0) {
      this.animFrame++;
      this.chunks.clear();
    }
  }

  draw(g, camX, camY, vw, vh, above) {
    if (!this.map) return;
    const span = CHUNK * this.ts;
    const x0 = Math.floor(camX / span), y0 = Math.floor(camY / span);
    const x1 = Math.floor((camX + vw - 1) / span), y1 = Math.floor((camY + vh - 1) / span);
    for (let cx = x0; cx <= x1; cx++) {
      for (let cy = y0; cy <= y1; cy++) {
        if (cx < 0 || cy < 0) continue;
        const key = `${cx},${cy},${above ? 1 : 0}`;
        let c = this.chunks.get(key);
        if (c === undefined) { c = this.renderChunk(cx, cy, above); this.chunks.set(key, c); }
        if (c) g.drawImage(c, cx * span - camX, cy * span - camY);
      }
    }
  }
}
