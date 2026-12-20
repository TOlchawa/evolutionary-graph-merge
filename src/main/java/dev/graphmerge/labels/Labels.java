package dev.graphmerge.labels;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Immutable labels: key to typed value. Equal when the keys and values are equal. */
public final class Labels {
    private static final Labels EMPTY = new Labels(Map.of());

    private final Map<String, LabelValue> values;

    private Labels(Map<String, LabelValue> values) {
        this.values = values;
    }

    public static Labels empty() {
        return EMPTY;
    }

    /** The default shape: every value is text. */
    public static Labels ofStrings(Map<String, String> values) {
        Objects.requireNonNull(values, "values");
        Builder builder = builder();
        values.forEach(builder::text);
        return builder.build();
    }

    public static Labels of(Map<String, ? extends LabelValue> values) {
        Objects.requireNonNull(values, "values");
        Builder builder = builder();
        values.forEach(builder::put);
        return builder.build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public Optional<LabelValue> get(String key) {
        return Optional.ofNullable(values.get(key));
    }

    public Set<String> keys() {
        return values.keySet();
    }

    public Map<String, LabelValue> asMap() {
        return values;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Labels labels && values.equals(labels.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return "Labels" + values;
    }

    public static final class Builder {
        private final Map<String, LabelValue> values = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder put(String key, LabelValue value) {
            values.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
            return this;
        }

        public Builder text(String key, String value) { return put(key, new Text(value)); }
        public Builder integer(String key, long value) { return put(key, new IntValue(value)); }
        public Builder real(String key, double value) { return put(key, new RealValue(value)); }
        public Builder ints(String key, int... value) { return put(key, new IntArray(value)); }
        public Builder reals(String key, double... value) { return put(key, new RealArray(value)); }

        public Labels build() {
            return values.isEmpty() ? EMPTY : new Labels(Collections.unmodifiableMap(new LinkedHashMap<>(values)));
        }
    }
}
