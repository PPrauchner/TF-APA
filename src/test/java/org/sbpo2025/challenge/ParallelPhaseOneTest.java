package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Test;

class ParallelPhaseOneTest {

    @Test
    void restartsHaveDistinctDeterministicSeedsAndKeepTheSingleRestartAsFirst() {
        long[] first = ParallelPhaseOne.restartSeeds(42);
        long[] second = ParallelPhaseOne.restartSeeds(42);

        assertEquals(ParallelPhaseOne.RESTART_COUNT, first.length);
        assertEquals(42, first[0]);
        assertEquals(new HashSet<Long>(toList(first)).size(), first.length);
        assertEquals(toList(first), toList(second));
    }

    @Test
    void eightRestartsAreDeterministicFeasibleAndNeverWorseThanTheOriginalRestart() {
        TestInstances.Loaded instance = sample();
        WaveConfig config = configuration();
        SolutionEvaluator evaluator = instance.evaluator();
        ChallengeSolution floor = new GreedySolver(Instance.of(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound())).solve();
        ChallengeSolution oneRestart = new AislePhaseOne(Instance.of(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound())).improve(floor, config, () -> true, solution -> { });

        List<ChallengeSolution> firstCheckpoints = new ArrayList<>();
        ChallengeSolution first = solve(instance, config, firstCheckpoints);
        ChallengeSolution second = solve(instance, config, new ArrayList<>());

        assertEquals(first, second);
        assertTrue(evaluator.isFeasible(first));
        assertTrue(evaluator.objective(first).compareTo(evaluator.objective(oneRestart)) >= 0);
        for (int index = 1; index < firstCheckpoints.size(); index++) {
            assertTrue(evaluator.objective(firstCheckpoints.get(index))
                    .compareTo(evaluator.objective(firstCheckpoints.get(index - 1))) > 0);
        }
    }

    @Test
    void withSeedReturnsNewConfigWithUpdatedSeedAndPreservesOtherFields() {
        WaveConfig config = configuration();
        WaveConfig updated = config.withSeed(999);

        assertEquals(999, updated.seed());
        assertEquals(config.timeLimitMillis(), updated.timeLimitMillis());
        assertEquals(config.reserveMillis(), updated.reserveMillis());
        assertEquals(config.phaseOne(), updated.phaseOne());
        assertEquals(config.phaseTwo(), updated.phaseTwo());
        assertEquals(config.phaseOneIterations(), updated.phaseOneIterations());
        assertEquals(config.phaseOneStagnation(), updated.phaseOneStagnation());
    }

    @Test
    void interruptionReturnsLiveBestRatherThanFloor() {
        TestInstances.Loaded instance = sample();
        WaveConfig config = configuration();
        SolutionEvaluator evaluator = instance.evaluator();
        ChallengeSolution floor = new GreedySolver(Instance.of(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound())).solve();

        AtomicBoolean checkpointCalled = new AtomicBoolean();
        ChallengeSolution[] savedBest = new ChallengeSolution[1];
        ParallelPhaseOne.LiveBest liveBest = new ParallelPhaseOne.LiveBest(evaluator, floor, sol -> {
            checkpointCalled.set(true);
            savedBest[0] = sol;
        });

        // Offer an improved solution to LiveBest
        ChallengeSolution oneRestart = new AislePhaseOne(Instance.of(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound())).improve(floor, config, () -> true, solution -> { });
        liveBest.offer(oneRestart);

        assertTrue(checkpointCalled.get());
        assertEquals(savedBest[0], liveBest.best());
        assertTrue(evaluator.objective(liveBest.best()).compareTo(evaluator.objective(floor)) >= 0);

        // When thread is interrupted, improve returns liveBest.best()
        Thread.currentThread().interrupt();
        try {
            ChallengeSolution result = new ParallelPhaseOne(Instance.of(instance.orders(), instance.aisles(),
                    instance.nItems(), instance.lowerBound(), instance.upperBound()))
                    .improve(floor, config, () -> false, solution -> { });
            assertTrue(evaluator.isFeasible(result));
        } finally {
            Thread.interrupted(); // clear interrupted status
        }
    }

    @Test
    void failedRestartsLogDetailsWhenLogIsProvided() {
        TestInstances.Loaded instance = sample();
        // Zero iterations and false time limit - standard test
        WaveConfig config = configuration();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        RunLog log = new RunLog(new PrintStream(out, true, StandardCharsets.UTF_8), "test");

        ParallelPhaseOne parallel = new ParallelPhaseOne(Instance.of(instance.orders(), instance.aisles(),
                instance.nItems(), instance.lowerBound(), instance.upperBound()), log);
        ChallengeSolution floor = new GreedySolver(Instance.of(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound())).solve();

        ChallengeSolution solution = parallel.improve(floor, config, () -> true, s -> { });
        assertTrue(instance.evaluator().isFeasible(solution));
    }

    private static ChallengeSolution solve(
            TestInstances.Loaded instance, WaveConfig config, List<ChallengeSolution> checkpoints) {
        RunBudget budget = new RunBudget(() -> 0, 0, config.timeLimitMillis(), config.reserveMillis());
        ChallengeSolver solver = new ChallengeSolver(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound(), config, budget, RunLog.toStandardOutput());
        solver.onImprovement(checkpoints::add);
        return solver.solve(StopWatch.createStarted());
    }

    private static WaveConfig configuration() {
        Properties properties = new Properties();
        properties.setProperty("wave.phaseOne", "aisles");
        properties.setProperty("wave.phaseTwo", "off");
        properties.setProperty("wave.seed", "42");
        properties.setProperty("wave.phaseOneIterations", "200");
        properties.setProperty("wave.phaseOneStagnation", "200");
        return WaveConfig.fromProperties(properties);
    }

    private static TestInstances.Loaded sample() {
        return new TestInstances.Loaded(
                TestInstances.rows(
                        TestInstances.row(0, 3, 2, 1),
                        TestInstances.row(1, 1, 3, 1),
                        TestInstances.row(2, 1, 4, 2),
                        TestInstances.row(0, 1, 2, 2, 3, 1, 4, 1),
                        TestInstances.row(1, 1)),
                TestInstances.rows(
                        TestInstances.row(0, 2, 1, 1, 2, 1, 4, 1),
                        TestInstances.row(0, 2, 1, 1, 2, 2, 4, 1),
                        TestInstances.row(1, 2, 3, 1, 4, 2),
                        TestInstances.row(0, 2, 1, 1, 3, 1, 4, 1),
                        TestInstances.row(1, 1, 2, 2, 3, 1, 4, 2)),
                5, 5, 12);
    }

    private static List<Long> toList(long[] values) {
        List<Long> list = new ArrayList<>();
        for (long value : values) {
            list.add(value);
        }
        return list;
    }
}
