package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AislePhaseOneTest {

    @Test
    void sameSeedProducesIdenticalSolutionAndCheckpointsEveryImprovement(@TempDir Path dir) throws IOException {
        TestInstances.Loaded loaded = new TestInstances.Loaded(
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
        SolutionEvaluator evaluator = loaded.evaluator();

        List<ChallengeSolution> firstCheckpoints = new ArrayList<>();
        List<ChallengeSolution> secondCheckpoints = new ArrayList<>();
        Path outputFile = dir.resolve("best_solution.txt");

        ChallengeSolution first = solve(loaded, "42", "200", "200", 0, s -> {
            firstCheckpoints.add(s);
            try {
                AtomicSolutionWriter.write(s, outputFile);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        ChallengeSolution second = solve(loaded, "42", "200", "200", 0, secondCheckpoints::add);

        assertEquals(first, second);
        assertEquals(firstCheckpoints, secondCheckpoints);
        assertTrue(firstCheckpoints.size() >= 2, "expected at least floor + 1 improvement");
        assertEquals(first, firstCheckpoints.get(firstCheckpoints.size() - 1));
        assertEquals(0, evaluator.objective(first).compareTo(new Fraction(5, 1)));
        for (int i = 0; i < firstCheckpoints.size(); i++) {
            assertTrue(evaluator.isFeasible(firstCheckpoints.get(i)));
            if (i > 0) {
                assertTrue(evaluator.objective(firstCheckpoints.get(i))
                        .compareTo(evaluator.objective(firstCheckpoints.get(i - 1))) > 0);
            }
        }
        ChallengeSolution persisted = SolutionReader.read(outputFile);
        assertEquals(first, persisted);
    }

    @Test
    void stagnationStopsByIterationsWithoutWaitingForTimeCeiling() {
        Instance tiny = Instance.of(
                TestInstances.rows(TestInstances.row(0, 4)),
                TestInstances.rows(TestInstances.row(0, 4), TestInstances.row(0, 4), TestInstances.row(1, 4)),
                2, 4, 4);
        ChallengeSolution floor = new GreedySolver(tiny).solve();
        Properties properties = new Properties();
        properties.setProperty("wave.phaseOne", "aisles");
        properties.setProperty("wave.phaseTwo", "off");
        properties.setProperty("wave.seed", "7");
        properties.setProperty("wave.phaseOneIterations", "1000000");
        properties.setProperty("wave.phaseOneStagnation", "25");
        WaveConfig config = WaveConfig.fromProperties(properties);

        AtomicInteger clockReads = new AtomicInteger();
        ChallengeSolution result = new AislePhaseOne(tiny).improve(floor, config, () -> {
            clockReads.incrementAndGet();
            return true;
        }, s -> { });

        assertEquals(floor, result);
        assertEquals(25, clockReads.get(), "must stop exactly when stagnation iterations reach 25");
    }

    @Test
    void respectsTwentyFivePercentTimeCeilingAndPreservesRemainingBudget() {
        Properties properties = new Properties();
        properties.setProperty("wave.timeLimitSeconds", "40");
        properties.setProperty("wave.reserveSeconds", "5");
        properties.setProperty("wave.phaseOne", "aisles");
        properties.setProperty("wave.phaseTwo", "on");
        properties.setProperty("wave.phaseOneIterations", "100000");
        properties.setProperty("wave.phaseOneStagnation", "100000");
        WaveConfig config = WaveConfig.fromProperties(properties);

        // Phase one limit is 40_000 / 4 = 10_000 ms; advance clock by 2_500 ms per check.
        AtomicLong clock = new AtomicLong(0);
        AtomicInteger phaseOneStepsBeforeCutoff = new AtomicInteger();
        RunBudget budget = new RunBudget(() -> {
            long current = clock.getAndAdd(2_500);
            phaseOneStepsBeforeCutoff.incrementAndGet();
            return current;
        }, 0, config.timeLimitMillis(), config.reserveMillis());

        long[] phaseTwoUsable = {-1};
        boolean[] phaseTwoCanStartNew = {false};
        ChallengeSolver solver = new ChallengeSolver(
                List.of(TestInstances.row(0, 2), TestInstances.row(1, 2)),
                List.of(TestInstances.row(0, 2), TestInstances.row(1, 2)),
                2, 2, 4, config, budget, RunLog.toStandardOutput(),
                (inst, sol, b, c, out) -> {
                    phaseTwoUsable[0] = b.usableMillis();
                    phaseTwoCanStartNew[0] = b.canStartNew();
                    return new PhaseTwo.Outcome(null, "no-op");
                });

        ChallengeSolution result = solver.solve(StopWatch.createStarted());
        assertNotNull(result);
        assertTrue(phaseOneStepsBeforeCutoff.get() < 20, "phase one stopped at ceiling, not 100k iterations");
        assertTrue(phaseTwoCanStartNew[0], "budget.canStartNew() must remain true after phase one hits its 25% cap");
        assertTrue(phaseTwoUsable[0] > 0, "phase two must still have budget after phase one hits its 25% cap");
    }

    @Test
    void respectsShortWallClockTimeLimitThroughSolveAndLogsPhaseOne() {
        int nOrders = 1_000;
        int nItems = 50;
        int nAisles = 50;
        List<Map<Integer, Integer>> orders = new ArrayList<>(nOrders);
        for (int o = 0; o < nOrders; o++) {
            orders.add(TestInstances.row(o % nItems, 1, (o + 1) % nItems, 1));
        }
        List<Map<Integer, Integer>> aisles = new ArrayList<>(nAisles);
        for (int a = 0; a < nAisles; a++) {
            aisles.add(TestInstances.row(a, 50, (a + 1) % nItems, 50));
        }

        Properties properties = new Properties();
        properties.setProperty("wave.timeLimitSeconds", "2");
        properties.setProperty("wave.reserveSeconds", "0");
        properties.setProperty("wave.phaseOne", "aisles");
        properties.setProperty("wave.phaseTwo", "on");
        properties.setProperty("wave.phaseOneIterations", "1000000");
        properties.setProperty("wave.phaseOneStagnation", "1000000");
        WaveConfig config = WaveConfig.fromProperties(properties);

        RunBudget budget = TestInstances.budgetFromNow(config.timeLimitMillis(), config.reserveMillis());
        ByteArrayOutputStream logBytes = new ByteArrayOutputStream();
        RunLog log = new RunLog(new PrintStream(logBytes, true, StandardCharsets.UTF_8), "test");

        boolean[] phaseTwoSawValidBudget = {false};
        long started = System.currentTimeMillis();
        ChallengeSolver solver = new ChallengeSolver(
                orders, aisles, nItems, 10, 40, config, budget, log,
                (inst, sol, b, c, out) -> {
                    phaseTwoSawValidBudget[0] = b.canStartNew() && b.usableMillis() > 0;
                    return new PhaseTwo.Outcome(null, "no-op");
                });

        ChallengeSolution result = solver.solve(StopWatch.createStarted());
        long elapsed = System.currentTimeMillis() - started;

        assertNotNull(result);
        assertTrue(new SolutionEvaluator(Instance.of(orders, aisles, nItems, 10, 40)).isFeasible(result));
        assertTrue(elapsed < 1_500, "phase one must stop around 25% of 2s (~500ms), took " + elapsed + " ms");
        assertTrue(phaseTwoSawValidBudget[0], "budget.canStartNew() must still be true for phase two");
        assertTrue(budget.canStartNew(), "budget.canStartNew() must remain true at end of run");

        String logText = logBytes.toString(StandardCharsets.UTF_8);
        assertTrue(logText.contains("wave.phaseOne=aisles"), logText);
        assertTrue(logText.contains("phase_one:"), logText);
        assertTrue(logText.contains("termination: completed"), logText);
    }

    @Test
    void exhaustedBudgetStillReturnsAndCheckpointsTheFloor() {
        TestInstances.Loaded loaded = new TestInstances.Loaded(
                TestInstances.rows(TestInstances.row(0, 4), TestInstances.row(1, 4)),
                TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(0, 2), TestInstances.row(1, 4)),
                2, 4, 4);
        List<ChallengeSolution> checkpoints = new ArrayList<>();
        ChallengeSolution floor = solve(loaded, "7", "0", "0", 0, s -> { });
        ChallengeSolution result = solve(loaded, "7", "100", "100", 585_000, checkpoints::add);

        assertEquals(floor, result);
        assertEquals(List.of(floor), checkpoints);
    }

    @Test
    void repairsKnapsackWhenLargestOrderOvershootsLowerBound() {
        // Greedy descending picks order 0 (4 units), leaving only 2 < UB=6, which fails LB=5.
        // Repair must recover orders {1, 2} (3 + 3 = 6 units) on aisle 0.
        TestInstances.Loaded loaded = new TestInstances.Loaded(
                TestInstances.rows(
                        TestInstances.row(0, 4),
                        TestInstances.row(0, 3),
                        TestInstances.row(0, 3)),
                TestInstances.rows(
                        TestInstances.row(0, 6),
                        TestInstances.row(1, 6)),
                2, 5, 6);
        ChallengeSolution result = solve(loaded, "11", "50", "50", 0, s -> { });
        assertTrue(loaded.evaluator().isFeasible(result));
        assertEquals(0, loaded.evaluator().objective(result).compareTo(new Fraction(6, 1)));
    }

    @Test
    void reachesBruteForceOptimumOnTinySevenOrderSyntheticInstanceThroughSolve() {
        // 7 orders, 4 items, 5 aisles. Greedy floor takes order 0 (5 units) across aisles {0,1,2} -> 5/3.
        // Optimum packs orders {1, 2, 3, 4} = 8 units in aisle 3 alone -> 8/1 = 8.
        TestInstances.Loaded loaded = new TestInstances.Loaded(
                TestInstances.rows(
                        TestInstances.row(0, 3, 1, 2),
                        TestInstances.row(2, 2),
                        TestInstances.row(2, 2),
                        TestInstances.row(3, 2),
                        TestInstances.row(3, 2),
                        TestInstances.row(0, 1, 2, 1),
                        TestInstances.row(1, 1, 3, 1)),
                TestInstances.rows(
                        TestInstances.row(0, 2, 1, 1),
                        TestInstances.row(0, 1, 1, 1),
                        TestInstances.row(0, 1, 2, 1),
                        TestInstances.row(2, 4, 3, 4),
                        TestInstances.row(0, 1, 1, 1, 2, 1, 3, 1)),
                4, 5, 8);
        SolutionEvaluator evaluator = loaded.evaluator();
        ChallengeSolution floor = solve(loaded, "7", "0", "0", 0, s -> { });
        ChallengeSolution result = solve(loaded, "7", "500", "200", 0, s -> { });
        Fraction exactOptimum = bruteForceAllSubsets(evaluator, 7, 5);

        assertTrue(evaluator.isFeasible(floor));
        assertTrue(evaluator.isFeasible(result));
        assertTrue(evaluator.objective(result).compareTo(evaluator.objective(floor)) > 0);
        assertEquals(0, evaluator.objective(result).compareTo(exactOptimum));
    }

    @Test
    void reachesBruteForceOptimumOnOfficialInstance0002ThroughSolve() throws IOException {
        Path instancePath = Path.of("datasets", "a", "instance_0002.txt");
        TestInstances.Loaded loaded = TestInstances.load(instancePath);
        SolutionEvaluator evaluator = loaded.evaluator();

        Properties properties = new Properties();
        properties.setProperty("wave.phaseOne", "aisles");
        properties.setProperty("wave.phaseTwo", "off");
        properties.setProperty("wave.seed", String.valueOf(WaveConfig.DEFAULT_SEED));
        WaveConfig config = WaveConfig.fromProperties(properties);

        ChallengeSolver solver = new ChallengeSolver(
                loaded.orders(), loaded.aisles(), loaded.nItems(),
                loaded.lowerBound(), loaded.upperBound(),
                config, TestInstances.budgetFromNow(config.timeLimitMillis(), config.reserveMillis()),
                RunLog.toStandardOutput());
        ChallengeSolution result = solver.solve(StopWatch.createStarted());

        Fraction exactOptimum = bruteForceInstance0002(loaded, evaluator);
        assertTrue(evaluator.isFeasible(result));
        assertEquals(0, evaluator.objective(result).compareTo(exactOptimum));
    }

    @Test
    void feasibleAndNeverWorseThanGreedyFloorAcrossSetA() throws IOException {
        int checked = 0;
        for (Path file : TestInstances.officialInstances()) {
            if (!file.getParent().getFileName().toString().equals("a")) {
                continue;
            }
            TestInstances.Loaded loaded = TestInstances.load(file);
            SolutionEvaluator evaluator = loaded.evaluator();
            ChallengeSolution floor = solve(loaded, String.valueOf(WaveConfig.DEFAULT_SEED), "0", "0", 0, s -> { });
            ChallengeSolution improved = solve(
                    loaded, String.valueOf(WaveConfig.DEFAULT_SEED), "200", "100", 0, s -> { });

            assertNotNull(floor, file.toString());
            assertNotNull(improved, file.toString());
            assertTrue(evaluator.isFeasible(improved), file.toString());
            assertTrue(evaluator.objective(improved).compareTo(evaluator.objective(floor)) >= 0,
                    file + ": improved " + evaluator.objective(improved) + " < floor " + evaluator.objective(floor));
            checked++;
        }
        assertEquals(20, checked);
    }

    private static ChallengeSolution solve(
            TestInstances.Loaded loaded,
            String seed,
            String iterations,
            String stagnation,
            long elapsedMillis,
            java.util.function.Consumer<ChallengeSolution> checkpoint) {
        Properties properties = new Properties();
        properties.setProperty("wave.phaseOne", "aisles");
        properties.setProperty("wave.phaseTwo", "off");
        properties.setProperty("wave.seed", seed);
        properties.setProperty("wave.phaseOneIterations", iterations);
        properties.setProperty("wave.phaseOneStagnation", stagnation);
        WaveConfig config = WaveConfig.fromProperties(properties);
        RunBudget budget = new RunBudget(() -> elapsedMillis, 0, config.timeLimitMillis(), config.reserveMillis());
        ChallengeSolver solver = new ChallengeSolver(
                loaded.orders(), loaded.aisles(), loaded.nItems(),
                loaded.lowerBound(), loaded.upperBound(), config, budget, RunLog.toStandardOutput());
        solver.onImprovement(checkpoint);
        return solver.solve(StopWatch.createStarted());
    }

    private static Fraction bruteForceAllSubsets(SolutionEvaluator evaluator, int nOrders, int nAisles) {
        Fraction best = new Fraction(0, 1);
        int maxOrderMask = 1 << nOrders;
        int maxAisleMask = 1 << nAisles;
        for (int orderMask = 1; orderMask < maxOrderMask; orderMask++) {
            Set<Integer> orders = bits(orderMask, nOrders);
            for (int aisleMask = 1; aisleMask < maxAisleMask; aisleMask++) {
                ChallengeSolution candidate = new ChallengeSolution(orders, bits(aisleMask, nAisles));
                if (evaluator.isFeasible(candidate) && evaluator.objective(candidate).compareTo(best) > 0) {
                    best = evaluator.objective(candidate);
                }
            }
        }
        return best;
    }

    private static Fraction bruteForceInstance0002(TestInstances.Loaded loaded, SolutionEvaluator evaluator) {
        int nOrders = loaded.orders().size();
        int nAisles = loaded.aisles().size();
        Fraction best = new Fraction(0, 1);
        // Instance 0002 has 7 orders and UB = 2: any feasible wave has at most 2 units,
        // and any feasible wave visiting <= 2 aisles covers all possible optima >= 1.
        for (int orderMask = 1; orderMask < (1 << nOrders); orderMask++) {
            Set<Integer> orders = bits(orderMask, nOrders);
            long units = 0;
            for (int order : orders) {
                for (int q : loaded.orders().get(order).values()) {
                    units += q;
                }
            }
            if (units < loaded.lowerBound() || units > loaded.upperBound()) {
                continue;
            }
            for (int a1 = 0; a1 < nAisles; a1++) {
                ChallengeSolution single = new ChallengeSolution(orders, Set.of(a1));
                if (evaluator.isFeasible(single) && evaluator.objective(single).compareTo(best) > 0) {
                    best = evaluator.objective(single);
                }
                for (int a2 = a1 + 1; a2 < nAisles; a2++) {
                    ChallengeSolution pair = new ChallengeSolution(orders, Set.of(a1, a2));
                    if (evaluator.isFeasible(pair) && evaluator.objective(pair).compareTo(best) > 0) {
                        best = evaluator.objective(pair);
                    }
                }
            }
        }
        return best;
    }

    private static Set<Integer> bits(int mask, int size) {
        Set<Integer> set = new TreeSet<>();
        for (int i = 0; i < size; i++) {
            if ((mask & (1 << i)) != 0) {
                set.add(i);
            }
        }
        return set;
    }
}
