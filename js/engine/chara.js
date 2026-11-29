// 캐릭터(주인공/맵 이벤트) 이동·애니메이션·그리기
import { Interpreter } from './interpreter.js';
import { ref, num } from './vars.js';
import { compare } from './interpreter.js';

const DX = { 1: -1, 2: 0, 3: 1, 4: -1, 6: 1, 7: -1, 8: 0, 9: 1 };
const DY = { 1: 1, 2: 1, 3: 1, 4: 0, 6: 0, 7: -1, 8: -1, 9: -1 };
const FRAMES_PER_TILE = [64, 32, 16, 12, 8, 6]; // 이동 속도 0~5
export { DX, DY };

export class Character {
  constructor(game) {
    this.game = game;
    this.x = 0; this.y = 0;       // 타일 좌표 (목표)
    this.rx = 0; this.ry = 0;     // 실제 그리기 좌표(타일 단위, 실수)
    this.dir = 2;
    this.speed = 3;
    this.graphic = '';
    this.chip = 0;
    this.opacity = 255;
    this.through = false;
    this.fixedDir = false;
    this.walkAnim = true;
    this.stepAnim = false;
    this.above = false;
    this.animCount = 0; this.pattern = 1;
    this.route = null; this.routeIdx = 0; this.routeOpts = {}; this.routeWait = 0;
    this.erased = false;
  }
  place(x, y) { this.x = this.rx = x; this.y = this.ry = y; }
  get moving() { return this.rx !== this.x || this.ry !== this.y; }
  get visible() { return !this.erased && (this.graphic || this.chip); }

  canPass(nx, ny, dir) {
    const g = this.game;
    if (!g.map) return false;
    if (g.loopsMap) { /* 루프 맵 미지원 */ }
    if (nx < 0 || ny < 0 || nx >= g.map.width || ny >= g.map.height) return false;
    if (this.through || g.settings.noClip && this === g.hero) return true;
    if (!g.tilemap.passable(this.x, this.y, nx, ny, dir)) return false;
    for (const ev of g.events) {
      if (ev === this || ev.erased || ev.through || ev.above) continue;
      if (!ev.visible) continue;
      if (ev.x === nx && ev.y === ny) return false;
    }
    if (this !== g.hero && g.hero.x === nx && g.hero.y === ny && !g.hero.through) return false;
    return true;
  }

  face(dir) { if (!this.fixedDir) this.dir = dir; }

  tryMove(dir) {
    this.face(dir);
    const nx = this.x + DX[dir], ny = this.y + DY[dir];
    if (DX[dir] && DY[dir]) { // 대각선: 양쪽 직교 방향도 통과 가능해야 함
      if (!this.canPass(this.x + DX[dir], this.y, DX[dir] < 0 ? 4 : 6) || !this.canPass(this.x, this.y + DY[dir], DY[dir] < 0 ? 8 : 2)) return false;
    }
    if (!this.canPass(nx, ny, dir)) return false;
    this.x = nx; this.y = ny;
    return true;
  }

  setRoute(route, opts = {}) { this.route = route; this.routeIdx = 0; this.routeOpts = opts; this.routeWait = 0; }
  routeActive() { return !!this.route || this.moving; }

  stepRoute() {
    if (!this.route || this.moving) return;
    if (this.routeWait > 0) { this.routeWait--; return; }
    if (this.routeIdx >= this.route.length) {
      if (this.routeOpts.repeat) this.routeIdx = 0; else { this.route = null; return; }
      if (!this.route.length) { this.route = null; return; }
    }
    const rc = this.route[this.routeIdx];
    const ok = this.execRoute(rc);
    if (ok || this.routeOpts.skip) this.routeIdx++;
  }

