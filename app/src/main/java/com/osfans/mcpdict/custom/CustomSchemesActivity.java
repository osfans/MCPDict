package com.osfans.mcpdict.custom;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.*;
import com.osfans.mcpdict.Util.App;
import com.osfans.mcpdict.Util.FontUtil;
import java.util.*;

/** Independent scheme screen; group and language editing stay in the two dropdowns. */
public final class CustomSchemesActivity extends AppCompatActivity {
    public static final String EXTRA_WORDS = "word_schemes";
    private CustomSchemes.Store store;
    private Button unlink;
    private String current;
    private final Set<String> linked = new HashSet<>();
    private final List<String> names=new ArrayList<>();
    private final Rows rows=new Rows();
    private TextView count;
    private Button delete;
    private ItemTouchHelper drag;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        App.setLocale();App.setActivityTheme(this);super.onCreate(state);
        store = getIntent().getBooleanExtra(EXTRA_WORDS, false) ? CustomSchemes.WORDS : CustomSchemes.CHARACTERS;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);setContentView(root);
        androidx.appcompat.widget.Toolbar toolbar=new androidx.appcompat.widget.Toolbar(this);toolbar.setTitle("編輯" + store.title() + "方案");
        root.addView(toolbar);setSupportActionBar(toolbar);getSupportActionBar().setDisplayHomeAsUpEnabled(true);toolbar.setNavigationOnClickListener(v->finish());
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(8),dp(4),dp(8),dp(8));root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout transfer = new LinearLayout(this);
        body.addView(transfer);
        Button copy = button("從" + store.other().title() + "導入");
        unlink = button("解除關聯");
        transfer.addView(copy, weight());
        transfer.addView(unlink, weight());
        copy.setOnClickListener(v -> chooseSource());
        unlink.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("解除關聯")
                .setMessage("兩邊都會保留目前的方案，以後各自修改。")
                .setNegativeButton("取消", null).setPositiveButton("解除", (d, i) -> {
                    store.unlink();
                    refresh();
                }).show());
        LinearLayout files=new LinearLayout(this);body.addView(files);
        Button load=button("導入 Excel"),save=button("導出 Excel");files.addView(load,weight());files.addView(save,weight());
        CustomSchemeFiles actions=CustomSchemeFiles.get(this);
        load.setOnClickListener(v->actions.importExcel());save.setOnClickListener(v->actions.exportExcel());
        getSupportFragmentManager().setFragmentResultListener(CustomSchemeFiles.CHANGED,this,(key,result)->refresh());
        count=new TextView(this);count.setTextSize(14);count.setPadding(dp(8),dp(10),dp(8),dp(6));body.addView(count);
        RecyclerView list=new RecyclerView(this);list.setLayoutManager(new LinearLayoutManager(this));list.setAdapter(rows);list.setVerticalScrollBarEnabled(true);body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        drag=new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP|ItemTouchHelper.DOWN,0){
            public boolean isLongPressDragEnabled(){return false;}
            public boolean onMove(RecyclerView view,RecyclerView.ViewHolder from,RecyclerView.ViewHolder to){
                int a=from.getBindingAdapterPosition(),b=to.getBindingAdapterPosition();if(a<0||b<0)return false;
                names.add(b,names.remove(a));rows.notifyItemMoved(a,b);return true;
            }
            public void onSwiped(RecyclerView.ViewHolder holder,int direction){}
            public void clearView(RecyclerView view,RecyclerView.ViewHolder holder){super.clearView(view,holder);store.reorderSchemes(new ArrayList<>(names));refresh();}
        });drag.attachToRecyclerView(list);
        LinearLayout edits=new LinearLayout(this);body.addView(edits);
        Button add=button("新建方案"),rename=button("改名");delete=button("刪除");
        edits.addView(add,weight());edits.addView(rename,weight());edits.addView(delete,weight());
        add.setOnClickListener(v->CustomLanguagePopup.promptScheme(this,store,name->refresh()));rename.setOnClickListener(v->rename());delete.setOnClickListener(v->delete());
        refresh();
    }
    @Override protected void onResume(){super.onResume();if(count!=null)refresh();}
    private Button button(String title){Button view=new Button(this);view.setText(title);view.setTextSize(14);view.setMinWidth(0);view.setMinimumWidth(0);view.setPadding(0,0,0,0);return view;}
    private LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,dp(44),1);}
    private void refresh() {
        names.clear();
        linked.clear();
        for (CustomSchemes.Scheme scheme : store.load()) {
            names.add(scheme.name);
            if (scheme.linked()) linked.add(scheme.name);
        }
        current = store.currentName();
        String partner = linked.contains(current) ? store.partnerName() : "";
        count.setText(names.size() + " 個" + store.title() + "方案"
                + (partner.isEmpty() ? "" : " · 已關聯" + store.other().title() + "「" + partner + "」"));
        unlink.setEnabled(linked.contains(current));
        delete.setEnabled(names.size() > 1);
        rows.notifyDataSetChanged();
    }

    private void chooseSource() {
        List<CustomSchemes.Scheme> sources = store.other().load();
        String[] titles = sources.stream().map(s -> s.name + (s.linked() ? "（已關聯）" : "")).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("選擇" + store.other().title() + "方案")
                .setItems(titles, (d, index) -> preview(sources.get(index)))
                .setNegativeButton("取消", null).show();
    }

    private void preview(CustomSchemes.Scheme source) {
        Map<String,String> mapping = store.other().correspondence();
        Set<String> matched = new HashSet<>(), skipped = new LinkedHashSet<>();
        for (CustomSchemes.Entry entry : source.entries) {
            String lang = entry.language();
            if (mapping.containsKey(lang)) matched.add(lang); else skipped.add(lang);
        }
        if (matched.isEmpty()) {
            String message = source.entries.isEmpty() ? "這個方案還沒有語言。"
                    : "目前沒有能對應到" + store.title() + "的語言。原方案會保留，不建立空方案。";
            new AlertDialog.Builder(this).setTitle(source.name).setMessage(message)
                    .setPositiveButton("確定", null).show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22),dp(8),dp(22),dp(4));
        String suggested = source.name;
        for (int i = 2; names.contains(suggested); i++) suggested = source.name + "（" + i + "）";
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint("新方案名稱");
        name.setText(suggested);
        box.addView(name);
        TextView preview = new TextView(this);
        String detail = "可導入 " + matched.size() + " 個語言";
        if (!skipped.isEmpty()) {
            List<String> examples = new ArrayList<>(skipped);
            detail += "\n另有 " + skipped.size() + " 個只留在來源方案（"
                    + String.join("、", examples.subList(0, Math.min(3, examples.size())))
                    + (examples.size() > 3 ? "等" : "") + "）";
        }
        preview.setText(detail);
        box.addView(preview);
        CheckBox link = new CheckBox(this);
        link.setText("關聯更新");
        link.setEnabled(!source.linked());
        box.addView(link);
        TextView hint = new TextView(this);
        hint.setText(source.linked() ? "來源已有關聯，這次只能複製。"
                : "不勾選只複製一次。關聯後，兩表共有語言的增刪、分區、排序和配色會雙向更新。");
        box.addView(hint);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("從" + store.other().title() + "導入「" + source.name + "」")
                .setView(scroll).setNegativeButton("取消", null).setPositiveButton("導入", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                store.importFromOther(source.name, name.getText().toString().trim(), link.isChecked());
                dialog.dismiss();
                refresh();
            } catch (IllegalArgumentException error) {
                name.setError(error.getMessage());
            }
        }));
        dialog.show();
    }
    private void rename(){
        EditText input=new EditText(this);input.setSingleLine();input.setText(store.currentName());input.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("方案改名").setView(input).setNegativeButton("取消",null).setPositiveButton("儲存",null).create();
        dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!store.rename(input.getText().toString().trim())){input.setError("名稱不能空白或重複");return;}dialog.dismiss();refresh();
        }));dialog.show();
    }
    private void delete(){new AlertDialog.Builder(this).setTitle("刪除方案").setMessage("刪除方案「"+store.currentName()+"」及其全部自選記錄？"+(linked.contains(current)?"\n會解除關聯，另一表的方案將保留。":""))
            .setNegativeButton("取消",null).setPositiveButton("刪除",(d,w)->{store.delete();refresh();}).show();}
    private final class Row extends RecyclerView.ViewHolder {
        final TextView name,handle;
        Row(){super(new LinearLayout(CustomSchemesActivity.this));LinearLayout box=(LinearLayout)itemView;box.setGravity(Gravity.CENTER_VERTICAL);box.setMinimumHeight(dp(44));box.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));
            name=new TextView(CustomSchemesActivity.this);name.setTextSize(16);name.setPadding(dp(12),dp(8),dp(4),dp(8));FontUtil.setTypeface(name);box.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            handle=new TextView(CustomSchemesActivity.this);handle.setText("☰");handle.setTextSize(20);handle.setGravity(Gravity.CENTER);handle.setContentDescription("按住拖動調整方案順序");box.addView(handle,new LinearLayout.LayoutParams(dp(40),dp(44)));
        }
    }
    private final class Rows extends RecyclerView.Adapter<Row>{
        public Row onCreateViewHolder(ViewGroup parent,int type){return new Row();}
        public int getItemCount(){return names.size();}
        public void onBindViewHolder(Row row,int position){String name=names.get(position);row.name.setText(name + (linked.contains(name) ? "（已關聯）" : ""));boolean selected=name.equals(current);
            int tint=App.obtainColor(CustomSchemesActivity.this,android.R.attr.colorAccent)&0xffffff;
            row.itemView.setBackgroundColor(selected?tint|0x2e000000:android.graphics.Color.TRANSPARENT);row.itemView.setSelected(selected);
            row.itemView.setOnClickListener(v->{store.select(name);refresh();});
            row.handle.setOnTouchListener((v,event)->{if(event.getActionMasked()==MotionEvent.ACTION_DOWN)drag.startDrag(row);return false;});
        }
    }
}
