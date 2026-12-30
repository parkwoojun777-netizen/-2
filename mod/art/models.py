"""모형 정의. 단위는 m, 땅은 y = 0. 밭 한 칸은 대략 가로(x) 1.7 m, 세로(z) 1.15 m.

PARTS: 부품 모형.  SETS: 부품을 늘어놓은 것 (부품 이름, 위치, y축 각도, x축 기울기, z축 기울기, 크기)."""
import numpy as np
from kit import Mesh, leaf, kite, fan_leaf, tube, lathe, ball, box, uv, sw, fix, grid_faces

PARTS, SETS = {}, {}


def part(name, mesh):
    PARTS[name] = mesh
    return name


def rows(rng, name, nx, nz, w=1.7, d=1.15, jit=.05, lo=.9, hi=1.1, tilt=3.):
    """부품을 nx x nz 줄로 심는다. 방향과 크기는 조금씩 다르다."""
    out = []
    for i in range(nx):
        for k in range(nz):
            out.append((name if isinstance(name, str) else name[(i + k) % len(name)],
                        (((i + .5) / nx - .5) * w + rng.uniform(-jit, jit), -.02, ((k + .5) / nz - .5) * d + rng.uniform(-jit, jit)),
                        rng.uniform(0, 360), rng.uniform(-tilt, tilt), rng.uniform(-tilt, tilt), rng.uniform(lo, hi)))
    return out


def curve(L, a0, a1, seg):
    """a0에서 a1(도)로 휘는 줄기의 점과 각도."""
    a = np.radians(np.linspace(a0, a1, seg + 1))
    y = np.concatenate([[0], np.cumsum(np.sin((a[1:] + a[:-1]) / 2)) * L / seg])
    z = np.concatenate([[0], np.cumsum(np.cos((a[1:] + a[:-1]) / 2)) * L / seg])
    return np.stack([np.zeros(seg + 1), y, z], 1), np.degrees(a)


def along(path, ang, q):
    t = np.linspace(0, 1, len(path))
    return [np.interp(q, t, path[:, k]) for k in range(3)], np.interp(q, t, ang)


def sprout(rng, tile='leaf', s=1., shape='ovate', n=2, wid=.5):
    """막 돋은 싹: 짧은 줄기와 떡잎."""
    m = Mesh().add(tube([[0, -.03, 0], [.003, .03 * s, 0], [0, .06 * s, .004]], [.006 * s, .005 * s, .004 * s], 5))
    for i in range(n):
        L = .085 * s * rng.uniform(.85, 1.15)
        m.add(leaf(L, L * wid * 1.5, 48, -5, shape, tile, .3, 4, 1).up(.35).at([0, .058 * s, 0], 360 / n * i + rng.uniform(-14, 14)))
    return m.add(leaf(.05 * s, .02 * s, 80, 60, 'lance', tile, .4, 3, 1).up(.3).at([0, .058 * s, 0], 60))


def flower(r, white=True, petals=5, cup=25):
    m = Mesh()
    x0, x1 = uv('petal', 0, 0)[0], uv('petal', 1, 0)[0]
    for i in range(petals):
        p = leaf(r, r * .85, cup, cup - 30, 'round', 'petal', .2, 3, 1).up(.4)
        # 꽃잎 그림은 왼쪽 반이 흰색, 오른쪽 반이 노란색이다
        p.t[:, 0] = x0 + (p.t[:, 0] - x0) * .4 + (x1 - x0) * (.05 if white else .55)
        m.add(p.at(yaw=360 / petals * i))
    return m.add(ball(r * .26, 4, 6, color='yellow', scale=(1, .6, 1)).at([0, r * .08, 0]))


# ---------------------------------------------------------------- 당근

def fern(rng, L, a0, a1, pairs=6, size=1.):
    """당근 잎: 가운데 줄기 양옆으로 갈라진 잔잎."""
    path, ang = curve(L, a0, a1, 5)
    m = Mesh().add(tube(path, np.linspace(.0045, .0015, 6) * size, 3, 'stem', False))
    for k in range(pairs):
        p, a = along(path, ang, .32 + .62 * k / (pairs - 1))
        ll = L * .33 * np.sin(np.pi * (.24 + .7 * (1 - k / pairs))) * rng.uniform(.85, 1.15)
        for sd in (-1, 1):
            for j in (0, 1):  # 잔잎마다 작은 곁잎을 하나 더 붙여 깃털처럼 보이게 한다
                m.add(kite(ll * (1 - .38 * j), ll * .36, 14, 'leaf').up(.45).at([0, 0, 0], sd * (rng.uniform(44, 54) + 30 * j)).at(p, 0, -a * .75))
    return m.add(kite(L * .22, L * .1, 10).up(.45).at(path[-1], 0, -ang[-1] * .75))


def carrot_top(rng, n, L, size=1.):
    m = Mesh()
    outer = int(np.ceil(n * .6))
    for i in range(n):
        if i < outer:
            m.add(fern(rng, L * rng.uniform(.88, 1.1), rng.uniform(60, 74), rng.uniform(-8, 22), 6, size).at(yaw=360 / outer * i + rng.uniform(-18, 18)))
        else:
            m.add(fern(rng, L * rng.uniform(.75, .92), rng.uniform(78, 86), rng.uniform(40, 60), 6, size).at(yaw=360 / (n - outer) * i + rng.uniform(-25, 25)))
    return m


