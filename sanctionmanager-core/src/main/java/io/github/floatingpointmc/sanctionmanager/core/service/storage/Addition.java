package io.github.floatingpointmc.sanctionmanager.core.service.storage;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Identifiers assigned by a successful insert. {@code getId()} identifies the entry
 * across all types. Use {@code getRelId()} together with the entry type for a type-specific lookup.
 */
@RequiredArgsConstructor
@Getter
public class Addition {
    private final long id, relId;
}
