// 오프라인 캐시 (앱 셸만. 게임 데이터는 IndexedDB 에 저장됨)
const CACHE = 'wolf-mobile-v1';
const SHELL = ['./', './index.html', './style.css', './manifest.webmanifest', './icons/icon.svg',
  './js/main.js', './js/fs/vfs.js', './js/fs/zip.js', './js/wolf/reader.js', './js/wolf/formats.js',
  './js/engine/game.js', './js/engine/vars.js', './js/engine/interpreter.js', './js/engine/text.js', './js/engine/chara.js',
  './js/engine/tilemap.js', './js/engine/pictures.js', './js/engine/assets.js', './js/engine/input.js', './js/engine/ui.js'];
self.addEventListener('install', (e) => { e.waitUntil(caches.open(CACHE).then((c) => c.addAll(SHELL)).then(() => self.skipWaiting())); });
self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys().then((ks) => Promise.all(ks.filter((k) => k !== CACHE).map((k) => caches.delete(k)))).then(() => self.clients.claim()));
});
self.addEventListener('fetch', (e) => {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  // 네트워크 우선, 실패 시 캐시 (업데이트 반영 + 오프라인 지원)
  e.respondWith(fetch(e.request).then((r) => {
    const copy = r.clone();
    caches.open(CACHE).then((c) => c.put(e.request, copy));
    return r;
  }).catch(() => caches.match(e.request, { ignoreSearch: true })));
});
