package com.winlator.unity;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;

import static org.junit.Assert.*;

public class UnityPlayerLogTest {
    @Rule public final TemporaryFolder userDir = new TemporaryFolder();

    private File create(String path, long time) throws IOException {
        File file = new File(userDir.getRoot(), "AppData/LocalLow/"+path);
        file.getParentFile().mkdirs();
        assertTrue(file.createNewFile() && file.setLastModified(time));
        return file;
    }

    @Test public void newestLogOfThisStart() throws IOException {
        assertNull(UnityPlayerLog.find(userDir.getRoot(), 0));

        create("Old/Game/Player.log", 1000000);
        create("Company/Game/Player-prev.log", 9000000);
        create("Player.log", 9000000);
        assertNull(UnityPlayerLog.find(userDir.getRoot(), 2000000));

        File first = create("Company/Game/output_log.txt", 3000000);
        assertEquals(first, UnityPlayerLog.find(userDir.getRoot(), 2000000));
        File second = create("Company/Other Game/Player.log", 4000000);
        assertEquals(second, UnityPlayerLog.find(userDir.getRoot(), 2000000));
        assertNull(UnityPlayerLog.find(userDir.getRoot(), 5000000));
    }
}
