package org.sbpo2025.challenge;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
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
        write(solution, target, Files::move);
    }

    /** Moves a file; abstracted so tests can simulate a file system without atomic rename. */
    @FunctionalInterface
    interface Mover {
        void move(Path from, Path to, CopyOption... options) throws IOException;
    }

    static void write(ChallengeSolution solution, Path target, Mover mover) throws IOException {
        Path absolute = target.toAbsolutePath();
        Path temporary = Files.createTempFile(absolute.getParent(), absolute.getFileName().toString(), ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writeSet(writer, solution.orders());
                writeSet(writer, solution.aisles());
            }
            makeReadableByOthers(temporary);
            try {
                mover.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                // Some file systems refuse atomic rename; a plain move still produces the output.
                mover.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** createTempFile yields mode 600 on POSIX; the final file should keep normal umask-like access. */
    private static void makeReadableByOthers(Path file) throws IOException {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        } catch (UnsupportedOperationException e) {
            // Not a POSIX file system (e.g. Windows): nothing to adjust.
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
