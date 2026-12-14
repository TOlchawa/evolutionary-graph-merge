package dev.graphmerge;

/** Immutable fitness breakdown. Higher total values are better. */
public record Fitness(
        double total,
        double vertexEvidence,
        double edgeEvidence,
        double vertexMergeCost,
        double edgeMergeCost) implements Comparable<Fitness> {

    @Override
    public int compareTo(Fitness other) {
        return Double.compare(total, other.total);
    }
}
