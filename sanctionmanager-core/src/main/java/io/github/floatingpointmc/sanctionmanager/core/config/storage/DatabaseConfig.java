package io.github.floatingpointmc.sanctionmanager.core.config.storage;

import io.github.floatingpointmc.sanctionmanager.api.credential.CredentialProvider;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * Connection settings for database storage. The JDBC URL selects the implementation
 * as described by {@link io.github.floatingpointmc.sanctionmanager.core.storage.sql.DatabaseType}.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public final class DatabaseConfig {
    /**
     * JDBC URL for the database connection.
     */
    private final @NotNull String jdbcUrl;
    /** Maximum number of connections in the pool. */
    private final int maximumPoolSize;
    /**
     * Provider for database credentials.
     */
    private final @NotNull CredentialProvider credentialProvider;

    /**
     * Configures the JDBC connection pool created during storage initialization.
     *
     * @param jdbcUrl JDBC URL whose subprotocol identifies the backend
     * @param maximumPoolSize maximum number of connections in the pool, greater than zero
     * @param provider supplies credentials for each new physical connection
     * @return the database settings
     */
    public static @NotNull DatabaseConfig of(@NotNull String jdbcUrl, int maximumPoolSize, @NotNull CredentialProvider provider) {
        return new DatabaseConfig(jdbcUrl, maximumPoolSize, provider);
    }
}