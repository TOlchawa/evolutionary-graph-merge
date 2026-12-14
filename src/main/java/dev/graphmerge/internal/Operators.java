package dev.graphmerge.internal;

import dev.graphmerge.Directedness;
import dev.graphmerge.EdgeRef;
import dev.graphmerge.Similarity;
import dev.graphmerge.VertexRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Consistency-preserving genotype operations. */
public final class Operators<V, E> {
    private final Model<V, E> model;
    private final Similarities<V, E> similarities;

    public Operators(Model<V, E> model, Similarities<V, E> similarities) {
        this.model = model;
        this.similarities = similarities;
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

        if (attemptEdgeMerge(state, firstMembers, secondMembers, secondGroup, false)) return true;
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
            boolean forceReversed) {
        State candidate = state.copy();
        for (int first : firstMembers) {
            for (int second : secondMembers) {
                EdgeRef<V, E> a = model.edge(first);
                EdgeRef<V, E> b = model.edge(second);
                int aSource = model.vertexIndex(a.graphIndex(), a.edge().source());
                int aTarget = model.vertexIndex(a.graphIndex(), a.edge().target());
                int bSource = model.vertexIndex(b.graphIndex(), b.edge().source());
                int bTarget = model.vertexIndex(b.graphIndex(), b.edge().target());

                boolean reversed = forceReversed;
                if (model.directedness() == Directedness.UNDIRECTED && !forceReversed) {
                    double direct = alignmentScore(candidate, aSource, bSource)
                            + alignmentScore(candidate, aTarget, bTarget);
                    double opposite = alignmentScore(candidate, aSource, bTarget)
                            + alignmentScore(candidate, aTarget, bSource);
                    reversed = opposite > direct;
                }

                boolean merged = reversed
                        ? tryMergeVertices(candidate, aSource, bTarget)
                            && tryMergeVertices(candidate, aTarget, bSource)
                        : tryMergeVertices(candidate, aSource, bSource)
                            && tryMergeVertices(candidate, aTarget, bTarget);
                if (!merged) return false;
            }
        }
        for (int edge : firstMembers) candidate.setEdgeGroup(edge, targetGroup);
        if (!validate(candidate)) return false;
        state.copyFrom(candidate);
        return true;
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
        for (int a : first) {
            for (int b : second) {
                Similarity similarity = similarities.vertex(model, a, b);
                if (similarity.isKnown() && similarity.knownValue() == 0.0) return false;
            }
        }
        return true;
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
            }
        }
        return true;
    }

    public void detachVertex(State state, int vertex) {
        state.setVertexGroup(vertex, state.nextVertexGroup());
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
