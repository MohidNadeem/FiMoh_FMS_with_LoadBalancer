package fmsprojectmohid;

import com.jcraft.jsch.*;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

public class RemoteTerminalService {

    public interface LineListener {
        void onLine(String line);
    }

    public int execute(String host, int port, String username, String password,
                       String command, LineListener listener, Duration timeout) throws Exception {

        if (command == null || command.isBlank()) {
            if (listener != null) listener.onLine("[remote] Empty command");
            return 0;
        }

        JSch jsch = new JSch();
        Session session = null;
        ChannelExec channel = null;

        try {
            session = jsch.getSession(username, host, port);
            session.setPassword(password);

            Properties cfg = new Properties();
            cfg.put("StrictHostKeyChecking", "no");
            session.setConfig(cfg);

            int timeoutMs = (timeout == null) ? 10_000 : (int) Math.min(60_000, timeout.toMillis());
            session.connect(timeoutMs);

            channel = (ChannelExec) session.openChannel("exec");
            channel.setCommand(command);
            channel.setPty(true); // makes output more terminal-like

            InputStream stdout = channel.getInputStream();
            InputStream stderr = channel.getErrStream(); // can be null unless setErrStream used

            channel.connect(timeoutMs);

            long deadline = (timeout == null)
                    ? Long.MAX_VALUE
                    : System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout.toMillis());

            // Read stdout
            try (BufferedReader out = new BufferedReader(new InputStreamReader(stdout, StandardCharsets.UTF_8))) {
                String line;
                while (true) {
                    while ((line = out.readLine()) != null) {
                        if (listener != null) listener.onLine(line);
                    }

                    if (channel.isClosed()) break;

                    if (System.nanoTime() > deadline) {
                        if (listener != null) listener.onLine("[remote] ERROR: command timed out");
                        channel.disconnect();
                        return 124;
                    }

                    Thread.sleep(50);
                }
            }

            return channel.getExitStatus();

        } finally {
            try { if (channel != null) channel.disconnect(); } catch (Exception ignored) {}
            try { if (session != null) session.disconnect(); } catch (Exception ignored) {}
        }
    }
}
