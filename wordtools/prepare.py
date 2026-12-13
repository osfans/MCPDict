#!/usr/bin/env python3
"""将已校改的 Excel／标准 TSV 按词表档案准备为统一四列来源。"""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import tempfile
import unicodedata

WORDTOOLS = Path(__file__).resolve().parent
PROJECT = WORDTOOLS.parent
sys.path[:0] = [str(PROJECT), str(PROJECT / 'tools')]
from wordtools.tables.source import header_mapping, text, validate_source_filename
from wordtools.tables.registry import ACTIVE, ordered, read_registry, write_registry
from wordtools.tables.preprocess import BOOKS, PROFILES


def title_key(filename):
    stem = Path(filename).stem.strip()
    match = re.fullmatch(r'\[([^\]]+)\]\[[^\]]*\]', stem)
    if match:
        stem = match[1]
    stem = stem.replace('《', '').replace('》', '').split('--社会')[0]
    if stem.endswith('·方言'):
        stem = stem[:-3]
    return re.sub(r'\s+', '', unicodedata.normalize('NFKC', stem))


def find_processed(directory, record):
    names = [record.get('原稿文件名', ''), record.get('文件名', '')]
    for name in names:
        if not name:
            continue
        for suffix in ('.tsv', '.xlsx'):
            candidate = directory / (Path(name).stem + suffix)
            if candidate.is_file():
                return candidate
    keys = {title_key(name) for name in names if name}
    matches = [p for p in directory.iterdir() if p.is_file()
               and p.suffix.lower() in ('.xlsx', '.tsv')
               and title_key(p.name) in keys]
    if len(matches) != 1:
        raise ValueError(f'{record["簡稱"]} 对应的已整理来源不唯一或不存在：'
                         + (', '.join(p.name for p in matches) or str(record['文件名'])))
    return matches[0]


def is_headerless(record, source):
    if str(record.get('無表頭', '')).strip().lower() in ('是', '1', 'true', '☑', '✓'):
        return True
    profile = BOOKS.get(source.stem)
    return bool(profile and PROFILES.get(profile, (None, {}))[1].get('force_headerless'))


def excel_rows(source, record):
    from openpyxl import load_workbook
    workbook = load_workbook(source, read_only=True, data_only=True)
    try:
        sheet_name = record.get('整理工作表') or record.get('工作表')
        if sheet_name and sheet_name not in workbook.sheetnames:
            raise ValueError(f'{source.name} 找不到工作表：{sheet_name}')
        sheet = workbook[sheet_name] if sheet_name else workbook['词表'] if '词表' in workbook.sheetnames else workbook.worksheets[0]
        names = []
        mapping = None
        if is_headerless(record, source):
            mapping = {key: int(record.get(field) or default) - 1
                       for key, field, default in [('head', '詞語列', 1), ('ipa', '讀音列', 2), ('definition', '注釋列', 3)]}
            mapping.update(spelling=None)
        result = []
        extra_rows = 0
        for number, values in enumerate(sheet.values, 1):
            cells = [text(v) for v in values]
            if not any(cells):
                continue
            if mapping is None:
                names = cells
                mapping = header_mapping(names)
                if mapping['head'] is None or mapping['ipa'] is None:
                    raise ValueError(f'{source.name} {sheet.title}!行{number} 缺少词语／音标表头')
                continue
            def get(key):
                column = mapping.get(key)
                return cells[column] if column is not None and 0 <= column < len(cells) else ''
            used = {mapping.get(key) for key in ('head', 'ipa', 'definition', 'spelling')}
            note = get('definition')
            extra = [((names[i] + '：') if i < len(names) and names[i] else '') + value
                     for i, value in enumerate(cells) if i not in used and value]
            if extra:
                extra_rows += 1
                note = '\n'.join(filter(None, [note, *extra]))
            result.append([get('head'), get('ipa'), note, get('spelling')])
        if mapping is None or not result:
            raise ValueError(f'{source.name} 没有可读取的词表内容')
        return result, sheet.title, extra_rows
    finally:
        workbook.close()


