package com.osfans.mcpdict;

import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.core.text.HtmlCompat;
import androidx.fragment.app.Fragment;

import com.osfans.mcpdict.Adapter.PagerAdapter.PAGE;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.wordlist.WordDB;

public class HomeFragment extends Fragment implements RefreshableFragment {
    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        MainActivity activity = (MainActivity) requireActivity();
        view.findViewById(R.id.home_characters).setOnClickListener(v -> activity.openCatalog(PAGE.DICTIONARY));
        view.findViewById(R.id.home_words).setOnClickListener(v -> activity.openCatalog(PAGE.WORD));
    }

    @Override public void onResume() {
        super.onResume();
        ActionBar bar = ((MainActivity) requireActivity()).getSupportActionBar();
        if (bar != null) bar.show();
        refresh();
    }

    @Override public void refresh() {
        if (getView() == null) return;
        MainActivity activity = (MainActivity) requireActivity();
        boolean ready = activity.isDataReady();
        requireView().findViewById(R.id.home_characters).setEnabled(ready);
        requireView().findViewById(R.id.home_words).setEnabled(ready && WordDB.tableCount() > 0);
        requireView().findViewById(R.id.home_loading).setVisibility(ready ? View.GONE : View.VISIBLE);
        if (!ready) return;
        TextView intro = requireView().findViewById(R.id.home_intro);
        String stats = getString(R.string.version) + DB.characterVersion() + "<br>"
                + getString(R.string.home_character_count, DB.getLabels().length) + "<br>"
                + (WordDB.tableCount() > 0 ? getString(R.string.word_home_count, WordDB.tableCount())
                : getString(R.string.word_load_error));
        // A paragraph or list already ends with one line break in compact mode.
        String introduction = DB.projectIntroduction().replaceAll(
                "(?i)(<br\\s*/?>|</ul>)\\s*(?=<h2\\b)", "$1<br>");
        intro.setText(HtmlCompat.fromHtml(stats + "<br><br>" + introduction,
                HtmlCompat.FROM_HTML_MODE_COMPACT));
        intro.setMovementMethod(LinkMovementMethod.getInstance());
        FontUtil.setTypeface(intro);
    }

    void scrollToTop() {
        ScrollView scroll = requireView().findViewById(R.id.home_scroll);
        scroll.scrollTo(0, 0);
    }
}
