package dev.graphmerge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SimilarityTest {
    @Test
    void nullAndMinusOneMeanUnknown() {
        assertFalse(Similarity.fromNullable(null).isKnown());
        assertFalse(Similarity.fromNullable(-1.0).isKnown());
        assertTrue(Similarity.fromNullable(0.0).isKnown());
        assertTrue(Similarity.fromNullable(1.0).isKnown());
    }

    @Test
    void invalidProbabilitiesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Similarity.known(-0.01));
        assertThrows(IllegalArgumentException.class, () -> Similarity.known(1.01));
        assertThrows(IllegalArgumentException.class, () -> Similarity.known(Double.NaN));
        assertThrows(IllegalStateException.class, () -> Similarity.unknown().knownValue());
    }
}
