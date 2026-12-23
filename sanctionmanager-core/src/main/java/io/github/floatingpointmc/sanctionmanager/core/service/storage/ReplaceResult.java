package io.github.floatingpointmc.sanctionmanager.core.service.storage;

import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Result of atomically inserting a new entry while withdrawing previously active entries.
 */
@Getter
public final class ReplaceResult {
    private final @NotNull Addition addition;
    private final @NotNull List<Long> replacedIds;

    public ReplaceResult(@NotNull Addition addition, @NotNull List<Long> replacedIds) {
        this.addition = addition;
        this.replacedIds = Collections.unmodifiableList(new ArrayList<Long>(replacedIds));
    }
}
