package com.osfans.mcpdict.Orth;

import static com.osfans.mcpdict.DB.COL_GYHZ;
import static com.osfans.mcpdict.DB.COL_HD;
import static com.osfans.mcpdict.DB.COL_HZ;
import static com.osfans.mcpdict.DB.COL_KX;
import static com.osfans.mcpdict.DB.COL_SW;
import static com.osfans.mcpdict.DB.COL_JY;

import android.text.TextUtils;

import androidx.core.text.HtmlCompat;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.R;

public abstract class DisplayHelper {
    protected static final String NULL_STRING = "-";
    private static final String PAGE_FORMAT = "(\\d+)\\.(\\d+)";
    private static final DisplayHelper SG_DISPLAY_HELPER = new DisplayHelper() {
        public String displayOne(String s) {
            return s;
        }

        public boolean isIPA(char c) {
            return c != '{';
        }
    };
    public String mLang;

    public static CharSequence getRichText(String richTextString) {
        String s = richTextString
                .replace("?", "？").replace("!", "！").replace(":", "：").replace(";", "；").replace("~", "～")
                .replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
                // .replaceAll("\\*\\*\\*(.+?)\\*\\*\\*", "<font color='red'>$1</font>")
                .replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>")
                .replaceAll("\\*(.+?)\\*", "<i>$1</i>")
                .replaceAll("`(.+?)`", "<span style='color: #808080;'>$1</span>");
        s = s.replace("〚", "<span style='color: #808080;'><small><small>〔").replace("〛","〕</small></small></span>").replaceAll("\\{([聲韻切])\\}", "<small>$1</small>").replace("{", "<small><small>").replace("}", "</small></small>");
        return s;
    }

    public static String formatJS(String hz, String s) {
        if (TextUtils.isEmpty(s)) return "";
        return s.replace("*" + hz + "*", "～").replace("  ", "　").replace(" ", "").replace("　", " ").replace("?", "？").replace("!", "！").replace(",", "，").replace(":", "：").replace(";", "；").replace("~", "～");
    }

    public static String formatZS(String hz, String s) {
        return String.format("<small><small>%s</small></small>", formatJS(hz, s));
    }
    
    public static CharSequence formatPopUp(String hz, int i, String s) {
        if (TextUtils.isEmpty(s)) return "";
        if (i != COL_HZ) s = formatJS(hz, s);
        if (i == COL_SW) s = Pref.getString(R.string.book_format, DB.getLanguageByLabel(DB.getColumn(i))) + s.replace("{", "<small>").replace("}", "</small>");
        else if (i == COL_JY) s = Pref.getString(R.string.book_format, DB.getLanguageByLabel(DB.getColumn(i))) + "\n" + (s.replaceAll("(?m)^(.)(.)(.)。(.+)\n", "〔$1<small>卷$2</small>$3<small>韻</small>$4<small>切</small>〕").replaceAll("\\((.*?)\\)", "<del>$1</del>").replaceAll("\\[(.*?)\\]", "<u>$1</u>").replace("聲<small>切</small>", "聲"));
        else if (i == COL_KX) s = s.replaceAll(PAGE_FORMAT, "<a href=https://www.kangxizidian.com/v1/index.php?page=$1>第$1頁</a>第$2字");
        else if (i == COL_GYHZ) s = Pref.getString(R.string.book_format, DB.getLanguageByLabel(DB.getColumn(i))) + s.replaceFirst(PAGE_FORMAT, "第$1頁第$2字");
        else if (i == COL_HD) s = Pref.getString(R.string.book_format, DB.getLanguageByLabel(DB.getColumn(i))) + s.replaceAll(PAGE_FORMAT + "\n", "<a href=https://homeinmists.ilotus.org/hd/png/$1.png>第$1頁</a>第$2字\n").replace("lv", "lü").replace("nv", "nü");
        String[] fs = (s + "\n").split("\n", 2);
        String text = String.format("<p><big><big><big>%s</big></big></big> %s</p><br><p>%s</p>", hz, fs[0], fs[1].replace("\n", "<br>"));
        return HtmlCompat.fromHtml(text, HtmlCompat.FROM_HTML_MODE_COMPACT);
    }

    public static CharSequence formatIPA(String lang, String s) {
        if (TextUtils.isEmpty(s)) return "";
        return switch (lang) {
            case DB.HK -> Cantonese.displayHelper.displayRich(s, lang);
            case DB.KOR -> Korean.displayHelper.displayRich(s, lang);
            case DB.VI -> Vietnamese.displayHelper.display(s, lang);
            case DB.BA -> BaiSha.displayHelper.display(s, lang);

            case DB.SG -> SG_DISPLAY_HELPER.displayRich(s, lang);
            case DB.GY -> MiddleChinese.displayHelper.displayRich(s, lang);
            case DB.ZT -> Zhongtang.displayHelper.displayRich(s, lang);
            case DB.ZYYY -> ZhongyuanYinyun.displayHelper.displayRich(s, lang);
            case DB.DGY -> Dungan.displayHelper.displayRich(s, lang);
            case DB.CMN, DB.CMN_TW -> Mandarin.displayHelper.displayRich(s, lang);
            case DB.TW -> Minnan.displayHelper.displayRich(s, lang);
            case DB.JA_GO, DB.JA_KAN, DB.JA_TOU, DB.JA_KAN_YOU, DB.JA_UNCLASSIFIED -> Japanese.displayHelper.displayRich(s, lang);
            default -> Tones.displayHelper.displayRich(s, lang);
        };
    }

