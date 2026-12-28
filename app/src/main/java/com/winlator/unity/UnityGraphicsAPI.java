package com.winlator.unity;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds out with which graphics interfaces a game can be started. */
public abstract class UnityGraphicsAPI {
    static final int DIRECT3D11 = 2;
    static final int OPENGL_CORE = 17;
    static final int DIRECT3D12 = 18;
    static final int VULKAN = 21;
    private static final int BUILD_SETTINGS_CLASS = 141;
    private static final int SCRIPT_CLASS = 114;
    /** The formats of Unity 5.5 and newer. */
    private static final int MIN_FORMAT = 17;
    private static final int LARGE_FILE_FORMAT = 22;
    private static final int MAX_METADATA_SIZE = 1 << 20;
    private static final int MAX_OBJECT_SIZE = 1 << 20;
    private static final int MAX_APIS = 4;
    /** New projects use DirectX 12 since this version, with DirectX 11 as the second choice. */
    private static final int FIRST_VERSION_WITH_DIRECT3D12 = 6000 * 100 + 1;
    private static final Pattern VERSION_PATTERN = Pattern.compile("(\\d{1,4})\\.(\\d{1,3})\\..*");
    /** The arguments of a game with which the user can choose the interface. */
    private static final Pattern ARG_PATTERN = Pattern.compile("(?i)(^|.*\\s)-force-(d3d|opengl|gl|vulkan).*");

    /** Tells if the arguments of a game already say which interface it uses. */
    static boolean isChosen(String execArgs) {
        return ARG_PATTERN.matcher(execArgs).matches();
    }

    /**
     * Tells if the game would try DirectX 12 before DirectX 11. The translation of DirectX 12 does not have everything
     * that new versions of Unity ask for, and every attempt that fails costs time and can end the game.
     */
    public static boolean prefersDirect3D12(File executable, String unityVersion) {
        int[] apis = readList(UnityGameScanner.findSettingsFile(executable));
        if (apis == null) return isNewVersion(unityVersion);
        for (int i = 0; i < apis.length; i++) {
            if (apis[i] == DIRECT3D11) return false;
            if (apis[i] == DIRECT3D12) return contains(apis, DIRECT3D11);
        }
        return false;
    }

    private static boolean isNewVersion(String unityVersion) {
        Matcher matcher = VERSION_PATTERN.matcher(unityVersion != null ? unityVersion : "");
        return matcher.matches() && Integer.parseInt(matcher.group(1)) * 100 + Integer.parseInt(matcher.group(2)) >= FIRST_VERSION_WITH_DIRECT3D12;
    }

    /** Returns the interfaces for a report, in the order in which the game tries them. */
    public static String describe(File executable) {
        int[] apis = readList(UnityGameScanner.findSettingsFile(executable));
        if (apis == null) return "?";
        StringBuilder result = new StringBuilder();
        for (int api : apis) result.append(result.length() > 0 ? "/" : "").append(getName(api));
        return result.toString();
    }

    /** Returns the interfaces in the order in which the game tries them, or null if they are not known. */
    static int[] readList(File settingsFile) {
        if (settingsFile == null) return null;
        try (RandomAccessFile file = new RandomAccessFile(settingsFile, "r")) {
            byte[] settings = readObject(file, BUILD_SETTINGS_CLASS);
            return settings != null ? parseList(settings) : null;
        }
        catch (IOException | RuntimeException e) {
            // The settings can also be in a compressed archive, which has another format.
            return null;
        }
    }

    /** The list is the last part of the build settings: the number of the interfaces and then the interfaces. */
    static int[] parseList(byte[] settings) {
        ByteBuffer data = ByteBuffer.wrap(settings).order(ByteOrder.LITTLE_ENDIAN);
        for (int count = 1; count <= MAX_APIS && 4 * (count + 1) <= settings.length; count++) {
            int offset = settings.length - 4 * count;
            int[] apis = new int[count];
            boolean valid = data.getInt(offset - 4) == count;
            for (int i = 0; i < count && valid; i++) {
                apis[i] = data.getInt(offset + 4 * i);
                valid = !getName(apis[i]).equals("?");
            }
            if (valid) return apis;
        }
        return null;
    }

    private static String getName(int api) {
        switch (api) {
            case DIRECT3D11: return "D3D11";
            case OPENGL_CORE: return "OpenGL";
            case DIRECT3D12: return "D3D12";
            case VULKAN: return "Vulkan";
            default: return "?";
        }
    }

    private static boolean contains(int[] values, int value) {
        for (int i : values) if (i == value) return true;
        return false;
    }

    /** Returns the data of the first object of a class in a file of the engine. */
    private static byte[] readObject(RandomAccessFile file, int classId) throws IOException {
        long metadataSize = file.readInt() & 0xffffffffL;
        file.readInt();
        int format = file.readInt();
        long dataOffset = file.readInt() & 0xffffffffL;
        boolean bigEndian = file.readInt() >>> 24 != 0;
        if (format >= LARGE_FILE_FORMAT) {
            metadataSize = file.readInt() & 0xffffffffL;
            file.readLong();
            dataOffset = file.readLong();
            file.readLong();
        }
        if (format < MIN_FORMAT || metadataSize > MAX_METADATA_SIZE) return null;

        // The positions in this part are aligned relative to the start of the file.
        byte[] content = new byte[(int)(file.getFilePointer() + metadataSize)];
        ByteBuffer metadata = ByteBuffer.wrap(content).order(bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        metadata.position((int)file.getFilePointer());
        file.seek(0);
        readAvailable(file, content);

        while (metadata.get() != 0);
        metadata.getInt();
        boolean hasTypeTrees = metadata.get() != 0;
        if (hasTypeTrees) return null;

        int[] classIds = new int[checkCount(metadata.getInt(), metadata)];
        for (int i = 0; i < classIds.length; i++) {
            classIds[i] = metadata.getInt();
            metadata.position(metadata.position() + 3 + (classIds[i] == SCRIPT_CLASS ? 32 : 16));
        }

        for (int i = checkCount(metadata.getInt(), metadata); i > 0; i--) {
            metadata.position((metadata.position() + 3) & ~3);
            metadata.getLong();
            long offset = format >= LARGE_FILE_FORMAT ? metadata.getLong() : metadata.getInt() & 0xffffffffL;
            int size = metadata.getInt();
            int type = metadata.getInt();
            if (classIds[type] != classId) continue;
            if (size < 0 || size > MAX_OBJECT_SIZE) return null;
            byte[] object = new byte[size];
            file.seek(dataOffset + offset);
            file.readFully(object);
            return object;
        }
        return null;
    }

    private static int checkCount(int count, ByteBuffer data) throws IOException {
        if (count < 0 || count > data.remaining()) throw new EOFException();
        return count;
    }

    private static void readAvailable(RandomAccessFile file, byte[] content) throws IOException {
        int length = 0, count;
        while (length < content.length && (count = file.read(content, length, content.length - length)) != -1) length += count;
    }
}
