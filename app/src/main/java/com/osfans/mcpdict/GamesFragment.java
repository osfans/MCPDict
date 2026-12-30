package com.osfans.mcpdict;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.osfans.mcpdict.UI.GuessHzFragment;
import com.osfans.mcpdict.UI.GuessLangFragment;
import com.osfans.mcpdict.UI.RefreshableFragment;

public final class GamesFragment extends Fragment implements RefreshableFragment {
    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        ListView list = SectionList.create(requireContext(),
                getString(R.string.game_guess_hz), getString(R.string.game_guess_lang));
        list.setOnItemClickListener((parent, view, position, id) -> {
            MainActivity activity = (MainActivity) requireActivity();
            if (position == 0) activity.openSection(new GuessHzFragment());
            else if (position == 1) activity.openSection(new GuessLangFragment());
        });
        return list;
    }

    @Override public void refresh() {}
}
