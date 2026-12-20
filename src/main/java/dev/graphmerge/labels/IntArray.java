package dev.graphmerge.labels;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * An immutable array of integers that compares by value.
 *
 * <p>This is a class and not a record on purpose: a record with an {@code int[]} component compares
 * the array by reference, so two arrays with the same contents would not be equal. The array is
 * copied on the way in and never handed out, so nobody can change it after it is used as a key in
 * a {@code HashMap}.</p>
 */
public final class IntArray implements LabelValue {
    private final int[] values;

    public IntArray(int... values) {
        this.values = Objects.requireNonNull(values, "values").clone();
    }

    public int length() {
        return values.length;
    }

    public int get(int index) {
        return values[index];
    }

    /** A copy of the values; changing it does not change this label. */
    public int[] toArray() {
        return values.clone();
    }

    public IntStream stream() {
        return Arrays.stream(values);
    }

    @Override
    public boolean isBlank() {
        return values.length == 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof IntArray array && Arrays.equals(values, array.values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }

    @Override
    public String toString() {
        return "IntArray" + Arrays.toString(values);
    }
}
