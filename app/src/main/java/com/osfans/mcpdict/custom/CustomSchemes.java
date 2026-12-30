package com.osfans.mcpdict.custom;

import android.graphics.Color;
import android.database.Cursor;
import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.wordlist.WordDB;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.Pref;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.*;

/** Ordered local classifications, independent of the bundled language database. */
public final class CustomSchemes {
    public static final String ALL_SCOPE = "\u0001ALL";

    public record Entry(String id, String language, String group, String color) {
        public Entry(String language, String group, String color) {
            this(UUID.randomUUID().toString(), language, normalizeGroup(group), color);
        }
    }
    public static final class Scheme {
        public String name;
        String link = "";
        public boolean linked() { return !link.isEmpty(); }
        public final List<Entry> entries = new ArrayList<>();
        public final LinkedHashSet<String> groups = new LinkedHashSet<>();
        public final List<String> groupOrder = new ArrayList<>();
        public final LinkedHashMap<String, String> colors = new LinkedHashMap<>();
        public Scheme(String name) { this.name = name; }
    }
    public record DisplayEntry(String key, String label, String language, String group, String color) {}
    record Language(String label, String place, boolean island, boolean historical) {}
    private CustomSchemes() {}

    public static final Store CHARACTERS = new Store(false);
    public static final Store WORDS = new Store(true);

    // Existing character-only callers use the default store.
    public static List<Scheme> load() { return CHARACTERS.load(); }
    public static void save(List<Scheme> schemes, String current) { CHARACTERS.save(schemes, current); }
    public static String currentName() { return CHARACTERS.currentName(); }
    public static Scheme current() { return CHARACTERS.current(); }
    public static String[] names() { return CHARACTERS.names(); }
    public static void select(String name) { CHARACTERS.select(name); }
    public static boolean create(String name) { return CHARACTERS.create(name); }
    public static void replaceCurrent(Scheme updated) { CHARACTERS.replaceCurrent(updated); }
    public static boolean rename(String name) { return CHARACTERS.rename(name); }
    public static boolean delete() { return CHARACTERS.delete(); }
    public static String scope() { return CHARACTERS.scope(); }
    public static void setScope(String value) { CHARACTERS.setScope(value); }
    public static boolean deduplicate() { return CHARACTERS.deduplicate(); }
    public static void setDeduplicate(boolean on) { CHARACTERS.setDeduplicate(on); }
    public static List<Entry> scopedEntries() { return CHARACTERS.scopedEntries(); }
    public static List<DisplayEntry> visibleEntries() { return CHARACTERS.visibleEntries(); }
    public static Set<String> matchableLanguages() { return CHARACTERS.matchableLanguages(); }
    public static Set<String> languages() { return CHARACTERS.languages(); }
    public static String summary() { return CHARACTERS.summary(); }
    public static List<String> groups() { return CHARACTERS.groups(); }
    public static void reorderGroups(List<String> names) { CHARACTERS.reorderGroups(names); }
    public static void reorderSchemes(List<String> names) { CHARACTERS.reorderSchemes(names); }
    public static boolean renameGroup(String oldName, String newName) { return CHARACTERS.renameGroup(oldName, newName); }
    public static boolean deleteGroup(String name) { return CHARACTERS.deleteGroup(name); }
    public static boolean reparentGroup(String name,String parent) { return CHARACTERS.reparentGroup(name, parent); }
    public static int languageCount(String scope) { return CHARACTERS.languageCount(scope); }
    public static boolean createGroup(String name) { return CHARACTERS.createGroup(name); }
    public static boolean setLanguageGroups(String schemeName, String language, Set<String> targets) { return CHARACTERS.setLanguageGroups(schemeName, language, targets); }
    public static void toggle(String language) { CHARACTERS.toggle(language); }
    public static boolean checked(String language) { return CHARACTERS.checked(language); }
    public static int firstColor(String label) { return CHARACTERS.firstColor(label); }

    public static String normalizeGroup(String name) {
        String group = name.trim().replaceAll("[-/／－]+", "／").replaceAll("^／+|／+$", "");
        return group;
    }

    public static String groupTitle(String name) { return name.isEmpty() ? "未分區" : name; }

    public static String displayGroup(String name) { return groupTitle(name).replace('／', '-'); }

    public static String parentGroup(String path) {
        int split=path.lastIndexOf('／');return split<0?"":path.substring(0,split);
    }

