package fmsprojectmohid;

import java.sql.*;
import java.util.*;


public class RemoteDB {

    private static RemoteDB instance;

    // ---------- Connection ----------
    private static final String MYSQL_HOST = "mysql";
    private static final int MYSQL_PORT = 3306;
    private static final String MYSQL_DB = "fms";
    private static final String MYSQL_USER = "fmsuser";
    private static final String MYSQL_PASS = "fmspass";

    private static final String JDBC_URL =
            "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/" + MYSQL_DB +
                    "?useSSL=false" +
                    "&allowPublicKeyRetrieval=true" +
                    "&serverTimezone=UTC" +
                    "&characterEncoding=utf8";

    private Connection conn;

    // ---------- Table names ----------
    private static final String T_USERS = "users";
    private static final String T_FILES = "files";
    private static final String T_ACL = "file_acl";
    private static final String T_LOGS = "event_logs";
    private static final String T_MANIFESTS = "file_manifests";
    private static final String T_CHUNKS = "file_chunks";
    private static final String T_FILE_KEYS = "file_keys";
    private static final String T_FILE_SERVERS = "file_servers";

    private RemoteDB() {
        ensureConnected();
    }

    public static synchronized RemoteDB getInstance() {
        if (instance == null) instance = new RemoteDB();
        return instance;
    }

