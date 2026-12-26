package com.winlator.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

public class DataDirPatcherTest {
    private static final String ORIGINAL = DataDirPatcher.ORIGINAL_DATA_DIR;
    private static final String PATCHED = DataDirPatcher.DATA_DIR;

    private static byte[] copy(byte[] data, final int maxRead) {
        InputStream inStream = new ByteArrayInputStream(data) {
            @Override
            public synchronized int read(byte[] buffer, int offset, int length) {
                return super.read(buffer, offset, Math.min(length, maxRead));
            }
        };
        ByteArrayOutputStream outStream = new ByteArrayOutputStream();
        assertTrue(DataDirPatcher.copy(inStream, outStream));
        return outStream.toByteArray();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    @Test
    public void usesAnotherDataDirOfTheSameLength() {
        assertNotEquals(ORIGINAL, PATCHED);
        assertEquals(ORIGINAL.length(), PATCHED.length());
    }

    @Test
    public void patchesPathsAndLinkTargets() {
        assertEquals(PATCHED+"files/rootfs", DataDirPatcher.patch("/data/data/com.winlator/files/rootfs"));
        assertEquals("../drive_c", DataDirPatcher.patch("../drive_c"));
        assertEquals("/data/data/com.winlator.other/files", DataDirPatcher.patch("/data/data/com.winlator.other/files"));
    }

    @Test
    public void patchesEveryOccurrenceInText() {
        String text = "rpath="+ORIGINAL+"files/rootfs/usr/lib:"+ORIGINAL+"files\0"+ORIGINAL;
        assertEquals(text.replace(ORIGINAL, PATCHED), new String(copy(bytes(text), 4096), StandardCharsets.ISO_8859_1));
    }

    @Test
    public void leavesSimilarTextUnchanged() {
        String text = "com.winlator /data/data/com.winlator.cmod/files /data/data/com.winlato /data/data//data/data/com.termux/ com/winlator/core";
        assertArrayEquals(bytes(text), copy(bytes(text), 4096));
    }

    @Test
    public void copiesShortAndEmptyFiles() {
        assertArrayEquals(new byte[0], copy(new byte[0], 4096));
        assertArrayEquals(bytes("a"), copy(bytes("a"), 4096));
        assertArrayEquals(bytes(PATCHED), copy(bytes(ORIGINAL), 4096));
    }

    @Test
    public void patchesPathsSplitBetweenReads() {
        String text = "0123456789"+ORIGINAL+"files"+ORIGINAL+"end";
        byte[] expected = bytes(text.replace(ORIGINAL, PATCHED));
        for (int maxRead = 1; maxRead <= text.length(); maxRead++) assertArrayEquals(expected, copy(bytes(text), maxRead));
    }

    @Test
    public void patchesPathsAroundBufferBoundaries() {
        for (int offset = StreamUtils.BUFFER_SIZE - ORIGINAL.length() * 2; offset <= StreamUtils.BUFFER_SIZE + 2; offset++) {
            byte[] data = new byte[StreamUtils.BUFFER_SIZE * 3 + 17];
            new Random(offset).nextBytes(data);
            byte[] expected = data.clone();
            System.arraycopy(bytes(ORIGINAL), 0, data, offset, ORIGINAL.length());
            System.arraycopy(bytes(PATCHED), 0, expected, offset, PATCHED.length());
            assertArrayEquals("offset "+offset, expected, copy(data, Integer.MAX_VALUE));
        }
    }

    @Test
    public void reportsReadErrors() {
        InputStream inStream = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException();
            }
        };
        assertFalse(DataDirPatcher.copy(inStream, new ByteArrayOutputStream()));
    }
}
