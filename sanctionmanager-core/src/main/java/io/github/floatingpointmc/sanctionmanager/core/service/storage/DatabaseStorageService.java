package io.github.floatingpointmc.sanctionmanager.core.service.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerCore;
import io.github.floatingpointmc.sanctionmanager.core.config.storage.DatabaseConfig;
import io.github.floatingpointmc.sanctionmanager.core.model.EntryPersisted;
import io.github.floatingpointmc.sanctionmanager.core.model.EntrySnapshot;
import io.github.floatingpointmc.sanctionmanager.core.storage.sql.DatabaseType;
import io.github.floatingpointmc.sanctionmanager.core.storage.sql.SanctionManagerDataSource;
import io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.IDatabase;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages the JDBC connection pool and delegates storage operations to the backend
 * selected by the JDBC URL. Call {@link #initialize()} before accessing records
 * and {@link #shutdown()} to release the pool.
 */
@RequiredArgsConstructor
public class DatabaseStorageService implements IStorageService {
    private final @NotNull SanctionManagerCore core;
    private final @NotNull DatabaseConfig databaseConfig;
    private @Nullable HikariDataSource dataSource;
    private @Nullable IDatabase database;

    /**
     * Creates the pool and initializes the database schema.
     * If initialization fails, the temporary pool is closed before the failure is propagated.
     *
     * @throws IllegalArgumentException if the database type or pool settings are invalid
     * @throws UnsupportedOperationException if PostgreSQL is selected
     */
    @SneakyThrows
    @Override
    public void initialize() {
        HikariDataSource tempDataSource = null;
        try {
            SanctionManagerDataSource dataSource = new SanctionManagerDataSource(
                    databaseConfig.getJdbcUrl(),
                    databaseConfig.getCredentialProvider()
            );
            DatabaseType type = DatabaseType.parse(databaseConfig.getJdbcUrl());
            HikariConfig config = new HikariConfig();
            config.setDataSource(dataSource);
            config.setPoolName("SanctionManager-HikariCP-" + type);
            config.setMaximumPoolSize(databaseConfig.getMaximumPoolSize());
            config.setConnectionTimeout(3000L);
            config.setValidationTimeout(1000L);
            tempDataSource = new HikariDataSource(config);
            Class<? extends IDatabase> iDatabase = type.getDatabaseClass();
            database = iDatabase.getDeclaredConstructor(SanctionManagerCore.class, HikariDataSource.class).newInstance(core, tempDataSource);
            database.initialize();
            // Only assign to field after successful initialization
            this.dataSource = tempDataSource;
        } catch (Exception e) {
            // CF-03 FIX: Close data source if initialization fails
            if (tempDataSource != null) {
                try {
                    tempDataSource.close();
                } catch (Exception closeEx) {
                    e.addSuppressed(closeEx);
                }
            }
            database = null;
            throw e;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public @NotNull Addition insertRecord(@NotNull EntrySnapshot entry, @NotNull Date executingTime, @Nullable Date expiryTime) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            return database.insert(entry.getType().getIdentifier(), entry.getTarget(), entry.getExecutor(), entry.getReason(), executingTime, expiryTime, entry.getDataInternal());
        } catch (SQLException e) {
            throw new IOException("Failed to insert record", e);
        }
    }

    @Override
    public @NotNull ReplaceResult replaceActiveRecords(@NotNull EntrySnapshot entry, @NotNull Date executingTime,
                                                       @Nullable Date expiryTime, @NotNull UUID withdrawnBy,
                                                       @Nullable String withdrawReason) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).replaceActive(
                        entry.getType().getIdentifier(), entry.getTarget(), entry.getExecutor(),
                        entry.getReason(), executingTime, expiryTime, entry.getDataInternal(),
                        withdrawnBy, withdrawReason);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).replaceActive(
                        entry.getType().getIdentifier(), entry.getTarget(), entry.getExecutor(),
                        entry.getReason(), executingTime, expiryTime, entry.getDataInternal(),
                        withdrawnBy, withdrawReason);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to replace active records", e);
        }
    }

    @Override
    public @NotNull List<Long> withdrawAllActiveRecords(@NotNull UUID target, @NotNull String typeId, @NotNull Date now,
                                                        @NotNull UUID withdrawnBy, @Nullable String withdrawReason) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).withdrawAllActive(
                        target, typeId, now, withdrawnBy, withdrawReason);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).withdrawAllActive(
                        target, typeId, now, withdrawnBy, withdrawReason);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to withdraw active records", e);
        }
    }

    @Override
    public @NotNull Optional<EntryPersisted> queryLatestActive(@NotNull UUID target,
                                                               @NotNull java.util.Collection<String> typeIds,
                                                               @NotNull Date now) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).queryLatestActive(
                        target, typeIds, now);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).queryLatestActive(
                        target, typeIds, now);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to query latest active record", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<EntryPersisted> getRecord(long id) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {

            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).getEntryById(id);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).getEntryById(id);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to retrieve record", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<EntryPersisted> queryByTarget(UUID target) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).queryByTarget(target);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).queryByTarget(target);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to query by target", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<EntryPersisted> queryByTypeAndRelId(String typeId, long relId) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).queryByTypeAndRelId(typeId, relId);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).queryByTypeAndRelId(typeId, relId);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to query by type and relId", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<EntryPersisted> queryAll() throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).queryAll();
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                return ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).queryAll();
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to query all records", e);
        }
    }

    /**
     * Writes the withdrawal and override flags. The current SQL backends leave the extra data,
     * withdrawal details and overriding entry ID unchanged.
     *
     * @param entry the persisted entry whose flags should be stored
     * @throws IOException if the status update fails
     * @throws IllegalStateException if the database has not been initialized
     */
    @Override
    public void updateRecord(EntryPersisted entry) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).updateEntry(
                        entry.getType().getIdentifier(), entry.getId(),
                        entry.getWithdrawnBy(), entry.getWithdrawalReason(),
                        entry.isOverridden(), entry.getOverriddenBy());
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).updateEntry(
                        entry.getType().getIdentifier(), entry.getId(),
                        entry.getWithdrawnBy(), entry.getWithdrawalReason(),
                        entry.isOverridden(), entry.getOverriddenBy());
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to update record", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteRecord(long id) throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) {
                ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.SQLite) database).deleteEntry(id);
            } else if (database instanceof io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) {
                ((io.github.floatingpointmc.sanctionmanager.core.storage.sql.database.MySQL) database).deleteEntry(id);
            } else {
                throw new IOException("Unsupported database implementation");
            }
        } catch (SQLException e) {
            throw new IOException("Failed to delete record", e);
        }
    }

    /**
     * {@inheritDoc}
     * <p>
     * Closes the connection pool if initialization succeeded.
     * </p>
     */
    @Override
    public void shutdown() throws IOException {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalStateException if the database has not been initialized
     */
    @Override
    public java.util.Map<String, Long> getTypeRelIdCounters() {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        return database.getTypeRelIdCounters();
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalStateException if the database has not been initialized
     */
    @Override
    public void updateTypeRelIdCounter(String typeIdentifier, long nextRelId) {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        database.updateTypeRelIdCounter(typeIdentifier, nextRelId);
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalStateException if the database has not been initialized
     */
    @Override
    public void persistMetadata() throws IOException {
        if (database == null) {
            throw new IllegalStateException("Database not initialized");
        }
        try {
            database.persistMetadata();
        } catch (SQLException e) {
            throw new IOException("Failed to persist metadata", e);
        }
    }

    /**
     * Returns the database service name used in lifecycle logs.
     */
    @Override
    public String toString() {
        return "DatabaseService";
    }
}
