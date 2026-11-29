// 파서 단위 테스트: node --test tests/
import test from 'node:test';
import assert from 'node:assert/strict';
import { execSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { parseMap, parseCommonEvents, parseDatabase, parseGameDat, parseTilesets } from '../js/wolf/formats.js';
import { lz4Decompress, decryptV2, unpackBlock } from '../js/wolf/reader.js';

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'wolf-'));
execSync(`node tools/make-sample.mjs ${tmp}`);
const D = (p) => new Uint8Array(fs.readFileSync(path.join(tmp, 'WolfDemo/Data', p)));

test('맵 파싱', () => {
  const m = parseMap(D('MapData/Village.mps'));
  assert.equal(m.width, 26); assert.equal(m.height, 20); assert.equal(m.layers, 3);
  assert.equal(m.events.length, 5);
  assert.equal(m.events[0].name, '촌장');
  assert.equal(m.events[1].pages.length, 2);
  assert.equal(m.events[1].pages[1].conditions[0].value, 3);
  assert.equal(m.events[0].pages[0].commands[0].code, 101);
  assert.match(m.events[0].pages[0].commands[0].strs[0], /데모 마을/);
  assert.equal(m.tiles[0], 5); // (0,0) 레이어0 = 꽃 타일
});

test('LZ4 압축 맵 (v0x65)', () => {
  // 비압축 맵 본문을 리터럴 전용 LZ4 블록으로 감싸 압축 형식 경로를 검증
  const raw = D('MapData/Cave.mps');
  const body = raw.subarray(25);
  const lit = [];
  let n = body.length - 15;
  lit.push(0xF0);
  while (n >= 255) { lit.push(255); n -= 255; }
  lit.push(n);
  const enc = new Uint8Array([...lit, ...body]);
  const out = new Uint8Array(25 + 8 + enc.length);
  out.set(raw.subarray(0, 25));
  const dv = new DataView(out.buffer);
  dv.setInt32(20, 0x65, true);
  dv.setUint32(25, body.length, true); dv.setUint32(29, enc.length, true);
  out.set(enc, 33);
  const m = parseMap(out);
  assert.equal(m.width, 15);
  assert.equal(m.events.length, 2);
});

test('LZ4 매치 복사', () => {
  // "abcabcabcabc": 리터럴 3 + 매치(offset 3, 길이 9) — 마지막은 리터럴로 끝나야 하므로 리터럴 1개 추가
  const src = new Uint8Array([0x35, 97, 98, 99, 3, 0, 0x10, 100]);
  assert.equal(new TextDecoder().decode(lz4Decompress(src, 13)), 'abcabcabcabcd');
});

test('v2 XOR 암호는 자기 역함수', () => {
  const data = new Uint8Array(50).map((_, i) => i * 7);
  const header = new Uint8Array([9, 1, 2, 3, 4, 5, 6, 7, 8, 9]);
  const enc = decryptV2(new Uint8Array([...header, ...data]), [0, 8, 6]);
  const dec = decryptV2(new Uint8Array([...header, ...enc]), [0, 8, 6]);
  assert.deepEqual([...dec], [...data]);
});

test('커먼 이벤트', () => {
  const ces = parseCommonEvents(D('BasicData/CommonEvent.dat'));
  assert.equal(ces.length, 1);
  assert.equal(ces[0].name, '인자 테스트');
  assert.equal(ces[0].commands[0].code, 101);
});

test('데이터베이스', () => {
  const db = parseDatabase(D('BasicData/DataBase.project'), D('BasicData/DataBase.dat'));
  const t = db.types[0];
  assert.equal(t.data[0].ints[0], 100);
  assert.equal(t.data[0].strs[0], '용사');
  assert.equal(t.fields[1].isStr, true);
  const sdb = parseDatabase(D('BasicData/SysDatabase.project'), D('BasicData/SysDatabase.dat'));
  assert.equal(sdb.types[0].data[1].strs[0], 'MapData/Cave.mps');
});

test('Game.dat / 타일셋', () => {
  const g = parseGameDat(D('Game.dat'));
  assert.equal(g.title, 'Wolf Mobile Demo');
  assert.equal(g.defaultPC, 'CharaChip/hero.png');
  const ts = parseTilesets(D('BasicData/TileSetData.dat'));
  assert.equal(ts.length, 1);
  assert.equal(ts[0].baseChip, 'MapChip/base.png');
  assert.equal(ts[0].autoTiles[0], 'MapChip/water.png');
  assert.equal(ts[0].flags[16 + 3], 0x0F);
});

test('wolftrans 형식 원본 바이트(구버전 SJIS 맵 헤더) 인식', () => {
  // wolftrans 의 MAGIC_NUMBER: 버전 0x64, "なし" 메모 문자열 (Shift-JIS)
  const head = [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x57, 0x4F, 0x4C, 0x46, 0x4D, 0, 0, 0, 0, 0, 0x64, 0, 0, 0, 0x65, 0x05, 0, 0, 0, 0x82, 0xC8, 0x82, 0xB5, 0];
  const body = [];
  const int = (v) => body.push(v & 255, (v >> 8) & 255, (v >> 16) & 255, (v >> 24) & 255);
  int(0); int(1); int(1); int(0); int(0); int(0); int(0);
  body.push(0x66);
  const m = parseMap(new Uint8Array([...head, ...body]));
  assert.equal(m.memo, 'なし');
  assert.equal(m.width, 1);
});
