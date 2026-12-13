"""TXT 依原稿排版歸類：三欄、縮進、括號讀音、連寫及帶標記詞條。"""
import re

from .base import Candidate, Prepared, columns, fixed, inline_units
from .._phonetics import start, split_inline

# 一、共用版式：縮進／重複 Tab／方括號讀音。

def indented(units, metadata, name, headings=(), notes=(), repairs=None):
    prepared = Prepared(name)
    repairs = repairs or {}
    for unit in units:
        if fixed(unit, prepared):
            continue
        raw = unit.text.lstrip(' \t\u3000')
        if raw.strip() in headings or (notes and raw.startswith(notes)):
            prepared.skip(unit, '原書分類或總體說明')
            continue
        cells = raw.split('\t')
        if raw.strip() in repairs:
            prepared.fields(unit, *repairs[raw.strip()])
            prepared.log(unit, '按已核對原文修復欄位')
        elif len(cells) in (2, 3):
            if cells[0].startswith('□') and start(cells[0]) is not None:
                try:
                    head, ipa, extra = split_inline(cells[0])
                except ValueError:
                    prepared.problem(unit, '缺字詞形與讀音需核對')
                else:
                    prepared.fields(unit, head, ipa, '\n'.join(filter(None, (extra, *cells[1:]))))
                    prepared.log(unit, '分開缺字符號後粘連的讀音')
            else:
                ipa = cells[1]
                note = '\n'.join(cells[2:])
                if ' 常指' in ipa:
                    ipa, tail = ipa.split(' 常指', 1)
                    note = '\n'.join(filter(None, ('常指' + tail, note)))
                    prepared.log(unit, '分開明確的「常指」解釋')
                prepared.fields(unit, cells[0], ipa, note)
        else:
            prepared.problem(unit, '縮進原欄位需要核對')
    return prepared

def repeated(units, metadata, name):
    prepared = columns(units, metadata, name, repeated=True)
    for candidate in prepared.candidates:
        if ' 例：' in candidate.ipa:
            candidate.ipa, example = candidate.ipa.split(' 例：', 1)
            candidate.definition = '\n'.join(filter(None, ('例：' + example, candidate.definition)))
            prepared.operations.extend(('分開讀音欄中明確的例句標記', o) for o in candidate.origins)
    return prepared

def bracketed(units, metadata, name):
    prepared = Prepared(name)
    for unit in units:
        if fixed(unit, prepared):
            continue
        pos = unit.text.find('[')
        end = unit.text.find(']', pos + 1)
        if pos <= 0 or end < 0:
            prepared.problem(unit, '未找到詞形及方括號讀音')
        else:
            prepared.fields(unit, unit.text[:pos], unit.text[pos:end+1], unit.text[end+1:])
    return prepared

# 二、帶標記或特殊欄位：保留各原書明確的欄位邊界。

def marked_senses(units, metadata):
    prepared = Prepared('廣州',spelling_system='粵拼')
    for unit in units:
        if fixed(unit, prepared):
            continue
        if '●' not in unit.text:
            prepared.problem(unit, '缺少原稿 ● 分隔符')
            continue
        head, body = unit.text.split('●', 1)
        if body.startswith('①'):
            senses = list(re.finditer(r'[①②③④⑤⑥⑦⑧⑨⑩](?=[a-z]+[1-9])', body))
            if len(senses) < 2:
                prepared.problem(unit, '多讀音義項標記需核對')
                continue
            for i, sense in enumerate(senses):
                end = senses[i+1].start() if i+1 < len(senses) else len(body)
                prepared.body(unit, head, body[sense.end():end], sense[0],reading_system='jyutping')
            prepared.log(unit, '依明確的編號分開多讀音義項')
        else:
            label = re.match(r'^(?:【[^】]+】|轉音\s*|音\s+)', body)
            prepared.body(unit, head, body[label.end():] if label else body, label[0] if label else '',reading_system='jyutping')
    return prepared

def dungan_columns(units, metadata):
    prepared = Prepared('東干',spelling_system='東干文')
    for unit in units:
        if fixed(unit, prepared):
            continue
        cells = re.split(r'\t+', unit.text.strip())
        if cells:
            combined = re.fullmatch(r'(.+?)\s+([\u3400-\u9fff].*)', cells[0])
            if combined:
                cells = [combined[1], combined[2], *cells[1:]]
        if len(cells) not in (3, 4):
            prepared.problem(unit, '東干文、漢字、讀音與解釋欄位需核對')
            continue
        spelling, head, ipa = cells[:3]
        ipa=ipa.strip()
        if ipa.startswith('[') and ipa.endswith(']'):
            ipa=ipa[1:-1].strip()
        prepared.fields(unit, head, ipa, cells[3] if len(cells) == 4 else '',spelling=spelling)
    return prepared

def labelled_headwords(units, metadata):
    prepared = Prepared('酒泉')
    for unit in units:
        if fixed(unit, prepared):
            continue
        match = re.fullmatch(r'【([^】]+)】\s*(.*)', unit.text.strip())
        if match:
            prepared.body(unit, match[1], match[2])
        else:
            prepared.problem(unit, '缺少原稿【詞條】標記')
    return prepared

