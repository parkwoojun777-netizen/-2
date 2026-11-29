// 피크처 / 화면 효과
// 주의: 피크처 명령(150)의 인자 배치는 공개 문서가 없어 추정치입니다. LAYOUT 만 고치면 됩니다.
import { expandVars, stripCodes } from './text.js';

export const LAYOUT = {
  op: (a) => a[0] & 0x0F,            // 0:표시 1:이동 2:삭제 (추정)
  type: (a) => (a[0] >> 4) & 0x07,   // 0:파일 1:문자열변수 파일 2:텍스트 3:윈도우 파일 4:윈도우 문자열 (WolfTL 확인)
  anchor: (a) => (a[0] >> 8) & 0x0F, // 0:좌상 1:중심 2:좌하 3:우상 4:우하 (추정)
  num: 1, frames: 2, pattern: 4, opacity: 5, x: 7, y: 8, zoom: 9, angle: 10, // 인덱스 (추정)
};

class Pic {
  constructor() { Object.assign(this, { src: null, x: 0, y: 0, opacity: 255, zoom: 100, angle: 0, anchor: 0, anim: null }); }
}

export class Pictures {
  constructor(game) { this.game = game; this.pics = new Map(); }
  clear() { this.pics.clear(); }

  command(interp, cmd) {
    const g = this.game, a = cmd.args, s = cmd.strs, L = LAYOUT;
    const n = (i) => (a.length > i ? interp.n(a[i]) : undefined);
    const op = L.op(a);
    const num = n(L.num) ?? 0;
    if (op === 2) { // 삭제 (범위)
      const to = a.length > 3 && a[3] > num ? a[3] : num;
      for (let i = num; i <= to; i++) this.pics.delete(i);
      return;
    }
    const target = {
      x: n(L.x) ?? 0, y: n(L.y) ?? 0,
      opacity: Math.max(0, Math.min(255, n(L.opacity) ?? 255)),
      zoom: n(L.zoom) || 100, angle: n(L.angle) ?? 0,
    };
    const frames = Math.max(0, n(L.frames) ?? 0);
    if (op === 0) {
      const p = new Pic();
      p.anchor = L.anchor(a);
      const type = L.type(a);
      if (type === 0 || type === 3) p.srcPath = s[0];
      else if (type === 1 || type === 4) p.srcPath = String(interp.v(a[L.pattern + 10] ?? 0) || s[0] || '');
      else if (type === 2) p.text = stripCodes(g, interp.ctx(), s[0] || '');
      if (p.srcPath) g.assets.track(p.srcPath);
      if (p.text !== undefined) p.textCanvas = renderText(p.text, g.fontFamily);
      Object.assign(p, target);
      if (frames > 0) { p.opacity = 0; p.anim = { from: { ...target, opacity: 0 }, to: target, t: 0, n: frames }; }
      this.pics.set(num, p);
    } else if (op === 1) {
      const p = this.pics.get(num);
      if (!p) return;
      if (frames > 0) p.anim = { from: { x: p.x, y: p.y, opacity: p.opacity, zoom: p.zoom, angle: p.angle }, to: target, t: 0, n: frames };
      else Object.assign(p, target);
    }
  }

  update() {
    for (const p of this.pics.values()) {
      if (!p.anim) continue;
      const A = p.anim; A.t++;
      const k = Math.min(1, A.t / A.n);
      for (const key of ['x', 'y', 'opacity', 'zoom', 'angle']) p[key] = A.from[key] + (A.to[key] - A.from[key]) * k;
      if (k >= 1) p.anim = null;
    }
  }

  draw(g) {
    const keys = [...this.pics.keys()].sort((a, b) => a - b);
    for (const k of keys) {
      const p = this.pics.get(k);
      const img = p.textCanvas || (p.srcPath && this.game.assets.peek(p.srcPath));
      if (!img || p.opacity <= 0) continue;
      const w = img.width * p.zoom / 100, h = img.height * p.zoom / 100;
      const ox = [0, w / 2, 0, w, w][p.anchor] ?? 0;
      const oy = [0, h / 2, h, 0, h][p.anchor] ?? 0;
      g.save();
      g.globalAlpha = p.opacity / 255;
      g.translate(p.x, p.y);
      if (p.angle) g.rotate(p.angle * Math.PI / 180);
      g.drawImage(img, -ox, -oy, w, h);
      g.restore();
    }
  }
}

function renderText(text, font) {
  const lines = text.split(/\r?\n/);
  const size = 16;
  const c = document.createElement('canvas');
  const g = c.getContext('2d');
  g.font = `${size}px ${font}`;
  const w = Math.max(1, ...lines.map((l) => Math.ceil(g.measureText(l).width)));
  c.width = w + 4; c.height = lines.length * (size + 4) + 4;
  g.font = `${size}px ${font}`;
  g.textBaseline = 'top';
  lines.forEach((l, i) => {
    g.fillStyle = '#000'; g.fillText(l, 3, 3 + i * (size + 4));
    g.fillStyle = '#fff'; g.fillText(l, 2, 2 + i * (size + 4));
  });
  return c;
}

/** 화면 색조/페이드/흔들림 (간이 구현) */
export class Effects {
  constructor(game) { this.game = game; this.fade = 0; this.fadeTarget = 0; this.fadeSpeed = 0.05; this.shake = 0; this.tint = null; }
  command(interp, cmd) {
    const a = cmd.args;
    switch (cmd.code) {
      case 161: this.fadeTarget = 1; this.fade = 1; break;           // 트랜지션 준비 → 화면 고정(검게)
      case 162: this.fadeTarget = 0; break;                          // 트랜지션 실행 → 서서히 표시
      case 151: { // 화면 색조 (R,G,B 추정)
        const v = a[0] ?? 0;
        const r = (v & 0xFF), gg = (v >> 8) & 0xFF, b = (v >> 16) & 0xFF;
        this.tint = (r === 100 && gg === 100 && b === 100) || v === 0 ? null : `rgba(${Math.min(255, r * 2)},${Math.min(255, gg * 2)},${Math.min(255, b * 2)},0.25)`;
        break;
      }
      case 280: case 290: this.shake = 20; break;
      default: break;
    }
  }
  update() {
    if (this.fade !== this.fadeTarget) {
      this.fade += Math.sign(this.fadeTarget - this.fade) * this.fadeSpeed;
      if (Math.abs(this.fade - this.fadeTarget) < this.fadeSpeed) this.fade = this.fadeTarget;
    }
    if (this.shake > 0) this.shake--;
  }
  offset() { return this.shake > 0 ? Math.round(Math.sin(this.shake * 1.7) * 3) : 0; }
  draw(g, w, h) {
    if (this.tint) { g.fillStyle = this.tint; g.fillRect(0, 0, w, h); }
    if (this.fade > 0) { g.fillStyle = `rgba(0,0,0,${this.fade})`; g.fillRect(0, 0, w, h); }
  }
}