    public static List<String> hierarchicalGroups(Collection<String> paths, List<String> order) {
        Set<String> all=new LinkedHashSet<>();
        for(String full:paths){String path="";for(String part:full.split("／")){if(part.isEmpty())continue;path=path.isEmpty()?part:path+"／"+part;all.add(path);}}
        Map<String,Integer> rank=new HashMap<>();for(int i=0;i<order.size();i++)rank.put(order.get(i),i);
        Map<String,List<String>> children=new LinkedHashMap<>();
        for(String path:all)children.computeIfAbsent(parentGroup(path),key->new ArrayList<>()).add(path);
        for(List<String> siblings:children.values())siblings.sort(Comparator.comparingInt(path->rank.getOrDefault(path,Integer.MAX_VALUE)));
        List<String> result=new ArrayList<>();appendGroups("",children,result);return result;
    }

    private static void appendGroups(String parent,Map<String,List<String>> children,List<String> result) {
        for(String child:children.getOrDefault(parent,Collections.emptyList())){result.add(child);appendGroups(child,children,result);}
    }

    public static boolean moveGroupBranch(List<String> paths,int from,int to) {
        if(from<0||to<0||from>=paths.size()||to>=paths.size()||from==to)return false;
        String moving=paths.get(from),target=paths.get(to);
        if(!parentGroup(moving).equals(parentGroup(target)))return false;
        int end=from+1;while(end<paths.size()&&paths.get(end).startsWith(moving+"／"))end++;
        int targetEnd=to+1;while(targetEnd<paths.size()&&paths.get(targetEnd).startsWith(target+"／"))targetEnd++;
        List<String> block=new ArrayList<>(paths.subList(from,end));paths.subList(from,end).clear();
        int insertion=from<to?targetEnd-block.size():to;paths.addAll(insertion,block);return true;
    }

    private static boolean groupBranch(String path, String root) {
        return path.equals(root) || !root.isEmpty() && path.startsWith(root + "／");
    }

    private static String renamedPath(String path, String old, String replacement) {
        if (old.isEmpty() && path.equals("未分區")) return replacement;
        return groupBranch(path, old) ? replacement + path.substring(old.length()) : path;
    }

    public static boolean isUnclassifiedGroup(String path) {
        return path.isEmpty() || path.equals("未分區") || path.endsWith("／未分區");
    }

    public static boolean requiredUnclassifiedGroup(String name) { return false; }
    /** Reading, saving and sorting never create groups or move/delete memberships. */
    public static void normalizeSubgroups(Scheme scheme) {
        // Migrate legacy empty membership paths to an ordinary root node. The
        // empty path remains reserved for the whole-scheme scope/palette only.
        for(int i=0;i<scheme.entries.size();i++) {
            Entry row=scheme.entries.get(i);
            if(row.group.isEmpty())scheme.entries.set(i,new Entry(row.id,row.language,"未分區",row.color));
        }
        if(scheme.groups.remove(""))scheme.groups.add("未分區");
        // Existing buckets are ordinary user-owned groups, including empty groups.
        Set<String> seen=new HashSet<>();scheme.groupOrder.removeIf(path -> !seen.add(path));
    }

    /** Exact memberships in one scheme, independent of the search scope and deduplication. */
    public static Set<String> languageGroups(Scheme scheme, String language) {
        Set<String> paths = new LinkedHashSet<>();
        for (Entry entry : scheme.entries)
            if (entry.language.equals(language)) paths.add(groupTitle(entry.group));
        return paths;
    }

    public static void prepareManualGroup(Scheme scheme, String group) {
        if (group.isEmpty() || scheme.colors.containsKey(group)
                || scheme.entries.stream().anyMatch(e -> e.group.equals(group))) return;
        int index = (int) scheme.entries.stream().map(Entry::group).filter(s -> !s.isEmpty()).distinct().count();
        scheme.colors.put(group, String.format(Locale.ROOT, "#%06X", Pref.schemeIndexToColor(index) & 0xffffff));
    }

    private static boolean inGroup(Entry entry, String group) {
        return group.isEmpty() || groupTitle(entry.group).equals(group) || entry.group.startsWith(group + "／");
    }

    private static boolean colorMember(Entry entry, String group) {
        return group == null || entry.group.equals(group)
                || !group.isEmpty() && entry.group.startsWith(group + "／");
    }

    private static boolean childColor(String path, String group) {
        return group == null ? !path.isEmpty() : !group.isEmpty() && path.startsWith(group + "／");
    }

