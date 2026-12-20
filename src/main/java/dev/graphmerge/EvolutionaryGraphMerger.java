package dev.graphmerge;

import dev.graphmerge.internal.FitnessEvaluator;
import dev.graphmerge.internal.IntegerPair;
import dev.graphmerge.internal.Model;
import dev.graphmerge.internal.Operators;
import dev.graphmerge.internal.PlanDecoder;
import dev.graphmerge.internal.PlanImporter;
import dev.graphmerge.internal.Similarities;
import dev.graphmerge.internal.State;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Random;

/**
 * Evolves consistent vertex and edge equivalence classes. Instances are mutable execution contexts
 * and are not thread-safe; create a new instance for each independent run.
 */
public final class EvolutionaryGraphMerger<V, E> {
    private static final double IMPROVEMENT_EPSILON = 1.0e-12;

    private final Model<V, E> model;
    private final EvolutionConfig config;
    private final Similarities<V, E> similarities;
    private final Operators<V, E> operators;
    private final FitnessEvaluator<V, E> evaluator;
    private final PlanDecoder<V, E> decoder;
    private final Random random;
    private long fitnessEvaluations;
    private Individual globalBest;

    public EvolutionaryGraphMerger(
            List<Graph<V, E>> graphs,
            SimilarityFunction<VertexRef<V>> vertexSimilarity,
            SimilarityFunction<EdgeRef<V, E>> edgeSimilarity,
            EvolutionConfig config) {
        this.model = new Model<>(Objects.requireNonNull(graphs, "graphs"));
        this.config = Objects.requireNonNull(config, "config");
        this.similarities = new Similarities<>(model, vertexSimilarity, edgeSimilarity,
                this.config.has(MergeSafeguard.CHECK_SYMMETRY));
        this.operators = new Operators<>(model, similarities, this.config);
        this.evaluator = new FitnessEvaluator<>(model, similarities, config);
        this.decoder = new PlanDecoder<>(model);
        this.random = new Random(config.randomSeed());
    }

    public EvolutionResult<V, E> merge() {
        return runEvolution(null);
    }

    /**
     * Improves a previous result under the current graphs and similarity functions. The previous
     * plan is rebased onto surviving elements, evaluated, and replaced only by a strictly better
     * state. New elements begin as singleton groups; invalid old merges are not restored.
     */
    public EvolutionResult<V, E> improve(MergePlan<V, E> previousPlan) {
        Objects.requireNonNull(previousPlan, "previousPlan");
        State baseline = new PlanImporter<>(model, operators).importPlan(previousPlan);
        return runEvolution(baseline);
    }

    private EvolutionResult<V, E> runEvolution(State baseline) {
        fitnessEvaluations = 0;
        globalBest = null;
        List<Individual> population = createInitialPopulation(baseline);
        int stagnation = 0;
        int generationsRun = 0;

        for (int generation = 0; generation < config.maxGenerations(); generation++) {
            population.sort(bestFirst());
            List<Individual> next = new ArrayList<>(config.populationSize());
            for (int i = 0; i < config.eliteCount(); i++) {
                next.add(new Individual(population.get(i).state().copy(), population.get(i).fitness()));
            }

            while (next.size() < config.populationSize()) {
                Individual first = tournament(population);
                Individual second = tournament(population);
                State childState = random.nextDouble() < config.crossoverRate()
                        ? crossover(first.state(), second.state())
                        : first.state().copy();

                if (random.nextDouble() < config.mutationRate()) {
                    int mutations = 1 + random.nextInt(config.maxMutationsPerChild());
                    for (int i = 0; i < mutations; i++) mutate(childState);
                }
                next.add(evaluate(childState));
            }

            population = next;
            generationsRun++;
            Individual generationBest = population.stream().max(Comparator.comparing(Individual::fitness)).orElseThrow();
            if (updateGlobalBest(generationBest)) {
                stagnation = 0;
            } else {
                stagnation++;
            }
            if (config.stagnationLimit() > 0 && stagnation >= config.stagnationLimit()) break;
        }

        Individual best = globalBest != null ? globalBest : population.getFirst();
        if (!operators.validate(best.state())) {
            throw new IllegalStateException("Internal error: evolutionary operators produced an inconsistent state");
        }
        // The report looks up similarities too, so it runs before the statistics snapshot.
        OptionalInt unsupported = config.has(MergeSafeguard.REPORT_UNSUPPORTED_GROUPS)
                ? OptionalInt.of(operators.unsupportedVertexGroups(best.state()))
                : OptionalInt.empty();
        SimilarityStatistics statistics = similarities.statistics();
        return new EvolutionResult<>(
                decoder.decode(best.state()),
                best.fitness(),
                generationsRun,
                fitnessEvaluations,
                statistics,
                unsupported);
    }

    public static <V, E> EvolutionResult<V, E> mergeGraphs(
            List<Graph<V, E>> graphs,
            SimilarityFunction<VertexRef<V>> vertexSimilarity,
            SimilarityFunction<EdgeRef<V, E>> edgeSimilarity,
            EvolutionConfig config) {
        return new EvolutionaryGraphMerger<>(graphs, vertexSimilarity, edgeSimilarity, config).merge();
    }

