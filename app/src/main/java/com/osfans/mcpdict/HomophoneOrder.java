package com.osfans.mcpdict;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Fallback for tables without a source sequence. Only sort keys are normalized. */
final class HomophoneOrder {
    // Optional, per-label exceptions from res/values/homophone_order.xml.
    // The map keys remain the displayed symbols; indices only affect sorting.
    private final Map<String,Integer> onsetPriority = new HashMap<>();
    private final Map<String,Integer> tonePriority = new HashMap<>();
    private final Map<String,Rime> rimeSlots = new HashMap<>();
    static final HomophoneOrder DEFAULT = new HomophoneOrder();

    private HomophoneOrder() {}

    static HomophoneOrder forLabel(String label, String[] rules) {
        if (rules.length == 0) return DEFAULT;
        HomophoneOrder profile = new HomophoneOrder();
        for (String rule : rules) {
            String[] fields = rule.split("\\|",3);
            if (fields.length != 3 || !fields[0].trim().equals(label)) continue;
            String[] items = fields[2].trim().split("\\s+");
            switch (fields[1].trim()) {
                case "聲母" -> addPriority(profile.onsetPriority,items);
                case "聲調" -> addPriority(profile.tonePriority,items);
                case "韻母" -> profile.addFamily(items);
            }
        }
        return profile;
    }

    private static void addPriority(Map<String,Integer> priority, String[] items) {
        for (String item : items) if (!item.isEmpty()) priority.putIfAbsent(item,priority.size());
    }

    private void addFamily(String[] items) {
        if (items.length != 4 || items[0].equals("-")) return;
        Rime anchor = rimeKey(items[0]);
        // An override must not move a nasal coda into the stops (or vice versa).
        for (String item : items) if (!item.equals("-") && rimeKey(item).group != anchor.group) return;
        for (int i = 0; i < items.length; i++)
            if (!items[i].equals("-")) rimeSlots.put(items[i],anchor.withMedial(i));
    }

    private static Comparator<String> prioritize(Map<String,Integer> priority, Comparator<String> fallback) {
        if (priority.isEmpty()) return fallback;
        return Comparator.comparingInt((String key) -> priority.getOrDefault(key,Integer.MAX_VALUE))
                .thenComparing(fallback);
    }

    // Keep each place series together, with aspirated and voiced counterparts nearby.
    private static final String[] INITIALS = (
            "p pʰ b ɓ m ɸ β pf pfʰ bv f v ʋ " +
            "t tʰ d ɗ n l ɬ ɮ ɾ r tθ tθʰ dð θ ð " +
            "ts tsʰ dz s z tʃ tʃʰ dʒ ʃ ʒ " +
            "ʈ ʈʰ ɖ tʂ tʂʰ dʐ ɳ ʂ ʐ ɻ ɹ ɭ " +
            "tɕ tɕʰ dʑ ȵ ɲ ɕ ʑ ȶ ȶʰ ȡ c cʰ ɟ ç ʝ " +
            "k kʰ ɡ ŋ x ɣ kʷ kʷʰ ɡʷ ŋʷ xʷ " +
            "q qʰ ɢ ɴ χ ʁ h ɦ ʔ j w ɥ ɰ").split(" ");
    private static final String CODAS = "mnɲŋɴptckqʔ";
    private static final String SYLLABIC = "mnȵɲɳŋɴlɭrɹɻʋvβzʐʑʒɣʁ";
    private static final Pattern MARKS = Pattern.compile("[\\p{M}ːˑⁿˀʼ]");
    private static final Pattern RIME_MARKS = Pattern.compile(MARKS.pattern() + "|[ˠᵝᶽᶹʷʲ˞ʰ~]");
    private static final Pattern PRENASAL = Pattern.compile("^(?:[ᵐᶮᵑ]|m(?=[pb])|n(?=[td])|ŋ(?=[kɡ]))(?=.)");

