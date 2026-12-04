package org.sbpo2025.challenge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Reads a solution file in the official format (order count, orders, aisle count, aisles). */
public final class SolutionReader {
    private SolutionReader() {
    }

    /**
     * @param file a file written by {@link AtomicSolutionWriter}
     * @return the solution it holds
     * @throws IOException if the file cannot be read or is not in the official format
     */
    public static ChallengeSolution read(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .toList();
        try {
            int position = 0;
            int orderCount = Integer.parseInt(lines.get(position++));
            Set<Integer> orders = new TreeSet<>();
            for (int k = 0; k < orderCount; k++) {
                orders.add(Integer.parseInt(lines.get(position++)));
            }
            int aisleCount = Integer.parseInt(lines.get(position++));
            Set<Integer> aisles = new TreeSet<>();
            for (int k = 0; k < aisleCount; k++) {
                aisles.add(Integer.parseInt(lines.get(position++)));
            }
            if (position != lines.size()) {
                throw new IOException("trailing lines in " + file);
            }
            return new ChallengeSolution(orders, aisles);
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            throw new IOException("not a solution file: " + file, e);
        }
    }
}
