package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.commons.lang3.time.StopWatch;
import org.junit.jupiter.api.Test;

class RunLogTest {

    private static String logOf(ByteArrayOutputStream bytes) {
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /** The git.properties the build writes into the jar. */
    private static InputStream buildProperties(String... lines) {
        return new ByteArrayInputStream(String.join(System.lineSeparator(), lines)
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void logCarriesConfigSeedPhasesTerminationAndCommit() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        RunLog log = new RunLog(new PrintStream(bytes, true, StandardCharsets.UTF_8), "abc1234");
        WaveConfig config = WaveConfig.fromProperties(new Properties());

        log.start(config);
        log.phase("phase_one", 12, new Fraction(9, 2));
        log.finish("completed");

        String text = logOf(bytes);
        assertTrue(text.contains("wave.timeLimitSeconds=600"), text);
        assertTrue(text.contains("seed: " + config.seed()), text);
        assertTrue(text.contains("commit: abc1234"), text);
        assertTrue(text.contains("phase_one: 12 ms, objective 9/2"), text);
        assertTrue(text.contains("termination: completed"), text);
    }

    @Test
    void solverWritesTheLogAndStopsForTheBudgetWhenItIsAlreadySpent() {
        List<Map<Integer, Integer>> orders = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 3));
        List<Map<Integer, Integer>> aisles = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 5));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Properties properties = new Properties();
        properties.setProperty("wave.timeLimitSeconds", "1");
        properties.setProperty("wave.reserveSeconds", "1");
        WaveConfig config = WaveConfig.fromProperties(properties);
        RunBudget budget = RunBudget.forProcess(config);
        RunLog log = new RunLog(new PrintStream(bytes, true, StandardCharsets.UTF_8), "abc1234");

        ChallengeSolution solution = new ChallengeSolver(orders, aisles, 2, 2, 5, config, budget, log)
                .solve(StopWatch.createStarted());

        assertNotNull(solution, "the greedy floor is always written, even with no usable budget");
        String text = logOf(bytes);
        assertTrue(text.contains("greedy_floor:"), text);
        assertTrue(text.contains("termination: budget_exhausted"), text);
    }

    @Test
    void floorAndPhaseOneAreLoggedUnderTheirOwnNamesAndTheRunCompletes() {
        List<Map<Integer, Integer>> orders = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 3));
        List<Map<Integer, Integer>> aisles = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 5));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        WaveConfig config = WaveConfig.fromProperties(new Properties());
        RunBudget budget = TestInstances.budgetFromNow(config.timeLimitMillis(), config.reserveMillis());
        RunLog log = new RunLog(new PrintStream(bytes, true, StandardCharsets.UTF_8), "abc1234");

        ChallengeSolution solution = new ChallengeSolver(
                        orders, aisles, 2, 2, 5, config, budget, log,
                        (instance, start, runBudget, waveConfig, candidates) ->
                                new PhaseTwo.Outcome(null, "no-op"))
                .solve(StopWatch.createStarted());

        assertNotNull(solution);
        String text = logOf(bytes);
        assertTrue(text.contains("greedy_floor:"), text);
        assertTrue(text.contains("phase_one:"), text);
        assertTrue(text.indexOf("greedy_floor:") < text.indexOf("phase_one:"),
                "the greedy floor is logged before phase one, under its own name: " + text);
        assertTrue(text.contains("termination: completed"), text);
    }

    @Test
    void phaseTwoStoppingAtItsOwnDeadlineEndsAsBudgetExhausted() {
        List<Map<Integer, Integer>> orders = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 3));
        List<Map<Integer, Integer>> aisles = TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 5));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Properties properties = new Properties();
        properties.setProperty("wave.timeLimitSeconds", "10");
        properties.setProperty("wave.reserveSeconds", "1");
        properties.setProperty("wave.phaseOneIterations", "0");
        properties.setProperty("wave.phaseOneStagnation", "0");
        WaveConfig config = WaveConfig.fromProperties(properties);
        AtomicLong clock = new AtomicLong(0);
        RunBudget budget = new RunBudget(clock::get, 0, config.timeLimitMillis(), config.reserveMillis());
        RunLog log = new RunLog(new PrintStream(bytes, true, StandardCharsets.UTF_8), "abc1234");

        ChallengeSolution solution = new ChallengeSolver(
                        orders, aisles, 2, 2, 5, config, budget, log,
                        // Phase two takes the whole usable budget as its deadline and stops
                        // one safety margin short of it, which is the moment to catch: the budget
                        // is not spent yet, and the work was still cut by the clock.
                        (instance, start, runBudget, waveConfig, candidates) -> {
                            clock.set(config.timeLimitMillis() - config.reserveMillis()
                                    - DinkelbachSolver.SAFETY_MILLIS);
                            return new PhaseTwo.Outcome(null, "deadline");
                        })
                .solve(StopWatch.createStarted());

        assertNotNull(solution);
        assertTrue(budget.canStartNew(), "the budget still has the safety margin left over");
        String text = logOf(bytes);
        assertTrue(text.contains("phase_two:"), text);
        assertTrue(text.contains("termination: budget_exhausted"), text);
    }

    @Test
    void commitComesFromTheBuildAndNotFromGitAtRunTime() throws IOException {
        assertEquals("abc1234", RunLog.commitFrom(
                buildProperties("git.commit.id.abbrev=abc1234", "git.dirty=false")));
        assertEquals("abc1234", RunLog.commitFrom(buildProperties("git.commit.id.abbrev=abc1234")),
                "no dirty flag recorded is not a dirty tree");
    }

    @Test
    void aDirtyWorkingTreeIsMarkedNextToTheCommit() throws IOException {
        assertEquals("abc1234 (dirty)", RunLog.commitFrom(
                buildProperties("git.commit.id.abbrev=abc1234", "git.dirty=true")));
    }

    @Test
    void aRootGitPropertiesFromAnotherJarIsNeverTakenForOurs() {
        assertNotNull(
                RunLogTest.class.getClassLoader().getResource("git.properties"),
                "src/test/resources/git.properties must be on the classpath, or this test proves nothing");

        assertFalse(
                RunLog.commitFromBuild().contains("fixture-root"),
                "the commit must come from the resource next to the class, not from the classpath root");
    }

    @Test
    void withoutAHashTheLogSaysWhyInsteadOfUnknown() throws IOException {
        assertEquals(RunLog.NO_COMMIT, RunLog.commitFrom(null), "jar carries no git.properties");
        assertEquals(RunLog.NO_COMMIT, RunLog.commitFrom(buildProperties("git.branch=master")),
                "git.properties without the hash");
        assertEquals(RunLog.NO_COMMIT, RunLog.commitFrom(buildProperties("git.commit.id.abbrev=")),
                "hash recorded empty");
        assertTrue(RunLog.NO_COMMIT.contains("without a git repository"), RunLog.NO_COMMIT);
    }
}
