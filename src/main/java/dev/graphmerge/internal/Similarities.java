package dev.graphmerge.internal;

import dev.graphmerge.EdgeRef;
import dev.graphmerge.Similarity;
import dev.graphmerge.SimilarityFunction;
import dev.graphmerge.SimilarityStatistics;
import dev.graphmerge.VertexRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Eagerly discovers available cross-graph evidence and caches every user-function result. */
public final class Similarities<V, E> {
    private final Cache<VertexRef<V>> vertexCache;
    private final Cache<EdgeRef<V, E>> edgeCache;
    private final List<IntegerPair> positiveVertexPairs = new ArrayList<>();
    private final List<IntegerPair> positiveEdgePairs = new ArrayList<>();

    public Similarities(
            Model<V, E> model,
            SimilarityFunction<VertexRef<V>> vertexFunction,
            SimilarityFunction<EdgeRef<V, E>> edgeFunction) {
        vertexCache = new Cache<>(Objects.requireNonNull(vertexFunction, "vertexFunction"));
        edgeCache = new Cache<>(Objects.requireNonNull(edgeFunction, "edgeFunction"));

        for (int first = 0; first < model.vertexCount(); first++) {
            for (int second = first + 1; second < model.vertexCount(); second++) {
                if (model.vertex(first).graphIndex() == model.vertex(second).graphIndex()) continue;
                Similarity similarity = vertex(first, second, model);
                if (similarity.isKnown() && similarity.knownValue() > 0.5) {
                    positiveVertexPairs.add(new IntegerPair(first, second));
                }
            }
        }
        for (int first = 0; first < model.edgeCount(); first++) {
            for (int second = first + 1; second < model.edgeCount(); second++) {
                if (model.edge(first).graphIndex() == model.edge(second).graphIndex()) continue;
                Similarity similarity = edge(model, first, second);
                if (similarity.isKnown() && similarity.knownValue() > 0.5) {
                    positiveEdgePairs.add(new IntegerPair(first, second));
                }
            }
        }
    }

    public Similarity vertex(Model<V, E> model, int first, int second) {
        return vertex(first, second, model);
    }

    private Similarity vertex(int first, int second, Model<V, E> model) {
        return vertexCache.get(model.vertex(first), model.vertex(second));
    }

    public Similarity edge(Model<V, E> model, int first, int second) {
        return edgeCache.get(model.edge(first), model.edge(second));
    }

    public List<IntegerPair> positiveVertexPairs() { return positiveVertexPairs; }
    public List<IntegerPair> positiveEdgePairs() { return positiveEdgePairs; }

    public SimilarityStatistics statistics() {
        return new SimilarityStatistics(
                vertexCache.functionCalls + edgeCache.functionCalls,
                vertexCache.cacheHits + edgeCache.cacheHits,
                vertexCache.knownResults + edgeCache.knownResults,
                vertexCache.unknownResults + edgeCache.unknownResults);
    }

    private static final class Cache<T> {
        private final SimilarityFunction<T> function;
        private final Map<UnorderedPair<T>, Similarity> values = new HashMap<>();
        private long functionCalls;
        private long cacheHits;
        private long knownResults;
        private long unknownResults;

        private Cache(SimilarityFunction<T> function) {
            this.function = function;
        }

        private Similarity get(T first, T second) {
            UnorderedPair<T> key = new UnorderedPair<>(first, second);
            Similarity cached = values.get(key);
            if (cached != null) {
                cacheHits++;
                return cached;
            }
            Similarity result = Objects.requireNonNull(
                    function.similarity(first, second),
                    "SimilarityFunction must not return null; use Similarity.unknown()");
            functionCalls++;
            if (result.isKnown()) knownResults++; else unknownResults++;
            values.put(key, result);
            return result;
        }
    }

    private record UnorderedPair<T>(T first, T second) {
        @Override
        public boolean equals(Object object) {
            if (!(object instanceof UnorderedPair<?> other)) return false;
            return (first.equals(other.first) && second.equals(other.second))
                    || (first.equals(other.second) && second.equals(other.first));
        }

        @Override
        public int hashCode() {
            return first.hashCode() + second.hashCode();
        }
    }
}
