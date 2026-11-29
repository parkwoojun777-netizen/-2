// 메시지 창 / 선택지 (DOM 오버레이 — 모바일 터치 친화적)
import { toHTML } from './text.js';

export class GameUI {
  constructor(root, input, hooks = {}) {
    this.root = root;
    this.input = input;
    this.hooks = hooks;
    this.msgEl = root.querySelector('.msg');
    this.msgText = root.querySelector('.msg-text');
    this.choiceEl = root.querySelector('.choices');
    this.messageActive = false;
    this.choiceResult = null;
    this.choiceActive = false;
    this.typing = null;
    this.choiceIndex = 0;
    this.msgEl.addEventListener('pointerdown', (e) => { e.preventDefault(); this.advance(); });
  }

  showMessage(game, ctx, text) {
    this.msgText.innerHTML = toHTML(game, ctx, text);
    this.msgEl.hidden = false;
    this.messageActive = true;
    this.input.clearTrigger();
    // 한 글자씩 표시 (텍스트 노드 단위로 클리핑)
    const full = this.msgText.innerHTML;
    const textLen = this.msgText.textContent.length;
    let shown = 0;
    if (game.settings.instantText || textLen === 0) return;
    this.msgText.style.visibility = 'hidden';
    const walker = () => {
      shown = Math.min(textLen, shown + 2);
      clipText(this.msgText, full, shown);
      this.msgText.style.visibility = '';
      if (shown >= textLen) this.typing = null;
    };
    this.typing = { walker, finish: () => { this.msgText.innerHTML = full; this.typing = null; } };
  }

  update() {
    if (this.typing) this.typing.walker();
    if (this.messageActive && (this.input.trigger('ok') || this.input.trigger('cancel') || (this.input.pressed('sub') && this.hooks.skipHeld?.()))) this.advance();
    if (this.choiceActive) {
      const n = this.choiceEl.children.length;
      if (this.input.trigger('down')) this.selectChoice((this.choiceIndex + 1) % n);
      if (this.input.trigger('up')) this.selectChoice((this.choiceIndex + n - 1) % n);
      if (this.input.trigger('ok')) this.pickChoice(this.choiceIndex);
      if (this.input.trigger('cancel') && this.cancelable) this.pickChoice(-1);
    }
  }

  advance() {
    if (!this.messageActive) return;
    this.input.clearTrigger(); // 같은 프레임에 이벤트가 다시 시작되지 않도록 입력 소비
    if (this.typing) { this.typing.finish(); return; }
    this.closeMessage();
  }
  closeMessage() {
    this.messageActive = false;
    this.typing = null;
    // 바로 다음에 선택지가 올 수 있으므로 메시지는 잠깐 남겨둔다
    requestAnimationFrame(() => { if (!this.messageActive && !this.choiceActive) this.msgEl.hidden = true; });
  }

  showChoices(choices, cancelable) {
    this.choiceEl.innerHTML = '';
    choices.forEach((c, i) => {
      const b = document.createElement('button');
      b.className = 'choice';
      b.textContent = c.replace(/\\[a-zA-Z]+\[[^\]]*\]/g, '');
      b.addEventListener('click', () => this.pickChoice(i));
      this.choiceEl.appendChild(b);
    });
    this.cancelable = cancelable;
    this.choiceEl.hidden = false;
    this.choiceActive = true;
    this.choiceResult = null;
    this.selectChoice(0);
    this.input.clearTrigger();
  }
  selectChoice(i) {
    this.choiceIndex = i;
    [...this.choiceEl.children].forEach((b, k) => b.classList.toggle('sel', k === i));
  }
  pickChoice(i) {
    if (!this.choiceActive) return;
    this.input.clearTrigger();
    this.choiceActive = false;
    this.choiceEl.hidden = true;
    this.msgEl.hidden = true;
    this.choiceResult = i;
  }

  exitGame() { this.hooks.exit?.(); }
  reset() {
    this.messageActive = false; this.choiceActive = false; this.typing = null; this.choiceResult = null;
    this.msgEl.hidden = true; this.choiceEl.hidden = true;
  }
}

/** HTML 을 유지한 채 앞에서 n 글자만 보이도록 자른다 */
function clipText(el, html, n) {
  el.innerHTML = html;
  let left = n;
  const walk = (node) => {
    for (const ch of [...node.childNodes]) {
      if (ch.nodeType === 3) {
        if (left <= 0) ch.textContent = '';
        else if (ch.textContent.length > left) { ch.textContent = ch.textContent.slice(0, left); left = 0; }
        else left -= ch.textContent.length;
      } else if (ch.nodeName === 'RT') { /* 루비는 그대로 */ } else walk(ch);
    }
  };
  walk(el);
}
