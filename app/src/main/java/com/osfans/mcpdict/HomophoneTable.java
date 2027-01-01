package com.osfans.mcpdict;

import java.io.IOException;
import java.io.OutputStream;
import com.osfans.mcpdict.Util.ExcelWorkbook;
import com.osfans.mcpdict.Util.ExcelWorkbook.Sheet;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The dictionary and this view share the same character, reading and note records. */
public final class HomophoneTable {
    private HomophoneTable() {}

    public record Entry(String sound, String character, String note) {}
    // Display the source glyph, but look it up under the exact headword stored in langs.
    public record Run(String character, String note, String headword) {}
    public record Row(String rime, String initial, Map<String, List<Run>> tones) {
        // A heading contains just the component shared by the rows below it.
        public boolean heading() { return initial == null || rime == null; }
        public boolean initialHeading() { return rime == null; }
        public String title() { return initialHeading() ? initial : rime; }
    }

    record Parts(String rime, String initial, String tone) {}

    /** One component, matched as a whole. An asterisk isn't a SQL/FTS prefix operator. */
    record Component(boolean rime, String value) {
        static Component parse(String input) {
            String text = input.strip().replace('＊', '*');
            int star = text.indexOf('*');
            if (star < 0 || text.length() < 2 || star != text.lastIndexOf('*')
                    || (star != 0 && star != text.length() - 1)) return null;
            String key = text.replace("*", "").strip();
            if (key.isEmpty() || key.matches("[0-9]+[a-z=]?")) return null;
            return new Component(star == 0, key);
        }

        private static String normalize(String key) {
            return Normalizer.normalize(key.replace('ɡ', 'g'), Normalizer.Form.NFC);
        }

        private boolean matches(String candidate) {
            String key = normalize(candidate);
            String target = normalize(value);
            if (target.equals(key)) return true;
            if (key.indexOf('/') >= 0) {
                for (String alternative : key.split("/")) if (target.equals(alternative)) return true;
            }
            return false;
        }

        List<Row> select(List<Row> table) {
            List<Row> result = new ArrayList<>();
            Row heading = null;
            for (Row row : table) {
                if (row.heading()) {
                    heading = row;
                } else if (matches(rime ? row.rime : row.initial)) {
                    if (rime && heading != null) result.add(heading);
                    if (!rime && result.isEmpty()) result.add(new Row(null, value, Collections.emptyMap()));
                    heading = null;
                    result.add(row);
                }
            }
            return result;
        }
    }
    private static final Pattern CODE = Pattern.compile("^(.+?)([0-9]+[a-z=]?)$");
    static Parts parts(String raw, int split, boolean sourceOrder, UnaryOperator<String> source,
                       UnaryOperator<String> convert) {
        // Explicit source boundaries take precedence over inferred medial glides.
        if (split >= 0) {
            Matcher m = CODE.matcher(raw);
            String body = m.matches() ? m.group(1) : raw;
            if (split < body.codePointCount(0, body.length())) {
                int offset = body.offsetByCodePoints(0, split);
                return new Parts(body.substring(offset), offset == 0 ? "∅" : body.substring(0, offset),
                        body.equals(raw) ? "" : m.group(2));
            }
        }
        String reading = source.apply(raw);
        // Parallel spellings such as tʃɑ1/tsɑ1 share a rime and a tone in the source.
        if (reading.contains("/")) {
            Set<String> initials = new LinkedHashSet<>(), rimes = new LinkedHashSet<>(), tones = new LinkedHashSet<>();
            for (String alternative : reading.split("/")) {
                if (alternative.isEmpty()) continue;
                Parts p = analyze(alternative, convert, sourceOrder);
                initials.add(p.initial);
                rimes.add(p.rime);
                tones.add(p.tone);
            }
            if (!initials.isEmpty()) return new Parts(String.join("/", rimes), String.join("/", initials), String.join("/", tones));
        }
        return analyze(reading, convert, sourceOrder);
    }

    private static Parts analyze(String raw, UnaryOperator<String> convert, boolean sourceOrder) {
        PhoneticAnalysis a = PhoneticAnalysis.parse(raw, Collections.emptyMap(), convert, sourceOrder);
        String rime = a.dimension(1), initial = a.dimension(0), tone = a.dimension(2);
        if (rime.isEmpty()) return new Parts(raw, "∅", "");
        if (initial.isEmpty() || initial.equals("未識別")) initial = "∅";
        return new Parts(rime, initial, tone.equals("∅") ? "" : tone);
    }

