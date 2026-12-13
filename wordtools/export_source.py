#!/usr/bin/env python3
"""只導出來源 TSV，不拆詞條、讀音或注釋。"""
import argparse
import csv
import os
import sys
import tempfile
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(PROJECT))

from wordtools.tables._docx import export_docx
from wordtools.tables._xlsx import export_xlsx

FORMATS = {
    '.docx': {'DOCX', 'DOCX_INLINE', 'DOCX_EXAMPLES'},
    '.xlsx': {'XLSX'}, '.txt': {'TXT'}, '.tsv': {'TXT', 'TSV', 'XLSX', 'DOCX', 'DOCX_INLINE', 'DOCX_EXAMPLES'},
}


def export(source, output, layout=None, sheet=''):
    source, output = source.resolve(), output.resolve()
    extension = source.suffix.lower()
    if source == output:
        raise ValueError('來源與輸出不能是同一個檔案')
    if extension == '.docx' and not layout:
        raise ValueError('Word 請用 --format 指定 DOCX（表格）、DOCX_INLINE（正文）或 DOCX_EXAMPLES（正文及例句）')
    layout = (layout or extension[1:]).upper()
    if layout not in FORMATS.get(extension, set()) or output.suffix.lower() != '.tsv':
        raise ValueError('來源格式與所選導出方式不符，或輸出副檔名不是 .tsv')
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='source-export-', dir=output.parent) as temporary:
        candidate = Path(temporary) / output.name
        if extension in ('.txt', '.tsv'):
            raw = source.read_bytes()
            raw.decode('utf-8-sig')
            candidate.write_bytes(raw)
        else:
            metadata = {'詞表格式': layout, '工作表': sheet}
            with candidate.open('w', encoding='utf-8', newline='') as stream:
                writer = csv.writer(stream, delimiter='\t', lineterminator='\n')
                if extension == '.docx':
                    export_docx(source, metadata, writer)
                else:
                    export_xlsx(source, metadata, writer)
        os.replace(candidate, output)
    return layout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path, help='單份 Word／Excel／TXT 原稿')
    parser.add_argument('--output', type=Path, required=True, help='來源 TSV 的輸出路徑')
    parser.add_argument('--format', dest='layout', choices=sorted(set().union(*FORMATS.values())))
    parser.add_argument('--sheet', default='', help='Excel 工作表名稱，預設第一張')
    args = parser.parse_args()
    try:
        layout = export(args.source, args.output, args.layout, args.sheet)
    except (ValueError, OSError, KeyError, ImportError) as error:
        parser.exit(1, f'來源導出失敗：{error}\n')
    print(f'已導出來源 TSV：{args.output}\n詞表格式保持為 {layout}，詞條解析在 make.py 建庫時執行。')


if __name__ == '__main__':
    main()
