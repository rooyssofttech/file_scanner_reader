package com.cg.filescanner.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class DeviceFileTypeTest {

    @Test
    public void mapsSupportedDocumentExtensionsCorrectly() {
        assertEquals(DeviceFileType.PDF, DeviceFileType.fromFileName("Report.PDF"));
        assertEquals(DeviceFileType.TXT, DeviceFileType.fromFileName("notes.txt"));
        assertEquals(DeviceFileType.WORD, DeviceFileType.fromFileName("letter.docx"));
        assertEquals(DeviceFileType.WORD, DeviceFileType.fromFileName("legacy.doc"));
        assertEquals(DeviceFileType.EXCEL, DeviceFileType.fromFileName("budget.xlsx"));
        assertEquals(DeviceFileType.EXCEL, DeviceFileType.fromFileName("data.csv"));
        assertEquals(DeviceFileType.PPT, DeviceFileType.fromFileName("slides.pptx"));
        assertNull(DeviceFileType.fromFileName("photo.png"));
    }
}
