package com.osfans.mcpdict.wordlist;

import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.Fragment;

import com.osfans.mcpdict.R;
import com.osfans.mcpdict.MainActivity;
import com.osfans.mcpdict.Adapter.PagerAdapter;
import com.osfans.mcpdict.UI.LanguageCatalog;
import com.osfans.mcpdict.Adapter.DivisionAdapter;
import com.osfans.mcpdict.Adapter.StringArrayAdapter;
import com.osfans.mcpdict.DB.FILTER;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.UI.SearchView;
import com.osfans.mcpdict.Util.Pref;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

public class WordFragment extends Fragment implements RefreshableFragment {
    private static final FILTER[] WORD_FILTERS={FILTER.ALL,FILTER.CURRENT,FILTER.RECOMMEND,FILTER.CUSTOM,FILTER.DIVISION,FILTER.AREA,FILTER.EDITOR};

    private final java.util.concurrent.ExecutorService queries=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private volatile int queryGeneration;
    private int mapGeneration;
    private WordDB.Query displayedQuery;
    private Pref.LanguageVisibility catalogVisibility;
    private final java.util.List<AlertDialog> mapDetails=new java.util.ArrayList<>();
    private View selfView,layoutSearchOption,buttonFullscreen;
    private SearchView searchView;
    private Spinner searchType;
    private View languageRequired;
    private AutoCompleteTextView acSearchLang,acCustomLang;
    private LinearLayout layoutFilters;
    private WordResultFragment fragmentResult;
    private Spinner spinnerFilters,spinnerProvinces,spinnerAreaLevel,spinnerDivisions,spinnerRecommend,spinnerEditor,spinnerCustomScheme,spinnerCustomScope;
    private StringArrayAdapter adapterProvince,adapterRecommend,adapterEditor,adapterCustomScheme;
    private DivisionAdapter adapterDivision,adapterCustomScope;
    private WordMultiLanguageAdapter customLanguageAdapter;

