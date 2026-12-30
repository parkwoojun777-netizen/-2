// 가방에 보이는 작물과 요리의 아이콘을 수채화풍으로 그려 icons.png와 dishes.png로, 상태 표시줄의 "찝찝함" 아이콘을 status.png로 저장한다.
// 사용법: node icons.js <출력 폴더>   (playwright 필요. 만든 그림을 저장소에 함께 두므로 모드를 빌드할 때는 필요 없다)
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

// 정해진 순서로 나오는 난수: 다시 만들어도 같은 그림이 나온다
let seed = 1;
const rnd = (a = 0, b = 1) => { seed = (seed * 16807) % 2147483647; return a + (b - a) * (seed / 2147483647); };
const f = n => n.toFixed(1);

const defs = `
<filter id="wc" x="-12%" y="-12%" width="124%" height="124%" color-interpolation-filters="sRGB">
  <feTurbulence type="fractalNoise" baseFrequency=".016" numOctaves="3" seed="4" result="n"/>
  <feDisplacementMap in="SourceGraphic" in2="n" scale="11" xChannelSelector="R" yChannelSelector="G" result="g"/>
  <!-- 물감이 마르며 생긴 얼룩: 단계가 있는 옅은 무늬 -->
  <feTurbulence type="fractalNoise" baseFrequency=".013 .017" numOctaves="4" seed="21" result="p"/>
  <feComponentTransfer in="p" result="st"><feFuncR type="discrete" tableValues="0 0 0 .15 .4 .7 1 1 1 1"/><feFuncG type="discrete" tableValues="1 1 1 .8 .45 .15 0 0 0 0"/></feComponentTransfer>
  <feColorMatrix in="st" type="matrix" values="0 0 0 0 .36  0 0 0 0 .16  0 0 0 0 .08  .17 0 0 0 0" result="d1"/>
  <feComposite in="d1" in2="g" operator="in" result="d2"/>
  <feBlend in="d2" in2="g" mode="multiply" result="a"/>
  <feColorMatrix in="st" type="matrix" values="0 0 0 0 1  0 0 0 0 .95  0 0 0 0 .82  0 .2 0 0 0" result="w1"/>
  <feComposite in="w1" in2="g" operator="in" result="w2"/>
  <!-- 종이 결 -->
  <feTurbulence type="fractalNoise" baseFrequency=".35" numOctaves="3" seed="3" result="q"/>
  <feColorMatrix in="q" type="matrix" values="0 0 0 0 .3  0 0 0 0 .15  0 0 0 0 .08  .9 0 0 0 -.44" result="q1"/>
  <feComposite in="q1" in2="g" operator="in" result="q2"/>
  <feMorphology in="g" operator="erode" radius="1.4" result="er"/>
  <feGaussianBlur in="er" stdDeviation="2.8" result="erb"/>
  <feComposite in="g" in2="erb" operator="out" result="rim"/>
  <feColorMatrix in="rim" type="matrix" values=".52 0 0 0 .02  0 .44 0 0 0  0 0 .4 0 0  0 0 0 1.05 0" result="rimd"/>
  <feMerge><feMergeNode in="a"/><feMergeNode in="w2"/><feMergeNode in="q2"/><feMergeNode in="rimd"/></feMerge>
</filter>
<filter id="soft"><feGaussianBlur stdDeviation="9"/></filter><filter id="soft2"><feGaussianBlur stdDeviation="3.5"/></filter>
<linearGradient id="lf" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#a8cf62"/><stop offset=".55" stop-color="#6fa53f"/><stop offset="1" stop-color="#3f7431"/></linearGradient>
<linearGradient id="lf2" x1="1" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#bcd977"/><stop offset=".6" stop-color="#79ab48"/><stop offset="1" stop-color="#477d34"/></linearGradient>
<radialGradient id="car" cx=".35" cy=".3" r=".9"><stop offset="0" stop-color="#ffb35c"/><stop offset=".55" stop-color="#ef8330"/><stop offset="1" stop-color="#c45a17"/></radialGradient>
<radialGradient id="tom" cx=".36" cy=".32" r=".8"><stop offset="0" stop-color="#ff8f6b"/><stop offset=".45" stop-color="#e84a33"/><stop offset="1" stop-color="#ab2119"/></radialGradient>
<radialGradient id="str" cx=".36" cy=".3" r=".85"><stop offset="0" stop-color="#ff7f7f"/><stop offset=".5" stop-color="#e2364a"/><stop offset="1" stop-color="#a5162c"/></radialGradient>
<radialGradient id="pum" cx=".42" cy=".28" r=".85"><stop offset="0" stop-color="#ffc46b"/><stop offset=".55" stop-color="#f1922f"/><stop offset="1" stop-color="#c05f14"/></radialGradient>
<linearGradient id="cob" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#e9ae2e"/><stop offset=".4" stop-color="#ffdf73"/><stop offset="1" stop-color="#d9932a"/></linearGradient>
<radialGradient id="cab" cx=".45" cy=".35" r=".8"><stop offset="0" stop-color="#eef7c4"/><stop offset=".55" stop-color="#c2e08a"/><stop offset="1" stop-color="#8cbf5f"/></radialGradient>
<radialGradient id="cab2" cx=".5" cy=".4" r=".8"><stop offset="0" stop-color="#a9d07a"/><stop offset=".6" stop-color="#6fa550"/><stop offset="1" stop-color="#3f7a3b"/></radialGradient>
<linearGradient id="stm" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#a9b566"/><stop offset="1" stop-color="#5f7a35"/></linearGradient>
<linearGradient id="wood" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#b5815a"/><stop offset=".5" stop-color="#8f5a38"/><stop offset="1" stop-color="#6b3e25"/></linearGradient>
<linearGradient id="woodrim" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#c79a74"/><stop offset=".5" stop-color="#a87450"/><stop offset="1" stop-color="#b98a64"/></linearGradient>
<linearGradient id="clay" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#8d6a5a"/><stop offset=".5" stop-color="#5f4238"/><stop offset="1" stop-color="#3e2a25"/></linearGradient>
<linearGradient id="clayrim" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#a5806d"/><stop offset=".5" stop-color="#7c5a4b"/><stop offset="1" stop-color="#96715f"/></linearGradient>
<radialGradient id="dishw" cx=".45" cy=".35" r=".8"><stop offset="0" stop-color="#fffdf6"/><stop offset=".7" stop-color="#f1e8d8"/><stop offset="1" stop-color="#d9c9b2"/></radialGradient>
<radialGradient id="redsoup" cx=".45" cy=".4" r=".75"><stop offset="0" stop-color="#f0744a"/><stop offset=".7" stop-color="#d5492c"/><stop offset="1" stop-color="#a82f1b"/></radialGradient>
<radialGradient id="cornsoup" cx=".45" cy=".4" r=".75"><stop offset="0" stop-color="#fff0b0"/><stop offset=".7" stop-color="#f8d977"/><stop offset="1" stop-color="#dfae4a"/></radialGradient>
<radialGradient id="pumsoup" cx=".45" cy=".4" r=".75"><stop offset="0" stop-color="#ffc765"/><stop offset=".7" stop-color="#f3a138"/><stop offset="1" stop-color="#cc7522"/></radialGradient>
<radialGradient id="broth" cx=".45" cy=".4" r=".75"><stop offset="0" stop-color="#eebc74"/><stop offset=".7" stop-color="#d99550"/><stop offset="1" stop-color="#a9662f"/></radialGradient>
<radialGradient id="pot" cx=".4" cy=".3" r=".9"><stop offset="0" stop-color="#fbe7a8"/><stop offset=".7" stop-color="#ecc974"/><stop offset="1" stop-color="#c99b48"/></radialGradient>
<radialGradient id="ball" cx=".4" cy=".3" r=".8"><stop offset="0" stop-color="#ffffff"/><stop offset=".7" stop-color="#f6efe2"/><stop offset="1" stop-color="#dccdb6"/></radialGradient>
<linearGradient id="crust" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ecc083"/><stop offset=".6" stop-color="#d39a56"/><stop offset="1" stop-color="#a96f35"/></linearGradient>
<linearGradient id="sponge" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#dd9a55"/><stop offset="1" stop-color="#b96f33"/></linearGradient>
<linearGradient id="cream" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fffdf4"/><stop offset="1" stop-color="#f1e2c4"/></linearGradient>`;

