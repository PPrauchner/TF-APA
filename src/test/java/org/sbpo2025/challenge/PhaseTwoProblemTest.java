package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What crosses the process boundary: the instance and start solution in, the solution file out. */
class PhaseTwoProblemTest {

    @Test
    void instanceAndStartSolutionSurviveTheRoundTrip(@TempDir Path dir) throws IOException {
        List<Map<Integer, Integer>> orders =
                TestInstances.rows(TestInstances.row(0, 2), TestInstances.row(1, 3), TestInstances.row(0, 1, 2, 4));
        List<Map<Integer, Integer>> aisles =
                TestInstances.rows(TestInstances.row(0, 2, 1, 1), TestInstances.row(1, 5, 2, 4));
        Instance instance = Instance.of(orders, aisles, 3, 3, 8);
        ChallengeSolution start = new ChallengeSolution(Set.of(0, 2), Set.of(1, 0));
        Path file = dir.resolve("problem.bin");

        new PhaseTwoProblem(instance, start).write(file);
        PhaseTwoProblem read = PhaseTwoProblem.read(file);

        Instance copy = read.instance();
        assertEquals(instance.itemCount, copy.itemCount);
        assertEquals(instance.orderCount, copy.orderCount);
        assertEquals(instance.aisleCount, copy.aisleCount);
        assertEquals(instance.waveLowerBound, copy.waveLowerBound);
        assertEquals(instance.waveUpperBound, copy.waveUpperBound);
        assertArrayEquals(instance.orderStart, copy.orderStart);
        assertArrayEquals(instance.orderItem, copy.orderItem);
        assertArrayEquals(instance.orderQuantity, copy.orderQuantity);
        assertArrayEquals(instance.orderUnits, copy.orderUnits);
        assertArrayEquals(instance.aisleStart, copy.aisleStart);
        assertArrayEquals(instance.aisleItem, copy.aisleItem);
        assertArrayEquals(instance.aisleQuantity, copy.aisleQuantity);
        assertEquals(start, read.start());
    }

    @Test
    void solutionReaderReadsWhatTheWriterWrites(@TempDir Path dir) throws IOException {
        ChallengeSolution solution = new ChallengeSolution(Set.of(4, 1, 7), Set.of(2));
        Path file = dir.resolve("solution.txt");
        AtomicSolutionWriter.write(solution, file);
        assertEquals(solution, SolutionReader.read(file));
    }

    @Test
    void solutionReaderRejectsATruncatedFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("solution.txt");
        Files.writeString(file, "3\n1\n4\n");
        assertThrows(IOException.class, () -> SolutionReader.read(file));
    }
}
