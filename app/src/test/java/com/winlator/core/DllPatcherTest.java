package com.winlator.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

public class DllPatcherTest {
    private static final byte[] ORIGINAL = "one two three four".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PATCHED = "ONE two three FOUR".getBytes(StandardCharsets.US_ASCII);
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private File file;
    private JSONObject entry;

    @Before
    public void setUp() throws Exception {
        file = folder.newFile("test.dll");
        entry = new JSONObject();
        entry.put("size", ORIGINAL.length);
        entry.put("sha256", getHash(ORIGINAL));
        entry.put("patchedSha256", getHash(PATCHED));
        JSONArray changes = new JSONArray();
        changes.put(new JSONObject().put("offset", 0).put("bytes", "4f4e45"));
        changes.put(new JSONObject().put("offset", 14).put("bytes", "464f5552"));
        entry.put("changes", changes);
    }

    private static String getHash(byte[] data) throws Exception {
        StringBuilder hash = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(data)) hash.append(String.format("%02x", value));
        return hash.toString();
    }

    private void write(byte[] data) throws IOException {
        Files.write(file.toPath(), data);
    }

    private void assertContent(byte[] expected) throws IOException {
        assertArrayEquals(expected, Files.readAllBytes(file.toPath()));
        assertEquals(1, folder.getRoot().list().length);
    }

    @Test
    public void changesTheBytes() throws Exception {
        write(ORIGINAL);
        assertTrue(DllPatcher.apply(entry, file));
        assertContent(PATCHED);
    }

    @Test
    public void leavesAChangedFileAlone() throws Exception {
        write(PATCHED);
        assertTrue(file.setLastModified(1000000));
        assertTrue(DllPatcher.apply(entry, file));
        assertContent(PATCHED);
        assertEquals(1000000, file.lastModified());
    }

    @Test
    public void doesNotTouchOtherVersions() throws Exception {
        byte[] sameSize = "one two three five".getBytes(StandardCharsets.US_ASCII);
        write(sameSize);
        assertFalse(DllPatcher.apply(entry, file));
        assertContent(sameSize);

        byte[] otherSize = "one".getBytes(StandardCharsets.US_ASCII);
        write(otherSize);
        assertFalse(DllPatcher.apply(entry, file));
        assertContent(otherSize);
    }

    @Test
    public void doesNotWriteAnUnexpectedResult() throws Exception {
        write(ORIGINAL);
        entry.put("patchedSha256", getHash(ORIGINAL).replace('0', '1'));
        assertFalse(DllPatcher.apply(entry, file));
        assertContent(ORIGINAL);
    }

    @Test
    public void ignoresAMissingFile() throws Exception {
        assertFalse(DllPatcher.apply(entry, new File(folder.getRoot(), "missing.dll")));
    }
}
