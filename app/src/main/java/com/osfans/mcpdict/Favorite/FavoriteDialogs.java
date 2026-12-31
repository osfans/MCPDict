package com.osfans.mcpdict.Favorite;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Orth.DisplayHelper;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Favorite.UserDB.Batch;
import com.osfans.mcpdict.Favorite.UserDB.Item;
import com.osfans.mcpdict.Favorite.UserDB.Memo;
import com.osfans.mcpdict.Favorite.UserDB.Reading;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import static com.osfans.mcpdict.Favorite.FavoriteAdapter.dp;
import static com.osfans.mcpdict.Favorite.FavoriteAdapter.text;

public final class FavoriteDialogs {
    private FavoriteDialogs() {}

    private static String clean(String value) { return value == null ? "" : value; }

    public static void addReading(Context context, String hz, String label, String raw, String note) {
        Reading source = new Reading("reading",hz,clean(label),clean(DB.getLanguageByLabel(label)),clean(raw),
                raw == null ? "" : DisplayHelper.getIPA(label,raw).toString(),"",DisplayHelper.formatJS(hz,note));
        choose(context,new Item(0,source,""),null,() -> {});
    }

    public static void addWord(Context context, String word, String label, String language, String raw,
                               String shown, String definition, String note) {
        Reading source = new Reading("word",clean(word),clean(label),clean(language),clean(raw),
                clean(shown),clean(definition),clean(note));
        choose(context,new Item(0,source,""),null,() -> {});
    }

