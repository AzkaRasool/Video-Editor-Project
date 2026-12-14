package com.clipcraft.model;

public class TimelineClip {

    public static final int DEFAULT_FONT_SIZE = 40;
    public static final String DEFAULT_FONT_FAMILY = "Arial Bold";
    public static final String DEFAULT_TEXT_COLOR = "#FFFFFF";
    public static final String DEFAULT_TEXT_POSITION = "BOTTOM";
    public static final double DEFAULT_TEXT_X = 0.50;
    public static final double DEFAULT_TEXT_Y = 0.88;
    public static final boolean DEFAULT_TEXT_BG_ENABLED = false;
    public static final String DEFAULT_TEXT_BG_COLOR = "#000000";
    public static final double DEFAULT_VOLUME = 1.0;
    public static final String DEFAULT_TRANSITION_TYPE = "NONE";
    public static final double DEFAULT_TRANSITION_DURATION = 0.0;
    public static final String DEFAULT_FILTER_PRESET = "NONE";
    public static final double DEFAULT_BRIGHTNESS = 0.0;
    public static final double DEFAULT_CONTRAST = 1.0;
    public static final double DEFAULT_SATURATION = 1.0;
    public static final double DEFAULT_BLUR = 0.0;

    private int clipId;
    private int trackId;
    private Integer mediaId;
    private String clipType;
    private String clipName;
    private double startTime;
    private double sourceIn;
    private Double sourceOut;
    private double duration;
    private int positionIndex;
    private String textContent;

    // Text styling properties (used by TEXT clips)
    private int fontSize;
    private String fontFamily;
    private String textColor;
    private String textPosition;
    private double textX;
    private double textY;
    private boolean textBgEnabled;
    private String textBgColor;

    // Audio control properties (used by VIDEO and AUDIO clips)
    private double volume;
    private double fadeIn;
    private double fadeOut;

    // Optional target video track for TEXT clips (null = global across all videos)
    private Integer targetTrackId;

    // Video/Image clip transition-in properties (applied at clip start in FFmpeg export/preview)
    private String transitionType;
    private double transitionDuration;

