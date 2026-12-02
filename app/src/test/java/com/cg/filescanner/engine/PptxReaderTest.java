package com.cg.filescanner.engine;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PptxReaderTest {

    @Test
    public void readsSlidesInNumericOrder() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("ppt/slides/slide2.xml"));
            zos.write(("<p:sld xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" "
                    + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">"
                    + "<p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Second Slide</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>")
                    .getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("ppt/slides/slide1.xml"));
            zos.write(("<p:sld xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" "
                    + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">"
                    + "<p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>First Slide</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>")
                    .getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        List<PptxReader.SlideData> slides = PptxReader.readSlides(new ByteArrayInputStream(baos.toByteArray()));
        assertEquals(2, slides.size());
        assertEquals(1, slides.get(0).slideNumber);
        assertTrue(slides.get(0).text.contains("First Slide"));
        assertEquals(2, slides.get(1).slideNumber);
        assertTrue(slides.get(1).text.contains("Second Slide"));
    }
}
