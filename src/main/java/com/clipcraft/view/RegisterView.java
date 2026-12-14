package com.clipcraft.view;

import com.clipcraft.controller.RegisterController;
import com.clipcraft.util.WindowUtil;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

public class RegisterView {

    private static final String INPUT_BOX_IDLE =
            "-fx-background-color: #16181E; -fx-border-color: #2D323D; " +
                    "-fx-border-width: 1.2; -fx-border-radius: 8; -fx-background-radius: 8; -fx-min-height: 44;";

    private static final String INPUT_BOX_FOCUSED =
            "-fx-background-color: #1A1D24; -fx-border-color: #8E95A2; " +
                    "-fx-border-width: 1.2; -fx-border-radius: 8; -fx-background-radius: 8; -fx-min-height: 44;";

    private static final String TEXT_INPUT_STYLE =
            "-fx-background-color: transparent; -fx-text-fill: #F3F4F6; " +
                    "-fx-font-size: 13.5px; -fx-border-color: transparent; -fx-padding: 4 0 4 0;";

    public void show(Stage stage, RegisterController controller) {

        Node logo = WindowUtil.createBrandLogo(68, true);

        Label title = new Label("ClipCraft");
        title.setStyle("-fx-font-size: 34px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label subtitle = new Label("A D V A N C E D   V I D E O   E D I T I N G   S T U D I O");
        subtitle.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #8E95A2;");

        VBox brandHeader = new VBox(6, logo, title, subtitle);
        brandHeader.setAlignment(Pos.CENTER);

        Label cardTitle = new Label("Create Account");
        cardTitle.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label cardSubtitle = new Label("Join ClipCraft and start editing");
        cardSubtitle.setStyle("-fx-font-size: 13px; -fx-text-fill: #9AA0AA;");

        VBox cardHeader = new VBox(3, cardTitle, cardSubtitle);
        cardHeader.setAlignment(Pos.CENTER);
        VBox.setMargin(cardHeader, new Insets(0, 0, 6, 0));

        TextField usernameField = new TextField();
        usernameField.setPromptText("Username (min 3 characters)");
        usernameField.setStyle(TEXT_INPUT_STYLE);
        HBox.setHgrow(usernameField, Priority.ALWAYS);
        HBox userBox = createInputBox(WindowUtil.createUserIcon(Color.web("#8E95A2")), usernameField, null);
        bindFocusStyle(userBox, usernameField);

        TextField emailField = new TextField();
        emailField.setPromptText("Email address");
        emailField.setStyle(TEXT_INPUT_STYLE);
        HBox.setHgrow(emailField, Priority.ALWAYS);
        HBox emailBox = createInputBox(WindowUtil.createMailIcon(Color.web("#8E95A2")), emailField, null);
        bindFocusStyle(emailBox, emailField);

        Label emailStatusLabel = new Label();
        emailStatusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #8E95A2;");
        emailStatusLabel.setVisible(false);
        emailStatusLabel.setManaged(false);
        emailStatusLabel.setMaxWidth(Double.MAX_VALUE);
        emailField.textProperty().addListener((obs, o, n) -> {
            String status = controller.checkEmailStatusOffline(n);
            if (status == null || status.isEmpty()) {
                emailStatusLabel.setVisible(false);
                emailStatusLabel.setManaged(false);
            } else if (status.startsWith("OK:")) {
                emailStatusLabel.setText("✓ " + status.substring(3));
                emailStatusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #68D391;");
                emailStatusLabel.setVisible(true);
                emailStatusLabel.setManaged(true);
            } else if (status.startsWith("TAKEN:")) {
                emailStatusLabel.setText("✕ " + status.substring(6));
                emailStatusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #F6AD55;");
                emailStatusLabel.setVisible(true);
                emailStatusLabel.setManaged(true);
            } else {
                String msg = status.startsWith("INVALID:") ? status.substring(8) : status;
                emailStatusLabel.setText("✕ " + msg);
                emailStatusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #FC8181;");
                emailStatusLabel.setVisible(true);
                emailStatusLabel.setManaged(true);
            }
        });

        PasswordField passwordMasked = new PasswordField();
        passwordMasked.setPromptText("Password (minimum 8 characters)");
        passwordMasked.setStyle(TEXT_INPUT_STYLE);
        TextField passwordVisible = new TextField();
        passwordVisible.setPromptText("Password (minimum 8 characters)");
        passwordVisible.setStyle(TEXT_INPUT_STYLE);
        passwordVisible.setVisible(false);
        passwordVisible.setManaged(false);
        passwordMasked.textProperty().bindBidirectional(passwordVisible.textProperty());
        HBox passwordBox = createPasswordRow(passwordMasked, passwordVisible);

        PasswordField confirmMasked = new PasswordField();
        confirmMasked.setPromptText("Confirm password");
        confirmMasked.setStyle(TEXT_INPUT_STYLE);
        TextField confirmVisible = new TextField();
        confirmVisible.setPromptText("Confirm password");
        confirmVisible.setStyle(TEXT_INPUT_STYLE);
        confirmVisible.setVisible(false);
        confirmVisible.setManaged(false);
        confirmMasked.textProperty().bindBidirectional(confirmVisible.textProperty());
        HBox confirmBox = createPasswordRow(confirmMasked, confirmVisible);

        Button registerButton = new Button("Create Account");
        registerButton.setMaxWidth(Double.MAX_VALUE);
        String primaryIdle =
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-size: 14px; -fx-font-weight: bold; -fx-padding: 11 16; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;";
        String primaryHover =
                "-fx-background-color: #E5E7EB; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-size: 14px; -fx-font-weight: bold; -fx-padding: 11 16; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;";
        registerButton.setStyle(primaryIdle);
        registerButton.setOnMouseEntered(e -> registerButton.setStyle(primaryHover));
        registerButton.setOnMouseExited(e -> registerButton.setStyle(primaryIdle));

        DropShadow btnGlow = new DropShadow();
        btnGlow.setColor(Color.rgb(255, 255, 255, 0.22));
        btnGlow.setRadius(14);
        registerButton.setEffect(btnGlow);

        Button backButton = new Button("Back to Sign In");
        backButton.setMaxWidth(Double.MAX_VALUE);
        String secIdle =
                "-fx-background-color: #14161C; -fx-text-fill: #E5E7EB; " +
                        "-fx-font-size: 13.5px; -fx-font-weight: bold; -fx-padding: 10 16; " +
                        "-fx-border-color: #424856; -fx-border-width: 1.2; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8; -fx-cursor: hand;";
        String secHover =
                "-fx-background-color: #1D2029; -fx-text-fill: #FFFFFF; " +
                        "-fx-font-size: 13.5px; -fx-font-weight: bold; -fx-padding: 10 16; " +
                        "-fx-border-color: #7A8291; -fx-border-width: 1.2; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8; -fx-cursor: hand;";
        backButton.setStyle(secIdle);
        backButton.setOnMouseEntered(e -> backButton.setStyle(secHover));
        backButton.setOnMouseExited(e -> backButton.setStyle(secIdle));

        Runnable submitAction = () -> {
            String username = usernameField.getText();
            String email = emailField.getText();
            char[] password = passwordMasked.getText().toCharArray();
            char[] confirm = confirmMasked.getText().toCharArray();

            if (!java.util.Arrays.equals(password, confirm)) {
                Alert alert = new Alert(Alert.AlertType.ERROR, "Passwords do not match!");
                alert.setTitle("ClipCraft");
                alert.setHeaderText(null);
                alert.showAndWait();
                java.util.Arrays.fill(password, '\0');
                java.util.Arrays.fill(confirm, '\0');
                return;
            }

            controller.register(username, email, password);

            java.util.Arrays.fill(password, '\0');
            java.util.Arrays.fill(confirm, '\0');
            passwordMasked.clear();
            confirmMasked.clear();
        };

        registerButton.setOnAction(e -> submitAction.run());
        confirmMasked.setOnAction(e -> submitAction.run());
        confirmVisible.setOnAction(e -> submitAction.run());
        backButton.setOnAction(e -> controller.openLogin());

        Label footer = new Label("Powered by JavaFX & SQLite • Version 2.0");
        footer.setStyle("-fx-font-size: 11px; -fx-text-fill: #6E7582;");
        VBox.setMargin(footer, new Insets(8, 0, 0, 0));

        VBox card = new VBox(
                12,
                cardHeader,
                userBox,
                emailBox,
                emailStatusLabel,
                passwordBox,
                confirmBox,
                registerButton,
                backButton,
                footer
        );
        card.setAlignment(Pos.CENTER);
        card.setPrefWidth(430);
        card.setMaxWidth(430);
        card.setPadding(new Insets(28, 34, 24, 34));
        card.setStyle(
                "-fx-background-color: #111317; -fx-background-radius: 16; " +
                        "-fx-border-color: #3D4350; -fx-border-width: 1.3; -fx-border-radius: 16;"
        );

        DropShadow cardGlow = new DropShadow();
        cardGlow.setColor(Color.rgb(255, 255, 255, 0.16));
        cardGlow.setRadius(32);
        cardGlow.setSpread(0.04);
        card.setEffect(cardGlow);

        VBox centerColumn = new VBox(20, brandHeader, card);
        centerColumn.setAlignment(Pos.CENTER);
        centerColumn.setPadding(new Insets(32));

        StackPane root = new StackPane(centerColumn);
        root.setStyle(
                "-fx-background-color: radial-gradient(focus-angle 0deg, focus-distance 0%, " +
                        "center 50% 42%, radius 68%, #181B22 0%, #090A0D 100%);"
        );

        WindowUtil.applyScene(stage, root, "ClipCraft - Registration");
    }

    private HBox createPasswordRow(PasswordField masked, TextField visible) {
        StackPane stack = new StackPane(masked, visible);
        stack.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(stack, Priority.ALWAYS);

        Button eyeBtn = new Button();
        eyeBtn.setGraphic(WindowUtil.createEyeIcon(true, Color.web("#9AA0AA")));
        eyeBtn.setStyle("-fx-background-color: transparent; -fx-cursor: hand; -fx-padding: 4;");
        final boolean[] shown = {false};
        eyeBtn.setOnAction(e -> {
            shown[0] = !shown[0];
            visible.setVisible(shown[0]);
            visible.setManaged(shown[0]);
            masked.setVisible(!shown[0]);
            masked.setManaged(!shown[0]);
            eyeBtn.setGraphic(WindowUtil.createEyeIcon(!shown[0], Color.web(shown[0] ? "#FFFFFF" : "#9AA0AA")));
        });

        HBox box = createInputBox(WindowUtil.createLockIcon(Color.web("#8E95A2")), stack, eyeBtn);
        bindFocusStyle(box, masked, visible);
        return box;
    }

    private HBox createInputBox(Node leftIcon, Node inputNode, Node rightNode) {
        HBox box = new HBox(10);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(4, 12, 4, 14));
        box.setStyle(INPUT_BOX_IDLE);
        box.getChildren().addAll(leftIcon, inputNode);
        if (rightNode != null) {
            box.getChildren().add(rightNode);
        }
        return box;
    }

    private void bindFocusStyle(HBox box, Control... controls) {
        Runnable refresh = () -> {
            boolean focused = false;
            for (Control c : controls) {
                if (c.isFocused()) {
                    focused = true;
                    break;
                }
            }
            box.setStyle(focused ? INPUT_BOX_FOCUSED : INPUT_BOX_IDLE);
        };
        for (Control c : controls) {
            c.focusedProperty().addListener((obs, o, n) -> refresh.run());
        }
    }
}
