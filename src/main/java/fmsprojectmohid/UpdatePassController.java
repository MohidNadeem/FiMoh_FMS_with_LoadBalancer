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

public class UpdatePassController {

    @FXML
    private PasswordField oldPassField;

    @FXML
    private PasswordField newPassField;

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
    private void handleUpdatePassword(ActionEvent event) {
        String oldPass = oldPassField.getText();
        String newPass = newPassField.getText();
        String confirmPass = confirmPassField.getText();

        if (oldPass == null || newPass == null || confirmPass == null ||
                oldPass.isEmpty() || newPass.isEmpty() || confirmPass.isEmpty()) {
            statusLabel.setText("⚠️ Please fill all fields.");
            return;
        }

        if (!newPass.equals(confirmPass)) {
            statusLabel.setText("⚠️ Passwords do not match.");
            return;
        }

        boolean ok = app.updatePassword(currentUser, oldPass, newPass);

        if (ok) {
            statusLabel.setText("✅ Password updated successfully!");
            oldPassField.clear();
            newPassField.clear();
            confirmPassField.clear();
        } else {
            statusLabel.setText("❌ Incorrect old password OR update failed.");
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
