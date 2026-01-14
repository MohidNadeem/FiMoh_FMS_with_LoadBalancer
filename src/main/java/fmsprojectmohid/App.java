package fmsprojectmohid;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import javafx.application.Platform;

public class App extends Application {

    private static Scene scene;

    @Override
    public void start(Stage stage) throws IOException {

        // Always available
        LocalDB.getInstance();

        // they will check remote availability internally
        AppService.getInstance();
        SyncService.getInstance();
        AuditService.getInstance();
        
        // checking for admin presence
        SyncService.getInstance().bootstrapDefaultAdminIfMissing();


        scene = new Scene(loadFXML("login")); 
        stage.setTitle("FiMoh - File Management");
        stage.setScene(scene);
        stage.show();
    }

    static void setRoot(String fxml) throws IOException {
        scene.setRoot(loadFXML(fxml));
    }

    // Generalized Function
    private static Parent loadFXML(String fxml) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(App.class.getResource(fxml + ".fxml"));
        return fxmlLoader.load();
    }

    public static void main(String[] args) {
        launch();
    }
    
    @Override

    public void stop() {
        System.out.println("[APP] Application shutting down");

        Platform.exit();

        System.exit(0);
    }


}
