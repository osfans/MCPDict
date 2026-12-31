package com.osfans.mcpdict;

import android.database.Cursor;
import android.content.DialogInterface;
import android.os.Bundle;
import android.content.Intent;
import com.osfans.mcpdict.custom.CustomSchemes;
import com.osfans.mcpdict.custom.CustomSchemeFiles;
import com.osfans.mcpdict.custom.CustomLanguagePopup;
import android.text.TextUtils;
import android.util.Log;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemSelectedListener;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.Fragment;

import com.osfans.mcpdict.Adapter.DivisionAdapter;
import com.osfans.mcpdict.Adapter.LanguageAdapter;
import com.osfans.mcpdict.Adapter.StringArrayAdapter;
import com.osfans.mcpdict.DB.FILTER;
import com.osfans.mcpdict.Adapter.PagerAdapter;
import com.osfans.mcpdict.UI.HomophoneDialog;
import com.osfans.mcpdict.UI.LanguageCatalog;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.UI.MatrixTableView;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.UI.ResultFragment;
import com.osfans.mcpdict.UI.SearchView;
import com.osfans.mcpdict.Util.Pref;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Future;
import java.util.LinkedHashSet;
import java.util.Objects;

public class DictFragment extends Fragment implements RefreshableFragment {

    private static final String TAG = "DictFragment";
    private View selfView;
    private SearchView searchView;
    private Spinner spinnerType, spinnerDict, spinnerProvinces, spinnerDivisions, spinnerRecommend, spinnerEditor;
    private AutoCompleteTextView acSearchLang;
    private TextView customCount, customScheme, customGroup;
    private ResultFragment fragmentResult;
    private String catalogDivision;
    private Pref.LanguageVisibility catalogVisibility;
    ArrayAdapter<CharSequence> adapterDict, adapterProvince, adapterRecommend, adapterEditor;
    DivisionAdapter adapterDivision;
    private View layoutSearchOption, layoutSearchLang;
    private LinearLayout layoutFilters;
    private View buttonFullscreen;
    private boolean mInitialized = false;
    private ListView soundResults;
    private Spinner spinnerFilters;
    private Future<?> soundTask;
    private int soundGeneration, soundPosition, soundTop;
    private Query activeSoundQuery;
    private final ArrayDeque<Previous> previousQueries = new ArrayDeque<>();
    private Query navigationTarget;

    private record Query(String text, String language, DB.SEARCH type, FILTER filter) {
        static Query current() {
            return new Query(Pref.getInput(), Pref.getLanguage(),
                    DB.SEARCH.values()[Pref.getInt(R.string.pref_key_type)], Pref.getFilter());
        }
        boolean component() {
            return type == DB.SEARCH.YIN && (text.contains("*") || text.contains("＊"));
        }
    }

    private record Previous(Query query, int position, int top) {}

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        // A hack to avoid nested fragments from being inflated twice
        // Reference: http://stackoverflow.com/a/14695397
        if (selfView != null) {
            ViewGroup parent = (ViewGroup) selfView.getParent();
            if (parent != null) parent.removeView(selfView);
            return selfView;
        }
        Pref.putInput("");

        // Inflate the fragment view
        selfView = inflater.inflate(R.layout.fragment_dictionary, container, false);

        // Set up the search view
        searchView = selfView.findViewById(R.id.search_view);
        searchView.setSearchButtonOnClickListener(view -> refresh());

        // Set up the spinner
        layoutSearchOption = selfView.findViewById(R.id.layout_options);
        buttonFullscreen = selfView.findViewById(R.id.button_fullscreen);
        buttonFullscreen.setOnClickListener(v -> toggleFullscreen());
        setFullscreen(Pref.getBool(R.string.pref_key_fullscreen, false));

