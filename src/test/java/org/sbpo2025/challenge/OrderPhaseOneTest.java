package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Test;

class OrderPhaseOneTest {
    private final TestInstances.Loaded instance = new TestInstances.Loaded(
            List.of(TestInstances.row(0, 4), TestInstances.row(1, 4)),
            List.of(TestInstances.row(0, 2), TestInstances.row(0, 2), TestInstances.row(1, 4)),
            2, 4, 4);
    private final SolutionEvaluator evaluator = instance.evaluator();

    @Test
    void reachesBruteForceOptimumThroughSolveAndCheckpointsEachImprovement() {
        List<ChallengeSolution> checkpoints = new ArrayList<>();
        ChallengeSolution floor = solve("orders", 0, 0, new ArrayList<>());
        ChallengeSolution result = solve("orders", 0, checkpoints);

        assertEquals(result, solve("orders", 0, new ArrayList<>()));
        assertEquals(List.of(floor, result), checkpoints);
        assertTrue(evaluator.isFeasible(floor));
        assertTrue(evaluator.isFeasible(result));
        assertTrue(evaluator.objective(result).compareTo(evaluator.objective(floor)) > 0);
        assertEquals(0, evaluator.objective(result).compareTo(bruteForce()));
    }

    @Test
    void checksTheClockOncePerGreedyStepNotPerAisle() {
        List<java.util.Map<Integer, Integer>> orders = new ArrayList<>();
        List<java.util.Map<Integer, Integer>> aisles = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            orders.add(TestInstances.row(0, 1));
        }
        for (int i = 0; i < 300; i++) {
            aisles.add(TestInstances.row(0, i == 0 ? 1 : 6));
        }
        Instance wide = Instance.of(orders, aisles, 1, 1, 6);
        WaveConfig config = WaveConfig.fromProperties(new Properties());
        int[] calls = {0};
        ChallengeSolution floor = new ChallengeSolution(Set.of(0), Set.of(0));
        new OrderPhaseOne(wide).improve(floor, config, () -> {
            calls[0]++;
            return true;
        }, solution -> { });
        assertTrue(calls[0] < 300 * 5, "clock reads: " + calls[0]);
    }

    @Test
    void exhaustedBudgetStillReturnsAndCheckpointsTheFloor() {
        List<ChallengeSolution> checkpoints = new ArrayList<>();
        ChallengeSolution floor = solve("orders", 0, 0, new ArrayList<>());
        assertEquals(floor, solve("orders", 585_000, checkpoints));
        assertEquals(List.of(floor), checkpoints);
    }

    private ChallengeSolution solve(String mode, long elapsed, List<ChallengeSolution> checkpoints) {
        return solve(mode, elapsed, 100, checkpoints);
    }

    private ChallengeSolution solve(String mode, long elapsed, long iterations, List<ChallengeSolution> checkpoints) {
        Properties properties = new Properties();
        properties.setProperty("wave.phaseOne", mode);
        properties.setProperty("wave.phaseTwo", "off");
        properties.setProperty("wave.seed", "7");
        properties.setProperty("wave.phaseOneIterations", String.valueOf(iterations));
        properties.setProperty("wave.phaseOneStagnation", "100");
        WaveConfig config = WaveConfig.fromProperties(properties);
        RunBudget budget = new RunBudget(() -> elapsed, 0, config.timeLimitMillis(), config.reserveMillis());
        ChallengeSolver solver = new ChallengeSolver(instance.orders(), instance.aisles(), instance.nItems(),
                instance.lowerBound(), instance.upperBound(), config, budget, RunLog.toStandardOutput());
        solver.onImprovement(checkpoints::add);
        return solver.solve(StopWatch.createStarted());
    }

    private Fraction bruteForce() {
        Fraction best = new Fraction(0, 1);
        for (Set<Integer> orders : List.of(Set.of(0), Set.of(1), Set.of(0, 1))) {
            for (Set<Integer> aisles : List.of(Set.of(0), Set.of(1), Set.of(2),
                    Set.of(0, 1), Set.of(0, 2), Set.of(1, 2), Set.of(0, 1, 2))) {
                ChallengeSolution candidate = new ChallengeSolution(orders, aisles);
                if (evaluator.isFeasible(candidate) && evaluator.objective(candidate).compareTo(best) > 0) {
                    best = evaluator.objective(candidate);
                }
            }
        }
        return best;
    }
}
