package dev.graphmerge.labels;

import java.util.Objects;

/** A text value. Blank when empty or whitespace only (also Unicode whitespace). */
public record Text(String value) implements LabelValue {
    public Text {
        Objects.requireNonNull(value, "value");
    }

    @Override
    public boolean isBlank() {
        return value.isBlank();
    }
}
