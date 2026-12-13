"""Word 正文依問題歸類：普通詞條、例句續段、斷段、同段多詞及字音交錯。"""
import re

from .base import Prepared, Unit, fixed, join_verified
from .corrections import HEJIANG, GUOYUAN, LUOTIAN, GUANGCHANG, DAZHOU, ZIZHOU
from ..source import Origin
from .._phonetics import BRACKETS, CORNERS, split_inline, start

# 一、正文與獨立例句；合江的已核驗例外由登記選項傳入。

def paragraphs(units, metadata, name, examples=False, overrides=None):
    prepared = Prepared(name)
    overrides = overrides or {}
    last = None
    for unit in units:
        if last and unit.origins[0].category != last.origins[-1].category:
            last = None
        if fixed(unit, prepared):
            last = prepared.candidates[-1]
            continue
        if unit.text.strip() in overrides:
            prepared.fields(unit, *overrides[unit.text.strip()])
            prepared.log(unit, '按已核對原文分離詞形、讀音與解釋')
            last = prepared.candidates[-1]
            continue
        try:
            split_inline(unit.text.strip())
        except ValueError:
            value = unit.text.strip()
            if examples and last and start(value) is None and (len(value) > 6 or any(c in value for c in '～~。？！；①②③')):
                last.definition = '\n'.join(filter(None, (last.definition, value)))
                last.origins.extend(unit.origins)
                prepared.log(unit, '接回本來源明確的獨立例句段')
            else:
                prepared.problem(unit, '詞形或讀音邊界待核對')
        else:
            # Keep examples separately until common parsing has found the IPA end.
            prepared.inline(unit)
            last = prepared.candidates[-1]
    return prepared

# 二、斷段類共用接續；各原書僅限定已核驗的原文與必要例外。
DAZHOU_HEADING = re.compile(r'^(?:[（）()]+\s|[壹贰叁肆伍陆柒捌玖拾]+(?:\s|$))')

def wrapped_paragraphs(units, metadata, name, pairs, headings=(), dazhou=False, luotian=False):
    prepared = Prepared(name)
    for unit in join_verified(units, pairs, prepared):
        if fixed(unit, prepared):
            continue
        value = unit.text.strip()
        if dazhou:
            if DAZHOU_HEADING.match(value) or value == '0':
                prepared.skip(unit, '原書分類或孤立頁碼標記')
            elif re.search(r'[\ue000-\uf8ff]', value):
                prepared.problem(unit, '原文含未識別的私用字元，請核對字形；不猜補缺字')
            else:
                prepared.inline(unit)
            continue
        if value in headings:
            prepared.skip(unit, '原書分類標題')
            continue
        value = unit.text
        if luotian and value.startswith('不快活/过不得pu213 kʰuai2 5 '):
            value = value.replace('kʰuai2 5 ', 'kʰuai25 ', 1)
            prepared.log(unit, '接回已核驗的跨段調值空格')
        prepared.inline(unit, value)
    return prepared

# 三、同段多詞：固原保留專用的詞條分界判定，與其他書的例句分開。

NEXT_ENTRY = re.compile(r'(?<=[。；])([\u3400-\u9fff□〇]{1,10})(?=[A-Za-z\u00c0-\u02ff\u1d00-\u1dbfεβγθχ])')

def multiple_entries(units, metadata):
    prepared = Prepared('固原Word')
    units = join_verified(units, GUOYUAN, prepared)
    for unit in units:
        if fixed(unit, prepared):
            continue
        if unit.text.strip() == '软不拉嗒形容很软的样子。':
            prepared.fields(unit, '软不拉嗒', '', '形容很软的样子。')
            prepared.log(unit, '按原文保留無讀音的獨立解釋詞條')
            continue
        positions = [0]
        for match in NEXT_ENTRY.finditer(unit.text):
            # Never split inside a quotation or parenthetical reference.
            before = unit.text[:match.start()]
            if any(before.count(a) != before.count(b) for a, b in (('“','”'), ('「','」'), ('（','）'), ('(',')'), ('《','》'))):
                continue
            try:
                head, ipa, note = split_inline(unit.text[match.start():])
            except ValueError:
                continue
            if any(c.isdigit() for c in ipa) and not any(cue in head for cue in ('也说', '又叫', '读作', '旧称', '又作')):
                positions.append(match.start())
        positions.append(len(unit.text))
        for a, b in zip(positions, positions[1:]):
            prepared.inline(unit, unit.text[a:b])
        if len(positions) > 2:
            prepared.log(unit, '按本書句末後的完整詞形與帶調讀音拆分粘連詞條')
    return prepared

