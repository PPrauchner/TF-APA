package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Phase two in a real child JVM: injected failure, missing native library and the real solver.
 * Starts JVMs and loads the OR-Tools natives, so it only runs with {@code mvn test -Pheavy-tests}.
 */
@Tag("heavy")
class PhaseTwoChildProcessHeavyTest {
    private static final List<Map<Integer, Integer>> ORDERS =
            TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 1));
    private static final List<Map<Integer, Integer>> AISLES =
            TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 1));
    private static final ChallengeSolution GREEDY = new ChallengeSolution(Set.of(0, 1), Set.of(0, 1));

    private final ByteArrayOutputStream logBytes = new ByteArrayOutputStream();

    private ChallengeSolution solve(
            List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int nItems, int lb, int ub,
            WaveConfig.PhaseTwo mode, long limitMillis, PhaseTwo phaseTwo) {
        long reserve = 5_000;
        WaveConfig config = new WaveConfig(
                limitMillis, reserve, WaveConfig.DEFAULT_SEED, WaveConfig.PhaseOne.AISLES, mode, 0, 0);
        RunLog log = new RunLog(new PrintStream(logBytes, true, StandardCharsets.UTF_8), "test");
        return new ChallengeSolver(orders, aisles, nItems, lb, ub, config,
                TestInstances.budgetFromNow(limitMillis, reserve), log, phaseTwo).solve(StopWatch.createStarted());
    }

    private String log() {
        return logBytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void injectedFailureKillsTheChildAndKeepsPhaseOne() {
        // The injected child writes every order in aisle 0 (objective 3/1, infeasible) and halts.
        ChallengeSolution solution =
                solve(ORDERS, AISLES, 2, 1, 3, WaveConfig.PhaseTwo.FAIL, 30_000, new ChildProcessPhaseTwo());
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("rejected infeasible candidate (child exit " + PhaseTwoWorker.EXIT_INJECTED_FAILURE),
                log());
    }

    @Test
    void missingNativeLibraryKeepsPhaseOne() throws URISyntaxException {
        // Only the group's classes: OR-Tools (and its natives) cannot be loaded in the child.
        String classesOnly = Path.of(PhaseTwoWorker.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .toString();
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        ChallengeSolution solution = solve(ORDERS, AISLES, 2, 1, 3, WaveConfig.PhaseTwo.ON, 30_000,
                new ChildProcessPhaseTwo(java, classesOnly));
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("kept phase one (child exit " + PhaseTwoWorker.EXIT_FAILED + ", no solution written)"),
                log());
    }

    @Test
    void dinkelbachFindsTheOptimumOfATinyInstance() {
        long limit = 30_000;
        long started = System.currentTimeMillis();
        ChallengeSolution solution =
                solve(ORDERS, AISLES, 2, 1, 3, WaveConfig.PhaseTwo.ON, limit, new ChildProcessPhaseTwo());
        assertEquals(new ChallengeSolution(Set.of(0), Set.of(0)), solution, log());
        assertTrue(System.currentTimeMillis() - started < limit, "phase two must end inside the budget");
        assertTrue(log().contains("phase_two_status: improved (child exit 0)"), log());
    }

    @Test
    void phaseTwoImprovesAnInstanceOfSetAWithinTheBudget() throws IOException {
        // Stops at the first instance that improves (a-0001 does within seconds); 20 s per
        // instance is only the worst case if none does.
        long limit = 20_000;
        for (Path file : TestInstances.officialInstances()) {
            if (!file.getParent().getFileName().toString().equals("a")) {
                continue;
            }
            TestInstances.Loaded loaded = TestInstances.load(file);
            ChallengeSolution floor = new GreedySolver(
                    Instance.of(loaded.orders(), loaded.aisles(), loaded.nItems(), loaded.lowerBound(), loaded.upperBound()))
                    .solve();
            long started = System.currentTimeMillis();
            ChallengeSolution solution = solve(loaded.orders(), loaded.aisles(), loaded.nItems(), loaded.lowerBound(),
                    loaded.upperBound(), WaveConfig.PhaseTwo.ON, limit, new ChildProcessPhaseTwo());
            long elapsed = System.currentTimeMillis() - started;

            assertTrue(elapsed < limit, file + " took " + elapsed + " ms");
            assertTrue(loaded.evaluator().isFeasible(solution), file + "\n" + log());
            int comparison = loaded.evaluator().objective(solution).compareTo(loaded.evaluator().objective(floor));
            assertTrue(comparison >= 0, file + " got worse\n" + log());
            if (comparison > 0) {
                return;
            }
        }
        fail("phase two improved no instance of a\n" + log());
    }
}
