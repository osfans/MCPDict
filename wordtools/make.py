#!/usr/bin/env python3
"""從版本庫的來源 TXT／TSV 生成完整詞表與 Android 詞表資料庫。"""
import argparse
import csv
import hashlib
import io
import json
import os
import sqlite3
import subprocess
from datetime import datetime
import sys
import tempfile
from collections import Counter
from contextlib import closing
from pathlib import Path
from urllib.parse import quote, urlsplit

WORDTOOLS = Path(__file__).resolve().parent
PROJECT = WORDTOOLS.parent
sys.path.insert(0, str(PROJECT))

from wordtools.tables._pipeline import read_source
from wordtools.tables.source import ACTIVE, WORDLIST_COLUMNS, ordered, text, validate_label, validate_source_filename

TABLES = WORDTOOLS / 'tables'
REVIEW_FILENAME = '待校對.tsv'
DETAILS_FILENAME = '_詞表詳情.json'
DEFAULT_DB = PROJECT / 'app/src/main/assets/databases/worddict.db'
INFO_FIELDS = ('語言', '簡稱', '地點', '方言島', '省', '市', '縣', '鎮', '村', '自然村',
               '行政區級別', '推薦人', '作者', '錄入人', '維護人', '詞條數')
CORRECTION_FIELDS = {'簡稱', '來源位置', '原文', '詞語', '讀音', '註釋'}


def read_tsv(path, required):
    with path.open(encoding='utf-8-sig', newline='') as stream:
        reader = csv.DictReader(stream, delimiter='\t')
        headers = reader.fieldnames or []
        if not required.issubset(headers) or len(headers) != len(set(headers)):
            raise ValueError(f'{path.name} 欄名缺漏或重複')
        rows = []
        for row in reader:
            if None in row:
                raise ValueError(f'{path.name} 第 {reader.line_num} 行欄數與欄名不符')
            normalized = {key: text(value) for key, value in row.items()}
            if any(normalized.values()):
                rows.append(normalized)
        return rows


def load_corrections(path):
    corrections = {}
    if not path.exists():
        return corrections
    for row in read_tsv(path, CORRECTION_FIELDS):
        position = row['來源位置']
        by_position = corrections.setdefault(row['簡稱'], {})
        if not position or not row['原文'] or position in by_position:
            raise ValueError(f'{path.name} 有重複或空白的校對位置：{row["簡稱"]} {position}')
        if not row['詞語']:
            raise ValueError(f'{path.name} 的校對行缺少詞頭：{position}')
        by_position[position] = (row['原文'], (row['詞語'], row['讀音'], row['註釋']))
    return corrections


def source_version(path):
    """Follow the character tables: last Git commit for this file, then local mtime."""
    try:
        commit = subprocess.run(
            ['git', 'log', '-1', '--format=%cd', '--date=short', '--', path.name],
            cwd=path.parent, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
            text=True, timeout=10,
        )
        if commit.returncode == 0 and commit.stdout.strip():
            return commit.stdout.strip()
    except (OSError, subprocess.TimeoutExpired):
        pass
    return datetime.fromtimestamp(path.stat().st_mtime).date().isoformat()


