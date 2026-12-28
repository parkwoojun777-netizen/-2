package com.winlator.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

public class DataDirPatcherTest {
    private static final String ORIGINAL = "/data/data/com.winlator/files/rootfs";
    /** The main user, a work profile, Dual Messenger, the Secure Folder, the copies of other manufacturers, and the last one that is possible. */
    private static final int[] USER_IDS = {0, 10, 95, 150, 999, 21473};

    private static byte[] copy(DataDirPatcher patcher, byte[] data, final int maxRead) {
        InputStream inStream = new ByteArrayInputStream(data) {
            @Override
            public synchronized int read(byte[] buffer, int offset, int length) {
                return super.read(buffer, offset, Math.min(length, maxRead));
            }
        };
        ByteArrayOutputStream outStream = new ByteArrayOutputStream();
        assertTrue(patcher.copy(inStream, outStream));
        return outStream.toByteArray();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    @Test
    public void usesAnotherPathOfTheSameLength() {
        for (int userId : USER_IDS) {
            String path = new DataDirPatcher(userId).getRootFSPath();
            assertNotEquals(ORIGINAL, path);
            assertEquals(ORIGINAL.length(), path.length());
        }
    }

    @Test
    public void usesTheDataDirOfTheUser() {
        DataDirPatcher mainUser = new DataDirPatcher(0);
        assertTrue(mainUser.isMainUser());
        assertEquals("/data/data/com.unirunkr/", mainUser.getDataDir());
        assertEquals("/data/data/com.unirunkr/files/rootfs", mainUser.getRootFSPath());
        assertEquals(DataDirPatcher.getMainUserRootFSPath(), mainUser.getRootFSPath());

        DataDirPatcher secureFolder = new DataDirPatcher(150);
        assertFalse(secureFolder.isMainUser());
        assertEquals("/data/user/150/com.unirunkr/", secureFolder.getDataDir());
        assertEquals("/data/user/150/com.unirunkr///rootfs", secureFolder.getRootFSPath());

        for (int userId : USER_IDS) {
            if (userId == 0) continue;
            DataDirPatcher patcher = new DataDirPatcher(userId);
            assertEquals(new File(patcher.getDataDir(), "rootfs"), new File(patcher.getRootFSPath()));
        }
    }

    @Test
    public void patchesPathsAndLinkTargets() {
        for (int userId : USER_IDS) {
            DataDirPatcher patcher = new DataDirPatcher(userId);
            assertEquals(patcher.getRootFSPath()+"/usr/lib", patcher.patch(ORIGINAL+"/usr/lib"));
            assertEquals("../drive_c", patcher.patch("../drive_c"));
            assertEquals("/data/data/com.winlator.other/files", patcher.patch("/data/data/com.winlator.other/files"));
        }
    }

    @Test
    public void correctsSavedPathsOfOtherUsers() {
        String drives = "D:/storage/emulated/150/DownloadE:/data/data/com.unirunkr/storage";
        assertEquals(drives, new DataDirPatcher(0).toCurrentUser(drives));
        assertEquals("D:/storage/emulated/150/DownloadE:/data/user/150/com.unirunkr/storage", new DataDirPatcher(150).toCurrentUser(drives));
        assertEquals("E:/data/data/com.unirunkr/storage", new DataDirPatcher(0).toCurrentUser("E:/data/user/150/com.unirunkr/storage"));
        assertEquals("E:/data/user/10/com.unirunkr/storage", new DataDirPatcher(10).toCurrentUser("E:/data/user/10/com.unirunkr/storage"));
        assertEquals("E:/data/data/com.other/storage", new DataDirPatcher(150).toCurrentUser("E:/data/data/com.other/storage"));
    }

    @Test
    public void patchesEveryOccurrenceInText() {
        for (int userId : USER_IDS) {
            DataDirPatcher patcher = new DataDirPatcher(userId);
            String text = "rpath="+ORIGINAL+"/usr/lib:"+ORIGINAL+"\0"+ORIGINAL;
            assertEquals(text.replace(ORIGINAL, patcher.getRootFSPath()), new String(copy(patcher, bytes(text), 4096), StandardCharsets.ISO_8859_1));
        }
    }

    @Test
    public void leavesSimilarTextUnchanged() {
        String text = "com.winlator /data/data/com.winlator.cmod/files /data/data/com.winlato /data/data//data/data/com.termux/ com/winlator/core";
        for (int userId : USER_IDS) assertArrayEquals(bytes(text), copy(new DataDirPatcher(userId), bytes(text), 4096));
    }

    @Test
    public void copiesShortAndEmptyFiles() {
        for (int userId : USER_IDS) {
            DataDirPatcher patcher = new DataDirPatcher(userId);
            assertArrayEquals(new byte[0], copy(patcher, new byte[0], 4096));
            assertArrayEquals(bytes("a"), copy(patcher, bytes("a"), 4096));
            assertArrayEquals(bytes(patcher.getRootFSPath()), copy(patcher, bytes(ORIGINAL), 4096));
        }
    }

    @Test
    public void patchesPathsSplitBetweenReads() {
        String text = "0123456789"+ORIGINAL+"/lib"+ORIGINAL+"/end";
        for (int userId : USER_IDS) {
            DataDirPatcher patcher = new DataDirPatcher(userId);
            byte[] expected = bytes(text.replace(ORIGINAL, patcher.getRootFSPath()));
            for (int maxRead = 1; maxRead <= text.length(); maxRead++) assertArrayEquals(expected, copy(patcher, bytes(text), maxRead));
        }
    }

    @Test
    public void patchesPathsAroundBufferBoundaries() {
        DataDirPatcher patcher = new DataDirPatcher(150);
        for (int offset = StreamUtils.BUFFER_SIZE - ORIGINAL.length() * 2; offset <= StreamUtils.BUFFER_SIZE + 2; offset++) {
            byte[] data = new byte[StreamUtils.BUFFER_SIZE * 3 + 17];
            new Random(offset).nextBytes(data);
            byte[] expected = data.clone();
            System.arraycopy(bytes(ORIGINAL), 0, data, offset, ORIGINAL.length());
            System.arraycopy(bytes(patcher.getRootFSPath()), 0, expected, offset, ORIGINAL.length());
            assertArrayEquals("offset "+offset, expected, copy(patcher, data, Integer.MAX_VALUE));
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
        assertFalse(new DataDirPatcher(0).copy(inStream, new ByteArrayOutputStream()));
    }
}
