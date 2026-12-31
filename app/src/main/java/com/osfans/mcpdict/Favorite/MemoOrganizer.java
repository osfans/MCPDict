package com.osfans.mcpdict.Favorite;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.osfans.mcpdict.Favorite.UserDB.Batch;
import com.osfans.mcpdict.Favorite.UserDB.Item;
import com.osfans.mcpdict.MainActivity;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.Util.FontUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.osfans.mcpdict.Favorite.FavoriteAdapter.dp;
import static com.osfans.mcpdict.Favorite.FavoriteAdapter.text;

/** Sort the current memo without changing the reading editor's normal tap behaviour. */
public final class MemoOrganizer extends Fragment implements RefreshableFragment {
    private static final String ID = "memoId", SELECTED = "selected";
    private final Set<Long> selected = new HashSet<>();
    private final List<Item> items = new ArrayList<>();
    private String id;
    private RecyclerView list;
    private Rows rows;
    private ItemTouchHelper drag;
    private CheckBox all;
    private Button position, move;
    private TextView status;
    private boolean ready, changed;
    private long first;

    public static MemoOrganizer page(String id, long selected) {
        MemoOrganizer page = new MemoOrganizer();
        Bundle args = new Bundle();
        args.putString(ID,id);
        args.putLong(SELECTED,selected);
        page.setArguments(args);
        return page;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        id = requireArguments().getString(ID);
        if (state == null) {
            first = requireArguments().getLong(SELECTED);
            if (first != 0) selected.add(first);
        } else {
            long[] ids = state.getLongArray(SELECTED);
            if (ids != null) for (long item : ids) selected.add(item);
        }
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        long[] ids = new long[selected.size()];
        int i = 0;
        for (long item : selected) ids[i++] = item;
        state.putLongArray(SELECTED,ids);
    }

