
package com.clipcraft.model;

public class Project {

    private int projectId;
    private int userId;
    private String projectName;
    private String projectPath;
    private String createdAt;
    private String updatedAt;

    public Project() {
    }

    public Project(
            int projectId,
            int userId,
            String projectName,
            String projectPath,
            String createdAt,
            String updatedAt) {

        this.projectId = projectId;
        this.userId = userId;
        this.projectName = projectName;
        this.projectPath = projectPath;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public int getProjectId() {
        return projectId;
    }

    public void setProjectId(int projectId) {
        this.projectId = projectId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getProjectPath() {
        return projectPath;
    }

    public void setProjectPath(String projectPath) {
        this.projectPath = projectPath;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public String getFormattedCreatedAt() {
        return formatLocalTimestamp(createdAt);
    }

    public String getFormattedUpdatedAt() {
        return formatLocalTimestamp(updatedAt);
    }

    public static String formatLocalTimestamp(String dbTimestamp) {
        if (dbTimestamp == null || dbTimestamp.isBlank()) {
            return "";
        }
        String raw = dbTimestamp.trim();
        try {
            java.time.format.DateTimeFormatter dbFmt =
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            java.time.LocalDateTime utcDateTime = java.time.LocalDateTime.parse(raw, dbFmt);
            java.time.ZonedDateTime localDateTime = utcDateTime
                    .atZone(java.time.ZoneOffset.UTC)
                    .withZoneSameInstant(java.time.ZoneId.systemDefault());
            java.time.format.DateTimeFormatter displayFmt =
                    java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", java.util.Locale.ENGLISH);
            return localDateTime.format(displayFmt);
        } catch (Exception ignored) {
            return raw;
        }
    }

    @Override
    public String toString() {
        return projectName;
    }
}
