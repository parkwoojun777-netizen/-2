"""작물, 몬스터, 화장실 모형을 만드는 데 쓰는 도구 모음. 게임 파일은 쓰지 않고 전부 계산으로 만든다."""
import numpy as np

SIZE, TILE, PAD = 1024, 256, 10
TILES = ['leaf', 'leaf2', 'corn_leaf', 'cabbage', 'carrot', 'tomato', 'berry', 'kernel',
         'pumpkin', 'stem', 'petal', 'wood', 'cap', 'swatch', 'sign', 'soil']
# swatch 타일 안의 색 칸 (8x8)
SWATCH = ['black', 'white', 'cream', 'gold', 'blush', 'brown', 'dark', 'iron',
          'yellow', 'green', 'lime', 'red', 'tan', 'spike', 'teal', 'mouth', 'potato', 'eye']


def uv(tile, u, v):
    """타일 안의 좌표(0..1)를 전체 그림 좌표로 바꾼다. v는 아래가 0."""
    i = TILES.index(tile)
    x, y = i % 4, i // 4
    u, v = np.asarray(u, float), np.asarray(v, float)
    return np.stack([(x * TILE + PAD + u * (TILE - 2 * PAD)) / SIZE,
                     1 - (y * TILE + PAD + (1 - v) * (TILE - 2 * PAD)) / SIZE], -1)


def sw(name, n):
    """한 가지 색으로 칠한다."""
    i = SWATCH.index(name)
    return uv('swatch', np.full(n, (i % 8 + .5) / 8), np.full(n, 1 - (i // 8 + .5) / 8))


class Mesh:
    def __init__(self, v=None, t=None, f=None, n=None):
        self.v = np.zeros((0, 3)) if v is None else np.asarray(v, float)
        self.t = np.zeros((0, 2)) if t is None else np.asarray(t, float)
        self.f = np.zeros((0, 3), int) if f is None else np.asarray(f, int)
        self.n = normals(self.v, self.f) if n is None else np.asarray(n, float)

    def add(self, *ms):
        for m in ms:
            self.f = np.concatenate([self.f, m.f + len(self.v)])
            self.v = np.concatenate([self.v, m.v])
            self.t = np.concatenate([self.t, m.t])
            self.n = np.concatenate([self.n, m.n])
        return self

    def at(self, pos=(0, 0, 0), yaw=0., pitch=0., roll=0., s=1.):
        """크기, 기울이기(z축, x축), 돌리기(y축), 옮기기 순서로 적용한 새 모형."""
        s = np.broadcast_to(np.asarray(s, float), 3)
        r = rot(1, yaw) @ rot(0, pitch) @ rot(2, roll)
        n = self.n / s
        n = n @ r.T
        n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
        return Mesh((self.v * s) @ r.T + np.asarray(pos, float), self.t, self.f, n)

    def up(self, k):
        """잎이 부드럽게 빛을 받도록 법선을 위쪽으로 k만큼 섞는다."""
        n = self.n * np.where(self.n[:, 1:2] < 0, -1, 1) * (1 - k) + np.array([0, k, 0])
        self.n = n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
        return self


def rot(axis, deg):
    a = np.radians(deg)
    c, s = np.cos(a), np.sin(a)
    return np.array([[[1, 0, 0], [0, c, -s], [0, s, c]], [[c, 0, s], [0, 1, 0], [-s, 0, c]], [[c, -s, 0], [s, c, 0], [0, 0, 1]]][axis])


def normals(v, f):
    n = np.zeros_like(v)
    if len(f):
        c = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])
        for i in range(3):
            np.add.at(n, f[:, i], c)
    return n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)


def grid_faces(rows, cols, wrap=False):
    """rows x cols 점 격자를 삼각형으로 잇는다."""
    f = []
    for r in range(rows - 1):
        for c in range(cols if wrap else cols - 1):
            a, b = r * cols + c, r * cols + (c + 1) % cols
            f += [[a, a + cols, b], [b, a + cols, b + cols]]
    return np.array(f)


PROFILE = {
    'ovate': [(0, .06), (.1, .5), (.3, .95), (.45, 1), (.7, .74), (.9, .3), (1, .02)],
    'lance': [(0, .1), (.15, .6), (.4, 1), (.7, .72), (1, .02)],
    'strap': [(0, .5), (.12, .85), (.4, 1), (.75, .68), (.92, .3), (1, .02)],
    'round': [(0, .22), (.15, .66), (.4, .96), (.65, 1), (.85, .8), (.96, .45), (1, .2)],
}


