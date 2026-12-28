package com.winlator.contentdialog;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.StartReport;

/** Shows why a program has not started, so that the user can send it as a text or as a screenshot. */
public class StartFailedDialog extends ContentDialog {
    /** In a profile like the Secure Folder of Samsung it can be the device that does not let the app start programs. */
    public StartFailedDialog(Activity activity, boolean profileBlocked, String report) {
        super(activity, R.layout.start_failed_dialog);
        setCancelable(false);
        setTitle(R.string.start_failed);
        setIcon(R.drawable.content_dialog_type_alert);
        if (profileBlocked) ((TextView)findViewById(R.id.TVStartFailed)).setText(R.string.start_failed_profile_message);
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
