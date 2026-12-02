package com.cg.filescanner.model;

public enum ScanFilterMode {
    MAGIC_COLOR("Magic Color"),
    BW_CRISP("B&W Crisp"),
    GRAYSCALE("Grayscale"),
    ORIGINAL("Original");

    private final String label;

    ScanFilterMode(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
