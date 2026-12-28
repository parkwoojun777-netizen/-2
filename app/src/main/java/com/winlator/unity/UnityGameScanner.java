package com.winlator.unity;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds Windows Unity players. A build always has "Name.exe" next to a "Name_Data" folder that
 * contains the serialized engine settings, so no executable has to be run to recognize it.
 */
public abstract class UnityGameScanner {
    static final String EXE_SUFFIX = ".exe";
    private static final String DATA_SUFFIX = "_data";
    private static final int MAX_DEPTH = 7;
    private static final int VERSION_HEADER_SIZE = 128;
    private static final Pattern VERSION_PATTERN = Pattern.compile("\\d+\\.\\d+\\.\\d+[abcfpx]\\d+");
    /** Each of these starts with the editor version, depending on the Unity release and build options. */
    private static final String SETTINGS_FILE = "globalgamemanagers";
    private static final String[] VERSION_FILES = {SETTINGS_FILE, "data.unity3d", "mainData"};
    /** Photos, music and videos can be thousands of files, and asking the storage if each one is a folder takes long. */
    private static final Pattern MEDIA_FILE_PATTERN = Pattern.compile(
        ".*\\.(jpe?g|png|gif|webp|heic|dng|mp4|mkv|avi|mov|webm|3gp|mp3|m4a|ogg|flac|wav|opus|lrc|pdf|txt|thumb)", Pattern.CASE_INSENSITIVE);
    private static final int IMAGE_FILE_MACHINE_I386 = 0x014c;
    private static final int IMAGE_FILE_MACHINE_AMD64 = 0x8664;

    public static ArrayList<UnityGame> scan(Collection<File> volumeRoots) {
        ArrayList<UnityGame> games = new ArrayList<>();
        for (File root : volumeRoots) scanDirectory(root, root, 0, games);
        games.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return games;
    }

