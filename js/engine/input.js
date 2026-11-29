// 입력: 키보드 + 터치 가상패드 + 게임패드
export const KEYMAP = { OK: 1, CANCEL: 2, SUB: 3 }; // 키 입력(123) 결과값 (추정)

export class Input {
  constructor() {
    this.state = { up: false, down: false, left: false, right: false, ok: false, cancel: false, sub: false };
    this.prev = { ...this.state };
    this.touch = { ...this.state };
    this.kb = { ...this.state };
    this.pad = { ...this.state };
    this.triggered = new Set();
    const map = {
      ArrowUp: 'up', KeyW: 'up', ArrowDown: 'down', KeyS: 'down', ArrowLeft: 'left', KeyA: 'left', ArrowRight: 'right', KeyD: 'right',
      KeyZ: 'ok', Enter: 'ok', Space: 'ok', KeyX: 'cancel', Escape: 'cancel', Backspace: 'cancel', ShiftLeft: 'sub', ShiftRight: 'sub', KeyC: 'sub',
    };
    addEventListener('keydown', (e) => { const k = map[e.code]; if (k) { this.kb[k] = true; if (!e.target.closest?.('input,textarea')) e.preventDefault(); } });
    addEventListener('keyup', (e) => { const k = map[e.code]; if (k) this.kb[k] = false; });
    addEventListener('blur', () => { for (const k in this.kb) this.kb[k] = false; });
  }

  /** 터치 D-패드/버튼 연결 */
  bindTouch(root) {
    const dpad = root.querySelector('.dpad');
    const setDir = (dx, dy) => {
      this.touch.left = dx < -0.35; this.touch.right = dx > 0.35;
      this.touch.up = dy < -0.35; this.touch.down = dy > 0.35;
    };
    let dpadId = null;
    const onDpad = (t) => {
      const r = dpad.getBoundingClientRect();
      const dx = (t.clientX - (r.left + r.width / 2)) / (r.width / 2);
      const dy = (t.clientY - (r.top + r.height / 2)) / (r.height / 2);
      // 4방향 우선 (대각 입력 억제)
      if (Math.abs(dx) > Math.abs(dy) * 1.6) setDir(dx, 0);
      else if (Math.abs(dy) > Math.abs(dx) * 1.6) setDir(0, dy);
      else setDir(dx, dy);
      dpad.dataset.dir = this.touch.up ? 'up' : this.touch.down ? 'down' : this.touch.left ? 'left' : this.touch.right ? 'right' : '';
    };
    dpad.addEventListener('pointerdown', (e) => { dpadId = e.pointerId; dpad.setPointerCapture(e.pointerId); onDpad(e); e.preventDefault(); });
    dpad.addEventListener('pointermove', (e) => { if (e.pointerId === dpadId) onDpad(e); });
    const end = (e) => { if (e.pointerId === dpadId) { dpadId = null; setDir(0, 0); dpad.dataset.dir = ''; } };
    dpad.addEventListener('pointerup', end);
    dpad.addEventListener('pointercancel', end);
    for (const btn of root.querySelectorAll('[data-key]')) {
      const k = btn.dataset.key;
      btn.addEventListener('pointerdown', (e) => { try { btn.setPointerCapture(e.pointerId); } catch { /* 무시 */ } this.touch[k] = true; btn.classList.add('on'); navigator.vibrate?.(8); e.preventDefault(); });
      const up = () => { this.touch[k] = false; btn.classList.remove('on'); };
      btn.addEventListener('pointerup', up);
      btn.addEventListener('pointercancel', up);
    }
  }

  pollPad() {
    const pads = navigator.getGamepads ? navigator.getGamepads() : [];
    const p = [...pads].find((x) => x);
    for (const k in this.pad) this.pad[k] = false;
    if (!p) return;
    const b = (i) => !!p.buttons[i]?.pressed;
    const ax = p.axes[0] || 0, ay = p.axes[1] || 0;
    this.pad.up = b(12) || ay < -0.5; this.pad.down = b(13) || ay > 0.5;
    this.pad.left = b(14) || ax < -0.5; this.pad.right = b(15) || ax > 0.5;
    this.pad.ok = b(0); this.pad.cancel = b(1); this.pad.sub = b(2) || b(3);
  }

  update() {
    this.pollPad();
    this.prev = this.state;
    const s = {};
    for (const k in this.prev) s[k] = this.kb[k] || this.touch[k] || this.pad[k] || false;
    this.state = s;
    for (const k in s) if (s[k] && !this.prev[k]) this.triggered.add(k);
  }
  /** 프레임 끝에서 호출 */
  endFrame() { this.triggered.clear(); }
  pressed(k) { return this.state[k]; }
  trigger(k) { return this.triggered.has(k); }
  clearTrigger() { this.triggered.clear(); }

  dir4() {
    const s = this.state;
    if (s.down) return 2; if (s.left) return 4; if (s.right) return 6; if (s.up) return 8;
    return 0;
  }
  dir8() {
    const s = this.state;
    const x = (s.right ? 1 : 0) - (s.left ? 1 : 0), y = (s.down ? 1 : 0) - (s.up ? 1 : 0);
    return { '-1,1': 1, '0,1': 2, '1,1': 3, '-1,0': 4, '1,0': 6, '-1,-1': 7, '0,-1': 8, '1,-1': 9 }[`${x},${y}`] || 0;
  }

  /** 키 입력(123) - 누르고 있는 키 */
  keyCode(flags) {
    const s = this.state;
    if (s.ok) return KEYMAP.OK;
    if (s.cancel) return KEYMAP.CANCEL;
    if (s.sub) return KEYMAP.SUB;
    return (flags & 0x02) ? this.dir8() : this.dir4();
  }
  /** 키 입력(123) - 새로 눌린 키 (입력 대기용) */
  keyCodeTrigger(flags) {
    if (this.trigger('ok')) return KEYMAP.OK;
    if (this.trigger('cancel')) return KEYMAP.CANCEL;
    if (this.trigger('sub')) return KEYMAP.SUB;
    for (const k of ['down', 'left', 'right', 'up']) if (this.trigger(k)) return (flags & 0x02) ? this.dir8() || this.dir4() : this.dir4();
    return 0;
  }
}
