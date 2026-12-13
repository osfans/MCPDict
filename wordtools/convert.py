#!/usr/bin/env python3
"""Export registered source documents without parsing word entries; match sources for release."""
import argparse
import csv
import hashlib
import json
import os
import sys
import tempfile
from pathlib import Path


WORDTOOLS = Path(__file__).resolve().parent
PROJECT = WORDTOOLS.parent
WORKBOOK_NAME = '漢字音典字表檔案（長期更新）.xlsx'
FORMATS = {'TXT', 'TSV', 'XLSX', 'DOCX', 'DOCX_INLINE', 'DOCX_EXAMPLES'}
sys.path.insert(0, str(PROJECT))
sys.path.insert(0, str(PROJECT / 'tools'))

from wordtools.tables._docx import export_docx
from wordtools.tables._xlsx import export_xlsx
from wordtools.tables.source import validate_label, validate_source_filename
from wordtools.tables.registry import ACTIVE, find_registry, ordered, owner_details


def resolve_original(directory, filename):
    directory = directory.resolve()
    exact = (directory / filename).resolve()
    if not exact.is_relative_to(directory):
        raise ValueError(f'檔名超出來源目錄：{filename}')
    if exact.is_file():
        return exact
    # Same candidate sequence as tools/tables/_表.py::表.find, including
    # literal brackets, downloaded (1)/(12) names and dated suffixes.
    found=owner_details().findSourceFiles(str(directory/filename)) or []
    matches=sorted({Path(p).resolve() for p in found
                    if Path(p).is_file() and Path(p).resolve().is_relative_to(directory)})
    if len(matches)==1:return matches[0]
    if matches:raise ValueError(f'{filename} 對應多份來源：{", ".join(p.name for p in matches)}')
    raise FileNotFoundError(f'來源找不到：{filename}')


def saved_sources(data):
    path = data / '_來源.json'
    if not path.is_file():
        return []
    manifest = json.loads(path.read_text(encoding='utf-8-sig'))
    if manifest.get('schema') != 1 or not isinstance(manifest.get('sources'), list):
        raise ValueError('現有 _來源.json 無效，請從詞表檔案重新生成')
    return manifest['sources']


def published_source(data, record, previous):
    registered = record['文件名']
    converted = str(Path(registered).with_suffix('.tsv'))
    candidates = [registered, converted] if Path(registered).suffix.lower() in ('.txt', '.tsv') else [converted]
    # Older manifests used the short label as the source filename. Reuse that
    # name only when it still belongs to this registered original document.
    if previous and (previous.get('原稿文件名') == registered
                     or previous.get('文件名') == registered):
        candidates.append(previous['文件名'])
    for filename in dict.fromkeys(candidates):
        try:
            source = resolve_original(data, filename)
        except FileNotFoundError:
            continue
        validate_source_filename(source.relative_to(data).as_posix())
        return source
    raise FileNotFoundError(f'{record["簡稱"]} 找不到已上傳的 TXT／TSV：'
                            f'{registered}（也接受同名 .tsv）')