    private List<Individual> createInitialPopulation(State baseline) {
        List<State> seeds = new ArrayList<>();
        if (baseline != null) {
            seeds.add(baseline.copy());
        } else {
            seeds.add(State.singletons(model.vertexCount(), model.edgeCount()));
            for (double threshold : config.initialThresholds()) {
                seeds.add(createThresholdSeed(threshold));
            }
        }

        List<Individual> population = new ArrayList<>(config.populationSize());
        for (int i = 0; i < config.populationSize(); i++) {
            State state;
            if (i < seeds.size()) {
                state = seeds.get(i);
            } else {
                state = seeds.get(random.nextInt(seeds.size())).copy();
                int changes = 1 + random.nextInt(4);
                for (int change = 0; change < changes; change++) mutate(state);
            }
            Individual individual = evaluate(state);
            population.add(individual);
            updateGlobalBest(individual);
        }
        return population;
    }

    private State createThresholdSeed(double threshold) {
        State state = State.singletons(model.vertexCount(), model.edgeCount());
        for (IntegerPair pair : similarities.positiveVertexPairs().stream().sorted(vertexEvidenceFirst()).toList()) {
            if (similarities.vertex(model, pair.first(), pair.second()).knownValue() >= threshold) {
                operators.tryMergeVertices(state, pair.first(), pair.second());
            }
        }
        for (IntegerPair pair : similarities.positiveEdgePairs().stream().sorted(edgeEvidenceFirst()).toList()) {
            if (similarities.edge(model, pair.first(), pair.second()).knownValue() >= threshold) {
                operators.tryMergeEdges(state, pair.first(), pair.second());
            }
        }
        return state;
    }

    private Comparator<IntegerPair> vertexEvidenceFirst() {
        return Comparator.<IntegerPair>comparingDouble(
                        pair -> similarities.vertex(model, pair.first(), pair.second()).knownValue())
                .reversed()
                .thenComparingInt(IntegerPair::first)
                .thenComparingInt(IntegerPair::second);
    }

    private Comparator<IntegerPair> edgeEvidenceFirst() {
        return Comparator.<IntegerPair>comparingDouble(
                        pair -> similarities.edge(model, pair.first(), pair.second()).knownValue())
                .reversed()
                .thenComparingInt(IntegerPair::first)
                .thenComparingInt(IntegerPair::second);
    }

    private Individual evaluate(State state) {
        fitnessEvaluations++;
        return new Individual(state, evaluator.evaluate(state));
    }

    private boolean updateGlobalBest(Individual candidate) {
        if (globalBest == null || candidate.fitness().total() > globalBest.fitness().total() + IMPROVEMENT_EPSILON) {
            globalBest = new Individual(candidate.state().copy(), candidate.fitness());
            return true;
        }
        return false;
    }

    private Individual tournament(List<Individual> population) {
        Individual winner = population.get(random.nextInt(population.size()));
        for (int i = 1; i < config.tournamentSize(); i++) {
            Individual candidate = population.get(random.nextInt(population.size()));
            if (candidate.fitness().total() > winner.fitness().total()) winner = candidate;
        }
        return winner;
    }

    private State crossover(State first, State second) {
        State child = first.copy();
        List<List<Integer>> vertexGroups = nonTrivialVertexGroups(second);
        Collections.shuffle(vertexGroups, random);
        for (List<Integer> group : vertexGroups) {
            if (!random.nextBoolean()) continue;
            State backup = child.copy();
            if (!operators.tryMergeAllVertices(child, group)) child.copyFrom(backup);
        }

        List<List<Integer>> edgeGroups = nonTrivialEdgeGroups(second);
        Collections.shuffle(edgeGroups, random);
        for (List<Integer> group : edgeGroups) {
            if (!random.nextBoolean()) continue;
            State backup = child.copy();
            if (!operators.tryMergeAllEdges(child, group)) child.copyFrom(backup);
        }
        return child;
    }

    private void mutate(State state) {
        int choice = random.nextInt(100);
        if (choice < 45 && !similarities.positiveVertexPairs().isEmpty()) {
            IntegerPair pair = similarities.positiveVertexPairs().get(
                    random.nextInt(similarities.positiveVertexPairs().size()));
            operators.tryMergeVertices(state, pair.first(), pair.second());
        } else if (choice < 65) {
            List<List<Integer>> groups = nonTrivialVertexGroups(state);
            if (!groups.isEmpty()) {
                List<Integer> group = groups.get(random.nextInt(groups.size()));
                operators.detachVertex(state, group.get(random.nextInt(group.size())));
            }
        } else if (choice < 85 && !similarities.positiveEdgePairs().isEmpty()) {
            IntegerPair pair = similarities.positiveEdgePairs().get(
                    random.nextInt(similarities.positiveEdgePairs().size()));
            operators.tryMergeEdges(state, pair.first(), pair.second());
        } else {
            List<List<Integer>> groups = nonTrivialEdgeGroups(state);
            if (!groups.isEmpty()) {
                List<Integer> group = groups.get(random.nextInt(groups.size()));
                operators.detachEdge(state, group.get(random.nextInt(group.size())));
            }
        }
    }

    private static List<List<Integer>> nonTrivialVertexGroups(State state) {
        return Operators.distinctVertexGroups(state).stream()
                .map(group -> Operators.vertexGroupMembers(state, group))
                .filter(group -> group.size() > 1)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    }

    private static List<List<Integer>> nonTrivialEdgeGroups(State state) {
        return Operators.distinctEdgeGroups(state).stream()
                .map(group -> Operators.edgeGroupMembers(state, group))
                .filter(group -> group.size() > 1)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    }

    private static Comparator<Individual> bestFirst() {
        return Comparator.comparing(Individual::fitness).reversed();
    }

    private record Individual(State state, Fitness fitness) {
    }
}
