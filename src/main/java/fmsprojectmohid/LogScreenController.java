package fmsprojectmohid;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.Stage;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class LogScreenController {

    @FXML private DatePicker fromDatePicker;
    @FXML private DatePicker toDatePicker;
    @FXML private ComboBox<String> fromTimeBox;
    @FXML private ComboBox<String> toTimeBox;
    @FXML private ComboBox<String> userBox;

    @FXML private Label statusLabel;

    @FXML private TableView<AuditLogRow> logsTable;
    @FXML private TableColumn<AuditLogRow, String> tsCol;
    @FXML private TableColumn<AuditLogRow, String> levelCol;
    @FXML private TableColumn<AuditLogRow, String> actorCol;
    @FXML private TableColumn<AuditLogRow, String> eventTypeCol;
    @FXML private TableColumn<AuditLogRow, String> entityCol;
    @FXML private TableColumn<AuditLogRow, String> entityIdCol;
    @FXML private TableColumn<AuditLogRow, String> detailsCol;

    private String currentUser;

    private final LocalDB localDB = LocalDB.getInstance();
    private final RemoteDB remoteDB = RemoteDB.getInstance();

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public void setCurrentUser(String username) {
        this.currentUser = username;
        loadUsersIntoFilter();
        handleClear();
        handleApply(); // optional auto-load
    }

    @FXML
    public void initialize() {

        tsCol.setCellValueFactory(c -> {
            AuditLogRow r = c.getValue();
            String ts = (r.getRemoteTs() != null && !r.getRemoteTs().isBlank())
                    ? r.getRemoteTs()
                    : r.getLocalTs();
            return new SimpleStringProperty(ts == null ? "" : ts);
        });

        levelCol.setCellValueFactory(c -> c.getValue().levelProperty());
        actorCol.setCellValueFactory(c -> c.getValue().actorUsernameProperty());
        eventTypeCol.setCellValueFactory(c -> c.getValue().eventTypeProperty());
        entityCol.setCellValueFactory(c -> c.getValue().entityTypeProperty());

        entityIdCol.setCellValueFactory(c -> {
            long id = c.getValue().getEntityId();
            return new SimpleStringProperty(id <= 0 ? "-" : String.valueOf(id));
        });

        detailsCol.setCellValueFactory(c -> c.getValue().detailsProperty());

        // time boxes (every 30 mins)
        fromTimeBox.setItems(buildTimeOptions(30));
        toTimeBox.setItems(buildTimeOptions(30));

        // defaults
        fromTimeBox.setValue("00:00");
        toTimeBox.setValue("23:59");

        userBox.setItems(FXCollections.observableArrayList("ALL"));
        userBox.setValue("ALL");

        statusLabel.setText("");
    }

    private ObservableList<String> buildTimeOptions(int stepMinutes) {
        List<String> list = new ArrayList<>();
        for (int h = 0; h < 24; h++) {
            for (int m = 0; m < 60; m += stepMinutes) {
                list.add(String.format("%02d:%02d", h, m));
            }
        }
        if (!list.contains("23:59")) list.add("23:59");
        return FXCollections.observableArrayList(list);
    }

    private void loadUsersIntoFilter() {
        try {
            Set<String> users = new LinkedHashSet<>();
            users.add("ALL");

            users.addAll(localDB.listAllUsernames());

            if (remoteDB.isOnline()) {
                users.addAll(remoteDB.listAllUsernames());
            }

            userBox.setItems(FXCollections.observableArrayList(users));
            if (userBox.getValue() == null) userBox.setValue("ALL");

        } catch (Exception ignored) {
            if (userBox.getItems() == null || userBox.getItems().isEmpty()) {
                userBox.setItems(FXCollections.observableArrayList("ALL"));
                userBox.setValue("ALL");
            }
        }
    }

    @FXML
    public void handleApply() {
        loadUsersIntoFilter();

        LocalDate fromD = (fromDatePicker.getValue() != null) ? fromDatePicker.getValue() : LocalDate.now();
        LocalDate toD   = (toDatePicker.getValue() != null) ? toDatePicker.getValue() : LocalDate.now();

        LocalTime fromT = parseTimeSafe(fromTimeBox.getValue(), LocalTime.MIDNIGHT);
        LocalTime toT   = parseTimeSafe(toTimeBox.getValue(), LocalTime.of(23, 59));

        LocalDateTime from = LocalDateTime.of(fromD, fromT);
        LocalDateTime to   = LocalDateTime.of(toD, toT);

        if (to.isBefore(from)) {
            showInfo("Invalid range", "To-date/time cannot be before From-date/time.");
            return;
        }

        String selectedUser = (userBox.getValue() == null) ? "ALL" : userBox.getValue().trim();
        if (selectedUser.isBlank()) selectedUser = "ALL";

        String fromTs = from.format(TS_FMT);
        String toTs   = to.format(TS_FMT);

        try {
            List<AuditLogRow> rows;

            if (remoteDB.isOnline()) {
                rows = remoteDB.queryEventLogs(fromTs, toTs,
                        "ALL".equalsIgnoreCase(selectedUser) ? null : selectedUser
                );
                statusLabel.setText("Source: Remote (MySQL) | Rows: " + rows.size());
            } else {
                rows = localDB.queryLocalEventLogs(fromTs, toTs,
                        "ALL".equalsIgnoreCase(selectedUser) ? null : selectedUser
                );
                statusLabel.setText("Source: Local (offline queue/cache) | Rows: " + rows.size());
            }

            logsTable.setItems(FXCollections.observableArrayList(rows));

        } catch (Exception e) {
            statusLabel.setText("Failed to load logs.");
            showInfo("Error", "Could not load logs: " + e.getMessage());
        }
    }

    @FXML
    public void handleClear() {
        fromDatePicker.setValue(LocalDate.now());
        toDatePicker.setValue(LocalDate.now());
        fromTimeBox.setValue("00:00");
        toTimeBox.setValue("23:59");
        userBox.setValue("ALL");
        logsTable.setItems(FXCollections.observableArrayList());
        statusLabel.setText("");
    }

    private LocalTime parseTimeSafe(String s, LocalTime def) {
        try {
            if (s == null || s.isBlank()) return def;
            return LocalTime.parse(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    @FXML
    public void handleBack() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("adminHome.fxml"));
            Scene scene = new Scene(loader.load());

            AdminHomeController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) logsTable.getScene().getWindow();
            stage.setScene(scene);

        } catch (IOException e) {
            e.printStackTrace();
            showInfo("Navigation error", "Could not go back to Admin Home.");
        }
    }

    private void showInfo(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }
}
