package com.cg.filescanner.model;

import android.graphics.Bitmap;

public enum ImageOutputFormat {
    JPEG("jpg", "image/jpeg", Bitmap.CompressFormat.JPEG, "JPG (Compact)"),
    PNG("png", "image/png", Bitmap.CompressFormat.PNG, "PNG (Lossless)"),
    WEBP("webp", "image/webp", Bitmap.CompressFormat.WEBP, "WEBP (Balanced)");

    private final String extension;
    private final String mimeType;
    private final Bitmap.CompressFormat compressFormat;
    private final String displayLabel;

    ImageOutputFormat(String extension, String mimeType, Bitmap.CompressFormat compressFormat, String displayLabel) {
        this.extension = extension;
        this.mimeType = mimeType;
        this.compressFormat = compressFormat;
        this.displayLabel = displayLabel;
    }

    public String getExtension() {
        return extension;
    }

    public String getMimeType() {
        return mimeType;
    }

    public Bitmap.CompressFormat getCompressFormat() {
        return compressFormat;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }
}