    static List<Row> arrange(List<Entry> entries, int[] order, Map<String, String> forms,
                             UnaryOperator<String> source, UnaryOperator<String> convert) {
        return arrange(entries,order,forms,source,convert,Collections.emptyMap(),HomophoneOrder.DEFAULT);
    }

    static List<Row> arrange(List<Entry> entries, int[] order, Map<String, String> forms,
                             UnaryOperator<String> source, UnaryOperator<String> convert,
                             Map<String,String> toneCategories, HomophoneOrder profile) {
        if (entries.isEmpty()) return Collections.emptyList();
        boolean original = order.length != 0;
        // Read the whole inventory before filling the four medial positions.
        Map<String, Map<String, Row>> sections = new LinkedHashMap<>();
        Comparator<String> initialsOrder = original ? null : profile.initials();
        Comparator<String> tonesOrder = original ? null : profile.tones(toneCategories);
        Map<String, Parts> parsed = new HashMap<>();
        boolean[] used = new boolean[entries.size()];
        int split = -1;
        // Append any valid search rows missing from the original, without dropping unplaced □ or notes.
        for (int i = 0; i < order.length + entries.size(); i++) {
            if ((i & 255) == 0 && Thread.currentThread().isInterrupted()) return Collections.emptyList();
            int ref = i < order.length ? order[i] : i - order.length;
            if (ref < 0) {
                split = -1 - ref;
                continue;
            }
            int index = ref % entries.size();
            if (i >= order.length && used[index]) continue;
            used[index] = true;
            Entry entry = entries.get(index);
            String character = entry.character;
            int variant = ref / entries.size();
            if (variant > 0) {
                String options = forms.get(character);
                if (options != null && variant <= options.codePointCount(0, options.length())) {
                    int start = options.offsetByCodePoints(0, variant - 1);
                    character = options.substring(start, options.offsetByCodePoints(start, 1));
                }
            }
            int boundary = split;
            split = -1;
            Parts p = parsed.computeIfAbsent(entry.sound, key -> parts(key, boundary, original, source, convert));
            Map<String, Row> initials = sections.computeIfAbsent(p.rime,
                    key -> original ? new LinkedHashMap<>() : new TreeMap<>(initialsOrder));
            Row row = initials.computeIfAbsent(p.initial, key -> new Row(p.rime, key,
                    original ? new LinkedHashMap<>() : new TreeMap<>(tonesOrder)));
            row.tones.computeIfAbsent(p.tone, key -> new ArrayList<>()).add(new Run(character, entry.note, entry.character));
        }
        List<Row> rows = new ArrayList<>();
        List<String> rimes = new ArrayList<>(sections.keySet());
        if (!original) rimes.sort(profile.rimes(rimes));
        for (String rime : rimes) {
            rows.add(new Row(rime, null, Collections.emptyMap()));
            rows.addAll(sections.get(rime).values());
        }
        return rows;
    }

    public static void writeExcel(List<Row> rows, String language, OutputStream output) throws IOException {
        ExcelWorkbook.write(output,
                new Sheet("同音字表",new int[]{18,94},sheet -> {
                    sheet.row("韻母／聲母",language + "　[聲調]同音字{註釋}");
                    boolean byInitial = false;
                    for (Row row : rows) {
                        if (row.heading()) {
                            byInitial = row.initialHeading();
                            sheet.heading("#" + row.title(),"");
                            continue;
                        }
                        StringBuilder text = new StringBuilder();
                        for (Map.Entry<String,List<Run>> group : row.tones.entrySet()) {
                            if (text.length() > 0) text.append('　');
                            text.append('[').append(group.getKey()).append(']');
                            for (Run run : group.getValue()) {
                                text.append(run.character);
                                if (!run.note.isEmpty()) text.append('{').append(run.note).append('}');
                            }
                        }
                        sheet.row(byInitial ? row.rime : row.initial,text);
                    }
                }),
                new Sheet("逐字明細",new int[]{22,14,14,12,12,56},sheet -> {
                    sheet.row("語言","韻母","聲母","聲調","漢字","註釋");
                    for (Row row : rows) {
                        if (row.heading()) continue;
                        for (Map.Entry<String,List<Run>> group : row.tones.entrySet()) {
                            for (Run run : group.getValue()) {
                                sheet.row(language,row.rime,row.initial,group.getKey(),run.character,run.note);
                            }
                        }
                    }
                }));
    }
}