    // Video/Image color adjustment & filter properties
    private String filterPreset;
    private double brightness;
    private double contrast;
    private double saturation;
    private double blur;

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent) {
        this(clipId, trackId, mediaId, clipType, clipName, startTime,
                sourceIn, sourceOut, duration, positionIndex, textContent,
                DEFAULT_FONT_SIZE, DEFAULT_TEXT_COLOR, DEFAULT_TEXT_POSITION,
                DEFAULT_TEXT_X, DEFAULT_TEXT_Y,
                DEFAULT_VOLUME, 0.0, 0.0, null);
    }

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent,
                        int fontSize, String textColor, String textPosition,
                        double volume, double fadeIn, double fadeOut) {
        this(clipId, trackId, mediaId, clipType, clipName, startTime,
                sourceIn, sourceOut, duration, positionIndex, textContent,
                fontSize, textColor, textPosition,
                presetCoords(textPosition)[0], presetCoords(textPosition)[1],
                volume, fadeIn, fadeOut, null);
    }

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent,
                        int fontSize, String textColor, String textPosition,
                        double volume, double fadeIn, double fadeOut,
                        Integer targetTrackId) {
        this(clipId, trackId, mediaId, clipType, clipName, startTime,
                sourceIn, sourceOut, duration, positionIndex, textContent,
                fontSize, textColor, textPosition,
                presetCoords(textPosition)[0], presetCoords(textPosition)[1],
                volume, fadeIn, fadeOut, targetTrackId);
    }

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent,
                        int fontSize, String textColor, String textPosition,
                        double textX, double textY,
                        double volume, double fadeIn, double fadeOut,
                        Integer targetTrackId) {
        this(clipId, trackId, mediaId, clipType, clipName, startTime,
                sourceIn, sourceOut, duration, positionIndex, textContent,
                fontSize, DEFAULT_FONT_FAMILY, textColor, textPosition, textX, textY,
                DEFAULT_TEXT_BG_ENABLED, DEFAULT_TEXT_BG_COLOR,
                volume, fadeIn, fadeOut, targetTrackId);
    }

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent,
                        int fontSize, String fontFamily, String textColor, String textPosition,
                        double textX, double textY,
                        boolean textBgEnabled, String textBgColor,
                        double volume, double fadeIn, double fadeOut,
                        Integer targetTrackId) {
        this(clipId, trackId, mediaId, clipType, clipName, startTime,
                sourceIn, sourceOut, duration, positionIndex, textContent,
                fontSize, fontFamily, textColor, textPosition, textX, textY,
                textBgEnabled, textBgColor, volume, fadeIn, fadeOut, targetTrackId,
                DEFAULT_TRANSITION_TYPE, DEFAULT_TRANSITION_DURATION);
    }

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent,
                        int fontSize, String fontFamily, String textColor, String textPosition,
                        double textX, double textY,
                        boolean textBgEnabled, String textBgColor,
                        double volume, double fadeIn, double fadeOut,
                        Integer targetTrackId,
                        String transitionType, double transitionDuration) {
        this(clipId, trackId, mediaId, clipType, clipName, startTime,
                sourceIn, sourceOut, duration, positionIndex, textContent,
                fontSize, fontFamily, textColor, textPosition, textX, textY,
                textBgEnabled, textBgColor, volume, fadeIn, fadeOut, targetTrackId,
                transitionType, transitionDuration,
                DEFAULT_FILTER_PRESET, DEFAULT_BRIGHTNESS, DEFAULT_CONTRAST, DEFAULT_SATURATION, DEFAULT_BLUR);
    }

    public TimelineClip(int clipId, int trackId,
                        Integer mediaId, String clipType,
                        String clipName, double startTime,
                        double sourceIn, Double sourceOut,
                        double duration, int positionIndex,
                        String textContent,
                        int fontSize, String fontFamily, String textColor, String textPosition,
                        double textX, double textY,
                        boolean textBgEnabled, String textBgColor,
                        double volume, double fadeIn, double fadeOut,
                        Integer targetTrackId,
                        String transitionType, double transitionDuration,
                        String filterPreset, double brightness, double contrast, double saturation, double blur) {
        this.clipId = clipId;
        this.trackId = trackId;
        this.mediaId = mediaId;
        this.clipType = clipType;
        this.clipName = clipName;
        this.startTime = startTime;
        this.sourceIn = sourceIn;
        this.sourceOut = sourceOut;
        this.duration = duration;
        this.positionIndex = positionIndex;
        this.textContent = textContent;
        this.fontSize = fontSize > 0 ? fontSize : DEFAULT_FONT_SIZE;
        this.fontFamily = (fontFamily == null || fontFamily.isBlank()) ? DEFAULT_FONT_FAMILY : fontFamily;
        this.textColor = (textColor == null || textColor.isBlank()) ? DEFAULT_TEXT_COLOR : textColor;
        this.textPosition = (textPosition == null || textPosition.isBlank()) ? DEFAULT_TEXT_POSITION : textPosition;
        this.textX = clampCoord(textX, DEFAULT_TEXT_X);
        this.textY = clampCoord(textY, DEFAULT_TEXT_Y);
        this.textBgEnabled = textBgEnabled;
        this.textBgColor = (textBgColor == null || textBgColor.isBlank()) ? DEFAULT_TEXT_BG_COLOR : textBgColor;
        this.volume = Math.max(0.0, volume);
        this.fadeIn = Math.max(0.0, fadeIn);
        this.fadeOut = Math.max(0.0, fadeOut);
        this.targetTrackId = targetTrackId;
        this.transitionType = normalizeTransition(transitionType);
        this.transitionDuration = "NONE".equals(this.transitionType)
                ? 0.0
                : Math.max(0.0, Math.min(3.0, Double.isFinite(transitionDuration) ? transitionDuration : 0.0));
        this.filterPreset = normalizeFilterPreset(filterPreset);
        this.brightness = clampRange(brightness, -0.50, 0.50, DEFAULT_BRIGHTNESS);
        this.contrast = clampRange(contrast, 0.50, 1.80, DEFAULT_CONTRAST);
        this.saturation = clampRange(saturation, 0.0, 2.0, DEFAULT_SATURATION);
        this.blur = clampRange(blur, 0.0, 10.0, DEFAULT_BLUR);
    }

    public static String normalizeFilterPreset(String preset) {
        if (preset == null || preset.isBlank()) return DEFAULT_FILTER_PRESET;
        return switch (preset.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "GRAYSCALE", "BW_DRAMATIC", "WARM", "COOL", "VINTAGE", "VIVID", "SOFT_BLUR", "CUSTOM" ->
                    preset.trim().toUpperCase(java.util.Locale.ROOT);
            default -> DEFAULT_FILTER_PRESET;
        };
    }

    public static String filterDisplayName(String preset) {
        if (preset == null) return "Normal";
        return switch (preset.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "GRAYSCALE" -> "Grayscale";
            case "BW_DRAMATIC" -> "B&W Dramatic";
            case "WARM" -> "Warm";
            case "COOL" -> "Cool";
            case "VINTAGE" -> "Vintage";
            case "VIVID" -> "Vivid";
            case "SOFT_BLUR" -> "Soft Blur";
            case "CUSTOM" -> "Custom";
            default -> "Normal";
        };
    }

    private static double clampRange(double val, double min, double max, double fallback) {
        if (!Double.isFinite(val)) return fallback;
        return Math.max(min, Math.min(max, val));
    }

    private static String normalizeTransition(String type) {
        if (type == null || type.isBlank()) return DEFAULT_TRANSITION_TYPE;
        return switch (type.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "FADE", "FADEBLACK", "WIPELEFT", "WIPERIGHT", "SLIDELEFT", "SLIDERIGHT", "DISSOLVE" ->
                    type.trim().toUpperCase(java.util.Locale.ROOT);
            default -> DEFAULT_TRANSITION_TYPE;
        };
    }

    public static String transitionDisplayName(String type) {
        if (type == null) return "None";
        return switch (type.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "FADE" -> "Crossfade";
            case "FADEBLACK" -> "Fade Black";
            case "WIPELEFT" -> "Wipe Left";
            case "WIPERIGHT" -> "Wipe Right";
            case "SLIDELEFT" -> "Slide Left";
            case "SLIDERIGHT" -> "Slide Right";
            case "DISSOLVE" -> "Dissolve";
            default -> "None";
        };
    }

    public static double[] presetCoords(String position) {
        if (position == null) return new double[]{DEFAULT_TEXT_X, DEFAULT_TEXT_Y};
        return switch (position.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "TOP" -> new double[]{0.50, 0.12};
            case "CENTER" -> new double[]{0.50, 0.50};
            case "TOP_LEFT" -> new double[]{0.18, 0.12};
            case "TOP_RIGHT" -> new double[]{0.82, 0.12};
            case "BOTTOM_LEFT" -> new double[]{0.18, 0.88};
            case "BOTTOM_RIGHT" -> new double[]{0.82, 0.88};
            default -> new double[]{DEFAULT_TEXT_X, DEFAULT_TEXT_Y};
        };
    }

    private static double clampCoord(double val, double fallback) {
        if (!Double.isFinite(val)) return fallback;
        return Math.max(0.04, Math.min(0.96, val));
    }

    public int getClipId() { return clipId; }
    public void setClipId(int clipId) { this.clipId = clipId; }

    public int getTrackId() { return trackId; }
    public void setTrackId(int trackId) { this.trackId = trackId; }

    public Integer getMediaId() { return mediaId; }
    public void setMediaId(Integer mediaId) { this.mediaId = mediaId; }

    public String getClipType() { return clipType; }
    public void setClipType(String clipType) { this.clipType = clipType; }

    public String getClipName() { return clipName; }
    public void setClipName(String clipName) { this.clipName = clipName; }

    public double getStartTime() { return startTime; }
    public void setStartTime(double startTime) {
        this.startTime = startTime;
    }

    public double getSourceIn() { return sourceIn; }
    public void setSourceIn(double sourceIn) {
        this.sourceIn = sourceIn;
    }

    public Double getSourceOut() { return sourceOut; }
    public void setSourceOut(Double sourceOut) {
        this.sourceOut = sourceOut;
    }

    public double getDuration() { return duration; }
    public void setDuration(double duration) {
        this.duration = duration;
    }

    public int getPositionIndex() { return positionIndex; }
    public void setPositionIndex(int positionIndex) {
        this.positionIndex = positionIndex;
    }

    public String getTextContent() { return textContent; }
    public void setTextContent(String textContent) {
        this.textContent = textContent;
    }

    public int getFontSize() { return fontSize; }
    public void setFontSize(int fontSize) {
        this.fontSize = fontSize > 0 ? fontSize : DEFAULT_FONT_SIZE;
    }

    public String getFontFamily() { return fontFamily; }
    public void setFontFamily(String fontFamily) {
        this.fontFamily = (fontFamily == null || fontFamily.isBlank()) ? DEFAULT_FONT_FAMILY : fontFamily;
    }

    public String getTextColor() { return textColor; }
    public void setTextColor(String textColor) {
        this.textColor = (textColor == null || textColor.isBlank()) ? DEFAULT_TEXT_COLOR : textColor;
    }

    public String getTextPosition() { return textPosition; }
    public void setTextPosition(String textPosition) {
        this.textPosition = (textPosition == null || textPosition.isBlank()) ? DEFAULT_TEXT_POSITION : textPosition;
    }

    public double getTextX() { return textX; }
    public void setTextX(double textX) {
        this.textX = clampCoord(textX, DEFAULT_TEXT_X);
    }

    public double getTextY() { return textY; }
    public void setTextY(double textY) {
        this.textY = clampCoord(textY, DEFAULT_TEXT_Y);
    }

    public boolean isTextBgEnabled() { return textBgEnabled; }
    public void setTextBgEnabled(boolean textBgEnabled) {
        this.textBgEnabled = textBgEnabled;
    }

    public String getTextBgColor() { return textBgColor; }
    public void setTextBgColor(String textBgColor) {
        this.textBgColor = (textBgColor == null || textBgColor.isBlank()) ? DEFAULT_TEXT_BG_COLOR : textBgColor;
    }

    public double getVolume() { return volume; }
    public void setVolume(double volume) {
        this.volume = Math.max(0.0, volume);
    }

    public double getFadeIn() { return fadeIn; }
    public void setFadeIn(double fadeIn) {
        this.fadeIn = Math.max(0.0, fadeIn);
    }

    public double getFadeOut() { return fadeOut; }
    public void setFadeOut(double fadeOut) {
        this.fadeOut = Math.max(0.0, fadeOut);
    }

    public Integer getTargetTrackId() { return targetTrackId; }
    public void setTargetTrackId(Integer targetTrackId) {
        this.targetTrackId = targetTrackId;
    }

    public String getTransitionType() { return transitionType; }
    public void setTransitionType(String transitionType) {
        this.transitionType = normalizeTransition(transitionType);
        if ("NONE".equals(this.transitionType)) {
            this.transitionDuration = 0.0;
        }
    }

    public double getTransitionDuration() { return transitionDuration; }
    public void setTransitionDuration(double transitionDuration) {
        this.transitionDuration = "NONE".equals(this.transitionType)
                ? 0.0
                : Math.max(0.0, Math.min(3.0, Double.isFinite(transitionDuration) ? transitionDuration : 0.0));
    }

    public boolean hasTransition() {
        return transitionType != null && !"NONE".equalsIgnoreCase(transitionType) && transitionDuration > 0.01;
    }

    public String getFilterPreset() { return filterPreset; }
    public void setFilterPreset(String filterPreset) {
        this.filterPreset = normalizeFilterPreset(filterPreset);
    }

    public double getBrightness() { return brightness; }
    public void setBrightness(double brightness) {
        this.brightness = clampRange(brightness, -0.50, 0.50, DEFAULT_BRIGHTNESS);
    }

    public double getContrast() { return contrast; }
    public void setContrast(double contrast) {
        this.contrast = clampRange(contrast, 0.50, 1.80, DEFAULT_CONTRAST);
    }

    public double getSaturation() { return saturation; }
    public void setSaturation(double saturation) {
        this.saturation = clampRange(saturation, 0.0, 2.0, DEFAULT_SATURATION);
    }

    public double getBlur() { return blur; }
    public void setBlur(double blur) {
        this.blur = clampRange(blur, 0.0, 10.0, DEFAULT_BLUR);
    }

    public boolean hasVisualFilter() {
        return (filterPreset != null && !"NONE".equalsIgnoreCase(filterPreset))
                || Math.abs(brightness) > 0.005
                || Math.abs(contrast - 1.0) > 0.005
                || Math.abs(saturation - 1.0) > 0.005
                || blur > 0.05;
    }

    public String getStyleSummary() {
        String bgTag = textBgEnabled ? " • BG" : "";
        if ("CUSTOM".equalsIgnoreCase(textPosition)) {
            return String.format(
                    java.util.Locale.US,
                    "%s %dpx%s",
                    fontFamily, fontSize, bgTag
            );
        }
        return fontFamily + " " + fontSize + "px" + bgTag;
    }

    @Override
    public String toString() {
        return clipName + " (" + String.format("%.2f", duration) + " sec)";
    }
}