    /** Attach each action to the IPA scheme it plays while keeping the normal formatting. */
    public static CharSequence formatHistoricalIPA(String lang, String raw,
                                                    java.util.function.UnaryOperator<String> readingSuffix) {
        DisplayHelper original = switch (lang) {
            case DB.GY -> MiddleChinese.displayHelper;
            case DB.ZT -> Zhongtang.displayHelper;
            case DB.ZYYY -> ZhongyuanYinyun.displayHelper;
            default -> throw new IllegalArgumentException(lang);
        };
        return new DisplayHelper() {
            @Override public String displayOne(String source) {
                return switch (lang) {
                    case DB.GY -> MiddleChinese.display(source, Pref.getToneStylesIndex(R.string.pref_key_mc_display), readingSuffix);
                    case DB.ZT -> Zhongtang.display(source, Pref.getToneStyles(R.string.pref_key_zt_display), readingSuffix);
                    default -> ZhongyuanYinyun.display(source, Pref.getToneStyles(R.string.pref_key_zyyy_display), readingSuffix);
                };
            }

            @Override public boolean isIPA(char c) {
                return original.isIPA(c);
            }
        }.displayRich(raw, lang);
    }

    public static CharSequence getIPA(String lang, String s) {
        return HtmlCompat.fromHtml(formatIPA(lang, s).toString(), HtmlCompat.FROM_HTML_MODE_LEGACY).toString();
    }

    /** Source fields containing parallel transcriptions need one stable IPA representation. */
    public static String getAnalysisSource(String lang, String raw) {
        if (raw.isEmpty()) return raw;
        if (lang.equals(DB.VI)) {
            char marker = raw.charAt(raw.length() - 1);
            boolean marked = "frxsj".indexOf(marker) >= 0;
            String base = marked ? raw.substring(0, raw.length() - 1) : raw;
            boolean entering = base.endsWith("p") || base.endsWith("t") || base.endsWith("c") || base.endsWith("ch");
            int tone = entering ? (marker == 's' ? 7 : 8) : "_frxsj".indexOf(marked ? marker : '_') + 1;
            return base + tone;
        }
        if (lang.equals(DB.HK) && raw.matches(".+[ptk][136]")) {
            char code = raw.charAt(raw.length() - 1);
            return raw.substring(0, raw.length() - 1) + (code == '1' ? '7' : code == '3' ? '8' : '9');
        }
        String[] fields = raw.split("/", -1);
        if (lang.equals(DB.GY) && fields.length > 18 && !fields[18].isEmpty()) {
            // Pan Wuyun 2023 is the first IPA entry in the app's default selection.
            String[] systems = Pref.getStringArray(R.array.pref_values_mc_display);
            for (int i = 0; i < systems.length && i < fields.length; i++) {
                if (systems[i].equals("109") && !fields[i].isEmpty()) {
                    char category = fields[18].charAt(fields[18].length() - 1);
                    int tone = "平上去入".indexOf(category) + 1;
                    return fields[i] + (tone == 0 ? "" : tone);
                }
            }
        }
        if (lang.equals(DB.ZYYY) && fields.length > 4) return fields[4];
        if ((lang.equals(DB.ZT) || lang.equals(DB.DGY)) && fields.length > 1) return fields[0];
        return raw;
    }

    /** Convert only the tone-free source body, with no user display preferences. */
    public static String getAnalysisIPA(String lang, String body) {
        if (TextUtils.isEmpty(body)) return "";
        return Orthography.withoutToneFormatting(() -> {
            String ipa = switch (lang) {
                case DB.CMN, DB.CMN_TW -> Mandarin.display(body, Mandarin.IPA);
                case DB.HK -> Cantonese.display(body, Cantonese.IPA);
                case DB.TW -> Minnan.display(body, 0);
                case DB.KOR -> Korean.display(body, Korean.IPA);
                case DB.VI -> Vietnamese.display(body, Vietnamese.IPA);
                case DB.JA_GO, DB.JA_KAN, DB.JA_TOU, DB.JA_KAN_YOU, DB.JA_UNCLASSIFIED -> Japanese.display(body, Japanese.IPA);
                default -> body;
            };
            return TextUtils.isEmpty(ipa) ? body : ipa.trim();
        });
    }

    public boolean isIPA(char c) {
        if (HanZi.isHz(c)) return false;
        if (c == '_' || c == '*' || c == '`') return false;
        int type = Character.getType(c);
        return Character.isLetterOrDigit(c)
                || type == Character.NON_SPACING_MARK
                || type == Character.MODIFIER_SYMBOL
                || type == Character.OTHER_NUMBER;
    }

    public String display(String s) {
        if (s == null) return NULL_STRING;
        // Find all regions of [a-z0-9]+ in s, and apply display helper to each of them
        StringBuilder sb = new StringBuilder();
        int L = s.length(), p = 0;
        String js;
        while (p < L) {
            int q = p;
            while (q < L && isIPA(s.charAt(q))) q++;
            if (q > p) {
                String t1 = s.substring(p, q);
                String t2 = displayOne(t1);
                sb.append(TextUtils.isEmpty(t2) ? t1 : t2);
                p = q;
            }
            while (p < L && !isIPA(s.charAt(p))) {
                p++; //
            }
            js = s.substring(q, p);
            sb.append(js);
        }
        // Add spaces as hints for line wrapping
        s = sb.toString().replace("\t", " ").replace(",", " ").replace("  ", " ")
                .replace("(", " (")
                .replace("]", "] ")
                .trim();
        return s;
    }

    public String display(String s, String lang) {
        mLang = lang;
        return display(s);
    }

    public CharSequence displayRich(String s, String lang) {
        return getRichText(display(s, lang));
    }

    public String getLang() {
        return mLang;
    }

    public abstract String displayOne(String s);
}
