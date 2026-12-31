package com.osfans.mcpdict.wordlist;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableString;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.util.AtomicFile;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import com.osfans.mcpdict.DB.CatalogEntry;
import com.osfans.mcpdict.DB.FILTER;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.OpenCC;
import com.osfans.mcpdict.Util.Pref;
import io.requery.android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Independent, read-only word database. All language metadata comes from its registry. */
public final class WordDB {
    public enum SearchField { HEADWORD, READING, DEFINITION }

    public static final int COL_WORD=0, COL_LANG=1, COL_IPA=2, COL_DEFINITION=3, COL_NOTE=4, COL_SPELLING=5;
    private static SQLiteDatabase database;
    private static final Map<String,Map<String,String>> info=new LinkedHashMap<>();
    private static final Map<String,String> labels=new HashMap<>();
    private static Set<String> infoColumns = Collections.emptySet();
    private static String notice="";
    private static String wordTable;
    private static final String LOCAL_SOURCE_URL = "word-source://local";
    private WordDB() {}

    public static synchronized void initialize(Context context) {
        if(database!=null) return;
        try {
            String expected;
            try(InputStream stream=context.getAssets().open("databases/worddict.sha256")) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buffer=new byte[256]; int size;
                while((size=stream.read(buffer))!=-1) bytes.write(buffer,0,size);
                expected=bytes.toString("UTF-8").trim();
            }
            File target=context.getDatabasePath("worddict.db");
            AtomicFile atomic=new AtomicFile(target);
            boolean matches=false;
            try(InputStream stream=atomic.openRead()) { matches=expected.equals(hash(stream)); }
            catch(FileNotFoundException ignored) {}
            if(!matches) {
                File parent=target.getParentFile();
                if(!parent.isDirectory()&&!parent.mkdirs()) throw new IOException("Cannot create database directory");
                FileOutputStream output=atomic.startWrite();
                try(InputStream input=context.getAssets().open("databases/worddict.db")) {
                    MessageDigest digest=MessageDigest.getInstance("SHA-256");
                    byte[] buffer=new byte[8192]; int count;
                    while((count=input.read(buffer))!=-1) { output.write(buffer,0,count); digest.update(buffer,0,count); }
                    if(!expected.equals(hex(digest.digest()))) throw new IOException("Word database checksum mismatch");
                    atomic.finishWrite(output);
                } catch(Exception error) { atomic.failWrite(output); throw error; }
            }
            SQLiteDatabase opened=SQLiteDatabase.openDatabase(target.getPath(),null,SQLiteDatabase.OPEN_READONLY);
            try {
                int schema;
                try(Cursor cursor=opened.rawQuery("PRAGMA user_version",null)) {
                    if(!cursor.moveToFirst()) throw new IOException("Missing word database schema");
                    schema=cursor.getInt(0);
                    if(schema<1 || schema>3) throw new IOException("Unsupported word database schema");
                }
                Set<String> wordColumns=new HashSet<>();
                try(Cursor cursor=opened.rawQuery("PRAGMA table_info(words)",null)) {
                    while(cursor.moveToNext()) wordColumns.add(cursor.getString(cursor.getColumnIndexOrThrow("name")));
                }
                if(schema>=2&&!wordColumns.contains("拼音")) throw new IOException("Missing spelling column");
                if(schema==3) {
                    if(!wordColumns.containsAll(Arrays.asList("漢字","音標","釋義","注釋")))
                        throw new IOException("Incomplete five-column word database");
                    wordTable="(SELECT id,語言,漢字 AS 詞語,音標 AS 讀音,釋義,注釋,拼音 FROM words)";
                } else {
                    wordTable="(SELECT id,語言,詞語,讀音,註釋 AS 釋義,'' AS 注釋,"
                            +(wordColumns.contains("拼音")?"拼音":"'' AS 拼音")+" FROM words)";
                }
                try(Cursor cursor=opened.rawQuery("SELECT * FROM info ORDER BY id",null)) {
                    infoColumns = new HashSet<>(Arrays.asList(cursor.getColumnNames()));
                    while(cursor.moveToNext()) {
                        Map<String,String> row=new LinkedHashMap<>();
                        for(int i=0;i<cursor.getColumnCount();i++) row.put(cursor.getColumnName(i),cursor.getString(i));
                        info.put(row.get("簡稱"),Collections.unmodifiableMap(row));
                        labels.put(row.get("語言"),row.get("簡稱"));
                    }
                }
                try(Cursor cursor=opened.rawQuery("SELECT value FROM meta WHERE key='data_notice'",null)) {
                    if(cursor.moveToFirst()) notice=cursor.getString(0);
                }
                database=opened;
            } catch(Exception error) { opened.close(); info.clear(); labels.clear(); throw error; }
        } catch(Exception error) { throw new IllegalStateException("Unable to load worddict.db",error); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result=new StringBuilder();
        for(byte value:bytes) result.append(String.format(Locale.ROOT,"%02x",value&255));
        return result.toString();
    }
    private static String hash(InputStream stream) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256"); byte[] bytes=new byte[8192]; int count;
        while((count=stream.read(bytes))!=-1) digest.update(bytes,0,count);
        return hex(digest.digest());
    }
    public static String getDataNotice() { return notice; }
    public static int tableCount() { return info.size(); }

    // The word registry dates each table individually, with no global version field.
    static String version() {
        String latest = "";
        for (String label : info.keySet()) {
            String date = field(label, "版本");
            if (date != null && date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") && date.compareTo(latest) > 0)
                latest = date;
        }
        return latest.isEmpty() ? "—" : latest;
    }

    static List<CatalogEntry> catalog() {
        List<CatalogEntry> rows = new ArrayList<>();
        Pref.LanguageVisibility visibility = Pref.languageVisibility(true);
        for (String label : info.keySet()) {
            if (!visible(info.get(label), visibility)) continue;
            rows.add(new CatalogEntry(label, field(label, "語言"), field(label, "版本"), field(label, "詞條數")));
        }
        rows.sort(Comparator.comparing(CatalogEntry::version, Comparator.nullsLast(Comparator.reverseOrder())));
        return rows;
    }

    public static String getLabelByLanguage(String language) { return labels.getOrDefault(language,language); }
    public static String getLanguageNameByLabel(String label) { return field(label,"語言"); }
    public static String field(String label,String key) { return info.getOrDefault(label,Collections.emptyMap()).getOrDefault(key,""); }
    public static String getCurrentDivisionField() {
        String key=Pref.getStr(R.string.pref_key_fq,Pref.getString(R.string.default_fq));
        return infoColumns.contains(key)?key:"地圖集二分區";
    }
    private static String orderField() {
        String key=getCurrentDivisionField().replace("分區","排序"); return infoColumns.contains(key)?key:"id";
    }
    private static String quote(String name) { return "\""+name.replace("\"","\"\"")+"\""; }
    private static String colorField() { return getCurrentDivisionField().replace("分區","顏色"); }
    public static int getColor(String label) { return color(label,0); }
    public static int getSubColor(String label) { return color(label,1); }
    private static int color(String label,int index) {
        String value=field(label,colorField());
        if(value.isEmpty()) value=field(label,"地圖集二顏色");
        String[] colors=value.split(",");
        try { return Color.parseColor(colors[Math.min(index,colors.length-1)].trim()); }
        catch(IllegalArgumentException ignored) { return Color.GRAY; }
    }
    private static String[] values(String... fields) {
        Set<String> result=new TreeSet<>();
        for(Map<String,String> row:info.values()) for(String field:fields)
            for(String token:row.getOrDefault(field,"").split(",")) if(!token.trim().isEmpty()) result.add(token.trim());
        return result.toArray(new String[0]);
    }
    public static String[] getProvinces() { return values("省"); }
    public static String[] getRecommenders() { return values("推薦人"); }
    public static String[] getEditors() { return values("錄入人","維護人"); }
    public static String[] getDivisions() {
        Set<String> result=new TreeSet<>();
        for(String division:values(getCurrentDivisionField())) {
            int end=-1;
            while((end=division.indexOf('－',end+1))>=0) result.add(division.substring(0,end));
            result.add(division);
        }
        return result.toArray(new String[0]);
    }
    private static String like(String input) { return "%"+input.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"; }
    private static void textCondition(StringBuilder sql,List<String> args,String input,String... fields) {
        sql.append(" AND ("); boolean first=true;
        for(String variant:new LinkedHashSet<>(Arrays.asList(OpenCC.convertAll(input)))) {
            for(String field:fields) {
                if(!first) sql.append(" OR "); first=false;
                sql.append(field).append(" LIKE ? ESCAPE '\\'"); args.add(like(variant));
            }
        }
        if(first) sql.append("0"); sql.append(')');
    }
    /** Include hidden languages when matching schemes, regardless of the current filter. */
    public static synchronized List<Map<String,String>> languageRows() {
        return new ArrayList<>(info.values());
    }
    public static boolean historical(Map<String, String> row) {
        String history = row.get("歷史音");
        if (history == null || history.trim().isEmpty()) history = row.get("是否為語言歷史音");
        return history != null && !history.trim().isEmpty()
                && !"0".equals(history) && !"否".equals(history) && !"false".equalsIgnoreCase(history);
    }
    private static boolean visible(Map<String, String> row, Pref.LanguageVisibility visibility) {
        return visibility.includes("1".equals(row.get("方言島")), historical(row));
    }

    public static Cursor getLanguageCursor(CharSequence constraint) {
        return getLanguageCursor(constraint, false);
    }

    static Cursor getLanguageCursor(CharSequence constraint, boolean respectVisibility) {
        StringBuilder sql=new StringBuilder("SELECT i.語言,i.id AS _id FROM info i WHERE 1");
        List<String> args=new ArrayList<>(); String input=constraint==null?"":constraint.toString().trim();
        if(!input.isEmpty()) textCondition(sql,args,input,"i.語言","i.簡稱","i.地點");
        if (respectVisibility) {
            Pref.LanguageVisibility visibility = Pref.languageVisibility(true);
            List<String> hidden = new ArrayList<>();
            for (Map.Entry<String,Map<String,String>> entry : info.entrySet()) {
                if (!visible(entry.getValue(), visibility)) hidden.add(entry.getKey());
            }
            if (!hidden.isEmpty()) {
                sql.append(" AND i.簡稱 NOT IN (").append(String.join(",", Collections.nCopies(hidden.size(), "?"))).append(")");
                args.addAll(hidden);
            }
        }
        sql.append(" ORDER BY i.").append(quote(orderField())).append(",i.id");
        return database.rawQuery(sql.toString(),args.toArray(new String[0]));
    }
    private static boolean tokenMatches(String value,String token) {
        return Arrays.asList(value.split(",")).contains(token);
    }
    private static boolean divisionMatches(String value,String selection) {
        if(selection.isEmpty()) return true;
        for(String token:value.split(",")) if(token.equals(selection)||token.startsWith(selection+"－")) return true;
        return false;
    }
    private static boolean areaMatches(Map<String,String> row,String level) {
        if(level.isEmpty()||level.equals("不限")) return true;
        if(level.equals("省會")) return "1".equals(row.get("省會"))||"☑".equals(row.get("省會"));
        String normalized=level.replace("鄕","鄉");
        String actual=row.getOrDefault("行政區級別","").replace("鄕","鄉");
        if(tokenMatches(actual,normalized)) return true;
        if(normalized.equals("自然村")) return actual.equals("自然村級")||actual.equals("自然村");
        if(normalized.equals("市級")||normalized.equals("地級")) return actual.equals("市")||actual.equals("市級")||actual.equals("地級");
        if(normalized.equals("縣級")) return actual.equals("縣");
        if(normalized.equals("鄉級")) return actual.equals("鄉")||actual.equals("鎮級");
        if(normalized.equals("村級")) return actual.equals("村");
        return false;
    }
    private static String resolveLanguage(String name) {
        if (name.isEmpty()) return null;
        Set<String> variants = new HashSet<>(Arrays.asList(OpenCC.convertAll(name)));
        String matched = null;
        for (Map.Entry<String,Map<String,String>> entry : info.entrySet()) {
            if (variants.contains(entry.getKey()) || variants.contains(entry.getValue().get("語言"))) {
                if (matched != null) return null;
                matched = entry.getKey();
            }
        }
        return matched;
    }

    private static final String TONE_DIGITS = "⁰¹²³⁴⁵⁶⁷⁸⁹";
    private static final String TONE_MARKS = "0123456789" + TONE_DIGITS + "˥˦˧˨˩꜒꜓꜔꜕꜖꜀꜁꜂꜃꜄꜅꜆꜇";
    // A leading ] in a SQLite GLOB set is literal. Pad each reading so its ends also match a space.
    private static final String SOUND_BOUNDARY = "[] [()（）/;；,，、…—⁽⁾.。·•∙|｜⁻-]";

    private static void readingCondition(StringBuilder sql, List<String> args, String input) {
        Set<String> patterns = new LinkedHashSet<>();
        for (String token : input.split("[\\s,，]+")) {
            if (token.endsWith("?")) token = token.substring(0, token.length() - 1);
            if (token.isEmpty()) continue;
            StringBuilder pattern = new StringBuilder();
            boolean toned = false;
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                toned |= TONE_MARKS.indexOf(c) >= 0;
                int digit = Character.digit(c, 10);
                if (digit < 0) digit = TONE_DIGITS.indexOf(c);
                if (digit >= 0) {
                    pattern.append('[').append(digit).append(TONE_DIGITS.charAt(digit)).append(']');
                } else if (c == 'g' || c == 'ɡ') {
                    pattern.append("[gɡ]");
                } else if (c == '-' || c == '⁻') {
                    pattern.append("[⁻-]");
                } else if (c == '*' || c == '?' || c == '[') {
                    pattern.append('[').append(c).append(']');
                } else {
                    pattern.append(c);
                }
            }
            String start = "*" + SOUND_BOUNDARY;
            patterns.add(start + pattern + SOUND_BOUNDARY + "*");
            if (!toned) {
                patterns.add(start + pattern + "[" + TONE_MARKS + "]*");
                patterns.add(start + "[꜀꜁꜂꜃]" + pattern + SOUND_BOUNDARY + "*");
            }
        }
        if (patterns.isEmpty()) {
            sql.append(" AND 0");
            return;
        }
        sql.append(" AND EXISTS (SELECT 1 FROM json_each(?) AS pattern")
                .append(" WHERE (' ' || w.讀音 || ' ') GLOB pattern.value)");
        args.add(new org.json.JSONArray(patterns).toString());
    }

    public static final class Query {
        private final String where;
        private final String[] args;
        private final boolean needsLanguage;
        private final List<String> languageOrder;

        private Query(String where,List<String> args,boolean needsLanguage) {
            this(where, args, needsLanguage, Collections.emptyList());
        }
        private Query(String where,List<String> args,boolean needsLanguage,List<String> languageOrder) {
            this.languageOrder = languageOrder;
            this.where=where; this.args=args.toArray(new String[0]);
            this.needsLanguage=needsLanguage;
        }

        public boolean needsLanguage() { return needsLanguage; }
        Query forHeadword(String word) {
            List<String> scopedArgs = new ArrayList<>(Arrays.asList(args));
            scopedArgs.add(word);
            return new Query(where + " AND w.詞語 = ?", scopedArgs, needsLanguage, languageOrder);
        }
    }

    /** One immutable selection shared by the list, map counts and point details. */
    public static Query makeQuery(SearchField searchField,String input,String language,Pref.LanguageVisibility visibility,FILTER filter,String province,String level,
            String division,String recommender,String editor,Set<String> custom) {
        StringBuilder sql=new StringBuilder(" WHERE 1");
        List<String> args=new ArrayList<>();
        if (searchField == SearchField.READING) {
            String label = resolveLanguage(language.trim());
            if (label == null) return new Query(" WHERE 0", Collections.emptyList(), true);
            sql.append(" AND w.語言=?");
            args.add(label);
            readingCondition(sql,args,input.trim());
        } else if (!input.isEmpty()) {
            if (searchField == SearchField.DEFINITION) {
                textCondition(sql, args, input, "w.釋義", "w.注釋");
            } else {
                textCondition(sql, args, input, "w.詞語");
            }
        } else if (filter == FILTER.ALL) {
            sql.append(" AND 0");
        }
        Set<String> selected=new LinkedHashSet<>();
        for(Map.Entry<String,Map<String,String>> entry:info.entrySet()) {
            String label=entry.getKey(); Map<String,String> row=entry.getValue();
            if (!visible(row, visibility)) continue;
            if(filter==FILTER.CUSTOM&&!custom.contains(row.get("語言"))) continue;
            if(filter==FILTER.DIVISION&&!divisionMatches(row.getOrDefault(getCurrentDivisionField(),""),division)) continue;
            if(filter==FILTER.AREA&&(!province.isEmpty()&&!province.equals(row.get("省"))||!areaMatches(row,level))) continue;
            if(filter==FILTER.RECOMMEND&&(recommender.isEmpty()?row.getOrDefault("推薦人","").isEmpty():!tokenMatches(row.getOrDefault("推薦人",""),recommender))) continue;
            if(filter==FILTER.EDITOR&&(!editor.isEmpty()&&!tokenMatches(row.getOrDefault("錄入人",""),editor)&&!tokenMatches(row.getOrDefault("維護人",""),editor))) continue;
            selected.add(label);
        }
        if(selected.isEmpty()) sql.append(" AND 0");
        else { sql.append(" AND w.語言 IN (").append(android.text.TextUtils.join(",",Collections.nCopies(selected.size(),"?"))).append(')'); args.addAll(selected); }
        if(filter==FILTER.CURRENT && searchField!=SearchField.READING) {
            if(language.isEmpty()) sql.append(" AND 0");
            else if(labels.containsKey(language)||info.containsKey(language)) { sql.append(" AND i.簡稱=?"); args.add(getLabelByLanguage(language)); }
            else textCondition(sql,args,language,"i.語言","i.簡稱","i.地點");
        }
        List<String> order = new ArrayList<>();
        if (filter == FILTER.CUSTOM) for (String name : custom) {
            String label = labels.get(name);
            if (selected.contains(label)) order.add(label);
        }
        return new Query(sql.toString(),args,false, order);
    }

    public static Cursor search(String input,String language,Pref.LanguageVisibility visibility,FILTER filter,String province,String level,
            String division,String recommender,String editor,Set<String> custom,boolean byLanguage) {
        return search(makeQuery(SearchField.HEADWORD,input,language,visibility,filter,province,level,division,recommender,editor,custom),byLanguage);
    }

    /** Return all original rows for this headword, including homonyms and distinct senses. */
    public static Cursor memoReadings(String label, String head) {
        return database.rawQuery("SELECT 讀音,釋義,注釋 FROM " + wordTable
                + " WHERE 語言=? AND 詞語=? ORDER BY id",new String[]{label,head});
    }

    public static Cursor search(Query query,boolean byLanguage) {
        StringBuilder sql=new StringBuilder("SELECT w.詞語,w.語言,w.讀音,w.釋義,w.注釋,w.拼音 FROM ")
                .append(wordTable).append(" w JOIN info i ON i.簡稱=w.語言")
                .append(query.where);
        sql.append(byLanguage ? " ORDER BY " : " ORDER BY w.詞語,");
        List<String> args = new ArrayList<>(Arrays.asList(query.args));
        if (!query.languageOrder.isEmpty()) {
            sql.append("CASE i.簡稱 ");
            for (int i = 0; i < query.languageOrder.size(); i++) {
                sql.append("WHEN ? THEN ").append(i).append(' ');
                args.add(query.languageOrder.get(i));
            }
            sql.append("END,");
        }
        sql.append("i.").append(quote(orderField())).append(",i.id,");
        if (byLanguage) sql.append("w.詞語,");
        sql.append("w.id LIMIT 2000");
        Cursor cursor=database.rawQuery(sql.toString(),args.toArray(new String[0]));
        cursor.getCount();
        return cursor;
    }

    /** Counts deliberately have no display limit; the map is not a list-page sample. */
    public static org.json.JSONArray getMapPoints(Query query, boolean showCounts) {
        org.json.JSONArray points=new org.json.JSONArray();
        String sql="SELECT i.簡稱,COUNT(*) FROM "+wordTable+" w JOIN info i ON i.簡稱=w.語言"
                +query.where+" GROUP BY i.簡稱 ORDER BY i."+quote(orderField())+",i.id";
        try(Cursor cursor=database.rawQuery(sql,query.args)) {
            while(cursor.moveToNext()) {
                String label=cursor.getString(0),coordinate=field(label,"經緯度");
                if(coordinate.isEmpty()) continue;
                int level=0;
                try {level=Integer.parseInt(field(label,"地圖級別"));} catch(NumberFormatException ignored) {}
                try {
                    org.json.JSONObject point = new org.json.JSONObject().put("label",label).put("wordLabel",label)
                            .put("coordinate",coordinate).put("mapLevel",level)
                            .put("color",getColor(label)).put("subColor",getSubColor(label));
                    if (showCounts) point.put("matchCount",cursor.getInt(1));
                    points.put(point);
                } catch(org.json.JSONException error) {throw new IllegalStateException(error);}
            }
        }
        return points;
    }

    public static Cursor getMapWords(Query query,String label) {
        List<String> args=new ArrayList<>(Arrays.asList(query.args)); args.add(label);
        Cursor cursor=database.rawQuery("SELECT w.id AS _id,w.詞語,w.讀音,w.釋義,w.注釋,w.拼音 FROM "
                +wordTable+" w JOIN info i ON i.簡稱=w.語言"
                +query.where+" AND w.語言=? ORDER BY w.詞語,w.id",args.toArray(new String[0]));
        cursor.getCount();
        return cursor;
    }
    private static String html(String value) {
        return android.text.TextUtils.htmlEncode(value).replace("\n", "<br>");
    }

    private static String detailValue(String value, String url) {
        String scheme = Uri.parse(url).getScheme();
        String body = html(value);
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            return "<a href=\"" + html(url) + "\">" + body + "</a>";
        }
        return body;
    }

    private static String firstInfoValue(Map<String,String> row,String... fields) {
        for(String key:fields) {
            String value=row.getOrDefault(key, "").trim();
            if(!value.isEmpty()&&!value.equals("/")) return value;
        }
        return "";
    }

    public static String sourceForLabel(String label) {
        return firstInfoValue(info.getOrDefault(label, Collections.emptyMap()), "詞表來源", "來源", "字表來源");
    }

    private static String languageIntro(String label) {
        Map<String,String> row=info.getOrDefault(label,Collections.emptyMap());
        Map<String,String> display=new LinkedHashMap<>(row);
        // All values originate in the word registry; legacy names are aliases within that registry.
        display.put("詞表來源",sourceForLabel(label));
        display.put("詞表來源網址",firstInfoValue(row,"詞表來源網址","來源網址","字表來源網址"));
        display.put("詞表修改情況",firstInfoValue(row,"詞表修改情況","字表修改情況"));
        display.put("詞表品質",firstInfoValue(row,"詞表品質","字表品質"));
        display.put("詞表品質説明",firstInfoValue(row,"詞表品質説明","詞表品質說明","字表品質説明"));
        try(Cursor cursor=database.rawQuery("SELECT COUNT(*) FROM words WHERE 語言=?",new String[]{label})) {
            display.put("詞條數",cursor.moveToFirst()?Integer.toString(cursor.getInt(0)):"0");
        }
        List<String> fields=Arrays.asList("地點","經緯度","地圖集二分區","音典分區","音典過渡分區","詞條數", "",
                "作者","錄入人","維護人","版本","文件名","詞表來源","參考文獻","補充閲讀",
                "發音合作人","詞表修改情況","詞表品質","詞表品質説明");
        String result=com.osfans.mcpdict.DB.formatLanguageInfo(html(getLanguageNameByLabel(label)),fields,
                key->display.getOrDefault(key,""),
                (key,value)->{
                    String url=display.getOrDefault(key+"網址", "");
                    if(key.equals("文件名")&&value.endsWith(".tsv")&&url.isEmpty())
                        return "<a href=\""+LOCAL_SOURCE_URL+"\">"+html(value)+"</a>";
                    return detailValue(value,url);
                });
        String explanation=firstInfoValue(row,"詞表說明","詞表説明","词表说明","說明","説明","说明");
        if(!explanation.isEmpty()) result+="<br>"+html(explanation);
        return result;
    }

    static void showInfo(Context context, String label, Runnable viewWordlist) {
        SpannableString intro = new SpannableString(androidx.core.text.HtmlCompat.fromHtml(languageIntro(label),
                androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT));
        for (URLSpan link : intro.getSpans(0, intro.length(), URLSpan.class)) {
            if (!LOCAL_SOURCE_URL.equals(link.getURL())) continue;
            intro.setSpan(new ClickableSpan() {
                @Override public void onClick(View view) {
                    showSource(context, label);
                }
            }, intro.getSpanStart(link), intro.getSpanEnd(link), intro.getSpanFlags(link));
            intro.removeSpan(link);
        }
        android.app.Dialog dialog=new AlertDialog.Builder(context)
                .setTitle(getLanguageNameByLabel(label))
                .setMessage(intro)
                .setNeutralButton(R.string.wordlist_view_complete, (d, which) -> viewWordlist.run())
                .setPositiveButton(R.string.ok, null)
                .show();
        TextView text=dialog.findViewById(android.R.id.message);
        if(text!=null) {
            text.setTextIsSelectable(true);
            if (intro.getSpans(0, intro.length(), ClickableSpan.class).length == 0) {
                android.text.util.Linkify.addLinks(text,android.text.util.Linkify.WEB_URLS);
            }
            text.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            com.osfans.mcpdict.Util.FontUtil.setTypeface(text);
        }
    }

    private static void showSource(Context context, String label) {
        StringBuilder content = new StringBuilder();
        try (Cursor cursor = database.rawQuery(
                "SELECT 內容 FROM word_sources WHERE 語言=? ORDER BY 區塊", new String[]{label})) {
            while (cursor.moveToNext()) content.append(cursor.getString(0));
        }
        ListView lines = new ListView(context);
        lines.setDivider(null);
        lines.setFastScrollEnabled(true);
        lines.setAdapter(new ArrayAdapter<String>(context, android.R.layout.simple_list_item_1,
                content.toString().split("\\r?\\n")) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView line = (TextView) super.getView(position, recycled, parent);
                line.setTypeface(Typeface.MONOSPACE);
                line.setTextIsSelectable(true);
                line.setMinHeight(0);
                line.setTextSize(13);
                return line;
            }
        });
        new AlertDialog.Builder(context)
                .setTitle(field(label, "文件名"))
                .setView(lines)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    static Cursor getCompleteWordlist(String label) {
        return database.rawQuery("SELECT w.id AS _id,w.詞語,w.讀音,w.釋義,w.注釋,w.拼音 FROM "+wordTable+" w WHERE w.語言=? ORDER BY w.id",
                new String[]{label});
    }

    static void writeCompleteWordlist(String label, Writer writer) throws IOException {
        writer.write("汉字\t音标\t释义\t注释\t拼音\n");
        try (Cursor cursor = getCompleteWordlist(label)) {
            while (cursor.moveToNext()) {
                for (int column = 1; column <= 5; column++) {
                    if (column > 1) writer.write('\t');
                    String text = cursor.getString(column);
                    if (text.indexOf('\t') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('"') >= 0) {
                        writer.write('"');
                        writer.write(text.replace("\"", "\"\""));
                        writer.write('"');
                    } else {
                        writer.write(text);
                    }
                }
                writer.write('\n');
            }
        }
    }
}
