#!/bin/sh
# Builds the library for 64-bit and 32-bit Windows programs. Needs the packages gcc-mingw-w64-x86-64 and gcc-mingw-w64-i686.
cd "$(dirname "$0")" || exit 1

build() {
    mkdir -p "../../assets/uisettings/$2" && "$1-w64-mingw32-gcc" -O2 -Wall -Wextra -Wno-unused-parameter -DWINVER=0x0A00 -D_WIN32_WINNT=0x0A00 \
        -shared -s -nostdlib -Wl,--entry="$3" -Wl,--no-insert-timestamp -Wl,--enable-stdcall-fixup \
        -o "../../assets/uisettings/$2/unirun.ui.dll" uisettings.c uisettings.def -lkernel32 -luser32 -ladvapi32 -lole32 -lruntimeobject
}
build x86_64 system32 DllMainCRTStartup && build i686 syswow64 _DllMainCRTStartup@12
