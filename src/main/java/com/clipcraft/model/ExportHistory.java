
package com.clipcraft.model;

public class ExportHistory {

    private int exportId;
    private int projectId;
    private String outputFilename;
    private String outputPath;
    private String resolution;
    private Integer frameRate;
    private String format;
    private String exportStatus;
    private String createdAt;

    public ExportHistory(int exportId, int projectId,
                         String outputFilename, String outputPath,
                         String resolution, Integer frameRate,
                         String format, String exportStatus,
                         String createdAt) {

        this.exportId = exportId;
        this.projectId = projectId;
        this.outputFilename = outputFilename;
        this.outputPath = outputPath;
        this.resolution = resolution;
        this.frameRate = frameRate;
        this.format = format;
        this.exportStatus = exportStatus;
        this.createdAt = createdAt;
    }

    public int getExportId() {
        return exportId;
    }

    public int getProjectId() {
        return projectId;
    }

    public String getOutputFilename() {
        return outputFilename;
    }

    public String getOutputPath() {
        return outputPath;
    }

    public String getResolution() {
        return resolution;
    }

    public Integer getFrameRate() {
        return frameRate;
    }

    public String getFormat() {
        return format;
    }

    public String getExportStatus() {
        return exportStatus;
    }

    public String getCreatedAt() {
        return createdAt;
    }
}

