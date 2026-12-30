package com.osfans.mcpdict.Adapter;

import androidx.annotation.NonNull;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.osfans.mcpdict.DictFragment;
import com.osfans.mcpdict.HomeFragment;
import com.osfans.mcpdict.wordlist.WordFragment;

public class PagerAdapter extends FragmentStateAdapter {
    public enum PAGE {
        HOME, DICTIONARY, WORD
    }

    public PagerAdapter(FragmentActivity fa) {
        super(fa);
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        return switch (PAGE.values()[position]) {
            case HOME -> new HomeFragment();
            case DICTIONARY -> new DictFragment();
            case WORD -> new WordFragment();
        };
    }

    @Override
    public int getItemCount() {
        return PAGE.values().length;
    }
}
