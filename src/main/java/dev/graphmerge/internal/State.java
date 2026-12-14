package dev.graphmerge.internal;

import java.util.Arrays;

/** Mutable genotype: arbitrary group labels for every flattened vertex and edge. */
public final class State {
    private int[] vertexGroups;
    private int[] edgeGroups;

    private State(int[] vertexGroups, int[] edgeGroups) {
        this.vertexGroups = vertexGroups;
        this.edgeGroups = edgeGroups;
    }

    public static State singletons(int vertexCount, int edgeCount) {
        int[] vertices = new int[vertexCount];
        int[] edges = new int[edgeCount];
        for (int i = 0; i < vertexCount; i++) vertices[i] = i;
        for (int i = 0; i < edgeCount; i++) edges[i] = i;
        return new State(vertices, edges);
    }

    public State copy() {
        return new State(vertexGroups.clone(), edgeGroups.clone());
    }

    public void copyFrom(State other) {
        vertexGroups = other.vertexGroups.clone();
        edgeGroups = other.edgeGroups.clone();
    }

    public int vertexGroup(int vertexIndex) { return vertexGroups[vertexIndex]; }
    public int edgeGroup(int edgeIndex) { return edgeGroups[edgeIndex]; }
    public int vertexCount() { return vertexGroups.length; }
    public int edgeCount() { return edgeGroups.length; }

    public void setVertexGroup(int vertexIndex, int group) { vertexGroups[vertexIndex] = group; }
    public void setEdgeGroup(int edgeIndex, int group) { edgeGroups[edgeIndex] = group; }

    public int nextVertexGroup() {
        return Arrays.stream(vertexGroups).max().orElse(-1) + 1;
    }

    public int nextEdgeGroup() {
        return Arrays.stream(edgeGroups).max().orElse(-1) + 1;
    }
}
