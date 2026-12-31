package com.osfans.mcpdict.Util;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Streaming OOXML. User-entered strings are always literal text, including leading '='. */
public final class ExcelWorkbook {
    public static final String MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Pattern INVALID_XML = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]");
    private static final String STYLES = """
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <fonts count="2"><font><sz val="11"/></font><font><b/><sz val="11"/><color rgb="FF17365D"/></font></fonts>
              <fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFE3EFFB"/><bgColor indexed="64"/></patternFill></fill></fills>
              <borders count="1"><border/></borders>
              <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
              <cellXfs count="2">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
                <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
              </cellXfs>
              <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
            </styleSheet>""";

    private ExcelWorkbook() {}
    public interface Body { void write(Rows rows) throws IOException; }
    public record Sheet(String name, int[] widths, Body body) {}

    public static final class Rows {
        private final Writer out;
        private int number;
        private boolean grouped;
        private Rows(Writer out) { this.out = out; }

        public void row(Object... cells) throws IOException { write(number == 0, cells); }
        public void heading(Object... cells) throws IOException { grouped = true; write(true,cells); }

        private void write(boolean heading, Object[] cells) throws IOException {
            if (++number > 1048576 || cells.length > 16384) throw new IOException("Excel sheet too large");
            out.write("<row r=\"" + number + "\">");
            Object[] continuation = null;
            for (int i = 0; i < cells.length; i++) {
                Object value = cells[i];
                if (value == null) continue;
                out.write("<c r=\"" + reference(i) + number + "\" s=\"" + (heading ? 1 : 0) + "\"");
                if (value instanceof Integer || value instanceof Long) {
                    out.write("><v>" + value + "</v></c>");
                } else {
                    String text = INVALID_XML.matcher(value.toString()).replaceAll("");
                    // Keep long notes intact on continuation rows, including non-BMP glyphs.
                    if (text.length() > 32767) {
                        int end = Character.isHighSurrogate(text.charAt(32766)) ? 32766 : 32767;
                        if (continuation == null) continuation = new Object[cells.length];
                        continuation[i] = text.substring(end);
                        text = text.substring(0,end);
                    }
                    out.write(" t=\"inlineStr\"><is><t xml:space=\"preserve\">" + escape(text) + "</t></is></c>");
                }
            }
            out.write("</row>");
            if (continuation != null) write(false,continuation);
        }
    }

    private static String reference(int i) {
        StringBuilder s = new StringBuilder();
        for (i++; i > 0; i = (i - 1) / 26) s.insert(0, (char) ('A' + (i - 1) % 26));
        return s.toString();
    }
    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("\r","&#13;");
    }
    private static void part(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    public static void write(OutputStream output, Sheet... sheets) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(output,StandardCharsets.UTF_8)) {
            StringBuilder types=new StringBuilder("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>");
            StringBuilder workbook=new StringBuilder("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
            StringBuilder rels=new StringBuilder("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
            for(int i=1;i<=sheets.length;i++) {
                types.append("<Override PartName=\"/xl/worksheets/sheet"+i+".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
                workbook.append("<sheet name=\""+escape(sheets[i-1].name())+"\" sheetId=\""+i+"\" r:id=\"rId"+i+"\"/>");
                rels.append("<Relationship Id=\"rId"+i+"\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet"+i+".xml\"/>");
            }
            types.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
            rels.append("<Relationship Id=\"styles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
            part(zip,"xl/styles.xml",STYLES);
            part(zip,"[Content_Types].xml",types.append("</Types>").toString());
            part(zip,"_rels/.rels","<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            part(zip,"xl/workbook.xml",workbook.append("</sheets></workbook>").toString());part(zip,"xl/_rels/workbook.xml.rels",rels.append("</Relationships>").toString());
            for (int n = 0; n < sheets.length; n++) {
                Sheet sheet = sheets[n];
                zip.putNextEntry(new ZipEntry("xl/worksheets/sheet" + (n+1) + ".xml"));
                Writer writer = new BufferedWriter(new OutputStreamWriter(zip,StandardCharsets.UTF_8));
                writer.write("""
                        <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                          <sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" state="frozen"/></sheetView></sheetViews>
                          <sheetFormatPr defaultColWidth="28" defaultRowHeight="16"/>
                        """);
                if (sheet.widths().length > 0) {
                    writer.write("<cols>");
                    for (int i = 0; i < sheet.widths().length; i++) {
                        writer.write("<col min=\"" + (i+1) + "\" max=\"" + (i+1) + "\" width=\"" + sheet.widths()[i] + "\" customWidth=\"1\"/>");
                    }
                    writer.write("</cols>");
                }
                writer.write("<sheetData>");
                Rows rows = new Rows(writer);
                sheet.body().write(rows);
                writer.write("</sheetData>");
                if (!rows.grouped && rows.number > 1 && sheet.widths().length > 0) {
                    writer.write("<autoFilter ref=\"A1:" + reference(sheet.widths().length-1) + rows.number + "\"/>");
                }
                writer.write("</worksheet>");
                writer.flush();
                zip.closeEntry();
            }
        }
    }
}
