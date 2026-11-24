package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs {@code scripts/validate_solutions.py} over a folder with one feasible and one infeasible
 * solution. Needs Python with numpy, so it only runs with {@code mvn test -Pheavy-tests}.
 */
@Tag("heavy")
class ValidateSolutionsScriptHeavyTest {

    @Test
    void listsOnlyTheInfeasibleSolutions(@TempDir Path dir) throws IOException, InterruptedException {
        Path instances = Path.of("datasets", "a");
        Path solutions = Files.createDirectory(dir.resolve("solutions"));
        Instance good = loadInstance(instances.resolve("instance_0001.txt"));
        AtomicSolutionWriter.write(new GreedySolver(good).solve(), solutions.resolve("instance_0001.txt"));
        // a single order with a single aisle essentially never satisfies instance 2's stock and bounds
        Files.writeString(solutions.resolve("instance_0002.txt"), "1\n0\n1\n0\n");
        assertFalse(singleOrderSingleAisleIsFeasible(instances.resolve("instance_0002.txt")));

        Process process = new ProcessBuilder("python", "scripts/validate_solutions.py", instances.toString(), solutions.toString())
                .redirectErrorStream(true)
                .start();
        String report = new String(process.getInputStream().readAllBytes());

        assertEquals(1, process.waitFor(), report);
        assertTrue(report.contains("INFEASIBLE instance_0002.txt"), report);
        assertTrue(report.contains("OK         instance_0001.txt"), report);
        assertFalse(report.contains("INFEASIBLE instance_0001.txt"), report);
    }

    @Test
    void exitsZeroWhenEverySolutionIsFeasible(@TempDir Path dir) throws IOException, InterruptedException {
        Path instances = Path.of("datasets", "a");
        Instance good = loadInstance(instances.resolve("instance_0001.txt"));
        AtomicSolutionWriter.write(new GreedySolver(good).solve(), dir.resolve("instance_0001.txt"));

        Process process = new ProcessBuilder("python", "scripts/validate_solutions.py", instances.toString(), dir.toString())
                .redirectErrorStream(true)
                .start();
        String report = new String(process.getInputStream().readAllBytes());

        assertEquals(0, process.waitFor(), report);
        assertTrue(report.contains("1/1 feasible"), report);
    }

    private static Instance loadInstance(Path file) throws IOException {
        TestInstances.Loaded loaded = TestInstances.load(file);
        return Instance.of(loaded.orders(), loaded.aisles(), loaded.nItems(), loaded.lowerBound(), loaded.upperBound());
    }

    private static boolean singleOrderSingleAisleIsFeasible(Path instance) throws IOException {
        TestInstances.Loaded loaded = TestInstances.load(instance);
        return loaded.evaluator().isFeasible(new ChallengeSolution(Set.of(0), Set.of(0)));
    }
}
