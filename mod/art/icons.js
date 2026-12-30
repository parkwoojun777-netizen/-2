// 가방에 보이는 작물 아이콘을 수채화풍으로 그려 PNG로 저장한다.
// 사용법: node icons.js <출력.png>   (playwright 필요. 만든 그림을 저장소에 함께 두므로 모드를 빌드할 때는 필요 없다)
const { chromium } = require('playwright');
const fs = require('fs');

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
<linearGradient id="stm" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#a9b566"/><stop offset="1" stop-color="#5f7a35"/></linearGradient>`;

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

// 한 장에 가로 3개, 세로 2개. 순서는 Crops.cs의 작물 순서와 같다
const ORDER = ['carrot', 'tomato', 'strawberry', 'corn', 'pumpkin', 'cabbage'], CELL = 256, EDGE = 5;

(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: CELL * 3, height: CELL * 2 } });
  const cells = ORDER.map((name, i) => { seed = 7; return `<svg x="${i % 3 * CELL}" y="${Math.floor(i / 3) * CELL}" width="${CELL}" height="${CELL}" viewBox="0 0 512 512"><g class="i" filter="url(#wc)">${icons[name]()}</g></svg>`; });
  await p.setContent(`<body style="margin:0"><svg xmlns="http://www.w3.org/2000/svg" width="${CELL * 3}" height="${CELL * 2}"><defs>${defs}</defs>${cells.join('')}</svg>`);
  // 그림이 칸을 꽉 채우게 맞춘다. 번지는 만큼(9)은 남긴다
  await p.evaluate(([cell, edge]) => {
    for (const g of document.querySelectorAll('.i')) {
      const r = g.getBBox(), side = (Math.max(r.width, r.height) + 18) * cell / (cell - 2 * edge);
      g.parentNode.setAttribute('viewBox', `${r.x + r.width / 2 - side / 2} ${r.y + r.height / 2 - side / 2} ${side} ${side}`);
    }
  }, [CELL, EDGE]);
  fs.writeFileSync(process.argv[2], await p.screenshot({ omitBackground: true }));
  await b.close();
})();
