package com.osfans.mcpdict.UI;

import android.database.Cursor;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.osfans.mcpdict.Adapter.IndexAdapter;
import com.osfans.mcpdict.Adapter.ResultAdapter;
import com.osfans.mcpdict.Orth.Orthography;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.Pref;

import me.zhanghai.android.fastscroll.FastScrollerBuilder;

public class ResultFragment extends Fragment {

    private View selfView;
    private RecyclerView mIndexView, mRecyclerView;
    private IndexAdapter mIndexAdapter;
    private ResultAdapter mResultAdapter;
    private final boolean isMainPage;

    private View mIndexDivider;
    private View mMatrixLayout;
    private View mMatrixCorner;
    private SeekBar mMatrixHorizontalScrollbar;
    private RecyclerView mMatrixHeaderView, mMatrixBodyView;
    private MatrixTableView mMatrixTableView;
    private android.widget.LinearLayout characterChoices;
    private final java.util.Set<String> selectedCharacters=new java.util.LinkedHashSet<>();
    private Cursor mCursor;
    private static final String TABLE_MODE = "table_mode";
    private boolean tableMode = false;
    private boolean mergedComments;

    private static final int REQUEST_EXPORT_TSV = 1001;
    private String pendingExportTsv;

    public ResultFragment() {
        this(true);
    }

    public ResultFragment(boolean isMainPage) {
        super();
        this.isMainPage = isMainPage;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        // A hack to avoid nested fragments from being inflated twice
        // Reference: http://stackoverflow.com/a/14695397
        if (selfView != null) {
            ViewGroup parent = (ViewGroup) selfView.getParent();
            if (parent != null) parent.removeView(selfView);
            return selfView;
        }

        selfView = inflater.inflate(R.layout.search_result, container, false);

        // Original list view.
        mIndexView = selfView.findViewById(R.id.index_view);
        mIndexDivider = selfView.findViewById(R.id.index_divider);
        mIndexView.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        DividerItemDecoration dividerItemDecoration =
                new DividerItemDecoration(requireContext(), LinearLayoutManager.HORIZONTAL);
        mIndexView.addItemDecoration(dividerItemDecoration);

        mRecyclerView = selfView.findViewById(R.id.recycler_view);
        mRecyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        mRecyclerView.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull android.graphics.Rect outRect, @NonNull View view,
                                       @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                boolean firstMergedResult = mergedComments && parent.getChildAdapterPosition(view) == 0;
                int top = firstMergedResult
                        ? getResources().getDimensionPixelSize(R.dimen.result_list_top_spacing) : 0;
                outRect.set(0, top, 0, 0);
            }
        });
        mIndexAdapter = new IndexAdapter(mRecyclerView);
        mIndexView.setAdapter(mIndexAdapter);
        mResultAdapter = new ResultAdapter(isMainPage);
        mRecyclerView.setAdapter(mResultAdapter);
        new FastScrollerBuilder(mRecyclerView).build();

        android.widget.HorizontalScrollView choicesScroll=new android.widget.HorizontalScrollView(requireContext());
        characterChoices=new android.widget.LinearLayout(requireContext());
        choicesScroll.addView(characterChoices);
        ((android.widget.LinearLayout)selfView).addView(choicesScroll,0);
        // Matrix view: frozen top header + frozen left column.
        mMatrixLayout = selfView.findViewById(R.id.matrix_layout);
        mMatrixCorner = selfView.findViewById(R.id.matrix_corner);
        View matrixExport = selfView.findViewById(R.id.matrix_export);
        mMatrixHorizontalScrollbar = selfView.findViewById(R.id.matrix_horizontal_scrollbar);
        mMatrixHeaderView = selfView.findViewById(R.id.matrix_header_view);
        mMatrixBodyView = selfView.findViewById(R.id.matrix_body_view);

        mMatrixTableView = new MatrixTableView(
                requireContext(),
                mMatrixHeaderView,
                mMatrixBodyView,
                mMatrixHorizontalScrollbar,
                isMainPage);

