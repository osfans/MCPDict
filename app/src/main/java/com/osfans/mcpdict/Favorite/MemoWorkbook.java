package com.osfans.mcpdict.Favorite;

import com.osfans.mcpdict.Favorite.UserDB.Item;
import com.osfans.mcpdict.Favorite.UserDB.Memo;
import com.osfans.mcpdict.Favorite.UserDB.Reading;
import com.osfans.mcpdict.Util.ExcelWorkbook;
import com.osfans.mcpdict.Util.ExcelWorkbook.Sheet;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** A portable reading copy. The SQLite backup remains the restore format. */
final class MemoWorkbook {
    private MemoWorkbook() {}

    static void write(OutputStream output, String id) throws IOException {
        List<Memo> notes;
        if (id == null) {
            notes = UserDB.list("");
        } else {
            Memo memo = UserDB.get(id);
            if (memo == null) throw new IOException("Missing memo");
            notes = Collections.singletonList(memo);
        }
        // Use a visible number as well as the title so identically named notes stay distinct.
        ExcelWorkbook.write(output,
                new Sheet("備忘錄",new int[]{10,30,54,24,14,10,16,12},sheet -> {
                    sheet.row("篇號","標題","正文","標籤","顏色","置頂","修改日期","資料數");
                    int number = 0;
                    for (Memo memo : notes) {
                        String color = memo.color() == 0 ? "" : String.format(Locale.ROOT,"#%06X",memo.color() & 0xffffff);
                        sheet.row(++number,memo.title(),memo.body(),memo.tags(),color,
                                memo.pinned() ? "是" : "否",memo.date(),memo.count());
                    }
                }),
                new Sheet("關聯資料",new int[]{10,30,10,12,22,14,18,26,26,36,36,36,54},sheet -> {
                    sheet.row("篇號","標題","順序","類型","語言","簡稱","字／詞條","讀音","原始讀音","釋義","原註","個人備註","來源");
                    int number = 0;
                    for (Memo memo : notes) {
                        number++;
                        int index = 0;
                        for (Item item : UserDB.items(memo.id())) {
                            Reading r = item.reading();
                            String type = switch (r.kind()) {
                                case "word" -> "詞條";
                                case "reading" -> "字音";
                                default -> "漢字";
                            };
                            sheet.row(number,memo.title(),++index,type,r.language(),r.label(),r.head(),r.shown(),
                                    r.raw(),r.definition(),r.note(),item.remark(),item.source());
                        }
                    }
                }));
    }
}
