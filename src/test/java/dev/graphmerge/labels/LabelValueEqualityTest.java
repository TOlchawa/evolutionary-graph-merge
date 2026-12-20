package dev.graphmerge.labels;

import nl.jqno.equalsverifier.EqualsVerifier;
import nl.jqno.equalsverifier.Warning;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The hard requirement of the labels package: arrays compare by value, never by reference. */
class LabelValueEqualityTest {

    @Test
    void arraysWithTheSameContentsAreEqualAndHashAlike() {
        IntArray a = new IntArray(1, 2, 3);
        IntArray b = new IntArray(new int[] {1, 2, 3});
        RealArray c = new RealArray(0.5, 1.5);
        RealArray d = new RealArray(new double[] {0.5, 1.5});

        assertNotSame(a, b);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertEquals(c, d);
        assertEquals(c.hashCode(), d.hashCode());
    }

    @Test
    void equalsAndHashCodeFollowTheirContract() {
        // EqualsVerifier checks reflexivity, symmetry, transitivity, null and hashCode consistency.
        EqualsVerifier.forClass(IntArray.class).verify();
        EqualsVerifier.forClass(RealArray.class).verify();
        // The constructors reject null, so a null field cannot exist.
        EqualsVerifier.forClass(Text.class).suppress(Warning.NULL_FIELDS).verify();
        EqualsVerifier.forClass(IntValue.class).verify();
        // RealValue is left out on purpose: its constructor stores -0.0 as 0.0, which EqualsVerifier
        // reads as "equals uses == instead of Double.compare". The zeros are tested by hand below.
        EqualsVerifier.forClass(Labels.class).suppress(Warning.NULL_FIELDS).verify();
    }

    @Test
    void hashCollectionsFindArraysByValue() {
        Set<LabelValue> set = new HashSet<>();
        set.add(new IntArray(4, 5));
        set.add(new IntArray(4, 5));
        assertEquals(1, set.size());

        Map<LabelValue, String> map = new HashMap<>();
        map.put(new RealArray(1.0, 2.0), "found");
        assertEquals("found", map.get(new RealArray(1.0, 2.0)));
    }

    @Test
    void changingTheInputArrayDoesNotChangeTheLabel() {
        int[] ints = {1, 2, 3};
        IntArray label = new IntArray(ints);
        int hash = label.hashCode();
        ints[0] = 99;
        assertEquals(new IntArray(1, 2, 3), label);
        assertEquals(hash, label.hashCode());

        double[] reals = {1.0, 2.0};
        RealArray real = new RealArray(reals);
        reals[1] = 99.0;
        assertEquals(new RealArray(1.0, 2.0), real);
    }

    @Test
    void changingTheReturnedArrayDoesNotChangeTheLabel() {
        IntArray label = new IntArray(1, 2, 3);
        label.toArray()[0] = 99;
        assertEquals(1, label.get(0));

        RealArray real = new RealArray(1.0, 2.0);
        real.toArray()[0] = 99.0;
        assertEquals(1.0, real.get(0));
    }

    @Test
    void differentLengthsOrOneDifferentElementAreNotEqual() {
        assertNotEquals(new IntArray(1, 2), new IntArray(1, 2, 3));
        assertNotEquals(new IntArray(1, 2, 3), new IntArray(1, 2, 4));
        assertNotEquals(new RealArray(1.0), new RealArray(1.0, 1.0));
        assertNotEquals(new RealArray(1.0, 2.0), new RealArray(1.0, 2.5));
        assertNotEquals(new IntArray(1), new RealArray(1.0), "different types are never equal");
    }

    @Test
    void bothZerosAreTheSameValueAndNaNIsBlank() {
        assertEquals(new RealArray(0.0, 1.0), new RealArray(-0.0, 1.0));
        assertEquals(new RealArray(0.0).hashCode(), new RealArray(-0.0).hashCode());
        assertEquals(new RealValue(0.0), new RealValue(-0.0));
        assertTrue(new RealArray(1.0, Double.NaN).isBlank());
        assertTrue(new RealValue(Double.NaN).isBlank());
    }

    @Test
    void labelsWithEqualArraysAreEqual() {
        Labels first = Labels.builder().text("name", "robot-7").ints("tags", 1, 2).reals("embedding", 0.1, 0.2).build();
        Labels second = Labels.builder().text("name", "robot-7").ints("tags", 1, 2).reals("embedding", 0.1, 0.2).build();
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    void labelsAreImmutable() {
        Labels labels = Labels.ofStrings(Map.of("name", "robot-7"));
        assertThrows(UnsupportedOperationException.class, () -> labels.asMap().put("x", new Text("y")));
    }
}
