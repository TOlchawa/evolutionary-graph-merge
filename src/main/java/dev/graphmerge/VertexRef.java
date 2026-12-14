package dev.graphmerge;

import java.util.Objects;

/** A vertex qualified by its input graph, so equal values in different graphs remain distinct. */
public record VertexRef<V>(int graphIndex, V vertex) {
    public VertexRef {
        if (graphIndex < 0) {
            throw new IllegalArgumentException("graphIndex must be non-negative");
        }
        Objects.requireNonNull(vertex, "vertex");
    }
}
