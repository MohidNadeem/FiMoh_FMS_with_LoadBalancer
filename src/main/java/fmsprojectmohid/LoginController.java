package fmsprojectmohid;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.scene.Node;

import java.io.IOException;

public class LoginController {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;

    private final AppService app = AppService.getInstance();

    @FXML
    public void handleLogin(ActionEvent event) {
        String username = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String password = passwordField.getText() == null ? "" : passwordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showAlert("Missing fields", "Please enter username and password.");
            return;
        }

        boolean ok = app.login(username, password); // logs + sync (option A) inside

        if (!ok) {
            showAlert("Login failed", "Invalid username or password.");
            return;
        }

        boolean isAdmin = app.isAdmin(username);

        try {
            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();
            FXMLLoader loader = new FXMLLoader(getClass().getResource(isAdmin ? "adminHome.fxml" : "standardHome.fxml"));
            Scene scene = new Scene(loader.load());

            if (isAdmin) {
                AdminHomeController controller = loader.getController();
                controller.setCurrentUser(username);
            } else {
                StandardHomeController controller = loader.getController();
                controller.setCurrentUser(username);
            }

            stage.setScene(scene);

        } catch (IOException e) {
            e.printStackTrace();
            showAlert("Navigation error", "Could not open the next screen.");
        }
    }

    @FXML
    public void goToRegister(ActionEvent event) {
        try {
            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();
            FXMLLoader loader = new FXMLLoader(getClass().getResource("register.fxml"));
            Scene scene = new Scene(loader.load());
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
            showAlert("Navigation error", "Could not open register screen.");
        }
    }

    private void showAlert(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }
}
