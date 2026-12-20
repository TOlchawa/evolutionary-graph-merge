package dev.graphmerge.internal;

import dev.graphmerge.Directedness;
import dev.graphmerge.EdgeRef;
import dev.graphmerge.EvolutionConfig;
import dev.graphmerge.MergeSafeguard;
import dev.graphmerge.Similarity;
import dev.graphmerge.VertexRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.IntUnaryOperator;

/** Consistency-preserving genotype operations. */
public final class Operators<V, E> {
    private final Model<V, E> model;
    private final Similarities<V, E> similarities;
    private final boolean requireVertexEvidence;
    private final boolean requireEdgeEvidence;
    private final double minLinkEvidence;

    public Operators(Model<V, E> model, Similarities<V, E> similarities) {
        this(model, similarities, EvolutionConfig.defaults());
    }

    public Operators(Model<V, E> model, Similarities<V, E> similarities, EvolutionConfig config) {
        this.model = model;
        this.similarities = similarities;
        this.requireVertexEvidence = config.has(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE);
        this.requireEdgeEvidence = config.has(MergeSafeguard.REQUIRE_EDGE_EVIDENCE);
        this.minLinkEvidence = config.minLinkEvidence();
    }

    /**
     * Merges every listed vertex into one group. Without safeguards this is the earlier behaviour:
     * each vertex is offered to the group of the first one. With a safeguard a vertex may only be
     * able to join through another member (A~B~C where A and C are unknown), so the members are
     * retried while that helps, and when the first one's group stops growing, pairs among the
     * remaining members are tried too. That keeps supported subgroups whatever the member order.
     * Returns whether all of them ended up in one group.
     */
    public boolean tryMergeAllVertices(State state, List<Integer> vertices) {
        return mergeAll(vertices, (a, b) -> tryMergeVertices(state, a, b), state::vertexGroup, requireVertexEvidence);
    }

    /** Like {@link #tryMergeAllVertices}, for edges. */
    public boolean tryMergeAllEdges(State state, List<Integer> edges) {
        return mergeAll(edges, (a, b) -> tryMergeEdges(state, a, b), state::edgeGroup,
                requireVertexEvidence || requireEdgeEvidence);
    }

    /** Package-private for tests. Without anyPair this is exactly one pass, as before safeguards. */
    static boolean mergeAll(
            List<Integer> members, BiPredicate<Integer, Integer> merge, IntUnaryOperator group, boolean anyPair) {
        if (members.size() < 2) return true;
        int anchor = members.getFirst();
        boolean progress = true;
        while (progress) {
            progress = false;
            for (int member : members) {
                if (group.applyAsInt(member) != group.applyAsInt(anchor) && merge.test(anchor, member)) progress = true;
            }
            // Without safeguards stop after one pass: a retry could change the result, e.g. an
            // undirected alignment that failed may succeed once a later member moved endpoints.
            if (!anyPair) break;
            if (progress) continue;
            for (int i = 0; i < members.size() && !progress; i++) {
                for (int j = i + 1; j < members.size() && !progress; j++) {
                    int a = members.get(i);
                    int b = members.get(j);
                    if (group.applyAsInt(a) != group.applyAsInt(b) && merge.test(a, b)) progress = true;
                }
            }
        }
        for (int member : members) {
            if (group.applyAsInt(member) != group.applyAsInt(anchor)) return false;
        }
        return true;
    }

    public boolean tryMergeVertices(State state, int first, int second) {
        int firstGroup = state.vertexGroup(first);
        int secondGroup = state.vertexGroup(second);
        if (firstGroup == secondGroup) return true;

        List<Integer> firstMembers = vertexGroupMembers(state, firstGroup);
        List<Integer> secondMembers = vertexGroupMembers(state, secondGroup);
        if (!verticesCanCombine(firstMembers, secondMembers)) return false;

        for (int vertex : firstMembers) state.setVertexGroup(vertex, secondGroup);
        return true;
    }

    public boolean tryMergeEdges(State state, int first, int second) {
        int firstGroup = state.edgeGroup(first);
        int secondGroup = state.edgeGroup(second);
        if (firstGroup == secondGroup) return true;

        List<Integer> firstMembers = edgeGroupMembers(state, firstGroup);
        List<Integer> secondMembers = edgeGroupMembers(state, secondGroup);
        if (!edgesCanCombine(firstMembers, secondMembers)) return false;

        if (attemptEdgeMerge(state, firstMembers, secondMembers, secondGroup, null)) return true;
        if (model.directedness() == Directedness.UNDIRECTED) {
            return attemptEdgeMerge(state, firstMembers, secondMembers, secondGroup, true);
        }
        return false;
    }

