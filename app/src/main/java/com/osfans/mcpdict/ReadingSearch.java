package com.osfans.mcpdict;

import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;

import com.osfans.mcpdict.Orth.BaiSha;
import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.Util.Pref;

import java.util.regex.Matcher;

/** Query strings are editable in the dictionary; keep spelling codes separate from IPA analysis. */
public final class ReadingSearch {
    private ReadingSearch() {}

    private static String syllable(String label, String sound) {
        Matcher code = Orthography.mPattern.matcher(sound);
        if (code.matches()) return code.group(1);
        if (label.equals(DB.VI)) return sound.replaceFirst("[frxsj]$", "");
        if (label.equals(DB.GY)) return sound.replaceFirst("[qXxhHd]$", "");
        return PhoneticParts.parse(sound).toneless;
    }

    public static void bind(MainActivity activity, Menu menu, String label, String raw, Runnable show) {
        String sound = label.equals(DB.BA) ? BaiSha.display(raw.replaceAll("\\([^()]*?\\)$", "").trim())
                : raw.replaceAll("\\([^()]*?\\)", "").replaceAll("[/〚].*$", "").replace("*", "").trim();
        add(activity, menu, label, R.id.menu_item_search_homophone, R.string.search_homophone, sound, sound);
        String base = syllable(label, sound);
        add(activity, menu, label, R.id.menu_item_search_syllable, R.string.search_syllable, base, base);
        // Reading an original table's explicit boundaries can involve a few thousand entries.
        activity.mExecutorService.execute(() -> {
            HomophoneTable.Parts parsed = null;
            try {
                parsed = DB.readingParts(label, raw);
            } catch (RuntimeException error) {
                Log.w("ReadingSearch", "Cannot split reading for " + label, error);
            }
            HomophoneTable.Parts parts = parsed;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                String rime = parts == null ? "" : parts.rime();
                String initial = parts == null ? "" : parts.initial();
                add(activity, menu, label, R.id.menu_item_search_rime, R.string.search_rime, rime, "*" + rime);
                add(activity, menu, label, R.id.menu_item_search_initial, R.string.search_initial, initial, initial + "*");
                show.run();
            });
        });
    }

    private static void add(MainActivity activity, Menu menu, String label, int id, int title,
                            String part, String query) {
        MenuItem item = menu.findItem(id);
        if (part.isBlank()) {
            item.setVisible(false);
            return;
        }
        item.setTitle(Pref.getString(title, part));
        item.setOnMenuItemClickListener(selected -> {
            activity.searchReading(query, label);
            return true;
        });
    }
}