// 左上角 📤
        matrixExport.setOnClickListener(v -> {
            if (mMatrixTableView == null) return;

            new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                    .setItems(
                            new String[]{
                                    "複製表格",
                                    "匯出 TSV"
                            },
                            (dialog, which) -> {

                                if (which == 0) {

                                    // 二级：复制时选择是否带注释
                                    new androidx.appcompat.app.AlertDialog.Builder(
                                            requireContext()
                                    )
                                            .setItems(
                                                    new String[]{
                                                            "不帶註釋",
                                                            "帶註釋"
                                                    },
                                                    (noteDialog, noteWhich) -> {

                                                        boolean includeNotes =
                                                                noteWhich == 1;

                                                        String tsv =
                                                                mMatrixTableView.buildTsv(
                                                                        includeNotes
                                                                );

                                                        copyMatrixTsv(tsv);
                                                    }
                                            )
                                            .show();

                                } else {

                                    // 二级：导出时选择是否带注释
                                    new androidx.appcompat.app.AlertDialog.Builder(
                                            requireContext()
                                    )
                                            .setItems(
                                                    new String[]{
                                                            "不帶註釋",
                                                            "帶註釋"
                                                    },
                                                    (noteDialog, noteWhich) -> {

                                                        boolean includeNotes =
                                                                noteWhich == 1;

                                                        String tsv =
                                                                mMatrixTableView.buildTsv(
                                                                        includeNotes
                                                                );

                                                        exportMatrixTsv(tsv);
                                                    }
                                            )
                                            .show();
                                }
                            }
                    )
                    .show();
        });

        boolean languageLeft = Pref.isTableLanguageLeft();

        mMatrixTableView.setOrientation(
                languageLeft
                        ? MatrixTableView.Orientation.LANGUAGES_AS_ROWS
                        : MatrixTableView.Orientation.CHARACTERS_AS_ROWS
        );

        // Vertical fast scroller: keep the library's normal auto-hide behavior.
        // Horizontal fast scrolling is handled by the custom bottom SeekBar,
        // because AndroidFastScroll is designed around vertical RecyclerView use.
        new FastScrollerBuilder(mMatrixBodyView).build();

        updateMatrixCornerWidth();

        Orthography.setToneStyle(Pref.getToneStyle(R.string.pref_key_tone_display));
        Orthography.setToneValueStyle(Pref.getToneStyle(R.string.pref_key_tone_value_display));
        setTableMode(isMainPage && Pref.get().getBoolean(TABLE_MODE, false));
        return selfView;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
    }

    private void updateMatrixCornerWidth() {
        if (mMatrixCorner == null || mMatrixTableView == null) return;

        int targetWidth = mMatrixTableView.getLabelWidth();

        ViewGroup.LayoutParams cornerParams = mMatrixCorner.getLayoutParams();
        if (cornerParams.width != targetWidth) {
            cornerParams.width = targetWidth;
            mMatrixCorner.setLayoutParams(cornerParams);
        }

        if (mMatrixHorizontalScrollbar != null) {
            ViewGroup.LayoutParams rawParams = mMatrixHorizontalScrollbar.getLayoutParams();
            if (rawParams instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams scrollbarParams =
                        (ViewGroup.MarginLayoutParams) rawParams;
                if (scrollbarParams.leftMargin != targetWidth) {
                    scrollbarParams.leftMargin = targetWidth;
                    mMatrixHorizontalScrollbar.setLayoutParams(scrollbarParams);
                }
            }
        }
    }

    // 在这里加入
    private void copyMatrixTsv(String tsv) {
        if (tsv == null || tsv.isEmpty()) return;

        ClipboardManager clipboard =
                (ClipboardManager) requireContext()
                        .getSystemService(android.content.Context.CLIPBOARD_SERVICE);

        if (clipboard == null) return;

        clipboard.setPrimaryClip(
                ClipData.newPlainText("MCPDict 表格", tsv)
        );

        Toast.makeText(
                requireContext(),
                "已複製表格",
                Toast.LENGTH_SHORT
        ).show();
    }


    private void exportMatrixTsv(String tsv) {
        if (tsv == null || tsv.isEmpty()) return;

        pendingExportTsv = tsv;

        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/tab-separated-values");
        intent.putExtra(
                Intent.EXTRA_TITLE,
                "MCPDict_table.tsv"
        );

        startActivityForResult(intent, REQUEST_EXPORT_TSV);
    }


    @Override
    public void onActivityResult(
            int requestCode,
            int resultCode,
            @Nullable Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_EXPORT_TSV
                || resultCode != Activity.RESULT_OK
                || data == null
                || data.getData() == null
                || pendingExportTsv == null) {
            return;
        }

        Uri uri = data.getData();

        try (OutputStream outputStream =
                     requireContext()
                             .getContentResolver()
                             .openOutputStream(uri)) {

            if (outputStream == null) {
                Toast.makeText(
                        requireContext(),
                        "匯出失敗",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            // UTF-8 BOM，方便 Excel 正確識別中文和 IPA
            outputStream.write(new byte[]{
                    (byte) 0xEF,
                    (byte) 0xBB,
                    (byte) 0xBF
            });

            outputStream.write(
                    pendingExportTsv.getBytes(StandardCharsets.UTF_8)
            );

            outputStream.flush();

            Toast.makeText(
                    requireContext(),
                    "已匯出 TSV",
                    Toast.LENGTH_SHORT
            ).show();

        } catch (Exception e) {
            Toast.makeText(
                    requireContext(),
                    "匯出失敗",
                    Toast.LENGTH_SHORT
            ).show();
        }

        pendingExportTsv = null;
    }
    private void setTableMode(boolean enabled) {
        tableMode = enabled;
        if (mRecyclerView == null) return;

        mRecyclerView.setVisibility(enabled ? View.GONE : View.VISIBLE);
        mMatrixLayout.setVisibility(enabled ? View.VISIBLE : View.GONE);

        characterChoices.setVisibility(enabled?View.VISIBLE:View.GONE);
        updateIndexVisibility();

        if (enabled) {
            updateMatrixCornerWidth();
            mMatrixTableView.setSelectedCharacters(new java.util.LinkedHashSet<>(selectedCharacters),mCursor);
        }
    }

    private void updateIndexVisibility() {
        boolean showIndex = isMainPage && !tableMode && !mergedComments;
        mIndexView.setVisibility(showIndex ? View.VISIBLE : View.GONE);
        mIndexDivider.setVisibility(showIndex ? View.VISIBLE : View.GONE);
    }

    public boolean isTableMode() {
        return tableMode;
    }

    public MatrixTableView.Orientation getTableOrientation() {
        if (mMatrixTableView != null) {
            return mMatrixTableView.getOrientation();
        }
        return Pref.isTableLanguageLeft()
                ? MatrixTableView.Orientation.LANGUAGES_AS_ROWS
                : MatrixTableView.Orientation.CHARACTERS_AS_ROWS;
    }

    public void showListMode() {
        if (isMainPage) Pref.get().edit().putBoolean(TABLE_MODE, false).apply();
        setTableMode(false);
    }

    public void showTableMode(MatrixTableView.Orientation orientation) {
        // Persist the exact orientation that is actually being displayed.
        // This keeps the menu dot, the current table and the next app/session
        // all on the same source of truth.
        Pref.setTableLanguageLeft(
                orientation == MatrixTableView.Orientation.LANGUAGES_AS_ROWS
        );

        if (mMatrixTableView != null) {
            mMatrixTableView.setOrientation(orientation);
            updateMatrixCornerWidth();
        }
        if (isMainPage) Pref.get().edit().putBoolean(TABLE_MODE, true).apply();
        setTableMode(true);
    }

    public void setData(Cursor cursor) {
        selectedCharacters.clear();
        characterChoices.removeAllViews();
        if(cursor!=null) {
            int previous=cursor.getPosition();
            java.util.Set<String> characters=new java.util.LinkedHashSet<>();
            for(cursor.moveToFirst();!cursor.isAfterLast();cursor.moveToNext()) characters.add(cursor.getString(com.osfans.mcpdict.DB.COL_HZ));
            cursor.moveToPosition(previous);
            selectedCharacters.addAll(characters);
            for(String hz:characters) {
                android.widget.CheckBox box=new android.widget.CheckBox(requireContext());box.setText(hz);box.setChecked(true);com.osfans.mcpdict.Util.FontUtil.setTypeface(box);
                box.setOnCheckedChangeListener((v,on)->{if(on)selectedCharacters.add(hz);else selectedCharacters.remove(hz);mMatrixTableView.setSelectedCharacters(new java.util.LinkedHashSet<>(selectedCharacters),mCursor);});characterChoices.addView(box);
            }
        }
        boolean mergeComments=isMainPage && Pref.getInt(R.string.pref_key_type)==com.osfans.mcpdict.DB.SEARCH.COMMENT.ordinal()
                && Pref.getFilter()!=com.osfans.mcpdict.DB.FILTER.HZ
                && Pref.getBool(R.string.pref_key_merge_comment_results,false);
        mergedComments = mergeComments;
        updateIndexVisibility();
        java.util.List<String> languageOrder=new java.util.ArrayList<>();
        if(mergeComments) {
            if(Pref.getFilter()==com.osfans.mcpdict.DB.FILTER.CUSTOM) {
                for(var entry:com.osfans.mcpdict.custom.CustomSchemes.visibleEntries())languageOrder.add(entry.key());
            } else {
                String[] labels=com.osfans.mcpdict.DB.getLanguageDisplayOrder();
                if(labels!=null)languageOrder.addAll(java.util.Arrays.asList(labels));
            }
        }
        Cursor listCursor=ListReadings.copy(cursor,mergeComments,languageOrder);
        Cursor previous=mCursor;
        mCursor = cursor;
        mIndexAdapter.changeCursor(listCursor, mRecyclerView);
        mResultAdapter.changeCursor(listCursor);
        if (tableMode) mMatrixTableView.setSelectedCharacters(new java.util.LinkedHashSet<>(selectedCharacters),cursor);
        if(previous!=null&&previous!=cursor&&!previous.isClosed())previous.close();
    }
    @Override public void onDestroy() {
        if(mCursor!=null&&!mCursor.isClosed())mCursor.close();
        if(mResultAdapter!=null&&mResultAdapter.getCursor()!=null&&!mResultAdapter.getCursor().isClosed())mResultAdapter.getCursor().close();
        super.onDestroy();
    }

}
