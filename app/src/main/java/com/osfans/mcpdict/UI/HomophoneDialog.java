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
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.SubscriptSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.FontUtil;

import com.osfans.mcpdict.Util.ExcelWorkbook;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public class HomophoneDialog extends AppCompatDialogFragment {
    private static final String TAG = "Homophones";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<String> export = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(ExcelWorkbook.MIME), this::save);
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
        list.setLongClickable(true);
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            Object adapter = list.getAdapter();
            if (!(adapter instanceof TableAdapter table)) return false;
            String text = table.rowText(position);
            return text != null && App.copyText(text);
        });
        TextView toggleRimes = control(context, R.string.homophone_collapse_rimes);
        TextView toggleSyllables = control(context, R.string.homophone_collapse_syllables);
        toggleRimes.setEnabled(false);
        toggleSyllables.setEnabled(false);
        Runnable updateControls = () -> {
            Object current = list.getAdapter();
            if (!(current instanceof TableAdapter table)) return;
            toggleRimes.setText(table.allRimesCollapsed()
                    ? R.string.homophone_expand_rimes : R.string.homophone_collapse_rimes);
            toggleSyllables.setText(table.allSyllablesCollapsed()
                    ? R.string.homophone_expand_syllables : R.string.homophone_collapse_syllables);
        };
        toggleRimes.setOnClickListener(v -> {
            Object current = list.getAdapter();
            if (current instanceof TableAdapter table) table.toggleAllRimes();
        });
        toggleSyllables.setOnClickListener(v -> {
            Object current = list.getAdapter();
            if (current instanceof TableAdapter table) table.toggleAllSyllables();
        });
        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.addView(toggleRimes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        toolbar.addView(toggleSyllables, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(toolbar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        list.setOnItemClickListener((parent, view, position, id) -> {
            Object current = list.getAdapter();
            if (current instanceof TableAdapter table) table.toggle(position);
        });
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getString(R.string.homophone_title, language))
                .setView(root)
                .setNeutralButton(R.string.save_xlsx, null)
                .setPositiveButton(R.string.ok, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            Button button = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
            button.setEnabled(rows != null && !rows.isEmpty());
            button.setOnClickListener(v -> export.launch(label + "同音字表.xlsx"));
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
                    TableAdapter adapter = new TableAdapter(label, result, color);
                    adapter.setOnStateChanged(updateControls);
                    list.setAdapter(adapter);
                    toggleRimes.setEnabled(true);
                    toggleSyllables.setEnabled(true);
                    updateControls.run();
                    if (dialog.isShowing()) dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setEnabled(true);
                });
            } catch (RuntimeException e) {
                Log.e(TAG, "Cannot read table", e);
                main.post(() -> status.setText(R.string.homophone_load_error));
            }
        }, "homophone-load").start();
        return dialog;
    }

    private static TextView control(Context context, int text) {
        TextView view = new TextView(context);
        view.setGravity(Gravity.CENTER);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        int pad = Math.round(8 * context.getResources().getDisplayMetrics().density);
        view.setPadding(pad, pad, pad, pad);
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        view.setBackgroundResource(ripple.resourceId);
        return view;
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
        String language = requireArguments().getString(DB.LANGUAGE,label);
        List<Row> current = rows;
        new Thread(() -> {
            int message = R.string.homophone_saved;
            try {
                // The system picker can recreate the dialog before delivering its result.
                List<Row> data = current == null ? DB.homophones(label) : current;
                if (data.isEmpty()) throw new IOException("Empty table");
                OutputStream stream = context.getContentResolver().openOutputStream(uri, "wt");
                if (stream == null) throw new IOException("Cannot open document");
                try (stream) {
                    HomophoneTable.writeExcel(data,language,stream);
                }
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "Cannot export table", e);
                message = R.string.homophone_save_failed;
            }
            int result = message;
            main.post(() -> Toast.makeText(context, result, Toast.LENGTH_SHORT).show());
        }, "homophone-export").start();
    }

    // Adjacent characters share caret positions. Use the glyph under the finger, not the
    // first span touching the nearest caret (which can be the preceding character).
    private static final LinkMovementMethod CHARACTER_LINKS = new LinkMovementMethod() {
        @Override public boolean onTouchEvent(TextView view, Spannable text, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_CANCEL) {
                Selection.removeSelection(text);
                return false;
            }
            if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_UP) return false;
            Layout layout = view.getLayout();
            float x = event.getX() - view.getTotalPaddingLeft() + view.getScrollX();
            int y = (int) event.getY() - view.getTotalPaddingTop() + view.getScrollY();
            int line = layout.getLineForVertical(y);
            int pressed = Selection.getSelectionStart(text);
            Selection.removeSelection(text);
            if (y < 0 || y >= layout.getHeight() || x < layout.getLineLeft(line)
                    || x >= layout.getLineRight(line)) return false;
            int offset = layout.getOffsetForHorizontal(line, x);
            if (offset > layout.getLineStart(line) && layout.getPrimaryHorizontal(offset) > x) offset--;
            if (offset >= text.length()) return false;
            ClickableSpan[] links = text.getSpans(offset, offset + 1, ClickableSpan.class);
            if (links.length == 0) return false;
            int start = text.getSpanStart(links[0]);
            if (action == MotionEvent.ACTION_DOWN) {
                Selection.setSelection(text, start, text.getSpanEnd(links[0]));
            } else if (pressed == start) {
                links[0].onClick(view);
            }
            return true;
        }
    };

    public static class TableAdapter extends BaseAdapter {
        private final Consumer<String> onCharacter;
        private final List<Row> rows;
        private final boolean byInitial;
        private final int color;
        private final Map<String, String> toneLabels = new HashMap<>();
        private final String label;
        private final boolean collapsible;
        private final List<Integer> visible = new ArrayList<>();
        private final Set<Integer> collapsedRimes = new HashSet<>();
        private final Set<Integer> collapsedSyllables = new HashSet<>();
        private Runnable onStateChanged = () -> {};

        TableAdapter(String label, List<Row> rows, int color) {
            this(label, rows, color, null);
        }

        public TableAdapter(String label, List<Row> rows, int color, Consumer<String> onCharacter) {
            this.onCharacter = onCharacter;
            this.label = label;
            this.rows = rows;
            this.byInitial = !rows.isEmpty() && rows.get(0).initialHeading();
            this.color = color;
            this.collapsible = onCharacter == null;
            rebuildVisible();
        }

        public void setOnStateChanged(Runnable listener) {
            onStateChanged = listener == null ? () -> {} : listener;
        }

        private void rebuildVisible() {
            visible.clear();
            boolean hidden = false;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).heading()) {
                    visible.add(i);
                    hidden = collapsible && collapsedRimes.contains(i);
                } else if (!hidden) {
                    visible.add(i);
                }
            }
        }

        private void changed() {
            rebuildVisible();
            notifyDataSetChanged();
            onStateChanged.run();
        }

        public boolean allRimesCollapsed() {
            boolean any = false;
            for (int i = 0; i < rows.size(); i++) {
                if (!rows.get(i).heading()) continue;
                any = true;
                if (!collapsedRimes.contains(i)) return false;
            }
            return any;
        }

        public boolean allSyllablesCollapsed() {
            boolean any = false;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).heading()) continue;
                any = true;
                if (!collapsedSyllables.contains(i)) return false;
            }
            return any;
        }

        public void toggleAllRimes() {
            boolean collapse = !allRimesCollapsed();
            collapsedRimes.clear();
            if (collapse) {
                for (int i = 0; i < rows.size(); i++) {
                    if (rows.get(i).heading()) collapsedRimes.add(i);
                }
            }
            changed();
        }

        public void toggleAllSyllables() {
            boolean expand = allSyllablesCollapsed();
            collapsedSyllables.clear();
            if (expand) {
                collapsedRimes.clear();
            } else {
                for (int i = 0; i < rows.size(); i++) {
                    if (!rows.get(i).heading()) collapsedSyllables.add(i);
                }
            }
            changed();
        }

        public void toggle(int position) {
            if (!collapsible || position < 0 || position >= visible.size()) return;
            int index = visible.get(position);
            Set<Integer> state = rows.get(index).heading() ? collapsedRimes : collapsedSyllables;
            if (!state.add(index)) state.remove(index);
            changed();
        }

        @Override public int getCount() { return visible.size(); }
        @Override public Row getItem(int position) { return rows.get(visible.get(position)); }
        @Override public long getItemId(int position) { return visible.get(position); }

        private String tone(String code) {
            if (code.isEmpty()) return "";
            return toneLabels.computeIfAbsent(code, key -> {
                String value = Orthography.formatTone("", key, label);
                return "[" + (value.isEmpty() ? key : value) + "]";
            });
        }

        private String syllable(Row row) {
            String initial = row.initial(), rime = row.rime();
            if (initial == null || initial.equals("∅")) return rime == null ? "" : rime;
            if (rime == null || rime.isEmpty()) return initial;
            String[] initials = initial.split("/", -1);
            String[] rimes = rime.split("/", -1);
            if (initials.length == 1 && rimes.length == 1) return initial + rime;
            if (initials.length == rimes.length) {
                StringBuilder result = new StringBuilder();
                for (int i = 0; i < initials.length; i++) {
                    if (i > 0) result.append('/');
                    result.append(initials[i]).append(rimes[i]);
                }
                return result.toString();
            }
            if (initials.length > 1) {
                StringBuilder result = new StringBuilder();
                for (int i = 0; i < initials.length; i++) {
                    if (i > 0) result.append('/');
                    result.append(initials[i]).append(rime);
                }
                return result.toString();
            }
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < rimes.length; i++) {
                if (i > 0) result.append('/');
                result.append(initial).append(rimes[i]);
            }
            return result.toString();
        }

        /** Copyable text: full syllable followed by tone groups and their characters. */
        public String rowText(int position) {
            Row row = getItem(position);
            if (row.heading()) return null;
            StringBuilder text = new StringBuilder(syllable(row));
            boolean first = true;
            for (Map.Entry<String, List<Run>> group : row.tones().entrySet()) {
                text.append(first ? '\t' : '　');
                first = false;
                String tag = tone(group.getKey());
                if (!tag.isEmpty()) text.append(tag);
                for (Run run : group.getValue()) {
                    text.append(run.character());
                    if (!run.note().isEmpty()) {
                        text.append('{').append(run.note().replace('~', '～')).append('}');
                    }
                }
            }
            return text.toString();
        }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View view = recycled == null ? LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.homophone_row, parent, false) : recycled;
            TextView sound = view.findViewById(R.id.homophone_sound);
            TextView chars = view.findViewById(R.id.homophone_chars);
            ImageView toggle = view.findViewById(R.id.homophone_toggle);
            int index = visible.get(position);
            Row row = rows.get(index);
            int size = row.heading() ? R.dimen.full_table_heading_size : R.dimen.full_table_text_size;
            chars.setTextSize(TypedValue.COMPLEX_UNIT_PX, chars.getResources().getDimension(size));
            if (row.heading()) {
                boolean collapsed = collapsible && collapsedRimes.contains(index);
                toggle.setVisibility(collapsible ? View.VISIBLE : View.GONE);
                toggle.setRotation(collapsed ? -90 : 0);
                sound.setVisibility(View.GONE);
                chars.setTypeface(FontUtil.getIPATypeface(), Typeface.BOLD);
                chars.setText(row.title());
                view.setBackgroundColor(ColorUtils.setAlphaComponent(color, 16));
                return view;
            }
            boolean collapsed = collapsible && collapsedSyllables.contains(index);
            toggle.setVisibility(View.GONE);
            view.setBackgroundColor(Color.TRANSPARENT);
            if (collapsed) {
                sound.setVisibility(View.GONE);
                chars.setTypeface(FontUtil.getIPATypeface());
                chars.setText(syllable(row));
                return view;
            }
            sound.setVisibility(View.VISIBLE);
            sound.setTypeface(FontUtil.getIPATypeface());
            sound.setText(byInitial ? row.rime() : row.initial());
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
                    int offset = text.length();
                    text.append(run.character());
                    if (onCharacter != null) {
                        text.setSpan(new ClickableSpan() {
                            @Override public void onClick(@NonNull View widget) {
                                onCharacter.accept(run.headword());
                            }
                            @Override public void updateDrawState(@NonNull TextPaint paint) {
                                // Leave dense homophone rows in the dictionary's regular type.
                            }
                        }, offset, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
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
            if (onCharacter != null) chars.setMovementMethod(CHARACTER_LINKS);
            chars.setText(text);
            return view;
        }
    }
}
