"""Excel 依欄位歸類：有表頭、無表頭、多欄附加資訊。"""
from .base import Prepared, fixed, tables

HEADER = ['韵母', '音节', '字形/符号', '词例', '中文释义', '英文原注', '原书页码']

def extended_columns(units, metadata):
    result = Prepared('中山庫充')
    found = False
    for unit in units:
        if fixed(unit, result):
            continue
        cells = unit.cells or unit.text.split('\t')
        if [c.strip() for c in cells] == HEADER:
            result.skip(unit, '原表七欄表頭')
            found = True
            continue
        if not found:
            raise ValueError('庫充詞表缺少已登記的七欄表頭，請核對工作表或新增規則')
        if len(cells) != 7:
            result.problem(unit, '庫充詞表的七欄欄位數不符')
            continue
        rhyme, ipa, head, example, gloss, english, page = [c.strip() for c in cells]
        notes = [gloss]
        if head == '□(o无字)':
            head = '□'
            notes.append('原字形標記：□(o无字)')
            result.log(unit, '將明確標為無字的字形讀為 □，保留原標記')
        notes.extend(label + value for label,value in (
            ('詞例：',example), ('英文原注：',english), ('韻母：',rhyme), ('原書頁碼：',page)) if value)
        result.fields(unit, head, ipa, '\n'.join(filter(None,notes)))
    return result

PROFILES = {
    'liancheng': (tables, {'name': '連城崗頭'}),
    'maishi': (tables, {'name': '麥市', 'force_headerless': True}),
    'zhongshan_kuchong': (extended_columns, {}),
}
