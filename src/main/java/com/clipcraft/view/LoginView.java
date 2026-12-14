package com.clipcraft.view;

import com.clipcraft.controller.LoginController;
import com.clipcraft.util.WindowUtil;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

public class LoginView {

    private static final String INPUT_BOX_IDLE =
            "-fx-background-color: #16181E; -fx-border-color: #2D323D; " +
                    "-fx-border-width: 1.2; -fx-border-radius: 8; -fx-background-radius: 8; -fx-min-height: 44;";

    private static final String INPUT_BOX_FOCUSED =
            "-fx-background-color: #1A1D24; -fx-border-color: #8E95A2; " +
                    "-fx-border-width: 1.2; -fx-border-radius: 8; -fx-background-radius: 8; -fx-min-height: 44;";

    private static final String TEXT_INPUT_STYLE =
            "-fx-background-color: transparent; -fx-text-fill: #F3F4F6; " +
                    "-fx-font-size: 13.5px; -fx-border-color: transparent; -fx-padding: 4 0 4 0;";

    public void show(Stage stage, LoginController controller) {

        // 1. Brand Header (Vector Logo + Title + Subtitle)
        Node logo = WindowUtil.createBrandLogo(78, true);

        Label title = new Label("ClipCraft");
        title.setStyle(
                "-fx-font-size: 38px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;"
        );

        Label subtitle = new Label("A D V A N C E D   V I D E O   E D I T I N G   S T U D I O");
        subtitle.setStyle(
                "-fx-font-size: 10.5px; -fx-font-weight: bold; -fx-text-fill: #8E95A2;"
        );

        VBox brandHeader = new VBox(8, logo, title, subtitle);
        brandHeader.setAlignment(Pos.CENTER);

        // 2. Sign In Card
        Label cardTitle = new Label("Sign In");
        cardTitle.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label cardSubtitle = new Label("Welcome Back");
        cardSubtitle.setStyle("-fx-font-size: 13px; -fx-text-fill: #9AA0AA;");

        VBox cardHeader = new VBox(3, cardTitle, cardSubtitle);
        cardHeader.setAlignment(Pos.CENTER);
        VBox.setMargin(cardHeader, new Insets(0, 0, 8, 0));

        // Username or Email field with User icon
        TextField identifierField = new TextField();
        identifierField.setPromptText("Username or Email");
        identifierField.setStyle(TEXT_INPUT_STYLE);
        HBox.setHgrow(identifierField, Priority.ALWAYS);

        String remembered = controller.getRememberedLogin();
        boolean hasRemembered = remembered != null && !remembered.isBlank();
        if (hasRemembered) {
            identifierField.setText(remembered);
        }

        HBox identifierBox = createInputBox(
                WindowUtil.createUserIcon(Color.web("#8E95A2")),
                identifierField,
                null
        );
        bindFocusStyle(identifierBox, identifierField);

        // Password field with Lock icon + Eye toggle
        PasswordField passwordMasked = new PasswordField();
        passwordMasked.setPromptText("Password");
        passwordMasked.setStyle(TEXT_INPUT_STYLE);

        TextField passwordVisible = new TextField();
        passwordVisible.setPromptText("Password");
        passwordVisible.setStyle(TEXT_INPUT_STYLE);
        passwordVisible.setVisible(false);
        passwordVisible.setManaged(false);
        passwordMasked.textProperty().bindBidirectional(passwordVisible.textProperty());

        StackPane passwordStack = new StackPane(passwordMasked, passwordVisible);
        passwordStack.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(passwordStack, Priority.ALWAYS);

        Button eyeButton = new Button();
        eyeButton.setGraphic(WindowUtil.createEyeIcon(true, Color.web("#9AA0AA")));
        eyeButton.setStyle("-fx-background-color: transparent; -fx-cursor: hand; -fx-padding: 4;");
        eyeButton.setTooltip(new Tooltip("Show password"));
        final boolean[] isPasswordShown = {false};
        eyeButton.setOnAction(e -> {
            isPasswordShown[0] = !isPasswordShown[0];
            passwordVisible.setVisible(isPasswordShown[0]);
            passwordVisible.setManaged(isPasswordShown[0]);
            passwordMasked.setVisible(!isPasswordShown[0]);
            passwordMasked.setManaged(!isPasswordShown[0]);
            eyeButton.setGraphic(WindowUtil.createEyeIcon(
                    !isPasswordShown[0],
                    Color.web(isPasswordShown[0] ? "#FFFFFF" : "#9AA0AA")
            ));
            eyeButton.setTooltip(new Tooltip(isPasswordShown[0] ? "Hide password" : "Show password"));
            if (isPasswordShown[0]) {
                passwordVisible.requestFocus();
                passwordVisible.positionCaret(passwordVisible.getText().length());
            } else {
                passwordMasked.requestFocus();
                passwordMasked.positionCaret(passwordMasked.getText().length());
            }
        });

        HBox passwordBox = createInputBox(
                WindowUtil.createLockIcon(Color.web("#8E95A2")),
                passwordStack,
                eyeButton
        );
        bindFocusStyle(passwordBox, passwordMasked, passwordVisible);

        // Remember me + Forgot password? row
        CheckBox rememberCheck = new CheckBox("Remember me");
        rememberCheck.setSelected(hasRemembered);
        rememberCheck.setStyle("-fx-font-size: 12.5px;");

        Hyperlink forgotLink = new Hyperlink("Forgot password?");
        forgotLink.setStyle(
                "-fx-text-fill: #D4D8E0; -fx-font-size: 12.5px; -fx-underline: true; " +
                        "-fx-border-color: transparent; -fx-padding: 0;"
        );
        forgotLink.setOnMouseEntered(e -> forgotLink.setStyle(
                "-fx-text-fill: #FFFFFF; -fx-font-size: 12.5px; -fx-underline: true; " +
                        "-fx-border-color: transparent; -fx-padding: 0;"
        ));
        forgotLink.setOnMouseExited(e -> forgotLink.setStyle(
                "-fx-text-fill: #D4D8E0; -fx-font-size: 12.5px; -fx-underline: true; " +
                        "-fx-border-color: transparent; -fx-padding: 0;"
        ));
        forgotLink.setOnAction(e -> controller.openForgotPassword());

        Region optionsSpacer = new Region();
        HBox.setHgrow(optionsSpacer, Priority.ALWAYS);

        HBox optionsRow = new HBox(10, rememberCheck, optionsSpacer, forgotLink);
        optionsRow.setAlignment(Pos.CENTER_LEFT);
        VBox.setMargin(optionsRow, new Insets(2, 0, 6, 0));

        // Primary White Login Button
        Button loginButton = new Button("Login");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        String loginIdle =
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-size: 14.5px; -fx-font-weight: bold; -fx-padding: 11 16; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;";
        String loginHover =
                "-fx-background-color: #E5E7EB; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-size: 14.5px; -fx-font-weight: bold; -fx-padding: 11 16; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;";
        loginButton.setStyle(loginIdle);
        loginButton.setOnMouseEntered(e -> loginButton.setStyle(loginHover));
        loginButton.setOnMouseExited(e -> loginButton.setStyle(loginIdle));

        DropShadow btnGlow = new DropShadow();
        btnGlow.setColor(Color.rgb(255, 255, 255, 0.24));
        btnGlow.setRadius(14);
        loginButton.setEffect(btnGlow);

        // Secondary Outlined Create New Account Button
        Button registerButton = new Button("Create New Account");
        registerButton.setGraphic(WindowUtil.createUserPlusIcon(Color.web("#E5E7EB")));
        registerButton.setGraphicTextGap(10);
        registerButton.setMaxWidth(Double.MAX_VALUE);
        String regIdle =
                "-fx-background-color: #14161C; -fx-text-fill: #E5E7EB; " +
                        "-fx-font-size: 13.5px; -fx-font-weight: bold; -fx-padding: 10 16; " +
                        "-fx-border-color: #424856; -fx-border-width: 1.2; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8; -fx-cursor: hand;";
        String regHover =
                "-fx-background-color: #1D2029; -fx-text-fill: #FFFFFF; " +
                        "-fx-font-size: 13.5px; -fx-font-weight: bold; -fx-padding: 10 16; " +
                        "-fx-border-color: #7A8291; -fx-border-width: 1.2; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8; -fx-cursor: hand;";
        registerButton.setStyle(regIdle);
        registerButton.setOnMouseEntered(e -> registerButton.setStyle(regHover));
        registerButton.setOnMouseExited(e -> registerButton.setStyle(regIdle));

        // Footer inside card
        Label footer = new Label("Powered by JavaFX & SQLite • Version 2.0");
        footer.setStyle("-fx-font-size: 11px; -fx-text-fill: #6E7582;");
        VBox.setMargin(footer, new Insets(10, 0, 0, 0));

        Runnable submitAction = () -> {
            String identifier = identifierField.getText();
            char[] password = passwordMasked.getText().toCharArray();
            controller.login(identifier, password, rememberCheck.isSelected());
            passwordMasked.clear();
        };

        loginButton.setOnAction(e -> submitAction.run());
        identifierField.setOnAction(e -> passwordMasked.requestFocus());
        passwordMasked.setOnAction(e -> submitAction.run());
        passwordVisible.setOnAction(e -> submitAction.run());
        registerButton.setOnAction(e -> controller.openRegistration());

        VBox card = new VBox(
                13,
                cardHeader,
                identifierBox,
                passwordBox,
                optionsRow,
                loginButton,
                registerButton,
                footer
        );
        card.setAlignment(Pos.CENTER);
        card.setPrefWidth(430);
        card.setMaxWidth(430);
        card.setPadding(new Insets(30, 34, 24, 34));
        card.setStyle(
                "-fx-background-color: #111317; " +
                        "-fx-background-radius: 16; " +
                        "-fx-border-color: #3D4350; " +
                        "-fx-border-width: 1.3; " +
                        "-fx-border-radius: 16;"
        );

        DropShadow cardGlow = new DropShadow();
        cardGlow.setColor(Color.rgb(255, 255, 255, 0.16));
        cardGlow.setRadius(32);
        cardGlow.setSpread(0.04);
        card.setEffect(cardGlow);

        VBox centerColumn = new VBox(24, brandHeader, card);
        centerColumn.setAlignment(Pos.CENTER);
        centerColumn.setPadding(new Insets(36));

        StackPane root = new StackPane(centerColumn);
        root.setStyle(
                "-fx-background-color: radial-gradient(focus-angle 0deg, focus-distance 0%, " +
                        "center 50% 42%, radius 68%, #181B22 0%, #090A0D 100%);"
        );

        WindowUtil.applyScene(stage, root, "ClipCraft - Login");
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
