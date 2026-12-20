package dev.graphmerge.labels;

/** Behaviour switches of a {@link LabelSchema}. */
public enum LabelOption {
    /**
     * Blank text and empty arrays mean "no data" and give an unknown score for that key. On by
     * default; turning it off compares blank values like any other.
     */
    BLANK_IS_UNKNOWN,

    /**
     * Invalid input throws instead of giving an unknown score: NaN in a real value or array, and
     * arrays of different lengths under {@link ArrayMatch#COSINE}.
     */
    STRICT_INPUT
}
