package com.winlator.core;

import android.app.Activity;
import android.app.Dialog;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Chronometer;
import android.widget.TextView;

import com.winlator.R;

public class PreloaderDialog {
    private final Activity activity;
    private Dialog dialog;

    public PreloaderDialog(Activity activity) {
        this.activity = activity;
    }

    private void create() {
        if (dialog != null) return;
        dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setContentView(R.layout.preloader_dialog);

        Window window = dialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    /** Changes only the text if the dialog is already visible. */
    public synchronized void show(int textResId) {
        if (dialog == null) create();
        ((TextView)dialog.findViewById(R.id.TextView)).setText(textResId);
        if (!isShowing()) dialog.show();
    }

    /** Shows how long the user has been waiting. */
    public synchronized void startTimer() {
        if (dialog == null) create();
        Chronometer chronometer = dialog.findViewById(R.id.Chronometer);
        chronometer.setBase(SystemClock.elapsedRealtime());
        chronometer.setVisibility(View.VISIBLE);
        chronometer.start();
    }

    /** Shows a second, smaller text below the first one, or hides it if the id is 0. */
    public synchronized void setHint(int textResId) {
        if (dialog == null) create();
        TextView hint = dialog.findViewById(R.id.TVHint);
        if (textResId != 0) hint.setText(textResId);
        hint.setVisibility(textResId != 0 ? View.VISIBLE : View.GONE);
    }

    /** Shows a button with which the user can copy information about the start. */
    public synchronized void setOnCopyReportCallback(Runnable callback) {
        if (dialog == null) create();
        View button = dialog.findViewById(R.id.BTCopyReport);
        button.setOnClickListener((v) -> callback.run());
        button.setVisibility(View.VISIBLE);
    }

    /** Lets the user close the dialog with the back button. */
    public synchronized void setOnCancelCallback(Runnable callback) {
        if (dialog == null) create();
        dialog.setCancelable(callback != null);
        dialog.setOnCancelListener(callback != null ? (d) -> callback.run() : null);
    }

    public void showOnUiThread(final int textResId) {
        activity.runOnUiThread(() -> show(textResId));
    }

    public synchronized void close() {
        try {
            if (dialog != null) {
                dialog.dismiss();
            }
        }
        catch (Exception e) {}
    }

    public void closeOnUiThread() {
        activity.runOnUiThread(this::close);
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }
}
