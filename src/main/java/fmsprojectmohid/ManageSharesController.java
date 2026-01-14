package fmsprojectmohid;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.List;

public class ManageSharesController {

    @FXML private Label titleLabel;
    @FXML private Label statusLabel;

    @FXML private TextField targetUserField;
    @FXML private ChoiceBox<String> permChoice;

    @FXML private TableView<ShareRow> sharesTable;
    @FXML private TableColumn<ShareRow, String> userCol, permCol, dateCol;
    @FXML private TableColumn<ShareRow, Void> actionCol;

    private String currentUser;
    private FileRecord file; // owner file from My Files table

    private final AppService app = AppService.getInstance();
    private final RemoteDB remote = RemoteDB.getInstance(); // keep only for read-only "list shares" UI


    public void init(String currentUser, FileRecord file) {
        this.currentUser = currentUser;
        this.file = file;

        titleLabel.setText("Manage Shares — " + file.getFileName());
        permChoice.setItems(FXCollections.observableArrayList("READ", "WRITE"));
        permChoice.setValue("READ");

        userCol.setCellValueFactory(c -> c.getValue().usernameProperty());
        permCol.setCellValueFactory(c -> c.getValue().permissionProperty());
        dateCol.setCellValueFactory(c -> c.getValue().createdAtProperty());

        addRowActions();
        loadShares();
    }

    private void loadShares() {
        statusLabel.setText("");

        Integer remoteIdInt = file.getRemoteId();
        if (remoteIdInt == null) {
            statusLabel.setText("⚠️ File not synced to remote yet. Sync happens on login/logout — try logout then login.");
            sharesTable.setItems(FXCollections.observableArrayList());
            return;
        }

        if (!remote.isOnline()) {
            statusLabel.setText("⚠️ Remote is offline. Cannot load share list right now.");
            sharesTable.setItems(FXCollections.observableArrayList());
            return;
        }

        long remoteFileId = remoteIdInt.longValue();
        List<RemoteDB.ShareEntry> shares = remote.listSharesForFile(remoteFileId);

        ObservableList<ShareRow> rows = FXCollections.observableArrayList();
        for (RemoteDB.ShareEntry s : shares) {
            rows.add(new ShareRow(s.userId, s.username, s.permission, s.createdAt));
        }
        sharesTable.setItems(rows);
    }

    private void addRowActions() {
        actionCol.setCellFactory(col -> new TableCell<>() {
            private final Button revokeBtn = new Button("Revoke");

            {
                revokeBtn.setOnAction(e -> {
                    ShareRow row = getTableView().getItems().get(getIndex());
                    handleRevoke(row);
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) setGraphic(null);
                else setGraphic(new HBox(8, revokeBtn));
            }
        });
    }

    @FXML
    private void handleShare() {
        String target = targetUserField.getText() == null ? "" : targetUserField.getText().trim();
        String perm = permChoice.getValue();

        if (target.isEmpty()) {
            statusLabel.setText("⚠️ Enter a username.");
            return;
        }

        if (file.getRemoteId() == null) {
            statusLabel.setText("⚠️ File not synced to remote yet. Sync first (logout/login).");
            return;
        }

        // ✅ Centralized: online -> remote now, offline -> queue, logs automatically
        app.shareFile(currentUser, file, target, perm);

        // UI feedback (best-effort)
        if (!RemoteDB.getInstance().isOnline()) {
            statusLabel.setText("✅ Remote offline. Share queued for next sync.");
        } else {
            statusLabel.setText("✅ Shared with @" + target + " (" + perm + ")");
            loadShares(); // refresh list if online
        }

        targetUserField.clear();
    }


    private void handleRevoke(ShareRow row) {
        if (row == null) return;

        if (file.getRemoteId() == null) {
            statusLabel.setText("⚠️ File not synced to remote yet.");
            return;
        }

        // ✅ Centralized
        app.revokeShare(currentUser, file, row.getUsername());

        if (!RemoteDB.getInstance().isOnline()) {
            statusLabel.setText("✅ Remote offline. Revoke queued.");
            return;
        }

        statusLabel.setText("✅ Revoked @" + row.getUsername());
        loadShares();
    }


    @FXML
    private void goBack() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("standardHome.fxml"));
            Scene scene = new Scene(loader.load());
            StandardHomeController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) sharesTable.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
