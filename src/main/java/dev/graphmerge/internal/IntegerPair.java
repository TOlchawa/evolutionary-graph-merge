package dev.graphmerge.internal;

public record IntegerPair(int first, int second) {
    public IntegerPair {
        if (first < 0 || second < 0 || first == second) {
            throw new IllegalArgumentException("A pair requires two different non-negative indexes");
        }
    }
}