    // Compute once per distinct symbol per table. Keep the literal key as the final
    // comparison: two readings with equal sort keys must never share a TreeMap entry.
    private static <T> Comparator<String> cached(Function<String,T> key, Comparator<T> order) {
        Map<String,T> keys = new HashMap<>();
        return Comparator.comparing((String s) -> keys.computeIfAbsent(s,key),order)
                .thenComparing(Comparator.naturalOrder());
    }

    private static String first(String value) {
        int slash = value.indexOf('/'), dot = value.indexOf('·');
        int end = slash < 0 ? value.length() : slash;
        if (dot >= 0) end = Math.min(end,dot);
        return value.substring(0,end).trim();
    }

    Comparator<String> initials() {
        return prioritize(onsetPriority,cached(HomophoneOrder::initialRank, Integer::compare));
    }

    private static int initialRank(String value) {
        String spelling = first(value).replace('g','ɡ');
        if (spelling.isEmpty() || spelling.equals("∅")) return Integer.MAX_VALUE;
        // Keep prenasalized and preglottalized stops/sonorants beside their base.
        String plain = MARKS.matcher(spelling).replaceAll("");
        String baseSpelling = PRENASAL.matcher(plain).replaceFirst("");
        boolean prefixed = !baseSpelling.equals(plain) || spelling.startsWith("ⁿ");
        String initial = baseSpelling
                .replace("ʦ","ts").replace("ʣ","dz")
                .replace("ʧ","tʃ").replace("ʤ","dʒ").replace("ʨ","tɕ")
                .replace("ʥ","dʑ").replace("kʰʷ","kʷʰ");
        if (initial.startsWith("ʔ") && initial.length() > 1 && "mnȵɲŋlv".indexOf(initial.charAt(1)) >= 0) {
            initial = initial.substring(1);
            prefixed = true;
        }
        int rank = INITIALS.length, length = 0;
        for (int i = 0; i < INITIALS.length; i++) {
            String base = INITIALS[i];
            if (initial.startsWith(base) && base.length() > length) {
                rank = i;
                length = base.length();
            }
        }
        return 2 * rank + (prefixed ? 1 : 0);
    }

    // The group includes the coda. Compare the entire nucleus before the four
    // medial positions, so another family can never split a / ia / ua / ya.
    private record Rime(int group, int vowel, String core, boolean nasal, int length, int medial) {
        Rime withMedial(int slot) { return new Rime(group, vowel, core, nasal, length, slot); }
    }
    // Both oral and nasalized open rimes have a simple series, then i/u/y/other tails.
    // A consonantal coda always takes precedence over nasalization.
    private static final int OPEN = 0, END_I = 1, END_U = 2, END_Y = 3, OTHER_GLIDE = 4,
            NASALIZED = OTHER_GLIDE + 1, CLOSED = NASALIZED * 2,
            SYLLABIC_GROUP = CLOSED + CODAS.length(), OTHER = SYLLABIC_GROUP + 1;

    Comparator<String> rimes(Collection<String> inventory) {
        Map<String,Rime> keys = new HashMap<>();
        for (String rime : inventory) keys.put(rime,rimeKey(rime));
        Set<Rime> present = new HashSet<>(keys.values());
        // In tables that also list ɪ̃, uɪ̃ can occupy its 合口 slot. Do not
        // reinterpret ordinary iu/ui or an isolated offglide with no such row.
        for (Map.Entry<String,Rime> entry : keys.entrySet()) {
            Rime key = entry.getValue();
            if (key.group <= NASALIZED || key.group >= CLOSED || key.medial != 0) continue;
            String label = Normalizer.normalize(first(entry.getKey()),Normalizer.Form.NFD);
            if (label.length() < 2 || "iuy".indexOf(label.charAt(0)) < 0
                    || "ɪʊʏʉ".indexOf(label.charAt(1)) < 0) continue;
            Rime base = rimeKey(label.substring(1));
            if (base.group == NASALIZED && present.contains(base))
                entry.setValue(base.withMedial(medial(label.charAt(0))));
        }
        // Only fill missing positions in this dialect. An attested iən and a
        // separate in must keep their own positions. No transcription changes.
        Map<Rime,Rime> positions = new HashMap<>();
        for (char coda : new char[]{'n','ŋ'}) {
            Rime base = rimeKey("ə" + coda);
            if (!present.contains(base)) continue;
            for (int slot = 1; slot <= 3; slot++) {
                Rime high = rimeKey(String.valueOf("iuy".charAt(slot-1)) + coda);
                Rime target = base.withMedial(slot);
                if (!present.contains(high) || present.contains(target)) continue;
                // Do not split a family such as uŋ / iuŋ.
                if (present.contains(high.withMedial(1)) || present.contains(high.withMedial(2))
                        || present.contains(high.withMedial(3))) continue;
                positions.put(high,target);
            }
        }
        return Comparator.comparing((String s) -> {
            Rime key = keys.computeIfAbsent(s,HomophoneOrder::rimeKey);
            return rimeSlots.getOrDefault(s,positions.getOrDefault(key,key));
        }, Comparator.comparingInt(Rime::group).thenComparingInt(Rime::vowel)
                .thenComparing(Rime::core).thenComparing(Rime::nasal)
                .thenComparingInt(Rime::length).thenComparingInt(Rime::medial))
                .thenComparing(Comparator.naturalOrder());
    }

