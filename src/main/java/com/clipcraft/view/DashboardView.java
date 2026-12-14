package com.clipcraft.view;

import com.clipcraft.controller.DashboardController;
import com.clipcraft.model.Project;
import com.clipcraft.model.User;
import com.clipcraft.util.WindowUtil;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

public class DashboardView {

    private final TableView<Project> projectTable = new TableView<>();
    private final ObservableList<Project> projects = FXCollections.observableArrayList();
    private final StackPane centerHost = new StackPane();

    public void show(
            Stage stage,
            User user,
            DashboardController controller) {

        // Top Bar (Monochrome Black & White Stealth Silver)
        Node brandLogo = WindowUtil.createBrandLogo(36, false);

        Label title = new Label("ClipCraft");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label subtitle = new Label("ADVANCED VIDEO EDITING STUDIO");
        subtitle.setStyle("-fx-font-size: 9.5px; -fx-font-weight: bold; -fx-text-fill: #8E95A2;");

        VBox brandingText = new VBox(1, title, subtitle);
        HBox branding = new HBox(12, brandLogo, brandingText);
        branding.setAlignment(Pos.CENTER_LEFT);

        HBox userBadge = new HBox(
                8,
                WindowUtil.createUserIcon(Color.web("#D4D8E0")),
                new Label(user.getUsername())
        );
        ((Label) userBadge.getChildren().get(1)).setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: #F3F4F6;");
        userBadge.setAlignment(Pos.CENTER_LEFT);
        userBadge.setPadding(new Insets(6, 14, 6, 12));
        userBadge.setStyle(
                "-fx-background-color: #16181E; -fx-border-color: #2E333E; " +
                        "-fx-border-radius: 20; -fx-background-radius: 20;"
        );

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox topBar = new HBox(15, branding, spacer, userBadge);
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setPadding(new Insets(14, 26, 14, 24));
        topBar.setStyle("-fx-background-color: #0D0F13; -fx-border-color: #232730; -fx-border-width: 0 0 1 0;");

        // Build center pages
        VBox projectsPage = buildProjectsPage(controller);
        VBox guidePage = buildQuickGuidePage();

        centerHost.getChildren().setAll(projectsPage);

        // Left Menu Bar Rail
        ToggleGroup navGroup = new ToggleGroup();
        ToggleButton projectsNavBtn = createNavButton("My Projects", navGroup, true);
        ToggleButton guideNavBtn = createNavButton("Quick Guide", navGroup, false);
        Button settingsNavBtn = createSidebarActionButton("App Settings", WindowUtil.createSettingsIcon(Color.web("#9AA0AA")));
        Button logoutNavBtn = createSidebarActionButton("Logout", WindowUtil.createLogoutIcon(Color.web("#9AA0AA")));

        navGroup.selectedToggleProperty().addListener((obs, o, n) -> updateNavStyles(projectsNavBtn, guideNavBtn));
        updateNavStyles(projectsNavBtn, guideNavBtn);

        projectsNavBtn.setOnAction(e -> {
            projectsNavBtn.setSelected(true);
            centerHost.getChildren().setAll(projectsPage);
        });
        guideNavBtn.setOnAction(e -> {
            guideNavBtn.setSelected(true);
            centerHost.getChildren().setAll(guidePage);
        });
        settingsNavBtn.setOnAction(e -> controller.openSettings());
        logoutNavBtn.setOnAction(e -> controller.logout());

        Region navSpacer = new Region();
        VBox.setVgrow(navSpacer, Priority.ALWAYS);

        Label versionBadge = new Label("ClipCraft Studio • v2.0");
        versionBadge.setStyle("-fx-text-fill: #5C6370; -fx-font-size: 11px;");
        versionBadge.setPadding(new Insets(6, 0, 0, 8));

        VBox leftMenu = new VBox(
                8,
                projectsNavBtn,
                guideNavBtn,
                settingsNavBtn,
                navSpacer,
                logoutNavBtn,
                versionBadge
        );
        leftMenu.setPrefWidth(220);
        leftMenu.setMinWidth(220);
        leftMenu.setPadding(new Insets(20, 14, 18, 14));
        leftMenu.setStyle("-fx-background-color: #101216; -fx-border-color: #232730; -fx-border-width: 0 1 0 0;");

        BorderPane root = new BorderPane();
        root.setTop(topBar);
        root.setLeft(leftMenu);
        root.setCenter(centerHost);
        root.setStyle("-fx-background-color: #0A0B0E;");

        WindowUtil.applyScene(stage, root, "ClipCraft - Home");

        controller.loadProjects();
    }

