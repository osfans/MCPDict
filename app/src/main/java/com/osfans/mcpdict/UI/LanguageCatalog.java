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
import android.widget.Filter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SearchView;
import androidx.core.widget.TextViewCompat;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.DB.CatalogEntry;
import com.osfans.mcpdict.wordlist.WordDB;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.OpenCC;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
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
    private final SearchView search;
    private CatalogFilter filter;
    private List<CatalogEntry> entries;
    private int[] headings;
    private TextView[] columns;
    private int sortColumn;
    private boolean descending;

    public LanguageCatalog(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setFocusableInTouchMode(true);
        // Keep the editable header out of the recycled rows so filtering cannot scroll it away.
        header = LayoutInflater.from(context).inflate(R.layout.catalog_header, this, false);
        addView(header);
        list = new ListView(context);
        list.setDividerHeight(Math.max(1, Math.round(getResources().getDisplayMetrics().density * .5f)));
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        search = header.findViewById(R.id.catalog_search);
        // In the horizontal search frame, the last child sits after the text and clear button.
        View magnifier = search.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (magnifier != null) magnifier.bringToFront();
        TextView input = search.findViewById(androidx.appcompat.R.id.search_src_text);
        input.setTextSize(14);
        input.setContentDescription(context.getString(R.string.catalog_search_hint));
        search.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override public boolean onQueryTextChange(String value) {
                if (filter != null) filter.filter(value);
                return true;
            }

            @Override public boolean onQueryTextSubmit(String value) {
                search.clearFocus();
                return true;
            }
        });
    }

    public void bind(boolean words, String version, List<CatalogEntry> rows, Consumer<CatalogEntry> open) {
        filter = new CatalogFilter(rows);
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
        if (search.getQuery().length() > 0) filter.filter(search.getQuery());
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
        return getVisibility() == VISIBLE && search.getQuery().length() == 0
                && sortColumn == 1 && descending && !list.canScrollVertically(-1);
    }

    public void resetSearch() {
        search.clearFocus();
        if (isBound() && (sortColumn != 1 || !descending)) {
            sortColumn = 1;
            descending = true;
            updateHeadings();
            // Rebuild from source to restore the original order for rows with equal dates.
            if (search.getQuery().length() == 0) filter.filter("");
        }
        search.setQuery("", false);
        list.setSelection(0);
    }

    // Convert the query once off the UI thread. Sorting never mutates this source list.
    private final class CatalogFilter extends Filter {
        private final List<CatalogEntry> source;

        CatalogFilter(List<CatalogEntry> rows) {
            source = rows;
        }

        @Override protected FilterResults performFiltering(CharSequence constraint) {
            String query = constraint.toString().trim().toLowerCase(Locale.ROOT);
            List<CatalogEntry> matches = new ArrayList<>();
            if (query.isEmpty()) {
                matches.addAll(source);
            } else {
                String[] variants;
                if (query.codePoints().anyMatch(Character::isIdeographic)) {
                    OpenCC.initOpenCC();
                    variants = new String[]{query, OpenCC.convert(query, "s2t"), OpenCC.convert(query, "t2s")};
                } else {
                    variants = new String[]{query};
                }
                for (CatalogEntry row : source) {
                    String name = row.name() == null ? "" : row.name().toLowerCase(Locale.ROOT);
                    String label = row.label() == null ? "" : row.label().toLowerCase(Locale.ROOT);
                    for (String variant : variants) {
                        if (!variant.isEmpty() && (name.contains(variant) || label.contains(variant))) {
                            matches.add(row);
                            break;
                        }
                    }
                }
            }
            FilterResults result = new FilterResults();
            result.values = matches;
            result.count = matches.size();
            return result;
        }

        @Override @SuppressWarnings("unchecked")
        protected void publishResults(CharSequence constraint, FilterResults result) {
            if (this != filter || !TextUtils.equals(search.getQuery(), constraint) || result.values == null) return;
            entries = (List<CatalogEntry>) result.values;
            header.findViewById(R.id.catalog_empty).setVisibility(entries.isEmpty() ? VISIBLE : GONE);
            applyOrder();
        }
    }

    private TextView[] prepareCells(View row, boolean isHeader) {
        TextView[] cells = new TextView[headings.length];
        boolean words = headings == WORD_HEADERS;
        for (int i = 0; i < CELLS.length; i++) {
            TextView cell = row.findViewById(CELLS[i]);
            cell.setVisibility(i < cells.length ? VISIBLE : GONE);
            if (i >= cells.length) continue;
            cells[i] = cell;
            if (isHeader) {
                int column = i;
                cell.setTypeface(cell.getTypeface(), Typeface.BOLD);
                cell.setOnClickListener(v -> sort(column));
                cell.setMinHeight(Math.round(34 * getResources().getDisplayMetrics().density));
                cell.setMaxLines(i == 5 ? 2 : 1);
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        cell, 10, words ? 14 : 12, 1, TypedValue.COMPLEX_UNIT_SP);
            } else if (i == 0) {
                FontUtil.setTypeface(cell);
                cell.setTextColor(getContext().getColor(R.color.accent));
                cell.setTextSize(words ? 16 : 14);
            } else {
                if (i == 1) cell.setAlpha(.78f);
                cell.setMaxLines(2);
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        cell, 11, words ? 14 : (i == 1 ? 12 : 13), 1, TypedValue.COMPLEX_UNIT_SP);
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
        applyOrder();
    }

    private void applyOrder() {
        int column = sortColumn;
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
