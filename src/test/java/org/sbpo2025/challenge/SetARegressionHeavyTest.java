package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sbpo2025.challenge.CheckerParityHeavyTest.CheckerResult;

/**
 * End-to-end regression test on the 20 official instances of set {@code a}
 * ({@code instance_0001.txt} to {@code instance_0020.txt}): runs the packaged jar with a short
 * time budget, writes each solution to a {@link TempDir}, validates it with {@code checker.py}
 * (feasibility required) and checks that the objective reaches the repository's floor.
 *
 * <p><b>Floor convention.</b> The floor is the {@code aisles} column of
 * {@code docs/experimentos/fase1-a-x-b.csv} (phase 1 chosen in ADR 0002, measured with phase 2
 * off and no time limit). Its {@code best} column must equal the official reference in
 * {@code best_solutions/best_objectives.csv}, and the floor must not exceed that reference. These
 * consistency checks run before any instance and are reported together with the run failures.
 *
 * <p><b>Robustness under machine load.</b> Phase 1 stops by iterations, but it also has a
 * wall-clock cap of {@code timeLimit/4} (3.75 s at the default 15 s). On a loaded machine that cap
 * could cut phase 1 short and leave the result below a floor that was measured without a time
 * limit. That would be a false negative, not a regression. So an instance that misses the floor or
 * times out is run once more with {@link #RETRY_TIME_LIMIT_SECONDS}, and it fails only if the
 * retry also fails. Infeasibility and a non-zero exit do not depend on load and are never retried.
 * Both budgets can be overridden with {@code -Dregression.timeLimitSeconds} and
 * {@code -Dregression.retryTimeLimitSeconds}.
 *
 * <p>Requires {@code target/ChallengeSBPO2025-1.0.jar} (via {@code mvn package}) and Python with
 * numpy. Tagged {@code heavy}: excluded from {@code mvn package}/{@code mvn test}, runs only with
 * {@code mvn test -Pheavy-tests}.
 */
@Tag("heavy")
class SetARegressionHeavyTest {
    private static final int INSTANCE_COUNT = 20;
    private static final long TIME_LIMIT_SECONDS = Long.getLong("regression.timeLimitSeconds", 15L);
    private static final long RETRY_TIME_LIMIT_SECONDS = Long.getLong("regression.retryTimeLimitSeconds", 60L);
    private static final long RESERVE_SECONDS = 2L;
    /** Slack over the solver budget for JVM start-up, native library loading and the final write. */
    private static final long PROCESS_SLACK_SECONDS = 30L;
    private static final long KILL_WAIT_SECONDS = 10L;
    private static final double OBJECTIVE_EPSILON = 1e-9;

    private static final Path SET_A_DIR = Path.of("datasets", "a");
    private static final Path PACKAGED_JAR = Path.of("target", "ChallengeSBPO2025-1.0.jar");
    private static final Path FLOORS_CSV = Path.of("docs", "experimentos", "fase1-a-x-b.csv");
    private static final Path BEST_CSV = Path.of("best_solutions", "best_objectives.csv");

    /** Outcome of one attempt: {@code retryable} marks failures that may come from machine load. */
    private record Attempt(String failure, boolean retryable, double objective) {
        static Attempt ok(double objective) {
            return new Attempt(null, false, objective);
        }

        static Attempt fatal(String failure) {
            return new Attempt(failure, false, Double.NaN);
        }

        static Attempt retryable(String failure, double objective) {
            return new Attempt(failure, true, objective);
        }
    }

    private record CsvRow(Path file, int lineNumber, String[] cells) {
        String cell(int index) {
            return cells[index].trim();
        }

        double number(int index) {
            try {
                return Double.parseDouble(cell(index));
            } catch (NumberFormatException e) {
                throw new IllegalStateException(
                        file + ":" + lineNumber + ": column " + (index + 1) + " is not a number: '" + cell(index) + "'", e);
            }
        }
    }

