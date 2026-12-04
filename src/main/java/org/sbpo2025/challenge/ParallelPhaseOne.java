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
    private final RunLog log;

    ParallelPhaseOne(Instance instance, RunLog log) {
        this.instance = instance;
        this.log = log;
    }

    ParallelPhaseOne(Instance instance) {
        this(instance, null);
    }

    ChallengeSolution improve(
            ChallengeSolution floor,
            WaveConfig config,
            BooleanSupplier hasTime,
            Consumer<ChallengeSolution> checkpoint) {
        ExecutorService executor = Executors.newFixedThreadPool(RESTART_COUNT);
        LiveBest liveBest = new LiveBest(new SolutionEvaluator(instance), floor, checkpoint);
        try {
            List<Callable<ChallengeSolution>> tasks = new ArrayList<>(RESTART_COUNT);
            for (long seed : restartSeeds(config.seed())) {
                tasks.add(() -> improveOnce(floor, config, seed, hasTime, liveBest::offer));
            }
            List<Future<ChallengeSolution>> results = executor.invokeAll(tasks);
            return selectInRestartOrder(floor, results, liveBest.best());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return liveBest.best();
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
        WaveConfig restartConfig = config.withSeed(seed);
        if (config.phaseOne() == WaveConfig.PhaseOne.ORDERS) {
            return new OrderPhaseOne(instance).improve(floor, restartConfig, hasTime, checkpoint);
        }
        return new AislePhaseOne(instance).improve(floor, restartConfig, hasTime, checkpoint);
    }

    private ChallengeSolution selectInRestartOrder(
            ChallengeSolution floor, List<Future<ChallengeSolution>> results, ChallengeSolution fallback) {
        SolutionEvaluator evaluator = new SolutionEvaluator(instance);
        ChallengeSolution best = floor;
        Fraction bestObjective = evaluator.objective(best);
        int failedRestarts = 0;
        for (int restart = 0; restart < results.size(); restart++) {
            Future<ChallengeSolution> result = results.get(restart);
            try {
                ChallengeSolution candidate = result.get();
                if (candidate != null && evaluator.isFeasible(candidate)) {
                    Fraction candidateObjective = evaluator.objective(candidate);
                    if (candidateObjective.compareTo(bestObjective) > 0) {
                        best = candidate;
                        bestObjective = candidateObjective;
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return evaluator.objective(fallback).compareTo(bestObjective) > 0 ? fallback : best;
            } catch (ExecutionException executionException) {
                failedRestarts++;
                if (log != null) {
                    Throwable cause = executionException.getCause();
                    log.detail("phase_one_restart_" + restart + "_error",
                            cause != null ? cause.toString() : executionException.toString());
                }
            }
        }
        if (failedRestarts > 0 && log != null) {
            log.detail("phase_one_failed_restarts", String.valueOf(failedRestarts));
        }
        return evaluator.objective(fallback).compareTo(bestObjective) > 0 ? fallback : best;
    }

    /** Synchronizes checkpoint writes so concurrent restarts never write a worse solution. */
    static final class LiveBest {
        private final SolutionEvaluator evaluator;
        private final Consumer<ChallengeSolution> checkpoint;
        private Fraction objective;
        private ChallengeSolution best;

        LiveBest(SolutionEvaluator evaluator, ChallengeSolution floor, Consumer<ChallengeSolution> checkpoint) {
            this.evaluator = evaluator;
            this.checkpoint = checkpoint;
            this.best = floor;
            this.objective = evaluator.objective(floor);
        }

        synchronized void offer(ChallengeSolution candidate) {
            if (candidate == null || !evaluator.isFeasible(candidate)) {
                return;
            }
            Fraction value = evaluator.objective(candidate);
            if (value.compareTo(objective) > 0) {
                objective = value;
                best = candidate;
                checkpoint.accept(candidate);
            }
        }

        synchronized ChallengeSolution best() {
            return best;
        }
    }
}
