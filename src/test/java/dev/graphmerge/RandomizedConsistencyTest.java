package dev.graphmerge;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RandomizedConsistencyTest {
    @Test
    void arbitraryPartialEvidenceNeverProducesAnInvalidPlan() {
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
        }
    }

    private static Similarity evidence(String first, String second, int seed) {
        int value = Math.floorMod(31 * first.hashCode() + 17 * second.hashCode() + seed, 10);
        return switch (value) {
            case 0, 1 -> Similarity.unknown();
            case 2 -> Similarity.known(0.0);
            case 3 -> Similarity.known(1.0);
            default -> Similarity.known(value / 10.0);
        };
    }
}
