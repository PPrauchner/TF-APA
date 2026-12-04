package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AtomicSolutionWriterTest {

    @Test
    void writesOfficialFormat(@TempDir Path dir) throws IOException {
        Path out = dir.resolve("sol.txt");
        AtomicSolutionWriter.write(new ChallengeSolution(new TreeSet<>(Set.of(3, 1)), new TreeSet<>(Set.of(2))), out);

        assertEquals(List.of("2", "1", "3", "1", "2"), Files.readAllLines(out));
    }

    @Test
    void replacesExistingFileAndLeavesNoTemporaryBehind(@TempDir Path dir) throws IOException {
        Path out = dir.resolve("sol.txt");
        Files.writeString(out, "old");
        AtomicSolutionWriter.write(new ChallengeSolution(Set.of(0), Set.of(0)), out);

        assertEquals(List.of("1", "0", "1", "0"), Files.readAllLines(out));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void worksWithRelativePathWithoutDirectory() throws IOException {
        Path out = Path.of("atomic-writer-test-" + System.nanoTime() + ".txt");
        try {
            AtomicSolutionWriter.write(new ChallengeSolution(Set.of(0), Set.of(0)), out);
            assertTrue(Files.exists(out));
        } finally {
            Files.deleteIfExists(out);
        }
    }

    @Test
    void fallsBackToPlainMoveWhenAtomicRenameIsNotSupported(@TempDir Path dir) throws IOException {
        Path out = dir.resolve("sol.txt");
        AtomicSolutionWriter.write(new ChallengeSolution(Set.of(0), Set.of(0)), out, (from, to, options) -> {
            for (var option : options) {
                if (option == StandardCopyOption.ATOMIC_MOVE) {
                    throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "unsupported");
                }
            }
            Files.move(from, to, options);
        });

        assertEquals(List.of("1", "0", "1", "0"), Files.readAllLines(out));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
    }
}