    private void ensureConnected() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            if (conn != null && !conn.isClosed() && conn.isValid(2)) return;
            conn = DriverManager.getConnection(JDBC_URL, MYSQL_USER, MYSQL_PASS);
        } catch (Exception e) {
            System.out.println("RemoteDB connection error: " + e.getMessage());
            conn = null;
        }
    }

    public boolean isOnline() {
        try {
            ensureConnected();
            return conn != null && !conn.isClosed() && conn.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    // ======================================================================
    // USERS
    // ======================================================================

    public Long getUserIdByUsername(String username) {
        if (!isOnline()) return null;
        String sql = "SELECT id FROM " + T_USERS + " WHERE username = ? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong("id");
            }
        } catch (SQLException ignored) {}
        return null;
    }
    
    public Set<String> listAllUsernames(){
        Set<String> users = new LinkedHashSet<>();
        String sql = "SELECT username FROM " + T_USERS + " ORDER BY username ASC";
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

    public String getUserPasswordHashById(long userId) throws SQLException {
        if (!isOnline()) return null;
        String sql = "SELECT password_hash FROM " + T_USERS + " WHERE id=? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return rs.getString("password_hash");
            }
        }
    }

    public Long ensureUser(String username, String passwordHash, String role) {
        if (!isOnline()) return null;

        Long existing = getUserIdByUsername(username);
        if (existing != null) return existing;

        String sql = "INSERT INTO " + T_USERS + " (username, password_hash, role, created_at) " +
                "VALUES (?, ?, ?, NOW())";

        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.setString(3, role);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
        } catch (SQLException ignored) {}
        return null;
    }

    public boolean updateUserRole(String username, String newRole) {
        if (!isOnline()) return false;

        String sql = "UPDATE " + T_USERS + " SET role = ? WHERE username = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newRole);
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean updatePasswordHash(String username, String newPasswordHash) {
        if (!isOnline()) return false;

        String sql = "UPDATE " + T_USERS + " SET password_hash = ? WHERE username = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newPasswordHash);
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean deleteUser(String username) {
        if (!isOnline()) return false;

        String sql = "DELETE FROM " + T_USERS + " WHERE username = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    // ======================================================================
    // FILES
    // ======================================================================

    public Long createFile(long ownerUserId, String name, String content, Long updatedByUserId) {
        if (!isOnline()) return null;

        String sql = "INSERT INTO " + T_FILES + " (owner_user_id, name, content, version, is_deleted, " +
                "updated_by_user_id, updated_at, created_at) " +
                "VALUES (?, ?, ?, 1, 0, ?, NOW(), NOW())";

        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, ownerUserId);
            ps.setString(2, name);
            ps.setString(3, content == null ? "" : content);

            if (updatedByUserId == null) ps.setNull(4, Types.BIGINT);
            else ps.setLong(4, updatedByUserId);

            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
        } catch (SQLException ignored) {}
        return null;
    }

    /**
     * Ensure row exists for fileId (used by aggregator / sync alignment).
     * If missing, inserts meta-only row with content='' and version=1.
     */
    public void ensureFileRowExists(long fileId, long ownerUserId, String fileName) throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String check = "SELECT id FROM " + T_FILES + " WHERE id=? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(check)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return;
            }
        }

        String ins = "INSERT INTO " + T_FILES +
                " (id, owner_user_id, name, content, version, is_deleted, updated_by_user_id, updated_at, created_at) " +
                "VALUES (?, ?, ?, '', 1, 0, ?, NOW(), NOW())";

        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            ps.setLong(1, fileId);
            ps.setLong(2, ownerUserId);
            ps.setString(3, (fileName == null || fileName.isBlank()) ? ("file-" + fileId) : fileName);
            ps.setLong(4, ownerUserId);
            ps.executeUpdate();
        }
    }

    public Long getOwnerUserId(long fileId) throws SQLException {
        if (!isOnline()) return null;
        String sql = "SELECT owner_user_id FROM " + T_FILES + " WHERE id=? AND is_deleted=0 LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return rs.getLong("owner_user_id");
            }
        }
    }

    public boolean updateFileWithVersionCheck(long fileId, int expectedVersion, String newContent, Long updatedByUserId) {
        if (!isOnline()) return false;

        String sql = "UPDATE " + T_FILES +
                " SET content = ?, version = version + 1, updated_by_user_id = ?, updated_at = NOW() " +
                " WHERE id = ? AND version = ? AND is_deleted = 0";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newContent == null ? "" : newContent);

            if (updatedByUserId == null) ps.setNull(2, Types.BIGINT);
            else ps.setLong(2, updatedByUserId);

            ps.setLong(3, fileId);
            ps.setInt(4, expectedVersion);

            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean softDeleteFile(long fileId, Long updatedByUserId) {
        if (!isOnline()) return false;

        String sql = "UPDATE " + T_FILES +
                " SET is_deleted = 1, updated_by_user_id = ?, updated_at = NOW() " +
                " WHERE id = ? AND is_deleted = 0";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (updatedByUserId == null) ps.setNull(1, Types.BIGINT);
            else ps.setLong(1, updatedByUserId);
            ps.setLong(2, fileId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }


    public Long createFileMetaOnly(long ownerUserId, String name, Long updatedByUserId) {
        if (!isOnline()) return null;

        String sql = "INSERT INTO " + T_FILES + " (owner_user_id, name, content, version, is_deleted, " +
                "updated_by_user_id, updated_at, created_at) " +
                "VALUES (?, ?, '', 1, 0, ?, NOW(), NOW())";

        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, ownerUserId);
            ps.setString(2, name);

            if (updatedByUserId == null) ps.setNull(3, Types.BIGINT);
            else ps.setLong(3, updatedByUserId);

            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
        } catch (SQLException ignored) {}
        return null;
    }

    public boolean updateFileMetaOnlyWithVersionCheck(long fileId, int expectedVersion, Long updatedByUserId) {
        if (!isOnline()) return false;

        String sql = "UPDATE " + T_FILES +
                " SET version = version + 1, updated_by_user_id = ?, updated_at = NOW() " +
                " WHERE id = ? AND version = ? AND is_deleted = 0";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (updatedByUserId == null) ps.setNull(1, Types.BIGINT);
            else ps.setLong(1, updatedByUserId);

            ps.setLong(2, fileId);
            ps.setInt(3, expectedVersion);

            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    // ======================================================================
    // AUTH HELPERS (Aggregator needs these)
    // ======================================================================

    public boolean canReadFile(long fileId, long userId) throws SQLException {
        if (!isOnline()) return false;

        String sql =
                "SELECT 1 " +
                "FROM " + T_FILES + " f " +
                "LEFT JOIN " + T_ACL + " a ON a.file_id=f.id AND a.user_id=? " +
                "WHERE f.id=? AND f.is_deleted=0 AND (f.owner_user_id=? OR a.user_id IS NOT NULL) " +
                "LIMIT 1";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, fileId);
            ps.setLong(3, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean canWriteFile(long fileId, long userId) throws SQLException {
        if (!isOnline()) return false;

        String sql =
                "SELECT 1 " +
                "FROM " + T_FILES + " f " +
                "LEFT JOIN " + T_ACL + " a ON a.file_id=f.id AND a.user_id=? " +
                "WHERE f.id=? AND f.is_deleted=0 AND (f.owner_user_id=? OR a.permission='WRITE') " +
                "LIMIT 1";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, fileId);
            ps.setLong(3, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Owner + all ACL users (READ/WRITE). Used by aggregator to wrap the DEK for everyone.
     */
    public Set<Long> listAuthorizedUserIds(long fileId) throws SQLException {
        if (!isOnline()) return Collections.emptySet();

        Set<Long> out = new HashSet<>();

        // owner
        String qOwner = "SELECT owner_user_id FROM " + T_FILES + " WHERE id=? AND is_deleted=0 LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(qOwner)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) out.add(rs.getLong("owner_user_id"));
            }
        }

        // acl users
        String qAcl = "SELECT user_id FROM " + T_ACL + " WHERE file_id=?";
        try (PreparedStatement ps = conn.prepareStatement(qAcl)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(rs.getLong("user_id"));
            }
        }

        return out;
    }

    // ======================================================================
    // FILE SHARING / ACL
    // ======================================================================

    public boolean grantPermission(long fileId, long targetUserId, String permission, Long grantedByUserId) {
        if (!isOnline()) return false;

        if (!"READ".equals(permission) && !"WRITE".equals(permission)) {
            throw new IllegalArgumentException("permission must be READ or WRITE");
        }

        String upd = "UPDATE " + T_ACL +
                " SET permission = ?, granted_by_user_id = ?, created_at = NOW() " +
                " WHERE file_id = ? AND user_id = ?";

        try (PreparedStatement ps = conn.prepareStatement(upd)) {
            ps.setString(1, permission);
            if (grantedByUserId == null) ps.setNull(2, Types.BIGINT);
            else ps.setLong(2, grantedByUserId);
            ps.setLong(3, fileId);
            ps.setLong(4, targetUserId);

            int rows = ps.executeUpdate();
            if (rows > 0) return true;

        } catch (SQLException ignored) {}

        String ins = "INSERT INTO " + T_ACL +
                " (file_id, user_id, permission, granted_by_user_id, created_at) " +
                " VALUES (?, ?, ?, ?, NOW())";

        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            ps.setLong(1, fileId);
            ps.setLong(2, targetUserId);
            ps.setString(3, permission);
            if (grantedByUserId == null) ps.setNull(4, Types.BIGINT);
            else ps.setLong(4, grantedByUserId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    public boolean revokePermission(long fileId, long targetUserId) {
        if (!isOnline()) return false;

        String sql = "DELETE FROM " + T_ACL + " WHERE file_id = ? AND user_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            ps.setLong(2, targetUserId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            return false;
        }
    }

    // ======================================================================
    // LOGGING EVENTS
    // ======================================================================

    public boolean logEvent(String localTs, Long actorUserId, String actorUsername,
                            String eventType, String level,
                            String entityType, Long entityId,
                            String details, String metaJson) {

        if (!isOnline()) return false;

        String sql =
                "INSERT INTO " + T_LOGS +
                        " (local_ts, remote_ts, level, actor_user_id, actor_username, event_type, entity_type, entity_id, details, meta_json) " +
                        "VALUES (?, NOW(), ?, ?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, localTs);
            ps.setString(2, level);

            if (actorUserId == null) ps.setNull(3, Types.BIGINT);
            else ps.setLong(3, actorUserId);

            ps.setString(4, actorUsername);
            ps.setString(5, eventType);
            ps.setString(6, entityType);

            if (entityId == null) ps.setNull(7, Types.BIGINT);
            else ps.setLong(7, entityId);

            ps.setString(8, details);
            ps.setString(9, metaJson);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    // ======================================================================
    // PULL CHANGES (owned files)
    // ======================================================================

    public static class RemoteFileRow {
        public final long id;
        public final long ownerUserId;
        public final String ownerUsername;
        public final String name;
        public final String content;
        public final int version;
        public final int isDeleted;
        public final String updatedAt;
        public final String updatedByUsername;

        public RemoteFileRow(long id, long ownerUserId, String ownerUsername, String name, String content,
                             int version, int isDeleted, String updatedAt, String updatedByUsername) {
            this.id = id;
            this.ownerUserId = ownerUserId;
            this.ownerUsername = ownerUsername;
            this.name = name;
            this.content = content;
            this.version = version;
            this.isDeleted = isDeleted;
            this.updatedAt = updatedAt;
            this.updatedByUsername = updatedByUsername;
        }
    }

    public List<RemoteFileRow> listFilesChangedSince(long ownerUserId, String lastSyncIso) {
        List<RemoteFileRow> list = new ArrayList<>();
        if (!isOnline()) return list;

        String sql;
        if (lastSyncIso == null) {
            sql = "SELECT f.id, f.owner_user_id, u1.username AS owner_username, f.name, f.content, f.version, f.is_deleted, " +
                    "DATE_FORMAT(f.updated_at,'%Y-%m-%d %H:%i:%s') AS updated_at, u2.username AS updated_by_username " +
                    "FROM " + T_FILES + " f " +
                    "JOIN " + T_USERS + " u1 ON u1.id=f.owner_user_id " +
                    "LEFT JOIN " + T_USERS + " u2 ON u2.id=f.updated_by_user_id " +
                    "WHERE f.owner_user_id=? " +
                    "ORDER BY f.updated_at ASC";
        } else {
            sql = "SELECT f.id, f.owner_user_id, u1.username AS owner_username, f.name, f.content, f.version, f.is_deleted, " +
                    "DATE_FORMAT(f.updated_at,'%Y-%m-%d %H:%i:%s') AS updated_at, u2.username AS updated_by_username " +
                    "FROM " + T_FILES + " f " +
                    "JOIN " + T_USERS + " u1 ON u1.id=f.owner_user_id " +
                    "LEFT JOIN " + T_USERS + " u2 ON u2.id=f.updated_by_user_id " +
                    "WHERE f.owner_user_id=? AND f.updated_at > ? " +
                    "ORDER BY f.updated_at ASC";
        }

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, ownerUserId);
            if (lastSyncIso != null) ps.setString(2, lastSyncIso);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new RemoteFileRow(
                            rs.getLong("id"),
                            rs.getLong("owner_user_id"),
                            rs.getString("owner_username"),
                            rs.getString("name"),
                            rs.getString("content"),
                            rs.getInt("version"),
                            rs.getInt("is_deleted"),
                            rs.getString("updated_at"),
                            rs.getString("updated_by_username")
                    ));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return list;
    }

    // ======================================================================
    // SHARED FILES
    // ======================================================================

    public static class SharedRow {
        public final long fileId;
        public final String fileName;
        public final String ownerUsername;
        public final String permission;
        public final String updatedAt;

        public SharedRow(long fileId, String fileName, String ownerUsername, String permission, String updatedAt) {
            this.fileId = fileId;
            this.fileName = fileName;
            this.ownerUsername = ownerUsername;
            this.permission = permission;
            this.updatedAt = updatedAt;
        }
    }

    public List<SharedRow> listSharedFilesForUser(long userId) {
        List<SharedRow> list = new ArrayList<>();
        if (!isOnline()) return list;

        String sql =
                "SELECT f.id AS file_id, f.name AS file_name, u.username AS owner_username, a.permission, " +
                        "DATE_FORMAT(f.updated_at,'%Y-%m-%d %H:%i:%s') AS updated_at " +
                        "FROM " + T_ACL + " a " +
                        "JOIN " + T_FILES + " f ON f.id = a.file_id " +
                        "JOIN " + T_USERS + " u ON u.id = f.owner_user_id " +
                        "WHERE a.user_id = ? AND f.is_deleted = 0 " +
                        "ORDER BY f.updated_at DESC";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new SharedRow(
                            rs.getLong("file_id"),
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

    public static class RemoteFileWithPerm {
        public final long fileId;
        public final String fileName;
        public final String ownerUsername;
        public final String permission; // OWNER / READ / WRITE
        public final String content;
        public final int version;
        public final String updatedAt;
        public final String updatedByUsername;

        public RemoteFileWithPerm(long fileId, String fileName, String ownerUsername, String permission,
                                  String content, int version, String updatedAt, String updatedByUsername) {
            this.fileId = fileId;
            this.fileName = fileName;
            this.ownerUsername = ownerUsername;
            this.permission = permission;
            this.content = content;
            this.version = version;
            this.updatedAt = updatedAt;
            this.updatedByUsername = updatedByUsername;
        }
    }

    public RemoteFileWithPerm getFileForUser(long fileId, long requesterUserId) {
        if (!isOnline()) return null;

        String sql =
                "SELECT f.id, f.name, f.content, f.version, " +
                        "DATE_FORMAT(f.updated_at,'%Y-%m-%d %H:%i:%s') AS updated_at, " +
                        "u_owner.username AS owner_username, " +
                        "u_upd.username AS updated_by_username, " +
                        "CASE " +
                        "  WHEN f.owner_user_id = ? THEN 'OWNER' " +
                        "  ELSE a.permission " +
                        "END AS effective_perm " +
                        "FROM " + T_FILES + " f " +
                        "JOIN " + T_USERS + " u_owner ON u_owner.id = f.owner_user_id " +
                        "LEFT JOIN " + T_USERS + " u_upd ON u_upd.id = f.updated_by_user_id " +
                        "LEFT JOIN " + T_ACL + " a ON a.file_id = f.id AND a.user_id = ? " +
                        "WHERE f.id = ? AND f.is_deleted = 0 AND (f.owner_user_id = ? OR a.user_id IS NOT NULL) " +
                        "LIMIT 1";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, requesterUserId);
            ps.setLong(2, requesterUserId);
            ps.setLong(3, fileId);
            ps.setLong(4, requesterUserId);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;

                return new RemoteFileWithPerm(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("owner_username"),
                        rs.getString("effective_perm"),
                        rs.getString("content"),
                        rs.getInt("version"),
                        rs.getString("updated_at"),
                        rs.getString("updated_by_username")
                );
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }

    public boolean updateFileIfWritable(long fileId, long requesterUserId, int expectedVersion, String newContent) {
        if (!isOnline()) return false;

        String sql =
                "UPDATE " + T_FILES + " f " +
                        "LEFT JOIN " + T_ACL + " a ON a.file_id = f.id AND a.user_id = ? " +
                        "SET f.content = ?, f.version = f.version + 1, f.updated_by_user_id = ?, f.updated_at = NOW() " +
                        "WHERE f.id = ? AND f.version = ? AND f.is_deleted = 0 " +
                        "AND (f.owner_user_id = ? OR a.permission = 'WRITE')";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, requesterUserId);
            ps.setString(2, newContent == null ? "" : newContent);
            ps.setLong(3, requesterUserId);
            ps.setLong(4, fileId);
            ps.setInt(5, expectedVersion);
            ps.setLong(6, requesterUserId);

            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    // ======================================================================
    // MANIFESTS (Aggregator uses this)
    // ======================================================================

    /**
     * Upsert manifest by file_id.
     * Requires a UNIQUE constraint on file_manifests.file_id (recommended).
     */
    public void upsertManifest(long fileId, int totalChunks, String encAlgo, String encMeta, String checksum) throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String sql =
                "INSERT INTO " + T_MANIFESTS + " (file_id, total_chunks, enc_algo, enc_meta, checksum, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, NOW()) " +
                        "ON DUPLICATE KEY UPDATE " +
                        "total_chunks=VALUES(total_chunks), " +
                        "enc_algo=VALUES(enc_algo), " +
                        "enc_meta=VALUES(enc_meta), " +
                        "checksum=VALUES(checksum), " +
                        "created_at=NOW()";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            ps.setInt(2, totalChunks);
            ps.setString(3, encAlgo);
            ps.setString(4, encMeta);
            ps.setString(5, checksum);
            ps.executeUpdate();
        }
    }

    // ======================================================================
    // FILE KEYS (Aggregator uses this for sharing/download auth)
    // ======================================================================

    public static class FileKeyRow {
        public String wrappedKeyB64;
        public String ivB64;
        public String algo;
    }

    /**
     * Insert or update wrapped key for (file_id, user_id)
     * Requires UNIQUE(file_id, user_id) in file_keys.
     */
    public void upsertFileKey(long fileId, long userId, String wrappedKeyB64, String ivB64, String algo) throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String sql =
                "INSERT INTO " + T_FILE_KEYS + " (file_id, user_id, wrapped_key_b64, wrap_iv_b64, wrap_algo, created_at) " +
                        "VALUES (?,?,?,?,?,NOW()) " +
                        "ON DUPLICATE KEY UPDATE " +
                        "wrapped_key_b64=VALUES(wrapped_key_b64), " +
                        "wrap_iv_b64=VALUES(wrap_iv_b64), " +
                        "wrap_algo=VALUES(wrap_algo), " +
                        "created_at=NOW()";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            ps.setLong(2, userId);
            ps.setString(3, wrappedKeyB64);
            ps.setString(4, ivB64);
            ps.setString(5, algo);
            ps.executeUpdate();
        }
    }

    public FileKeyRow getFileKey(long fileId, long userId) throws SQLException {
        if (!isOnline()) return null;

        String sql =
                "SELECT wrapped_key_b64, wrap_iv_b64, wrap_algo " +
                        "FROM " + T_FILE_KEYS + " WHERE file_id=? AND user_id=? LIMIT 1";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            ps.setLong(2, userId);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                FileKeyRow r = new FileKeyRow();
                r.wrappedKeyB64 = rs.getString("wrapped_key_b64");
                r.ivB64 = rs.getString("wrap_iv_b64");
                r.algo = rs.getString("wrap_algo");
                return r;
            }
        }
    }

    // ======================================================================
    // FILE SERVERS + CHUNKS (Aggregator uses these)
    // ======================================================================

    public static class FileServerRow {
        public long id;
        public String name;
        public String host;
        public int sshPort;
        public String sshUser;
        public String basePath;
        public boolean isActive;
    }

    public static class ChunkRow {
        public long id;
        public long fileId;
        public int chunkIndex;
        public long serverId;
        public String chunkPath;
        public int chunkSize;
        public long crc32;
        public String ivB64;
        public String algo;
    }

    public long upsertFileServer(String name, String host, int sshPort, String sshUser, String basePath, boolean isActive)
            throws SQLException {

        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String sql =
                "INSERT INTO " + T_FILE_SERVERS + "(name, host, ssh_port, ssh_user, base_path, is_active) " +
                        "VALUES(?,?,?,?,?,?) " +
                        "ON DUPLICATE KEY UPDATE host=VALUES(host), ssh_port=VALUES(ssh_port), ssh_user=VALUES(ssh_user), " +
                        "base_path=VALUES(base_path), is_active=VALUES(is_active)";

        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, host);
            ps.setInt(3, sshPort);
            ps.setString(4, sshUser);
            ps.setString(5, basePath);
            ps.setBoolean(6, isActive);
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getLong(1);
            }
        }

        String q = "SELECT id FROM " + T_FILE_SERVERS + " WHERE name=? LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(q)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong("id");
            }
        }
        throw new SQLException("upsertFileServer failed to resolve id for: " + name);
    }

    public List<FileServerRow> listActiveFileServers() throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String sql = "SELECT id, name, host, ssh_port, ssh_user, base_path, is_active " +
                "FROM " + T_FILE_SERVERS + " WHERE is_active=1 ORDER BY id ASC";

        List<FileServerRow> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                FileServerRow r = new FileServerRow();
                r.id = rs.getLong("id");
                r.name = rs.getString("name");
                r.host = rs.getString("host");
                r.sshPort = rs.getInt("ssh_port");
                r.sshUser = rs.getString("ssh_user");
                r.basePath = rs.getString("base_path");
                r.isActive = rs.getBoolean("is_active");
                out.add(r);
            }
        }
        return out;
    }

    public void touchFileServer(long serverId) throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");
        String sql = "UPDATE " + T_FILE_SERVERS + " SET last_seen_at=CURRENT_TIMESTAMP WHERE id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, serverId);
            ps.executeUpdate();
        }
    }

    public void insertFileChunk(long fileId, int chunkIndex, long serverId, String chunkPath,
                                int chunkSize, long crc32, String ivB64, String algo) throws SQLException {

        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String sql =
                "INSERT INTO " + T_CHUNKS + "(file_id, chunk_index, server_id, chunk_path, chunk_size, crc32, iv_b64, algo) " +
                        "VALUES(?,?,?,?,?,?,?,?)";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            ps.setInt(2, chunkIndex);
            ps.setLong(3, serverId);
            ps.setString(4, chunkPath);
            ps.setInt(5, chunkSize);
            ps.setLong(6, crc32);
            ps.setString(7, ivB64);
            ps.setString(8, algo);
            ps.executeUpdate();
        }
    }

    public List<ChunkRow> listChunksForFile(long fileId) throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");

        String sql =
                "SELECT id, file_id, chunk_index, server_id, chunk_path, chunk_size, crc32, iv_b64, algo " +
                        "FROM " + T_CHUNKS + " WHERE file_id=? ORDER BY chunk_index ASC";

        List<ChunkRow> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ChunkRow c = new ChunkRow();
                    c.id = rs.getLong("id");
                    c.fileId = rs.getLong("file_id");
                    c.chunkIndex = rs.getInt("chunk_index");
                    c.serverId = rs.getLong("server_id");
                    c.chunkPath = rs.getString("chunk_path");
                    c.chunkSize = rs.getInt("chunk_size");
                    c.crc32 = rs.getLong("crc32");
                    c.ivB64 = rs.getString("iv_b64");
                    c.algo = rs.getString("algo");
                    out.add(c);
                }
            }
        }
        return out;
    }

    public void deleteChunksForFile(long fileId) throws SQLException {
        if (!isOnline()) throw new SQLException("RemoteDB offline");
        String sql = "DELETE FROM " + T_CHUNKS + " WHERE file_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            ps.executeUpdate();
        }
    }

    // ======================================================================
    // LIST SHARES FOR A FILE (ManageShares UI)
    // ======================================================================

    public static class ShareEntry {
        public final long userId;
        public final String username;
        public final String permission; // READ/WRITE
        public final String createdAt;

        public ShareEntry(long userId, String username, String permission, String createdAt) {
            this.userId = userId;
            this.username = username;
            this.permission = permission;
            this.createdAt = createdAt;
        }
    }

    public List<ShareEntry> listSharesForFile(long fileId) {
        List<ShareEntry> list = new ArrayList<>();
        if (!isOnline()) return list;

        String sql =
                "SELECT u.id AS user_id, u.username, a.permission, " +
                        "DATE_FORMAT(a.created_at,'%Y-%m-%d %H:%i:%s') AS created_at " +
                        "FROM " + T_ACL + " a " +
                        "JOIN " + T_USERS + " u ON u.id = a.user_id " +
                        "WHERE a.file_id = ? " +
                        "ORDER BY u.username ASC";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ShareEntry(
                            rs.getLong("user_id"),
                            rs.getString("username"),
                            rs.getString("permission"),
                            rs.getString("created_at")
                    ));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return list;
    }
    
    
    public boolean updateFileMetaIfWritable(long fileId, long requesterUserId, int expectedVersion) {
        if (!isOnline()) return false;

        String sql =
            "UPDATE " + T_FILES + " f " +
            "LEFT JOIN " + T_ACL + " a ON a.file_id = f.id AND a.user_id = ? " +
            "SET f.version = f.version + 1, f.updated_by_user_id = ?, f.updated_at = NOW() " +
            "WHERE f.id = ? AND f.version = ? AND f.is_deleted = 0 " +
            "AND (f.owner_user_id = ? OR a.permission = 'WRITE')";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, requesterUserId);
            ps.setLong(2, requesterUserId);
            ps.setLong(3, fileId);
            ps.setInt(4, expectedVersion);
            ps.setLong(5, requesterUserId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public List<AuditLogRow> queryEventLogs(String fromTs, String toTs, String actorUsernameOrNull) {
        List<AuditLogRow> out = new ArrayList<>();
        if (!isOnline()) return out;

        StringBuilder sql = new StringBuilder(
                "SELECT id, local_ts, remote_ts, level, actor_username, event_type, entity_type, entity_id, details, meta_json " +
                "FROM " + T_LOGS + " WHERE 1=1 "
        );

        List<Object> params = new ArrayList<>();

        if (fromTs != null && !fromTs.isBlank()) {
            sql.append(" AND local_ts >= ? ");
            params.add(fromTs);
        }
        if (toTs != null && !toTs.isBlank()) {
            sql.append(" AND local_ts <= ? ");
            params.add(toTs);
        }
        if (actorUsernameOrNull != null && !actorUsernameOrNull.isBlank()) {
            sql.append(" AND actor_username = ? ");
            params.add(actorUsernameOrNull.trim());
        }

        sql.append(" ORDER BY id DESC LIMIT 5000");

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                Object p = params.get(i);
                ps.setObject(i + 1, p);
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    String localTsV = rs.getString("local_ts");
                    String remoteTsV = rs.getString("remote_ts");
                    String level = rs.getString("level");
                    String actor = rs.getString("actor_username");
                    String eventType = rs.getString("event_type");
                    String entityType = rs.getString("entity_type");

                    Long entityId = null;
                    long eid = rs.getLong("entity_id");
                    if (!rs.wasNull()) entityId = eid;

                    String details = rs.getString("details");
                    String metaJson = rs.getString("meta_json");

                    out.add(new AuditLogRow(
                            id, localTsV, remoteTsV, level, actor, eventType, entityType,
                            entityId, details, metaJson, "REMOTE"
                    ));
                }
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }

        return out;
    }

}
