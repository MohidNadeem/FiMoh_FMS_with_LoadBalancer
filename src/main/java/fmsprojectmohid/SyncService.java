package fmsprojectmohid;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Date;

public class SyncService {

    private static SyncService instance;

    private final LocalDB localDB = LocalDB.getInstance();
    private RemoteDB remoteDB;

    private SyncService() {}

    public static synchronized SyncService getInstance() {
        if (instance == null) instance = new SyncService();
        return instance;
    }

    // local timestamp string used for remote event local_ts
    private String nowLocalTs() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }

    /**
     * Sync order:
     * 1) Ensure remote online + ensure remote user exists
     * 2) PUSH: events -> users -> files -> shares
     * 3) PULL: owned file changes + shared files cache
     * 4) Update last_sync_at
     */
    public void syncNow(String username) {
        try {
            remoteDB = RemoteDB.getInstance();
            if (!remoteDB.isOnline()) {
                System.out.println("[SYNC] Remote offline, skip.");
                return;
            }

            // Ensure that the user exists on remote
            ensureRemoteUser(username);

            Long ownerId = remoteDB.getUserIdByUsername(username);
            if (ownerId == null) {
                System.out.println("[SYNC] Remote user not found, skip.");
                return;
            }

            // ---------------- PUSH ----------------
            pushQueuedEvents(username);
            syncDirtyUsers(username);
            syncDirtyFiles(username);
            pushQueuedShares(username);

            // ---------------- PULL (owned files metadata) ----------------
            String lastSync = localDB.getMeta("last_sync_at_" + username);
            List<RemoteDB.RemoteFileRow> remoteChanges = remoteDB.listFilesChangedSince(ownerId, lastSync);

            for (RemoteDB.RemoteFileRow r : remoteChanges) {
                localDB.upsertRemoteFile(
                        r.id,
                        r.ownerUsername,
                        r.name,
                        null, // content NULL because bytes are in aggregator
                        r.version,
                        (r.updatedByUsername == null ? "-" : r.updatedByUsername),
                        r.updatedAt,
                        r.isDeleted
                );
            }

            // ---------------- PULL (shared cache) ----------------
            pullSharedFiles(username);

            // ---------------- last_sync_at ----------------
            localDB.setMeta("last_sync_at_" + username, nowLocalTs());
            System.out.println("[SYNC] Completed push+pull.");

        } catch (Exception e) {
            System.out.println("[SYNC] Failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Ensures a user exists remotely.
     * Uses local password hash + local role.
     */
    private void ensureRemoteUser(String username) {
        Long uid = remoteDB.getUserIdByUsername(username);
        if (uid != null) return;

        String hash = localDB.getPasswordHash(username);
        String role = localDB.getRole(username);
        String ts = nowLocalTs();

        if (hash == null) {
            remoteDB.logEvent(
                    ts,
                    null,
                    username,
                    "SYNC_USER_MISSING_HASH",
                    "WARN",
                    "user",
                    null,
                    "Local hash missing; cannot create remote user",
                    null
            );
            return;
        }

        Long newId = remoteDB.ensureUser(username, hash, role);

        remoteDB.logEvent(
                ts,
                newId,
                username,
                "USER_SYNCED",
                "INFO",
                "user",
                newId,
                "User ensured on remote",
                null
        );
    }

    /**
     * Push local user updates (role/password_hash) to remote.
     * LocalDB: dirty=1 whenever role/hash changes.
     */
    private void syncDirtyUsers(String actorUsername) {
        if (!remoteDB.isOnline()) return;

        Long actorId = remoteDB.getUserIdByUsername(actorUsername);

        List<Map<String, Object>> dirtyUsers = localDB.getDirtyUsers();
        if (dirtyUsers.isEmpty()) {
            System.out.println("[SYNC] No dirty users.");
            return;
        }

        for (Map<String, Object> u : dirtyUsers) {
            try {
                String username = String.valueOf(u.get("username"));
                String role = (u.get("role") == null) ? "standard" : String.valueOf(u.get("role"));
                String hash = (String) u.get("password_hash");

                if (hash == null) {
                    remoteDB.logEvent(
                            nowLocalTs(),
                            actorId,
                            actorUsername,
                            "USER_SYNC_SKIPPED_NO_HASH",
                            "WARN",
                            "user",
                            null,
                            "Local hash missing for @" + username + " (cannot sync user)",
                            null
                    );
                    continue; // keep dirty
                }

                // ensure remote exists
                Long remoteUid = remoteDB.getUserIdByUsername(username);
                if (remoteUid == null) {
                    remoteUid = remoteDB.ensureUser(username, hash, role);

                    remoteDB.logEvent(
                            nowLocalTs(),
                            actorId,
                            actorUsername,
                            "USER_CREATED_ON_REMOTE",
                            "INFO",
                            "user",
                            remoteUid,
                            "Created user @" + username + " on remote during sync",
                            null
                    );

                    localDB.markUserClean(username);
                    continue;
                }

                // always push updates (simple + reliable)
                boolean roleOk = remoteDB.updateUserRole(username, role);
                boolean passOk = remoteDB.updatePasswordHash(username, hash);

                if (roleOk && passOk) {
                    localDB.markUserClean(username);
                    remoteDB.logEvent(
                            nowLocalTs(),
                            actorId,
                            actorUsername,
                            "USER_SYNCED_UPDATES",
                            "INFO",
                            "user",
                            remoteUid,
                            "Synced role/hash for @" + username,
                            null
                    );
                } else {
                    remoteDB.logEvent(
                            nowLocalTs(),
                            actorId,
                            actorUsername,
                            "USER_SYNC_UPDATE_FAILED",
                            "WARN",
                            "user",
                            remoteUid,
                            "Failed syncing role/hash for @" + username,
                            null
                    );
                    // keep dirty
                }

            } catch (Exception ignored) {
                // keep dirty for retry
            }
        }
    }

    /**
     * Push local dirty cached_files rows to remote (metadata/version only).
     */
    private void syncDirtyFiles(String actorUsername) {

        Long actorUserId = remoteDB.getUserIdByUsername(actorUsername);
        List<Map<String, Object>> dirty = localDB.getDirtyFiles();

        if (dirty.isEmpty()) {
            System.out.println("[SYNC] No dirty files.");
            return;
        }

        for (Map<String, Object> row : dirty) {
            try {
                int localId = ((Number) row.get("local_id")).intValue();

                Object remoteObj = row.get("remote_id");
                Long remoteId = null;
                if (remoteObj instanceof Number) remoteId = ((Number) remoteObj).longValue();

                String ownerUsername = String.valueOf(row.get("owner_username"));
                String name = String.valueOf(row.get("name"));
                int version = ((Number) row.get("version")).intValue();
                int isDeleted = ((Number) row.get("is_deleted")).intValue();

                Long ownerId = remoteDB.getUserIdByUsername(ownerUsername);
                if (ownerId == null && ownerUsername.equals(actorUsername)) {
                    ensureRemoteUser(actorUsername);
                    ownerId = remoteDB.getUserIdByUsername(ownerUsername);
                }
                if (ownerId == null) {
                    remoteDB.logEvent(
                            nowLocalTs(),
                            actorUserId,
                            actorUsername,
                            "SYNC_FILE_SKIPPED_OWNER_MISSING",
                            "WARN",
                            "file",
                            null,
                            "Owner missing on remote; cannot sync file: " + name,
                            null
                    );
                    continue;
                }

                // CREATE (metadata only; bytes go to aggregator via AppService)
                if (remoteId == null && isDeleted == 0) {
                    Long newRemoteId = remoteDB.createFileMetaOnly(ownerId, name, actorUserId);

                    if (newRemoteId != null) {
                        localDB.setRemoteIdAndClean(localId, newRemoteId);
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorUserId,
                                actorUsername,
                                "FILE_CREATED_META",
                                "INFO",
                                "file",
                                newRemoteId,
                                "Synced CREATE(meta-only) from local",
                                null
                        );
                    } else {
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorUserId,
                                actorUsername,
                                "FILE_CREATE_FAILED",
                                "WARN",
                                "file",
                                null,
                                "Remote create failed for: " + name,
                                null
                        );
                    }
                    continue;
                }

                // UPDATE (metadata-only version bump)
                if (remoteId != null && isDeleted == 0) {
                    int expectedVersion = Math.max(1, version - 1);

                    boolean ok = remoteDB.updateFileMetaOnlyWithVersionCheck(remoteId, expectedVersion, actorUserId);

                    if (ok) {
                        localDB.markClean(localId);
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorUserId,
                                actorUsername,
                                "FILE_UPDATED_META",
                                "INFO",
                                "file",
                                remoteId,
                                "Synced UPDATE(meta-only) from local",
                                null
                        );
                    } else {
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorUserId,
                                actorUsername,
                                "FILE_UPDATE_CONFLICT",
                                "WARN",
                                "file",
                                remoteId,
                                "Conflict (version mismatch). Remote-wins on pull for now.",
                                null
                        );
                        // keep dirty OR let pull resolve; up to you
                    }
                    continue;
                }

                // DELETE
                if (remoteId != null && isDeleted == 1) {
                    boolean ok = remoteDB.softDeleteFile(remoteId, actorUserId);
                    if (ok) {
                        localDB.markClean(localId);
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorUserId,
                                actorUsername,
                                "FILE_DELETED",
                                "INFO",
                                "file",
                                remoteId,
                                "Synced DELETE from local",
                                null
                        );
                    }
                    continue;
                }

                // deleted before ever synced -> just clean
                if (remoteId == null && isDeleted == 1) {
                    localDB.markClean(localId);
                }

            } catch (Exception ignored) {
                // keep dirty for retry
            }
        }
    }

    /**
     * Push queued shares from local sync_queue.
     */
    private void pushQueuedShares(String actorUsername) {
        Long actorId = remoteDB.getUserIdByUsername(actorUsername);
        if (actorId == null) return;

        List<String> queued = localDB.getQueuedShares();
        for (String item : queued) {
            try {
                String[] parts = item.split("::", 2);
                if (parts.length < 2) continue;

                int queueId = Integer.parseInt(parts[0]);
                String payload = parts[1];

                String[] p = payload.split("\\|");
                if (p.length < 3) continue;

                String perm = p[0];
                String targetUsername = p[1];
                long remoteFileId = Long.parseLong(p[2]);

                Long targetId = remoteDB.getUserIdByUsername(targetUsername);
                if (targetId == null) {
                    remoteDB.logEvent(
                            nowLocalTs(),
                            actorId,
                            actorUsername,
                            "SHARE_TARGET_NOT_FOUND",
                            "WARN",
                            "file",
                            remoteFileId,
                            "Target user not on remote: " + targetUsername,
                            null
                    );
                    continue;
                }

                boolean ok;
                if ("REVOKE".equalsIgnoreCase(perm)) {
                    ok = remoteDB.revokePermission(remoteFileId, targetId);
                    if (ok) {
                        localDB.deleteSyncQueueItem(queueId);
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorId,
                                actorUsername,
                                "FILE_SHARE_REVOKED",
                                "INFO",
                                "file",
                                remoteFileId,
                                "Revoked share for @" + targetUsername,
                                null
                        );
                    }
                } else {
                    ok = remoteDB.grantPermission(remoteFileId, targetId, perm, actorId);
                    if (ok) {
                        localDB.deleteSyncQueueItem(queueId);
                        remoteDB.logEvent(
                                nowLocalTs(),
                                actorId,
                                actorUsername,
                                "FILE_SHARED",
                                "INFO",
                                "file",
                                remoteFileId,
                                "Shared to @" + targetUsername + " with " + perm,
                                null
                        );
                    }
                }

            } catch (Exception ignored) {
                // keep queued for retry
            }
        }
    }

    /**
     * Pull shared files list + cache it locally.
     * IMPORTANT: clear shared cache for user first to avoid stale/revoked entries.
     */
    private void pullSharedFiles(String username) {
        Long uid = remoteDB.getUserIdByUsername(username);
        if (uid == null) return;

        List<RemoteDB.SharedRow> shared = remoteDB.listSharedFilesForUser(uid);

        for (RemoteDB.SharedRow s : shared) {
            RemoteDB.RemoteFileWithPerm rf = remoteDB.getFileForUser(s.fileId, uid);
            if (rf == null) continue;

            String content = "";
            try {
                // download bytes from aggregator (online)
                String userKeyB64 = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="; // legacy ignored now
                String respJson = AppService.getInstance().loadSharedFileContent(rf.fileId, username);
                // loadSharedFileContent already does online download + fallback
                content = (respJson == null ? "" : respJson);
            } catch (Exception ignored) {}

            localDB.cacheSharedFile(
                    username,
                    rf.fileId,
                    rf.fileName,
                    rf.ownerUsername,
                    rf.permission,
                    content,
                    rf.version,
                    (rf.updatedByUsername == null ? "-" : rf.updatedByUsername),
                    rf.updatedAt
            );
        }
    }


    /**
     * Push queued events from local_event_queue to remote event_logs.
     */
    private void pushQueuedEvents(String actorUsername) {
        if (!remoteDB.isOnline()) return;

        ensureRemoteUser(actorUsername);
        Long actorId = remoteDB.getUserIdByUsername(actorUsername);

        for (LocalDB.QueuedEvent ev : localDB.getDirtyQueuedEvents()) {
            boolean ok = remoteDB.logEvent(
                    ev.ts,
                    actorId,
                    ev.actorUsername,
                    ev.eventType,
                    ev.level,
                    ev.entityType,
                    ev.entityRemoteId,
                    ev.details,
                    ev.metaJson
            );
            if (ok) localDB.markQueuedEventPushed(ev.id);
        }
    }

    public void bootstrapDefaultAdminIfMissing() {
        localDB.ensureDefaultAdminLocal();

        remoteDB = RemoteDB.getInstance();
        if (!remoteDB.isOnline()) {
            System.out.println("[BOOTSTRAP] Remote offline, skip remote admin bootstrap.");
            return;
        }

        Long adminId = remoteDB.getUserIdByUsername("admin");
        if (adminId != null) {
            System.out.println("[BOOTSTRAP] Remote admin already exists.");
            return;
        }

        String adminHash = localDB.getPasswordHash("admin");
        if (adminHash == null) {
            System.out.println("[BOOTSTRAP] Local admin hash missing (unexpected).");
            return;
        }

        Long newId = remoteDB.ensureUser("admin", adminHash, "admin");
        System.out.println("[BOOTSTRAP] Remote admin created id=" + newId);

        remoteDB.logEvent(
                nowLocalTs(),
                newId,
                "admin",
                "BOOTSTRAP_ADMIN_CREATED",
                "INFO",
                "user",
                newId,
                "Default admin created on remote during app startup",
                null
        );
    }
}