    public static boolean hasColorOverrides(Scheme scheme, String group) {
        return scheme.entries.stream().anyMatch(entry -> colorMember(entry, group) && !entry.color.isEmpty())
                || scheme.colors.keySet().stream().anyMatch(path -> childColor(path, group));
    }

    public static void applyOverallColor(Scheme scheme, String group, String value, boolean resetMembers) {
        if (resetMembers) {
            for (int i = 0; i < scheme.entries.size(); i++) {
                Entry entry = scheme.entries.get(i);
                if (colorMember(entry, group)) scheme.entries.set(i, new Entry(entry.id, entry.language, entry.group, ""));
            }
            scheme.colors.keySet().removeIf(path -> childColor(path, group));
        }
        String path = group == null ? "" : group;
        if (value.isEmpty()) scheme.colors.remove(path); else scheme.colors.put(path, value);
    }

    public static int color(String value, String label) {
        return value.isEmpty() ? DB.getColor(label) : Color.parseColor(value);
    }

    /** Selections are local to each tab. A linked pair is committed in one preference edit. */
    public static final class Store {
        public final boolean words;
        private final String storeKey, currentKey, scopeKey, deduplicateKey;
        private volatile Map<String, Language> languageCatalog;

        private Store(boolean words) {
            this.words = words;
            String prefix = words ? "word_" : "";
            storeKey = prefix + "custom_classifications_v2";
            currentKey = prefix + "custom_classification_current";
            scopeKey = prefix + "custom_classification_group";
            deduplicateKey = prefix + "custom_classification_deduplicate";
        }
        public Store other() { return words ? CHARACTERS : WORDS; }
        String title() { return words ? "詞表" : "字表"; }
        int colorKey() { return words ? R.string.word_scheme_colors : R.string.pref_key_custom_language_color_by_scheme; }

        public List<Scheme> load() {
            synchronized (CustomSchemes.class) { return read(); }
        }

        private List<Scheme> read() {
            String stored = Pref.get().getString(storeKey, null);
            if (stored == null) return migrate();
            try {
                JSONArray data = new JSONArray(stored);
                List<Scheme> result = new ArrayList<>();
                for (int i = 0; i < data.length(); i++) {
                    JSONObject source = data.getJSONObject(i);
                    Scheme scheme = new Scheme(source.getString("name"));
                    scheme.link = source.optString("link");
                    JSONArray order = source.optJSONArray("groupOrder");
                    if (order != null) for (int g = 0; g < order.length(); g++) scheme.groupOrder.add(normalizeGroup(order.getString(g)).isEmpty() ? "未分區" : normalizeGroup(order.getString(g)));
                    JSONArray savedGroups = source.optJSONArray("groups");
                    if (savedGroups != null) for (int g = 0; g < savedGroups.length(); g++) scheme.groups.add(groupTitle(normalizeGroup(savedGroups.getString(g))));
                    JSONArray rows = source.getJSONArray("entries");
                    for (int j = 0; j < rows.length(); j++) {
                        JSONObject row = rows.getJSONObject(j);
                        scheme.entries.add(new Entry(row.getString("id"), row.getString("language"),
                                groupTitle(normalizeGroup(row.optString("group"))), row.optString("color")));
                    }
                    JSONObject colors = source.optJSONObject("colors");
                    if (colors != null) for (Iterator<String> it = colors.keys(); it.hasNext();) {
                        String group = it.next();
                        scheme.colors.put(normalizeGroup(group), colors.getString(group));
                    }
                    normalizeSubgroups(scheme);
                    result.add(scheme);
                }
                if (result.isEmpty()) throw new JSONException("No schemes");
                return result;
            } catch (JSONException error) {
                // Preserve the stored data so that recovery never silently overwrites it.
                throw new IllegalStateException("無法讀取自選方案，請保留資料後重新啟動。", error);
            }
        }

