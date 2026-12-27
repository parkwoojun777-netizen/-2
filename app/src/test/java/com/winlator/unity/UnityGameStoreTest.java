package com.winlator.unity;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public class UnityGameStoreTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final Map<UnityGame, byte[]> games = new LinkedHashMap<>();
    private File file;
    private UnityGame first;
    private UnityGame second;

    @Before
    public void setUp() throws IOException {
        file = new File(folder.getRoot(), "unity-games");
        first = new UnityGame(folder.newFile("내 게임 (1).exe"), folder.getRoot(), "2021.3.5f1", UnityGame.Architecture.X86_64, UnityGame.ScriptingBackend.IL2CPP, true, false);
        second = new UnityGame(folder.newFile("Old.exe"), folder.getRoot(), null, UnityGame.Architecture.X86, UnityGame.ScriptingBackend.MONO, false, true);
        games.put(first, new byte[]{1, 2, 3});
        games.put(second, new byte[0]);
    }

    @Test
    public void restoresGamesAndIcons() {
        (new UnityGameStore(file)).save(games);
        Map<UnityGame, byte[]> loaded = (new UnityGameStore(file)).load();
        assertEquals(new ArrayList<>(games.keySet()), new ArrayList<>(loaded.keySet()));
        assertArrayEquals(new byte[]{1, 2, 3}, loaded.get(first));
        assertArrayEquals(new byte[0], loaded.get(second));

        UnityGame game = (new ArrayList<>(loaded.keySet())).get(1);
        assertNull(game.unityVersion);
        assertEquals("Old", game.getName());
        assertTrue(game.usesSteam);
    }

    @Test
    public void leavesOutGamesThatAreGone() {
        (new UnityGameStore(file)).save(games);
        assertTrue(first.executable.delete());
        assertEquals(1, (new UnityGameStore(file)).load().size());
    }

    @Test
    public void ignoresMissingAndDamagedFiles() throws IOException {
        UnityGameStore store = new UnityGameStore(file);
        assertTrue(store.load().isEmpty());

        store.save(games);
        byte[] data = Files.readAllBytes(file.toPath());
        for (int length = 0; length < data.length; length++) {
            Files.write(file.toPath(), Arrays.copyOf(data, length));
            assertTrue(store.load().size() < 2);
        }
        for (int i = 0; i < data.length; i++) {
            byte[] damaged = data.clone();
            damaged[i] = (byte)~damaged[i];
            Files.write(file.toPath(), damaged);
            store.load();
        }
    }
}
