package com.winlator.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import com.winlator.R;
import com.winlator.contentdialog.KeyPickerDialog;
import com.winlator.core.AppUtils;
import com.winlator.inputcontrols.Binding;
import com.winlator.inputcontrols.ControlElement;

/** With it the user adds own buttons over the picture of the running game, and moves or changes them. */
public class ControlsEditorToolbar extends FrameLayout {
    private final InputControlsView inputControlsView;
    private final View changeButton;
    private final View removeButton;

    public ControlsEditorToolbar(Context context, InputControlsView inputControlsView, Runnable onDoneCallback) {
        super(context);
        this.inputControlsView = inputControlsView;
        LayoutInflater.from(context).inflate(R.layout.controls_editor_toolbar, this);

        changeButton = findViewById(R.id.BTChange);
        removeButton = findViewById(R.id.BTRemove);
        changeButton.setOnClickListener((v) -> new ControlElementSettings(context, inputControlsView).show(v));
        removeButton.setOnClickListener((v) -> inputControlsView.removeElement());
        findViewById(R.id.BTAdd).setOnClickListener((v) -> new KeyPickerDialog(context, this::addElement).show());
        findViewById(R.id.BTDone).setOnClickListener((v) -> onDoneCallback.run());
        AppUtils.makeMovable(findViewById(R.id.Toolbox), findViewById(R.id.BTMove));

        inputControlsView.setOnSelectionChangeListener(this::updateButtons);
        updateButtons();
    }

    private void addElement(ControlElement.Type type, Binding... bindings) {
        ControlElement element = new ControlElement(inputControlsView);
        element.setType(type);
        for (int i = 0; i < bindings.length; i++) element.setBindingAt(i, bindings[i]);
        inputControlsView.addElement(element);
    }

    private void updateButtons() {
        boolean selected = inputControlsView.getSelectedElement() != null;
        for (View button : new View[]{changeButton, removeButton}) {
            button.setEnabled(selected);
            button.setAlpha(selected ? 1.0f : 0.4f);
        }
    }
}
