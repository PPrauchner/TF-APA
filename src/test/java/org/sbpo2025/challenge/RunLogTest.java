package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class RunLogTest {

    private static String logOf(ByteArrayOutputStream bytes) {
        return bytes.toString(StandardCharsets.UTF_8);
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
                .solve(org.apache.commons.lang3.time.StopWatch.createStarted());

        assertNotNull(solution, "the greedy floor is always written, even with no usable budget");
        String text = logOf(bytes);
        assertTrue(text.contains("phase_one:"), text);
        assertTrue(text.contains("termination: budget_exhausted"), text);
    }
}
