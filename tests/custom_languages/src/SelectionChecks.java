import com.osfans.mcpdict.custom.CustomSchemes;
import com.osfans.mcpdict.custom.PathTree;
import com.osfans.mcpdict.Util.Pref;
import java.util.*;

public class SelectionChecks {
    static void check(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }

    public static void main(String[] args) {
        List<String> paths = List.of("", "北京官話", "北京官話－京承片", "北京官話－京承片－京師小片",
                "北京官話－京承片－懷承小片", "北京官話－朝峰片", "東北官話", "東北官話－吉瀋片",
                "華北－河北－東北－關外");
        PathTree tree = new PathTree('－', paths, List.of(""));
        check(tree.rows().equals(List.of("", "北京官話", "東北官話", "華北")), "initial roots in source order");
        tree.toggle("北京官話");
        check(tree.rows().equals(List.of("", "北京官話", "北京官話－京承片", "北京官話－朝峰片", "東北官話", "華北")), "one level");
        tree.toggle("北京官話－京承片");
        check(tree.rows().get(3).equals("北京官話－京承片－京師小片"), "second level");
        tree.toggle("東北官話");
        tree.toggle("北京官話");
        tree.toggle("北京官話");
        check(!tree.rows().contains(paths.get(3)) && tree.rows().contains(paths.get(7)), "reset descendants only");
        tree = new PathTree('－', paths, List.of(paths.get(8)));
        check(tree.rows().contains(paths.get(8)) && tree.depth(paths.get(8)) == 3, "restore selection with all parents");
        check(!tree.hasChildren("") && !tree.hasChildren(paths.get(8)), "root and leaf are selectable");
        tree = new PathTree('／', List.of("甲／乙", "甲乙／丙"), List.of("甲／乙"));
        tree.addAndReveal("甲乙／丙／丁");
        tree.toggle("甲");
        check(tree.rows().contains("甲乙／丙／丁") && !tree.rows().contains("甲／乙"), "new custom branch and exact prefix");

        Pref.legacy = "[]";
        CustomSchemes.create("分類");
        var scheme = CustomSchemes.current();
        scheme.groups.addAll(List.of("官話", "官話／北方", "吳語"));
        scheme.entries.add(new CustomSchemes.Entry("溫州", "吳語", "#050607"));
        scheme.entries.add(new CustomSchemes.Entry("普通話", "官話／北方", "#112233"));
        scheme.colors.put("官話", "#010203");
        CustomSchemes.replaceCurrent(scheme);
        CustomSchemes.setScope("吳語");
        CustomSchemes.setDeduplicate(true);
        var before = CustomSchemes.current().entries;
        var draft = CustomSchemes.languageGroups(CustomSchemes.current(), "普通話");
        draft.add("官話");
        draft.add("新建／甲");
        check(!CustomSchemes.groups().contains("新建") && before.equals(CustomSchemes.current().entries), "draft does not write");
        check(CustomSchemes.setLanguageGroups("分類", "普通話", draft), "add to existing parent and new nested group");
        check(!CustomSchemes.setLanguageGroups("分類", "普通話", draft), "no repeat insert");
        check(CustomSchemes.languageGroups(CustomSchemes.current(), "普通話").equals(draft), "exact memberships despite filter");
        check(CustomSchemes.current().entries.subList(0, 2).equals(before), "keep existing record order, IDs, colours");
        check(CustomSchemes.scope().equals("吳語") && CustomSchemes.deduplicate(), "do not change filter or dedup");
        check(!CustomSchemes.groups().contains("未分區"), "no implicit unclassified bucket");
        check(!CustomSchemes.setLanguageGroups("分類", "普通話", Set.of("")), "empty target rejected");
        check(!CustomSchemes.setLanguageGroups("其他", "普通話", draft), "different scheme rejected");
        check(CustomSchemes.setLanguageGroups("分類", "普通話", Set.of("官話／北方")), "remove parent, leave child");
        check(CustomSchemes.current().entries.equals(before), "other memberships unchanged");
        check(CustomSchemes.setLanguageGroups("分類", "普通話", Set.of("新建／乙")), "move");
        var moved = CustomSchemes.current().entries.get(1);
        check(moved.id().equals(before.get(1).id()) && moved.color().equals("#112233"), "move preserves user colour and ID");
        check(CustomSchemes.setLanguageGroups("分類", "普通話", Set.of()), "clear explicitly");
        check(CustomSchemes.groups().contains("新建／乙") && CustomSchemes.current().entries.equals(List.of(before.get(0))), "keep groups");
        check(CustomSchemes.setLanguageGroups("分類", "普通話", Set.of("未分區")), "explicit unclassified");
        check(CustomSchemes.setLanguageGroups("分類", "普通話", Set.of("官話")), "reassign old fallback");
        check(CustomSchemes.languageGroups(CustomSchemes.current(), "普通話").equals(Set.of("官話")), "no fallback after move");
        System.out.println("PASS incremental disclosure, restored paths, multi-group draft, create, move, exact removal and existing data.");
    }
}