        private List<Scheme> migrateWords() {
            List<Scheme> result = new ArrayList<>();
            try {
                JSONObject old = new JSONObject(Pref.getStr(R.string.word_scheme_store, "{}"));
                List<String> names = new ArrayList<>();
                for (Iterator<String> it = old.keys(); it.hasNext();) names.add(it.next());
                Collections.sort(names);
                String[] palette = {"#AD3D3D","#3469AC","#5C8137","#9253A2","#AC7131","#2D8480"};
                for (String name : names) {
                    Scheme scheme = new Scheme(name);
                    JSONArray languages = old.getJSONArray(name);
                    for (int i = 0; i < languages.length(); i++)
                        scheme.entries.add(new Entry(languages.getString(i), "未分區", ""));
                    scheme.colors.put("", palette[result.size() % palette.length]);
                    result.add(scheme);
                }
            } catch (JSONException error) {
                throw new IllegalStateException("無法轉換詞表自選方案，已保留原資料。", error);
            }
            if (result.isEmpty()) result.add(new Scheme("預設方案"));
            String previous = Pref.getStr(R.string.word_scheme_current, "");
            String scope = Pref.getStr(R.string.word_scheme_scope, "");
            String current = result.stream().anyMatch(s -> s.name.equals(previous)) ? previous : result.get(0).name;
            if (result.stream().anyMatch(s -> s.name.equals(scope))) current = scope;
            if (!Pref.get().edit().putString(storeKey, encode(result)).putString(currentKey, current)
                    .putString(scopeKey, "ALL".equals(scope) ? ALL_SCOPE : "").commit())
                throw new IllegalStateException("詞表方案儲存失敗");
            return result;
        }

        private List<Scheme> migrate() {
            if (words) return migrateWords();
            List<Scheme> result = new ArrayList<>();
            try {
                JSONArray legacy = new JSONArray(Pref.getStr(R.string.pref_key_custom_language_schemes, "[]"));
                for (int i = 0; i < legacy.length(); i++) {
                    JSONObject row = legacy.getJSONObject(i);
                    Scheme scheme = new Scheme(row.getString("name"));
                    if (Pref.getBool(R.string.pref_key_custom_language_color_by_scheme, false)) {
                        scheme.colors.put("", String.format(Locale.ROOT, "#%06X", Pref.schemeIndexToColor(i) & 0xffffff));
                    }
                    JSONArray languages = row.optJSONArray("languages");
                    if (languages != null) for (int j = 0; j < languages.length(); j++) {
                        scheme.entries.add(new Entry(languages.getString(j), "", ""));
                    }
                    result.add(scheme);
                }
            } catch (JSONException error) {
                throw new IllegalStateException("無法轉換舊自選方案，原資料已保留。", error);
            }
            if (result.isEmpty()) {
                Scheme scheme = new Scheme(Pref.getString(R.string.custom_scheme_default_name));
                for (String language : Pref.getStrSet(R.string.pref_key_custom_languages)) {
                    scheme.entries.add(new Entry(language, "", ""));
                }
                result.add(scheme);
            }
            String legacyCurrent = Pref.getStr(R.string.pref_key_custom_language_scheme_current, "");
            String current = result.stream().anyMatch(s -> s.name.equals(legacyCurrent)) ? legacyCurrent : result.get(0).name;
            save(result, current);
            return result;
        }

        private String encode(List<Scheme> schemes) {
            if (schemes.isEmpty()) throw new IllegalArgumentException("至少保留一個方案");
            JSONArray data = new JSONArray();
            try {
                Set<String> names = new HashSet<>();
                for (Scheme scheme : schemes) {
                    normalizeSubgroups(scheme);
                    if (scheme.name.trim().isEmpty() || !names.add(scheme.name)) throw new IllegalArgumentException("方案名稱重複或為空");
                    JSONArray rows = new JSONArray();
                    for (Entry row : scheme.entries) rows.put(new JSONObject()
                            .put("id", row.id).put("language", row.language).put("group", row.group).put("color", row.color));
                    data.put(new JSONObject().put("name", scheme.name).put("link", scheme.link).put("entries", rows)
                            .put("colors", new JSONObject(scheme.colors)).put("groups", new JSONArray(scheme.groups)).put("groupOrder", new JSONArray(scheme.groupOrder)));
                }
            } catch (JSONException error) { throw new IllegalStateException(error); }
            return data.toString();
        }

        private void commit(List<Scheme> local, String selected, List<Scheme> remote) {
            var editor = Pref.get().edit().putString(storeKey, encode(local)).putString(currentKey, selected);
            if (remote != null) {
                Store peer = other();
                editor.putString(peer.storeKey, peer.encode(remote));
                String active = Pref.get().getString(peer.currentKey, "");
                String path = peer.scope();
                if (!path.isEmpty() && !path.equals(ALL_SCOPE)) {
                    for (Scheme scheme : remote) if (scheme.name.equals(active)
                            && scheme.groups.stream().noneMatch(g -> groupBranch(g, path))
                            && scheme.entries.stream().noneMatch(e -> inGroup(e, path)))
                        editor.putString(peer.scopeKey, "");
                }
            }
            if (!editor.commit()) throw new IllegalStateException("方案儲存失敗");
        }

