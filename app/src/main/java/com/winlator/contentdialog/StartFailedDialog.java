package com.winlator.contentdialog;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.StringRes;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.StartReport;

/** Shows why a program has not started or has crashed, so that the user can send it as a text or as a screenshot. */
public class StartFailedDialog extends ContentDialog {
    public enum Reason {
        NOT_STARTED(R.string.start_failed, R.string.start_failed_message),
        /** In a profile like the Secure Folder of Samsung it can be the device that does not let the app start programs. */
        BLOCKED(R.string.start_failed, R.string.start_failed_profile_message),
        /** The program crashes every time while it starts. */
        CRASHED(R.string.program_crashed, R.string.program_crashed_message),
        /** The user has already used the program, so the app has not started it again by itself. */
        CRASHED_LATER(R.string.program_crashed, R.string.program_ended_message),
        /** The program has ended by itself at once. */
        ENDED(R.string.program_ended, R.string.program_ended_message);

        private final @StringRes int title;
        private final @StringRes int message;

        Reason(@StringRes int title, @StringRes int message) {
            this.title = title;
            this.message = message;
        }
    }

    public StartFailedDialog(Activity activity, Reason reason, String report) {
        super(activity, R.layout.start_failed_dialog);
        setCancelable(false);
        setTitle(reason.title);
        setIcon(R.drawable.content_dialog_type_alert);
        ((TextView)findViewById(R.id.TVStartFailed)).setText(reason.message);
        ((TextView)findViewById(R.id.TVReport)).setText(report);
        // Android would make the window too narrow for the three buttons.
        findViewById(R.id.LLContent).getLayoutParams().width = (int)(AppUtils.getScreenWidth() * 0.6f);

        ((Button)findViewById(R.id.BTConfirm)).setText(R.string.try_again);
        ((Button)findViewById(R.id.BTCancel)).setText(R.string.close);

        Button copyButton = findViewById(R.id.BTReset);
        copyButton.setText(R.string.copy_start_report);
        copyButton.setVisibility(View.VISIBLE);
        copyButton.setOnClickListener((v) -> StartReport.copyToClipboard(activity, report));
    }
}
