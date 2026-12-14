package com.clipcraft.util;

import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Shared window management (default maximized/full-screen sizing, app icon,
 * global dark monochrome stylesheet) and crisp vector icons for ClipCraft.
 */
public final class WindowUtil {

    private static final String MONOCHROME_CSS = """
            .root {
                -fx-font-family: "Segoe UI", "Inter", sans-serif;
            }
            .text-field, .password-field {
                -fx-prompt-text-fill: #6E7582;
            }
            .check-box {
                -fx-text-fill: #B8BFC9;
                -fx-cursor: hand;
            }
            .check-box .box {
                -fx-background-color: #16181E;
                -fx-border-color: #4A515E;
                -fx-border-radius: 4;
                -fx-background-radius: 4;
                -fx-border-width: 1.2;
            }
            .check-box:selected .box {
                -fx-background-color: #FFFFFF;
                -fx-border-color: #FFFFFF;
            }
            .check-box:selected .mark {
                -fx-background-color: #0A0B0E;
            }
            .table-view.stealth-table {
                -fx-background-color: #111318;
                -fx-border-color: #2A2F3A;
                -fx-border-radius: 10;
                -fx-background-radius: 10;
                -fx-table-cell-border-color: #1E222B;
            }
            .table-view.stealth-table .column-header-background {
                -fx-background-color: #171A21;
                -fx-background-radius: 10 10 0 0;
            }
            .table-view.stealth-table .column-header,
            .table-view.stealth-table .filler {
                -fx-background-color: transparent;
                -fx-border-color: transparent transparent #2A2F3A transparent;
                -fx-size: 38;
            }
            .table-view.stealth-table .column-header .label {
                -fx-text-fill: #D4D8E0;
                -fx-font-weight: bold;
                -fx-font-size: 12px;
                -fx-alignment: CENTER_LEFT;
            }
            .table-view.stealth-table .table-row-cell {
                -fx-background-color: #111318;
                -fx-cell-size: 40;
            }
            .table-view.stealth-table .table-row-cell:odd {
                -fx-background-color: #14171D;
            }
            .table-view.stealth-table .table-row-cell:hover {
                -fx-background-color: #1E222C;
            }
            .table-view.stealth-table .table-row-cell:selected {
                -fx-background-color: #2A303C;
            }
            .table-view.stealth-table .table-cell {
                -fx-text-fill: #F3F4F6;
                -fx-font-size: 13px;
                -fx-alignment: CENTER_LEFT;
                -fx-padding: 0 12 0 12;
            }
            .table-view.stealth-table .placeholder .label {
                -fx-text-fill: #8E95A2;
            }
            .scroll-bar:vertical, .scroll-bar:horizontal {
                -fx-background-color: #111318;
            }
            .scroll-bar .thumb {
                -fx-background-color: #363C49;
                -fx-background-radius: 6;
            }
            .scroll-bar .thumb:hover {
                -fx-background-color: #525A6B;
            }
            /* Studio cohesive Stealth Silver rounded controls */
            .studio-root .text-field {
                -fx-background-color: #16181F;
                -fx-text-fill: #F3F4F6;
                -fx-border-color: #2E333E;
                -fx-border-width: 1.1;
                -fx-border-radius: 8;
                -fx-background-radius: 8;
                -fx-padding: 5 10 5 10;
            }
            .studio-root .text-field:focused {
                -fx-background-color: #1B1E27;
                -fx-border-color: #8E95A2;
            }
            .studio-root .combo-box,
            .studio-root .color-picker {
                -fx-background-color: #16181F;
                -fx-border-color: #2E333E;
                -fx-border-width: 1.1;
                -fx-border-radius: 8;
                -fx-background-radius: 8;
                -fx-cursor: hand;
            }
            .studio-root .combo-box:hover,
            .studio-root .color-picker:hover,
            .studio-root .combo-box:focused,
            .studio-root .color-picker:focused {
                -fx-border-color: #7A8291;
            }
            .studio-root .combo-box .list-cell,
            .studio-root .color-picker .color-picker-label {
                -fx-text-fill: #F3F4F6;
                -fx-background-color: transparent;
            }
            .studio-root .combo-box .text-field {
                -fx-background-color: transparent;
                -fx-border-color: transparent;
                -fx-padding: 3 6 3 6;
            }
            .studio-root .combo-box .arrow-button .arrow,
            .studio-root .color-picker .arrow-button .arrow {
                -fx-background-color: #B8BFC9;
            }
            .combo-box-popup .list-view {
                -fx-background-color: #16181F;
                -fx-border-color: #3A3F4B;
                -fx-background-radius: 8;
                -fx-border-radius: 8;
            }
            .combo-box-popup .list-view .list-cell {
                -fx-background-color: #16181F;
                -fx-text-fill: #E5E7EB;
                -fx-padding: 6 10 6 10;
            }
            .combo-box-popup .list-view .list-cell:hover,
            .combo-box-popup .list-view .list-cell:selected {
                -fx-background-color: #282D38;
                -fx-text-fill: #FFFFFF;
            }
            .studio-root .tab-pane .tab-header-area .tab-header-background {
                -fx-background-color: #12141A;
            }
            .studio-root .tab-pane .tab {
                -fx-background-color: #181B22;
                -fx-background-radius: 8 8 0 0;
                -fx-padding: 4 10 4 10;
                -fx-cursor: hand;
            }
            .studio-root .tab-pane .tab:selected {
                -fx-background-color: #FFFFFF;
            }
            .studio-root .tab-pane .tab .tab-label {
                -fx-text-fill: #A0A7B4;
                -fx-font-size: 12px;
                -fx-font-weight: bold;
            }
            .studio-root .tab-pane .tab:selected .tab-label {
                -fx-text-fill: #0A0B0E;
            }
            .studio-root .split-pane {
                -fx-background-color: #0A0B0E;
                -fx-padding: 0;
            }
            .studio-root .split-pane > .split-pane-divider {
                -fx-background-color: #262B36;
                -fx-padding: 3;
            }
            .studio-root .split-pane > .split-pane-divider:hover {
                -fx-background-color: #8E95A2;
            }
            .studio-root .slider .track {
                -fx-background-color: #282D38;
                -fx-background-radius: 4;
                -fx-pref-height: 5;
            }
            .studio-root .slider .thumb {
                -fx-background-color: #FFFFFF;
                -fx-background-radius: 8;
                -fx-pref-width: 13;
                -fx-pref-height: 13;
                -fx-cursor: hand;
            }
            .studio-root .slider .thumb:hover {
                -fx-background-color: #D4D8E0;
            }
            .studio-root .progress-bar .track {
                -fx-background-color: #1D212A;
                -fx-background-radius: 6;
            }
            .studio-root .progress-bar .bar {
                -fx-background-color: #FFFFFF;
                -fx-background-radius: 6;
            }
            """;