    private static int medial(int c) {
        return switch (c) {
            case 'i', 'j', 'ɪ' -> END_I;
            case 'u', 'w', 'ʊ', 'ɰ' -> END_U;
            case 'y', 'ɥ', 'ʏ', 'ʉ' -> END_Y;
            default -> 0;
        };
    }

    private static String sortBody(String raw) {
        StringBuilder body = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length();) {
            int c = raw.codePointAt(i);
            int base = PhoneticParts.vowelBase(c);
            i += Character.charCount(c);
            // In ⁱi or iᵘɔ, do not mistake a reduced high vowel for the nucleus.
            if (base != c && medial(base) != 0 && i < raw.length()
                    && (raw.codePointAt(i) == base || (body.length()==1 && medial(body.charAt(0)) != 0
                    && PhoneticParts.isVowelSymbol(raw.codePointAt(i))))) continue;
            body.appendCodePoint(base);
        }
        return body.toString();
    }

    private static Rime rimeKey(String value) {
        String nfd = Normalizer.normalize(first(value),Normalizer.Form.NFD);
        boolean nasal = nfd.indexOf('\u0303') >= 0 || nfd.indexOf('ⁿ') >= 0;
        int length = nfd.indexOf('ː') >= 0 ? 1 : nfd.indexOf('ˑ') >= 0 ? 2 : 0;
        String raw = RIME_MARKS.matcher(nfd).replaceAll("");
        if (raw.isEmpty()) return new Rime(OTHER,0,"",nasal,length,0);
        boolean syllabicMark = nfd.indexOf('\u0329') >= 0 || nfd.indexOf('\u030d') >= 0;
        // In ᶶm̩ and ᶷm̩ the written nucleus is m̩, not a vowel followed by -m.
        if (syllabicMark && PhoneticParts.vowelBase(raw.codePointAt(0)) != raw.codePointAt(0)) {
            int next = raw.offsetByCodePoints(0,1);
            if (next < raw.length() && SYLLABIC.indexOf(raw.codePointAt(next)) >= 0)
                raw = raw.substring(next);
        }
        String body = sortBody(raw).replace('ᵐ','m').replace('ᵑ','ŋ').replace('ᶮ','ɲ');
        if (body.endsWith("ng")) body = body.substring(0,body.length()-2) + "ŋ";
        int syllabic = SYLLABIC.indexOf(body.charAt(0));
        int extraMedial = 0;
        if (syllabic >= 0) {
            // Keep forms such as ʒ̍ʷæ̃ beside the æ̃ family, following the four usual slots.
            if (syllabicMark && body.length() > 1 && PhoneticParts.isVowelSymbol(body.codePointAt(1))) {
                body = body.substring(1);
                extraMedial = 4;
            } else if (body.length() == 1 || syllabicMark || body.substring(1).equals("ʔ")) {
                return new Rime(SYLLABIC_GROUP,syllabic,body,nasal,length,0);
            }
        }

        // Retain the family of rhotacized spellings such as ianr and uanr.
        if (body.length() > 1 && "rɹ".indexOf(body.charAt(body.length()-1)) >= 0)
            body = body.substring(0,body.length()-1);
        int group = nasal ? NASALIZED : OPEN;
        int coda = CODAS.indexOf(body.charAt(body.length()-1));
        if (coda >= 0 && body.length() > 1) {
            group = CLOSED + coda;
            body = body.substring(0,body.length()-1);
        }

        // Place compound medial spellings (jia, jyɔ) next to ia, yɔ.
        if (body.length() >= 2 && "jwɥɰ".indexOf(body.charAt(0)) >= 0
                && medial(body.charAt(1)) != 0 && (medial(body.charAt(0)) == medial(body.charAt(1))
                || (body.length() > 2 && PhoneticParts.isVowelSymbol(body.codePointAt(2)))))
            body = body.substring(1);

        // Preserve less common double medials (e.g. 陽山 uiᵄŋ) as a separate
        // position within the same nucleus, after the usual four slots.
        if (body.length() >= 3 && medial(body.charAt(0)) != 0 && medial(body.charAt(1)) != 0
                && PhoneticParts.isVowelSymbol(body.codePointAt(2)) && medial(body.codePointAt(2)) == 0) {
            body = body.substring(2);
            extraMedial = 4;
        }
        int glide = 0;
        if (body.length() > 1 && PhoneticParts.isVowelSymbol(body.codePointAt(1))) {
            char start = body.charAt(0);
            if (group >= CLOSED || body.length() > 2 || medial(body.charAt(1)) == 0
                    || "jwɥɰ".indexOf(start) >= 0)
                glide = medial(start);
        }
        String core = glide == 0 ? body : body.substring(1);
        int first = core.codePointAt(0);
        int vowel = PhoneticParts.VOWELS.indexOf(first);
        if (vowel < 0) return new Rime(OTHER,0,body,nasal,length,0);
        if (group < CLOSED && core.length() > Character.charCount(first)) {
            int tail = medial(core.codePointBefore(core.length()));
            group += tail == 0 ? OTHER_GLIDE : tail;
            if (tail != 0) core = core.substring(0,core.length()-1);
        }
        // Start each offglide or consonant series with a, keeping medial variants together.
        if (group != OPEN && group != NASALIZED && vowel < PhoneticParts.VOWELS.indexOf('a'))
            vowel += PhoneticParts.VOWELS.length();
        // A nasal mark belongs to the whole family, never to the literal sort string:
        // aʔ iaʔ uaʔ | ãʔ iãʔ | ãiʔ | auʔ iauʔ | ãuʔ iãuʔ.
        return new Rime(group,vowel,core,nasal,length,extraMedial == 0 ? glide : extraMedial);
    }

    private record Tone(int number, String suffix) {}

    Comparator<String> tones(Map<String,String> categories) {
        // The source key can differ from the eight-category code (e.g. 4 → 2).
        // Never sort by pitch or use a display setting to identify a tone.
        return prioritize(tonePriority,cached(value -> {
            String code = first(value);
            String category = categories.getOrDefault(code,code);
            if (category.isEmpty() || category.equals("/")) category = code;
            return toneKey(category);
        }, Comparator.comparingInt(Tone::number).thenComparing(Tone::suffix)));
    }

    private static Tone toneKey(String value) {
        String tone = Normalizer.normalize(value,Normalizer.Form.NFKC);
        if (tone.isEmpty() || tone.equals("∅")) return new Tone(Integer.MAX_VALUE,"");
        int n = 0, number = 0;
        while (n < tone.length() && n < 6 && tone.charAt(n) >= '0' && tone.charAt(n) <= '9') {
            number = number * 10 + tone.charAt(n++) - '0';
        }
        if (n == 0) return new Tone(Integer.MAX_VALUE-2,tone);
        return new Tone(number == 0 ? Integer.MAX_VALUE-1 : number,tone.substring(n));
    }
}