const P = (d, fill, extra = '') => `<path d="${d}" fill="${fill}" ${extra}/>`;
const line = (d, c, w, o = 1) => `<path d="${d}" fill="none" stroke="${c}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round" opacity="${o}"/>`;
const shine = (cx, cy, rx, ry, a, o = .55) => `<ellipse cx="${cx}" cy="${cy}" rx="${rx}" ry="${ry}" transform="rotate(${a} ${cx} ${cy})" fill="#fff6e4" opacity="${o}" filter="url(#soft)"/>`;

// 끝이 뾰족한 잎: 밑동(x, y), 방향(도), 길이, 폭
function blade(x, y, a, L, w, fill = 'url(#lf)', vein = '#dcebab') {
  const s = `<g transform="translate(${f(x)} ${f(y)}) rotate(${a})">`;
  return s + P(`M0 0 C${f(L * .2)} ${f(-w)} ${f(L * .7)} ${f(-w * .9)} ${f(L)} 0 C${f(L * .7)} ${f(w * .9)} ${f(L * .2)} ${f(w)} 0 0Z`, fill)
    + line(`M${f(L * .05)} 0 L${f(L * .9)} 0`, vein, 3, .75) + [.25, .42, .6].map(q => line(`M${f(L * q)} 0 L${f(L * (q + .13))} ${f(-w * .5)} M${f(L * q)} 0 L${f(L * (q + .13))} ${f(w * .5)}`, vein, 1.8, .5)).join('') + '</g>';
}

// 당근 잎: 가운데 줄기에 잔잎이 촘촘히 달린다
function fern(x, y, a, L) {
  let s = `<g transform="translate(${f(x)} ${f(y)}) rotate(${a})">` + line(`M0 0 Q${f(L * .5)} ${f(-L * .06)} ${f(L)} 0`, '#6d9a3c', 7);
  for (let i = 0; i < 9; i++) {
    const q = .22 + .75 * i / 8, w = L * .27 * Math.sin(Math.PI * (.2 + .72 * (1 - i / 9)));
    for (const d of [-1, 1]) s += `<g transform="translate(${f(L * q)} ${f(-L * .06 * 2 * q * (1 - q))}) rotate(${f(d * rnd(38, 56))})">` + P(`M0 0 C${f(w * .3)} ${f(-w * .3)} ${f(w * .8)} ${f(-w * .24)} ${f(w)} 0 C${f(w * .8)} ${f(w * .24)} ${f(w * .3)} ${f(w * .3)} 0 0Z`, i % 2 ? 'url(#lf)' : 'url(#lf2)') + '</g>';
  }
  return s + '</g>';
}

