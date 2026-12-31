package com.osfans.mcpdict.wordlist;

import android.graphics.Color;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.custom.CustomSchemes;
import java.util.*;

/** Read-only word result settings. All membership edits go through the word scheme store. */
public final class WordPrefs {
    private WordPrefs() {}

    public static Set<String> getCurrentLanguages() {
        Set<String> names = new LinkedHashSet<>();
        for (CustomSchemes.Entry entry : CustomSchemes.WORDS.current().entries) names.add(entry.language());
        return names;
    }

    public static Map<String,Integer> resultColors() {
        if (!Pref.getBool(R.string.word_scheme_colors, false)
                || Pref.getInt(R.string.pref_key_word_filter, 0) != 3) return Collections.emptyMap();
        Map<String,Integer> colors = new HashMap<>();
        for (CustomSchemes.DisplayEntry entry : CustomSchemes.WORDS.visibleEntries()) {
            if (!entry.color().isEmpty()) colors.put(entry.label(), Color.parseColor(entry.color()));
        }
        return colors;
    }
}
