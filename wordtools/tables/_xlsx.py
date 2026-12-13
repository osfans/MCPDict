"""Export an Excel worksheet and parse its source TSV."""



def export_xlsx(path, metadata, writer):
    from openpyxl import load_workbook

    workbook = load_workbook(path, read_only=True, data_only=True)
    try:
        sheet = workbook[metadata['工作表']] if metadata.get('工作表') else workbook.worksheets[0]
        writer.writerow(('#工作表', sheet.title))
        writer.writerows(sheet.values)
    finally:
        workbook.close()


def read_xlsx_tsv(path, metadata, reader):
    import csv
    import io
    from ._pipeline import read_source
    stream = io.StringIO(newline='')
    csv.writer(stream, delimiter='\t').writerows(reader)
    return read_source(path, metadata, {}, stream.getvalue())
