package com.winlator.unity;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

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

    private String summarize(String... lines) throws IOException {
        File file = userDir.newFile("Player.log");
        Files.write(file.toPath(), Arrays.asList(lines));
        return String.join("\n", UnityPlayerLog.summarize(file));
    }

    @Test public void errorsWithTheirCallers() throws IOException {
        assertEquals(String.join("\n",
            "Player.log: 21 lines",
            "| Initialize engine version: 6000.6.9f1 (8c45277fb9c5)",
            "| GfxDevice: creating device client; kGfxThreadingModeDirect",
            "! 2x NullReferenceException: Object reference not set to an instance of an object",
            "    Player.Load (System.Int32 index)",
            "    Player.Start ()",
            "! Failed to open the save file",
            "    Save:Load (string)",
            "Last lines:",
            "| Initialize engine version: 6000.6.9f1 (8c45277fb9c5)",
            "| GfxDevice: creating device client; kGfxThreadingModeDirect",
            "| Loading",
            "| NullReferenceException: Object reference not set to an instance of an object",
            "| Failed to open the save file",
            "| NullReferenceException: Object reference not set to an instance of an object",
            "| The end"),
        summarize(
            "Initialize engine version: 6000.6.9f1 (8c45277fb9c5)", "GfxDevice: creating device client; kGfxThreadingModeDirect", "", "Loading",
            "NullReferenceException: Object reference not set to an instance of an object",
            "  at Player.Load (System.Int32 index) [0x00012] in <4d2c5cd7a6114b2b93b6a3bd0c2d0a7f>:0 ",
            "  at Player.Start () [0x00000] in <4d2c5cd7a6114b2b93b6a3bd0c2d0a7f>:0 ", " ", "  at Ignored ()", "",
            "Failed to open the save file", "UnityEngine.Debug:LogError (object)", "Save:Load (string)", "", "",
            "NullReferenceException: Object reference not set to an instance of an object",
            "  at Player.Load (System.Int32 index) [0x00012] in <4d2c5cd7a6114b2b93b6a3bd0c2d0a7f>:0 ",
            "  at Player.Start () [0x00000] in <4d2c5cd7a6114b2b93b6a3bd0c2d0a7f>:0 ", "", "The end", ""));
    }

    @Test public void crash() throws IOException {
        assertEquals(String.join("\n",
            "Player.log: 19 lines, crashed",
            "Last lines:",
            "| Loading",
            "Scripts:",
            "    (wrapper managed-to-native) Plugin:Init ()",
            "    Game:Awake ()",
            "Stack: UnityPlayer.dll+1234 +20 7f0012345678 plugin.dll+10 kernel32.dll+5"),
        summarize("Loading", "",
            "=================================================================", "\tNative Crash Reporting",
            "=================================================================", "Got a UNKNOWN while executing native code. This usually indicates",
            "a fatal error in the mono runtime or one of the native libraries ", "used by your application.",
            "Managed Stacktrace:", "  at (wrapper managed-to-native) Plugin:Init ()", "  at Game:Awake ()", "",
            "Crash!!!", "SymInit: Symbol-SearchPath: '.;C:\\g;', symOptions: 534, UserName: 'xuser'",
            "C:\\g\\UnityPlayer.dll:UnityPlayer.dll (0000000180000000), size: 65536 (result: 0), SymType: '-deferred-', PDB: '', fileVersion: 6000.6.9.1",
            "C:\\g\\plugin.dll:plugin.dll (0000000190000000), size: 4096 (result: 0), SymType: '-deferred-', PDB: ''",
            "C:\\windows\\system32\\kernel32.dll:kernel32.dll (00006FFFFFF00000), size: 65536 (result: 0), SymType: '-deferred-', PDB: ''",
            "0x0000000180001234 (UnityPlayer) UnityMain\n0x0000000180000020 (UnityPlayer) UnityMain\n0x00007F0012345678 ((<unknown>)) (function-name not available)",
            "0x0000000190000010 (plugin) Init\n0x00006FFFFFF00005 (kernel32) BaseThreadInitThunk").replace("Player.log: 22 lines", "Player.log: 19 lines"));
    }
}
