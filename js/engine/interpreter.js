// Wolf RPG 이벤트 명령어 인터프리터
// 각 실행 중인 이벤트(맵 이벤트/커먼 이벤트)는 Interpreter 인스턴스 하나.
import { ref, val, num } from './vars.js';
import { expandVars } from './text.js';

const C = {
  MESSAGE: 101, CHOICES: 102, COMMENT: 103, STOP_MSG: 105, DEBUG: 106,
  COND_VAR: 111, COND_STR: 112, SET_VAR: 121, SET_STR: 122, INPUT_KEY: 123, SET_VAR_EX: 124,
  TELEPORT: 130, SOUND: 140, PICTURE: 150, COLOR: 151, TRANS_SET: 160, TRANS_PREP: 161, TRANS_EXEC: 162,
  LOOP: 170, BREAK: 171, BREAK_EVENT: 172, ERASE_EVENT: 173, TITLE: 174, END_GAME: 175, CONTINUE: 176,
  LOOP_TIMES: 179, WAIT: 180, MOVE: 201, WAIT_MOVE: 202, CALL_CE: 210, RESERVE_CE: 211,
  LABEL: 212, JUMP: 213, SAVELOAD: 220, LOAD: 221, SAVE: 222, MOVE_ON: 230, MOVE_OFF: 231,
  CHIP: 240, CHIPSET: 241, DB: 250, PARTY: 270, MAP_EFFECT: 280, SCROLL: 281, EFFECT: 290,
  CALL_CE_NAME: 300, CASE: 401, SPECIAL_CASE: 402, ELSE: 420, CANCEL: 421, LOOP_END: 498, BRANCH_END: 499,
};
export { C };

function compare(a, b, op) {
  switch (op & 0x0F) {
    case 0: return a > b;
    case 1: return a >= b;
    case 2: return a === b;
    case 3: return a <= b;
    case 4: return a < b;
    case 5: return a !== b;
    case 6: return (a & b) !== 0;
    default: return false;
  }
}
export { compare };

function calc(a, b, op) {
  switch (op) {
    case 0: return a + b;
    case 1: return a - b;
    case 2: return a * b;
    case 3: return b === 0 ? 0 : Math.trunc(a / b);
    case 4: return b === 0 ? 0 : a % b;
    case 5: return a & b;
    case 6: return Math.min(a, b) + Math.floor(Math.random() * (Math.abs(b - a) + 1)); // a~b 난수
    case 7: return a | b;
    case 8: return a ^ b;
    case 9: return a << b;
    case 10: return a >> b;
    default: return a + b;
  }
}

function assign(cur, v, op) {
  switch (op) {
    case 0: return v;
    case 1: return cur + v;
    case 2: return cur - v;
    case 3: return cur * v;
    case 4: return v === 0 ? cur : Math.trunc(cur / v);
    case 5: return v === 0 ? cur : cur % v;
    case 6: return Math.max(cur, v);   // 하한
    case 7: return Math.min(cur, v);   // 상한
    case 8: return Math.abs(v);
    case 9: return Math.round(Math.atan2(v, 1) * 1800 / Math.PI);
    case 10: return Math.round(Math.sin(v * Math.PI / 1800) * 1000);
    case 11: return Math.round(Math.cos(v * Math.PI / 1800) * 1000);
    case 12: return Math.round(Math.sqrt(Math.max(0, v)) * 1000);
    default: return v;
  }
}

export class Interpreter {
  /**
   * @param game Game
   * @param commands 명령어 배열
   * @param ctx { mapId, evId, ceId, event }
   */
  constructor(game, commands, ctx, name = '') {
    this.game = game;
    this.name = name;
    this.frames = [{ cmds: commands, pc: 0, ctx, loops: [] }];
    this.wait = 0;
    this.waiting = null; // () => boolean (true면 계속 대기)
    this.done = false;
    this.steps = 0;
  }
  get frame() { return this.frames[this.frames.length - 1]; }

