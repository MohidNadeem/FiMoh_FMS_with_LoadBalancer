package fmsprojectmohid;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.collections.ObservableList;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Facade / Gateway
 * Controllers NEVER touch DB directly.
 * All DB/SYNC/LOGGING decisions are centralized here.
 */
public class AppService {

    private static AppService instance;

    private LocalDB localDB = LocalDB.getInstance();
    private RemoteDB remoteDB = RemoteDB.getInstance();
    private SyncService sync = SyncService.getInstance();
    private AuditService audit = AuditService.getInstance();
    private MqttGateway mqtt;

    private AppService() {}

    public static synchronized AppService getInstance() {
        if (instance == null) instance = new AppService();
        return instance;
    }

    private synchronized MqttGateway mqtt() throws Exception {
        if (mqtt == null) mqtt = new MqttGateway("mqtt", 1883);
        return mqtt;
    }
    
    public AppService(LocalDB localDB, RemoteDB remoteDB, SyncService sync, AuditService audit, MqttGateway mqtt) {
        this.localDB = localDB;
        this.remoteDB = remoteDB;
        this.sync = sync;
        this.audit = audit;
        this.mqtt = mqtt;
    }


    /* ----------------------------- AUTH ----------------------------- */

    public boolean login(String username, String password) {
        boolean ok = localDB.validateUser(username, password);

        if (ok) {
            audit.info(username, "LOGIN_SUCCESS", "user", null, null, "User logged in", null);
            sync.syncNow(username);
        } else {
            audit.warn(username, "LOGIN_FAILED", "user", null, null, "Invalid credentials", null);
        }
        return ok;
    }

    public void logout(String username) {
        audit.info(username, "LOGOUT", "user", null, null, "User logged out", null);
        sync.syncNow(username);
    }

    /** Register locally first (remote will be ensured during sync). */
    public boolean register(String username, String password, String role) {
        boolean ok = localDB.addUser(username, password, role);
        if (ok) {
            audit.info(username, "REGISTER_SUCCESS", "user", null, null, "User registered", null);
            sync.syncNow(username);
        } else {
            audit.warn(username, "REGISTER_FAILED", "user", null, null, "Registration failed (duplicate?)", null);
        }
        return ok;
    }

    public boolean isAdmin(String username) {
        return localDB.isAdmin(username);
    }

    /* ----------------------------- PASSWORD / ACCOUNT ----------------------------- */

    public boolean updatePassword(String username, String oldPass, String newPass) {
        if (!localDB.validateUser(username, oldPass)) {
            audit.warn(username, "PASSWORD_UPDATE_FAILED", "user", null, null, "Old password incorrect", null);
            return false;
        }

        boolean ok = localDB.updatePassword(username, newPass);
        if (ok) {
            audit.info(username, "PASSWORD_UPDATED", "user", null, null, "Password updated", null);
            sync.syncNow(username);
        } else {
            audit.error(username, "PASSWORD_UPDATE_ERROR", "user", null, null, "Local update failed", null);
        }
        return ok;
    }

    public boolean deleteAccount(String username, String pass) {
        if (!localDB.validateUser(username, pass)) {
            audit.warn(username, "ACCOUNT_DELETE_FAILED", "user", null, null, "Password incorrect", null);
            return false;
        }

        boolean ok = localDB.deleteUser(username);
        if (ok) {
            audit.info(username, "ACCOUNT_DELETED", "user", null, null, "User deleted account", null);
            sync.syncNow(username);
        } else {
            audit.error(username, "ACCOUNT_DELETE_ERROR", "user", null, null, "Local delete failed", null);
        }
        return ok;
    }

    /* ----------------------------- FILES (LOCAL-FIRST) ----------------------------- */

