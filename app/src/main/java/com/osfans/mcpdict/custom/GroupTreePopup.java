package com.osfans.mcpdict.custom;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckedTextView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.Spinner;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;
import java.util.*;
import java.util.function.Consumer;

/** A disclosure button navigates the tree. Only tapping a name commits a selection. */
public final class GroupTreePopup {
    private GroupTreePopup() {}

    static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    public static void show(View anchor, List<String> paths, String selected, char separator,
                            String rootLabel, Consumer<String> chosen) {
        Context context = anchor.getContext();
        ListView list = new ListView(context);
        TypedValue background = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.colorBackground, background, true);
        int maxWidth = Math.max(anchor.getWidth(), anchor.getRootView().getWidth() - dp(context, 24));
        // Align the division menu with the text area, leaving the spinner arrow uncovered.
        int endInset = anchor instanceof Spinner ? Math.max(anchor.getPaddingEnd(), dp(context, 48)) : 0;
        int width = Math.min(maxWidth, Math.max(anchor.getWidth() - endInset, dp(context, 268)));
        PopupWindow popup = new PopupWindow(list, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(background.data));
        popup.setElevation(dp(context, 8));
        popup.setOutsideTouchable(true);
        Set<String> checked = Collections.singleton(selected);
        Rows rows = new Rows(list, new PathTree(separator, paths, checked), rootLabel, checked, false, path -> {
            popup.dismiss();
            chosen.accept(path);
        });
        int limit = popup.getMaxAvailableHeight(anchor);
        popup.setHeight(Math.min(limit, rows.contentHeight()));
        rows.resized = () -> popup.update(anchor, width, Math.min(limit, rows.contentHeight()));
        View.OnAttachStateChangeListener cleanup = new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) { popup.dismiss(); }
        };
        anchor.addOnAttachStateChangeListener(cleanup);
        popup.setOnDismissListener(() -> anchor.removeOnAttachStateChangeListener(cleanup));
        popup.showAsDropDown(anchor);
        rows.scrollTo(selected);
    }

    static final class Rows extends BaseAdapter {
        private final ListView list;
        private final PathTree tree;
        private final Set<String> checked;
        private final boolean multiple;
        private final String rootLabel;
        private final int height;
        private Runnable resized = () -> {};

        Rows(ListView list, PathTree tree, String rootLabel, Set<String> checked,
             boolean multiple, Consumer<String> chosen) {
            this.list = list;
            this.tree = tree;
            this.checked = checked;
            this.multiple = multiple;
            this.rootLabel = rootLabel;
            Context context = list.getContext();
            int textSize = context.getResources().getDimensionPixelSize(R.dimen.text_size);
            height = Math.max(dp(context, multiple ? 44 : 34), textSize * 2);
            list.setDivider(null);
            list.setPadding(0, 0, 0, 0);
            list.setAdapter(this);
            list.setOnItemClickListener((parent, view, index, id) -> chosen.accept(getItem(index)));
        }

        int contentHeight() { return height * getCount(); }
        void scrollTo(String path) {
            int position = tree.rows().indexOf(path);
            if (position < 0) return;
            // Leave the expanded ancestors in view when the selected row fits below them.
            list.post(() -> {
                int preceding = Math.min(tree.depth(path) + 1, Math.max(0, list.getHeight() / height - 1));
                list.setSelection(Math.max(0, position - preceding));
            });
        }

        private void toggle(String path, View row) {
            int top = row.getTop();
            tree.toggle(path);
            notifyDataSetChanged();
            resized.run();
            // Keep the branch in place but make room for a child at the bottom edge.
            if (tree.isExpanded(path)) top = Math.min(top, Math.max(0, list.getHeight() - 2 * height));
            list.setSelectionFromTop(tree.rows().indexOf(path), top);
        }

        @Override public int getCount() { return tree.rows().size(); }
        @Override public String getItem(int position) { return tree.rows().get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View reuse, ViewGroup parent) {
            Context context = parent.getContext();
            LinearLayout row = reuse == null ? makeRow(context) : (LinearLayout) reuse;
            ImageButton arrow = (ImageButton) row.getChildAt(0);
            CheckedTextView name = (CheckedTextView) row.getChildAt(1);
            String path = getItem(position);
            int depth = tree.depth(path);
            boolean branch = tree.hasChildren(path);
            boolean expanded = tree.isExpanded(path);
            row.setPadding(dp(context, Math.min(6, depth) * 14), 0, dp(context, 10), 0);
            arrow.setVisibility(branch ? View.VISIBLE : View.INVISIBLE);
            arrow.setRotation(expanded ? 0 : -90);
            arrow.setContentDescription((expanded ? "收起 " : "展開 ") + tree.label(path));
            arrow.setOnClickListener(v -> toggle(path, row));
            boolean allSchemes = CustomSchemes.ALL_SCOPE.equals(path);
            name.setText(allSchemes ? "全部方案" : path.isEmpty() ? rootLabel : tree.label(path));
            name.setContentDescription(allSchemes ? "全部方案" : path.isEmpty() ? rootLabel : path);
            name.setTextSize(Math.max(14, 16 - depth));
            name.setChecked(checked.contains(path));
            row.setBackgroundColor(!multiple && name.isChecked()
                    ? context.getColor(R.color.selected) : Color.TRANSPARENT);
            return row;
        }

        private LinearLayout makeRow(Context context) {
            LinearLayout row = new LinearLayout(context);
            row.setLayoutParams(new ListView.LayoutParams(-1, height));
            row.setGravity(Gravity.CENTER_VERTICAL);
            ImageButton arrow = new ImageButton(context);
            arrow.setImageResource(R.drawable.ic_spinner_caret);
            arrow.setFocusable(false);
            arrow.setPadding(0, 0, 0, 0);
            TypedValue ripple = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            arrow.setBackgroundResource(ripple.resourceId);
            row.addView(arrow, new LinearLayout.LayoutParams(dp(context, 44), -1));
            CheckedTextView name = new CheckedTextView(context);
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            FontUtil.setTypeface(name);
            if (multiple) {
                TypedValue check = new TypedValue();
                context.getTheme().resolveAttribute(android.R.attr.listChoiceIndicatorMultiple, check, true);
                name.setCheckMarkDrawable(check.resourceId);
            }
            row.addView(name, new LinearLayout.LayoutParams(0, -1, 1));
            return row;
        }
    }
}
