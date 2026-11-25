package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Test;

/**
 * Phase two through the {@link PhaseTwo} seam, in process: whatever phase two does, the phase
 * one solution survives unless phase two returns a feasible, strictly better wave.
 */
class PhaseTwoFallbackTest {
    /*
     * The greedy floor takes both orders (3 units) and both aisles: 3/2. Order 0 alone in
     * aisle 0 gives 2/1, which is better.
     */
    private static final List<Map<Integer, Integer>> ORDERS =
            TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 1));
    private static final List<Map<Integer, Integer>> AISLES =
            TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 1));
    private static final ChallengeSolution GREEDY = new ChallengeSolution(Set.of(0, 1), Set.of(0, 1));
    private static final ChallengeSolution BETTER = new ChallengeSolution(Set.of(0), Set.of(0));

    private final ByteArrayOutputStream logBytes = new ByteArrayOutputStream();
    private final List<ChallengeSolution> checkpoints = new ArrayList<>();

    private ChallengeSolution solve(WaveConfig.PhaseTwo mode, PhaseTwo phaseTwo) {
        WaveConfig config = new WaveConfig(
                60_000, 5_000, WaveConfig.DEFAULT_SEED, WaveConfig.PhaseOne.AISLES, mode, 0, 0);
        RunLog log = new RunLog(new PrintStream(logBytes, true, StandardCharsets.UTF_8), "test");
        ChallengeSolver solver = new ChallengeSolver(
                ORDERS, AISLES, 2, 1, 3, config, TestInstances.budgetFromNow(60_000, 5_000), log, phaseTwo);
        solver.onImprovement(checkpoints::add);
        return solver.solve(StopWatch.createStarted());
    }

    private String log() {
        return logBytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void greedyIsTheExpectedPhaseOneSolution() {
        assertEquals(GREEDY, solve(WaveConfig.PhaseTwo.OFF, (i, s, b, c, out) -> null));
    }

    @Test
    void exceptionKeepsPhaseOne() {
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            throw new IllegalStateException("solver exploded");
        });
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("phase_two_status: kept phase one (failed: java.lang.IllegalStateException"), log());
        assertTrue(log().contains("phase_two: "), log());
    }

    @Test
    void errorSuchAsMissingNativeLibraryKeepsPhaseOne() {
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            throw new UnsatisfiedLinkError("no jniortools in java.library.path");
        });
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("UnsatisfiedLinkError"), log());
    }

    @Test
    void outOfMemoryKeepsPhaseOne() {
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            throw new OutOfMemoryError("Java heap space");
        });
        assertEquals(GREEDY, solution);
    }

    @Test
    void phaseOneIsCheckpointedBeforePhaseTwoStarts() {
        List<ChallengeSolution> seenWhenPhaseTwoStarted = new ArrayList<>();
        solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            seenWhenPhaseTwoStarted.addAll(checkpoints);
            throw new IllegalStateException("dies after start");
        });
        assertEquals(List.of(GREEDY), seenWhenPhaseTwoStarted);
    }

    @Test
    void infeasibleCandidateIsRejectedEvenWithAHigherObjective() {
        // All units in one aisle: objective 3/1, but aisle 0 has no stock of item 1.
        ChallengeSolution infeasible = new ChallengeSolution(Set.of(0, 1), Set.of(0));
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON,
                (i, s, b, c, out) -> new PhaseTwo.Outcome(infeasible, "fake"));
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("rejected infeasible candidate"), log());
    }

    @Test
    void candidateThatIsNotStrictlyBetterIsNotTaken() {
        // The phase one wave itself: feasible, same objective, so not an improvement.
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON,
                (i, s, b, c, out) -> new PhaseTwo.Outcome(new ChallengeSolution(Set.of(0, 1), Set.of(0, 1)), "fake"));
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("no strict improvement"), log());
        assertEquals(1, checkpoints.size());
    }

    @Test
    void worseCandidateIsNotTaken() {
        // Order 1 alone: objective 1/1 < 3/2.
        ChallengeSolution worse = new ChallengeSolution(Set.of(1), Set.of(1));
        assertEquals(GREEDY, solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> new PhaseTwo.Outcome(worse, "fake")));
    }

    @Test
    void feasibleStrictlyBetterCandidateReplacesPhaseOneAndIsCheckpointed() {
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON,
                (i, s, b, c, out) -> new PhaseTwo.Outcome(BETTER, "fake"));
        assertEquals(BETTER, solution);
        assertEquals(List.of(GREEDY, BETTER), checkpoints);
        assertTrue(log().contains("phase_two_status: improved"), log());
        assertTrue(log().contains("phase_two: "), log());
        assertTrue(log().contains("objective 2/1"), log());
    }

    @Test
    void candidateHandedOverWhilePhaseTwoRunsIsWrittenBeforeItEnds() {
        List<ChallengeSolution> writtenBeforeReturn = new ArrayList<>();
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            out.accept(BETTER);
            writtenBeforeReturn.addAll(checkpoints);
            return new PhaseTwo.Outcome(BETTER, "fake");
        });
        assertEquals(List.of(GREEDY, BETTER), writtenBeforeReturn);
        assertEquals(BETTER, solution);
        assertEquals(List.of(GREEDY, BETTER), checkpoints, "the same candidate is not written twice");
    }

    @Test
    void improvementHandedOverSurvivesALaterFailure() {
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            out.accept(BETTER);
            throw new IllegalStateException("child died after improving");
        });
        assertEquals(BETTER, solution);
        assertTrue(log().contains("phase_two_status: improved (failed: java.lang.IllegalStateException"), log());
        assertTrue(log().contains("objective 2/1"), log());
    }

    @Test
    void infeasibleCandidateHandedOverWhileRunningIsNotWritten() {
        ChallengeSolution infeasible = new ChallengeSolution(Set.of(0, 1), Set.of(0));
        ChallengeSolution solution = solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            out.accept(infeasible);
            return new PhaseTwo.Outcome(infeasible, "fake");
        });
        assertEquals(GREEDY, solution);
        assertEquals(List.of(GREEDY), checkpoints);
    }

    @Test
    void phaseTwoOffNeverCallsIt() {
        AtomicBoolean called = new AtomicBoolean();
        solve(WaveConfig.PhaseTwo.OFF, (i, s, b, c, out) -> {
            called.set(true);
            return new PhaseTwo.Outcome(BETTER, "fake");
        });
        assertFalse(called.get());
        assertTrue(log().contains("skipped: wave.phaseTwo=off"), log());
    }

    @Test
    void phaseTwoIsNotStartedInsideTheReserve() {
        AtomicBoolean called = new AtomicBoolean();
        WaveConfig config = new WaveConfig(1_000, 1_000, WaveConfig.DEFAULT_SEED, WaveConfig.PhaseOne.AISLES,
                WaveConfig.PhaseTwo.ON);
        RunLog log = new RunLog(new PrintStream(logBytes, true, StandardCharsets.UTF_8), "test");
        ChallengeSolution solution = new ChallengeSolver(ORDERS, AISLES, 2, 1, 3, config,
                TestInstances.budgetFromNow(1_000, 1_000), log, (i, s, b, c, out) -> {
                    called.set(true);
                    return new PhaseTwo.Outcome(BETTER, "fake");
                }).solve(StopWatch.createStarted());
        assertFalse(called.get());
        assertEquals(GREEDY, solution);
        assertTrue(log().contains("skipped: budget exhausted"), log());
    }

    @Test
    void phaseTwoReceivesThePhaseOneSolution() {
        List<ChallengeSolution> starts = new ArrayList<>();
        solve(WaveConfig.PhaseTwo.ON, (i, s, b, c, out) -> {
            starts.add(s);
            return new PhaseTwo.Outcome(null, "nothing found");
        });
        assertEquals(List.of(GREEDY), starts);
        assertNotEquals(-1, log().indexOf("kept phase one (nothing found)"), log());
    }
}
