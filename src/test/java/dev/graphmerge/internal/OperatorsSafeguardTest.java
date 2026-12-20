package dev.graphmerge.internal;

import dev.graphmerge.Edge;
import dev.graphmerge.EdgeRef;
import dev.graphmerge.EvolutionConfig;
import dev.graphmerge.Graph;
import dev.graphmerge.MergeSafeguard;
import dev.graphmerge.MergeSafeguards;
import dev.graphmerge.SimilarityFunction;
import dev.graphmerge.VertexRef;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Order and alignment cases where a safeguard must not throw away a supported merge. */
class OperatorsSafeguardTest {

    @Test
    void edgesMergeThroughEachOtherWhenTheFirstCannotTakeThemDirectly() {
        // Sources chain A0-A1-A2, targets chain B0-B2-B1: e0 cannot take e1 first, but e1+e2 can
        // merge and then e0 joins them.
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A0", "B0"), List.of(new Edge<>("e0", "A0", "B0"))),
                Graph.directed(Set.of("A1", "B1"), List.of(new Edge<>("e1", "A1", "B1"))),
                Graph.directed(Set.of("A2", "B2"), List.of(new Edge<>("e2", "A2", "B2"))));
        Map<String, Double> vertices = Map.of(
                "A0|A1", 0.9, "A1|A2", 0.9,
                "B0|B2", 0.9, "B1|B2", 0.9);
        Map<String, Double> edges = Map.of("e0|e1", 0.9, "e0|e2", 0.9, "e1|e2", 0.9);
        Fixture fixture = new Fixture(graphs, vertices, edges, MergeSafeguards.RECOMMENDED);
        State state = fixture.singletons();

