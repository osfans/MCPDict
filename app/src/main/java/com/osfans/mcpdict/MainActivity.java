package com.osfans.mcpdict;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;

import com.osfans.mcpdict.Adapter.PagerAdapter;
import com.osfans.mcpdict.Favorite.FavoriteFragment;
import com.osfans.mcpdict.Favorite.MemoEditor;
import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.UI.GuessHzFragment;
import com.osfans.mcpdict.UI.GuessLangFragment;
import com.osfans.mcpdict.UI.MapView;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.Favorite.UserDB;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.audio.IpaSpeechPlayer;
import com.osfans.mcpdict.wordlist.WordDB;
import com.osfans.mcpdict.wordlist.WordFragment;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private ViewPager2 mPager;
    private Toolbar sectionToolbar;
    private boolean showingFavorites;
    private final OnBackPressedCallback backToHome = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (section() != null) closeSection();
            else if (getCurrentFragment() instanceof DictFragment dict && dict.backToQuery()) hideKeyboard();
            else showHome();
        }
    };
    private PagerAdapter.PAGE requestedCatalog;
    private boolean dataReady;
    private IpaSpeechPlayer ipaSpeech;
    private Boolean ipaSpeechAvailable;
    ExecutorService mExecutorService;

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        boolean inWordList = mPager != null && mPager.getCurrentItem() == PagerAdapter.PAGE.WORD.ordinal();
        menu.findItem(R.id.menu_item_favorite).setEnabled(dataReady);
        menu.findItem(R.id.menu_item_yindian_games).setEnabled(dataReady);
        prepareWordToolbarAction(menu.findItem(R.id.menu_item_info), inWordList);
        prepareWordToolbarAction(menu.findItem(R.id.menu_item_home), inWordList);
        return super.onPrepareOptionsMenu(menu);
    }

    private void prepareWordToolbarAction(MenuItem item, boolean inWordList) {
        if (item == null) return;
        if (!inWordList) {
            item.setActionView(null);
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            return;
        }
        android.widget.TextView action = new androidx.appcompat.widget.AppCompatTextView(this);
        action.setTextAppearance(androidx.appcompat.R.style.TextAppearance_AppCompat_Widget_ActionBar_Menu);
        action.setText(item.getTitle());
        action.setGravity(android.view.Gravity.CENTER);
        int size = Math.round(48 * getResources().getDisplayMetrics().density);
        action.setLayoutParams(new android.view.ViewGroup.LayoutParams(size,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        action.setMinHeight(size);
        android.util.TypedValue background = new android.util.TypedValue();
        if (getTheme().resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, background, true)) {
            action.setBackgroundResource(background.resourceId);
        }
        action.setContentDescription(item.getTitle());
        action.setFocusable(true);
        action.setOnClickListener(view -> onOptionsItemSelected(item));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(action, item.getTitle());
        item.setActionView(action);
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        Intent intent;
        int id = item.getItemId();
        if (id == R.id.menu_item_settings) {
            intent = new Intent(this, SettingsActivity.class);
            startActivity(intent);
            return true;
        }
        if (id == R.id.menu_item_info) {
            if (!(getCurrentFragment() instanceof Fragment page) || page instanceof HomeFragment) return true;
            View content = page.getView();
            if (content == null) return true;
            // The character and word landing pages already display the language catalog.
            View catalog = content.findViewById(R.id.language_catalog);
            if (catalog != null && catalog.getVisibility() == View.VISIBLE) return true;
            if (page instanceof WordFragment wordFragment) wordFragment.showInfo();
            else App.info(this, "");
            return true;
        }
        if (id == R.id.menu_item_help) {
            App.help(this);
            return true;
        }
        if (id == R.id.menu_item_about) {
            App.about(this);
            return true;
        }
        if (id == R.id.menu_item_home) {
            showHome();
            return true;
        }
        if (id == R.id.menu_item_map) {
            if(getCurrentFragment() instanceof WordFragment wordFragment)wordFragment.showMap();
            else new MapView(this, "").show();
            return true;
        }
        if (id == R.id.menu_item_favorite) {
            openSection(new FavoriteFragment());
            return true;
        }
        if (id == R.id.menu_item_yindian_games) {
            openSection(new GamesFragment());
            return true;
        }
        if (id == R.id.menu_item_yindian_tools) {
            startActivity(new Intent(this, ToolsActivity.class));
            return true;
        }
        intent = item.getIntent();
        if (intent != null) {
            startActivity(intent);
            return true;
        }
        CharSequence url = item.getTitleCondensed();
        if (!TextUtils.isEmpty(url) && (url.toString().startsWith("http://") || url.toString().startsWith("https://"))) {
            intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url.toString()));
            startActivity(intent);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        App.setLocale();
        App.setActivityTheme(this);
        mExecutorService = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());

        CharSequence query = savedInstanceState == null
                ? getIntent().getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) : null;
        mExecutorService.execute(() -> {
            //Background work here
            Orthography.initialize(getResources());
            UserDB.initialize(this);
            DB.initialize(this);
            DB.initFQ();
            // A missing word database must not prevent opening the character dictionary.
            try {
                WordDB.initialize(this);
            } catch (IllegalStateException error) {
                android.util.Log.e("MainActivity", "Word catalog unavailable", error);
            }
            handler.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                dataReady = true;
                invalidateOptionsMenu();
                if (getFragment(PagerAdapter.PAGE.HOME.ordinal()) instanceof HomeFragment home) home.refresh();
                if (section() instanceof RefreshableFragment restored) restored.refresh();
                if (getDictionaryFragment() != null && getDictionaryFragment().getView() != null) {
                    if (!TextUtils.isEmpty(query)) {
                        getDictionaryFragment().refresh(query.toString(), "");
                    } else {
                        getDictionaryFragment().refreshAdapter();
                    }
                }
            });
        });

        // Set up activity layout
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        Toolbar myToolbar = findViewById(R.id.my_toolbar);
        setSupportActionBar(myToolbar);
        mPager = findViewById(R.id.pager);
        mPager.setUserInputEnabled(true);
        sectionToolbar = findViewById(R.id.section_toolbar);
        sectionToolbar.setNavigationOnClickListener(v -> closeSection());
        getOnBackPressedDispatcher().addCallback(this, backToHome);
        getSupportFragmentManager().addOnBackStackChangedListener(this::updateSection);
        mPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) {
                updatePageTitle(position);
                backToHome.setEnabled(section() != null || position != PagerAdapter.PAGE.HOME.ordinal());
                invalidateOptionsMenu();
            }
        });
        initAdapter();
        updateSection();
        // Text shared from another app still goes straight to the dictionary.
        if (!TextUtils.isEmpty(query)) mPager.setCurrentItem(PagerAdapter.PAGE.DICTIONARY.ordinal(), false);
        updatePageTitle(mPager.getCurrentItem());
    }

    // Offscreen pages may refresh while the selected page is already visible.
    private void updatePageTitle(int position) {
        int title = switch (PagerAdapter.PAGE.values()[position]) {
            case HOME -> R.string.home_title;
            case DICTIONARY -> R.string.home_characters;
            case WORD -> R.string.home_words;
        };
        setTitle(title);
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager keyboard =
                getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(mPager.getWindowToken(), 0);
    }

    private Fragment section() {
        return getSupportFragmentManager().findFragmentById(R.id.section_content);
    }

    // Leave the three pager fragments intact, including their current query and scroll position.
    void openSection(Fragment screen) {
        if (!dataReady || getSupportFragmentManager().isStateSaved()) return;
        hideKeyboard();
        getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.section_content, screen)
                .addToBackStack(null)
                .commit();
    }

    public void openMemo(String id) {
        if (!(section() instanceof MemoEditor)) openSection(MemoEditor.page(id));
    }

    private void closeSection() {
        if (getSupportFragmentManager().isStateSaved()) return;
        hideKeyboard();
        getSupportFragmentManager().popBackStack();
    }

    private void updateSection() {
        Fragment screen = section();
        boolean open = screen != null;
        findViewById(R.id.main_pages).setVisibility(open ? View.GONE : View.VISIBLE);
        findViewById(R.id.section_panel).setVisibility(open ? View.VISIBLE : View.GONE);
        backToHome.setEnabled(open || mPager.getCurrentItem() != PagerAdapter.PAGE.HOME.ordinal());
        if (screen instanceof GamesFragment) sectionToolbar.setTitle(R.string.games_title);
        else if (screen instanceof GuessHzFragment) sectionToolbar.setTitle(R.string.game_guess_hz);
        else if (screen instanceof GuessLangFragment) sectionToolbar.setTitle(R.string.game_guess_lang);
        else if (screen instanceof FavoriteFragment) sectionToolbar.setTitle(R.string.favorite_title);

        if (showingFavorites && !open && getCurrentFragment() instanceof DictFragment dict)
            dict.refreshFavoriteMarks();
        showingFavorites = screen instanceof FavoriteFragment || screen instanceof MemoEditor;
    }

    private record MemoLookup(PagerAdapter.PAGE page, String head, String label) {}
    private MemoLookup memoLookup;

    public void openMemoEntry(String head, String label, boolean word) {
        requestedCatalog = null;
        hideKeyboard();
        // An editor may have the notebook list beneath it. Reveal the pager for the lookup.
        if (section() != null) getSupportFragmentManager().popBackStack(null,
                androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE);
        PagerAdapter.PAGE page = word ? PagerAdapter.PAGE.WORD : PagerAdapter.PAGE.DICTIONARY;
        memoLookup = new MemoLookup(page,head,label);
        mPager.setCurrentItem(page.ordinal(),false);
        // A newly created pager page also consumes this request in onResume.
        mPager.post(() -> {
            RefreshableFragment screen = getFragment(page.ordinal());
            if (screen instanceof Fragment f && f.isResumed()) consumeMemoLookup(f);
        });
    }

    public boolean consumeMemoLookup(Fragment screen) {
        MemoLookup target = memoLookup;
        if (target == null || mPager.getCurrentItem() != target.page().ordinal()) return false;
        if (target.page() == PagerAdapter.PAGE.WORD && screen instanceof WordFragment words) {
            memoLookup = null;
            words.lookupMemoWord(target.head(), target.label());
        } else if (target.page() == PagerAdapter.PAGE.DICTIONARY && screen instanceof DictFragment dict) {
            memoLookup = null;
            dict.lookupMemoCharacter(target.head(),target.label());
        } else return false;
        return true;
    }

    void searchReading(String query, String label) {
        requestedCatalog = null;
        hideKeyboard();
        if (section() != null) closeSection();
        mPager.setCurrentItem(PagerAdapter.PAGE.DICTIONARY.ordinal(), false);
        mPager.post(() -> {
            DictFragment dict = getDictionaryFragment();
            if (dict != null && dict.getView() != null) dict.searchReading(query, label);
        });
    }

    private void showHome() {
        requestedCatalog = null;
        hideKeyboard();
        RefreshableFragment current = getCurrentFragment();
        if (current instanceof DictFragment dict && !dict.isAtHome()) {
            dict.goHome();
        } else if (current instanceof WordFragment words && !words.isAtHome()) {
            words.goHome();
        } else if (current instanceof HomeFragment home) {
            home.scrollToTop();
        } else {
            mPager.setCurrentItem(PagerAdapter.PAGE.HOME.ordinal(), false);
        }
    }

    public boolean isDataReady() {
        return dataReady;
    }

    void openCatalog(PagerAdapter.PAGE page) {
        requestedCatalog = page;
        mPager.setCurrentItem(page.ordinal(), false);
    }

    // Reset the search only on explicit entry, not on a swipe or return from settings.
    public boolean consumeCatalogRequest(PagerAdapter.PAGE page) {
        if (requestedCatalog != page) return false;
        requestedCatalog = null;
        return true;
    }

    public boolean showIpaSpeechButtons() {
        if (!Pref.getBool(R.string.pref_key_ipa_voice, false)) return false;
        if (ipaSpeechAvailable == null) ipaSpeechAvailable = IpaSpeechPlayer.isAvailable(this);
        return ipaSpeechAvailable;
    }

    public void playIpa(String language, String reading, String preferred) {
        if (!showIpaSpeechButtons()) return;
        if (ipaSpeech == null) ipaSpeech = new IpaSpeechPlayer(this);
        ipaSpeech.play(language, reading, preferred);
    }

    @Override
    protected void onStop() {
        if (ipaSpeech != null) ipaSpeech.stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (ipaSpeech != null) ipaSpeech.close();
        super.onDestroy();
        mExecutorService.close();
    }

    private void initAdapter() {
        PagerAdapter mAdapter = new PagerAdapter(this);
        mPager.setAdapter(mAdapter);
    }

    private RefreshableFragment getFragment(int index) {
        return (RefreshableFragment) getSupportFragmentManager().findFragmentByTag("f" + index);
    }

    @Override
    public void onRestart() {
        super.onRestart();
        refresh();
    }

    public RefreshableFragment getCurrentFragment() {
        if (section() instanceof RefreshableFragment current) return current;
        return getFragment(mPager.getCurrentItem());
    }

    public DictFragment getDictionaryFragment() {
        return (DictFragment) getFragment(PagerAdapter.PAGE.DICTIONARY.ordinal());
    }

    public FavoriteFragment getFavoriteFragment() {
        return section() instanceof FavoriteFragment favorite ? favorite : null;
    }

    public void refresh() {
        RefreshableFragment fragment = getCurrentFragment();
        if (fragment != null) {
            fragment.refresh();
        }
    }
}
