package dev.graphmerge;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable input or output graph. Vertex values and edge identifiers use equals/hashCode. */
public final class Graph<V, E> {
    private final Directedness directedness;
    private final Set<V> vertices;
    private final Map<E, Edge<V, E>> edgesById;

    public Graph(Directedness directedness, Collection<V> vertices, Collection<Edge<V, E>> edges) {
        this.directedness = Objects.requireNonNull(directedness, "directedness");
        Objects.requireNonNull(vertices, "vertices");
        Objects.requireNonNull(edges, "edges");

        LinkedHashSet<V> vertexSet = new LinkedHashSet<>();
        for (V vertex : vertices) {
            Objects.requireNonNull(vertex, "vertex");
            if (!vertexSet.add(vertex)) {
                throw new IllegalArgumentException("Duplicate vertex: " + vertex);
            }
        }

        LinkedHashMap<E, Edge<V, E>> edgeMap = new LinkedHashMap<>();
        for (Edge<V, E> edge : edges) {
            Objects.requireNonNull(edge, "edge");
            if (!vertexSet.contains(edge.source()) || !vertexSet.contains(edge.target())) {
                throw new IllegalArgumentException("Edge references an unknown vertex: " + edge);
            }
            if (edgeMap.putIfAbsent(edge.id(), edge) != null) {
                throw new IllegalArgumentException("Duplicate edge identifier: " + edge.id());
            }
        }

        this.vertices = Collections.unmodifiableSet(vertexSet);
        this.edgesById = Collections.unmodifiableMap(edgeMap);
    }

    public static <V, E> Graph<V, E> directed(Collection<V> vertices, Collection<Edge<V, E>> edges) {
        return new Graph<>(Directedness.DIRECTED, vertices, edges);
    }

    public static <V, E> Graph<V, E> undirected(Collection<V> vertices, Collection<Edge<V, E>> edges) {
        return new Graph<>(Directedness.UNDIRECTED, vertices, edges);
    }

    public Directedness directedness() {
        return directedness;
    }

    public Set<V> vertices() {
        return vertices;
    }

    public Collection<Edge<V, E>> edges() {
        return edgesById.values();
    }

    public Edge<V, E> edge(E id) {
        Edge<V, E> edge = edgesById.get(id);
        if (edge == null) {
            throw new IllegalArgumentException("Unknown edge identifier: " + id);
        }
        return edge;
    }
}
