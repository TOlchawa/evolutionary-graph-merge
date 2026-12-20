package dev.graphmerge.labels;

/**
 * A real value. {@code -0.0} is stored as {@code 0.0}: a record compares doubles by their bits,
 * so without that the two zeros would be different values. NaN is allowed and means "no data".
 */
public record RealValue(double value) implements LabelValue {
    public RealValue {
        if (value == 0.0) value = 0.0;
    }

    @Override
    public boolean isBlank() {
        return Double.isNaN(value);
    }
}
