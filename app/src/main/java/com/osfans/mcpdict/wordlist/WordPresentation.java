package com.osfans.mcpdict.wordlist;

/** Plain-text result formatting shared by both display modes. */
public final class WordPresentation {
    private WordPresentation() {}

    public static String format(String word, String ipa, String note, boolean byLanguage) {
        return format(word,ipa,note,"",byLanguage,false);
    }

    public static String format(String word, String ipa, String note, String spelling,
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
        append(result, note == null ? null : note.replaceAll("[\\r\\n]+", " "));
        return result.toString();
    }

    private static void append(StringBuilder result, String value) {
        if (value == null || value.trim().isEmpty()) return;
        if (result.length() > 0) result.append(' ');
        result.append(value.trim());
    }
}