const icons = {
  carrot() {
    let s = fern(330, 176, -78, 190) + fern(350, 178, -20, 175) + fern(338, 172, -50, 215);
    const body = 'M306 152 C346 128 398 172 384 214 C362 290 232 420 84 470 C70 474 62 462 70 450 C130 330 214 196 306 152Z';
    s += P(body, 'url(#car)') + `<clipPath id="k"><path d="${body}"/></clipPath><g clip-path="url(#k)">`;
    for (const [x, y, l, b] of [[290, 180, 46, 16], [342, 236, 40, -10], [232, 246, 52, 14], [276, 316, 44, -10], [180, 322, 44, 12], [206, 384, 34, -8], [130, 402, 26, 8]])
      s += line(`M${x} ${y} q${f(l * .42)} ${f(l * .3 + b * .4)} ${f(l * .72)} ${f(l * .72)}`, '#a8480f', 4.5, .6);
    s += '</g>' + P('M306 152 C346 128 398 172 384 214 C372 196 336 162 306 152Z', '#a8480f', 'opacity=".35"');
    return s + shine(238, 262, 20, 92, 42, .6);
  },
  tomato() {
    let s = P('M256 148 C318 110 446 140 452 278 C456 392 352 454 256 452 C160 454 56 392 60 278 C66 140 194 110 256 148Z', 'url(#tom)');
    s += line('M256 170 C262 240 262 340 256 430', '#9c1a14', 9, .16) + line('M150 172 C104 240 112 340 160 414 M362 172 C408 240 400 340 352 414', '#9c1a14', 9, .16);
    s += `<g transform="translate(256 158)">` + [200, 262, 322, 18, 88, 146].map((a, i) => blade(0, 0, a, [112, 92, 104, 112, 86, 100][i], 22, i % 2 ? 'url(#lf)' : 'url(#lf2)')).join('') + '</g>';
    s += P('M244 160 C246 122 254 96 286 74 C296 70 306 82 298 92 C276 110 270 132 270 162Z', 'url(#stm)');
    return s + shine(158, 262, 26, 62, 22, .75) + shine(192, 208, 16, 20, 30, .5);
  },
  strawberry() {
    let s = P('M256 148 C330 104 440 150 428 254 C416 356 320 446 262 474 C256 478 250 478 244 474 C188 446 96 356 84 254 C72 150 182 104 256 148Z', 'url(#str)');
    for (let r = 0; r < 8; r++) for (let k = -4; k <= 4; k++) {
      const y = 196 + r * 34, half = 166 * Math.pow(Math.max(0, 1 - Math.max(0, (y - 220) / 254) ** 1.5), .8) - 12, x = 256 + (k + (r % 2 ? .5 : 0)) * 46 + rnd(-4, 4);
      if (Math.abs(x - 256) < half) s += `<g transform="translate(${f(x)} ${f(y)}) rotate(${f((256 - x) * .12)})"><ellipse rx="8.5" ry="11.5" fill="#8f1226" opacity=".5"/><ellipse cy="1.5" rx="5" ry="7.8" fill="#f6d27a"/></g>`;
    }
    s += `<g transform="translate(256 146)">` + [172, 208, 246, 292, 334, 8, 50, 90, 130].map((a, i) => blade(0, 0, a, [138, 104, 84, 84, 104, 138, 112, 92, 112][i], 27, i % 2 ? 'url(#lf2)' : 'url(#lf)')).join('') + '</g>';
    s += P('M246 146 C246 112 256 88 280 66 C290 62 298 72 292 82 C274 100 268 120 268 148Z', 'url(#stm)');
    return s + shine(156, 252, 20, 58, 16, .55);
  },
  corn() {
    let s = `<g transform="rotate(38 256 256)">`;
    s += [-9, -3, 4, 10].map(d => line(`M256 70 C${256 + d} 48 ${256 + d * 3} 34 ${256 + d * 5} 14`, '#c99b52', 4, .9)).join('');
    s += P('M256 54 C312 70 334 200 330 310 C328 372 300 404 256 404 C212 404 184 372 182 310 C178 200 200 70 256 54Z', 'url(#cob)');
    for (let r = 0; r < 19; r++) for (let k = -3; k <= 3; k++) {
      const y = 74 + r * 17.4, t = (y - 54) / 350, half = 75 * Math.sin(Math.PI * Math.min(.5, .12 + t * .8)) ** .8, q = (k + (r % 2 ? .5 : 0)) / 3.6;
      if (Math.abs(q) > .93) continue;
      const x = 256 + Math.sin(q * 1.35) / Math.sin(1.35) * half, w = Math.cos(q * 1.35) * half * .29 + 2;
      s += `<ellipse cx="${f(x)}" cy="${f(y)}" rx="${f(w)}" ry="8.6" fill="${rnd() < .3 ? '#ffe68c' : '#fbd154'}" stroke="#b97a1c" stroke-width="2" stroke-opacity=".55"/><ellipse cx="${f(x - w * .25)}" cy="${f(y - 2.6)}" rx="${f(w * .4)}" ry="2.8" fill="#fffbe2" opacity=".75"/>`;
    }
    s += P('M258 470 C176 452 128 356 138 190 C176 244 226 296 262 470Z', 'url(#lf)') + P('M254 470 C336 452 384 356 374 190 C336 244 286 296 250 470Z', 'url(#lf2)');
    s += P('M256 474 C206 440 188 368 200 292 C240 330 262 392 256 474Z', 'url(#lf2)') + P('M256 474 C306 440 322 372 312 300 C274 334 250 392 256 474Z', 'url(#lf)');
    for (const d of ['M150 226 C164 330 206 420 250 462', 'M168 244 C186 334 220 410 252 458', 'M362 226 C348 330 306 420 262 462', 'M344 244 C326 334 292 410 260 458', 'M212 314 C216 380 236 432 254 462', 'M300 320 C296 384 276 434 258 462']) s += line(d, '#e0edb0', 3, .6);
    s += P('M244 462 L268 462 L272 498 C262 504 250 504 240 498Z', 'url(#stm)');
    return s + '</g>';
  },
  pumpkin() {
    let s = '';
    for (const [x, rx, ry, o] of [[256, 208, 142, 1], [130, 74, 126, 1], [382, 74, 126, 1], [184, 78, 142, 1], [328, 78, 142, 1], [256, 74, 150, 1]])
      s += `<ellipse cx="${x}" cy="306" rx="${rx}" ry="${ry}" fill="url(#pum)" stroke="#a9500f" stroke-width="5" stroke-opacity=".45"/>`;
    s += line('M256 166 C240 180 220 176 206 168 M256 166 C272 180 292 176 306 168', '#8f430c', 10, .3);
    s += P('M226 178 C240 160 236 124 218 92 C214 78 250 66 262 78 C274 110 276 150 292 178 C270 190 246 190 226 178Z', 'url(#stm)') + line('M240 90 C252 120 254 150 252 180 M256 86 C264 116 266 150 272 178', '#4c6128', 4, .55);
    s += blade(286, 168, -14, 128, 44) + line('M280 172 C326 196 350 150 384 182 C398 198 378 214 370 200', '#6f9440', 6, .95);
    return s + shine(228, 262, 14, 58, 6, .55) + shine(140, 270, 14, 48, 12, .5);
  },
  cabbage() {
    let s = '';
    const outer = (x, y, a, k, g) => {
      let v = `<g transform="translate(${x} ${y}) rotate(${a}) scale(${k})">` + P('M0 30 C-60 20 -150 -20 -152 -96 C-154 -140 -118 -150 -104 -178 C-84 -206 -46 -190 -22 -212 C6 -230 40 -204 64 -202 C100 -196 110 -160 130 -140 C158 -110 146 -60 118 -26 C90 6 44 34 0 30Z', g);
      v += line('M0 24 C-4 -50 -4 -120 2 -190', '#f1f7d8', 13, .9);
      for (const [a0, b0, c0, d0] of [[-1, -20, -76, -84], [1, -20, 74, -84], [-1, -66, -74, -138], [1, -66, 78, -138], [-1, -110, -46, -174], [1, -110, 50, -172]]) v += line(`M0 ${b0} C${c0 * .4} ${b0 - 22} ${c0 * .8} ${d0 + 16} ${c0} ${d0}`, '#f1f7d8', 5.5, .75);
      return v + '</g>';
    };
    s += outer(256, 372, -58, 1.06, 'url(#cab2)') + outer(256, 372, 58, 1.06, 'url(#cab2)') + outer(256, 392, -96, .84, 'url(#cab2)') + outer(256, 392, 96, .84, 'url(#cab2)');
    s += `<ellipse cx="256" cy="270" rx="152" ry="158" fill="url(#cab)"/>`;
    s += P('M256 112 C176 126 118 190 112 280 C110 350 160 420 256 428 C214 360 196 212 256 112Z', 'url(#cab)', 'stroke="#6f9f52" stroke-width="4" stroke-opacity=".7"');
    s += P('M250 112 C342 116 402 196 402 286 C400 360 340 422 252 428 C316 350 326 214 250 112Z', 'url(#cab)', 'stroke="#6f9f52" stroke-width="4" stroke-opacity=".7"');
    s += line('M236 420 C168 372 146 268 186 172 M190 372 C160 350 136 330 124 300 M164 300 C146 276 136 250 138 222 M168 236 C168 206 184 176 204 154', '#f6fae2', 7, .85);
    s += line('M270 420 C346 372 370 268 330 176 M322 370 C352 350 376 330 390 300 M350 300 C370 276 378 250 376 224 M346 232 C344 204 326 176 306 154', '#f6fae2', 7, .85);
    s += line('M256 424 C258 330 262 220 252 126', '#f6fae2', 8, .7);
    return s + shine(200, 220, 26, 60, 24, .45);
  },
};

