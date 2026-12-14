package com.clipcraft.service;

import com.clipcraft.dao.EditOperationDAO;
import com.clipcraft.dao.TimelineClipDAO;
import com.clipcraft.model.EditOperation;
import com.clipcraft.model.TimelineClip;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages timeline Undo/Redo history backed by the SQLite EditOperations table.
 * Each undoable timeline mutation stores its before/after clip snapshots in
 * EditOperations.parameters_json so history survives across sessions and shows
 * up in the project's Edit History log.
 */
public class TimelineHistoryService {

    public static final String OP_ADD_CLIP = "TIMELINE_ADD_CLIP";
    public static final String OP_ADD_TEXT = "TIMELINE_ADD_TEXT";
    public static final String OP_MOVE_CLIP = "TIMELINE_MOVE_CLIP";
    public static final String OP_TRIM_CLIP = "TIMELINE_TRIM_CLIP";
    public static final String OP_SPLIT_CLIP = "TIMELINE_SPLIT_CLIP";
    public static final String OP_UPDATE_TEXT = "TIMELINE_UPDATE_TEXT";
    public static final String OP_UPDATE_AUDIO = "TIMELINE_UPDATE_AUDIO";
    public static final String OP_UPDATE_TRANSITION = "TIMELINE_UPDATE_TRANSITION";
    public static final String OP_UPDATE_FILTER = "TIMELINE_UPDATE_FILTER";
    public static final String OP_DELETE_CLIP = "TIMELINE_DELETE_CLIP";

    private final int projectId;
    private final EditOperationDAO operationDAO = new EditOperationDAO();
    private final TimelineClipDAO clipDAO = new TimelineClipDAO();

    private final Deque<HistoryEntry> undoStack = new ArrayDeque<>();
    private final Deque<HistoryEntry> redoStack = new ArrayDeque<>();

    public TimelineHistoryService(int projectId) {
        this.projectId = projectId;
    }

    public void loadFromDatabase() throws SQLException {
        undoStack.clear();
        redoStack.clear();

        List<EditOperation> ops = operationDAO.getOperations(projectId);
        for (EditOperation op : ops) {
            if (op.getOperationType() == null || !op.getOperationType().startsWith("TIMELINE_")) {
                continue;
            }
            HistoryEntry entry = parseEntry(op);
            if (entry != null) {
                undoStack.push(entry);
            }
        }
    }