        assertTrue(fixture.operators.tryMergeAllEdges(state, List.of(0, 1, 2)));
        assertTrue(fixture.operators.validate(state));
    }

    @Test
    void theOtherUndirectedAlignmentIsTriedWhenASafeguardRefusesTheBetterScoringOne() {
        List<Graph<String, String>> graphs = List.of(
                Graph.undirected(Set.of("A", "B"), List.of(new Edge<>("e1", "A", "B"))),
                Graph.undirected(Set.of("X", "Y"), List.of(new Edge<>("e2", "X", "Y"))));
        Map<String, Double> vertices = Map.of("A|X", 0.7, "B|Y", 0.7, "A|Y", 1.0, "B|X", 0.49);
        Fixture fixture = new Fixture(graphs, vertices, Map.of("e1|e2", 0.9), MergeSafeguards.RECOMMENDED);
        State state = fixture.singletons();

        assertTrue(fixture.operators.tryMergeEdges(state, 0, 1));
        assertEquals(state.vertexGroup(fixture.vertex(0, "A")), state.vertexGroup(fixture.vertex(1, "X")));
        assertEquals(state.vertexGroup(fixture.vertex(0, "B")), state.vertexGroup(fixture.vertex(1, "Y")));
    }

    @Test
    void eachEdgePairChoosesItsOwnAlignment() {
        // e1 = X-Y and e2 = P-Q are already one group, aligned reversed (X~Q, Y~P). Joining
        // e0 = A-B needs the direct alignment against e1 and the reversed one against e2, so no
        // single alignment forced on the whole group works.
        List<Graph<String, String>> graphs = List.of(
                Graph.undirected(Set.of("A", "B"), List.of(new Edge<>("e0", "A", "B"))),
                Graph.undirected(Set.of("X", "Y"), List.of(new Edge<>("e1", "X", "Y"))),
                Graph.undirected(Set.of("P", "Q"), List.of(new Edge<>("e2", "P", "Q"))));
        Map<String, Double> vertices = Map.of("X|Q", 0.9, "Y|P", 0.9, "A|X", 0.9, "B|Y", 0.9);
        Map<String, Double> edges = Map.of("e0|e1", 0.9, "e0|e2", 0.9, "e1|e2", 0.9);
        Fixture fixture = new Fixture(graphs, vertices, edges, MergeSafeguards.RECOMMENDED);
        State state = fixture.singletons();
        assertTrue(fixture.operators.tryMergeEdges(state, 1, 2));

        assertTrue(fixture.operators.tryMergeEdges(state, 0, 1));
        assertEquals(state.vertexGroup(fixture.vertex(0, "A")), state.vertexGroup(fixture.vertex(2, "Q")));
        assertTrue(fixture.operators.validate(state));
    }

    @Test
    void aSupportedSubgroupSurvivesWhenTheFirstMemberHasNoLink() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A"), List.of()),
                Graph.directed(Set.of("B"), List.of()),
                Graph.directed(Set.of("C"), List.of()));
        Fixture fixture = new Fixture(graphs, Map.of("B|C", 0.9), Map.of(), MergeSafeguards.RECOMMENDED);
        State state = fixture.singletons();

        assertFalse(fixture.operators.tryMergeAllVertices(state, List.of(0, 1, 2)));
        assertEquals(state.vertexGroup(fixture.vertex(1, "B")), state.vertexGroup(fixture.vertex(2, "C")));
        assertNotEquals(state.vertexGroup(fixture.vertex(0, "A")), state.vertexGroup(fixture.vertex(1, "B")));
    }

    @Test
    void withoutSafeguardsOnlyTheFirstMembersGroupGrows() {
        // The earlier behaviour: B and C are not merged with each other when A refuses both.
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A"), List.of()),
                Graph.directed(Set.of("B"), List.of()),
                Graph.directed(Set.of("C"), List.of()));
        Fixture fixture = new Fixture(graphs, Map.of("A|B", 0.0, "A|C", 0.0, "B|C", 0.9), Map.of(), MergeSafeguards.NONE);
        State state = fixture.singletons();

        assertFalse(fixture.operators.tryMergeAllVertices(state, List.of(0, 1, 2)));
        assertNotEquals(state.vertexGroup(fixture.vertex(1, "B")), state.vertexGroup(fixture.vertex(2, "C")));
    }

    @Test
    void withoutSafeguardsAFailedMemberIsNotRetried() {
        // Member 1 fails on its first try and would succeed on a second one. Without a safeguard
        // the earlier behaviour is one pass, so it stays out; with one it is retried.
        for (boolean anyPair : new boolean[] {false, true}) {
            int[] groups = {0, 1, 2};
            int[] attempts = new int[3];
            boolean all = Operators.mergeAll(List.of(0, 1, 2), (a, b) -> {
                if (b == 1 && attempts[1]++ == 0) return false;
                groups[b] = groups[a];
                return true;
            }, i -> groups[i], anyPair);

            assertEquals(anyPair, all, "anyPair " + anyPair);
            assertEquals(anyPair ? 2 : 1, attempts[1], "anyPair " + anyPair);
        }
    }

    @Test
    void detachingTheBridgeSplitsTheRestOfTheGroup() {
        List<Graph<String, String>> graphs = List.of(
                Graph.directed(Set.of("A"), List.of()),
                Graph.directed(Set.of("B"), List.of()),
                Graph.directed(Set.of("C"), List.of()));
        Fixture fixture = new Fixture(graphs, Map.of("A|B", 0.9, "B|C", 0.9), Map.of(), MergeSafeguards.RECOMMENDED);
        State state = fixture.singletons();
        assertTrue(fixture.operators.tryMergeAllVertices(state, List.of(0, 1, 2)));

        fixture.operators.detachVertex(state, fixture.vertex(1, "B"));

        assertNotEquals(state.vertexGroup(fixture.vertex(0, "A")), state.vertexGroup(fixture.vertex(2, "C")));
        assertTrue(fixture.operators.validate(state));
    }

    private static final class Fixture {
        final Model<String, String> model;
        final Operators<String, String> operators;

        Fixture(List<Graph<String, String>> graphs, Map<String, Double> vertices, Map<String, Double> edges,
                Set<MergeSafeguard> safeguards) {
            model = new Model<>(graphs);
            SimilarityFunction<VertexRef<String>> v = SimilarityFunction.fromNullable(
                    (a, b) -> symmetric(vertices).get(a.vertex() + "|" + b.vertex()));
            SimilarityFunction<EdgeRef<String, String>> e = SimilarityFunction.fromNullable(
                    (a, b) -> symmetric(edges).get(a.edge().id() + "|" + b.edge().id()));
            operators = new Operators<>(model, new Similarities<>(model, v, e),
                    EvolutionConfig.builder().safeguards(safeguards).build());
        }

        State singletons() {
            return State.singletons(model.vertexCount(), model.edgeCount());
        }

        int vertex(int graphIndex, String vertex) {
            return model.vertexIndex(graphIndex, vertex);
        }

        private static Map<String, Double> symmetric(Map<String, Double> values) {
            Map<String, Double> both = new HashMap<>(values);
            values.forEach((key, value) -> {
                String[] parts = key.split("\\|");
                both.put(parts[1] + "|" + parts[0], value);
            });
            return both;
        }
    }
}