        public void save(List<Scheme> schemes, String current) {
            synchronized (CustomSchemes.class) {
                List<Scheme> remote = null;
                // Only a changed pair participates. Switching or sorting schemes never recopies data.
                if (Pref.get().getString(storeKey, null) != null) {
                    for (Scheme old : read()) {
                        if (!old.linked()) continue;
                        Scheme updated = SchemeLinks.partner(schemes, old.link);
                        if (updated != null && SchemeLinks.sameContent(old, updated)) continue;
                        if (remote == null) remote = other().read();
                        Scheme peer = SchemeLinks.partner(remote, old.link);
                        if (peer == null) {
                            if (updated != null) updated.link = "";
                        } else if (updated == null) {
                            peer.link = "";
                        } else {
                            normalizeSubgroups(updated);
                            SchemeLinks.sync(old, updated, peer, correspondence());
                        }
                    }
                }
                commit(schemes, current, remote);
            }
        }

        Map<String,String> correspondence() {
            return SchemeLinks.match(catalog(), other().catalog());
        }

        String partnerName() {
            Scheme scheme = current();
            if (!scheme.linked()) return "";
            Scheme peer = SchemeLinks.partner(other().load(), scheme.link);
            return peer == null ? "" : peer.name;
        }

        void unlink() {
            Scheme scheme = current();
            scheme.link = "";
            replaceCurrent(scheme);
        }

        /** Import into this tab. Never overwrite a scheme or activate the source tab. */
        void importFromOther(String sourceName, String destination, boolean linked) {
            synchronized (CustomSchemes.class) {
                List<Scheme> local = read(), remote = other().read();
                Scheme source = remote.stream().filter(s -> s.name.equals(sourceName)).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("來源方案已變更"));
                if (destination.trim().isEmpty() || local.stream().anyMatch(s -> s.name.equals(destination)))
                    throw new IllegalArgumentException("請填寫尚未存在的方案名稱");
                if (linked && source.linked()) throw new IllegalArgumentException("請先解除原有的關聯");
                Scheme target = new Scheme(destination);
                if (linked) {
                    source.link = target.link = UUID.randomUUID().toString();
                    // A previously detached scheme may be imported back into its original tab.
                    Set<String> taken = new HashSet<>();
                    for (Scheme scheme : local) for (Entry row : scheme.entries) taken.add(row.id);
                    for (int i = 0; i < source.entries.size(); i++) {
                        Entry row = source.entries.get(i);
                        if (taken.contains(row.id)) source.entries.set(i, new Entry(row.language, row.group, row.color));
                    }
                }
                SchemeLinks.sync(null, source, target, other().correspondence());
                if (target.entries.isEmpty()) throw new IllegalArgumentException("沒有可對應的語言");
                local.add(target);
                commit(local, destination, linked ? remote : null);
                setScope("");
            }
        }

        public String currentName() { return current().name; }
        public Scheme current() {
            List<Scheme> schemes = load();
            String name = Pref.get().getString(currentKey, "");
            for (Scheme scheme : schemes) if (scheme.name.equals(name)) return scheme;
            return schemes.get(0);
        }
        public String[] names() { return load().stream().map(s -> s.name).toArray(String[]::new); }

        public void select(String name) {
            List<Scheme> schemes = load();
            if (schemes.stream().noneMatch(s -> s.name.equals(name))) return;
            Pref.get().edit().putString(currentKey, name).putString(scopeKey, "").apply();
        }

        public boolean create(String name) {
            name = name.trim();
            if (name.isEmpty() || Arrays.asList(names()).contains(name)) return false;
            List<Scheme> schemes = load();
            schemes.add(new Scheme(name));
            save(schemes, name);
            setScope("");
            return true;
        }

        public void replaceCurrent(Scheme updated) {
            String name = currentName();
            List<Scheme> schemes = load();
            for (int i = 0; i < schemes.size(); i++) if (schemes.get(i).name.equals(name)) schemes.set(i, updated);
            save(schemes, updated.name);
        }

        public boolean rename(String name) {
            name = name.trim();
            if (name.equals(currentName())) return true;
            if (name.isEmpty() || Arrays.asList(names()).contains(name)) return false;
            Scheme scheme = current();
            scheme.name = name;
            replaceCurrent(scheme);
            return true;
        }

