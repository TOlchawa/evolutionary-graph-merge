package dev.graphmerge.labels;

import dev.graphmerge.Similarity;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Properties generated over many inputs; jqwik shrinks a failure to the smallest counterexample. */
class LabelPropertiesTest {
    private static final LabelSchema SCHEMA = LabelSchema.builder()
            .text("name", TextMatch.PREFIX)
            .real("width", Tolerance.absolute(0.5))
            .realArray("embedding", ArrayMatch.COSINE)
            .intArray("tags", ArrayMatch.JACCARD)
            .build();

    @Property
    void comparisonIsSymmetric(@ForAll("labels") Labels a, @ForAll("labels") Labels b) {
        assertEquals(describe(SCHEMA.compare(a, b)), describe(SCHEMA.compare(b, a)));
    }

    @Property
    void blankValuesAreAlwaysUnknown(@ForAll("labels") Labels other, @ForAll("blank") Labels blank) {
        assertFalse(SCHEMA.compare(blank, other).isKnown(), "blank " + blank + " vs " + other);
    }

    @Property
    void anEmptyPrefixNeverMatches(@ForAll("texts") String text, @ForAll("whitespace") String empty) {
        LabelSchema permissive = LabelSchema.builder().text("name", TextMatch.PREFIX).options().build();
        Similarity result = permissive.compare(
                Labels.builder().text("name", text).build(), Labels.builder().text("name", empty).build());
        assertFalse(result.isKnown() && result.knownValue() > 0.0, "got " + result);
    }

    @Property
    void anIntArrayEqualsACopyOfItself(@ForAll int[] values) {
        assertEquals(new IntArray(values), new IntArray(values.clone()));
        assertEquals(new IntArray(values).hashCode(), new IntArray(values.clone()).hashCode());
    }

    @Property
    void aRealArrayEqualsACopyOfItself(@ForAll double[] values) {
        assertEquals(new RealArray(values), new RealArray(values.clone()));
    }

    @Provide
    Arbitrary<String> texts() {
        return Arbitraries.of("Sygnalizator", "Sygn", "S", "Zasób", "sygnalizator", "", " ", "\u2003");
    }

    @Provide
    Arbitrary<String> whitespace() {
        return Arbitraries.of("", " ", "\t", "\u2003", " \n ");
    }

    @Provide
    Arbitrary<Labels> labels() {
        return Combinators.combine(
                        texts(),
                        Arbitraries.doubles().between(0, 2).ofScale(2),
                        Arbitraries.doubles().between(-1, 1).ofScale(1).array(double[].class).ofMaxSize(3),
                        Arbitraries.integers().between(0, 4).array(int[].class).ofMaxSize(4))
                .as((name, width, embedding, tags) -> Labels.builder()
                        .text("name", name).real("width", width).reals("embedding", embedding).ints("tags", tags)
                        .build());
    }

    @Provide
    Arbitrary<Labels> blank() {
        return Combinators.combine(whitespace(), Arbitraries.of(Double.NaN))
                .as((name, width) -> Labels.builder()
                        .text("name", name).real("width", width).reals("embedding").ints("tags").build());
    }

    @Property(tries = 2000)
    void aCosineVetoesExactlyWhenTheExactDotProductIsNotPositive(
            @ForAll("smallInts") int[] a, @ForAll("smallInts") int[] b) {
        // Small integers make orthogonal pairs common; tenths have no exact binary form, so the
        // double products are rounded, which is where a rounded sum picks the wrong sign.
        int n = Math.min(a.length, b.length);
        double[] x = new double[n];
        double[] y = new double[n];
        java.math.BigDecimal exact = java.math.BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            x[i] = a[i] * 0.1;
            y[i] = b[i] * 0.3;
            exact = exact.add(new java.math.BigDecimal(x[i]).multiply(new java.math.BigDecimal(y[i])));
        }
        Similarity score = COSINE.compare(
                Labels.builder().reals("v", x).build(), Labels.builder().reals("v", y).build());
        if (!score.isKnown()) return; // a zero vector is no reading
        assertEquals(exact.signum() <= 0, score.knownValue() == 0.0, exact.toPlainString());
    }

    @Provide
    Arbitrary<int[]> smallInts() {
        return Arbitraries.integers().between(-3, 3).array(int[].class).ofMinSize(1).ofMaxSize(8);
    }

    private static final LabelSchema COSINE = LabelSchema.builder().realArray("v", ArrayMatch.COSINE).build();

    private static String describe(Similarity similarity) {
        return similarity.isKnown() ? String.format(Locale.ROOT, "%.12f", similarity.knownValue()) : "unknown";
    }
}
