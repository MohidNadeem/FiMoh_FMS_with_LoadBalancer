module fmsprojectmohid {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.sql;
    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.ikonli.fontawesome5;
    requires jsch;
    requires org.eclipse.paho.client.mqttv3;
    requires com.google.gson;

    
    opens fmsprojectmohid to javafx.fxml;
    exports fmsprojectmohid;
}
    





