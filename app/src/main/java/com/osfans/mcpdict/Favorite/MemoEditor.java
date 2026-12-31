package com.osfans.mcpdict.Favorite;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.SubscriptSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.LayoutInflater;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Favorite.UserDB.Item;
import com.osfans.mcpdict.Favorite.UserDB.Memo;
import com.osfans.mcpdict.Favorite.UserDB.Reading;
import com.osfans.mcpdict.MainActivity;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.UI.TextDrawable;
import com.osfans.mcpdict.Util.ExcelWorkbook;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.custom.CustomSchemes;
import com.osfans.mcpdict.wordlist.WordDB;
import com.osfans.mcpdict.wordlist.WordPrefs;
import com.osfans.mcpdict.wordlist.WordPresentation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.osfans.mcpdict.Favorite.FavoriteAdapter.dp;
import static com.osfans.mcpdict.Favorite.FavoriteAdapter.text;
import static com.osfans.mcpdict.Favorite.FavoriteDialogs.box;
import static com.osfans.mcpdict.Favorite.FavoriteDialogs.field;
import static com.osfans.mcpdict.Favorite.FavoriteDialogs.line;

/** Full-page notebook editor. Only the note ID is passed between screens. */
public final class MemoEditor extends Fragment implements RefreshableFragment {
    private static final String ID = "memoId";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autosave = this::save;
    private String id;
    private Memo note;
    private MemoBackup export;
    private final ActivityResultLauncher<String> createExcel = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(ExcelWorkbook.MIME),uri -> {
                if (id != null) export.transfer(uri,MemoBackup.EXCEL,id);
            });
    private List<Item> items;
    private ListView list;
    private Toolbar toolbar;
    private LinearLayout header, footer;
    private EditText title, content;
    private boolean dirty;
    private java.util.concurrent.Future<?> scan;
    private int scanGeneration;
    private Map<Long,MemoUpdates.Change> changes = java.util.Collections.emptyMap();

    private void cancelScan() {
        scanGeneration++;
        if (scan != null) scan.cancel(true);
        scan = null;
    }

    public static MemoEditor page(String id) {
        MemoEditor editor = new MemoEditor();
        Bundle args = new Bundle();
        args.putString(ID,id);
        editor.setArguments(args);
        return editor;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        id = (state == null ? requireArguments() : state).getString(ID);
    }

    @NonNull @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        list = new ListView(requireContext());
        list.setId(android.R.id.list);
        list.setItemsCanFocus(true);
        list.setFocusableInTouchMode(true);
        list.setHeaderDividersEnabled(true);
        list.setFooterDividersEnabled(true);
        header = block(4);
        footer = block(4);
        list.addHeaderView(header,null,true);
        list.addFooterView(footer,null,true);
        return list;
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        toolbar = requireActivity().findViewById(R.id.section_toolbar);
        toolbar.setTitle(null);
        export = new ViewModelProvider(this).get(MemoBackup.class);
        export.status.observe(getViewLifecycleOwner(),message -> {
            if (message == null || message.isEmpty()) return;
            Toast.makeText(requireContext(),message,Toast.LENGTH_LONG).show();
            export.status.setValue(null);
        });
        refresh();
    }

    @Override public void refresh() {
        if (list == null || note != null || !((MainActivity) requireActivity()).isDataReady()) return;
        note = id == null ? new Memo(null,"未命名","","",0,false,"",0,"") : UserDB.get(id);
        if (note == null) {
            getParentFragmentManager().popBackStack();
            return;
        }
        toolbar.getMenu().add(R.string.export_xlsx).setOnMenuItemClickListener(item -> {
            save();
            if (id == null) {
                Toast.makeText(requireContext(),"請先填寫標題或正文。",Toast.LENGTH_SHORT).show();
            } else if (!export.busy()) {
                createExcel.launch(note.title().replaceAll("[\\\\/:*?\"<>|]","_") + ".xlsx");
            }
            return true;
        });
        if (note.inbox()) {
            toolbar.setTitle(note.title());
        } else {
            title = new EditText(requireContext());
            FontUtil.setTypeface(title);
            title.setTextSize(19);
            title.setTypeface(title.getTypeface(),Typeface.BOLD);
            title.setSingleLine();
            title.setImeOptions(EditorInfo.IME_ACTION_DONE);
            title.setHint("標題");
            title.setText(id == null ? "" : note.title());
            title.setBackground(null);
            title.setPadding(0,0,0,0);
            toolbar.addView(title,new Toolbar.LayoutParams(-1,-2,Gravity.START | Gravity.CENTER_VERTICAL));
            FavoriteDialogs.onChange(title,this::scheduleSave);
            toolbar.getMenu().add("標籤與顏色").setOnMenuItemClickListener(item -> {
                options();
                return true;
            });
            toolbar.getMenu().add("刪除備忘錄").setOnMenuItemClickListener(item -> {
                save();
                if (id == null) getParentFragmentManager().popBackStack();
                else FavoriteDialogs.confirm(requireContext(),"確定刪除「" + note.title() + "」及其中的資料？",() -> {
                    UserDB.remove(id);
                    getParentFragmentManager().popBackStack();
                });
                return true;
            });
        }
        bind();
        list.requestFocus();
    }

    @Override public void onPause() {
        save();
        super.onPause();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        save();
        state.putString(ID,id);
        super.onSaveInstanceState(state);
    }

    @Override public void onDestroyView() {
        cancelScan();
        save();
        if (title != null) toolbar.removeView(title);
        toolbar.getMenu().clear();
        title = content = null;
        header = footer = null;
        toolbar = null;
        list = null;
        note = null;
        items = null;
        super.onDestroyView();
    }

    private void scheduleSave() {
        dirty = true;
        handler.removeCallbacks(autosave);
        handler.postDelayed(autosave,500);
    }

    private void save() {
        handler.removeCallbacks(autosave);
        if (!dirty || note == null || content == null) return;
        dirty = false;
        String name = title.getText().toString().trim();
        String body = content.getText().toString();
        if (id == null && name.isEmpty() && body.trim().isEmpty()) return;
        if (name.isEmpty()) name = note.title();
        id = UserDB.save(id == null ? null : note,name,body,note.tags(),note.color(),note.pinned(),null,"",null);
        note = UserDB.get(id);
    }

    private void reload() {
        if (list == null) return;
        save();
        int index = list.getFirstVisiblePosition();
        int offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
        note = UserDB.get(id);
        if (note == null) return;
        bind();
        list.setSelectionFromTop(Math.min(index,items.size()),offset);
    }

    private LinearLayout block(int vertical) {
        Context c = requireContext();
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(c,10),dp(c,vertical),dp(c,10),dp(c,vertical));
        return layout;
    }

    private void bind() {
        Context context = requireContext();
        items = id == null ? new ArrayList<>() : UserDB.items(id);
        header.removeAllViews();
        footer.removeAllViews();
        if (!note.inbox()) {
            if (note.pinned() || !note.tags().isEmpty() || note.color() != 0) addTags(header);
            content = field(header,"點擊輸入筆記…",note.body(),Integer.MAX_VALUE);
            content.setBackground(null);
            content.setMinLines(1);
            content.setPadding(0,dp(context,5),0,dp(context,5));
            FavoriteDialogs.onChange(content,this::scheduleSave);
        }
        if (!items.isEmpty()) {
            LinearLayout actions = new LinearLayout(context);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(actions,-1,-2);
            TextView count = line(actions,"關聯資料（" + items.size() + "）",13);
            count.setAlpha(.7f);
            count.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
            TextView arrange = text(context,14);
            arrange.setText("排序／多選");
            arrange.setTextColor(ContextCompat.getColor(context,R.color.accent));
            arrange.setGravity(Gravity.CENTER);
            arrange.setPadding(dp(context,10),0,dp(context,4),0);
            arrange.setOnClickListener(v -> organize(0));
            actions.addView(arrange,-2,dp(context,40));
        } else if (note.inbox()) {
            line(header,"可從字表或詞表加入資料，稍後在這裡整理。",15);
        }
        addSources();
        LabelColors colors = new LabelColors();
        cancelScan();
        changes = java.util.Collections.emptyMap();
        ArrayAdapter<Item> rows = new ArrayAdapter<Item>(context,android.R.layout.simple_list_item_1,items) {
            @NonNull @Override public View getView(int index, View recycled, @NonNull ViewGroup parent) {
                Item item = getItem(index);
                LinearLayout row = block(3);
                row.setMinimumHeight(dp(context,40));
                row.setGravity(Gravity.CENTER_VERTICAL);
                readingLine(row,item.reading(),item.remark(),colors,false);
                row.setOnClickListener(v -> {
                    save();
                    FavoriteDialogs.editItem(context,id,item,MemoEditor.this::reload);
                });
                row.setOnLongClickListener(v -> {
                    organize(item.id());
                    return true;
                });
                MemoUpdates.Change change = changes.get(item.id());
                if (change != null) {
                    TextView action = text(context,13);
                    action.setGravity(Gravity.CENTER);
                    action.setText(change.available() ? "更新" : "待核");
                    action.setTextColor(ContextCompat.getColor(context,R.color.accent));
                    action.setContentDescription((change.available() ? "查看更新 " : "核對資料 ") + item.reading().head());
                    action.setOnClickListener(v -> {
                        save();
                        MemoUpdates.compare(context,change,MemoEditor.this::reload);
                    });
                    LinearLayout line = (LinearLayout) row.getChildAt(0);
                    line.addView(action,dp(context,42),dp(context,36));
                }
                return row;
            }
        };
        list.setAdapter(rows);
        if (id == null || items.isEmpty()) return;
        int request = scanGeneration;
        scan = MemoUpdates.check(id,result -> {
            if (request != scanGeneration || list == null) return;
            changes = result;
            if (!result.isEmpty()) rows.notifyDataSetChanged();
        });
    }

    private void organize(long selected) {
        save();
        ((MainActivity) requireActivity()).organizeMemo(id,selected);
    }

    private void options() {
        save();
        FavoriteDialogs.edit(requireContext(),note,null,"",null,saved -> {
            id = saved;
            reload();
        });
    }

    private void addTags(LinearLayout header) {
        Context context = requireContext();
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(context);
        scroll.addView(chips);
        header.addView(scroll,-1,-2);
        int color = note.color() == 0 ? ContextCompat.getColor(context,R.color.accent) : note.color();
        if (note.pinned()) tag(chips,"置頂",color);
        if (!note.tags().isEmpty()) {
            for (String tag : note.tags().split(" ")) if (!tag.isEmpty()) tag(chips,tag,color);
        }
        tag(chips,note.tags().isEmpty() ? "＋ 標籤" : "＋",color);
    }

    private void tag(LinearLayout chips, String label, int color) {
        Context context = requireContext();
        TextView chip = text(context,13);
        chip.setText(label);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(context,8),dp(context,3),dp(context,8),dp(context,3));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(context,6));
        background.setColor((color & 0xffffff) | 0x22000000);
        background.setStroke(dp(context,1),(color & 0xffffff) | 0x88000000);
        chip.setBackground(background);
        chip.setOnClickListener(v -> options());
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2,-2);
        layout.setMarginEnd(dp(context,6));
        chips.addView(chip,layout);
    }

    /** Resolve the current palettes once per view, never persist a colour in the notebook. */
    static final class LabelColors {
        private Map<String,Integer> characters, words;

        Integer get(String label, boolean word) {
            if (word) {
                if (words == null) words = WordPrefs.resultColors();
                return words.get(label);
            }
            if (characters == null) {
                characters = new LinkedHashMap<>();
                if (Pref.getFilter() == DB.FILTER.CUSTOM
                        && Pref.getBool(R.string.pref_key_custom_language_color_by_scheme,false)) {
                    // A notebook item has no group. Follow the first occurrence in the active scope.
                    for (CustomSchemes.DisplayEntry entry : CustomSchemes.visibleEntries()) {
                        if (!characters.containsKey(entry.label())) {
                            characters.put(entry.label(),entry.color().isEmpty() ? null
                                    : CustomSchemes.color(entry.color(),entry.label()));
                        }
                    }
                }
            }
            return characters.get(label);
        }
    }

    static void preview(LinearLayout parent, Reading reading) {
        readingLine(parent,reading,"",new LabelColors(),true);
    }

    private static String inline(String value) {
        return value.trim().replaceAll("\\s*[\\r\\n]+\\s*"," ");
    }

    static void readingLine(LinearLayout parent, Reading reading, String remark,
                                    LabelColors colors, boolean preview) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.TOP);
        parent.addView(row,-1,-2);
        String label = reading.label();
        boolean word = reading.kind().equals("word");
        if (!label.isEmpty()) {
            int width = c.getResources().getDimensionPixelOffset(R.dimen.label_width);
            int height = c.getResources().getDimensionPixelOffset(R.dimen.label_height);
            View badge = new View(c);
            Integer custom = colors.get(label,word);
            int primary = custom != null ? custom : word ? WordDB.getColor(label) : DB.getColor(label);
            int secondary = custom != null ? custom : word ? WordDB.getSubColor(label) : DB.getSubColor(label);
            int border = word ? Color.TRANSPARENT : DB.getHistoryColor(label);
            TextDrawable.IBuilder builder = TextDrawable.builder().beginConfig().withBorder(3)
                    .width(width).height(height).endConfig().roundRect(5);
            if (border != Color.TRANSPARENT) {
                builder.borderColor(border);
                builder.borderThickness(6);
            }
            badge.setBackground(builder.build(label,primary,secondary));
            badge.setContentDescription(reading.language().isEmpty() ? label : reading.language());
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(width,height);
            size.topMargin = dp(c,3);
            row.addView(badge,size);
        }

        TextView text = text(c,16);
        text.setPadding(dp(c,5),dp(c,3),0,dp(c,3));
        SpannableStringBuilder line = new SpannableStringBuilder("[" + reading.head() + "]");
        int headEnd = line.length();
        int flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        String sound = inline(reading.shown());
        if (!sound.isEmpty()) line.append(" ").append(sound);
        String annotation = word
                ? WordPresentation.format("","",reading.definition(),reading.note(),"",false,false)
                : inline(reading.note());
        if (!annotation.isEmpty()) {
            line.append(word || sound.isEmpty() ? ' ' : '\u2060');
            int start = line.length();
            line.append(annotation);
            line.setSpan(new RelativeSizeSpan(word ? .82f : .625f),start,line.length(),flags);
            if (!word) line.setSpan(new SubscriptSpan(),start,line.length(),flags);
            line.setSpan(new ForegroundColorSpan(ContextCompat.getColor(c,R.color.dim)),start,line.length(),flags);
        }
        String personal = inline(remark);
        if (!personal.isEmpty()) {
            line.append('\u2002');
            Drawable pencil = ContextCompat.getDrawable(c,R.drawable.ic_memo_pencil);
            if (pencil != null) {
                int size = Math.round(text.getTextSize() * .80f);
                pencil.setBounds(0,0,size,size);
                ImageSpan icon = new ImageSpan(pencil,ImageSpan.ALIGN_BASELINE);
                if (Build.VERSION.SDK_INT >= 30) icon.setContentDescription("我的備註");
                line.append('\ufffc');
                line.setSpan(icon,line.length()-1,line.length(),flags);
                line.append('\u00a0');
            }
            int start = line.length();
            line.append(personal);
            line.setSpan(new RelativeSizeSpan(.875f),start,line.length(),flags);
            line.setSpan(new ForegroundColorSpan(ContextCompat.getColor(c,R.color.memo_remark)),start,line.length(),flags);
        }
        if (preview) {
            text.setTextIsSelectable(true);
        } else {
            line.setSpan(new ForegroundColorSpan(ContextCompat.getColor(c,R.color.accent)),0,headEnd,flags);
        }
        text.setText(line);
        row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
    }

    private void addSources() {
        Map<String,List<Item>> groups = new LinkedHashMap<>();
        for (Item item : items) {
            Reading r = item.reading();
            if (r.label().isEmpty()) continue;
            String key = item.source().isEmpty() ? "\0" + r.kind() + ":" + r.label() : item.source();
            groups.computeIfAbsent(key,k -> new ArrayList<>()).add(item);
        }
        if (groups.isEmpty()) return;
        Context context = requireContext();
        line(footer,"來源",16).setTypeface(null,Typeface.BOLD);
        for (List<Item> group : groups.values()) {
            Set<String> labels = new LinkedHashSet<>();
            for (Item item : group) labels.add(item.reading().label());
            String name = TextUtils.join("、",labels);
            String value = group.get(0).source();
            TextView link = line(footer,"[" + name + "]  " + (value.isEmpty() ? "＋ 補充來源" : value),14);
            link.setAlpha(.76f);
            link.setMinHeight(dp(context,30));
            link.setGravity(Gravity.CENTER_VERTICAL);
            link.setOnClickListener(v -> editSource(group,name,value));
        }
    }

    private void editSource(List<Item> group, String labels, String source) {
        save();
        Context context = requireContext();
        LinearLayout body = box(context);
        line(body,"[" + labels + "]　只修改本篇中的 " + group.size() + " 條資料",14);
        EditText input = field(body,"來源、頁碼",source,6);
        input.setMinLines(2);
        new AlertDialog.Builder(context).setTitle("編輯來源").setView(body)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,(d,w) -> {
                    UserDB.updateSource(note.id(),group,input.getText().toString().trim());
                    reload();
                }).show().setCanceledOnTouchOutside(false);
    }
}
