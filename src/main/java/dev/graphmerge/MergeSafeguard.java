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
    REQUIRE_EDGE_EVIDENCE
}