def carrot_root(r=.032, up=.045, down=.1, tile='carrot'):
    return lathe([(.004, -down), (r * .62, -down * .5), (r * .95, 0), (r, up * .55), (r * .86, up * .88), (r * .45, up), (.004, up * .97)], 10, tile)


def carrot(rng):
    part('carrot_a', sprout(rng, 'leaf', .95, 'lance', 3, .22))
    part('carrot_b', carrot_top(rng, 5, .17, .8))
    part('carrot_c', carrot_top(rng, 7, .29))
    part('carrot_d', carrot_root(.036, .062).at([0, .01, 0]).add(carrot_top(rng, 8, .36).at([0, .068, 0])))
    for k, c in enumerate('abcd'):
        SETS['carrot_%d' % k] = rows(rng, 'carrot_' + c, 4, 2, tilt=5)


# ---------------------------------------------------------------- 토마토

def compound(rng, L, a0=30, a1=-30, tile='leaf2'):
    """토마토 잎: 줄기 하나에 잔잎 다섯 장."""
    path, ang = curve(L, a0, a1, 4)
    m = Mesh().add(tube(path, np.linspace(.005, .002, 5), 3, 'stem', False))
    for q, s in ((.4, .4), (.72, .48)):
        p, a = along(path, ang, q)
        for sd in (-1, 1):
            ll = L * s * rng.uniform(.88, 1.12)
            m.add(leaf(ll, ll * .7, 10, -34, 'ovate', tile, .28, 4, 1, teeth=.12).up(.35).at(yaw=sd * rng.uniform(56, 72)).at(p, 0, -a * .7))
    return m.add(leaf(L * .56, L * .4, 0, -34, 'ovate', tile, .28, 4, 1, teeth=.12).up(.35).at(path[-1], 0, -ang[-1] * .7))


def tomato_fruit(r, color=None, sides=10):
    m = lathe([(.002, -.86), (.55, -.78), (.96, -.25), (.96, .3), (.62, .72), (.16, .7), (.002, .68)], sides, 'tomato', lambda a, v: 1 + .03 * np.cos(a * 5) * v)
    if color:
        m.t = sw(color, len(m.v))
    m = m.at(s=r)
    for i in range(5):
        m.add(kite(r * .8, r * .34, 9, 'stem').up(.3).at([0, r * .72, 0], 72 * i))
    return m.add(tube([[0, r * .68, 0], [r * .08, r * .95, 0], [r * .3, r * 1.2, 0]], [r * .09, r * .07, r * .06], 4))


def tomato_plant(rng, H, leaves, L, fruit=None, blossoms=0):
    m = Mesh().add(tube([[.02, -.08, .02], [.02, H * 1.06 + .05, .02]], [.013, .011], 6, 'wood'))
    y = np.linspace(-.02, H, 8)
    path = np.stack([.02 + .02 * np.cos(y * 13), y, .02 + .02 * np.sin(y * 13)], 1)
    m.add(tube(path, np.linspace(.011, .005, 8), 5))
    for i in range(leaves):
        q = .14 + .86 * i / max(1, leaves - 1)
        p = [np.interp(q * H, y, path[:, k]) for k in range(3)]
        m.add(compound(rng, L * (1.1 - .32 * q) * rng.uniform(.9, 1.1), 42 if q > .8 else 20, -34).at(p, 137.5 * i + rng.uniform(-15, 15)))
    if fruit:
        r, color, trusses = fruit
        for i in range(trusses):
            q = .36 + .38 * i / max(1, trusses - 1)
            a = np.radians(137.5 * i + 70)
            c, side = np.array([np.cos(a), 0, np.sin(a)]), np.array([-np.sin(a), 0, np.cos(a)])
            base = np.array([.02, q * H, .02])
            m.add(tube([base, base + c * .06 + [0, .015, 0], base + c * .1 - [0, .035, 0]], [.004, .0035, .003], 3, 'stem', False))
            for j in range(3):
                o = base + c * (.1 + .02 * (j == 0)) + side * r * (0, 1.02, -1.02)[j] - [0, .05 + r * (1.5, .5, .6)[j], 0]
                m.add(tomato_fruit(r * rng.uniform(.9, 1.06), color).at(o, rng.uniform(0, 360), rng.uniform(-16, 16), rng.uniform(-16, 16)))
    for i in range(blossoms):
        a = rng.uniform(0, 6.28)
        m.add(flower(.03, False).at([.02 + np.cos(a) * .12, (.45 + .45 * i / blossoms) * H, .02 + np.sin(a) * .12], rng.uniform(0, 360), 50 * np.cos(a), 50 * np.sin(a)))
    return m


def tomato(rng):
    part('tomato_a', sprout(rng, 'leaf2', 1.1))
    part('tomato_b', tomato_plant(rng, .27, 6, .18))
    part('tomato_c', tomato_plant(rng, .52, 10, .23, (.022, 'lime', 2), 3))
    part('tomato_d', tomato_plant(rng, .72, 12, .25, (.045, None, 3)))
    for k, c in enumerate('abcd'):
        SETS['tomato_%d' % k] = rows(rng, 'tomato_' + c, 3, 2, 1.65, 1.1, .04, .92, 1.08, 2)


# ---------------------------------------------------------------- 딸기