        public boolean delete() {
            List<Scheme> schemes = load();
            if (schemes.size() == 1) return false;
            String old = currentName();
            schemes.removeIf(s -> s.name.equals(old));
            save(schemes, schemes.get(0).name);
            setScope("");
            return true;
        }

        public String scope() {
            String value = Pref.get().getString(scopeKey, "");
            return value.equals(ALL_SCOPE) || value.equals("未分區") ? value : normalizeGroup(value);
        }

        public void setScope(String value) { Pref.get().edit().putString(scopeKey, value).apply(); }

        public boolean deduplicate() { return words || Pref.get().getBoolean(deduplicateKey, false); }

        public void setDeduplicate(boolean on) { Pref.get().edit().putBoolean(deduplicateKey, on).apply(); }

        public List<Entry> scopedEntries() {
            List<Entry> result = new ArrayList<>();
            String scope = scope();
            List<Scheme> schemes = scope.equals(ALL_SCOPE) ? load() : Collections.singletonList(current());
            for (Scheme scheme : schemes) for (Entry row : scheme.entries) {
                if (scope.isEmpty() || scope.equals(ALL_SCOPE) || groupTitle(row.group).equals(scope) || row.group.startsWith(scope + "／")) {
                    String color = row.color;
                    String group = row.group;
                    while (color.isEmpty()) {
                        color = scheme.colors.getOrDefault(group, "");
                        int end = group.lastIndexOf('／');
                        if (!color.isEmpty() || group.isEmpty()) break;
                        group = end < 0 ? "" : group.substring(0, end);
                    }
                    result.add(new Entry(row.id, row.language, row.group, color));
                }
            }
            return result;
        }

        public List<DisplayEntry> visibleEntries() {
            Pref.LanguageVisibility visibility = Pref.languageVisibility(words);
            Map<String, Language> known = catalog();
            Set<String> seen = new HashSet<>();
            List<DisplayEntry> result = new ArrayList<>();
            boolean unique = deduplicate();
            for (Entry row : scopedEntries()) {
                Language language = known.get(row.language);
                if (language == null || unique && !seen.add(row.language)) continue;
                String label = language.label;
                boolean include = visibility.includes(language.island, language.historical);
                if (include) result.add(new DisplayEntry(row.id, label, row.language, row.group, row.color));
            }
            return result;
        }

        private Map<String, Language> catalog() {
            Map<String, Language> cached = languageCatalog;
            if (cached != null) return cached;
            Map<String, Language> result = new LinkedHashMap<>();
            if (words) {
                for (Map<String,String> row : WordDB.languageRows()) {
                    result.put(row.get("語言"), new Language(row.get("簡稱"), row.get("地點"),
                            "1".equals(row.get("方言島")), WordDB.historical(row)));
                }
                if (result.isEmpty()) return Collections.emptyMap();
                languageCatalog = Collections.unmodifiableMap(result);
                return languageCatalog;
            }
            Set<String> ambiguous = new HashSet<>();
            try (Cursor cursor = DB.getCursor("SELECT 語言,簡稱,方言島,歷史音,地點 FROM info WHERE 音節數 IS NOT NULL")) {
                if (cursor == null) return Collections.emptyMap();
                do {
                    String name = cursor.getString(0);
                    Language row = new Language(cursor.getString(1), cursor.getString(4), "1".equals(cursor.getString(2)), !"0".equals(cursor.getString(3)));
                    Language previous = result.put(name, row);
                    if (previous != null && !previous.label.equals(row.label)) ambiguous.add(name);
                } while (cursor.moveToNext());
            }
            for (String name : ambiguous) result.remove(name);
            languageCatalog = Collections.unmodifiableMap(result);
            return languageCatalog;
        }

        String[] candidates() {
            return words ? catalog().keySet().toArray(new String[0]) : Optional.ofNullable(DB.getLanguages()).orElse(new String[0]);
        }
        String label(String language) {
            return words ? WordDB.getLabelByLanguage(language) : DB.getLabelByLanguage(language);
        }
        int defaultColor(String label) { return words ? WordDB.getColor(label) : DB.getColor(label); }

        public Set<String> matchableLanguages() { return catalog().keySet(); }

        public Set<String> languages() {
            Set<String> result = new LinkedHashSet<>();
            for (DisplayEntry row : visibleEntries()) result.add(row.language);
            return result;
        }

        public String summary() {
            List<DisplayEntry> rows = visibleEntries();
            return languages().size() + " 個語言" + (deduplicate() ? "" : " · " + rows.size() + " 條記錄");
        }