// ── 요리 ─────────────────────────────────────────────
// 게임의 으깬 감자처럼 비스듬히 내려다본 그릇에 담는다. body는 그릇 속, top은 그릇 밖으로 솟은 것
function bowl(body, top = '', c = 'wood') {
  let s = P('M34 206 C38 340 128 452 256 454 C384 452 474 340 478 206Z', `url(#${c})`);
  s += line('M70 262 C92 344 142 404 206 430', '#fff', 10, .12) + line('M440 268 C420 344 372 402 312 428', '#2a120a', 26, .12);
  s += `<ellipse cx="256" cy="206" rx="222" ry="88" fill="url(#${c}rim)"/><ellipse cx="256" cy="210" rx="198" ry="70" fill="#4d2c1c"/>`;
  s += `<clipPath id="in"><ellipse cx="256" cy="212" rx="196" ry="68"/></clipPath><g clip-path="url(#in)">${body}</g>`;
  return s + `<ellipse cx="256" cy="206" rx="210" ry="79" fill="none" stroke="#fff" stroke-width="5" opacity=".18"/>` + top;
}
const soup = g => `<ellipse cx="256" cy="222" rx="190" ry="60" fill="url(#${g})"/><ellipse cx="256" cy="222" rx="176" ry="51" fill="none" stroke="#fff6e0" stroke-width="5" opacity=".28"/>`;
const plate = (y = 372) => `<ellipse cx="256" cy="${y + 8}" rx="236" ry="86" fill="#b9a68c"/><ellipse cx="256" cy="${y}" rx="236" ry="84" fill="url(#dishw)"/><ellipse cx="256" cy="${y - 2}" rx="184" ry="60" fill="none" stroke="#b9a68c" stroke-width="5" opacity=".6"/>`;


