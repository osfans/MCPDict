package com.osfans.mcpdict.custom;

import com.osfans.mcpdict.Util.Pref;
import java.util.*;

public class SchemeLinkChecks {
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    public static void main(String[] args) {
        Pref.legacy = "[]";
        Pref.wordLegacy = "{\"舊詞表\":[\"靈寶故縣話\"]}";
        var chars = CustomSchemes.CHARACTERS;
        var words = CustomSchemes.WORDS;
        check(words.languages().equals(Set.of("靈寶故縣話")), "migrate word selection");
        check(chars.create("甲") && words.create("甲"), "independent names");
        chars.setLanguageGroups("甲","甲村話",Set.of("獨有"));
        try {
            words.importFromOther("甲","不能配對",true);
            throw new AssertionError("different places must not match");
        } catch (IllegalArgumentException expected) {
            check(!chars.current().linked() && words.names().length==2, "no empty import");
        }
        chars.setLanguageGroups("甲","連城宣和培田話",Set.of("閩／培田"));
        words.importFromOther("甲","乙",true);
        check(words.languages().equals(Set.of("連城培田話")) && words.groups().equals(List.of("閩","閩／培田")), "single language and alternate name");
        check(chars.currentName().equals("甲") && !Arrays.asList(chars.names()).contains("乙"), "independent lists");
        words.setLanguageGroups("乙","靈寶故縣話",Set.of("閩／培田"));
        words.setLanguageGroups("乙","普通話",Set.of("閩","北"));
        check(chars.current().entries.size()==4 && chars.languageCount("北")==1, "reverse sync and multi-membership");
        check(!chars.languages().contains("靈寶故縣話"), "private word stays private");
        var c = chars.current();
        c.colors.put("北","#123456");
        Collections.reverse(c.entries);
        chars.replaceCurrent(c);
        check("#123456".equals(words.current().colors.get("北")) && words.current().entries.get(0).language().equals("普通話"), "palette and order");
        words.setScope("北");
        chars.deleteGroup("北");
        check(words.scope().isEmpty() && !words.groups().contains("北"), "clear removed peer scope");
        chars.deleteGroup("閩");
        check(words.languages().equals(Set.of("靈寶故縣話")) && chars.languages().equals(Set.of("甲村話")), "private rows survive removal");
        chars.setLanguageGroups("甲","普通話",Set.of("新增"));
        check(words.languageCount("新增")==1, "later addition");
        words.unlink();
        words.setLanguageGroups("乙","普通話",Set.of());
        check(!chars.current().linked() && chars.languages().contains("普通話"), "unlink");
        words.importFromOther("甲","單次",false);
        chars.deleteGroup("新增");
        check(words.languages().contains("普通話"), "one-time copy");
        chars.importFromOther("單次","反向",true);
        check(chars.current().linked() && chars.languages().equals(Set.of("普通話")), "word to character import");
        check(chars.delete() && !words.current().linked() && words.languages().contains("普通話"), "delete without cascading");
        System.out.println("PASS independent stores, migration, mutual imports, isolated languages, bidirectional edits, unlink and delete");
    }
}
