package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MergeSafeguardTest {

    /** A~X is known, B~Y is unknown; a matching edge A->B / X->Y could pull B and Y together. */
    private static final List<Graph<String, String>> SMUGGLING_GRAPHS = List.of(
            Graph.directed(Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B"))),
            Graph.directed(Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y"))));
    private static final Map<String, Double> SMUGGLING_VERTICES = Map.of(
            "0:A|1:X", 0.9,
            "0:A|1:Y", 0.0,
            "0:B|1:X", 0.0);
    private static final Map<String, Double> SMUGGLING_EDGES = Map.of("0:e1|1:e2", 0.95);

    @Test
    void withoutSafeguardsAnEdgeCanPullAnUnsupportedVertexIntoAMerge() {
        EvolutionResult<String, String> result = merge(SMUGGLING_GRAPHS,
                vertexMap(SMUGGLING_VERTICES), edgeMap(SMUGGLING_EDGES), config().build());

        assertTrue(merged(result, "B", "Y"), "documents the behaviour the safeguard exists for");
        assertEquals(1, result.bestPlan().edgeGroups().size());
    }

    @Test
    void requireVertexEvidenceStopsAnEdgeFromSmugglingAVertexMerge() {
        EvolutionResult<String, String> result = merge(SMUGGLING_GRAPHS,
                vertexMap(SMUGGLING_VERTICES), edgeMap(SMUGGLING_EDGES),
                config().safeguards(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE).build());

        assertTrue(merged(result, "A", "X"));
        assertFalse(merged(result, "B", "Y"));
        assertEquals(2, result.bestPlan().edgeGroups().size(), "the edge cannot merge without both endpoints");
    }

    @Test
    void aChainOfStrongLinksMayBridgeAnUnknownPair() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A"), List.of()),
                Graph.directed(Set.of("B"), List.of()),
                Graph.directed(Set.of("C"), List.of()));
        Map<String, Double> evidence = Map.of("0:A|1:B", 0.9, "1:B|2:C", 0.9);

        EvolutionResult<String, String> result = merge(graphs, vertexMap(evidence),
                SimilarityFunction.unknown(), config().safeguards(MergeSafeguards.STRICT).build());

        assertEquals(1, result.bestPlan().vertexGroups().size());
        assertEquals(3, result.bestPlan().vertexGroups().getFirst().members().size());
    }

    @Test
    void minLinkEvidenceSetsHowStrongALinkMustBe() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A"), List.of()),
                Graph.directed(Set.of("B"), List.of()));
        SimilarityFunction<VertexRef<String>> vertices = vertexMap(Map.of("0:A|1:B", 0.7));

        EvolutionResult<String, String> lenient = merge(graphs, vertices, SimilarityFunction.unknown(),
                config().safeguards(MergeSafeguards.RECOMMENDED).build());
        EvolutionResult<String, String> strict = merge(graphs, vertices, SimilarityFunction.unknown(),
                config().safeguards(MergeSafeguards.RECOMMENDED).minLinkEvidence(0.8).build());

        assertEquals(1, lenient.bestPlan().vertexGroups().size());
        assertEquals(2, strict.bestPlan().vertexGroups().size());
    }

    @Test
    void improveSplitsAnImportedMergeThatHasNoEvidence() {
        EvolutionResult<String, String> unsafe = merge(SMUGGLING_GRAPHS,
                vertexMap(SMUGGLING_VERTICES), edgeMap(SMUGGLING_EDGES), config().build());
        assertTrue(merged(unsafe, "B", "Y"));

        EvolutionResult<String, String> improved = new EvolutionaryGraphMerger<>(SMUGGLING_GRAPHS,
                vertexMap(SMUGGLING_VERTICES), edgeMap(SMUGGLING_EDGES),
                config().safeguards(MergeSafeguards.RECOMMENDED).build())
                .improve(unsafe.bestPlan());

        assertFalse(merged(improved, "B", "Y"));
        assertTrue(merged(improved, "A", "X"));
    }

    @Test
    void requireEdgeEvidenceKeepsUnknownEdgePairsApart() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A0", "B0"), List.of(new Edge<>("e0", "A0", "B0"))),
                Graph.directed(Set.of("A1", "B1"), List.of(new Edge<>("e1", "A1", "B1"))),
                Graph.directed(Set.of("A2", "B2"), List.of(new Edge<>("e2", "A2", "B2"))));
        Map<String, Double> vertices = new java.util.HashMap<>();
        for (String v : List.of("A", "B")) {
            vertices.put("0:" + v + "0|1:" + v + "1", 0.9);
            vertices.put("1:" + v + "1|2:" + v + "2", 0.9);
            vertices.put("0:" + v + "0|2:" + v + "2", 0.9);
        }
        Map<String, Double> edges = Map.of("0:e0|1:e1", 0.9, "1:e1|2:e2", 0.9);

        EvolutionResult<String, String> loose = merge(graphs, vertexMap(vertices), edgeMap(edges), config().build());
        EvolutionResult<String, String> strict = merge(graphs, vertexMap(vertices), edgeMap(edges),
                config().safeguards(MergeSafeguard.REQUIRE_EDGE_EVIDENCE).build());

        assertEquals(1, loose.bestPlan().edgeGroups().size());
        assertTrue(strict.bestPlan().edgeGroups().stream().allMatch(group -> group.members().size() < 3));
    }

    @Test
    void defaultsEnableNoSafeguards() {
        EvolutionConfig config = EvolutionConfig.defaults();
        assertTrue(config.safeguards().isEmpty());
        assertEquals(EvolutionConfig.DEFAULT_MIN_LINK_EVIDENCE, config.minLinkEvidence());
        for (MergeSafeguard safeguard : MergeSafeguard.values()) assertFalse(config.has(safeguard));
    }

    @Test
    void theConfigKeepsItsOwnCopyOfTheSafeguards() {
        Set<MergeSafeguard> input = new java.util.HashSet<>(Set.of(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE));
        EvolutionConfig.Builder builder = EvolutionConfig.builder().safeguards(input);
        input.add(MergeSafeguard.REQUIRE_EDGE_EVIDENCE);
        EvolutionConfig config = builder.build();

        assertEquals(Set.of(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE), config.safeguards());
        assertThrows(UnsupportedOperationException.class,
                () -> config.safeguards().add(MergeSafeguard.REQUIRE_EDGE_EVIDENCE));
    }

    @Test
    void repeatedFlagsAreAccepted() {
        EvolutionConfig config = EvolutionConfig.builder()
                .safeguards(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE, MergeSafeguard.REQUIRE_VERTEX_EVIDENCE)
                .build();
        assertEquals(Set.of(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE), config.safeguards());
    }

    @Test
    void minLinkEvidenceMustBeAProbabilityBelowOne() {
        for (double invalid : new double[] {-0.1, 1.0, 1.5, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class,
                    () -> EvolutionConfig.builder().minLinkEvidence(invalid).build(), "value " + invalid);
        }
        assertEquals(0.0, EvolutionConfig.builder().minLinkEvidence(0.0).build().minLinkEvidence());
    }

    @Test
    void presetsAreImmutable() {
        assertThrows(UnsupportedOperationException.class,
                () -> MergeSafeguards.RECOMMENDED.add(MergeSafeguard.REQUIRE_EDGE_EVIDENCE));
        assertEquals(Set.of(MergeSafeguard.values()), MergeSafeguards.STRICT);
        assertTrue(MergeSafeguards.NONE.isEmpty());
    }

    @Test
    void theEarlierConstructorStillWorksAndEnablesNothing() {
        EvolutionConfig defaults = EvolutionConfig.defaults();
        EvolutionConfig legacy = new EvolutionConfig(
                defaults.populationSize(), defaults.maxGenerations(), defaults.eliteCount(),
                defaults.tournamentSize(), defaults.crossoverRate(), defaults.mutationRate(),
                defaults.maxMutationsPerChild(), defaults.stagnationLimit(), defaults.randomSeed(),
                defaults.vertexWeight(), defaults.edgeWeight(), defaults.vertexMergeCost(),
                defaults.edgeMergeCost(), defaults.initialThresholds());
        assertEquals(defaults, legacy);
    }

    private static EvolutionConfig.Builder config() {
        return EvolutionConfig.builder().populationSize(40).maxGenerations(100).stagnationLimit(25).randomSeed(42);
    }

    private static EvolutionResult<String, String> merge(
            List<Graph<String, String>> graphs,
            SimilarityFunction<VertexRef<String>> vertices,
            SimilarityFunction<EdgeRef<String, String>> edges,
            EvolutionConfig config) {
        return EvolutionaryGraphMerger.mergeGraphs(graphs, vertices, edges, config);
    }

    private static boolean merged(EvolutionResult<String, String> result, String first, String second) {
        return result.bestPlan().vertexGroups().stream().anyMatch(group ->
                group.members().stream().anyMatch(ref -> ref.vertex().equals(first))
                        && group.members().stream().anyMatch(ref -> ref.vertex().equals(second)));
    }

    private static SimilarityFunction<VertexRef<String>> vertexMap(Map<String, Double> values) {
        return SimilarityFunction.fromNullable((a, b) -> values.get(key(a.graphIndex(), a.vertex(), b.graphIndex(), b.vertex())));
    }

    private static SimilarityFunction<EdgeRef<String, String>> edgeMap(Map<String, Double> values) {
        return SimilarityFunction.fromNullable((a, b) ->
                values.get(key(a.graphIndex(), a.edge().id(), b.graphIndex(), b.edge().id())));
    }

    private static String key(int firstGraph, String first, int secondGraph, String second) {
        return firstGraph <= secondGraph
                ? firstGraph + ":" + first + "|" + secondGraph + ":" + second
                : secondGraph + ":" + second + "|" + firstGraph + ":" + first;
    }
}
