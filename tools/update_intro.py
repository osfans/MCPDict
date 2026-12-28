"""Merge the two completed databases' counts into the Android home introduction."""
from contextlib import closing
from pathlib import Path
import re
import sqlite3

DATABASES = Path(__file__).resolve().parents[1] / 'app/src/main/assets/databases'


def update_intro(directory=DATABASES):
    # Opening existing files only keeps a partial build from publishing empty counts.
    with closing(sqlite3.connect((directory / 'worddict.db').resolve().as_uri() + '?mode=ro', uri=True)) as words:
        meta = dict(words.execute("SELECT key, value FROM meta WHERE key IN ('language_count', 'word_row_count')"))
        tables, entries = int(meta['language_count']), int(meta['word_row_count'])
        actual = words.execute('SELECT (SELECT count(*) FROM info), (SELECT count(*) FROM words)').fetchone()
        if (tables, entries) != actual:
            raise ValueError(f'詞庫統計不一致：{(tables, entries)} != {actual}')

    with closing(sqlite3.connect((directory / 'mcpdict.db').resolve().as_uri() + '?mode=rw', uri=True)) as db, db:
        rows = db.execute("SELECT rowid, 說明 FROM info WHERE 簡稱 = '漢字'").fetchall()
        if len(rows) != 1:
            raise ValueError('找不到唯一的漢字首頁')
        rowid, intro = rows[0]
        # getLangs() supplies the authoritative character-table count and build date.
        # Replace only the generated header, preserving the README HTML byte for byte.
        header, separator, body = intro.partition('\n\n')
        match = re.fullmatch(r'(字表數：[0-9]+)(?:<br>詞表數：[0-9]+<br>詞條數：[0-9]+)?', header)
        if not separator or not match:
            raise ValueError('無法辨識漢字首頁統計欄')
        updated = f'{match[1]}<br>詞表數：{tables}<br>詞條數：{entries}'
        if updated != header:
            db.execute('UPDATE info SET 說明 = ? WHERE rowid = ?', (updated + separator + body, rowid))
        return updated


if __name__ == '__main__':
    print(update_intro().replace('<br>', '\n'))

