package com.winlator.win32;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class MiniDumpTest {
    private static final long GAME = 0x140000000L, ENGINE = 0x180000000L, STACK = 0x1000f000L;

    private static void putString(ByteBuffer data, int offset, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_16LE);
        data.putInt(offset, bytes.length);
        for (int i = 0; i < bytes.length; i++) data.put(offset + 4 + i, bytes[i]);
    }

    /** An error of the thread 44 in a program with two modules, whose stack has been saved. */
    private static ByteBuffer createDump(int code, long address, long... parameters) {
        ByteBuffer data = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0, 0x504d444d).putInt(8, 4).putInt(12, 32);
        int[][] streams = {{4, 300}, {5, 600}, {6, 700}, {24, 900}};
        for (int i = 0; i < streams.length; i++) data.putInt(32 + 12 * i, streams[i][0]).putInt(32 + 12 * i + 8, streams[i][1]);

        data.putInt(300, 2).putLong(304, GAME).putInt(312, 0x10000).putInt(324, 100).putLong(412, ENGINE).putInt(420, 0x20000).putInt(432, 150);
        putString(data, 100, "C:\\g\\Game.exe");
        putString(data, 150, "C:\\g\\UnityPlayer.dll");

        data.putInt(600, 1).putLong(604, STACK).putInt(612, 64).putInt(616, 3000);
        data.putLong(3008, ENGINE + 0x99).putLong(3024, 5).putLong(3032, GAME + 0x11);

        data.putInt(700, 44).putInt(708, code).putLong(724, address).putInt(732, parameters.length);
        for (int i = 0; i < parameters.length; i++) data.putLong(740 + 8 * i, parameters[i]);
        data.putInt(860, 1232).putInt(864, 1500);
        data.putLong(1500 + 0x78 + 8 * 4, STACK).putLong(1500 + 0x78 + 8 * 13, ENGINE).putLong(1500 + 0x78 + 8 * 16, address);

        data.putInt(900, 2).putInt(904, 43).putLong(908, 950).putInt(916, 44).putLong(920, 1000);
        putString(data, 950, "Other");
        putString(data, 1000, "Unity Main Thread");
        return data;
    }

    @Test public void errorInModule() {
        assertEquals(Arrays.asList(
            "Error c0000005 reading 18 at UnityPlayer.dll+1234, thread Unity Main Thread",
            "rax 0 rcx 0 rdx 0 rbx 0 rsp 1000f000 rbp 0",
            "rsi 0 rdi 0 r8 0 r9 0 r10 0 r11 0",
            "r12 0 r13 UnityPlayer.dll+0 r14 0 r15 0 rip UnityPlayer.dll+1234"),
            MiniDump.describe(createDump(0xc0000005, ENGINE + 0x1234, 0, 0x18).array()));
    }

    @Test public void errorOutsideOfModules() {
        List<String> lines = MiniDump.describe(createDump(0xc0000005, 0x55000, 8, 0x55000).array());
        assertEquals("Error c0000005 executing 55000 at 55000, thread Unity Main Thread", lines.get(0));
        assertEquals("Stack UnityPlayer.dll+99 Game.exe+11", lines.get(4));
        assertEquals("Error e06d7363 at Game.exe+10, thread Unity Main Thread", MiniDump.describe(createDump(0xe06d7363, GAME + 0x10).array()).get(0));
    }

    @Test public void damagedFile() {
        assertEquals(Collections.emptyList(), MiniDump.describe(new byte[0]));
        assertEquals(Collections.emptyList(), MiniDump.describe(new byte[4096]));
        byte[] dump = createDump(0xc0000005, 0x55000, 1, 0x18).array();
        for (int size = 0; size < dump.length; size += 5) MiniDump.describe(Arrays.copyOf(dump, size));
        for (int i = 0; i < dump.length; i++) {
            byte[] damaged = dump.clone();
            damaged[i] = (byte)0xff;
            MiniDump.describe(damaged);
        }
    }
}
