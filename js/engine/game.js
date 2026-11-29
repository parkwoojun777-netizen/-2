// 게임 본체: 데이터 로드, 맵 전환, 메인 루프, 렌더링
import { parseMap, parseCommonEvents, parseDatabase, parseGameDat, parseTilesets } from '../wolf/formats.js';
import { Vars, val } from './vars.js';
import { Interpreter } from './interpreter.js';
import { Hero, MapEvent } from './chara.js';
import { Tilemap } from './tilemap.js';
import { Pictures, Effects } from './pictures.js';
import { Assets, Audio2 } from './assets.js';

export class Game {
  constructor({ canvas, vfs, ui, input, settings, gameId, logger }) {
    this.canvas = canvas;
    this.g2d = canvas.getContext('2d');
    this.vfs = vfs;
    this.ui = ui;
    this.input = input;
    this.settings = settings;
    this.gameId = gameId;
    this.logger = logger || ((m) => console.log(m));
    this.assets = new Assets(vfs);
    this.audio = new Audio2(vfs, this);
    this.tilemap = new Tilemap(this);
    this.pictures = new Pictures(this);
    this.effects = new Effects(this);
    this.vars = new Vars();
    this.hero = new Hero(this);
    this.events = [];
    this.map = null;
    this.mapId = -1;
    this.main = null;        // 전경(플레이어 조작 차단) 인터프리터
    this.ceParallel = new Map();
    this.reserved = [];
    this.frame = 0;
    this.unsupportedSeen = new Map();
    this.transfer = null;
    this.running = false;
    this.fontFamily = '"Noto Sans JP","Noto Sans KR",sans-serif';
    this.screenW = 320; this.screenH = 240;
  }

  log(msg) { this.logger(msg); }
  unsupported(code) {
    const n = (this.unsupportedSeen.get(code) || 0) + 1;
    this.unsupportedSeen.set(code, n);
    if (n === 1) this.log(`미지원 명령 코드 ${code} (무시)`);
  }

  async readOpt(path) { return this.vfs.has(path) ? this.vfs.read(path) : null; }

  async init(progress = () => {}) {
    progress('Game.dat');
    const gd = await this.readOpt('Game.dat') || await this.readOpt('BasicData/Game.dat');
    this.info = gd ? parseGameDat(gd) : { title: '', defaultPC: '' };
    if (this.info.error) this.log(`Game.dat 일부 해석 실패: ${this.info.error}`);
    if (this.info.font) this.fontFamily = `"${this.info.font}",${this.fontFamily}`;

    const loadDB = async (name) => {
      const proj = await this.readOpt(`BasicData/${name}.project`);
      const dat = await this.readOpt(`BasicData/${name}.dat`);
      if (!proj || !dat) { this.log(`${name} 없음`); return null; }
      try { return parseDatabase(proj, dat); } catch (e) { this.log(`${name} 해석 실패: ${e.message}`); return null; }
    };
    progress('데이터베이스');
    this.udb = await loadDB('DataBase');
    this.cdb = await loadDB('CDataBase');
    this.sdb = await loadDB('SysDatabase');

    progress('커먼 이벤트');
    const ce = await this.readOpt('BasicData/CommonEvent.dat');
    this.commonEvents = [];
    if (ce) {
      try { for (const e of parseCommonEvents(ce)) this.commonEvents[e.id] = e; }
      catch (e) { this.log(`CommonEvent.dat 해석 실패: ${e.message}`); }
    }

    progress('타일셋');
    const ts = await this.readOpt('BasicData/TileSetData.dat');
    this.tilesets = [];
    if (ts) { try { this.tilesets = parseTilesets(ts); } catch (e) { this.log(`TileSetData 해석 실패: ${e.message}`); } }

    this.buildMapList();
    // 화면 크기: 첫 타일셋 기본칩 너비/8 = 타일 크기, 20x15 타일
    const firstTs = this.tilesets.find((t) => t.baseChip && this.vfs.has(t.baseChip));
    if (firstTs) {
      const img = await this.assets.image(firstTs.baseChip);
      if (img) { const t = Math.round(img.width / 8); this.screenW = t * 20; this.screenH = t * 15; }
    }
    this.canvas.width = this.screenW; this.canvas.height = this.screenH;
    if (this.info.defaultPC) { this.hero.graphic = this.info.defaultPC; await this.assets.image(this.hero.graphic); }
    this.assets.track(this.hero.graphic);
    progress('완료');
  }

