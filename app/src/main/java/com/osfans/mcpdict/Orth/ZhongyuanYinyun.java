package com.osfans.mcpdict.Orth;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.R;

import java.util.function.UnaryOperator;

public class ZhongyuanYinyun {
    public static final DisplayHelper displayHelper = new DisplayHelper() {
        public String displayOne(String s) {
            return ZhongyuanYinyun.display(s, Pref.getToneStyles(R.string.pref_key_zyyy_display));
        }

        public boolean isIPA(char c) {
            return super.isIPA(c) || c == '/' || c == '(' || c == ')';
        }
    };

    public static String display(String pys, String[] list) {
        return display(pys, list, null);
    }

    static String display(String pys, String[] list, UnaryOperator<String> readingSuffix) {
        StringBuilder sb = new StringBuilder();
        String[] ss = pys.split("/");
        int n = list.length;
        String[] names = Pref.getStringArray(R.array.pref_entries_zyyy_display);
        for (String system : list) {
            int i = Integer.parseInt(system);
            String original = ss[i];
            String s = original;
            char tone = s.charAt(s.length() - 1);
            s = s.substring(0, s.length() - 1);
            s = Orthography.formatTone(s, tone + "", DB.ZYYY);
            sb.append(s);
            if (readingSuffix != null) sb.append(readingSuffix.apply(original));
            String name = names[i].replace("（", "{").replace("）", "}");
            if (n > 1) sb.append(String.format("(%s)", name));
            sb.append(" ");
        }
        return sb.toString();
    }
}
