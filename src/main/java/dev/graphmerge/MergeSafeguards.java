package dev.graphmerge;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Ready-made, immutable sets of {@link MergeSafeguard} values. */
public final class MergeSafeguards {
    /** No safeguards: the behaviour of earlier versions. This is the default. */
    public static final Set<MergeSafeguard> NONE =
            Collections.unmodifiableSet(EnumSet.noneOf(MergeSafeguard.class));

    /** The recommended set for production use. */
    public static final Set<MergeSafeguard> RECOMMENDED = Collections.unmodifiableSet(EnumSet.of(
            MergeSafeguard.REQUIRE_VERTEX_EVIDENCE, MergeSafeguard.REPORT_UNSUPPORTED_GROUPS));

    /** Every safeguard: useful in tests and while developing a similarity function. */
    public static final Set<MergeSafeguard> STRICT =
            Collections.unmodifiableSet(EnumSet.allOf(MergeSafeguard.class));

    private MergeSafeguards() {
    }
}
