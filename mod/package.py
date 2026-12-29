#!/usr/bin/env python3
"""원본 게임 압축에서 DLL 하나만 모드가 든 것으로 바꾸고 안내문을 넣은 새 압축을 만든다. 나머지 파일은 압축된 바이트 그대로 옮긴다.
사용법: package.py <원본 게임.zip> <모드가 든 Unity.AI.Navigation.dll> <OFL.txt> <출력.zip>"""
import copy, os, sys, time, zipfile

src, dll, ofl, out = sys.argv[1:5]
here = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'package')


def text(*paths):
    """윈도우 메모장에서 바로 읽히게 BOM과 CRLF를 붙인다."""
    parts = [open(p, encoding='utf-8-sig').read().replace('\r\n', '\n').strip() for p in paths]
    return ('\n\n' + '=' * 60 + '\n\n').join(parts).replace('\n', '\r\n').encode('utf-8-sig')


with zipfile.ZipFile(src) as zi, zipfile.ZipFile(out, 'w') as zo:
    items = sorted(zi.infolist(), key=lambda i: i.header_offset)
    target = [i for i in items if i.filename.endswith('_Data/Managed/Unity.AI.Navigation.dll')]
    if len(target) != 1:
        sys.exit('원본 압축에서 Unity.AI.Navigation.dll 을 찾지 못했습니다.')
    if b'YuhanMod' in zi.read(target[0]):
        sys.exit('이미 모드가 든 압축입니다. 원본에서 실행하세요.')
    ends = [i.header_offset for i in items[1:]] + [zi.start_dir]
    for i, end in zip(items, ends):
        if i is target[0]:
            n = zipfile.ZipInfo(i.filename, i.date_time)
            n.external_attr = i.external_attr
            zo.writestr(n, open(dll, 'rb').read(), zipfile.ZIP_DEFLATED, 9)
            continue
        n = copy.copy(i)
        n.header_offset = zo.fp.tell()
        zi.fp.seek(i.header_offset)
        left = end - i.header_offset
        while left:
            b = zi.fp.read(min(left, 1 << 22))
            zo.fp.write(b)
            left -= len(b)
        zo.filelist.append(n)
        zo.NameToInfo[n.filename] = n
        zo.start_dir = zo.fp.tell()
        zo._didModify = True
    for name, paths in (('모드 안내.txt', ['README_KO.txt']), ('모드 라이선스.txt', ['Harmony-LICENSE.txt', os.path.abspath(ofl)])):
        n = zipfile.ZipInfo(target[0].filename.split('/')[0] + '/' + name, time.localtime()[:6])
        n.external_attr = target[0].external_attr
        zo.writestr(n, text(*(os.path.join(here, p) for p in paths)), zipfile.ZIP_DEFLATED)
print(out, format(os.path.getsize(out), ','), 'bytes')