    @Override public View onCreateView(@NonNull LayoutInflater inflater,ViewGroup container,Bundle state){

        selfView=inflater.inflate(R.layout.fragment_word,container,false); WordDB.initialize(requireContext());

        searchView=selfView.findViewById(R.id.search_view); searchView.setPersistQuery(false); searchView.setAutoCompleteEnabled(false);
        searchView.setQuery(Pref.getStr(R.string.pref_key_word_input,""),false);
        languageRequired = selfView.findViewById(R.id.word_language_required);
        searchType = selfView.findViewById(R.id.spinner_word_type);
        ((android.widget.ArrayAdapter<?>)searchType.getAdapter()).setDropDownViewResource(R.layout.spinner_item);
        int savedType = Pref.getInt(R.string.pref_key_word_search_type, 0);
        searchType.setSelection(savedType >= 0 && savedType < searchType.getCount() ? savedType : 0);
        updateSearchHint();
        searchType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Pref.putInt(R.string.pref_key_word_search_type, position);
                updateSearchHint();
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        searchView.setSearchButtonOnClickListener(v->{ Pref.putStr(R.string.pref_key_word_input,searchView.getQuery()); searchWords(); });

        layoutSearchOption=selfView.findViewById(R.id.layout_options); buttonFullscreen=selfView.findViewById(R.id.button_fullscreen);
        buttonFullscreen.setOnClickListener(v->toggleFullscreen());

        acSearchLang=selfView.findViewById(R.id.text_search_lang);
        // 與音典主頁一樣使用可搜尋的 CursorAdapter；詞表端額外支持繁簡與地點匹配。
        acSearchLang.setAdapter(new WordLanguageAdapter(requireContext()));
        acSearchLang.setText(Pref.getStr(R.string.pref_key_word_language,""), false);
        acSearchLang.setOnFocusChangeListener((view, focused) -> {
            if (focused) showLanguageSuggestions();
        });
        acSearchLang.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                if (searchField() == WordDB.SearchField.READING) refresh();
            }
        });
        acSearchLang.setOnItemClickListener((p, v, pos, id) -> {
            if (searchField() != WordDB.SearchField.READING) refresh();
        });
        selfView.findViewById(R.id.button_lang_clear).setOnClickListener(v -> {
            acSearchLang.setText("");
            acSearchLang.requestFocus();
            showLanguageSuggestions();
            if (searchField() != WordDB.SearchField.READING) refresh();
        });

        layoutFilters=selfView.findViewById(R.id.layout_filters);
        selfView.findViewById(R.id.layout_area).setTag(FILTER.AREA); selfView.findViewById(R.id.layout_custom).setTag(FILTER.CUSTOM);
        selfView.findViewById(R.id.layout_division).setTag(FILTER.DIVISION); selfView.findViewById(R.id.layout_recommend).setTag(FILTER.RECOMMEND); selfView.findViewById(R.id.layout_editor).setTag(FILTER.EDITOR);

        spinnerFilters=selfView.findViewById(R.id.spinner_filters); ((android.widget.ArrayAdapter<?>)spinnerFilters.getAdapter()).setDropDownViewResource(R.layout.spinner_item);
        int sf=Pref.getInt(R.string.pref_key_word_filter,0); if(sf<0||sf>=WORD_FILTERS.length)sf=0; spinnerFilters.setSelection(sf);
        spinnerFilters.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ if(pos<0||pos>=WORD_FILTERS.length)pos=0; Pref.putInt(R.string.pref_key_word_filter,pos); toggleLayoutFilters(WORD_FILTERS[pos]); refresh(); } public void onNothingSelected(AdapterView<?>p){} });

        spinnerProvinces=selfView.findViewById(R.id.spinner_provinces); adapterProvince=new StringArrayAdapter(requireActivity()); spinnerProvinces.setAdapter(adapterProvince);
        spinnerProvinces.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ String x=Objects.toString(adapterProvince.getItem(pos),""); Pref.putStr(R.string.pref_key_word_province,pos==0?"":x); refresh(); } public void onNothingSelected(AdapterView<?>p){} });

        spinnerAreaLevel=selfView.findViewById(R.id.spinner_area_level); ((android.widget.ArrayAdapter<?>)spinnerAreaLevel.getAdapter()).setDropDownViewResource(R.layout.spinner_item);
        spinnerAreaLevel.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ Pref.putInt(R.string.pref_key_word_area_level,pos); refresh(); } public void onNothingSelected(AdapterView<?>p){} });

        spinnerDivisions=selfView.findViewById(R.id.spinner_divisions); adapterDivision=new DivisionAdapter(requireActivity()); spinnerDivisions.setAdapter(adapterDivision);
        spinnerDivisions.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?>p,View v,int pos,long id){
                String x=pos==0?"":Objects.toString(adapterDivision.getItem(pos),"");
                Pref.putStr(R.string.pref_key_word_division,x);
                refresh();
            }
            public void onNothingSelected(AdapterView<?>p){}
        });

        spinnerRecommend=selfView.findViewById(R.id.spinner_recommend); adapterRecommend=new StringArrayAdapter(requireActivity()); spinnerRecommend.setAdapter(adapterRecommend);
        spinnerRecommend.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ String x=Objects.toString(adapterRecommend.getItem(pos),""); Pref.putStr(R.string.pref_key_word_recommend,pos==0?"":x); refresh(); } public void onNothingSelected(AdapterView<?>p){} });

        spinnerEditor=selfView.findViewById(R.id.spinner_editor); adapterEditor=new StringArrayAdapter(requireActivity()); spinnerEditor.setAdapter(adapterEditor);
        spinnerEditor.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ String x=Objects.toString(adapterEditor.getItem(pos),""); Pref.putStr(R.string.pref_key_word_editor,pos==0?"":x); refresh(); } public void onNothingSelected(AdapterView<?>p){} });

        acCustomLang=selfView.findViewById(R.id.text_custom_lang); customLanguageAdapter=new WordMultiLanguageAdapter(requireContext());
        customLanguageAdapter.setOnItemClickListener(v->{ updateCustomLanguage(((TextView)v).getText().toString()); }); acCustomLang.setAdapter(customLanguageAdapter);
        acCustomLang.setOnFocusChangeListener((v,b)->{ AutoCompleteTextView t=(AutoCompleteTextView)v; if(b)t.showDropDown(); else t.setText(""); });
        selfView.findViewById(R.id.button_custom_lang_clear).setOnClickListener(v->{ acCustomLang.setText(""); acCustomLang.requestFocus(); });

        spinnerCustomScheme=selfView.findViewById(R.id.spinner_custom_scheme); adapterCustomScheme=new StringArrayAdapter(requireActivity()); spinnerCustomScheme.setAdapter(adapterCustomScheme);
        spinnerCustomScheme.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ String scheme=Objects.toString(adapterCustomScheme.getItem(pos),""); if(!TextUtils.isEmpty(scheme)&&!scheme.equals(WordPrefs.getCurrentCustomLanguageSchemeName())){ WordPrefs.setCurrentCustomLanguageSchemeName(scheme); acCustomLang.setHint(WordPrefs.getCustomLanguageSummary()); if(currentFilter()==FILTER.CUSTOM)refresh(); } } public void onNothingSelected(AdapterView<?>p){} });

        spinnerCustomScope=selfView.findViewById(R.id.spinner_custom_scope); adapterCustomScope=new DivisionAdapter(requireActivity()); spinnerCustomScope.setAdapter(adapterCustomScope);
        spinnerCustomScope.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){ public void onItemSelected(AdapterView<?>p,View v,int pos,long id){ String scope=pos==0?"ALL":pos==1?"":Objects.toString(adapterCustomScope.getItem(pos),""); WordPrefs.setCustomLanguageSchemeScope(scope); if(currentFilter()==FILTER.CUSTOM)refresh(); } public void onNothingSelected(AdapterView<?>p){} });

        CheckBox color=selfView.findViewById(R.id.checkBox_color_by_scheme); color.setChecked(Pref.getBool(R.string.word_scheme_colors,false));
        color.setOnCheckedChangeListener((b,checked)->{ Pref.putBool(R.string.word_scheme_colors,checked); customLanguageAdapter.notifyDataSetChanged(); if(currentFilter()==FILTER.CUSTOM)refresh(); });

        selfView.findViewById(R.id.button_custom_scheme_new).setOnClickListener(v->showSchemeNameDialog(R.string.custom_scheme_new,"",name->{ if(WordPrefs.createCustomLanguageScheme(name)){refreshCustomSchemes();Toast.makeText(requireContext(),Pref.getString(R.string.custom_scheme_new_done,name),Toast.LENGTH_SHORT).show();}else Toast.makeText(requireContext(),R.string.custom_scheme_name_exists,Toast.LENGTH_SHORT).show(); }));
        selfView.findViewById(R.id.button_custom_scheme_rename).setOnClickListener(v->showSchemeNameDialog(R.string.custom_scheme_rename,WordPrefs.getCurrentCustomLanguageSchemeName(),name->{ if(WordPrefs.renameCurrentCustomLanguageScheme(name)){refreshCustomSchemes();Toast.makeText(requireContext(),Pref.getString(R.string.custom_scheme_rename_done,name),Toast.LENGTH_SHORT).show();}else Toast.makeText(requireContext(),R.string.custom_scheme_name_exists,Toast.LENGTH_SHORT).show(); }));
        selfView.findViewById(R.id.button_custom_scheme_delete).setOnClickListener(v->{ if(WordPrefs.getCustomLanguageSchemeNames().length<=1){Toast.makeText(requireContext(),R.string.custom_scheme_delete_last,Toast.LENGTH_SHORT).show();return;} String old=WordPrefs.getCurrentCustomLanguageSchemeName(); new AlertDialog.Builder(requireContext()).setTitle(R.string.custom_scheme_delete).setMessage(Pref.getString(R.string.custom_scheme_delete_confirm,old)).setPositiveButton(R.string.ok,(d,w)->{if(WordPrefs.deleteCurrentCustomLanguageScheme()){refreshCustomSchemes();Toast.makeText(requireContext(),Pref.getString(R.string.custom_scheme_delete_done,old),Toast.LENGTH_SHORT).show();}}).setNegativeButton(R.string.cancel,null).show(); });

        selfView.findViewById(R.id.button_hz_option).setOnClickListener(this::showWordOptions);
        fragmentResult=(WordResultFragment)getChildFragmentManager().findFragmentById(R.id.fragment_search_result);
        refreshFilterAdapters(); toggleLayoutFilters(currentFilter());
        if(!searchView.getQuery().trim().isEmpty()||!acSearchLang.getText().toString().trim().isEmpty()) refresh();
        return selfView;
    }

    private WordDB.SearchField searchField() {
        return switch (searchType.getSelectedItemPosition()) {
            case 1 -> WordDB.SearchField.READING;
            case 2 -> WordDB.SearchField.DEFINITION;
            case 3 -> WordDB.SearchField.COMMENT;
            default -> WordDB.SearchField.HEADWORD;
        };
    }

    private void updateSearchHint() {
        searchView.setHintResource(switch (searchField()) {
            case HEADWORD -> R.string.search_word_hint;
            case READING -> R.string.search_ipa_hint;
            case DEFINITION -> R.string.word_search_definition_hint;
            case COMMENT -> R.string.search_comment_hint;
        });
    }

    private void showLanguageSuggestions() {
        AutoCompleteTextView input = acSearchLang;
        String typed = input.getText().toString();
        ((WordLanguageAdapter) input.getAdapter()).getFilter().filter(typed, count -> {
            if (count > 0 && input.isAttachedToWindow() && input.hasFocus()
                    && TextUtils.equals(typed, input.getText())) input.showDropDown();
        });
    }

    private FILTER currentFilter(){ int i=Pref.getInt(R.string.pref_key_word_filter,0); return i>=0&&i<WORD_FILTERS.length?WORD_FILTERS[i]:FILTER.ALL; }
    private void toggleLayoutFilters(FILTER filter){ int n=layoutFilters.getChildCount(); layoutFilters.setVisibility(View.GONE); for(int i=0;i<n;i++){View v=layoutFilters.getChildAt(i);Object tag=v.getTag();v.setVisibility(tag==filter?View.VISIBLE:View.GONE);} layoutFilters.setVisibility((filter==FILTER.ALL||filter==FILTER.CURRENT)?View.GONE:View.VISIBLE); }

    private void refreshFilterAdapters(){
        fill(adapterProvince,getString(R.string.province),WordDB.getProvinces(),Pref.getStr(R.string.pref_key_word_province,""),spinnerProvinces);
        fill(adapterRecommend,getString(R.string.recommend),WordDB.getRecommenders(),Pref.getStr(R.string.pref_key_word_recommend,""),spinnerRecommend);
        fill(adapterEditor,getString(R.string.editor),WordDB.getEditors(),Pref.getStr(R.string.pref_key_word_editor,""),spinnerEditor);
        adapterDivision.clear();
        adapterDivision.add(getString(R.string.division));
        adapterDivision.addAll(WordDB.getDivisions());
        String div=Pref.getStr(R.string.pref_key_word_division,"");
        int di=adapterDivision.getPosition(div);
        if(di<0) Pref.putStr(R.string.pref_key_word_division,"");
        spinnerDivisions.setSelection(Math.max(0,di));
        int ai=Pref.getInt(R.string.pref_key_word_area_level,0); spinnerAreaLevel.setSelection(Math.max(0,ai)); refreshCustomSchemes();
    }
    private void fill(StringArrayAdapter a,String head,String[] values,String selected,Spinner s){ a.clear();a.add(head);a.addAll(values);int i=a.getPosition(selected);s.setSelection(i<0?0:i); }

    public void updateCustomLanguage(String lang){ WordPrefs.putCustomLanguage(lang);acCustomLang.setHint(WordPrefs.getCustomLanguageSummary());if(currentFilter()==FILTER.CUSTOM)refresh(); }
    private void refreshCustomSchemes(){ adapterCustomScheme.clear();adapterCustomScheme.addAll(WordPrefs.getCustomLanguageSchemeNames());String cur=WordPrefs.getCurrentCustomLanguageSchemeName();int i=adapterCustomScheme.getPosition(cur);if(i<0)i=0;if(adapterCustomScheme.getCount()>0)spinnerCustomScheme.setSelection(i);acCustomLang.setHint(WordPrefs.getCustomLanguageSummary());refreshCustomScope(); }
    private void refreshCustomScope(){ adapterCustomScope.clear();adapterCustomScope.add("全部方案");adapterCustomScope.add("當前方案");LinkedHashSet<String> names=new LinkedHashSet<>();for(String n:WordPrefs.getCustomLanguageSchemeNames()){int i=-1;while((i=n.indexOf("－",i+1))!=-1)names.add(n.substring(0,i));names.add(n);}String[] a=names.toArray(new String[0]);Arrays.sort(a);for(String n:a)adapterCustomScope.add(n);String scope=WordPrefs.getCustomLanguageSchemeScope();int i="ALL".equals(scope)?0:scope.isEmpty()?1:adapterCustomScope.getPosition(scope);spinnerCustomScope.setSelection(i<0?0:i); }

    private interface SchemeNameHandler{void onConfirm(String name);} private void showSchemeNameDialog(int title,String value,SchemeNameHandler h){EditText in=new EditText(requireContext());in.setSingleLine(true);in.setHint(R.string.custom_scheme_name_hint);in.setText(value);new AlertDialog.Builder(requireContext()).setTitle(title).setView(in).setPositiveButton(R.string.ok,(DialogInterface d,int w)->{String n=in.getText().toString().trim();if(TextUtils.isEmpty(n)){Toast.makeText(requireContext(),R.string.custom_scheme_save_empty,Toast.LENGTH_SHORT).show();return;}h.onConfirm(n);}).setNegativeButton(R.string.cancel,null).show();}

    private void showWordOptions(View anchor) {
        PopupMenu popup=new PopupMenu(anchor.getContext(),anchor);
        popup.inflate(R.menu.word_tool);
        popup.getMenu().findItem(R.id.menu_item_word_show_spelling)
                .setChecked(Pref.getBool(R.string.word_show_spelling,true));
        boolean byLanguage=Pref.getBool(R.string.word_display_by_language,false);
        popup.getMenu().findItem(byLanguage ? R.id.menu_item_word_by_language : R.id.menu_item_word_by_word).setChecked(true);
        Pref.LanguageVisibility visibility = Pref.languageVisibility(true);
        popup.getMenu().findItem(R.id.menu_item_show_islands).setChecked(visibility.islands());
        popup.getMenu().findItem(R.id.menu_item_show_history).setChecked(visibility.history());
        popup.setOnMenuItemClickListener(item->{
            int id=item.getItemId();
            if(id==R.id.menu_item_word_map) {showMap();return true;}
            if(id==R.id.menu_item_word_show_spelling) {
                Pref.putBool(R.string.word_show_spelling,!item.isChecked());
                refresh(); return true;
            }
            if(id==R.id.menu_item_word_by_word || id==R.id.menu_item_word_by_language) {
                Pref.putBool(R.string.word_display_by_language,id==R.id.menu_item_word_by_language);
                refresh(); return true;
            }
            if (id == R.id.menu_item_show_islands || id == R.id.menu_item_show_history) {
                int key = id == R.id.menu_item_show_islands ? R.string.pref_word_show_islands : R.string.pref_word_show_history;
                Pref.putBool(key, !item.isChecked());
                refresh();
                return true;
            }
            if(id==R.id.menu_item_word_fullscreen) { toggleFullscreen(); return true; }
            return false;
        });
        popup.show();
    }

    private java.util.function.Supplier<WordDB.Query> captureQuery() {
        String query=searchView.getQuery().trim(),language=acSearchLang.getText().toString().trim();
        Pref.putStr(R.string.pref_key_word_input,query); Pref.putStr(R.string.pref_key_word_language,language);
        FILTER filter=currentFilter();
        String[] levels=getResources().getStringArray(R.array.entries_area_level);
        int levelIndex=Pref.getInt(R.string.pref_key_word_area_level,0);
        String level=levelIndex>=0&&levelIndex<levels.length?levels[levelIndex]:"";
        Set<String> custom=filter==FILTER.CUSTOM?new LinkedHashSet<>(WordPrefs.getCustomLanguages()):java.util.Collections.emptySet();
        Pref.LanguageVisibility visibility = Pref.languageVisibility(true);
        String province=Pref.getStr(R.string.pref_key_word_province,"");
        String division=Pref.getStr(R.string.pref_key_word_division,"");
        String recommender=Pref.getStr(R.string.pref_key_word_recommend,"");
        String editor=Pref.getStr(R.string.pref_key_word_editor,"");
        // Capture UI values now; build the OpenCC/SQL selection on the query worker.
        WordDB.SearchField field = searchField();
        return ()->WordDB.makeQuery(field,query,language,visibility,filter,province,level,division,recommender,editor,custom);
    }

    public boolean isAtHome() {
        if (selfView == null) return true;
        LanguageCatalog catalog = selfView.findViewById(R.id.language_catalog);
        return catalog.isAtStart() && searchView.getQuery().isEmpty() && acSearchLang.length() == 0
                && searchField() == WordDB.SearchField.HEADWORD && currentFilter() == FILTER.ALL;
    }

    public void goHome() {
        if (selfView == null) return;
        selfView.clearFocus();
        acSearchLang.dismissDropDown();
        Pref.putInt(R.string.pref_key_word_search_type, 0);
        Pref.putInt(R.string.pref_key_word_filter, 0);
        spinnerFilters.setSelection(0);
        searchType.setSelection(0);
        toggleLayoutFilters(FILTER.ALL);
        searchView.setQuery("", false);
        acSearchLang.setText("", false);
        android.view.inputmethod.InputMethodManager keyboard =
                requireContext().getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(selfView.getWindowToken(), 0);
        refresh();
        ((LanguageCatalog) selfView.findViewById(R.id.language_catalog)).resetSearch();
    }

    private void searchWords() {
        if(fragmentResult==null||selfView==null) return;
        java.util.function.Supplier<WordDB.Query> buildQuery=captureQuery();
        boolean byLanguage=Pref.getBool(R.string.word_display_by_language,false);
        int generation=++queryGeneration;
        mapGeneration++;
        LanguageCatalog catalog = selfView.findViewById(R.id.language_catalog);
        View results = selfView.findViewById(R.id.fragment_search_result);
        if (searchField() != WordDB.SearchField.READING && currentFilter() == FILTER.ALL
                && searchView.getQuery().trim().isEmpty() && acSearchLang.getText().toString().trim().isEmpty()) {
            displayedQuery = null;
            languageRequired.setVisibility(View.GONE);
            fragmentResult.setData(null, byLanguage);
            Pref.LanguageVisibility visibility = Pref.languageVisibility(true);
            if (!catalog.isBound() || !visibility.equals(catalogVisibility)) {
                catalogVisibility = visibility;
                catalog.bind(true, WordDB.version(), WordDB.catalog(),
                        entry -> fragmentResult.showLanguageDetails(entry.label()));
            }
            results.setVisibility(View.GONE);
            catalog.setVisibility(View.VISIBLE);
            return;
        }
        catalog.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        queries.execute(()->{
            if(generation!=queryGeneration) return;
            android.database.Cursor cursor;
            WordDB.Query selection;
            try {
                selection = buildQuery.get();
                cursor = WordDB.search(selection, byLanguage);
            }
            catch(RuntimeException error) {
                android.util.Log.e("WordList","Query failed",error);
                main.post(()->{ if(generation==queryGeneration&&isAdded()&&selfView!=null) Toast.makeText(requireContext(),R.string.word_load_error,Toast.LENGTH_LONG).show(); });
                return;
            }
            main.post(()->{
                if(generation!=queryGeneration||selfView==null||fragmentResult==null) { cursor.close(); return; }
                if(cursor.getCount()>=2000) Toast.makeText(requireContext(),"結果最多顯示 2000 行，請縮小檢索範圍。",Toast.LENGTH_LONG).show();
                languageRequired.setVisibility(selection.needsLanguage() ? View.VISIBLE : View.GONE);
                displayedQuery = selection;
                fragmentResult.setData(cursor,byLanguage);
            });
        });
    }
    public void showMap() {
        if(selfView==null) return;
        openMap(captureQuery(), getString(R.string.word_map_title), true);
    }

    void showHeadwordMap(String word) {
        if (selfView == null || displayedQuery == null || TextUtils.isEmpty(word)) return;
        WordDB.Query selection = displayedQuery;
        openMap(() -> selection.forHeadword(word), getString(R.string.word_map_title) + " · " + word, false);
    }

    private void openMap(java.util.function.Supplier<WordDB.Query> buildQuery, String title, boolean showCounts) {
        int generation=++mapGeneration;
        queries.execute(()->{
            try {
                WordDB.Query selection=buildQuery.get();
                org.json.JSONArray points=WordDB.getMapPoints(selection, showCounts);
                main.post(()->{
                    if(generation!=mapGeneration||selfView==null||!isAdded()) return;
                    if(points.length()==0) {
                        Toast.makeText(requireContext(), selection.needsLanguage()
                                ? R.string.word_reading_language_required : R.string.word_map_empty, Toast.LENGTH_LONG).show();
                        return;
                    }
                    com.osfans.mcpdict.UI.MapView.showWords(requireContext(),points,title,
                            label->showMapWords(selection,label));
                });
            } catch(RuntimeException error) {
                android.util.Log.e("WordList","Map query failed",error);
                main.post(()->{if(selfView!=null&&isAdded())Toast.makeText(requireContext(),R.string.word_load_error,Toast.LENGTH_LONG).show();});
            }
        });
    }

    private void showMapWords(WordDB.Query selection,String label) {
        queries.execute(()->{
            android.database.Cursor cursor;
            try {cursor=WordDB.getMapWords(selection,label);}
            catch(RuntimeException error) {
                android.util.Log.e("WordList","Point query failed",error);return;
            }
            main.post(()->{
                if(selfView==null||!isAdded()){cursor.close();return;}
                android.widget.ListView list=new android.widget.ListView(requireContext());
                android.widget.SimpleCursorAdapter adapter=new android.widget.SimpleCursorAdapter(requireContext(),
                        android.R.layout.simple_list_item_2,cursor,new String[]{"詞語","讀音"},
                        new int[]{android.R.id.text1,android.R.id.text2},0);
                adapter.setViewBinder((view,row,column)->{
                    TextView text=(TextView)view;
                    com.osfans.mcpdict.Util.FontUtil.setTypeface(text);
                    text.setText(column==2?WordPresentation.format("",row.getString(2),row.getString(3),row.getString(4),row.getString(5),
                            false,Pref.getBool(R.string.word_show_spelling,true)):row.getString(column));
                    return true;
                });
                list.setAdapter(adapter);
                AlertDialog dialog=new AlertDialog.Builder(requireContext())
                        .setTitle(getString(R.string.word_map_point,WordDB.getLanguageNameByLabel(label),cursor.getCount()))
                        .setView(list).setPositiveButton(R.string.ok,null).create();
                mapDetails.add(dialog);
                dialog.setOnDismissListener(d->{adapter.changeCursor(null);mapDetails.remove(dialog);});
                dialog.show();
            });
        });
    }

    public void showInfo() {
        if (fragmentResult != null) fragmentResult.showInfo(acSearchLang.getText().toString().trim());
    }

    @Override public void refresh(){searchWords();}
    @Override public void onResume() {
        super.onResume();
        if (selfView == null) return;
        refreshFilterAdapters();
        setFullscreen(Pref.getBool(R.string.pref_key_word_fullscreen, false));
        if (((MainActivity) requireActivity()).consumeCatalogRequest(PagerAdapter.PAGE.WORD)) {
            goHome();
        } else {
            refresh();
        }
    }
    @Override public void onDestroyView(){
        queryGeneration++;mapGeneration++;
        displayedQuery = null;
        for(AlertDialog dialog:new java.util.ArrayList<>(mapDetails))dialog.dismiss();
        mapDetails.clear();
        if(acSearchLang!=null&&acSearchLang.getAdapter() instanceof WordLanguageAdapter) ((WordLanguageAdapter)acSearchLang.getAdapter()).changeCursor(null);
        if(customLanguageAdapter!=null) customLanguageAdapter.changeCursor(null);
        fragmentResult=null;selfView=null;searchView=null;acSearchLang=null;acCustomLang=null;
        super.onDestroyView();
    }
    @Override public void onDestroy(){queries.shutdownNow();super.onDestroy();}
    @Override public void onPause(){
        ActionBar bar=((AppCompatActivity)requireActivity()).getSupportActionBar();
        if(bar!=null){if(Pref.getBool(R.string.pref_key_fullscreen,false))bar.hide();else bar.show();}
        super.onPause();
    }
    public void setFullscreen(boolean full){ActionBar ab=((AppCompatActivity)requireActivity()).getSupportActionBar();if(ab==null)return;if(full){ab.hide();layoutSearchOption.setVisibility(View.GONE);buttonFullscreen.setVisibility(View.VISIBLE);}else{ab.show();layoutSearchOption.setVisibility(View.VISIBLE);buttonFullscreen.setVisibility(View.GONE);}}
    public void toggleFullscreen(){boolean full=!Pref.getBool(R.string.pref_key_word_fullscreen,false);Pref.putBool(R.string.pref_key_word_fullscreen,full);setFullscreen(full);}
}
