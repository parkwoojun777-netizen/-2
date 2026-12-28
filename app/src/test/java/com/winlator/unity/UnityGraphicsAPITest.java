package com.winlator.unity;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.Assert.*;

public class UnityGraphicsAPITest {
    private static final int BUILD_SETTINGS = 141, PLAYER_SETTINGS = 129, SCRIPT = 114;
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** A file of the engine with three objects, whose build settings end with the list of the interfaces. */
    private static byte[] engineSettings(String version, boolean largeFile, int... apis) {
        int[] classIds = {PLAYER_SETTINGS, SCRIPT, BUILD_SETTINGS};
        int dataOffset = 1024, objectSize = 40 + 4 * apis.length;
        ByteBuffer data = ByteBuffer.allocate(dataOffset + 3 * 256);

        data.position(largeFile ? 48 : 20);
        data.order(ByteOrder.LITTLE_ENDIAN).put((version+"\0").getBytes(StandardCharsets.US_ASCII)).putInt(19).put((byte)0).putInt(classIds.length);
        for (int classId : classIds) data.putInt(classId).put((byte)0).putShort((short)0).put(new byte[classId == SCRIPT ? 32 : 16]);
        data.putInt(classIds.length);
        for (int i = 0; i < classIds.length; i++) {
            data.position((data.position() + 3) & ~3);
            data.putLong(i + 1);
            if (largeFile) data.putLong(256 * i); else data.putInt(256 * i);
            data.putInt(objectSize).putInt(i);
        }
        int metadataSize = data.position() - (largeFile ? 48 : 20);

        data.position(dataOffset + 2 * 256 + objectSize - 4 * apis.length - 4);
        data.putInt(apis.length);
        for (int api : apis) data.putInt(api);

        data.order(ByteOrder.BIG_ENDIAN).putInt(0, largeFile ? 0 : metadataSize).putInt(4, data.capacity()).putInt(8, largeFile ? 22 : 17).putInt(12, largeFile ? 0 : dataOffset);
        if (largeFile) data.putInt(20, metadataSize).putLong(24, data.capacity()).putLong(32, dataOffset);
        return data.array();
    }

    private UnityGame createGame(String name, String version, byte[] settings) throws IOException {
        File dataDir = folder.newFolder(name, "Game_Data");
        ByteBuffer executable = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        executable.put(0, (byte)'M').put(1, (byte)'Z').putInt(0x3c, 0x100).put(0x100, (byte)'P').put(0x101, (byte)'E').putShort(0x104, (short)0x8664);
        Files.write(new File(dataDir.getParentFile(), "Game.exe").toPath(), executable.array());
        // The files of a compressed game have another format.
        byte[] archive = ("UnityFS\0\0\0\0\u0008"+"5.x.x\0"+version+"\0").getBytes(StandardCharsets.ISO_8859_1);
        Files.write(new File(dataDir, settings != null ? "globalgamemanagers" : "data.unity3d").toPath(), settings != null ? settings : archive);
        return UnityGameScanner.inspect(new File(dataDir.getParentFile(), "Game.exe"));
    }

    private void check(String name, String version, byte[] settings, String expectedList, boolean prefersDirect3D12) throws IOException {
        UnityGame game = createGame(name, version, settings);
        assertEquals(version, game.unityVersion);
        assertEquals(expectedList, UnityGraphicsAPI.describe(game.executable));
        assertEquals(prefersDirect3D12, UnityGraphicsAPI.prefersDirect3D12(game.executable, game.unityVersion));
        assertEquals(prefersDirect3D12 ? "-force-gfx-direct -force-d3d11" : "-force-gfx-direct", UnityLauncher.addGraphicsArg("-force-gfx-direct", game));
    }

    @Test public void listOfTheGame() throws IOException {
        check("a", "6000.6.9f1", engineSettings("6000.6.9f1", true, 18, 2), "D3D12/D3D11", true);
        check("b", "6000.6.9f1", engineSettings("6000.6.9f1", true, 2, 18), "D3D11/D3D12", false);
        check("c", "2018.4.36f1", engineSettings("2018.4.36f1", false, 2), "D3D11", false);
        // It could not start with DirectX 11.
        check("d", "6000.6.9f1", engineSettings("6000.6.9f1", true, 18), "D3D12", false);
        check("e", "2021.3.5f1", engineSettings("2021.3.5f1", true, 21, 18, 2), "Vulkan/D3D12/D3D11", true);
    }

    @Test public void unknownListDependsOnTheVersion() throws IOException {
        check("a", "6000.1.2f1", null, "?", true);
        check("b", "6000.0.58f2", null, "?", false);
        check("c", "2022.3.10f1", null, "?", false);
        check("d", "6000.3.0f1", engineSettings("6000.3.0f1", true, 99), "?", true);
    }

    @Test public void damagedFile() throws IOException {
        byte[] settings = engineSettings("6000.6.9f1", true, 18, 2);
        for (int size = 0; size < settings.length; size += 7) {
            File file = folder.newFile();
            Files.write(file.toPath(), Arrays.copyOf(settings, size));
            assertNull(String.valueOf(size), size <= 1024 + 2 * 256 + 48 ? UnityGraphicsAPI.readList(file) : null);
        }
        assertNull(UnityGraphicsAPI.readList(new File(folder.getRoot(), "missing")));
        assertNull(UnityGraphicsAPI.readList(null));
    }

    @Test public void choiceOfTheUserStays() throws IOException {
        UnityGame game = createGame("a", "6000.6.9f1", engineSettings("6000.6.9f1", true, 18, 2));
        assertEquals("-force-d3d11", UnityLauncher.addGraphicsArg("", game));
        assertEquals("-force-feature-level-11-0 -force-d3d11", UnityLauncher.addGraphicsArg("-force-feature-level-11-0", game));
        for (String args : new String[]{"-force-d3d12", "-x -force-vulkan", "-force-glcore42 -x", "-FORCE-D3D11-no-singlethreaded"}) assertEquals(args, UnityLauncher.addGraphicsArg(args, game));
    }
}
