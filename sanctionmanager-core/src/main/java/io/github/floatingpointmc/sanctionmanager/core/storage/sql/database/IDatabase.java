package io.github.floatingpointmc.sanctionmanager.core.storage.sql.database;

import com.google.gson.JsonObject;
import io.github.floatingpointmc.sanctionmanager.core.service.storage.Addition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.SQLException;
import java.util.Date;
import java.util.UUID;

/**
 * SQL persistence operations shared by database backends.
 * Initialize the schema before inserting entries or accessing counter metadata.
 */
public interface IDatabase {
    /**
     * Initializes database schema (creates tables if needed, validates structure).
     *
     * @throws SQLException if the database operation fails
     */
    void initialize() throws SQLException;

    /**
     * Retrieves per-type relId counters from the database.
     *
     * @return map of type identifier to next relId value
     */
    java.util.Map<String, Long> getTypeRelIdCounters();

    /**
     * Updates the relId counter for a specific type.
     *
     * @param typeIdentifier the type identifier
     * @param nextRelId the next relId to assign
     */
    void updateTypeRelIdCounter(String typeIdentifier, long nextRelId);

    /**
     * Persists metadata (counters, type mappings) to database.
     *
     * @throws SQLException if the database operation fails
     */
    void persistMetadata() throws SQLException;

    /**
     * Inserts a sanction and assigns its global and type-relative identifiers.
     *
     * @param typeName the registered type identifier used to select the data table
     * @param target the sanctioned entity
     * @param executor the issuer of the sanction
     * @param reason the reason for the sanction, or {@code null}
     * @param executingTime the time the sanction takes effect
     * @param expiryTime the expiration time, or {@code null} for a permanent sanction
     * @param data type-specific JSON data, or {@code null} when absent
     * @return the identifiers assigned to the inserted entry
     * @throws SQLException if the insert fails or the generated keys cannot be read
     */
    @NotNull Addition insert(@NotNull String typeName, @NotNull UUID target, @NotNull UUID executor, @Nullable String reason, @NotNull Date executingTime, @Nullable Date expiryTime, @Nullable JsonObject data) throws SQLException;
}
