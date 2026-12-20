package dev.graphmerge;

import java.util.Objects;
import java.util.OptionalInt;

/** Best plan plus execution diagnostics. */
public record EvolutionResult<V, E>(
        MergePlan<V, E> bestPlan,
        Fitness bestFitness,
        int generationsRun,
        long fitnessEvaluations,
        SimilarityStatistics similarityStatistics,
        OptionalInt unsupportedVertexGroups) {

    /**
     * {@code unsupportedVertexGroups}: with {@link MergeSafeguard#REPORT_UNSUPPORTED_GROUPS}, how many
     * merged vertex groups are not connected through strong evidence; empty without that flag.
     */
    public EvolutionResult {
        Objects.requireNonNull(bestPlan, "bestPlan");
        Objects.requireNonNull(bestFitness, "bestFitness");
        Objects.requireNonNull(similarityStatistics, "similarityStatistics");
        Objects.requireNonNull(unsupportedVertexGroups, "unsupportedVertexGroups");
        if (unsupportedVertexGroups.isPresent() && unsupportedVertexGroups.getAsInt() < 0) {
            throw new IllegalArgumentException("unsupportedVertexGroups cannot be negative");
        }
        if (generationsRun < 0 || fitnessEvaluations < 0) {
            throw new IllegalArgumentException("Execution counters must be non-negative");
        }
    }

    /** The constructor of earlier versions: nothing reported. */
    public EvolutionResult(
            MergePlan<V, E> bestPlan,
            Fitness bestFitness,
            int generationsRun,
            long fitnessEvaluations,
            SimilarityStatistics similarityStatistics) {
        this(bestPlan, bestFitness, generationsRun, fitnessEvaluations, similarityStatistics, OptionalInt.empty());
    }
}
