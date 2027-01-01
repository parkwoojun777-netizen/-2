package com.winlator.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;

public class LocaleHelperTest {
    @Rule
    public final TemporaryFolder rootDir = new TemporaryFolder();
    private final Locale systemLocale = Locale.getDefault();
    private final EnvVars envVars = new EnvVars();

    @Before
    public void setUp() {
        Locale.setDefault(Locale.KOREA);
        LocaleHelper.setEnvVars(envVars);
    }

    @After
    public void tearDown() {
        Locale.setDefault(systemLocale);
    }

    @Test
    public void staysAsItWasWithoutChoice() {
        assertEquals("en_US.UTF-8", envVars.get("LC_ALL"));
        for (String language : new String[]{LocaleHelper.DEFAULT_WINDOWS_LANGUAGE, "", "zh_CN", "../ko_KR"}) {
            LocaleHelper.setWindowsLanguage(rootDir.getRoot(), envVars, language);
            assertEquals("en_US.UTF-8", envVars.get("LC_ALL"));
        }
        Locale.setDefault(new Locale("pt", "BR"));
        LocaleHelper.setEnvVars(envVars);
        assertEquals("pt_BR.UTF-8", envVars.get("LC_ALL"));
    }

    @Test
    public void usesTheChosenLanguage() throws IOException {
        File englishDir = new File(rootDir.getRoot(), "usr/lib/locale/en_US.utf8");
        assertTrue(englishDir.mkdirs());
        assertTrue(new File(englishDir, "LC_CTYPE").createNewFile());
        for (int i = 0; i < 2; i++) {
            for (String language : new String[]{"ko_KR", "ja_JP"}) {
                LocaleHelper.setWindowsLanguage(rootDir.getRoot(), envVars, language);
                assertEquals(language+".UTF-8", envVars.get("LC_ALL"));
                // A link with a complete path would be wrong after the files have been moved.
                assertEquals("en_US.utf8", Files.readSymbolicLink(new File(englishDir.getParentFile(), language+".utf8").toPath()).toString());
            }
        }

        // The files of the English one are not lost together with a link.
        assertTrue(FileUtils.delete(new File(englishDir.getParentFile(), "ko_KR.utf8")));
        assertTrue(new File(englishDir, "LC_CTYPE").isFile());
    }

    /** Without its files the language would be unknown and all names with other than English letters would be lost. */
    @Test
    public void needsTheFilesOfTheLanguage() {
        LocaleHelper.setWindowsLanguage(rootDir.getRoot(), envVars, "ja_JP");
        assertTrue(new File(rootDir.getRoot(), "usr/lib/locale").mkdirs());
        LocaleHelper.setWindowsLanguage(rootDir.getRoot(), envVars, "ja_JP");
        assertEquals("en_US.UTF-8", envVars.get("LC_ALL"));
    }
}