    static void onChange(EditText input, Runnable change) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {}
            @Override public void afterTextChanged(Editable value) { change.run(); }
        });
    }

    static LinearLayout box(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c,18),dp(c,6),dp(c,18),dp(c,6));
        return box;
    }

    static TextView line(LinearLayout box, String value, int size) {
        TextView label = text(box.getContext(),size);
        label.setText(value);
        label.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
        label.setPadding(0,dp(box.getContext(),3),0,dp(box.getContext(),3));
        box.addView(label,-1,-2);
        return label;
    }

    static EditText field(LinearLayout box, String hint, String value, int lines) {
        EditText view = new EditText(box.getContext());
        FontUtil.setTypeface(view);
        view.setTextSize(16);
        view.setHint(hint);
        if (lines == 1) view.setSingleLine();
        else {
            view.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            view.setMaxLines(lines);
            view.setGravity(Gravity.TOP|Gravity.START);
        }
        view.setText(value);
        box.addView(view,-1,-2);
        return view;
    }

    private static Button button(LinearLayout box, String label) {
        Button button = new Button(box.getContext());
        FontUtil.setTypeface(button);
        button.setText(label);
        button.setMinWidth(0);
        box.addView(button);
        return button;
    }

    private static ScrollView scrolling(LinearLayout body) {
        ScrollView scroll = new ScrollView(body.getContext());
        scroll.addView(body);
        return scroll;
    }

    static void confirm(Context context, String message, Runnable action) {
        new AlertDialog.Builder(context).setMessage(message).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.ok,(d,w) -> action.run()).show();
    }

    private static void toast(Context c, String text) {
        Toast.makeText(c,text,Toast.LENGTH_SHORT).show();
    }

    static void moveBatch(Context c, Batch batch, Runnable done) {
        choose(c,null,batch.source(),batch,done);
    }

    private static void choose(Context c, Item incoming, String sourceId, Runnable done) {
        choose(c,incoming,sourceId,null,done);
    }

    private static void choose(Context c, Item incoming, String sourceId, Batch batch, Runnable done) {
        boolean moving = sourceId != null;
        LinearLayout body = box(c);
        EditText remark;
        if (batch == null) {
            MemoEditor.preview(body,incoming.reading());
            remark = field(body,"這條資料的備註（選填）",incoming.remark(),2);
            remark.setGravity(Gravity.BOTTOM | Gravity.START);
        } else {
            remark = null;
            line(body,"已選 " + batch.ids().size() + " 條，按原順序移到目標末尾。重複的資料留在原處。",14);
        }
        LinearLayout controls = new LinearLayout(c);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(controls,-1,-2);
        EditText search = field(controls,c.getString(R.string.memo_search_hint),"",1);
        search.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        Button create = button(controls,c.getString(R.string.memo_new_short));
        FavoriteAdapter adapter = new FavoriteAdapter(true);
        ListView list = new ListView(c);
        list.setAdapter(adapter);
        body.addView(list,new LinearLayout.LayoutParams(-1,dp(c,235),1));
        TextView none = line(body,"暫無符合的備忘錄，可點「＋ 新建」",14);
        list.setEmptyView(none);
        AlertDialog dialog = new AlertDialog.Builder(c).setTitle(moving ? "移至備忘錄" : "加入備忘錄")
                .setView(body).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(moving ? "移動" : "加入",null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        Button add = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        Runnable filter = () -> {
            List<Memo> choices = UserDB.list(search.getText().toString());
            if (moving) choices.removeIf(note -> note.id().equals(sourceId));
            adapter.selected = choices.isEmpty() ? null : choices.get(0).id();
            adapter.setNotes(choices);
            add.setEnabled(adapter.selected != null);
            list.setSelection(0);
        };
        onChange(search,filter);
        filter.run();
        list.setOnItemClickListener((parent,row,position,id) -> {
            adapter.selected = adapter.getItem(position).id();
            adapter.notifyDataSetChanged();
        });
        create.setOnClickListener(v -> edit(c,null,incoming,remark == null ? "" : remark.getText().toString(),batch,id -> {
            dialog.dismiss();
            done.run();
        }));
        add.setOnClickListener(v -> {
            String dest = adapter.selected;
            if (dest == null) return;
            if (batch != null) {
                int moved = UserDB.moveItems(batch,dest);
                int skipped = batch.ids().size() - moved;
                if (moved == 0) {
                    toast(c,"沒有可移動的資料，請檢查目標中是否已有相同資料。");
                    return;
                }
                toast(c,"已移動 " + moved + " 條至「" + UserDB.get(dest).title() + "」"
                        + (skipped == 0 ? "" : "，另有 " + skipped + " 條留在原處"));
            } else {
                if (!UserDB.add(dest,incoming,remark.getText().toString())) {
                    toast(c,"此備忘錄已收錄相同資料，原有備註已保留");
                    return;
                }
                toast(c,"已" + (moving ? "移至" : "加入") + "「" + UserDB.get(dest).title() + "」");
            }
            dialog.dismiss();
            done.run();
        });
    }

    private static String normalizeTags(String text) {
        Set<String> tags = new LinkedHashSet<>();
        for (String tag : text.split("[\\s,，、#＃]+")) if (!tag.trim().isEmpty()) tags.add("#" + tag);
        return android.text.TextUtils.join(" ",tags);
    }

    static void edit(Context c, Memo note, Item incoming, String remark, Batch batch, Consumer<String> done) {
        LinearLayout body = box(c);
        String initial = incoming == null ? "" : incoming.reading().head();
        if (incoming != null && !incoming.reading().kind().equals("hz")) {
            MemoEditor.preview(body,incoming.reading());
        }
        EditText title = field(body,"標題",note == null ? initial : note.title(),1);
        title.setSelectAllOnFocus(note == null);
        EditText content = field(body,"筆記正文",note == null ? "" : note.body(),7);
        content.setMinLines(3);
        if (note != null) {
            title.setVisibility(View.GONE);
            content.setVisibility(View.GONE);
        }
        EditText tags = field(body,"標籤（空格或逗號分隔）",note == null ? "" : note.tags(),1);
        String oldColor = note == null || note.color()==0 ? "" : String.format(Locale.ROOT,"#%06X",note.color() & 0xffffff);
        EditText color = field(body,"標記顏色（#RRGGBB，留空無色）",oldColor,1);
        LinearLayout colors = new LinearLayout(c);
        body.addView(colors,-1,-2);
        for (String hex : new String[]{"","#CA5047","#DF8E2A","#489065","#307DC3","#8454B6","#607D8B"}) {
            TextView chip = text(c,22);
            chip.setText(hex.isEmpty() ? "×" : "●");
            if (!hex.isEmpty()) chip.setTextColor(Color.parseColor(hex));
            chip.setGravity(Gravity.CENTER);
            chip.setContentDescription(hex.isEmpty() ? "清除標記顏色" : hex);
            chip.setOnClickListener(v -> color.setText(hex));
            colors.addView(chip,new LinearLayout.LayoutParams(0,dp(c,42),1));
        }
        CheckBox pinned = new CheckBox(c);
        pinned.setText("置頂");
        pinned.setChecked(note != null && note.pinned());
        body.addView(pinned);
        AlertDialog dialog = new AlertDialog.Builder(c).setTitle(note == null ? "新建備忘錄" : "標籤與顏色")
                .setView(scrolling(body)).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = title.getText().toString().trim();
            if (name.isEmpty()) { title.setError("請填寫標題"); return; }
            String hex = color.getText().toString().trim();
            if (!hex.isEmpty() && !hex.matches("#?[a-fA-F0-9]{6}")) {
                color.setError("請輸入六位色碼，例如 #307DC3");
                return;
            }
            int mark = hex.isEmpty() ? 0 : Color.parseColor(hex.startsWith("#") ? hex : "#" + hex);
            String saved = UserDB.save(note == null || note.id() == null ? null : note,name,content.getText().toString(),normalizeTags(tags.getText().toString()),
                    mark,pinned.isChecked(),incoming,remark,batch);
            if (saved == null) { toast(c,"儲存失敗，原資料已保留"); return; }
            dialog.dismiss();
            if (note == null) toast(c,"已保存「" + name + "」");
            done.accept(saved);
        });
    }

    static void editItem(Context c, String id, Item item, Runnable done) {
        LinearLayout body = box(c);
        MemoEditor.preview(body,item.reading());
        EditText remark = field(body,"這條資料的備註",item.remark(),6);
        remark.setGravity(Gravity.BOTTOM | Gravity.START);
        remark.setMinLines(2);
        LinearLayout actions = new LinearLayout(c);
        body.addView(actions);
        Button move = button(actions,"移至其他備忘錄");
        Button remove = button(actions,"移除此條");
        AlertDialog dialog = new AlertDialog.Builder(c).setTitle("編輯備註").setView(scrolling(body))
                .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.save,(d,w) -> {
                    UserDB.updateItem(id,item.id(),remark.getText().toString());
                    done.run();
                }).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        move.setOnClickListener(v -> choose(c,new Item(item.id(),item.reading(),remark.getText().toString(),item.source()),id,() -> {
            dialog.dismiss();
            done.run();
        }));
        remove.setOnClickListener(v -> confirm(c,"只移除這條資料及其備註，保留備忘錄正文？",() -> {
            UserDB.updateItem(id,item.id(),null);
            dialog.dismiss();
            done.run();
        }));
    }
}
