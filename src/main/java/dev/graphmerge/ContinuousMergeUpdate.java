package dev.graphmerge;

import java.time.Instant;
import java.util.Objects;

/** Result of one completed continuous-mode cycle. */
public record ContinuousMergeUpdate<V, E>(
        long cycle,
        long inputRevision,
        int inputGraphCount,
        Instant completedAt,
        EvolutionResult<V, E> result) {

    public ContinuousMergeUpdate {
        if (cycle < 1 || inputRevision < 0 || inputGraphCount < 0) {
            throw new IllegalArgumentException("Invalid continuous update counters");
        }
        Objects.requireNonNull(completedAt, "completedAt");
        Objects.requireNonNull(result, "result");
    }

    public MergePlan<V, E> bestPlan() {
        return result.bestPlan();
    }

    public Fitness bestFitness() {
        return result.bestFitness();
    }
}
