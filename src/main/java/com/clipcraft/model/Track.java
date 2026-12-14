package com.clipcraft.model;

public class Track {

    private int trackId;
    private int projectId;
    private String trackName;
    private String trackType;
    private int trackOrder;
    private boolean visible;
    private boolean muted;

    public Track(int trackId, int projectId,
                 String trackName, String trackType,
                 int trackOrder) {
        this(trackId, projectId, trackName, trackType, trackOrder, true, false);
    }

    public Track(int trackId, int projectId,
                 String trackName, String trackType,
                 int trackOrder, boolean visible, boolean muted) {

        this.trackId = trackId;
        this.projectId = projectId;
        this.trackName = trackName;
        this.trackType = trackType;
        this.trackOrder = trackOrder;
        this.visible = visible;
        this.muted = muted;
    }

    public int getTrackId() {
        return trackId;
    }

    public int getProjectId() {
        return projectId;
    }

    public String getTrackName() {
        return trackName;
    }

    public String getTrackType() {
        return trackType;
    }

    public int getTrackOrder() {
        return trackOrder;
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public boolean isMuted() {
        return muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    @Override
    public String toString() {
        return trackName + " (" + trackType + ")";
    }
}