    private static final String MONOCHROME_CSS_URI = "data:text/css;base64,"
            + Base64.getEncoder().encodeToString(MONOCHROME_CSS.getBytes(StandardCharsets.UTF_8));

    private static List<Image> cachedAppIcons;

    private WindowUtil() {
    }

    /**
     * Applies a root node to the primary stage and ensures the window opens
     * maximized (full visual screen bounds) by default across all screens.
     */
    public static void applyScene(Stage stage, Parent root, String title) {
        stage.setTitle(title);
        stage.setMinWidth(1000);
        stage.setMinHeight(650);

        applyAppIcon(stage);

        Scene existing = stage.getScene();
        if (existing == null) {
            Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
            Scene scene = new Scene(root, bounds.getWidth(), bounds.getHeight());
            scene.getStylesheets().add(MONOCHROME_CSS_URI);
            stage.setScene(scene);
            stage.setX(bounds.getMinX());
            stage.setY(bounds.getMinY());
            stage.setWidth(bounds.getWidth());
            stage.setHeight(bounds.getHeight());
            stage.setMaximized(true);
            stage.show();
        } else {
            if (!existing.getStylesheets().contains(MONOCHROME_CSS_URI)) {
                existing.getStylesheets().add(MONOCHROME_CSS_URI);
            }
            existing.setRoot(root);
            if (!stage.isShowing()) {
                stage.setMaximized(true);
                stage.show();
            }
        }
    }

