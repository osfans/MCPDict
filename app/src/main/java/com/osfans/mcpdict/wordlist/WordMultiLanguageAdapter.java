package com.osfans.mcpdict.wordlist;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;

import androidx.cursoradapter.widget.CursorAdapter;

import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.Pref;

import java.util.Set;

/** 自選語言編輯器只列出詞表資料庫實際存在的語言點。 */
public class WordMultiLanguageAdapter extends CursorAdapter {
    private View.OnClickListener onClick;
    public WordMultiLanguageAdapter(Context context){ super(context,null,true); }
    @Override public View newView(Context context, Cursor cursor, ViewGroup parent){
        return LayoutInflater.from(context).inflate(R.layout.spinner_item,parent,false);
    }
    @Override public void bindView(View view, Context context, Cursor cursor){
        String language=convertToString(cursor).toString(); Set<String> set=WordPrefs.getCurrentLanguages();
        CheckedTextView tv=(CheckedTextView)view; tv.setText(language); tv.setChecked(set.contains(language));
        String label=WordDB.getLabelByLanguage(language); if(label==null || label.isEmpty()) label=language;
        tv.setBackgroundColor(WordDB.getColor(label)); tv.setTextColor(Color.WHITE);
    }
    @Override public CharSequence convertToString(Cursor cursor){ return cursor.getString(0); }
    @Override public Cursor runQueryOnBackgroundThread(CharSequence constraint){ return WordDB.getLanguageCursor(constraint); }
    public void setOnItemClickListener(View.OnClickListener listener){ onClick=listener; }
    @Override public View getView(int position, View convertView, ViewGroup parent){
        View v=super.getView(position,convertView,parent); v.setTag(position);
        v.setOnClickListener(x->{ if(onClick!=null)onClick.onClick(x); notifyDataSetChanged(); }); return v;
    }
}
