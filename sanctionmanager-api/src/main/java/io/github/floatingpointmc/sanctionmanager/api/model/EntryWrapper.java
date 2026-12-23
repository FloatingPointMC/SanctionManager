package io.github.floatingpointmc.sanctionmanager.api.model;

/**
 * An entry whose delegate can change when a service operation succeeds.
 * Keep the wrapper returned by the factory to read the assigned IDs after
 * {@link io.github.floatingpointmc.sanctionmanager.api.service.EntryService#execute(EntryWrapper)}.
 * Changes made through another wrapper do not automatically refresh this one.
 */
public interface EntryWrapper extends Entry {
    /**
     * Returns the underlying entry at the time of this call.
     * A previously returned entry keeps its original state when the wrapper switches delegates.
     *
     * @return the current entry with any nested Core wrappers removed
     */
    Entry unwrap();
}