def load_sources(source_dir, correction_path, source_base_url):
    manifest = json.loads((source_dir / '_來源.json').read_text(encoding='utf-8'))
    if manifest.get('schema') != 1 or not manifest.get('sources'):
        raise ValueError('來源清單無效，請先執行 convert.py')
    corrections = load_corrections(correction_path)
    languages, names, labels, source_contents = {}, set(), set(), {}
    entries, review, summaries = {}, [], []
    for record in ordered(manifest['sources']):
        if '是否有人在做' in record and record['是否有人在做'].strip() not in ACTIVE:
            corrections.pop(record['簡稱'], None)
            continue
        label, name, filename = (record[key] for key in ('簡稱', '語言', '文件名'))
        validate_label(label)
        validate_source_filename(filename)
        if not name or label in labels:
            raise ValueError(f'來源清單有無效或重複登記：{name} / {label} / {filename}')
        path = (source_dir / filename).resolve()
        if not path.is_relative_to(source_dir):
            raise ValueError(f'檔名超出來源目錄：{filename}')
        if source_base_url:
            record['文件名網址'] = source_base_url + quote(filename, safe='')
        override = corrections.pop(label, {})
        try:
            raw = path.read_bytes()
            content = raw.decode('utf-8-sig')
            result = read_source(path, record, override, content)
            if not result.entries:
                raise ValueError(f'{path.name} 沒有可收錄的詞條')
        except (OSError,ValueError) as error:
            # The character builder reports an unavailable/unreadable language
            # and continues. Keep that decision visible in the build report.
            print(f'{label} 未成功解析，跳過：{error}',file=sys.stderr)
            summaries.append(dict(label=label,file=filename,original=record.get('原稿文件名',''),
                                  entries=0,distinct_headwords=0,skipped=str(error)))
            continue
        record['版本'] = (text(record.get('版本')) or text(record.get('版本/更新時間'))
                           or source_version(path))
        source_contents[label] = content
        if result.spelling_system:
            record['拼音方案']=result.spelling_system
        if result.spelling_system=='粵拼':
            record['音標轉寫']='依粵拼生成寬式 IPA：1=55、2=35、3=33、4=21、5=13、6=22；入聲1/3/6為5/3/2。原拼音另存。'
            record['音標轉寫網址']='https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/tones.php'
        unique = {}
        for entry in result.entries:
            key = (entry.head, entry.ipa, entry.definition,entry.remark,entry.spelling)
            if key in unique:
                unique[key].extend(entry.origins)
            else:
                unique[key] = list(entry.origins)
        for (head, ipa, definition,remark,spelling), origins in unique.items():
            entries[(label, head, ipa, definition,remark,spelling)] = origins
        record['詞條數'] = str(len(unique))
        record['詞目數'] = str(len({head for head, _, _, _, _ in unique}))
        languages[label] = record
        names.add(name)
        labels.add(label)
        review.extend((label, filename, reason, origin) for reason, origin in result.review)
        summaries.append({
            'label': label, 'file': filename, 'original': record.get('原稿文件名', ''),
            'sha256': hashlib.sha256(raw).hexdigest(),
            'entries': len(unique), 'distinct_headwords': len({head for head, _, _, _, _ in unique}),
            'without_ipa': sum(not ipa for _, ipa, _, _, _ in unique),
            'without_definition': sum(not definition for _, _, definition, _, _ in unique),
            'with_remark':sum(bool(remark) for _,_,_,remark,_ in unique),
            'with_spelling':sum(bool(spelling) for _,_,_,_,spelling in unique),
            'duplicate_entries_combined': len(result.entries) - len(unique),
            'review': dict(Counter(reason for reason, _ in result.review)),
            'excluded': dict(Counter(reason for reason, _ in result.excluded)),
            'preprocessor': result.preprocessor,
            'preprocessing': dict(Counter(reason for reason, _ in result.operations)),
        })
    if corrections:
        raise ValueError(f'校對表的語言未登記：{", ".join(corrections)}')
    if not languages:
        raise ValueError('詞表檔案沒有任何可收錄語言')
    return languages, entries, review, summaries, source_contents


def identifier(value):
    return '"' + value.replace('"', '""') + '"'


