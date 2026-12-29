#!/usr/bin/env python3
"""Describes how to change user32.dll of the Wine in rootfs.tzst, so that it forwards some functions to uniruninput.dll.

Usage: user32.py <folder "lib/wine" with the original files>. Writes the changes that the app applies (DllPatcher)."""
import hashlib
import json
import os
import struct
import sys

LIBRARY = 'uniruninput'
FUNCTIONS = ['EnableMouseInPointer', 'GetPointerInfo', 'IsMouseInPointerEnabled']


def get_changes(data):
    read = lambda layout, offset: struct.unpack_from('<' + layout, data, offset)
    pe = read('I', 0x3c)[0]
    assert data[pe:pe + 4] == b'PE\0\0'
    section_count, optional_size = read('H', pe + 6)[0], read('H', pe + 20)[0]
    optional = pe + 24
    # The first of the data directories is the one of the exports.
    directory = optional + (112 if read('H', optional)[0] == 0x20b else 96)
    exports, exports_size = read('II', directory)
    for i in range(section_count):
        section = optional + optional_size + i * 40
        size, address, raw_size, raw = read('IIII', section + 8)
        if address <= exports < address + raw_size:
            break
    offset = lambda rva: rva - address + raw

    # A function whose address lies within the directory is the name of a function in another library. The names go behind
    # the end of the directory, which is also the end of its section, and the directory grows by them.
    assert exports == address and exports_size == size
    assert not any(data[offset(exports + exports_size):raw + raw_size])
    base, function_count, name_count, functions, names, ordinals = read('6I', offset(exports) + 16)
    changes, end = [], exports + exports_size
    for i in range(name_count):
        name = offset(read('I', offset(names) + i * 4)[0])
        name = data[name:data.index(b'\0', name)].decode()
        if name in FUNCTIONS:
            function = offset(functions) + read('H', offset(ordinals) + i * 2)[0] * 4
            target = f'{LIBRARY}.{name}\0'.encode()
            changes += [(function, struct.pack('<I', end)), (offset(end), target)]
            end += len(target)
    assert len(changes) == 2 * len(FUNCTIONS) and end <= address + raw_size
    changes += [(directory + 4, struct.pack('<I', end - exports)), (section + 8, struct.pack('<I', end - address))]
    return sorted(changes)


def main():
    result = []
    for folder in ('x86_64-windows', 'i386-windows'):
        with open(os.path.join(sys.argv[1], folder, 'user32.dll'), 'rb') as file:
            data = file.read()
        patched = bytearray(data)
        changes = get_changes(data)
        for offset, new in changes:
            patched[offset:offset + len(new)] = new
        result.append({
            'file': f'{folder}/user32.dll',
            'size': len(data),
            'sha256': hashlib.sha256(data).hexdigest(),
            'patchedSha256': hashlib.sha256(patched).hexdigest(),
            'changes': [{'offset': offset, 'bytes': new.hex()} for offset, new in changes]
        })
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../assets/mouseinput/user32.json')
    with open(path, 'w') as file:
        json.dump(result, file, indent=2)
        file.write('\n')


main()
