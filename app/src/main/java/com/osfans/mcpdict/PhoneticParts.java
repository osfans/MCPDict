package com.osfans.mcpdict;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.*;

/** Explicit heuristic: preserve unknown symbols rather than silently deleting them. */
public final class PhoneticParts {
    // Basic signs, in rime order. Distinct letters such as ə and ǝ stay distinct.
    static final String VOWELS =
            "ɿʮʅʯiIᴉɪɩᵻɨ𝼚ɯᴟuUᴜᴝᴞᶙʊᵿɷʉyYʏᵫɚɝ"
            + "aAᶏɑᶐᴀɐɒæÆᴂəǝᶕɜᶔᴈɛᶓeEᶒᴇɘɤʌoO𝼛ᴏᴕᴖᴗɔᶗᴐøᴓœŒᴔɵɞʚɶ";

    // Only these vowel modifiers get a base for sorting. Applying NFKC to an
    // entire transcription would also change consonant modifiers such as ⁿ.
    private static final Map<Integer,Integer> MODIFIERS = new HashMap<>();
    static {
        String forms = "yʸ Aᴬ Æᴭ Eᴱ Iᴵ Oᴼ Uᵁ aᵃₐ ɐᵄ ɑᵅ ᴂᵆ eᵉₑ əᵊₔ ɛᵋ ɜᵌᶟ oᵒₒ ɔᵓ ᴖᵔ ᴗᵕ "
                + "uᵘᵤ ᴝᵙ ɯᵚ iⁱᵢ ɒᶛ ɨᶤ ɩᶥ ɪᶦ ᵻᶧ ɵᶱ ʉᶶ ʊᶷ ᴜᶸ ʌᶺ œꟹ "
                + "ᴀ𐞀 æ𐞃 ɘ𐞎 ɞ𐞏 ɤ𐞑 ø𐞢 ɶ𐞣 ɷ𐞤 ʏ𐞲";
        for (String family : forms.split(" ")) {
            int base = family.codePointAt(0);
            for (int i = Character.charCount(base); i < family.length();) {
                int modifier = family.codePointAt(i);
                MODIFIERS.put(modifier,base);
                i += Character.charCount(modifier);
            }
        }
    }

    static boolean isVowelSymbol(int codePoint) {
        return VOWELS.indexOf(codePoint) >= 0 || MODIFIERS.containsKey(codePoint);
    }

    static int vowelBase(int codePoint) {
        return MODIFIERS.getOrDefault(codePoint,codePoint);
    }

    public final String initial, rime, tone, syllable, toneless;
    private PhoneticParts(String initial,String rime,String tone,String syllable,String toneless){this.initial=initial;this.rime=rime;this.tone=tone;this.syllable=syllable;this.toneless=toneless;}
    public static PhoneticParts parse(String value) {
        String text=Normalizer.normalize(value.trim(),Normalizer.Form.NFD);
        String leading="";
        if(!text.isEmpty() && "꜀꜁꜂꜃".indexOf(text.charAt(0))>=0){leading=text.substring(0,1);text=text.substring(1);}
        Matcher tone=Pattern.compile("[0-9⁰¹²³⁴⁵⁶⁷⁸⁹˥˦˧˨˩꜀꜁꜂꜃꜄꜅꜆꜇ᴴᴹᴸHMLRFS⓪①②③④⑤⑥⑦⑧⑨⑩]+$").matcher(text);
        String t=leading.isEmpty()?"∅":leading;if(tone.find()){t=leading+tone.group();text=text.substring(0,tone.start());}
        return fromSegments(text,t,value);
    }
    /** The caller has already separated the raw tone code from the segmental body. */
    static PhoneticParts fromSegments(String body,String t,String value) {
        return fromSegments(body,t,value,false);
    }

    static PhoneticParts fromSegments(String body,String t,String value,boolean sourceOrder) {
        String text=Normalizer.normalize(body.trim(),Normalizer.Form.NFD);
        int nucleus=-1, previousBase=-1;
        for(int i=0;i<text.length();) {
            int ch=text.codePointAt(i);
            // Preserve inferred boundaries in indexed tables without explicit splits.
            if(isVowelSymbol(ch) && !(sourceOrder && ch=='ǝ')){nucleus=i;break;}
            if(ch=='\u0329'||ch=='\u030d'){nucleus=Math.max(0,previousBase);break;}
            int type=Character.getType(ch);
            if(type!=Character.NON_SPACING_MARK && type!=Character.COMBINING_SPACING_MARK
                    && type!=Character.ENCLOSING_MARK) previousBase=i;
            i+=Character.charCount(ch);
        }
        // Bai tables also write syllabic nasalized v without the syllabic mark.
        boolean nasalV = !sourceOrder && nucleus<0 && text.endsWith("v\u0303");
        if(nasalV) nucleus=text.length()-2;
        if(nucleus<0) {
            if(text.matches("[mŋnɲɳɴlrɹɻʋvβzʐʑɣʁ]+[̩̍̃ːˑ]*")) nucleus=0;
            else return new PhoneticParts("未識別",Normalizer.normalize(text,Normalizer.Form.NFC),t,value,Normalizer.normalize(text.trim(),Normalizer.Form.NFC));
        }
        int onset=nucleus;
        for(int i=0;!nasalV && i<nucleus;i++) if("jwɥɰ".indexOf(text.charAt(i))>=0) {
            // All pre-nuclear glides belong to the rime, including w after k/kʰ.
            onset=i;break;
        }
        return new PhoneticParts(onset==0?"∅":Normalizer.normalize(text.substring(0,onset),Normalizer.Form.NFC),Normalizer.normalize(text.substring(onset),Normalizer.Form.NFC),t,value,Normalizer.normalize(text.trim(),Normalizer.Form.NFC));
    }
    public String dimension(int index){return index==0?initial:index==1?rime:index==2?tone:index==3?toneless:syllable;}
}
