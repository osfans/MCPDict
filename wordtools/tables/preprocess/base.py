"""Typed preprocessing records; original source text is kept in every origin."""
from dataclasses import dataclass, field
import re

from ..source import HEADERS, Origin, header_mapping


@dataclass
class Unit:
    text: str
    origins: list[Origin]
    cells: list[str] | None = None
    fixed: tuple[str, str, str] | None = None


@dataclass
class Candidate:
    origins: list[Origin]
    mode: str = 'inline'
    value: str = ''
    head: str = ''
    ipa: str = ''
    definition: str = ''
    prefix: str = ''
    allow_placeholder: bool = False
    spelling: str = ''
    reading_system: str = ''


@dataclass
class Prepared:
    name: str
    candidates: list[Candidate] = field(default_factory=list)
    review: list[tuple[str, Origin]] = field(default_factory=list)
    excluded: list[tuple[str, Origin]] = field(default_factory=list)
    operations: list[tuple[str, Origin]] = field(default_factory=list)
    spelling_system: str = ''

    def inline(self, unit, value=None, **kwargs):
        self.candidates.append(Candidate(unit.origins, value=unit.text if value is None else value, **kwargs))

    def fields(self, unit, head, ipa, note, spelling=''):
        self.candidates.append(Candidate(unit.origins, 'fields', head=head, ipa=ipa, definition=note,spelling=spelling))

    def body(self, unit, head, body, prefix='', reading_system=''):
        self.candidates.append(Candidate(unit.origins, 'body', value=body, head=head, prefix=prefix,reading_system=reading_system))

    def problem(self, unit, reason):
        self.review.extend((reason, origin) for origin in unit.origins)

    def skip(self, unit, reason):
        self.excluded.extend((reason, origin) for origin in unit.origins)

    def log(self, unit, operation):
        self.operations.extend((operation, origin) for origin in unit.origins)


def fixed(unit, prepared):
    if unit.fixed is None:
        return False
    prepared.fields(unit, *unit.fixed)
    prepared.log(unit, '套用原文核驗的人工校對')
    return True


def inline_units(units, metadata, name):
    prepared = Prepared(name)
    for unit in units:
        if not fixed(unit, prepared):
            prepared.inline(unit)
    return prepared


def columns(units, metadata, name, leading=False, repeated=False, headings=()):
    prepared = Prepared(name)
    for unit in units:
        if fixed(unit, prepared):
            continue
        raw = unit.text.lstrip(' \t\u3000') if leading else unit.text
        if raw.strip() in headings:
            prepared.skip(unit, '原表分類或表頭')
            continue
        cells = re.split(r'\t+', raw.strip()) if repeated else raw.split('\t')
        if len(cells) < 2 or (not repeated and len(cells) > 3):
            prepared.problem(unit, '原欄位需要核對')
            continue
        prepared.fields(unit, cells[0], cells[1], '\n'.join(cells[2:]))
    return prepared


def tables(units, metadata, name, force_headerless=False):
    prepared = Prepared(name)
    mapping = None
    previous_table = None
    headerless = force_headerless or str(metadata.get('無表頭', '')).lower() in ('是', '1', 'true', '✓', '☑')
    for unit in units:
        if metadata['詞表格式'].upper() == 'DOCX':
            table = unit.origins[0].location.split('!')[0]
            if table != previous_table:
                mapping = None
                previous_table = table
        if fixed(unit, prepared):
            continue
        cells = unit.cells or unit.text.split('\t')
        names = [v.strip().lstrip('#') for v in cells]
        header = header_mapping(names)
        if all(header[key] is not None for key in ('head', 'ipa', 'definition')):
            mapping = header
            prepared.skip(unit, '原表表頭')
            continue
        if mapping is None:
            if not headerless:
                prepared.problem(unit, '未找到表頭；無表頭來源請明確指定欄位')
                continue
            mapping = {key: int(metadata.get(field) or default)-1 for key, field, default in (
                ('head', '詞語列', 1), ('ipa', '讀音列', 2), ('definition', '注釋列', 3))}
            if any(v < 0 for v in mapping.values()):
                raise ValueError('欄位位置須從 1 開始')
            mapping.update(remark=None, category=None,spelling=None)
        def value(key):
            index = mapping[key]
            return cells[index] if index is not None and index < len(cells) else ''
        note = value('definition')
        if value('remark'):
            note = '\n'.join(filter(None, (note, '備註：' + value('remark'))))
        category = value('category')
        categorized = Unit(unit.text, [Origin(o.location, o.raw, category or o.category) for o in unit.origins], unit.cells, unit.fixed)
        prepared.fields(categorized, value('head'), value('ipa'), note,value('spelling'))
    return prepared


def structured_tsv(units, metadata):
    """Read two/three legacy columns and an optional fourth spelling column."""
    prepared = Prepared('通用三欄TSV')
    mapping = None
    for unit in units:
        if fixed(unit, prepared):
            continue
        cells = unit.cells or unit.text.split('\t')
        if len(cells) not in (2, 3, 4):
            raise ValueError(f'{unit.origins[0].location} 須為詞形、音標、解釋，第四欄拼音可選')
        if mapping is None:
            names = [v.strip().lstrip('\ufeff#') for v in cells]
            header = header_mapping(names)
            if sum(header[key] is not None for key in ('head','ipa','definition')) >= 2:
                if len(cells) == 2 and header['head'] is not None and header['ipa'] is not None:
                    header['definition']=2
                if any(header[key] is None for key in ('head','ipa','definition')):
                    raise ValueError('三欄詞表的表頭缺漏或重複')
                mapping = header
                prepared.skip(unit, '原表表頭')
                continue
            mapping = dict(head=0, ipa=1, definition=2,spelling=3 if len(cells)==4 else None)
        row = cells + [''] * (4-len(cells))
        prepared.fields(unit, *(row[mapping[key]] for key in ('head','ipa','definition')),
                        spelling=row[mapping['spelling']] if mapping['spelling'] is not None else '')
    return prepared


def join_verified(units, pairs, prepared):
    """Join only reviewed adjacent original-text pairs, not arbitrary Han lines."""
    result = []
    previous_raw = None
    for unit in units:
        key = (previous_raw, unit.text.strip())
        if result and result[-1].fixed is None and unit.fixed is None and key in pairs:
            previous = result[-1]
            separator = pairs[key]
            previous.text = previous.text.rstrip() + separator + unit.text.strip()
            previous.origins.extend(unit.origins)
            prepared.log(unit, '按已核對的相鄰原文接回斷段')
        else:
            result.append(Unit(unit.text, list(unit.origins), unit.cells, unit.fixed))
        previous_raw = unit.text.strip()
    return result
