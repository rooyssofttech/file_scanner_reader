package com.cg.filescanner.model;

import java.util.Locale;

public enum DeviceFileType {
    PDF("PDF"),
    TXT("TXT"),
    WORD("Word"),
    EXCEL("Excel"),
    PPT("PPT");

    private final String label;

    DeviceFileType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static DeviceFileType fromFileName(String fileName) {
        if (fileName == null) {
            return null;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) return PDF;
        if (lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".md")) return TXT;
        if (lower.endsWith(".docx") || lower.endsWith(".doc")) return WORD;
        if (lower.endsWith(".xlsx") || lower.endsWith(".xls") || lower.endsWith(".csv")) return EXCEL;
        if (lower.endsWith(".pptx") || lower.endsWith(".ppt")) return PPT;
        return null;
    }
}
