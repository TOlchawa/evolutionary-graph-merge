package dev.graphmerge.labels;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.DoubleStream;

/**
 * An immutable array of real numbers that compares by value.
 *
 * <p>{@code Arrays.equals(double[])} compares the bits of each number, so {@code 0.0} and
 * {@code -0.0} would differ while NaN would equal NaN; the opposite of {@code ==}. The constructor
 * therefore stores {@code -0.0} as {@code 0.0}. An array that is empty or holds a NaN is blank:
 * it carries no usable data. Infinite values are rejected: they would turn the
 * cosine into NaN.</p>
 */
public final class RealArray implements LabelValue {
    private final double[] values;

    public RealArray(double... values) {
        double[] copy = Objects.requireNonNull(values, "values").clone();
        for (int i = 0; i < copy.length; i++) {
            if (Double.isInfinite(copy[i])) {
                throw new IllegalArgumentException("A label value must be finite or NaN: " + copy[i]);
            }
            if (copy[i] == 0.0) copy[i] = 0.0;
        }
        this.values = copy;
    }

    public int length() {
        return values.length;
    }

    public double get(int index) {
        return values[index];
    }

    /** A copy of the values; changing it does not change this label. */
    public double[] toArray() {
        return values.clone();
    }

    public DoubleStream stream() {
        return Arrays.stream(values);
    }

    @Override
    public boolean isBlank() {
        return values.length == 0 || Arrays.stream(values).anyMatch(Double::isNaN);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RealArray array && Arrays.equals(values, array.values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }

    @Override
    public String toString() {
        return "RealArray" + Arrays.toString(values);
    }
}