def trefoil(rng, L, size, a0):
    """딸기 잎: 잎자루 끝에 톱니 잎 석 장."""
    path, _ = curve(L, a0, a0 * .3, 3)
    m = Mesh().add(tube(path, [.004, .0036, .003, .003], 3, 'stem', False))
    for yaw in (-66, 0, 66):
        m.add(leaf(size, size * .95, 18, -24, 'round', 'leaf2', .3, 5, 1, teeth=.09).up(.35).at(path[-1], yaw + rng.uniform(-6, 6)))
    return m


def berry(r, color=None):
    m = lathe([(.002, -1.18), (.36, -1.02), (.72, -.5), (.98, .1), (.9, .55), (.45, .76), (.002, .74)], 10, 'berry')
    if color:
        m.t = sw(color, len(m.v))
    m = m.at(s=r)
    for i in range(6):
        m.add(kite(r * .92, r * .56, 7).up(.3).at([0, r * .75, 0], 60 * i))
    return m


def strawberry(rng):
    part('strawberry_a', sprout(rng, 'leaf2', .85, 'round', 3, .62))
    out = [Mesh() for _ in range(3)]
    for m, n, L, s in zip(out, (6, 10, 12), (.075, .11, .125), (.06, .08, .088)):
        for i in range(n):
            q = i / (n - 1)  # 안쪽 잎일수록 짧고 곧게 선다
            m.add(trefoil(rng, L * (1.12 - .45 * q) * rng.uniform(.9, 1.08), s * (1.08 - .3 * q), 34 + 50 * q + rng.uniform(-5, 5)).at(yaw=137.5 * i))
    for i in range(3):
        a = np.radians(120 * i + 30)
        o = np.array([np.cos(a) * .12, .135, np.sin(a) * .12])
        out[1].add(tube([[0, 0, 0], o * [.6, .8, .6], o], [.003, .0025, .002], 3, 'stem', False), flower(.028, True).at(o, 40 * i, 30 * np.sin(a), -30 * np.cos(a)))
    for i in range(6):
        a = np.radians(60 * i + rng.uniform(-10, 10))
        d, r = rng.uniform(.185, .215), rng.uniform(.03, .036)
        o = np.array([np.cos(a) * d, r + .03, np.sin(a) * d])
        out[2].add(tube([[0, .03, 0], [np.cos(a) * d * .62, .13, np.sin(a) * d * .62], o + [0, r * .9, 0]], [.003, .0025, .002], 3, 'stem', False))
        out[2].add(berry(r, 'lime' if i == 4 else None).at(o, rng.uniform(0, 360), 34 * np.sin(a), -34 * np.cos(a)))
    for c, m in zip('bcd', out):
        part('strawberry_' + c, m)
    for k, c in enumerate('abcd'):
        SETS['strawberry_%d' % k] = rows(rng, 'strawberry_' + c, 4, 2, 1.75, 1.15, .035)


# ---------------------------------------------------------------- 옥수수

def cob(rng, open_=True):
    m = Mesh()
    if open_:
        m.add(lathe([(.002, 0), (.028, .01), (.033, .06), (.03, .115), (.018, .165), (.002, .185)], 10, 'kernel'))
    for i in range(6 if open_ else 5):
        m.add(leaf(.15 if open_ else .19, .06, 78, (66 if i % 2 else 84) if open_ else 96, 'lance', 'corn_leaf', .75, 4, 1).up(.15).at([0, -.012, 0], 60 * i + 10))
    for i in range(6):
        a = rng.uniform(0, 6.28)
        m.add(tube([[0, .165, 0], [np.cos(a) * .012, .2, np.sin(a) * .012], [np.cos(a) * .034, .205, np.sin(a) * .034]], [.0022, .0018, .001], 3, 'stem', False))
    return m


def corn_plant(rng, H, leaves, L, cobs=0, tassel=False, open_=True):
    lean = rng.uniform(-.03, .03, 2)
    q = np.linspace(0, 1, 6)
    m = Mesh().add(tube(np.stack([lean[0] * q ** 2, -.03 + (H + .03) * q, lean[1] * q ** 2], 1), np.linspace(.017, .008, 6) * (.6 + .4 * H), 6))
    for i in range(leaves):
        f = .1 + .86 * i / max(1, leaves - 1)
        ll = L * (1 - .35 * abs(f - .45) * 2) * rng.uniform(.9, 1.1)
        m.add(leaf(ll, ll * .15 + .014, 66, -34 if f < .85 else 5, 'strap', 'corn_leaf', .5, 8, 1, wave=.07, rng=rng).up(.3).at([lean[0] * f * f, f * H, lean[1] * f * f], 180 * (i % 2) + rng.uniform(-35, 35)))
    for i in range(cobs):
        yaw = 90 + 180 * i + rng.uniform(-25, 25)
        c = np.array([np.sin(np.radians(yaw)), 0, np.cos(np.radians(yaw))])
        m.add(cob(rng, open_).at(np.array([0, (.42 + .15 * i) * H, 0]) + c * .02, yaw, 24, s=1.12 if open_ else .85))
    if tassel:
        for i in range(7):
            m.add(leaf(.15, .016, rng.uniform(62, 86), rng.uniform(20, 55), 'lance', 'corn_leaf', .2, 3, 1).at([lean[0], H - .01, lean[1]], 51 * i))
    return m


