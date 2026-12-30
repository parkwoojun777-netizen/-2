"""모형에 입힐 그림(1024x1024)을 그린다. 붓으로 칠한 듯한 얼룩은 잡음으로 만든다."""
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from kit import SIZE, TILE, TILES, SWATCH, noise, mix, hexc

N = TILE


def grid():
    v, u = np.mgrid[0:N, 0:N] / (N - 1.)
    return u, 1 - v  # v는 아래가 0


def leaf_tile(rng, dark, mid, light, vein, nveins=6, slope=.55, vein_w=.035, base_dark=.35):
    u, v = grid()
    x = np.abs(u - .5) * 2
    n = noise(rng, N, 5, 4)
    fine = noise(rng, N, 24, 2)
    c = mix(dark, mid, .25 + .75 * v + (n - .5) * .8)
    c = mix(c, light, np.clip((n - .45) * 1.6, 0, 1) * .55 + .25 * v)
    q = (v - x * slope * .5) * nveins
    d = np.abs(q - np.round(q)) / nveins
    side = np.exp(-(d / vein_w * 2.4) ** 2) * (1 - x ** 2 * .8)
    c = mix(c, vein, side * .5)
    # 잎맥 사이가 살짝 부풀어 보이게 한쪽을 어둡게
    c = mix(c, dark, np.clip((q - np.floor(q)) - .55, 0, 1) * .5 * (1 - x * .5))
    c = mix(c, vein, np.exp(-(x / .055) ** 2) * .85 * (1 - v * .4))
    c = mix(c, dark, np.exp(-v / .16) * base_dark)
    c = mix(c, light, np.clip(x - .86, 0, 1) * 2.2)
    return c * (0.94 + .12 * fine[..., None])