    public void createFile(String name, String content, String user) {
        try {
            localDB.addFile(name, content, user);
            audit.info(user, "FILE_CREATED", "file", null, null, "Created file: " + name, null);

            // 1) Sync metadata first (ensures remote_id exists)
            sync.syncNow(user);

            // 2) Find created file (best effort)
            ObservableList<FileRecord> files = localDB.getMyFiles(user);
            FileRecord created = null;
            for (FileRecord f : files) {
                if (name.equals(f.getFileName())) { created = f; break; }
            }

            // 3) Upload bytes to aggregator (only if remoteId exists)
            if (created != null && created.getRemoteId() != null) {
                Long userId = remoteDB.getUserIdByUsername(user);
                if (userId == null) throw new IllegalStateException("Remote userId not found for " + user);

                String fileBytesB64 = Base64.getEncoder()
                        .encodeToString((content == null ? "" : content).getBytes(StandardCharsets.UTF_8));

                // NEW contract: no userKeyB64
                String resp = mqtt().uploadV2(
                        userId,
                        created.getRemoteId().longValue(),
                        name,
                        fileBytesB64,
                        15000
                );
            }

        } catch (Exception ex) {
            audit.error(user, "FILE_CREATE_ERROR", "file", null, null, "Create failed: " + name, ex.getMessage());
        }
    }

    public ObservableList<FileRecord> getFiles(String username) {
        return localDB.getMyFiles(username);
    }

    public void updateFile(int localId, String content, String user, Integer remoteIdOrNull) {
        try {
            // 1) Local update (offline-first)
            localDB.updateFile(localId, content, user);

            audit.info(user, "FILE_UPDATED", "file", localId, toLong(remoteIdOrNull),
                    "Updated file localId=" + localId, null);

            // 2) Sync metadata/version only
            sync.syncNow(user);

            // 3) Upload bytes to Aggregator (if remoteId resolved)
            Long fileId = toLong(remoteIdOrNull);
            if (fileId == null) {
                FileRecord fr = localDB.getFileById(localId);
                if (fr != null && fr.getRemoteId() != null) fileId = fr.getRemoteId().longValue();
            }
            if (fileId == null) return;

            Long userId = remoteDB.getUserIdByUsername(user);
            if (userId == null) return;

            String fileName = (localDB.getFileById(localId) != null)
                    ? localDB.getFileById(localId).getFileName()
                    : ("file-" + fileId);

            String fileBytesB64 = Base64.getEncoder()
                    .encodeToString((content == null ? "" : content).getBytes(StandardCharsets.UTF_8));

            String resp = mqtt().uploadV2(
                    userId,
                    fileId,
                    fileName,
                    fileBytesB64,
                    15000
            );

        } catch (Exception ex) {
            audit.error(user, "FILE_UPDATE_ERROR", "file", localId, toLong(remoteIdOrNull),
                    "Update failed localId=" + localId, ex.getMessage());
        }
    }

    public void updateFile(FileRecord file, String content, String user) {
        updateFile(file.getId(), content, user, file.getRemoteId());
    }

    public void deleteFile(int localId, String user, Integer remoteIdOrNull) {
        try {
            localDB.deleteFile(localId);
            audit.info(user, "FILE_DELETED", "file", localId, toLong(remoteIdOrNull),
                    "Deleted file localId=" + localId, null);
            sync.syncNow(user);
        } catch (Exception ex) {
            audit.error(user, "FILE_DELETE_ERROR", "file", localId, toLong(remoteIdOrNull),
                    "Delete failed localId=" + localId, ex.getMessage());
        }
    }

    public void deleteFile(FileRecord file, String user) {
        deleteFile(file.getId(), user, file.getRemoteId());
    }

    /* ----------------------------- SHARING FILES ----------------------------- */

