package io.github.floatingpointmc.sanctionmanager.api.factory;

import com.google.gson.JsonObject;
import io.github.floatingpointmc.sanctionmanager.api.model.Entry;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.api.model.EntryWrapper;
import io.github.floatingpointmc.sanctionmanager.api.service.EntryService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.UUID;

/**
 * Factory for creating new {@code Entry} instances.
 * <p>
 * Entries created by this factory are managed by the underlying Core implementation
 * and must be persisted via {@link EntryService#execute(EntryWrapper)}.
 * </p>
 * <p>
 * <strong>Lifecycle:</strong> Newly created entries are in a pending state. Key attributes such as
 * ID, relation ID, and executing time are not assigned until the entry is successfully persisted.
 * Attempting to access these before persistence throws {@code IllegalStateException}.
 * </p>
 */
public interface EntryFactory {
    /**
     * Creates a new entry with optional extended data.
     * <p>
     * The entry is not automatically persisted. To persist, call
     * {@link EntryService#execute(EntryWrapper)} with the returned entry.
     * </p>
     *
     * @param type      the entry type identifier (e.g., "ban", "mute"). Cannot be null. Leading and trailing
     *                  whitespace is trimmed; the result must be non-empty and registered with the Core.
     * @param target    the UUID of the target player or entity. Cannot be null.
     * @param executor  the UUID of the player or system issuing the sanction. Cannot be null.
     * @param reason    the reason for the sanction. May be null.
     * @param duration  the duration of the sanction. {@code null} means permanent (never expires).
     *                  {@code Duration.ZERO} means immediate expiration. Negative durations are rejected.
     * @param data      extended data as a JSON object. Must be non-null if and only if the type
     *                  {@linkplain EntryType#withExtraData() supports extended data}.
     *                  The object is not copied at creation time; callers should not modify it afterward.
     *
     * @return a wrapper around a new pending entry
     * @throws NullPointerException if {@code type} is null
     * @throws IllegalArgumentException if type is empty or unregistered, if the presence of {@code data} does not
     *                                  match the type's extended data support, or if duration is negative
     */
    @NotNull EntryWrapper create(
            @NotNull String type,
            @NotNull UUID target,
            @NotNull UUID executor,
            @Nullable String reason,
            @Nullable Duration duration,
            @Nullable JsonObject data
    );

    /**
     * Creates a new entry without extended data.
     * <p>
     * Convenience method; equivalent to
     * {@link #create(String, UUID, UUID, String, Duration, JsonObject)} with {@code data = null}.
     * </p>
     *
     * @param type     the entry type. Cannot be null, must be non-empty and registered with the Core.
     *                 The type must not support extended data.
     * @param target   the UUID of the target player or entity. Cannot be null.
     * @param executor the UUID of the player or system issuing the sanction. Cannot be null.
     * @param reason   the reason for the sanction. May be null.
     * @param duration the duration of the sanction. {@code null} means permanent. {@code Duration.ZERO} means immediate expiration.
     *
     * @return a wrapper around a new pending entry
     * @throws NullPointerException if {@code type} is null
     * @throws IllegalArgumentException if type is empty or unregistered, if the type requires extended data,
     *                                  or if duration is negative
     */
    default @NotNull EntryWrapper create(
            @NotNull String type,
            @NotNull UUID target,
            @NotNull UUID executor,
            @Nullable String reason,
            @Nullable Duration duration
    ) {
        return create(type, target, executor, reason, duration, null);
    }

    /**
     * Creates a wrapper around an existing entry without copying or persisting it.
     * Wrapping a persisted entry preserves its identity and does not make it pending.
     * For a query result that is already wrapped, pass {@link EntryWrapper#unwrap()}
     * to this method to avoid nesting wrappers for update operations.
     *
     * @param entry the entry to use as the initial delegate
     * @return a new wrapper that delegates to the supplied entry
     */
    @NotNull EntryWrapper wrap(@NotNull Entry entry);
}