def corn(rng):
    part('corn_a', sprout(rng, 'corn_leaf', 1.15, 'strap', 2, .16))
    part('corn_b', corn_plant(rng, .27, 5, .27))
    part('corn_c', corn_plant(rng, .68, 8, .4, 1, False, False))
    part('corn_d', corn_plant(rng, 1.05, 9, .44, 2, True))
    part('corn_e', corn_plant(rng, 1.0, 9, .46, 2, True))
    for k, c in enumerate((['corn_a'], ['corn_b'], ['corn_c'], ['corn_d', 'corn_e'])):
        SETS['corn_%d' % k] = rows(rng, c, 4 if k < 2 else 3, 2, 1.7, 1.0, .05, .92, 1.08, 2)


# ---------------------------------------------------------------- 호박

def pumpkin_fruit(r, color=None, n=9):
    """골이 n개 있는 납작한 호박. 골 사이마다 그림 한 장이 들어간다."""
    prof = [(max(.002, np.cos(np.radians(a)) ** .8), np.sin(np.radians(a)) * .74 - .16 * np.exp(-((90 - abs(a)) / 16) ** 2) * np.sign(a)) for a in np.linspace(-90, 90, 11)]
    V, U, f, w = [], [], [], 5
    for i, (pr, py) in enumerate(prof):
        for k in range(n):
            for j in range(w):
                q = j / (w - 1)
                a = 2 * np.pi * (k + q) / n
                rr = pr * (1 - .13 * abs(2 * q - 1) ** 2.4)
                V.append([np.cos(a) * rr, py, np.sin(a) * rr])
                U.append([q, i / (len(prof) - 1)])
                if i and j:
                    a1, b1 = len(V) - 1, len(V) - 1 - n * w
                    f += [[b1 - 1, a1 - 1, b1], [b1, a1 - 1, a1]]
    U = np.array(U)
    m = fix(Mesh(V, sw(color, len(V)) if color else uv('pumpkin', U[:, 0], U[:, 1]), f)).at(s=r)
    return m.add(tube([[0, r * .5, 0], [r * .02, r * .72, 0], [r * .1, r * .9, r * .03], [r * .22, r * .98, r * .05]], [r * .13, r * .085, r * .08, r * .1], 6))


def pumpkin_leaf(rng, H, R):
    m = Mesh().add(tube([[0, -.02, 0], [.01, H * .55, .015], [0, H, .05]], [.008, .007, .006], 4, 'stem', False))
    return m.add(fan_leaf(R, 5, .16, .22, 'leaf', 3, 24, rng=rng).up(.3).at([0, H, .05], 0, rng.uniform(14, 30), rng.uniform(-10, 10)))


def pumpkin(rng):
    part('pumpkin_a', sprout(rng, 'leaf', 1.6, 'round', 2, .62))
    for c, n, sp, H, R in (('b', 6, .2, .13, .1), ('c', 11, .42, .2, .15), ('d', 13, .5, .22, .16)):
        m = Mesh()
        for i in range(n):
            a = np.radians(137.5 * i)
            d = sp * np.sqrt((i + .4) / n)
            m.add(pumpkin_leaf(rng, H * rng.uniform(.8, 1.2), R * rng.uniform(.82, 1.12)).at([np.cos(a) * d * .95, 0, np.sin(a) * d * 1.05], np.degrees(np.pi / 2 - a) + rng.uniform(-25, 25)))
        if c != 'b':
            for sd in (-1, 1):
                q = np.linspace(0, 1, 7)
                m.add(tube(np.stack([sd * sp * q, .012 + .01 * np.sin(q * 9), .16 * np.sin(q * 5) * sd], 1), np.linspace(.011, .005, 7), 4))
        if c == 'c':
            for i in range(2):
                a = np.radians(170 * i + 40)
                m.add(flower(.07, False, 5, 52).at([np.cos(a) * .3, .2, np.sin(a) * .34], 50 * i, 20 * np.sin(a), -20 * np.cos(a)))
        part('pumpkin_' + c, m)
    part('pumpkin_fruit', pumpkin_fruit(1.))
    part('pumpkin_young', pumpkin_fruit(1., 'lime', 7))
    SETS['pumpkin_0'] = rows(rng, 'pumpkin_a', 3, 2, 1.7, 1.0, .08)
    for k, c in enumerate('bcd'):
        SETS['pumpkin_%d' % (k + 1)] = rows(rng, 'pumpkin_' + c, 2, 1, 1.7, .5, .04)
    SETS['pumpkin_2'] += [('pumpkin_young', (-.2, .03, .34), 20, 0, 0, .05), ('pumpkin_young', (.6, .03, -.3), 80, 0, 0, .045)]
    SETS['pumpkin_3'] += [('pumpkin_fruit', (x, r * .7 - .02, z), yaw, t, -t, r) for x, z, r, yaw, t in
                          ((-.5, .34, .175, 20, 5), (.1, -.05, .13, 75, -7), (.5, .36, .16, 140, 4), (.76, -.3, .11, 10, 8), (-.82, -.3, .1, 50, -6))]


# ---------------------------------------------------------------- 양배추

def cabbage_leaf(L, a0, a1, cup, seg=6, rng=None):
    return leaf(L, L * 1.05, a0, a1, 'round', 'cabbage', cup, seg, 2, wave=.035, rng=rng)


