package com.osfans.mcpdict;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Immutable analysis keys. Formatted display text never enters this class. */
public record PhoneticAnalysis(List<String> values) {
    private static final Pattern TONE_CODE = Pattern.compile("^(.+?)([0-9]{1,2}[a-z=]?)$");

    public PhoneticAnalysis { values = Collections.unmodifiableList(new ArrayList<>(values)); }

    public record Tone(String value, String name) {
        String label(String code) {
            String pitch = value == null || value.equals("/") ? "" : value.trim();
            String category = name == null || name.equals("/") ? "" : name.trim();
            String text = (pitch + " " + category).trim();
            return text.isEmpty() ? code : text + "（" + code + "）";
        }
    }

    public static PhoneticAnalysis parse(String raw, Map<String, Tone> tones,
                                         UnaryOperator<String> segmentConverter) {
        return parse(raw,tones,segmentConverter,false);
    }

    static PhoneticAnalysis parse(String raw, Map<String, Tone> tones,
                                  UnaryOperator<String> segmentConverter, boolean sourceOrder) {
        List<List<String>> dimensions = new ArrayList<>();
        for (int i = 0; i < 5; i++) dimensions.add(new ArrayList<>());
        for (String syllable : SankeyReading.syllables(raw)) {
            Matcher matcher = TONE_CODE.matcher(syllable);
            String body, code;
            if (matcher.matches() && !Character.isDigit(syllable.charAt(0))) {
                body = matcher.group(1);
                code = matcher.group(2);
            } else {
                // Also accept source tables which already contain IPA tone marks.
                PhoneticParts source = PhoneticParts.parse(syllable);
                body = source.toneless;
                code = source.tone;
            }
            String converted = segmentConverter.apply(body);
            if (converted == null || converted.isBlank()) converted = body;
            converted = Normalizer.normalize(converted.trim(), Normalizer.Form.NFC);
            Tone definition = tones.get(code);
            String tone = definition == null ? code : definition.label(code);
            String full = converted + (code.equals("∅") ? "" : code);
            PhoneticParts parts = PhoneticParts.fromSegments(converted, tone, full, sourceOrder);
            for (int i = 0; i < 5; i++) dimensions.get(i).add(parts.dimension(i));
        }
        List<String> values = new ArrayList<>();
        for (List<String> dimension : dimensions) values.add(String.join(" · ", dimension));
        return new PhoneticAnalysis(values);
    }

    public String dimension(int index) { return values.get(index); }
}
