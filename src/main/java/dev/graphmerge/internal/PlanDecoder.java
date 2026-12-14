package dev.graphmerge.internal;

import dev.graphmerge.EdgeGroup;
import dev.graphmerge.EdgeRef;
import dev.graphmerge.MergePlan;
import dev.graphmerge.VertexGroup;
import dev.graphmerge.VertexRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PlanDecoder<V, E> {
    private final Model<V, E> model;

    public PlanDecoder(Model<V, E> model) {
        this.model = model;
    }

    public MergePlan<V, E> decode(State state) {
        List<Integer> vertexLabels = Operators.distinctVertexGroups(state).stream()
                .sorted(Comparator.comparingInt(label -> Operators.vertexGroupMembers(state, label).getFirst()))
                .toList();
        Map<Integer, Integer> vertexLabelToIndex = new HashMap<>();
        List<VertexGroup<V>> vertexGroups = new ArrayList<>();
        for (int label : vertexLabels) {
            vertexLabelToIndex.put(label, vertexGroups.size());
            List<VertexRef<V>> members = Operators.vertexGroupMembers(state, label).stream()
                    .map(model::vertex)
                    .toList();
            vertexGroups.add(new VertexGroup<>(members));
        }

        List<Integer> edgeLabels = Operators.distinctEdgeGroups(state).stream()
                .sorted(Comparator.comparingInt(label -> Operators.edgeGroupMembers(state, label).getFirst()))
                .toList();
        List<EdgeGroup<V, E>> edgeGroups = new ArrayList<>();
        for (int label : edgeLabels) {
            List<Integer> memberIndexes = Operators.edgeGroupMembers(state, label);
            List<EdgeRef<V, E>> members = memberIndexes.stream().map(model::edge).toList();
            EdgeRef<V, E> first = members.getFirst();
            int endpointA = vertexLabelToIndex.get(state.vertexGroup(
                    model.vertexIndex(first.graphIndex(), first.edge().source())));
            int endpointB = vertexLabelToIndex.get(state.vertexGroup(
                    model.vertexIndex(first.graphIndex(), first.edge().target())));
            edgeGroups.add(new EdgeGroup<>(members, endpointA, endpointB));
        }
        return new MergePlan<>(model.directedness(), vertexGroups, edgeGroups);
    }
}