def leaf(length, width, a0, a1, shape='ovate', tile='leaf', cup=.25, seg=7, across=2, wave=0., teeth=0., ripple=0., rng=None):
    """밑동이 원점이고 +z 쪽으로 자라는 잎. a0에서 a1(도)로 고개가 바뀌며 휜다."""
    t = np.linspace(0, 1, seg + 1)
    a = np.radians(a0 + (a1 - a0) * t)
    step = length / seg
    y = np.concatenate([[0], np.cumsum(np.sin((a[1:] + a[:-1]) / 2)) * step])
    z = np.concatenate([[0], np.cumsum(np.cos((a[1:] + a[:-1]) / 2)) * step])
    p = np.array(PROFILE[shape])
    w = np.interp(t, p[:, 0], p[:, 1]) * width / 2
    if teeth:
        w = w * (1 + teeth * np.where(np.arange(seg + 1) % 2 == 0, -1, 1))
    s = np.linspace(-1, 1, 2 * across + 1)
    ph = 0 if rng is None else rng.uniform(0, 6)
    V, U = [], []
    for i in range(seg + 1):
        for sj in s:
            lift = cup * abs(sj) ** 1.3 * w[i] + wave * np.sin(t[i] * 14 + ph + (2 if sj > 0 else 0)) * abs(sj) ** 2 * width + ripple * np.sin(abs(sj) * 7 - t[i] * 16) * width
            # 잎 면에 수직인 쪽으로 들어 올린다
            V.append([sj * w[i], y[i] + lift * np.cos(a[i]), z[i] - lift * np.sin(a[i])])
            U.append([.5 + sj * .5 * min(1, w[i] / (width / 2) * .6 + .4), t[i]])
    U = np.array(U)
    return Mesh(V, uv(tile, U[:, 0], U[:, 1]), grid_faces(seg + 1, len(s)))


def kite(length, width, droop=0., tile='leaf'):
    """잔잎 하나를 점 다섯 개로 줄인 것."""
    h = -np.sin(np.radians(droop)) * length
    v = [[0, 0, 0], [-width / 2, h * .3 + width * .16, length * .42], [width / 2, h * .3 + width * .16, length * .42], [0, h * .35, length * .5], [0, h, length]]
    return Mesh(v, uv(tile, [.5, .08, .92, .5, .5], [.05, .5, .5, .55, 1]), [[0, 1, 3], [0, 3, 2], [1, 4, 3], [3, 4, 2]])


def fan_leaf(radius, lobes=5, depth=.22, cup=.18, tile='leaf', rings=3, seg=30, notch=70, rng=None):
    """가운데에 줄기가 붙는 넓은 잎 (호박). 위를 보고 누워 있다."""
    V, U, th0 = [[0, 0, 0]], [[.5, .5]], np.radians(notch / 2)
    th = np.linspace(th0 - np.pi / 2 - np.pi, 3 * np.pi / 2 - th0 - np.pi, seg + 1) + np.pi
    x = np.linspace(0, 1, seg + 1)
    r = radius * (1 - depth + depth * np.cos((x - .5) * lobes * 2 * np.pi)) * (1 + .03 * np.where(np.arange(seg + 1) % 2 == 0, 1, -1))
    r[0] *= .8
    r[-1] *= .8
    for k in range(1, rings + 1):
        q = k / rings
        for i in range(seg + 1):
            rr = r[i] * q
            fold = np.cos((x[i] - .5) * lobes * 2 * np.pi) * .05 * radius * q
            V.append([np.cos(th[i]) * rr, cup * radius * q ** 2 - fold, np.sin(th[i]) * rr])
            U.append([.5 + .5 * np.cos(th[i]) * q, .5 + .5 * np.sin(th[i]) * q])
    f = np.concatenate([[[0, i + 2, i + 1] for i in range(seg)], grid_faces(rings, seg + 1) + 1])
    v = np.array(V)
    flip = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])[:, 1] < 0
    f = np.where(flip[:, None], f[:, ::-1], f)
    return Mesh(v, uv(tile, np.array(U)[:, 0], np.array(U)[:, 1]), f)


def tube(path, radii, sides=6, tile='stem', cap=True, u=(0, 1)):
    path = np.asarray(path, float)
    radii = np.broadcast_to(np.asarray(radii, float), len(path))
    d = np.gradient(path, axis=0)
    d /= np.maximum(np.linalg.norm(d, axis=1, keepdims=True), 1e-9)
    ref = np.array([0, 0, 1.]) if abs(d[0][2]) < .9 else np.array([1., 0, 0])
    V, U = [], []
    for i in range(len(path)):
        x = np.cross(ref, d[i])
        x /= max(np.linalg.norm(x), 1e-9)
        y = np.cross(d[i], x)
        ref = np.cross(x, d[i]) * -1
        for k in range(sides + 1):
            a = 2 * np.pi * k / sides
            V.append(path[i] + (np.cos(a) * x + np.sin(a) * y) * radii[i])
            U.append([u[0] + (u[1] - u[0]) * k / sides, i / (len(path) - 1)])
    U = np.array(U)
    f = grid_faces(len(path), sides + 1)[:, ::-1]
    m = Mesh(V, uv(tile, U[:, 0], U[:, 1]), f)
    fix(m)
    if cap:
        for e, o in ((0, 1), (len(path) - 1, -1)):
            c = len(m.v)
            m.v = np.concatenate([m.v, [path[e]]])
            m.t = np.concatenate([m.t, [m.t[e * (sides + 1)]]])
            m.n = np.concatenate([m.n, [-d[e] * o]])
            ring = [e * (sides + 1) + k for k in range(sides + 1)]
            g = [[c, ring[k], ring[k + 1]] if o > 0 else [c, ring[k + 1], ring[k]] for k in range(sides)]
            m.f = np.concatenate([m.f, orient(m.v, np.array(g), -d[e] * o)])
    return m


