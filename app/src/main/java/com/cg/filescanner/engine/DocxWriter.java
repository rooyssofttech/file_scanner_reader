package com.cg.filescanner.engine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Pure Java OOXML (.docx) generator producing valid Microsoft Word / Google Docs
 * compatible files containing scanned page images and/or extracted OCR text.
 */
public final class DocxWriter {

    public static class PageContent {
        public final byte[] jpegBytes;
        public final int widthPx;
        public final int heightPx;
        public final String ocrText;

        public PageContent(byte[] jpegBytes, int widthPx, int heightPx, String ocrText) {
            this.jpegBytes = jpegBytes;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
            this.ocrText = ocrText;
        }
    }

    private DocxWriter() {
    }

    public static void writeDocx(File outputFile, String documentTitle, List<PageContent> pages, int compressionLevel)
            throws IOException {
        try (FileOutputStream fos = new FileOutputStream(outputFile);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zos.setLevel(Math.max(Deflater.NO_COMPRESSION, Math.min(Deflater.BEST_COMPRESSION, compressionLevel)));

            writeEntry(zos, "[Content_Types].xml", buildContentTypesXml());
            writeEntry(zos, "_rels/.rels", buildRootRelsXml());
            writeEntry(zos, "word/_rels/document.xml.rels", buildDocumentRelsXml(pages));
            writeEntry(zos, "word/document.xml", buildDocumentXml(documentTitle, pages));

            for (int i = 0; i < pages.size(); i++) {
                PageContent page = pages.get(i);
                if (page.jpegBytes != null && page.jpegBytes.length > 0) {
                    writeBinaryEntry(zos, "word/media/image" + (i + 1) + ".jpg", page.jpegBytes);
                }
            }
        }
    }

    public static byte[] writeTextOnlyDocxBytes(String title, String bodyText) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.setLevel(Deflater.BEST_COMPRESSION);
            List<PageContent> pages = List.of(new PageContent(null, 0, 0, bodyText));
            writeEntry(zos, "[Content_Types].xml", buildContentTypesXml());
            writeEntry(zos, "_rels/.rels", buildRootRelsXml());
            writeEntry(zos, "word/_rels/document.xml.rels", buildDocumentRelsXml(pages));
            writeEntry(zos, "word/document.xml", buildDocumentXml(title, pages));
        }
        return baos.toByteArray();
    }

    private static void writeEntry(ZipOutputStream zos, String name, String xml) throws IOException {
        writeBinaryEntry(zos, name, xml.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBinaryEntry(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zos.putNextEntry(entry);
        zos.write(data);
        zos.closeEntry();
    }

    private static String buildContentTypesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>"
                + "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>"
                + "<Default Extension=\"png\" ContentType=\"image/png\"/>"
                + "<Override PartName=\"/word/document.xml\" "
                + "ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "</Types>";
    }

    private static String buildRootRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" "
                + "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" "
                + "Target=\"word/document.xml\"/>"
                + "</Relationships>";
    }

    private static String buildDocumentRelsXml(List<PageContent> pages) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 0; i < pages.size(); i++) {
            PageContent page = pages.get(i);
            if (page.jpegBytes != null && page.jpegBytes.length > 0) {
                int idx = i + 1;
                sb.append("<Relationship Id=\"rIdImg").append(idx).append("\" ")
                        .append("Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" ")
                        .append("Target=\"media/image").append(idx).append(".jpg\"/>");
            }
        }
        sb.append("</Relationships>");
        return sb.toString();
    }

    private static String buildDocumentXml(String title, List<PageContent> pages) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" ")
                .append("xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" ")
                .append("xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
                .append("xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">");
        sb.append("<w:body>");

        if (title != null && !title.trim().isEmpty()) {
            sb.append("<w:p><w:r><w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr><w:t xml:space=\"preserve\">")
                    .append(escapeXml(title.trim()))
                    .append("</w:t></w:r></w:p>");
        }

        // Fit image inside standard ~6.5 inch printable page width (5943600 EMUs)
        final long maxWidthEmus = 5943600L;
        final long maxHeightEmus = 7800000L;

        for (int i = 0; i < pages.size(); i++) {
            PageContent page = pages.get(i);
            int idx = i + 1;

            if (page.jpegBytes != null && page.jpegBytes.length > 0 && page.widthPx > 0 && page.heightPx > 0) {
                double aspect = (double) page.heightPx / page.widthPx;
                long cx = maxWidthEmus;
                long cy = Math.round(cx * aspect);
                if (cy > maxHeightEmus) {
                    cy = maxHeightEmus;
                    cx = Math.round(cy / aspect);
                }
                sb.append(buildImageParagraph(idx, "rIdImg" + idx, cx, cy));
            }

            if (page.ocrText != null && !page.ocrText.trim().isEmpty()) {
                String[] lines = page.ocrText.split("\\r?\\n");
                for (String line : lines) {
                    sb.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                            .append(escapeXml(line))
                            .append("</w:t></w:r></w:p>");
                }
            }

            if (i < pages.size() - 1) {
                sb.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
            }
        }

        sb.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
                .append("<w:pgMar w:top=\"720\" w:right=\"720\" w:bottom=\"720\" w:left=\"720\"/></w:sectPr>");
        sb.append("</w:body></w:document>");
        return sb.toString();
    }

    private static String buildImageParagraph(int docPrId, String relId, long cx, long cy) {
        return "<w:p><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">"
                + "<wp:extent cx=\"" + cx + "\" cy=\"" + cy + "\"/>"
                + "<wp:docPr id=\"" + docPrId + "\" name=\"ScanPage" + docPrId + "\"/>"
                + "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<pic:pic><pic:nvPicPr><pic:cNvPr id=\"" + docPrId + "\" name=\"image" + docPrId + ".jpg\"/>"
                + "<pic:cNvPicPr/></pic:nvPicPr>"
                + "<pic:blipFill><a:blip r:embed=\"" + relId + "\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
                + "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"" + cx + "\" cy=\"" + cy + "\"/></a:xfrm>"
                + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>"
                + "</pic:pic></a:graphicData></a:graphic>"
                + "</wp:inline></w:drawing></w:r></w:p>";
    }

    public static String escapeXml(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '&':
                    sb.append("&amp;");
                    break;
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                case '\'':
                    sb.append("&apos;");
                    break;
                default:
                    if (c >= 0x20 || c == '\t' || c == '\n' || c == '\r') {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.toString();
    }
}
