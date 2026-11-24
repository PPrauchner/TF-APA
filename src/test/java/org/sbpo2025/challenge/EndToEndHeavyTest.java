package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs the entry point on every official instance and validates the output with the official
 * checker. Needs Python with numpy, so it only runs with {@code mvn test -Pheavy-tests}.
 */
@Tag("heavy")
class EndToEndHeavyTest {

    @Test
    void everyOfficialInstanceYieldsAFeasibleSolution(@TempDir Path dir) throws IOException, InterruptedException {
        List<Path> instances = TestInstances.officialInstances();
        assertEquals(50, instances.size());
        for (Path instance : instances) {
            Path output = dir.resolve(instance.getParent().getFileName() + "_" + instance.getFileName());
            Challenge.main(new String[] {instance.toString(), output.toString()});

            Process checker = new ProcessBuilder("python", "checker.py", instance.toString(), output.toString())
                    .redirectErrorStream(true)
                    .start();
            String report = new String(checker.getInputStream().readAllBytes());
            assertEquals(0, checker.waitFor(), instance + ": " + report);
            assertTrue(report.contains("Is solution feasible: True"), instance + ": " + report);
        }
    }
}
