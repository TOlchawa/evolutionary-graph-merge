package dev.graphmerge;

import java.util.OptionalDouble;

/** A known probability in [0,1], or an explicit unknown value. */
public final class Similarity {
    private static final Similarity UNKNOWN = new Similarity(0.0, false);

    private final double value;
    private final boolean known;

    private Similarity(double value, boolean known) {
        this.value = value;
        this.known = known;
    }

    public static Similarity known(double probability) {
        if (!Double.isFinite(probability) || probability < 0.0 || probability > 1.0) {
            throw new IllegalArgumentException("Similarity must be finite and in [0,1]: " + probability);
        }
        return new Similarity(probability, true);
    }

    public static Similarity unknown() {
        return UNKNOWN;
    }

    /** Maps null and -1 to unknown; all other values are validated as probabilities. */
    public static Similarity fromNullable(Double value) {
        if (value == null || value == -1.0) {
            return unknown();
        }
        return known(value);
    }

    public boolean isKnown() {
        return known;
    }

    public OptionalDouble value() {
        return known ? OptionalDouble.of(value) : OptionalDouble.empty();
    }

    public double knownValue() {
        if (!known) {
            throw new IllegalStateException("Similarity is unknown");
        }
        return value;
    }

    @Override
    public String toString() {
        return known ? Double.toString(value) : "UNKNOWN";
    }
}