  /** 맵 ID → 파일. 시스템 DB 타입0(맵 설정)의 문자열 필드에서 찾고, 없으면 MapData 폴더 정렬 */
  buildMapList() {
    this.maps = [];
    const t0 = this.sdb?.types[0];
    if (t0) {
      t0.data.forEach((row, i) => {
        const f = row.strs.find((s) => /\.mps$/i.test(s));
        if (f) this.maps[i] = { id: i, name: row.name || f, file: f };
      });
    }
    if (!this.maps.length) {
      this.vfs.list('MapData/').filter((p) => p.endsWith('.mps')).sort().forEach((f, i) => { this.maps[i] = { id: i, name: f, file: f }; });
    }
  }

  /** 시작 위치 추정 (시스템 DB 에서 '開始/初期/スタート' 관련 항목 검색) */
  findStart() {
    const res = { map: -1, x: -1, y: -1 };
    const sdb = this.sdb;
    if (sdb) {
      for (const type of sdb.types) {
        type.data.forEach((row) => {
          if (!/(開始|初期|スタート|start)/i.test(row.name)) return;
          if (/マップ|map/i.test(row.name) && res.map < 0) res.map = row.ints[0] ?? -1;
          else if (/X/i.test(row.name) && res.x < 0) res.x = row.ints[0] ?? -1;
          else if (/Y/i.test(row.name) && res.y < 0) res.y = row.ints[0] ?? -1;
        });
        type.fields.forEach((f, i) => {
          if (!/(開始|初期|スタート)/.test(f.name) || f.isStr) return;
          const v = type.data[0]?.ints[f.slot];
          if (v === undefined) return;
          if (/マップ/.test(f.name) && res.map < 0) res.map = v;
          else if (/X/i.test(f.name) && res.x < 0) res.x = v;
          else if (/Y/i.test(f.name) && res.y < 0) res.y = v;
        });
      }
    }
    if (!this.maps[res.map]) res.map = this.maps.findIndex((m) => m);
    return res;
  }

  async loadMap(id, x, y) {
    const info = this.maps[id];
    if (!info) throw new Error(`맵 ${id} 없음`);
    const bytes = await this.vfs.read(info.file);
    const map = parseMap(bytes);
    this.map = map;
    this.mapId = id;
    const ts = this.tilesets[map.tilesetId] || null;
    if (!ts) this.log(`타일셋 ${map.tilesetId} 없음 — 타일 없이 표시`);
    await this.tilemap.setup(map, ts);
    this.events = map.events.map((e) => new MapEvent(this, e));
    for (const ev of this.events) ev.refresh();
    await Promise.all(this.events.filter((e) => e.graphic).map((e) => this.assets.image(e.graphic)));
    if (x < 0 || y < 0 || x >= map.width || y >= map.height) { x = Math.floor(map.width / 2); y = Math.floor(map.height / 2); }
    this.hero.place(x, y);
    this.log(`맵 ${id} (${info.name}) ${map.width}x${map.height} 이벤트 ${this.events.length}개`);
  }

  async start(startPos) {
    const s = startPos || this.findStart();
    if (s.map < 0) throw new Error('맵 데이터가 없습니다');
    await this.loadMap(s.map, s.x, s.y);
    this.running = true;
  }

  findEvent(id) { return this.events.find((e) => e.id === id) || null; }

  charInfo(ch, info) {
    if (!ch) return 0;
    switch (info) {
      case 0: return ch.x;
      case 1: return ch.y;
      case 2: return Math.round(ch.rx * 2);
      case 3: return Math.round(ch.ry * 2);
      case 5: return ch.dir;
      case 6: return Math.round(ch.rx * this.tilemap.ts - this.camX);
      case 7: return Math.round(ch.ry * this.tilemap.ts - this.camY);
      default: return 0;
    }
  }
  getSys(i) {
    if (i === 0) return this.mapId; // 현재 맵 ID (추정)
    return this.vars.sys.get(i) ?? 0;
  }
  setSys(i, v) { this.vars.sys.set(i, v | 0); }

