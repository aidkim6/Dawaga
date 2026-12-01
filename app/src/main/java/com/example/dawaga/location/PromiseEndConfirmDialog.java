package com.example.dawaga.location;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.example.dawaga.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class PromiseEndConfirmDialog extends DialogFragment {
    public static final String TAG = "promise_end_confirm";

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_promise_end_confirm, null);
        return new MaterialAlertDialogBuilder(requireContext())
                .setBackground(requireContext().getDrawable(R.drawable.bg_promise_dialog))
                .setView(content)
                .setNegativeButton("취소", null)
                .setPositiveButton("홈으로 돌아가기", (dialog, which) ->
                        getParentFragmentManager().setFragmentResult(TAG, Bundle.EMPTY))
                .create();
    }

    @Override
    public void onStart() {
        super.onStart();
        AlertDialog dialog = (AlertDialog) requireDialog();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setTextColor(requireContext().getColor(R.color.text_secondary));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(requireContext().getColor(R.color.promise_picker_accent));
    }
}