    private static void scanDirectory(File dir, File volumeRoot, int depth, List<UnityGame> games) {
        File[] files = dir.listFiles();
        if (files == null) return;

        boolean found = false;
        for (File file : files) {
            if (!file.getName().toLowerCase(Locale.ENGLISH).endsWith(EXE_SUFFIX) || !file.isFile()) continue;
            UnityGame game = inspect(file, files, volumeRoot);
            if (game != null) {
                games.add(game);
                found = true;
            }
        }

        // The files of a game are not worth walking through: they can be thousands.
        if (found || depth >= MAX_DEPTH) return;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith(".") || (depth == 0 && name.equals("Android")) || MEDIA_FILE_PATTERN.matcher(name).matches()) continue;
            if (file.isDirectory()) scanDirectory(file, volumeRoot, depth + 1, games);
        }
    }

    /** Returns the game that the executable starts, or null if it is not a Unity game. */
    public static UnityGame inspect(File executable) {
        File dir = executable.getParentFile();
        File[] siblings = dir != null ? dir.listFiles() : null;
        return siblings != null && executable.isFile() ? inspect(executable, siblings, dir) : null;
    }

    /** Returns the file with the settings of the engine, or null if it is in a compressed archive. */
    static File findSettingsFile(File executable) {
        File[] dataFiles = listDataFiles(executable);
        return dataFiles != null ? findChild(dataFiles, SETTINGS_FILE) : null;
    }

    /** Returns the names of the native libraries that a game brings along. */
    public static List<String> findPlugins(File executable) {
        ArrayList<String> names = new ArrayList<>();
        File[] dataFiles = listDataFiles(executable);
        File pluginsDir = dataFiles != null ? findChild(dataFiles, "Plugins") : null;
        File[] plugins = pluginsDir != null ? pluginsDir.listFiles() : null;
        if (plugins == null) return names;

        for (File file : plugins) {
            File[] files = file.listFiles();
            for (File plugin : files != null ? files : new File[]{file}) {
                if (plugin.getName().toLowerCase(Locale.ENGLISH).endsWith(".dll")) names.add(plugin.getName());
            }
        }
        return names;
    }

    private static File[] listDataFiles(File executable) {
        File[] siblings = executable.getParentFile() != null ? executable.getParentFile().listFiles() : null;
        File dataDir = siblings != null ? findDataDir(executable, siblings) : null;
        return dataDir != null ? dataDir.listFiles() : null;
    }

    private static File findDataDir(File executable, File[] siblings) {
        String name = executable.getName().toLowerCase(Locale.ENGLISH);
        if (!name.endsWith(EXE_SUFFIX)) return null;
        File dataDir = findChild(siblings, name.substring(0, name.length() - EXE_SUFFIX.length())+DATA_SUFFIX);
        return dataDir != null && dataDir.isDirectory() ? dataDir : null;
    }

    private static UnityGame inspect(File executable, File[] siblings, File volumeRoot) {
        File dataDir = findDataDir(executable, siblings);
        if (dataDir == null) return null;

        File[] dataFiles = dataDir.listFiles();
        if (dataFiles == null) return null;

        File versionFile = null;
        for (int i = 0; i < VERSION_FILES.length && versionFile == null; i++) versionFile = findChild(dataFiles, VERSION_FILES[i]);
        if (versionFile == null) return null;

        boolean il2cpp = findChild(siblings, "GameAssembly.dll") != null || findChild(dataFiles, "il2cpp_data") != null;
        boolean antiCheat = findChild(siblings, "EasyAntiCheat") != null ||
                            findChild(siblings, "BattlEye") != null ||
                            findChild(siblings, "start_protected_game.exe") != null;

        return new UnityGame(executable, volumeRoot, readVersion(versionFile), readArchitecture(executable),
                             il2cpp ? UnityGame.ScriptingBackend.IL2CPP : UnityGame.ScriptingBackend.MONO,
                             antiCheat, usesSteam(siblings, dataFiles));
    }

    private static boolean usesSteam(File[] siblings, File[] dataFiles) {
        if (hasSteamLibrary(siblings)) return true;
        File pluginsDir = findChild(dataFiles, "Plugins");
        File[] plugins = pluginsDir != null ? pluginsDir.listFiles() : null;
        if (plugins == null) return false;
        if (hasSteamLibrary(plugins)) return true;

        for (File file : plugins) {
            File[] files = file.listFiles();
            if (files != null && hasSteamLibrary(files)) return true;
        }
        return false;
    }

    private static boolean hasSteamLibrary(File[] files) {
        return findChild(files, "steam_api.dll") != null || findChild(files, "steam_api64.dll") != null;
    }

    private static File findChild(File[] files, String name) {
        for (File file : files) if (file.getName().equalsIgnoreCase(name)) return file;
        return null;
    }

    static String readVersion(File file) {
        byte[] header = new byte[VERSION_HEADER_SIZE];
        int length = 0;
        try (InputStream inputStream = new FileInputStream(file)) {
            int count;
            while (length < header.length && (count = inputStream.read(header, length, header.length - length)) != -1) length += count;
        }
        catch (IOException e) {
            return null;
        }
        Matcher matcher = VERSION_PATTERN.matcher(new String(header, 0, length, StandardCharsets.ISO_8859_1));
        return matcher.find() ? matcher.group() : null;
    }

    static UnityGame.Architecture readArchitecture(File executable) {
        try (RandomAccessFile file = new RandomAccessFile(executable, "r")) {
            if (file.readUnsignedShort() != 0x4d5a) return UnityGame.Architecture.UNSUPPORTED;
            file.seek(0x3c);
            file.seek(Integer.reverseBytes(file.readInt()) & 0xffffffffL);
            if (file.readInt() != 0x50450000) return UnityGame.Architecture.UNSUPPORTED;

            switch (Short.reverseBytes(file.readShort()) & 0xffff) {
                case IMAGE_FILE_MACHINE_I386: return UnityGame.Architecture.X86;
                case IMAGE_FILE_MACHINE_AMD64: return UnityGame.Architecture.X86_64;
                default: return UnityGame.Architecture.UNSUPPORTED;
            }
        }
        catch (IOException e) {
            return UnityGame.Architecture.UNSUPPORTED;
        }
    }
}
