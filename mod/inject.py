#!/usr/bin/env python3
"""게임의 시작 목록 JSON 두 개에 모드를 등록한 사본을 만든다.  inject.py <*_Data 폴더> <출력 폴더> [dll:네임스페이스:클래스 ...]"""
import json, os, sys
data, out = sys.argv[1:3]
extra = sys.argv[3:]
os.makedirs(out, exist_ok=True)
names = json.load(open(os.path.join(data, 'ScriptingAssemblies.json'), encoding='utf-8'))
loads = json.load(open(os.path.join(data, 'RuntimeInitializeOnLoads.json'), encoding='utf-8'))
if 'YuhanMod.dll' in names['names']:
    sys.exit('이미 모드가 적용된 파일입니다. 원본에서 실행하세요.')
for spec in ['0Harmony', 'YuhanMod:YuhanMod:Entry'] + extra:
    p = spec.split(':')
    names['names'].append(p[0] + '.dll')
    names['types'].append(16)
    if len(p) == 3:
        loads['root'].append(dict(assemblyName=p[0], nameSpace=p[1], className=p[2],
                                  methodName='Init', loadTypes=1, isUnityClass=False))
for n, d in (('ScriptingAssemblies.json', names), ('RuntimeInitializeOnLoads.json', loads)):
    json.dump(d, open(os.path.join(out, n), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
