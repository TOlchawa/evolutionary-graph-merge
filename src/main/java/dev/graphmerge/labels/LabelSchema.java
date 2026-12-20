package dev.graphmerge.labels;

import dev.graphmerge.Similarity;
import dev.graphmerge.SimilarityFunction;
import dev.graphmerge.VertexRef;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Says how each label key is compared and turns {@link Labels} into a {@link SimilarityFunction}.
 *
 * <p>Every declared key present on both sides gives a score. A score of 0 on any key is a
 * contradiction and makes the whole result 0. Otherwise the result is the weighted mean of the
 * scores. A key missing on either side, or blank under {@link LabelOption#BLANK_IS_UNKNOWN},
 * gives no score; with no score at all the result is unknown. A value of a different type than
 * the schema declares for its key is a programming error and throws.</p>
 */
public final class LabelSchema {
    private final Map<String, Rule> rules;
    private final TextMatch fallbackText;
    private final double fallbackWeight;
    private final Set<LabelOption> options;

    private LabelSchema(
            Map<String, Rule> rules, TextMatch fallbackText, double fallbackWeight, Set<LabelOption> options) {
        this.rules = rules;
        this.fallbackText = fallbackText;
        this.fallbackWeight = fallbackWeight;
        this.options = options;
    }

    /** Every key is text compared with {@link TextMatch#EXACT}; blank values are unknown. */
    public static LabelSchema defaults() {
        return builder().fallbackText(TextMatch.EXACT).build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public Set<LabelOption> options() {
        return options;
    }

    /** A similarity function over any type that carries labels. */
    public <T> SimilarityFunction<T> similarity(Function<? super T, Labels> labels) {
        Objects.requireNonNull(labels, "labels");
        return (first, second) -> compare(labels.apply(first), labels.apply(second));
    }

    /** A vertex similarity function for {@link dev.graphmerge.EvolutionaryGraphMerger}. */
    public <V> SimilarityFunction<VertexRef<V>> vertices(Function<? super V, Labels> labels) {
        Objects.requireNonNull(labels, "labels");
        return similarity(ref -> labels.apply(ref.vertex()));
    }

    public Similarity compare(Labels first, Labels second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        Set<String> keys = keys(first, second);
        // Validate every value first, so an error never hides behind a missing key or behind a
        // contradiction found earlier, and the outcome does not depend on the declaration order.
        for (String key : keys) validate(key, first.get(key).orElse(null), second.get(key).orElse(null));

        double weighted = 0.0;
        double weights = 0.0;
        boolean contradiction = false;
        for (String key : keys) {
            LabelValue a = first.get(key).orElse(null);
            LabelValue b = second.get(key).orElse(null);
            if (a == null || b == null) continue;
            Rule rule = ruleFor(key, a, b);
            if (rule == null) continue;
            OptionalDouble score = score(rule, a, b);
            if (score.isEmpty()) continue;
            if (score.getAsDouble() == 0.0) contradiction = true;
            weighted += rule.weight() * score.getAsDouble();
            weights += rule.weight();
        }
        if (contradiction) return Similarity.known(0.0);
        return weights == 0.0 ? Similarity.unknown() : Similarity.known(Math.min(1.0, weighted / weights));
    }

    private Rule ruleFor(String key, LabelValue a, LabelValue b) {
        Rule rule = rules.get(key);
        if (rule != null) return rule;
        if (fallbackText == null || !(a instanceof Text) || !(b instanceof Text)) return null;
        return new Rule(Text.class, fallbackText, null, null, fallbackWeight);
    }

    private void validate(String key, LabelValue a, LabelValue b) {
        Rule rule = rules.get(key);
        if (rule == null) return;
        for (LabelValue value : new LabelValue[] {a, b}) {
            if (value == null) continue;
            requireType(key, rule, value);
            if (options.contains(LabelOption.STRICT_INPUT) && hasNaN(value)) {
                throw new IllegalArgumentException("NaN under label key '" + key + "'");
            }
        }
        if (options.contains(LabelOption.STRICT_INPUT) && rule.array() == ArrayMatch.COSINE
                && a != null && b != null && length(a) != length(b)) {
            throw new IllegalArgumentException("Label key '" + key + "': arrays of length "
                    + length(a) + " and " + length(b) + " cannot be compared by cosine");
        }
    }

    private static int length(LabelValue value) {
        return switch (value) {
            case IntArray array -> array.length();
            case RealArray array -> array.length();
            case Text text -> 1;
            case IntValue integer -> 1;
            case RealValue real -> 1;
        };
    }

    private Set<String> keys(Labels first, Labels second) {
        // Sorted, so validation and its error messages never depend on hash order.
        Set<String> keys = new TreeSet<>(rules.keySet());
        if (fallbackText == null) return keys;
        keys.addAll(first.keys());
        keys.addAll(second.keys());
        keys.addAll(rules.keySet());
        return keys;
    }

    /** Scores one key; empty means unknown. Values were validated by {@link #validate}. */
    private OptionalDouble score(Rule rule, LabelValue a, LabelValue b) {
        if (hasNaN(a) || hasNaN(b)) return OptionalDouble.empty();
        if (options.contains(LabelOption.BLANK_IS_UNKNOWN) && (a.isBlank() || b.isBlank())) {
            return OptionalDouble.empty();
        }
        return switch (a) {
            case Text text -> text(rule.text(), text.value(), ((Text) b).value());
            case IntValue value -> OptionalDouble.of(value.value() == ((IntValue) b).value() ? 1.0 : 0.0);
            case RealValue value -> OptionalDouble.of(rule.tolerance().score(value.value(), ((RealValue) b).value()));
            case IntArray array -> array(rule.array(),
                    array.stream().asDoubleStream().toArray(),
                    ((IntArray) b).stream().asDoubleStream().toArray());
            case RealArray array -> array(rule.array(), array.toArray(), ((RealArray) b).toArray());
        };
    }

    private static boolean hasNaN(LabelValue value) {
        return switch (value) {
            case RealValue real -> Double.isNaN(real.value());
            case RealArray array -> array.stream().anyMatch(Double::isNaN);
            case Text text -> false;
            case IntValue integer -> false;
            case IntArray array -> false;
        };
    }

    private static void requireType(String key, Rule rule, LabelValue value) {
        if (!rule.type().isInstance(value)) {
            throw new IllegalArgumentException("Label key '" + key + "' expects " + rule.type().getSimpleName()
                    + " but got " + value.getClass().getSimpleName());
        }
    }

    private static OptionalDouble text(TextMatch match, String first, String second) {
        String a = normalize(first);
        String b = normalize(second);
        // Before the equality test: two empty texts are equal, but an empty fragment is no reading.
        if (match == TextMatch.PREFIX && (a.isEmpty() || b.isEmpty())) return OptionalDouble.empty();
        if (a.equals(b)) return OptionalDouble.of(1.0);
        if (match == TextMatch.EXACT) return OptionalDouble.of(0.0);
        String shorter = a.length() <= b.length() ? a : b;
        String longer = a.length() <= b.length() ? b : a;
        if (!longer.startsWith(shorter)) return OptionalDouble.of(0.0);
        return OptionalDouble.of(0.5 + 0.5 * shorter.length() / longer.length());
    }

    /** strip() removes Unicode whitespace, the same set isBlank() ignores. */
    private static String normalize(String text) {
        return text.strip().toLowerCase(java.util.Locale.ROOT);
    }

    private static OptionalDouble array(ArrayMatch match, double[] a, double[] b) {
        return switch (match) {
            case EXACT -> OptionalDouble.of(Arrays.equals(a, b) ? 1.0 : 0.0);
            case JACCARD -> {
                Set<Double> first = new HashSet<>();
                for (double value : a) first.add(value);
                Set<Double> second = new HashSet<>();
                for (double value : b) second.add(value);
                Set<Double> union = new HashSet<>(first);
                union.addAll(second);
                if (union.isEmpty()) yield OptionalDouble.empty();
                first.retainAll(second);
                yield OptionalDouble.of((double) first.size() / union.size());
            }
            case COSINE -> {
                if (a.length != b.length) yield OptionalDouble.empty();
                // Each vector is divided by its largest absolute component first, so the squares
                // neither overflow ([1e200]) nor underflow ([1e-200]); the cosine does not change.
                double scaleA = maxAbs(a);
                double scaleB = maxAbs(b);
                if (scaleA == 0.0 || scaleB == 0.0) yield OptionalDouble.empty();
                double dot = 0.0;
                double normA = 0.0;
                double normB = 0.0;
                for (int i = 0; i < a.length; i++) {
                    double x = a[i] / scaleA;
                    double y = b[i] / scaleB;
                    dot += x * y;
                    normA += x * x;
                    normB += y * y;
                }
                yield OptionalDouble.of(Math.max(0.0, Math.min(1.0, dot / (Math.sqrt(normA) * Math.sqrt(normB)))));
            }
        };
    }

    private static double maxAbs(double[] values) {
        double max = 0.0;
        for (double value : values) max = Math.max(max, Math.abs(value));
        return max;
    }

    private record Rule(
            Class<? extends LabelValue> type, TextMatch text, Tolerance tolerance, ArrayMatch array, double weight) {
    }

    public static final class Builder {
        private final Map<String, Rule> rules = new LinkedHashMap<>();
        private TextMatch fallbackText;
        private final EnumSet<LabelOption> options = EnumSet.of(LabelOption.BLANK_IS_UNKNOWN);

        private Builder() {
        }

        public Builder text(String key, TextMatch match) { return text(key, match, 1.0); }
        public Builder text(String key, TextMatch match, double weight) {
            return add(key, new Rule(Text.class, Objects.requireNonNull(match, "match"), null, null, weight));
        }

        public Builder integer(String key) { return integer(key, 1.0); }
        public Builder integer(String key, double weight) {
            return add(key, new Rule(IntValue.class, null, null, null, weight));
        }

        public Builder real(String key, Tolerance tolerance) { return real(key, tolerance, 1.0); }
        public Builder real(String key, Tolerance tolerance, double weight) {
            return add(key, new Rule(RealValue.class, null, Objects.requireNonNull(tolerance, "tolerance"), null, weight));
        }

        public Builder intArray(String key, ArrayMatch match) { return intArray(key, match, 1.0); }
        public Builder intArray(String key, ArrayMatch match, double weight) {
            return add(key, new Rule(IntArray.class, null, null, Objects.requireNonNull(match, "match"), weight));
        }

        public Builder realArray(String key, ArrayMatch match) { return realArray(key, match, 1.0); }
        public Builder realArray(String key, ArrayMatch match, double weight) {
            return add(key, new Rule(RealArray.class, null, null, Objects.requireNonNull(match, "match"), weight));
        }

        /** Undeclared keys whose values are text on both sides are compared with this match. */
        public Builder fallbackText(TextMatch match) {
            fallbackText = Objects.requireNonNull(match, "match");
            return this;
        }

        /** Replaces the options; the default is {@link LabelOption#BLANK_IS_UNKNOWN} alone. */
        public Builder options(LabelOption... values) {
            options.clear();
            for (LabelOption option : values) options.add(Objects.requireNonNull(option, "option"));
            return this;
        }

        public LabelSchema build() {
            // Weights are divided by the largest one, so sums of weights stay small even when
            // each weight is huge (two weights of Double.MAX_VALUE would add up to infinity).
            // Undeclared keys under fallbackText weigh 1.0, so 1.0 takes part in the maximum: with
            // a declared weight of 10 a fallback key must weigh 0.1, not 1.
            double declared = rules.values().stream().mapToDouble(Rule::weight).max().orElse(1.0);
            double max = fallbackText != null ? Math.max(declared, 1.0) : declared;
            Map<String, Rule> scaled = new LinkedHashMap<>();
            rules.forEach((key, rule) -> scaled.put(key, new Rule(
                    rule.type(), rule.text(), rule.tolerance(), rule.array(), rule.weight() / max)));
            return new LabelSchema(
                    Collections.unmodifiableMap(scaled),
                    fallbackText,
                    1.0 / max,
                    Collections.unmodifiableSet(EnumSet.copyOf(options)));
        }

        private Builder add(String key, Rule rule) {
            Objects.requireNonNull(key, "key");
            if (!Double.isFinite(rule.weight()) || rule.weight() <= 0.0) {
                throw new IllegalArgumentException("Weight must be finite and positive: " + rule.weight());
            }
            if (rules.putIfAbsent(key, rule) != null) {
                throw new IllegalArgumentException("Label key declared twice: " + key);
            }
            return this;
        }
    }
}
