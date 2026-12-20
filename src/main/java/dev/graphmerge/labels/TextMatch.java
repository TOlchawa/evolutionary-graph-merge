package dev.graphmerge.labels;

/** How two texts are compared. Both ignore case and surrounding whitespace. */
public enum TextMatch {
    /** Equal texts give 1, different texts give 0 (a contradiction). */
    EXACT,
    /**
     * Equal texts give 1; when one text is the beginning of the other (a label read only in part)
     * the score is {@code 0.5 + 0.5 * shorter / longer}; otherwise 0. An empty side never matches:
     * the empty string is a prefix of every text, so it would match everything.
     */
    PREFIX
}