        public List<String> groups() {
            Set<String> available = catalog().keySet();
            Scheme scheme = current();
            Set<String> paths = new LinkedHashSet<>(scheme.groups);
            for (Entry row : scheme.entries) if (available.contains(row.language)) paths.add(groupTitle(row.group));
            Set<String> result = new LinkedHashSet<>();
            for (String name : paths) {
                if(name.isEmpty()){result.add("未分區");continue;}
                String path = "";
                for (String part : name.split("／")) {
                    if (part.isEmpty()) continue;
                    path = path.isEmpty() ? part : path + "／" + part;
                    result.add(path);
                }
            }
            return hierarchicalGroups(result, scheme.groupOrder);
        }

        public void reorderGroups(List<String> names) {
            if (names.size() != new HashSet<>(names).size() || !new HashSet<>(names).equals(new HashSet<>(groups())))
                throw new IllegalArgumentException("分區清單已改變，請重新開啟");
            if(!names.equals(hierarchicalGroups(names,names)))throw new IllegalArgumentException("只能在同一父分區內調整順序");
            Scheme scheme = current(); scheme.groupOrder.clear(); scheme.groupOrder.addAll(names);
            Map<String,Integer> rank = new HashMap<>();
            for (int i = 0; i < names.size(); i++) rank.put(names.get(i), i);
            // Stable sort: whole membership blocks move; within-group order and record IDs remain intact.
            scheme.entries.sort(Comparator.comparingInt(entry -> rank.getOrDefault(groupTitle(entry.group), Integer.MAX_VALUE)));
            replaceCurrent(scheme);
        }

        public void reorderSchemes(List<String> names) {
            List<Scheme> live = load();
            if (names.size() != live.size() || names.size() != new HashSet<>(names).size()
                    || !new HashSet<>(names).equals(new HashSet<>(Arrays.asList(names()))))
                throw new IllegalArgumentException("方案清單已改變，請重新開啟");
            Map<String, Scheme> byName = new HashMap<>();
            for (Scheme scheme : live) byName.put(scheme.name, scheme);
            List<Scheme> ordered = new ArrayList<>();
            for (String name : names) ordered.add(byName.get(name));
            save(ordered, currentName());
        }

        public boolean renameGroup(String oldName, String newName) {
            String old = normalizeGroup(oldName), replacement = normalizeGroup(newName);
            List<String> existing = groups();
            if (!existing.contains(oldName) || replacement.isEmpty()) return false;
            if (old.equals(replacement)) return true;
            if (existing.contains(replacement) || !old.isEmpty() && replacement.startsWith(old + "／")) return false;
            for (String name : existing) {
                String path = normalizeGroup(name);
                if (groupBranch(path, old) && existing.contains(renamedPath(path, old, replacement))) return false;
            }
            Scheme scheme = current();
            for (int i = 0; i < scheme.entries.size(); i++) {
                Entry entry = scheme.entries.get(i);
                if (groupBranch(entry.group, old)) scheme.entries.set(i, new Entry(entry.id, entry.language, renamedPath(entry.group, old, replacement), entry.color));
            }
            LinkedHashSet<String> paths = new LinkedHashSet<>();
            for (String path : scheme.groups) paths.add(renamedPath(path, old, replacement));
            paths.add(replacement); scheme.groups.clear(); scheme.groups.addAll(paths);
            for (int i = 0; i < scheme.groupOrder.size(); i++) scheme.groupOrder.set(i, renamedPath(scheme.groupOrder.get(i), old, replacement));
            if (!old.isEmpty()) {
                LinkedHashMap<String,String> palette = new LinkedHashMap<>();
                for (Map.Entry<String,String> color : scheme.colors.entrySet()) palette.put(renamedPath(color.getKey(), old, replacement), color.getValue());
                scheme.colors.clear(); scheme.colors.putAll(palette);
            }
            String selected = scope();
            replaceCurrent(scheme);
            if (selected.equals(oldName) || !old.isEmpty() && selected.startsWith(old + "／")) setScope(renamedPath(selected, old, replacement));
            return true;
        }

        public boolean deleteGroup(String name) {
            if (!groups().contains(name)) return false;
            String root = normalizeGroup(name);
            Scheme scheme = current();
            scheme.entries.removeIf(entry -> groupBranch(entry.group, root));
            scheme.groups.removeIf(path -> groupBranch(path, root));
            scheme.groupOrder.removeIf(path -> groupBranch(normalizeGroup(path), root));
            if (!root.isEmpty()) scheme.colors.keySet().removeIf(path -> groupBranch(path, root));
            String selected = scope(); replaceCurrent(scheme);
            if (selected.equals(name) || !root.isEmpty() && selected.startsWith(root + "／")) setScope("");
            return true;
        }

