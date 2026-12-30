package com.osfans.mcpdict.UI;

import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.SubscriptSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDialogFragment;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.HomophoneTable;
import com.osfans.mcpdict.HomophoneTable.Row;
import com.osfans.mcpdict.HomophoneTable.Run;
import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class HomophoneDialog extends AppCompatDialogFragment {
    private static final String TAG = "Homophones";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<String> export = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/tab-separated-values"), this::save);
    private List<Row> rows;

    public static void open(Context context, String language, String label) {
        while (context instanceof ContextWrapper wrapper && !(context instanceof FragmentActivity))
            context = wrapper.getBaseContext();
        if (!(context instanceof FragmentActivity host)) return;
        FragmentManager manager = host.getSupportFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        HomophoneDialog dialog = new HomophoneDialog();
        Bundle args = new Bundle();
        args.putString(DB.LANGUAGE, language);
        args.putString(DB.LABEL, label);
        dialog.setArguments(args);
        dialog.show(manager, TAG);
    }

    @NonNull @Override public Dialog onCreateDialog(Bundle state) {
        Context context = requireContext();
        String language = requireArguments().getString(DB.LANGUAGE);
        String label = requireArguments().getString(DB.LABEL);
        ListView list = new ListView(context);
        list.setFastScrollEnabled(true);
        FrameLayout content = new FrameLayout(context);
        content.addView(list);
        TextView status = status(context, R.string.homophone_loading);
        int color = status.getCurrentTextColor();
        list.setDivider(new ColorDrawable(ColorUtils.setAlphaComponent(color, 32)));
        list.setDividerHeight(1);
        content.addView(status, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        list.setEmptyView(status);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getString(R.string.homophone_title, language))
                .setView(content)
                .setNeutralButton(R.string.wordlist_save_tsv, null)
                .setPositiveButton(R.string.ok, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            Button button = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
            button.setEnabled(rows != null && !rows.isEmpty());
            button.setOnClickListener(v -> export.launch(label + "同音字表.tsv"));
        });
        new Thread(() -> {
            try {
                List<Row> result = DB.homophones(label);
                main.post(() -> {
                    if (getDialog() != dialog) return;
                    if (result.isEmpty()) {
                        status.setText(R.string.homophone_empty);
                        return;
                    }
                    rows = result;
                    status.setVisibility(View.GONE);
                    list.setAdapter(new TableAdapter(label, result, color));
                    if (dialog.isShowing()) dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setEnabled(true);
                });
            } catch (RuntimeException e) {
                Log.e(TAG, "Cannot read table", e);
                main.post(() -> status.setText(R.string.homophone_load_error));
            }
        }, "homophone-load").start();
        return dialog;
    }

    private static TextView status(Context context, int message) {
        TextView text = new TextView(context);
        int pad = Math.round(16 * context.getResources().getDisplayMetrics().density);
        text.setPadding(pad, pad, pad, pad);
        text.setText(message);
        return text;
    }

    private void save(Uri uri) {
        if (uri == null) return;
        String label = requireArguments().getString(DB.LABEL);
        Context context = requireContext().getApplicationContext();
        List<Row> current = rows;
        new Thread(() -> {
            int message = R.string.homophone_saved;
            try {
                // The system picker can recreate the dialog before delivering its result.
                List<Row> data = current == null ? DB.homophones(label) : current;
                if (data.isEmpty()) throw new IOException("Empty table");
                OutputStream stream = context.getContentResolver().openOutputStream(uri, "wt");
                if (stream == null) throw new IOException("Cannot open document");
                try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                    HomophoneTable.writeTsv(data, writer);
                }
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "Cannot export table", e);
                message = R.string.homophone_save_failed;
            }
            int result = message;
            main.post(() -> Toast.makeText(context, result, Toast.LENGTH_SHORT).show());
        }, "homophone-export").start();
    }

    private static class TableAdapter extends BaseAdapter {
        private final List<Row> rows;
        private final int color;
        private final Map<String, String> toneLabels = new HashMap<>();
        private final String label;

        TableAdapter(String label, List<Row> rows, int color) {
            this.label = label;
            this.rows = rows;
            this.color = color;
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        private String tone(String code) {
            if (code.isEmpty()) return "";
            return toneLabels.computeIfAbsent(code, key -> {
                String value = Orthography.formatTone("", key, label);
                return "[" + (value.isEmpty() ? key : value) + "]";
            });
        }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View view = recycled == null ? LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.homophone_row, parent, false) : recycled;
            TextView sound = view.findViewById(R.id.homophone_sound);
            TextView chars = view.findViewById(R.id.homophone_chars);
            Row row = getItem(position);
            int size = row.heading() ? R.dimen.full_table_heading_size : R.dimen.full_table_text_size;
            chars.setTextSize(TypedValue.COMPLEX_UNIT_PX, chars.getResources().getDimension(size));
            if (row.heading()) {
                sound.setVisibility(View.GONE);
                chars.setTypeface(FontUtil.getIPATypeface(), Typeface.BOLD);
                chars.setText(row.rime());
                view.setBackgroundColor(ColorUtils.setAlphaComponent(color, 16));
                return view;
            }
            view.setBackgroundColor(Color.TRANSPARENT);
            sound.setVisibility(View.VISIBLE);
            sound.setTypeface(FontUtil.getIPATypeface());
            sound.setText(row.initial());
            FontUtil.setTypeface(chars);
            SpannableStringBuilder text = new SpannableStringBuilder();
            for (Map.Entry<String, List<Run>> group : row.tones().entrySet()) {
                if (text.length() > 0) text.append("　");
                String tag = tone(group.getKey());
                if (!tag.isEmpty()) {
                    int start = text.length();
                    text.append(tag);
                    text.setSpan(new RelativeSizeSpan(.85f), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    text.append('\u2060');
                }
                for (Run run : group.getValue()) {
                    text.append(run.character());
                    if (run.note().isEmpty()) continue;
                    text.append('\u2060');
                    int start = text.length();
                    text.append(run.note().replace('~', '～'));
                    text.setSpan(new RelativeSizeSpan(.625f), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    text.setSpan(new SubscriptSpan(), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    text.setSpan(new ForegroundColorSpan(ColorUtils.setAlphaComponent(color, 156)),
                            start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            chars.setText(text);
            return view;
        }
    }
}
