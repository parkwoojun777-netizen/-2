package com.winlator.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class AsianFontsTest {
    private static final String REPLACEMENTS = "Software\\Wine\\Fonts\\Replacements";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private File sourceDir;
    private File fontsDir;

    @Before
    public void setUp() throws IOException {
        sourceDir = folder.newFolder("source");
        fontsDir = folder.newFolder("Fonts");
        for (String name : new String[]{"BIZUDGothic", "BIZUDPGothic", "NanumGothic", "NanumGothicCoding"}) {
            Files.write(new File(sourceDir, name+(name.startsWith("BIZ") ? "-Regular.ttf" : ".ttf")).toPath(), FontCollectionTest.createFont(name, 100));
        }
    }

    private static List<String> readFamilies(File file, String language) throws IOException {
        List<String> families = new ArrayList<>();
        for (Map<String, String> names : FontCollectionTest.readNames(file)) families.add(names.get(language+" 1"));
        return families;
    }

    private String[] list() {
        String[] files = fontsDir.list();
        Arrays.sort(files);
        return files;
    }

    @Test
    public void usesTheNamesOfWindows() throws IOException {
        AsianFonts.createFiles(sourceDir, fontsDir);
        assertEquals("[malgun.ttf, msgothic.ttc]", Arrays.toString(list()));
        File japanese = new File(fontsDir, "msgothic.ttc");
        File korean = new File(fontsDir, "malgun.ttf");
        assertEquals(Arrays.asList("MS Gothic", "MS UI Gothic", "MS PGothic"), readFamilies(japanese, "409"));
        assertEquals(Arrays.asList("ＭＳ ゴシック", null, "ＭＳ Ｐゴシック"), readFamilies(japanese, "411"));
        assertEquals(Arrays.asList("Malgun Gothic", "Gulim", "GulimChe"), readFamilies(korean, "409"));
        assertEquals(Arrays.asList("맑은 고딕", "굴림", "굴림체"), readFamilies(korean, "412"));

        // The fixed width of letters is the reason why a program chooses some of these names.
        assertEquals("(c) BIZUDGothic", FontCollectionTest.readNames(japanese)[0].get("409 0"));
        assertEquals("(c) BIZUDPGothic", FontCollectionTest.readNames(japanese)[2].get("409 0"));
        assertEquals("(c) NanumGothic", FontCollectionTest.readNames(korean)[1].get("409 0"));
        assertEquals("(c) NanumGothicCoding", FontCollectionTest.readNames(korean)[2].get("409 0"));
    }

    @Test
    public void keepsTheFontsOfTheUser() throws IOException {
        Files.write(new File(fontsDir, "MSGOTHIC.TTC").toPath(), new byte[]{1});
        AsianFonts.createFiles(sourceDir, fontsDir);
        assertEquals("[MSGOTHIC.TTC, malgun.ttf]", Arrays.toString(list()));
        assertEquals(1, new File(fontsDir, "MSGOTHIC.TTC").length());

        // Everything is there: the packed fonts are not needed and the app is not asked for them.
        Files.write(new File(fontsDir, "malgun.ttf").toPath(), new byte[]{2, 2});
        AsianFonts.install(null, fontsDir);
        assertEquals(2, new File(fontsDir, "malgun.ttf").length());
    }

    @Test
    public void saysWhenAFontIsMissing() {
        assertTrue(new File(sourceDir, "NanumGothic.ttf").delete());
        assertThrows(IOException.class, () -> AsianFonts.createFiles(sourceDir, fontsDir));
        assertEquals("[msgothic.ttc]", Arrays.toString(list()));
    }

    @Test
    public void replacesOnlyMissingFonts() throws IOException {
        File file = folder.newFile("user.reg");
        Files.write(file.toPath(), ("WINE REGISTRY Version 2\n\n[Software\\\\Wine\\\\Fonts\\\\Replacements] 1758569987\n\"Meiryo\"=\"Arial\"\n").getBytes(StandardCharsets.UTF_8));
        List<String> lines = null;
        for (int i = 0; i < 2; i++) {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(file)) {
                AsianFonts.addReplacements(registryEditor);
            }
            // The second time there is nothing left to do.
            if (lines != null) assertEquals(lines, Files.readAllLines(file.toPath()));
            lines = Files.readAllLines(file.toPath());
        }
        for (String line : lines) assertTrue(line, line.chars().allMatch((chr) -> chr < 128));

        AsianFonts.createFiles(sourceDir, fontsDir);
        List<String> installed = readFamilies(new File(fontsDir, "msgothic.ttc"), "409");
        installed.addAll(readFamilies(new File(fontsDir, "malgun.ttf"), "409"));
        installed.add("Arial");
        try (WineRegistryEditor registryEditor = new WineRegistryEditor(file)) {
            assertEquals("Arial", registryEditor.getStringValue(REPLACEMENTS, "Meiryo"));
            assertEquals("MS PGothic", registryEditor.getStringValue(REPLACEMENTS, "メイリオ"));
            assertEquals("GulimChe", registryEditor.getStringValue(REPLACEMENTS, "굴림체"));
            assertEquals("Malgun Gothic", registryEditor.getStringValue(REPLACEMENTS, "Noto Sans CJK KR"));
            assertEquals("Arial", registryEditor.getStringValue(REPLACEMENTS, "Microsoft Sans Serif"));

            // The first byte of a tag is the lowest one of its number.
            for (String tag : new String[]{"hani", "kana"}) {
                String number = Integer.toHexString(ByteBuffer.wrap(tag.getBytes(StandardCharsets.US_ASCII)).order(ByteOrder.LITTLE_ENDIAN).getInt());
                assertEquals("MS PGothic", registryEditor.getStringValue("Software\\Wine\\Uniscribe\\Fallback", number));
            }
        }
        // Wine ignores a replacement whose font is not installed.
        for (String line : lines) if (line.contains("=\"")) assertTrue(line, installed.contains(line.substring(line.indexOf("=\"") + 2, line.length() - 1)));
    }

    @Test
    public void registersTheFiles() throws IOException {
        File file = folder.newFile("system.reg");
        Files.write(file.toPath(), "WINE REGISTRY Version 2\n\n[Software\\\\Microsoft\\\\Windows NT\\\\CurrentVersion\\\\Fonts] 1758569987\n".getBytes(StandardCharsets.UTF_8));
        try (WineRegistryEditor registryEditor = new WineRegistryEditor(file)) {
            AsianFonts.register(registryEditor);
        }
        String content = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertTrue(content, content.contains("\\\\Windows NT\\\\CurrentVersion\\\\Fonts] 1758569987\n\"MS Gothic & MS UI Gothic & MS PGothic (TrueType)\"=\"msgothic.ttc\"\n\"Malgun Gothic & Gulim & GulimChe (TrueType)\"=\"malgun.ttf\"\n"));
    }
}
