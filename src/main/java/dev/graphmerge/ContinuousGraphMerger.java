package dev.graphmerge;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Runs an unbounded sequence of finite evolutionary cycles. Every cycle reads one input snapshot
 * and synchronously publishes its best result to the update listener.
 *
 * <p>The supplier may return different graphs and similarity functions on every call. Graphs and
 * similarity values are fixed for the duration of a cycle; later changes are observed in the next
 * cycle. Every non-trivial cycle rebases and evaluates the previous best plan, evolves mutations
 * from it, and replaces it only when a strictly better fitness is found. Listener backpressure
 * deliberately limits the cycle rate.</p>
 *
 * <p>Zero- and one-graph snapshots are supported and produce trivial plans without invoking the
 * evolutionary algorithm.</p>
 */
public final class ContinuousGraphMerger<V, E> implements AutoCloseable {
    private final Supplier<GraphMergeSnapshot<V, E>> inputProvider;
    private final Consumer<ContinuousMergeUpdate<V, E>> updateListener;
    private final EvolutionConfig cycleConfig;
    private final Duration cyclePause;
    private final Consumer<Throwable> errorHandler;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean executing = new AtomicBoolean();
    private final AtomicLong cycleCounter = new AtomicLong();
    private final AtomicReference<ContinuousMergeUpdate<V, E>> latestUpdate = new AtomicReference<>();
    private final AtomicReference<Throwable> lastError = new AtomicReference<>();
    private volatile Thread worker;
    /** Accessed only by the execution thread. */
    private MergePlan<V, E> incumbent;

    public ContinuousGraphMerger(
            Supplier<GraphMergeSnapshot<V, E>> inputProvider,
            Consumer<ContinuousMergeUpdate<V, E>> updateListener,
            EvolutionConfig cycleConfig) {
        this(inputProvider, updateListener, cycleConfig, Duration.ZERO, error -> { });
    }

    public ContinuousGraphMerger(
            Supplier<GraphMergeSnapshot<V, E>> inputProvider,
            Consumer<ContinuousMergeUpdate<V, E>> updateListener,
            EvolutionConfig cycleConfig,
            Duration cyclePause,
            Consumer<Throwable> errorHandler) {
        this.inputProvider = Objects.requireNonNull(inputProvider, "inputProvider");
        this.updateListener = Objects.requireNonNull(updateListener, "updateListener");
        this.cycleConfig = Objects.requireNonNull(cycleConfig, "cycleConfig");
        this.cyclePause = Objects.requireNonNull(cyclePause, "cyclePause");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        if (cyclePause.isNegative()) throw new IllegalArgumentException("cyclePause cannot be negative");
    }

    /** Starts a daemon thread. Only one run may be active at a time. */
    public void start() {
        if (!executing.compareAndSet(false, true)) {
            throw new IllegalStateException("Continuous merger is already running");
        }
        running.set(true);
        Thread thread = Thread.ofPlatform()
                .daemon(true)
                .name("continuous-graph-merger")
                .unstarted(this::runLoop);
        worker = thread;
        try {
            thread.start();
        } catch (RuntimeException | Error failure) {
            worker = null;
            running.set(false);
            executing.set(false);
            throw failure;
        }
    }

    /** Runs in the current thread until stop() is called from another thread or the listener. */
    public void run() {
        if (!executing.compareAndSet(false, true)) {
            throw new IllegalStateException("Continuous merger is already running");
        }
        worker = Thread.currentThread();
        running.set(true);
        runLoop();
    }

