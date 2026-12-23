package io.github.floatingpointmc.sanctionmanager.core.storage.sql.database;

import com.google.gson.JsonObject;
import com.zaxxer.hikari.HikariDataSource;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerCore;
import io.github.floatingpointmc.sanctionmanager.core.model.EntryPersisted;
import io.github.floatingpointmc.sanctionmanager.core.service.storage.Addition;
import io.github.floatingpointmc.sanctionmanager.core.util.UUIDUtil;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.*;
import java.util.*;
import java.util.Date;

/**
 * SQLite database implementation for persistent entry storage.
 */
@RequiredArgsConstructor
public class SQLite implements IDatabase {
    private final @NotNull SanctionManagerCore core;
    private final @NotNull HikariDataSource dataSource;
    private volatile Map<String, Long> typeRelIdCounters = new HashMap<>();

    private static final String ENABLE_FOREIGN_KEYS = "PRAGMA foreign_keys = ON";
    private static final String ENABLE_WAL_MODE = "PRAGMA journal_mode = WAL";
    private static final String SET_BUSY_TIMEOUT = "PRAGMA busy_timeout = 5000";

    private static final String CREATE_METADATA_TABLE =
            "CREATE TABLE IF NOT EXISTS sm_metadata (" +
                    "type_id TEXT PRIMARY KEY," +
                    "next_rel_id INTEGER NOT NULL" +
                    ")";

    private static final String CREATE_PARENT_TABLE =
            "CREATE TABLE IF NOT EXISTS sm_parent (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "target BLOB NOT NULL," +
                    "type TEXT NOT NULL" +
                    ")";

    private static final String CREATE_PARENT_INDEX =
            "CREATE INDEX IF NOT EXISTS idx_parent_target ON sm_parent(target)";

    private static final String CREATE_DATA_TABLE =
            "CREATE TABLE IF NOT EXISTS %s (" +
                    "rel_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "parent_id INTEGER NOT NULL UNIQUE," +
                    "executor BLOB NOT NULL," +
                    "expiry_time INTEGER," +
                    "execution_time INTEGER NOT NULL," +
                    "status INTEGER NOT NULL," +
                    "reason TEXT," +
                    "withdrawn_by BLOB," +
                    "withdrawal_reason TEXT," +
                    "withdrawn_time INTEGER," +
                    "overridden_by INTEGER," +
                    "FOREIGN KEY (parent_id) REFERENCES sm_parent(id) ON DELETE CASCADE" +
                    ")";

    private static final String CREATE_DATA_TABLE_EXTRA =
            "CREATE TABLE IF NOT EXISTS %s (" +
                    "rel_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "parent_id INTEGER NOT NULL UNIQUE," +
                    "executor BLOB NOT NULL," +
                    "expiry_time INTEGER," +
                    "execution_time INTEGER NOT NULL," +
                    "status INTEGER NOT NULL," +
                    "reason TEXT," +
                    "withdrawn_by BLOB," +
                    "withdrawal_reason TEXT," +
                    "withdrawn_time INTEGER," +
                    "overridden_by INTEGER," +
                    "extra_data TEXT," +
                    "FOREIGN KEY (parent_id) REFERENCES sm_parent(id) ON DELETE CASCADE" +
                    ")";

    @Override
    public void initialize() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            try (Statement stmt = connection.createStatement()) {
                stmt.execute(ENABLE_FOREIGN_KEYS);
                stmt.execute(ENABLE_WAL_MODE);
                stmt.execute(SET_BUSY_TIMEOUT);
            }

            try (Statement stmt = connection.createStatement()) {
                stmt.execute(CREATE_METADATA_TABLE);
            }

            try (Statement stmt = connection.createStatement()) {
                stmt.execute(CREATE_PARENT_TABLE);
                stmt.execute(CREATE_PARENT_INDEX);
            }

            for (EntryType type : core.getTypeManager().getTypes()) {
                createDataTable(connection, type.getIdentifier());
            }

