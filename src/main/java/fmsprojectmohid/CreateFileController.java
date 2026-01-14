package fmsprojectmohid;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.io.IOException;

public class CreateFileController {

    @FXML private TextField fileNameField;
    @FXML private TextArea fileContentArea;

    private final AppService app = AppService.getInstance();
    private String currentUser;

    public void setCurrentUser(String username) {
        this.currentUser = username;
    }

    @FXML
    public void handleSaveFile() {
        String name = fileNameField.getText() == null ? "" : fileNameField.getText().trim();
        String content = fileContentArea.getText() == null ? "" : fileContentArea.getText();

        if (name.isEmpty()) return;

        // ✅ Local-first create + audit logging + sync (all inside AppService)
        app.createFile(name, content, currentUser);

        goBack();
    }

    @FXML
    public void goBack() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("standardHome.fxml"));
            Scene scene = new Scene(loader.load());

            StandardHomeController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) fileNameField.getScene().getWindow();
            stage.setScene(scene);

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
