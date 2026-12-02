package com.cg.filescanner.engine;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DocxWriterTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void writeDocxIncludesRequiredOoxmlEntriesAndEscapesText() throws Exception {
        File out = tempFolder.newFile("scan_test.docx");
        byte[] fakeJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, 0x01, 0x02, (byte) 0xFF, (byte) 0xD9};
        DocxWriter.PageContent page = new DocxWriter.PageContent(
                fakeJpeg, 800, 1200, "Amount < 500 & Tax > 0");

        DocxWriter.writeDocx(out, "Invoice & Receipt", List.of(page), Deflater.BEST_COMPRESSION);

        assertTrue(out.exists());
        assertTrue(out.length() > 0);

        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(out))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), zis.readAllBytes());
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"));
        assertTrue(entries.containsKey("_rels/.rels"));
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"));
        assertTrue(entries.containsKey("word/document.xml"));
        assertTrue(entries.containsKey("word/media/image1.jpg"));

        String docXml = new String(entries.get("word/document.xml"), StandardCharsets.UTF_8);
        assertTrue(docXml.contains("Invoice &amp; Receipt"));
        assertTrue(docXml.contains("Amount &lt; 500 &amp; Tax &gt; 0"));
        assertTrue(docXml.contains("rIdImg1"));
        assertEquals(fakeJpeg.length, entries.get("word/media/image1.jpg").length);
    }

    @Test
    public void writeTextOnlyDocxProducesValidArchive() throws Exception {
        byte[] docx = DocxWriter.writeTextOnlyDocxBytes("OCR Notes", "Line 1\nLine 2");
        assertTrue(docx.length > 0);

        boolean foundDocXml = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(docx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                    assertTrue(xml.contains("Line 1"));
                    assertTrue(xml.contains("Line 2"));
                    foundDocXml = true;
                }
            }
        }
        assertTrue(foundDocXml);
    }
}
