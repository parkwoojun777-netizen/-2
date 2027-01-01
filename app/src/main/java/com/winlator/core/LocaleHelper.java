package com.winlator.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;
import android.widget.ArrayAdapter;
import android.widget.Spinner;

import androidx.preference.PreferenceManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;

public class LocaleHelper {
    private static final String[] supportedLocales = {"en_US", "pt_BR", "ru_RU", "ko_KR"};
    /** Locales compiled into the rootfs; any other one would make glibc fall back to ASCII. */
    private static final String[] rootfsLocales = {"en_US", "pt_BR", "ru_RU"};
    public static final String DEFAULT_WINDOWS_LANGUAGE = "default";
    /** Older programs and text files are written for a Windows in their own language, otherwise they show strange characters. */
    private static final String[] windowsLanguages = {DEFAULT_WINDOWS_LANGUAGE, "ko_KR", "ja_JP"};

    public static int getLocaleIndex(Context context) {
        Configuration configuration = context.getResources().getConfiguration();
        LocaleList localeList = configuration.getLocales();
        String locale = !localeList.isEmpty() ? localeList.get(0).toString() : "";

        for (int i = 0; i < supportedLocales.length; i++) {
            if (locale.startsWith(supportedLocales[i].substring(0, 2))) return i;
        }
        return 0;
    }

    public static Context setSystemLocale(Context context) {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        int index = preferences.getInt("lc_index", -1);

        if (index < 0 || index >= supportedLocales.length) return context;
        Locale locale = new Locale(supportedLocales[index].substring(0, 2));
        Locale.setDefault(locale);

        Configuration configuration = context.getResources().getConfiguration();
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        return context.createConfigurationContext(configuration);
    }

    private static String getRootFSLocale() {
        Locale locale = Locale.getDefault();
        for (String name : rootfsLocales) {
            if (locale.toString().startsWith(name.substring(0, 2))) return name;
        }
        return "en_US";
    }

    public static void setEnvVars(EnvVars envVars) {
        envVars.put("LC_ALL", getRootFSLocale()+".UTF-8");
    }

    public static void setWindowsLanguage(File rootDir, EnvVars envVars, String language) {
        if (language.equals(DEFAULT_WINDOWS_LANGUAGE) || !Arrays.asList(windowsLanguages).contains(language)) return;

        // Wine takes only the name of the language from glibc, which in turn wants to see files for it.
        File localeDir = new File(rootDir, "/usr/lib/locale/"+language+".utf8");
        try {
            if (!localeDir.isDirectory()) Files.createSymbolicLink(localeDir.toPath(), Paths.get("en_US.utf8"));
        }
        catch (IOException e) {}
        if (localeDir.isDirectory()) envVars.put("LC_ALL", language+".UTF-8");
    }

    public static void loadWindowsLanguageSpinner(Spinner spinner, String selectedLanguage) {
        String[] items = new String[windowsLanguages.length];
        int selectedPosition = 0;
        for (int i = 0; i < windowsLanguages.length; i++) {
            String name = windowsLanguages[i].equals(DEFAULT_WINDOWS_LANGUAGE) ? getRootFSLocale() : windowsLanguages[i];
            Locale locale = new Locale(name.substring(0, 2));
            items[i] = locale.getDisplayLanguage(locale);
            if (windowsLanguages[i].equals(selectedLanguage)) selectedPosition = i;
        }
        spinner.setAdapter(new ArrayAdapter<>(spinner.getContext(), android.R.layout.simple_spinner_dropdown_item, items));
        spinner.setSelection(selectedPosition);
    }

    public static String getSelectedWindowsLanguage(Spinner spinner) {
        return windowsLanguages[Math.max(0, spinner.getSelectedItemPosition())];
    }
}
