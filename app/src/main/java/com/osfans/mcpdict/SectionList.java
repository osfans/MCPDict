package com.osfans.mcpdict;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import com.osfans.mcpdict.Util.FontUtil;

/** Common list used by the tools and games menus. */
final class SectionList {
    private SectionList() {}

    static ListView create(Context context, String... names) {
        ListView list = new ListView(context);
        int minHeight = Math.round(54 * context.getResources().getDisplayMetrics().density);
        list.setAdapter(new ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, names) {
            @Override public View getView(int position, View convert, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, convert, parent);
                FontUtil.setTypeface(row);
                row.setTextSize(17);
                row.setMinimumHeight(minHeight);
                return row;
            }
        });
        return list;
    }
}
