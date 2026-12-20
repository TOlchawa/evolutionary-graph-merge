package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SimilarityContractTest {
    private static final List<Graph<String, String>> TWO = List.of(
            Graph.directed(Set.of("A"), List.of()),
            Graph.directed(Set.of("B"), List.of()));

    @Test
    void aNullResultNamesThePair() {
        NullPointerException error = assertThrows(NullPointerException.class, () -> merge(
                TWO, (a, b) -> null, SimilarityFunction.unknown(), MergeSafeguards.NONE));
        assertTrue(error.getMessage().contains("A") && error.getMessage().contains("B"), error.getMessage());
    }

    @Test
    void checkSymmetryRejectsAnAsymmetricFunction() {
        SimilarityFunction<VertexRef<String>> asymmetric =
                (a, b) -> Similarity.known(a.graphIndex() < b.graphIndex() ? 0.9 : 0.4);

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> merge(
                TWO, asymmetric, SimilarityFunction.unknown(), Set.of(MergeSafeguard.CHECK_SYMMETRY)));
        assertTrue(error.getMessage().contains("not symmetric"), error.getMessage());
        assertDoesNotThrow(() -> merge(TWO, asymmetric, SimilarityFunction.unknown(), MergeSafeguards.NONE));
    }

    @Test
    void checkSymmetryAlsoGuardsTheEdgeFunction() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B"))),
                Graph.directed(Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y"))));
        SimilarityFunction<VertexRef<String>> symmetric = (a, b) -> Similarity.known(0.9);
        SimilarityFunction<EdgeRef<String, String>> asymmetric =
                (a, b) -> Similarity.known(a.graphIndex() < b.graphIndex() ? 0.9 : 0.4);

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> merge(
                graphs, symmetric, asymmetric, Set.of(MergeSafeguard.CHECK_SYMMETRY)));
        assertTrue(error.getMessage().contains("not symmetric"), error.getMessage());
        assertDoesNotThrow(() -> merge(graphs, symmetric, asymmetric, MergeSafeguards.NONE));
    }

    @Test
    void checkSymmetryAlsoCatchesKnownVersusUnknown() {
        SimilarityFunction<VertexRef<String>> halfKnown =
                (a, b) -> a.graphIndex() < b.graphIndex() ? Similarity.known(0.9) : Similarity.unknown();
        assertThrows(IllegalStateException.class, () -> merge(
                TWO, halfKnown, SimilarityFunction.unknown(), Set.of(MergeSafeguard.CHECK_SYMMETRY)));
    }

    @Test
    void checkSymmetryComparesExactlyAtTheVetoAndThresholdBoundaries() {
        for (double[] pair : new double[][] {{0.0, 5e-13}, {0.5, 0.5000000000005}}) {
            SimilarityFunction<VertexRef<String>> almost =
                    (a, b) -> Similarity.known(a.graphIndex() < b.graphIndex() ? pair[0] : pair[1]);
            assertThrows(IllegalStateException.class, () -> merge(
                    TWO, almost, SimilarityFunction.unknown(), Set.of(MergeSafeguard.CHECK_SYMMETRY)),
                    pair[0] + " vs " + pair[1]);
        }
    }

    @Test
    void aSymmetricFunctionPassesTheCheck() {
        EvolutionResult<String, String> result = merge(TWO, (a, b) -> Similarity.known(0.9),
                SimilarityFunction.unknown(), Set.of(MergeSafeguard.CHECK_SYMMETRY));
        assertEquals(1, result.bestPlan().vertexGroups().size());
    }

    @Test
    void theReportCountsMergesThatOnlyAnEdgePaidFor() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B"))),
                Graph.directed(Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y"))));
        Map<String, Double> vertices = Map.of("A|X", 0.9, "A|Y", 0.0, "B|X", 0.0);
        SimilarityFunction<VertexRef<String>> v = SimilarityFunction.fromNullable((a, b) ->
                vertices.getOrDefault(a.vertex() + "|" + b.vertex(), vertices.get(b.vertex() + "|" + a.vertex())));
        SimilarityFunction<EdgeRef<String, String>> e = (a, b) -> Similarity.known(0.95);

        EvolutionResult<String, String> reported = merge(graphs, v, e, Set.of(MergeSafeguard.REPORT_UNSUPPORTED_GROUPS));
        EvolutionResult<String, String> silent = merge(graphs, v, e, MergeSafeguards.NONE);
        EvolutionResult<String, String> blocked = merge(graphs, v, e, MergeSafeguards.RECOMMENDED);

        assertEquals(OptionalInt.of(1), reported.unsupportedVertexGroups(), "B+Y has no evidence of its own");
        assertEquals(OptionalInt.empty(), silent.unsupportedVertexGroups());
        assertEquals(OptionalInt.of(0), blocked.unsupportedVertexGroups());
    }

    @Test
    void theStatisticsIncludeTheLookupsOfTheReport() {
        SimilarityFunction<VertexRef<String>> strong = (a, b) -> Similarity.known(0.9);
        EvolutionResult<String, String> silent = merge(TWO, strong, SimilarityFunction.unknown(), MergeSafeguards.NONE);
        EvolutionResult<String, String> reported = merge(TWO, strong, SimilarityFunction.unknown(),
                Set.of(MergeSafeguard.REPORT_UNSUPPORTED_GROUPS));

        assertEquals(OptionalInt.of(0), reported.unsupportedVertexGroups());
        assertTrue(reported.similarityStatistics().cacheHits() > silent.similarityStatistics().cacheHits(),
                "the report's lookups are counted");
    }

    @Test
    void theEarlierResultConstructorReportsNothing() {
        EvolutionResult<String, String> result = merge(TWO, (a, b) -> Similarity.unknown(),
                SimilarityFunction.unknown(), MergeSafeguards.NONE);
        EvolutionResult<String, String> legacy = new EvolutionResult<>(result.bestPlan(), result.bestFitness(),
                result.generationsRun(), result.fitnessEvaluations(), result.similarityStatistics());
        assertEquals(OptionalInt.empty(), legacy.unsupportedVertexGroups());
    }

    private static EvolutionResult<String, String> merge(
            List<Graph<String, String>> graphs,
            SimilarityFunction<VertexRef<String>> vertices,
            SimilarityFunction<EdgeRef<String, String>> edges,
            Set<MergeSafeguard> safeguards) {
        return EvolutionaryGraphMerger.mergeGraphs(graphs, vertices, edges, EvolutionConfig.builder()
                .populationSize(40).maxGenerations(100).stagnationLimit(25).randomSeed(42)
                .safeguards(safeguards).build());
    }
}
