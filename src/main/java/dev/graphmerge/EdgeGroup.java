package dev.graphmerge;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Edges represented by one edge in the merged graph. Endpoint values are indexes into
 * MergePlan.vertexGroups(); for undirected graphs their order is not significant.
 */
public record EdgeGroup<V, E>(List<EdgeRef<V, E>> members, int endpointA, int endpointB) {
    public EdgeGroup {
        Objects.requireNonNull(members, "members");
        if (members.isEmpty()) {
            throw new IllegalArgumentException("An edge group cannot be empty");
        }
        if (endpointA < 0 || endpointB < 0) {
            throw new IllegalArgumentException("Endpoint group indexes must be non-negative");
        }
        members = members.stream()
                .sorted(Comparator.comparingInt(EdgeRef::graphIndex))
                .toList();
        HashSet<Integer> graphIndexes = new HashSet<>();
        for (EdgeRef<V, E> member : members) {
            if (!graphIndexes.add(member.graphIndex())) {
                throw new IllegalArgumentException("A group cannot contain two edges from one graph");
            }
        }
    }
}
