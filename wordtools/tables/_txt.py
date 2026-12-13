"""Compatibility entry point: TXT now uses the common source pipeline."""
def read_txt_source(path, metadata, corrections, content):
    from ._pipeline import read_source
    return read_source(path, metadata, corrections, content)
