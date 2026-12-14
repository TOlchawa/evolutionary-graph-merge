package dev.graphmerge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Complete, immutable result of matching vertices and edges. */
public record MergePlan<V, E>(
        Directedness directedness,
        List<VertexGroup<V>> vertexGroups,
        List<EdgeGroup<V, E>> edgeGroups) {

    public MergePlan {
        Objects.requireNonNull(directedness, "directedness");
        vertexGroups = List.copyOf(vertexGroups);
        edgeGroups = List.copyOf(edgeGroups);

        HashSet<VertexRef<V>> uniqueVertices = new HashSet<>();
        Map<VertexRef<V>, Integer> vertexGroupIndexes = new HashMap<>();
        for (int i = 0; i < vertexGroups.size(); i++) {
            for (VertexRef<V> vertex : vertexGroups.get(i).members()) {
                if (!uniqueVertices.add(vertex)) {
                    throw new IllegalArgumentException("Vertex occurs in more than one group: " + vertex);
                }
                vertexGroupIndexes.put(vertex, i);
            }
        }

        HashSet<EdgeRef<V, E>> uniqueEdges = new HashSet<>();
        for (EdgeGroup<V, E> group : edgeGroups) {
            if (group.endpointA() >= vertexGroups.size() || group.endpointB() >= vertexGroups.size()) {
                throw new IllegalArgumentException("Edge group references an unknown vertex group");
            }
            for (EdgeRef<V, E> edgeRef : group.members()) {
                if (!uniqueEdges.add(edgeRef)) {
                    throw new IllegalArgumentException("Edge occurs in more than one group: " + edgeRef);
                }
                Integer source = vertexGroupIndexes.get(new VertexRef<>(edgeRef.graphIndex(), edgeRef.edge().source()));
                Integer target = vertexGroupIndexes.get(new VertexRef<>(edgeRef.graphIndex(), edgeRef.edge().target()));
                if (source == null || target == null) {
                    throw new IllegalArgumentException("An edge endpoint has no vertex group");
                }
                boolean direct = source == group.endpointA() && target == group.endpointB();
                boolean reversed = directedness == Directedness.UNDIRECTED
                        && source == group.endpointB() && target == group.endpointA();
                if (!direct && !reversed) {
                    throw new IllegalArgumentException("Inconsistent edge and vertex groups: " + edgeRef);
                }
            }
        }
    }

    public int inputVertexCount() {
        return vertexGroups.stream().mapToInt(group -> group.members().size()).sum();
    }

    public int inputEdgeCount() {
        return edgeGroups.stream().mapToInt(group -> group.members().size()).sum();
    }

    /** Materializes a graph; factories decide how grouped values and edge IDs are represented. */
    public Graph<V, E> toGraph(
            Function<VertexGroup<V>, ? extends V> vertexFactory,
            Function<EdgeGroup<V, E>, ? extends E> edgeIdFactory) {
        Objects.requireNonNull(vertexFactory, "vertexFactory");
        Objects.requireNonNull(edgeIdFactory, "edgeIdFactory");

        List<V> vertices = new ArrayList<>(vertexGroups.size());
        for (VertexGroup<V> group : vertexGroups) {
            vertices.add(vertexFactory.apply(group));
        }

        List<Edge<V, E>> edges = new ArrayList<>(edgeGroups.size());
        for (EdgeGroup<V, E> group : edgeGroups) {
            edges.add(new Edge<>(
                    edgeIdFactory.apply(group),
                    vertices.get(group.endpointA()),
                    vertices.get(group.endpointB())));
        }
        return new Graph<>(directedness, vertices, edges);
    }
}
