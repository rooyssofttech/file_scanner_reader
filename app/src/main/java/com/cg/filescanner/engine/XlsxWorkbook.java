package com.cg.filescanner.engine;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Pure Java OOXML (.xlsx) and CSV reader/writer supporting multi-sheet workbooks,
 * cell editing, adding rows, and saving cleanly without external POI dependencies.
 */
public final class XlsxWorkbook {

    public static class SheetData {
        public String name;
        public List<List<String>> rows;

        public SheetData(String name, List<List<String>> rows) {
            this.name = name;
            this.rows = rows;
        }
    }

    private XlsxWorkbook() {
    }

    public static List<SheetData> readXlsx(InputStream inputStream) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName(), readAllBytes(zis));
                }
            }
        }

        List<String> sharedStrings = entries.containsKey("xl/sharedStrings.xml")
                ? parseSharedStrings(entries.get("xl/sharedStrings.xml"))
                : new ArrayList<>();

        List<String> sheetNames = entries.containsKey("xl/workbook.xml")
                ? parseSheetNames(entries.get("xl/workbook.xml"))
                : new ArrayList<>();

        TreeMap<Integer, byte[]> orderedSheets = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String key = e.getKey();
            if (key.startsWith("xl/worksheets/sheet") && key.endsWith(".xml")) {
                String numStr = key.substring("xl/worksheets/sheet".length(), key.length() - ".xml".length());
                try {
                    orderedSheets.put(Integer.parseInt(numStr), e.getValue());
                } catch (NumberFormatException ignored) {
                }
            }
        }

        if (orderedSheets.isEmpty()) {
            throw new IOException("No worksheets found in .xlsx file");
        }

        List<SheetData> sheets = new ArrayList<>();
        int idx = 0;
        for (Map.Entry<Integer, byte[]> sheetEntry : orderedSheets.entrySet()) {
            String name = idx < sheetNames.size() ? sheetNames.get(idx) : ("Sheet" + (idx + 1));
            List<List<String>> rows = parseWorksheet(sheetEntry.getValue(), sharedStrings);
            sheets.add(new SheetData(name, rows));
            idx++;
        }
        return sheets;
    }

    public static void writeXlsx(OutputStream outputStream, List<SheetData> sheets) throws IOException {
        if (sheets == null || sheets.isEmpty()) {
            sheets = List.of(new SheetData("Sheet1", List.of(List.of(""))));
        }
        try (ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            zos.setLevel(Deflater.BEST_COMPRESSION);
            writeEntry(zos, "[Content_Types].xml", buildContentTypes(sheets.size()));
            writeEntry(zos, "_rels/.rels", buildRootRels());
            writeEntry(zos, "xl/workbook.xml", buildWorkbookXml(sheets));
            writeEntry(zos, "xl/_rels/workbook.xml.rels", buildWorkbookRels(sheets.size()));

            for (int i = 0; i < sheets.size(); i++) {
                writeEntry(zos, "xl/worksheets/sheet" + (i + 1) + ".xml", buildSheetXml(sheets.get(i)));
            }
        }
    }

    public static SheetData readCsv(InputStream inputStream, String sheetName) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                rows.add(parseCsvLine(line));
            }
        }
        if (rows.isEmpty()) {
            rows.add(new ArrayList<>(List.of("")));
        }
        return new SheetData(sheetName != null ? sheetName : "Sheet1", rows);
    }

    public static void writeCsv(OutputStream outputStream, SheetData sheet) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < sheet.rows.size(); r++) {
            List<String> row = sheet.rows.get(r);
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) sb.append(',');
                String val = row.get(c) != null ? row.get(c) : "";
                boolean quote = val.contains(",") || val.contains("\"") || val.contains("\n");
                if (quote) {
                    sb.append('"').append(val.replace("\"", "\"\"")).append('"');
                } else {
                    sb.append(val);
                }
            }
            if (r < sheet.rows.size() - 1) {
                sb.append('\n');
            }
        }
        outputStream.write(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> parseCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else if (ch == '"') {
                    inQuotes = false;
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    cells.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        cells.add(current.toString());
        return cells;
    }

    private static List<String> parseSharedStrings(byte[] xml) throws IOException {
        List<String> list = new ArrayList<>();
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            NodeList siNodes = doc.getElementsByTagNameNS("*", "si");
            for (int i = 0; i < siNodes.getLength(); i++) {
                Element si = (Element) siNodes.item(i);
                NodeList tNodes = si.getElementsByTagNameNS("*", "t");
                StringBuilder text = new StringBuilder();
                for (int j = 0; j < tNodes.getLength(); j++) {
                    text.append(tNodes.item(j).getTextContent());
                }
                list.add(text.toString());
            }
        } catch (Exception e) {
            throw new IOException("Failed to parse sharedStrings.xml", e);
        }
        return list;
    }

    private static List<String> parseSheetNames(byte[] xml) throws IOException {
        List<String> names = new ArrayList<>();
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            NodeList sheetNodes = doc.getElementsByTagNameNS("*", "sheet");
            for (int i = 0; i < sheetNodes.getLength(); i++) {
                Element el = (Element) sheetNodes.item(i);
                String name = el.getAttribute("name");
                if (name != null && !name.isEmpty()) {
                    names.add(name);
                }
            }
        } catch (Exception e) {
            throw new IOException("Failed to parse workbook.xml", e);
        }
        return names;
    }

    private static List<List<String>> parseWorksheet(byte[] xml, List<String> sharedStrings) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        int maxCols = 0;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Document doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
            NodeList rowNodes = doc.getElementsByTagNameNS("*", "row");
            for (int i = 0; i < rowNodes.getLength(); i++) {
                Element rowEl = (Element) rowNodes.item(i);
                NodeList cellNodes = rowEl.getElementsByTagNameNS("*", "c");
                List<String> rowValues = new ArrayList<>();
                for (int c = 0; c < cellNodes.getLength(); c++) {
                    Element cellEl = (Element) cellNodes.item(c);
                    String ref = cellEl.getAttribute("r");
                    int colIndex = ref != null && !ref.isEmpty() ? parseColumnIndex(ref) : rowValues.size();
                    while (rowValues.size() < colIndex) {
                        rowValues.add("");
                    }

                    String type = cellEl.getAttribute("t");
                    String value = "";
                    if ("inlineStr".equals(type)) {
                        NodeList ts = cellEl.getElementsByTagNameNS("*", "t");
                        if (ts.getLength() > 0) value = ts.item(0).getTextContent();
                    } else {
                        NodeList vs = cellEl.getElementsByTagNameNS("*", "v");
                        if (vs.getLength() > 0) {
                            String raw = vs.item(0).getTextContent();
                            if ("s".equals(type)) {
                                try {
                                    int sIdx = Integer.parseInt(raw.trim());
                                    value = (sIdx >= 0 && sIdx < sharedStrings.size()) ? sharedStrings.get(sIdx) : raw;
                                } catch (NumberFormatException ignored) {
                                    value = raw;
                                }
                            } else {
                                value = raw;
                            }
                        }
                    }
                    rowValues.add(value);
                }
                if (rowValues.size() > maxCols) {
                    maxCols = rowValues.size();
                }
                rows.add(rowValues);
            }
        } catch (Exception e) {
            throw new IOException("Failed to parse worksheet XML", e);
        }

        if (rows.isEmpty()) {
            rows.add(new ArrayList<>(List.of("")));
            maxCols = 1;
        }
        for (List<String> row : rows) {
            while (row.size() < maxCols) {
                row.add("");
            }
        }
        return rows;
    }

    public static int parseColumnIndex(String cellRef) {
        int col = 0;
        for (int i = 0; i < cellRef.length(); i++) {
            char ch = cellRef.charAt(i);
            if (Character.isLetter(ch)) {
                col = col * 26 + (Character.toUpperCase(ch) - 'A' + 1);
            } else {
                break;
            }
        }
        return Math.max(0, col - 1);
    }

    public static String toColumnName(int zeroBasedCol) {
        StringBuilder sb = new StringBuilder();
        int n = zeroBasedCol + 1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    private static String buildContentTypes(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>");
        for (int i = 1; i <= sheetCount; i++) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        sb.append("</Types>");
        return sb.toString();
    }

    private static String buildRootRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private static String buildWorkbookXml(List<SheetData> sheets) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
                .append("<sheets>");
        for (int i = 0; i < sheets.size(); i++) {
            int idx = i + 1;
            sb.append("<sheet name=\"").append(DocxWriter.escapeXml(sheets.get(i).name))
                    .append("\" sheetId=\"").append(idx)
                    .append("\" r:id=\"rId").append(idx).append("\"/>");
        }
        sb.append("</sheets></workbook>");
        return sb.toString();
    }

    private static String buildWorkbookRels(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 1; i <= sheetCount; i++) {
            sb.append("<Relationship Id=\"rId").append(i)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" ")
                    .append("Target=\"worksheets/sheet").append(i).append(".xml\"/>");
        }
        sb.append("</Relationships>");
        return sb.toString();
    }

    private static String buildSheetXml(SheetData sheet) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
                .append("<sheetData>");
        for (int r = 0; r < sheet.rows.size(); r++) {
            int rowNum = r + 1;
            sb.append("<row r=\"").append(rowNum).append("\">");
            List<String> row = sheet.rows.get(r);
            for (int c = 0; c < row.size(); c++) {
                String val = row.get(c) != null ? row.get(c) : "";
                String ref = toColumnName(c) + rowNum;
                if (isNumeric(val)) {
                    sb.append("<c r=\"").append(ref).append("\"><v>")
                            .append(DocxWriter.escapeXml(val.trim())).append("</v></c>");
                } else {
                    sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(DocxWriter.escapeXml(val)).append("</t></is></c>");
                }
            }
            sb.append("</row>");
        }
        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    private static boolean isNumeric(String s) {
        if (s == null || s.trim().isEmpty()) {
            return false;
        }
        try {
            Double.parseDouble(s.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static void writeEntry(ZipOutputStream zos, String name, String xml) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(xml.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int len;
        while ((len = in.read(buf)) != -1) {
            baos.write(buf, 0, len);
        }
        return baos.toByteArray();
    }
}
