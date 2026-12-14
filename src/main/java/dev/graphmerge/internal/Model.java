package dev.graphmerge.internal;

import dev.graphmerge.Directedness;
import dev.graphmerge.Edge;
import dev.graphmerge.EdgeRef;
import dev.graphmerge.Graph;
import dev.graphmerge.VertexRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

public final class Model<V, E> {
    private final List<Graph<V, E>> graphs;
    private final List<VertexRef<V>> vertices = new ArrayList<>();
    private final List<EdgeRef<V, E>> edges = new ArrayList<>();
    private final Map<VertexRef<V>, Integer> vertexIndexes = new HashMap<>();
    private final Map<EdgeRef<V, E>, Integer> edgeIndexes = new HashMap<>();

    public Model(List<Graph<V, E>> graphs) {
        this.graphs = List.copyOf(graphs);
        if (graphs.size() < 2) {
            throw new IllegalArgumentException("At least two input graphs are required");
        }
        Directedness directedness = graphs.getFirst().directedness();
        for (int graphIndex = 0; graphIndex < graphs.size(); graphIndex++) {
            Graph<V, E> graph = graphs.get(graphIndex);
            if (graph.directedness() != directedness) {
                throw new IllegalArgumentException("All input graphs must have the same directedness");
            }
            for (V vertex : graph.vertices()) {
                VertexRef<V> ref = new VertexRef<>(graphIndex, vertex);
                vertexIndexes.put(ref, vertices.size());
                vertices.add(ref);
            }
            for (Edge<V, E> edge : graph.edges()) {
                EdgeRef<V, E> ref = new EdgeRef<>(graphIndex, edge);
                edgeIndexes.put(ref, edges.size());
                edges.add(ref);
            }
        }
    }

    public Directedness directedness() {
        return graphs.getFirst().directedness();
    }

    public int vertexCount() { return vertices.size(); }
    public int edgeCount() { return edges.size(); }
    public VertexRef<V> vertex(int index) { return vertices.get(index); }
    public EdgeRef<V, E> edge(int index) { return edges.get(index); }

    public int vertexIndex(int graphIndex, V vertex) {
        Integer index = vertexIndexes.get(new VertexRef<>(graphIndex, vertex));
        if (index == null) throw new IllegalArgumentException("Unknown vertex");
        return index;
    }

    public int edgeIndex(int graphIndex, E edgeId) {
        Integer index = edgeIndexes.get(new EdgeRef<>(graphIndex, graphs.get(graphIndex).edge(edgeId)));
        if (index == null) throw new IllegalArgumentException("Unknown edge");
        return index;
    }

    public OptionalInt findVertex(VertexRef<V> ref) {
        Integer index = vertexIndexes.get(ref);
        return index == null ? OptionalInt.empty() : OptionalInt.of(index);
    }

    public OptionalInt findEdge(EdgeRef<V, E> ref) {
        Integer index = edgeIndexes.get(ref);
        return index == null ? OptionalInt.empty() : OptionalInt.of(index);
    }
}
