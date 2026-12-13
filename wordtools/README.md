# 音典詞表建庫

在專案根目錄執行：

```sh
python3 wordtools/make.py
```

| 路徑 | 內容 |
| --- | --- |
| `tables/data/` | 保留來源檔名的標準 TSV 及 `_來源.json`。索引記錄簡稱、語言、檔名、分區和其他建庫設定。 |
| `tables/_詞表檔案.json` | 已登記、供本機生成來源索引的詞表檔案。 |
| `tables/校對.tsv` | 可選人工校對，按來源位置和原文核驗後套用。 |
| `tables/output/<簡稱>.tsv` | 建庫後按簡稱匯出的四欄詞表，例如 `output/普通話.tsv`。 |
| `app/src/main/assets/databases/worddict.db` | Android 詞表資料庫，與同目錄的 `worddict.sha256` 一起生成。 |

## 更新來源與發布

欄序為「詞語、音標、解釋、拼音」。詞語必填，其餘欄位可以留空。第四欄可保留粵拼、東干文等原拼寫。已有 Word、Excel 或 TXT 原稿時，先用本機整理工具分欄、校訂，再生成 TSV、`_詞表檔案.json` 和 `data/_來源.json`。已有本機工具的使用方式見 `本機整理.md`。

建庫按檔案設定規範音標和調值，在同一語言內合併四欄完全相同的條目。`output` 中的 `待校對.tsv`、`build_report.json` 和 `_詞表詳情.json` 可供本機核對。整理後的各語言 TSV 隨來源和 JSON 一起提交。

GitHub Actions 讀取 `data/_來源.json` 和其中登記的來源 TSV，生成詞表資料庫，再將它編入 APK。檔案中的來源連結指向對應提交的 `data` 檔案，方便依原文核對。