// 동그랗게 썬 당근: 옆에서 본 두께가 있다
const coin = (x, y, r, a = 0) => `<g transform="translate(${x} ${y}) rotate(${a})"><ellipse cy="${f(r * .22)}" rx="${r}" ry="${f(r * .62)}" fill="#b9560f"/><ellipse rx="${r}" ry="${f(r * .62)}" fill="url(#car)"/><ellipse rx="${f(r * .5)}" ry="${f(r * .3)}" fill="#ffc77a" opacity=".85"/></g>`;
// 네모나게 썬 덩어리
const cube = (x, y, r, g, side) => P(`M${f(x - r)} ${f(y)} L${f(x)} ${f(y - r * .55)} L${f(x + r)} ${f(y)} L${f(x)} ${f(y + r * .55)}Z`, g) + P(`M${f(x - r)} ${f(y)} L${f(x)} ${f(y + r * .55)} L${f(x)} ${f(y + r * 1.15)} L${f(x - r)} ${f(y + r * .6)}Z`, g, 'opacity=".92"') + P(`M${f(x + r)} ${f(y)} L${f(x)} ${f(y + r * .55)} L${f(x)} ${f(y + r * 1.15)} L${f(x + r)} ${f(y + r * .6)}Z`, side);
const kernel = (x, y, r = 11, a = 0) => `<g transform="translate(${f(x)} ${f(y)}) rotate(${f(a)})"><path d="M0 ${-r} C${r} ${-r} ${r * 1.1} ${r * .4} 0 ${r} C${-r * 1.1} ${r * .4} ${-r} ${-r} 0 ${-r}Z" fill="#fbcf45" stroke="#b97a1c" stroke-width="2.5" stroke-opacity=".6"/><ellipse cx="${-r * .3}" cy="${-r * .3}" rx="${r * .3}" ry="${r * .35}" fill="#fff8d2" opacity=".9"/></g>`;
const herb = (x, y, a, k = 1) => [-42, 0, 42].map(d => blade(x, y, a + d, 40 * k, 11 * k, d ? 'url(#lf2)' : 'url(#lf)')).join('');
const parsley = (n, x0, x1, y0, y1) => { let s = ''; for (let i = 0; i < n; i++) s += `<ellipse cx="${f(rnd(x0, x1))}" cy="${f(rnd(y0, y1))}" rx="${f(rnd(4, 8))}" ry="${f(rnd(3, 5))}" transform="rotate(${f(rnd(-40, 40))} 256 222)" fill="#5f9a3b"/>`; return s; };
// 반으로 자른 딸기
const berry = (x, y, a, k = 1) => `<g transform="translate(${f(x)} ${f(y)}) rotate(${f(a)}) scale(${k})">` + P('M0 -46 C34 -54 50 -22 38 10 C28 36 10 50 0 54 C-10 50 -28 36 -38 10 C-50 -22 -34 -54 0 -46Z', 'url(#str)') + P('M0 -28 C16 -32 24 -14 18 6 C14 20 6 30 0 34 C-6 30 -14 20 -18 6 C-24 -14 -16 -32 0 -28Z', '#ffc9bd', 'opacity=".85"') + [[-29, -18], [-25, 8], [29, -18], [25, 8], [-14, 30], [14, 30]].map(([u, v]) => `<ellipse cx="${u}" cy="${v}" rx="3.6" ry="5.4" fill="#f6d27a"/>`).join('') + '</g>';
// 껍질을 벗긴 옥수수(끝이 위, 밑동이 아래). burnt는 노릇하게 그을린 알의 비율
function cob(len, burnt) {
  const wide = t => 70 * Math.pow(Math.sin(Math.PI * Math.min(.5, .07 + t * .62)), .75) * (t > .82 ? Math.sqrt(Math.max(0, 1 - ((t - .82) / .24) ** 2)) : 1);
  let l = '', r = '';
  for (let i = 0; i <= 12; i++) { const y = len * i / 12, w = wide(i / 12); l += `L${f(-w)} ${f(y)} `; r = `L${f(w)} ${f(y)} ` + r; }
  let s = P(`M0 -8 ${l}${r}Z`, 'url(#cob)');
  const rows = Math.floor((len - 14) / 17);
  for (let i = 0; i <= rows; i++) for (let k = -3; k <= 3; k++) {
    const y = 7 + i * 17, half = wide(y / len), q = (k + (i % 2 ? .5 : 0)) / 3.6;
    if (Math.abs(q) > .93) continue;
    const x = Math.sin(q * 1.35) / Math.sin(1.35) * half * .96, w = Math.cos(q * 1.35) * half * .29 + 1.5, dark = burnt && rnd() < burnt;
    s += `<ellipse cx="${f(x)}" cy="${f(y)}" rx="${f(w)}" ry="8.8" fill="${dark ? (rnd() < .5 ? '#8a4a16' : '#b86c1f') : rnd() < .3 ? '#ffe68c' : '#fbc944'}" stroke="#9c5f16" stroke-width="2" stroke-opacity=".6"/><ellipse cx="${f(x - w * .25)}" cy="${f(y - 2.6)}" rx="${f(w * .4)}" ry="2.8" fill="#fffbe2" opacity="${dark ? .25 : .75}"/>`;
  }
  return s;
}