    private VBox buildProjectsPage(DashboardController controller) {
        Label heading = new Label("My Projects");
        heading.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label description = new Label("Double-click any project to open ClipCraft Studio, or create a new one.");
        description.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 13px;");

        TextField searchField = new TextField();
        searchField.setPromptText("Search projects by name...");
        searchField.setPrefWidth(280);
        searchField.setStyle(
                "-fx-background-color: #15181F; -fx-text-fill: #F3F4F6; " +
                        "-fx-border-color: #2F3542; -fx-border-radius: 8; -fx-background-radius: 8; " +
                        "-fx-padding: 8 12; -fx-font-size: 13px;"
        );

        Button newProjectButton = new Button("+ New Project");
        String primaryIdle =
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-font-size: 13px; -fx-padding: 9 18; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;";
        String primaryHover =
                "-fx-background-color: #E5E7EB; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-font-size: 13px; -fx-padding: 9 18; " +
                        "-fx-background-radius: 8; -fx-cursor: hand;";
        newProjectButton.setStyle(primaryIdle);
        newProjectButton.setOnMouseEntered(e -> newProjectButton.setStyle(primaryHover));
        newProjectButton.setOnMouseExited(e -> newProjectButton.setStyle(primaryIdle));
        DropShadow btnGlow = new DropShadow();
        btnGlow.setColor(Color.rgb(255, 255, 255, 0.2));
        btnGlow.setRadius(12);
        newProjectButton.setEffect(btnGlow);
        newProjectButton.setOnAction(event -> controller.createProject());

        Region topRowSpacer = new Region();
        HBox.setHgrow(topRowSpacer, Priority.ALWAYS);

        HBox headerRow = new HBox(12, new VBox(4, heading, description), topRowSpacer, searchField, newProjectButton);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        TableColumn<Project, String> nameColumn = new TableColumn<>("Project Name");
        nameColumn.setCellValueFactory(new PropertyValueFactory<>("projectName"));
        nameColumn.setPrefWidth(320);

        TableColumn<Project, String> createdColumn = new TableColumn<>("Created At");
        createdColumn.setCellValueFactory(new PropertyValueFactory<>("formattedCreatedAt"));
        createdColumn.setPrefWidth(220);

        TableColumn<Project, String> updatedColumn = new TableColumn<>("Last Updated");
        updatedColumn.setCellValueFactory(new PropertyValueFactory<>("formattedUpdatedAt"));
        updatedColumn.setPrefWidth(220);

        projectTable.getColumns().setAll(nameColumn, createdColumn, updatedColumn);
        if (!projectTable.getStyleClass().contains("stealth-table")) {
            projectTable.getStyleClass().add("stealth-table");
        }

        FilteredList<Project> filteredProjects = new FilteredList<>(projects, p -> true);
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            String q = newVal == null ? "" : newVal.trim().toLowerCase();
            filteredProjects.setPredicate(p -> q.isEmpty() || p.getProjectName().toLowerCase().contains(q));
        });
        projectTable.setItems(filteredProjects);
        projectTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        projectTable.setPlaceholder(new Label("No projects yet. Click '+ New Project' to begin!"));

        // Double-click row to open Studio directly
        projectTable.setRowFactory(tv -> {
            TableRow<Project> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    controller.openProject(row.getItem());
                }
            });
            return row;
        });

        Button openButton = new Button("Open Studio");
        openButton.setStyle(
                "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                        "-fx-font-weight: bold; -fx-padding: 8 18; -fx-background-radius: 7; -fx-cursor: hand;"
        );

        Button renameButton = createSecondaryButton("Rename");
        Button refreshButton = createSecondaryButton("Refresh");

        Button deleteButton = new Button("Delete");
        deleteButton.setStyle(
                "-fx-background-color: #1F1215; -fx-text-fill: #FCA5A5; " +
                        "-fx-border-color: #5C262E; -fx-border-radius: 7; -fx-background-radius: 7; " +
                        "-fx-padding: 8 16; -fx-cursor: hand;"
        );

        openButton.setOnAction(e -> controller.openProject(projectTable.getSelectionModel().getSelectedItem()));
        renameButton.setOnAction(e -> controller.renameProject(projectTable.getSelectionModel().getSelectedItem()));
        deleteButton.setOnAction(e -> controller.deleteProject(projectTable.getSelectionModel().getSelectedItem()));
        refreshButton.setOnAction(e -> controller.loadProjects());

        HBox actions = new HBox(10, openButton, renameButton, refreshButton, deleteButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(18, headerRow, projectTable, actions);
        VBox.setVgrow(projectTable, Priority.ALWAYS);
        content.setPadding(new Insets(28, 32, 26, 32));
        content.setStyle("-fx-background-color: #0A0B0E;");
        return content;
    }

    private Button createSecondaryButton(String text) {
        Button btn = new Button(text);
        String idle =
                "-fx-background-color: #16181E; -fx-text-fill: #E5E7EB; " +
                        "-fx-border-color: #343A46; -fx-border-radius: 7; -fx-background-radius: 7; " +
                        "-fx-padding: 8 16; -fx-cursor: hand;";
        String hover =
                "-fx-background-color: #20242D; -fx-text-fill: #FFFFFF; " +
                        "-fx-border-color: #5D6575; -fx-border-radius: 7; -fx-background-radius: 7; " +
                        "-fx-padding: 8 16; -fx-cursor: hand;";
        btn.setStyle(idle);
        btn.setOnMouseEntered(e -> btn.setStyle(hover));
        btn.setOnMouseExited(e -> btn.setStyle(idle));
        return btn;
    }

    private VBox buildQuickGuidePage() {
        Label heading = new Label("How to Edit a Video in ClipCraft");
        heading.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");

        Label intro = new Label("Follow these 5 simple steps inside ClipCraft Studio:");
        intro.setStyle("-fx-text-fill: #9AA0AA; -fx-font-size: 13px;");

        VBox steps = new VBox(
                12,
                createGuideCard("1. Import Media",
                        "Click '+ Import Media' to add videos, photos, and music. Click any card to preview it in the center player."),
                createGuideCard("2. Build Your Multi-Track Timeline",
                        "Click '+ Timeline' on your media cards. Add extra Video or Audio tracks with '+ Video' / '+ Audio', and use the Eye (👁) or Mute (🔊) toggles on track headers."),
                createGuideCard("3. Edit Videos & Add Styled Captions",
                        "Use the Edit drawer to Trim, Crop (1:1 / 16:9 / 9:16), Rotate, Change Speed, or Merge clips. Use the Text drawer to style captions and attach them to specific video tracks."),
                createGuideCard("4. Scrub, Split, Audio Fade & Undo/Redo",
                        "Drag along the time ruler to scrub the playhead, adjust clip volume and fade-in/out, drag clips to move, and press Ctrl+Z / Ctrl+Y anytime to undo or redo."),
                createGuideCard("5. Preview & Export",
                        "Click '▶ Preview Timeline' below the player to watch everything combined, then click 'Export' to render your final MP4/MOV/MKV.")
        );

        ScrollPane scroll = new ScrollPane(steps);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: #0A0B0E; -fx-background-color: #0A0B0E; -fx-border-color: transparent;");

        VBox page = new VBox(16, heading, intro, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        page.setPadding(new Insets(28, 32, 26, 32));
        page.setStyle("-fx-background-color: #0A0B0E;");
        return page;
    }

    private VBox createGuideCard(String titleText, String bodyText) {
        Label title = new Label(titleText);
        title.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");
        Label body = new Label(bodyText);
        body.setStyle("-fx-text-fill: #B8BFC9; -fx-font-size: 13px;");
        body.setWrapText(true);

        VBox card = new VBox(6, title, body);
        card.setPadding(new Insets(16));
        card.setStyle(
                "-fx-background-color: #121419; -fx-background-radius: 10; " +
                        "-fx-border-color: #2A2F3A; -fx-border-radius: 10;"
        );
        return card;
    }

    private ToggleButton createNavButton(String text, ToggleGroup group, boolean selected) {
        ToggleButton btn = new ToggleButton(text);
        btn.setToggleGroup(group);
        btn.setSelected(selected);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setAlignment(Pos.CENTER_LEFT);
        btn.setGraphicTextGap(12);
        btn.setPadding(new Insets(11, 14, 11, 14));
        return btn;
    }

    private Button createSidebarActionButton(String text, Node icon) {
        Button btn = new Button(text, icon);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setAlignment(Pos.CENTER_LEFT);
        btn.setGraphicTextGap(12);
        btn.setPadding(new Insets(11, 14, 11, 14));
        String idle = "-fx-background-color: transparent; -fx-text-fill: #B8BFC9; -fx-font-size: 13px; -fx-background-radius: 8; -fx-cursor: hand;";
        String hover = "-fx-background-color: #1A1D24; -fx-text-fill: #FFFFFF; -fx-font-size: 13px; -fx-background-radius: 8; -fx-cursor: hand;";
        btn.setStyle(idle);
        btn.setOnMouseEntered(e -> btn.setStyle(hover));
        btn.setOnMouseExited(e -> btn.setStyle(idle));
        return btn;
    }

    private void updateNavStyles(ToggleButton projectsBtn, ToggleButton guideBtn) {
        if (projectsBtn.isSelected()) {
            projectsBtn.setGraphic(WindowUtil.createFolderIcon(Color.web("#0A0B0E")));
            projectsBtn.setStyle(
                    "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                            "-fx-font-weight: bold; -fx-font-size: 13px; -fx-background-radius: 8; -fx-cursor: hand;"
            );
        } else {
            projectsBtn.setGraphic(WindowUtil.createFolderIcon(Color.web("#9AA0AA")));
            projectsBtn.setStyle(
                    "-fx-background-color: transparent; -fx-text-fill: #B8BFC9; " +
                            "-fx-font-size: 13px; -fx-background-radius: 8; -fx-cursor: hand;"
            );
        }

        if (guideBtn.isSelected()) {
            guideBtn.setGraphic(WindowUtil.createGuideIcon(Color.web("#0A0B0E")));
            guideBtn.setStyle(
                    "-fx-background-color: #FFFFFF; -fx-text-fill: #0A0B0E; " +
                            "-fx-font-weight: bold; -fx-font-size: 13px; -fx-background-radius: 8; -fx-cursor: hand;"
            );
        } else {
            guideBtn.setGraphic(WindowUtil.createGuideIcon(Color.web("#9AA0AA")));
            guideBtn.setStyle(
                    "-fx-background-color: transparent; -fx-text-fill: #B8BFC9; " +
                            "-fx-font-size: 13px; -fx-background-radius: 8; -fx-cursor: hand;"
            );
        }
    }

    public void setProjects(java.util.List<Project> projectList) {
        projects.setAll(projectList);
    }
}
