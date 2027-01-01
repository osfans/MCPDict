package com.osfans.mcpdict;

import android.content.Context;
import android.database.Cursor;
import io.requery.android.database.sqlite.SQLiteDatabase;
import io.requery.android.database.sqlite.SQLiteQueryBuilder;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.Log;
import android.util.JsonReader;

import com.osfans.mcpdict.Orth.*;
import com.osfans.mcpdict.Util.OpenCC;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.Favorite.UserDB;
import com.readystatesoftware.sqliteasset.SQLiteAssetHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.zip.InflaterInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import com.osfans.mcpdict.custom.CustomResults;
import com.osfans.mcpdict.custom.CustomSchemes;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class DB extends SQLiteAssetHelper {

    private static final String DB_NAME = "mcpdict.db";

    // Must be the same order as defined in the string array "search_as"

    public static final String HZ = "漢字";
    private static final String BS = "部首餘筆";
    public static final String SW = "說文";
    public static final String JY = "集韻";
    private static final String GYHZ = "匯纂";
    private static final String KX = "康熙";
    private static final String HD = "漢大";
    private static final String ZX = "字形描述";
    private static final String LF = "兩分";
    private static final String BJJS = "部件檢索";
    private static final String WB_ = "五筆";
    private static final String CJ_ = "倉頡";
    private static final String SR = "山人碼LTS";
    private static final String WBH = "五筆畫";
    private static final String VA = "異體字";
    private static final String FL = "分類";

    public static final String MAP = " 🌏 ";
    public static final String VARIANTS = "variants";
    public static final String LANGUAGE = "語言";
    public static final String LABEL = "簡稱";
    public static final String SYLLABLES = "音節數";

    public static final String SG = "鄭張上古";
    public static final String BA = "白－沙上古";
    public static final String GY = "廣韻";
    public static final String ZT = "中唐";
    public static final String ZYYY = "中原音韻";
    public static final String DGY = "東干甘肅話";
    public static final String CMN = "普通話";
    public static final String CMN_TW = "國語";
    public static final String HK = "香港";
    public static final String TW = "高雄";
    public static final String KOR = "朝鮮";
    public static final String VI = "越南";
    public static final String JA_GO = "日語吳音";
    public static final String JA_KAN = "日語漢音";
    public static final String JA_TOU = "日語唐音";
    public static final String JA_KAN_YOU = "日語慣用音";
    public static final String JA_UNCLASSIFIED = "日語未歸類字音";

    public static String FQ = null;
    public static String ORDER = null;
    public static String COLOR = null;
    public static final String _FQ = "分區";
    public static final String _COLOR = "顏色";
    public static final String _ORDER = "排序";
    public static final String FIRST_FQ = "地圖集二分區";
    private static final String YINDIAN_FQ = "音典分區";
    public static final String PROVINCE = "省";
    public static final String RECOMMEND = "推薦人";
    public static final String EDITOR = "維護人";
    private static String[] DIVISIONS = null;
    private static String[] LABELS = null;
    private static String[] LANGUAGES = null;

    public static int COL_HZ = 0, COL_LANG = 1, COL_IPA = 2, COL_ZS = 3;
    public static int COL_SW, COL_JY, COL_KX, COL_GYHZ, COL_HD;
    public static int COL_ZX, COL_BJJS;
    public static int COL_VA;
    public static int COL_FIRST_DICT, COL_LAST_DICT;
    public static int COL_FIRST_INFO, COL_LAST_INFO;
    public static int COL_FIRST_SHAPE, COL_LAST_SHAPE;

    public enum SEARCH {
        HZ, YIN, COMMENT, DICT,
    }

    public enum FILTER {
        ALL, HZ, CURRENT, RECOMMEND, CUSTOM, DIVISION, AREA, EDITOR,
    }

    private static final String TABLE_NAME = "mcpdict";
    private static final String TABLE_LANG = "langs";
    private static final String TABLE_INFO = "info";

    private static String[] COLUMNS;
    private static String[] FQ_COLUMNS;
    private static String[] DICTIONARY_COLUMNS;
    private static String[] SHAPE_COLUMNS;
    private static final String[] EDITOR_COLUMNS = new String[]{
            "作者", "錄入人", "維護人"
    };
    private static volatile SQLiteDatabase db = null;

    public static void initialize(Context context) {
        if (db != null) return;
        db = new DB(context).getReadableDatabase();
        String userDbPath = UserDB.getDatabasePath();
        db.execSQL("ATTACH DATABASE '" + userDbPath + "' AS user");
        initArrays();
        initFQ();
    }

    public DB(Context context) {
        // Reserve the last digit for schema updates within the same build date.
        super(context, DB_NAME, null, BuildConfig.DB_VER * 10 + 2);
        setForcedUpgrade();
    }

    private static String getCharsetSelect(int matchClause) {
        // Get options and settings
        int charset = Pref.getInt(R.string.pref_key_charset);
        if (charset == 0) return "";
        String value = Pref.getStringArray(R.array.pref_values_charset)[charset];
        String selection;
        if (matchClause == 1) {
            selection = String.format(" AND %s MATCH '%s'", FL, value);
        } else if (matchClause == 2) {
            selection = String.format(" AND %s:%s", FL, value);
        } else {
            selection = String.format(" AND %s LIKE '%%%s%%'", FL, value);
        }
        return selection;
    }

    public static boolean inCharset(String hz) {
        if (db == null) return false;
        if (HanZi.isUnknown(hz)) return true;
        String charset = getCharsetSelect(2);
        if (TextUtils.isEmpty(charset)) return true;
        Cursor cursor = db.rawQuery(String.format("select * from mcpdict where mcpdict MATCH '漢字:%s %s'", hz, charset), null);
        int count = cursor.getCount();
        cursor.close();
        return count == 1;
    }

    private static boolean isMatchBegins(String lang) {
        return lang.startsWith(CJ_) || (lang.startsWith(WB_) && !lang.contentEquals(WBH)) || lang.contentEquals(SR);
    }

    public static boolean isHzParts(String lang) {
        return lang.contentEquals(BJJS) || lang.contentEquals(ZX);
    }

    private static List<String> normInput(String lang, String input) {
        List<String> keywords = new ArrayList<>();
        if (lang.contentEquals(BS)) input = input.replace("-", "f");
        else if (isHzParts(lang)) {
            keywords.add(Orthography.normParts(input));
            return keywords;
        }
        else if (isMatchBegins(lang)) input += "*";
        else if (lang.contentEquals(GY) && HanZi.isHz(input)) {
            input += "*";
        } else if (lang.contentEquals(KOR)) { // For Korean, put separators around all hangul
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < input.length(); i++) {
                char c = input.charAt(i);
                if (Korean.isHangul(c)) {
                    sb.append(" ").append(c).append(" ");
                }
                else {
                    sb.append(c);
                }
            }
            input = sb.toString();
        }
        if (HanZi.isHz(input)) {
            keywords.add(input);
            return keywords;
        }
        int cantoneseSystem = Pref.getStrAsInt(R.string.pref_key_cantonese_romanization, 0);
        for (String token : input.split("[\\s,]+")) {
            if (TextUtils.isEmpty(token)) continue;
            // Canonicalization
            switch (lang) {
                case BA:
                    token = BaiSha.canonicalize(token); break;
                case CMN:
                case CMN_TW:
                    token = Mandarin.canonicalize(token); break;
                case HK: token = Cantonese.canonicalize(token, cantoneseSystem); break;
                case KOR:
                    token = Korean.canonicalize(token); break;
                case VI: token = Vietnamese.canonicalize(token); break;
                case JA_KAN:
                case JA_GO:
                case JA_TOU:
                case JA_KAN_YOU:
                case JA_UNCLASSIFIED:
                    token = Japanese.canonicalize(token); break;
                default:
                    token = token.toLowerCase(Locale.US);
                    break;
            }
            if (token == null) continue;
            List<String> allTones = null;
            if ((token.endsWith("?") || !Tones.hasTone(token)) && hasTone(lang)) {
                if (token.endsWith("?")) token = token.substring(0, token.length()-1);
                allTones = switch (lang) {
                    case GY -> MiddleChinese.getAllTones(token);
                    case CMN, CMN_TW -> Mandarin.getAllTones(token);
                    case HK -> Cantonese.getAllTones(token);
                    case VI -> Vietnamese.getAllTones(token);
                    default -> Tones.getAllTones(token, lang);
                };
            }
            if (allTones != null) {
                keywords.addAll(allTones);
            }
            else {
                keywords.add(token);
            }
        }
        return keywords;
    }

    // A null scope asks the user to narrow the query. An empty scope has no matches.
    // Never pass either one to the normal "empty means all languages" fallback.
    private static String[] unknownScope(String label, String[] selected) {
        FILTER filter = Pref.getFilter();
        if (!isNotLang(label)) {
            if (selected.length == 0 && filter != FILTER.CUSTOM || Arrays.asList(selected).contains(label))
                return new String[]{label};
            return new String[0];
        }
        if (filter == FILTER.DIVISION) {
            String division = Pref.getDivision();
            if (TextUtils.isEmpty(division) || "*".equals(division)) return null;
        } else if (filter == FILTER.CUSTOM) {
            String group = CustomSchemes.scope();
            if (group.isEmpty() || CustomSchemes.ALL_SCOPE.equals(group)) return null;
        } else {
            return null;
        }
        if (selected.length > 0 && selected.length >= getLanguages().length) return null;
        return selected;
    }

    public static Cursor search() {
        return search(() -> {});
    }

    static Cursor search(Runnable onScopeRequired) {
        // Search for one or more keywords, considering mode and options
        String input = Pref.getInput();
        input = input.replaceAll("[-=/*]", " ").strip();

        String label = Pref.getLabel();
        String lang = label;
        SEARCH searchType = SEARCH.values()[Pref.getInt(R.string.pref_key_type)];

        // Split the input string into keywords and canonicalize them
        List<String> keywords = new ArrayList<>();
        if (searchType == SEARCH.COMMENT || searchType == SEARCH.DICT) {
            if (HanZi.isHz(input)) {
                String[] hzs = Orthography.normWords(input);
                if (hzs.length > 0) keywords = Arrays.asList(hzs);
            }
        } else if (HanZi.isHz(input)) {
            if (!lang.contentEquals(GY) || searchType != SEARCH.YIN) lang = HZ;
        } else if (HanZi.isUnicode(input)) {
            input = HanZi.toHz(input);
            lang = HZ;
        } else if (HanZi.isPY(input) && isNotLang(lang)) lang = CMN;
        if (isLanguageHZ(lang) && searchType == SEARCH.YIN) searchType = SEARCH.HZ;
        if (isLanguageHZ(lang) && searchType == SEARCH.HZ) {     // Each character is a query
            for (int unicode : input.codePoints().toArray()) {
                if (!HanZi.isHz(unicode)) continue;
                String hz = HanZi.toHz(unicode);
                if (keywords.contains(hz)) continue;
                keywords.add(hz);
            }
        } else if (searchType == SEARCH.HZ || searchType == SEARCH.YIN) {                          // Each contiguous run of non-separator and non-comma characters is a query
            List<String> normInputs = normInput(lang, input);
            keywords.addAll(normInputs);
            if (searchType == SEARCH.YIN && !normInputs.isEmpty()) {
                for (String s : normInputs) {
                    if (s.contains("g")) keywords.add(s.replace("g", "ɡ"));
                    else if (s.contains("ɡ")) keywords.add(s.replace("ɡ", "g"));
                }
            }
        }
        if (keywords.isEmpty()) return null;

        // Columns to search
        boolean allowVariants = isLanguageHZ(lang) && Pref.getBool(R.string.pref_key_allow_variants, true) && (SEARCH.HZ == searchType);
        // Build inner query statement (a union query returning the id's of matching Chinese characters)
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_LANG);
        List<String> queries = new ArrayList<>();
        String selection;

        String[] selectedLanguages = getVisibleLanguages();
        boolean onlyUnknown = searchType == SEARCH.HZ && keywords.size() == 1 && HanZi.isUnknown(keywords.get(0));
        if (onlyUnknown) {
            selectedLanguages = unknownScope(label, selectedLanguages);
            if (selectedLanguages == null) {
                onScopeRequired.run();
                return null;
            }
            if (selectedLanguages.length == 0) return null;
        }
        if (Pref.getFilter() == FILTER.CUSTOM && selectedLanguages.length == 0) return null;
        String[] visibleLanguages = filterIslandHistory(selectedLanguages);
        String languageClause = getLanguageClause(visibleLanguages, selectedLanguages.length > 0);
        boolean showMissing = searchType == SEARCH.HZ && isLanguageHZ(lang) && Pref.getFilter() != FILTER.HZ;
        List<String> requestedRows = new ArrayList<>();
        List<String> searchArgs = new ArrayList<>();

        if (searchType == SEARCH.COMMENT) {
            String[] projection = {"0 AS rank", "0 AS vaIndex", "'' AS variants", "*", "trim(substr(字組, 1, 1)) AS 漢字"};
            selection = String.format("註釋 MATCH '%s' %s", String.join(" AND ", keywords), languageClause);
            queries.add(qb.buildQuery(projection, selection, null, null, null, null));
        } else {
            String hzs;
            String IPAs = "";
            if (searchType == SEARCH.YIN) {
                IPAs = String.format("AND 讀音 MATCH '%s'", String.join(" OR ", keywords));
                hzs = getResult(String.format("SELECT group_concat(字組, ' ') from langs where 語言 MATCH '%s' %s", lang, IPAs));
                if (TextUtils.isEmpty(hzs)) return null;
                hzs = getResult(String.format("SELECT group_concat(漢字, ' ') from mcpdict where 漢字 MATCH '%s'", hzs.replaceAll(" ", " OR ")));
                if (TextUtils.isEmpty(hzs)) return null;
                keywords = Arrays.asList(hzs.split(" "));
            } else if (searchType == SEARCH.DICT) {
                String dict = Pref.getDict();
                String match = TextUtils.isEmpty(dict) ? "mcpdict" : DB.getLabelByLanguage(dict);
                hzs = getResult(String.format("SELECT group_concat(漢字, ' ') from mcpdict where %s MATCH '%s'", match, String.join(" AND ", keywords)));
                if (TextUtils.isEmpty(hzs)) return null;
                keywords = Arrays.asList(hzs.split(" "));
            }

            int max_size = Math.min(keywords.size(), 100);
            for (int i = 0; i < max_size; i++) {
                String hz = keywords.get(i);
                if (HanZi.isUnknown(hz)) {
                    String[] projection = {i + " AS rank", "0 AS vaIndex", "'' AS variants", "*", "'" + hz + "' AS 漢字"};
                    selection = onlyUnknown
                            ? String.format("字組 MATCH '%s' %s", hz, languageClause)
                            : String.format("字組 MATCH '%s' AND 語言 MATCH '%s' %s %s", hz, label, IPAs, languageClause);
                    queries.add(qb.buildQuery(projection, selection, null, null, null, null));
                    continue;
                }
                String variant = allowVariants ? ("'" + hz + "'") : "''";
                String[] projection = {i + " AS rank", "0 AS vaIndex", variant + " AS variants", "*", "snippet(langs, '', '', '', '', 1) AS 漢字"};
                if (inCharset(hz)) {
                    selection = String.format("字組 MATCH '%s' %s", hz, languageClause);
                    queries.add(qb.buildQuery(projection, selection, null, null, null, null));
                    if (showMissing && selectedLanguages.length > 0 && visibleLanguages.length > 0) {
                        requestedRows.add("(" + i + ", ?)");
                        searchArgs.add(hz);
                    }
                }
                if (allowVariants) {
                    projection[1] = "1 AS vaIndex";
                    String matchClause = getResult(String.format("SELECT group_concat(漢字, ' ') from mcpdict where 異體字 MATCH '%s' %s", hz, getCharsetSelect(1)));
                    if (!TextUtils.isEmpty(matchClause)) {
                        for (String v : matchClause.split(" ")) {
                            selection = String.format("字組 MATCH '%s' %s", v, languageClause);
                            queries.add(qb.buildQuery(projection, selection, null, null, null, null));
                        }
                    }
                }
            }
        }
        if (queries.isEmpty()) return null;
        String query = qb.buildUnionQuery(queries.toArray(new String[0]), null, "10000");

        if (FILTER.HZ == Pref.getFilter()) {
            qb.setTables("(" + query + ") as u");
            qb.setDistinct(true);
            String[] projection = {"漢字", "'' AS 語言", "'' AS 讀音", "'' AS 註釋", "variants"};
            query = qb.buildQuery(projection, null, null, null, "u.rank,vaIndex,漢字", null);
        } else if (showMissing) {
            String[] fixedLanguages = selectedLanguages.length > 0 ? visibleLanguages : new String[0];
            return searchWithMissingReadings(query, fixedLanguages, requestedRows, searchArgs);
        } else {
            // Build outer query statement (returning all information about the matching Chinese characters)
            qb.setTables("(" + query + ") AS u, info");
//          qb.setDistinct(true);
            String[] projection = {"漢字", "u.語言 AS 語言", "讀音", "註釋", "variants"};
            query = qb.buildQuery(projection, "簡稱 MATCH u.語言", null, null, "u.rank,vaIndex,漢字," + ORDER, null);
        }
        // Search
        Log.e("DB", query);
        return CustomResults.arrange(db.rawQuery(query, null));
    }

    private static Cursor searchWithMissingReadings(String query, String[] languages,
            List<String> requestedRows, List<String> args) {
        String requestedCharacters = "";
        if (!requestedRows.isEmpty()) {
            requestedCharacters = """
                UNION ALL
                SELECT q.column1, 0, q.column2, ''
                FROM (VALUES %s) AS q
                WHERE EXISTS (SELECT 1 FROM mcpdict WHERE 漢字 MATCH q.column2)
                  AND NOT EXISTS (SELECT 1 FROM readings r
                                  WHERE r.rank = q.column1 AND r.vaIndex = 0 AND r.漢字 = q.column2)
                """;
            requestedCharacters = String.format(requestedCharacters, String.join(",", requestedRows));
        }
        // Include explicitly selected languages even when they have no readings in this search.
        String selected = "";
        if (languages.length > 0) {
            selected = " OR 簡稱 IN (" + String.join(",", Collections.nCopies(languages.length, "?")) + ")";
            Collections.addAll(args, languages);
        }
        String sql = String.format("""
            WITH readings AS (
                SELECT u.* FROM (%s) AS u, info WHERE info.簡稱 MATCH u.語言
            ),
            characters AS (
                SELECT DISTINCT rank, vaIndex, 漢字, variants FROM readings
                %s
            ),
            language_scope AS (
                SELECT 簡稱, "%s" AS sort_order, rowid FROM info
                WHERE (簡稱 IN (SELECT 語言 FROM readings)%s)
            )
            SELECT c.漢字, l.簡稱 AS 語言, coalesce(r.讀音, '') AS 讀音,
                   coalesce(r.註釋, '') AS 註釋, c.variants
            FROM characters c CROSS JOIN language_scope l
            LEFT JOIN readings r ON r.rank = c.rank AND r.vaIndex = c.vaIndex
                AND r.漢字 = c.漢字 AND r.variants = c.variants AND r.語言 = l.簡稱
            ORDER BY c.rank, c.vaIndex, c.漢字, l.sort_order, l.rowid
            """, query, requestedCharacters, ORDER, selected);
        return CustomResults.arrange(db.rawQuery(sql, args.toArray(new String[0])));
    }

    public static Cursor directSearch(String hz) {
        // Search for a single Chinese character without any conversions
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_LANG);
        String[] projection = {"'" + hz + "' AS 漢字", "語言", "讀音", "註釋", "'' AS variants"};
        String languageClause;
        if ("□".equals(hz)) {
            // Maps and the notebook must not reopen an unrestricted query for the same placeholder.
            String[] scope = unknownScope(Pref.getLabel(), getVisibleLanguages());
            if (scope == null || scope.length == 0)
                return new android.database.MatrixCursor(new String[]{"漢字", "語言", "讀音", "註釋", "variants"});
            languageClause = getLanguageClause(filterIslandHistory(scope), true);
        } else {
            languageClause = getLanguageClause();
        }
        String selection = String.format("字組 MATCH '%s' %s", hz, languageClause);
        String query = qb.buildQuery(projection, selection, null, null, null, null);
        return db.rawQuery(query, null);
    }

    public static Cursor getDictCursor(String hz) {
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_NAME);
        String[] projection = {"*"};
        String selection = "漢字 MATCH ?";
        String query = qb.buildQuery(projection, selection, null, null, null, null);
        String[] args = {hz};
        return db.rawQuery(query, args);
    }

    public static Cursor getInputCursor(String input) {
        if (TextUtils.isEmpty(input) || isHzInput()) return null;
        // Component expressions belong to the dictionary, not the keyboard's FTS suggestions.
        if ((input.contains("*") || input.contains("＊"))
                && Pref.getInt(R.string.pref_key_type) == SEARCH.YIN.ordinal()) return null;
        String lang = Pref.getShape();
        boolean isYinPrompt = isYinPrompt();
        boolean isYinInput = isYinInput();
        boolean isYinLang = isYinLang();
        if (isYinInput || isYinPrompt) lang = Pref.getLabel();
        if (TextUtils.isEmpty(lang) || isLanguageHZ(lang)) lang = CMN;
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        String[] projection = {HZ, (isYinInput || isYinPrompt || isYinLang) ? "讀音" : lang, "rowid as _id"};
        String selection = "";
        String field = isYinPrompt ? HZ : lang;
        if (isYinPrompt) {
            String charset = getCharsetSelect(2);
            String va = "";
            if (Pref.getBool(R.string.pref_key_allow_variants, true)) {
                va = " OR " + VA + ":" + input;
            }
            if (charset.contains("AND")) {
                selection = String.format("%s MATCH \"%s:%s %s\" %s", TABLE_NAME, field, input, va, charset);
            } else {
                selection = String.format("%s MATCH \"%s:%s %s%s\"", TABLE_NAME, field, input, va, charset);
            }
            qb.setTables("mcpdict, langs");
            selection += String.format(" AND 語言 match '%s' AND 字組 MATCH 漢字", lang);
            String[] projection2 = {HZ, "讀音", "langs.rowid as _id"};
            String query = qb.buildQuery(projection2, selection, null, null, "讀音", "0,100");
            return db.rawQuery(query, null);
        }
        List<String> keywords = normInput(field, input);
        if (keywords.isEmpty()) return null;
        String inputs = String.join(" OR ", keywords);
        if (isYinInput || isYinLang) {
            qb.setTables(String.format("mcpdict, (select 字組, 讀音 from langs where 語言 match '%s' and 讀音 match '%s')", lang, inputs));
            selection = String.format("漢字 match replace(字組, ' ', ' OR ') AND 讀音 match '%s'", inputs);
            String query = qb.buildQuery(projection, selection, null, null, null, "0,100");
            return db.rawQuery(query, null);
        } else {
            qb.setTables(TABLE_NAME);
            String charset = getCharsetSelect(0);
            if (TextUtils.isEmpty(charset)) {
                selection = String.format("%s MATCH ?", field);
            } else if (charset.contains("AND")) {
                selection = String.format("%s MATCH ? %s", field, charset);
            }
            String query = qb.buildQuery(projection, selection, null, null, field, "0,100");
            return db.rawQuery(query, new String[]{inputs});
        }
    }

    public static void initFQ() {
        FQ = Pref.getStr(R.string.pref_key_fq, Pref.getString(R.string.default_fq));
        ORDER = FQ.replace(_FQ, _ORDER);
        COLOR = FQ.replace(_FQ, _COLOR);
        DIVISIONS = getFieldByLabel(HZ, FQ).split(",");
        LABELS = queryLabel(FQ + " is not null");
    }

    private static void initArrays() {
        if (COLUMNS != null || db == null) return;
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_NAME);
        String[] projection = {"*"};
        String selection = "rowid = 1";
        String query = qb.buildQuery(projection, selection,  null, null, null, null);
        Cursor cursor = db.rawQuery(query, null);
        cursor.moveToFirst();
        COLUMNS = cursor.getColumnNames();
        COL_HZ = getColumnIndex(HZ);
        COL_SW = getColumnIndex(SW);
        COL_JY = getColumnIndex(JY);
        COL_ZX = getColumnIndex(ZX);
        COL_BJJS = getColumnIndex(BJJS);
        COL_VA = getColumnIndex(VA);
        COL_HD = getColumnIndex(HD);
        COL_GYHZ = getColumnIndex(GYHZ);
        COL_KX = getColumnIndex(KX);
        COL_FIRST_DICT = COL_SW;
        COL_LAST_DICT = COL_HD;
        COL_FIRST_INFO = COL_VA;
        COL_LAST_INFO = COLUMNS.length - 2;
        COL_FIRST_SHAPE = COL_VA + 2;
        COL_LAST_SHAPE = COL_LAST_INFO;
        cursor.close();
        ArrayList<String> arrayList = new ArrayList<>();
        for(int col = COL_FIRST_DICT; col <= COL_LAST_DICT; col++) {
            arrayList.add(getLanguageByLabel(COLUMNS[col]));
        }
        DICTIONARY_COLUMNS = arrayList.toArray(new String[0]);
        arrayList.clear();
        arrayList.add(Pref.getString(R.string.yin_code));
        arrayList.add(Pref.getString(R.string.yin_input));
        arrayList.add(GY);
        arrayList.add(CMN);
        arrayList.add(HK);
        arrayList.add(TW);
        arrayList.add(DGY);
        arrayList.add(KOR);
        arrayList.add(VI);
        arrayList.add(Pref.getString(R.string.shape_code));
        arrayList.addAll(Arrays.asList(COLUMNS).subList(COL_FIRST_SHAPE, COL_LAST_SHAPE + 1));
        SHAPE_COLUMNS = arrayList.toArray(new String[0]);
    
        qb.setTables(TABLE_INFO);
        query = qb.buildQuery(projection, selection,  null, null, null, null);
        cursor = db.rawQuery(query, null);
        cursor.moveToFirst();
        arrayList.clear();
        for(String s: cursor.getColumnNames()) {
            if (s.endsWith(_FQ)) arrayList.add(s);
        }
        // skip subfq
        arrayList.remove(arrayList.size() - 1);
        FQ_COLUMNS = arrayList.toArray(new String[0]);
        cursor.close();
    }

    public static String[] getDictionaryColumns() {
        initArrays();
        return DICTIONARY_COLUMNS;
    }

    public static String[] getShapeColumns() {
        initArrays();
        return SHAPE_COLUMNS;
    }

    private static String[] query(String col, String selection, String args) {
        if (db == null) return null;
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_INFO);
        String[] projection = {col};
        String query = qb.buildQuery(projection, selection,  null, null, ORDER, null);
        Cursor cursor = db.rawQuery(query, TextUtils.isEmpty(args) ? null : new String[]{String.format("\"%s\"", args)});
        cursor.moveToFirst();
        int n = cursor.getCount();
        String[] a = new String[n];
        for (int i = 0; i < n; i++) {
            String s = cursor.getString(0);
            a[i] = s;
            cursor.moveToNext();
        }
        cursor.close();
        return a;
    }

    private static String[] queryLabel(String selection) {
        return queryLabel(selection, null);
    }

    private static String[] queryLabel(String selection, String args) {
        return query(LABEL, String.format("%s and rowid > 1", selection), args);
    }

    public static Cursor getLanguageCursor(CharSequence constraint, String filter) {
        SQLiteDatabase database = db;
        if (database == null) return null;
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_INFO);
        String[] projection = {LANGUAGE, "rowid as _id"};
        String input = "";
        if (!TextUtils.isEmpty(constraint)) {
            String[] inputs = OpenCC.convertAll("LANGUAGE LIKE '%"+constraint+"%'");
            input = String.join(" OR ", inputs).replace("LANGUAGE", LANGUAGE);
        }
        if (constraint != null && constraint.length() >= 2) {
            String[] locations = OpenCC.convertAll("LOCATION LIKE '%"+constraint+"%'");
            String location = String.join(" OR ", locations).replace("LOCATION", "地點");
            input += " OR " + location;
        }
        if (!TextUtils.isEmpty(input)) input = String.format(" AND (%s)", input);
        String query = qb.buildQuery(projection, String.format("音節數 is not null %s %s", input, filter),  null, null, ORDER, null);
        Cursor cursor = database.rawQuery(query, null);
        if (TextUtils.isEmpty(constraint) || cursor.getCount() > 0) return cursor;
        cursor.close();
        return getLanguageCursor("", filter);
    }

    public static Cursor getCustomLanguageCursor(CharSequence constraint, String filter, Set<String> selectedLanguages) {
        SQLiteDatabase database = db;
        if (database == null) return null;
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_INFO);
        String[] projection = {LANGUAGE, "rowid as _id"};
        String input = "";
        if (!TextUtils.isEmpty(constraint)) {
            String[] inputs = OpenCC.convertAll("LANGUAGE LIKE '%" + constraint + "%'" );
            input = String.join(" OR ", inputs).replace("LANGUAGE", LANGUAGE);
        }
        if (constraint != null && constraint.length() >= 2) {
            String[] locations = OpenCC.convertAll("LOCATION LIKE '%" + constraint + "%'" );
            String location = String.join(" OR ", locations).replace("LOCATION", "地點");
            input += " OR " + location;
        }
        if (!TextUtils.isEmpty(input)) input = String.format(" AND (%s)", input);

        String order = ORDER;
        if (selectedLanguages != null && !selectedLanguages.isEmpty()) {
            ArrayList<String> selected = new ArrayList<>();
            for (String lang : selectedLanguages) {
                if (TextUtils.isEmpty(lang)) continue;
                selected.add(lang);
            }
            if (!selected.isEmpty()) {
                StringBuilder sb = new StringBuilder("CASE");
                int rank = 0;
                for (int i = selected.size() - 1; i >= 0; i--) {
                    String escaped = selected.get(i).replace("'", "''");
                    sb.append(" WHEN ")
                            .append(LANGUAGE)
                            .append(" = '")
                            .append(escaped)
                            .append("' THEN ")
                            .append(rank++);
                }
                sb.append(" ELSE 999 END");
                order = sb + ", " + ORDER;
            }
        }

        String query = qb.buildQuery(projection, String.format("音節數 is not null %s %s", input, filter), null, null, order, null);
        Cursor cursor = database.rawQuery(query, null);
        if (TextUtils.isEmpty(constraint) || cursor.getCount() > 0) return cursor;
        cursor.close();
        return getCustomLanguageCursor("", filter, selectedLanguages);
    }

    public static String[] getLanguages() {
        initArrays();
        if (LANGUAGES == null) {
            LANGUAGES = query(LANGUAGE, SYLLABLES + " is not null", null);
        }
        return LANGUAGES;
    }

    public static String[] getArrays(String col) {
        initArrays();
        return getFieldByLabel(HZ, col).split(",");
    }

    public static String[] getLanguageDisplayOrder() {
        return queryLabel("1");
    }

    public static String[] getLabels() {
        initArrays();
        if (LABELS == null) {
            LABELS = queryLabel(FQ + " is not null");
        }
        return LABELS;
    }

    public static String[] getLabelsByFq(String type) {
        if (type.contentEquals("*")) return getLabels();
        if (TextUtils.isEmpty(type)) return null;
        return queryLabel(String.format("%s MATCH ?", FQ), type);
    }

    public static int getColumnIndex(String lang) {
        initArrays();
        for (int i = 0; i < COLUMNS.length; i++) {
            if (COLUMNS[i].contentEquals(lang)) return i;
        }
        return -1;
    }

    public static String getColumn(int i) {
        initArrays();
        return i < 0 ? "" : COLUMNS[i];
    }

    private static String matchEditors(String value) {
        ArrayList<String> array = new ArrayList<>();
        for (String s: DB.EDITOR_COLUMNS) {
            array.add(String.format("%s:%s", s, value));
        }
        return String.join(" OR ", array);
    }

    public static String[] getVisibleLanguages() {
        FILTER filter = Pref.getFilter();
        String label = Pref.getLabel();
        switch (filter) {
            case AREA -> {
                int level = Pref.getInt(R.string.pref_key_area_level);
                String province = Pref.getProvince();
                StringBuilder sb = new StringBuilder();
                if (!TextUtils.isEmpty(province)) sb.append(String.format("%s:%s", DB.PROVINCE, province));
                if (level > 0) {
                    String[] levels = Pref.getStringArray(R.array.entries_area_level);
                    sb.append(String.format(" 行政區級別:%s", levels[level]));
                }
                if (!TextUtils.isEmpty(sb)) return queryLabel(String.format("info MATCH '%s'", sb));
            }
            case RECOMMEND -> {
                String value = Pref.getStr(R.string.pref_key_recommend, "");
                if (TextUtils.isEmpty(value)) break;
                return queryLabel(String.format("%s MATCH '%s'", DB.RECOMMEND, value));
            }
            case EDITOR -> {
                String value = Pref.getStr(R.string.pref_key_editor, "");
                if (TextUtils.isEmpty(value)) break;
                return queryLabel(String.format("info MATCH '%s'", matchEditors(value)));
            }
            case DIVISION -> {
                String division = Pref.getDivision();
                if (TextUtils.isEmpty(division)) break;
                String[] a = DB.getLabelsByFq(division);
                if (a != null && a.length > 0) {
                    return a;
                }
            }
            case CUSTOM -> {
                return CustomSchemes.visibleEntries().stream().map(CustomSchemes.DisplayEntry::label)
                        .distinct().toArray(String[]::new);
            }
            case CURRENT -> {
                ArrayList<String> array = new ArrayList<>();
                if (!TextUtils.isEmpty(label) && !isLanguageHZ(label)) array.add(label);
                boolean pfg = Pref.getBool(R.string.pref_key_pfg, false);
                if (pfg) {
                    if(!label.contentEquals(GY)) array.add(GY);
                    if(!label.contentEquals(CMN)) array.add(CMN);
                    if(!label.contentEquals(CMN_TW)) array.add(CMN_TW);
                }
                return array.toArray(new String[0]);
            }
        }
        return new String[]{};
    }

    public static String characterVisibilityClause() {
        Pref.LanguageVisibility visibility = Pref.languageVisibility(false);
        // The historical field stores a colour for historical readings, and zero otherwise.
        return (visibility.islands() ? "" : " AND CAST(方言島 AS TEXT) IS NOT '1'")
                + (visibility.history() ? "" : " AND COALESCE(CAST(歷史音 AS TEXT), '0') IN ('0','')");
    }

    public static String getLanguageClause() {
        String[] selected = getVisibleLanguages();
        return getLanguageClause(filterIslandHistory(selected), selected.length > 0);
    }

    private static String getLanguageClause(String[] languages, boolean explicitSelection) {
        if (languages.length > 0) {
            return String.format("AND 語言 MATCH '%s'", String.join(" OR ", languages));
        }
        if (explicitSelection || Pref.getFilter() == FILTER.CUSTOM) return "AND FALSE";
        String filter = characterVisibilityClause();
        return filter.isEmpty() ? "" : "AND 語言 IN (SELECT 簡稱 FROM info WHERE 音節數 IS NOT NULL" + filter + ")";
    }

    private static String[] filterIslandHistory(String[] languages) {
        if (languages.length == 0) return languages;
        String filter = characterVisibilityClause();
        if (filter.isEmpty()) return languages;
        // Retain the user's display order, including empty reading columns in table mode.
        Set<String> allowed = new java.util.HashSet<>(Arrays.asList(queryLabel("音節數 IS NOT NULL" + filter)));
        return Arrays.stream(languages).filter(allowed::contains).toArray(String[]::new);
    }

    public static boolean isLanguageHZ(String lang) {
        return lang.contentEquals(HZ);
    }

    public static boolean hasTone(String lang) {
        return getToneName(lang) != null;
    }

    public static Cursor getCursor(String sql) {
        if (db == null) return null;
        Cursor cursor = db.rawQuery(sql, null);
        if (cursor.getCount() == 0) {
            cursor.close();
            return null;
        }
        cursor.moveToFirst();
        return cursor;
    }

    public static String getResult(String sql) {
        Cursor cursor = getCursor(sql);
        if (cursor == null) return null;
        StringBuilder sb = new StringBuilder();
        for (cursor.moveToFirst(); !cursor.isAfterLast(); cursor.moveToNext()) {
            if (cursor.isNull(0)) continue;
            sb.append(cursor.getString(0));
            sb.append(" ");
        }
        cursor.close();
        return sb.toString().trim();
    }

    public static String getField(String selection, String lang, String field) {
        if (db == null) return "";
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(TABLE_INFO);
        String[] projection = {String.format("\"%s\", \"%s\"", field, selection)};
        String query = qb.buildQuery(projection, selection + " MATCH ?",  null, null, null, null);
        Cursor cursor = db.rawQuery(query, new String[]{String.format("\"%s\"", lang)});
        String s = "";
        int n = cursor.getCount();
        if (n > 0) {
            cursor.moveToFirst();
            s = cursor.getString(0);
            for (int i = 1; i < n; i++) {
                cursor.moveToNext();
                String l = cursor.getString(1);
                if (!TextUtils.isEmpty(l) && l.contentEquals(lang)) {
                    s = cursor.getString(0);
                }
            }
        }
        cursor.close();
        if (TextUtils.isEmpty(s)) s = "";
        return s;
    }

    public static String getFieldByLabel(String lang, String field) {
        return getField(LABEL, lang, field);
    }

    public static String getFieldByLanguage(String lang, String field) {
        return getField(LANGUAGE, lang, field);
    }

    public static String getLabelByLanguage(String lang) {
        return getFieldByLanguage(lang, LABEL);
    }

    public static String getLabel(String lang) {
        return lang;
    }

    public static String getLabel(int i) {
        return getColumn(i);
    }

    public static int parseColor(String c, int i) {
        if (TextUtils.isEmpty(c)) return Color.BLACK;
        if (c.contains(",")) c = c.split(",")[i];
        return Color.parseColor(c);
    }
    public static int getColor(String lang, int i) {
        initArrays();
        String c = getFieldByLabel(lang, COLOR);
        if (TextUtils.isEmpty(c)) c = getFieldByLabel(lang, FIRST_FQ.replace(_FQ, _COLOR));
        return parseColor(c, i);
    }

    public static int getColor(String lang) {
        return getColor(lang, 0);
    }

    public static int getSubColor(String lang) {
        return getColor(lang, 1);
    }

    public static int getHistoryColor(String lang) {
        String c = getFieldByLabel(lang, "歷史音");
        if (TextUtils.isEmpty(c) || c.contentEquals("0")) return Color.TRANSPARENT;
        c = c.trim();
        try {
            return parseColor(c, 0);
        } catch (Exception e) {
            return Color.TRANSPARENT;
        }
    }

    public static String getDictName(String lang) {
        return getFieldByLabel(lang, "網站");
    }

    public static String getDictLink(String lang) {
        return getFieldByLabel(lang, "網址");
    }

    public static String getLanguageByLabel(String label) {
        return getFieldByLabel(label, LANGUAGE);
    }

    /** Shared language-info layout, originally used by the character-table introduction. */
    public static String formatLanguageInfo(String language, Iterable<String> fields,
            java.util.function.Function<String, String> readField,
            java.util.function.BiFunction<String, String, String> renderValue) {
        StringBuilder result = new StringBuilder();
        result.append(String.format(Locale.getDefault(), "<b>%s</b>：%s<br>",
                Pref.getString(R.string.name), language));
        for (String field : fields) {
            if (TextUtils.isEmpty(field)) {
                result.append("<br>");
                continue;
            }
            String value = readField.apply(field);
            if (TextUtils.isEmpty(value) || value.contentEquals("/")) continue;
            if (field.endsWith(_FQ)) {
                value = value.replace(",", " ,").trim();
                if (!field.contentEquals(YINDIAN_FQ)) value = value.split(",")[0].trim();
                if (TextUtils.isEmpty(value)) continue;
            }
            result.append(String.format(Locale.getDefault(), "<b>%s</b>：%s<br>",
                    divisionTitle(field), renderValue.apply(field, value)));
        }
        return result.toString();
    }

    public static String getIntro(String language) {
        return getIntro(language, true);
    }

    private static String getIntro(String language, boolean respectCharacterFilter) {
        if (db == null) return "";
        if (TextUtils.isEmpty(language) || (respectCharacterFilter && Pref.getFilter() == FILTER.HZ)) language = HZ;
        String intro = TextUtils.isEmpty(language) ? "" : getFieldByLanguage(language, "說明");
        if (isLanguageHZ(language)) {
            StringBuilder sb = new StringBuilder();
            String[] fields = new String[] {"版本"};
            for (String field: fields) {
                sb.append(String.format(Locale.getDefault(), "%s：%s<br>", field, getFieldByLanguage(language, field)));
            }
            // Same-day upgrades can retain the previous packaged introduction in SQLite.
            sb.append(intro.replace("此前因名稱相似且寄于漢字音典發佈，引發較多爭議，現不再默認提供。", ""));
            intro = sb.toString();
        } else {
            String selectedLanguage = language;
            ArrayList<String> fields = new ArrayList<>(Arrays.asList("地點", "經緯度"));
            fields.addAll(Arrays.asList(FQ_COLUMNS));
            fields.addAll(Arrays.asList("音典過渡分區", "字數", "□數", SYLLABLES, "不帶調音節數", "", "作者", "錄入人", "維護人", "版本", "文件名", "字表來源", "參考文獻", "補充閲讀", "發音合作人", "字表修改情況", "字表品質", "字表品質説明", ""));
            intro = formatLanguageInfo(language, fields,
                    field -> getFieldByLanguage(selectedLanguage, field),
                    (field, value) -> field.contentEquals("文件名")
                            ? String.format("<a href=\"https://github.com/osfans/MCPDict/blob/master/tools/tables/data/%s\">%s</a>", value, value)
                            : value) + intro.replace("\n", "<br>");
        }
        return intro;
    }

    public static boolean isMainPage(String language) {
        return (TextUtils.isEmpty(language) || isLanguageHZ(language) || Pref.getFilter() == FILTER.HZ);
    }

    /** Exact matches for saved readings, independent of current filters, variants and display settings. */
    public static Cursor memoReadings(String label, String head) {
        String lang = "\"" + label.replace("\"","\"\"") + "\"";
        String hz = "\"" + head.replace("\"","\"\"") + "\"";
        return db.rawQuery("SELECT 讀音,註釋 FROM langs WHERE 語言 MATCH ? AND 字組 MATCH ?"
                + " AND 語言=? AND instr(' '||字組||' ',' '||?||' ')>0 ORDER BY rowid",
                new String[]{lang,hz,label,head});
    }

    public static Cursor memoTables() {
        return db.rawQuery("SELECT 簡稱,語言,版本,文件名 FROM info WHERE 音節數 IS NOT NULL",null);
    }

    public static String characterVersion() {
        return getFieldByLanguage(HZ, "版本");
    }

    public static String projectIntroduction() {
        // Older databases have just 字表數. Newer ones also include 詞表數 and 詞條數.
        return getIntro(null).replaceFirst(
                "^(?:(?:版本|字表數|詞表數|詞條數)[:：][0-9,-]+(?:<br\\s*/?>|\\s)*)+", "");
    }

    public record CatalogEntry(String label, String name, String version, String count,
                               String boxes, String syllables, String toneless) {
        public CatalogEntry(String label, String name, String version, String count) {
            this(label, name, version, count, null, null, null);
        }
    }

    public static List<CatalogEntry> characterCatalog() {
        List<CatalogEntry> rows = new ArrayList<>();
        if (db == null || FQ == null) return rows;
        try (Cursor cursor = db.rawQuery("SELECT 簡稱, 語言, 版本, 字數, □數, 音節數, 不帶調音節數"
                + " FROM info WHERE rowid > 1 AND " + FQ + " IS NOT NULL"
                + characterVisibilityClause() + " ORDER BY 版本 DESC, " + ORDER, null)) {
            while (cursor.moveToNext()) {
                rows.add(new CatalogEntry(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                        cursor.getString(3), cursor.getString(4), cursor.getString(5), cursor.getString(6)));
            }
        }
        return rows;
    }

    // Suggestions and direct submissions must match the same language even if the user
    // types a simplified name, a label, a place, or a different width of hyphen.
    static Cursor longTextLanguages(CharSequence constraint) {
        SQLiteDatabase database = db;
        if (database == null) return null;
        String name = constraint == null ? "" : constraint.toString().trim();
        if (name.isEmpty()) {
            return database.rawQuery("SELECT 語言, rowid AS _id, 簡稱, 3 AS priority FROM info "
                    + "WHERE 音節數 IS NOT NULL ORDER BY " + ORDER + ", rowid", null);
        }
        String normalized = name.replace('－', '-').replace('—', '-').replace('–', '-');
        List<String> args = new ArrayList<>(Arrays.asList(OpenCC.convertAll(normalized)));
        String placeholders = String.join(",", Collections.nCopies(args.size(), "(?)"));
        args.add(name);
        String sql = "WITH forms(value) AS (VALUES " + placeholders + ") "
                + "SELECT 語言, rowid AS _id, 簡稱, CASE WHEN 語言=? THEN 0 "
                + "WHEN replace(語言,'－','-') IN (SELECT value FROM forms) THEN 1 "
                + "WHEN replace(簡稱,'－','-') IN (SELECT value FROM forms) THEN 2 "
                + "ELSE 3 END AS priority FROM info WHERE 音節數 IS NOT NULL AND EXISTS "
                + "(SELECT 1 FROM forms WHERE instr(replace(語言,'－','-'),value)>0 "
                + "OR instr(replace(簡稱,'－','-'),value)>0 OR instr(地點,value)>0) "
                + "ORDER BY priority, " + ORDER + ", rowid";
        return database.rawQuery(sql, args.toArray(new String[0]));
    }

    record TextReading(String sound, String note) {}

    // Query one language, independently of the character search's filters and 100-key limit.
    // Only the lookup is deduplicated. The view annotates each occurrence in the original text.
    static Map<String, List<TextReading>> longTextReadings(String label, String text) {
        Set<String> requested = new LinkedHashSet<>();
        text.codePoints().filter(cp -> HanZi.isHz(cp) && !HanZi.isUnknown(cp))
                .forEach(cp -> requested.add(HanZi.toHz(cp)));
        if (requested.isEmpty()) return Collections.emptyMap();

        // The same simplified character can map to several headwords, e.g. 发 -> 發, 髮.
        Map<String, Set<String>> forms = new HashMap<>();
        Set<String> wanted = new HashSet<>(requested);
        List<String> keys = new ArrayList<>(requested);
        for (int i = 0; i < keys.size(); i += 128) {
            if (Thread.currentThread().isInterrupted()) return Collections.emptyMap();
            String match = String.join(" OR ", keys.subList(i, Math.min(i + 128, keys.size())));
            try (Cursor c = db.rawQuery("SELECT 漢字,異體字 FROM mcpdict WHERE 異體字 MATCH ? ORDER BY rowid",
                    new String[]{match})) {
                while (c.moveToNext()) {
                    String head = c.getString(0);
                    wanted.add(head);
                    for (String form : c.getString(1).split(" ")) {
                        if (requested.contains(form)) {
                            forms.computeIfAbsent(form, k -> new LinkedHashSet<>()).add(head);
                        }
                    }
                }
            }
        }

        Map<String, Map<String, TextReading>> found = new HashMap<>();
        String match = "\"" + label.replace("\"", "\"\"") + "\"";
        try (Cursor c = db.rawQuery("SELECT 字組,讀音,註釋 FROM langs WHERE 語言 MATCH ? AND 語言=? ORDER BY rowid",
                new String[]{match, label})) {
            while (c.moveToNext()) {
                if (Thread.currentThread().isInterrupted()) return Collections.emptyMap();
                String raw = c.getString(1);
                if (TextUtils.isEmpty(raw)) continue;
                String sound = raw.replaceAll("\\(.*?\\)", "").trim();
                if (sound.isEmpty()) continue;
                for (String hz : c.getString(0).split(" ")) {
                    if (!wanted.contains(hz)) continue;
                    String note = DisplayHelper.formatJS(hz, c.getString(2));
                    Map<String, TextReading> choices = found.computeIfAbsent(hz, k -> new LinkedHashMap<>());
                    TextReading previous = choices.get(sound);
                    if (previous == null || previous.note().isEmpty()) {
                        choices.put(sound, new TextReading(sound, note));
                    }
                }
            }
        }
        Map<String, List<TextReading>> result = new HashMap<>();
        for (String hz : requested) {
            Map<String, TextReading> choices = found.get(hz);
            if (choices == null && forms.containsKey(hz)) {
                choices = new LinkedHashMap<>();
                for (String head : forms.get(hz)) {
                    Map<String, TextReading> alternatives = found.get(head);
                    if (alternatives != null) alternatives.forEach(choices::putIfAbsent);
                }
            }
            if (choices != null && !choices.isEmpty()) result.put(hz, new ArrayList<>(choices.values()));
        }
        return result;
    }

    private static volatile Map<String, String> homophoneForms;

    // The index refers to characters in rowid order, not to a copy of the displayed table.
    public static List<HomophoneTable.Row> homophones(String label) {
        List<HomophoneTable.Entry> entries = new ArrayList<>();
        String match = "\"" + label.replace("\"", "\"\"") + "\"";
        try (Cursor c = db.rawQuery("SELECT 字組,讀音,註釋 FROM langs WHERE 語言 MATCH ? AND 語言=? ORDER BY rowid",
                new String[]{match, label})) {
            while (c.moveToNext()) {
                if (Thread.currentThread().isInterrupted()) return Collections.emptyList();
                String sound = c.getString(1);
                String note = c.getString(2);
                for (String ch : c.getString(0).split(" ")) {
                    if (!ch.isEmpty()) entries.add(new HomophoneTable.Entry(sound, ch, DisplayHelper.formatJS(ch, note)));
                }
            }
        }
        int[] order = homophoneOrder(label);
        Map<String, String> forms = Collections.emptyMap();
        if (order.length > 0) {
            try {
                forms = getHomophoneForms();
            } catch (RuntimeException error) {
                Log.w("Homophones", "Using dictionary forms for " + label, error);
                order = new int[0];
            }
        }
        return HomophoneTable.arrange(entries, order, forms,
                raw -> DisplayHelper.getAnalysisSource(label, raw),
                body -> DisplayHelper.getAnalysisIPA(label, body),
                order.length == 0 ? homophoneToneCategories(label) : Collections.emptyMap(),
                order.length == 0 ? HomophoneOrder.forLabel(label,Pref.getStringArray(R.array.homophone_order))
                        : HomophoneOrder.DEFAULT);
    }

    private static Map<String,String> homophoneToneCategories(String label) {
        JSONObject tones = getToneName(label);
        if (tones == null) return Collections.emptyMap();
        Map<String,String> categories = new HashMap<>();
        for (var keys = tones.keys(); keys.hasNext();) {
            String code = keys.next();
            JSONArray styles = tones.optJSONArray(code);
            if (styles == null) continue;
            String category = styles.optString(1,"").trim();
            if (category.matches("[0-9]+[a-z=]?")) categories.put(code,category);
        }
        return categories;
    }

    private static int[] homophoneOrder(String label) {
        try (Cursor schema = db.rawQuery("SELECT 1 FROM sqlite_master WHERE name='homophone_order'", null)) {
            if (schema.moveToFirst()) {
                try (Cursor c = db.rawQuery("SELECT 順序 FROM homophone_order WHERE 語言=?", new String[]{label})) {
                    if (c.moveToFirst()) return readHomophoneOrder(c.getBlob(0));
                }
            }
        } catch (IOException | RuntimeException error) {
            Log.w("Homophones", "Using automatic order for " + label, error);
        }
        return new int[0];
    }

    // Keep only the last language's explicit onset boundaries. No characters or notes are cached.
    private record Boundaries(String label, boolean sourceOrder, Map<String, Integer> splits) {}
    private static volatile Boundaries lastBoundaries;

    static HomophoneTable.Parts readingParts(String label, String raw) {
        Boundaries index = lastBoundaries;
        if (index == null || !label.equals(index.label())) {
            int[] order = homophoneOrder(label);
            Map<String, Integer> splits = new HashMap<>();
            if (Arrays.stream(order).anyMatch(ref -> ref < 0)) {
                // References count individual characters, including those grouped in one langs row.
                List<String> sounds = new ArrayList<>();
                String match = "\"" + label.replace("\"", "\"\"") + "\"";
                try (Cursor c = db.rawQuery("SELECT 字組,讀音 FROM langs WHERE 語言 MATCH ? AND 語言=? ORDER BY rowid",
                        new String[]{match, label})) {
                    while (c.moveToNext()) {
                        String sound = c.getString(1);
                        for (String ch : c.getString(0).split(" ")) if (!ch.isEmpty()) sounds.add(sound);
                    }
                }
                int boundary = -1;
                for (int ref : order) {
                    if (ref < 0) boundary = -1 - ref;
                    else if (!sounds.isEmpty()) {
                        splits.putIfAbsent(sounds.get(ref % sounds.size()), boundary);
                        boundary = -1;
                    }
                }
            }
            lastBoundaries = index = new Boundaries(label, order.length != 0, splits);
        }
        return HomophoneTable.parts(raw, index.splits().getOrDefault(raw, -1), index.sourceOrder(),
                value -> DisplayHelper.getAnalysisSource(label, value),
                body -> DisplayHelper.getAnalysisIPA(label, body));
    }

    private static Map<String, String> getHomophoneForms() {
        if (homophoneForms == null) {
            Map<String, String> forms = new HashMap<>();
            try (Cursor c = db.rawQuery("SELECT 正字,原字 FROM homophone_forms", null)) {
                while (c.moveToNext()) forms.put(c.getString(0), c.getString(1));
            }
            homophoneForms = forms;
        }
        return homophoneForms;
    }

    private static int[] readHomophoneOrder(byte[] data) throws IOException {
        try (JsonReader json = new JsonReader(new InputStreamReader(new InflaterInputStream(
                new ByteArrayInputStream(data)), StandardCharsets.UTF_8))) {
            int[] refs = new int[1024];
            int size = 0;
            json.beginArray();
            while (json.hasNext()) {
                if (size == refs.length) refs = Arrays.copyOf(refs, size * 2);
                refs[size++] = json.nextInt();
            }
            json.endArray();
            return Arrays.copyOf(refs, size);
        }
    }

    public static String getLanguageIntro(String language) {
        return getLanguageIntro(language, true);
    }

    public static String getLanguageIntroForWord(String language) {
        return getLanguageIntro(language, false);
    }

    public static String getLanguageIntro(String language, boolean respectCharacterFilter) {
        initArrays();
        if (TextUtils.isEmpty(language)) language = Pref.getLanguage();
        String intro = getIntro(language, respectCharacterFilter);
        StringBuilder sb = new StringBuilder().append(intro);
        String[] fields = new String[]{"音系說明", "解析日志"};
        for (String field: fields) {
            String text = getFieldByLanguage(language, field).replace("\n", "<br>");
            if (TextUtils.isEmpty(text)) continue;
            sb.append(String.format("<h2>%s</h2>%s", field, text));
        }
        return sb.toString();
    }

    public static String getIntro() {
        initArrays();
        return getIntro(Pref.getLanguage());
    }

    public static JSONObject getToneName(String lang) {
        String s = getFieldByLabel(lang, "聲調");
        if (TextUtils.isEmpty(s)) return null;
        try {
            return new JSONObject(s);
        } catch (JSONException ignored) {
        }
        return null;
    }

    public static boolean isNotLang(String lang) {
        return TextUtils.isEmpty(getFieldByLabel(lang, "方言島")) || isLanguageHZ(lang);
    }

    // SQL columns, saved preferences and exported files use the original keys.
    static String divisionTitle(String key) {
        return YINDIAN_FQ.equals(key) ? Pref.getString(R.string.yindian_division) : key;
    }

    public static String[] getFqColumns() {
        initArrays();
        return FQ_COLUMNS;
    }

    public static String[] getDivisions() {
        initArrays();
        if (DIVISIONS == null) DIVISIONS = getFieldByLabel(HZ, FQ).split(",");
        return DIVISIONS;
    }

    private static String formatIDS(String s) {
        s = s.replace("UCS2003", "2003")
            .replace("G", "陸")
            .replace("H", "港")
            .replace("M", "澳")
            .replace("T", "臺")
            .replace("J", "日")
            .replace("K", "韓")
            .replace("P", "朝")
            .replace("V", "越")
            .replace("U", "統")
            .replace("S", "大")
            .replace("B", "英")
            .replace("2003", "UCS2003")
            .replace(" ", "");
        return s;
    }

    public static String getUnicode(Cursor cursor) {
        String hz = cursor.getString(COL_HZ);
        String s = HanZi.toUnicode(hz);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("<p>【統一碼】%s %s</p>", s, HanZi.getUnicodeExt(hz)));
        for (int j = DB.COL_FIRST_INFO; j <= DB.COL_LAST_INFO; j++) {
            s = cursor.getString(j);
            if (TextUtils.isEmpty(s)) continue;
            if (j == COL_ZX || j == COL_BJJS) s = formatIDS(s);
            s = s.replace(",", " ");
            sb.append(String.format("<p>【%s】%s</p>", getColumn(j), s));
        }
        return sb.toString();
    }

    public static boolean isHzInput() {
        String shape = Pref.getShape();
        return TextUtils.isEmpty(shape) || shape.contentEquals(Pref.getString(R.string.hz_input));
    }

    public static boolean isYinPrompt() {
        return Pref.getShape().contentEquals(Pref.getString(R.string.yin_prompt));
    }

    public static boolean isYinInput() {
        return Pref.getShape().contentEquals(Pref.getString(R.string.yin_input));
    }

    public static boolean isYinLang() {
        String shape = Pref.getShape();
        return shape.contentEquals(GY) || shape.contentEquals(CMN) || shape.contentEquals(HK) || shape.contentEquals(TW) || shape.contentEquals(DGY) || shape.contentEquals(KOR) || shape.contentEquals(VI);
    }

    public static boolean isHzInputCode() {
        String shape = Pref.getShape();
        return isHzInput() || isYinPrompt() || shape.contentEquals(BJJS) || shape.contentEquals(LF) || shape.contentEquals(ZX) || shape.contentEquals(BS);
    }

    @Override
    public void copyDatabaseFromAssets() throws SQLiteAssetException {
        super.copyDatabaseFromAssets();
        OpenCC.initOpenCC();
    }

}