    @Test
    void packagedJarProducesFeasibleSolutionsMeetingSetAFloors(@TempDir Path outputDir)
            throws IOException, InterruptedException {
        assertTrue(
                Files.isRegularFile(PACKAGED_JAR),
                "Packaged jar not found at " + PACKAGED_JAR.toAbsolutePath() + "; run 'mvn package' first");

        Map<String, Double> best = new LinkedHashMap<>();
        for (CsvRow row : readCsv(BEST_CSV, 3)) {
            best.put(row.cell(0) + "/" + row.cell(1), row.number(2));
        }
        Map<String, Double> recordedBest = new LinkedHashMap<>();
        Map<String, Double> floors = new LinkedHashMap<>();
        for (CsvRow row : readCsv(FLOORS_CSV, 3)) {
            recordedBest.put(row.cell(0), row.number(1));
            floors.put(row.cell(0), row.number(2));
        }

        List<String> failures = new ArrayList<>();
        for (int i = 1; i <= INSTANCE_COUNT; i++) {
            String key = "a/" + instanceName(i);
            Double official = best.get(key);
            Double recorded = recordedBest.get(key);
            Double floor = floors.get(key);
            if (!Files.isRegularFile(SET_A_DIR.resolve(instanceName(i)))) {
                failures.add(key + ": official instance file missing");
            }
            if (official == null) {
                failures.add(key + ": missing in " + BEST_CSV);
            }
            if (floor == null) {
                failures.add(key + ": missing floor in " + FLOORS_CSV);
            }
            if (official != null && recorded != null && Math.abs(official - recorded) > OBJECTIVE_EPSILON) {
                failures.add(key + ": 'best' " + recorded + " in " + FLOORS_CSV + " differs from " + official
                        + " in " + BEST_CSV);
            }
            if (official != null && floor != null && floor > official + OBJECTIVE_EPSILON) {
                failures.add(key + ": floor " + floor + " exceeds official best " + official);
            }
        }

        String javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        StringBuilder summary = new StringBuilder("instance, objective, floor, best, attempts\n");
        for (int i = 1; i <= INSTANCE_COUNT; i++) {
            String name = instanceName(i);
            String key = "a/" + name;
            Path instance = SET_A_DIR.resolve(name);
            if (!Files.isRegularFile(instance)) {
                continue; // already reported above
            }
            Double floor = floors.get(key);

            Attempt attempt = runAndCheck(javaExecutable, instance, floor, outputDir, 1, TIME_LIMIT_SECONDS);
            int attempts = 1;
            if (attempt.retryable()) {
                System.out.println("[set-a regression] " + attempt.failure() + "; retrying with "
                        + RETRY_TIME_LIMIT_SECONDS + "s to rule out machine load");
                attempt = runAndCheck(javaExecutable, instance, floor, outputDir, 2, RETRY_TIME_LIMIT_SECONDS);
                attempts = 2;
            }
            if (attempt.failure() != null) {
                failures.add(attempt.failure() + (attempts > 1 ? " (also after retry with "
                        + RETRY_TIME_LIMIT_SECONDS + "s)" : ""));
            }
            summary.append(key).append(", ").append(attempt.objective()).append(", ").append(floor)
                    .append(", ").append(best.get(key)).append(", ").append(attempts).append('\n');
        }
        System.out.print("[set-a regression] " + summary);

        assertTrue(failures.isEmpty(),
                failures.size() + " problem(s) on set a:\n" + String.join("\n", failures));
    }

    private static String instanceName(int index) {
        return String.format("instance_%04d.txt", index);
    }

    private static Attempt runAndCheck(String javaExecutable, Path instance, Double floor, Path outputDir,
            int attempt, long timeLimitSeconds) throws IOException, InterruptedException {
        String key = "a/" + instance.getFileName();
        Path output = outputDir.resolve(instance.getFileName() + ".attempt" + attempt + ".out");
        Path logFile = outputDir.resolve(instance.getFileName() + ".attempt" + attempt + ".log");

        Process process = new ProcessBuilder(
                        javaExecutable,
                        "-Dwave.timeLimitSeconds=" + timeLimitSeconds,
                        "-Dwave.reserveSeconds=" + RESERVE_SECONDS,
                        "-jar",
                        PACKAGED_JAR.toString(),
                        instance.toString(),
                        output.toString())
                .redirectErrorStream(true)
                .redirectOutput(logFile.toFile())
                .start();
        long processTimeout = timeLimitSeconds + PROCESS_SLACK_SECONDS;
        if (!process.waitFor(processTimeout, TimeUnit.SECONDS)) {
            killTree(process);
            return Attempt.retryable(key + ": timed out after " + processTimeout + "s:\n" + readLog(logFile), Double.NaN);
        }
        if (process.exitValue() != 0) {
            return Attempt.fatal(key + ": exited with " + process.exitValue() + ":\n" + readLog(logFile));
        }
        if (!Files.isRegularFile(output)) {
            return Attempt.fatal(key + ": no output file written:\n" + readLog(logFile));
        }

        CheckerResult result = CheckerParityHeavyTest.runChecker(instance, output);
        if (!result.feasible()) {
            return Attempt.fatal(key + ": infeasible solution");
        }
        if (Double.isNaN(result.objective())) {
            return Attempt.fatal(key + ": checker reported no objective value");
        }
        if (floor != null && result.objective() + OBJECTIVE_EPSILON < floor) {
            return Attempt.retryable(key + ": regressed, obtained " + result.objective() + " < floor " + floor,
                    result.objective());
        }
        return Attempt.ok(result.objective());
    }

    /** Kills the phase-2 child processes first, then the jar, and waits for all of them to exit. */
    private static void killTree(Process process) throws InterruptedException {
        List<ProcessHandle> descendants = process.descendants().toList();
        descendants.forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        process.waitFor(KILL_WAIT_SECONDS, TimeUnit.SECONDS);
        for (ProcessHandle descendant : descendants) {
            try {
                descendant.onExit().get(KILL_WAIT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                // Best effort: an orphan that refuses to die must not hide the timeout failure.
            }
        }
    }

    private static String readLog(Path logFile) throws IOException {
        return Files.isRegularFile(logFile) ? Files.readString(logFile) : "";
    }

    /**
     * Reads a CSV with a header line, skipping blank lines and {@code #} comments. Fails with the
     * file and line number when the file is empty, has no data rows, or a row has fewer than
     * {@code minColumns} columns.
     */
    private static List<CsvRow> readCsv(Path file, int minColumns) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException(file + ": file not found");
        }
        List<String> lines = Files.readAllLines(file);
        if (lines.isEmpty() || lines.get(0).isBlank()) {
            throw new IllegalStateException(file + ": empty file (expected a header line)");
        }
        List<CsvRow> rows = new ArrayList<>();
        for (int index = 1; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] cells = line.split(",", -1);
            if (cells.length < minColumns) {
                throw new IllegalStateException(file + ":" + (index + 1) + ": malformed line, expected at least "
                        + minColumns + " columns but found " + cells.length + ": '" + line + "'");
            }
            rows.add(new CsvRow(file, index + 1, cells));
        }
        if (rows.isEmpty()) {
            throw new IllegalStateException(file + ": no data rows after the header");
        }
        return rows;
    }
}
