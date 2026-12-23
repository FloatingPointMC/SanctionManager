package io.github.floatingpointmc.sanctionmanager.core.storage.sql;

import io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.IDatabase;
import io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL;
import io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.PostgreSQL;
import io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * Maps a JDBC subprotocol to its database implementation.
 * Recognition of a URL does not guarantee that the backend can be initialized.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum DatabaseType {
    /** MySQL backend. */
    MYSQL("MySQL", MySQL.class),
    /** MariaDB using the MySQL implementation. */
    MARIADB("MariaDB", MySQL.class),
    /** PostgreSQL placeholder. Initialization is unsupported. */
    POSTGRESQL("PostgreSQL", PostgreSQL.class),
    /** SQLite backend. */
    SQLITE("SQLite", SQLite.class);

    private final @NotNull String name;
    @Getter
    private final @NotNull Class<? extends IDatabase> databaseClass;

    /**
     * Reads the subprotocol from a URL of the form {@code jdbc:subprotocol:location}.
     * The location is passed to the JDBC driver separately.
     *
     * @param jdbcUrl the JDBC connection URL
     * @return the backend associated with the subprotocol
     * @throws IllegalArgumentException if the prefix is missing or the subprotocol is unknown
     * @throws IndexOutOfBoundsException if the subprotocol has no terminating colon
     */
    public static @NotNull DatabaseType parse(@NotNull String jdbcUrl) {
        if (!jdbcUrl.startsWith("jdbc:")) {
            throw new IllegalArgumentException("jdbcUrl must start with 'jdbc:'");
        }
        jdbcUrl = jdbcUrl.substring(jdbcUrl.indexOf(':') + 1, jdbcUrl.indexOf(':', 6)).toLowerCase();
        switch (jdbcUrl) {
            case "mysql":
                return MYSQL;
            case "mariadb":
                return MARIADB;
            case "postgresql":
                return POSTGRESQL;
            case "sqlite":
                return SQLITE;
            default:
                throw new IllegalArgumentException("Unknown database type: " + jdbcUrl);
        }
    }

    /**
     * Returns the display name used in connection pool names.
     *
     * @return the database product name
     */
    @Override
    public String toString() {
        return name;
    }
}