package dev.graphmerge;

/**
 * Optional safeguards against merges that are not backed by evidence. Enable them with
 * {@link EvolutionConfig.Builder#safeguards(MergeSafeguard...)}; with none enabled the merger
 * behaves exactly as before. Ready-made sets are in {@link MergeSafeguards}.
 */
public enum MergeSafeguard {
    /**
     * Every merged vertex group must be connected through strong evidence: pairs with a known
     * similarity above {@link EvolutionConfig#minLinkEvidence()}. An unknown pair can still sit
     * inside a group (A~B and B~C let A and C be unknown), but no vertex may join a group without
     * its own strong link. This stops a matching edge from pulling an unsupported endpoint into a
     * merge.
     */
    REQUIRE_VERTEX_EVIDENCE,

    /** Every pair of edges in a merged edge group must have a known similarity (none unknown). */
    REQUIRE_EDGE_EVIDENCE,

    /**
     * Checks the symmetry the {@link SimilarityFunction} contract requires: the first time a pair
     * is compared, the function is also called with the arguments swapped, and a different answer
     * throws {@link IllegalStateException} naming the pair. Doubles the user-function calls.
     */
    CHECK_SYMMETRY,

    /**
     * Blocks nothing; {@link EvolutionResult#unsupportedVertexGroups()} reports how many merged
     * vertex groups are not connected through strong evidence. Use it to measure what
     * {@link #REQUIRE_VERTEX_EVIDENCE} would change before you enable it.
     */
    REPORT_UNSUPPORTED_GROUPS
}