    /**
     * Share file (READ/WRITE).
     * If file already uploaded, we should create wrapped DEK entry for target user in file_keys.
     */
    public void shareFile(String actor, FileRecord file, String targetUsername, String permission) {
        Integer remoteId = file.getRemoteId();

        if (remoteId == null) {
            localDB.enqueueShare(-1, targetUsername, permission);
            audit.warn(actor, "SHARE_QUEUED_NO_REMOTE_ID", "share",
                    file.getId(), null, "Queued share: file not synced yet", null);
            return;
        }

        if (!remoteDB.isOnline()) {
            localDB.enqueueShare(remoteId.longValue(), targetUsername, permission);
            audit.info(actor, "SHARE_QUEUED_OFFLINE", "share",
                    file.getId(), remoteId.longValue(),
                    "Queued share to @" + targetUsername + " (" + permission + ")", null);
            return;
        }

        try {
            Long actorId = remoteDB.getUserIdByUsername(actor);
            Long targetId = remoteDB.getUserIdByUsername(targetUsername);

            if (actorId == null) throw new IllegalStateException("actorId not found");
            if (targetId == null) {
                audit.warn(actor, "SHARE_TARGET_NOT_FOUND", "share",
                        file.getId(), remoteId.longValue(), "Target not found: @" + targetUsername, null);
                return;
            }

            boolean ok = remoteDB.grantPermission(remoteId.longValue(), targetId, permission, actorId);
            if (!ok) {
                audit.error(actor, "FILE_SHARE_ERROR", "share",
                        file.getId(), remoteId.longValue(), "Share failed @" + targetUsername, null);
                return;
            }

            // ✅ CRITICAL: Ensure file_keys exists for target (for downloads to work)
            // We unwrap owner's DEK and wrap it for the target using password_hash-derived KEK.
            ensureTargetHasFileKey(remoteId.longValue(), actorId, targetId);

            audit.info(actor, "FILE_SHARED", "share",
                    file.getId(), remoteId.longValue(),
                    "Shared @" + targetUsername + " (" + permission + ")", null);

        } catch (Exception e) {
            audit.error(actor, "FILE_SHARE_ERROR", "share",
                    file.getId(), remoteId.longValue(),
                    "Share failed @" + targetUsername + " err=" + e.getMessage(), null);
        }
    }

    public void revokeShare(String actor, FileRecord file, String targetUsername) {
        Integer remoteId = file.getRemoteId();
        if (remoteId == null) return;

        if (!remoteDB.isOnline()) {
            localDB.enqueueShare(remoteId.longValue(), targetUsername, "REVOKE");
            audit.info(actor, "REVOKE_QUEUED_OFFLINE", "share",
                    file.getId(), remoteId.longValue(), "Queued revoke @" + targetUsername, null);
            return;
        }

        try {
            Long targetId = remoteDB.getUserIdByUsername(targetUsername);
            if (targetId == null) return;

            boolean ok = remoteDB.revokePermission(remoteId.longValue(), targetId);
            if (ok) {
                audit.info(actor, "FILE_SHARE_REVOKED", "share",
                        file.getId(), remoteId.longValue(), "Revoked @" + targetUsername, null);
            } else {
                audit.error(actor, "REVOKE_ERROR", "share",
                        file.getId(), remoteId.longValue(), "Revoke failed @" + targetUsername, null);
            }
        } catch (Exception e) {
            audit.error(actor, "REVOKE_ERROR", "share",
                    file.getId(), remoteId.longValue(), "Revoke failed err=" + e.getMessage(), null);
        }
    }

    /* ----------------------------- ADMIN OPS ----------------------------- */

    public ObservableList<User> getAllUsers() {
        return localDB.getAllUsers();
    }

    public boolean promoteToAdmin(String actor, String username) {
        boolean ok = localDB.updateUserRole(username, "admin");
        if (ok) {
            audit.info(actor, "USER_PROMOTED", "user", null, null, "Promoted @" + username + " to admin", null);
            sync.syncNow(actor);
        }
        return ok;
    }

    public boolean demoteToStandard(String actor, String username) {
        boolean ok = localDB.updateUserRole(username, "standard");
        if (ok) {
            audit.info(actor, "USER_DEMOTED", "user", null, null, "Demoted @" + username + " to standard", null);
            sync.syncNow(actor);
        }
        return ok;
    }

    public boolean adminDeleteUser(String actor, String username) {
        boolean ok = localDB.deleteUser(username);
        if (ok) {
            audit.info(actor, "USER_DELETED_BY_ADMIN", "user", null, null, "Admin deleted @" + username, null);
            sync.syncNow(actor);
        }
        return ok;
    }

    /* ----------------------------- Shared UI helpers ----------------------------- */

    public ObservableList<SharedFileRecord> getSharedFiles(String currentUser) {
        return localDB.getSharedFiles(currentUser);
    }