    private boolean attemptEdgeMerge(
            State state,
            List<Integer> firstMembers,
            List<Integer> secondMembers,
            int targetGroup,
            Boolean forceReversed) {
        State candidate = state.copy();
        for (int first : firstMembers) {
            for (int second : secondMembers) {
                EdgeRef<V, E> a = model.edge(first);
                EdgeRef<V, E> b = model.edge(second);
                int aSource = model.vertexIndex(a.graphIndex(), a.edge().source());
                int aTarget = model.vertexIndex(a.graphIndex(), a.edge().target());
                int bSource = model.vertexIndex(b.graphIndex(), b.edge().source());
                int bTarget = model.vertexIndex(b.graphIndex(), b.edge().target());

                // null: choose the alignment per pair by evidence; true/false: force it.
                boolean reversed = Boolean.TRUE.equals(forceReversed);
                if (model.directedness() == Directedness.UNDIRECTED && forceReversed == null) {
                    double direct = alignmentScore(candidate, aSource, bSource)
                            + alignmentScore(candidate, aTarget, bTarget);
                    double opposite = alignmentScore(candidate, aSource, bTarget)
                            + alignmentScore(candidate, aTarget, bSource);
                    reversed = opposite > direct;
                }

                boolean canRetry = requireVertexEvidence && model.directedness() == Directedness.UNDIRECTED
                        && forceReversed == null;
                // Snapshot only when the fallback can run: a full copy per edge pair is not free.
                State before = canRetry ? candidate.copy() : null;
                boolean merged = mergeEndpoints(candidate, aSource, aTarget, bSource, bTarget, reversed);
                if (!merged && canRetry) {
                    // A safeguard can refuse the better-scoring alignment of this pair while the
                    // other one is supported. Each pair chooses on its own, so try the other one.
                    candidate.copyFrom(before);
                    merged = mergeEndpoints(candidate, aSource, aTarget, bSource, bTarget, !reversed);
                }
                if (!merged) return false;
            }
        }
        for (int edge : firstMembers) candidate.setEdgeGroup(edge, targetGroup);
        if (!validate(candidate)) return false;
        state.copyFrom(candidate);
        return true;
    }

    private boolean mergeEndpoints(
            State state, int aSource, int aTarget, int bSource, int bTarget, boolean reversed) {
        return reversed
                ? tryMergeVertices(state, aSource, bTarget) && tryMergeVertices(state, aTarget, bSource)
                : tryMergeVertices(state, aSource, bSource) && tryMergeVertices(state, aTarget, bTarget);
    }

    private double alignmentScore(State state, int first, int second) {
        if (state.vertexGroup(first) == state.vertexGroup(second)) return 0.0;
        Similarity similarity = similarities.vertex(model, first, second);
        if (!similarity.isKnown()) return 0.0;
        if (similarity.knownValue() == 0.0) return Double.NEGATIVE_INFINITY;
        return 2.0 * similarity.knownValue() - 1.0;
    }

    private boolean verticesCanCombine(List<Integer> first, List<Integer> second) {
        List<Integer> combined = new ArrayList<>(first);
        combined.addAll(second);
        Set<Integer> graphIndexes = new HashSet<>();
        for (int vertex : combined) {
            if (!graphIndexes.add(model.vertex(vertex).graphIndex())) return false;
        }
        boolean linked = false;
        for (int a : first) {
            for (int b : second) {
                Similarity similarity = similarities.vertex(model, a, b);
                if (similarity.isKnown() && similarity.knownValue() == 0.0) return false;
                if (isStrongLink(similarity)) linked = true;
            }
        }
        // Both groups are already connected, so one strong link keeps the union connected.
        return !requireVertexEvidence || linked;
    }

    private boolean isStrongLink(Similarity similarity) {
        return similarity.isKnown() && similarity.knownValue() > minLinkEvidence;
    }

    /** Whether the members are connected through strong evidence pairs (breadth-first search). */
    private boolean connectedByEvidence(List<Integer> members) {
        return evidenceComponents(members).size() == 1;
    }

