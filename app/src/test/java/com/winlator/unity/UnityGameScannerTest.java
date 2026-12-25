package com.winlator.unity;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class UnityGameScannerTest {
    private static final int I386 = 0x014c, AMD64 = 0x8664, ARM64 = 0xaa64;
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private void write(String path, byte[] data) throws IOException {
        File file = new File(folder.getRoot(), path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), data);
    }

    private static byte[] executable(int machine) {
        ByteBuffer data = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        data.put(0, (byte)'M').put(1, (byte)'Z').putInt(0x3c, 0x100);
        data.put(0x100, (byte)'P').put(0x101, (byte)'E').putShort(0x104, (short)machine);
        return data.array();
    }

    private static byte[] engineSettings(int headerSize, String version) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.write(new byte[headerSize]);
        data.write((version+"\0").getBytes(StandardCharsets.US_ASCII));
        data.write(new byte[300]);
        return data.toByteArray();
    }

    private List<UnityGame> scan() {
        return UnityGameScanner.scan(Arrays.asList(folder.getRoot()));
    }

    private UnityGame scanSingle() {
        List<UnityGame> games = scan();
        assertEquals(1, games.size());
        return games.get(0);
    }

    @Test public void monoGameInFolderWithSpacesAndKorean() throws IOException {
        write("Download/내 게임/My Game.exe", executable(AMD64));
        write("Download/내 게임/UnityCrashHandler64.exe", executable(AMD64));
        write("Download/내 게임/My Game_Data/globalgamemanagers", engineSettings(48, "2021.3.5f1"));
        UnityGame game = scanSingle();
        assertEquals("My Game", game.getName());
        assertEquals("2021.3.5f1", game.unityVersion);
        assertEquals(UnityGame.Architecture.X86_64, game.architecture);
        assertEquals(UnityGame.ScriptingBackend.MONO, game.scriptingBackend);
        assertFalse(game.hasAntiCheat);
        assertFalse(game.usesSteam);
    }

    @Test public void il2cppGameWithSteamAndAntiCheat() throws IOException {
        write("g/Game.exe", executable(AMD64));
        write("g/GameAssembly.dll", new byte[1]);
        write("g/EasyAntiCheat/Settings.json", new byte[1]);
        write("g/Game_Data/Plugins/x86_64/steam_api64.dll", new byte[1]);
        write("g/Game_Data/globalgamemanagers", engineSettings(48, "6000.0.23f1"));
        UnityGame game = scanSingle();
        assertEquals("6000.0.23f1", game.unityVersion);
        assertEquals(UnityGame.ScriptingBackend.IL2CPP, game.scriptingBackend);
        assertTrue(game.hasAntiCheat);
        assertTrue(game.usesSteam);
    }

    @Test public void compressedBuildSkipsThePlayerVersionPlaceholder() throws IOException {
        write("g/Game.exe", executable(I386));
        write("g/Game_Data/data.unity3d", "UnityFS\0\0\0\0\7005.x.x\0002019.4.1f1\0".getBytes(StandardCharsets.ISO_8859_1));
        UnityGame game = scanSingle();
        assertEquals("2019.4.1f1", game.unityVersion);
        assertEquals(UnityGame.Architecture.X86, game.architecture);
    }

    @Test public void oldBuildAndDifferentLetterCase() throws IOException {
        write("g/GAME.EXE", executable(I386));
        write("g/Game_data/mainData", engineSettings(20, "4.7.2f1"));
        UnityGame game = scanSingle();
        assertEquals("GAME", game.getName());
        assertEquals("4.7.2f1", game.unityVersion);
    }

    @Test public void strippedVersionAndUnsupportedExecutables() throws IOException {
        write("a/A.exe", executable(ARM64));
        write("a/A_Data/globalgamemanagers", engineSettings(48, "0.0.0"));
        write("b/B.exe", new byte[]{'M', 'Z'});
        write("b/B_Data/globalgamemanagers", new byte[0]);
        List<UnityGame> games = scan();
        assertEquals(2, games.size());
        for (UnityGame game : games) {
            assertNull(game.unityVersion);
            assertEquals(UnityGame.Architecture.UNSUPPORTED, game.architecture);
        }
    }

    @Test public void otherProgramsAndPrivateFoldersAreIgnored() throws IOException {
        write("Download/setup.exe", executable(AMD64));
        write("Download/Other.exe", executable(AMD64));
        write("Download/Other_Data/readme.txt", new byte[1]);
        write("Android/data/x/Game.exe", executable(AMD64));
        write("Android/data/x/Game_Data/globalgamemanagers", engineSettings(48, "2021.3.5f1"));
        write(".trash/Game.exe", executable(AMD64));
        write(".trash/Game_Data/globalgamemanagers", engineSettings(48, "2021.3.5f1"));
        assertTrue(scan().isEmpty());
    }

    @Test public void missingFolderIsNotAnError() {
        assertTrue(UnityGameScanner.scan(Arrays.asList(new File("/does/not/exist"))).isEmpty());
    }
}
