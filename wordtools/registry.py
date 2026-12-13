#!/usr/bin/env python3
"""將「詞表檔案」中標為「已做／重做」的記錄生成 JSON，供來源轉檔及建庫使用。"""
import argparse
import sys
from pathlib import Path

WORDTOOLS = Path(__file__).resolve().parent
PROJECT = WORDTOOLS.parent
sys.path[:0] = [str(PROJECT), str(PROJECT / 'tools')]

from wordtools.tables.registry import JSON_NAME, find_registry, read_registry, write_registry


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--registry', type=Path, help='主工作簿完整路徑')
    parser.add_argument('--output', type=Path, default=WORDTOOLS / 'tables' / JSON_NAME)
    parser.add_argument('--force', action='store_true', help='強制重新讀取工作簿')
    args = parser.parse_args()
    source = args.registry or find_registry()
    if source is None:
        parser.error('請用 --registry 指定含「詞表檔案」的 Excel 工作簿')
    if source.resolve() == args.output.resolve():
        parser.error('來源與輸出不能是同一個檔案')
    try:
        if source.suffix.lower()=='.json':
            records=read_registry(source)
            write_registry(args.output,records)
        else:
            records=read_registry(source,cache=args.output,force=args.force)
    except (ValueError, KeyError, OSError) as error:
        parser.exit(1, f'詞表檔案生成失敗：{error}\n')
    print(f'可建庫詞表（已做／重做）：{len(records)} 項')
    print(args.output)


if __name__ == '__main__':
    main()
