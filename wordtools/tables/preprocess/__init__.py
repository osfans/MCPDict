"""按原稿版式選擇分類規則，兼容既有檔名與「預處理／解析器」名稱。"""
from functools import partial
from pathlib import Path

from . import text, word, excel
from .base import columns, structured_tsv, tables

BOOKS = {'[河津方言研究][史秀菊]': 'hejin',
 '[宣化方言][河北省张家口市宣化区档案史志局,河北省张家口市宣化区国家档案馆]': 'xuanhua',
 '[山西夏县瑶峰方言研究][解超迪]': 'xiaxian',
 '[大同方言志][马文忠,梁述中]': 'datong',
 '[韩城方言调查研究][秋谷裕幸,徐朋彪]': 'hancheng',
 '[应县方言研究][蒋文华]': 'yingxian',
 '[敦煌方言志][刘伶]': 'dunhuang',
 '[皋兰县志--社会__5--方言][]': 'gaolan',
 '榆中县志·方言': 'yuzhong',
 '[固原县方言志][杨子仪,马学恭]': 'guoyuan_txt',
 '[實用廣州話分類詞典][麥耘,譚步雲]': 'guangzhou',
 '[东干语词典][林涛,莫超,杨同军]': 'dungan',
 '[甘肃天祝县汉语方言语法研究][宋珊]': 'tianzhu',
 '[山阳县漫川关镇方言调查研究][张成兰]': 'shanyang',
 '[山丹方言志][何茂活]': 'shandan',
 '[酒泉方言研究][孙占鳌,刘生平]': 'jiuquan',
 '[凉州（张义）方言词汇研究][兰喜梅]': 'liangzhou',
 '[岚县方言研究][郭玉清]': 'lanxian',
 '[平遥方言简志][侯精一]': 'pingyao',
 '[文水方言志][胡双宝]': 'wenshui',
 '[晋源方言研究][王文卿]': 'jinyuan',
 '[河南灵宝方言词汇研究][陈曦]': 'lingbao',
 '[陕西三原方言研究][姚焰]': 'sanyuan',
 '[隆德方言研究][杨苏平]': 'longde',
 '[靖边方言研究][冯登宁]': 'jingbian',
 '四川合江方言词汇分类表_OCR整合版': 'hejiang',
 '固原': 'guoyuan',
 '罗田胜利词汇集': 'luotian',
 '息烽': 'xifeng',
 '松桃': 'songtao',
 '禹州词表': 'yuzhou',
 '连城岗头词表': 'liancheng',
 '麦市土话': 'maishi',
 '达州': 'dazhou',
 '广昌(词表)': 'guangchang',
 '子洲砖庙': 'zizhou',
 '中山庫充話詞表2026-12-07 ': 'zhongshan_kuchong'}

NAMES = {'河津': 'hejin',
 '宣化': 'xuanhua',
 '夏縣': 'xiaxian',
 '大同': 'datong',
 '韓城': 'hancheng',
 '應縣': 'yingxian',
 '敦煌': 'dunhuang',
 '皋蘭': 'gaolan',
 '榆中': 'yuzhong',
 '固原縣志': 'guoyuan_txt',
 '廣州': 'guangzhou',
 '東干': 'dungan',
 '天祝': 'tianzhu',
 '山陽漫川關': 'shanyang',
 '山丹': 'shandan',
 '酒泉': 'jiuquan',
 '涼州張義': 'liangzhou',
 '嵐縣': 'lanxian',
 '平遙': 'pingyao',
 '文水': 'wenshui',
 '晉源': 'jinyuan',
 '靈寶': 'lingbao',
 '三原': 'sanyuan',
 '隆德': 'longde',
 '靖邊': 'jingbian',
 '合江': 'hejiang',
 '固原Word': 'guoyuan',
 '羅田勝利': 'luotian',
 '息烽': 'xifeng',
 '松桃': 'songtao',
 '禹州': 'yuzhou',
 '連城崗頭': 'liancheng',
 '麥市': 'maishi',
 '達州': 'dazhou',
 '廣昌': 'guangchang',
 '子洲磚廟': 'zizhou',
 '中山庫充': 'zhongshan_kuchong'}

# 真正的處理類別在 text.py / word.py / excel.py；此處僅負責來源名稱對應。
PROFILES = {**text.PROFILES, **word.PROFILES, **excel.PROFILES}

def resolve(path, metadata):
    selected = metadata.get('預處理') or metadata.get('解析器') or metadata.get('詞表解析器')
    if not selected and metadata['詞表格式'].upper() == 'TSV':
        return structured_tsv
    stem = Path(str(metadata.get('原稿文件名') or path.name).replace('\\', '/')).stem
    profile = (NAMES.get(selected) or (selected if selected in PROFILES else None)) if selected else BOOKS.get(stem)
    if selected and not profile:
        if selected == '三欄':
            return partial(columns, name='三欄')
        raise ValueError(f'未知的詞表預處理：{selected}')
    if profile:
        handler, options = PROFILES[profile]
        return partial(handler, **options)
    fmt = metadata['詞表格式'].upper()
    if fmt == 'TSV':
        return structured_tsv
    if fmt in ('XLSX', 'DOCX'):
        return partial(tables, name='通用明確欄位')
    if fmt in ('DOCX_INLINE', 'DOCX_EXAMPLES'):
        return partial(word.paragraphs, name='通用Word段落', examples=fmt == 'DOCX_EXAMPLES')
    raise ValueError(f'{stem} 尚未登記預處理；請新增來源規則或指定預處理名稱')
