package dev.graphmerge.labels;

/** How two arrays are compared. */
public enum ArrayMatch {
    /** The same contents in the same order give 1, anything else 0. */
    EXACT,
    /** The arrays as sets: size of the intersection divided by the size of the union. */
    JACCARD,
    /** Cosine of the angle between the arrays as vectors, clamped to [0,1]. Lengths must match. */
    COSINE
}
