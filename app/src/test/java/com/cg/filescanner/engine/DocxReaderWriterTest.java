package com.cg.filescanner.engine;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.zip.Deflater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DocxReaderWriterTest {

    @Test
    public void readAndEditDocxPreservesAndUpdatesParagraphs() throws Exception {
        byte[] initial = DocxWriter.writeTextOnlyDocxBytes("Title", "First line\nSecond line");
        String extracted = DocxReaderWriter.readText(new ByteArrayInputStream(initial));
        assertTrue(extracted.contains("First line"));
        assertTrue(extracted.contains("Second line"));

        ByteArrayOutputStream editedOut = new ByteArrayOutputStream();
        DocxReaderWriter.writeEditedDocx(
                new ByteArrayInputStream(initial),
                editedOut,
                "Updated Paragraph 1\nUpdated Paragraph 2");

        String reread = DocxReaderWriter.readText(new ByteArrayInputStream(editedOut.toByteArray()));
        assertEquals("Updated Paragraph 1\nUpdated Paragraph 2", reread);
    }

    @Test
    public void writeNewDocxWhenSourceIsNullProducesReadableDocx() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxReaderWriter.writeEditedDocx(null, out, "Hello & World");
        String reread = DocxReaderWriter.readText(new ByteArrayInputStream(out.toByteArray()));
        assertEquals("Hello & World", reread);
    }
}
