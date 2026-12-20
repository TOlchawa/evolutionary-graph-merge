package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomizedConsistencyTest {
    @Test
    void arbitraryPartialEvidenceNeverProducesAnInvalidPlan() {
        run(MergeSafeguards.NONE);
    }

    @Test
    void withEverySafeguardEachGroupIsBackedByEvidence() {
        run(MergeSafeguards.STRICT);
    }

    private static void run(Set<MergeSafeguard> safeguards) {
        int mergedGroups = 0;
        for (int seed = 0; seed < 20; seed++) {
            Random inputRandom = new Random(seed);
            Directedness directedness = seed % 2 == 0 ? Directedness.DIRECTED : Directedness.UNDIRECTED;
            List<Graph<String, String>> graphs = new ArrayList<>();
            for (int graphIndex = 0; graphIndex < 3; graphIndex++) {
                List<String> vertices = new ArrayList<>();
                List<Edge<String, String>> edges = new ArrayList<>();
                for (int vertex = 0; vertex < 5; vertex++) vertices.add(graphIndex + ":" + vertex);
                for (int edge = 0; edge < 5; edge++) {
                    String source = vertices.get(inputRandom.nextInt(vertices.size()));
                    String target = vertices.get(inputRandom.nextInt(vertices.size()));
                    edges.add(new Edge<>(graphIndex + ":" + edge, source, target));
                }
                graphs.add(new Graph<>(directedness, vertices, edges));
            }

            int evidenceSeed = seed;
            SimilarityFunction<VertexRef<String>> vertices = (a, b) -> evidence(a.toString(), b.toString(), evidenceSeed);
            SimilarityFunction<EdgeRef<String, String>> edges = (a, b) -> evidence(a.toString(), b.toString(), evidenceSeed);
            EvolutionConfig config = EvolutionConfig.builder()
                    .populationSize(24)
                    .maxGenerations(40)
                    .stagnationLimit(12)
                    .randomSeed(seed)
                    .safeguards(safeguards)
                    .build();

            EvolutionResult<String, String> result = new EvolutionaryGraphMerger<>(
                    graphs, vertices, edges, config).merge();

            assertEquals(15, result.bestPlan().inputVertexCount());
            assertEquals(15, result.bestPlan().inputEdgeCount());
            Graph<String, String> output = result.bestPlan().toGraph(
                    group -> "v" + result.bestPlan().vertexGroups().indexOf(group),
                    group -> "e" + result.bestPlan().edgeGroups().indexOf(group));
            assertEquals(result.bestPlan().vertexGroups().size(), output.vertices().size());
            assertEquals(result.bestPlan().edgeGroups().size(), output.edges().size());
            mergedGroups += (int) result.bestPlan().vertexGroups().stream()
                    .filter(group -> group.members().size() > 1).count();
            if (safeguards.contains(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE)) {
                for (VertexGroup<String> group : result.bestPlan().vertexGroups()) {
                    assertTrue(connectedByEvidence(group.members(), vertices, config.minLinkEvidence()),
                            "seed " + seed + ": " + group);
                }
            }
            if (safeguards.contains(MergeSafeguard.REQUIRE_EDGE_EVIDENCE)) {
                for (EdgeGroup<String, String> group : result.bestPlan().edgeGroups()) {
                    for (EdgeRef<String, String> a : group.members()) {
                        for (EdgeRef<String, String> b : group.members()) {
                            if (a != b) assertTrue(edges.similarity(a, b).isKnown(), "seed " + seed + ": " + group);
                        }
                    }
                }
            }
        }
        assertTrue(mergedGroups > 0, "the inputs must produce merges, or the checks above prove nothing");
    }

    /** Independent check, written without the library's internals: breadth-first search. */
    private static boolean connectedByEvidence(
            List<VertexRef<String>> members, SimilarityFunction<VertexRef<String>> similarity, double threshold) {
        Set<VertexRef<String>> seen = new HashSet<>();
        Deque<VertexRef<String>> queue = new ArrayDeque<>();
        queue.add(members.getFirst());
        seen.add(members.getFirst());
        while (!queue.isEmpty()) {
            VertexRef<String> current = queue.poll();
            for (VertexRef<String> other : members) {
                Similarity s = similarity.similarity(current, other);
                if (!seen.contains(other) && s.isKnown() && s.knownValue() > threshold) {
                    seen.add(other);
                    queue.add(other);
                }
            }
        }
        return seen.size() == members.size();
    }

    /** Symmetric, as the SimilarityFunction contract requires: the pair is ordered first. */
    private static Similarity evidence(String a, String b, int seed) {
        String first = a.compareTo(b) <= 0 ? a : b;
        String second = a.compareTo(b) <= 0 ? b : a;
        int value = Math.floorMod(31 * first.hashCode() + 17 * second.hashCode() + seed, 10);
        return switch (value) {
            case 0, 1 -> Similarity.unknown();
            case 2 -> Similarity.known(0.0);
            case 3 -> Similarity.known(1.0);
            default -> Similarity.known(value / 10.0);
        };
    }
}
