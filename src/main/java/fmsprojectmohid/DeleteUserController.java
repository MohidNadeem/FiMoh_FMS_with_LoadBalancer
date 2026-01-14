package fmsprojectmohid;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.stage.Stage;
import javafx.scene.Node;

import java.io.IOException;

public class DeleteUserController {

    @FXML
    private PasswordField confirmPassField;

    @FXML
    private Label statusLabel;

    private String currentUser;

    private final AppService app = AppService.getInstance();


    public void setCurrentUser(String username) {
        this.currentUser = username;
    }

    @FXML
    private void handleDeleteAccount() {
        String pass = confirmPassField.getText();

        if (pass == null || pass.isEmpty()) {
            statusLabel.setText("⚠️ Please enter your password.");
            return;
        }

        if ("admin".equalsIgnoreCase(currentUser)) {
            statusLabel.setText("⚠️ Admin account cannot be deleted here.");
            return;
        }

        boolean ok = app.deleteAccount(currentUser, pass); // logs + sync inside

        if (ok) {
            statusLabel.setText("✅ Account deleted successfully!");
            goToLogin();
        } else {
            statusLabel.setText("❌ Incorrect password OR delete failed.");
        }
    }


    private void goToLogin() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("login.fxml"));
            Scene scene = new Scene(loader.load());
            Stage stage = (Stage) statusLabel.getScene().getWindow();
            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void goBack(ActionEvent event) {
        try {
            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();
            FXMLLoader loader = new FXMLLoader(getClass().getResource("standardHome.fxml"));
            Scene scene = new Scene(loader.load());

            StandardHomeController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            stage.setScene(scene);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
