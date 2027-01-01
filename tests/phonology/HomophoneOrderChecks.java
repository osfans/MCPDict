package com.osfans.mcpdict;

import com.osfans.mcpdict.HomophoneTable.Entry;
import com.osfans.mcpdict.HomophoneTable.Row;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.UnaryOperator;

public class HomophoneOrderChecks {
    private static final HomophoneOrder DEFAULT = HomophoneOrder.DEFAULT;
    private static int passed;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }

    private static void order(Comparator<String> comparator, String expected) {
        List<String> values = Arrays.asList(expected.split(" "));
        Collections.reverse(values);
        values.sort(comparator);
        check(expected.equals(String.join(" ",values)), values.toString());
    }

    private static void inventory(String expected) {
        List<String> rimes = Arrays.asList(expected.split(" "));
        order(DEFAULT.rimes(rimes),expected);
    }

    private static List<Row> table(List<Entry> entries, int... order) {
        return HomophoneTable.arrange(entries,order,Collections.emptyMap(),
                UnaryOperator.identity(),UnaryOperator.identity());
    }

    private static List<String> headings(List<Row> rows) {
        List<String> titles = new ArrayList<>();
        for (Row row : rows) if (row.heading()) titles.add(row.title());
        return titles;
    }

    public static void main(String[] args) {
        order(DEFAULT.initials(),"p pʰ b m f v t tʰ d n l ts tsʰ dz s z tʂ tʂʰ ʂ ʐ tɕ tɕʰ ȵ ɕ k kʰ ɡ ŋ x h ∅");
        order(DEFAULT.rimes(Collections.emptyList()),"ɿ ʅ i u y a ia ua ya o io uo ai uai ei uei au iau ou iou ã iã am an ian uan yan aŋ ap at ak aʔ m̩ n̩ ŋ̍");
        order(DEFAULT.rimes(Collections.emptyList()),"a ja wa ɥa iŋ uŋ yŋ");
        order(DEFAULT.rimes(Collections.emptyList()),"i iᶽ u uˠ uᵝ y yᶽ a ia jia ua ya ai iai jiai uai");
        order(DEFAULT.tones(Collections.emptyMap()),"1 1a 1b 2 3 4 5 6 7 7a 7b 8 9 10 11 0");
        order(DEFAULT.tones(Collections.emptyMap()),"5 7a 8 0 ∅");
        order(DEFAULT.initials(),"p pʰ b mb ᵐb m ʔm f d nd n ʔn ɡ ŋɡ ᵑɡ ŋ h ɦ ʔ ∅");
        inventory("a ia ua ya aː iaː uaː yaː ɑ iɑ uɑ yɑ ɛ iɛ uɛ yɛ");
        inventory("a ia ja ua wa ya ɥa ai iai uai yai au iau uau yau ã iã uã yã");
        inventory("am iam uam yam an ian uan yan aɲ iaɲ aŋ iaŋ uaŋ yaŋ aɴ ap iap uap yap at iat uat yat ac ak iak uak yak aq aʔ iaʔ uaʔ yaʔ");
        inventory("an ian uan yan ən in uən yn iɛn yɛn aŋ iaŋ uaŋ əŋ iŋ uəŋ yŋ oŋ ioŋ uŋ");
        inventory("ən iən uən yən en in un yn əŋ iəŋ uəŋ yəŋ iŋ uŋ yŋ");
        inventory("ən in un yn ɛn əŋ iŋ yŋ oŋ uŋ iuŋ");
        inventory("an ian ianr uan uanr yan aŋ iaŋ uaŋ yaŋ at iat ak iak");
        inventory("a ⁱa ᵘa ʸa aᵐ an ang aᵑ iaŋ ap at ak aʔ");
        order(DEFAULT.tones(Map.of("4","2","2","3","5","4","3","5","0","9","9","8")),
                "1a 1b 4 2 5 3 6 7a 7b 9 0 ∅");
        order(DEFAULT.tones(Map.of("1a","9a","1b","9b","7","7a","7a","7b")),
                "1 2 3 5 7 7a 8 1a 1b 0a 0b ∅");
        order(DEFAULT.tones(Collections.emptyMap()),"① ² ③ 7a 7b ⑩ 0 ∅");
        // The phonetics inventory and the rime keys must cover the same symbols.
        String vowels = "aeiouyAEIOUYɑɐɒæÆəɘɚɛɜɝɞɤɨɪɯɵœŒøɶɔɷʊʉʌʏɿʮʅʯɩʚᴀᴂᴈᴇᴉᴏᴐᴓᴔᴕᴖᴗᴜᴝᴞᴟᵻᵿᶏᶐᶒᶓᶔᶕᶗᶙᵫ𝼚𝼛ǝ";
        String modifiers = "ʸᴬᴭᴱᴵᴼᵁᵃᵄᵅᵆᵉᵊᵋᵌᵒᵓᵔᵕᵘᵙᵚᵢᵤᶛᶟᶤᶥᶦᶧᶱᶶᶷᶸᶺⁱₐₑₒₔꟹ𐞀𐞃𐞎𐞏𐞑𐞢𐞣𐞤𐞲";
        check((vowels+modifiers).codePoints().allMatch(cp -> PhoneticParts.isVowelSymbol(cp)
                && PhoneticParts.VOWELS.indexOf(PhoneticParts.vowelBase(cp)) >= 0),
                "Missing vowel rank");
        inventory("i ᶤ ᵚ u ᵿ y a A ɑ ɐ ᵄ ə ᵊ ǝ ɛ e ᵉ o ᵒ ʚ");
        inventory("i ⁱi aŋ ɐŋ iᵄŋ");
        inventory("ɐŋ iᵄŋ uɐŋ uiᵄŋ eŋ ɐk iᵄk ok");
        inventory("ɪ̃ iɪ̃ uɪ̃ yɪ̃ ã iã uã ɛ̃ ãi ãu iũ am");
        inventory("ĩ ã ãi uĩ ãu iũ am");
        inventory("ən in uən yn ǝn iǝn uǝn yǝn en");
        inventory("əŋ iᵊŋ uəŋ yᵊŋ oŋ");
        inventory("ei uᵉi əu iᵊu ou iᵒu");
        inventory("a ia ai au ã iã uã yã ẽ iẽ uẽ yẽ õ ãi iãi uãi yãi ãu iãu am an aŋ ap at ak aʔ");
        inventory("aⁿ iaⁿ uaⁿ yaⁿ ɛ̃ iɛ̃ uɛ̃ yɛ̃ aĩ uaĩ aũ am aᵑ ap");
        inventory("an ian uan yan ãn iãn uãn yãn en aŋ ãŋ iãŋ ap at ak ãk");
        inventory("aʔ iaʔ uaʔ ãʔ iãʔ ãiʔ uãiʔ auʔ iauʔ ãuʔ iãuʔ eʔ ẽʔ ɔʔ ɔ̃ʔ");
        inventory("æ̃ iæ̃ uæ̃ yæ̃ ʒ̍ʷæ̃ ẽ aŋ ap m̩ ᶶm̩ ᶷm̩ n̩");
        inventory("i𝼚 a 𐞑 o");
        List<Entry> rare = Arrays.asList(new Entry("kǝɴ","甲","注"),new Entry("kǝ","乙",""),
                new Entry("kṽ4","丙",""),new Entry("jṽ4","丁",""));
        List<Row> rareAuto = table(rare);
        check(headings(rareAuto).equals(List.of("ǝ","ǝɴ","ṽ")),"Automatic turned e and syllabic v");
        check(rareAuto.get(3).initial().equals("k") && rareAuto.get(3).tones().get("").get(0)
                .note().equals("注"),"Original letters and note");
        check(headings(table(rare,0,1,2,3)).equals(List.of("kǝɴ","kǝ","kṽ","jṽ")),
                "Do not reinterpret a source table without recorded boundaries");
        check(headings(table(rare,-2,0,-2,1,-2,2,-2,3)).equals(List.of("ǝɴ","ǝ","ṽ")),
                "Explicit source boundaries still take precedence");
        List<Row> nasalSource = table(Arrays.asList(new Entry("pãiʔ7","丙",""),
                new Entry("pãʔ7","乙",""),new Entry("paʔ7","甲","")),0,1,2);
        check(headings(nasalSource).equals(List.of("ãiʔ","ãʔ","aʔ")),"Original nasal stop order");
        for (Comparator<String> comparator : Arrays.asList(DEFAULT.initials(),
                DEFAULT.rimes(Collections.emptyList()),DEFAULT.tones(Collections.emptyMap()))) {
            List<String> variants = Arrays.asList("g","ɡ","t͡s","ts","ã","ã","a","aː","aⁿ","ãi","aĩ","ə","ǝ","ᵊ","ãʔ","aʔ","a/i","a · i","①","1","","∅","𠀀");
            TreeSet<String> sorted = new TreeSet<>(comparator);
            sorted.addAll(variants);
            check(sorted.size() == variants.size(),"Merged distinct spellings: " + sorted);
        }

        List<Entry> entries = Arrays.asList(
                new Entry("kaŋ0","甲","輕"),new Entry("aŋ2","乙",""),
                new Entry("paŋ7b","丙",""),new Entry("ka1","丁",""),
                new Entry("kaŋ2","□","待考"),new Entry("kaŋ2","戊",""),
                new Entry("paŋ7a","己",""));
        List<Row> auto = table(entries);
        check(headings(auto).equals(Arrays.asList("a","aŋ")),"Rime order");
        check(auto.get(3).initial().equals("p") && auto.get(4).initial().equals("k")
                && auto.get(5).initial().equals("∅"),"Initial order");
        check(auto.get(3).tones().keySet().toString().equals("[7a, 7b]"),"Suffix order");
        check(auto.get(4).tones().keySet().toString().equals("[2, 0]"),"Tone zero");
        check(auto.get(4).tones().get("2").get(0).note().equals("待考")
                && auto.get(4).tones().get("2").get(1).character().equals("戊"),"Run order and note");
        check(headings(HomophoneTable.Component.parse("k*").select(auto)).equals(List.of("k")),"Initial lookup");
        check(HomophoneTable.Component.parse("*aŋ").select(auto).get(1).initial().equals("p"),"Rime lookup");

        List<Entry> family = Arrays.asList(new Entry("pyn4","甲",""),new Entry("puən2","乙",""),
                new Entry("pən1","丙",""),new Entry("pin2","丁","注"),new Entry("pin4","戊",""),
                new Entry("pɛn2","己",""));
        HomophoneOrder custom = HomophoneOrder.forLabel("甲地",new String[]{
                "甲地|聲母|k p m","甲地|聲調|5 1 3","甲地|韻母|ən in uən yn",
                "乙地|聲母|x s","甲地|韻母|an ian uan ak"});
        order(custom.initials(),"k p m t s x ∅");
        order(custom.tones(Collections.emptyMap()),"5 1 3 2 4 0");
        order(custom.rimes(Collections.emptyList()),"an ian uan ən in uən yn ɛn aŋ ak");
        List<Row> placed = HomophoneTable.arrange(family,new int[0],Collections.emptyMap(),
                UnaryOperator.identity(),UnaryOperator.identity(),Map.of("4","2","2","3"),DEFAULT);
        check(headings(placed).equals(List.of("ən","in","uən","yn","ɛn")),"Four positions");
        check(placed.get(3).tones().keySet().toString().equals("[4, 2]"),"Configured tone order");
        check(headings(HomophoneTable.Component.parse("*in").select(placed)).equals(List.of("in")),
                "A sort slot must not change rime matching");
        check(HomophoneTable.Component.parse("p*").select(placed).get(2).rime().equals("in"),
                "Initial lookup uses the same medial positions");
        List<Row> source = HomophoneTable.arrange(family,new int[]{3,4,2,1,0,5},Collections.emptyMap(),
                UnaryOperator.identity(),UnaryOperator.identity(),Map.of("4","2","2","3"),custom);
        check(headings(source).equals(List.of("in","ən","uən","yn","ɛn"))
                && source.get(1).tones().keySet().toString().equals("[2, 4]"),"Source overrides inventory");
        // An intentionally non-standard source has priority over every fallback key.
        List<Row> original = table(entries,1,0,4,5,2,6,3);
        check(headings(original).equals(Arrays.asList("aŋ","a")),"Source rimes changed");
        check(original.get(1).initial().equals("∅"),"Source initial moved");
        check(original.get(2).tones().keySet().toString().equals("[0, 2]"),"Source tones changed");
        check(original.get(3).tones().keySet().toString().equals("[7b, 7a]"),"Source suffixes changed");
        System.out.println(passed + " homophone order checks passed");
    }
}
