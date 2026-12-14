package dev.graphmerge;

import java.util.Objects;

/** Best plan plus execution diagnostics. */
public record EvolutionResult<V, E>(
        MergePlan<V, E> bestPlan,
        Fitness bestFitness,
        int generationsRun,
        long fitnessEvaluations,
        SimilarityStatistics similarityStatistics) {

    public EvolutionResult {
        Objects.requireNonNull(bestPlan, "bestPlan");
        Objects.requireNonNull(bestFitness, "bestFitness");
        Objects.requireNonNull(similarityStatistics, "similarityStatistics");
        if (generationsRun < 0 || fitnessEvaluations < 0) {
            throw new IllegalArgumentException("Execution counters must be non-negative");
        }
    }
}