    public void recordOperation(
            String operationType,
            String description,
            Integer primaryClipId,
            List<TimelineClip> beforeClips,
            List<TimelineClip> afterClips) throws SQLException {

        List<TimelineClip> beforeCopy = copyList(beforeClips);
        List<TimelineClip> afterCopy = copyList(afterClips);

        String json = serializePayload(description, beforeCopy, afterCopy);
        Integer safeClipId = resolveExistingClipId(primaryClipId, afterCopy);

        int opId = operationDAO.addOperation(projectId, safeClipId, operationType, json);

        undoStack.push(new HistoryEntry(
                opId,
                safeClipId,
                operationType,
                description,
                json,
                beforeCopy,
                afterCopy
        ));
        redoStack.clear();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public String getUndoDescription() {
        return undoStack.isEmpty() ? null : undoStack.peek().description;
    }

    public String getRedoDescription() {
        return redoStack.isEmpty() ? null : redoStack.peek().description;
    }

    public String undo() throws SQLException {
        if (undoStack.isEmpty()) {
            return null;
        }

        HistoryEntry entry = undoStack.pop();
        try {
            TimelineClipDAO.StateTransitionResult result =
                    clipDAO.applyClipStateTransition(projectId, entry.afterClips, entry.beforeClips);
            operationDAO.deleteOperation(entry.operationId);
            redoStack.push(entry);
            return formatTransitionMessage(entry.description, result);
        } catch (SQLException e) {
            undoStack.push(entry);
            throw e;
        }
    }

    public String redo() throws SQLException {
        if (redoStack.isEmpty()) {
            return null;
        }

        HistoryEntry entry = redoStack.pop();
        try {
            TimelineClipDAO.StateTransitionResult result =
                    clipDAO.applyClipStateTransition(projectId, entry.beforeClips, entry.afterClips);
            Integer safeClipId = resolveExistingClipId(entry.clipId, entry.afterClips);
            if (safeClipId != null && clipDAO.getClipById(safeClipId) == null) {
                safeClipId = null;
            }
            int newOpId = operationDAO.addOperation(
                    projectId,
                    safeClipId,
                    entry.operationType,
                    entry.parametersJson
            );
            entry.operationId = newOpId;
            entry.clipId = safeClipId;
            undoStack.push(entry);
            return formatTransitionMessage(entry.description, result);
        } catch (SQLException e) {
            redoStack.push(entry);
            throw e;
        }
    }

    private String formatTransitionMessage(String baseDescription, TimelineClipDAO.StateTransitionResult result) {
        if (result == null || (result.remappedTrackCount() == 0 && result.skippedMissingMediaCount() == 0)) {
            return baseDescription;
        }
        List<String> notes = new ArrayList<>();
        if (result.remappedTrackCount() > 0) {
            notes.add("restored onto fallback track");
        }
        if (result.skippedMissingMediaCount() > 0) {
            notes.add("skipped " + result.skippedMissingMediaCount() + " clip(s) whose media was deleted");
        }
        return baseDescription + " (" + String.join("; ", notes) + ")";
    }

    private Integer resolveExistingClipId(Integer candidate, List<TimelineClip> currentAfterClips) {
        if (candidate == null) {
            return null;
        }
        for (TimelineClip clip : currentAfterClips) {
            if (clip.getClipId() == candidate) {
                return candidate;
            }
        }
        return null;
    }

    private List<TimelineClip> copyList(List<TimelineClip> clips) {
        List<TimelineClip> copy = new ArrayList<>();
        if (clips == null) {
            return copy;
        }
        for (TimelineClip c : clips) {
            if (c != null) {
                copy.add(new TimelineClip(
                        c.getClipId(),
                        c.getTrackId(),
                        c.getMediaId(),
                        c.getClipType(),
                        c.getClipName(),
                        c.getStartTime(),
                        c.getSourceIn(),
                        c.getSourceOut(),
                        c.getDuration(),
                        c.getPositionIndex(),
                        c.getTextContent(),
                        c.getFontSize(),
                        c.getFontFamily(),
                        c.getTextColor(),
                        c.getTextPosition(),
                        c.getTextX(),
                        c.getTextY(),
                        c.isTextBgEnabled(),
                        c.getTextBgColor(),
                        c.getVolume(),
                        c.getFadeIn(),
                        c.getFadeOut(),
                        c.getTargetTrackId(),
                        c.getTransitionType(),
                        c.getTransitionDuration(),
                        c.getFilterPreset(),
                        c.getBrightness(),
                        c.getContrast(),
                        c.getSaturation(),
                        c.getBlur()
                ));
            }
        }
        return copy;
    }

    // --- Minimal self-contained JSON serialization / deserialization ---

    private String serializePayload(String description, List<TimelineClip> before, List<TimelineClip> after) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"desc\":").append(jsonString(description != null ? description : "")).append(',');
        sb.append("\"before\":");
        appendClipArray(sb, before);
        sb.append(',');
        sb.append("\"after\":");
        appendClipArray(sb, after);
        sb.append('}');
        return sb.toString();
    }

    private void appendClipArray(StringBuilder sb, List<TimelineClip> clips) {
        sb.append('[');
        for (int i = 0; i < clips.size(); i++) {
            if (i > 0) sb.append(',');
            TimelineClip c = clips.get(i);
            sb.append('{');
            sb.append("\"clipId\":").append(c.getClipId()).append(',');
            sb.append("\"trackId\":").append(c.getTrackId()).append(',');
            sb.append("\"mediaId\":").append(c.getMediaId() == null ? "null" : c.getMediaId()).append(',');
            sb.append("\"clipType\":").append(jsonString(c.getClipType())).append(',');
            sb.append("\"clipName\":").append(jsonString(c.getClipName())).append(',');
            sb.append("\"startTime\":").append(formatNum(c.getStartTime())).append(',');
            sb.append("\"sourceIn\":").append(formatNum(c.getSourceIn())).append(',');
            sb.append("\"sourceOut\":").append(c.getSourceOut() == null ? "null" : formatNum(c.getSourceOut())).append(',');
            sb.append("\"duration\":").append(formatNum(c.getDuration())).append(',');
            sb.append("\"positionIndex\":").append(c.getPositionIndex()).append(',');
            sb.append("\"textContent\":").append(c.getTextContent() == null ? "null" : jsonString(c.getTextContent())).append(',');
            sb.append("\"fontSize\":").append(c.getFontSize()).append(',');
            sb.append("\"fontFamily\":").append(jsonString(c.getFontFamily())).append(',');
            sb.append("\"textColor\":").append(jsonString(c.getTextColor())).append(',');
            sb.append("\"textPosition\":").append(jsonString(c.getTextPosition())).append(',');
            sb.append("\"textX\":").append(formatNum(c.getTextX())).append(',');
            sb.append("\"textY\":").append(formatNum(c.getTextY())).append(',');
            sb.append("\"textBgEnabled\":").append(c.isTextBgEnabled()).append(',');
            sb.append("\"textBgColor\":").append(jsonString(c.getTextBgColor())).append(',');
            sb.append("\"volume\":").append(formatNum(c.getVolume())).append(',');
            sb.append("\"fadeIn\":").append(formatNum(c.getFadeIn())).append(',');
            sb.append("\"fadeOut\":").append(formatNum(c.getFadeOut())).append(',');
            sb.append("\"targetTrackId\":").append(c.getTargetTrackId() == null ? "null" : c.getTargetTrackId()).append(',');
            sb.append("\"transitionType\":").append(jsonString(c.getTransitionType())).append(',');
            sb.append("\"transitionDuration\":").append(formatNum(c.getTransitionDuration())).append(',');
            sb.append("\"filterPreset\":").append(jsonString(c.getFilterPreset())).append(',');
            sb.append("\"brightness\":").append(formatNum(c.getBrightness())).append(',');
            sb.append("\"contrast\":").append(formatNum(c.getContrast())).append(',');
            sb.append("\"saturation\":").append(formatNum(c.getSaturation())).append(',');
            sb.append("\"blur\":").append(formatNum(c.getBlur()));
            sb.append('}');
        }
        sb.append(']');
    }

    private String formatNum(double value) {
        return String.format(Locale.US, "%.4f", value);
    }

    private String jsonString(String value) {
        if (value == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private HistoryEntry parseEntry(EditOperation op) {
        String json = op.getParametersJson();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            Object parsed = new JsonParser(json).parseValue();
            if (!(parsed instanceof Map<?, ?> map)) {
                return null;
            }
            String desc = map.get("desc") instanceof String s ? s : op.getOperationType();
            List<TimelineClip> before = parseClipList((List<Object>) map.get("before"));
            List<TimelineClip> after = parseClipList((List<Object>) map.get("after"));
            return new HistoryEntry(
                    op.getOperationId(),
                    op.getClipId(),
                    op.getOperationType(),
                    desc,
                    json,
                    before,
                    after
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private List<TimelineClip> parseClipList(List<Object> list) {
        List<TimelineClip> clips = new ArrayList<>();
        if (list == null) return clips;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) continue;
            Map<String, Object> map = (Map<String, Object>) m;
            int clipId = asInt(map.get("clipId"), 0);
            int trackId = asInt(map.get("trackId"), 0);
            Integer mediaId = map.get("mediaId") == null ? null : asInt(map.get("mediaId"), 0);
            String clipType = asString(map.get("clipType"), "VIDEO");
            String clipName = asString(map.get("clipName"), "Clip");
            double startTime = asDouble(map.get("startTime"), 0.0);
            double sourceIn = asDouble(map.get("sourceIn"), 0.0);
            Double sourceOut = map.get("sourceOut") == null ? null : asDouble(map.get("sourceOut"), 0.0);
            double duration = asDouble(map.get("duration"), 0.0);
            int positionIndex = asInt(map.get("positionIndex"), 0);
            String textContent = map.get("textContent") == null ? null : asString(map.get("textContent"), null);
            int fontSize = asInt(map.get("fontSize"), TimelineClip.DEFAULT_FONT_SIZE);
            String fontFamily = asString(map.get("fontFamily"), TimelineClip.DEFAULT_FONT_FAMILY);
            String textColor = asString(map.get("textColor"), TimelineClip.DEFAULT_TEXT_COLOR);
            String textPosition = asString(map.get("textPosition"), TimelineClip.DEFAULT_TEXT_POSITION);
            double[] presetXY = TimelineClip.presetCoords(textPosition);
            double textX = asDouble(map.get("textX"), presetXY[0]);
            double textY = asDouble(map.get("textY"), presetXY[1]);
            boolean textBgEnabled = map.get("textBgEnabled") instanceof Boolean b ? b : TimelineClip.DEFAULT_TEXT_BG_ENABLED;
            String textBgColor = asString(map.get("textBgColor"), TimelineClip.DEFAULT_TEXT_BG_COLOR);
            double volume = asDouble(map.get("volume"), TimelineClip.DEFAULT_VOLUME);
            double fadeIn = asDouble(map.get("fadeIn"), 0.0);
            double fadeOut = asDouble(map.get("fadeOut"), 0.0);
            Integer targetTrackId = map.get("targetTrackId") == null ? null : asInt(map.get("targetTrackId"), 0);
            String transitionType = asString(map.get("transitionType"), TimelineClip.DEFAULT_TRANSITION_TYPE);
            double transitionDuration = asDouble(map.get("transitionDuration"), TimelineClip.DEFAULT_TRANSITION_DURATION);
            String filterPreset = asString(map.get("filterPreset"), TimelineClip.DEFAULT_FILTER_PRESET);
            double brightness = asDouble(map.get("brightness"), TimelineClip.DEFAULT_BRIGHTNESS);
            double contrast = asDouble(map.get("contrast"), TimelineClip.DEFAULT_CONTRAST);
            double saturation = asDouble(map.get("saturation"), TimelineClip.DEFAULT_SATURATION);
            double blur = asDouble(map.get("blur"), TimelineClip.DEFAULT_BLUR);

            clips.add(new TimelineClip(
                    clipId, trackId, mediaId, clipType, clipName,
                    startTime, sourceIn, sourceOut, duration, positionIndex, textContent,
                    fontSize, fontFamily, textColor, textPosition, textX, textY,
                    textBgEnabled, textBgColor,
                    volume, fadeIn, fadeOut, targetTrackId,
                    transitionType, transitionDuration,
                    filterPreset, brightness, contrast, saturation, blur
            ));
        }
        return clips;
    }

    private int asInt(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        return fallback;
    }

    private double asDouble(Object val, double fallback) {
        if (val instanceof Number n) return n.doubleValue();
        return fallback;
    }

    private String asString(Object val, String fallback) {
        return val instanceof String s ? s : fallback;
    }

    private static final class HistoryEntry {
        int operationId;
        Integer clipId;
        final String operationType;
        final String description;
        final String parametersJson;
        final List<TimelineClip> beforeClips;
        final List<TimelineClip> afterClips;

        HistoryEntry(
                int operationId,
                Integer clipId,
                String operationType,
                String description,
                String parametersJson,
                List<TimelineClip> beforeClips,
                List<TimelineClip> afterClips) {
            this.operationId = operationId;
            this.clipId = clipId;
            this.operationType = operationType;
            this.description = description;
            this.parametersJson = parametersJson;
            this.beforeClips = beforeClips;
            this.afterClips = afterClips;
        }
    }

    private static final class JsonParser {
        private final String input;
        private int pos;

        JsonParser(String input) {
            this.input = input;
        }

        Object parseValue() {
            skipWhitespace();
            if (pos >= input.length()) throw new IllegalArgumentException("Unexpected end of JSON");
            char c = input.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            pos++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWhitespace();
                if (peek('}')) {
                    pos++;
                    return map;
                }
                expect(',');
            }
        }

        private List<Object> parseArray() {
            pos++; // '['
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    pos++;
                    return list;
                }
                expect(',');
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < input.length()) {
                char c = input.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= input.length()) throw new IllegalArgumentException("Bad escape");
                    char esc = input.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            String hex = input.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Unknown escape: " + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        private Object parseLiteral(String literal, Object value) {
            if (!input.startsWith(literal, pos)) {
                throw new IllegalArgumentException("Expected " + literal);
            }
            pos += literal.length();
            return value;
        }

        private Number parseNumber() {
            int start = pos;
            if (pos < input.length() && input.charAt(pos) == '-') pos++;
            while (pos < input.length() && Character.isDigit(input.charAt(pos))) pos++;
            boolean isDecimal = false;
            if (pos < input.length() && input.charAt(pos) == '.') {
                isDecimal = true;
                pos++;
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) pos++;
            }
            if (pos < input.length() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                isDecimal = true;
                pos++;
                if (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) pos++;
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) pos++;
            }
            String token = input.substring(start, pos);
            return isDecimal ? Double.parseDouble(token) : Long.parseLong(token);
        }

        private void skipWhitespace() {
            while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        private boolean peek(char c) {
            return pos < input.length() && input.charAt(pos) == c;
        }

        private void expect(char c) {
            if (pos >= input.length() || input.charAt(pos) != c) {
                throw new IllegalArgumentException("Expected '" + c + "' at pos " + pos);
            }
            pos++;
        }
    }
}
