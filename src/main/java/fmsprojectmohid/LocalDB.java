package fmsprojectmohid;

import java.sql.*;
import java.util.*;
import java.security.spec.InvalidKeySpecException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Local SQLite DB (offline-first)
 * - Fast UI operations
 * - Caches users/files/sync state/log queue/share cache
 */
public class LocalDB {

    private static final String DB_URL = "jdbc:sqlite:local.db";
    private static LocalDB instance;

    private Connection conn;

    // Password hashing
    private static final int ITERATIONS = 10000;
    private static final int KEY_LENGTH = 256;

    private static final String SALT = "ntu-local-salt";

    private LocalDB() {
        init();
    }

    public static synchronized LocalDB getInstance() {
        if (instance == null) instance = new LocalDB();
        return instance;
    }

    private void init() {
        try {
            conn = DriverManager.getConnection(DB_URL);

            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("PRAGMA foreign_keys=ON");
            } catch (Exception ignored) {}

            initTables();
            ensureDefaultAdminLocal();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /* ===================== TABLES ===================== */

    private void initTables() {

        execute("CREATE TABLE IF NOT EXISTS local_users (" +
                "username TEXT PRIMARY KEY," +
                "password TEXT NOT NULL," +
                "role TEXT NOT NULL DEFAULT 'standard'," +
                "dirty INTEGER DEFAULT 0" +
                ")");

        execute("CREATE TABLE IF NOT EXISTS cached_files (" +
                "local_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "remote_id INTEGER," +
                "owner_username TEXT," +
                "name TEXT," +
                "content TEXT," +
                "version INTEGER DEFAULT 1," +
                "updated_by TEXT," +
                "updated_at TEXT," +
                "is_deleted INTEGER DEFAULT 0," +
                "dirty INTEGER DEFAULT 0" +
                ")");

        execute("CREATE TABLE IF NOT EXISTS sync_queue (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "entity TEXT," +
                "op TEXT," +
                "local_id INTEGER," +
                "created_at TEXT" +
                ")");

        execute("CREATE TABLE IF NOT EXISTS client_meta (" +
                "k TEXT PRIMARY KEY," +
                "v TEXT" +
                ")");

        execute("CREATE TABLE IF NOT EXISTS shared_files_cache (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "remote_file_id INTEGER," +
                "file_name TEXT," +
                "owner_username TEXT," +
                "permission TEXT," +
                "content TEXT," +
                "version INTEGER," +
                "updated_by TEXT," +
                "updated_at TEXT," +
                "shared_to TEXT NOT NULL" +
                ")");
        execute("CREATE INDEX IF NOT EXISTS idx_shared_cache_shared_to ON shared_files_cache(shared_to)");
        execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_shared_cache_file_user ON shared_files_cache(remote_file_id, shared_to)");

        // Local audit/event queue -> pushed to MySQL during sync
        execute("CREATE TABLE IF NOT EXISTS local_event_queue (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "ts TEXT DEFAULT (datetime('now'))," +
                "level TEXT," +
                "actor_username TEXT," +
                "event_type TEXT," +
                "entity_type TEXT," +
                "entity_local_id INTEGER," +
                "entity_remote_id INTEGER," +
                "details TEXT," +
                "meta_json TEXT," +
                "dirty INTEGER DEFAULT 1" +
                ")");
    }

    private void execute(String sql) {
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /* ===================== AUTH / USERS ===================== */

    public boolean addUser(String username, String password, String role) {
        try {
            String hash = hash(password);
            String sql = "INSERT INTO local_users(username,password,role,dirty) VALUES(?,?,?,1)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                ps.setString(2, hash);
                ps.setString(3, role == null ? "standard" : role);
                ps.executeUpdate();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean validateUser(String username, String password) {
        try {
            String sql = "SELECT password FROM local_users WHERE username=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;
                    String dbHash = rs.getString(1);
                    return dbHash != null && dbHash.equals(hash(password));
                }
            }
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isAdmin(String username) {
        try {
            String sql = "SELECT role FROM local_users WHERE username=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() && "admin".equalsIgnoreCase(rs.getString(1));
                }
            }
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean deleteUser(String username) {
        try {
            String sql = "DELETE FROM local_users WHERE username=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            return false;
        }
    }
    
    
    public Set<String> listAllUsernames(){
        Set<String> users = new LinkedHashSet<>();
        String sql = "SELECT username FROM local_users ORDER BY username ASC";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                users.add(rs.getString("username"));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return users;
    }

    // ===================== USER SYNC HELPERS =====================

    /**
     * Returns dirty users that must be pushed to remote.
     * Map contains: username, role, password_hash
     */
    public List<Map<String, Object>> getDirtyUsers() {
        List<Map<String, Object>> list = new ArrayList<>();

        String sql = "SELECT username, role, password AS password_hash FROM local_users WHERE dirty=1 ORDER BY username ASC";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                Map<String, Object> m = new HashMap<>();
                m.put("username", rs.getString("username"));
                m.put("role", rs.getString("role"));
                m.put("password_hash", rs.getString("password_hash"));
                list.add(m);
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    // Mark a user as clean after successful remote sync
    public void markUserClean(String username) {
        String sql = "UPDATE local_users SET dirty=0 WHERE username=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // REQUIRED for AppService
    public boolean updatePassword(String username, String newPassword) {
        try {
            String newHash = hash(newPassword);
            String sql = "UPDATE local_users SET password=?, dirty=1 WHERE username=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, newHash);
                ps.setString(2, username);
                return ps.executeUpdate() > 0;
            }
        } catch (Exception e) {
            return false;
        }
    }

    public ObservableList<User> getAllUsers() {
        ObservableList<User> list = FXCollections.observableArrayList();
        String sql = "SELECT username, role FROM local_users ORDER BY username ASC";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(new User(rs.getString("username"), rs.getString("role")));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public boolean updateUserRole(String username, String role) {
        String sql = "UPDATE local_users SET role=?, dirty=1 WHERE username=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, role);
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public String getPasswordHash(String username) {
        try {
            String sql = "SELECT password FROM local_users WHERE username=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        } catch (SQLException e) {
            return null;
        }
    }

    public String getRole(String username) {
        try {
            String sql = "SELECT role FROM local_users WHERE username=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : "standard";
                }
            }
        } catch (SQLException e) {
            return "standard";
        }
    }

    /* ===================== FILES ===================== */

    public void addFile(String name, String content, String user) {
        addFileReturn(name, content, user);
    }

    public boolean addFileReturn(String name, String content, String user) {
        try {
            String sql = "INSERT INTO cached_files(name,content,owner_username,updated_by,updated_at,dirty,is_deleted,version) " +
                    "VALUES(?,?,?,?,datetime('now'),1,0,1)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name);
                ps.setString(2, content);
                ps.setString(3, user);
                ps.setString(4, user);
                ps.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public ObservableList<FileRecord> getMyFiles(String currentUser) {
        ObservableList<FileRecord> list = FXCollections.observableArrayList();

        String sql =
                "SELECT local_id, remote_id, name, content, updated_by, updated_at " +
                        "FROM cached_files " +
                        "WHERE owner_username = ? AND is_deleted = 0 " +
                        "ORDER BY updated_at DESC";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, currentUser);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    FileRecord fr = new FileRecord(
                            rs.getInt("local_id"),
                            rs.getString("name"),
                            rs.getString("updated_by"),
                            rs.getString("updated_at"),
                            rs.getString("content")
                    );

                    Object rid = rs.getObject("remote_id");
                    if (rid instanceof Number) fr.setRemoteId(((Number) rid).intValue());

                    list.add(fr);
                }
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }

        return list;
    }

    public FileRecord getFileById(int localId) {
        String sql = "SELECT local_id, remote_id, name, content, updated_by, updated_at FROM cached_files WHERE local_id=? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, localId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;

                FileRecord fr = new FileRecord(
                        rs.getInt("local_id"),
                        rs.getString("name"),
                        rs.getString("updated_by"),
                        rs.getString("updated_at"),
                        rs.getString("content")
                );
                Object rid = rs.getObject("remote_id");
                if (rid instanceof Number) fr.setRemoteId(((Number) rid).intValue());
                return fr;
            }
        } catch (SQLException e) {
            return null;
        }
    }

    public boolean updateFileContent(int localId, String content, String user) {
        return updateFile(localId, content, user);
    }

    public boolean updateFile(int localId, String content, String user) {
        try {
            String sql = "UPDATE cached_files SET content=?, updated_by=?, updated_at=datetime('now'), version=version+1, dirty=1 WHERE local_id=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, content);
                ps.setString(2, user);
                ps.setInt(3, localId);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            return false;
        }
    }

    // Soft delete locally (marks dirty so remote will receive delete).
    public void deleteFile(int localId) {
        deleteFileSafe(localId);
    }

    public boolean deleteFileSafe(int localId) {
        try {
            String sql = "UPDATE cached_files SET is_deleted=1, dirty=1, updated_at=datetime('now') WHERE local_id=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, localId);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            return false;
        }
    }

    /* ===================== SYNC HELPERS ===================== */

    public List<Map<String, Object>> getDirtyFiles() {
        List<Map<String, Object>> list = new ArrayList<>();
        String sql =
                "SELECT local_id, remote_id, owner_username, name, content, version, updated_by, updated_at, is_deleted " +
                        "FROM cached_files WHERE dirty=1 ORDER BY local_id ASC";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                Map<String, Object> m = new HashMap<>();
                m.put("local_id", rs.getInt("local_id"));
                m.put("remote_id", rs.getObject("remote_id"));
                m.put("owner_username", rs.getString("owner_username"));
                m.put("name", rs.getString("name"));
                m.put("content", rs.getString("content"));
                m.put("version", rs.getInt("version"));
                m.put("updated_by", rs.getString("updated_by"));
                m.put("updated_at", rs.getString("updated_at"));
                m.put("is_deleted", rs.getInt("is_deleted"));
                list.add(m);
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public void setRemoteIdAndClean(int localId, long remoteId) {
        try {
            String sql = "UPDATE cached_files SET remote_id=?, dirty=0 WHERE local_id=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, remoteId);
                ps.setInt(2, localId);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void markClean(int localId) {
        try {
            String sql = "UPDATE cached_files SET dirty=0 WHERE local_id=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, localId);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public String getMeta(String key) {
        try {
            String sql = "SELECT v FROM client_meta WHERE k=?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, key);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        } catch (SQLException e) {
            return null;
        }
    }

    public void setMeta(String key, String value) {
        try {
            String sql =
                    "INSERT INTO client_meta(k,v) VALUES(?,?) " +
                            "ON CONFLICT(k) DO UPDATE SET v=excluded.v";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, key);
                ps.setString(2, value);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // Upsert remote change into cached_files (pull phase). 
    public void upsertRemoteFile(long remoteId, String ownerUsername, String name, String content,
                                 int version, String updatedBy, String updatedAt, int isDeleted) {
        try {
            boolean hasRealContent = (content != null && !content.isBlank());

            // If content is null/blank, DO NOT overwrite cached_files.content
            String upd =
                    "UPDATE cached_files SET owner_username=?, name=?, " +
                            (hasRealContent ? "content=?," : "") +
                            "version=?, updated_by=?, updated_at=?, is_deleted=?, dirty=0 " +
                            "WHERE remote_id=?";

            try (PreparedStatement ps = conn.prepareStatement(upd)) {
                int i = 1;
                ps.setString(i++, ownerUsername);
                ps.setString(i++, name);

                if (hasRealContent) {
                    ps.setString(i++, content);
                }

                ps.setInt(i++, version);
                ps.setString(i++, updatedBy);
                ps.setString(i++, updatedAt);
                ps.setInt(i++, isDeleted);
                ps.setLong(i++, remoteId);

                int rows = ps.executeUpdate();
                if (rows > 0) return;
            }

            String ins =
                    "INSERT INTO cached_files(remote_id, owner_username, name, content, version, updated_by, updated_at, is_deleted, dirty) " +
                            "VALUES(?,?,?,?,?,?,?,?,0)";

            try (PreparedStatement insPs = conn.prepareStatement(ins)) {
                insPs.setLong(1, remoteId);
                insPs.setString(2, ownerUsername);
                insPs.setString(3, name);
                insPs.setString(4, (content == null ? "" : content));
                insPs.setInt(5, version);
                insPs.setString(6, updatedBy);
                insPs.setString(7, updatedAt);
                insPs.setInt(8, isDeleted);
                insPs.executeUpdate();
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public FileRecord getLocalFileByRemoteId(long remoteId) {
        String sql = "SELECT local_id, remote_id, name, content, updated_by, updated_at FROM cached_files WHERE remote_id=? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, remoteId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;

                FileRecord fr = new FileRecord(
                        rs.getInt("local_id"),
                        rs.getString("name"),
                        rs.getString("updated_by"),
                        rs.getString("updated_at"),
                        rs.getString("content")
                );
                Object rid = rs.getObject("remote_id");
                if (rid instanceof Number) fr.setRemoteId(((Number) rid).intValue());
                return fr;
            }
        } catch (SQLException e) {
            return null;
        }
    }

    /* ===================== SHARING CACHE + QUEUE ===================== */

    /**
     * ✅ FINAL: atomic UPSERT by (remote_file_id, shared_to).
     */
    public void cacheSharedFile(String sharedTo, long remoteFileId, String fileName, String ownerUsername, String permission,
                                String content, int version, String updatedBy, String updatedAt) {
        if (sharedTo == null || sharedTo.isBlank()) {
            throw new IllegalArgumentException("sharedTo is required for shared_files_cache");
        }

        String sql =
                "INSERT INTO shared_files_cache(remote_file_id,file_name,owner_username,permission,content,version,updated_by,updated_at,shared_to) " +
                "VALUES(?,?,?,?,?,?,?,?,?) " +
                "ON CONFLICT(remote_file_id, shared_to) DO UPDATE SET " +
                "file_name=excluded.file_name, " +
                "owner_username=excluded.owner_username, " +
                "permission=excluded.permission, " +
                "content=excluded.content, " +
                "version=excluded.version, " +
                "updated_by=excluded.updated_by, " +
                "updated_at=excluded.updated_at";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, remoteFileId);
            ps.setString(2, fileName);
            ps.setString(3, ownerUsername);
            ps.setString(4, permission);
            ps.setString(5, content == null ? "" : content);
            ps.setInt(6, version);
            ps.setString(7, updatedBy);
            ps.setString(8, updatedAt);
            ps.setString(9, sharedTo);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public ObservableList<SharedFileRecord> getSharedFiles(String sharedTo) {
        ObservableList<SharedFileRecord> list = FXCollections.observableArrayList();

        String sql =
                "SELECT remote_file_id,file_name,owner_username,permission,updated_at " +
                        "FROM shared_files_cache WHERE shared_to=? " +
                        "ORDER BY updated_at DESC";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sharedTo);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new SharedFileRecord(
                            rs.getInt("remote_file_id"),
                            rs.getString("file_name"),
                            rs.getString("owner_username"),
                            rs.getString("permission"),
                            rs.getString("updated_at")
                    ));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    // Offline queue for sharing ops
    public void enqueueShare(long remoteFileId, String targetUsername, String permission) {
        try {
            String payload = permission + "|" + targetUsername + "|" + remoteFileId;
            String sql = "INSERT INTO sync_queue(entity,op,local_id,created_at) VALUES(?,?,?,datetime('now'))";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "SHARE");
                ps.setString(2, payload);
                ps.setInt(3, 0);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public List<String> getQueuedShares() {
        List<String> list = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, op FROM sync_queue WHERE entity='SHARE' ORDER BY id ASC")) {
            while (rs.next()) {
                list.add(rs.getInt("id") + "::" + rs.getString("op"));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public void deleteSyncQueueItem(int id) {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM sync_queue WHERE id=?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /* ===================== LOCAL EVENT QUEUE (AUDIT) ===================== */

    public void queueEvent(String level, String actorUsername, String eventType,
                           String entityType, Integer entityLocalId, Long entityRemoteId,
                           String details, String metaJson) {
        try {
            String sql =
                    "INSERT INTO local_event_queue(level,actor_username,event_type,entity_type,entity_local_id,entity_remote_id,details,meta_json,dirty) " +
                            "VALUES(?,?,?,?,?,?,?,?,1)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, level);
                ps.setString(2, actorUsername);
                ps.setString(3, eventType);
                ps.setString(4, entityType);
                if (entityLocalId == null) ps.setNull(5, Types.INTEGER);
                else ps.setInt(5, entityLocalId);
                if (entityRemoteId == null) ps.setNull(6, Types.INTEGER);
                else ps.setLong(6, entityRemoteId);
                ps.setString(7, details);
                ps.setString(8, metaJson);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static class QueuedEvent {
        public final int id;
        public final String ts;
        public final String level;
        public final String actorUsername;
        public final String eventType;
        public final String entityType;
        public final Integer entityLocalId;
        public final Long entityRemoteId;
        public final String details;
        public final String metaJson;

        public QueuedEvent(int id, String ts, String level, String actorUsername, String eventType, String entityType,
                           Integer entityLocalId, Long entityRemoteId, String details, String metaJson) {
            this.id = id;
            this.ts = ts;
            this.level = level;
            this.actorUsername = actorUsername;
            this.eventType = eventType;
            this.entityType = entityType;
            this.entityLocalId = entityLocalId;
            this.entityRemoteId = entityRemoteId;
            this.details = details;
            this.metaJson = metaJson;
        }
    }

    public List<QueuedEvent> getDirtyQueuedEvents() {
        List<QueuedEvent> list = new ArrayList<>();
        String sql =
                "SELECT id, ts, level, actor_username, event_type, entity_type, entity_local_id, entity_remote_id, details, meta_json " +
                        "FROM local_event_queue WHERE dirty=1 ORDER BY id ASC";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                Integer localId = (Integer) rs.getObject("entity_local_id");
                Long remoteId = null;
                Object ro = rs.getObject("entity_remote_id");
                if (ro instanceof Number) remoteId = ((Number) ro).longValue();

                list.add(new QueuedEvent(
                        rs.getInt("id"),
                        rs.getString("ts"),
                        rs.getString("level"),
                        rs.getString("actor_username"),
                        rs.getString("event_type"),
                        rs.getString("entity_type"),
                        localId,
                        remoteId,
                        rs.getString("details"),
                        rs.getString("meta_json")
                ));
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    public void markQueuedEventPushed(int id) {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE local_event_queue SET dirty=0 WHERE id=?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
    
    public List<AuditLogRow> queryLocalEventLogs(String fromTs, String toTs, String actorUsernameOrNull) {
        List<AuditLogRow> out = new ArrayList<>();

        StringBuilder sql = new StringBuilder(
                "SELECT id, level, actor_username, event_type, entity_type, entity_remote_id, entity_local_id, details, meta_json " +
                "FROM local_event_queue WHERE 1=1 "
        );

        List<Object> params = new ArrayList<>();

        if (fromTs != null && !fromTs.isBlank()) { sql.append(" AND ts >= ? "); params.add(fromTs); }
        if (toTs != null && !toTs.isBlank()) { sql.append(" AND ts <= ? "); params.add(toTs); }


        if (actorUsernameOrNull != null && !actorUsernameOrNull.isBlank()) {
            sql.append(" AND actor_username = ? ");
            params.add(actorUsernameOrNull.trim());
        }

        sql.append(" ORDER BY id DESC LIMIT 5000");

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    String level = rs.getString("level");
                    String actor = rs.getString("actor_username");
                    String eventType = rs.getString("event_type");
                    String entityType = rs.getString("entity_type");

                    // Prefer remote id if present, else local id (for display)
                    Long entityId = null;

                    long er = rs.getLong("entity_remote_id");
                    if (!rs.wasNull()) entityId = er;

                    if (entityId == null) {
                        long el = rs.getLong("entity_local_id");
                        if (!rs.wasNull()) entityId = el;
                    }

                    String details = rs.getString("details");
                    String metaJson = rs.getString("meta_json");
                    String localTsV = rs.getString("ts"); 
                    

                    out.add(new AuditLogRow(
                            id,
                            localTsV,      // localTs
                            null,          // remoteTs not available offline
                            level,
                            actor,
                            eventType,
                            entityType,
                            entityId,
                            details,
                            metaJson,
                            "LOCAL"
                    ));
                }
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }

        return out;
    }



    /* ===================== HASH ===================== */

    private String hash(String password) throws InvalidKeySpecException {
        PBEKeySpec spec = new PBEKeySpec(
                password.toCharArray(),
                SALT.getBytes(StandardCharsets.UTF_8),
                ITERATIONS,
                KEY_LENGTH
        );
        try {
            byte[] out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new InvalidKeySpecException("Hash failed");
        } finally {
            spec.clearPassword();
        }
    }

    public static class SharedFileCacheRow {
        public final int remoteFileId;
        public final String fileName;
        public final String ownerUsername;
        public final String permission;
        public final String content;
        public final int version;
        public final String updatedBy;
        public final String updatedAt;

        public SharedFileCacheRow(int remoteFileId, String fileName, String ownerUsername, String permission,
                                  String content, int version, String updatedBy, String updatedAt) {
            this.remoteFileId = remoteFileId;
            this.fileName = fileName;
            this.ownerUsername = ownerUsername;
            this.permission = permission;
            this.content = content;
            this.version = version;
            this.updatedBy = updatedBy;
            this.updatedAt = updatedAt;
        }
    }

    public SharedFileCacheRow getSharedCacheByRemoteId(String sharedTo, long remoteFileId) {
        String sql =
                "SELECT remote_file_id, file_name, owner_username, permission, content, version, updated_by, updated_at " +
                "FROM shared_files_cache WHERE remote_file_id=? AND shared_to=? LIMIT 1";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, remoteFileId);
            ps.setString(2, sharedTo);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;

                return new SharedFileCacheRow(
                        rs.getInt("remote_file_id"),
                        rs.getString("file_name"),
                        rs.getString("owner_username"),
                        rs.getString("permission"),
                        rs.getString("content"),
                        rs.getInt("version"),
                        rs.getString("updated_by"),
                        rs.getString("updated_at")
                );
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }

    public void ensureDefaultAdminLocal() {
        try {
            ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) AS c FROM local_users");
            int c = rs.next() ? rs.getInt("c") : 0;

            if (c == 0) {
                addUser("admin", "admin", "admin");
                System.out.println("[BOOTSTRAP] Default local admin created (admin/admin)");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // ===================== AGGREGATOR DOWNLOAD APPLY (NEW) =====================

    public Integer getLocalIdByRemoteId(long remoteId) {
        String sql = "SELECT local_id FROM cached_files WHERE remote_id=? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, remoteId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt("local_id");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    // Update cached_files.content using remote_id (after aggregator download).
    public void setFileContentFromRemoteByRemoteId(long remoteId, String content, String updatedBy, String updatedAt) {
        String sql =
                "UPDATE cached_files SET content=?, updated_by=?, updated_at=?, dirty=0 " +
                        "WHERE remote_id=?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, content == null ? "" : content);
            ps.setString(2, updatedBy == null ? "-" : updatedBy);
            ps.setString(3, (updatedAt == null || updatedAt.isBlank()) ? datetimeNow() : updatedAt);
            ps.setLong(4, remoteId);

            int rows = ps.executeUpdate();
            if (rows == 0) {
                System.out.println("[LOCALDB] setFileContentFromRemoteByRemoteId: no row found for remote_id=" + remoteId);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // Update by local_id (kept for backward compatibility).
    public void setFileContentFromRemote(int localId, String content, String updatedBy, String updatedAt) {
        String sql =
                "UPDATE cached_files SET content=?, updated_by=?, updated_at=?, dirty=0 " +
                        "WHERE local_id=?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, content == null ? "" : content);
            ps.setString(2, updatedBy == null ? "-" : updatedBy);
            ps.setString(3, (updatedAt == null || updatedAt.isBlank()) ? datetimeNow() : updatedAt);
            ps.setInt(4, localId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private String datetimeNow() {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT datetime('now') AS ts")) {
            return rs.next() ? rs.getString("ts") : null;
        } catch (SQLException e) {
            return null;
        }
    }
    
    public void clearSharedCacheForUser(String sharedTo) {
        String sql = "DELETE FROM shared_files_cache WHERE shared_to=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sharedTo);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

}
