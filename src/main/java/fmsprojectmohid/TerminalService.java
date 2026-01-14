package fmsprojectmohid;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class TerminalService {

    public interface LineListener {
        void onLine(String line);
    }

    
    // Execute a local command.
    // Streams stdout+stderr line-by-line through listener
    
    public int execute(String command, LineListener listener, Duration timeout) throws Exception {
        if (command == null || command.isBlank()) {
            if (listener != null) listener.onLine("[terminal] Empty command");
            return 0;
        }

        List<String> cmd = buildOsCommand(command);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true); // merge stderr into stdout
        Process p = pb.start();

        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {

            String line;
            while ((line = br.readLine()) != null) {
                if (listener != null) listener.onLine(line);
            }
        }

        boolean finished;
        if (timeout == null) {
            finished = true;
            p.waitFor();
        } else {
            finished = p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        if (!finished) {
            p.destroyForcibly();
            if (listener != null) listener.onLine("[terminal] ERROR: command timed out");
            return 124; // common timeout exit code
        }

        return p.exitValue();
    }

    // Run via OS shell so built-ins (dir, echo, etc.) also work.
    
    private List<String> buildOsCommand(String raw) {
        String os = System.getProperty("os.name").toLowerCase();
        List<String> out = new ArrayList<>();

        if (os.contains("win")) {
            out.add("cmd.exe");
            out.add("/c");
            out.add(raw);
        } else {
            out.add("/bin/sh");
            out.add("-c");
            out.add(raw);
        }
        return out;
    }
}