  pushCE(ceId, numArgs = [], strArgs = [], retTarget = null) {
    const ce = this.game.commonEvents[ceId];
    if (!ce) { this.game.log(`커먼 이벤트 ${ceId} 없음`); return; }
    if (this.frames.length > 100) { this.game.log('커먼 이벤트 호출 깊이 초과'); return; }
    const cself = this.game.vars.cselfOf(ceId);
    numArgs.forEach((v, i) => { if (i < 5) cself[i] = v; });
    strArgs.forEach((v, i) => { if (i < 5) cself[5 + i] = v; });
    const cur = this.frame.ctx;
    this.frames.push({ cmds: ce.commands, pc: 0, ctx: { mapId: cur.mapId, evId: cur.evId, ceId, event: cur.event }, loops: [], ce, retTarget });
  }

  /** 1프레임 실행. 반환값 없음 */
  update() {
    if (this.done) return;
    if (this.wait > 0) { this.wait--; return; }
    if (this.waiting) { if (this.waiting()) return; this.waiting = null; }
    let budget = 10000; // 무한 루프 보호(프레임당)
    while (!this.done && budget-- > 0) {
      const f = this.frame;
      if (f.pc >= f.cmds.length) {
        this.popFrame();
        continue;
      }
      const cmd = f.cmds[f.pc++];
      try {
        this.exec(cmd, f);
      } catch (e) {
        this.game.log(`명령 ${cmd.code} 실행 오류: ${e.message}`);
        console.error(e);
      }
      if (this.wait > 0 || this.waiting) return;
    }
  }

  popFrame() {
    const f = this.frames.pop();
    if (f.ce && f.retTarget !== null && f.ce.returnVar >= 0) {
      const v = this.game.vars.cselfOf(f.ce.id)[f.ce.returnVar % 100];
      const r = ref(this.game, this.frame?.ctx || f.ctx, f.retTarget);
      if (r) r.set(v);
    }
    if (this.frames.length === 0) this.done = true;
  }

  /** pc 이후에서 indent 가 같은 다음 분기 명령 위치를 찾는다 */
  findAtIndent(f, from, indent, codes) {
    for (let i = from; i < f.cmds.length; i++) {
      const c = f.cmds[i];
      if (c.indent < indent) return -1;
      if (c.indent === indent && codes.includes(c.code)) return i;
    }
    return -1;
  }

  jumpToBranchEnd(f, indent) {
    const e = this.findAtIndent(f, f.pc, indent, [C.BRANCH_END]);
    f.pc = e < 0 ? f.cmds.length : e + 1;
  }

  /** 분기 시작(pos=명령 다음) 이후 n번째 case (1부터) 로 이동 */
  gotoCase(f, indent, caseCode, n) {
    let i = f.pc, k = 0;
    for (; i < f.cmds.length; i++) {
      const c = f.cmds[i];
      if (c.indent < indent) break;
      if (c.indent !== indent) continue;
      if (c.code === C.BRANCH_END) break;
      if (c.code === caseCode) { k++; if (k === n) { f.pc = i + 1; return true; } }
    }
    return false;
  }

  ctx() { return this.frame.ctx; }
  v(code) { return val(this.game, this.ctx(), code); }
  n(code) { return num(this.game, this.ctx(), code); }

