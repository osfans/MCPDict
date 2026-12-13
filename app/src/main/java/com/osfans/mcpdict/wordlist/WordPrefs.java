package com.osfans.mcpdict.wordlist;

import android.graphics.Color;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.Pref;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.*;

/** Word-only custom schemes; character dictionaries never sanitize these selections. */
public final class WordPrefs {
    private static JSONObject schemes() {
        try {
            JSONObject result=new JSONObject(Pref.getStr(R.string.word_scheme_store,"{}"));
            if(result.length()==0) result.put("預設方案",new JSONArray());
            return result;
        } catch(JSONException error) { return new JSONObject(Collections.singletonMap("預設方案",new JSONArray())); }
    }
    private static void save(JSONObject schemes) { Pref.putStr(R.string.word_scheme_store,schemes.toString()); }
    public static String[] getCustomLanguageSchemeNames() {
        List<String> names=new ArrayList<>(); Iterator<String> keys=schemes().keys();
        while(keys.hasNext()) names.add(keys.next()); Collections.sort(names); return names.toArray(new String[0]);
    }
    public static String getCurrentCustomLanguageSchemeName() {
        String current=Pref.getStr(R.string.word_scheme_current,"");
        return schemes().has(current)?current:getCustomLanguageSchemeNames()[0];
    }
    public static void setCurrentCustomLanguageSchemeName(String name) {
        if(schemes().has(name)) Pref.putStr(R.string.word_scheme_current,name);
    }
    private static Set<String> contents(JSONObject schemes,String name) {
        Set<String> result=new LinkedHashSet<>(); JSONArray values=schemes.optJSONArray(name);
        if(values!=null) for(int i=0;i<values.length();i++) result.add(values.optString(i)); return result;
    }
    public static Set<String> getCurrentLanguages() { return contents(schemes(),getCurrentCustomLanguageSchemeName()); }
    public static Set<String> getCustomLanguages() {
        JSONObject schemes=schemes(); String scope=getCustomLanguageSchemeScope();
        if(scope.isEmpty()) return contents(schemes,getCurrentCustomLanguageSchemeName());
        Set<String> result=new LinkedHashSet<>();
        for(String name:getCustomLanguageSchemeNames()) if(scope.equals("ALL")||name.equals(scope)||name.startsWith(scope+"－")) result.addAll(contents(schemes,name));
        return result;
    }
    public static String getCustomLanguageSchemeScope() { return Pref.getStr(R.string.word_scheme_scope,""); }
    public static void setCustomLanguageSchemeScope(String scope) { Pref.putStr(R.string.word_scheme_scope,scope); }
    public static String getCustomLanguageSummary() { return "已選 "+getCurrentLanguages().size()+" 個詞表語言"; }
    public static void putCustomLanguage(String language) {
        JSONObject schemes=schemes(); String name=getCurrentCustomLanguageSchemeName(); Set<String> values=contents(schemes,name);
        if(!values.remove(language)) values.add(language);
        try { schemes.put(name,new JSONArray(values)); save(schemes); } catch(JSONException error) { throw new IllegalStateException(error); }
    }
    public static boolean createCustomLanguageScheme(String name) {
        JSONObject schemes=schemes(); if(name.isEmpty()||schemes.has(name)) return false;
        try { schemes.put(name,new JSONArray()); save(schemes); setCurrentCustomLanguageSchemeName(name); return true; } catch(JSONException error) { throw new IllegalStateException(error); }
    }
    public static boolean renameCurrentCustomLanguageScheme(String name) {
        JSONObject schemes=schemes(); String current=getCurrentCustomLanguageSchemeName(); if(name.equals(current)) return true;
        if(name.isEmpty()||schemes.has(name)) return false;
        try { schemes.put(name,schemes.get(current)); schemes.remove(current); save(schemes); setCurrentCustomLanguageSchemeName(name); if(getCustomLanguageSchemeScope().equals(current)) setCustomLanguageSchemeScope(name); return true; } catch(JSONException error) { throw new IllegalStateException(error); }
    }
    public static boolean deleteCurrentCustomLanguageScheme() {
        JSONObject schemes=schemes(); if(schemes.length()<=1) return false;
        String current=getCurrentCustomLanguageSchemeName(); schemes.remove(current); save(schemes);
        if(getCustomLanguageSchemeScope().equals(current)) setCustomLanguageSchemeScope(""); return true;
    }
    public static int getCustomLanguageSchemeColor(String language) {
        String[] colors={"#AD3D3D","#3469AC","#5C8137","#9253A2","#AC7131","#2D8480"}; int index=0;
        for(String name:getCustomLanguageSchemeNames()) { if(contents(schemes(),name).contains(language)) return Color.parseColor(colors[index%colors.length]); index++; }
        return Color.GRAY;
    }
}
