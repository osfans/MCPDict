"""Parse Word tables and two paragraph-based wordlist layouts."""
def export_docx(path, metadata, writer):
    from docx import Document

    document = Document(path)
    if metadata['詞表格式'] == 'DOCX':
        writer.writerow(('#表號', '欄位（按原稿順序）'))
        for number, table in enumerate(document.tables, start=1):
            writer.writerows((number, *(cell.text for cell in row.cells)) for row in table.rows)
    else:
        writer.writerow(('#段號', '原文'))
        writer.writerows((number, paragraph.text) for number, paragraph in enumerate(document.paragraphs, start=1))


def split_inline(line):
    """Compatibility wrapper around shared Unicode/tone boundary parsing."""
    from ._phonetics import split_inline as parse
    try:
        return parse(line)
    except ValueError:
        return None


def read_inline_docx(path, metadata, corrections, paragraphs):
    import csv
    import io
    from ._pipeline import read_source
    stream = io.StringIO(newline='')
    writer = csv.writer(stream, delimiter='\t')
    writer.writerow(('#段號', '原文'))
    writer.writerows(paragraphs)
    return read_source(path, metadata, corrections, stream.getvalue())


def read_docx_tsv(path, metadata, corrections, reader):
    import csv
    import io
    from ._pipeline import read_source
    stream = io.StringIO(newline='')
    csv.writer(stream, delimiter='\t').writerows(reader)
    return read_source(path, metadata, corrections, stream.getvalue())
