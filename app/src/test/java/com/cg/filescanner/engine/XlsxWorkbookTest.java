package com.cg.filescanner.engine;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class XlsxWorkbookTest {

    @Test
    public void writeAndReadMultiSheetXlsxRoundTrip() throws Exception {
        XlsxWorkbook.SheetData sheet1 = new XlsxWorkbook.SheetData("Sales", Arrays.asList(
                Arrays.asList("Item", "Qty", "Price"),
                Arrays.asList("Pen", "10", "15.5"),
                Arrays.asList("Book, A4", "2", "120")
        ));
        XlsxWorkbook.SheetData sheet2 = new XlsxWorkbook.SheetData("Summary", List.of(
                Arrays.asList("Total", "135.5")
        ));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        XlsxWorkbook.writeXlsx(out, Arrays.asList(sheet1, sheet2));

        List<XlsxWorkbook.SheetData> loaded = XlsxWorkbook.readXlsx(new ByteArrayInputStream(out.toByteArray()));
        assertEquals(2, loaded.size());
        assertEquals("Sales", loaded.get(0).name);
        assertEquals("Book, A4", loaded.get(0).rows.get(2).get(0));
        assertEquals("135.5", loaded.get(1).rows.get(0).get(1));
    }

    @Test
    public void csvRoundTripHandlesCommasAndQuotes() throws Exception {
        XlsxWorkbook.SheetData sheet = new XlsxWorkbook.SheetData("CSV", new ArrayList<>(Arrays.asList(
                Arrays.asList("Name", "Notes"),
                Arrays.asList("Alice", "Has, comma & \"quotes\"")
        )));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        XlsxWorkbook.writeCsv(out, sheet);

        XlsxWorkbook.SheetData parsed = XlsxWorkbook.readCsv(new ByteArrayInputStream(out.toByteArray()), "CSV");
        assertEquals(2, parsed.rows.size());
        assertEquals("Has, comma & \"quotes\"", parsed.rows.get(1).get(1));
    }
}
