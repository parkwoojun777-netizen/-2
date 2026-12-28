package com.winlator.core;

import android.os.Process;

import com.winlator.BuildConfig;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * The prebuilt files in the rootfs, Box64, the graphics drivers and the downloadable components have the
 * data directory of the original Winlator app compiled into them. This app uses its own application ID so
 * that both can be installed on the same device, therefore the path is replaced while files are extracted.
 * Both paths have the same length, which keeps the offsets inside ELF files valid.
 *
 * Android gives every user of a device an own data directory, and /data/data is the one of the main user. Profiles
 * like the Secure Folder of Samsung are other users: their programs cannot open anything there, so that not even
 * Box64 would start. The path of their directory is longer, but what follows it is always the rootfs, which gets a
 * short name through a link.
 */
public class DataDirPatcher {
    /** Every user of the device has as many user IDs for apps. */
    private static final int UIDS_PER_USER = 100000;
    private static final String ORIGINAL_DATA_DIR = "/data/data/com.winlator/";
    private static final String MAIN_USER_DATA_DIR = "/data/data/"+BuildConfig.APPLICATION_ID+"/";
    private static final Pattern ANY_DATA_DIR = Pattern.compile("/data/(data|user/[0-9]+)/"+Pattern.quote(BuildConfig.APPLICATION_ID)+"/");
    private static final String ROOTFS_PATH = "files/rootfs";
    private static final String ROOTFS_LINK = "rootfs";
    private final int userId;
    private final String dataDir;
    private final String original;
    private final String replacement;
    private final byte[] search;
    private final byte[] replace;
    private final int[] shifts = new int[256];

    private static class InstanceHolder {
        private static final DataDirPatcher instance = new DataDirPatcher(Process.myUid() / UIDS_PER_USER);
    }

    DataDirPatcher(int userId) {
        this.userId = userId;
        if (userId == 0) {
            dataDir = MAIN_USER_DATA_DIR;
            original = ORIGINAL_DATA_DIR;
            replacement = MAIN_USER_DATA_DIR;
        }
        else {
            dataDir = "/data/user/"+userId+"/"+BuildConfig.APPLICATION_ID+"/";
            original = ORIGINAL_DATA_DIR+ROOTFS_PATH;
            // Several slashes mean the same as one.
            StringBuilder path = new StringBuilder(dataDir);
            while (path.length() + ROOTFS_LINK.length() < original.length()) path.append('/');
            replacement = path.append(ROOTFS_LINK).toString();
        }

        search = original.getBytes(StandardCharsets.US_ASCII);
        replace = replacement.getBytes(StandardCharsets.US_ASCII);
        if (search.length != replace.length) throw new IllegalStateException("The application ID must have the same length as com.winlator");

        Arrays.fill(shifts, search.length);
        for (int i = 0; i < search.length - 1; i++) shifts[search[i]] = search.length - 1 - i;
    }

    /** For the user that the app is running for. */
    public static DataDirPatcher getInstance() {
        return InstanceHolder.instance;
    }

    /** False if the app is installed in a profile, for example in the Secure Folder of Samsung. */
    public boolean isMainUser() {
        return userId == 0;
    }

    /** With a slash at the end. */
    public String getDataDir() {
        return dataDir;
    }

    /** Identifies the files that were patched for this user. The ones of another user cannot be used. */
    public String getRootFSPath() {
        return patch(ORIGINAL_DATA_DIR+ROOTFS_PATH);
    }

    /** What {@link #getRootFSPath()} returns for the main user, and in every version that knew no other one. */
    public static String getMainUserRootFSPath() {
        return MAIN_USER_DATA_DIR+ROOTFS_PATH;
    }

    /** Makes the rootfs available at the path that the files contain. */
    public void createRootFSLink() {
        if (userId == 0) return;
        File linkFile = new File(dataDir, ROOTFS_LINK);
        if (!FileUtils.isSymlink(linkFile)) FileUtils.symlink(ROOTFS_PATH, linkFile.getPath());
    }

    /** Corrects the paths of another user, which older versions of the app have also saved for profiles. */
    public String toCurrentUser(String text) {
        return ANY_DATA_DIR.matcher(text).replaceAll(dataDir);
    }

    public String patch(String path) {
        return path.replace(original, replacement);
    }

    public boolean copy(InputStream inStream, OutputStream outStream) {
        try {
            byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
            int length = 0;
            int amountRead;
            while ((amountRead = inStream.read(buffer, length, buffer.length - length)) != -1) {
                length += amountRead;
                patch(buffer, length);

                // The path can be split between two reads, so the tail is only written after the next one.
                int tail = Math.min(length, search.length - 1);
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

    void patch(byte[] buffer, int length) {
        int last = search.length - 1;
        int position = 0;
        while (position + last < length) {
            if (matches(buffer, position)) {
                System.arraycopy(replace, 0, buffer, position, replace.length);
                position += replace.length;
            }
            else position += shifts[buffer[position + last] & 0xff];
        }
    }

    private boolean matches(byte[] buffer, int position) {
        for (int i = search.length - 1; i >= 0; i--) if (buffer[position + i] != search[i]) return false;
        return true;
    }
}
