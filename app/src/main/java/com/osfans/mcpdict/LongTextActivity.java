package com.osfans.mcpdict;

import android.database.Cursor;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ClickableSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Toast;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.osfans.mcpdict.Favorite.UserDB;
import com.osfans.mcpdict.Orth.DisplayHelper;
import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.Pref;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class LongTextActivity extends AppCompatActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private int generation;
    private AutoCompleteTextView language;
    private NativeLanguageAdapter languages;
    private EditText input;
    private TextView result, status;
    private Button go, copy;
    private View clearLanguage;
    private int toneCategory, toneValue;
    private Source cache;
    private boolean settingName;
    private ScrollView scroll;
    private Bundle selections = new Bundle();

    @Override protected void onCreate(Bundle state) {
        App.setLocale();
        App.setActivityTheme(this);
        super.onCreate(state);
        setContentView(R.layout.activity_long_text);
        Toolbar toolbar = findViewById(R.id.long_text_toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> finish());

        language = findViewById(R.id.long_text_language);
        input = findViewById(R.id.long_text_input);
        go = findViewById(R.id.long_text_go);
        copy = findViewById(R.id.long_text_copy);
        Spinner category = findViewById(R.id.long_text_tone_category);
        Spinner tone = findViewById(R.id.long_text_tone);
        TextView categoryLabel = findViewById(R.id.long_text_tone_category_label);
        TextView toneLabel = findViewById(R.id.long_text_tone_label);
        status = findViewById(R.id.long_text_status);
        scroll = findViewById(R.id.long_text_scroll);
        result = findViewById(R.id.long_text_result);
        for (TextView view : new TextView[]{language, input, go, status, result, copy, categoryLabel, toneLabel}) {
            FontUtil.setTypeface(view);
        }
        result.setMovementMethod(new PronunciationSpan.Movement());
        languages = new NativeLanguageAdapter(this) {
            @Override public Cursor runQueryOnBackgroundThread(CharSequence query) {
                ensureDatabase();
                return DB.longTextLanguages(query);
            }
        };
        language.setAdapter(languages);
        String current = Pref.getLanguage();
        if (!DB.HZ.equals(current)) language.setText(current, false);
        clearLanguage = findViewById(R.id.long_text_clear_language);
        clearLanguage.setVisibility(language.length() == 0 ? View.GONE : View.VISIBLE);
        clearLanguage.setOnClickListener(v -> {
            language.setText("", false);
            language.requestFocus();
            suggest(false);
            getSystemService(InputMethodManager.class).showSoftInput(language, 0);
        });
        findViewById(R.id.long_text_language_dropdown).setOnClickListener(v -> {
            if (language.isPopupShowing()) {
                language.dismissDropDown();
                return;
            }
            language.requestFocus();
            suggest(true);
        });
        language.setOnClickListener(v -> suggest(false));
        language.setOnItemClickListener((parent, view, position, id) -> {
            language.clearFocus();
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(language.getWindowToken(), 0);
        });
        language.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            annotate();
            return true;
        });
        go.setOnClickListener(v -> annotate());
        copy.setEnabled(false);
        copy.setOnClickListener(this::copyMenu);
        toneCategory = state == null ? Pref.getToneStyle(R.string.pref_key_tone_display)
                : state.getInt("toneCategory");
        toneValue = state == null ? Pref.getToneStyle(R.string.pref_key_tone_value_display)
                : state.getInt("toneValue");
        bindToneMenu(category, R.array.pref_entries_tone_display, toneCategory);
        bindToneMenu(tone, R.array.pref_entries_tone_value_display, toneValue);
        AdapterView.OnItemSelectedListener changeTone = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int nextCategory = category.getSelectedItemPosition();
                int nextValue = tone.getSelectedItemPosition();
                if (nextCategory == toneCategory && nextValue == toneValue) return;
                toneCategory = nextCategory;
                toneValue = nextValue;
                if (cache != null || pending != null) annotate();
            }

            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        category.setOnItemSelectedListener(changeTone);
        tone.setOnItemSelectedListener(changeTone);

        TextWatcher changed = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                clearLanguage.setVisibility(language.length() == 0 ? View.GONE : View.VISIBLE);
                if (settingName) return;
                copy.setEnabled(false);
                cache = null;
                if (pending == null && result.length() == 0 && status.getVisibility() == View.GONE) return;
                generation++;
                if (pending != null) pending.cancel(true);
                pending = null;
                go.setEnabled(true);
                selections.clear();
                result.setText("");
                showStatus(0);
            }
        };
        input.addTextChangedListener(changed);
        language.addTextChangedListener(changed);
    }

    private void bindToneMenu(Spinner spinner, int entries, int selected) {
        String[] labels = getResources().getStringArray(entries);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels) {
            @NonNull @Override public View getView(int position, View recycled, @NonNull ViewGroup parent) {
                TextView label = (TextView) super.getView(position, recycled, parent);
                // Keep the toolbar compact, with the full example in the dropdown.
                String option = labels[position];
                int separator = option.indexOf('：');
                label.setText(separator < 0 ? option : option.substring(0, separator));
                label.setTextSize(15);
                label.setPaddingRelative(0, 0, 0, 0);
                FontUtil.setTypeface(label);
                return label;
            }

            @Override public View getDropDownView(int position, View recycled, @NonNull ViewGroup parent) {
                TextView row = (TextView) super.getDropDownView(position, recycled, parent);
                FontUtil.setTypeface(row);
                return row;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected);
    }

    private synchronized void ensureDatabase() {
        UserDB.initialize(getApplicationContext());
        Orthography.initialize(getResources());
        DB.initialize(getApplicationContext());
    }

    private void suggest(boolean showAll) {
        // Browse without changing the selected language or invalidating its annotated text.
        String query = language.getText().toString();
        languages.getFilter().filter(showAll ? "" : query, count -> {
            if (count > 0 && language.isAttachedToWindow() && language.hasFocus()
                    && TextUtils.equals(query, language.getText())) language.showDropDown();
        });
    }

    private void showStatus(int message) {
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) status.setText(message);
    }

    private record Source(String name, String label, Map<String, List<DB.TextReading>> readings) {
        // Keep the underlying readings stable even when hiding tone values makes two look alike.
        Map<String, List<DB.TextReading>> format(int category, int value) {
            return Orthography.withToneDisplay(category, value, () -> {
                Map<String, String> sounds = new HashMap<>();
                Map<String, List<DB.TextReading>> formatted = new HashMap<>();
                for (Map.Entry<String, List<DB.TextReading>> row : readings.entrySet()) {
                    if (Thread.currentThread().isInterrupted()) break;
                    List<DB.TextReading> choices = new ArrayList<>();
                    for (DB.TextReading option : row.getValue()) {
                        String sound = sounds.computeIfAbsent(option.sound(), raw -> {
                            String shown = DisplayHelper.getIPA(label, raw).toString().replace('\n', ' ').trim();
                            return shown.isEmpty() ? raw : shown;
                        });
                        choices.add(new DB.TextReading(sound, option.note()));
                    }
                    formatted.put(row.getKey(), choices);
                }
                return formatted;
            });
        }
    }

    private Source load(String query, String original, int request) {
        String fullName, label;
        try (Cursor c = DB.longTextLanguages(query)) {
            if (c == null || !c.moveToFirst()) {
                languageError(request, R.string.long_text_not_found);
                return null;
            }
            fullName = c.getString(0);
            label = c.getString(2);
            int rank = c.getInt(3);
            if (c.moveToNext() && rank == c.getInt(3)) {
                languageError(request, R.string.long_text_ambiguous);
                return null;
            }
        }
        return new Source(fullName, label, DB.longTextReadings(label, original));
    }

    private void languageError(int request, int message) {
        runOnUiThread(() -> {
            if (!finishRequest(request)) return;
            showStatus(message);
            language.requestFocus();
            if (message == R.string.long_text_ambiguous) suggest(false);
        });
    }

    private void annotate() {
        String name = language.getText().toString().trim();
        String original = input.getText().toString();
        if (TextUtils.getTrimmedLength(original) == 0) {
            input.requestFocus();
            input.setError(getString(R.string.long_text_input));
            return;
        }
        if (name.isEmpty()) {
            language.requestFocus();
            language.setError(getString(R.string.long_text_language));
            return;
        }
        language.dismissDropDown();
        language.clearFocus();
        input.clearFocus();
        if (pending != null) pending.cancel(true);
        Source previous = cache;
        int category = toneCategory, value = toneValue;
        copy.setEnabled(false);
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
        go.setEnabled(false);
        showStatus(R.string.long_text_busy);
        int request = ++generation;
        pending = worker.submit(() -> {
            try {
                ensureDatabase();
                Source source = previous != null ? previous : load(name, original, request);
                if (source == null || Thread.currentThread().isInterrupted()) return;
                Map<String, List<DB.TextReading>> readings = source.format(category, value);
                runOnUiThread(() -> {
                    if (!finishRequest(request)) return;
                    cache = source;
                    if (!source.name().equals(name)) {
                        settingName = true;
                        language.setText(source.name(), false);
                        settingName = false;
                    }
                    render(original, readings);
                    copy.setEnabled(true);
                    if (previous == null) scroll.scrollTo(0, 0);
                });
            } catch (RuntimeException error) {
                Log.e("LongText", "Failed to load pronunciations", error);
                runOnUiThread(() -> {
                    if (finishRequest(request)) showStatus(R.string.long_text_error);
                });
            }
        });
    }

    private boolean finishRequest(int request) {
        if (request != generation || isFinishing() || isDestroyed()) return false;
        pending = null;
        go.setEnabled(true);
        return true;
    }

    private void render(String original, Map<String, List<DB.TextReading>> readings) {
        SpannableStringBuilder text = new SpannableStringBuilder(original);
        Paint sound = new Paint(result.getPaint());
        sound.setTextSize(result.getTextSize() * 2f / 3f);
        sound.setColor(result.getCurrentTextColor());
        int accent = getColor(R.color.accent);
        int available = result.getWidth() - result.getPaddingLeft() - result.getPaddingRight();
        if (available <= 0) available = getResources().getDisplayMetrics().widthPixels;
        boolean multiple = false;
        for (int start = 0, end; start < original.length(); start = end) {
            int cp = original.codePointAt(start);
            end = start + Character.charCount(cp);
            String hz = original.substring(start, end);
            List<DB.TextReading> options = readings.get(hz);
            if (options == null) continue;
            // Keep an ideographic variation selector with its base character.
            if (end < original.length()) {
                int next = original.codePointAt(end);
                if (Character.getType(next) == Character.NON_SPACING_MARK) end += Character.charCount(next);
            }
            String position = Integer.toString(start);
            PronunciationSpan span = new PronunciationSpan(original.substring(start, end), options,
                    selections.getInt(position, 0), result.getPaint(), sound, accent, available);
            text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (options.size() == 1) continue;
            multiple = true;
            text.setSpan(new ClickableSpan() {
                @Override public void onClick(@NonNull View widget) {
                    chooseReading(hz, position, span, options);
                }

                @Override public void updateDrawState(@NonNull TextPaint paint) {
                    // The span draws the underline under the character only.
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        result.setText(text, TextView.BufferType.SPANNABLE);
        showStatus(readings.isEmpty() ? R.string.long_text_no_readings :
                multiple ? R.string.long_text_choose : 0);
    }

    private void chooseReading(String hz, String position, PronunciationSpan span,
                               List<DB.TextReading> options) {
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            DB.TextReading option = options.get(i);
            labels[i] = option.sound() + (option.note().isEmpty() ? "" : "　" + option.note());
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_single_choice, labels) {
            @NonNull @Override public View getView(int index, View recycled, @NonNull ViewGroup parent) {
                TextView row = (TextView) super.getView(index, recycled, parent);
                FontUtil.setTypeface(row);
                row.setSingleLine(false);
                return row;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.long_text_pick, hz))
                .setSingleChoiceItems(adapter, span.selected, (d, index) -> {
                    selections.putInt(position, index);
                    span.selected = index;
                    result.invalidate();
                    d.dismiss();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void copyMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, R.string.long_text_copy_both, 0, R.string.long_text_copy_both);
        menu.getMenu().add(0, R.string.long_text_copy_sounds, 1, R.string.long_text_copy_sounds);
        menu.getMenu().add(0, R.string.long_text_copy_text, 2, R.string.long_text_copy_text);
        menu.setOnMenuItemClickListener(item -> {
            try {
                if (item.getItemId() == R.string.long_text_copy_text) return App.copyText(input.getText().toString());
                Export data = exportReadings((Spanned) result.getText(), item.getItemId() == R.string.long_text_copy_both);
                return data.html() == null ? App.copyText(data.plain()) : App.copyHTML(data.plain(), data.html());
            } catch (RuntimeException failure) {
                Toast.makeText(this, R.string.long_text_copy_failed, Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        menu.show();
    }

    record Export(String plain, String html) {}

    static Export exportReadings(Spanned text, boolean withText) {
        String original = text.toString();
        PronunciationSpan[] spans = text.getSpans(0, text.length(), PronunciationSpan.class);
        Arrays.sort(spans, Comparator.comparingInt(text::getSpanStart));
        StringBuilder plain = new StringBuilder();
        StringBuilder html = new StringBuilder("<div style=\"white-space:pre-wrap\">");
        int offset = 0;
        for (PronunciationSpan span : spans) {
            int start = text.getSpanStart(span);
            int end = text.getSpanEnd(span);
            String sound = span.selectedSound();
            plain.append(original, offset, start);
            if (withText) {
                plain.append(original, start, end).append('〔').append(sound).append('〕');
                html.append(TextUtils.htmlEncode(original.substring(offset, start)).replace("\n", "<br>"))
                        .append("<ruby>").append(TextUtils.htmlEncode(original.substring(start, end)))
                        .append("<rt>").append(TextUtils.htmlEncode(sound)).append("</rt></ruby>");
            } else {
                if (start == offset && start != 0) plain.append(' ');
                plain.append(sound);
            }
            offset = end;
        }
        plain.append(original, offset, text.length());
        if (!withText) return new Export(plain.toString(), null);
        html.append(TextUtils.htmlEncode(original.substring(offset, text.length())).replace("\n", "<br>"))
                .append("</div>");
        return new Export(plain.toString(), html.toString());
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("toneCategory", toneCategory);
        out.putInt("toneValue", toneValue);
        if (pending != null || result.length() > 0) out.putBundle("selectedReadings", new Bundle(selections));
    }

    @Override protected void onRestoreInstanceState(@NonNull Bundle state) {
        super.onRestoreInstanceState(state);
        Bundle saved = state.getBundle("selectedReadings");
        if (saved != null) {
            selections = saved;
            result.post(this::annotate);
        }
    }

    @Override protected void onDestroy() {
        generation++;
        worker.shutdownNow();
        languages.changeCursor(null);
        super.onDestroy();
    }
}
