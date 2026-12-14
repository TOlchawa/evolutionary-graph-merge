package dev.graphmerge.internal;

import dev.graphmerge.EdgeGroup;
import dev.graphmerge.EdgeRef;
import dev.graphmerge.MergePlan;
import dev.graphmerge.VertexGroup;
import dev.graphmerge.VertexRef;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/** Rebases a previous plan onto the current graph indexes and current hard constraints. */
public final class PlanImporter<V, E> {
    private final Model<V, E> model;
    private final Operators<V, E> operators;

    public PlanImporter(Model<V, E> model, Operators<V, E> operators) {
        this.model = model;
        this.operators = operators;
    }

    public State importPlan(MergePlan<V, E> previous) {
        State state = State.singletons(model.vertexCount(), model.edgeCount());
        if (previous.directedness() != model.directedness()) return state;

        for (VertexGroup<V> group : previous.vertexGroups()) {
            List<Integer> present = new ArrayList<>();
            for (VertexRef<V> member : group.members()) {
                OptionalInt index = model.findVertex(member);
                if (index.isPresent()) present.add(index.getAsInt());
            }
            for (int i = 1; i < present.size(); i++) {
                operators.tryMergeVertices(state, present.getFirst(), present.get(i));
            }
        }

        for (EdgeGroup<V, E> group : previous.edgeGroups()) {
            List<Integer> present = new ArrayList<>();
            for (EdgeRef<V, E> member : group.members()) {
                OptionalInt index = model.findEdge(member);
                if (index.isPresent()) present.add(index.getAsInt());
            }
            for (int i = 1; i < present.size(); i++) {
                operators.tryMergeEdges(state, present.getFirst(), present.get(i));
            }
        }
        return state;
    }
}