def standard_rows(source):
    with source.open(encoding='utf-8-sig', newline='') as stream:
        rows = list(csv.reader(stream, delimiter='\t', strict=True))
    if not rows:
        raise ValueError(f'{source.name} 为空')
    mapping = header_mapping([c.lstrip('#') for c in rows.pop(0)])
    if mapping['head'] is None or mapping['ipa'] is None:
        raise ValueError(f'{source.name} 第一行须有词语、音标表头')
    output = []
    for row in rows:
        if not any(c.strip() for c in row):
            continue
        output.append([text(row[mapping[key]]) if mapping.get(key) is not None and mapping[key] < len(row) else ''
                       for key in ('head', 'ipa', 'definition', 'spelling')])
    return output, '', 0


def prepare(registry, directory, data, output_registry):
    if registry.suffix.lower() == '.json':
        original = json.loads(registry.read_text(encoding='utf-8-sig'))
        if not isinstance(original, dict):
            raise ValueError('词表档案 JSON 必须以简称为键')
        records = [dict(row) for row in original.values()]
    else:
        records = read_registry(registry)
    selected = [r for r in records if text(r.get('是否有人在做')) in ACTIVE]
    if not selected:
        raise ValueError('没有已做／重做词表')
    directory = directory.resolve()
    data.mkdir(parents=True, exist_ok=True)
    summaries, manifest, filenames = [], [], set()
    with tempfile.TemporaryDirectory(prefix='prepared-', dir=data.parent) as folder:
        staging = Path(folder)
        for original in ordered(selected):
            record = dict(original)
            source = find_processed(directory, record)
            rows, sheet, extra_rows = excel_rows(source, record) if source.suffix.lower() == '.xlsx' else standard_rows(source)
            filename = source.stem + '.tsv'
            validate_source_filename(filename)
            if filename.casefold() in filenames:
                raise ValueError('多个语言使用同一来源文件：' + filename)
            filenames.add(filename.casefold())
            with (staging / filename).open('w', encoding='utf-8', newline='') as stream:
                writer = csv.writer(stream, delimiter='\t', lineterminator='\n')
                writer.writerow(('詞語', '音標', '解釋', '拼音'))
                writer.writerows(rows)
            record.setdefault('檔案原文件名', record['文件名'])
            record['文件名'] = filename
            record['原稿文件名'] = source.name
            record['原稿SHA256'] = hashlib.sha256(source.read_bytes()).hexdigest()
            record['詞表格式'] = 'TSV'
            record['整理工作表'] = sheet
            record['跳過行數'] = 0
            for key in ('預處理', '解析器', '詞表解析器', '工作表', '末段', '無表頭', '詞語列', '讀音列', '注釋列'):
                record.pop(key, None)
            manifest.append(record)
            summaries.append(dict(label=record['簡稱'], source=source.name, file=filename,
                                  rows=len(rows), extra_columns_preserved=extra_rows))
        write_registry(staging / '_詞表檔案.json', manifest)
        (staging / '_來源.json').write_text(json.dumps(dict(schema=1, sources=manifest), ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        for record in manifest:
            os.replace(staging / record['文件名'], data / record['文件名'])
        os.replace(staging / '_來源.json', data / '_來源.json')
        output_registry.parent.mkdir(parents=True, exist_ok=True)
        os.replace(staging / '_詞表檔案.json', output_registry)
    return summaries


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--processed-dir', required=True, type=Path)
    parser.add_argument('--registry', type=Path, default=WORDTOOLS / 'tables/_詞表檔案.json')
    parser.add_argument('--data', type=Path, default=WORDTOOLS / 'tables/data')
    parser.add_argument('--output-registry', type=Path, default=WORDTOOLS / 'tables/_詞表檔案.json')
    args = parser.parse_args()
    try:
        rows = prepare(args.registry, args.processed_dir, args.data, args.output_registry)
    except (ValueError, KeyError, OSError, csv.Error) as error:
        parser.exit(1, f'准备标准词表失败：{error}\n')
    for row in rows:
        print(f'{row["label"]}：{row["rows"]} 条，{row["source"]} → {row["file"]}'
              + (f'；保留附加列 {row["extra_columns_preserved"]} 行' if row['extra_columns_preserved'] else ''))
    print(f'已准备 {len(rows)} 个语言的标准 TSV 来源')


if __name__ == '__main__':
    main()
