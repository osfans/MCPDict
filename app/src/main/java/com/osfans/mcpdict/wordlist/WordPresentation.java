package com.osfans.mcpdict.wordlist;

/** Plain-text result formatting shared by both display modes. */
public final class WordPresentation {
    private WordPresentation() {}

    public static String format(String word, String ipa, String note, boolean byLanguage) {
        return format(word,ipa,note,"",byLanguage,false);
    }

    public static String format(String word, String ipa, String note, String spelling,
            boolean byLanguage, boolean showSpelling) {
        return format(word,ipa,note,"",spelling,byLanguage,showSpelling);
    }

    public static String format(String word, String ipa, String definition, String remark, String spelling,
            boolean byLanguage, boolean showSpelling) {
        StringBuilder result = new StringBuilder();
        if (byLanguage) append(result, word);
        String pronunciation = ipa == null ? "" : ipa.trim();
        if (!pronunciation.isEmpty()) {
            if (!(pronunciation.startsWith("/") && pronunciation.endsWith("/"))) {
                pronunciation = "/" + pronunciation + "/";
            }
            append(result, pronunciation);
        }
        if (showSpelling && spelling != null && !spelling.trim().isEmpty()) {
            append(result, "〔" + spelling.trim() + "〕");
        }
        // Keep explanations inline; only the available screen width wraps the text.
        String meaning = line(definition);
        String note = line(remark);
        if (!note.isEmpty()) {
            if (note.startsWith("（") && note.endsWith("）")) meaning += note;
            else meaning += "（" + note + "）";
        }
        append(result, meaning);
        return result.toString();
    }

    private static String line(String text) {
        return text == null ? "" : text.trim().replaceAll("[\\r\\n]+", " ");
    }

    private static void append(StringBuilder result, String value) {
        if (value == null || value.trim().isEmpty()) return;
        if (result.length() > 0) result.append(' ');
        result.append(value.trim());
    }
}
