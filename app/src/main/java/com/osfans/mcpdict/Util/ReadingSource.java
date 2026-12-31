package com.osfans.mcpdict.Util;

import androidx.core.text.HtmlCompat;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.wordlist.WordDB;

/** Sources belong to a table. A character and a word table can share a label. */
public final class ReadingSource {
    private ReadingSource() {}

    public static String lookup(boolean word, String label) {
        if (label == null || label.isEmpty()) return "";
        String source = word ? WordDB.sourceForLabel(label) : DB.getFieldByLabel(label,"字表來源");
        if (source == null) return "";
        if (source.contains("<") || source.contains("&")) {
            source = HtmlCompat.fromHtml(source, HtmlCompat.FROM_HTML_MODE_COMPACT).toString();
        }
        source = source.trim();
        return source.equals("/") ? "" : source;
    }

    public static String forCopy(String text, boolean word, String label) {
        if (!Pref.getBool(R.string.pref_copy_source,false)) return text;
        String source = lookup(word,label);
        return source.isEmpty() ? text : text + "\n來源：" + source;
    }
}