  exec(cmd, f) {
    const g = this.game, a = cmd.args, s = cmd.strs;
    switch (cmd.code) {
      case 0: case 99: case C.COMMENT: case C.MOVE_ON: case C.MOVE_OFF: return;

      case C.MESSAGE: {
        g.ui.showMessage(g, f.ctx, s[0] || '');
        this.waiting = () => g.ui.messageActive;
        return;
      }
      case C.STOP_MSG: g.ui.closeMessage(); return;
      case C.DEBUG: g.log(`[DEBUG] ${expandVars(g, f.ctx, s[0] || '')}`); return;

      case C.CHOICES: {
        const indent = cmd.indent;
        const choices = s.map((t) => expandVars(g, f.ctx, t));
        const cancelable = this.findAtIndent(f, f.pc, indent, [C.CANCEL]) >= 0;
        g.ui.showChoices(choices, cancelable);
        this.waiting = () => {
          if (g.ui.choiceResult === null) return true;
          const r = g.ui.choiceResult;
          g.ui.choiceResult = null;
          g.setSys(SYS_CHOICE_RESULT, r);
          if (r < 0) {
            const ci = this.findAtIndent(f, f.pc, indent, [C.CANCEL]);
            if (ci >= 0) f.pc = ci + 1; else this.jumpToBranchEnd(f, indent);
          } else if (!this.gotoCase(f, indent, C.CASE, r + 1)) this.jumpToBranchEnd(f, indent);
          return false;
        };
        return;
      }

      case C.CASE: case C.SPECIAL_CASE: case C.ELSE: case C.CANCEL:
        // 분기 본문 끝에 도달 → 분기 종료로 이동
        this.jumpToBranchEnd(f, cmd.indent);
        return;
      case C.BRANCH_END: return;

      case C.COND_VAR: {
        const count = a[0] & 0x0F;
        const hasElse = (a[0] & 0x10) !== 0;
        let hit = -1;
        for (let i = 0; i < count; i++) {
          const left = this.n(a[1 + i * 3]);
          const rawR = a[2 + i * 3];
          const op = a[3 + i * 3] ?? 0;
          const right = (op & 0x10) ? rawR : this.n(rawR);
          if (compare(left, right, op)) { hit = i; break; }
        }
        if (hit >= 0 && this.gotoCase(f, cmd.indent, C.CASE, hit + 1)) return;
        if (hit < 0 && hasElse) {
          const ei = this.findAtIndent(f, f.pc, cmd.indent, [C.ELSE]);
          if (ei >= 0) { f.pc = ei + 1; return; }
        }
        this.jumpToBranchEnd(f, cmd.indent);
        return;
      }

      case C.COND_STR: {
        const count = a[0] & 0x0F;
        const hasElse = (a[0] & 0x10) !== 0;
        let hit = -1;
        for (let i = 0; i < count; i++) {
          const left = String(this.v(a[1 + i * 2]) ?? '');
          const opw = a[2 + i * 2] ?? 0;
          const op = opw & 0x0F;
          const right = (opw & 0x10) ? String(this.v(a[3 + count * 2 + i] ?? 0)) : expandVars(g, f.ctx, s[i] ?? '');
          let ok = false;
          if (op === 0) ok = left === right;
          else if (op === 1) ok = left !== right;
          else if (op === 2) ok = left.includes(right);
          else if (op === 3) ok = left.startsWith(right);
          if (ok) { hit = i; break; }
        }
        if (hit >= 0 && this.gotoCase(f, cmd.indent, C.CASE, hit + 1)) return;
        if (hit < 0 && hasElse) {
          const ei = this.findAtIndent(f, f.pc, cmd.indent, [C.ELSE]);
          if (ei >= 0) { f.pc = ei + 1; return; }
        }
        this.jumpToBranchEnd(f, cmd.indent);
        return;
      }

      case C.SET_VAR: {
        const flags = a[3] ?? 0;
        const assignOp = (flags >> 8) & 0x0F;
        const calcOp = (flags >> 12) & 0x0F;
        const yLit = (flags & 0x20) !== 0, zLit = (flags & 0x40) !== 0;
        const y = yLit ? a[1] : this.n(a[1]);
        const z = zLit ? a[2] : this.n(a[2]);
        const value = calc(y, z, calcOp);
        const start = a[0];
        const end = a.length > 4 && a[4] > start && a[4] - start < 100000 ? a[4] : start; // 일괄 조작
        for (let t = start; t <= end; t++) {
          const r = ref(g, f.ctx, t);
          if (!r) continue;
          const cur = typeof r.get() === 'number' ? r.get() : 0;
          r.set(assign(cur, value, assignOp) | 0);
        }
        return;
      }

      case C.SET_VAR_EX: { // 변수 조작+ (캐릭터 좌표 등) — 일부만 지원
        const r = ref(g, f.ctx, a[0]);
        if (r && a.length >= 3) r.set(this.n(a[1]));
        return;
      }

      case C.SET_STR: {
        const r = ref(g, f.ctx, a[0]);
        if (!r) return;
        const flags = a[1] ?? 0;
        const src = flags & 0x0F;       // 0:직접 문자열 1:변수 2:DB… (추정)
        const op = (flags >> 8) & 0x0F; // 0:= 1:+=
        let text;
        if (src === 0) text = expandVars(g, f.ctx, s[0] ?? '');
        else text = String(this.v(a[2] ?? 0));
        r.set(op === 1 ? String(r.get() ?? '') + text : text);
        return;
      }

      case C.INPUT_KEY: {
        const r = ref(g, f.ctx, a[0]);
        const flags = a[1] ?? 0;
        const waitKey = (flags & 0x100) !== 0;
        const read = () => g.input.keyCode(flags);
        if (!waitKey) { if (r) r.set(read()); return; }
        g.input.clearTrigger();
        this.waiting = () => { const k = g.input.keyCodeTrigger(flags); if (k === 0) return true; if (r) r.set(k); return false; };
        return;
      }

      case C.TELEPORT: {
        const target = a[0];
        let mapId = a[1];
        const x = this.n(a[2]), y = this.n(a[3]);
        if (target === -2 || target === 9180000 || target < -1) {
          mapId = mapId < 0 ? g.mapId : this.n(mapId);
          if (mapId === g.mapId) { g.hero.place(x, y); return; }
          this.waiting = g.requestTransfer(mapId, x, y);
          return;
        }
        const ev = target === -1 ? f.ctx.event : g.findEvent(this.n(target));
        if (ev) ev.place(x, y);
        return;
      }

      case C.SOUND: {
        const type = a[0] & 0x0F;
        const file = s[0];
        if (file) g.audio.play(type, file, (a[2] ?? 100));
        else if (a.length > 1 && a[1] < 0) g.audio.stop(type);
        else if (a.length > 1) g.audio.playDB(type, this.n(a[1]));
        return;
      }

      case C.PICTURE: g.pictures.command(this, cmd); if (this.pendingWait) { this.wait = this.pendingWait; this.pendingWait = 0; } return;

      case C.COLOR: case C.TRANS_SET: case C.TRANS_PREP: case C.MAP_EFFECT: case C.EFFECT:
        g.effects.command(this, cmd); return;
      case C.TRANS_EXEC: g.effects.command(this, cmd); this.wait = 20; return;
      case C.SCROLL: g.effects.command(this, cmd); return;

      case C.LOOP: case C.LOOP_TIMES: {
        const end = this.findAtIndent(f, f.pc, cmd.indent, [C.LOOP_END]);
        const count = cmd.code === C.LOOP_TIMES ? this.n(a[0] ?? 0) : Infinity;
        if (count <= 0) { f.pc = end < 0 ? f.cmds.length : end + 1; return; }
        f.loops.push({ start: f.pc, end, count, n: 0, indent: cmd.indent });
        return;
      }
      case C.LOOP_END: {
        const lp = f.loops[f.loops.length - 1];
        if (!lp) return;
        lp.n++;
        if (lp.n < lp.count) { f.pc = lp.start; this.loopYield(); }
        else f.loops.pop();
        return;
      }
      case C.BREAK: {
        const lp = f.loops.pop();
        if (lp) f.pc = lp.end < 0 ? f.cmds.length : lp.end + 1;
        return;
      }
      case C.CONTINUE: {
        const lp = f.loops[f.loops.length - 1];
        if (lp) { lp.n++; if (lp.n < lp.count) { f.pc = lp.start; this.loopYield(); } else { f.loops.pop(); f.pc = lp.end + 1; } }
        return;
      }
      case C.BREAK_EVENT: this.frames.length = 1; this.frames[0].pc = this.frames[0].cmds.length; this.done = true; return;
      case C.ERASE_EVENT: if (f.ctx.event) f.ctx.event.erased = true; return;
      case C.TITLE: g.returnToTitle(); this.done = true; return;
      case C.END_GAME: g.ui.exitGame(); this.done = true; return;
      case C.WAIT: this.wait = Math.max(0, this.n(a[0] ?? 0)); return;

      case C.MOVE: {
        const target = a[0];
        const ch = target === -1 ? f.ctx.event : (target === -2 || target < -1) ? g.hero : g.findEvent(this.n(target));
        if (ch && cmd.route) {
          const repeat = (cmd.moveFlags & 0x01) !== 0;
          const skip = (cmd.moveFlags & 0x02) !== 0;
          const waitDone = (cmd.moveFlags & 0x04) !== 0;
          ch.setRoute(cmd.route, { repeat, skip });
          if (waitDone && !repeat) this.waiting = () => ch.routeActive();
        }
        return;
      }
      case C.WAIT_MOVE: this.waiting = () => g.anyRouteActive(); return;

      case C.CALL_CE: case C.RESERVE_CE: {
        let id = a[0];
        if (id >= 500000 && id < 600000) id -= 500000;
        else if (id >= 1000000) id = this.n(id);
        const nNum = (a[1] ?? 0) & 0x0F;
        const nStr = ((a[1] ?? 0) >> 4) & 0x0F;
        const hasRet = ((a[1] ?? 0) & 0x01000000) !== 0;
        const nums = [];
        for (let i = 0; i < nNum; i++) nums.push(this.n(a[2 + i]));
        const strs = [];
        for (let i = 0; i < nStr; i++) strs.push(expandVars(g, f.ctx, s[i] ?? ''));
        const ret = hasRet ? a[a.length - 1] : null;
        if (id < 500000 && cmd.code === C.CALL_CE && a[0] < 500000 && g.findEvent(id)) {
          // 맵 이벤트 호출 (페이지 실행)
          const ev = g.findEvent(id);
          const page = ev.activePage;
          if (page) this.frames.push({ cmds: page.commands, pc: 0, ctx: { mapId: g.mapId, evId: ev.id, event: ev }, loops: [] });
          return;
        }
        if (cmd.code === C.RESERVE_CE) { g.reserveCE(id); return; }
        this.pushCE(id, nums, strs, ret);
        return;
      }
      case C.CALL_CE_NAME: {
        const name = expandVars(g, f.ctx, s[0] ?? '');
        const ce = g.commonEvents.find((c) => c && c.name === name);
        if (!ce) { g.log(`커먼 이벤트 "${name}" 없음`); return; }
        const nNum = (a[1] ?? 0) & 0x0F;
        const nStr = ((a[1] ?? 0) >> 4) & 0x0F;
        const hasRet = ((a[1] ?? 0) & 0x01000000) !== 0;
        const nums = [];
        for (let i = 0; i < nNum; i++) nums.push(this.n(a[2 + i]));
        const strs = [];
        for (let i = 0; i < nStr; i++) strs.push(expandVars(g, f.ctx, s[1 + i] ?? ''));
        this.pushCE(ce.id, nums, strs, hasRet ? a[a.length - 1] : null);
        return;
      }

      case C.LABEL: return;
      case C.JUMP: {
        const name = s[0];
        const i = f.cmds.findIndex((c) => c.code === C.LABEL && c.strs[0] === name);
        if (i >= 0) { f.pc = i + 1; f.loops = f.loops.filter((l) => l.start <= i && (l.end < 0 || l.end > i)); this.loopYield(); }
        return;
      }

      case C.SAVELOAD: case C.SAVE: case C.LOAD: {
        const slot = this.n(a[1] ?? a[0] ?? 0);
        const isLoad = cmd.code === C.LOAD || (cmd.code === C.SAVELOAD && (a[0] & 1));
        if (isLoad) g.loadSlot(slot); else g.saveSlot(slot);
        return;
      }

      case C.DB: g.dbCommand(this, cmd); return;
      case C.CHIPSET: { const t = this.n(a[0] ?? 0); g.changeTileset(t); return; }
      case C.CHIP: case C.PARTY: return;

      default:
        g.unsupported(cmd.code);
    }
  }

  /** 루프/점프가 연속으로 많이 돌면 한 프레임 양보 */
  loopYield() {
    this.steps++;
    if (this.steps % 2000 === 0) this.wait = 1;
  }
}

export const SYS_CHOICE_RESULT = 17; // 선택지 결과가 들어가는 시스템 변수 (추정)
