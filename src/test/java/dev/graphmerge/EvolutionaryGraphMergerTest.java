package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class EvolutionaryGraphMergerTest {

    @Test
    void unknownValuesAloneDoNotCauseMerges() {
        Graph<String, String> first = Graph.directed(Set.of("A"), List.of());
        Graph<String, String> second = Graph.directed(Set.of("B"), List.of());

        EvolutionResult<String, String> result = merge(
                List.of(first, second),
                nullableVertices((a, b) -> null),
                nullableEdges((a, b) -> -1.0));

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertEquals(0.0, result.bestFitness().total());
        assertEquals(0, result.similarityStatistics().knownResults());
        assertEquals(1, result.similarityStatistics().unknownResults());
    }

    @Test
    void transitiveEvidenceCanBridgeAnUnknownPair() {
        Graph<String, String> a = Graph.directed(Set.of("A"), List.of());
        Graph<String, String> b = Graph.directed(Set.of("B"), List.of());
        Graph<String, String> c = Graph.directed(Set.of("C"), List.of());
        Map<String, Double> evidence = Map.of(
                "0:A|1:B", 0.9,
                "1:B|2:C", 0.9);

        EvolutionResult<String, String> result = merge(
                List.of(a, b, c), vertexMap(evidence), SimilarityFunction.unknown());

        assertEquals(1, result.bestPlan().vertexGroups().size());
        assertEquals(3, result.bestPlan().vertexGroups().getFirst().members().size());
        assertEquals(1.5, result.bestFitness().total(), 1.0e-9);
    }

    @Test
    void certainDifferenceBlocksATransitiveCluster() {
        Graph<String, String> a = Graph.directed(Set.of("A"), List.of());
        Graph<String, String> b = Graph.directed(Set.of("B"), List.of());
        Graph<String, String> c = Graph.directed(Set.of("C"), List.of());
        Map<String, Double> evidence = Map.of(
                "0:A|1:B", 0.9,
                "1:B|2:C", 0.9,
                "0:A|2:C", 0.0);

        EvolutionResult<String, String> result = merge(
                List.of(a, b, c), vertexMap(evidence), SimilarityFunction.unknown());

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertTrue(result.bestPlan().vertexGroups().stream().noneMatch(group ->
                containsVertex(group, 0, "A") && containsVertex(group, 2, "C")));
    }

    @Test
    void directedEdgeMergeRequiresMatchingEndpoints() {
        Graph<String, String> first = Graph.directed(
                Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B")));
        Graph<String, String> second = Graph.directed(
                Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y")));
        Map<String, Double> vertices = Map.of(
                "0:A|1:X", 0.9,
                "0:B|1:Y", 0.9,
                "0:A|1:Y", 0.0,
                "0:B|1:X", 0.0);
        Map<String, Double> edges = Map.of("0:e1|1:e2", 0.95);

        EvolutionResult<String, String> result = merge(
                List.of(first, second), vertexMap(vertices), edgeMap(edges));

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertEquals(1, result.bestPlan().edgeGroups().size());
        assertEquals(2, result.bestPlan().edgeGroups().getFirst().members().size());

        Graph<String, String> merged = result.bestPlan().toGraph(
                group -> group.members().getFirst().vertex(),
                group -> group.members().getFirst().edge().id());
        assertEquals(new Edge<>("e1", "A", "B"), merged.edges().iterator().next());
    }

    @Test
    void zeroEdgeEvidenceKeepsEdgesSeparateEvenWhenVerticesMatch() {
        Graph<String, String> first = Graph.directed(
                Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B")));
        Graph<String, String> second = Graph.directed(
                Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y")));
        Map<String, Double> vertices = Map.of(
                "0:A|1:X", 0.9,
                "0:B|1:Y", 0.9,
                "0:A|1:Y", 0.0,
                "0:B|1:X", 0.0);

        EvolutionResult<String, String> result = merge(
                List.of(first, second), vertexMap(vertices), edgeMap(Map.of("0:e1|1:e2", 0.0)));

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertEquals(2, result.bestPlan().edgeGroups().size());
    }

    @Test
    void undirectedEdgesSupportReversedEndpoints() {
        Graph<String, String> first = Graph.undirected(
                Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B")));
        Graph<String, String> second = Graph.undirected(
                Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y")));
        Map<String, Double> vertices = Map.of(
                "0:A|1:Y", 0.9,
                "0:B|1:X", 0.9,
                "0:A|1:X", 0.0,
                "0:B|1:Y", 0.0);

        EvolutionResult<String, String> result = merge(
                List.of(first, second), vertexMap(vertices), edgeMap(Map.of("0:e1|1:e2", 0.9)));

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertEquals(1, result.bestPlan().edgeGroups().size());
        assertEquals(2, result.bestPlan().edgeGroups().getFirst().members().size());
    }

    @Test
    void strongEdgeEvidenceCanDriveOtherwiseUnknownVertexMatching() {
        Graph<String, String> first = Graph.directed(
                Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B")));
        Graph<String, String> second = Graph.directed(
                Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y")));

        EvolutionResult<String, String> result = merge(
                List.of(first, second),
                SimilarityFunction.unknown(),
                edgeMap(Map.of("0:e1|1:e2", 0.99)));

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertEquals(1, result.bestPlan().edgeGroups().size());
    }

    @Test
    void mergeCostRejectsEvidenceWhoseGainIsTooSmall() {
        Graph<String, String> first = Graph.directed(Set.of("A"), List.of());
        Graph<String, String> second = Graph.directed(Set.of("B"), List.of());

        EvolutionResult<String, String> result = merge(
                List.of(first, second),
                vertexMap(Map.of("0:A|1:B", 0.51)),
                SimilarityFunction.unknown());

        assertEquals(2, result.bestPlan().vertexGroups().size());
        assertEquals(0.0, result.bestFitness().total());
    }

    @Test
    void runsWithTheSameSeedAreDeterministic() {
        Graph<String, String> first = Graph.undirected(
                Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B")));
        Graph<String, String> second = Graph.undirected(
                Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y")));
        Map<String, Double> vertices = Map.of("0:A|1:X", 0.8, "0:B|1:Y", 0.8);
        Map<String, Double> edges = Map.of("0:e1|1:e2", 0.8);
        EvolutionConfig config = config(123);

        EvolutionResult<String, String> one = new EvolutionaryGraphMerger<>(
                List.of(first, second), vertexMap(vertices), edgeMap(edges), config).merge();
        EvolutionResult<String, String> two = new EvolutionaryGraphMerger<>(
                List.of(first, second), vertexMap(vertices), edgeMap(edges), config).merge();

        assertEquals(one.bestPlan(), two.bestPlan());
        assertEquals(one.bestFitness(), two.bestFitness());
    }

    private static EvolutionResult<String, String> merge(
            List<Graph<String, String>> graphs,
            SimilarityFunction<VertexRef<String>> vertices,
            SimilarityFunction<EdgeRef<String, String>> edges) {
        return EvolutionaryGraphMerger.mergeGraphs(graphs, vertices, edges, config(42));
    }

    private static EvolutionConfig config(long seed) {
        return EvolutionConfig.builder()
                .populationSize(40)
                .maxGenerations(100)
                .stagnationLimit(25)
                .randomSeed(seed)
                .build();
    }

    private static SimilarityFunction<VertexRef<String>> vertexMap(Map<String, Double> values) {
        return nullableVertices((a, b) -> values.get(vertexKey(a, b)));
    }

    private static SimilarityFunction<EdgeRef<String, String>> edgeMap(Map<String, Double> values) {
        return nullableEdges((a, b) -> values.get(edgeKey(a, b)));
    }

    private static SimilarityFunction<VertexRef<String>> nullableVertices(
            java.util.function.BiFunction<VertexRef<String>, VertexRef<String>, Double> function) {
        return SimilarityFunction.fromNullable(function);
    }

    private static SimilarityFunction<EdgeRef<String, String>> nullableEdges(
            java.util.function.BiFunction<EdgeRef<String, String>, EdgeRef<String, String>, Double> function) {
        return SimilarityFunction.fromNullable(function);
    }

    private static String vertexKey(VertexRef<String> a, VertexRef<String> b) {
        VertexRef<String> first = a.graphIndex() <= b.graphIndex() ? a : b;
        VertexRef<String> second = a.graphIndex() <= b.graphIndex() ? b : a;
        return first.graphIndex() + ":" + first.vertex() + "|" + second.graphIndex() + ":" + second.vertex();
    }

    private static String edgeKey(EdgeRef<String, String> a, EdgeRef<String, String> b) {
        EdgeRef<String, String> first = a.graphIndex() <= b.graphIndex() ? a : b;
        EdgeRef<String, String> second = a.graphIndex() <= b.graphIndex() ? b : a;
        return first.graphIndex() + ":" + first.edge().id() + "|" + second.graphIndex() + ":" + second.edge().id();
    }

    private static boolean containsVertex(VertexGroup<String> group, int graphIndex, String vertex) {
        return group.members().stream().anyMatch(ref -> ref.graphIndex() == graphIndex && ref.vertex().equals(vertex));
    }
}