    public static String getMonochromeCssUri() {
        return MONOCHROME_CSS_URI;
    }

    public static void applyAppIcon(Stage stage) {
        if (!stage.getIcons().isEmpty()) {
            return;
        }
        try {
            if (cachedAppIcons == null) {
                cachedAppIcons = new ArrayList<>();
                for (int size : new int[]{16, 32, 48, 64}) {
                    cachedAppIcons.add(renderAppIcon(size));
                }
            }
            stage.getIcons().addAll(cachedAppIcons);
        } catch (Exception ignored) {
        }
    }

    /**
     * Renders a crisp square monochrome ClipCraft logo icon at the exact pixel size
     * for the Windows title bar and taskbar without requiring a live Scene.
     */
    private static WritableImage renderAppIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        double s = size;

        // Rounded matte-black app tile with crisp silver border
        double pad = Math.max(1.0, s * 0.04);
        double arc = s * 0.24;
        g.setColor(new java.awt.Color(12, 14, 18));
        g.fill(new RoundRectangle2D.Double(pad, pad, s - 2 * pad, s - 2 * pad, arc, arc));
        g.setColor(new java.awt.Color(180, 188, 200));
        g.setStroke(new BasicStroke((float) Math.max(1.0, s * 0.055)));
        g.draw(new RoundRectangle2D.Double(pad, pad, s - 2 * pad, s - 2 * pad, arc, arc));

        // Camera body (white outline)
        double bx = s * 0.16;
        double by = s * 0.28;
        double bw = s * 0.48;
        double bh = s * 0.44;
        g.setColor(java.awt.Color.WHITE);
        g.setStroke(new BasicStroke((float) Math.max(1.2, s * 0.065), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Double(bx, by, bw, bh, s * 0.12, s * 0.12));

        // Camera lens trapezoid on right
        int[] lx = {
                (int) Math.round(s * 0.68),
                (int) Math.round(s * 0.85),
                (int) Math.round(s * 0.85),
                (int) Math.round(s * 0.68)
        };
        int[] ly = {
                (int) Math.round(s * 0.40),
                (int) Math.round(s * 0.30),
                (int) Math.round(s * 0.70),
                (int) Math.round(s * 0.60)
        };
        g.fillPolygon(lx, ly, 4);

        // Play triangle centered inside camera body
        int[] px = {
                (int) Math.round(s * 0.33),
                (int) Math.round(s * 0.33),
                (int) Math.round(s * 0.52)
        };
        int[] py = {
                (int) Math.round(s * 0.38),
                (int) Math.round(s * 0.62),
                (int) Math.round(s * 0.50)
        };
        g.fillPolygon(px, py, 3);

        g.dispose();

        int[] pixels = new int[size * size];
        img.getRGB(0, 0, size, size, pixels, 0, size);

        WritableImage fxImage = new WritableImage(size, size);
        fxImage.getPixelWriter().setPixels(0, 0, size, size, PixelFormat.getIntArgbInstance(), pixels, 0, size);
        return fxImage;
    }

    /**
     * Builds the Stealth Silver ClipCraft studio logo (stylized camera frame +
     * play triangle + film aperture + angled editing blade) matching Option 1.
     */
    public static Group createBrandLogo(double size, boolean withGlow) {
        Group g = new Group();

        LinearGradient silverGrad = new LinearGradient(
                0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.WHITE),
                new Stop(0.55, Color.web("#D1D5DB")),
                new Stop(1.0, Color.web("#8E95A2"))
        );

