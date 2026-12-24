package com.osfans.mcpdict.wordlist;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.SimpleCursorAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.Pref;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

import me.zhanghai.android.fastscroll.FastScrollerBuilder;

/** 詞表專用結果頁，不啟用列聯表。 */
public class WordResultFragment extends Fragment {

    private RecyclerView indexView;
    private RecyclerView resultView;
    private View indexDivider;

    private WordIndexAdapter indexAdapter;
    private WordResultAdapter resultAdapter;
    private String exportLabel;
    private final ActivityResultLauncher<String> createTsv = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/tab-separated-values"), this::saveCompleteWordlist);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) exportLabel = state.getString("exportLabel");
    }

    @Override public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("exportLabel", exportLabel);
    }

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState
    ) {
        View root = inflater.inflate(R.layout.search_result, container, false);

        indexView = root.findViewById(R.id.index_view);
        indexDivider = root.findViewById(R.id.index_divider);
        resultView = root.findViewById(R.id.recycler_view);
        resultView.setPaddingRelative(
                resultView.getPaddingStart(),
                resultView.getPaddingTop(),
                getResources().getDimensionPixelSize(R.dimen.word_result_padding_end),
                resultView.getPaddingBottom());

        View matrix = root.findViewById(R.id.matrix_layout);
        if (matrix != null) matrix.setVisibility(View.GONE);

        indexView.setLayoutManager(
                new LinearLayoutManager(
                        requireContext(),
                        LinearLayoutManager.HORIZONTAL,
                        false
                )
        );
        indexView.addItemDecoration(
                new DividerItemDecoration(
                        requireContext(),
                        LinearLayoutManager.HORIZONTAL
                )
        );

        resultView.setLayoutManager(
                new LinearLayoutManager(requireContext())
        );
        resultView.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull android.graphics.Rect outRect, @NonNull View view,
                                       @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int top = parent.getChildAdapterPosition(view) == 0
                        ? getResources().getDimensionPixelSize(R.dimen.result_list_top_spacing) : 0;
                outRect.set(0, top, 0, 0);
            }
        });

        indexAdapter = new WordIndexAdapter(resultView);
        WordFragment wordPage = (WordFragment) requireParentFragment();
        resultAdapter = new WordResultAdapter(this::showLanguageDetails, wordPage::showHeadwordMap);

        indexView.setAdapter(indexAdapter);
        resultView.setAdapter(resultAdapter);

        new FastScrollerBuilder(resultView).build();

        indexView.setVisibility(View.GONE);
        indexDivider.setVisibility(View.GONE);

        return root;
    }

    @Override public void onDestroyView() {
        if (resultAdapter != null) resultAdapter.changeCursor(null);
        resultAdapter = null; indexAdapter = null;
        indexView = null; resultView = null; indexDivider = null;
        super.onDestroyView();
    }

    public void setData(Cursor cursor, boolean byLanguage) {
        if (indexAdapter == null || resultAdapter == null) {
            if (cursor != null) cursor.close();
            return;
        }

        indexAdapter.changeCursor(byLanguage ? null : cursor);

        boolean hasRows =
                !byLanguage && cursor != null && cursor.getCount() > 0;

        indexView.setVisibility(
                hasRows ? View.VISIBLE : View.GONE
        );
        indexDivider.setVisibility(
                hasRows ? View.VISIBLE : View.GONE
        );

        resultAdapter.changeCursor(cursor, byLanguage);
    }

    void showInfo(String selection) {
        String label = WordDB.getLabelByLanguage(selection);
        if (!WordDB.getLanguageNameByLabel(label).isEmpty()) {
            showLanguageDetails(label);
            return;
        }
        com.osfans.mcpdict.UI.WebView web = new com.osfans.mcpdict.UI.WebView(requireContext(), null);
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view,
                                                               android.webkit.WebResourceRequest request) {
                Uri url = request.getUrl();
                String key = url.getLastPathSegment();
                if (isAdded() && "wordlist".equals(url.getScheme()) && "language".equals(url.getHost())
                        && key != null && !WordDB.getLanguageNameByLabel(key).isEmpty()) {
                    showLanguageDetails(key);
                }
                return true;
            }
        });
        web.loadDataWithBaseURL(null, WordDB.inventoryHtml(), "text/html; charset=utf-8", "utf-8", null);
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(web).setPositiveButton(R.string.ok, null).show();
        dialog.setOnDismissListener(d -> {
            if (web.getParent() instanceof ViewGroup group) group.removeView(web);
            web.destroy();
        });
    }

    private void showLanguageDetails(String label) {
        WordDB.showInfo(requireContext(), label, () -> showCompleteWordlist(label));
    }

    private void showCompleteWordlist(String label) {
        Context context = requireContext();
        ListView list = new ListView(context);
        SimpleCursorAdapter adapter = new SimpleCursorAdapter(context, android.R.layout.simple_list_item_2,
                WordDB.getCompleteWordlist(label), new String[]{"詞語", "讀音"},
                new int[]{android.R.id.text1, android.R.id.text2}, 0);
        adapter.setViewBinder((view, cursor, column) -> {
            TextView text = (TextView) view;
            FontUtil.setTypeface(text);
            String value = cursor.getString(column);
            text.setText(column == 2 ? WordPresentation.format("", value, cursor.getString(3),
                    cursor.getString(4), cursor.getString(5), false,Pref.getBool(R.string.word_show_spelling,true)) : value);
            return true;
        });
        list.setAdapter(adapter);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getString(R.string.wordlist_complete_title, WordDB.getLanguageNameByLabel(label)))
                .setView(list)
                .setNeutralButton(R.string.wordlist_save_tsv, (d, which) -> {
                    exportLabel = label;
                    createTsv.launch(label + ".tsv");
                })
                .setPositiveButton(R.string.ok, null)
                .create();
        dialog.setOnDismissListener(d -> adapter.changeCursor(null));
        dialog.show();
    }

    private void saveCompleteWordlist(Uri uri) {
        String label = exportLabel;
        exportLabel = null;
        if (uri == null || label == null) return;
        Context context = requireContext().getApplicationContext();
        new Thread(() -> {
            int message = R.string.wordlist_saved;
            try (OutputStream stream = context.getContentResolver().openOutputStream(uri)) {
                if (stream == null) throw new IOException("Cannot open the selected document");
                // Let the outer try close the provider's stream.
                BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8));
                WordDB.writeCompleteWordlist(label, writer);
                writer.flush();
            } catch (IOException | RuntimeException error) {
                Log.e("WordList", "Cannot export the wordlist", error);
                message = R.string.wordlist_save_failed;
            }
            int result = message;
            new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(context, result, Toast.LENGTH_SHORT).show());
        }, "wordlist-export").start();
    }
}
