package dev.graphmerge;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Vertices represented by one vertex in the merged graph. */
public record VertexGroup<V>(List<VertexRef<V>> members) {
    public VertexGroup {
        Objects.requireNonNull(members, "members");
        if (members.isEmpty()) {
            throw new IllegalArgumentException("A vertex group cannot be empty");
        }
        members = members.stream()
                .sorted(Comparator.comparingInt(VertexRef::graphIndex))
                .toList();
        HashSet<Integer> graphIndexes = new HashSet<>();
        for (VertexRef<V> member : members) {
            if (!graphIndexes.add(member.graphIndex())) {
                throw new IllegalArgumentException("A group cannot contain two vertices from one graph");
            }
        }
    }
}
