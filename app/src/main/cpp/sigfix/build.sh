#!/bin/sh
# Builds the library for the glibc environment in which Box64 runs. Needs the package gcc-aarch64-linux-gnu.
cd "$(dirname "$0")" || exit 1
exec aarch64-linux-gnu-gcc -O2 -Wall -Wextra -fPIC -shared -s -fno-stack-protector -Wl,-soname,libsigfix.so \
    -Wl,-z,max-page-size=16384 -Wl,--version-script=sigfix.map -o ../../assets/box64/libsigfix.so sigfix.c
