package com.cg.filescanner.engine;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Pure Java OOXML (.docx) reader and editor so Word documents can be opened,
 * edited, saved back to the original file, or saved as a copy cleanly on Android.
 */
public final class DocxReaderWriter {

    private DocxReaderWriter() {
    }

    public static String readText(InputStream docxStream) throws IOException {
        byte[] docXml = null;
        try (ZipInputStream zis = new ZipInputStream(docxStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    docXml = readAllBytes(zis);
                    break;
                }
            }
        }
        if (docXml == null) {
            throw new IOException("Invalid .docx file (missing word/document.xml)");
        }

        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(docXml));

            NodeList paragraphs = doc.getElementsByTagNameNS("*", "p");
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < paragraphs.getLength(); i++) {
                Node p = paragraphs.item(i);
                StringBuilder line = new StringBuilder();
                collectParagraphText(p, line);
                if (i > 0) {
                    out.append('\n');
                }
                out.append(line);
            }
            return out.toString();
        } catch (Exception e) {
            throw new IOException("Failed to parse Word XML: " + e.getMessage(), e);
        }
    }

    /**
     * Updates word/document.xml inside an existing .docx archive (preserving theme, styles,
     * relationships, and embedded resources when provided) or writes a clean new .docx.
     */
    public static void writeEditedDocx(InputStream optionalSourceDocx, OutputStream outputStream, String editedText)
            throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        if (optionalSourceDocx != null) {
            try (ZipInputStream zis = new ZipInputStream(optionalSourceDocx)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (!entry.isDirectory()) {
                        entries.put(entry.getName(), readAllBytes(zis));
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            byte[] fresh = DocxWriter.writeTextOnlyDocxBytes("", editedText != null ? editedText : "");
            outputStream.write(fresh);
            return;
        }

        entries.put("word/document.xml", buildUpdatedDocumentXml(editedText != null ? editedText : "")
                .getBytes(StandardCharsets.UTF_8));

        try (ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            zos.setLevel(Deflater.BEST_COMPRESSION);
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
    }

    private static String buildUpdatedDocumentXml(String editedText) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">");
        sb.append("<w:body>");

        String[] lines = editedText.split("\\r?\\n", -1);
        for (String line : lines) {
            sb.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                    .append(DocxWriter.escapeXml(line))
                    .append("</w:t></w:r></w:p>");
        }

        sb.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
                .append("<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr>");
        sb.append("</w:body></w:document>");
        return sb.toString();
    }

    private static void collectParagraphText(Node node, StringBuilder line) {
        if (node instanceof Element el) {
            String local = el.getLocalName() != null ? el.getLocalName() : el.getNodeName();
            if ("t".equals(local)) {
                line.append(el.getTextContent());
                return;
            }
            if ("tab".equals(local)) {
                line.append('\t');
                return;
            }
            if ("br".equals(local)) {
                line.append('\n');
                return;
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            collectParagraphText(children.item(i), line);
        }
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