# 四、正文與 Tab 混排：沿用原來已明確分欄的字音義。

def mixed_columns(units, metadata):
    prepared = Prepared('松桃')
    for unit in units:
        if fixed(unit, prepared):
            continue
        cells = unit.text.strip().split('\t')
        if len(cells) in (2, 3):
            if cells[1].strip():
                prepared.body(unit, cells[0], cells[1])
                prepared.candidates[-1].definition = cells[2] if len(cells) == 3 else ''
            else:
                prepared.fields(unit, cells[0], '', cells[2] if len(cells) == 3 else '')
        else:
            prepared.inline(unit)
    return prepared

# 五、段內多行與整句交錯：子洲的諺語、歇後語保留完整句子。

HEADING = re.compile(r'^(?:[（(]?[一二三四五六七八九十]+[）)、．.])')

def interleaved(value):
    """This book prints each proverb clause followed by that clause's IPA."""
    heads, readings = [], []
    while value.strip():
        head, ipa, _ = split_inline(value)
        position = start(value)
        while position and value[position-1] in CORNERS:
            position -= 1
        if position and value[position-1] in BRACKETS:
            position -= 1
        end = position + len(ipa)
        if value[position:end] != ipa:
            raise ValueError('整句交錯排列的字音邊界需核對')
        heads.append(head)
        readings.append(ipa)
        value = value[end:].strip()
    return ''.join(heads), ' '.join(readings), ''

def interleaved_paragraphs(units, metadata):
    result = Prepared('子洲磚廟')
    kept = []
    category = ''
    for unit in units:
        value = unit.text.strip()
        if HEADING.match(value):
            category = value
            result.skip(unit, '原書分類標題')
            continue
        if value.isdecimal():
            result.skip(unit, '原書頁碼')
            continue
        origins = [Origin(o.location, o.raw, category or o.category) for o in unit.origins]
        kept.append(Unit(unit.text, origins, unit.cells, unit.fixed))
    for unit in join_verified(kept, ZIZHOU, result):
        if fixed(unit,result):
            continue
        if unit.text.strip() == 'tʰəʔ4 定语他的':
            result.body(unit, '他', 'tʰəʔ4 定语他的')
            result.log(unit, '按原表相鄰的「他」保留定語變讀為另一條')
            continue
        value = unit.text
        labels = re.findall(r'<(?:新|老)>',value)
        value = re.sub(r'<(?:新|老)>','',value)
        if '谚语' in unit.origins[0].category or '歇后语' in unit.origins[0].category:
            try:
                result.fields(unit,*interleaved(value))
                result.log(unit,'按本書整句各分句交錯的字音次序合成同一條')
            except ValueError:
                result.problem(unit,'諺語或歇後語的整句字音邊界需核對')
        elif value.startswith('嘴/口抿住/定') and '嘴/口合住/定' in value and '努嘴' in value:
            for part in re.split(r'(?=嘴/口合住/定|努嘴)',value):
                result.inline(unit,part)
            result.log(unit,'分開已核驗的三個粘連動作詞條')
        else:
            result.inline(unit,value,prefix='、'.join(labels))
    return result

# 六、各來源選擇共用的處理類別；同類 Word 不再各佔一個檔案。
PROFILES = {
    'hejiang': (paragraphs, {'name': '合江', 'overrides': HEJIANG}),
    'xifeng': (paragraphs, {'name': '息烽'}),
    'yuzhou': (paragraphs, {'name': '禹州', 'examples': True}),
    'songtao': (mixed_columns, {}),
    'guangchang': (wrapped_paragraphs, {'name': '廣昌', 'pairs': GUANGCHANG}),
    'luotian': (wrapped_paragraphs, {'name': '羅田勝利', 'pairs': LUOTIAN,
                 'headings': ('天文', '昆虫', '蔬菜', '时间', '（2）虫类'), 'luotian': True}),
    'dazhou': (wrapped_paragraphs, {'name': '達州', 'pairs': DAZHOU, 'dazhou': True}),
    'guoyuan': (multiple_entries, {}),
    'zizhou': (interleaved_paragraphs, {}),
}
