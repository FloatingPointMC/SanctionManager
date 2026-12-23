package io.github.floatingpointmc.sanctionmanager.core.model;

import com.google.gson.JsonObject;
import io.github.floatingpointmc.sanctionmanager.api.model.Entry;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryWrapper;
import lombok.AllArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Date;
import java.util.UUID;

/**
 * Wrapper that delegates to an underlying Entry implementation.
 * <p>
 * This allows the Core to change the underlying implementation (from {@code EntrySnapshot}
 * to {@code EntryPersisted}) while maintaining the same wrapper object identity.
 * </p>
 * <p>
 * All {@link Entry} methods delegate to {@link #entry}, so their results and exceptions are those of the
 * current delegate. The constructor is Lombok-generated and takes the initial delegate.
 * </p>
 */
@AllArgsConstructor
public class EntryWrapperImpl implements EntryWrapper {
    /**
     * The current delegate. This field is public and mutable; the Core replaces it with an
     * {@code EntryPersisted} after the entry is executed.
     */
    public Entry entry;

    /**
     * Reads the global ID from the current delegate.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public long getId() {
        return entry.getId();
    }

    /**
     * Reads the type-relative ID from the current delegate.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public long getRelId() {
        return entry.getRelId();
    }

    /**
     * Reads the registered entry type from the current delegate.
     */
    @Override
    public @NotNull EntryType getType() {
        return entry.getType();
    }

    /**
     * Reads the sanctioned entity from the current delegate.
     */
    @Override
    public @NotNull UUID getTarget() {
        return entry.getTarget();
    }

    /**
     * Reads the issuer of the sanction from the current delegate.
     */
    @Override
    public @NotNull UUID getExecutor() {
        return entry.getExecutor();
    }

    /**
     * Reads the execution timestamp from the current delegate.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public @NotNull Date getExecutingTime() {
        return entry.getExecutingTime();
    }

    /**
     * Reports the sanction reason, or {@code null} if absent.
     */
    @Override
    public @Nullable String getReason() {
        return entry.getReason();
    }

    /**
     * Reports the expiry timestamp, or {@code null} for a permanent sanction.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public @Nullable Date getExpiryTime() {
        return entry.getExpiryTime();
    }

    /**
     * Reports the withdrawing user, or {@code null} if the entry has not been withdrawn.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public @Nullable UUID getWithdrawnBy() {
        return entry.getWithdrawnBy();
    }

    /**
     * Reports the withdrawal reason, or {@code null} if absent.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public @Nullable String getWithdrawalReason() {
        return entry.getWithdrawalReason();
    }

    /**
     * Reports whether the entry has been withdrawn.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public boolean isWithdrawn() {
        return entry.isWithdrawn();
    }

    /**
     * Reports whether the entry has been overridden.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public boolean isOverridden() {
        return entry.isOverridden();
    }

    /**
     * Reports the overriding entry ID, or {@code null} if absent.
     *
     * @throws IllegalStateException if the delegate is still pending
     */
    @Override
    public @Nullable Long getOverriddenBy() {
        return entry.getOverriddenBy();
    }

    /**
     * Reads a copy of the type-specific JSON data from the current delegate.
     *
     * @throws IllegalStateException if the entry has no extra data
     */
    @Override
    public @NotNull JsonObject getData() {
        return entry.getData();
    }

    /**
     * Follows nested {@code EntryWrapperImpl} delegates without making a copy.
     *
     * @return the first delegate that is not an {@code EntryWrapperImpl}
     */
    public Entry unwrap() {
        if (entry instanceof EntryWrapperImpl) {
            return ((EntryWrapperImpl) entry).unwrap();
        }
        return entry;
    }
}
