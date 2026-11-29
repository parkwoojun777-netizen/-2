// 메시지 제어 문자 처리 (\v[n] \s[n] \self[n] \cself[n] \c[n] \f[n] \udb[...] 등)
import { val, dbGet } from './vars.js';

const COLORS = ['#ffffff', '#ff8080', '#80ff80', '#8080ff', '#ffff80', '#ff80ff', '#80ffff', '#c0c0c0',
  '#808080', '#ff4040', '#40ff40', '#4040ff', '#ffc040', '#c040ff', '#40c0ff', '#000000',
  '#ffc0c0', '#c0ffc0', '#c0c0ff', '#ffffc0'];

/** 변수 치환만 수행 (문자열 연산용) */
export function expandVars(game, ctx, text, depth = 0) {
  if (!text || depth > 8) return text || '';
  const out = text
    .replace(/\\self\[(\d+)\]/gi, (_, n) => String(val(game, ctx, 1100000 + +n)))
    .replace(/\\cself\[(\d+)\]/gi, (_, n) => String(val(game, ctx, 1600000 + +n)))
    .replace(/\\v(\d)\[(\d+)\]/gi, (_, k, n) => String(val(game, ctx, 2000000 + (+k) * 100000 + +n)))
    .replace(/\\v\[(\d+)\]/gi, (_, n) => String(val(game, ctx, 2000000 + +n)))
    .replace(/\\s\[(\d+)\]/gi, (_, n) => String(val(game, ctx, 3000000 + +n)))
    .replace(/\\sys\[(\d+)\]/gi, (_, n) => String(val(game, ctx, 9000000 + +n)))
    .replace(/\\sysS\[(\d+)\]/gi, (_, n) => String(val(game, ctx, 9900000 + +n)))
    .replace(/\\(udb|cdb|sdb)\[(\d+):(\d+):(\d+)\]/gi, (_, w, t, d, f) => {
      const db = { udb: game.udb, cdb: game.cdb, sdb: game.sdb }[w.toLowerCase()];
      return String(dbGet(db, +t, +d, +f));
    });
  return out !== text && /\\(self|cself|v\d?|s|sys|udb|cdb|sdb)\[/i.test(out) ? expandVars(game, ctx, out, depth + 1) : out;
}

const esc = (s) => s.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

/** 메시지 → HTML (색상/크기 지원, 기타 코드는 제거) */
export function toHTML(game, ctx, text) {
  let s = expandVars(game, ctx, text);
  let html = '';
  let open = 0;
  const re = /\\(c|f)\[(\d+)\]|\\r\[([^,\]]*),([^\]]*)\]|\\i\[\d+\]|\\[a-zA-Z]+\[[^\]]*\]|\\[.|!^<>\-]|\\[a-zA-Z]+|\r?\n/g;
  let last = 0, m;
  while ((m = re.exec(s))) {
    html += esc(s.slice(last, m.index));
    last = re.lastIndex;
    if (m[0] === '\n' || m[0] === '\r\n') html += '<br>';
    else if (m[1] === 'c') { html += `<span style="color:${COLORS[+m[2]] || '#fff'}">`; open++; }
    else if (m[1] === 'f') { html += `<span style="font-size:${Math.max(6, +m[2]) / 16}em">`; open++; }
    else if (m[3] !== undefined) html += `<ruby>${esc(m[3])}<rt>${esc(m[4])}</rt></ruby>`;
  }
  html += esc(s.slice(last));
  html += '</span>'.repeat(open);
  return html;
}

export function stripCodes(game, ctx, text) {
  return expandVars(game, ctx, text).replace(/\\r\[([^,\]]*),[^\]]*\]/g, '$1').replace(/\\[a-zA-Z]+\[[^\]]*\]|\\[.|!^<>\-]|\\[a-zA-Z]+/g, '');
}
