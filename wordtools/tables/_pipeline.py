"""Source units -> grouped layout preprocessing -> common parsing/validation."""
import csv
import io
import re
from itertools import groupby

from .source import Entry, ImportResult, Origin
from ._phonetics import HAN, TONES, CORNERS, normalize_reading, normalize_symbols, normalize_tone_numbers, reading, split_inline, syllable_count
from .preprocess.base import Unit, structured_tsv

CATEGORY = re.compile(r'^[一二三四五六七八九十百]+[、．.]\s*(.+)$')


def units_from_source(path, metadata, content):
    fmt = metadata['詞表格式'].upper()
    skip = int(metadata.get('跳過行數') or 0)
    if skip < 0:
        raise ValueError('跳過行數不能小於零')
    excluded, units = [], []
    if fmt == 'TXT':
        units = [Unit(raw, [Origin(f'行{n}', raw)]) for n, raw in enumerate(content.splitlines(), 1)
                 if n > skip and raw.strip()]
    else:
        rows = list(csv.reader(io.StringIO(content, newline=''), delimiter='\t', strict=True))
        if fmt in ('DOCX_INLINE', 'DOCX_EXAMPLES'):
            if not rows or rows.pop(0) != ['#段號', '原文']:
                raise ValueError(f'{path.name} 缺少 Word 正文 TSV 表頭')
            limit = int(metadata.get('末段') or 0)
            if limit < 0 or limit > len(rows):
                raise ValueError('末段超出原稿範圍')
            category = ''
            for n, row in enumerate(rows, 1):
                if len(row) != 2 or row[0] != str(n):
                    raise ValueError(f'{path.name} 段號不連續：段{n}')
                if n <= skip:
                    continue
                lines = row[1].splitlines()
                for k, raw in enumerate(lines, 1):
                    if not raw.strip():
                        continue
                    pos = f'段{n}' + (f'行{k}' if len(lines) > 1 else '')
                    heading = CATEGORY.fullmatch(raw.strip())
                    if heading:
                        category = heading[1].strip()
                    origin = Origin(pos, raw, category)
                    if limit and n > limit:
                        excluded.append(('音系例字附錄', origin))
                    elif heading or raw.startswith(('附記：', '附记：')):
                        excluded.append(('原稿分類或附記', origin))
                    else:
                        units.append(Unit(raw, [origin]))
        elif fmt == 'XLSX':
            if not rows or len(rows[0]) != 2 or rows[0][0] != '#工作表' or not rows[0][1]:
                raise ValueError(f'{path.name} 缺少 Excel 工作表名稱')
            prefix = rows.pop(0)[1] + '!'
            units = [Unit('\t'.join(row), [Origin(f'{prefix}行{n}', '\t'.join(row))], row)
                     for n, row in enumerate(rows, 1) if n > skip and any(v.strip() for v in row)]
        elif fmt == 'DOCX':
            if not rows or rows.pop(0) != ['#表號', '欄位（按原稿順序）']:
                raise ValueError(f'{path.name} 缺少 Word 表格 TSV 表頭')
            for number, group in groupby(rows, key=lambda r: r[0] if r else ''):
                if not number.isdecimal() or int(number) < 1:
                    raise ValueError('無效的 Word 表號')
                for n, row in enumerate(group, 1):
                    if n > skip and any(v.strip() for v in row[1:]):
                        units.append(Unit('\t'.join(row[1:]), [Origin(f'表{number}!行{n}', '\t'.join(row[1:]))], row[1:]))
        elif fmt == 'TSV':
            units = [Unit('\t'.join(row), [Origin(f'行{n}', '\t'.join(row))], row)
                     for n, row in enumerate(rows, 1) if n > skip and any(v.strip() for v in row)]
        else:
            raise ValueError(f'不支援來源格式：{fmt}')
    return units, excluded


