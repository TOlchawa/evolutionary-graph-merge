/**
 * Optional, ready-made labels for vertices and edges and similarity functions over them.
 *
 * <p>The core library is generic and never looks inside a vertex. This package gives a typed
 * label model, {@link dev.graphmerge.labels.Labels}, where every key holds one
 * {@link dev.graphmerge.labels.LabelValue}: text, an integer, a real number or an array of them.
 * A {@link dev.graphmerge.labels.LabelSchema} says how each key is compared and turns labels into
 * a {@link dev.graphmerge.SimilarityFunction}. Blank values (empty text, an empty array, NaN)
 * mean "no data" and give an unknown similarity, never a match.</p>
 */
package dev.graphmerge.labels;
