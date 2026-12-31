package com.osfans.mcpdict.Favorite;

import android.net.Uri;
import android.os.Bundle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Future;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.Fragment;

import com.osfans.mcpdict.MainActivity;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.UI.RefreshableFragment;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.ExcelWorkbook;

public class FavoriteFragment extends Fragment implements RefreshableFragment {
    private FavoriteAdapter adapter;
    private EditText search;
    private MemoBackup backup;
    private AlertDialog progress;
    private Future<?> scan;
    private int generation;
    private final ActivityResultLauncher<String> createFile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"),uri -> {
                if (uri != null) backup.transfer(uri,MemoBackup.EXPORT);
            });
    private final ActivityResultLauncher<String[]> selectFile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),this::chooseImport);

    private final ActivityResultLauncher<String> createExcel = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(ExcelWorkbook.MIME),uri -> backup.transfer(uri,MemoBackup.EXCEL));

    private void chooseImport(Uri uri) {
        if (uri == null) return;
        new AlertDialog.Builder(requireContext()).setTitle(R.string.favorite_import_select_mode)
                .setItems(R.array.favorite_import_modes,(dialog,mode) -> {
                    if (mode == MemoBackup.REPLACE) {
                        FavoriteDialogs.confirm(requireContext(),"確定用選定的文件覆蓋所有備忘錄和待整理？",
                                () -> backup.transfer(uri,mode));
                    } else backup.transfer(uri,mode);
                }).setNegativeButton(R.string.cancel,null).show();
    }

    private void backupState(String message) {
        if (progress != null) {
            progress.dismiss();
            progress = null;
        }
        if (message == null) return;
        if (message.isEmpty()) {
            cancelScan();
            progress = new AlertDialog.Builder(requireContext()).setMessage("正在處理檔案…")
                    .setCancelable(false).show();
            return;
        }
        backup.status.setValue(null);
        refresh();
        new AlertDialog.Builder(requireContext()).setMessage(message).setPositiveButton(R.string.ok,null).show();
    }

    private void cancelScan() {
        generation++;
        if (scan != null) scan.cancel(true);
        scan = null;
    }

    public FavoriteFragment() { super(R.layout.fragment_favorite); }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view,state);
        backup = new ViewModelProvider(requireActivity()).get(MemoBackup.class);
        backup.status.observe(getViewLifecycleOwner(),this::backupState);
        search = view.findViewById(R.id.memo_search);
        FontUtil.setTypeface(search);
        adapter = new FavoriteAdapter(false);
        ListView list = view.findViewById(android.R.id.list);
        list.setEmptyView(view.findViewById(android.R.id.empty));
        list.setAdapter(adapter);
        MainActivity activity = (MainActivity) requireActivity();
        list.setOnItemClickListener((parent, row, index, id) ->
                activity.openMemo(adapter.getItem(index).id()));
        FavoriteDialogs.onChange(search,this::filter);
        view.findViewById(R.id.memo_create).setOnClickListener(v -> activity.openMemo(null));
        view.findViewById(R.id.button_favorite_manage).setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(requireContext(),v);
            popup.inflate(R.menu.favorite);
            File legacy = new File(UserDB.getBackupPath());
            if (legacy.isFile()) popup.getMenu().add("導入舊版固定位置備份").setOnMenuItemClickListener(item -> {
                chooseImport(Uri.fromFile(legacy));
                return true;
            });
            popup.setOnMenuItemClickListener(item -> {
                int id = item.getItemId();
                if (id == R.id.menu_item_export || id == R.id.menu_item_export_excel) {
                    String date = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date());
                    if (id == R.id.menu_item_export_excel) createExcel.launch("漢字音典備忘錄_" + date + ".xlsx");
                    else createFile.launch("漢字音典備忘錄_" + date + ".db");
                } else if (id == R.id.menu_item_import) selectFile.launch(new String[]{"*/*"});
                else if (id == R.id.menu_item_clear) FavoriteDialogs.confirm(requireContext(),
                        getString(R.string.favorite_clear_confirm), () -> {
                            UserDB.clear();
                            refresh();
                        });
                else return false;
                return true;
            });
            popup.show();
        });
    }

    @Override public void onResume() {
        super.onResume();
        refresh();
    }

    @Override public void refresh() {
        if (adapter == null || getView() == null) return;
        boolean ready = getActivity() instanceof MainActivity activity && activity.isDataReady();
        getView().findViewById(R.id.memo_create).setEnabled(ready);
        getView().findViewById(R.id.button_favorite_manage).setEnabled(ready);
        if (!ready || backup.busy()) return;
        filter();
        cancelScan();
        int request = generation;
        scan = MemoUpdates.check(null,result -> {
            if (request == generation && adapter != null) adapter.setChanges(result);
        });
    }

    private void filter() {
        if (adapter != null && !backup.busy() && getActivity() instanceof MainActivity activity && activity.isDataReady())
            adapter.setNotes(UserDB.list(search.getText().toString()));
    }

    @Override public void onDestroyView() {
        cancelScan();
        if (progress != null) progress.dismiss();
        progress = null;
        adapter = null;
        search = null;
        super.onDestroyView();
    }
}