        selfView.findViewById(R.id.button_view_toggle).setOnClickListener(v -> {
            if (fragmentResult == null) return;
            String state;
            if (!fragmentResult.isTableMode()) {
                fragmentResult.showTableMode(MatrixTableView.Orientation.LANGUAGES_AS_ROWS);
                state = "語言在左";
            } else if (fragmentResult.getTableOrientation() == MatrixTableView.Orientation.LANGUAGES_AS_ROWS) {
                fragmentResult.showTableMode(MatrixTableView.Orientation.CHARACTERS_AS_ROWS);
                state = "語言在上";
            } else {
                fragmentResult.showListMode();
                state = "列表";
            }
            v.setContentDescription("目前：" + state + "；點擊切換下一個視圖");
            androidx.appcompat.widget.TooltipCompat.setTooltipText(v, state);
        });
        selfView.findViewById(R.id.button_hz_option).setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(v.getContext(), v);
            popup.inflate(R.menu.tool);
            Menu menu = popup.getMenu();
            MenuItem item = menu.findItem(R.id.menu_item_allow_variants);
            item.setChecked(Pref.getBool(R.string.pref_key_allow_variants, true));
            menu.findItem(R.id.menu_item_merge_comment_results).setChecked(Pref.getBool(R.string.pref_key_merge_comment_results, false));
            item = menu.findItem(R.id.menu_group_hz_range);
            SubMenu subMenu = item.getSubMenu();
            if (subMenu != null) {
                String[] charsets = Pref.getStringArray(R.array.pref_entries_charset);
                MenuItem subItem;
                int charsetIndex = Pref.getInt(R.string.pref_key_charset);
                for (int i = 0; i < charsets.length; i ++) {
                    subItem = subMenu.add(R.id.group_hz_range, i, i, charsets[i]);
                    if (charsetIndex == i) subItem.setChecked(true);
                }
                subMenu.setGroupCheckable(R.id.group_hz_range, true, true);
            }
            Pref.LanguageVisibility visibility = Pref.languageVisibility(false);
            menu.findItem(R.id.menu_item_show_islands).setChecked(visibility.islands());
            menu.findItem(R.id.menu_item_show_history).setChecked(visibility.history());

