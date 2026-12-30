"""그림과 모형을 만들어 mod/art/out 에 쓴다. 사용법: build.py <Jua-Regular.ttf> <출력 폴더> [미리보기.json]"""
import json
import os
import struct
import sys
import numpy as np
import atlas
import kit
import models


def pack(m):
    """점 위치 16비트, 법선 8비트, 그림 좌표 16비트로 줄여 담는다."""
    lo, hi = m.v.min(0), m.v.max(0)
    q = np.round((m.v - lo) / np.maximum(hi - lo, 1e-6) * 65535).astype('<u2')
    n = np.clip(np.round(m.n * 127), -127, 127).astype('i1')
    t = np.clip(np.round(m.t * 65535), 0, 65535).astype('<u2')
    f = m.f.astype('<u2')
    assert len(m.v) < 65536
    return struct.pack('<ii6f', len(m.v), f.size, *lo, *(hi - lo)) + q.tobytes() + n.tobytes() + t.tobytes() + f.tobytes()


def text(s):
    b = s.encode()
    return struct.pack('<i', len(b)) + b


def assemble(items):
    """미리보기용: 부품을 늘어놓은 것을 한 모형으로 합친다. 게임에서는 Art.cs 가 같은 일을 한다."""
    m = kit.Mesh()
    for name, pos, yaw, pitch, roll, s in items:
        m.add(models.PARTS[name].at(pos, yaw, pitch, roll, s))
    return m


def main(font, out, preview=None):
    os.makedirs(out, exist_ok=True)
    atlas.build(font).save(os.path.join(out, 'atlas.png'), optimize=True)
    names = list(models.PARTS)
    b = struct.pack('<i', len(names))
    for name in names:
        b += text(name) + pack(models.PARTS[name])
    b += struct.pack('<i', len(models.SETS))
    for name, items in models.SETS.items():
        b += text(name) + struct.pack('<i', len(items))
        for part, pos, yaw, pitch, roll, s in items:
            b += struct.pack('<i7f', names.index(part), *pos, yaw, pitch, roll, s)
    open(os.path.join(out, 'models.bin'), 'wb').write(b)
    print('bytes', len(b))
    print('parts', {k: len(m.v) for k, m in models.PARTS.items()})
    print('sets', {k: sum(len(models.PARTS[i[0]].v) for i in v) for k, v in models.SETS.items()})
    if preview:
        every = {**models.PARTS, **{k: assemble(v) for k, v in models.SETS.items()}}
        json.dump({k: dict(v=m.v.round(5).ravel().tolist(), n=m.n.round(3).ravel().tolist(), t=m.t.round(5).ravel().tolist(), f=m.f.ravel().tolist()) for k, m in every.items()}, open(preview, 'w'))


if __name__ == '__main__':
    main(*sys.argv[1:])
