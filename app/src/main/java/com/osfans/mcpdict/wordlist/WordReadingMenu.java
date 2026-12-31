package com.osfans.mcpdict.wordlist;

import android.content.Context;
import android.database.Cursor;
import android.text.TextUtils;
import android.view.Menu;
import android.view.View;

import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.MenuCompat;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Favorite.FavoriteDialogs;
import com.osfans.mcpdict.UI.HomophoneDialog;
import com.osfans.mcpdict.custom.CustomSchemes;
import com.osfans.mcpdict.custom.LanguageGroupsDialog;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.ReadingSource;
import com.osfans.mcpdict.Util.FontUtil;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Copy one word or a language group from the current results. */
final class WordReadingMenu {
    private WordReadingMenu() {}

    private record Reading(String label, String ipa, String note) {
        static Reading from(Cursor cursor) {
            String ipa = WordPresentation.format("", cursor.getString(WordDB.COL_IPA), "", false);
            String note = WordPresentation.format("", "", cursor.getString(WordDB.COL_DEFINITION),
                    cursor.getString(WordDB.COL_NOTE), "", false, false);
            return new Reading(cursor.getString(WordDB.COL_LANG), ipa, note);
        }

        String annotated() {
            return note.isEmpty() ? ipa : ipa + "{" + note + "}";
        }
    }

    private static void addDetails(Menu menu, Context context, String lang, Consumer<String> showDetails) {
        String name = WordDB.getLanguageNameByLabel(lang);
        menu.add(R.id.lang, R.id.menu_item_goto_info, 0,
                context.getString(R.string.goto_info, TextUtils.isEmpty(name) ? lang : name))
                .setOnMenuItemClickListener(item -> {
                    showDetails.accept(lang);
                    return true;
                });
        if (!DB.isNotLang(lang)) {
            menu.add(R.id.lang, R.id.menu_item_homophone_view, 1, R.string.homophone_view)
                    .setOnMenuItemClickListener(item -> {
                        HomophoneDialog.open(context, TextUtils.isEmpty(name) ? lang : name, lang);
                        return true;
                    });
        }
        LanguageGroupsDialog.bind(menu.add(R.id.lang, R.id.menu_item_custom_language, 2, R.string.add_to_custom_language),
                context, CustomSchemes.WORDS, name);
    }

    static void showLanguage(View anchor, Cursor cursor, int start, boolean byLanguage,
                             Consumer<String> showDetails) {
        if (cursor.isClosed()) return;
        int saved = cursor.getPosition();
        String lang, word;
        StringBuilder group = new StringBuilder();
        // Labels start a contiguous group: one language, or one language within a headword.
        try {
            if (!cursor.moveToPosition(start)) return;
            lang = cursor.getString(WordDB.COL_LANG);
            word = cursor.getString(WordDB.COL_WORD);
            do {
                Reading row = Reading.from(cursor);
                if (!byLanguage && row.ipa.isEmpty()) continue;
                String head = byLanguage ? cursor.getString(WordDB.COL_WORD) : "";
                String line = (head + " " + row.annotated()).trim();
                if (!line.isEmpty()) group.append('\n').append(line);
            } while (cursor.moveToNext() && lang.equals(cursor.getString(WordDB.COL_LANG))
                    && (byLanguage || TextUtils.equals(word, cursor.getString(WordDB.COL_WORD))));
        } finally {
            cursor.moveToPosition(saved);
        }

        Context context = anchor.getContext();
        PopupMenu popup = new PopupMenu(context, anchor);
        Menu menu = popup.getMenu();
        addDetails(menu, context, lang, showDetails);
        if (group.length() > 0) {
            String title = byLanguage ? context.getString(R.string.word_copy_language_group)
                    : context.getString(R.string.word_copy_language_readings, word);
            String heading = (byLanguage ? "" : word + " ") + "[" + lang + "]";
            menu.add(R.id.lang, R.id.menu_item_copy_lang_all_readings, 3, title)
                    .setOnMenuItemClickListener(item -> App.copyText(heading + group));
        }
        FontUtil.setMenuTypeface(menu);
        popup.show();
    }