        // Camera body rounded rectangle
        Rectangle body = new Rectangle(8, 12, 52, 40);
        body.setArcWidth(12);
        body.setArcHeight(12);
        body.setFill(Color.web("#14161B"));
        body.setStroke(silverGrad);
        body.setStrokeWidth(3.2);

        // Camera lens trapezoid on right
        Polygon lens = new Polygon(
                62.0, 24.0,
                76.0, 16.0,
                76.0, 48.0,
                62.0, 40.0
        );
        lens.setFill(silverGrad);
        lens.setStroke(Color.WHITE);
        lens.setStrokeWidth(1.5);
        lens.setStrokeLineJoin(StrokeLineJoin.ROUND);

        // Play triangle inside body
        Polygon play = new Polygon(
                28.0, 22.0,
                28.0, 42.0,
                46.0, 32.0
        );
        play.setFill(Color.WHITE);

        // Film reel / aperture badge top-left
        Circle reelOuter = new Circle(15, 16, 11);
        reelOuter.setFill(Color.web("#0B0C0F"));
        reelOuter.setStroke(Color.WHITE);
        reelOuter.setStrokeWidth(2.4);

        Circle reelCenter = new Circle(15, 16, 3);
        reelCenter.setFill(Color.WHITE);

        Line spoke1 = new Line(15, 7, 15, 25);
        Line spoke2 = new Line(6, 16, 24, 16);
        for (Line s : new Line[]{spoke1, spoke2}) {
            s.setStroke(Color.web("#CBD5E0"));
            s.setStrokeWidth(1.5);
        }

        // Stylized editing blade / pen slash across bottom-right
        Polygon blade = new Polygon(
                56.0, 16.0,
                62.0, 21.0,
                34.0, 56.0,
                25.0, 60.0,
                29.0, 50.0
        );
        blade.setFill(silverGrad);
        blade.setStroke(Color.web("#0A0B0E"));
        blade.setStrokeWidth(2.0);
        blade.setStrokeLineJoin(StrokeLineJoin.ROUND);

        g.getChildren().addAll(body, lens, play, reelOuter, spoke1, spoke2, reelCenter, blade);

        double scale = size / 82.0;
        g.setScaleX(scale);
        g.setScaleY(scale);

        if (withGlow) {
            DropShadow glow = new DropShadow();
            glow.setColor(Color.rgb(255, 255, 255, 0.28));
            glow.setRadius(18);
            glow.setSpread(0.08);
            g.setEffect(glow);
        }