def convert(registry, originals, data, from_tsv=False):
    data = data.resolve()
    saved = saved_sources(data)
    previous = {row['簡稱']: row for row in saved}
    if registry is not None:
        # Building from an existing JSON manifest needs only the standard library.
        from wordtools.tables.registry import read_registry
        records = read_registry(registry)
    elif from_tsv and previous:
        records = [dict(row) for row in saved]
    else:
        raise ValueError('請用 --registry 指定含「詞表檔案」的工作簿；'
                         '發布建庫也可使用已提交的 _來源.json')
    sources, labels, names, filenames = [], set(), set(), set()
    data.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='word-sources-', dir=data.parent) as temporary:
        staging = Path(temporary)
        for record in ordered(records):
            # Legacy manifests without a status remain readable. Once present,
            # the archive's status is authoritative, even for cached sources.
            if '是否有人在做' in record and record['是否有人在做'].strip() not in ACTIVE:
                continue
            label, name, registered = (record[key] for key in ('簡稱', '語言', '文件名'))
            validate_label(label)
            if not name or label in labels:
                raise ValueError(f'語言或簡稱為空或重複：{name} / {label}')
            labels.add(label)
            names.add(name)
            old = previous.get(label, {})
            if old.get('原稿文件名') == registered or old.get('文件名') == registered:
                # Do not lose source-specific import controls when an updated
                # workbook omits those optional columns. An explicit cell wins.
                for field in ('工作表', '末段', '無表頭', '詞語列', '讀音列', '注釋列',
                              '預處理', '解析器', '詞表解析器'):
                    if field not in record and field in old:
                        record[field] = old[field]
            try:
                source = (published_source(data, record, previous.get(label)) if from_tsv
                          else resolve_original(originals, registered))
            except FileNotFoundError as error:
                print(f'{label} 未找到來源，跳過：{error}',file=sys.stderr)
                continue
            extension = source.suffix.lower()
            # The upload suffix is a container, not the parser selection.
            original_extension = Path(record.get('原稿文件名') or registered).suffix.lower()
            layout = (record.get('詞表格式') or original_extension[1:]).upper()
            if layout not in FORMATS:
                raise ValueError(f'{label} 的詞表格式 {layout} 尚未支援')
            filename = source.name if from_tsv else source.stem + '.tsv'
            validate_source_filename(filename)
            if filename.casefold() in filenames:
                raise ValueError(f'來源檔名重複：{filename}')
            filenames.add(filename.casefold())
            record['詞表格式'] = layout
            record['文件名'] = filename
            if from_tsv:
                source.read_bytes().decode('utf-8-sig')
                old = previous.get(label, {})
                record.setdefault('原稿文件名', registered)
                if old.get('原稿文件名') == record['原稿文件名'] and old.get('原稿SHA256'):
                    record.setdefault('原稿SHA256', old['原稿SHA256'])
            else:
                record['原稿文件名'] = source.relative_to(originals.resolve()).as_posix()
                record['原稿SHA256'] = hashlib.sha256(source.read_bytes()).hexdigest()
                destination = staging / filename
                if extension in ('.txt', '.tsv') and layout in ('TXT', 'TSV'):
                    raw = source.read_bytes()
                    raw.decode('utf-8-sig')
                    destination.write_bytes(raw)
                else:
                    with destination.open('w', encoding='utf-8', newline='') as stream:
                        writer = csv.writer(stream, delimiter='\t', lineterminator='\r\n')
                        if extension == '.docx' and layout in ('DOCX', 'DOCX_INLINE', 'DOCX_EXAMPLES'):
                            export_docx(source, record, writer)
                        elif extension == '.xlsx' and layout == 'XLSX':
                            export_xlsx(source, record, writer)
                        else:
                            raise ValueError(f'{label} 的詞表格式 {layout} 與 {source.name} 不符')
            sources.append(record)
        if not sources:
            raise ValueError('詞表檔案沒有登記可收錄來源')
        manifest_path = staging / '_來源.json'
        manifest_path.write_text(json.dumps({'schema': 1, 'sources': sources}, ensure_ascii=False, indent=2)
                                 + '\n', encoding='utf-8')
        if not from_tsv:
            for record in sources:
                filename = record['文件名']
                os.replace(staging / filename, data / filename)
        os.replace(manifest_path, data / manifest_path.name)
    return sources


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--registry', type=Path, help='主工作簿或生成的詞表檔案 JSON 路徑')
    parser.add_argument('--originals', type=Path, default=WORDTOOLS / 'originals')
    parser.add_argument('--data', type=Path, default=WORDTOOLS / 'tables' / 'data')
    parser.add_argument('--from-tsv', action='store_true', help='只讀取已上傳的 TXT／TSV，不需要原稿')
    args = parser.parse_args()
    registry = args.registry
    if registry is None:
        registry = find_registry()
    try:
        for record in convert(registry, args.originals, args.data, args.from_tsv):
            print(f'{record.get("原稿文件名", record["文件名"])} → {record["文件名"]}')
    except (ValueError, KeyError, OSError) as error:
        parser.exit(1, f'詞表轉檔失敗：{error}\n')


if __name__ == '__main__':
    main()