    static void showWord(View anchor, Cursor cursor, int position) {
        if (cursor.isClosed()) return;
        String word;
        Reading current;
        String raw, definition, sourceNote;
        List<Reading> matches = new ArrayList<>();
        // The index and the results share this cursor. Snapshot before opening the popup.
        int saved = cursor.getPosition();
        try {
            if (!cursor.moveToPosition(position)) return;
            word = cursor.getString(WordDB.COL_WORD);
            current = Reading.from(cursor);
            raw = cursor.getString(WordDB.COL_IPA);
            definition = cursor.getString(WordDB.COL_DEFINITION);
            sourceNote = cursor.getString(WordDB.COL_NOTE);
            for (cursor.moveToFirst(); !cursor.isAfterLast(); cursor.moveToNext()) {
                if (!TextUtils.equals(word, cursor.getString(WordDB.COL_WORD))) continue;
                Reading reading = Reading.from(cursor);
                if (!reading.ipa.isEmpty()) matches.add(reading);
            }
        } finally {
            cursor.moveToPosition(saved);
        }

        Context context = anchor.getContext();
        PopupMenu popup = new PopupMenu(context, anchor);
        Menu menu = popup.getMenu();
        MenuCompat.setGroupDividerEnabled(menu, true);
        String lang = current.label;
        if (!current.ipa.isEmpty()) {
            menu.add(R.id.reading, R.id.menu_item_copy_lang_current_reading, 0,
                    context.getString(R.string.word_copy_current_reading, word))
                    .setOnMenuItemClickListener(item ->
                            App.copyText(ReadingSource.forCopy(
                                    "[" + lang + "] " + word + " " + current.annotated(), true, lang)));
        }
        menu.add(R.id.hz, R.id.menu_item_copy_hz, 1, context.getString(R.string.word_copy_headword, word))
                .setOnMenuItemClickListener(item -> App.copyText(word));
        if (!matches.isEmpty()) {
            menu.add(R.id.hz, R.id.menu_item_copy_readings, 2,
                    context.getString(R.string.word_copy_all_readings, word))
                    .setOnMenuItemClickListener(item -> copyAll(word, matches));
        }
        menu.add(R.id.group_reading_favorite, R.id.menu_item_favorite, 3, R.string.memo_add_word)
                .setOnMenuItemClickListener(item -> {
                    FavoriteDialogs.addWord(context, word, lang, WordDB.getLanguageNameByLabel(lang),
                            raw, current.ipa(), definition, sourceNote);
                    return true;
                });
        FontUtil.setMenuTypeface(menu);
        popup.show();
    }

    private static boolean copyAll(String word, List<Reading> matches) {
        StringBuilder text = new StringBuilder(word).append("的讀音\n");
        StringBuilder html = new StringBuilder("<h2>").append(TextUtils.htmlEncode(word))
                .append("的讀音</h2><table><thead><tr><th>方言點</th><th>讀音</th><th>註釋</th></tr></thead><tbody>");
        Set<String> sources = new LinkedHashSet<>();
        String previous = "";
        for (Reading row : matches) {
            boolean first = !previous.equals(row.label);
            if (first) {
                text.append('[').append(row.label).append("] ");
                String source = WordDB.sourceForLabel(row.label);
                if (!source.isEmpty()) sources.add(source);
            }
            text.append(row.annotated()).append('\n');
            html.append("<tr><td>").append(first ? TextUtils.htmlEncode(row.label) : "")
                    .append("</td><td>").append(TextUtils.htmlEncode(row.ipa))
                    .append("</td><td>").append(TextUtils.htmlEncode(row.note)).append("</td></tr>");
            previous = row.label;
        }
        html.append("</tbody></table>");
        if (!sources.isEmpty()) {
            text.append("\n參考資料\n");
            html.append("<br><h2>參考資料</h2>");
            for (String source : sources) {
                text.append(source).append('\n');
                html.append(TextUtils.htmlEncode(source)).append("<br>");
            }
        }
        return App.copyHTML(text.toString().trim(), html.toString());
    }
}
