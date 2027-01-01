package com.winlator.contentdialog;

import android.content.Context;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;

import com.winlator.R;
import com.winlator.box64.Box64PresetManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.PictureMode;
import com.winlator.container.SafeStart;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.LocaleHelper;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.InputControlsManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The few options that matter for Unity games. The shortcuts screen has all of them. */
public class UnityGameSettingsDialog extends ContentDialog {
    private static final String[] SCREEN_SIZES = {"640x360", "960x544", "1280x720", "1600x900", "1920x1080"};

    public UnityGameSettingsDialog(Context context, Shortcut shortcut) {
        super(context, R.layout.unity_game_settings_dialog);
        setTitle(shortcut.name);
        setIcon(R.drawable.icon_settings);

        final Spinner sBox64Preset = findViewById(R.id.SBox64Preset);
        Box64PresetManager.loadSpinner(sBox64Preset, shortcut.getExtra("box64Preset", shortcut.container.getBox64Preset()));

        // A size chosen in the shortcuts screen may not be in the short list.
        final ArrayList<String> screenSizes = new ArrayList<>();
        for (String screenSize : SCREEN_SIZES) screenSizes.add(screenSize);
        String selectedScreenSize = shortcut.getExtra("screenSize", shortcut.container.getScreenSize());
        if (!screenSizes.contains(selectedScreenSize)) screenSizes.add(selectedScreenSize);
        final Spinner sScreenSize = findViewById(R.id.SScreenSize);
        loadSpinner(sScreenSize, screenSizes, screenSizes.indexOf(selectedScreenSize));

        final Spinner sPictureMode = findViewById(R.id.SPictureMode);
        loadSpinner(sPictureMode, Arrays.asList(context.getResources().getStringArray(R.array.picture_mode_entries)), PictureMode.get(shortcut));
        String graphicsDriver = shortcut.getExtra("graphicsDriver", shortcut.container.getGraphicsDriver());
        if (!GraphicsDrivers.parseIdentifiers(graphicsDriver)[0].equals(GraphicsDrivers.TURNIP)) findViewById(R.id.LLPictureMode).setVisibility(View.GONE);

        final ArrayList<ControlsProfile> profiles = (new InputControlsManager(context)).getProfiles(true);
        final ArrayList<String> profileNames = new ArrayList<>();
        profileNames.add(context.getString(R.string.touch_as_mouse));
        String selectedProfileId = shortcut.getExtra("controlsProfile");
        int selectedPosition = 0;
        for (ControlsProfile profile : profiles) {
            profileNames.add(profile.getName());
            if (String.valueOf(profile.id).equals(selectedProfileId)) selectedPosition = profileNames.size() - 1;
        }
        final Spinner sControlsProfile = findViewById(R.id.SControlsProfile);
        loadSpinner(sControlsProfile, profileNames, selectedPosition);

        final Spinner sLanguage = findViewById(R.id.SLanguage);
        LocaleHelper.loadWindowsLanguageSpinner(sLanguage, shortcut.getLanguage());
        findViewById(R.id.BTHelpLanguage).setOnClickListener((v) -> AppUtils.showHelpBox(context, v, R.string.windows_language_help_content));

        final EditText etExecArgs = findViewById(R.id.ETExecArgs);
        etExecArgs.setText(shortcut.getExtra("execArgs"));

        setOnConfirmCallback(() -> {
            String execArgs = etExecArgs.getText().toString().trim();
            int profilePosition = sControlsProfile.getSelectedItemPosition();
            shortcut.putExtra("box64Preset", Box64PresetManager.getSpinnerSelectedId(sBox64Preset));
            shortcut.putExtra("screenSize", screenSizes.get(sScreenSize.getSelectedItemPosition()));
            PictureMode.set(shortcut, sPictureMode.getSelectedItemPosition());
            shortcut.putExtra("controlsProfile", profilePosition > 0 ? String.valueOf(profiles.get(profilePosition - 1).id) : null);
            shortcut.setLanguage(LocaleHelper.getSelectedWindowsLanguage(sLanguage));
            shortcut.putExtra("execArgs", !execArgs.isEmpty() ? execArgs : null);
            SafeStart.reset(shortcut);
            shortcut.saveData();
        });
    }

    private static void loadSpinner(Spinner spinner, List<String> items, int selectedPosition) {
        spinner.setAdapter(new ArrayAdapter<>(spinner.getContext(), android.R.layout.simple_spinner_dropdown_item, items));
        spinner.setSelection(selectedPosition);
    }
}
