package com.winlator.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public abstract class ElfHelper {
    private static final byte ELF_CLASS_32 = 1;
    private static final byte ELF_CLASS_64 = 2;
    private static final int PT_INTERP = 3;

    private static int getEIClass(File binFile) {
        try (InputStream inStream = new FileInputStream(binFile)) {
            byte[] header = new byte[52];
            inStream.read(header);
            if (header[0] == 0x7F && header[1] == 'E' && header[2] == 'L' && header[3] == 'F') {
                return header[4];
            }
        }
        catch (IOException e) {}
        return 0;
    }

    /** Returns the path of the loader that Linux needs to start a 64-bit program, or an empty string if it needs none. */
    public static String getInterpreter(File binFile) {
        try (RandomAccessFile file = new RandomAccessFile(binFile, "r")) {
            ByteBuffer header = read(file, 0, 64);
            long position = header.getLong(32);
            int entrySize = header.getShort(54);
            int entryCount = header.getShort(56);
            for (int i = 0; i < entryCount; i++) {
                ByteBuffer entry = read(file, position + (long)i * entrySize, 56);
                if (entry.getInt(0) == PT_INTERP) {
                    ByteBuffer path = read(file, entry.getLong(8), (int)entry.getLong(32));
                    return new String(path.array(), StandardCharsets.US_ASCII).trim();
                }
            }
        }
        catch (IOException e) {}
        return "";
    }

    private static ByteBuffer read(RandomAccessFile file, long position, int size) throws IOException {
        if (size < 0 || size > 4096) throw new IOException("Invalid ELF file");
        byte[] data = new byte[size];
        file.seek(position);
        file.readFully(data);
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    public static boolean is32Bit(File binFile) {
        return getEIClass(binFile) == ELF_CLASS_32;
    }

    public static boolean is64Bit(File binFile) {
        return getEIClass(binFile) == ELF_CLASS_64;
    }
}