    /**
     * Load file content from Aggregator when online, fallback to local cached content when offline/error.
     */
    public String loadFileContent(FileRecord file, String username) {
        try {
            Integer rid = file.getRemoteId();
            if (rid == null) return file.getContent();
            if (!remoteDB.isOnline()) return file.getContent();

            Long userId = remoteDB.getUserIdByUsername(username);
            if (userId == null) return file.getContent();
            
            String respJson = mqtt().downloadV2(userId, rid.longValue(), 15000);
            JsonObject obj = JsonParser.parseString(respJson).getAsJsonObject();

            if (!obj.has("status") || !"OK".equalsIgnoreCase(obj.get("status").getAsString())) {
                return file.getContent();
            }

            String fileBytesB64 = obj.get("fileBytesB64").getAsString();
            byte[] bytes = Base64.getDecoder().decode(fileBytesB64);
            String content = new String(bytes, StandardCharsets.UTF_8);

            // hydrate local cache WITHOUT dirty
            localDB.setFileContentFromRemote(file.getId(), content, username, file.getModifiedOn());

            return content;

        } catch (Exception e) {
            e.printStackTrace();
            return file.getContent();
        }
    }

    /**
     * Load shared file content via Aggregator.
     * Key requirement: target user MUST have file_keys entry. shareFile() now ensures that.
     */
    public String loadSharedFileContent(long remoteFileId, String username) {
        try {
            if (!remoteDB.isOnline()) {
                LocalDB.SharedFileCacheRow cached = localDB.getSharedCacheByRemoteId(username, remoteFileId);
                return cached == null ? "" : (cached.content == null ? "" : cached.content);
            }

            Long userId = remoteDB.getUserIdByUsername(username);

            if (userId == null) return "";

            String respJson = mqtt().downloadV2(userId, remoteFileId, 15000);            
            JsonObject obj = JsonParser.parseString(respJson).getAsJsonObject();
            
            if (!obj.has("status") || !"OK".equalsIgnoreCase(obj.get("status").getAsString())) {
                LocalDB.SharedFileCacheRow cached = localDB.getSharedCacheByRemoteId(username, remoteFileId);
                return cached == null ? "" : (cached.content == null ? "" : cached.content);
            }

            String fileBytesB64 = obj.get("fileBytesB64").getAsString();
            byte[] bytes = Base64.getDecoder().decode(fileBytesB64);
            return new String(bytes, StandardCharsets.UTF_8);

        } catch (Exception e) {
            e.printStackTrace();
            LocalDB.SharedFileCacheRow cached = localDB.getSharedCacheByRemoteId(username, remoteFileId);
            return cached == null ? "" : (cached.content == null ? "" : cached.content);
        }
    }

    /* ----------------------------- Helpers ----------------------------- */

    private Long toLong(Integer i) {
        return i == null ? null : i.longValue();
    }

    /**
     * Ensure the newly shared target user can decrypt downloads:
     * - unwrap owner's DEK from file_keys using owner's KEK derived from owner password_hash
     * - wrap it for target user using target password_hash-derived KEK
     * - store into file_keys(file_id,target_user_id,...)
     */
    private void ensureTargetHasFileKey(long fileId, long ownerUserId, long targetUserId) throws Exception {
        // owner must already have a file key (from upload)
        RemoteDB.FileKeyRow ownerFk = remoteDB.getFileKey(fileId, ownerUserId);
        if (ownerFk == null) {
            throw new IllegalStateException("Owner has no file_key row for fileId=" + fileId + " ownerUserId=" + ownerUserId);
        }

        String ownerPassHash = remoteDB.getUserPasswordHashById(ownerUserId);
        String targetPassHash = remoteDB.getUserPasswordHashById(targetUserId);

        if (ownerPassHash == null || ownerPassHash.isBlank()) {
            throw new IllegalStateException("Missing owner password_hash for userId=" + ownerUserId);
        }
        if (targetPassHash == null || targetPassHash.isBlank()) {
            throw new IllegalStateException("Missing target password_hash for userId=" + targetUserId);
        }

        byte[] ownerKek = sha256(ownerPassHash.getBytes(StandardCharsets.UTF_8));
        byte[] targetKek = sha256(targetPassHash.getBytes(StandardCharsets.UTF_8));

        byte[] dek = unwrapAesGcm(
                ownerKek,
                Base64.getDecoder().decode(ownerFk.ivB64),
                Base64.getDecoder().decode(ownerFk.wrappedKeyB64),
                aadForFileKeyWrap(fileId, ownerUserId)
        );

        WrappedKey wk = wrapAesGcm(
                targetKek,
                dek,
                aadForFileKeyWrap(fileId, targetUserId)
        );

        remoteDB.upsertFileKey(fileId, targetUserId, wk.wrappedKeyB64, wk.ivB64, "AES-256-GCM");
    }