def tiles(font):
    rng = np.random.default_rng(7)
    u, v = grid()
    n = noise(rng, N, 4, 4)
    fine = noise(rng, N, 32, 2)
    out = {}
    out['leaf'] = leaf_tile(rng, hexc('#2f6b2a'), hexc('#4f9a35'), hexc('#8cc653'), hexc('#c4e28a'))
    out['leaf2'] = leaf_tile(rng, hexc('#23602f'), hexc('#3d8a3c'), hexc('#79ba55'), hexc('#b8dc93'), 7, .8)
    # 옥수수 잎: 나란한 잎맥
    x = np.abs(u - .5) * 2
    c = mix(hexc('#3a7a2c'), hexc('#6cae3e'), .2 + .6 * v + (n - .5) * .5)
    c = mix(c, hexc('#a9d565'), (np.cos(u * 60) * .5 + .5) ** 3 * .35)
    c = mix(c, hexc('#d9efa0'), np.exp(-(x / .09) ** 2) * .9)
    c = mix(c, hexc('#b9b04c'), np.clip(v - .82, 0, 1) * 3 * n)
    out['corn_leaf'] = c
    # 양배추: 밑동은 희고 굵은 잎맥이 갈라진다
    c = mix(hexc('#a9cf8c'), hexc('#5f9f63'), np.clip(v * 1.1 + (n - .5) * .6, 0, 1))
    c = mix(c, hexc('#3f7f55'), np.clip((n - .55) * 1.6, 0, 1) * .5)
    q = (v - x * .75) * 5
    d = np.abs(q - np.round(q)) / 5
    c = mix(c, hexc('#e6f3c9'), np.exp(-(d / .016) ** 2) * (1 - x * .55) * .75)
    c = mix(c, hexc('#eef7d8'), np.exp(-(x / (.13 * (1.15 - v))) ** 2) * .95)
    c = mix(c, hexc('#e9f4cf'), np.exp(-v / .14) * .8)
    out['cabbage'] = c
    # 당근: 가로 주름
    rings = np.clip(np.sin(v * 70 + np.sin(u * 18) * 1.3 + n * 9), 0, 1) ** 6
    c = mix(hexc('#e56a1c'), hexc('#ff9a35'), n * .9 + .1)
    c = mix(c, hexc('#b9470f'), rings * .55 * (noise(rng, N, 10, 2) > .45))
    c = mix(c, hexc('#a5490f'), np.exp(-(1 - v) / .05) * .6)
    out['carrot'] = c
    # 토마토: 꼭지(v=1) 쪽이 살짝 연하고 아래가 진하다
    c = mix(hexc('#c21f17'), hexc('#ee4a2a'), .25 + .6 * v + (n - .5) * .4)
    c = mix(c, hexc('#f98b3f'), np.exp(-(1 - v) / .1) * .65)
    c = mix(c, hexc('#ff9d7a'), np.exp(-(((u % .25) - .125) / .035) ** 2 - ((v - .68) / .12) ** 2) * .35)
    out['tomato'] = c
    # 딸기: 씨
    c = mix(hexc('#b8121f'), hexc('#e8283a'), .25 + .5 * v + (n - .5) * .5)
    row = v * 9
    k = np.floor(row)
    sx = (u * 12 + .5 * (k % 2)) % 1 - .5
    sy = (row - k) - .5
    dd = (sx / .16) ** 2 + (sy / .3) ** 2
    c = mix(c, hexc('#8e0a16'), np.exp(-dd / 3.2) * .75)
    c = mix(c, hexc('#ffd873'), dd < 1)
    c = mix(c, hexc('#fbe3b0'), np.exp(-(1 - v) / .045) * .6)
    out['berry'] = c
    # 옥수수 알갱이
    row = v * 16
    k = np.floor(row)
    sx = (u * 12) % 1 - .5
    sy = (row - k) - .5
    dd = np.sqrt((sx / .5) ** 2 + (sy / .5) ** 2)
    c = mix(hexc('#fff0a0'), hexc('#f6bf2c'), dd ** 1.6)
    c = mix(c, hexc('#b57c14'), np.clip(dd - .86, 0, 1) * 4)
    out['kernel'] = c * (.93 + .14 * n[..., None])
    # 호박: 골(u가 0과 1)이 어둡다
    g = np.abs(u - .5) * 2
    c = mix(hexc('#f79a2b'), hexc('#d8640f'), g ** 2.2 + (n - .5) * .35)
    c = mix(c, hexc('#ffc163'), np.exp(-(g / .4) ** 2) * .5 * v)
    c = mix(c, hexc('#9c3f08'), np.clip(g - .86, 0, 1) * 4)
    c = mix(c, hexc('#a8791f'), np.exp(-(1 - v) / .06) * .6)
    out['pumpkin'] = c
    c = mix(hexc('#4c8a35'), hexc('#8dc35a'), np.sin(u * np.pi) * .7 + (n - .5) * .5)
    out['stem'] = mix(c, hexc('#d4e6a2'), np.clip(v - .9, 0, 1) * 3)
    # 꽃잎: 아래(v=0)가 꽃 가운데. 왼쪽 반은 흰색, 오른쪽 반은 노란색
    w = mix(hexc('#f3e27a'), hexc('#ffffff'), v * 3.2)
    y = mix(hexc('#e88f12'), hexc('#ffdc3c'), v * 1.8 + (n - .5) * .3)
    out['petal'] = np.where((u < .5)[..., None], w, y)
    # 나무판
    wob = noise(rng, N, 3, 3)
    streak = noise(rng, N, 40, 2)[:, :1].T  # 세로로 길게 이어지는 결
    grain = np.sin((u * 7 + wob * 2.2) * 6.28) * .5 + .5
    c = mix(hexc('#855d3b'), hexc('#b58656'), .15 + .45 * n + .4 * streak)
    c = mix(c, hexc('#6a4527'), grain ** 5 * .55)
    c = mix(c, hexc('#5a3a22'), np.clip(np.abs(u - .5) * 2 - .88, 0, 1) * 5)
    for kx, ky in ((.32, .72), (.66, .28)):
        r = np.sqrt(((u - kx) / .07) ** 2 + ((v - ky) / .1) ** 2)
        c = mix(c, hexc('#54341d'), np.exp(-r ** 2 * 2) * .7 + np.exp(-((r - 1.2) / .22) ** 2) * .35)
    out['wood'] = c * (.92 + .16 * fine[..., None])
    # 버섯갓: 위(v=1)가 진하고 가장자리가 연하다
    c = mix(hexc('#e4574a'), hexc('#c42f33'), v * .9 + (n - .5) * .4)
    c = mix(c, hexc('#f39a7c'), np.exp(-v / .09) * .7)
    out['cap'] = c
    s = np.zeros((N, N, 3))
    cols = dict(black='#17131a', white='#ffffff', cream='#f4e4c4', gold='#f3b92e', blush='#ff8f97', brown='#7a4a2a', dark='#2a1c18', iron='#5c6068',
                yellow='#ffd94a', green='#5fae45', lime='#a6d860', red='#d8343a', tan='#d9b184', spike='#8a5a30', teal='#3aa6a0', mouth='#7c2434', potato='#b98452', eye='#7a5230')
    for i in range(64):
        name = SWATCH[i % len(SWATCH)]  # 남는 칸에도 색을 채워 밉맵에서 검은색이 번지지 않게 한다
        x0, y0 = i % 8 * N // 8, i // 8 * N // 8
        s[y0:y0 + N // 8, x0:x0 + N // 8] = hexc(cols[name])
    out['swatch'] = s
    # 화장실과 상자에 붙이는 작은 간판 (글꼴: Jua, OFL)
    im = Image.fromarray(np.clip(mix(hexc('#caa06a'), hexc('#e6c590'), .3 + .6 * n) * (.94 + .12 * fine[..., None]), 0, 255).astype(np.uint8))
    d = ImageDraw.Draw(im)
    for k, text in enumerate(('화장실', '씨앗')):
        y0 = k * N // 2
        f = ImageFont.truetype(font, 78)
        d.rectangle([7, y0 + 7, N - 8, y0 + N // 2 - 8], outline=(122, 78, 42), width=5)
        d.text((N / 2, y0 + N / 4), text, fill=(84, 48, 24), font=f, anchor='mm')
    out['sign'] = np.asarray(im, float)
    out['soil'] = mix(hexc('#5b4030'), hexc('#8a6548'), n * .8 + fine * .4 - .1)
    return out


def build(font):
    a = np.zeros((SIZE, SIZE, 3))
    t = tiles(font)
    for i, name in enumerate(TILES):
        a[i // 4 * N:i // 4 * N + N, i % 4 * N:i % 4 * N + N] = t[name]
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))


if __name__ == '__main__':
    import sys
    build(sys.argv[1]).save(sys.argv[2])