const dishes = {
  grilledcorn() {
    let s = plate(330) + `<ellipse cx="250" cy="352" rx="190" ry="44" fill="#a48f74" opacity=".5"/>`;
    // 막대에 꽂은 옥수수 두 개를 나란히 눕힌다
    const one = (x, y, a, k) => `<g transform="translate(${x} ${y}) rotate(${a}) scale(${k})">` + P('M-10 318 L10 318 L8 420 C4 428 -4 428 -8 420Z', 'url(#crust)') + cob(336, .3) + '</g>';
    s += one(66, 214, -78, .98) + one(62, 312, -86, 1.06);
    s += '<g transform="translate(262 262) rotate(4)">' + P('M-36 -10 L18 -26 L46 -6 L-8 14Z', '#fff2a8') + P('M-36 -10 L-8 14 L-8 34 L-36 8Z', '#f3d873') + P('M46 -6 L-8 14 L-8 34 L46 12Z', '#e5c25a') + '</g>';
    s += line('M250 298 C254 320 246 328 252 350 M286 288 C294 306 288 318 294 336', '#ffe98f', 12, .9);
    return s + shine(180, 280, 60, 9, -4, .5) + herb(396, 236, -40, 1.5);
  },
  carrotcake() {
    let s = plate(396);
    // 옆면: 빵 세 겹 사이에 크림
    const side = (y, h, g) => P(`M70 ${y} L330 ${y + 64} L330 ${y + 64 + h} L70 ${y + h}Z`, g) + P(`M330 ${y + 64} L446 ${y - 34} L446 ${y - 34 + h} L330 ${y + 64 + h}Z`, g) + P(`M330 ${y + 64} L446 ${y - 34} L446 ${y - 34 + h} L330 ${y + 64 + h}Z`, '#5a2c10', 'opacity=".16"');
    for (let i = 0; i < 3; i++) s += side(204 + i * 54, 44, 'url(#sponge)') + side(248 + i * 54, i < 2 ? 12 : 0, 'url(#cream)');
    for (let i = 0; i < 40; i++) { const q = rnd(.02, .98), l = Math.floor(rnd(0, 3)), x = 70 + 260 * q, y = 204 + l * 54 + 64 * q + rnd(8, 38); s += `<rect x="${f(x)}" y="${f(y)}" width="${f(rnd(8, 15))}" height="5" rx="2" transform="rotate(${f(rnd(-50, 50))} ${f(x)} ${f(y)})" fill="${rnd() < .7 ? '#f07d24' : '#7a451d'}" opacity=".85"/>`; }
    // 윗면의 크림
    s += P('M70 190 C150 150 300 128 446 154 L446 176 L330 270 L70 208Z', 'url(#cream)') + P('M70 190 L330 252 L330 276 C318 292 306 270 292 268 C278 266 270 280 256 262 C240 250 226 266 210 250 C192 236 180 254 164 238 C146 226 134 240 118 226 C100 214 86 224 70 208Z', '#fff8e6') + P('M330 252 L446 154 L446 178 C436 196 426 180 414 200 C404 216 392 206 382 226 C372 244 360 232 350 254 C344 268 336 270 330 276Z', '#eadbbd');
    // 위에 올린 작은 당근
    s += `<g transform="translate(236 188) rotate(26)">` + [-28, 0, 28].map(d => blade(46, -6, d - 10, 64, 13, d ? 'url(#lf2)' : 'url(#lf)')).join('') + P('M56 -8 C64 6 50 24 34 26 C-4 30 -50 26 -78 20 C-84 16 -82 8 -76 6 C-40 -10 24 -28 56 -8Z', 'url(#car)') + line('M20 -14 L24 0 M-10 -8 L-6 6 M-36 2 L-33 13', '#a8480f', 4, .6) + '</g>';
    return s + shine(150, 196, 60, 9, 12, .5);
  },
  tart() {
    let s = `<ellipse cx="256" cy="330" rx="226" ry="118" fill="#8f5a2a"/>`;
    for (let i = 0; i < 30; i++) { const a = i / 30 * 2 * Math.PI, x = 256 + 212 * Math.cos(a), y = 290 + 116 * Math.sin(a); s += `<ellipse cx="${f(x)}" cy="${f(y + (Math.sin(a) > 0 ? 18 : 0))}" rx="27" ry="${Math.sin(a) > 0 ? 38 : 26}" fill="url(#crust)" stroke="#9a6028" stroke-width="3.5" stroke-opacity=".5"/>`; }
    s += `<ellipse cx="256" cy="284" rx="196" ry="100" fill="#e7b46d"/><ellipse cx="256" cy="288" rx="184" ry="91" fill="#fbdf8d"/>`;
    const ring = (n, rx, ry, k, a0) => { const v = []; for (let i = 0; i < n; i++) { const a = a0 + i / n * 2 * Math.PI; v.push([256 + rx * Math.cos(a), 276 + ry * Math.sin(a), a, k]); } return v; };
    const all = [...ring(11, 144, 68, .92, .2), ...ring(6, 74, 34, .95, .5)].sort((p, q) => p[1] - q[1]);
    for (const [x, y, a, k] of all) s += berry(x, y, Math.cos(a) * 62 + (Math.sin(a) > 0 ? 0 : 180 - Math.cos(a) * 124), k);
    s += berry(256, 262, 0, 1.12) + herb(262, 232, -92, 1.5);
    return s + shine(150, 262, 26, 10, -24, .5) + shine(330, 330, 30, 8, -10, .4);
  },
  stew() {
    let b = soup('redsoup');
    const bits = [[118, 216, 0], [168, 196, 1], [214, 228, 2], [268, 198, 0], [322, 224, 1], [372, 204, 2], [402, 226, 0], [150, 246, 2], [254, 256, 1], [318, 256, 0]];
    for (const [x, y, k] of bits.sort((p, q) => p[1] - q[1])) b += k === 0 ? cube(x, y, 32, 'url(#pot)', '#cf9f4e') : k === 1 ? coin(x, y, 32, rnd(-14, 14)) : P(`M${x - 34} ${y + 6} C${x - 30} ${y - 26} ${x + 28} ${y - 28} ${x + 34} ${y + 4} C${x + 14} ${y + 20} ${x - 16} ${y + 20} ${x - 34} ${y + 6}Z`, 'url(#tom)') + line(`M${x - 20} ${y - 4} C${x - 6} ${y - 16} ${x + 10} ${y - 16} ${x + 22} ${y - 4}`, '#ffb59a', 5, .7);
    b += parsley(12, 90, 420, 196, 256);
    return bowl(b, herb(238, 206, -78, 1.7));
  },
  cornsoup() {
    let b = soup('cornsoup') + line('M120 226 C170 196 236 200 252 224 C264 244 320 246 344 226 C364 208 396 214 402 224', '#fffbe8', 12, .85);
    const at = [[196, 214], [222, 200], [246, 212], [214, 230], [240, 232], [268, 222], [266, 200], [290, 210], [284, 236], [178, 236], [312, 226], [230, 184], [256, 188]];
    for (const [x, y] of at.sort((p, q) => p[1] - q[1])) b += kernel(x + rnd(-3, 3), y + 6, 16, rnd(-40, 40));
    b += parsley(16, 96, 416, 196, 256);
    return bowl(b, herb(300, 208, -60, 1.4));
  },
  porridge() {
    let b = soup('pumsoup') + line('M110 218 C150 190 220 196 214 220 C208 240 160 236 168 220', '#ffe2a0', 10, .6);
    for (const [x, y, r] of [[196, 214, 27], [254, 198, 25], [306, 224, 28], [246, 242, 26], [352, 204, 23], [150, 238, 22]].sort((p, q) => p[1] - q[1])) b += `<ellipse cx="${x}" cy="${y + 9}" rx="${r + 3}" ry="${f(r * .62)}" fill="#b9661b" opacity=".45"/><circle cx="${x}" cy="${y - 4}" r="${r}" fill="url(#ball)"/>`;
    for (const [x, y, a] of [[212, 254, 24], [286, 252, -30], [322, 190, 12], [226, 178, -20], [392, 226, 40], [118, 214, -34]]) b += `<ellipse cx="${x}" cy="${y}" rx="15" ry="7" transform="rotate(${a} ${x} ${y})" fill="#7f9f4a" stroke="#4f6d2b" stroke-width="2.5"/>`;
    return bowl(b);
  },
  cabbageroll() {
    let s = plate(376) + P('M84 384 C96 334 200 322 262 330 C340 322 430 344 432 388 C424 424 330 440 256 436 C170 440 92 424 84 384Z', 'url(#redsoup)');
    const roll = (x, y, a, k) => {
      let v = `<g transform="translate(${x} ${y}) rotate(${a}) scale(${k})">` + P('M-138 8 C-142 -50 -96 -64 -40 -62 C30 -68 108 -66 132 -34 C148 -6 140 48 110 58 C50 72 -60 72 -112 58 C-132 50 -138 30 -138 8Z', 'url(#cab)', 'stroke="#6f9f52" stroke-width="4" stroke-opacity=".7"');
      v += line('M-126 14 C-60 -10 40 -14 134 0', '#f6fae2', 10, .95);
      for (const [x0, d] of [[-90, 1], [-44, 1], [4, 1], [52, 1], [96, 1], [-70, -1], [-20, -1], [30, -1], [76, -1]]) v += line(`M${x0} ${d > 0 ? 4 : -2} C${x0 + 12} ${d * 20} ${x0 + 22} ${d * 34} ${x0 + 36} ${d * 46}`, '#f6fae2', 5, .75);
      v += P('M-138 8 C-142 -40 -112 -60 -84 -62 C-108 -36 -112 20 -92 60 C-122 58 -136 34 -138 8Z', '#7fb257', 'opacity=".6"');
      return v + '</g>';
    };
    s += roll(176, 268, -14, .84) + roll(334, 262, 12, .84) + roll(256, 340, -3, .98);
    s += P('M196 306 C222 286 292 286 318 304 C330 322 318 352 304 346 C292 334 286 366 270 362 C256 352 248 372 234 356 C224 346 212 354 202 338 C196 326 190 316 196 306Z', 'url(#redsoup)') + herb(256, 316, -84, 1.5);
    return s + shine(150, 236, 34, 9, -18, .5) + shine(352, 232, 34, 9, 10, .45);
  },
  salad() {
    const leaf = (x, y, a, k, g = 'url(#cab)') => `<g transform="translate(${x} ${y}) rotate(${a}) scale(${k})">` + P('M0 30 C-34 22 -78 0 -76 -44 C-80 -72 -56 -74 -50 -94 C-36 -114 -18 -98 -4 -112 C16 -118 28 -98 44 -96 C66 -84 58 -64 72 -48 C78 -10 36 26 0 30Z', g, 'stroke="#5f8f43" stroke-width="3.5" stroke-opacity=".55"') + line('M0 24 C-2 -20 -2 -60 2 -98 M-1 0 C-18 -12 -34 -28 -44 -50 M1 0 C18 -12 34 -28 44 -52', '#f4f9df', 6, .9) + '</g>';
    let top = leaf(134, 192, -52, 1.02, 'url(#cab2)') + leaf(378, 190, 50, 1.02, 'url(#cab2)') + leaf(200, 160, -20, 1.06) + leaf(310, 158, 20, 1.06) + leaf(256, 148, 0, 1.02, 'url(#lf2)') + leaf(164, 216, -34, .86) + leaf(350, 216, 34, .86);
    const wedge = (x, y, a, k = 1) => `<g transform="translate(${x} ${y}) rotate(${a}) scale(${k})">` + P('M-54 0 C-44 40 44 40 54 0 C30 -14 -30 -14 -54 0Z', 'url(#tom)') + P('M-42 2 C-30 -8 30 -8 42 2 C28 22 -28 22 -42 2Z', '#ffb08f') + [-20, 0, 20].map(u => `<ellipse cx="${u}" cy="6" rx="6" ry="4" fill="#ffe9a8"/>`).join('') + '</g>';
    top += wedge(176, 190, -16, 1.05) + wedge(336, 186, 18, 1.05) + wedge(262, 236, 4, 1.12);
    for (const [x, y, a, l] of [[222, 152, 28, 84], [250, 178, -16, 92], [204, 214, 14, 78], [290, 206, -34, 84], [300, 142, 48, 74], [340, 230, 10, 66], [136, 222, -22, 60]]) top += `<g transform="translate(${x} ${y}) rotate(${a})">` + P(`M${-l / 2} -7 C${-l / 4} -15 ${l / 4} 1 ${l / 2} -7 L${l / 2} 6 C${l / 4} 14 ${-l / 4} -2 ${-l / 2} 6Z`, 'url(#car)', 'stroke="#b9560f" stroke-width="2" stroke-opacity=".5"') + '</g>';
    for (const [x, y] of [[230, 200], [312, 178], [186, 246], [356, 206], [268, 158], [150, 176]]) top += kernel(x, y, 11, rnd(-40, 40));
    return bowl(`<ellipse cx="256" cy="222" rx="196" ry="60" fill="#5f8f43"/>`, top + P('M58 222 C96 292 180 296 256 296 C332 296 416 292 454 222 C430 262 350 276 256 276 C162 276 82 262 58 222Z', 'url(#woodrim)'));
  },
  hotpot() {
    let b = soup('broth');
    const leaf = (x, y, a, k) => `<g transform="translate(${x} ${y}) rotate(${a}) scale(${k})">` + P('M0 30 C-34 22 -78 0 -76 -44 C-80 -72 -56 -74 -50 -94 C-36 -114 -18 -98 -4 -112 C16 -118 28 -98 44 -96 C66 -84 58 -64 72 -48 C78 -10 36 26 0 30Z', 'url(#cab)', 'stroke="#5f8f43" stroke-width="3.5" stroke-opacity=".55"') + line('M0 24 C-2 -20 -2 -60 2 -98 M-1 0 C-18 -12 -34 -28 -44 -50 M1 0 C18 -12 34 -28 44 -52', '#f4f9df', 6, .9) + '</g>';
    let top = leaf(142, 200, -44, .98) + leaf(196, 176, -16, .98) + leaf(250, 172, 8, .86);
    top += `<g transform="translate(330 118) rotate(24) scale(.62)">${cob(150, 0)}</g><g transform="translate(392 146) rotate(40) scale(.58)">${cob(140, 0)}</g>`;
    // 호박 조각
    const slice = (x, y, a) => `<g transform="translate(${x} ${y}) rotate(${a})">` + P('M-62 0 C-48 -46 48 -46 62 0 C44 -16 -44 -16 -62 0Z', '#4f7a38') + P('M-62 0 C-44 -34 44 -34 62 0 C52 38 -52 38 -62 0Z', 'url(#pum)') + P('M-34 4 C-20 -10 20 -10 34 4 C22 20 -22 20 -34 4Z', '#ffd88c', 'opacity=".8"') + '</g>';
    top += slice(272, 204, -6) + slice(214, 232, 8);
    top += cube(330, 214, 34, 'url(#pot)', '#cf9f4e') + cube(384, 212, 30, 'url(#pot)', '#cf9f4e');
    top += P('M112 224 C110 188 168 176 190 206 C196 236 126 250 112 224Z', 'url(#tom)') + line('M150 186 C148 206 150 222 154 236', '#ffb59a', 5, .6) + herb(150, 194, -90, .7);
    top += coin(284, 256, 34, 4) + coin(338, 258, 30, -10) + coin(172, 258, 30, 8) + parsley(7, 200, 330, 206, 246);
    top += P('M46 214 C60 276 150 292 256 292 C362 292 452 276 466 214 C446 262 350 282 256 282 C162 282 66 262 46 214Z', 'url(#clayrim)') + `<ellipse cx="20" cy="246" rx="26" ry="19" fill="url(#clay)"/><ellipse cx="492" cy="246" rx="26" ry="19" fill="url(#clay)"/>`;
    return bowl(b, top, 'clay');
  },
};