def create_database(path, manifest, languages, entries, source_contents):
    extra_fields = set().union(*(record.keys() for record in languages.values())) - set(INFO_FIELDS)
    fields = (*INFO_FIELDS, *sorted(extra_fields))
    definitions = ', '.join(identifier(field) + ' TEXT NOT NULL'
                            + (' UNIQUE' if field == '簡稱' else '') for field in fields)
    with closing(sqlite3.connect(path)) as db, db:
        db.execute('PRAGMA foreign_keys = ON')
        db.executescript('''
            CREATE TABLE words (
                id INTEGER PRIMARY KEY, 語言 TEXT NOT NULL REFERENCES info(簡稱),
                漢字 TEXT NOT NULL, 音標 TEXT NOT NULL, 釋義 TEXT NOT NULL,
                注釋 TEXT NOT NULL DEFAULT '', 拼音 TEXT NOT NULL DEFAULT ''
            );
            CREATE INDEX words_language ON words(語言);
            CREATE INDEX words_headword ON words(漢字);
            CREATE TABLE word_origins (
                word_id INTEGER NOT NULL REFERENCES words(id),
                source_location TEXT NOT NULL, category TEXT NOT NULL,
                PRIMARY KEY (word_id, source_location)
            );
            CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
            CREATE TABLE word_sources (
                語言 TEXT NOT NULL REFERENCES info(簡稱),
                區塊 INTEGER NOT NULL, 內容 TEXT NOT NULL,
                PRIMARY KEY (語言, 區塊)
            );
            PRAGMA user_version = 3;
        ''')
        db.execute(f'CREATE TABLE info (id INTEGER PRIMARY KEY, {definitions})')
        field_list = ', '.join(map(identifier, fields))
        placeholders = ', '.join('?' for _ in fields)
        db.executemany(f'INSERT INTO info ({field_list}) VALUES ({placeholders})',
                       (tuple('' if record.get(field) is None else record.get(field, '')
                              for field in fields) for record in languages.values()))
        for label, content in source_contents.items():
            # Keep individual values well under Android's cursor window size.
            db.executemany('INSERT INTO word_sources VALUES (?, ?, ?)',
                           ((label, start, content[start:start + 16384]) for start in range(0, len(content), 16384)))
        for word_id, (entry, origins) in enumerate(entries.items(), start=1):
            label, head, ipa, definition,remark,spelling = entry
            db.execute('INSERT INTO words (id, 漢字, 語言, 音標, 釋義, 注釋, 拼音) VALUES (?, ?, ?, ?, ?, ?, ?)',
                       (word_id, head, label, ipa, definition,remark,spelling))
            db.executemany('INSERT INTO word_origins VALUES (?, ?, ?)',
                           ((word_id, origin.location, origin.category)
                            for origin in {origin.location: origin for origin in origins}.values()))
        db.executemany('INSERT INTO meta VALUES (?, ?)', (
            ('schema_version', '3'), ('language_count', str(len(languages))),
            ('word_row_count', str(len(entries))), ('simulated_row_count', '0'),
            ('data_notice', f'{len(languages)} 個語言點，{len(entries)} 條詞條。'),
            ('sources_sha256', hashlib.sha256(manifest.read_bytes()).hexdigest()),
        ))
        if db.execute('PRAGMA integrity_check').fetchone() != ('ok',) or db.execute('PRAGMA foreign_key_check').fetchone():
            raise ValueError('詞表資料庫完整性或關聯檢查失敗')


def write_wordlists(directory, database, labels):
    filenames = {f'{label}.tsv'.casefold() for label in labels}
    if REVIEW_FILENAME.casefold() in filenames or len(filenames) != len(labels):
        raise ValueError('詞表簡稱會產生重複檔名或與待校對清單同名')

    directory.mkdir(parents=True, exist_ok=True)
    try:
        previous_labels = json.loads((directory / DETAILS_FILENAME).read_text(encoding='utf-8'))
    except (FileNotFoundError, ValueError):
        previous_labels = {}

    with tempfile.TemporaryDirectory(prefix='tsv-', dir=directory) as staging:
        with closing(sqlite3.connect(database)) as db:
            for label in labels:
                rows = db.execute('SELECT 漢字, 音標, 釋義, 注釋, 拼音 FROM words WHERE 語言 = ? ORDER BY id', (label,))
                with (Path(staging) / f'{label}.tsv').open('w', encoding='utf-8', newline='') as stream:
                    writer = csv.writer(stream, delimiter='\t', lineterminator='\n')
                    writer.writerow(WORDLIST_COLUMNS)
                    writer.writerows(rows)
        for path in Path(staging).iterdir():
            os.replace(path, directory / path.name)

    # The directory also contains reports and may contain files placed there by hand.
    # Remove stale exports only when the previous build recorded that language.
    if isinstance(previous_labels, dict):
        for path in directory.glob('*.tsv'):
            if (path.name.casefold() not in filenames
                    and path.name.casefold() != REVIEW_FILENAME.casefold()
                    and path.stem in previous_labels):
                path.unlink(missing_ok=True)


