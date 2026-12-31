package com.osfans.mcpdict.Favorite;

import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Favorite.UserDB.Reading;
import com.osfans.mcpdict.Orth.DisplayHelper;
import com.osfans.mcpdict.Util.ReadingSource;
import com.osfans.mcpdict.wordlist.WordDB;
import com.osfans.mcpdict.wordlist.WordPresentation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** Compare the saved data, never the user's current pronunciation formatting or filters. */
final class MemoUpdates {
    private MemoUpdates() {}
    static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    record Table(boolean word, String label, String language, String version, String file) {}
    record Change(long id, String memo, Reading saved, String version, String oldSource,
                  Table table, String source, List<Reading> choices, String issue) {
        boolean available() { return !choices.isEmpty(); }
    }

    private static String clean(String text) { return text == null ? "" : text; }

    static Table snapshot(Reading r) {
        boolean word = r.kind().equals("word");
        if (r.label().isEmpty()) return new Table(word,"","","","");
        String version = word ? WordDB.field(r.label(),"版本") : DB.getFieldByLabel(r.label(),"版本");
        String file = word ? WordDB.field(r.label(),"文件名") : DB.getFieldByLabel(r.label(),"文件名");
        return new Table(word,r.label(),r.language(),clean(version),clean(file));
    }

    private static final class Catalog {
        final Map<String,Table> byLabel = new HashMap<>();
        final Map<String,Table> byName = new HashMap<>();
        final Map<String,Table> byFile = new HashMap<>();

        private static void index(Map<String,Table> map, String key, Table value) {
            if (!key.isEmpty() && !key.equals("/")) map.put(key,map.containsKey(key) ? null : value);
        }

        void add(Table entry) {
            index(byLabel,entry.label,entry);
            index(byName,entry.language,entry);
            index(byFile,entry.file,entry);
        }

        Catalog(boolean words) {
            if (words) {
                for (Map<String,String> row : WordDB.languageRows())
                    add(new Table(true,clean(row.get("簡稱")),clean(row.get("語言")),
                            clean(row.get("版本")),clean(row.get("文件名"))));
            } else {
                try (Cursor c = DB.memoTables()) {
                    while (c.moveToNext()) add(new Table(false,clean(c.getString(0)),clean(c.getString(1)),
                            clean(c.getString(2)),clean(c.getString(3))));
                }
            }
        }

        Table resolve(Reading saved, String file) {
            Table label = byLabel.get(saved.label());
            if (label != null && !saved.language().isEmpty() && saved.language().equals(label.language)) return label;
            Table name = byName.get(saved.language());
            Table filename = byFile.get(file);
            // Never substitute another language just because it now uses the old short label.
            if (name != null && filename != null && !name.equals(filename)) return null;
            return name != null ? name : filename;
        }
    }

    static Future<?> check(String onlyMemo, Consumer<Map<Long,Change>> callback) {
        return worker.submit(() -> {
            Map<Long,Change> changes = new LinkedHashMap<>();
            try {
                scan(onlyMemo,changes);
            } catch (RuntimeException error) {
                Log.e("MemoUpdates","Cannot inspect notebook",error);
            }
            if (!Thread.currentThread().isInterrupted()) main.post(() -> callback.accept(changes));
        });
    }

    private static void scan(String onlyMemo, Map<Long,Change> changes) {
        Map<Boolean,Catalog> catalogs = new HashMap<>();
        Map<Table,String> sources = new HashMap<>();
        String where = onlyMemo == null ? "" : " AND memo=?";
        try (Cursor c = UserDB.database().rawQuery(
                "SELECT id,memo,kind,head,label,language,raw,shown,definition,note,table_version,table_file,"
                + "original_source,source FROM memo_item WHERE kind IN ('reading','word')" + where,
                onlyMemo == null ? null : new String[]{onlyMemo})) {
            while (c.moveToNext()) {
                if (Thread.currentThread().isInterrupted()) return;
                long id = c.getLong(0);
                Reading saved = new Reading(c.getString(2),c.getString(3),c.getString(4),c.getString(5),
                        c.getString(6),c.getString(7),c.getString(8),c.getString(9));
                boolean word = saved.kind().equals("word");
                Table table = catalogs.computeIfAbsent(word,Catalog::new).resolve(saved,clean(c.getString(11)));
                List<Reading> choices = new ArrayList<>();
                String issue = "", source = "";
                try {
                    if (table == null) {
                        issue = "找不到唯一對應的語言，可能已更名或移除。已保留原記錄。";
                    } else {
                        source = sources.computeIfAbsent(table,t -> ReadingSource.lookup(t.word,t.label));
                        choices = candidates(table,saved);
                        if (choices.isEmpty()) issue = "目前的表中未找到此字詞，已保留原記錄。";
                        if (choices.size()==1 && same(saved,choices.get(0))
                                && (c.isNull(12) || source.equals(c.getString(12)))) continue;
                    }
                } catch (RuntimeException error) {
                    Log.w("MemoUpdates","Lookup failed for item " + id,error);
                    choices.clear();
                    issue = "目前無法核對這條資料，已保留原記錄。";
                }
                changes.put(id,new Change(id,c.getString(1),saved,clean(c.getString(10)),
                        clean(c.isNull(12) ? c.getString(13) : c.getString(12)),table,source,choices,issue));
            }
        }
    }

