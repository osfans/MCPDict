package com.osfans.mcpdict.custom;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.DictFragment;
import com.osfans.mcpdict.MainActivity;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.FontUtil;
import java.util.*;

import static com.osfans.mcpdict.custom.GroupTreePopup.dp;

/** A draft lives only as long as the dialog. Cancelling also discards any new groups. */
public final class LanguageGroupsDialog {
    private final CustomSchemes.Store store;
    private final Context context;
    private final String language;
    private final String scheme;
    private final Set<String> original;
    private final Set<String> checked;
    private final List<String> paths;
    private final PathTree tree;
    private final AlertDialog dialog;
    private final GroupTreePopup.Rows rows;
    private final TextView summary;
    private final Runnable changed;

    public static void showMenu(View anchor, String label) {
        Context context = anchor.getContext();
        String language = DB.getLanguageByLabel(label);
        PopupMenu popup = new PopupMenu(context, anchor);
        popup.getMenu().add(context.getString(R.string.goto_info, language)).setOnMenuItemClickListener(item -> {
            App.info(context, label);
            return true;
        });
        bind(popup.getMenu().add(R.string.add_to_custom_language), context, language);
        popup.show();
    }

    public static void bind(android.view.MenuItem item, Context context, String language) {
        bind(item, context, CustomSchemes.CHARACTERS, language);
    }

    public static void bind(android.view.MenuItem item, Context context, CustomSchemes.Store store, String language) {
        if (TextUtils.isEmpty(language)) {
            item.setVisible(false);
            return;
        }
        if (!CustomSchemes.languageGroups(store.current(), language).isEmpty())
            item.setTitle("調整自選分區（加入／移出）");
        item.setOnMenuItemClickListener(action -> {
            show(context, store, language, () -> {
                if (context instanceof MainActivity activity) {
                    if (store.words) { activity.refresh(); return; }
                    DictFragment fragment = activity.getDictionaryFragment();
                    if (fragment != null && fragment.isAdded()) fragment.customChanged();
                }
            });
            return true;
        });
    }

    static void show(Context context, CustomSchemes.Store store, String language, Runnable changed) {
        new LanguageGroupsDialog(context, store, language, changed);
    }

    private LanguageGroupsDialog(Context context, CustomSchemes.Store store, String language, Runnable changed) {
        this.store = store;
        this.context = context;
        this.language = language;
        this.changed = changed;
        CustomSchemes.Scheme current = store.current();
        scheme = current.name;
        original = CustomSchemes.languageGroups(current, language);
        checked = new LinkedHashSet<>(original);
        paths = new ArrayList<>(store.groups());
        for (String path : original) if (!paths.contains(path)) paths.add(path);
        // The old fallback remains an explicit option. Opening the dialog never creates it.
        if (!paths.contains("未分區")) paths.add("未分區");
        String scope = store.scope();
        Set<String> reveal = new LinkedHashSet<>(checked);
        if (paths.contains(scope)) reveal.add(scope);
        tree = new PathTree('／', paths, reveal);

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        summary = new TextView(context);
        summary.setPadding(dp(context, 22), dp(context, 6), dp(context, 16), dp(context, 8));
        summary.setTextSize(14);
        FontUtil.setTypeface(summary);
        body.addView(summary);
        ListView list = new ListView(context);
        body.addView(list, new LinearLayout.LayoutParams(-1, -2));
        rows = new GroupTreePopup.Rows(list, tree, "", checked, true, this::toggle);
        dialog = new AlertDialog.Builder(context)
                .setTitle(language + " · 自選分區")
                .setView(body)
                .setNeutralButton("＋ 新建分區", null)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(original.isEmpty() ? "加入" : "儲存", null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> promptGroup());
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save());
            update();
            rows.scrollTo(checked.isEmpty() ? scope : checked.iterator().next());
        });
        dialog.show();
    }

    private void toggle(String path) {
        if (!checked.add(path)) checked.remove(path);
        update();
    }

    private void update() {
        rows.notifyDataSetChanged();
        summary.setText(store.title() + " · " + scheme + " · 已選 " + checked.size() + " 個分區（可多選）");
        Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setEnabled(!checked.equals(original));
        if (!original.isEmpty()) save.setText(checked.isEmpty() ? "移出自選" : "儲存");
    }

    private void promptGroup() {
        LinearLayout fields = new LinearLayout(context);
        fields.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 20);
        fields.setPadding(pad, dp(context, 6), pad, 0);
        Button parent = new Button(context);
        parent.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        parent.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_spinner_caret, 0);
        parent.setText("上層分區 · 頂層");
        parent.setTag("");
        fields.addView(parent, new LinearLayout.LayoutParams(-1, -2));
        EditText name = new EditText(context);
        name.setHint("分區名稱，可用 - 分級");
        name.setSingleLine();
        FontUtil.setTypeface(name);
        fields.addView(name);
        List<String> parents = new ArrayList<>();
        parents.add("");
        parents.addAll(paths);
        parent.setOnClickListener(v -> GroupTreePopup.show(parent, parents, (String) parent.getTag(),
                '／', "頂層", choice -> {
                    parent.setTag(choice);
                    parent.setText("上層分區 · " + (choice.isEmpty() ? "頂層" : CustomSchemes.displayGroup(choice)));
                }));
        AlertDialog create = new AlertDialog.Builder(context).setTitle("新建分區")
                .setView(fields).setNegativeButton(R.string.cancel, null).setPositiveButton("建立並勾選", null).create();
        create.setOnShowListener(d -> create.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String group = CustomSchemes.normalizeGroup(name.getText().toString());
            String prefix = (String) parent.getTag();
            String path = prefix.isEmpty() ? group : prefix + "／" + group;
            if (group.isEmpty() || tree.contains(path)) {
                name.setError(group.isEmpty() ? "請輸入分區名稱" : "此分區已存在");
                return;
            }
            paths.add(path);
            checked.add(path);
            tree.addAndReveal(path);
            create.dismiss();
            update();
            rows.scrollTo(path);
        }));
        create.show();
    }

    private void save() {
        if (!store.setLanguageGroups(scheme, language, checked)) {
            Toast.makeText(context, "方案已變更，請重新選擇", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            return;
        }
        dialog.dismiss();
        changed.run();
        String message = checked.isEmpty() ? context.getString(R.string.rm_from_custom_language_done, language)
                : checked.size() == 1 ? language + " 已加入「" + CustomSchemes.displayGroup(checked.iterator().next()) + "」"
                : language + " 已選 " + checked.size() + " 個分區";
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }
}
