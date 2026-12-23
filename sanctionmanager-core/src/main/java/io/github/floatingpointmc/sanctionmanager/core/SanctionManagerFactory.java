package io.github.floatingpointmc.sanctionmanager.core;

import io.github.floatingpointmc.sanctionmanager.api.model.EntryType;
import io.github.floatingpointmc.sanctionmanager.core.config.CoreConfig;
import io.github.floatingpointmc.sanctionmanager.core.management.TypeManager;
import io.github.floatingpointmc.sanctionmanager.core.service.CacheService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Configures a single {@link SanctionManagerCore} and its entry types.
 * Call {@link #create(CoreConfig)}, register types, then call {@link #initialize()}.
 * Create a new factory to restart the Core or retry a failed initialization.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class SanctionManagerFactory {
    private final CoreConfig coreConfig;
    private final ArrayList<EntryType> entryTypes = new ArrayList<>();
    private volatile boolean initialized = false;

    /**
     * Creates a factory with no registered types. Services are constructed during {@link #initialize()}.
     *
     * @param config the storage and cache settings for the Core
     * @return a new factory
     * @throws NullPointerException if {@code config} is null
     */
    public static SanctionManagerFactory create(@NotNull CoreConfig config) {
        Objects.requireNonNull(config, "config cannot be null");
        return new SanctionManagerFactory(config);
    }



    /**
     * Replaces the list of entry types to register on {@link #initialize()}.
     *
     * @param types the entry types. Cannot be null and must not contain null or duplicate elements.
     * @return this factory, for chaining
     * @throws IllegalStateException if initialization has already been attempted
     * @throws NullPointerException if {@code types} or any element is null
     * @throws IllegalArgumentException if {@code types} contains duplicates (compared by identifier)
     */
    public SanctionManagerFactory types(EntryType @NotNull ... types) {
        validateTypes(types, Collections.emptyList());
        entryTypes.clear();
        entryTypes.addAll(Arrays.asList(types));
        return this;
    }

    /**
     * Appends entry types to the list of types to register on {@link #initialize()}.
     * <p>
     * Duplicates are only detected within the given array; types added by earlier calls are not
     * compared. If an identifier ends up registered more than once, the last occurrence is used.
     * </p>
     *
     * @param types the entry types to add. Cannot be null and must not contain null or duplicate elements.
     * @return this factory, for chaining
     * @throws IllegalStateException if initialization has already been attempted
     * @throws NullPointerException if {@code types} or any element is null
     * @throws IllegalArgumentException if {@code types} itself contains duplicates (compared by identifier)
     */
    public SanctionManagerFactory addTypes(EntryType @NotNull ... types) {
        validateTypes(types, Collections.emptyList());
        entryTypes.addAll(Arrays.asList(types));
        return this;
    }



    /**
     * Builds the {@link TypeManager}, opens storage and registers the Core with the global API.
     * The first attempt consumes this factory even if initialization fails.
     *
     * @return the initialized Core
     * @throws IllegalStateException if initialization has already been attempted
     * @throws IllegalArgumentException if the storage or {@link CacheService cache} settings are invalid
     * @throws UnsupportedOperationException if the selected database backend is unavailable
     */
    public SanctionManagerCore initialize() {
        synchronized (this) {
            if (initialized) {
                throw new IllegalStateException("SanctionManagerCore is already initialized");
            }
            // Create Core
            initialized = true;
            return new SanctionManagerCore(coreConfig, entryTypes);
        }
    }

    private void validateTypes(
            final EntryType @NotNull [] types,
            final Collection<EntryType> existing
    ) {
        if (initialized) {
            throw new IllegalStateException("SanctionManagerCore is already initialized");
        }
        final HashSet<EntryType> seen = new HashSet<>(existing);

        for (final EntryType type : types) {
            Objects.requireNonNull(type, "Entry type cannot be null");

            if (!seen.add(type)) {
                throw new IllegalArgumentException(
                        "Duplicate entry type: " + type.getIdentifier()
                );
            }
        }
    }
}
