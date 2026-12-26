package com.winlator.core;

import com.winlator.BuildConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * The prebuilt files in the rootfs, Box64, the graphics drivers and the downloadable components have the
 * data directory of the original Winlator app compiled into them. This app uses its own application ID so
 * that both can be installed on the same device, therefore the path is replaced while files are extracted.
 * Both paths have the same length, which keeps the offsets inside ELF files valid.
 */
public abstract class DataDirPatcher {
    public static final String ORIGINAL_DATA_DIR = "/data/data/com.winlator/";
    public static final String DATA_DIR = "/data/data/"+BuildConfig.APPLICATION_ID+"/";
    private static final byte[] SEARCH = ORIGINAL_DATA_DIR.getBytes(StandardCharsets.US_ASCII);
    private static final byte[] REPLACEMENT = DATA_DIR.getBytes(StandardCharsets.US_ASCII);
    private static final int[] SHIFTS = new int[256];

    static {
        if (SEARCH.length != REPLACEMENT.length) throw new IllegalStateException("The application ID must have the same length as com.winlator");

        Arrays.fill(SHIFTS, SEARCH.length);
        for (int i = 0; i < SEARCH.length - 1; i++) SHIFTS[SEARCH[i]] = SEARCH.length - 1 - i;
    }

    public static String patch(String path) {
        return path.replace(ORIGINAL_DATA_DIR, DATA_DIR);
    }

    public static boolean copy(InputStream inStream, OutputStream outStream) {
        try {
            byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
            int length = 0;
            int amountRead;
            while ((amountRead = inStream.read(buffer, length, buffer.length - length)) != -1) {
                length += amountRead;
                patch(buffer, length);

                // The path can be split between two reads, so the tail is only written after the next one.
                int tail = Math.min(length, SEARCH.length - 1);
                outStream.write(buffer, 0, length - tail);
                System.arraycopy(buffer, length - tail, buffer, 0, tail);
                length = tail;
            }
            outStream.write(buffer, 0, length);
            outStream.flush();
            return true;
        }
        catch (IOException e) {
            return false;
        }
    }

    private static void patch(byte[] buffer, int length) {
        int last = SEARCH.length - 1;
        int position = 0;
        while (position + last < length) {
            if (matches(buffer, position)) {
                System.arraycopy(REPLACEMENT, 0, buffer, position, REPLACEMENT.length);
                position += REPLACEMENT.length;
            }
            else position += SHIFTS[buffer[position + last] & 0xff];
        }
    }

    private static boolean matches(byte[] buffer, int position) {
        for (int i = SEARCH.length - 1; i >= 0; i--) if (buffer[position + i] != SEARCH[i]) return false;
        return true;
    }
}
