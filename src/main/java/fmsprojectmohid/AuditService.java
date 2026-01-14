package fmsprojectmohid;

import java.text.SimpleDateFormat;
import java.util.Date;

public class AuditService {

    private static AuditService instance;

    private LocalDB local = LocalDB.getInstance();
    private RemoteDB remote = RemoteDB.getInstance(); 
    
    private AuditService() {}

    public static synchronized AuditService getInstance() {
        if (instance == null) instance = new AuditService();
        return instance;
    }

    private String nowLocalTs() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }

    public void info(String actorUsername, String eventType, String entityType,
                     Integer entityLocalId, Long entityRemoteId, String details, String metaJson) {
        log("INFO", actorUsername, eventType, entityType, entityLocalId, entityRemoteId, details, metaJson);
    }

    public void warn(String actorUsername, String eventType, String entityType,
                     Integer entityLocalId, Long entityRemoteId, String details, String metaJson) {
        log("WARN", actorUsername, eventType, entityType, entityLocalId, entityRemoteId, details, metaJson);
    }

    public void error(String actorUsername, String eventType, String entityType,
                      Integer entityLocalId, Long entityRemoteId, String details, String metaJson) {
        log("ERROR", actorUsername, eventType, entityType, entityLocalId, entityRemoteId, details, metaJson);
    }

    private void log(String level, String actorUsername, String eventType, String entityType,
                     Integer entityLocalId, Long entityRemoteId, String details, String metaJson) {

        String localTs = nowLocalTs();

        // If remote online, try push directly (remote will store remote_ts itself via NOW()).
        if (remote.isOnline()) {
            Long actorId = remote.getUserIdByUsername(actorUsername); // may be null if not synced yet

            boolean ok = remote.logEvent(
                    localTs,          
                    actorId,
                    actorUsername,
                    eventType,
                    level,
                    entityType,
                    entityRemoteId,
                    details,
                    metaJson
            );

            if (ok) return;
        }

        // Otherwise queue locally (SyncService will push later using the stored ts)
        local.queueEvent(
                level,
                actorUsername,
                eventType,
                entityType,
                entityLocalId,
                entityRemoteId,
                details,
                metaJson
        );
    }
}
