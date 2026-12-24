package com.osfans.mcpdict;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.viewpager2.widget.ViewPager2;

import com.osfans.mcpdict.Adapter.PagerAdapter;
import com.osfans.mcpdict.Favorite.FavoriteDialogs;
import com.osfans.mcpdict.Favorite.FavoriteFragment;
import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.UI.MapView;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.Favorite.UserDB;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.audio.IpaSpeechPlayer;
import com.osfans.mcpdict.wordlist.WordFragment;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private ViewPager2 mPager;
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
        MenuItem wordList = menu.findItem(R.id.menu_item_wordlist);
        if (wordList != null) {
            wordList.setTitle(inWordList ? R.string.wordlist_back_to_dictionary : R.string.wordlist);
        }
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
            if (getCurrentFragment() instanceof WordFragment wordFragment) wordFragment.showInfo();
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
            if (mPager.getCurrentItem() == PagerAdapter.PAGE.WORD.ordinal()) {
                if (getCurrentFragment() instanceof WordFragment words) words.goHome();
                return true;
            }
            if (getDictionaryFragment() != null) {
                mPager.setCurrentItem(PagerAdapter.PAGE.DICTIONARY.ordinal());
                getDictionaryFragment().refresh("", "");
            }
            return true;
        }
        if (id == R.id.menu_item_map) {
            if(getCurrentFragment() instanceof WordFragment wordFragment)wordFragment.showMap();
            else new MapView(this, "").show();
            return true;
        }
        if (id == R.id.menu_item_favorite) {
            if (mPager.getCurrentItem() != PagerAdapter.PAGE.FAVORITE.ordinal()) mPager.setCurrentItem(PagerAdapter.PAGE.FAVORITE.ordinal());
            return true;
        }
        if (id == R.id.menu_item_wordlist) {
            boolean inWordList = mPager.getCurrentItem() == PagerAdapter.PAGE.WORD.ordinal();
            PagerAdapter.PAGE target = inWordList ? PagerAdapter.PAGE.DICTIONARY : PagerAdapter.PAGE.WORD;
            mPager.setCurrentItem(target.ordinal(), false);
            return true;
        }
        if (id == R.id.menu_item_guess_hz) {
            if (mPager.getCurrentItem() != PagerAdapter.PAGE.GUESS_HZ.ordinal()) mPager.setCurrentItem(PagerAdapter.PAGE.GUESS_HZ.ordinal());
            return true;
        }
        if (id == R.id.menu_item_guess_lang) {
            if (mPager.getCurrentItem() != PagerAdapter.PAGE.GUESS_LANG.ordinal()) mPager.setCurrentItem(PagerAdapter.PAGE.GUESS_LANG.ordinal());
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

        mExecutorService.execute(() -> {
            //Background work here
            Orthography.initialize(getResources());
            UserDB.initialize(this);
            DB.initialize(this);
            DB.initFQ();
            FavoriteDialogs.initialize(this);
            handler.post(() -> {
                //UI Thread work here
                if (getDictionaryFragment() != null) {
                    CharSequence query = getIntent().getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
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
        mPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) { invalidateOptionsMenu(); }
        });
        initAdapter();
        // Word lists sit one swipe to the left. ViewPager2 restores its own page on rotation.
        if (savedInstanceState == null) mPager.setCurrentItem(PagerAdapter.PAGE.DICTIONARY.ordinal(), false);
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
        return getFragment(mPager.getCurrentItem());
    }

    public DictFragment getDictionaryFragment() {
        return (DictFragment) getFragment(PagerAdapter.PAGE.DICTIONARY.ordinal());
    }

    public FavoriteFragment getFavoriteFragment() {
        return (FavoriteFragment) getFragment(PagerAdapter.PAGE.FAVORITE.ordinal());
    }

    public void refresh() {
        RefreshableFragment fragment = getCurrentFragment();
        if (fragment != null) {
            fragment.refresh();
        }
    }
}
