package com.osfans.mcpdict.wordlist;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.cursoradapter.widget.CursorAdapter;

import com.osfans.mcpdict.R;

/**
 * 詞表左下角「輸入或選擇語言」的專用 adapter。
 * 行為對齊主頁 LanguageAdapter，但查詢來源是 worddict.db，
 * 並由 WordDB.getLanguageCursor() 提供繁簡／地點匹配。
 */
public class WordLanguageAdapter extends CursorAdapter {

    public WordLanguageAdapter(Context context) {
        super(context, null, true);
    }

    @Override
    public View newView(Context context, Cursor cursor, ViewGroup parent) {
        return LayoutInflater.from(context).inflate(R.layout.spinner_item, parent, false);
    }

    @Override
    public void bindView(View view, Context context, Cursor cursor) {
        String language = convertToString(cursor).toString();
        TextView tv = (TextView) view;
        tv.setText(language);

        String label = WordDB.getLabelByLanguage(language);
        if (label == null || label.isEmpty()) label = language;
        tv.setBackgroundColor(WordDB.getColor(label));
        tv.setTextColor(Color.WHITE);
    }

    @Override
    public Cursor runQueryOnBackgroundThread(CharSequence constraint) {
        return WordDB.getLanguageCursor(constraint, true);
    }

    @Override
    public CharSequence convertToString(Cursor cursor) {
        return cursor.getString(0);
    }
}
