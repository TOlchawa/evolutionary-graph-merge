package dev.graphmerge;

import java.util.Objects;

/**
 * An input edge. The identifier must be unique within its graph; parallel edges are supported.
 */
public record Edge<V, E>(E id, V source, V target) {
    public Edge {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
    }
}
