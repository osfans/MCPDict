package com.osfans.mcpdict.UI;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.TextViewCompat;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.DB.CatalogEntry;
import com.osfans.mcpdict.wordlist.WordDB;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Shared native table for both catalogs and their information dialogs. */
public class LanguageCatalog extends LinearLayout {
    private static final int[] CELLS = {R.id.catalog_name, R.id.catalog_date, R.id.catalog_count,
            R.id.catalog_boxes, R.id.catalog_syllables, R.id.catalog_toneless};
    private static final int[] CHAR_HEADERS = {R.string.catalog_language, R.string.catalog_version,
            R.string.catalog_characters, R.string.catalog_boxes, R.string.catalog_syllables, R.string.catalog_toneless};
    private static final int[] WORD_HEADERS = {R.string.catalog_language, R.string.catalog_version, R.string.catalog_words};
    private final View header;
    private final ListView list;
    private final Rows adapter = new Rows();
    private List<CatalogEntry> originalOrder;
    private List<CatalogEntry> entries;
    private int[] headings;
    private TextView[] columns;
    private int sortColumn;
    private boolean descending;

    public LanguageCatalog(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setFocusableInTouchMode(true);
        header = LayoutInflater.from(context).inflate(R.layout.catalog_header, this, false);
        addView(header);
        list = new ListView(context);
        list.setDividerHeight(Math.max(1, Math.round(getResources().getDisplayMetrics().density * .5f)));
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
    }

    public void bind(boolean words, String version, List<CatalogEntry> rows, Consumer<CatalogEntry> open) {
        originalOrder = rows;
        entries = new ArrayList<>(rows);
        headings = words ? WORD_HEADERS : CHAR_HEADERS;
        TextView stats = header.findViewById(R.id.catalog_stats);
        int count = words ? R.string.word_home_count : R.string.home_character_count;
        int total = words ? WordDB.tableCount() : DB.getLabels().length;
        stats.setText(getContext().getString(R.string.version) + version + "\n"
                + getContext().getString(count, total)
                + (rows.size() == total ? "" : getContext().getString(R.string.catalog_visible_count, rows.size())));
        columns = prepareCells(header, true);
        sortColumn = 1;
        descending = true;
        updateHeadings();
        list.setAdapter(adapter);
        header.findViewById(R.id.catalog_empty).setVisibility(entries.isEmpty() ? VISIBLE : GONE);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (parent.getItemAtPosition(position) instanceof CatalogEntry entry) open.accept(entry);
        });
    }

    public boolean isBound() {
        return entries != null;
    }

    public void showDialog() {
        new AlertDialog.Builder(getContext()).setView(this).setPositiveButton(R.string.ok, null).show();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // Leave room for results when the keyboard or landscape limits the table height.
        boolean compact = MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED
                && MeasureSpec.getSize(heightSpec) < 220 * getResources().getDisplayMetrics().density;
        header.findViewById(R.id.catalog_stats).setVisibility(compact ? GONE : VISIBLE);
        super.onMeasure(widthSpec, heightSpec);
    }

    public boolean isAtStart() {
        return getVisibility() == VISIBLE && sortColumn == 1 && descending && !list.canScrollVertically(-1);
    }

    public void resetOrderAndScroll() {
        if (isBound() && (sortColumn != 1 || !descending)) {
            sortColumn = 1;
            descending = true;
            // Preserve the database order for entries sharing the same date.
            entries = new ArrayList<>(originalOrder);
            updateHeadings();
            adapter.notifyDataSetChanged();
        }
        list.setSelection(0);
    }

    private TextView[] prepareCells(View row, boolean isHeader) {
        TextView[] cells = new TextView[headings.length];
        boolean words = headings == WORD_HEADERS;
        for (int i = 0; i < CELLS.length; i++) {
            TextView cell = row.findViewById(CELLS[i]);
            cell.setVisibility(i < cells.length ? VISIBLE : GONE);
            if (i >= cells.length) continue;
            cells[i] = cell;
            if (words) ((LinearLayout.LayoutParams) cell.getLayoutParams()).weight = 1f;
            if (isHeader) {
                int column = i;
                cell.setTypeface(cell.getTypeface(), Typeface.BOLD);
                cell.setOnClickListener(v -> sort(column));
                cell.setMinHeight(Math.round(34 * getResources().getDisplayMetrics().density));
                cell.setMaxLines(i == 5 ? 2 : 1);
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        cell, 10, 12, 1, TypedValue.COMPLEX_UNIT_SP);
            } else if (i == 0) {
                FontUtil.setTypeface(cell);
                cell.setTextColor(getContext().getColor(R.color.accent));
                cell.setTextSize(14);
            } else {
                if (i == 1) cell.setAlpha(.78f);
                cell.setMaxLines(2);
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        cell, 11, i == 1 ? 12 : 13, 1, TypedValue.COMPLEX_UNIT_SP);
            }
        }
        return cells;
    }

    private void updateHeadings() {
        for (int i = 0; i < columns.length; i++) {
            String arrow = i == sortColumn ? (descending ? "↓" : "↑") : "";
            columns[i].setText(getContext().getString(headings[i]) + arrow);
        }
    }

    private static String value(CatalogEntry row, int column) {
        return switch (column) {
            case 0 -> row.name();
            case 1 -> row.version();
            case 2 -> row.count();
            case 3 -> row.boxes();
            case 4 -> row.syllables();
            case 5 -> row.toneless();
            default -> throw new IllegalArgumentException("Unknown catalog column");
        };
    }

    private void sort(int column) {
        descending = column != sortColumn || !descending;
        sortColumn = column;
        updateHeadings();
        Comparator<CatalogEntry> order = column < 2
                ? Comparator.comparing(e -> value(e, column), Comparator.nullsFirst(Comparator.naturalOrder()))
                : Comparator.comparingInt(e -> {
                    String number = value(e, column);
                    if (TextUtils.isEmpty(number)) return 0;
                    try { return Integer.parseInt(number); }
                    catch (NumberFormatException ignored) { return 0; }
                });
        entries.sort(descending ? order.reversed() : order);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
    }

    private class Rows extends BaseAdapter {
        @Override public int getCount() { return entries.size(); }
        @Override public CatalogEntry getItem(int position) { return entries.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View row, ViewGroup parent) {
            if (row == null) {
                row = LayoutInflater.from(getContext()).inflate(R.layout.catalog_row, parent, false);
                row.setTag(prepareCells(row, false));
            }
            TextView[] cells = (TextView[]) row.getTag();
            CatalogEntry item = getItem(position);
            for (int i = 0; i < cells.length; i++) {
                String text = value(item, i);
                cells[i].setText(TextUtils.isEmpty(text) ? "—" : text);
            }
            return row;
        }
    }
}