            menu.findItem(R.id.menu_item_copy_source).setChecked(Pref.getBool(R.string.pref_copy_source,false));
            popup.setOnMenuItemClickListener(item1 -> {
                int id = item1.getItemId();
                int gid = item1.getGroupId();

                if (gid == R.id.group_hz_range) {
                    Pref.putInt(R.string.pref_key_charset, id);
                    search();
                }
                else if (id == R.id.menu_item_show_islands || id == R.id.menu_item_show_history) {
                    int key = id == R.id.menu_item_show_islands ? R.string.pref_show_islands : R.string.pref_show_history;
                    Pref.putBool(key, !item1.isChecked());
                    ((LanguageAdapter) acSearchLang.getAdapter()).setFilter(DB.characterVisibilityClause());
                    search();
                }
                else if (id == R.id.menu_item_merge_comment_results) {
                    Pref.putBool(R.string.pref_key_merge_comment_results, !item1.isChecked());
                    search();
                }
                else if (id == R.id.menu_item_copy_source) Pref.putBool(R.string.pref_copy_source,!item1.isChecked());
                else if (id == R.id.menu_item_fullscreen) toggleFullscreen();
                else if (id == R.id.menu_item_allow_variants) {
                    Pref.putBool(R.string.pref_key_allow_variants, !item1.isChecked());
                    search();
                }
                return true;
            });
            popup.show();
        });

        layoutSearchLang = selfView.findViewById(R.id.layout_search_lang);

        spinnerType = selfView.findViewById(R.id.spinner_type);
        ((ArrayAdapter<?>)spinnerType.getAdapter()).setDropDownViewResource(R.layout.spinner_item);
        spinnerType.setSelection(Pref.getInt(R.string.pref_key_type));
        spinnerType.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Pref.putInt(R.string.pref_key_type, position);
                boolean showDictionary = (position == DB.SEARCH.DICT.ordinal());
                spinnerDict.setVisibility(showDictionary ? View.VISIBLE : View.GONE);
                layoutSearchLang.setVisibility(!showDictionary? View.VISIBLE : View.GONE);
                searchView.setHint(position);
                search();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        spinnerDict = selfView.findViewById(R.id.spinner_dict);
        adapterDict = new StringArrayAdapter(requireActivity());
        spinnerDict.setAdapter(adapterDict);
        spinnerDict.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String value = Objects.toString(adapterDict.getItem(position));
                Pref.putDict(value);
                search();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        layoutFilters = selfView.findViewById(R.id.layout_filters);
        selfView.findViewById(R.id.layout_area).setTag(FILTER.AREA);
        selfView.findViewById(R.id.layout_current).setTag(FILTER.CURRENT);
        selfView.findViewById(R.id.layout_custom).setTag(FILTER.CUSTOM);
        selfView.findViewById(R.id.layout_division).setTag(FILTER.DIVISION);
        selfView.findViewById(R.id.layout_recommend).setTag(FILTER.RECOMMEND);
        selfView.findViewById(R.id.layout_editor).setTag(FILTER.EDITOR);

        spinnerRecommend= selfView.findViewById(R.id.spinner_recommend);
        adapterRecommend = new StringArrayAdapter(requireActivity());
        spinnerRecommend.setAdapter(adapterRecommend);
        spinnerRecommend.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String value = Objects.toString(adapterRecommend.getItem(position)).split(" ")[0];
                Pref.putStr(R.string.pref_key_recommend, position == 0 ? "" : value);
                search();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        spinnerEditor= selfView.findViewById(R.id.spinner_editor);
        adapterEditor = new StringArrayAdapter(requireActivity());
        spinnerEditor.setAdapter(adapterEditor);
        spinnerEditor.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String value = Objects.toString(adapterEditor.getItem(position)).split(" ")[0];
                Pref.putStr(R.string.pref_key_editor, position == 0 ? "" : value);
                search();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        spinnerProvinces = selfView.findViewById(R.id.spinner_provinces);
        adapterProvince = new StringArrayAdapter(requireActivity());
        spinnerProvinces.setAdapter(adapterProvince);
        spinnerProvinces.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String value = Objects.toString(adapterProvince.getItem(position)).split(" ")[0];
                Pref.putProvince(position == 0 ? "" : value);
                search();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        spinnerDivisions = selfView.findViewById(R.id.spinner_divisions);
        adapterDivision = new DivisionAdapter(requireActivity());
        spinnerDivisions.setAdapter(adapterDivision);
        spinnerDivisions.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String value = (position == 0) ? "" : Objects.toString(adapterDivision.getItem(position));
                Pref.putDivision(value);
                search();
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        acSearchLang = selfView.findViewById(R.id.text_search_lang);
        LanguageAdapter searchLanguages = new LanguageAdapter(requireContext());
        searchLanguages.setFilter(DB.characterVisibilityClause());
        acSearchLang.setAdapter(searchLanguages);
        acSearchLang.setOnFocusChangeListener((v, focused) -> {
            if (focused) showLanguageSuggestions((AutoCompleteTextView) v);
        });
        String language = Pref.getLanguage();
        acSearchLang.setText(language, false);
        acSearchLang.setOnItemClickListener((adapterView, view, i, l) -> {
            String lang = acSearchLang.getText().toString();
            Pref.putLanguage(lang);
            search();
        });
        selfView.findViewById(R.id.button_lang_clear).setOnClickListener(v -> {
            String lang = "";
            acSearchLang.setText(lang);
            Pref.putLanguage(lang);
            if (TextUtils.isEmpty(Pref.getInput()) || "□".equals(Pref.getInput().trim())
                    || Query.current().component()) refresh();
            acSearchLang.requestFocus();
        });

        customCount = selfView.findViewById(R.id.text_custom_count);
        customCount.setOnClickListener(anchor -> CustomLanguagePopup.show(anchor, this::customChanged));
        customScheme = selfView.findViewById(R.id.spinner_custom_scheme);
        customScheme.setOnClickListener(anchor -> startActivity(new Intent(requireContext(),com.osfans.mcpdict.custom.CustomSchemesActivity.class)));
        customGroup = selfView.findViewById(R.id.button_custom_group);
        customGroup.setOnClickListener(anchor -> {
            java.util.List<String> paths=new java.util.ArrayList<>();paths.add("");paths.addAll(CustomSchemes.groups());
            com.osfans.mcpdict.custom.GroupTreePopup.show(anchor, paths, CustomSchemes.scope(),
                    '／', getString(R.string.division), scope -> {
                        CustomSchemes.setScope(scope);
                        customChanged();
                    });
        });
        getChildFragmentManager().setFragmentResultListener(CustomSchemeFiles.CHANGED,this,(key,result)->customChanged());
        CheckBox deduplicate = selfView.findViewById(R.id.checkbox_custom_deduplicate);
        deduplicate.setChecked(CustomSchemes.deduplicate());
        deduplicate.setOnCheckedChangeListener((button, checked) -> {
            CustomSchemes.setDeduplicate(checked);
            refreshCustomCount();
            if (Pref.getFilter() == FILTER.CUSTOM) search();
        });
        // Set up the checkboxes
        soundResults = selfView.findViewById(R.id.sound_search_results);
        spinnerFilters = selfView.findViewById(R.id.spinner_filters);
        ((ArrayAdapter<?>)spinnerFilters.getAdapter()).setDropDownViewResource(R.layout.spinner_item);
        spinnerFilters.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Pref.putFilter(position);
                FILTER filter = Pref.getFilter();
                toggleLayoutFilters(filter);
                search();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        spinnerFilters.setSelection(Pref.getFilter().ordinal());

        CheckBox checkPfg = selfView.findViewById(R.id.checkbox_pfg);
        checkPfg.setChecked(Pref.getBool(R.string.pref_key_pfg, false));
        checkPfg.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Pref.putBool(R.string.pref_key_pfg, isChecked);
            search();
        });

        Spinner spinnerAreaLevel = selfView.findViewById(R.id.spinner_area_level);
        ((ArrayAdapter<?>)spinnerAreaLevel.getAdapter()).setDropDownViewResource(R.layout.spinner_item);
        spinnerAreaLevel.setOnItemSelectedListener(new OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                Pref.putInt(R.string.pref_key_area_level, i);
                search();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        spinnerAreaLevel.setSelection(Pref.getInt(R.string.pref_key_area_level));

        // Get a reference to the SearchResultFragment
        fragmentResult = (ResultFragment) getChildFragmentManager().findFragmentById(R.id.fragment_search_result);
        View.OnTouchListener listener = new View.OnTouchListener() {
            private final GestureDetector gestureDetector = new GestureDetector(requireActivity(), new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDoubleTap(@NonNull MotionEvent e) {
                    toggleFullscreen();
                    return true;
                }
            });

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                boolean ret = gestureDetector.onTouchEvent(event);
                if (!ret) v.performClick();
                return false;
            }
        };
        searchView.findViewById(R.id.text_query).setOnTouchListener(listener);
        selfView.setClickable(true);
        return selfView;
    }

    private void toggleLayoutFilters(FILTER filter) {
        int n = layoutFilters.getChildCount();
        layoutFilters.setVisibility(View.GONE);
        for(int i = 0; i < n; i++) {
            View v = layoutFilters.getChildAt(i);
            FILTER f = (FILTER) v.getTag();
            v.setVisibility(f.compareTo(filter) == 0 ? View.VISIBLE : View.GONE);
        }
        layoutFilters.setVisibility(View.VISIBLE);
    }

    public void setType(int value) {
        spinnerType.setSelection(value);
        Pref.putInt(R.string.pref_key_type, value);
    }

    @Override
    public void refresh() {
        refreshCustomCount();
        LanguageCatalog catalog = selfView.findViewById(R.id.language_catalog);
        boolean showCatalog = TextUtils.isEmpty(Pref.getInput()) && DB.isMainPage(Pref.getLanguage());
        View results = selfView.findViewById(R.id.fragment_search_result);
        TextView scopeHint = selfView.findViewById(R.id.unknown_scope_hint);
        Query query = Query.current();
        if (query.component() && query.filter() != FILTER.CURRENT && !DB.isNotLang(Pref.getLabel())
                && HomophoneTable.Component.parse(query.text()) != null) {
            Pref.putFilter(FILTER.CURRENT.ordinal());
            spinnerFilters.setSelection(FILTER.CURRENT.ordinal());
            query = Query.current();
        }
        if (!query.equals(navigationTarget)) {
            soundPosition = soundTop = 0;
            previousQueries.clear();
            navigationTarget = null;
        }
        // Recognize a component before DB.search normalizes punctuation and limits ordinary results.
        boolean component = query.component();
        spinnerFilters.setEnabled(!component);
        layoutFilters.setVisibility(component ? View.GONE : View.VISIBLE);
        selfView.findViewById(R.id.button_view_toggle).setVisibility(component ? View.INVISIBLE : View.VISIBLE);
        if (component) {
            catalog.setVisibility(View.GONE);
            results.setVisibility(View.GONE);
            showSoundResults(query, scopeHint);
            return;
        }
        clearSoundResults();
        scopeHint.setText(R.string.unknown_scope_hint);
        scopeHint.setVisibility(View.GONE);
        results.setVisibility(showCatalog ? View.GONE : View.VISIBLE);
        catalog.setVisibility(showCatalog ? View.VISIBLE : View.GONE);
        if (showCatalog) {
            Pref.LanguageVisibility visibility = Pref.languageVisibility(false);
            if (DB.FQ != null && (!DB.FQ.equals(catalogDivision) || !visibility.equals(catalogVisibility))) {
                catalogVisibility = visibility;
                catalog.bind(false, DB.characterVersion(), DB.characterCatalog(),
                        entry -> App.showCharacterInfo(requireContext(), entry.name()));
                catalogDivision = DB.FQ;
            }
            if (fragmentResult != null) fragmentResult.setData(null);
            return;
        }
        long start = System.currentTimeMillis();
        Cursor cursor = DB.search(() -> {
            results.setVisibility(View.GONE);
            scopeHint.setVisibility(View.VISIBLE);
        });
        if (fragmentResult != null) {
            Log.d(TAG, String.format("search %s cost %d ms",  Pref.getInput(), (System.currentTimeMillis() - start)));
            fragmentResult.setData(cursor);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshCustomSchemes();
        CheckBox deduplicate = selfView.findViewById(R.id.checkbox_custom_deduplicate);
        deduplicate.setChecked(CustomSchemes.deduplicate());
        if (((MainActivity) requireActivity()).consumeMemoLookup(this)) return;
        if (((MainActivity) requireActivity()).consumeCatalogRequest(PagerAdapter.PAGE.DICTIONARY)) {
            goHome();
        } else {
            refresh();
        }
    }

    boolean isAtHome() {
        if (getView() == null) return true;
        LanguageCatalog catalog = selfView.findViewById(R.id.language_catalog);
        return catalog.isAtStart() && searchView.getQuery().isEmpty() && acSearchLang.length() == 0
                && spinnerType.getSelectedItemPosition() == DB.SEARCH.HZ.ordinal()
                && Pref.getFilter() == FILTER.ALL;
    }

    void goHome() {
        previousQueries.clear();
        navigationTarget = null;
        selfView.clearFocus();
        acSearchLang.dismissDropDown();
        setType(DB.SEARCH.HZ.ordinal());
        Pref.putFilter(FILTER.ALL.ordinal());
        spinnerFilters.setSelection(FILTER.ALL.ordinal());
        toggleLayoutFilters(FILTER.ALL);
        Pref.putLanguage("");
        acSearchLang.setText("", false);
        searchView.setQuery("", false);
        refresh();
        ((LanguageCatalog) selfView.findViewById(R.id.language_catalog)).resetOrderAndScroll();
    }

    private void clearSoundResults() {
        if (activeSoundQuery == null) return;
        activeSoundQuery = null;
        soundGeneration++;
        if (soundTask != null) soundTask.cancel(true);
        soundTask = null;
        soundResults.setVisibility(View.GONE);
        soundResults.setAdapter(null);
    }

    private void showSoundResults(Query query, TextView hint) {
        if (query.equals(activeSoundQuery)) return;
        clearSoundResults();
        activeSoundQuery = query;
        hint.setVisibility(View.VISIBLE);
        HomophoneTable.Component component = HomophoneTable.Component.parse(query.text());
        if (component == null) {
            hint.setText(R.string.sound_search_pattern);
            return;
        }
        String label = Pref.getLabel();
        if (DB.isNotLang(label)) {
            hint.setText(R.string.sound_search_language);
            return;
        }
        hint.setText(R.string.homophone_loading);
        int request = ++soundGeneration;
        MainActivity activity = (MainActivity) requireActivity();
        soundTask = activity.mExecutorService.submit(() -> {
            try {
                List<HomophoneTable.Row> rows = component.select(DB.homophones(label));
                activity.runOnUiThread(() -> {
                    if (request != soundGeneration || getView() == null) return;
                    if (rows.isEmpty()) {
                        hint.setText(R.string.no_matches);
                        return;
                    }
                    hint.setVisibility(View.GONE);
                    soundResults.setAdapter(new HomophoneDialog.TableAdapter(label, rows,
                            hint.getCurrentTextColor(), hz -> navigate(new Query(hz, query.language(),
                                    DB.SEARCH.HZ, FILTER.CURRENT))));
                    soundResults.setVisibility(View.VISIBLE);
                    soundResults.setSelectionFromTop(soundPosition, soundTop);
                });
            } catch (RuntimeException error) {
                Log.e(TAG, "Cannot load reading results", error);
                activity.runOnUiThread(() -> {
                    if (request == soundGeneration && getView() != null) hint.setText(R.string.homophone_load_error);
                });
            }
        });
    }

    void lookupMemoCharacter(String head, String label) {
        String language = label.isEmpty() ? "" : DB.getLanguageByLabel(label);
        navigate(new Query(head,language,DB.SEARCH.HZ,language.isEmpty() ? FILTER.ALL : FILTER.CURRENT));
    }

    void searchReading(String text, String label) {
        navigate(new Query(text, DB.getLanguageByLabel(label), DB.SEARCH.YIN, FILTER.CURRENT));
    }

    private void navigate(Query target) {
        Query current = Query.current();
        if (target.equals(current)) return;
        ViewGroup list = current.component() ? soundResults : selfView.findViewById(R.id.recycler_view);
        View first = list.getChildAt(0);
        int position = list == soundResults ? soundResults.getFirstVisiblePosition()
                : first == null ? 0 : ((androidx.recyclerview.widget.RecyclerView) list).getChildAdapterPosition(first);
        previousQueries.push(new Previous(current, Math.max(position, 0), first == null ? 0 : first.getTop()));
        if (previousQueries.size() > 32) previousQueries.removeLast();
        applyQuery(target, 0, 0);
    }

    boolean backToQuery() {
        if (previousQueries.isEmpty() || !Query.current().equals(navigationTarget)) return false;
        Previous previous = previousQueries.pop();
        applyQuery(previous.query(), previous.position(), previous.top());
        return true;
    }

    private void applyQuery(Query target, int position, int top) {
        navigationTarget = target;
        selfView.clearFocus();
        acSearchLang.dismissDropDown();
        Pref.putLanguage(target.language());
        setType(target.type().ordinal());
        Pref.putFilter(target.filter().ordinal());
        spinnerFilters.setSelection(target.filter().ordinal());
        toggleLayoutFilters(target.filter());
        searchView.setQuery(target.text(), false);
        refreshSearchLang();
        soundPosition = position;
        soundTop = top;
        refresh();
        if (!target.component()) {
            androidx.recyclerview.widget.RecyclerView list = selfView.findViewById(R.id.recycler_view);
            if (list.getLayoutManager() instanceof androidx.recyclerview.widget.LinearLayoutManager layout)
                layout.scrollToPositionWithOffset(position, top);
        }
    }

    @Override public void onDestroyView() {
        clearSoundResults();
        super.onDestroyView();
    }

    private void refreshSearchLang() {
        String language = Pref.getLanguage();
        if (DB.isNotLang(Pref.getLabel())) language = "";
        acSearchLang.setText(language, false);
        if (acSearchLang.hasFocus()) showLanguageSuggestions(acSearchLang);
    }

    private void showLanguageSuggestions(AutoCompleteTextView input) {
        String query = input.getText().toString();
        LanguageAdapter adapter = (LanguageAdapter) input.getAdapter();
        adapter.getFilter().filter(query, count -> {
            if (count > 0 && input.isAttachedToWindow() && input.hasFocus()
                    && TextUtils.equals(query, input.getText())) {
                input.showDropDown();
            }
        });
    }

    private void refreshDict() {
        String[] columns = DB.getDictionaryColumns();
        if (columns == null) return;
        adapterDict.clear();
        String head = Pref.getString(R.string.dict);
        adapterDict.add(head);
        adapterDict.addAll(columns);
        String value = Pref.getDict();
        int index = TextUtils.isEmpty(value) ? -1 : adapterDict.getPosition(value);
        if (index >= adapterDict.getCount() || index < 0 ) index = 0;
        spinnerDict.setSelection(index);
    }

    private void refreshProvince() {
        String[] columns = DB.getArrays(DB.PROVINCE);
        adapterProvince.clear();
        String head = Pref.getString(R.string.province);
        adapterProvince.add(head);
        adapterProvince.addAll(columns);
        String value = Pref.getProvince();
        int index = adapterProvince.getPosition(value);
        if (index >= adapterProvince.getCount() || index < 0 ) index = 0;
        spinnerProvinces.setSelection(index);
    }

    private void refreshRecommend() {
        String[] columns = DB.getArrays(DB.RECOMMEND);
        adapterRecommend.clear();
        String head = Pref.getString(R.string.recommend);
        adapterRecommend.add(head);
        adapterRecommend.addAll(columns);
        String value = Pref.getStr(R.string.pref_key_recommend, "");
        int index = adapterRecommend.getPosition(value);
        if (index >= adapterRecommend.getCount() || index < 0 ) index = 0;
        spinnerRecommend.setSelection(index);
    }

    private void refreshEditor() {
        String[] columns = DB.getArrays(DB.EDITOR);
        adapterEditor.clear();
        String head = Pref.getString(R.string.editor);
        adapterEditor.add(head);
        adapterEditor.addAll(columns);
        String value = Pref.getStr(R.string.pref_key_editor, "");
        int index = adapterEditor.getPosition(value);
        if (index >= adapterEditor.getCount() || index < 0 ) index = 0;
        spinnerEditor.setSelection(index);
    }

    private void refreshDivision() {
        adapterDivision.clear();
        String head = Pref.getString(R.string.division);
        adapterDivision.add(head);
        String[] fqs = DB.getDivisions();
        adapterDivision.addAll(fqs);
        String value = Pref.getDivision();
        int index = adapterDivision.getPosition(value);
        if (index < 0) Pref.putDivision("");
        spinnerDivisions.setSelection(Math.max(0, index));
    }

    private void refreshCustomSchemes() {
        if (customScheme != null) {
            String scope = CustomSchemes.scope();
            String group = scope.isEmpty() ? "全部分區" : scope.equals(CustomSchemes.ALL_SCOPE) ? "全部方案" : scope;
            String label = CustomSchemes.currentName() + " | " + CustomSchemes.displayGroup(group);
            if(customGroup!=null) {customGroup.setText(CustomSchemes.displayGroup(group));customGroup.setContentDescription(label);}
            customScheme.setText("編輯方案");
            customScheme.setContentDescription(label);
        }
        refreshCustomCount();
    }

    // The dictionary stays mounted behind the notebook. Refresh stars without rerunning its search.
    public void refreshFavoriteMarks() {
        if (fragmentResult == null || fragmentResult.getView() == null) return;
        androidx.recyclerview.widget.RecyclerView rows = fragmentResult.getView().findViewById(R.id.recycler_view);
        if (rows.getAdapter() != null) rows.getAdapter().notifyDataSetChanged();
    }

    public void customChanged() {
        refreshCustomSchemes();
        if (Pref.getFilter() == FILTER.CUSTOM) search();
    }

    private void refreshCustomCount() {
        if (customCount != null) {
            customCount.setText("編輯分區");

        }
    }

    public void refresh(String query, String label) {
        searchView.setQuery(query, false);
        Pref.putLabel(label);
        refresh(query);
    }

    public void refresh(String query) {
        Pref.putInput(query);
        refreshSearchLang();
        refresh();
    }

    @Override
    public void onStart() {
        super.onStart();
        refreshAdapter();
    }

    public void refreshAdapter() {
        refreshSearchLang();
        refreshCustomSchemes();
        if (adapterDivision != null) refreshDivision();
        if (adapterRecommend != null) refreshRecommend();
        if (adapterEditor != null) refreshEditor();
        if (adapterProvince != null) refreshProvince();
        if (adapterDict != null) refreshDict();
        searchView.updateButtonKeyboard();
        mInitialized = true;
        refresh();
    }

    public void setFullscreen(boolean full) {
        ActionBar ab = ((AppCompatActivity) requireActivity()).getSupportActionBar();
        if (ab == null) return;
        if (full) {
            ab.hide();
            layoutSearchOption.setVisibility(View.GONE);
            buttonFullscreen.setVisibility(View.VISIBLE);
        } else {
            ab.show();
            layoutSearchOption.setVisibility(View.VISIBLE);
            buttonFullscreen.setVisibility(View.GONE);
        }
    }

    public void toggleFullscreen() {
        boolean full = !Pref.getBool(R.string.pref_key_fullscreen, false);
        Pref.putBool(R.string.pref_key_fullscreen, full);
        setFullscreen(full);
    }

    private void search() {
        if (mInitialized) searchView.setQuery(searchView.getQuery(), true);
    }
}
