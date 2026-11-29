// 대소문자 무시 가상 파일시스템 + IndexedDB 게임 라이브러리
import { readZip } from './zip.js';

const norm = (p) => p.replace(/\\/g, '/').replace(/^\.?\//, '').replace(/\/+/g, '/').toLowerCase();
const MIME = { png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg', bmp: 'image/bmp', gif: 'image/gif',
  ogg: 'audio/ogg', mp3: 'audio/mpeg', wav: 'audio/wav', mid: 'audio/midi', midi: 'audio/midi', m4a: 'audio/mp4' };

export class VFS {
  constructor(entries) {
    this.map = new Map();
    for (const e of entries) this.map.set(norm(e.path), e);
    this.root = this.findRoot();
    this.urlCache = new Map();
    this.bytesCache = new Map();
  }
  /** Data 폴더(BasicData 가 있는 곳)를 찾는다 */
  findRoot() {
    let best = null;
    for (const k of this.map.keys()) {
      const i = k.indexOf('basicdata/');
      if (i >= 0 && (i === 0 || k[i - 1] === '/')) {
        const root = k.slice(0, i);
        if (best === null || root.length < best.length) best = root;
      }
    }
    return best;
  }
  get valid() { return this.root !== null; }
  wolfArchives() { return [...this.map.keys()].filter((k) => k.endsWith('.wolf')); }
  resolve(path) {
    if (!path) return null;
    const base = this.root + norm(path);
    if (this.map.has(base)) return base;
    if (this.map.has(norm(path))) return norm(path);
    // 확장자 생략/변경 대응
    const noext = base.replace(/\.[a-z0-9]+$/, '');
    for (const ext of ['png', 'bmp', 'jpg', 'jpeg', 'gif', 'ogg', 'mp3', 'wav', 'mid']) {
      if (this.map.has(`${noext}.${ext}`)) return `${noext}.${ext}`;
    }
    return null;
  }
  has(path) { return this.resolve(path) !== null; }
  list(prefix) {
    const p = this.root + norm(prefix);
    return [...this.map.keys()].filter((k) => k.startsWith(p)).map((k) => k.slice(this.root.length));
  }
  async read(path) {
    const k = this.resolve(path);
    if (!k) throw new Error(`파일 없음: ${path}`);
    if (this.bytesCache.has(k)) return this.bytesCache.get(k);
    const pr = this.map.get(k).read();
    this.bytesCache.set(k, pr);
    return pr;
  }
  async url(path) {
    const k = this.resolve(path);
    if (!k) return null;
    if (!this.urlCache.has(k)) {
      this.urlCache.set(k, (async () => {
        const bytes = await this.read(path);
        const ext = k.split('.').pop();
        return URL.createObjectURL(new Blob([bytes], { type: MIME[ext] || 'application/octet-stream' }));
      })());
    }
    return this.urlCache.get(k);
  }
}

// ---------- 입력 소스 → entries ----------
export async function entriesFromFiles(fileList) {
  const files = [...fileList];
  if (files.length === 1 && /\.zip$/i.test(files[0].name)) return { kind: 'zip', blob: files[0], entries: await readZip(files[0]) };
  const entries = files.map((f) => ({ path: f.webkitRelativePath || f.name, size: f.size, blob: f, read: async () => new Uint8Array(await f.arrayBuffer()) }));
  return { kind: 'files', entries };
}

// ---------- IndexedDB 라이브러리 ----------
const DB_NAME = 'wolf-mobile';
function openDB() {
  return new Promise((res, rej) => {
    const rq = indexedDB.open(DB_NAME, 1);
    rq.onupgradeneeded = () => {
      const db = rq.result;
      db.createObjectStore('games', { keyPath: 'id' });
      db.createObjectStore('saves', { keyPath: 'key' });
    };
    rq.onsuccess = () => res(rq.result);
    rq.onerror = () => rej(rq.error);
  });
}
async function tx(store, mode, fn) {
  const db = await openDB();
  return new Promise((res, rej) => {
    const t = db.transaction(store, mode);
    const s = t.objectStore(store);
    const r = fn(s);
    t.oncomplete = () => res(r && 'result' in r ? r.result : undefined);
    t.onerror = () => rej(t.error);
  });
}

export async function saveGame(title, source) {
  const id = `g${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
  const rec = { id, title, added: Date.now() };
  if (source.kind === 'zip') rec.zip = source.blob;
  else rec.files = source.entries.map((e) => ({ path: e.path, blob: e.blob }));
  await tx('games', 'readwrite', (s) => s.put(rec));
  return id;
}
export async function listGames() {
  const all = await tx('games', 'readonly', (s) => s.getAll());
  return (all || []).map(({ id, title, added }) => ({ id, title, added })).sort((a, b) => b.added - a.added);
}
export async function deleteGame(id) {
  await tx('games', 'readwrite', (s) => s.delete(id));
}
export async function loadGameVFS(id) {
  const rec = await tx('games', 'readonly', (s) => s.get(id));
  if (!rec) throw new Error('게임을 찾을 수 없습니다');
  let entries;
  if (rec.zip) entries = await readZip(rec.zip);
  else entries = rec.files.map((f) => ({ path: f.path, size: f.blob.size, read: async () => new Uint8Array(await f.blob.arrayBuffer()) }));
  return { vfs: new VFS(entries), title: rec.title };
}
export async function putSave(key, data) { await tx('saves', 'readwrite', (s) => s.put({ key, data, time: Date.now() })); }
export async function getSave(key) { return tx('saves', 'readonly', (s) => s.get(key)); }
