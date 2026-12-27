package com.winlator.unity;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Keeps the games of the last scan and their icons, so that they are shown as soon as the app is opened. */
public class UnityGameStore {
    private static final int FORMAT_VERSION = 1;
    private static final Object lock = new Object();
    private final File file;

    public UnityGameStore(File file) {
        this.file = file;
    }

    /** Returns the games that still exist with their icons, which are empty arrays for games without icon. */
    public Map<UnityGame, byte[]> load() {
        synchronized (lock) {
            return read();
        }
    }

    public void save(Map<UnityGame, byte[]> games) {
        synchronized (lock) {
            write(games);
        }
    }

    private Map<UnityGame, byte[]> read() {
        Map<UnityGame, byte[]> games = new LinkedHashMap<>();
        try (DataInputStream inStream = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (inStream.readInt() != FORMAT_VERSION) return games;
            for (int i = inStream.readInt(); i > 0; i--) {
                UnityGame game = readGame(inStream);
                int iconSize = inStream.readInt();
                if (iconSize < 0 || iconSize > file.length()) throw new IOException("Invalid size");
                byte[] icon = new byte[iconSize];
                inStream.readFully(icon);
                if (game.executable.isFile()) games.put(game, icon);
            }
        }
        catch (IOException | RuntimeException e) {
            // Nothing has been saved yet, or the file is damaged. The next scan replaces it.
        }
        return games;
    }

    private void write(Map<UnityGame, byte[]> games) {
        File tempFile = new File(file.getPath()+".tmp");
        try (DataOutputStream outStream = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tempFile)))) {
            outStream.writeInt(FORMAT_VERSION);
            outStream.writeInt(games.size());
            for (Map.Entry<UnityGame, byte[]> entry : games.entrySet()) {
                writeGame(outStream, entry.getKey());
                outStream.writeInt(entry.getValue().length);
                outStream.write(entry.getValue());
            }
        }
        catch (IOException e) {
            tempFile.delete();
            return;
        }
        tempFile.renameTo(file);
    }

    private static UnityGame readGame(DataInputStream inStream) throws IOException {
        File executable = new File(inStream.readUTF());
        File volumeRoot = new File(inStream.readUTF());
        String unityVersion = inStream.readUTF();
        UnityGame.Architecture architecture = UnityGame.Architecture.valueOf(inStream.readUTF());
        UnityGame.ScriptingBackend scriptingBackend = UnityGame.ScriptingBackend.valueOf(inStream.readUTF());
        boolean hasAntiCheat = inStream.readBoolean();
        boolean usesSteam = inStream.readBoolean();
        return new UnityGame(executable, volumeRoot, !unityVersion.isEmpty() ? unityVersion : null, architecture, scriptingBackend, hasAntiCheat, usesSteam);
    }

    private static void writeGame(DataOutputStream outStream, UnityGame game) throws IOException {
        outStream.writeUTF(game.executable.getPath());
        outStream.writeUTF(game.volumeRoot.getPath());
        outStream.writeUTF(game.unityVersion != null ? game.unityVersion : "");
        outStream.writeUTF(game.architecture.name());
        outStream.writeUTF(game.scriptingBackend.name());
        outStream.writeBoolean(game.hasAntiCheat);
        outStream.writeBoolean(game.usesSteam);
    }
}
