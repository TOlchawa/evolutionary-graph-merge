package dev.graphmerge;

import java.util.List;
import java.util.Objects;

/**
 * Immutable input for one continuous-mode cycle. A new snapshot may contain different graphs,
 * a different graph count, and completely new similarity functions.
 */
public record GraphMergeSnapshot<V, E>(
        long revision,
        Directedness directedness,
        List<Graph<V, E>> graphs,
        SimilarityFunction<VertexRef<V>> vertexSimilarity,
        SimilarityFunction<EdgeRef<V, E>> edgeSimilarity) {

    public GraphMergeSnapshot {
        if (revision < 0) throw new IllegalArgumentException("revision must be non-negative");
        Objects.requireNonNull(directedness, "directedness");
        graphs = List.copyOf(graphs);
        Objects.requireNonNull(vertexSimilarity, "vertexSimilarity");
        Objects.requireNonNull(edgeSimilarity, "edgeSimilarity");
        for (Graph<V, E> graph : graphs) {
            if (graph.directedness() != directedness) {
                throw new IllegalArgumentException("Snapshot directedness does not match an input graph");
            }
        }
    }

    /** Creates a snapshot with revision zero; for an empty graph list use the full constructor. */
    public static <V, E> GraphMergeSnapshot<V, E> of(
            List<Graph<V, E>> graphs,
            SimilarityFunction<VertexRef<V>> vertexSimilarity,
            SimilarityFunction<EdgeRef<V, E>> edgeSimilarity) {
        if (graphs.isEmpty()) {
            throw new IllegalArgumentException("Use the full constructor to specify directedness for an empty input");
        }
        return new GraphMergeSnapshot<>(
                0, graphs.getFirst().directedness(), graphs, vertexSimilarity, edgeSimilarity);
    }

    public GraphMergeSnapshot<V, E> withRevision(long newRevision) {
        return new GraphMergeSnapshot<>(
                newRevision, directedness, graphs, vertexSimilarity, edgeSimilarity);
    }
}