        // Wrap in a Group so layout bounds reflect scaled size cleanly
        return new Group(g);
    }

    public static Node createUserIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M12 12c2.7 0 4.8-2.1 4.8-4.8S14.7 2.4 12 2.4 7.2 4.5 7.2 7.2 9.3 12 12 12zm0 2.4c-3.2 0-9.6 1.6-9.6 4.8v1.6h19.2v-1.6c0-3.2-6.4-4.8-9.6-4.8z");
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createMailIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M3 6h18v12H3V6zm0 0l9 7 9-7");
        return styleStrokeIcon(path, color, 0.74);
    }

    public static Node createLockIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M6 10V7a6 6 0 1 1 12 0v3M5 10h14a1.5 1.5 0 0 1 1.5 1.5v8A1.5 1.5 0 0 1 19 21H5a1.5 1.5 0 0 1-1.5-1.5v-8A1.5 1.5 0 0 1 5 10z");
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createEyeIcon(boolean open, Color color) {
        SVGPath path = new SVGPath();
        if (open) {
            path.setContent("M1.5 12S5.5 5.5 12 5.5 22.5 12 22.5 12 18.5 18.5 12 18.5 1.5 12 1.5 12z M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z");
        } else {
            path.setContent("M2 2l20 20M9.9 5.2A10.7 10.7 0 0 1 12 5c6.5 0 10.5 7 10.5 7a19 19 0 0 1-4.1 4.8M6.6 6.6C3.6 8.5 1.5 12 1.5 12S5.5 18.5 12 18.5c1.6 0 3.1-.3 4.4-.9");
        }
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createUserPlusIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M15 19v-1.5a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4V19 M8.5 9.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z M19 8v6 M16 11h6");
        return styleStrokeIcon(path, color, 0.74);
    }

    public static Node createFolderIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z");
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createGuideIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z M9.5 9a2.5 2.5 0 0 1 5 .5c0 1.8-2.5 2.2-2.5 4 M12 17.5h.01");
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createSettingsIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z M19.4 15a1.6 1.6 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.6 1.6 0 0 0-1.8-.3 1.6 1.6 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.6 1.6 0 0 0-1-1.5 1.6 1.6 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.6 1.6 0 0 0 .3-1.8 1.6 1.6 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.6 1.6 0 0 0 1.5-1 1.6 1.6 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.6 1.6 0 0 0 1.8.3h.1a1.6 1.6 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.6 1.6 0 0 0 1 1.5 1.6 1.6 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.6 1.6 0 0 0-.3 1.8v.1a1.6 1.6 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.6 1.6 0 0 0-1.5 1z");
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createLogoutIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4 M16 17l5-5-5-5 M21 12H9");
        return styleStrokeIcon(path, color, 0.72);
    }

    public static Node createMediaIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M3 5h18a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 21 19H3a1.5 1.5 0 0 1-1.5-1.5v-11A1.5 1.5 0 0 1 3 5z M7 5v14 M17 5v14 M2 9.5h5 M2 14.5h5 M17 9.5h5 M17 14.5h5");
        return styleStrokeIcon(path, color, 0.78);
    }

    public static Node createTextIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M4 6V4h16v2 M12 4v16 M8.5 20h7");
        return styleStrokeIcon(path, color, 0.78);
    }

    public static Node createScissorsIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M6 6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z M6 13a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z M20 5L8.2 14.2 M8.2 9.8L20 19");
        return styleStrokeIcon(path, color, 0.78);
    }

    public static Node createExportIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M12 3v12 M7.5 7.5L12 3l4.5 4.5 M4 15v4a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-4");
        return styleStrokeIcon(path, color, 0.78);
    }

    public static Node createFiltersIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M4 6h16 M4 12h16 M4 18h16 M9 4v4 M15 10v4 M11 16v4");
        return styleStrokeIcon(path, color, 0.78);
    }

    public static Node createPlayIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M6 4l13 8-13 8V4z");
        path.setFill(color);
        path.setScaleX(0.62);
        path.setScaleY(0.62);
        return new Group(path);
    }

    public static Node createPauseIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M6 4h4v16H6z M14 4h4v16h-4z");
        path.setFill(color);
        path.setScaleX(0.62);
        path.setScaleY(0.62);
        return new Group(path);
    }

    public static Node createVolumeIcon(Color color) {
        SVGPath path = new SVGPath();
        path.setContent("M11 5L6 9H3v6h3l5 4V5z M15.5 8.5a5 5 0 0 1 0 7 M18.5 6a8.5 8.5 0 0 1 0 12");
        return styleStrokeIcon(path, color, 0.70);
    }

    private static Node styleStrokeIcon(SVGPath path, Color color, double scale) {
        path.setFill(Color.TRANSPARENT);
        path.setStroke(color);
        path.setStrokeWidth(1.9);
        path.setStrokeLineCap(StrokeLineCap.ROUND);
        path.setStrokeLineJoin(StrokeLineJoin.ROUND);
        path.setScaleX(scale);
        path.setScaleY(scale);
        return new Group(path);
    }
}
