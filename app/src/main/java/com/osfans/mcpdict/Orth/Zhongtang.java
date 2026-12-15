package com.osfans.mcpdict.Orth;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.R;

import java.util.function.UnaryOperator;

public class Zhongtang {
    public static final DisplayHelper displayHelper = new DisplayHelper() {
        public String displayOne(String s) {
            return Zhongtang.display(s, Pref.getToneStyles(R.string.pref_key_zt_display));
        }

        public boolean isIPA(char c) {
            return super.isIPA(c) || c == '/';
        }
    };

    public static String display(String pys, String[] list) {
        return display(pys, list, null);
    }

    static String display(String pys, String[] list, UnaryOperator<String> readingSuffix) {
        StringBuilder sb = new StringBuilder();
        String[] ss = pys.split("/");
        list = new String[] {"0"}; //force 0
        int n = list.length;
        String[] names = Pref.getStringArray(R.array.pref_entries_zt_display);
        for (String system : list) {
            int i = Integer.parseInt(system);
            String original = ss[i];
            String s = original;
            char tone = s.charAt(s.length() - 1);
            s = s.substring(0, s.length() - 1);
            s = Orthography.formatTone(s, tone + "", DB.ZT);
            sb.append(s);
            if (readingSuffix != null) sb.append(readingSuffix.apply(original));
            if (n > 1) sb.append(String.format("(%s)", names[i]));
            sb.append(" ");
        }
        return sb.toString();
    }
}
