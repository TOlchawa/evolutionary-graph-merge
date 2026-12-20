package dev.graphmerge.labels;

/**
 * One label value. The hierarchy is sealed, so a {@code switch} over it must handle every type and
 * the compiler points at each place to update when a type is added.
 *
 * <p>Every implementation is immutable and compares by value: two arrays with the same contents
 * are equal and have the same hash code.</p>
 */
public sealed interface LabelValue permits Text, IntValue, RealValue, IntArray, RealArray {
    /** Whether the value carries no data: empty or whitespace text, an empty array, or NaN. */
    boolean isBlank();
}
