package dev.graphmerge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Keeps the code samples in README.md compiling and behaving as described. */
class ReadmeExampleTest {

    // --- README: minimal example -------------------------------------------------------------
    static final Map<String, String> LABELS = Map.of(
            "a1", "door", "a2", "chair",
            "b1", "door", "b2", "chair", "b3", "lamp");

    static Similarity vertexSimilarity(VertexRef<String> first, VertexRef<String> second) {
        String l1 = LABELS.get(first.vertex());
        String l2 = LABELS.get(second.vertex());
        if (l1 == null || l2 == null) return Similarity.unknown();
        return l1.equals(l2) ? Similarity.known(0.9) : Similarity.known(0.0);
    }

    @Test
    void minimalExample() {
        Graph<String, String> robotA = Graph.undirected(
                List.of("a1", "a2"),
                List.of(new Edge<>("a-e1", "a1", "a2")));
        Graph<String, String> robotB = Graph.undirected(
                List.of("b1", "b2", "b3"),
                List.of(new Edge<>("b-e1", "b1", "b2"), new Edge<>("b-e2", "b2", "b3")));

        SimilarityFunction<EdgeRef<String, String>> edgeSimilarity = SimilarityFunction.unknown();

        EvolutionResult<String, String> result = EvolutionaryGraphMerger.mergeGraphs(
                List.of(robotA, robotB),
                ReadmeExampleTest::vertexSimilarity,
                edgeSimilarity,
                EvolutionConfig.defaults());

        MergePlan<String, String> plan = result.bestPlan();
        for (VertexGroup<String> group : plan.vertexGroups()) {
            System.out.println(group.members());
        }
        System.out.println("fitness = " + result.bestFitness().total());

        // a1+b1 and a2+b2 merged, b3 alone
        assertEquals(3, plan.vertexGroups().size());
        assertEquals(1.5, result.bestFitness().total(), 1e-9);
        assertEquals(3, plan.edgeGroups().size());   // unknown edge similarity: edges stay separate
        Graph<String, String> merged = plan.toGraph(
                group -> String.join("+", group.members().stream().map(VertexRef::vertex).toList()),
                group -> "e" + group.members().getFirst().edge().id());
        assertEquals(3, merged.vertices().size());
        assertTrue(merged.vertices().contains("a1+b1"));
    }

    // --- README: nullable adapter -----------------------------------------------------------
    @Test
    void nullableAdapter() {
        SimilarityFunction<VertexRef<String>> fromScores = SimilarityFunction.fromNullable(
                (first, second) -> {
                    String l1 = LABELS.get(first.vertex());
                    String l2 = LABELS.get(second.vertex());
                    if (l1 == null || l2 == null) return null;   // or -1.0
                    return l1.equals(l2) ? 0.9 : 0.0;
                });
        assertTrue(fromScores.similarity(new VertexRef<>(0, "a1"), new VertexRef<>(1, "b1")).isKnown());
        assertTrue(!fromScores.similarity(new VertexRef<>(0, "x"), new VertexRef<>(1, "b1")).isKnown());
    }

    // --- README: improve(previousPlan) ------------------------------------------------------
    @Test
    void improveExample() {
        Graph<String, String> robotA = Graph.undirected(List.of("a1", "a2"), List.of(new Edge<>("a-e1", "a1", "a2")));
        Graph<String, String> robotB = Graph.undirected(List.of("b1", "b2"), List.of(new Edge<>("b-e1", "b1", "b2")));
        EvolutionConfig config = EvolutionConfig.builder().maxGenerations(50).randomSeed(42).build();

        EvolutionResult<String, String> first = EvolutionaryGraphMerger.mergeGraphs(
                List.of(robotA, robotB), ReadmeExampleTest::vertexSimilarity,
                SimilarityFunction.unknown(), config);

        Graph<String, String> robotBUpdated = Graph.undirected(
                List.of("b1", "b2", "b3"),
                List.of(new Edge<>("b-e1", "b1", "b2"), new Edge<>("b-e2", "b2", "b3")));

        EvolutionaryGraphMerger<String, String> merger = new EvolutionaryGraphMerger<>(
                List.of(robotA, robotBUpdated), ReadmeExampleTest::vertexSimilarity,
                SimilarityFunction.unknown(), config);
        EvolutionResult<String, String> second = merger.improve(first.bestPlan());

        assertEquals(3, second.bestPlan().vertexGroups().size());
    }

    @Test
    void emptySnapshotNeedsFullConstructor() {
        GraphMergeSnapshot<String, String> empty = new GraphMergeSnapshot<>(
                0, Directedness.UNDIRECTED, List.of(),
                SimilarityFunction.unknown(), SimilarityFunction.unknown());
        assertEquals(0, empty.graphs().size());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> GraphMergeSnapshot.<String, String>of(
                        List.of(), SimilarityFunction.unknown(), SimilarityFunction.unknown()));
    }

    // --- README: continuous mode ------------------------------------------------------------
    @Test
    void continuousExample() throws Exception {
        Graph<String, String> robotA = Graph.undirected(List.of("a1", "a2"), List.of(new Edge<>("a-e1", "a1", "a2")));
        Graph<String, String> robotB = Graph.undirected(List.of("b1", "b2"), List.of(new Edge<>("b-e1", "b1", "b2")));
        CountDownLatch threeCycles = new CountDownLatch(3);

        try (ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> new GraphMergeSnapshot<>(
                        0, Directedness.UNDIRECTED,
                        List.of(robotA, robotB),
                        ReadmeExampleTest::vertexSimilarity,
                        SimilarityFunction.unknown()),
                update -> {
                    System.out.printf("cycle %d, fitness %.3f%n",
                            update.cycle(), update.bestFitness().total());
                    threeCycles.countDown();
                },
                EvolutionConfig.builder().maxGenerations(20).build(),
                Duration.ofMillis(10),
                Throwable::printStackTrace)) {
            merger.start();
            assertTrue(threeCycles.await(30, TimeUnit.SECONDS));
        }
    }

    // --- README: safeguards ------------------------------------------------------------------

    @Test
    void safeguardsExampleBuildsTheRecommendedConfig() {
        EvolutionConfig config = EvolutionConfig.builder()
                .safeguards(MergeSafeguards.RECOMMENDED)
                .minLinkEvidence(0.5)
                .build();

        org.junit.jupiter.api.Assertions.assertTrue(config.has(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE));
        org.junit.jupiter.api.Assertions.assertEquals(0.5, config.minLinkEvidence());
    }
}
