package com.osfans.mcpdict.UI;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.SpinnerAdapter;
import androidx.appcompat.widget.AppCompatSpinner;
import com.osfans.mcpdict.custom.GroupTreePopup;
import java.util.ArrayList;
import java.util.List;

/** Keep the native selected view and its saved position. Only a confirmed path changes it. */
public final class DivisionSpinner extends AppCompatSpinner {
    public DivisionSpinner(Context context, AttributeSet attrs) {
        super(context, attrs, android.R.attr.spinnerStyle, android.widget.Spinner.MODE_DIALOG);
    }

    @Override public boolean performClick() {
        SpinnerAdapter adapter = getAdapter();
        if (adapter == null || adapter.getCount() == 0) return false;
        List<String> paths = new ArrayList<>();
        paths.add("");
        for (int i = 1; i < adapter.getCount(); i++) paths.add(adapter.getItem(i).toString());
        String selected = getSelectedItemPosition() > 0 ? getSelectedItem().toString() : "";
        GroupTreePopup.show(this, paths, selected, '－', adapter.getItem(0).toString(), path -> {
            int position = paths.indexOf(path);
            if (position >= 0 && getAdapter() == adapter) setSelection(position);
        });
        return true;
    }
}
