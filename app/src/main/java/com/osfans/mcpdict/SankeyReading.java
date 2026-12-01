package com.osfans.mcpdict;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Groups readings independently of the application's tone display style. */
final class SankeyReading {
    private static final Pattern NOTE = Pattern.compile("\\{[^}]*\\}|〚[^〛]*〛|\\([^)]*\\)");
    private static final Pattern SYLLABLE_SEPARATOR = Pattern.compile("[\\s\\p{Z}·‧.]+|(?<=[\\p{L}\\p{M}\\p{N}])-+(?=\\p{L})");

    private SankeyReading() {}

    static List<String> syllables(String reading) {
        String phonetic = NOTE.matcher(reading).replaceAll("").trim();
        List<String> result = new ArrayList<>();
        for (String part : SYLLABLE_SEPARATOR.split(phonetic)) {
            String syllable = part.replaceAll("^[*`]+|[*`+?@]+$", "");
            // Older Android Unicode tables may not know the extended IPA letters.
            if (syllable.codePoints().anyMatch(cp -> Character.isLetter(cp)
                    || PhoneticParts.isVowelSymbol(cp))) result.add(syllable);
        }
        return result;
    }

}
