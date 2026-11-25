package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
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
 * <p>Floor convention: the {@code aisles} column of {@code docs/experimentos/fase1-a-x-b.csv}
 * (phase 1 chosen in ADR 0002), whose {@code best} column must match the official reference in
 * {@code best_solutions/best_objectives.csv}; the floor itself must not exceed that reference.
 *
 * <p>Requires {@code target/ChallengeSBPO2025-1.0.jar} (via {@code mvn package}) and Python with
 * numpy. Tagged {@code heavy}: excluded from {@code mvn package}/{@code mvn test}, runs only with
 * {@code mvn test -Pheavy-tests}.
 */
@Tag("heavy")
class SetARegressionHeavyTest {
    private static final int INSTANCE_COUNT = 20;
    private static final long TIME_LIMIT_SECONDS = 15L;
    private static final long RESERVE_SECONDS = 2L;
    private static final long PROCESS_TIMEOUT_SECONDS = TIME_LIMIT_SECONDS + 30L;
    private static final double OBJECTIVE_EPSILON = 1e-9;

    private static final Path SET_A_DIR = Path.of("datasets", "a");
    private static final Path PACKAGED_JAR = Path.of("target", "ChallengeSBPO2025-1.0.jar");
    private static final Path FLOORS_CSV = Path.of("docs", "experimentos", "fase1-a-x-b.csv");
    private static final Path BEST_CSV = Path.of("best_solutions", "best_objectives.csv");

    private record Reference(double best, double floor) {}

    @Test
    void packagedJarProducesFeasibleSolutionsMeetingSetAFloors(@TempDir Path outputDir)
            throws IOException, InterruptedException {
        assertTrue(
                Files.isRegularFile(PACKAGED_JAR),
                "Packaged jar not found at " + PACKAGED_JAR.toAbsolutePath() + "; run 'mvn package' first");

        Map<String, Reference> references = readFloors(FLOORS_CSV);
        Map<String, Double> officialBest = readOfficialBest(BEST_CSV);
        String javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java").toString();

        List<String> failures = new ArrayList<>();
        for (int i = 1; i <= INSTANCE_COUNT; i++) {
            String name = String.format("instance_%04d.txt", i);
            String key = "a/" + name;
            Path instance = SET_A_DIR.resolve(name);
            assertTrue(Files.isRegularFile(instance), "Missing official instance " + instance);

            Reference reference = references.get(key);
            assertNotNull(reference, "Missing recorded floor for " + key + " in " + FLOORS_CSV);
            Double best = officialBest.get(key);
            assertNotNull(best, "Missing official best for " + key + " in " + BEST_CSV);
            assertEquals(best, reference.best(), OBJECTIVE_EPSILON,
                    key + ": 'best' in " + FLOORS_CSV + " diverges from " + BEST_CSV);
            assertTrue(reference.floor() <= best + OBJECTIVE_EPSILON,
                    key + ": floor " + reference.floor() + " exceeds official best " + best);

            Path output = outputDir.resolve(name);
            Path logFile = outputDir.resolve(name + ".log");
            String runError = runPackagedJar(javaExecutable, instance, output, logFile);
            if (runError != null) {
                failures.add(runError);
                continue;
            }

            CheckerResult result = CheckerParityHeavyTest.runChecker(instance, output);
            if (!result.feasible()) {
                failures.add(key + ": infeasible solution");
            } else if (Double.isNaN(result.objective())) {
                failures.add(key + ": checker reported no objective value");
            } else if (result.objective() + OBJECTIVE_EPSILON < reference.floor()) {
                failures.add(key + ": regressed, obtained " + result.objective()
                        + " < floor " + reference.floor() + " (best " + best + ")");
            }
        }

        assertTrue(failures.isEmpty(),
                failures.size() + " of " + INSTANCE_COUNT + " instances failed:\n" + String.join("\n", failures));
    }

    /** Runs the jar; returns {@code null} on success or a failure description otherwise. */
    private static String runPackagedJar(String javaExecutable, Path instance, Path output, Path logFile)
            throws IOException, InterruptedException {
        Process process = new ProcessBuilder(
                        javaExecutable,
                        "-Dwave.timeLimitSeconds=" + TIME_LIMIT_SECONDS,
                        "-Dwave.reserveSeconds=" + RESERVE_SECONDS,
                        "-jar",
                        PACKAGED_JAR.toString(),
                        instance.toString(),
                        output.toString())
                .redirectErrorStream(true)
                .redirectOutput(logFile.toFile())
                .start();
        boolean finished = process.waitFor(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly().waitFor();
            return instance + " timed out after " + PROCESS_TIMEOUT_SECONDS + "s:\n" + readLog(logFile);
        }
        if (process.exitValue() != 0) {
            return instance + " exited with " + process.exitValue() + ":\n" + readLog(logFile);
        }
        if (!Files.isRegularFile(output)) {
            return "No output file written for " + instance + ":\n" + readLog(logFile);
        }
        return null;
    }

    private static String readLog(Path logFile) throws IOException {
        return Files.isRegularFile(logFile) ? Files.readString(logFile) : "";
    }

    /** Reads {@code instance,best,aisles,...}; the floor is the {@code aisles} column. */
    private static Map<String, Reference> readFloors(Path csvPath) throws IOException {
        Map<String, Reference> references = new HashMap<>();
        List<String> lines = Files.readAllLines(csvPath);
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] cells = line.split(",");
            references.put(cells[0].trim(),
                    new Reference(Double.parseDouble(cells[1].trim()), Double.parseDouble(cells[2].trim())));
        }
        return references;
    }

    /** Reads {@code dataset,instance,best_objective} keyed as {@code dataset/instance}. */
    private static Map<String, Double> readOfficialBest(Path csvPath) throws IOException {
        Map<String, Double> best = new HashMap<>();
        List<String> lines = Files.readAllLines(csvPath);
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            String[] cells = line.split(",");
            best.put(cells[0].trim() + "/" + cells[1].trim(), Double.parseDouble(cells[2].trim()));
        }
        return best;
    }
}
