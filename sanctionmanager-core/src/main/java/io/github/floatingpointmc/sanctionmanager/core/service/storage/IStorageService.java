package io.github.floatingpointmc.sanctionmanager.core.service.storage;

import io.github.floatingpointmc.sanctionmanager.core.model.EntryPersisted;
import io.github.floatingpointmc.sanctionmanager.core.model.EntrySnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface for storage layer implementations.
 * <p>
 * Implementations use JDBC or a legacy binary file. Methods may throw {@code IOException} for storage-level errors, and
 * implementations may also throw unchecked exceptions (for example
 * {@link io.github.floatingpointmc.sanctionmanager.core.storage.engine.StorageException}, which extends
 * {@code RuntimeException}, or {@code UnsupportedOperationException}).
 * </p>
 */
public interface IStorageService {
    /**
     * Initializes the storage implementation.
     * <p>
     * This method sets up the persistence layer, such as opening file resources.
     * Implementations report failures with unchecked exceptions.
     * </p>
     */
    void initialize();

    /**
     * Inserts a new sanction into persistent storage.
     *
     * @param entry the pending entry to insert
     * @param executingTime the time the sanction takes effect
     * @param expiryTime the expiration time, or {@code null} for a permanent sanction
     * @return the assigned global and type-relative IDs
     * @throws IOException if the entry cannot be stored
     */
    @NotNull Addition insertRecord(@NotNull EntrySnapshot entry, @NotNull Date executingTime, @Nullable Date expiryTime) throws IOException;

    /**
     * Atomically inserts a new sanction and withdraws all currently active entries of the same
     * target and type.
     *
     * @param entry          the pending entry to insert
     * @param executingTime  the time the sanction takes effect
     * @param expiryTime     the expiration time, or {@code null} for a permanent sanction
     * @param withdrawnBy    the UUID recorded as withdrawing replaced entries
     * @param withdrawReason the reason recorded for replaced entries, or {@code null}
     * @return the assigned IDs for the new entry and the IDs of replaced entries
     * @throws IOException if storage operation fails
     */
    @NotNull ReplaceResult replaceActiveRecords(@NotNull EntrySnapshot entry, @NotNull Date executingTime,
                                                @Nullable Date expiryTime, @NotNull UUID withdrawnBy,
                                                @Nullable String withdrawReason) throws IOException;

    /**
     * Atomically withdraws all currently active entries for the given target and type.
     *
     * @param target         the target UUID
     * @param typeId         the type identifier
     * @param now            the reference timestamp used to determine expiration
     * @param withdrawnBy    the UUID recorded as withdrawing the entries
     * @param withdrawReason the reason recorded for withdrawal, or {@code null}
     * @return the IDs of entries withdrawn
     * @throws IOException if storage operation fails
     */
    @NotNull List<Long> withdrawAllActiveRecords(@NotNull UUID target, @NotNull String typeId, @NotNull Date now,
                                                 @NotNull UUID withdrawnBy, @Nullable String withdrawReason) throws IOException;

    /**
     * Queries the latest active entry for the target across the specified types.
     *
     * @param target  the target UUID
     * @param typeIds the allowed type identifiers
     * @param now     the reference timestamp used to determine expiration
     * @return the latest active entry, if any
     * @throws IOException if storage operation fails
     */
    default @NotNull Optional<EntryPersisted> queryLatestActive(@NotNull UUID target,
                                                                @NotNull java.util.Collection<String> typeIds,
                                                                @NotNull Date now) throws IOException {
        java.util.Set<String> allowed = new java.util.HashSet<String>(typeIds);
        return queryByTarget(target).stream()
                .filter(e -> allowed.contains(e.getType().getIdentifier()))
                .filter(e -> !e.isWithdrawn())
                .filter(e -> !e.isOverridden())
                .filter(e -> e.getExpiryTime() == null || e.getExpiryTime().after(now))
                .max(java.util.Comparator.comparing(EntryPersisted::getExecutingTime)
                        .thenComparingLong(EntryPersisted::getId));
    }

    /**
     * Retrieves an entry by its ID.
     *
     * @param id the entry ID
     * @return an Optional containing the entry if found, or empty if not found
     * @throws IOException if storage operation fails
     */
    Optional<EntryPersisted> getRecord(long id) throws IOException;

    /**
     * Queries all entries for a given target UUID.
     *
     * @param target the target UUID
     * @return a list of matching entries (may be empty)
     * @throws IOException if storage operation fails
     */
    List<EntryPersisted> queryByTarget(UUID target) throws IOException;

    /**
     * Queries entries by type identifier and related ID.
     *
     * @param typeId the type identifier
     * @param relId  the related ID
     * @return a list of matching entries (may be empty)
     * @throws IOException if storage operation fails
     */
    List<EntryPersisted> queryByTypeAndRelId(String typeId, long relId) throws IOException;

    /**
     * Queries all entries in storage.
     * <p>
     * This is an expensive operation and should be used sparingly.
     * </p>
     *
     * @return a list of all entries (may be empty)
     * @throws IOException if storage operation fails
     */
    List<EntryPersisted> queryAll() throws IOException;

    /**
     * Updates an existing entry record in persistent storage.
     *
     * @param entry the entry to update
     * @throws IOException if storage operation fails
     */
    void updateRecord(EntryPersisted entry) throws IOException;

    /**
     * Deletes an entry by its ID.
     *
     * @param id the entry ID to delete
     * @throws IOException if storage operation fails
     */
    void deleteRecord(long id) throws IOException;

    /**
     * Shuts down the storage implementation, releasing all resources.
     *
     * @throws IOException if shutdown fails
     */
    void shutdown() throws IOException;

    /**
     * Gets a copy of the per-type relId counters from persistent storage.
     * <p>
     * This provides the highest relId assigned for each type, allowing the service layer
     * to restore and continue the sequence after a restart.
     * </p>
     *
     * @return a map from type identifier to next relId value
     */
    java.util.Map<String, Long> getTypeRelIdCounters();

    /**
     * Updates the per-type relId counter for a given type.
     *
     * @param typeIdentifier the type identifier
     * @param nextRelId      the next relId value to assign for this type
     */
    void updateTypeRelIdCounter(String typeIdentifier, long nextRelId);

    /**
     * Persists the current metadata (type mappings and relId counters) to disk.
     *
     * @throws IOException if writing the file fails
     */
    void persistMetadata() throws IOException;
}
