// 브라우저 E2E: 모바일 뷰포트에서 데모 게임 추가 → 실행 → 이동 → 대화 → 선택지 → 맵 이동
// 실행: node tests/e2e.mjs [스크린샷 폴더]
import { createRequire } from 'node:module';
const { chromium, devices } = createRequire(import.meta.url)('playwright');
import { spawn } from 'node:child_process';
import assert from 'node:assert/strict';

const outDir = process.argv[2];
const PORT = 8765;
const server = spawn(process.execPath, ['tools/serve.mjs', String(PORT)], { stdio: 'ignore' });
await new Promise((r) => setTimeout(r, 600));
const browser = await chromium.launch();
const errors = [];
try {
  const ctx = await browser.newContext({ ...devices['Pixel 7'] });
  const page = await ctx.newPage();
  page.on('pageerror', (e) => errors.push(e.message));
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  await page.goto(`http://localhost:${PORT}/`);
  await page.click('#add-demo');
  await page.waitForSelector('#game-list li .btn.primary');
  if (outDir) await page.screenshot({ path: `${outDir}/1-library.png` });
  await page.click('#game-list li .btn.primary');
  await page.waitForSelector('#dialog:not([hidden])');
  await page.click('#dialog-body .btn.primary'); // 처음부터
  await page.waitForTimeout(500);
  const pos = () => page.evaluate(() => window.__game && { x: window.__game.hero.x, y: window.__game.hero.y, map: window.__game.mapId });
  assert.deepEqual(await pos(), { x: 10, y: 8, map: 0 }, '시작 위치');

  // 터치 D-패드로 위로 이동: dpad 상단 영역을 길게 누름
  const hold = async (sel, dx, dy, ms) => {
    const b = await page.locator(sel).boundingBox();
    const x = b.x + b.width / 2 + dx * b.width / 2.5, y = b.y + b.height / 2 + dy * b.height / 2.5;
    await page.mouse.move(x, y); await page.mouse.down(); await page.waitForTimeout(ms); await page.mouse.up();
  };
  await hold('.dpad', 0, -1, 120);  // 위로 1칸 → (10,7)
  await page.waitForTimeout(400);
  await hold('.dpad', -1, 0, 120);  // 왼쪽 → (9,7)
  await page.waitForTimeout(400);
  const p1 = await pos();
  assert.equal(p1.y, 7); assert.ok(p1.x <= 9, `왼쪽 이동 ${JSON.stringify(p1)}`);
  // 촌장(8,6) 아래 (8,7) 로 맞춘 뒤 위를 바라보고 A
  await page.evaluate(() => { const h = window.__game.hero; h.place(8, 7); h.dir = 8; });
  await page.locator('[data-key=ok]').dispatchEvent('pointerdown', { pointerId: 5 });
  await page.waitForTimeout(80);
  await page.locator('[data-key=ok]').dispatchEvent('pointerup', { pointerId: 5 });
  await page.waitForSelector('.msg:not([hidden])');
  await page.waitForTimeout(800);
  const msg = await page.textContent('.msg-text');
  assert.match(msg, /데모 마을/);
  if (outDir) await page.screenshot({ path: `${outDir}/2-message.png` });
  await page.click('.msg');                 // 메시지 넘기기 (탭)
  await page.waitForSelector('.choices:not([hidden])');
  if (outDir) await page.screenshot({ path: `${outDir}/3-choices.png` });
  for (let i = 0; i < 3; i++) {
    await page.click('.choice >> nth=0');    // 변수 테스트
    await page.waitForSelector('.msg:not([hidden])');
    for (let k = 0; k < 6 && await page.isVisible('.msg'); k++) { await page.click('.msg'); await page.waitForTimeout(120); }
    await page.waitForTimeout(150);
    if (i < 2) {
      await page.evaluate(() => { window.__game.input.triggered.add('ok'); });
      await page.waitForTimeout(100);
      await page.waitForSelector('.msg:not([hidden])');
      await page.click('.msg'); // 1회: 타이핑 완료
      await page.click('.msg'); // 2회: 닫기
      await page.waitForSelector('.choices:not([hidden])');
    }
  }
  const v0 = await page.evaluate(() => window.__game.vars.normal.get(0));
  assert.equal(v0, 3, '변수0');
  // 소녀의 페이지 2 (조건 변수0>=3) 활성화 확인
  const girlPage = await page.evaluate(() => window.__game.findEvent(1).data.pages.indexOf(window.__game.findEvent(1).activePage));
  assert.equal(girlPage, 1, '페이지 조건');
  // 워프 접촉 → 동굴
  await page.evaluate(() => { const h = window.__game.hero; h.place(12, 18); h.dir = 2; });
  await hold('.dpad', 0, 1, 200);
  await page.waitForTimeout(1200);
  assert.equal((await pos()).map, 1, '맵 이동');
  if (outDir) await page.screenshot({ path: `${outDir}/4-cave.png` });
  // 가로 화면
  await page.setViewportSize({ width: 915, height: 412 });
  await page.waitForTimeout(300);
  await page.evaluate(() => { window.__game.loadMap(0, 18, 9); });
  await page.waitForTimeout(600);
  if (outDir) await page.screenshot({ path: `${outDir}/5-landscape.png` });
  // 저장/불러오기
  await page.click('#menu-btn');
  await page.click('.slots[data-act=save] .btn >> nth=0');
  await page.waitForTimeout(300);
  await page.click('#menu-close');
  const unsupported = await page.evaluate(() => [...window.__game.unsupportedSeen.keys()]);
  assert.deepEqual(unsupported, []);
  assert.deepEqual(errors, [], `콘솔 오류: ${errors.join('\n')}`);
  console.log('E2E OK');
} finally {
  await browser.close();
  server.kill();
}
