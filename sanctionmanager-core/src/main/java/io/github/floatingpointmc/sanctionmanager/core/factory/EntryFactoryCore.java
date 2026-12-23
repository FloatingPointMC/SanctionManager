package io.github.floatingpointmc.sanctionmanager.core.factory;

import com.google.gson.JsonObject;
import io.github.floatingpointmc.sanctionmanager.api.factory.EntryFactory;
import io.github.floatingpointmc.sanctionmanager.api.model.Entry;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryWrapper;
import io.github.floatingpointmc.sanctionmanager.core.SanctionManagerCore;
import io.github.floatingpointmc.sanctionmanager.core.model.EntrySnapshot;
import io.github.floatingpointmc.sanctionmanager.core.model.EntryWrapperImpl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.UUID;

/**
 * Core implementation of EntryFactory.
 * <p>
 * Creates new pending Entry instances wrapped in {@code EntryWrapperImpl} containing {@code EntrySnapshot}.
 * </p>
 */
public class EntryFactoryCore implements EntryFactory {
    private final @NotNull SanctionManagerCore core;

    /**
     * Binds the factory to the Core whose type registry validates new entries.
     *
     * @param core the Core being constructed
     * @throws IllegalStateException if the Core is already initialized
     */
    public EntryFactoryCore(@NotNull SanctionManagerCore core) {
        if (core.isInitialized()) {
            throw new IllegalStateException("SanctionManagerCore is already initialized");
        }
        this.core = core;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The type identifier is trimmed before lookup. The {@code data} object is stored without copying, and
     * {@code target} and {@code executor} are not null-checked.
     * </p>
     */
    @Override
    public @NotNull EntryWrapper create(
            @NotNull String type,
            @NotNull UUID target,
            @NotNull UUID executor,
            @Nullable String reason,
            @Nullable Duration duration,
            @Nullable JsonObject data
    ) {
        type = type.trim();
        if (type.isEmpty()) {
            throw new IllegalArgumentException("type cannot be empty");
        }
        if (!core.getTypeManager().contains(type)) {
            throw new IllegalArgumentException(String.format("type is not registered(type=%s)", type));
        }
        EntryType entryType = core.getTypeManager().getType(type);
        boolean withExtraData = entryType.withExtraData();
        if (withExtraData == (data == null)) {
            throw new IllegalArgumentException(String.format("extra data is not compatible(type=%s, withExtraData=%s, data=%s)", type, withExtraData, data));
        }
        if (duration != null && duration.isNegative()) {
            throw new IllegalArgumentException("duration cannot be negative");
        }

        return new EntryWrapperImpl(new EntrySnapshot(entryType, target, executor, duration, reason, data));
    }

    /**
     * Creates an {@link EntryWrapperImpl} that initially delegates directly to the supplied entry.
     *
     * @param entry the initial delegate
     * @return a new wrapper, even when the delegate is itself a wrapper
     */
    @Override
    public @NotNull EntryWrapper wrap(@NotNull Entry entry) {
        return new EntryWrapperImpl(entry);
    }
}
