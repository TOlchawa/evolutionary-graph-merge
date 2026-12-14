package dev.graphmerge;

import java.util.Objects;

/** An edge qualified by its input graph. */
public record EdgeRef<V, E>(int graphIndex, Edge<V, E> edge) {
    public EdgeRef {
        if (graphIndex < 0) {
            throw new IllegalArgumentException("graphIndex must be non-negative");
        }
        Objects.requireNonNull(edge, "edge");
    }
}
