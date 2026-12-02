package com.cg.filescanner.model;

import java.util.ArrayList;
import java.util.List;

public class ScannedDocument {
    private String id;
    private String title;
    private long createdAt;
    private long updatedAt;
    private List<String> pagePaths = new ArrayList<>();

    public ScannedDocument() {
    }

    public ScannedDocument(String id, String title, long createdAt, long updatedAt, List<String> pagePaths) {
        this.id = id;
        this.title = title;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        if (pagePaths != null) {
            this.pagePaths = new ArrayList<>(pagePaths);
        }
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<String> getPagePaths() {
        return pagePaths;
    }

    public void setPagePaths(List<String> pagePaths) {
        this.pagePaths = pagePaths != null ? new ArrayList<>(pagePaths) : new ArrayList<>();
    }
}
