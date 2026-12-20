package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ContinuousGraphMergerTest {
    private static final Graph<String, String> FIRST = Graph.directed(Set.of("A"), List.of());
    private static final Graph<String, String> SECOND = Graph.directed(Set.of("B"), List.of());
    private static final Graph<String, String> THIRD = Graph.directed(Set.of("C"), List.of());

    @Test
    void eachCycleUsesTheLatestGraphsAndSimilarityFunctions() {
        List<GraphMergeSnapshot<String, String>> snapshots = List.of(
                snapshot(10, List.of(FIRST, SECOND), 0.0),
                snapshot(11, List.of(FIRST, SECOND), 1.0),
                snapshot(12, List.of(FIRST), 0.0),
                new GraphMergeSnapshot<>(13, Directedness.DIRECTED, List.of(),
                        SimilarityFunction.unknown(), SimilarityFunction.unknown()));
        AtomicInteger requested = new AtomicInteger();
        List<ContinuousMergeUpdate<String, String>> updates = new ArrayList<>();
        AtomicReference<ContinuousGraphMerger<String, String>> reference = new AtomicReference<>();

        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> snapshots.get(Math.min(requested.getAndIncrement(), snapshots.size() - 1)),
                update -> {
                    updates.add(update);
                    if (updates.size() == snapshots.size()) reference.get().stop();
                },
                cycleConfig());
        reference.set(merger);
        merger.run();

        assertEquals(4, updates.size());
        assertEquals(List.of(10L, 11L, 12L, 13L), updates.stream()
                .map(ContinuousMergeUpdate::inputRevision).toList());
        assertEquals(List.of(2, 2, 1, 0), updates.stream()
                .map(ContinuousMergeUpdate::inputGraphCount).toList());
        assertEquals(2, updates.get(0).bestPlan().vertexGroups().size());
        assertEquals(1, updates.get(1).bestPlan().vertexGroups().size());
        assertEquals(1, updates.get(2).bestPlan().vertexGroups().size());
        assertEquals(0, updates.get(3).bestPlan().vertexGroups().size());
        assertEquals(4, merger.latestUpdate().orElseThrow().cycle());
        assertFalse(merger.isRunning());
    }

    @Test
    void unchangedInputMayProduceTheSameResultInSuccessiveCycles() {
        GraphMergeSnapshot<String, String> snapshot = snapshot(1, List.of(FIRST, SECOND), 0.9);
        List<ContinuousMergeUpdate<String, String>> updates = new ArrayList<>();
        AtomicReference<ContinuousGraphMerger<String, String>> reference = new AtomicReference<>();
        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> snapshot,
                update -> {
                    updates.add(update);
                    if (updates.size() == 2) reference.get().stop();
                },
                cycleConfig());
        reference.set(merger);
        merger.run();

        assertEquals(updates.get(0).bestPlan(), updates.get(1).bestPlan());
        assertEquals(updates.get(0).bestFitness(), updates.get(1).bestFitness());
    }

    @Test
    void previousMergeSurvivesWhenANewGraphHasNoAdditionalEvidence() {
        AtomicInteger requests = new AtomicInteger();
        List<ContinuousMergeUpdate<String, String>> updates = new ArrayList<>();
        AtomicReference<ContinuousGraphMerger<String, String>> reference = new AtomicReference<>();
        GraphMergeSnapshot<String, String> initial = snapshot(1, List.of(FIRST, SECOND), 1.0);
        SimilarityFunction<VertexRef<String>> changed = (a, b) ->
                a.graphIndex() < 2 && b.graphIndex() < 2 ? Similarity.known(1.0) : Similarity.unknown();
        GraphMergeSnapshot<String, String> withThird = new GraphMergeSnapshot<>(
                2, Directedness.DIRECTED, List.of(FIRST, SECOND, THIRD), changed, SimilarityFunction.unknown());
        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> requests.getAndIncrement() == 0 ? initial : withThird,
                update -> {
                    updates.add(update);
                    if (updates.size() == 2) reference.get().stop();
                },
                cycleConfig());
        reference.set(merger);
        merger.run();

        MergePlan<String, String> second = updates.get(1).bestPlan();
        assertEquals(2, second.vertexGroups().size());
        assertTrue(second.vertexGroups().stream().anyMatch(group -> group.members().size() == 2));
        assertTrue(second.vertexGroups().stream().anyMatch(group -> group.members().size() == 1
                && group.members().getFirst().vertex().equals("C")));
        assertEquals(updates.get(0).bestFitness().total(), updates.get(1).bestFitness().total());
    }

    @Test
    void newCertainDifferenceInvalidatesAPreviousMerge() {
        AtomicInteger requests = new AtomicInteger();
        List<ContinuousMergeUpdate<String, String>> updates = new ArrayList<>();
        AtomicReference<ContinuousGraphMerger<String, String>> reference = new AtomicReference<>();
        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> {
                    int request = requests.getAndIncrement();
                    return snapshot(request == 0 ? 1 : 2,
                            List.of(FIRST, SECOND), request == 0 ? 1.0 : 0.0);
                },
                update -> {
                    updates.add(update);
                    if (updates.size() == 2) reference.get().stop();
                },
                cycleConfig());
        reference.set(merger);
        merger.run();

        assertEquals(1, updates.get(0).bestPlan().vertexGroups().size());
        assertEquals(2, updates.get(1).bestPlan().vertexGroups().size());
    }

    @Test
    void backgroundModePublishesUpdatesAndCanBeClosed() throws InterruptedException {
        GraphMergeSnapshot<String, String> snapshot = snapshot(1, List.of(FIRST), 0.0);
        CountDownLatch threeUpdates = new CountDownLatch(3);
        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> snapshot,
                update -> threeUpdates.countDown(),
                cycleConfig(),
                Duration.ofMillis(1),
                failure -> fail(failure));

        merger.start();
        assertTrue(threeUpdates.await(5, TimeUnit.SECONDS));
        merger.close();

        assertFalse(merger.isRunning());
        assertTrue(merger.latestUpdate().orElseThrow().cycle() >= 3);
    }

    @Test
    void aCycleFailureIsReportedAndDoesNotTerminateTheLoop() {
        AtomicInteger requests = new AtomicInteger();
        List<Throwable> errors = new ArrayList<>();
        List<ContinuousMergeUpdate<String, String>> updates = new ArrayList<>();
        AtomicReference<ContinuousGraphMerger<String, String>> reference = new AtomicReference<>();
        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> {
                    if (requests.getAndIncrement() == 0) throw new IllegalStateException("temporary failure");
                    return snapshot(7, List.of(FIRST), 0.0);
                },
                update -> {
                    updates.add(update);
                    reference.get().stop();
                },
                cycleConfig(),
                Duration.ZERO,
                errors::add);
        reference.set(merger);
        merger.run();

        assertEquals(1, errors.size());
        assertEquals("temporary failure", errors.getFirst().getMessage());
        assertEquals(1, updates.size());
        assertEquals(2, updates.getFirst().cycle());
        assertEquals(errors.getFirst(), merger.lastError().orElseThrow());
    }

    @Test
    void trivialCyclesReportZeroUnsupportedGroupsOnlyWhenAsked() {
        for (List<Graph<String, String>> graphs : List.of(List.<Graph<String, String>>of(), List.of(FIRST))) {
            assertEquals(OptionalInt.of(0), oneCycle(graphs, EvolutionConfig.builder()
                    .randomSeed(7).safeguards(MergeSafeguard.REPORT_UNSUPPORTED_GROUPS).build())
                    .result().unsupportedVertexGroups(), graphs.size() + " graphs, flag on");
            assertEquals(OptionalInt.empty(), oneCycle(graphs, cycleConfig())
                    .result().unsupportedVertexGroups(), graphs.size() + " graphs, flag off");
        }
    }

    private static ContinuousMergeUpdate<String, String> oneCycle(
            List<Graph<String, String>> graphs, EvolutionConfig config) {
        AtomicReference<ContinuousMergeUpdate<String, String>> update = new AtomicReference<>();
        AtomicReference<ContinuousGraphMerger<String, String>> reference = new AtomicReference<>();
        ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
                () -> snapshot(1, graphs, 0.0),
                u -> {
                    update.set(u);
                    reference.get().stop();
                },
                config);
        reference.set(merger);
        merger.run();
        return update.get();
    }

    private static GraphMergeSnapshot<String, String> snapshot(
            long revision, List<Graph<String, String>> graphs, double vertexProbability) {
        Directedness directedness = graphs.isEmpty() ? Directedness.DIRECTED : graphs.getFirst().directedness();
        SimilarityFunction<VertexRef<String>> vertices = (a, b) -> Similarity.known(vertexProbability);
        return new GraphMergeSnapshot<>(
                revision, directedness, graphs, vertices, SimilarityFunction.unknown());
    }

    private static EvolutionConfig cycleConfig() {
        return EvolutionConfig.builder()
                .populationSize(24)
                .maxGenerations(50)
                .stagnationLimit(15)
                .randomSeed(7)
                .build();
    }
}
