package fmsprojectmohid;

import com.google.gson.Gson;
import org.eclipse.paho.client.mqttv3.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

public class MqttGateway implements AutoCloseable {

    private final Gson gson = new Gson();
    private final MqttClient client;

    private final Map<String, CompletableFuture<String>> pending = new ConcurrentHashMap<>();

    // Topics (v1 + v2)
    private static final String TOPIC_UPLOAD_V1 = "lb/upload";
    private static final String TOPIC_DOWNLOAD_V1 = "lb/download";
    private static final String TOPIC_UPLOAD_RESP = "agg/upload/resp";
    private static final String TOPIC_DOWNLOAD_RESP = "agg/download/resp";

    private static final String TOPIC_UPLOAD_V2 = "lb/upload";
    private static final String TOPIC_DOWNLOAD_V2 = "lb/download";


    public MqttGateway(String host, int port) throws MqttException {
        String brokerUrl = "tcp://" + host + ":" + port;
        String clientId = "ui-" + UUID.randomUUID();
        this.client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());

        MqttConnectOptions opts = new MqttConnectOptions();
        opts.setAutomaticReconnect(true);
        opts.setCleanSession(true);
        opts.setConnectionTimeout(10);

        client.setCallback(new MqttCallback() {
            @Override public void connectionLost(Throwable cause) { /* no-op */ }

            @Override public void messageArrived(String topic, MqttMessage message) {
                String payload = new String(message.getPayload(), StandardCharsets.UTF_8);

                // All responses have correlationId
                try {
                    BaseResp resp = gson.fromJson(payload, BaseResp.class);
                    if (resp != null && resp.correlationId != null) {
                        CompletableFuture<String> fut = pending.remove(resp.correlationId);
                        if (fut != null) fut.complete(payload);
                    }
                } catch (Exception ignored) {}
            }

            @Override public void deliveryComplete(IMqttDeliveryToken token) { /* no-op */ }
        });

        client.connect(opts);

        // Subscribe to both response topics
        client.subscribe(TOPIC_UPLOAD_RESP, 1);
        client.subscribe(TOPIC_DOWNLOAD_RESP, 1);
    }

    // =========================================================
    // V2 (PROPER FLOW) - NO userKeyB64
    // =========================================================

    public String uploadV2(long userId, long fileId, String fileName, String fileBytesB64, long timeoutMs)
            throws Exception {

        String corr = UUID.randomUUID().toString();
        UploadReqV2 req = new UploadReqV2(corr, userId, fileId, fileName, fileBytesB64);

        return request(TOPIC_UPLOAD_V2, corr, gson.toJson(req), timeoutMs);
    }

    public String downloadV2(long userId, long fileId, long timeoutMs) throws Exception {
        String corr = UUID.randomUUID().toString();
        DownloadReqV2 req = new DownloadReqV2(corr, userId, fileId);

        return request(TOPIC_DOWNLOAD_V2, corr, gson.toJson(req), timeoutMs);
    }

    // =========================================================
    // V1 (LEGACY) - keep only if you still have old aggregator
    // =========================================================

    /**
     * LEGACY upload (includes userKeyB64). Keep only for old aggregator.
     * Prefer uploadV2().
     */
    public String upload(long userId, long fileId, String fileName, String fileBytesB64, String userKeyB64, long timeoutMs)
            throws Exception {

        String corr = UUID.randomUUID().toString();
        UploadReqV1 req = new UploadReqV1(corr, userId, fileId, fileName, fileBytesB64, userKeyB64);

        return request(TOPIC_UPLOAD_V1, corr, gson.toJson(req), timeoutMs);
    }

    /**
     * LEGACY download (includes userKeyB64). Keep only for old aggregator.
     * Prefer downloadV2().
     */
    public String download(long userId, long fileId, String userKeyB64, long timeoutMs) throws Exception {
        String corr = UUID.randomUUID().toString();
        DownloadReqV1 req = new DownloadReqV1(corr, userId, fileId, userKeyB64);

        return request(TOPIC_DOWNLOAD_V1, corr, gson.toJson(req), timeoutMs);
    }

    // =========================================================
    // Core request/response
    // =========================================================

    private String request(String topic, String corr, String json, long timeoutMs) throws Exception {
        CompletableFuture<String> fut = new CompletableFuture<>();
        pending.put(corr, fut);

        MqttMessage msg = new MqttMessage(json.getBytes(StandardCharsets.UTF_8));
        msg.setQos(1);
        client.publish(topic, msg);

        try {
            return fut.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            pending.remove(corr);
            throw new TimeoutException("No response from aggregator for " + topic + " corr=" + corr);
        }
    }

    @Override
    public void close() throws Exception {
        try { client.disconnect(); } catch (Exception ignored) {}
        try { client.close(); } catch (Exception ignored) {}
    }

    // =========================================================
    // DTOs
    // =========================================================

    static class BaseResp {
        String correlationId;
        String status;
        String code;
        String message;
    }

    // ---------- V2 DTOs ----------
    static class UploadReqV2 {
        String correlationId;
        long userId;
        long fileId;
        String fileName;
        String fileBytesB64;

        UploadReqV2(String c, long u, long f, String n, String b) {
            correlationId = c;
            userId = u;
            fileId = f;
            fileName = n;
            fileBytesB64 = b;
        }
    }

    static class DownloadReqV2 {
        String correlationId;
        long userId;
        long fileId;

        DownloadReqV2(String c, long u, long f) {
            correlationId = c;
            userId = u;
            fileId = f;
        }
    }

    // ---------- V1 DTOs (legacy) ----------
    static class UploadReqV1 {
        String correlationId;
        long userId;
        long fileId;
        String fileName;
        String fileBytesB64;
        String userKeyB64;

        UploadReqV1(String c, long u, long f, String n, String b, String k) {
            correlationId = c;
            userId = u;
            fileId = f;
            fileName = n;
            fileBytesB64 = b;
            userKeyB64 = k;
        }
    }

    static class DownloadReqV1 {
        String correlationId;
        long userId;
        long fileId;
        String userKeyB64;

        DownloadReqV1(String c, long u, long f, String k) {
            correlationId = c;
            userId = u;
            fileId = f;
            userKeyB64 = k;
        }
    }
}
