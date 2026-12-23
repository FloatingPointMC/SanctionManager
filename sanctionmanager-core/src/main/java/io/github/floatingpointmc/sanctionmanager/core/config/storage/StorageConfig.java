package io.github.floatingpointmc.sanctionmanager.core.config.storage;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Selects one persistence backend and holds its settings.
 * The configuration for the unused backend is {@code null}.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public final class StorageConfig {
    /**
     * Whether database storage is enabled.
     */
    private final boolean usingDatabase;
    /**
     * Binary file configuration, non-null if {@code usingDatabase} is {@code false}.
     */
    @Deprecated
    private final @Nullable BinaryFileConfig binaryFileConfig;
    /**
     * Database configuration, non-null if {@code usingDatabase} is {@code true}.
     */
    private final @Nullable DatabaseConfig databaseConfig;

    /**
     * Selects the legacy binary file backend.
     *
     * @param binaryFileConfig file location and page size
     * @return storage settings for the local file
     * @deprecated Use {@link #database(DatabaseConfig)} for new stores.
     */
    @Deprecated
    public static @NotNull StorageConfig local(@NotNull BinaryFileConfig binaryFileConfig) {
        return new StorageConfig(false, binaryFileConfig, null);
    }

    /**
     * Selects JDBC storage.
     *
     * @param databaseConfig connection pool and credential settings
     * @return storage settings for the selected database
     */
    public static @NotNull StorageConfig database(@NotNull DatabaseConfig databaseConfig) {
        return new StorageConfig(true, null, databaseConfig);
    }
}
