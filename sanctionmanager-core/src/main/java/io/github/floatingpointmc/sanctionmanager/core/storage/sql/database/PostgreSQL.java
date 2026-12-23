package io.github.floatingpointmc.sanctionmanager.core.storage.sql.database;

import com.google.gson.JsonObject;
import com.zaxxer.hikari.HikariDataSource;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerCore;
import io.github.floatingpointmc.sanctionmanager.core.service.storage.Addition;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.SQLException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Placeholder for PostgreSQL. Initialization always fails, so this backend cannot store entries.
 */
@RequiredArgsConstructor
public class PostgreSQL implements IDatabase {
    private final @NotNull SanctionManagerCore core;
    private final @NotNull HikariDataSource dataSource;

    /**
     * Rejects initialization until PostgreSQL storage is implemented.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public void initialize() throws SQLException {
        throw new UnsupportedOperationException("PostgreSQL support not implemented yet.");
    }

    /**
     * Returns no counter metadata.
     *
     * @return an empty map
     */
    @Override
    public Map<String, Long> getTypeRelIdCounters() {
        return new HashMap<>();
    }

    /**
     * Ignores counter changes because this backend has no separate counter metadata.
     */
    @Override
    public void updateTypeRelIdCounter(String typeIdentifier, long nextRelId) {
        // No-op
    }

    /**
     * Performs no writes because this backend has no separate counter metadata.
     */
    @Override
    public void persistMetadata() throws SQLException {
        // No-op
    }

    /**
     * Placeholder that performs no insert.
     *
     * @return {@code null} despite the non-null interface contract
     */
    @Override
    public @NotNull Addition insert(@NotNull String typeName, @NotNull UUID target, @NotNull UUID executor, @Nullable String reason, @NotNull Date executingTime, @Nullable Date expiryTime, @Nullable JsonObject data) throws SQLException {
        return null;
    }
}
