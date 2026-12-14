
package com.clipcraft.model;

public class MediaFile {

    private int mediaId;
    private int projectId;

    private String originalFilename;
    private String storedFilename;
    private String filePath;
    private String mediaType;

    private long fileSize;
    private double duration;

    private Integer width;
    private Integer height;

    public MediaFile() {
    }

    public MediaFile(
            int mediaId,
            int projectId,
            String originalFilename,
            String storedFilename,
            String filePath,
            String mediaType,
            long fileSize,
            double duration,
            Integer width,
            Integer height) {

        this.mediaId = mediaId;
        this.projectId = projectId;
        this.originalFilename = originalFilename;
        this.storedFilename = storedFilename;
        this.filePath = filePath;
        this.mediaType = mediaType;
        this.fileSize = fileSize;
        this.duration = duration;
        this.width = width;
        this.height = height;
    }

    public int getMediaId() {
        return mediaId;
    }

    public void setMediaId(int mediaId) {
        this.mediaId = mediaId;
    }

    public int getProjectId() {
        return projectId;
    }

    public void setProjectId(int projectId) {
        this.projectId = projectId;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public void setOriginalFilename(String originalFilename) {
        this.originalFilename = originalFilename;
    }

    public String getStoredFilename() {
        return storedFilename;
    }

    public void setStoredFilename(String storedFilename) {
        this.storedFilename = storedFilename;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getMediaType() {
        return mediaType;
    }

    public void setMediaType(String mediaType) {
        this.mediaType = mediaType;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public double getDuration() {
        return duration;
    }

    public void setDuration(double duration) {
        this.duration = duration;
    }

    public Integer getWidth() {
        return width;
    }

    public void setWidth(Integer width) {
        this.width = width;
    }

    public Integer getHeight() {
        return height;
    }

    public void setHeight(Integer height) {
        this.height = height;
    }

    public String getFormattedSize() {

        double size = fileSize;

        if (size < 1024) {
            return fileSize + " B";
        }

        if (size < 1024 * 1024) {
            return String.format("%.2f KB", size / 1024);
        }

        return String.format(
                "%.2f MB",
                size / (1024 * 1024)
        );
    }

    public String getFormattedDuration() {

        if (duration <= 0) {
            return "-";
        }

        int totalSeconds = (int) Math.round(duration);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;

        return String.format("%02d:%02d", minutes, seconds);
    }

    public String getDimensions() {

        if (width == null || height == null) {
            return "-";
        }

        return width + " x " + height;
    }

    @Override
    public String toString() {
        return originalFilename;
    }
}
