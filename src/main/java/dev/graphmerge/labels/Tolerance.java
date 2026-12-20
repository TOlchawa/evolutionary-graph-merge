package dev.graphmerge.labels;

/**
 * How far apart two real values may be and still describe the same thing. Within the tolerance
 * the score falls linearly from 1 (equal) to 0.5 (at the edge); beyond it the score is 0.
 */
public record Tolerance(double absolute) {
    public Tolerance {
        if (!Double.isFinite(absolute) || absolute <= 0.0) {
            throw new IllegalArgumentException("Tolerance must be finite and positive: " + absolute);
        }
    }

    public static Tolerance absolute(double value) {
        return new Tolerance(value);
    }

    double score(double first, double second) {
        double distance = Math.abs(first - second);
        // Divide first: 0.5 * distance can underflow to 0 when the tolerance is tiny.
        return distance > absolute ? 0.0 : 1.0 - 0.5 * (distance / absolute);
    }
}