def read_source(path, metadata, corrections, content):
    units, excluded = units_from_source(path, metadata, content)
    pending = dict(corrections)
    for unit in units:
        position = unit.origins[0].location
        if position in pending:
            expected, unit.fixed = pending.pop(position)
            if expected.strip() != unit.text.strip():
                raise ValueError(f'{path.name} {position} 原文與校對表不符')
    if pending:
        raise ValueError(f'{path.name} 找不到校對位置：{", ".join(pending)}')
    profile = metadata.get('預處理') or metadata.get('解析器') or metadata.get('詞表解析器')
    if metadata['詞表格式'].upper() == 'TSV' and not profile:
        prepared = structured_tsv(units, metadata)
    else:
        try:
            from .preprocess import resolve
        except ImportError as error:
            raise ValueError('此來源需要本機預處理，請先整理為標準 TSV') from error
        prepared = resolve(path, metadata)(units, metadata)
    result = ImportResult(review=prepared.review, excluded=excluded + prepared.excluded,
                          preprocessor=prepared.name, operations=prepared.operations,spelling_system=prepared.spelling_system)
    for candidate in prepared.candidates:
        try:
            if candidate.mode == 'fields':
                head, ipa, note = candidate.head, candidate.ipa, candidate.definition
            elif candidate.mode == 'body':
                ipa, note = reading(candidate.value, candidate.allow_placeholder)
                head = candidate.head
                note = '\n'.join(filter(None, (candidate.prefix.strip(), note, candidate.definition)))
            else:
                head, ipa, note = split_inline(candidate.value.strip(), candidate.allow_placeholder)
                note = '\n'.join(filter(None, (candidate.prefix.strip(), note, candidate.definition)))
            head, ipa, note = (v.strip() for v in (head, ipa, note))
            spelling=candidate.spelling.strip()
            if candidate.reading_system=='jyutping':
                from ._jyutping import to_ipa
                spelling=ipa
                try:
                    ipa=to_ipa(spelling)
                except ValueError as error:
                    ipa=''
                    result.review.extend(('粵拼轉寫待核對（原拼音已保留）：'+str(error),o) for o in candidate.origins)
            normalized = normalize_symbols(ipa)
            if normalized != ipa:
                result.operations.extend(('按字表共用正形與正音表統一音標', o) for o in candidate.origins)
                ipa = normalized
            normalized = normalize_reading(ipa)
            if normalized != ipa:
                result.operations.extend(('整理音節、連接符及括號空格與音節首零聲母', o) for o in candidate.origins)
                ipa = normalized
            normalized = normalize_tone_numbers(ipa, metadata)
            if normalized != ipa:
                result.operations.extend(('按詞表使用調值設定將數字與調值間連字號轉為上標', o) for o in candidate.origins)
                ipa = normalized
            if not head:
                raise ValueError('缺少詞形')
            # A transcription placeholder is not a Chinese gloss in the IPA field.
            if HAN.search(ipa.replace('□', '')):
                raise ValueError('讀音欄混有漢字，字音義邊界需核對')
            if re.match(r'^[-⁻][0-9⁰¹²³⁴⁵⁶⁷⁸⁹]', note):
                raise ValueError('變調尾碼落入解釋欄，需核對')
            result.entries.append(Entry(head, ipa, note, list(dict.fromkeys(candidate.origins)),spelling=spelling,remark=candidate.remark.strip()))
            if '□' in ipa:
                result.review.extend(('讀音含缺字符號，保留原文待核對', o) for o in candidate.origins)
            if ipa and not any(c in TONES | CORNERS for c in ipa):
                result.review.extend(('讀音未標調值或調號（未猜補）', o) for o in candidate.origins)
            count = syllable_count(ipa)
            if count is not None and HAN.fullmatch(head) is None and re.fullmatch(r'[\u3400-\u9fff□〇]+', head):
                lengths = {len(head)}
                if '儿' in head or '兒' in head:
                    lengths.add(len(head.replace('儿', '').replace('兒', '')))
                if count not in lengths:
                    result.review.extend(('詞形字數與帶調音節數不一致（含合音等可能，保留待核對）', o) for o in candidate.origins)
        except ValueError as error:
            result.review.extend((str(error), o) for o in candidate.origins)
    return result
