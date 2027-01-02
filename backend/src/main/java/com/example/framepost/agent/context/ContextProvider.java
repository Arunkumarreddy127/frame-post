package com.example.framepost.agent.context;

import java.util.Optional;

/** Supplies one block of agent context. Blocks appear in ascending order, stable before volatile. */
public interface ContextProvider {

    int order();

    /** Name used by the feature flag that switches this layer off. Null layers cannot be switched off. */
    default String layer() {
        return null;
    }

    Optional<ContextBlock> provide(ContextRequest request);
}