    private List<List<Integer>> evidenceComponents(List<Integer> members) {
        List<List<Integer>> components = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int start : members) {
            if (!seen.add(start)) continue;
            List<Integer> component = new ArrayList<>();
            Deque<Integer> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                int current = queue.poll();
                component.add(current);
                for (int other : members) {
                    if (!seen.contains(other) && isStrongLink(similarities.vertex(model, current, other))) {
                        seen.add(other);
                        queue.add(other);
                    }
                }
            }
            components.add(component);
        }
        return components;
    }

    private boolean edgesCanCombine(List<Integer> first, List<Integer> second) {
        List<Integer> combined = new ArrayList<>(first);
        combined.addAll(second);
        Set<Integer> graphIndexes = new HashSet<>();
        for (int edge : combined) {
            if (!graphIndexes.add(model.edge(edge).graphIndex())) return false;
        }
        for (int a : first) {
            for (int b : second) {
                Similarity similarity = similarities.edge(model, a, b);
                if (similarity.isKnown() && similarity.knownValue() == 0.0) return false;
                if (requireEdgeEvidence && !similarity.isKnown()) return false;
            }
        }
        return true;
    }

    public void detachVertex(State state, int vertex) {
        int formerGroup = state.vertexGroup(vertex);
        state.setVertexGroup(vertex, state.nextVertexGroup());
        if (requireVertexEvidence) {
            // The removed vertex may have been the only bridge (A~B~C without B): split the rest.
            List<List<Integer>> components = evidenceComponents(vertexGroupMembers(state, formerGroup));
            for (int i = 1; i < components.size(); i++) {
                int group = state.nextVertexGroup();
                for (int member : components.get(i)) state.setVertexGroup(member, group);
            }
        }
        splitInconsistentEdgeGroups(state);
    }

    public void detachEdge(State state, int edge) {
        state.setEdgeGroup(edge, state.nextEdgeGroup());
    }

    private void splitInconsistentEdgeGroups(State state) {
        for (int group : distinctEdgeGroups(state)) {
            List<Integer> members = edgeGroupMembers(state, group);
            if (members.size() > 1 && !edgeGroupConsistent(state, members)) {
                for (int edge : members) detachEdge(state, edge);
            }
        }
    }

    private boolean edgeGroupConsistent(State state, List<Integer> members) {
        if (members.size() < 2) return true;
        int first = members.getFirst();
        EdgeRef<V, E> reference = model.edge(first);
        int expectedA = state.vertexGroup(model.vertexIndex(reference.graphIndex(), reference.edge().source()));
        int expectedB = state.vertexGroup(model.vertexIndex(reference.graphIndex(), reference.edge().target()));

        for (int i = 1; i < members.size(); i++) {
            EdgeRef<V, E> edge = model.edge(members.get(i));
            int a = state.vertexGroup(model.vertexIndex(edge.graphIndex(), edge.edge().source()));
            int b = state.vertexGroup(model.vertexIndex(edge.graphIndex(), edge.edge().target()));
            boolean direct = a == expectedA && b == expectedB;
            boolean reversed = model.directedness() == Directedness.UNDIRECTED && a == expectedB && b == expectedA;
            if (!direct && !reversed) return false;
        }
        return true;
    }

    /** Merged vertex groups that are not connected through strong evidence pairs. */
    public int unsupportedVertexGroups(State state) {
        int count = 0;
        for (int group : distinctVertexGroups(state)) {
            List<Integer> members = vertexGroupMembers(state, group);
            if (members.size() > 1 && !connectedByEvidence(members)) count++;
        }
        return count;
    }

    public boolean validate(State state) {
        for (int group : distinctVertexGroups(state)) {
            List<Integer> members = vertexGroupMembers(state, group);
            Set<Integer> graphs = new HashSet<>();
            for (int vertex : members) {
                if (!graphs.add(model.vertex(vertex).graphIndex())) return false;
            }
            for (int i = 0; i < members.size(); i++) {
                for (int j = i + 1; j < members.size(); j++) {
                    Similarity similarity = similarities.vertex(model, members.get(i), members.get(j));
                    if (similarity.isKnown() && similarity.knownValue() == 0.0) return false;
                }
            }
            if (requireVertexEvidence && members.size() > 1 && !connectedByEvidence(members)) return false;
        }
        for (int group : distinctEdgeGroups(state)) {
            List<Integer> members = edgeGroupMembers(state, group);
            Set<Integer> graphs = new HashSet<>();
            for (int edge : members) {
                if (!graphs.add(model.edge(edge).graphIndex())) return false;
            }
            for (int i = 0; i < members.size(); i++) {
                for (int j = i + 1; j < members.size(); j++) {
                    Similarity similarity = similarities.edge(model, members.get(i), members.get(j));
                    if (similarity.isKnown() && similarity.knownValue() == 0.0) return false;
                    if (requireEdgeEvidence && !similarity.isKnown()) return false;
                }
            }
            if (!edgeGroupConsistent(state, members)) return false;
        }
        return true;
    }

    public static List<Integer> vertexGroupMembers(State state, int group) {
        List<Integer> members = new ArrayList<>();
        for (int i = 0; i < state.vertexCount(); i++) {
            if (state.vertexGroup(i) == group) members.add(i);
        }
        return members;
    }

    public static List<Integer> edgeGroupMembers(State state, int group) {
        List<Integer> members = new ArrayList<>();
        for (int i = 0; i < state.edgeCount(); i++) {
            if (state.edgeGroup(i) == group) members.add(i);
        }
        return members;
    }

    public static Set<Integer> distinctVertexGroups(State state) {
        Set<Integer> groups = new HashSet<>();
        for (int i = 0; i < state.vertexCount(); i++) groups.add(state.vertexGroup(i));
        return groups;
    }

    public static Set<Integer> distinctEdgeGroups(State state) {
        Set<Integer> groups = new HashSet<>();
        for (int i = 0; i < state.edgeCount(); i++) groups.add(state.edgeGroup(i));
        return groups;
    }
}
