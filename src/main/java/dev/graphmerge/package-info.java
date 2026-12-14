/**
 * Generic graph input/output types and the evolutionary merger.
 *
 * <p>The merger treats probability zero as a hard difference constraint. Unknown similarities
 * contribute no evidence and never initiate a merge on their own. Every merge has a configurable
 * cost, preventing unsupported collapsing of vertices or edges.</p>
 */
package dev.graphmerge;
