package fmsprojectmohid;

import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.scene.Node;
import javafx.scene.layout.HBox;

import java.io.IOException;

public class AdminHomeController {

    @FXML
    private TableView<User> usersTable;

    @FXML
    private TableColumn<User, String> usernameCol;

    @FXML
    private TableColumn<User, String> roleCol;

    @FXML
    private TableColumn<User, Void> actionCol;

    @FXML
    private Button logoutBtn, terminalBtn, logBtn;

    private final AppService app = AppService.getInstance();

    private String currentUser;

    public void setCurrentUser(String username) {
        this.currentUser = username;
        loadUsers();
    }


    @FXML
    public void initialize() {
        usernameCol.setCellValueFactory(cellData -> cellData.getValue().usernameProperty());
        roleCol.setCellValueFactory(cellData -> cellData.getValue().roleProperty());

        addActionButtons();
        loadUsers();
    }

    private void loadUsers() {
        ObservableList<User> users = app.getAllUsers();
        usersTable.setItems(users);
    }

    private void addActionButtons() {
        actionCol.setCellFactory(col -> new TableCell<>() {

            private final Button promoteBtn = new Button("Promote");
            private final Button demoteBtn = new Button("Demote");
            private final Button deleteBtn = new Button("Delete");

            {
                promoteBtn.setOnAction(e -> {
                    User user = getTableView().getItems().get(getIndex());
                    if (!user.getRole().equalsIgnoreCase("admin")) {
                        app.promoteToAdmin(currentUser, user.getUsername());
                        loadUsers();
                    }
                });

                demoteBtn.setOnAction(e -> {
                    User user = getTableView().getItems().get(getIndex());
                    if (user.getRole().equalsIgnoreCase("admin") && !user.getUsername().equals("admin")) {
                        app.demoteToStandard(currentUser, user.getUsername());
                        loadUsers();
                    }
                });

                deleteBtn.setOnAction(e -> {
                    User user = getTableView().getItems().get(getIndex());
                    if (!user.getUsername().equals("admin")) {
                        app.adminDeleteUser(currentUser, user.getUsername());
                        loadUsers();
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);

                if (empty) {
                    setGraphic(null);
                    return;
                }

                User user = getTableView().getItems().get(getIndex());

                // Show/hide buttons based on the userrole
                promoteBtn.setVisible(!user.getRole().equalsIgnoreCase("admin"));
                demoteBtn.setVisible(user.getRole().equalsIgnoreCase("admin") && !user.getUsername().equals("admin"));
                deleteBtn.setVisible(!user.getUsername().equals("admin"));

                // It will prevent row height from collapsing when button hidden
                promoteBtn.setManaged(promoteBtn.isVisible());
                demoteBtn.setManaged(demoteBtn.isVisible());
                deleteBtn.setManaged(deleteBtn.isVisible());

                HBox hbox = new HBox(10, promoteBtn, demoteBtn, deleteBtn);
                setGraphic(hbox);
            }
        });
    }
    
    @FXML
    public void handleOpenTerminal(ActionEvent event) {
        try {
            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();

            FXMLLoader loader = new FXMLLoader(getClass().getResource("terminalScreen.fxml"));
            Scene scene = new Scene(loader.load());

            TerminalController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            stage.setScene(scene);

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    
    @FXML
    private void goToLogs(ActionEvent event) {
        try {
            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();
            
            FXMLLoader loader = new FXMLLoader(getClass().getResource("logScreen.fxml"));
            Scene scene = new Scene(loader.load());

            LogScreenController c = loader.getController();
            c.setCurrentUser(currentUser);

            stage.setScene(scene);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FXML
    public void handleLogout(ActionEvent event) {
        try {
            if (currentUser != null) app.logout(currentUser);

            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();
            FXMLLoader loader = new FXMLLoader(getClass().getResource("login.fxml"));
            Scene scene = new Scene(loader.load());
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

}
