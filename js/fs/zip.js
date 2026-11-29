// 의존성 없는 ZIP 리더 (stored / deflate). DecompressionStream 사용.
const UTF8F = new TextDecoder('utf-8', { fatal: true });
const SJIS = new TextDecoder('shift_jis');

function decodeName(bytes, utf8Flag) {
  if (utf8Flag) return new TextDecoder().decode(bytes);
  try { return UTF8F.decode(bytes); } catch { return SJIS.decode(bytes); } // 일본어 zip(CP932) 대응
}

async function inflateRaw(u8) {
  const ds = new DecompressionStream('deflate-raw');
  const stream = new Blob([u8]).stream().pipeThrough(ds);
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

/** @param {Blob} blob @returns {Promise<Array<{path:string,size:number,read:()=>Promise<Uint8Array>}>>} */
export async function readZip(blob) {
  const tailLen = Math.min(blob.size, 65557);
  const tail = new Uint8Array(await blob.slice(blob.size - tailLen).arrayBuffer());
  let eocd = -1;
  for (let i = tail.length - 22; i >= 0; i--) {
    if (tail[i] === 0x50 && tail[i + 1] === 0x4B && tail[i + 2] === 0x05 && tail[i + 3] === 0x06) { eocd = i; break; }
  }
  if (eocd < 0) throw new Error('ZIP 파일이 아니거나 손상되었습니다');
  const tdv = new DataView(tail.buffer);
  const count = tdv.getUint16(eocd + 10, true);
  const cdSize = tdv.getUint32(eocd + 12, true);
  const cdOff = tdv.getUint32(eocd + 16, true);
  if (cdOff === 0xFFFFFFFF) throw new Error('ZIP64 형식은 지원하지 않습니다. 일반 ZIP으로 다시 압축해 주세요.');
  const cd = new Uint8Array(await blob.slice(cdOff, cdOff + cdSize).arrayBuffer());
  const dv = new DataView(cd.buffer);
  const out = [];
  let p = 0;
  for (let i = 0; i < count; i++) {
    if (dv.getUint32(p, true) !== 0x02014b50) throw new Error('ZIP 중앙 디렉터리 손상');
    const flags = dv.getUint16(p + 8, true);
    const method = dv.getUint16(p + 10, true);
    const csize = dv.getUint32(p + 20, true);
    const usize = dv.getUint32(p + 24, true);
    const nlen = dv.getUint16(p + 28, true);
    const xlen = dv.getUint16(p + 30, true);
    const clen = dv.getUint16(p + 32, true);
    const lho = dv.getUint32(p + 42, true);
    const name = decodeName(cd.subarray(p + 46, p + 46 + nlen), flags & 0x800);
    p += 46 + nlen + xlen + clen;
    if (name.endsWith('/')) continue;
    if (flags & 1) { out.push({ path: name, size: usize, encrypted: true, read: async () => { throw new Error('암호가 걸린 ZIP은 지원하지 않습니다'); } }); continue; }
    out.push({
      path: name, size: usize,
      read: async () => {
        const lh = new DataView(await blob.slice(lho, lho + 30).arrayBuffer());
        const start = lho + 30 + lh.getUint16(26, true) + lh.getUint16(28, true);
        const raw = new Uint8Array(await blob.slice(start, start + csize).arrayBuffer());
        if (method === 0) return raw;
        if (method === 8) return inflateRaw(raw);
        throw new Error(`지원하지 않는 압축 방식(${method}): ${name}`);
      },
    });
  }
  return out;
}
