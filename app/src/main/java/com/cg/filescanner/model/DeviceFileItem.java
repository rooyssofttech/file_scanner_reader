package com.cg.filescanner.model;

public class DeviceFileItem {
    private final String name;
    private final String path;
    private final String uriString;
    private final long sizeBytes;
    private final long lastModified;
    private final DeviceFileType type;
    private final String mimeType;

    public DeviceFileItem(
            String name,
            String path,
            String uriString,
            long sizeBytes,
            long lastModified,
            DeviceFileType type,
            String mimeType) {
        this.name = name;
        this.path = path;
        this.uriString = uriString;
        this.sizeBytes = sizeBytes;
        this.lastModified = lastModified;
        this.type = type;
        this.mimeType = mimeType;
    }

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }

    public String getUriString() {
        return uriString;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public long getLastModified() {
        return lastModified;
    }

    public DeviceFileType getType() {
        return type;
    }

    public String getMimeType() {
        return mimeType;
    }
}