def prompt_and_headword(units, metadata):
    prepared = Prepared('天祝')
    for unit in units:
        if fixed(unit, prepared):
            continue
        pos = start(unit.text)
        prefix = unit.text[:pos].strip() if pos is not None else ''
        cells = prefix.rsplit(None, 1)
        if len(cells) != 2:
            prepared.problem(unit, '普通話提示詞與方言詞形需核對')
        else:
            prepared.body(unit, cells[1], unit.text[pos:], cells[0])
    return prepared

def split_affixes(units, metadata):
    prepared = Prepared('山丹')
    for unit in units:
        if fixed(unit, prepared):
            continue
        raw = unit.text.strip()
        pos = start(raw)
        if pos is None:
            prepared.problem(unit, '缺少可辨認的讀音')
            continue
        head = raw[:pos].replace('\t', '').strip()
        body = raw[pos:].replace('\t', ' ')
        prepared.candidates.append(Candidate(
            unit.origins, 'body', value=body, head=head, allow_placeholder=True))
        if '\t' in raw:
            prepared.log(unit, '合攏詞綴分欄並保留跨欄讀音')
    return prepared

def numbered_columns(units, metadata):
    prepared = Prepared('山陽漫川關')
    for unit in units:
        if fixed(unit, prepared):
            continue
        cells = unit.text.split('\t')
        if len(cells) == 7 and cells[4].strip() == '山阳县漫川关镇方言词汇-' and cells[5].strip() in ('71', '73', '75') and cells[6].strip() == '-':
            cells[3] = cells[3].removesuffix('第三章').rstrip()
            cells = cells[:4]
            prepared.log(unit, '剔除明確的章名與頁腳欄位')
        if len(cells) == 3 and cells[2].strip() in ('（无）', '(无)', '无'):
            prepared.skip(unit, '原稿標為未收錄')
            continue
        if len(cells) == 5 and cells[0].strip() == '0031' and cells[3].strip().endswith('、小路'):
            prepared.fields(unit, cells[2], cells[3].rsplit('、', 1)[0], cells[1])
            prepared.fields(unit, '小路', cells[4], cells[1])
            prepared.log(unit, '按明確列出的第二詞形拆開同行兩條')
            continue
        if len(cells) == 5 and cells[0].strip() == '1187' and cells[3:] == ['s', 'ei33 pʰiɛn31']:
            cells = cells[:3] + ['sei33 pʰiɛn31']
            prepared.log(unit, '接回被分欄截斷的同一讀音')
        if len(cells) == 3 and cells[2].strip().startswith('□'):
            try:
                head, ipa, note = split_inline(cells[2])
                prepared.fields(unit, head, ipa, '\n'.join(filter(None, (cells[1], note))))
            except ValueError:
                prepared.problem(unit, '缺字詞形與讀音需核對')
            continue
        if len(cells) == 3 and cells[1].endswith('）姑娘'):
            cells = [cells[0], cells[1][:-2], '姑娘', cells[2]]
            prepared.log(unit, '按提示詞閉括號分離粘連的姑娘詞形')
        if len(cells) != 4 or not re.fullmatch(r'[\d ]+', cells[0].strip()):
            prepared.problem(unit, '序號、提示詞、方言詞與讀音欄位需核對')
            continue
        prepared.fields(unit, cells[2], cells[3], cells[1])
    return prepared

# 三、來源只登記版式及少量選項；相同版式共用函式。
PROFILES = {
    'hejin': (columns, {'name': '河津'}),
    'xiaxian': (columns, {'name': '夏縣'}),
    'xuanhua': (columns, {'name': '宣化', 'headings': ('方言词汉字形式\t方言词IPA形式\t普通话注释',)}),
    'datong': (indented, {'name': '大同', 'notes': (
        '以上五词都是说总数的', '一些处于轻音节位置的舒声字', '大同辖地名中间用', '在大同北郊用')}),
    'hancheng': (indented, {'name': '韓城', 'headings': ('后加成分', '前加成分', '虚字')}),
    'yingxian': (indented, {'name': '應縣'}),
    'dunhuang': (repeated, {'name': '敦煌'}),
    'gaolan': (repeated, {'name': '皋蘭'}),
    'yuzhong': (bracketed, {'name': '榆中'}),
    'guoyuan_txt': (bracketed, {'name': '固原縣志'}),
    'guangzhou': (marked_senses, {}),
    'dungan': (dungan_columns, {}),
    'jiuquan': (labelled_headwords, {}),
    'tianzhu': (prompt_and_headword, {}),
    'shandan': (split_affixes, {}),
    'shanyang': (numbered_columns, {}),
}
INLINE_SOURCES = {
    'liangzhou': '涼州張義', 'lanxian': '嵐縣', 'pingyao': '平遙',
    'wenshui': '文水', 'jinyuan': '晉源', 'lingbao': '靈寶',
    'sanyuan': '三原', 'longde': '隆德', 'jingbian': '靖邊',
}
PROFILES.update({key: (inline_units, {'name': name}) for key, name in INLINE_SOURCES.items()})
