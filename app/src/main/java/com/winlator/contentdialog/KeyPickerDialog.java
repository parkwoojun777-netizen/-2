package com.winlator.contentdialog;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.UnitUtils;
import com.winlator.inputcontrols.Binding;
import com.winlator.inputcontrols.ControlElement;

/** Shows the mouse and the keyboard, so that the user can choose with one tap what a new button on the screen does. */
public class KeyPickerDialog extends ContentDialog {
    private static final short MAX_WIDTH_DP = 680;
    private static final byte KEY_HEIGHT_DP = 42;
    private static final byte SPACE_KEY_WEIGHT = 4;
    private static final Binding[] WASD_KEYS = {Binding.KEY_W, Binding.KEY_D, Binding.KEY_S, Binding.KEY_A};
    private static final Binding[] ARROW_KEYS = {Binding.KEY_UP, Binding.KEY_RIGHT, Binding.KEY_DOWN, Binding.KEY_LEFT};
    private static final Binding[] MOUSE_MOVEMENTS = {Binding.MOUSE_MOVE_UP, Binding.MOUSE_MOVE_RIGHT, Binding.MOUSE_MOVE_DOWN, Binding.MOUSE_MOVE_LEFT};
    private static final Binding[] MOUSE_BUTTONS = {
        Binding.MOUSE_LEFT_BUTTON, Binding.MOUSE_RIGHT_BUTTON, Binding.MOUSE_MIDDLE_BUTTON, Binding.MOUSE_SCROLL_UP, Binding.MOUSE_SCROLL_DOWN
    };
    private static final Binding[][] KEYBOARD_ROWS = {
        {Binding.KEY_ESC, Binding.KEY_F1, Binding.KEY_F2, Binding.KEY_F3, Binding.KEY_F4, Binding.KEY_F5, Binding.KEY_F6, Binding.KEY_F7, Binding.KEY_F8, Binding.KEY_F9, Binding.KEY_F10, Binding.KEY_F11, Binding.KEY_F12},
        {Binding.KEY_1, Binding.KEY_2, Binding.KEY_3, Binding.KEY_4, Binding.KEY_5, Binding.KEY_6, Binding.KEY_7, Binding.KEY_8, Binding.KEY_9, Binding.KEY_0, Binding.KEY_MINUS, Binding.KEY_KP_ADD, Binding.KEY_BKSP},
        {Binding.KEY_TAB, Binding.KEY_Q, Binding.KEY_W, Binding.KEY_E, Binding.KEY_R, Binding.KEY_T, Binding.KEY_Y, Binding.KEY_U, Binding.KEY_I, Binding.KEY_O, Binding.KEY_P, Binding.KEY_BRACKET_LEFT, Binding.KEY_BRACKET_RIGHT},
        {Binding.KEY_CAPS_LOCK, Binding.KEY_A, Binding.KEY_S, Binding.KEY_D, Binding.KEY_F, Binding.KEY_G, Binding.KEY_H, Binding.KEY_J, Binding.KEY_K, Binding.KEY_L, Binding.KEY_SEMICOLON, Binding.KEY_APOSTROPHE, Binding.KEY_ENTER},
        {Binding.KEY_SHIFT_L, Binding.KEY_Z, Binding.KEY_X, Binding.KEY_C, Binding.KEY_V, Binding.KEY_B, Binding.KEY_N, Binding.KEY_M, Binding.KEY_COMMA, Binding.KEY_PERIOD, Binding.KEY_SLASH, Binding.KEY_UP, Binding.KEY_DEL},
        {Binding.KEY_CTRL_L, Binding.KEY_ALT_L, Binding.KEY_SPACE, Binding.KEY_HOME, Binding.KEY_END, Binding.KEY_PG_UP, Binding.KEY_PG_DOWN, Binding.KEY_LEFT, Binding.KEY_DOWN, Binding.KEY_RIGHT}
    };
    private final OnSelectListener onSelectListener;
    private final LinearLayout container;

    public interface OnSelectListener {
        void onSelect(ControlElement.Type type, Binding... bindings);
    }

    public KeyPickerDialog(Context context, OnSelectListener onSelectListener) {
        super(context, R.layout.key_picker_dialog);
        this.onSelectListener = onSelectListener;
        setTitle(R.string.choose_button);
        setIcon(R.drawable.icon_add);
        findViewById(R.id.BTConfirm).setVisibility(View.GONE);

        container = findViewById(R.id.LLKeys);
        int width = Math.min((int)(AppUtils.getScreenWidth() * 0.85f), (int)UnitUtils.dpToPx(MAX_WIDTH_DP));
        findViewById(R.id.SVKeys).getLayoutParams().width = width;

        addTitle(R.string.mouse_and_movement);
        LinearLayout row = addRow();
        for (Binding binding : MOUSE_BUTTONS) addKey(row, binding, 1);
        row = addRow();
        addKey(row, context.getString(R.string.pad_wasd), 1, ControlElement.Type.STICK, WASD_KEYS);
        addKey(row, context.getString(R.string.pad_arrows), 1, ControlElement.Type.D_PAD, ARROW_KEYS);
        addKey(row, context.getString(R.string.pad_mouse), 1, ControlElement.Type.TRACKPAD, MOUSE_MOVEMENTS);

        addTitle(R.string.keyboard);
        for (Binding[] bindings : KEYBOARD_ROWS) {
            row = addRow();
            for (Binding binding : bindings) addKey(row, binding, binding == Binding.KEY_SPACE ? SPACE_KEY_WEIGHT : 1);
        }
    }

    private void addTitle(int textResId) {
        TextView title = new TextView(getContext());
        title.setText(textResId);
        title.setPadding(0, (int)UnitUtils.dpToPx(4), 0, (int)UnitUtils.dpToPx(2));
        container.addView(title);
    }

    private LinearLayout addRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        container.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void addKey(LinearLayout row, Binding binding, int weight) {
        addKey(row, binding.getLabel(getContext()), weight, ControlElement.Type.BUTTON, binding);
    }

    private void addKey(LinearLayout row, String label, int weight, ControlElement.Type type, Binding... bindings) {
        TextView key = new TextView(getContext());
        key.setText(label);
        key.setTextColor(0xffffffff);
        key.setTextSize(14);
        key.setSingleLine();
        key.setGravity(Gravity.CENTER);
        key.setBackgroundResource(R.drawable.button_neutral);
        key.setPadding(0, 0, 0, 0);
        key.setOnClickListener((v) -> {
            dismiss();
            onSelectListener.onSelect(type, bindings);
        });

        int margin = (int)UnitUtils.dpToPx(1);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, (int)UnitUtils.dpToPx(KEY_HEIGHT_DP), weight);
        params.setMargins(margin, margin, margin, margin);
        row.addView(key, params);
    }
}
