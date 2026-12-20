package dev.graphmerge.labels;

/** An integer value. Never blank. */
public record IntValue(long value) implements LabelValue {
    @Override
    public boolean isBlank() {
        return false;
    }
}
