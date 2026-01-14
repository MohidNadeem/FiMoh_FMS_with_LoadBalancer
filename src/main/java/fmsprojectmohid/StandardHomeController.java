package fmsprojectmohid;

import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.geometry.Pos;
import javafx.scene.layout.Region;
import org.kordamp.ikonli.javafx.FontIcon;



import java.io.IOException;

public class StandardHomeController {

    @FXML private Label welcomeLabel;

    @FXML private TableView<FileRecord> filesTable;
    @FXML private TableColumn<FileRecord, String> fileNameCol, modifiedByCol, modifiedOnCol;
    @FXML private TableColumn<FileRecord, Void> actionCol;

    @FXML private TableView<SharedFileRecord> sharedTable;
    @FXML private TableColumn<SharedFileRecord, String> sharedFileNameCol, sharedOwnerCol, sharedPermCol, sharedUpdatedCol;
    @FXML private TableColumn<SharedFileRecord, Void> sharedActionCol;

    private final AppService app = AppService.getInstance();

    private String currentUser;

    public void setCurrentUser(String username) {
        this.currentUser = username;

        if (welcomeLabel != null) {
            welcomeLabel.setText("Welcome, @" + username + "!");
        }

        loadFiles();
        loadSharedFiles();
    }

    @FXML
    public void initialize() {
        // owned files table
        fileNameCol.setCellValueFactory(f -> f.getValue().fileNameProperty());
        modifiedByCol.setCellValueFactory(f -> f.getValue().modifiedByProperty());
        modifiedOnCol.setCellValueFactory(f -> f.getValue().modifiedOnProperty());
        addActionButtons();

        // shared files table
        sharedFileNameCol.setCellValueFactory(f -> f.getValue().fileNameProperty());
        sharedOwnerCol.setCellValueFactory(f -> f.getValue().ownerProperty());
        sharedPermCol.setCellValueFactory(f -> f.getValue().permissionProperty());
        sharedUpdatedCol.setCellValueFactory(f -> f.getValue().updatedAtProperty());
        addSharedActionButtons();

        if (currentUser != null) {
            refresh();
         }

    }
    
    public void refresh() {
        loadFiles();
        loadSharedFiles();
    }


    /* ============================ LOADERS ============================ */

    private void loadFiles() {
        try {
            ObservableList<FileRecord> files = app.getFiles(currentUser);
            filesTable.setItems(files);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadSharedFiles() {
        try {
            ObservableList<SharedFileRecord> shared = app.getSharedFiles(currentUser);
            sharedTable.setItems(shared);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /* ============================ ACTION COLUMN (OWNED) ============================ */

    private void styleIconBtn(Button btn, String bgRgba, String tooltipText) {
        btn.setStyle(
            "-fx-background-color: " + bgRgba + ";" +
            "-fx-text-fill: white;" +
            "-fx-font-size: 14;" +
            "-fx-background-radius: 10;" +
            "-fx-padding: 4 9 4 9;" +
            "-fx-font-weight: bold;" +
            "-fx-cursor: hand;"
        );
        btn.setMinWidth(45);
        btn.setPrefWidth(45);
        btn.setMaxWidth(45);

        btn.setTooltip(new Tooltip(tooltipText));
    }

    private void addActionButtons() {
        actionCol.setCellFactory(col -> new TableCell<>() {

            private final Button openBtn   = new Button();
            private final Button shareBtn  = new Button();
            private final Button manageBtn = new Button();
            private final Button deleteBtn = new Button();

            {
                openBtn.setGraphic(new FontIcon("fas-folder-open"));
                shareBtn.setGraphic(new FontIcon("fas-share-alt"));
                manageBtn.setGraphic(new FontIcon("fas-users"));
                deleteBtn.setGraphic(new FontIcon("fas-trash"));
            }

            private final HBox box = new HBox(8, openBtn, shareBtn, manageBtn, deleteBtn);

            {
                box.setAlignment(Pos.CENTER);
                box.setMaxWidth(Region.USE_PREF_SIZE);

                // Styles (inline only)
                styleIconBtn(openBtn,   "rgba(120, 200, 160, 0.85)", "Open file");
                styleIconBtn(shareBtn,  "rgba(120, 200, 160, 0.85)", "Share file");
                styleIconBtn(manageBtn, "rgba(120, 200, 160, 0.85)", "Manage shares");
                styleIconBtn(deleteBtn, "rgba(235, 120, 120, 0.88)", "Delete file");

                // Actions
                openBtn.setOnAction(e -> openFile(getTableView().getItems().get(getIndex())));
                shareBtn.setOnAction(e -> shareFile(getTableView().getItems().get(getIndex())));
                manageBtn.setOnAction(e -> manageShares(getTableView().getItems().get(getIndex())));
                deleteBtn.setOnAction(e -> deleteFile(getTableView().getItems().get(getIndex())));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                setGraphic(empty ? null : box);
                setAlignment(Pos.CENTER);
            }

            private void manageShares(FileRecord file) {
                try {
                    FXMLLoader loader = new FXMLLoader(getClass().getResource("manageShares.fxml"));
                    Scene scene = new Scene(loader.load());
                    ManageSharesController controller = loader.getController();
                    controller.init(currentUser, file);

                    Stage stage = (Stage) welcomeLabel.getScene().getWindow();
                    stage.setScene(scene);
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        });
    }


    private void openFile(FileRecord file) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("fileEditor.fxml"));
            Scene scene = new Scene(loader.load());

            FileEditorController controller = loader.getController();
            controller.loadFile(file, currentUser);

            Stage stage = (Stage) welcomeLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void deleteFile(FileRecord file) {
        try {
            app.deleteFile(file.getId(), currentUser, file.getRemoteId());
            loadFiles();
            showInfo("File Deleted", "Deleted: " + file.getFileName());
        } catch (Exception e) {
            e.printStackTrace();
            showError("Delete Failed", "Could not delete file: " + file.getFileName());
        }
    }


    /* ============================ CREATE / ACCOUNT NAV ============================ */

    @FXML
    public void goToCreateFile() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("createFile.fxml"));
            Scene scene = new Scene(loader.load());

            CreateFileController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) welcomeLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    public void goToUpdatePass() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("updatePass.fxml"));
            Scene scene = new Scene(loader.load());

            UpdatePassController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) welcomeLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    public void goToDeleteUser() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("deleteUser.fxml"));
            Scene scene = new Scene(loader.load());