            loadMetadata(connection);
        }
    }

    private void createDataTable(@NotNull Connection connection, @NotNull String typeId) throws SQLException {
        String tableName = "sm_data_" + typeId;
        String createStmt = core.getTypeManager().getType(typeId).withExtraData()
                ? String.format(CREATE_DATA_TABLE_EXTRA, tableName)
                : String.format(CREATE_DATA_TABLE, tableName);

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createStmt);
        }
        Set<String> columns = new HashSet<String>();
        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (rs.next()) {
                columns.add(rs.getString("name").toLowerCase(Locale.ROOT));
            }
        }
        try (Statement stmt = connection.createStatement()) {
            if (!columns.contains("withdrawn_by")) {
                stmt.execute("ALTER TABLE " + tableName + " ADD COLUMN withdrawn_by BLOB");
            }
            if (!columns.contains("withdrawal_reason")) {
                stmt.execute("ALTER TABLE " + tableName + " ADD COLUMN withdrawal_reason TEXT");
            }
            if (!columns.contains("withdrawn_time")) {
                stmt.execute("ALTER TABLE " + tableName + " ADD COLUMN withdrawn_time INTEGER");
            }
            if (!columns.contains("overridden_by")) {
                stmt.execute("ALTER TABLE " + tableName + " ADD COLUMN overridden_by INTEGER");
            }
        }
    }

    private void loadMetadata(@NotNull Connection connection) throws SQLException {
        typeRelIdCounters = new HashMap<>();
        String query = "SELECT type_id, next_rel_id FROM sm_metadata";
        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery(query)) {
            while (rs.next()) {
                typeRelIdCounters.put(rs.getString("type_id"), rs.getLong("next_rel_id"));
            }
        }
    }

    @Override
    public Map<String, Long> getTypeRelIdCounters() {
        return new HashMap<>(typeRelIdCounters);
    }

    @Override
    public void updateTypeRelIdCounter(String typeIdentifier, long nextRelId) {
        typeRelIdCounters.put(typeIdentifier, nextRelId);
    }

    @Override
    public void persistMetadata() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (Statement stmt = connection.createStatement()) {
                    stmt.execute("DELETE FROM sm_metadata");
                }

                String insert = "INSERT INTO sm_metadata (type_id, next_rel_id) VALUES (?, ?)";
                try (PreparedStatement pstmt = connection.prepareStatement(insert)) {
                    for (Map.Entry<String, Long> entry : typeRelIdCounters.entrySet()) {
                        pstmt.setString(1, entry.getKey());
                        pstmt.setLong(2, entry.getValue());
                        pstmt.addBatch();
                    }
                    pstmt.executeBatch();
                }

                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    /**
     * Inserts the parent row and the type-specific row in one transaction.
     */
    @Override
    public @NotNull Addition insert(@NotNull String typeName, @NotNull UUID target, @NotNull UUID executor, @Nullable String reason, @NotNull Date executingTime, @Nullable Date expiryTime, @Nullable JsonObject data) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String insertParent = "INSERT INTO sm_parent (target, type) VALUES (?, ?)";
                long parentId;
                try (PreparedStatement pstmt = connection.prepareStatement(insertParent, Statement.RETURN_GENERATED_KEYS)) {
                    pstmt.setBytes(1, UUIDUtil.uuidToBytes(target));
                    pstmt.setString(2, typeName);
                    pstmt.executeUpdate();
                    try (ResultSet keys = pstmt.getGeneratedKeys()) {
                        if (keys.next()) {
                            parentId = keys.getLong(1);
                        } else {
                            throw new SQLException("Failed to retrieve generated parent ID");
                        }
                    }
                }

                String dataTableName = "sm_data_" + typeName;
                String insertData = data == null
                        ? "INSERT INTO " + dataTableName + " (parent_id, executor, expiry_time, execution_time, status, reason) VALUES (?, ?, ?, ?, ?, ?)"
                        : "INSERT INTO " + dataTableName + " (parent_id, executor, expiry_time, execution_time, status, reason, extra_data) VALUES (?, ?, ?, ?, ?, ?, ?)";

                long relId;
                try (PreparedStatement pstmt = connection.prepareStatement(insertData, Statement.RETURN_GENERATED_KEYS)) {
                    pstmt.setLong(1, parentId);
                    pstmt.setBytes(2, UUIDUtil.uuidToBytes(executor));
                    pstmt.setObject(3, expiryTime != null ? expiryTime.getTime() : null);
                    pstmt.setLong(4, executingTime.getTime());
                    pstmt.setInt(5, 0);
                    pstmt.setString(6, reason);
                    if (data != null) {
                        pstmt.setString(7, data.toString());
                    }
                    pstmt.executeUpdate();
                    try (ResultSet keys = pstmt.getGeneratedKeys()) {
                        if (keys.next()) {
                            relId = keys.getLong(1);
                        } else {
                            throw new SQLException("Failed to retrieve generated relId");
                        }
                    }
                }

                connection.commit();
                return new Addition(parentId, relId);
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection, e);
                throw e;
            } finally {
                restoreAutoCommitQuietly(connection);
            }
        }
    }

    /**
     * Atomically inserts a new entry and marks all currently active entries of the same target
     * and type as withdrawn within a single transaction.
     */
    public @NotNull io.github.floatingpointmc.sanctionmanager.core.service.storage.ReplaceResult replaceActive(
            @NotNull String typeName,
            @NotNull UUID target,
            @NotNull UUID executor,
            @Nullable String reason,
            @NotNull Date executingTime,
            @Nullable Date expiryTime,
            @Nullable JsonObject data,
            @NotNull UUID withdrawnBy,
            @Nullable String withdrawReason
    ) throws SQLException {
        String dataTableName = "sm_data_" + typeName;
        long nowMs = executingTime.getTime();
        byte[] targetBytes = UUIDUtil.uuidToBytes(target);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Long> activeIds = findActiveParentIds(connection, dataTableName, targetBytes, typeName, nowMs);
                long parentId;
                try (PreparedStatement pstmt = connection.prepareStatement(
                        "INSERT INTO sm_parent (target, type) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    pstmt.setBytes(1, targetBytes);
                    pstmt.setString(2, typeName);
                    pstmt.executeUpdate();
                    try (ResultSet keys = pstmt.getGeneratedKeys()) {
                        if (keys.next()) {
                            parentId = keys.getLong(1);
                        } else {
                            throw new SQLException("Failed to retrieve generated parent ID");
                        }
                    }
                }

                String insertData = data == null
                        ? "INSERT INTO " + dataTableName + " (parent_id, executor, expiry_time, execution_time, status, reason) VALUES (?, ?, ?, ?, ?, ?)"
                        : "INSERT INTO " + dataTableName + " (parent_id, executor, expiry_time, execution_time, status, reason, extra_data) VALUES (?, ?, ?, ?, ?, ?, ?)";
                long relId;
                try (PreparedStatement pstmt = connection.prepareStatement(insertData, Statement.RETURN_GENERATED_KEYS)) {
                    pstmt.setLong(1, parentId);
                    pstmt.setBytes(2, UUIDUtil.uuidToBytes(executor));
                    pstmt.setObject(3, expiryTime != null ? expiryTime.getTime() : null);
                    pstmt.setLong(4, nowMs);
                    pstmt.setInt(5, 0);
                    pstmt.setString(6, reason);
                    if (data != null) {
                        pstmt.setString(7, data.toString());
                    }
                    pstmt.executeUpdate();
                    try (ResultSet keys = pstmt.getGeneratedKeys()) {
                        if (keys.next()) {
                            relId = keys.getLong(1);
                        } else {
                            throw new SQLException("Failed to retrieve generated relId");
                        }
                    }
                }

                if (!activeIds.isEmpty()) {
                    withdrawParentsInTx(connection, dataTableName, activeIds, withdrawnBy, withdrawReason, nowMs);
                }

                connection.commit();
                return new io.github.floatingpointmc.sanctionmanager.core.service.storage.ReplaceResult(
                        new Addition(parentId, relId), activeIds);
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection, e);
                throw e;
            } finally {
                restoreAutoCommitQuietly(connection);
            }
        }
    }

    /**
     * Atomically withdraws all currently active entries for the given target and type.
     */
    public @NotNull List<Long> withdrawAllActive(
            @NotNull UUID target,
            @NotNull String typeName,
            @NotNull Date now,
            @NotNull UUID withdrawnBy,
            @Nullable String withdrawReason
    ) throws SQLException {
        String dataTableName = "sm_data_" + typeName;
        long nowMs = now.getTime();
        byte[] targetBytes = UUIDUtil.uuidToBytes(target);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Long> activeIds = findActiveParentIds(connection, dataTableName, targetBytes, typeName, nowMs);
                if (!activeIds.isEmpty()) {
                    withdrawParentsInTx(connection, dataTableName, activeIds, withdrawnBy, withdrawReason, nowMs);
                }
                connection.commit();
                return activeIds;
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection, e);
                throw e;
            } finally {
                restoreAutoCommitQuietly(connection);
            }
        }
    }

    private List<Long> findActiveParentIds(
            Connection connection, String dataTableName, byte[] targetBytes, String typeName, long nowMs
    ) throws SQLException {
        List<Long> activeIds = new ArrayList<Long>();
        String selectSql = "SELECT sp.id FROM sm_parent sp " +
                "INNER JOIN " + dataTableName + " sd ON sp.id = sd.parent_id " +
                "WHERE sp.target = ? AND sp.type = ? " +
                "AND (sd.status & 3) = 0 " +
                "AND (sd.expiry_time IS NULL OR sd.expiry_time > ?) " +
                "ORDER BY sp.id ASC";
        try (PreparedStatement pstmt = connection.prepareStatement(selectSql)) {
            pstmt.setBytes(1, targetBytes);
            pstmt.setString(2, typeName);
            pstmt.setLong(3, nowMs);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    activeIds.add(rs.getLong(1));
                }
            }
        }
        return activeIds;
    }

    private void withdrawParentsInTx(
            Connection connection, String dataTableName, List<Long> parentIds,
            UUID withdrawnBy, @Nullable String withdrawReason, long withdrawnTimeMs
    ) throws SQLException {
        String updateSql = "UPDATE " + dataTableName +
                " SET status = status | 1, withdrawn_by = ?, withdrawal_reason = ?, withdrawn_time = ? " +
                "WHERE parent_id = ?";
        byte[] withdrawnByBytes = UUIDUtil.uuidToBytes(withdrawnBy);
        try (PreparedStatement pstmt = connection.prepareStatement(updateSql)) {
            for (Long id : parentIds) {
                pstmt.setBytes(1, withdrawnByBytes);
                pstmt.setString(2, withdrawReason);
                pstmt.setLong(3, withdrawnTimeMs);
                pstmt.setLong(4, id);
                pstmt.addBatch();
            }
            pstmt.executeBatch();
        }
    }

    private static void rollbackQuietly(Connection connection, Throwable primary) {
        try {
            connection.rollback();
        } catch (SQLException rollbackEx) {
            primary.addSuppressed(rollbackEx);
        }
    }

    private static void restoreAutoCommitQuietly(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
            // Connection will be discarded/validated by the pool if unusable.
        }
    }

    /**
     * Looks up a sanction by its global ID.
     *
     * @param id the parent row ID
     * @return the entry, or an empty optional if the ID is absent
     * @throws SQLException if the entry cannot be read
     */
    public Optional<EntryPersisted> getEntryById(long id) throws SQLException {
        String query = "SELECT sp.id, sp.target, sp.type FROM sm_parent sp WHERE sp.id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement pstmt = connection.prepareStatement(query)) {
            pstmt.setLong(1, id);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(buildEntry(rs, connection));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Lists sanctions issued to a target, regardless of state.
     *
     * @param target the sanctioned entity
     * @return matching entries in ascending global ID order
     * @throws SQLException if the entries cannot be read
     */
    public List<EntryPersisted> queryByTarget(@NotNull UUID target) throws SQLException {
        List<EntryPersisted> results = new ArrayList<>();
        String query = "SELECT sp.id, sp.target, sp.type FROM sm_parent sp WHERE sp.target = ? ORDER BY sp.id ASC";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement pstmt = connection.prepareStatement(query)) {
            pstmt.setBytes(1, UUIDUtil.uuidToBytes(target));
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    results.add(buildEntry(rs, connection));
                }
            }
        }
        return results;
    }

    /**
     * Looks up a sanction in the data table for the given type.
     *
     * @param typeId the registered type identifier
     * @param relId the identifier within that type
     * @return matching entries, or an empty list if the ID is absent
     * @throws SQLException if the entries cannot be read
     */
    public List<EntryPersisted> queryByTypeAndRelId(@NotNull String typeId, long relId) throws SQLException {
        List<EntryPersisted> results = new ArrayList<>();
        String dataTableName = "sm_data_" + typeId;
        String query = "SELECT sp.id, sp.target, sp.type FROM sm_parent sp " +
                "INNER JOIN " + dataTableName + " sd ON sp.id = sd.parent_id " +
                "WHERE sd.rel_id = ? ORDER BY sp.id";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement pstmt = connection.prepareStatement(query)) {
            pstmt.setLong(1, relId);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    results.add(buildEntry(rs, connection));
                }
            }
        }
        return results;
    }

    /**
     * Loads all sanctions, including withdrawn and expired entries.
     *
     * @return all entries in ascending global ID order
     * @throws SQLException if the entries cannot be read
     */
    public List<EntryPersisted> queryAll() throws SQLException {
        List<EntryPersisted> results = new ArrayList<>();
        String query = "SELECT sp.id, sp.target, sp.type FROM sm_parent sp ORDER BY sp.id ASC";
        try (Connection connection = dataSource.getConnection();
             Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery(query)) {
            while (rs.next()) {
                results.add(buildEntry(rs, connection));
            }
        }
        return results;
    }

    public Optional<EntryPersisted> queryLatestActive(
            @NotNull UUID target, @NotNull Collection<String> typeIds, @NotNull Date now
    ) throws SQLException {
        EntryPersisted best = null;
        byte[] targetBytes = UUIDUtil.uuidToBytes(target);
        long nowMs = now.getTime();
        try (Connection connection = dataSource.getConnection()) {
            for (String typeId : typeIds) {
                EntryType type = core.getTypeManager().getType(typeId);
                if (type == null) continue;
                String dataTableName = "sm_data_" + typeId;
                String query = "SELECT sp.id, sd.rel_id, sd.executor, sd.expiry_time, sd.execution_time, " +
                        "sd.status, sd.reason, sd.withdrawn_by, sd.withdrawal_reason, sd.withdrawn_time, sd.overridden_by" +
                        (type.withExtraData() ? ", sd.extra_data" : "") +
                        " FROM sm_parent sp INNER JOIN " + dataTableName + " sd ON sp.id = sd.parent_id " +
                        "WHERE sp.target = ? AND sp.type = ? " +
                        "AND (sd.status & 3) = 0 " +
                        "AND (sd.expiry_time IS NULL OR sd.expiry_time > ?) " +
                        "ORDER BY sd.execution_time DESC, sp.id DESC LIMIT 1";
                try (PreparedStatement pstmt = connection.prepareStatement(query)) {
                    pstmt.setBytes(1, targetBytes);
                    pstmt.setString(2, typeId);
                    pstmt.setLong(3, nowMs);
                    try (ResultSet rs = pstmt.executeQuery()) {
                        if (rs.next()) {
                            EntryPersisted candidate = resultSetToEntry(rs.getLong("id"), target, typeId, rs);
                            if (best == null
                                    || candidate.getExecutingTime().after(best.getExecutingTime())
                                    || (candidate.getExecutingTime().equals(best.getExecutingTime())
                                    && candidate.getId() > best.getId())) {
                                best = candidate;
                            }
                        }
                    }
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Persists the withdrawal state, withdrawal metadata, override flag, and overriding entry ID.
     */
    public void updateEntry(@NotNull String typeId, long parentId, @Nullable UUID withdrawnBy,
                           @Nullable String withdrawalReason, boolean overridden,
                           @Nullable Long overriddenBy) throws SQLException {
        String dataTableName = "sm_data_" + typeId;
        String query = "UPDATE " + dataTableName +
                " SET status = ?, withdrawn_by = ?, withdrawal_reason = ?, withdrawn_time = ?, overridden_by = ? " +
                "WHERE parent_id = ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement pstmt = connection.prepareStatement(query)) {
            int status = 0;
            if (withdrawnBy != null) status |= 1;
            if (overridden) status |= 2;

            pstmt.setInt(1, status);
            if (withdrawnBy != null) {
                pstmt.setBytes(2, UUIDUtil.uuidToBytes(withdrawnBy));
                pstmt.setString(3, withdrawalReason);
                pstmt.setLong(4, System.currentTimeMillis());
            } else {
                pstmt.setNull(2, Types.BLOB);
                pstmt.setNull(3, Types.VARCHAR);
                pstmt.setNull(4, Types.INTEGER);
            }
            if (overriddenBy != null) {
                pstmt.setLong(5, overriddenBy);
            } else {
                pstmt.setNull(5, Types.INTEGER);
            }
            pstmt.setLong(6, parentId);
            pstmt.executeUpdate();
        }
    }

    /**
     * Deletes the parent row for a sanction. A missing ID has no effect.
     *
     * @param id the global entry ID
     * @throws SQLException if the deletion fails
     */
    public void deleteEntry(long id) throws SQLException {
        String query = "DELETE FROM sm_parent WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement pstmt = connection.prepareStatement(query)) {
            pstmt.setLong(1, id);
            pstmt.executeUpdate();
        }
    }

    /**
     * Builds EntryPersisted from parent table result set.
     */
    private EntryPersisted buildEntry(@NotNull ResultSet parentRs, @NotNull Connection connection) throws SQLException {
        long id = parentRs.getLong("id");
        UUID target = UUIDUtil.bytesToUuid(parentRs.getBytes("target"));
        String typeId = parentRs.getString("type");

        String dataTableName = "sm_data_" + typeId;
        String dataQuery = "SELECT rel_id, executor, expiry_time, execution_time, status, reason, " +
                "withdrawn_by, withdrawal_reason, withdrawn_time, overridden_by" +
                (core.getTypeManager().getType(typeId).withExtraData() ? ", extra_data" : "") +
                " FROM " + dataTableName + " WHERE parent_id = ? LIMIT 1";

        try (PreparedStatement pstmt = connection.prepareStatement(dataQuery)) {
            pstmt.setLong(1, id);
            try (ResultSet dataRs = pstmt.executeQuery()) {
                if (dataRs.next()) {
                    return resultSetToEntry(id, target, typeId, dataRs);
                }
            }
        }

        throw new SQLException("Entry " + id + " has no data in type table " + dataTableName);
    }

    /**
     * Converts result set row to EntryPersisted.
     */
    private EntryPersisted resultSetToEntry(long id, @NotNull UUID target, @NotNull String typeId,
                                           @NotNull ResultSet rs) throws SQLException {
        long relId = rs.getLong("rel_id");
        UUID executor = UUIDUtil.bytesToUuid(rs.getBytes("executor"));
        Long expiryTimeMs = rs.getObject("expiry_time") != null ? rs.getLong("expiry_time") : null;
        Long executionTimeMs = rs.getLong("execution_time");
        int status = rs.getInt("status");
        String reason = rs.getString("reason");

        Date expiryTime = expiryTimeMs != null ? new Date(expiryTimeMs) : null;
        Date executionTime = new Date(executionTimeMs);

        JsonObject data = null;
        if (core.getTypeManager().getType(typeId).withExtraData()) {
            String dataStr = rs.getString("extra_data");
            if (dataStr != null) {
                data = com.google.gson.JsonParser.parseString(dataStr).getAsJsonObject();
            }
        }

        boolean isWithdrawn = (status & 1) != 0;
        boolean isOverridden = (status & 2) != 0;
        byte[] withdrawnByBytes = rs.getBytes("withdrawn_by");
        UUID withdrawnBy = withdrawnByBytes != null ? UUIDUtil.bytesToUuid(withdrawnByBytes) : null;
        String withdrawalReason = rs.getString("withdrawal_reason");
        Object overriddenByObj = rs.getObject("overridden_by");
        Long overriddenBy = overriddenByObj != null ? rs.getLong("overridden_by") : null;

        return new EntryPersisted(
                id, relId,
                core.getTypeManager().getType(typeId),
                target, executor,
                expiryTime, executionTime,
                reason, data,
                withdrawnBy,
                withdrawalReason,
                isWithdrawn,
                isOverridden,
                overriddenBy,
                0
        );
    }
}
