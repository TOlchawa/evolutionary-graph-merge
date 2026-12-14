package dev.graphmerge;

/** Counters describing user-function calls and cached similarity lookups. */
public record SimilarityStatistics(
        long functionCalls,
        long cacheHits,
        long knownResults,
        long unknownResults) {
}
