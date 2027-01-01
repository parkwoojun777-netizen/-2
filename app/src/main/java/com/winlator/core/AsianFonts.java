package com.winlator.core;

import android.content.Context;

import java.io.File;
import java.io.IOException;

/**
 * Free fonts for Korean and Japanese. Wine has none of its own, so Windows would show boxes instead of these letters.
 * They get the files and names of the fonts that every Windows has: Wine and Unity take the letters which the chosen font
 * does not have from fonts with these names.
 */
public abstract class AsianFonts {
    private static final String JAPANESE_FILE = "msgothic.ttc";
    private static final String KOREAN_FILE = "malgun.ttf";

    /** Every line begins with an installed font, the others are the Windows fonts that it replaces as well. */
    private static final String[][] REPLACEMENTS = {
        {"MS Gothic", "ＭＳ ゴシック", "MS Mincho", "ＭＳ 明朝", "BIZ UDGothic"},
        {"MS PGothic", "ＭＳ Ｐゴシック", "MS PMincho", "ＭＳ Ｐ明朝", "Meiryo", "メイリオ", "Meiryo UI", "Yu Gothic", "游ゴシック", "Yu Gothic UI", "Yu Mincho", "游明朝", "BIZ UDPGothic"},
        {"Malgun Gothic", "맑은 고딕", "굴림", "Dotum", "돋움", "Batang", "바탕", "Gungsuh", "궁서", "NanumGothic", "나눔고딕"},
        {"GulimChe", "굴림체", "DotumChe", "돋움체", "BatangChe", "바탕체", "GungsuhChe", "궁서체"},
        // DirectWrite asks for these when a font does not have a letter, for kanji and kana always for the Chinese one (SC).
        {"Malgun Gothic", "Noto Sans CJK KR"},
        {"MS PGothic", "Noto Sans CJK JP", "Noto Sans CJK SC", "Noto Sans CJK TC"},
        // Otherwise Wine would draw also its English letters with the Japanese font.
        {"Arial", "Microsoft Sans Serif"}
    };

    /** Quick when the fonts are there, so every start can make up for an earlier one that was interrupted. */
    public static void install(Context context, File fontsDir) {
        if (isInstalled(fontsDir, JAPANESE_FILE) && isInstalled(fontsDir, KOREAN_FILE)) return;

        File sourceDir = new File(context.getCacheDir(), "asianfonts");
        try {
            sourceDir.mkdirs();
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "asianfonts/fonts.tzst", sourceDir)) throw new IOException("the fonts could not be unpacked");
            createFiles(sourceDir, fontsDir);
        }
        catch (IOException e) {
            e.printStackTrace();
        }
        finally {
            FileUtils.delete(sourceDir);
        }
    }

    /** The user can have copied the real fonts of Windows, which have the same names. */
    private static boolean isInstalled(File fontsDir, String name) {
        String[] files = fontsDir.list((dir, file) -> file.equalsIgnoreCase(name));
        return files != null && files.length > 0;
    }

    static void createFiles(File sourceDir, File fontsDir) throws IOException {
        if (!isInstalled(fontsDir, JAPANESE_FILE)) {
            FontCollection.Font monospace = readFont(sourceDir, "BIZUDGothic-Regular.ttf");
            FontCollection.Font proportional = readFont(sourceDir, "BIZUDPGothic-Regular.ttf");
            // Japanese programs ask for the width of a narrow letter, which is half of a kanji.
            monospace.setAverageWidth(0.5f);
            proportional.setAverageWidth(0.5f);
            FontCollection collection = new FontCollection();
            collection.add(monospace, "MS Gothic", "ＭＳ ゴシック", FontCollection.LANGUAGE_JAPANESE);
            collection.add(proportional, "MS UI Gothic");
            collection.add(proportional, "MS PGothic", "ＭＳ Ｐゴシック", FontCollection.LANGUAGE_JAPANESE);
            collection.write(new File(fontsDir, JAPANESE_FILE));
        }

        if (!isInstalled(fontsDir, KOREAN_FILE)) {
            FontCollection.Font monospace = readFont(sourceDir, "NanumGothicCoding.ttf");
            FontCollection.Font proportional = readFont(sourceDir, "NanumGothic.ttf");
            FontCollection collection = new FontCollection();
            collection.add(proportional, "Malgun Gothic", "맑은 고딕", FontCollection.LANGUAGE_KOREAN);
            collection.add(proportional, "Gulim", "굴림", FontCollection.LANGUAGE_KOREAN);
            collection.add(monospace, "GulimChe", "굴림체", FontCollection.LANGUAGE_KOREAN);
            collection.write(new File(fontsDir, KOREAN_FILE));
        }
    }

    private static FontCollection.Font readFont(File sourceDir, String name) throws IOException {
        byte[] data = FileUtils.read(new File(sourceDir, name));
        if (data == null) throw new IOException(name+" is missing");
        return new FontCollection.Font(data);
    }

    /** Programs that draw with DirectWrite see only the fonts of this list. */
    public static void register(WineRegistryEditor systemRegistry) {
        final String[][] fonts = {
            {"MS Gothic & MS UI Gothic & MS PGothic (TrueType)", JAPANESE_FILE},
            {"Malgun Gothic & Gulim & GulimChe (TrueType)", KOREAN_FILE}
        };
        systemRegistry.setStringValues("Software\\Microsoft\\Windows\\CurrentVersion\\Fonts", fonts);
        systemRegistry.setStringValues("Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts", fonts);
    }

    /** Wine uses a replacement only when the font itself does not exist. */
    public static void addReplacements(WineRegistryEditor userRegistry) {
        for (String[] names : REPLACEMENTS) {
            for (int i = 1; i < names.length; i++) setDefault(userRegistry, "Software\\Wine\\Fonts\\Replacements", names[i], names[0]);
        }

        // Text boxes would take kanji and kana from a Chinese font. The names are the tags "hani" and "kana" as numbers.
        setDefault(userRegistry, "Software\\Wine\\Uniscribe\\Fallback", "696e6168", "MS PGothic");
        setDefault(userRegistry, "Software\\Wine\\Uniscribe\\Fallback", "616e616b", "MS PGothic");
    }

    private static void setDefault(WineRegistryEditor registryEditor, String key, String name, String value) {
        if (registryEditor.getStringValue(key, name) == null) registryEditor.setStringValue(key, name, value);
    }
}
