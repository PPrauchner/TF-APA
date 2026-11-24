package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Test;

class GreedySolverTest {

    private static ChallengeSolution solve(ChallengeSolver solver) {
        return solver.solve(StopWatch.createStarted());
    }

    @Test
    void solutionIsFeasibleOnTinyInstance() {
        List<Map<Integer, Integer>> orders =
                TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 3), TestInstances.row(0, 1, 2, 4));
        List<Map<Integer, Integer>> aisles = TestInstances.rows(
                TestInstances.row(0, 2, 1, 1), TestInstances.row(1, 5, 2, 4), TestInstances.row(0, 9));
        ChallengeSolution solution = solve(TestInstances.solver(orders, aisles, 3, 3, 8));

        assertNotNull(solution);
        assertTrue(new SolutionEvaluator(Instance.of(orders, aisles, 3, 3, 8)).isFeasible(solution));
    }

    @Test
    void waveHasAtLeastOneOrderAndOneAisleWhenLowerBoundIsZero() {
        List<Map<Integer, Integer>> orders = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 1));
        List<Map<Integer, Integer>> aisles = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 1));
        ChallengeSolution solution = solve(TestInstances.solver(orders, aisles, 2, 0, 1));

        assertNotNull(solution);
        assertEquals(1, solution.orders().size());
        assertEquals(1, solution.aisles().size());
        assertTrue(new SolutionEvaluator(Instance.of(orders, aisles, 2, 0, 1)).isFeasible(solution));
    }

    @Test
    void prunesAislesThatTheWaveDoesNotNeed() {
        List<Map<Integer, Integer>> orders = TestInstances.rows(TestInstances.row(0, 4));
        List<Map<Integer, Integer>> aisles =
                TestInstances.rows(TestInstances.row(0, 4), TestInstances.row(0, 1), TestInstances.row(1, 7));
        ChallengeSolution solution = solve(TestInstances.solver(orders, aisles, 2, 4, 4));

        assertEquals(1, solution.aisles().size());
        assertTrue(solution.aisles().contains(0));
    }

    @Test
    void feasibleOnEveryInstanceOfSetA() throws IOException {
        int checked = 0;
        for (Path file : TestInstances.officialInstances()) {
            if (!file.getParent().getFileName().toString().equals("a")) {
                continue;
            }
            TestInstances.Loaded loaded = TestInstances.load(file);
            ChallengeSolution solution = solve(loaded.solver());
            assertNotNull(solution, file.toString());
            assertTrue(loaded.evaluator().isFeasible(solution), file.toString());
            checked++;
        }
        assertEquals(20, checked);
    }
}