    private static byte[] aadForFileKeyWrap(long fileId, long userId) {
        return ("fms:filekey:" + fileId + ":user:" + userId).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] sha256(byte[] in) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return md.digest(in);
    }

    private static class WrappedKey {
        final String wrappedKeyB64;
        final String ivB64;
        WrappedKey(String wrappedKeyB64, String ivB64) {
            this.wrappedKeyB64 = wrappedKeyB64;
            this.ivB64 = ivB64;
        }
    }

    private static WrappedKey wrapAesGcm(byte[] kek32, byte[] plaintext, byte[] aad) throws Exception {
        if (kek32 == null || kek32.length != 32) throw new IllegalArgumentException("KEK must be 32 bytes");
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);

        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(kek32, "AES"), new GCMParameterSpec(128, iv));
        if (aad != null) c.updateAAD(aad);

        byte[] ct = c.doFinal(plaintext);
        return new WrappedKey(
                Base64.getEncoder().encodeToString(ct),
                Base64.getEncoder().encodeToString(iv)
        );
    }

    private static byte[] unwrapAesGcm(byte[] kek32, byte[] iv, byte[] ciphertext, byte[] aad) throws Exception {
        if (kek32 == null || kek32.length != 32) throw new IllegalArgumentException("KEK must be 32 bytes");

        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(kek32, "AES"), new GCMParameterSpec(128, iv));
        if (aad != null) c.updateAAD(aad);

        return c.doFinal(ciphertext);
    }
    
    public boolean saveSharedFile(long remoteFileId,
                              String newContent,
                              String currentUser,
                              int expectedVersion,
                              String permissionHintOrNull) {
        try {
            if (!remoteDB.isOnline()) return false;

            Long uid = remoteDB.getUserIdByUsername(currentUser);
            if (uid == null) return false;

            // Permission check (authoritative)
            RemoteDB.RemoteFileWithPerm rf0 = remoteDB.getFileForUser(remoteFileId, uid);
            if (rf0 == null) return false;

            boolean writable = "OWNER".equalsIgnoreCase(rf0.permission) || "WRITE".equalsIgnoreCase(rf0.permission);
            if (!writable) return false;

            // 1) bump version on MySQL (ACL-aware)
            boolean metaOk = remoteDB.updateFileMetaIfWritable(remoteFileId, uid, expectedVersion);
            if (!metaOk) return false;

            // 2) upload bytes to aggregator
            String fileBytesB64 = java.util.Base64.getEncoder()
                    .encodeToString((newContent == null ? "" : newContent)
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));

            String userKeyB64 = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="; // legacy ignored by aggregator now

            String fileName = (rf0.fileName != null && !rf0.fileName.isBlank()) ? rf0.fileName : ("file-" + remoteFileId);

            String resp = mqtt().upload(uid, remoteFileId, fileName, fileBytesB64, userKeyB64, 15000);

            // 3) refresh metadata + update shared cache with latest content
            RemoteDB.RemoteFileWithPerm rf = remoteDB.getFileForUser(remoteFileId, uid);
            if (rf != null) {
                localDB.cacheSharedFile(
                        currentUser,
                        rf.fileId,
                        rf.fileName,
                        rf.ownerUsername,
                        rf.permission,
                        (newContent == null ? "" : newContent),
                        rf.version,
                        (rf.updatedByUsername == null ? "-" : rf.updatedByUsername),
                        rf.updatedAt
                );
            }

            audit.info(currentUser, "SHARED_FILE_UPDATED", "file",
                    null, remoteFileId, "Updated shared file remoteId=" + remoteFileId, null);

            return true;

        } catch (Exception e) {
            audit.warn(currentUser, "SHARED_FILE_UPDATE_FAILED", "file",
                    null, remoteFileId, "Shared save failed: " + e.getMessage(), null);
            return false;
        }
    }


}
