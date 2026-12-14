package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;

class GraphTest {
    @Test
    void rejectsDuplicateVertices() {
        assertThrows(IllegalArgumentException.class, () ->
                Graph.directed(List.of("A", "A"), List.of()));
    }

    @Test
    void rejectsUnknownEdgeEndpoints() {
        assertThrows(IllegalArgumentException.class, () ->
                Graph.directed(Set.of("A"), List.of(new Edge<>("e", "A", "B"))));
    }

    @Test
    void rejectsDuplicateEdgeIdsButSupportsParallelEdgesWithDifferentIds() {
        Edge<String, String> first = new Edge<>("e", "A", "B");
        Edge<String, String> duplicate = new Edge<>("e", "B", "A");
        assertThrows(IllegalArgumentException.class, () ->
                Graph.directed(Set.of("A", "B"), List.of(first, duplicate)));

        Graph<String, String> graph = Graph.directed(
                Set.of("A", "B"),
                List.of(first, new Edge<>("other", "A", "B")));
        org.junit.jupiter.api.Assertions.assertEquals(2, graph.edges().size());
    }
}