  mainBusy() { return !!(this.main && !this.main.done) || !!this.transfer || this.ui.messageActive || this.ui.choiceActive; }
  startMain(interp) { this.main = interp; }
  reserveCE(id) { this.reserved.push(id); }
  anyRouteActive() { return this.hero.routeActive() || this.events.some((e) => e.route && !e.routeOpts.repeat); }

  /** 장소 이동 요청: 대기 함수 반환 */
  requestTransfer(mapId, x, y) {
    const t = { done: false };
    this.transfer = t;
    this.effects.fade = 1;
    this.loadMap(mapId, x, y).catch((e) => this.log(`맵 이동 실패: ${e.message}`)).finally(() => {
      t.done = true; this.transfer = null; this.effects.fadeTarget = 0;
    });
    return () => !t.done;
  }

  changeTileset(id) {
    const ts = this.tilesets[id];
    if (ts && this.map) this.tilemap.setup(this.map, ts);
  }

  dbCommand(interp, cmd) { this.unsupported(cmd.code); }

  returnToTitle() {
    this.audio.stopAll();
    this.pictures.clear();
    this.vars = new Vars();
    this.main = null;
    this.ceParallel.clear();
    this.ui.reset();
    this.start().catch((e) => this.log(e.message));
  }

  // ---------- 저장/불러오기 ----------
  snapshot() {
    return {
      v: 1, mapId: this.mapId, x: this.hero.x, y: this.hero.y, dir: this.hero.dir,
      vars: this.vars.toJSON(),
      cdb: this.cdb ? this.cdb.types.map((t) => t.data.map((d) => ({ ints: d.ints, strs: d.strs }))) : null,
      erased: this.events.filter((e) => e.erased).map((e) => e.id),
    };
  }
  async restore(s) {
    this.vars = Vars.fromJSON(s.vars);
    if (s.cdb && this.cdb) s.cdb.forEach((rows, t) => rows.forEach((r, d) => { if (this.cdb.types[t]?.data[d]) Object.assign(this.cdb.types[t].data[d], r); }));
    this.main = null;
    this.ceParallel.clear();
    this.pictures.clear();
    this.ui.reset();
    await this.loadMap(s.mapId, s.x, s.y);
    this.hero.dir = s.dir;
    for (const id of s.erased || []) { const e = this.findEvent(id); if (e) e.erased = true; }
    this.running = true;
  }
  saveSlot(slot) { this.settings.onSave?.(slot, this.snapshot()); }
  loadSlot(slot) { this.settings.onLoad?.(slot); }

  // ---------- 메인 루프 ----------
  update() {
    if (!this.running) return;
    this.frame++;
    this.input.update();
    this.ui.update();
    if (!this.transfer) {
      for (const ev of this.events) ev.refresh();
      this.updateCommonEvents();
      if (this.main) { this.main.update(); if (this.main.done) this.main = null; }
      if (!this.main && this.reserved.length) {
        const ce = this.commonEvents[this.reserved.shift()];
        if (ce) this.main = this.ceInterp(ce);
      }
      if (!this.mainBusy()) this.updateHero();
      if (!this.mainBusy()) this.checkAutoEvents();
      this.hero.update();
      for (const ev of this.events) ev.update();
    }
    this.tilemap.update(this.frame);
    this.pictures.update();
    this.effects.update();
    this.input.endFrame();
  }

