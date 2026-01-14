package fmsprojectmohid;

import java.io.IOException;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

import javafx.scene.control.ComboBox;

public class TerminalController {

    @FXML private TextArea outputArea;
    @FXML private TextField commandField;

    private final TerminalService terminal = new TerminalService();
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    private final List<String> history = new ArrayList<>();
    private int historyIndex = -1;

    private String currentUser;

    private final RemoteTerminalService remoteTerminal = new RemoteTerminalService();

    @FXML private ComboBox<String> modeBox;
    @FXML private TextField remotePortField;
    @FXML private TextField remoteUserField;
    @FXML private ComboBox<String> remoteHostBox;

    // default remote target password (Docker network)
    private String remotePass = "rootpass";

    // NEW: scalable file_server replicas
    private final String composeProject = env("COMPOSE_PROJECT", "fmsprojectmohid");
    private final int maxReplicas = intEnv("MAX_REPLICAS", 8);
    private final String fileServerService = env("SCALE_SERVICE", "file_server");

    @FXML
    public void initialize() {
        // ENTER runs command
        commandField.setOnAction(e -> runCurrentCommand());

        // Up/Down history
        commandField.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.UP) {
                loadPrevHistory();
            } else if (e.getCode() == javafx.scene.input.KeyCode.DOWN) {
                loadNextHistory();
            }
        });

        appendLine("[terminal] Ready. Try: whoami / ls / dir");

        modeBox.getItems().addAll("LOCAL", "REMOTE");
        modeBox.setValue("LOCAL");

        // Remote port/user defaults
        remotePortField.setText("22");
        remoteUserField.setText("root");

        // Populate remote hosts dynamically
        populateRemoteHosts();

        // will disable remote fields when LOCAL
        toggleRemoteFields();
        modeBox.setOnAction(e -> toggleRemoteFields());
    }

    private void populateRemoteHosts() {
        remoteHostBox.getItems().clear();
   
        for (int i = 1; i <= maxReplicas; i++) {
            remoteHostBox.getItems().add(composeProject + "-" + fileServerService + "-" + i);
        }

        remoteHostBox.getItems().add("");

        // Default select replica 1
        remoteHostBox.setValue(composeProject + "-" + fileServerService + "-1");

        appendLine("[terminal] Remote hosts loaded: " + maxReplicas + " replicas (" +
                composeProject + "-" + fileServerService + "-N)");
    }

    private void toggleRemoteFields() {
        boolean remote = "REMOTE".equalsIgnoreCase(modeBox.getValue());

        remoteHostBox.setDisable(!remote);
        remotePortField.setDisable(!remote);
        remoteUserField.setDisable(!remote);
    }

    @FXML
    public void onRunClicked() {
        runCurrentCommand();
    }

    public void setCurrentUser(String currentUser) {
        this.currentUser = currentUser;
    }

    private void runCurrentCommand() {
        String cmd = commandField.getText();
        if (cmd == null || cmd.isBlank()) return;

        history.add(cmd);
        historyIndex = history.size();

        commandField.clear();
        appendLine("");
        appendLine("$ " + cmd);

        exec.submit(() -> {
            try {
                String mode = (modeBox == null) ? "LOCAL" : modeBox.getValue();

                if ("REMOTE".equalsIgnoreCase(mode)) {
                    String host = remoteHostBox.getValue();
                    int port = Integer.parseInt(remotePortField.getText().trim());
                    String user = remoteUserField.getText();

                    if (host == null || host.isBlank()) {
                        appendLineThreadSafe("[terminal] ERROR: Please select a remote host.");
                        return;
                    }

                    appendLineThreadSafe("remote(" + user + "@" + host + ":" + port + ")$ " + cmd);

                    int code = remoteTerminal.execute(
                            host, port, user, remotePass,
                            cmd,
                            this::appendLineThreadSafe,
                            Duration.ofSeconds(10)
                    );
                    appendLineThreadSafe("[exit] " + code);

                } else {
                    int code = terminal.execute(cmd, this::appendLineThreadSafe, Duration.ofSeconds(10));
                    appendLineThreadSafe("[exit] " + code);
                }

            } catch (Exception ex) {
                appendLineThreadSafe("[terminal] ERROR: " + ex.getMessage());
            }
        });
    }

    private void loadPrevHistory() {
        if (history.isEmpty()) return;
        if (historyIndex <= 0) historyIndex = 0;
        else historyIndex--;

        commandField.setText(history.get(historyIndex));
        commandField.positionCaret(commandField.getText().length());
    }

    private void loadNextHistory() {
        if (history.isEmpty()) return;
        if (historyIndex >= history.size() - 1) {
            historyIndex = history.size();
            commandField.clear();
            return;
        }
        historyIndex++;
        commandField.setText(history.get(historyIndex));
        commandField.positionCaret(commandField.getText().length());
    }

    private void appendLineThreadSafe(String line) {
        Platform.runLater(() -> appendLine(line));
    }

    private void appendLine(String line) {
        outputArea.appendText(line + "\n");
    }

    public void shutdown() {
        exec.shutdownNow();
    }

    @FXML
    private void goBack() {
        try {
            shutdown(); 

            FXMLLoader loader = new FXMLLoader(getClass().getResource("adminHome.fxml"));
            Scene scene = new Scene(loader.load());

            AdminHomeController controller = loader.getController();
            controller.setCurrentUser(currentUser);

            Stage stage = (Stage) outputArea.getScene().getWindow();
            stage.setScene(scene);

        } catch (IOException e) {
            e.printStackTrace();
        }
    }


    // ---- env helpers ----
    private static String env(String k, String d) {
        String v = System.getenv(k);
        return (v == null || v.trim().isEmpty()) ? d : v.trim();
    }

    private static int intEnv(String k, int d) {
        try {
            String v = System.getenv(k);
            if (v == null || v.trim().isEmpty()) return d;
            return Integer.parseInt(v.trim());
        } catch (Exception e) {
            return d;
        }
    }
}