    private static boolean same(Reading a, Reading b) {
        return a.label().equals(b.label()) && a.language().equals(b.language()) && sameContent(a,b);
    }

    private static boolean sameContent(Reading a, Reading b) {
        return a.raw().equals(b.raw()) && a.definition().equals(b.definition()) && a.note().equals(b.note());
    }

    private static List<Reading> candidates(Table table, Reading saved) {
        List<Reading> choices = new ArrayList<>();
        String head = saved.head();
        try (Cursor c = table.word ? WordDB.memoReadings(table.label,head) : DB.memoReadings(table.label,head)) {
            while (c.moveToNext()) {
                String raw = clean(c.getString(0));
                if (!table.word && raw.isEmpty()) continue;
                String definition = table.word ? clean(c.getString(1)) : "";
                String note = table.word ? clean(c.getString(2)) : DisplayHelper.formatJS(head,c.getString(1));
                Reading current = new Reading(saved.kind(),head,table.label,table.language,raw,"",definition,note);
                // Additional pronunciations do not invalidate the particular one that was saved.
                if (sameContent(saved,current)) {
                    choices.clear();
                    choices.add(current);
                    break;
                }
                if (!choices.contains(current)) choices.add(current);
            }
        }
        return choices;
    }

    private static Reading formatted(Reading r) {
        String shown = r.kind().equals("word") ? WordPresentation.format("",r.raw(),"",false)
                : DisplayHelper.getIPA(r.label(),r.raw()).toString();
        return new Reading(r.kind(),r.head(),r.label(),r.language(),r.raw(),shown,r.definition(),r.note());
    }

    private static String describe(Reading r) {
        StringBuilder text = new StringBuilder("[" + r.label() + "] " + r.language() + "　" + r.head() + " " + r.shown());
        if (!r.raw().isEmpty() && !r.raw().equals(r.shown())) text.append("\n原始讀音　").append(r.raw());
        if (!r.definition().isEmpty()) text.append("\n釋義　").append(r.definition());
        if (!r.note().isEmpty()) text.append("\n原注　").append(r.note());
        return text.toString();
    }

    static void compare(Context context, Change change, Runnable changed) {
        LinearLayout body = FavoriteDialogs.box(context);
        String version = change.version.isEmpty() ? "版本未記錄" : change.version;
        FavoriteDialogs.line(body,"收錄時　" + version,14).setAlpha(.7f);
        FavoriteDialogs.line(body,describe(change.saved),16);
        if (!change.oldSource.isEmpty()) FavoriteDialogs.line(body,"來源　" + change.oldSource,14);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(body);
        AlertDialog.Builder builder = new AlertDialog.Builder(context).setTitle("核對資料")
                .setView(scroll).setNegativeButton("保留原記錄",null);
        if (!change.available()) {
            FavoriteDialogs.line(body,change.issue,15);
            builder.show();
            return;
        }
        FavoriteDialogs.line(body,"\n現行資料　" + change.table.version,14).setAlpha(.7f);
        List<Reading> choices = new ArrayList<>();
        for (Reading r : change.choices) choices.add(formatted(r));
        RadioGroup group = new RadioGroup(context);
        if (choices.size()==1) {
            FavoriteDialogs.line(body,describe(choices.get(0)),16);
        } else {
            FavoriteDialogs.line(body,"有多條資料，請選擇要改用的讀音或義項。",14);
            body.addView(group,-1,-2);
            for (Reading r : choices) {
                RadioButton option = new RadioButton(context);
                option.setId(View.generateViewId());
                option.setText(describe(r));
                group.addView(option,-1,-2);
            }
        }
        if (!change.source.isEmpty() || !change.oldSource.isEmpty())
            FavoriteDialogs.line(body,"來源　" + (change.source.isEmpty() ? "未提供" : change.source),14);
        FavoriteDialogs.line(body,"只更新這一條，保留個人備註和自行編輯的來源。",14).setAlpha(.78f);
        AlertDialog dialog = builder.setPositiveButton("更新此條",null).show();
        View accept = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        accept.setEnabled(choices.size()==1);
        group.setOnCheckedChangeListener((g,checked) -> accept.setEnabled(checked != View.NO_ID));
        accept.setOnClickListener(v -> {
            int index = choices.size()==1 ? 0 : group.indexOfChild(group.findViewById(group.getCheckedRadioButtonId()));
            if (index<0) return;
            if (!UserDB.accept(change,choices.get(index))) {
                Toast.makeText(context,"資料已變動或與其他條目重複，未覆蓋原記錄。",Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            changed.run();
        });
    }
}