def wrap_leaf(rng, R, cy):
    """양배추 속을 공처럼 감싸는 잎 한 장."""
    n, V, U = 6, [], []
    k = rng.uniform(.98, 1.05)
    for i in range(n):
        t = i / (n - 1)
        lat = np.radians(-62 + 140 * t)
        half = np.radians(46) * np.sqrt(np.sin(np.pi * (.12 + .8 * t)))
        for s in np.linspace(-1, 1, n):
            r = R * k * (1.02 + .07 * abs(s) ** 3 + .05 * t ** 4)  # 가장자리는 살짝 뜬다
            lon = s * half / max(.35, np.cos(lat))
            V.append([np.sin(lon) * np.cos(lat) * r, cy + np.sin(lat) * r * .92, np.cos(lon) * np.cos(lat) * r])
            U.append([.5 + s * .46, t])
    U = np.array(U)
    return fix(Mesh(V, uv('cabbage', U[:, 0], U[:, 1]), grid_faces(n, n)), [0, cy, 0])


def cabbage_head(rng, r, head=True):
    m = Mesh()
    for i in range(7):
        m.add(cabbage_leaf(r * rng.uniform(1.5, 1.75), rng.uniform(26, 40), rng.uniform(-6, 12), .3, rng=rng).up(.3).at([0, .01, 0], 360 / 7 * i + rng.uniform(-9, 9)))
    for i in range(6):
        m.add(cabbage_leaf(r * rng.uniform(1.3, 1.45), rng.uniform(58, 66), rng.uniform(48, 62), .42, rng=rng).up(.2).at([0, .02, 0], 60 * i + 25 + rng.uniform(-9, 9)))
    if head:
        for i in range(7):
            m.add(wrap_leaf(rng, r * .84, r * .72).at(yaw=360 / 7 * i + rng.uniform(-8, 8)))
        m.add(ball(r * .8, 6, 10, 'cabbage', scale=(1, .92, 1)).at([0, r * .72, 0]))
    else:
        for i in range(8):  # 아직 벌어져 있는 속잎
            m.add(cabbage_leaf(r * rng.uniform(.8, 1.0), rng.uniform(66, 78), rng.uniform(76, 100), .5, rng=rng).up(.25).at([0, .02, 0], 137.5 * i))
    return m


def cabbage(rng):
    part('cabbage_a', sprout(rng, 'cabbage', 1.1, 'round', 3, .6))
    m = Mesh()
    for i in range(8):
        q = i / 7
        m.add(cabbage_leaf(.125 * (1.05 - .4 * q), 40 + 38 * q, 4 + 60 * q, .3, 5, rng).up(.3).at(yaw=137.5 * i))
    part('cabbage_b', m)
    part('cabbage_c', cabbage_head(rng, .125, False))
    part('cabbage_d', cabbage_head(rng, .165, True))
    for k, c in enumerate('abcd'):
        SETS['cabbage_%d' % k] = rows(rng, 'cabbage_' + c, 3, 2, 1.7, 1.15, .03, .93, 1.07)


for i, crop in enumerate((carrot, tomato, strawberry, corn, pumpkin, cabbage)):
    crop(np.random.default_rng(100 + i))


# ---------------------------------------------------------------- 수확물 하나 (씨앗 상자, 슬라임 몸속, 아이콘)

def items(rng):
    m = Mesh().add(carrot_root(.17, .16, .62))
    for i in range(5):
        m.add(fern(rng, .42, 84 - 12 * (i > 1), 60 - 30 * (i > 1), 5, 1.6).at([0, .15, 0], 72 * i))
    part('item_carrot', m.at([0, .1, 0]))
    part('item_tomato', tomato_fruit(.42, None, 16))
    part('item_strawberry', berry(.42))
    part('item_corn', cob(rng).at([0, -.36, 0], s=4.2))
    part('item_pumpkin', pumpkin_fruit(.5))
    m = ball(.4, 6, 10, 'cabbage', scale=(1, .92, 1))
    for i in range(7):
        m.add(wrap_leaf(rng, .43, 0).at(yaw=360 / 7 * i + rng.uniform(-8, 8)))
    part('item_cabbage', m)
    m = lathe([(.002, -.46), (.18, -.43), (.29, -.28), (.32, -.05), (.3, .18), (.24, .36), (.12, .45), (.002, .47)], 14, 'swatch', lambda a, v: 1 + .06 * np.sin(a * 2 + v * 5) + .03 * np.sin(a * 3))
    m.t = sw('potato', len(m.v))
    for i in range(9):
        a, y = rng.uniform(0, 6.28), rng.uniform(-.3, .3)
        r = .31 * np.sqrt(max(.1, 1 - (y / .47) ** 2)) * (1 + .06 * np.sin(a * 2 + (y + .46) / .93 * 5))
        m.add(ball(.028, 3, 6, color='eye', scale=(1, .6, 1)).at([np.cos(a) * r, y, np.sin(a) * r]))
    part('item_potato', m)


# ---------------------------------------------------------------- 몬스터. 앞은 +z, 바닥은 y = 0

def jelly(profile, sides=28):
    """반투명 몸통. 그림 좌표의 v는 높이라서 색이 위아래로 부드럽게 변한다."""
    m = lathe(profile, sides, 'swatch')
    y = m.v[:, 1]
    m.t = np.stack([np.full(len(y), .5), (y - y.min()) / (y.max() - y.min())], 1)
    return m


def smooth(points, n=5):
    """점 사이를 부드러운 곡선으로 채운다."""
    p = np.array(points, float)
    q = np.concatenate([[2 * p[0] - p[1]], p, [2 * p[-1] - p[-2]]])
    out = []
    for i in range(1, len(q) - 2):
        for t in np.arange(n) / n:
            a, b, c, d = q[i - 1:i + 3]
            out.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3))
    out = np.array(out + [p[-1]])
    out[:, 0] = np.maximum(out[:, 0], .002)
    return out


