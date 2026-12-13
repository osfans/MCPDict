"""Word archive adapter over the character archive's actual normalization."""
import json
import os
import re
import sys
import tempfile
from io import BytesIO
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile
from .source import text, validate_label

WORDTOOLS = Path(__file__).resolve().parents[1]
PROJECT = WORDTOOLS.parent
WORKBOOK_NAME = '漢字音典字表檔案（長期更新）.xlsx'
SHEET_NAME = '詞表檔案'
JSON_NAME = '_詞表檔案.json'
DEFAULT_JSON = WORDTOOLS/'tables'/JSON_NAME
LOCAL_SOURCE = WORDTOOLS/'.registry-source'
ACTIVE = {'已做', '重做'}
SOURCE_FORMATS = {'TXT', 'TSV', 'XLSX', 'DOCX', 'DOCX_INLINE', 'DOCX_EXAMPLES'}
HEADER_ALIASES = {'字音註列名':'字聲韻調註列名','詞表語言':'語言','詞表簡稱':'簡稱','詞表格式':'字表格式',
    '詞表使用調值':'字表使用調值','音典過渡色':'音典過渡分區',
    '詞表來源（母本）':'字表來源（母本）','詞表修改情況':'字表修改情況',
    '詞表品質（防踩坑指南）':'字表品質（防踩坑指南）','詞表品質説明':'字表品質説明'}
HEADER_ALIASES.update({name[1:]: name for name in (
    '[1]陰平', '[2]陽平', '[3]陰上', '[4]陽上', '[5]陰去',
    '[6]陽去', '[7]陰入', '[8]陽入', '[9]變調', '[0]輕聲')})


def owner_details():
    tools=str(PROJECT/'tools')
    if tools not in sys.path:sys.path.insert(0,tools)
    from tables import _詳情
    return _詳情


def open_registry(path):
    from openpyxl import load_workbook
    from openpyxl.xml.constants import SHEET_MAIN_NS
    try:return load_workbook(path)
    except TypeError as error:
        if 'openpyxl.styles.fills.Fill' not in str(error):raise
    ns='{'+SHEET_MAIN_NS+'}';memory=BytesIO()
    with ZipFile(path) as source, ZipFile(memory,'w') as dest:
        styles=ElementTree.fromstring(source.read('xl/styles.xml'))
        empty=[f for f in styles.findall(f'{ns}fills/{ns}fill') if not len(f)]
        if not empty:raise ValueError(f'{path.name} 的 Excel 填色格式無法讀取')
        for fill in empty:ElementTree.SubElement(fill,f'{ns}patternFill')
        for item in source.infolist():dest.writestr(item,ElementTree.tostring(styles) if item.filename=='xl/styles.xml' else source.read(item))
    memory.seek(0)
    return load_workbook(memory)


def source_format(raw,filename):
    layout=text(raw).upper()
    if layout in SOURCE_FORMATS:return layout
    suffix=Path(filename).suffix.lower()
    if suffix=='.docx':
        from .preprocess import BOOKS, word
        profile=BOOKS.get(Path(filename).stem)
        if profile in word.PROFILES:return 'DOCX_EXAMPLES' if profile=='yuzhou' else 'DOCX_INLINE'
    layout=suffix.lstrip('.').upper()
    if layout not in SOURCE_FORMATS:raise ValueError(f'{filename} 請明確填寫詞表來源格式')
    return layout


def load_registry(path):
    path=Path(path);wb=open_registry(path)
    try:
        if SHEET_NAME not in wb.sheetnames:raise ValueError(f'{path.name} 找不到「{SHEET_NAME}」工作表')
        sheet=wb[SHEET_NAME];headers=[text(c.value) for c in sheet[1]]
        canonical=[HEADER_ALIASES.get(h,h) for h in headers];fields=[h for h in canonical if h]
        if not {'語言','簡稱','文件名','是否有人在做'}.issubset(fields) or len(fields)!=len(set(fields)):
            raise ValueError('詞表檔案第一行缺少必要欄名或有重複欄名')
        helper=owner_details();extras={}
        # Some archive exports drop the opening bracket from both tone headers
        # and numbered tone overrides, e.g. "5]陰去" and "4]51去".
        tone_columns = [i for i, h in enumerate(headers) if canonical[i].startswith('[') and h != canonical[i]]
        for i in tone_columns:
            headers[i] = canonical[i]
        for row in sheet.iter_rows(min_row=3):
            for i in tone_columns:
                cell = row[i]
                if isinstance(cell.value, str) and ']' in cell.value:
                    cell.value = re.sub(r'(^|[,，]\s*)(\d+[a-zA-Z]?)\]', r'\1[\2]', cell.value)
            raw={h:c.value for h,c in zip(headers,row) if h}
            mapped={h:c.value for h,c in zip(canonical,row) if h}
            if text(mapped.get('是否有人在做')) not in ACTIVE:continue
            label=helper.normLangName(text(mapped.get('簡稱'))).translate(str.maketrans('-()','－（）'))
            extras.setdefault(label,raw)
        # Only adapt headers in memory. Common fields and their native JSON
        # types come directly from the owner's existing row algorithm.
        for cell,name in zip(sheet[1],canonical):cell.value=name
        common=helper.加載(workbook=wb,sheet=sheet,save=False)
        for label,record in common.items():
            validate_label(label);raw=extras[label]
            extra={key:value for key,value in raw.items() if key not in record}
            for key,value in list(extra.items()):
                if value is None:extra[key]=''
                elif not isinstance(value,(str,int,float,bool)):extra[key]=value.strftime('%Y-%m-%d')
            record.update(extra)
            record['是否有人在做']=text(raw.get('是否有人在做'))
            record['原詞表格式']=record['字表格式']
            record['詞表格式']=source_format(raw.get('詞表格式',raw.get('字表格式')),record['文件名'])
            for key,source in (('來源','字表來源'),('詞表修改情況','字表修改情況'),('詞表品質','字表品質'),('詞表品質説明','字表品質説明')):
                record[key]=record[source]
            record['省會']=int(raw.get('省會')=='☑')
            if not record.get('陳邡分區'):
                first=raw.get('下拉1，折疊分区') or raw.get('下拉1，折疊分區') or ''
                record['陳邡分區']=helper.normFQ(','.join(filter(None,(first,raw.get('下拉2')))))
            yield record
    finally:wb.close()