    @NonNull @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context c = requireContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout actions = new LinearLayout(c);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(c,6),0,dp(c,6),0);
        root.addView(actions,-1,-2);
        all = new CheckBox(c);
        all.setText("全選");
        FontUtil.setTypeface(all);
        all.setOnClickListener(v -> {
            selected.clear();
            if (all.isChecked()) for (Item item : items) selected.add(item.id());
            rows.notifyDataSetChanged();
            updateActions();
        });
        actions.addView(all,-2,dp(c,46));
        position = button(actions,"移動位置",1);
        move = button(actions,"移至備忘錄",1.25f);
        position.setOnClickListener(v -> choosePosition());
        move.setOnClickListener(v -> {
            Batch batch = new Batch(id,orderedIds(true));
            FavoriteDialogs.moveBatch(c,batch,() -> {
                if (list == null) return;
                selected.clear();
                refresh();
                if (items.isEmpty()) finish();
            });
        });
        button(actions,"完成",.7f).setOnClickListener(v -> finish());
        status = text(c,13);
        status.setAlpha(.75f);
        status.setPadding(dp(c,12),dp(c,4),dp(c,12),dp(c,6));
        root.addView(status,-1,-2);
        list = new RecyclerView(c);
        list.setId(android.R.id.list);
        list.setLayoutManager(new LinearLayoutManager(c));
        list.setVerticalScrollBarEnabled(true);
        list.addItemDecoration(new DividerItemDecoration(c,DividerItemDecoration.VERTICAL));
        rows = new Rows();
        rows.setHasStableIds(true);
        rows.setStateRestorationPolicy(RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        list.setAdapter(rows);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        drag = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN,0) {
            @Override public boolean isLongPressDragEnabled() { return false; }
            @Override public boolean onMove(@NonNull RecyclerView view, @NonNull RecyclerView.ViewHolder from,
                                            @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                if (a < 0 || b < 0 || a == b) return false;
                items.add(b,items.remove(a));
                rows.notifyItemMoved(a,b);
                changed = true;
                return true;
            }
            @Override public void onSelectedChanged(RecyclerView.ViewHolder holder, int state) {
                super.onSelectedChanged(holder,state);
                if (state == ItemTouchHelper.ACTION_STATE_IDLE) persistOrder();
            }
            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder holder,int direction) {}
        });
        drag.attachToRecyclerView(list);
        updateActions();
        return root;
    }

    private Button button(LinearLayout actions, String label, float weight) {
        Button b = new Button(actions.getContext());
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setTextSize(14);
        b.setPadding(0,0,0,0);
        b.setText(label);
        FontUtil.setTypeface(b);
        actions.addView(b,new LinearLayout.LayoutParams(0,dp(b.getContext(),46),weight));
        return b;
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        refresh();
    }

    @Override public void refresh() {
        if (list == null || !((MainActivity) requireActivity()).isDataReady()) return;
        UserDB.Memo memo = UserDB.get(id);
        if (memo == null) { finish(); return; }
        Toolbar toolbar = requireActivity().findViewById(R.id.section_toolbar);
        toolbar.setTitle("整理 · " + memo.title());
        items.clear();
        items.addAll(UserDB.items(id));
        selected.retainAll(new HashSet<>(orderedIds(false)));
        rows.notifyDataSetChanged();
        ready = true;
        updateActions();
        if (first != 0) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id() == first) { list.scrollToPosition(i); break; }
            }
            first = 0;
        }
    }

    private void finish() {
        if (!getParentFragmentManager().isStateSaved()) getParentFragmentManager().popBackStack();
    }

    private void updateActions() {
        int count = selected.size();
        all.setEnabled(!items.isEmpty());
        all.setChecked(count > 0 && count == items.size());
        position.setEnabled(count > 0 && count < items.size());
        move.setEnabled(count > 0);
        status.setText(!ready ? "" : items.isEmpty() ? "沒有可整理的資料" :
                count == 0 ? "拖動右側 ☰ 排序，勾選多條可一起移動。" :
                        "已選 " + count + "／" + items.size() + " 條，移動時保留原順序。");
    }

    // Selection order on screen, independent of the order in which boxes were checked.
    private List<Long> orderedIds(boolean selectedOnly) {
        List<Long> ids = new ArrayList<>();
        for (Item item : items) if (!selectedOnly || selected.contains(item.id())) ids.add(item.id());
        return ids;
    }

    private void choosePosition() {
        List<Item> moving = new ArrayList<>(), rest = new ArrayList<>();
        for (Item item : items) (selected.contains(item.id()) ? moving : rest).add(item);
        if (moving.isEmpty() || rest.isEmpty()) return;
        String[] choices = new String[rest.size()+1];
        choices[0] = "移至最前";
        choices[1] = "移至最後";
        for (int i = 1; i < rest.size(); i++) choices[i+1] = "移到 " + rest.get(i).reading().line() + " 之前";
        new AlertDialog.Builder(requireContext()).setTitle("移動位置（" + moving.size() + " 條）")
                .setNegativeButton(R.string.cancel,null)
                .setItems(choices,(d,which) -> {
                    if (list == null) return;
                    int index = which == 0 ? 0 : which == 1 ? rest.size() : which - 1;
                    rest.addAll(index,moving);
                    if (!items.equals(rest)) {
                        items.clear();
                        items.addAll(rest);
                        changed = true;
                        persistOrder();
                    }
                    selected.clear();
                    rows.notifyDataSetChanged();
                    updateActions();
                    list.scrollToPosition(index);
                }).show();
    }

    private void persistOrder() {
        if (!changed) return;
        changed = false;
        if (UserDB.moveItems(new Batch(id,orderedIds(false)),id) != items.size()) {
            Toast.makeText(requireContext(),"資料已變動，請重新排序。",Toast.LENGTH_SHORT).show();
            list.post(this::refresh);
        }
    }

    @Override public void onPause() {
        persistOrder();
        super.onPause();
    }

    @Override public void onDestroyView() {
        drag.attachToRecyclerView(null);
        drag = null;
        rows = null;
        list = null;
        all = null;
        position = move = null;
        status = null;
        ready = false;
        items.clear();
        super.onDestroyView();
    }

    private static final class Row extends RecyclerView.ViewHolder {
        final CheckBox check;
        final LinearLayout content;
        final TextView handle;

        Row(Context c) {
            super(new LinearLayout(c));
            LinearLayout row = (LinearLayout) itemView;
            row.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(c,48));
            check = new CheckBox(c);
            check.setClickable(false);
            check.setFocusable(false);
            row.addView(check,dp(c,38),-2);
            content = new LinearLayout(c);
            content.setPadding(0,dp(c,5),0,dp(c,5));
            row.addView(content,new LinearLayout.LayoutParams(0,-2,1));
            handle = new TextView(c);
            handle.setText("☰");
            handle.setTextSize(20);
            handle.setGravity(Gravity.CENTER);
            handle.setContentDescription("按住拖動調整順序");
            row.addView(handle,dp(c,46),dp(c,48));
        }
    }

    private final class Rows extends RecyclerView.Adapter<Row> {
        private final MemoEditor.LabelColors colors = new MemoEditor.LabelColors();
        @Override public int getItemCount() { return items.size(); }
        @Override public long getItemId(int i) { return items.get(i).id(); }
        @NonNull @Override public Row onCreateViewHolder(@NonNull ViewGroup parent,int type) {
            return new Row(parent.getContext());
        }
        @Override public void onBindViewHolder(@NonNull Row row,int index) {
            Item item = items.get(index);
            row.content.removeAllViews();
            MemoEditor.readingLine(row.content,item.reading(),item.remark(),colors,false);
            row.check.setChecked(selected.contains(item.id()));
            row.itemView.setBackgroundColor(row.check.isChecked()
                    ? (ContextCompat.getColor(row.itemView.getContext(),R.color.accent) & 0xffffff) | 0x1c000000
                    : Color.TRANSPARENT);
            row.itemView.setOnClickListener(v -> {
                if (!selected.add(item.id())) selected.remove(item.id());
                int at = row.getBindingAdapterPosition();
                if (at != RecyclerView.NO_POSITION) notifyItemChanged(at);
                updateActions();
            });
            row.handle.setOnTouchListener((v,event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) drag.startDrag(row);
                return false;
            });
        }
    }
}