def orient(v, f, want):
    n = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])
    return np.where((n @ want)[:, None] < 0, f[:, ::-1], f)


def fix(m, center=None):
    """면이 바깥을 보도록 뒤집는다 (닫힌 모형용)."""
    c = m.v.mean(0) if center is None else np.asarray(center, float)
    fc = m.v[m.f].mean(1)
    n = np.cross(m.v[m.f[:, 1]] - m.v[m.f[:, 0]], m.v[m.f[:, 2]] - m.v[m.f[:, 0]])
    if ((fc - c) * n).sum() < 0:
        m.f = m.f[:, ::-1]
    m.n = normals(m.v, m.f)
    seam(m)
    return m


def seam(m):
    """같은 자리의 점끼리 법선을 맞춰 이음매가 보이지 않게 한다."""
    k = np.round(m.v, 5)
    _, inv = np.unique(k, axis=0, return_inverse=True)
    inv = inv.reshape(-1)
    s = np.zeros((inv.max() + 1, 3))
    np.add.at(s, inv, m.n)
    n = s[inv]
    m.n = n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)


def lathe(profile, sides=16, tile='tomato', rib=None, squash=None, u_rep=1, v_from='len'):
    """(반지름, 높이) 목록을 y축 둘레로 돌린다. rib(각도)는 반지름에 곱한다."""
    p = np.asarray(profile, float)
    seg = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    vv = seg / seg[-1]
    V, U = [], []
    for i in range(len(p)):
        for k in range(sides + 1):
            a = 2 * np.pi * k / sides
            r = p[i, 0] * (1 if rib is None else rib(a, vv[i]))
            V.append([np.cos(a) * r, p[i, 1], np.sin(a) * r])
            uu = (k / sides * u_rep) % 1.0000001
            U.append([uu, vv[i]])
    U = np.array(U)
    m = Mesh(V, uv(tile, U[:, 0], U[:, 1]), grid_faces(len(p), sides + 1))
    return fix(m)


def ball(r=1., rows=8, sides=12, tile=None, color=None, scale=(1, 1, 1)):
    t = np.linspace(0, np.pi, rows + 1)
    m = lathe(np.stack([np.sin(t) * r, -np.cos(t) * r], 1), sides, tile or 'swatch')
    if color:
        m.t = sw(color, len(m.v))
    return m.at(s=scale)


def box(size, tile='wood', color=None, uvr=(0, 1, 0, 1), vertical=True):
    """가운데가 원점인 상자. 면마다 점을 따로 둔다."""
    x, y, z = np.asarray(size, float) / 2
    V, T, F, N = [], [], [], []
    for ax in range(3):
        for sg in (-1, 1):
            n = np.zeros(3)
            n[ax] = sg
            a, b = [i for i in range(3) if i != ax]
            q = []
            for (i, j) in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                c = np.zeros(3)
                c[ax] = sg * (x, y, z)[ax]
                c[a] = i * (x, y, z)[a]
                c[b] = j * (x, y, z)[b]
                q.append(c)
                # 나뭇결은 항상 긴 쪽(b 또는 a)을 따라 흐른다
                long_b = (x, y, z)[b] >= (x, y, z)[a]
                s, l = ((i, j) if long_b else (j, i))
                T.append([uvr[0] + (uvr[1] - uvr[0]) * (s + 1) / 2, uvr[2] + (uvr[3] - uvr[2]) * (l + 1) / 2])
            f = orient(np.array(q), np.array([[0, 1, 2], [0, 2, 3]]), n)
            F += (f + len(V)).tolist()
            V += q
            N += [n] * 4
    T = np.array(T)
    return Mesh(V, sw(color, len(V)) if color else uv(tile, T[:, 0], T[:, 1]), F, N)


# ---------------------------------------------------------------- 그림 (아틀라스)

def noise(rng, n, freq, octaves=3):
    out, amp, tot = np.zeros((n, n)), 1., 0.
    for _ in range(octaves):
        g = rng.random((freq + 2, freq + 2))
        x = np.linspace(0, freq, n)
        i = np.minimum(x.astype(int), freq)
        f = x - i
        f = f * f * (3 - 2 * f)
        a = g[i][:, i] * (1 - f)[None] + g[i][:, i + 1] * f[None]
        b = g[i + 1][:, i] * (1 - f)[None] + g[i + 1][:, i + 1] * f[None]
        out += amp * (a * (1 - f)[:, None] + b * f[:, None])
        tot += amp
        amp *= .5
        freq *= 2
    return out / tot


def mix(a, b, k):
    k = np.clip(k, 0, 1)[..., None]
    return np.asarray(a, float) * (1 - k) + np.asarray(b, float) * k


def hexc(s):
    return np.array([int(s[i:i + 2], 16) for i in (1, 3, 5)], float)
