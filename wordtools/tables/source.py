"""Shared entry and provenance types for wordlist parsers."""
from dataclasses import dataclass, field


ACTIVE = {'已做', '重做'}


@dataclass(frozen=True)
class Origin:
    location: str
    raw: str
    category: str = ''


@dataclass
class Entry:
    head: str
    ipa: str
    definition: str
    origins: list[Origin] = field(default_factory=list)
    spelling: str = ''
    remark: str = ''


@dataclass
class ImportResult:
    entries: list[Entry] = field(default_factory=list)
    review: list[tuple[str, Origin]] = field(default_factory=list)
    excluded: list[tuple[str, Origin]] = field(default_factory=list)
    preprocessor: str = ''
    operations: list[tuple[str, Origin]] = field(default_factory=list)
    spelling_system: str = ''


def text(value):
    return '' if value is None else str(value).replace('\r\n', '\n').replace('\r', '\n').strip()


def ordered(records):
    return sorted(records, key=lambda record: text(record.get('音典排序')))


def validate_label(label):
    if not label or label.endswith('.') or any(ord(char) < 32 or char in '<>:"/\\|?*' for char in label):
        raise ValueError(f'簡稱包含無法用在詞表檔名的字元：{label}')


def validate_source_filename(filename):
    # Sources are flat files so links, manifests and builds resolve identically.
    validate_label(filename)
    if filename in ('.', '..') or not filename.lower().endswith(('.tsv', '.txt')):
        raise ValueError(f'來源文件名必須是同目錄的 TXT 或 TSV：{filename}')


HEADERS = {
    'head': ('詞語', '词语', '詞條', '词条', '詞頭', '词头', '詞目', '词目', '漢字', '汉字', '方言字'),
    'ipa': ('讀音', '读音', '音標', '音标', '拼音'),
    'definition': ('解釋', '解释', '釋義', '释义', '普通話釋義', '普通话释义'),
    'remark': ('注釋', '註釋', '注释', '註释', '備註', '备注'),
    'category': ('分類', '分类'),
    'spelling': ('拼音', '拼寫', '拼写', '原文拼寫', '原書拼音'),
}


WORDLIST_COLUMNS = ('汉字', '音标', '释义', '注释', '拼音')


def header_mapping(names):
    """Prefer an explicit 音標 over legacy 拼音-as-reading headers."""
    result={key:next((i for i,name in enumerate(names) if name in aliases),None)
            for key,aliases in HEADERS.items()}
    # Old standard files used 注释 for the definition. A separate 釋義 column takes priority.
    if result['definition'] is None and len(names) in (3,4) and names[2] in ('注釋','註釋','注释','註释'):
        result['definition']=2
        result['remark']=next((i for i,n in enumerate(names) if i!=2 and n in HEADERS['remark']),None)
    explicit=next((i for i,name in enumerate(names) if name in HEADERS['ipa'] and name!='拼音'),None)
    if explicit is not None:
        result['ipa']=explicit
    elif result['ipa']==result['spelling']:
        result['spelling']=None  # Legacy three-column source headed 詞語/拼音/解釋.
    return result


def read_rows(path, rows, prefix, metadata):
    result = ImportResult()
    header = None
    without_header = str(metadata.get('無表頭', '')).lower() in ('是', '1', 'true', '✓', '☑')
    if without_header:
        header = {field: int(metadata.get(key) or default) - 1
                  for field, key, default in (('head', '詞語列', 1), ('ipa', '讀音列', 2), ('definition', '注釋列', 3))}
        if any(column < 0 for column in header.values()):
            raise ValueError('來源欄位位置須從 1 開始')
        header.update(remark=None, category=None,spelling=None)
    skip = int(metadata.get('跳過行數') or 0)
    for number, values in enumerate(rows, start=1):
        row = [text(value) for value in values]
        if number <= skip or not any(row):
            continue
        if header is None:
            header = header_mapping(row)
            if any(header[field] is None for field in ('head', 'ipa', 'definition')):
                raise ValueError(f'{path.name} {prefix}行{number} 缺少詞頭、讀音或釋義欄')
            continue
        def value(field):
            column = header[field]
            return row[column] if column is not None and column < len(row) else ''
        origin = Origin(f'{prefix}行{number}', '\t'.join(row), value('category'))
        head, ipa = value('head'), value('ipa')
        definition, remark = value('definition'), value('remark')

        spelling=value('spelling')
        if not head:
            result.review.append(('缺少詞頭', origin))
            continue
        result.entries.append(Entry(head, ipa, definition, [origin],spelling=spelling,remark=remark))
    return result