def face(eye, gap, y, z, mouth='smile'):
    """눈 두 개, 볼, 입을 몸통 겉면에 붙인다. z(x, y)는 그 자리의 겉면 위치."""
    m = Mesh()
    for sd in (-1, 1):
        x, f = sd * gap, z(gap, y)
        yaw = np.degrees(np.arctan2(z(gap - .02, y) - z(gap + .02, y), .04))
        m.add(ball(eye, 6, 10, color='black', scale=(.74, 1, .4)).at([x, y, f], sd * yaw))
        m.add(ball(eye * .32, 4, 6, color='white', scale=(1, 1, .6)).at([x + eye * .2, y + eye * .42, z(abs(x + eye * .2), y + eye * .42) + eye * .34]))
        m.add(ball(eye * .15, 3, 5, color='white', scale=(1, 1, .6)).at([x - eye * .22, y - eye * .35, z(abs(x - eye * .22), y - eye * .35) + eye * .36]))
        bx, by = gap * 1.7, y - eye * 1.2
        yaw = np.degrees(np.arctan2(z(bx - .02, by) - z(bx + .02, by), .04))
        m.add(ball(eye * .62, 4, 9, color='blush', scale=(1.1, .62, .22)).at([sd * bx, by, z(bx, by)], sd * yaw))
    a = np.radians(np.linspace(200, 340, 7) if mouth == 'smile' else np.linspace(30, 150, 7))
    c = y - eye * (.72 if mouth == 'smile' else 1.35)
    lips = tube([[np.cos(t) * eye * .52, c + np.sin(t) * eye * .42, z(0, c + np.sin(t) * eye * .42) + eye * .03] for t in a], eye * .1, 5, 'swatch')
    lips.t = sw('mouth', len(lips.v))
    return m.add(lips)


def round_front(profile):
    """돌려 만든 몸통의 앞쪽 겉면: (x, y) -> z"""
    p = np.array(profile)
    p = p[np.argmax(p[:, 0] > .2) if (p[:, 0] > .2).any() else 0:]
    p = p[np.argsort(p[:, 1], kind='stable')]
    return lambda x, y: np.sqrt(max(1e-4, np.interp(y, p[:, 1], p[:, 0]) ** 2 - x ** 2))