  /** Wolf 이동 루트 명령 (일부, ID는 추정) */
  execRoute(rc) {
    const h = this.game.hero;
    const toward = () => {
      const dx = h.x - this.x, dy = h.y - this.y;
      return Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 6 : 4) : (dy > 0 ? 2 : 8);
    };
    const rev = { 2: 8, 8: 2, 4: 6, 6: 4, 1: 9, 9: 1, 3: 7, 7: 3 };
    const moveDirs = [2, 4, 6, 8, 1, 3, 7, 9];
    switch (rc.id) {
      case 0: case 1: case 2: case 3: case 4: case 5: case 6: case 7: return this.tryMove(moveDirs[rc.id]);
      case 8: this.tryMove([2, 4, 6, 8][Math.floor(Math.random() * 4)]); return true;
      case 9: return this.tryMove(toward());
      case 10: return this.tryMove(rev[toward()]);
      case 11: return this.tryMove(this.dir);
      case 12: this.face(2); return true;
      case 13: this.face(4); return true;
      case 14: this.face(6); return true;
      case 15: this.face(8); return true;
      case 16: this.face({ 2: 4, 4: 8, 8: 6, 6: 2 }[this.dir] || 2); return true;
      case 17: this.face({ 2: 6, 6: 8, 8: 4, 4: 2 }[this.dir] || 2); return true;
      case 18: this.face(rev[this.dir] || 2); return true;
      case 19: this.face([2, 4, 6, 8][Math.floor(Math.random() * 4)]); return true;
      case 20: this.face(toward()); return true;
      case 21: this.face(rev[toward()]); return true;
      default:
        // 대기 계열은 인자를 프레임 수로 취급
        if (rc.args.length === 1 && rc.args[0] > 0 && rc.args[0] < 600) this.routeWait = rc.args[0];
        return true;
    }
  }

  update() {
    // 이동 보간
    if (this.moving) {
      const step = 1 / FRAMES_PER_TILE[Math.max(0, Math.min(5, this.speed))];
      const app = (a, b) => (Math.abs(b - a) <= step ? b : a + Math.sign(b - a) * step);
      this.rx = app(this.rx, this.x); this.ry = app(this.ry, this.y);
      if (this.walkAnim) this.animCount++;
    } else if (this.stepAnim) this.animCount++;
    else this.animCount = 0;
    const animSpeed = FRAMES_PER_TILE[Math.max(0, Math.min(5, this.speed))] / 2;
    if (this.animCount > 0) this.pattern = [0, 1, 2, 1][Math.floor(this.animCount / animSpeed) % 4];
    else this.pattern = 1;
    this.stepRoute();
  }

  draw(g, camX, camY, ts) {
    if (!this.visible || this.opacity <= 0) return;
    const sx = Math.round(this.rx * ts - camX), sy = Math.round(this.ry * ts - camY);
    g.globalAlpha = this.opacity / 255;
    if (this.graphic) {
      const img = this.game.assets.peek(this.graphic);
      if (img) {
        const eight = img.width / img.height > 1.1;
        const cols = eight ? 6 : 3, rows = 4;
        const cw = img.width / cols, chh = img.height / rows;
        let row = { 2: 0, 4: 1, 6: 2, 8: 3 }[this.dir];
        let colBase = 0;
        if (row === undefined) {
          if (eight) { row = { 1: 0, 3: 1, 7: 2, 9: 3 }[this.dir] ?? 0; colBase = 3; }
          else row = { 1: 1, 3: 2, 7: 1, 9: 2 }[this.dir] ?? 0;
        }
        g.drawImage(img, (colBase + this.pattern) * cw, row * chh, cw, chh,
          Math.round(sx + ts / 2 - cw / 2), Math.round(sy + ts - chh), cw, chh);
      }
    } else if (this.chip) {
      this.game.tilemap.drawChip(g, this.chip, sx, sy);
    }
    g.globalAlpha = 1;
  }
}

export class Hero extends Character {
  constructor(game) { super(game); this.speed = 3; }
}

export class MapEvent extends Character {
  constructor(game, data) {
    super(game);
    this.data = data;
    this.id = data.id;
    this.name = data.name;
    this.place(data.x, data.y);
    this.activePage = null;
    this.parallel = null;
    this.moveTimer = 0;
  }

  pageOk(page) {
    const g = this.game;
    const ctx = { mapId: g.mapId, evId: this.id };
    for (const c of page.conditions) {
      const enabled = (c.op & 0xF0) !== 0 || c.variable !== 0;
      if (!enabled) continue;
      const r = ref(g, ctx, c.variable);
      const left = r ? Number(r.get()) || 0 : c.variable;
      if (!compare(left, num(g, ctx, c.value), c.op)) return false;
    }
    return true;
  }

  refresh() {
    let page = null;
    for (let i = this.data.pages.length - 1; i >= 0; i--) {
      if (this.pageOk(this.data.pages[i])) { page = this.data.pages[i]; break; }
    }
    if (page === this.activePage) return;
    this.activePage = page;
    this.parallel = null;
    if (!page) { this.graphic = ''; this.chip = 0; return; }
    this.graphic = page.graphic;
    this.chip = !page.graphic && page.chipGraphic > 0 ? page.chipGraphic : 0;
    if (this.graphic) this.game.assets.track(this.graphic);
    if ([2, 4, 6, 8, 1, 3, 7, 9].includes(page.direction)) this.dir = page.direction;
    this.opacity = page.opacity || 255;
    this.speed = Math.min(5, page.moveSpeed);
    this.fixedDir = (page.flags & 0x04) !== 0;
    this.through = (page.flags & 0x08) !== 0;
    this.above = (page.flags & 0x10) !== 0;
    this.stepAnim = (page.flags & 0x01) !== 0;
    this.walkAnim = true;
    this.trigger = page.trigger & 0x0F;
    if (page.moveType === 1 && page.route.length) this.setRoute(page.route, { repeat: (page.routeFlags & 1) !== 0, skip: (page.routeFlags & 2) !== 0 });
    else this.route = null;
  }

  update() {
    super.update();
    const p = this.activePage;
    if (!p || this.erased) return;
    if (!this.moving && !this.route && !this.game.mainBusy()) {
      if (p.moveType === 2 || p.moveType === 3) {
        if (--this.moveTimer <= 0) {
          this.moveTimer = 30 + Math.floor(Math.random() * 60) * (6 - Math.min(5, p.moveFreq)) / 3;
          if (p.moveType === 2) this.tryMove([2, 4, 6, 8][Math.floor(Math.random() * 4)]);
          else this.execRoute({ id: 9, args: [] });
        }
      }
    }
    if (this.trigger === 2 && p.commands.length) {
      if (!this.parallel || this.parallel.done) {
        this.parallel = new Interpreter(this.game, p.commands, { mapId: this.game.mapId, evId: this.id, event: this }, `ev${this.id}-par`);
      }
      this.parallel.update();
    }
  }

  start() {
    const p = this.activePage;
    if (!p || !p.commands.length) return false;
    if (!this.fixedDir && this.trigger === 0) {
      const h = this.game.hero;
      const dx = h.x - this.x, dy = h.y - this.y;
      if (dx || dy) this.dir = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 6 : 4) : (dy > 0 ? 2 : 8);
    }
    this.game.startMain(new Interpreter(this.game, p.commands, { mapId: this.game.mapId, evId: this.id, event: this }, `ev${this.id}`));
    return true;
  }
}