def ordered(records):return sorted(records,key=lambda r:text(r.get('音典排序')))


def dependencies():
    return [Path(__file__),PROJECT/'tools/tables/_詳情.py',PROJECT/'tools/tables/__init__.py',PROJECT/'tools/tables/data/正字.tsv']


def is_stale(workbook,output):
    workbook,output=Path(workbook),Path(output)
    if not workbook.is_file():return False
    if not output.is_file():return True
    return max(p.stat().st_mtime_ns for p in [workbook,*dependencies()] if p.is_file())>output.stat().st_mtime_ns


def remembered_source():
    if LOCAL_SOURCE.is_file():
        p=Path(LOCAL_SOURCE.read_text(encoding='utf-8').strip())
        if p.is_file():return p
    return None


def find_registry():
    source=remembered_source()
    if source is not None:return source
    for folder in (Path.cwd(),PROJECT/'tools',WORDTOOLS/'originals'):
        p=folder/WORKBOOK_NAME
        if p.is_file():return p
    return DEFAULT_JSON if DEFAULT_JSON.is_file() else None


def read_registry(path,*,cache=None,force=False):
    path=Path(path)
    if path.suffix.lower()!='.json':
        output=Path(cache) if cache is not None else DEFAULT_JSON;previous=remembered_source()
        same_source=output.resolve()!=DEFAULT_JSON.resolve() or (previous is not None and previous.resolve()==path.resolve())
        if not force and same_source and not is_stale(path,output):return read_registry(output)
        rows=list(load_registry(path));write_registry(output,rows)
        if output.resolve()==DEFAULT_JSON.resolve():LOCAL_SOURCE.write_text(str(path.resolve())+'\n',encoding='utf-8')
        return rows
    if path.resolve()==DEFAULT_JSON.resolve():
        source=remembered_source()
        if source is not None and is_stale(source,path):return read_registry(source,cache=path,force=True)
    data=json.loads(path.read_text(encoding='utf-8-sig'))
    if not isinstance(data,dict):raise ValueError(f'{path.name} 必須以簡稱為鍵保存詞表檔案')
    rows=[]
    for label,record in data.items():
        if not isinstance(record,dict):raise ValueError(f'{path.name} 的 {label} 不是檔案記錄')
        if '是否有人在做' in record and text(record['是否有人在做']) not in ACTIVE:continue
        if label!=record.get('簡稱') or not record.get('語言') or not record.get('文件名'):
            raise ValueError(f'{path.name} 的 {label} 缺少語言、簡稱或文件名，或鍵名不符')
        if any(value is not None and not isinstance(value,(str,int,float,bool)) for value in record.values()):raise ValueError(f'{path.name} 的 {label} 含無效欄位類型')
        validate_label(label);rows.append(dict(record))
    return rows


def write_registry(path,records):
    path=Path(path);details={r['簡稱']:r for r in records}
    if len(details)!=len(records):raise ValueError('詞表檔案簡稱重複')
    path.parent.mkdir(parents=True,exist_ok=True);temporary=None
    try:
        with tempfile.NamedTemporaryFile(mode='w',encoding='utf-8',newline='\n',dir=path.parent,suffix='.tmp',delete=False) as f:
            temporary=Path(f.name);json.dump(details,f,ensure_ascii=False,indent=2);f.write('\n')
        os.replace(temporary,path)
    finally:
        if temporary is not None:temporary.unlink(missing_ok=True)
