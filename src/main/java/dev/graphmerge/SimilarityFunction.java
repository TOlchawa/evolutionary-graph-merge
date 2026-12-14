package dev.graphmerge;

import java.util.Objects;
import java.util.function.BiFunction;

/** Supplies symmetric identity evidence for two elements from different input graphs. */
@FunctionalInterface
public interface SimilarityFunction<T> {
    Similarity similarity(T first, T second);

    static <T> SimilarityFunction<T> unknown() {
        return (first, second) -> Similarity.unknown();
    }

    /** Adapter for user functions returning Double, where null or -1 means unknown. */
    static <T> SimilarityFunction<T> fromNullable(BiFunction<T, T, Double> function) {
        Objects.requireNonNull(function, "function");
        return (first, second) -> Similarity.fromNullable(function.apply(first, second));
    }
}
