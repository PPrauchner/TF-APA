package org.sbpo2025.challenge;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Runs eight independent phase-one restarts and combines them by restart index. */
final class ParallelPhaseOne {
    static final int RESTART_COUNT = 8;

    private final Instance instance;

    ParallelPhaseOne(Instance instance) {
        this.instance = instance;
    }

    ChallengeSolution improve(
            ChallengeSolution floor,
            WaveConfig config,
            BooleanSupplier hasTime,
            Consumer<ChallengeSolution> checkpoint) {
        ExecutorService executor = Executors.newFixedThreadPool(RESTART_COUNT);
        try {
            LiveBest liveBest = new LiveBest(new SolutionEvaluator(instance), floor, checkpoint);
            List<Callable<ChallengeSolution>> tasks = new ArrayList<>(RESTART_COUNT);
            for (long seed : restartSeeds(config.seed())) {
                tasks.add(() -> improveOnce(floor, config, seed, hasTime, liveBest::offer));
            }
            List<Future<ChallengeSolution>> results = executor.invokeAll(tasks);
            ChallengeSolution selected = selectInRestartOrder(floor, results);
            liveBest.offer(selected);
            return selected;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return floor;
        } finally {
            executor.shutdownNow();
        }
    }

    static long[] restartSeeds(long baseSeed) {
        long[] result = new long[RESTART_COUNT];
        for (int restart = 0; restart < result.length; restart++) {
            result[restart] = baseSeed + 0x9E3779B97F4A7C15L * restart;
        }
        return result;
    }

    private ChallengeSolution improveOnce(
            ChallengeSolution floor,
            WaveConfig config,
            long seed,
            BooleanSupplier hasTime,
            Consumer<ChallengeSolution> checkpoint) {
        WaveConfig restartConfig = new WaveConfig(
                config.timeLimitMillis(),
                config.reserveMillis(),
                seed,
                config.phaseOne(),
                config.phaseTwo(),
                config.phaseOneIterations(),
                config.phaseOneStagnation());
        if (config.phaseOne() == WaveConfig.PhaseOne.ORDERS) {
            return new OrderPhaseOne(instance).improve(floor, restartConfig, hasTime, checkpoint);
        }
        return new AislePhaseOne(instance).improve(floor, restartConfig, hasTime, checkpoint);
    }

    private ChallengeSolution selectInRestartOrder(ChallengeSolution floor, List<Future<ChallengeSolution>> results) {
        SolutionEvaluator evaluator = new SolutionEvaluator(instance);
        ChallengeSolution best = floor;
        Fraction bestObjective = evaluator.objective(best);
        for (Future<ChallengeSolution> result : results) {
            try {
                ChallengeSolution candidate = result.get();
                if (candidate != null
                        && evaluator.isFeasible(candidate)
                        && evaluator.objective(candidate).compareTo(bestObjective) > 0) {
                    best = candidate;
                    bestObjective = evaluator.objective(best);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return best;
            } catch (ExecutionException ignored) {
                // A failed restart cannot invalidate the floor or a completed restart.
            }
        }
        return best;
    }

    /** Synchronizes checkpoint writes so concurrent restarts never write a worse solution. */
    private static final class LiveBest {
        private final SolutionEvaluator evaluator;
        private final Consumer<ChallengeSolution> checkpoint;
        private Fraction objective;

        LiveBest(SolutionEvaluator evaluator, ChallengeSolution floor, Consumer<ChallengeSolution> checkpoint) {
            this.evaluator = evaluator;
            this.checkpoint = checkpoint;
            this.objective = evaluator.objective(floor);
        }

        synchronized void offer(ChallengeSolution candidate) {
            if (candidate == null || !evaluator.isFeasible(candidate)) {
                return;
            }
            Fraction value = evaluator.objective(candidate);
            if (value.compareTo(objective) > 0) {
                objective = value;
                checkpoint.accept(candidate);
            }
        }
    }
}
