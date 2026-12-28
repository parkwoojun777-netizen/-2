package com.winlator.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

public class ParallelFileWriterTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static byte[] createData(int size, int seed) {
        byte[] data = new byte[size];
        (new Random(seed)).nextBytes(data);
        return data;
    }

    private static byte[] read(File file) throws IOException {
        return Files.readAllBytes(file.toPath());
    }

    @Test
    public void writesFilesOfAllSizes() throws IOException {
        int[] sizes = {0, 1, 65536, 1000003, 8 * 1024 * 1024, 8 * 1024 * 1024 + 1, 20000000};
        try (ParallelFileWriter writer = new ParallelFileWriter(new DataDirPatcher(0), (f) -> {})) {
            for (int size : sizes) assertTrue(writer.write(new File(folder.getRoot(), "file"+size), new ByteArrayInputStream(createData(size, size)), size));
        }
        for (int size : sizes) assertArrayEquals(createData(size, size), read(new File(folder.getRoot(), "file"+size)));
    }

    @Test
    public void readsOneFileAfterTheOtherFromTheStream() throws IOException {
        byte[] data = createData(300000, 1);
        ByteArrayInputStream stream = new ByteArrayInputStream(data);
        try (ParallelFileWriter writer = new ParallelFileWriter(new DataDirPatcher(0), (f) -> {})) {
            for (int i = 0; i < 300; i++) writer.write(new File(folder.getRoot(), "file"+i), stream, 1000);
        }
        for (int i = 0; i < 300; i++) assertArrayEquals(Arrays.copyOfRange(data, i * 1000, (i + 1) * 1000), read(new File(folder.getRoot(), "file"+i)));
    }

    @Test
    public void keepsTheLastContentOfAFile() throws IOException {
        File file = folder.newFile();
        try (ParallelFileWriter writer = new ParallelFileWriter(new DataDirPatcher(0), (f) -> {})) {
            for (int i = 0; i < 200; i++) writer.write(file, new ByteArrayInputStream(createData(20000 - i * 50, i)), 20000 - i * 50);
        }
        assertArrayEquals(createData(20000 - 199 * 50, 199), read(file));
    }

    @Test
    public void replacesTheDataDirectory() throws IOException {
        DataDirPatcher dataDirPatcher = new DataDirPatcher(150);
        String text = "RPATH=/data/data/com.winlator/files/rootfs/lib\0";
        String expected = "RPATH="+dataDirPatcher.getRootFSPath()+"/lib\0";
        byte[] small = text.getBytes(StandardCharsets.US_ASCII);
        byte[] large = Arrays.copyOf(small, 9 * 1024 * 1024);
        System.arraycopy(small, 0, large, 9000000, small.length);

        File smallFile = new File(folder.getRoot(), "small");
        File largeFile = new File(folder.getRoot(), "large");
        try (ParallelFileWriter writer = new ParallelFileWriter(dataDirPatcher, (f) -> {})) {
            writer.write(smallFile, new ByteArrayInputStream(small), small.length);
            writer.write(largeFile, new ByteArrayInputStream(large), large.length);
        }
        assertEquals(expected, new String(read(smallFile), StandardCharsets.US_ASCII));
        byte[] result = read(largeFile);
        assertEquals(large.length, result.length);
        assertEquals(expected, new String(result, 0, expected.length(), StandardCharsets.US_ASCII));
        assertEquals(expected, new String(result, 9000000, expected.length(), StandardCharsets.US_ASCII));
    }

    @Test
    public void reportsFilesThatCannotBeWritten() throws IOException {
        File file = new File(folder.getRoot(), "missing/file");
        boolean failed = false;
        ParallelFileWriter writer = new ParallelFileWriter(new DataDirPatcher(0), (f) -> {});
        writer.write(file, new ByteArrayInputStream(new byte[100]), 100);
        try {
            writer.close();
        }
        catch (IOException e) {
            failed = true;
        }
        assertTrue(failed);
        assertFalse(file.exists());
    }

    @Test(expected = IOException.class)
    public void reportsTruncatedArchives() throws IOException {
        try (ParallelFileWriter writer = new ParallelFileWriter(new DataDirPatcher(0), (f) -> {})) {
            writer.write(new File(folder.getRoot(), "file"), new ByteArrayInputStream(new byte[50]), 100);
        }
    }
}