    private void runLoop() {
        try {
            while (running.get()) {
                long cycle = cycleCounter.incrementAndGet();
                try {
                    GraphMergeSnapshot<V, E> snapshot = Objects.requireNonNull(
                            inputProvider.get(), "inputProvider returned null");
                    EvolutionResult<V, E> result = executeCycle(snapshot);
                    ContinuousMergeUpdate<V, E> update = new ContinuousMergeUpdate<>(
                            cycle,
                            snapshot.revision(),
                            snapshot.graphs().size(),
                            Instant.now(),
                            result);
                    latestUpdate.set(update);
                    updateListener.accept(update);
                } catch (RuntimeException failure) {
                    reportFailure(failure);
                }
                pauseBeforeNextCycle();
            }
        } finally {
            running.set(false);
            executing.set(false);
            worker = null;
        }
    }

    private EvolutionResult<V, E> executeCycle(GraphMergeSnapshot<V, E> snapshot) {
        EvolutionResult<V, E> result;
        if (snapshot.graphs().size() >= 2) {
            EvolutionaryGraphMerger<V, E> merger = new EvolutionaryGraphMerger<>(
                    snapshot.graphs(),
                    snapshot.vertexSimilarity(),
                    snapshot.edgeSimilarity(),
                    cycleConfig);
            result = incumbent == null ? merger.merge() : merger.improve(incumbent);
        } else {
            result = trivialResult(snapshot);
        }
        incumbent = result.bestPlan();
        return result;
    }

    private EvolutionResult<V, E> trivialResult(GraphMergeSnapshot<V, E> snapshot) {
        List<VertexGroup<V>> vertexGroups = new ArrayList<>();
        List<EdgeGroup<V, E>> edgeGroups = new ArrayList<>();
        if (snapshot.graphs().size() == 1) {
            Graph<V, E> graph = snapshot.graphs().getFirst();
            Map<VertexRef<V>, Integer> vertexIndexes = new HashMap<>();
            for (V vertex : graph.vertices()) {
                VertexRef<V> ref = new VertexRef<>(0, vertex);
                vertexIndexes.put(ref, vertexGroups.size());
                vertexGroups.add(new VertexGroup<>(List.of(ref)));
            }
            for (Edge<V, E> edge : graph.edges()) {
                EdgeRef<V, E> ref = new EdgeRef<>(0, edge);
                int source = vertexIndexes.get(new VertexRef<>(0, edge.source()));
                int target = vertexIndexes.get(new VertexRef<>(0, edge.target()));
                edgeGroups.add(new EdgeGroup<>(List.of(ref), source, target));
            }
        }
        MergePlan<V, E> plan = new MergePlan<>(snapshot.directedness(), vertexGroups, edgeGroups);
        return new EvolutionResult<>(
                plan,
                new Fitness(0.0, 0.0, 0.0, 0.0, 0.0),
                0,
                0,
                new SimilarityStatistics(0, 0, 0, 0),
                // No merges at all, so none without evidence.
                cycleConfig.has(MergeSafeguard.REPORT_UNSUPPORTED_GROUPS)
                        ? java.util.OptionalInt.of(0)
                        : java.util.OptionalInt.empty());
    }

    private void reportFailure(RuntimeException failure) {
        lastError.set(failure);
        try {
            errorHandler.accept(failure);
        } catch (RuntimeException handlerFailure) {
            failure.addSuppressed(handlerFailure);
        }
    }

    private void pauseBeforeNextCycle() {
        if (!running.get() || cyclePause.isZero()) return;
        try {
            Thread.sleep(cyclePause);
        } catch (InterruptedException interrupted) {
            if (!running.get()) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Requests termination; the current cycle is allowed to finish unless it reacts to interruption. */
    public void stop() {
        running.set(false);
        Thread thread = worker;
        if (thread != null && thread != Thread.currentThread()) thread.interrupt();
    }

    public boolean isRunning() {
        return running.get();
    }

    public Optional<ContinuousMergeUpdate<V, E>> latestUpdate() {
        return Optional.ofNullable(latestUpdate.get());
    }

    public Optional<Throwable> lastError() {
        return Optional.ofNullable(lastError.get());
    }

    /** Stops the loop and waits up to five seconds for a background worker to finish. */
    @Override
    public void close() {
        stop();
        Thread thread = worker;
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(5000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