            DeleteUserController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) welcomeLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    public void handleLogout() {
        try {
            // ✅ Option B: sync+log on logout
            if (currentUser != null) app.logout(currentUser);

            FXMLLoader loader = new FXMLLoader(getClass().getResource("login.fxml"));
            Scene scene = new Scene(loader.load());

            Stage stage = (Stage) welcomeLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /* ============================ SHARED FILES TABLE ============================ */

    private void addSharedActionButtons() {
        sharedActionCol.setCellFactory(col -> new TableCell<>() {

            private final Button openBtn = new Button();
            
            {
                openBtn.setGraphic(new FontIcon("fas-eye"));
            }

            {
                styleIconBtn(openBtn, "rgba(120, 200, 160, 0.85)", "Open shared file");
                openBtn.setOnAction(e -> openSharedFile(getTableView().getItems().get(getIndex())));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                setGraphic(empty ? null : openBtn);
                setAlignment(Pos.CENTER);
            }
        });
    }


    private void openSharedFile(SharedFileRecord s) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("fileEditor.fxml"));
            Scene scene = new Scene(loader.load());
            FileEditorController controller = loader.getController();

            controller.loadSharedFile(s, currentUser);

            Stage stage = (Stage) welcomeLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /* ============================ SHARE FLOW ============================ */

    private void shareFile(FileRecord file) {
        TextInputDialog userDialog = new TextInputDialog();
        userDialog.setTitle("Share File");
        userDialog.setHeaderText("Share \"" + file.getFileName() + "\"");
        userDialog.setContentText("Enter target username:");

        var userOpt = userDialog.showAndWait();
        if (userOpt.isEmpty()) return;

        String target = userOpt.get().trim();
        if (target.isEmpty()) return;

        ChoiceDialog<String> permDialog = new ChoiceDialog<>("READ", "READ", "WRITE");
        permDialog.setTitle("Permission");
        permDialog.setHeaderText("Choose permission for @" + target);
        permDialog.setContentText("Permission:");

        var permOpt = permDialog.showAndWait();
        if (permOpt.isEmpty()) return;

        String perm = permOpt.get();

        try {
            app.shareFile(currentUser, file, target, perm);
            showInfo("File Shared", "Shared \"" + file.getFileName() + "\" with @" + target + " (" + perm + ").");
        } catch (Exception e) {
            e.printStackTrace();
            showError("Share Failed", "Could not share file. Please try again.");
        }


    }
    
    private void showInfo(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }

    private void showError(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }

}