  updateCommonEvents() {
    for (const ce of this.commonEvents) {
      if (!ce || !ce.commands.length) continue;
      if (ce.trigger === 0) continue;
      const condOk = ce.condVar === 0 && ce.condOp === 0 && ce.condValue === 0 ? true : this.ceCond(ce);
      if (ce.trigger === 1) { // 자동 실행
        if (condOk && !this.mainBusy()) this.main = this.ceInterp(ce);
      } else if (ce.trigger === 2 || ce.trigger === 3) { // 병렬
        let it = this.ceParallel.get(ce.id);
        if (!condOk) { this.ceParallel.delete(ce.id); continue; }
        if (ce.trigger === 2 && this.mainBusy() && !it) continue;
        if (!it || it.done) { it = this.ceInterp(ce); this.ceParallel.set(ce.id, it); }
        it.update();
      }
    }
  }
  ceCond(ce) {
    const ctx = { mapId: this.mapId, evId: -1, ceId: ce.id };
    let left;
    try { left = Number(this.refVal(ctx, ce.condVar)) || 0; } catch { left = 0; }
    switch (ce.condOp) {
      case 0: return left > ce.condValue; case 1: return left >= ce.condValue; case 2: return left === ce.condValue;
      case 3: return left <= ce.condValue; case 4: return left < ce.condValue; case 5: return left !== ce.condValue;
      case 6: return (left & ce.condValue) !== 0; default: return false;
    }
  }
  refVal(ctx, code) {
    return val(this, ctx, code);
  }
  ceInterp(ce) {
    const it = new Interpreter(this, ce.commands, { mapId: this.mapId, evId: -1, ceId: ce.id }, `ce${ce.id}`);
    it.frames[0].ce = ce;
    return it;
  }

  updateHero() {
    const h = this.hero;
    if (h.moving) return;
    if (this.input.trigger('ok')) {
      const nx = h.x + ({ 4: -1, 6: 1 }[h.dir] || 0), ny = h.y + ({ 2: 1, 8: -1 }[h.dir] || 0);
      const front = this.events.find((e) => !e.erased && e.x === nx && e.y === ny && e.trigger === 0 && e.activePage?.commands.length);
      const here = this.events.find((e) => !e.erased && e.x === h.x && e.y === h.y && e.trigger === 0 && e.activePage?.commands.length);
      if ((front || here)?.start()) return;
    }
    const d = this.settings.diagonal ? this.input.dir8() : this.input.dir4();
    if (d) {
      const moved = h.tryMove(d);
      if (moved) {
        // 플레이어 접촉 이벤트
        const ev = this.events.find((e) => !e.erased && e.x === h.x && e.y === h.y && e.trigger === 3);
        if (ev) ev.start();
      } else {
        const nx = h.x + ({ 1: -1, 4: -1, 7: -1, 3: 1, 6: 1, 9: 1 }[d] || 0);
        const ny = h.y + ({ 1: 1, 2: 1, 3: 1, 7: -1, 8: -1, 9: -1 }[d] || 0);
        const ev = this.events.find((e) => !e.erased && e.x === nx && e.y === ny && (e.trigger === 3 || e.trigger === 4));
        if (ev) ev.start();
      }
    }
  }

  checkAutoEvents() {
    for (const ev of this.events) {
      if (!ev.erased && ev.trigger === 1 && ev.activePage?.commands.length) { ev.start(); return; }
    }
  }

  // ---------- 렌더링 ----------
  render() {
    const g = this.g2d, W = this.screenW, H = this.screenH;
    g.imageSmoothingEnabled = false;
    g.fillStyle = '#000';
    g.fillRect(0, 0, W, H);
    if (!this.map) return;
    const ts = this.tilemap.ts;
    const mw = this.map.width * ts, mh = this.map.height * ts;
    let camX = this.hero.rx * ts + ts / 2 - W / 2;
    let camY = this.hero.ry * ts + ts / 2 - H / 2;
    camX = mw <= W ? (mw - W) / 2 : Math.max(0, Math.min(mw - W, camX));
    camY = mh <= H ? (mh - H) / 2 : Math.max(0, Math.min(mh - H, camY));
    camX = Math.round(camX + this.effects.offset()); camY = Math.round(camY);
    this.camX = camX; this.camY = camY;
    this.tilemap.draw(g, camX, camY, W, H, false);
    const chars = [...this.events.filter((e) => !e.above), this.hero].sort((a, b) => a.ry - b.ry);
    for (const c of chars) c.draw(g, camX, camY, ts);
    this.tilemap.draw(g, camX, camY, W, H, true);
    for (const e of this.events) if (e.above) e.draw(g, camX, camY, ts);
    this.pictures.draw(g);
    this.effects.draw(g, W, H);
  }
}
