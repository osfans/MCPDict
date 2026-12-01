package com.osfans.mcpdict;

import java.text.Normalizer;
import java.util.regex.*;

/** Explicit heuristic: preserve unknown symbols rather than silently deleting them. */
public final class PhoneticParts {
    // IPA, Sinological apical vowels, and older/extended phonetic notation.
    private static final String VOWELS =
            "aeiouyAEIOUYɑɐɒæÆəɘɚɛɜɝɞɤɨɪɯɵœŒøɶɔɷʊʉʌʏɿʮʅʯɩʚ"
            + "ᴀᴂᴈᴇᴉᴏᴐᴓᴔᴕᴖᴗᴜᴝᴞᴟᵻᵿᶏᶐᶒᶓᶔᶕᶗᶙᵫ𝼚𝼛";
    // Explicit phonetic superscript/subscript forms from Unicode 17.0.
    // https://www.unicode.org/Public/17.0.0/ucd/UnicodeData.txt
    // Classify these as vowels without NFKC/NFKD-rewriting the transcription.
    // Consonant modifiers such as ʰ ʲ ʷ ⁿ are intentionally excluded.
    private static final String MODIFIER_VOWELS =
            "ʸᴬᴭᴱᴵᴼᵁᵃᵄᵅᵆᵉᵊᵋᵌᵒᵓᵔᵕᵘᵙᵚᵢᵤᶛᶟᶤᶥᶦᶧᶱᶶᶷᶸᶺⁱₐₑₒₔꟹ"
            + "𐞀𐞃𐞎𐞏𐞑𐞢𐞣𐞤𐞲";

    static boolean isVowelSymbol(int codePoint) {
        return VOWELS.indexOf(codePoint) >= 0 || MODIFIER_VOWELS.indexOf(codePoint) >= 0;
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
        String text=Normalizer.normalize(body.trim(),Normalizer.Form.NFD);
        int nucleus=-1, previousBase=-1;
        for(int i=0;i<text.length();) {
            int ch=text.codePointAt(i);
            if(isVowelSymbol(ch)){nucleus=i;break;}
            if(ch=='\u0329'||ch=='\u030d'){nucleus=Math.max(0,previousBase);break;}
            int type=Character.getType(ch);
            if(type!=Character.NON_SPACING_MARK && type!=Character.COMBINING_SPACING_MARK
                    && type!=Character.ENCLOSING_MARK) previousBase=i;
            i+=Character.charCount(ch);
        }
        if(nucleus<0) {
            if(text.matches("[mŋnɲɳɴlrɹɻʋvβzʐʑɣʁ]+[̩̍̃ːˑ]*")) nucleus=0;
            else return new PhoneticParts("未識別",Normalizer.normalize(text,Normalizer.Form.NFC),t,value,Normalizer.normalize(text.trim(),Normalizer.Form.NFC));
        }
        int onset=nucleus;
        for(int i=0;i<nucleus;i++) if("jwɥɰ".indexOf(text.charAt(i))>=0) {
            // All pre-nuclear glides belong to the rime, including w after k/kʰ.
            onset=i;break;
        }
        return new PhoneticParts(onset==0?"∅":Normalizer.normalize(text.substring(0,onset),Normalizer.Form.NFC),Normalizer.normalize(text.substring(onset),Normalizer.Form.NFC),t,value,Normalizer.normalize(text.trim(),Normalizer.Form.NFC));
    }
    public String dimension(int index){return index==0?initial:index==1?rime:index==2?tone:index==3?toneless:syllable;}
}
