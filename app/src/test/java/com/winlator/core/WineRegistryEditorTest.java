package com.winlator.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class WineRegistryEditorTest {
    private static final String HEADER = "WINE REGISTRY Version 2\n;; All keys relative to \\\\User\\\\S-1-5-21-0-0-0-1000\n\n#arch=win64\n\n";
    private static final String DESKTOP = "[Control Panel\\\\Desktop] 1758569987\n#time=1dc2bf8a77a09c8\n\"FontSmoothing\"=\"2\"\n\"LogPixels\"=dword:00000060\n\n";
    private static final String METRICS = "[Control Panel\\\\Desktop\\\\WindowMetrics] 1758569987\n#time=1dc2bf8a77a09c8\n"+
                                          "\"CaptionFont\"=hex:f5,ff,ff,ff,00,00,00,00,00,00,00,00,00,00,00,00,bc,02,00,00,00,\\\n  00,00,01,00,00\n\"MinWidth\"=\"154\"\n\n";
    /** The key "Software\회사\게임" the way Wine writes it, with the values "기본값" and "경로". */
    private static final String GAME = "[Software\\\\\\xd68c\\xc0ac\\\\\\xac8c\\xc784] 1758569995\n#time=1dc2bf8ac1b1044\n@=\"\\xae30\\xbcf8\\xac12\"\n\"\\xacbd\\xb85c\"=\"D:\\\\\\xac8c\\xc784\\\\\\\"\\xc0c8 \\xd3f4\\xb354\\\"\"\n";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private File file;

    @Before
    public void setUp() throws IOException {
        file = folder.newFile("user.reg");
        write(HEADER+DESKTOP+METRICS+GAME);
    }

    private void write(String content) throws IOException {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private String read() throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void readsValues() {
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertEquals("2", editor.getStringValue("Control Panel\\Desktop", "FontSmoothing"));
            assertEquals(Integer.valueOf(96), editor.getDwordValue("Control Panel\\Desktop", "LogPixels"));
            assertEquals("기본값", editor.getStringValue("Software\\회사\\게임", null));
            assertEquals("D:\\게임\\\"새 폴더\"", editor.getStringValue("Software\\회사\\게임", "경로"));
            assertNull(editor.getStringValue("Control Panel\\Desktop", "MinWidth"));
            assertNull(editor.getStringValue("Control Panel", "FontSmoothing"));

            byte[] font = editor.getHexValues("Control Panel\\Desktop\\WindowMetrics", "CaptionFont");
            assertEquals(26, font.length);
            assertEquals((byte)0xf5, font[0]);
            assertEquals(1, font[23]);
        }
    }

    @Test
    public void changesValuesInPlace() throws IOException {
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.setStringValue("Control Panel\\Desktop", "FontSmoothing", "0");
            editor.setDwordValue("Control Panel\\Desktop", "LogPixels", 120);
            editor.setStringValue("Software\\회사\\게임", "경로", "C:\\새 게임");
        }
        String expected = HEADER+DESKTOP+METRICS+GAME;
        expected = expected.replace("\"FontSmoothing\"=\"2\"", "\"FontSmoothing\"=\"0\"").replace("dword:00000060", "dword:00000078")
                           .replace("D:\\\\\\xac8c\\xc784\\\\\\\"\\xc0c8 \\xd3f4\\xb354\\\"", "C:\\\\\\xc0c8 \\xac8c\\xc784");
        assertEquals(expected, read());
    }

    @Test
    public void writesOtherLettersLikeWine() throws IOException {
        String[][] items = {{"ＭＳ ゴシック", "MS Gothic"}, {"caf\u00e9 \u00e91", "\u00e9a\u00e9g"}, {"C:\\", "\\\\x41\\"}};
        for (int i = 0; i < 2; i++) {
            try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
                editor.setStringValues("Software\\Wine\\Fonts\\Replacements", items);
            }
        }
        // The number has to have four digits when a character that could be one more digit follows.
        assertTrue(read().endsWith("\n\"\\xff2d\\xff33 \\x30b4\\x30b7\\x30c3\\x30af\"=\"MS Gothic\"\n\"caf\\xe9 \\x00e91\"=\"\\x00e9a\\xe9g\"\n\"C:\\\\\"=\"\\\\\\\\x41\\\\\"\n"));

        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            for (String[] item : items) assertEquals(item[1], editor.getStringValue("Software\\Wine\\Fonts\\Replacements", item[0]));
        }

        write(HEADER+"[Software\\\\Game] 1758569995\n\"Path\"=\"D:\\\\게임\"\n");
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertEquals("D:\\게임", editor.getStringValue("Software\\Game", "Path"));
        }
    }

    @Test
    public void addsAndRemovesValues() throws IOException {
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.setStringValue("Control Panel\\Desktop", "Wallpaper", "a.bmp");
            editor.removeValue("Control Panel\\Desktop\\WindowMetrics", "CaptionFont");
            editor.setStringValue("Software\\회사\\게임", "언어", "한국어");
        }
        assertEquals(HEADER+DESKTOP.replace("\n\n", "\n\"Wallpaper\"=\"a.bmp\"\n\n")+
                     "[Control Panel\\\\Desktop\\\\WindowMetrics] 1758569987\n#time=1dc2bf8a77a09c8\n\"MinWidth\"=\"154\"\n\n"+
                     GAME+"\"\\xc5b8\\xc5b4\"=\"\\xd55c\\xad6d\\xc5b4\"\n", read());
    }

    @Test
    public void replacesValuesOfSeveralLines() {
        byte[] data = new byte[92];
        for (int i = 0; i < data.length; i++) data[i] = (byte)(i * 3);
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.setHexValues("Control Panel\\Desktop\\WindowMetrics", "CaptionFont", data);
        }
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertArrayEquals(data, editor.getHexValues("Control Panel\\Desktop\\WindowMetrics", "CaptionFont"));
            assertEquals("154", editor.getStringValue("Control Panel\\Desktop\\WindowMetrics", "MinWidth"));
        }
    }

    @Test
    public void createsKeysNextToTheirParent() throws IOException {
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.setStringValue("Control Panel\\Desktop\\Colors\\Dark", "Window", "0 0 0");
            editor.setStringValue("New Key", null, "x");
        }
        String content = read();
        assertTrue(content.indexOf("[Control Panel\\\\Desktop\\\\Colors\\\\Dark] ") > content.indexOf("\"LogPixels\""));
        assertTrue(content.indexOf("[Control Panel\\\\Desktop\\\\Colors\\\\Dark] ") < content.indexOf("[Control Panel\\\\Desktop\\\\WindowMetrics] "));
        assertTrue(content.contains("\"LogPixels\"=dword:00000060\n\n[Control Panel\\\\Desktop\\\\Colors\\\\Dark] "));
        assertTrue(content.contains("\n\"Window\"=\"0 0 0\"\n\n[Control Panel\\\\Desktop\\\\WindowMetrics] "));
        assertTrue(content.endsWith("\n@=\"x\"\n"));

        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertEquals("0 0 0", editor.getStringValue("Control Panel\\Desktop\\Colors\\Dark", "Window"));
            assertEquals("x", editor.getStringValue("New Key", null));
        }
    }

    @Test
    public void createsNoKeysWhenTheyAreNotWanted() throws IOException {
        String content = read();
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.setCreateKeyIfNotExist(false);
            editor.setDwordValue("System\\CurrentControlSet\\Services\\BITS", "Start", 4);
        }
        assertEquals(content, read());
    }

    @Test
    public void removesKeys() throws IOException {
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertTrue(editor.removeKey("Software\\회사\\게임"));
            assertFalse(editor.removeKey("Software\\회사\\게임"));
            assertFalse(editor.removeKey("Control Panel"));
        }
        assertEquals(HEADER+DESKTOP+METRICS.replace("\n\n", "\n"), read());

        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertTrue(editor.removeKey("Control Panel", true));
        }
        assertEquals(HEADER.replace("win64\n\n", "win64\n"), read());
    }

    @Test
    public void startsANewFile() throws IOException {
        assertTrue(file.delete());
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.setStringValue("Software\\Wine", "Version", "win10");
        }
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            assertEquals("win10", editor.getStringValue("Software\\Wine", "Version"));
        }
    }

    @Test
    public void writesOnlyChanges() throws IOException {
        assertTrue(file.setLastModified(1000000000000L));
        try (WineRegistryEditor editor = new WineRegistryEditor(file)) {
            editor.removeValue("Control Panel\\Desktop", "Missing");
            editor.removeKey("Software\\Missing", true);
        }
        assertEquals(1000000000000L, file.lastModified());
        assertEquals(1, folder.getRoot().list().length);
    }
}