def monsters(rng):
    # 슬라임: 반지름 0.5, 높이 약 0.7. 크기는 게임 안에서 종류마다 정한다
    a = smooth([(.002, 0), (.36, 0), (.49, .05), (.525, .17), (.5, .33), (.41, .5), (.25, .625), (.002, .67)])
    b = smooth([(.002, 0), (.35, 0), (.48, .05), (.515, .17), (.48, .33), (.36, .49), (.2, .62), (.1, .73), (.045, .83), (.002, .87)])
    part('slime', jelly(a))
    part('slime_drop', jelly(b))
    part('slime_face', face(.085, .15, .315, round_front(a)))
    part('slime_drop_face', face(.085, .15, .3, round_front(b)))
    m = Mesh().add(tube([[0, .64, 0], [.01, .72, 0], [0, .79, .01]], [.014, .012, .01], 5))
    for i in range(2):
        m.add(leaf(.24, .17, 42, -28, 'ovate', 'leaf', .3, 6, 2).up(.35).at([0, .785, .01], 90 + 180 * i + 12))
    part('slime_leaf', m.add(leaf(.1, .05, 84, 66, 'lance', 'leaf', .4, 4, 1).up(.3).at([0, .785, .01], 20)))
    # 왕관
    n = 30
    V, U = [], []
    for k in range(n + 1):
        a = 2 * np.pi * k / n
        h = .13 + .1 * (1 - abs((k % 6) / 3 - 1)) ** 1.0
        for y, r in ((0, .2), (.03, .212), (.06, .2), (h, .222), (h - .004, .2), (.03, .182), (0, .185)):
            V.append([np.cos(a) * r, y, np.sin(a) * r])
    m = fix(Mesh(V, sw('gold', len(V)), grid_faces(n + 1, 7)))
    for i in range(5):
        a = 2 * np.pi * (i * 6 + 3) / n
        m.add(ball(.026, 5, 8, color='gold').at([np.cos(a) * .216, .24, np.sin(a) * .216]))
        m.add(ball(.028, 5, 8, color=('red', 'teal')[i % 2], scale=(1, 1, 1)).at([np.cos(a) * .205, .085, np.sin(a) * .205]))
    part('crown', m)
    # 버섯돌이
    body = smooth([(.002, .05), (.16, .05), (.235, .11), (.25, .21), (.215, .33), (.165, .43), (.14, .5), (.002, .52)], 3)
    m = lathe(body, 18, 'swatch')
    m.t = sw('cream', len(m.v))
    part('mush_body', m.add(face(.05, .085, .27, round_front(body))))
    top = smooth([(.002, .43), (.17, .42), (.33, .4), (.4, .435), (.405, .5), (.35, .64), (.23, .75), (.1, .795), (.002, .805)], 3)
    m = lathe(top, 24, 'cap')
    under = m.v[:, 1] < .425
    m.t[under] = sw('cream', under.sum())
    for a, lat, r in ((90, 34, .075), (18, 22, .055), (162, 24, .06), (235, 30, .07), (300, 26, .05), (60, 66, .045), (200, 64, .05), (125, 12, .035), (52, 10, .032), (270, 8, .035)):
        a, y = np.radians(a), .5 + .3 * np.sin(np.radians(lat))
        i = int(np.argmin(abs(top[len(top) // 2:, 1] - y))) + len(top) // 2
        d = np.array([np.cos(a), 0, np.sin(a)])
        nrm = np.array([np.cos(a) * np.cos(np.radians(lat + 14)), np.sin(np.radians(lat + 14)), np.sin(a) * np.cos(np.radians(lat + 14))])
        pit = np.degrees(np.arccos(np.clip(nrm[1], -1, 1)))
        m.add(ball(r, 4, 10, color='white', scale=(1, .3, 1)).at(d * top[i, 0] * .985 + [0, top[i, 1], 0], np.degrees(np.arctan2(d[0], d[2])), pit))
    part('mush_cap', m)
    part('mush_foot', ball(.075, 5, 9, color='brown', scale=(.9, .62, 1.25)).at([0, .045, .02]))
    # 밤송이: 중심이 원점인 가시 공
    R = .27
    m = ball(R * .93, 9, 16, color='spike')
    k = 150
    for i in range(k):
        y = 1 - 2 * (i + .5) / k
        a = i * 2.39996
        d = np.array([np.cos(a) * np.sqrt(1 - y * y), y, np.sin(a) * np.sqrt(1 - y * y)])
        if d[2] > .72 and abs(d[1] - .04) < .62:
            continue  # 얼굴 자리
        L = rng.uniform(.1, .135)
        o = np.cross(d, [0, 1, 0] if abs(d[1]) < .9 else [1, 0, 0])
        o /= np.linalg.norm(o)
        o2 = np.cross(d, o)
        w = .027
        tip = d * (R * .9 + L) + o * rng.uniform(-.02, .02)
        v = [d * R * .88 + (np.cos(t) * o + np.sin(t) * o2) * w for t in (0, 2.094, 4.189)] + [tip]
        c = Mesh(v, np.concatenate([sw('spike', 3), sw('tan', 1)]), [[0, 1, 3], [1, 2, 3], [2, 0, 3]])
        m.add(fix(c, d * R * .8))
    f = ball(1, 7, 14, color='tan', scale=(.185, .165, .06)).at([0, .01, R * .86])
    front = lambda x, y: R * .86 + .06 * np.sqrt(max(0, 1 - (x / .185) ** 2 - ((y - .01) / .165) ** 2))
    part('burr', m.add(f, face(.046, .07, .035, front, 'frown')))
    # 물방울, 터질 때 튀는 조각, 느낌표
    part('drop', jelly([(np.sin(t) * .5, .5 - np.cos(t) * .5) for t in np.linspace(.01, 3.13, 9)], 12))
    m = lathe([(.002, 0), (.055, .02), (.062, .06), (.05, .1), (.002, .115)], 10, 'swatch')
    m.add(lathe([(.002, .16), (.04, .17), (.075, .42), (.06, .48), (.002, .5)], 10, 'swatch'))
    m.t = sw('yellow', len(m.v))
    part('bang', m)


# ---------------------------------------------------------------- 화장실, 씨앗 상자. 앞은 +z

def plank(rng, size, pos, yaw=0, pitch=0, roll=0):
    """나무판 하나. 판마다 그림의 다른 곳을 써서 무늬가 달라 보인다."""
    u, v = rng.uniform(0, .62), rng.uniform(0, .3)
    return box(size, 'wood', uvr=(u, u + .36, v, v + .7)).at(pos, yaw, pitch, roll)


def sign(row, w, h, pos, yaw=0):
    """글씨가 있는 앞면. 유니티에서 +z를 보는 면은 오른쪽이 -x다."""
    v = [[w / 2, -h / 2, .012], [-w / 2, -h / 2, .012], [-w / 2, h / 2, .012], [w / 2, h / 2, .012]]
    v0 = .5 - .5 * row
    m = Mesh(v, uv('sign', [0, 1, 1, 0], [v0, v0, v0 + .5, v0 + .5]), [[0, 1, 2], [0, 2, 3]])
    if m.n[0, 2] < 0:
        m = Mesh(v, m.t, m.f[:, ::-1])
    return Mesh().add(box((w + .02, h + .02, .022), color='brown'), m).at(pos, yaw)


def moon(r, z):
    a = np.radians(np.linspace(-118, 118, 13))
    out = np.stack([np.cos(a) * r, np.sin(a) * r], 1)
    b = np.radians(np.linspace(-90, 90, 13))
    x0, y0 = out[0]
    inn = np.stack([x0 + np.cos(b) * r * .62 * 1.05, np.sin(b) * abs(y0)], 1)
    V = [[-x, y, z] for x, y in np.concatenate([out, inn])]
    f = []
    for i in range(12):
        f += [[i, i + 1, i + 13], [i + 13, i + 1, i + 14]]
    m = Mesh(V, sw('dark', 26), f)
    return m if m.n[:, 2].mean() > 0 else Mesh(V, m.t, m.f[:, ::-1])


def privy(rng):
    W, D, H0, H1 = 1.3, 1.25, 2.12, 1.86  # 폭, 깊이, 앞 높이, 뒤 높이
    m = Mesh()
    for i in range(7):  # 바닥
        m.add(plank(rng, (W / 7 - .008, .05, D), ((i - 3) * W / 7, .1, 0)))
    m.add(box((W, .08, .09), color='dark').at([0, .04, D / 2 - .1]), box((W, .08, .09), color='dark').at([0, .04, -D / 2 + .1]))
    n = 8
    for i in range(n):  # 뒷벽
        m.add(plank(rng, (W / n - .008, H1 - .1, .035), ((i - (n - 1) / 2) * W / n, .1 + (H1 - .1) / 2, -D / 2)))
    for sd in (-1, 1):  # 옆벽: 지붕 기울기를 따라 높이가 다르다
        for i in range(n):
            z = (i - (n - 1) / 2) * D / n
            h = H1 + (H0 - H1) * (z / D + .5) - .1
            m.add(plank(rng, (.035, h, D / n - .008), (sd * W / 2, .1 + h / 2, z)))
        m.add(plank(rng, (.055, .07, D + .02), (sd * (W / 2 + .03), .55, 0)), plank(rng, (.055, .07, D + .02), (sd * (W / 2 + .03), 1.45, 0)))
        m.add(plank(rng, (.085, H0 - .05, .085), (sd * W / 2, H0 / 2 + .05, D / 2)), plank(rng, (.085, H1 - .05, .085), (sd * W / 2, H1 / 2 + .05, -D / 2)))
        fw = (W - .76) / 2  # 문 옆의 벽
        m.add(plank(rng, (fw, H0 - .12, .035), (sd * (.38 + fw / 2), H0 / 2 + .04, D / 2)))
    m.add(plank(rng, (.78, H0 - 1.78, .035), (0, 1.76 + (H0 - 1.78) / 2, D / 2)))
    ang = np.degrees(np.arctan2(H0 - H1, D))
    L = (D + .42) / np.cos(np.radians(ang))
    for i in range(8):  # 지붕
        m.add(plank(rng, ((W + .36) / 8 - .006, .04, L), ((i - 3.5) * (W + .36) / 8, (H0 + H1) / 2 + .045 + .012 * (i % 2), 0), 0, -ang))
    m.add(plank(rng, (W + .4, .06, .05), (0, H0 + .06, D / 2 + .2)))
    # 안쪽 의자(뚜껑이 덮여 있다)와 밖의 디딤돌, 등불, 간판
    m.add(plank(rng, (W - .08, .04, .5), (0, .5, -D / 2 + .28)), plank(rng, (W - .08, .4, .03), (0, .3, -D / 2 + .52)))
    m.add(lathe([(.002, .52), (.2, .52), (.21, .535), (.2, .555), (.002, .56)], 16, 'swatch').at([0, 0, -D / 2 + .28]))
    m.t[-(5 * 17):] = sw('brown', 5 * 17)
    m.add(ball(1, 5, 11, color='iron', scale=(.42, .07, .24)).at([0, .02, D / 2 + .3]))
    m.add(sign(0, .5, .25, (0, 1.93, D / 2 + .035)))
    part('privy', m)
    # 문: 경첩이 원점이고 -x 쪽으로 펼쳐진다. +y 회전이 바깥으로 열리는 방향이다
    d = Mesh()
    for i in range(5):
        d.add(plank(rng, (.75 / 5 - .006, 1.58, .03), (-.375 + (i - 2) * .15, .79, 0)))
    for y in (.25, 1.33):
        d.add(plank(rng, (.7, .1, .025), (-.375, y, .026)))
    d.add(plank(rng, (.09, 1.16, .022), (-.375, .79, .025), 0, 0, 27))
    d.add(moon(.085, .018).at([-.375, 1.17, 0]))
    d.add(moon(.085, .018).at([-.375, 1.17, 0], 180))
    d.add(ball(.026, 5, 8, color='iron').at([-.68, .78, .05]), tube([[-.68, .78, .01], [-.68, .78, .05]], .012, 6, 'swatch'))
    d.t[-16:] = sw('iron', 16)
    part('privy_door', d)


def crate(rng):
    W, D, H = .78, .5, .36
    m = Mesh()
    for i in range(3):
        y = .06 + i * .12
        for sd in (-1, 1):
            m.add(plank(rng, (W, .105, .025), (0, y, sd * D / 2)), plank(rng, (.025, .105, D), (sd * W / 2, y, 0)))
    for sx in (-1, 1):
        for sz in (-1, 1):
            m.add(plank(rng, (.055, H + .03, .055), (sx * (W / 2 - .015), H / 2, sz * (D / 2 - .015))))
    m.add(box((W - .03, .02, D - .03), color='dark').at([0, .1, 0]))
    m.add(sign(1, .34, .17, (0, .2, D / 2 + .035)))
    part('crate', m)
    q = [('item_cabbage', -.23, .1, .5), ('item_pumpkin', .22, .08, .34), ('item_tomato', 0, .13, .24), ('item_tomato', .08, -.05, .23), ('item_corn', -.05, -.13, .3),
         ('item_carrot', .27, -.12, .34), ('item_strawberry', -.29, -.14, .16), ('item_strawberry', -.2, -.17, .15), ('item_strawberry', -.12, .2, .15), ('item_potato', .05, .19, .22), ('item_potato', -.03, .02, .22)]
    SETS['crate_fill'] = [(n, (x, .27 + .02 * (i % 3), z), rng.uniform(0, 360), rng.uniform(-30, 30) + (70 if n in ('item_corn', 'item_carrot') else 0), rng.uniform(-30, 30), s) for i, (n, x, z, s) in enumerate(q)]


for i, thing in enumerate((items, monsters, privy, crate)):
    thing(np.random.default_rng(200 + i))
