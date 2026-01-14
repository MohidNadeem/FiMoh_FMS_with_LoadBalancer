package fmsprojectmohid;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.stage.Stage;
import javafx.scene.Node;

import java.io.IOException;
import javafx.scene.control.Alert;

public class FileEditorController {

    @FXML private Label fileNameLabel;
    @FXML private Label metaLabel;
    @FXML private TextArea contentArea;

    @FXML private Button saveButton;

    private FileRecord currentFile;
    private String currentUser;

    // shared-file mode
    private boolean isShared = false;
    private String sharedPermission = null;
    private int sharedExpectedVersion = 1;
    private long sharedRemoteFileId = -1;

    private final AppService app = AppService.getInstance();

    public void loadFile(FileRecord file, String currentUser) {
        this.isShared = false;
        this.currentFile = file;
        this.currentUser = currentUser;

        fileNameLabel.setText(file.getFileName());
        metaLabel.setText("Last modified by " + safe(file.getModifiedBy()) + " on " + safe(file.getModifiedOn()));

        contentArea.setEditable(true);
        contentArea.setDisable(false);
        setSaveVisible(true);

        // ✅ fetching real content via aggregator when online
        String finalContent = app.loadFileContent(file, currentUser);

        contentArea.setText(finalContent == null ? "" : finalContent);

    }

    private void setSaveVisible(boolean visible) {
        if (saveButton == null) return;
        saveButton.setDisable(!visible);
        saveButton.setVisible(visible);
        saveButton.setManaged(visible); // remove spacing when hidden
    }

    private void applyWritableUI(boolean writable) {
        contentArea.setEditable(writable);
        contentArea.setDisable(!writable);
        setSaveVisible(writable);
    }

    private String safe(String s) {
        return (s == null || s.isBlank()) ? "-" : s;
    }

    @FXML
    public void handleSave(ActionEvent event) {

        // ===================== SHARED FILE SAVE =====================
        if (isShared) {
            boolean writable = "WRITE".equalsIgnoreCase(sharedPermission) || "OWNER".equalsIgnoreCase(sharedPermission);
            if (!writable) {
                System.out.println("Read-only shared file. Save blocked.");
                return;
            }

            if (!RemoteDB.getInstance().isOnline()) {
                System.out.println("Offline: cannot save shared file to remote right now.");
                return;
            }

            String newContent = contentArea.getText() == null ? "" : contentArea.getText();

            boolean ok = app.saveSharedFile(
                    sharedRemoteFileId,
                    newContent,
                    currentUser,
                    sharedExpectedVersion,
                    sharedPermission
            );

            if (ok) {
                // refresh meta/version from remote
                Long uid = RemoteDB.getInstance().getUserIdByUsername(currentUser);
                if (uid != null) {
                    RemoteDB.RemoteFileWithPerm rf = RemoteDB.getInstance().getFileForUser(sharedRemoteFileId, uid);
                    if (rf != null) {
                        sharedExpectedVersion = rf.version;
                        metaLabel.setText("Owner @" + rf.ownerUsername + " | " + rf.permission +
                                " | Last modified by " + safe(rf.updatedByUsername) + " on " + safe(rf.updatedAt));
                    }
                }
                showInfo(
                    "Shared File Updated",
                    "Changes to this shared file have been saved successfully."
                );

            } else {
                showError(
                    "Update Failed",
                    "The file could not be updated due to a permission issue or version conflict."
                );
            }
            return;
        }


        // ===================== OWN FILE SAVE (LOCAL-FIRST) =====================
        if (currentFile == null) return;

        String newContent = contentArea.getText() == null ? "" : contentArea.getText();

        // ✅ Local update + logging + sync - AppService
        app.updateFile(currentFile, newContent, currentUser);

        // refresh meta (table will refresh when one will go back; but keep screen meta updated too)
        FileRecord updated = LocalDB.getInstance().getFileById(currentFile.getId());
        if (updated != null) {
            currentFile = updated;
            metaLabel.setText("Last modified by " + safe(updated.getModifiedBy()) + " on " + safe(updated.getModifiedOn()));
        }

        showInfo(
            "File Updated",
            "Your changes to \"" + currentFile.getFileName() + "\" have been saved successfully."
        );
    }

    @FXML
    public void handleBack(ActionEvent event) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("standardHome.fxml"));
            Scene scene = new Scene(loader.load());

            StandardHomeController controller = loader.getController();
            controller.setCurrentUser(currentUser);
            controller.refresh();


            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();
            stage.setScene(scene);

        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void loadSharedFile(SharedFileRecord shared, String currentUser) {    
        
        this.currentUser = currentUser;
        this.isShared = true;
        this.sharedPermission = shared.getPermission();
        this.sharedRemoteFileId = shared.getRemoteFileId();

        fileNameLabel.setText(shared.getFileName() + " (shared)");

        boolean writable = "WRITE".equalsIgnoreCase(sharedPermission) || "OWNER".equalsIgnoreCase(sharedPermission);
        applyWritableUI(writable);

        // 1) content (online via aggregator, offline via cache fallback)
        String content = app.loadSharedFileContent(sharedRemoteFileId, currentUser);
        contentArea.setText(content == null ? "" : content);

        // 2) meta/version
        if (RemoteDB.getInstance().isOnline()) {
            Long uid = RemoteDB.getInstance().getUserIdByUsername(currentUser);
            if (uid != null) {
                RemoteDB.RemoteFileWithPerm rf = RemoteDB.getInstance().getFileForUser(sharedRemoteFileId, uid);
                if (rf != null) {
                    sharedExpectedVersion = rf.version;
                    metaLabel.setText("Owner @" + rf.ownerUsername + " | " + rf.permission +
                            " | Last modified by " + safe(rf.updatedByUsername) + " on " + safe(rf.updatedAt));
                    return;
                }
            }
        }

        // offline meta fallback
        LocalDB.SharedFileCacheRow cached = LocalDB.getInstance().getSharedCacheByRemoteId(currentUser, sharedRemoteFileId);
        if (cached != null) {
            sharedExpectedVersion = cached.version;
            metaLabel.setText("Owner @" + cached.ownerUsername + " | " + cached.permission +
                    " | Last modified by " + safe(cached.updatedBy) + " on " + safe(cached.updatedAt) + " (cached)");
        } else {
            metaLabel.setText("Owner @" + shared.getOwner() + " | Permission: " + sharedPermission + " | (no cache)");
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
