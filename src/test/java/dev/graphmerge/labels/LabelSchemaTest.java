package dev.graphmerge.labels;

import dev.graphmerge.EvolutionConfig;
import dev.graphmerge.EvolutionResult;
import dev.graphmerge.EvolutionaryGraphMerger;
import dev.graphmerge.Graph;
import dev.graphmerge.Similarity;
import dev.graphmerge.SimilarityFunction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LabelSchemaTest {
    private static final LabelSchema SCHEMA = LabelSchema.builder()
            .text("name", TextMatch.PREFIX)
            .real("width", Tolerance.absolute(0.1))
            .realArray("embedding", ArrayMatch.COSINE)
            .intArray("tags", ArrayMatch.JACCARD)
            .integer("floor")
            .build();

    @Test
    void defaultsCompareEveryKeyAsExactText() {
        LabelSchema schema = LabelSchema.defaults();
        Labels a = Labels.ofStrings(Map.of("name", "Robot-7", "colour", "red"));
        Labels b = Labels.ofStrings(Map.of("name", " robot-7 ", "colour", "red"));
        Labels c = Labels.ofStrings(Map.of("name", "robot-8"));

        assertEquals(1.0, schema.compare(a, b).knownValue());
        assertEquals(0.0, schema.compare(a, c).knownValue());
        assertEquals(Set.of(LabelOption.BLANK_IS_UNKNOWN), schema.options());
    }

    @Test
    void aPrefixIsIntermediateEvidence() {
        double score = known(SCHEMA.compare(name("Sygnalizator"), name("Sygn")));
        assertEquals(0.5 + 0.5 * 4 / 12, score, 1e-12);
        assertEquals(0.0, known(SCHEMA.compare(name("Sygnalizator"), name("Zas"))));
    }

    @Test
    void anEmptyFragmentNeverMatchesEvenWithBlankValuesAllowed() {
        LabelSchema permissive = LabelSchema.builder().text("name", TextMatch.PREFIX).options().build();
        assertFalse(permissive.compare(name("Sygnalizator"), name("")).isKnown());
        assertFalse(SCHEMA.compare(name("Sygnalizator"), name(" \t")).isKnown());
    }

    @Test
    void realValuesUseTheTolerance() {
        assertEquals(1.0, known(SCHEMA.compare(width(1.0), width(1.0))));
        assertEquals(0.75, known(SCHEMA.compare(width(1.0), width(1.05))), 1e-9);
        assertEquals(0.0, known(SCHEMA.compare(width(1.0), width(1.5))));
    }

    @Test
    void arraysAreComparedByCosineAndJaccard() {
        Labels a = Labels.builder().reals("embedding", 1, 0).ints("tags", 1, 2, 3).build();
        Labels b = Labels.builder().reals("embedding", 1, 1).ints("tags", 2, 3, 4).build();
        double cosine = Math.sqrt(0.5);
        double jaccard = 2.0 / 4.0;
        assertEquals((cosine + jaccard) / 2, known(SCHEMA.compare(a, b)), 1e-12);
    }

    @Test
    void cosineWithDifferentLengthsIsUnknownOrThrowsWhenStrict() {
        Labels a = Labels.builder().reals("embedding", 1, 0).build();
        Labels b = Labels.builder().reals("embedding", 1, 0, 0).build();
        assertFalse(SCHEMA.compare(a, b).isKnown());

        LabelSchema strict = LabelSchema.builder().realArray("embedding", ArrayMatch.COSINE)
                .options(LabelOption.BLANK_IS_UNKNOWN, LabelOption.STRICT_INPUT).build();
        assertThrows(IllegalArgumentException.class, () -> strict.compare(a, b));
    }

    @Test
    void nanIsUnknownOrThrowsWhenStrict() {
        Labels nan = Labels.builder().real("width", Double.NaN).build();
        assertFalse(SCHEMA.compare(nan, width(1.0)).isKnown());
        LabelSchema strict = LabelSchema.builder().real("width", Tolerance.absolute(0.1))
                .options(LabelOption.STRICT_INPUT).build();
        assertThrows(IllegalArgumentException.class, () -> strict.compare(nan, width(1.0)));
    }

    @Test
    void anyContradictingKeyMakesTheWholeResultZero() {
        Labels a = Labels.builder().text("name", "Sygnalizator").integer("floor", 1).build();
        Labels b = Labels.builder().text("name", "Sygnalizator").integer("floor", 2).build();
        assertEquals(0.0, known(SCHEMA.compare(a, b)));
    }

    @Test
    void missingKeysGiveNoEvidence() {
        assertFalse(SCHEMA.compare(Labels.empty(), name("Sygnalizator")).isKnown());
    }

    @Test
    void aValueOfTheWrongTypeIsAProgrammingError() {
        Labels wrong = Labels.builder().integer("name", 7).build();
        assertThrows(IllegalArgumentException.class, () -> SCHEMA.compare(wrong, name("x")));
    }

    @Test
    void weightsChangeTheMean() {
        LabelSchema schema = LabelSchema.builder()
                .text("name", TextMatch.PREFIX, 3.0)
                .real("width", Tolerance.absolute(0.1), 1.0)
                .build();
        Labels a = Labels.builder().text("name", "Sygnalizator").real("width", 1.0).build();
        Labels b = Labels.builder().text("name", "Sygnalizator").real("width", 1.05).build();
        assertEquals((3 * 1.0 + 1 * 0.75) / 4, known(schema.compare(a, b)), 1e-12);
    }

    @Test
    void invalidSchemasAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> LabelSchema.builder().text("name", TextMatch.EXACT).integer("name"));
        assertThrows(IllegalArgumentException.class,
                () -> LabelSchema.builder().text("name", TextMatch.EXACT, 0.0));
        assertThrows(IllegalArgumentException.class, () -> Tolerance.absolute(0.0));
    }

    @Test
    void theSchemaDrivesAMerge() {
        record Box(String id, Labels labels) {}
        Box a = new Box("a", name("Sygnalizator"));
        Box b = new Box("b", name("sygnalizator"));
        Box c = new Box("c", name(""));
        Graph<Box, String> first = Graph.directed(Set.of(a), List.of());
        Graph<Box, String> second = Graph.directed(Set.of(b, c), List.of());

        EvolutionResult<Box, String> result = EvolutionaryGraphMerger.mergeGraphs(
                List.of(first, second), SCHEMA.vertices(Box::labels), SimilarityFunction.unknown(),
                EvolutionConfig.builder().randomSeed(1).build());

        assertEquals(2, result.bestPlan().vertexGroups().size(), "a and b merge, the blank c stays alone");
    }

    @Test
    void hugeWeightsDoNotOverflow() {
        LabelSchema schema = LabelSchema.builder()
                .text("a", TextMatch.EXACT, Double.MAX_VALUE)
                .text("b", TextMatch.EXACT, Double.MAX_VALUE)
                .build();
        Labels labels = Labels.builder().text("a", "x").text("b", "y").build();
        assertEquals(1.0, known(schema.compare(labels, labels)));
    }

    @Test
    void validationDoesNotDependOnKeyOrderOrMissingPairs() {
        LabelSchema strict = LabelSchema.builder()
                .integer("floor")
                .real("width", Tolerance.absolute(0.1))
                .options(LabelOption.STRICT_INPUT)
                .build();
        // A contradiction on "floor" must not hide the NaN declared later.
        Labels a = Labels.builder().integer("floor", 1).real("width", Double.NaN).build();
        Labels b = Labels.builder().integer("floor", 2).real("width", 1.0).build();
        assertThrows(IllegalArgumentException.class, () -> strict.compare(a, b));

        // A wrong type must not hide behind a key the other side lacks.
        Labels wrongType = Labels.builder().text("width", "wide").build();
        assertThrows(IllegalArgumentException.class, () -> SCHEMA.compare(wrongType, Labels.empty()));
    }

    @Test
    void strictInputRejectsCosineLengthMismatchEvenWithAnEmptyArray() {
        LabelSchema strict = LabelSchema.builder().realArray("embedding", ArrayMatch.COSINE)
                .options(LabelOption.BLANK_IS_UNKNOWN, LabelOption.STRICT_INPUT).build();
        Labels empty = Labels.builder().reals("embedding").build();
        Labels one = Labels.builder().reals("embedding", 1.0).build();
        assertThrows(IllegalArgumentException.class, () -> strict.compare(empty, one));
    }

    @Test
    void twoEmptyFragmentsAreNotAMatchEvenWithBlankValuesAllowed() {
        LabelSchema permissive = LabelSchema.builder().text("name", TextMatch.PREFIX).options().build();
        assertFalse(permissive.compare(name(""), name(" ")).isKnown());
        LabelSchema exact = LabelSchema.builder().text("name", TextMatch.EXACT).options().build();
        assertEquals(1.0, known(exact.compare(name(""), name(" "))), "EXACT stays permissive by choice");
    }

    @Test
    void cosineHandlesHugeAndTinyVectors() {
        for (double scale : new double[] {1e200, 1e-200}) {
            Labels a = Labels.builder().reals("embedding", scale, 0).build();
            Labels b = Labels.builder().reals("embedding", scale, 0).build();
            assertEquals(1.0, known(SCHEMA.compare(a, b)), 1e-12, "scale " + scale);
        }
    }

    @Test
    void fallbackKeysAreRescaledWithTheDeclaredWeights() {
        LabelSchema schema = LabelSchema.builder()
                .text("name", TextMatch.PREFIX, 10.0)
                .fallbackText(TextMatch.EXACT)
                .build();
        Labels a = Labels.builder().text("name", "Sygnalizator").text("colour", "red").build();
        Labels b = Labels.builder().text("name", "Sygn").text("colour", "red").build();
        double prefix = 0.5 + 0.5 * 4 / 12;
        assertEquals((10 * prefix + 1 * 1.0) / 11, known(schema.compare(a, b)), 1e-12);
    }

    @Test
    void infiniteValuesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new RealValue(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new RealArray(1.0, Double.NEGATIVE_INFINITY));
        assertTrue(new RealValue(Double.NaN).isBlank(), "NaN stays allowed as no data");
    }

    @Test
    void aTinyWeightSurvivesAHugeWeightOfAnAbsentKey() {
        LabelSchema schema = LabelSchema.builder()
                .text("name", TextMatch.EXACT, 1e-200)
                .text("unused", TextMatch.EXACT, 1e200)
                .build();
        assertEquals(1.0, known(schema.compare(name("x"), name("x"))));
    }

    @Test
    void theToleranceBoundaryScoresHalfEvenForTheSmallestTolerance() {
        assertEquals(0.5, Tolerance.absolute(Double.MIN_VALUE).score(0.0, Double.MIN_VALUE));
    }

    @Test
    void caseIsIgnoredPerCharacterSoAGreekPrefixStillMatches() {
        // Whole-string lowercasing gives "ος" (final sigma) and "οσα", which no longer share a prefix.
        assertEquals(0.5 + 0.5 * 2 / 3, known(SCHEMA.compare(name("ΟΣ"), name("ΟΣΑ"))), 1e-12);
        assertEquals(1.0, known(SCHEMA.compare(name("ΟΣ"), name("οσ"))));
        assertEquals(0.0, known(SCHEMA.compare(name("ΟΣ"), name("ΟΛΑ"))));
    }

    @Test
    void aTinyPositiveCosineIsNotLostToRounding() {
        Labels a = Labels.builder().reals("embedding", 1, 1e-8, -1).build();
        Labels b = Labels.builder().reals("embedding", 1, 1e-8, 1).build();
        double score = known(SCHEMA.compare(a, b));
        assertTrue(score > 0.0, "naive summation gives exactly 0, a false veto: " + score);
    }

    @Test
    void anOrthogonalPairIsAContradictionEvenWhenRoundingSaysOtherwise() {
        Labels a = Labels.builder().reals("embedding", 1, 2, 3).text("name", "Robot").build();
        Labels b = Labels.builder().reals("embedding", 1, -2, 1).text("name", "Robot").build();
        assertEquals(0.0, known(SCHEMA.compare(a, b)), "dot product is exactly 0, so it vetoes");
    }

    @Test
    void anIntegerDotProductOfOneIsPositiveEvidence() {
        LabelSchema schema = LabelSchema.builder().intArray("v", ArrayMatch.COSINE).build();
        Labels a = Labels.builder().ints("v", 1_000_000_000, 1_000_000_001).build();
        Labels b = Labels.builder().ints("v", 1_000_000_000, -999_999_999).build();
        double score = known(schema.compare(a, b));
        assertTrue(score > 0.0 && score < 1e-15, "dot product is exactly 1: " + score);
    }

    @Test
    void aMeanOfTinyPositiveScoresIsNotAVeto() {
        LabelSchema schema = LabelSchema.builder()
                .realArray("a", ArrayMatch.COSINE).realArray("b", ArrayMatch.COSINE, 0.5)
                .realArray("c", ArrayMatch.COSINE, 0.5).build();
        Labels x = Labels.builder().reals("a", 1, Double.MIN_VALUE).reals("b", 1, Double.MIN_VALUE)
                .reals("c", 1, Double.MIN_VALUE).build();
        Labels y = Labels.builder().reals("a", 0, 1).reals("b", 0, 1).reals("c", 0, 1).build();
        assertTrue(known(schema.compare(x, y)) > 0.0, "no key contradicted");
    }

    private static Labels name(String value) {
        return Labels.builder().text("name", value).build();
    }

    private static Labels width(double value) {
        return Labels.builder().real("width", value).build();
    }

    private static double known(Similarity similarity) {
        return similarity.knownValue();
    }
}
