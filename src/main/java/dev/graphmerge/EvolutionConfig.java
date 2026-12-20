package dev.graphmerge;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Evolutionary and fitness parameters. Use the builder to override selected defaults. */
public record EvolutionConfig(
        int populationSize,
        int maxGenerations,
        int eliteCount,
        int tournamentSize,
        double crossoverRate,
        double mutationRate,
        int maxMutationsPerChild,
        int stagnationLimit,
        long randomSeed,
        double vertexWeight,
        double edgeWeight,
        double vertexMergeCost,
        double edgeMergeCost,
        List<Double> initialThresholds,
        Set<MergeSafeguard> safeguards,
        double minLinkEvidence) {

    /** Default for {@link #minLinkEvidence()}: a pair counts as evidence only when it pays for its own merge. */
    public static final double DEFAULT_MIN_LINK_EVIDENCE = 0.5;

    public EvolutionConfig {
        if (populationSize < 2) throw new IllegalArgumentException("populationSize must be at least 2");
        if (maxGenerations < 1) throw new IllegalArgumentException("maxGenerations must be positive");
        if (eliteCount < 1 || eliteCount >= populationSize) {
            throw new IllegalArgumentException("eliteCount must be in [1, populationSize)");
        }
        if (tournamentSize < 2 || tournamentSize > populationSize) {
            throw new IllegalArgumentException("tournamentSize must be in [2, populationSize]");
        }
        requireProbability(crossoverRate, "crossoverRate");
        requireProbability(mutationRate, "mutationRate");
        if (maxMutationsPerChild < 1) throw new IllegalArgumentException("maxMutationsPerChild must be positive");
        if (stagnationLimit < 0) throw new IllegalArgumentException("stagnationLimit cannot be negative");
        if (vertexWeight < 0 || edgeWeight < 0 || vertexMergeCost < 0 || edgeMergeCost < 0) {
            throw new IllegalArgumentException("Fitness weights and costs cannot be negative");
        }
        initialThresholds = List.copyOf(initialThresholds);
        if (initialThresholds.isEmpty()) throw new IllegalArgumentException("At least one initial threshold is required");
        for (double threshold : initialThresholds) requireProbability(threshold, "initialThreshold");
        Objects.requireNonNull(safeguards, "safeguards");
        EnumSet<MergeSafeguard> copy = EnumSet.noneOf(MergeSafeguard.class);
        for (MergeSafeguard safeguard : safeguards) copy.add(Objects.requireNonNull(safeguard, "safeguard"));
        safeguards = Collections.unmodifiableSet(copy);
        if (!Double.isFinite(minLinkEvidence) || minLinkEvidence < 0.0 || minLinkEvidence >= 1.0) {
            throw new IllegalArgumentException("minLinkEvidence must be finite and in [0,1)");
        }
    }

    /** The constructor of earlier versions: no safeguards. */
    public EvolutionConfig(
            int populationSize,
            int maxGenerations,
            int eliteCount,
            int tournamentSize,
            double crossoverRate,
            double mutationRate,
            int maxMutationsPerChild,
            int stagnationLimit,
            long randomSeed,
            double vertexWeight,
            double edgeWeight,
            double vertexMergeCost,
            double edgeMergeCost,
            List<Double> initialThresholds) {
        this(populationSize, maxGenerations, eliteCount, tournamentSize, crossoverRate, mutationRate,
                maxMutationsPerChild, stagnationLimit, randomSeed, vertexWeight, edgeWeight,
                vertexMergeCost, edgeMergeCost, initialThresholds, MergeSafeguards.NONE,
                DEFAULT_MIN_LINK_EVIDENCE);
    }

    public boolean has(MergeSafeguard safeguard) {
        return safeguards.contains(safeguard);
    }

    private static void requireProbability(double value, String name) {
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(name + " must be finite and in [0,1]");
        }
    }

    public static EvolutionConfig defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private int populationSize = 80;
        private int maxGenerations = 250;
        private int eliteCount = 2;
        private int tournamentSize = 3;
        private double crossoverRate = 0.85;
        private double mutationRate = 0.90;
        private int maxMutationsPerChild = 2;
        private int stagnationLimit = 60;
        private long randomSeed = 0;
        private double vertexWeight = 1.0;
        private double edgeWeight = 1.0;
        private double vertexMergeCost = 0.05;
        private double edgeMergeCost = 0.05;
        private List<Double> initialThresholds = List.of(0.5, 0.7, 0.9);
        private Set<MergeSafeguard> safeguards = MergeSafeguards.NONE;
        private double minLinkEvidence = DEFAULT_MIN_LINK_EVIDENCE;

        public Builder populationSize(int value) { populationSize = value; return this; }
        public Builder maxGenerations(int value) { maxGenerations = value; return this; }
        public Builder eliteCount(int value) { eliteCount = value; return this; }
        public Builder tournamentSize(int value) { tournamentSize = value; return this; }
        public Builder crossoverRate(double value) { crossoverRate = value; return this; }
        public Builder mutationRate(double value) { mutationRate = value; return this; }
        public Builder maxMutationsPerChild(int value) { maxMutationsPerChild = value; return this; }
        public Builder stagnationLimit(int value) { stagnationLimit = value; return this; }
        public Builder randomSeed(long value) { randomSeed = value; return this; }
        public Builder vertexWeight(double value) { vertexWeight = value; return this; }
        public Builder edgeWeight(double value) { edgeWeight = value; return this; }
        public Builder vertexMergeCost(double value) { vertexMergeCost = value; return this; }
        public Builder edgeMergeCost(double value) { edgeMergeCost = value; return this; }

        public Builder initialThresholds(double... values) {
            initialThresholds = Arrays.stream(values).boxed().toList();
            return this;
        }

        /** Replaces the enabled safeguards. The set is copied. */
        public Builder safeguards(Set<MergeSafeguard> values) {
            Objects.requireNonNull(values, "safeguards");
            EnumSet<MergeSafeguard> copy = EnumSet.noneOf(MergeSafeguard.class);
            copy.addAll(values);
            safeguards = copy;
            return this;
        }

        /** Replaces the enabled safeguards. */
        public Builder safeguards(MergeSafeguard... values) {
            return safeguards(new java.util.HashSet<>(Arrays.asList(values)));
        }

        /** A pair is strong evidence when its similarity is known and above this value. */
        public Builder minLinkEvidence(double value) { minLinkEvidence = value; return this; }

        public EvolutionConfig build() {
            return new EvolutionConfig(
                    populationSize, maxGenerations, eliteCount, tournamentSize,
                    crossoverRate, mutationRate, maxMutationsPerChild, stagnationLimit,
                    randomSeed, vertexWeight, edgeWeight, vertexMergeCost, edgeMergeCost,
                    initialThresholds, safeguards, minLinkEvidence);
        }
    }
}
