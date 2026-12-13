"""Compatibility entry point for already structured three-column TSV."""
def read_text_tsv(path, metadata, reader):
    import csv
    import io
    from ._pipeline import read_source
    stream = io.StringIO(newline='')
    csv.writer(stream, delimiter='\t').writerows(reader)
    return read_source(path, metadata, {}, stream.getvalue())
