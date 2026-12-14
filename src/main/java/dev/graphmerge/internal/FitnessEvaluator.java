package dev.graphmerge.internal;

import dev.graphmerge.EvolutionConfig;
import dev.graphmerge.Fitness;
import dev.graphmerge.Similarity;

import java.util.List;

public final class FitnessEvaluator<V, E> {
    private final Model<V, E> model;
    private final Similarities<V, E> similarities;
    private final EvolutionConfig config;

    public FitnessEvaluator(Model<V, E> model, Similarities<V, E> similarities, EvolutionConfig config) {
        this.model = model;
        this.similarities = similarities;
        this.config = config;
    }

    public Fitness evaluate(State state) {
        double vertexEvidence = 0.0;
        for (int group : Operators.distinctVertexGroups(state)) {
            List<Integer> members = Operators.vertexGroupMembers(state, group);
            for (int i = 0; i < members.size(); i++) {
                for (int j = i + 1; j < members.size(); j++) {
                    Similarity similarity = similarities.vertex(model, members.get(i), members.get(j));
                    if (similarity.isKnown()) vertexEvidence += 2.0 * similarity.knownValue() - 1.0;
                }
            }
        }

        double edgeEvidence = 0.0;
        for (int group : Operators.distinctEdgeGroups(state)) {
            List<Integer> members = Operators.edgeGroupMembers(state, group);
            for (int i = 0; i < members.size(); i++) {
                for (int j = i + 1; j < members.size(); j++) {
                    Similarity similarity = similarities.edge(model, members.get(i), members.get(j));
                    if (similarity.isKnown()) edgeEvidence += 2.0 * similarity.knownValue() - 1.0;
                }
            }
        }

        int vertexMerges = state.vertexCount() - Operators.distinctVertexGroups(state).size();
        int edgeMerges = state.edgeCount() - Operators.distinctEdgeGroups(state).size();
        double vertexCost = config.vertexMergeCost() * vertexMerges;
        double edgeCost = config.edgeMergeCost() * edgeMerges;
        double weightedVertexEvidence = config.vertexWeight() * vertexEvidence;
        double weightedEdgeEvidence = config.edgeWeight() * edgeEvidence;
        double total = weightedVertexEvidence + weightedEdgeEvidence - vertexCost - edgeCost;

        return new Fitness(total, weightedVertexEvidence, weightedEdgeEvidence, vertexCost, edgeCost);
    }
}