        /** Move a complete branch; renameGroup preserves IDs, colours and selection. */
        public boolean reparentGroup(String name,String parent) {
            String path=normalizeGroup(name),target=normalizeGroup(parent);
            if(target.equals(path) || !path.isEmpty() && target.startsWith(path+"／"))return false;
            if(!target.isEmpty()&&!groups().contains(target))return false;
            String leaf=path.isEmpty()?"未分區":path.substring(path.lastIndexOf('／')+1);
            String destination=target.isEmpty()?leaf:target+"／"+leaf;
            if(destination.equals(path))return true;
            if(!renameGroup(name,destination))return false;
            reorderGroups(groups());return true;
        }
        public int languageCount(String scope) {
            Pref.LanguageVisibility visibility = Pref.languageVisibility(words);
            Map<String,Language> known=catalog();Set<String> names=new HashSet<>();
            for(Entry entry:current().entries) {
                Language language=known.get(entry.language);if(language==null)continue;
                if(!scope.isEmpty()&&!groupTitle(entry.group).equals(scope)&&!entry.group.startsWith(scope+"／"))continue;
                boolean include = visibility.includes(language.island, language.historical);
                if(include)names.add(entry.language);
            }
            return names.size();
        }

        public boolean createGroup(String name) {
            String path = normalizeGroup(name);
            if (path.isEmpty() || groups().contains(path)) return false;
            Scheme scheme = current();
            scheme.groups.add(path);
            replaceCurrent(scheme);
            setScope(path);
            return true;
        }
        /** Apply a confirmed edit once. A parent and its children are independent destinations. */
        public boolean setLanguageGroups(String schemeName, String language, Set<String> targets) {
            Scheme scheme = current();
            if (!scheme.name.equals(schemeName) || language.trim().isEmpty()) return false;
            Set<String> wanted = new LinkedHashSet<>();
            for (String target : targets) {
                String path = normalizeGroup(target);
                if (path.isEmpty() || target.equals(ALL_SCOPE)) return false;
                wanted.add(path);
            }
            Set<String> previous = languageGroups(scheme, language);
            if (wanted.equals(previous)) return false;

            Set<String> added = new LinkedHashSet<>(wanted);
            added.removeAll(previous);
            Set<String> removed = new LinkedHashSet<>(previous);
            removed.removeAll(wanted);
            // Keep an existing group available even when its last language is moved out.
            scheme.groups.addAll(removed);
            scheme.groups.addAll(added);
            for (String path : added) prepareManualGroup(scheme, path);

            // A single move keeps the record's colour, identity and position.
            if (removed.size() == 1 && added.size() == 1) {
                String destination = added.iterator().next();
                for (int i = 0; i < scheme.entries.size(); i++) {
                    Entry entry = scheme.entries.get(i);
                    if (entry.language.equals(language) && removed.contains(entry.group))
                        scheme.entries.set(i, new Entry(entry.id, language, destination, entry.color));
                }
            } else {
                scheme.entries.removeIf(e -> e.language.equals(language) && removed.contains(e.group));
                for (String path : added) scheme.entries.add(new Entry(language, path, ""));
            }
            replaceCurrent(scheme);
            return true;
        }

        public void toggle(String language) {
            Scheme scheme = current();
            String group = scope().equals(ALL_SCOPE) ? "" : scope();
            boolean exists = scheme.entries.stream().anyMatch(e -> e.language.equals(language) && inGroup(e, group));
            if (exists) scheme.entries.removeIf(e -> e.language.equals(language) && inGroup(e, group));
            else {
                prepareManualGroup(scheme, normalizeGroup(group));
                scheme.entries.add(new Entry(language, group, ""));
            }
            replaceCurrent(scheme);
        }

        public boolean checked(String language) {
            String group = scope().equals(ALL_SCOPE) ? "" : scope();
            return current().entries.stream().anyMatch(e -> e.language.equals(language) && inGroup(e, group));
        }

        public int firstColor(String label) {
            for (DisplayEntry row : visibleEntries()) if (row.label.equals(label) && !row.color.isEmpty()) return Color.parseColor(row.color);
            return defaultColor(label);
        }
    }
}