def write_report(directory, summaries, review, languages, digest):
    directory.mkdir(parents=True, exist_ok=True)
    summary = {'word_rows': sum(row['entries'] for row in summaries), 'simulated_rows': 0,
               'skipped_languages':[{k:row[k] for k in ('label','file','skipped')}
                                    for row in summaries if row.get('skipped')],
               'languages': summaries, 'database_sha256': digest}
    (directory / 'build_report.json').write_text(json.dumps(summary, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (directory / DETAILS_FILENAME).write_text(json.dumps(languages, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    with (directory / REVIEW_FILENAME).open('w', encoding='utf-8-sig', newline='') as stream:
        writer = csv.writer(stream, delimiter='\t')
        writer.writerow(('簡稱', '來源檔案', '來源位置', '分類', '原因', '原文'))
        for label, filename, reason, origin in review:
            writer.writerow((label, filename, origin.location, origin.category, reason, origin.raw))


def build(data, corrections, output, report_dir, source_base_url=''):
    data = data.resolve()
    report_dir = report_dir.resolve()
    if report_dir == data:
        raise ValueError('詞表輸出目錄不能與來源目錄相同')
    languages, entries, review, summaries, source_contents = load_sources(data, corrections, source_base_url)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='worddict-', dir=output.parent) as staging:
        candidate = Path(staging) / 'worddict.db'
        create_database(candidate, data / '_來源.json', languages, entries, source_contents)
        digest = hashlib.sha256(candidate.read_bytes()).hexdigest()
        checksum = candidate.with_suffix('.sha256')
        checksum.write_text(digest + '\n', encoding='ascii')
        write_wordlists(report_dir, candidate, languages)
        write_report(report_dir, summaries, review, languages, digest)
        os.replace(candidate, output)
        os.replace(checksum, output.with_suffix('.sha256'))
    return summaries


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--data', type=Path, default=TABLES / 'data')
    parser.add_argument('--registry', type=Path, help='主工作簿或詞表檔案JSON；自動檢查更新並匹配來源')
    parser.add_argument('--corrections', type=Path, default=TABLES / '校對.tsv')
    parser.add_argument('--output', type=Path, default=DEFAULT_DB)
    parser.add_argument('--report-dir', type=Path, default=TABLES / 'output',
                        help='整理後的各語言詞表及建庫報告目錄')
    parser.add_argument('--source-base-url', default='', help='已發布的來源 TXT／TSV 目錄網址（GitHub blob 路徑）')
    args = parser.parse_args()
    base_url = args.source_base_url.strip()
    try:
        has_local_converter = (WORDTOOLS / 'convert.py').is_file()
        if args.registry is not None and not has_local_converter:
            raise ValueError('指定檔案工作簿需要本機轉檔工具，版本庫可直接使用 data/_來源.json')
        if has_local_converter and (args.registry is not None or args.data.resolve() == (TABLES / 'data').resolve()):
            from wordtools.convert import convert
            from wordtools.tables.registry import find_registry

            registry = args.registry or find_registry()
            if registry is not None:
                convert(registry, WORDTOOLS / 'originals', args.data, from_tsv=True)
        if base_url:
            parsed = urlsplit(base_url)
            if parsed.scheme != 'https' or not parsed.hostname or parsed.username or parsed.query or parsed.fragment:
                raise ValueError('來源目錄網址必須是 HTTPS 網址，且不含帳號、參數或片段')
            base_url = base_url.rstrip('/') + '/'
        summaries = build(args.data, args.corrections, args.output, args.report_dir, base_url)
    except (ValueError, KeyError, OSError, sqlite3.Error, csv.Error) as error:
        parser.exit(1, f'詞表建庫失敗：{error}\n')
    for row in summaries:
        print(f'{row["label"]} {row["entries"]} 條')
    if summaries:
        數 = len(summaries)
        print("詞表數", 數)
        open(f"{WORDTOOLS}/count.txt", "w").write(f"{數}")
    print(args.output)


if __name__ == '__main__':
    main()