// 상태 표시줄의 아이콘은 게임의 칼, 깃털, 방패 아이콘처럼 크림색 면에 굵은 적갈색 테두리다
const dirty = () => {
  const ink = '#5b1e22', wave = (x, y) => `<path d="M${x} ${y} C${x - 32} ${y - 26} ${x + 32} ${y - 50} ${x} ${y - 78} C${x - 20} ${y - 96} ${x + 6} ${y - 112} ${x + 4} ${y - 122}" fill="none" stroke-linecap="round" `;
  let s = [[178, 158], [256, 146], [334, 158]].map(([x, y]) => wave(x, y) + `stroke="${ink}" stroke-width="36"/>` + wave(x, y) + `stroke="#d9c27c" stroke-width="15"/>`).join('');
  // 고양이 얼굴. 귀가 양옆으로 처져 있다
  s += `<path d="M92 300 C66 252 34 196 38 150 C40 130 58 128 74 138 C112 160 142 188 160 212 C190 200 222 194 256 194 C290 194 322 200 352 212 C370 188 400 160 438 138 C454 128 472 130 474 150 C478 196 446 252 420 300 C436 330 442 352 440 372 C434 446 350 488 256 488 C162 488 78 446 72 372 C70 352 76 330 92 300Z" fill="#f4e4bd" stroke="${ink}" stroke-width="17" stroke-linejoin="round"/>`;
  s += `<path d="M82 388 C98 444 176 477 256 477 C336 477 414 444 430 388 C402 424 330 446 256 446 C182 446 110 424 82 388Z" fill="#dcc391"/>`;
  s += `<path d="M64 166 C68 202 84 240 100 266 C108 248 120 234 134 222 C116 200 92 180 64 166Z M448 166 C444 202 428 240 412 266 C404 248 392 234 378 222 C396 200 420 180 448 166Z" fill="#e0a08f"/>`;
  s += `<path d="M136 314 L202 338 L138 364 M376 314 L310 338 L374 364" fill="none" stroke="${ink}" stroke-width="19" stroke-linecap="round" stroke-linejoin="round"/>`; // 질끈 감은 눈
  s += `<path d="M186 418 C200 398 214 398 228 415 C242 432 256 432 270 415 C284 398 298 398 312 418" fill="none" stroke="${ink}" stroke-width="16" stroke-linecap="round"/>`;
  s += `<path d="M238 362 L274 362 L256 383Z" fill="#c8685f" stroke="${ink}" stroke-width="9" stroke-linejoin="round"/>`;
  return s + `<path d="M424 250 C450 288 462 308 462 328 C462 350 444 366 424 366 C404 366 386 350 386 328 C386 308 398 288 424 250Z" fill="#a9cfd8" stroke="${ink}" stroke-width="15" stroke-linejoin="round"/><path d="M404 326 C404 338 412 347 422 349" fill="none" stroke="#eefafc" stroke-width="10" stroke-linecap="round"/>`; // 식은땀
};

