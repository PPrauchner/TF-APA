package org.sbpo2025.challenge;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.TreeSet;

/** Writes a solution in the official format through a temporary file and an atomic rename. */
public final class AtomicSolutionWriter {
    private AtomicSolutionWriter() {
    }

    /**
     * Writes the solution so that the target always holds either the previous or the new
     * complete content, never a partial file.
     *
     * @param solution the solution to write
     * @param target the output file
     * @throws IOException if the file cannot be written or moved
     */
    public static void write(ChallengeSolution solution, Path target) throws IOException {
        Path absolute = target.toAbsolutePath();
        Path temporary = Files.createTempFile(absolute.getParent(), absolute.getFileName().toString(), ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writeSet(writer, solution.orders());
                writeSet(writer, solution.aisles());
            }
            Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void writeSet(BufferedWriter writer, Set<Integer> values) throws IOException {
        writer.write(String.valueOf(values.size()));
        writer.newLine();
        for (int value : new TreeSet<>(values)) {
            writer.write(String.valueOf(value));
            writer.newLine();
        }
    }
}
