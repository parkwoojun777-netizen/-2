// 앱 셸: 게임 라이브러리, 로딩, 메인 루프, 메뉴
import { VFS, entriesFromFiles, saveGame, listGames, deleteGame, loadGameVFS, putSave, getSave } from './fs/vfs.js';
import { Game } from './engine/game.js';
import { Input } from './engine/input.js';
import { GameUI } from './engine/ui.js';
import { ProtectedError } from './wolf/formats.js';

const $ = (s) => document.querySelector(s);
const SETTINGS_KEY = 'wolf-mobile-settings';
const settings = Object.assign({ noClip: false, instantText: false, diagonal: false, sound: true, padOpacity: 0.55, padScale: 1 },
  safeJSON(localStorage.getItem(SETTINGS_KEY)));
function safeJSON(s) { try { return JSON.parse(s) || {}; } catch { return {}; } }
function saveSettings() { try { localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings)); } catch { /* 무시 */ } }

let game = null, currentId = null, rafId = 0, logLines = [];
const input = new Input();
input.bindTouch($('#play'));

// ---------- 공통 UI ----------
function toast(msg, ms = 2500) {
  const t = $('#toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(toast.tm); toast.tm = setTimeout(() => { t.hidden = true; }, ms);
}
function loading(text) {
  if (text === false) { $('#loading').hidden = true; return; }
  $('#loading').hidden = false; $('#loading-text').textContent = text;
}
function dialog(title, bodyHTML, buttons) {
  return new Promise((res) => {
    $('#dialog-title').textContent = title;
    const body = $('#dialog-body'); body.innerHTML = bodyHTML || '';
    for (const b of buttons) {
      const el = document.createElement('button');
      el.className = `btn ${b.cls || ''}`; el.textContent = b.label;
      el.onclick = () => { $('#dialog').hidden = true; res(b.value); };
      body.appendChild(el);
    }
    $('#dialog').hidden = false;
  });
}
function log(m) {
  logLines.push(m); if (logLines.length > 300) logLines.shift();
  console.log('[wolf]', m);
  if (!$('#log').hidden) $('#log').textContent = logLines.join('\n');
}

// ---------- 라이브러리 ----------
async function refreshLibrary() {
  const ul = $('#game-list'); ul.innerHTML = '';
  let games = [];
  try { games = await listGames(); } catch (e) { toast(`저장소 오류: ${e.message}`); }
  if (!games.length) { ul.innerHTML = '<li class="empty">추가된 게임이 없습니다</li>'; return; }
  for (const g of games) {
    const li = document.createElement('li');
    li.innerHTML = `<div class="t"><b></b><small>${new Date(g.added).toLocaleDateString()}</small></div>`;
    li.querySelector('b').textContent = g.title;
    const play = Object.assign(document.createElement('button'), { className: 'btn primary sm', textContent: '플레이' });
    play.onclick = () => openGame(g.id);
    const del = Object.assign(document.createElement('button'), { className: 'btn sm danger', textContent: '삭제' });
    del.onclick = async () => {
      if (await dialog('삭제할까요?', `<p>${escapeHTML(g.title)} 과(와) 저장 데이터가 기기에서 지워집니다.</p>`, [{ label: '삭제', value: true, cls: 'danger' }, { label: '취소', value: false }])) {
        await deleteGame(g.id); refreshLibrary();
      }
    };
    li.append(play, del);
    ul.appendChild(li);
  }
}
const escapeHTML = (s) => String(s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

async function addGame(fileList) {
  if (!fileList?.length) return;
  loading('파일 읽는 중…');
  try {
    const src = await entriesFromFiles(fileList);
    const vfs = new VFS(src.entries);
    if (!vfs.valid) {
      const wolf = vfs.wolfArchives();
      loading(false);
      await dialog('게임 데이터를 찾지 못했습니다',
        wolf.length ? `<p>.wolf 아카이브(${wolf.length}개)만 있습니다. PC에서 언팩 도구로 풀어 Data 폴더를 만든 뒤 다시 추가해 주세요.</p>`
          : '<p>BasicData 폴더가 들어 있는 Data 폴더(또는 게임 폴더)를 선택해 주세요.</p>', [{ label: '확인' }]);
      return;
    }
    let title = fileList[0].name.replace(/\.zip$/i, '');
    if (src.kind === 'files') title = (fileList[0].webkitRelativePath || '').split('/')[0] || title;
    try {
      const { parseGameDat } = await import('./wolf/formats.js');
      const gd = vfs.has('Game.dat') ? await vfs.read('Game.dat') : vfs.has('BasicData/Game.dat') ? await vfs.read('BasicData/Game.dat') : null;
      if (gd) { const info = parseGameDat(gd); if (info.title) title = info.title; }
    } catch { /* 제목은 파일명 사용 */ }
    loading('기기에 저장 중…');
    await saveGame(title, src);
    toast(`추가됨: ${title}`);
    refreshLibrary();
  } catch (e) {
    toast(`추가 실패: ${e.message}`, 5000);
  } finally {
    loading(false);
  }
}
$('#pick-zip').addEventListener('change', (e) => { addGame(e.target.files); e.target.value = ''; });
$('#add-demo').addEventListener('click', async () => {
  try {
    const r = await fetch('sample/wolf-demo.zip');
    if (!r.ok) throw new Error(r.statusText);
    addGame([new File([await r.blob()], 'wolf-demo.zip', { type: 'application/zip' })]);
  } catch (e) { toast(`데모를 불러오지 못했습니다: ${e.message}`); }
});
$('#pick-dir').addEventListener('change', (e) => { addGame(e.target.files); e.target.value = ''; });

// ---------- 게임 실행 ----------
async function openGame(id) {
  loading('게임 불러오는 중…');
  logLines = [];
  try {
    const { vfs, title } = await loadGameVFS(id);
    currentId = id;
    $('#library').hidden = true; $('#play').hidden = false;
    const ui = new GameUI($('#play'), input, { exit: () => quitGame() });
    game = new Game({
      canvas: $('#screen'), vfs, ui, input, gameId: id, logger: log,
      settings: Object.assign(settings, {
        onSave: (slot, snap) => putSave(`${id}:${slot}`, snap).then(() => toast(`슬롯 ${slot}에 저장`)),
        onLoad: (slot) => loadSlot(slot),
      }),
    });
    game.audio.enabled = settings.sound;
    window.__game = game; // 디버깅/테스트용
    await game.init((s) => loading(`불러오는 중… ${s}`));
    $('#menu-title').textContent = title;
    fillMapSelect();
    fit();
    loading(false);
    const saves = await listSaves(id);
    const choice = await dialog(title, game.maps.length ? '' : '<p>맵이 없습니다.</p>', [
      { label: '처음부터', value: 'new', cls: 'primary' },
      ...saves.map((s) => ({ label: `이어하기 — 슬롯 ${s.slot} (${new Date(s.time).toLocaleString()})`, value: s.slot })),
      { label: '라이브러리로', value: 'back' },
    ]);
    if (choice === 'back') { quitGame(); return; }
    if (choice === 'new') await game.start();
    else await loadSlot(choice);
    loop();
  } catch (e) {
    loading(false);
    console.error(e);
    await dialog('실행할 수 없습니다', `<p>${escapeHTML(e instanceof ProtectedError ? e.message : e.message || e)}</p>`, [{ label: '확인' }]);
    quitGame();
  }
}

async function listSaves(id) {
  const out = [];
  for (let s = 1; s <= 5; s++) { try { const r = await getSave(`${id}:${s}`); if (r) out.push({ slot: s, time: r.time }); } catch { /* 무시 */ } }
  return out;
}
async function loadSlot(slot) {
  const r = await getSave(`${currentId}:${slot}`);
  if (!r) { toast('저장 데이터 없음'); return; }
  await game.restore(r.data);
  toast(`슬롯 ${slot} 불러옴`);
}

function loop() {
  cancelAnimationFrame(rafId);
  let last = performance.now(), acc = 0;
  const step = 1000 / 60;
  const tick = (now) => {
    rafId = requestAnimationFrame(tick);
    if (!game) return;
    acc += Math.min(250, now - last); last = now;
    if (!$('#menu').hidden) { acc = 0; return; }
    let n = 0;
    while (acc >= step && n++ < 5) { game.update(); acc -= step; }
    game.render();
  };
  rafId = requestAnimationFrame(tick);
}

function quitGame() {
  cancelAnimationFrame(rafId);
  if (game) game.audio.stopAll();
  game = null; currentId = null;
  $('#menu').hidden = true;
  $('#play').hidden = true; $('#library').hidden = false;
  refreshLibrary();
}

// ---------- 화면 맞춤 ----------
function fit() {
  if (!game) return;
  const stage = $('.stage');
  const W = game.screenW, H = game.screenH;
  const sw = stage.clientWidth, sh = stage.clientHeight;
  let scale = Math.min(sw / W, sh / H);
  if (scale >= 1) scale = Math.max(1, Math.floor(scale * 4) / 4);
  const cw = Math.floor(W * scale), ch = Math.floor(H * scale);
  const c = $('#screen');
  c.style.width = `${cw}px`; c.style.height = `${ch}px`;
  const ov = $('.overlay');
  Object.assign(ov.style, { width: `${cw}px`, height: `${ch}px`, left: `${(sw - cw) / 2}px`, top: `${(sh - ch) / 2}px` });
  document.documentElement.style.setProperty('--msg-font', `${Math.max(12, Math.round(ch / 20))}px`);
}
addEventListener('resize', fit);
addEventListener('orientationchange', () => setTimeout(fit, 200));

// ---------- 메뉴 ----------
function applyPadSettings() {
  document.documentElement.style.setProperty('--pad-op', settings.padOpacity);
  document.documentElement.style.setProperty('--pad-scale', settings.padScale);
}
applyPadSettings();
for (const el of document.querySelectorAll('[data-set]')) {
  const k = el.dataset.set;
  if (el.type === 'checkbox') el.checked = !!settings[k]; else el.value = settings[k];
  el.addEventListener('input', () => {
    settings[k] = el.type === 'checkbox' ? el.checked : parseFloat(el.value);
    if (k === 'sound' && game) { game.audio.enabled = settings.sound; if (!settings.sound) game.audio.stopAll(); }
    applyPadSettings(); saveSettings();
  });
}
for (const span of document.querySelectorAll('.slots')) {
  for (let s = 1; s <= 5; s++) {
    const b = Object.assign(document.createElement('button'), { className: 'btn sm', textContent: String(s) });
    b.onclick = async () => {
      if (!game) return;
      if (span.dataset.act === 'save') await putSave(`${currentId}:${s}`, game.snapshot()).then(() => toast(`슬롯 ${s}에 저장`));
      else { await loadSlot(s); $('#menu').hidden = true; }
    };
    span.appendChild(b);
  }
}
function fillMapSelect() {
  const sel = $('#map-select'); sel.innerHTML = '';
  game.maps.forEach((m, i) => { if (m) sel.add(new Option(`${i}: ${m.name}`, i)); });
}
$('#map-go').onclick = async () => {
  if (!game) return;
  try { await game.loadMap(+$('#map-select').value, -1, -1); game.running = true; $('#menu').hidden = true; loop(); }
  catch (e) { toast(e.message); }
};
$('#menu-btn').onclick = () => { $('#menu').hidden = false; };
$('#menu-close').onclick = () => { $('#menu').hidden = true; };
$('#show-log').onclick = () => { const l = $('#log'); l.hidden = !l.hidden; l.textContent = logLines.join('\n'); };
$('#quit').onclick = () => quitGame();
$('#fullscreen').onclick = async () => {
  try {
    if (document.fullscreenElement) await document.exitFullscreen();
    else { await document.documentElement.requestFullscreen(); await screen.orientation?.lock?.('landscape').catch(() => {}); }
  } catch { toast('이 브라우저는 전체 화면을 지원하지 않습니다'); }
  setTimeout(fit, 300);
};
// 화면 탭으로 메시지 넘기기
$('#screen').addEventListener('pointerdown', () => { if (game?.ui.messageActive) game.ui.advance(); });

// 서비스 워커 (오프라인 실행 / 홈 화면 설치)
if ('serviceWorker' in navigator && location.protocol !== 'file:') navigator.serviceWorker.register('sw.js').catch(() => {});

refreshLibrary();