// 한 장에 가로 3개. 순서는 Crops.cs의 작물, Dishes.cs의 요리 순서와 같다
const SHEETS = {
  'icons.png': ['carrot', 'tomato', 'strawberry', 'corn', 'pumpkin', 'cabbage'].map(n => icons[n]),
  'dishes.png': ['grilledcorn', 'carrotcake', 'tart', 'stew', 'cornsoup', 'porridge', 'cabbageroll', 'salad', 'hotpot'].map(n => dishes[n]),
}, CELL = 256, EDGE = 5;

(async () => {
  const b = await chromium.launch();
  for (const [file, draw] of Object.entries(SHEETS)) {
    const w = CELL * 3, h = CELL * Math.ceil(draw.length / 3);
    const p = await b.newPage({ viewport: { width: w, height: h } });
    // 그림마다 자르기 틀의 이름이 겹치지 않게 번호를 붙인다
    const cells = draw.map((d, i) => { seed = 7; return `<svg x="${i % 3 * CELL}" y="${Math.floor(i / 3) * CELL}" width="${CELL}" height="${CELL}" viewBox="0 0 512 512"><g class="i" filter="url(#wc)">${d().replace(/id="in"/g, `id="in${i}"`).replace(/#in\)/g, `#in${i})`)}</g></svg>`; });
    await p.setContent(`<body style="margin:0"><svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}"><defs>${defs}</defs>${cells.join('')}</svg>`);
    // 그림이 칸을 꽉 채우게 맞춘다. 번지는 만큼(9)은 남긴다
    await p.evaluate(([cell, edge]) => {
      for (const g of document.querySelectorAll('.i')) {
        const r = g.getBBox(), side = (Math.max(r.width, r.height) + 18) * cell / (cell - 2 * edge);
        g.parentNode.setAttribute('viewBox', `${r.x + r.width / 2 - side / 2} ${r.y + r.height / 2 - side / 2} ${side} ${side}`);
      }
    }, [CELL, EDGE]);
    fs.writeFileSync(path.join(process.argv[2], file), await p.screenshot({ omitBackground: true }));
    await p.close();
  }
  const p = await b.newPage({ viewport: { width: CELL, height: CELL } });
  await p.setContent(`<body style="margin:0"><svg xmlns="http://www.w3.org/2000/svg" width="${CELL}" height="${CELL}" viewBox="0 -4 512 512">${dirty()}</svg>`);
  fs.writeFileSync(path.join(process.argv[2], 'status.png'), await p.screenshot({ omitBackground: true }));
  await b.close();
})();
