package com.osfans.mcpdict.Favorite;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import com.osfans.mcpdict.Util.FontUtil;
import java.util.ArrayList;
import java.util.List;

/** Shared by the notebook and the destination picker. */
final class FavoriteAdapter extends BaseAdapter {
    private final boolean choosing;
    private List<UserDB.Memo> notes = new ArrayList<>();
    String selected;
    private final java.util.Map<String,Integer> updates = new java.util.HashMap<>();
    private final java.util.Set<String> unresolved = new java.util.HashSet<>();

    void setChanges(java.util.Map<Long,MemoUpdates.Change> changes) {
        updates.clear();
        unresolved.clear();
        for (MemoUpdates.Change change : changes.values()) {
            if (change.available()) updates.merge(change.memo(),1,Integer::sum);
            else unresolved.add(change.memo());
        }
        notifyDataSetChanged();
    }

    FavoriteAdapter(boolean choosing) { this.choosing = choosing; }

    void setNotes(List<UserDB.Memo> rows) {
        notes = rows;
        notifyDataSetChanged();
    }

    @Override public int getCount() { return notes.size(); }
    @Override public UserDB.Memo getItem(int position) { return notes.get(position); }
    @Override public long getItemId(int position) { return position; }

    static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    static TextView text(Context context, int size) {
        TextView view = new TextView(context);
        view.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
        FontUtil.setTypeface(view);
        view.setTextSize(size);
        return view;
    }

    private static final class Row extends LinearLayout {
        final TextView title, detail, total;
        final RadioButton radio;
        final View stripe;

        Row(Context context, boolean choosing) {
            super(context);
            int gap = dp(context, 8);
            setPadding(choosing ? 0 : gap,gap,gap,gap);
            setGravity(Gravity.CENTER_VERTICAL);
            stripe = new View(context);
            addView(stripe, dp(context, 4), -1);
            radio = new RadioButton(context);
            radio.setFocusable(false);
            radio.setClickable(false);
            if (choosing) addView(radio);
            LinearLayout labels = new LinearLayout(context);
            labels.setPadding(gap,0,gap,0);
            labels.setOrientation(VERTICAL);
            title = text(context, 16);
            title.setTypeface(title.getTypeface(), Typeface.BOLD);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title);
            detail = text(context, 13);
            detail.setAlpha(.74f);
            detail.setMaxLines(choosing ? 1 : 2);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(detail);
            addView(labels, new LayoutParams(0,-2,1));
            total = text(context, 13);
            total.setAlpha(.8f);
            total.setGravity(Gravity.END);
            addView(total);
            setMinimumHeight(dp(context, choosing ? 48 : 60));
        }
    }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
        Row row = recycled instanceof Row existing ? existing : new Row(parent.getContext(),choosing);
        UserDB.Memo note = getItem(position);
        row.stripe.setBackgroundColor(note.color());
        row.radio.setChecked(note.id().equals(selected));
        int count = updates.getOrDefault(note.id(),0);
        String status = count > 0 ? "〔" + count + " 條可更新〕" : unresolved.contains(note.id()) ? "〔待核對〕" : "";
        row.title.setText(status + (note.pinned() ? "↑ " : "") + note.title());
        String preview = note.body().trim().isEmpty() ? note.sample() : note.body().replace('\n',' ');
        if (note.body().isEmpty() && note.title().equals(preview)) preview = "";
        if (note.inbox() && note.count() == 0) preview = "先收錄字音或詞條，稍後再整理";
        if (!note.tags().isEmpty()) preview = note.tags() + "  " + preview;
        row.detail.setText(preview);
        row.detail.setVisibility(preview.trim().isEmpty() ? View.GONE : View.VISIBLE);
        row.total.setText(note.count() + " 條" + (choosing || note.inbox() ? "" : "\n" + note.date()));
        return row;
    }
}
