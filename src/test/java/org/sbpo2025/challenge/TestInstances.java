package org.sbpo2025.challenge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Helpers to build small instances in tests and to load the official ones. */
final class TestInstances {
    private TestInstances() {
    }

    /** A parsed instance file, in the shape the solver receives it. */
    record Loaded(
            List<Map<Integer, Integer>> orders,
            List<Map<Integer, Integer>> aisles,
            int nItems,
            int lowerBound,
            int upperBound) {

        ChallengeSolver solver() {
            return TestInstances.solver(orders, aisles, nItems, lowerBound, upperBound);
        }

        SolutionEvaluator evaluator() {
            return new SolutionEvaluator(Instance.of(orders, aisles, nItems, lowerBound, upperBound));
        }
    }

    static Map<Integer, Integer> row(int... itemQuantityPairs) {
        Map<Integer, Integer> map = new HashMap<>();
        for (int k = 0; k < itemQuantityPairs.length; k += 2) {
            map.put(itemQuantityPairs[k], itemQuantityPairs[k + 1]);
        }
        return map;
    }

    @SafeVarargs
    static List<Map<Integer, Integer>> rows(Map<Integer, Integer>... rows) {
        return new ArrayList<>(List.of(rows));
    }

    /** Official limits with phase two off: tests of the greedy floor must not start the solver. */
    static final WaveConfig FLOOR_ONLY = new WaveConfig(
            600_000, 15_000, WaveConfig.DEFAULT_SEED, WaveConfig.PhaseOne.AISLES, WaveConfig.PhaseTwo.OFF);

    static ChallengeSolver solver(
            List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int nItems, int lb, int ub) {
        return new ChallengeSolver(
                orders, aisles, nItems, lb, ub, FLOOR_ONLY, RunBudget.forProcess(FLOOR_ONLY), RunLog.toStandardOutput());
    }

    /** Budget that starts now, independent of how long the test JVM has been running. */
    static RunBudget budgetFromNow(long limitMillis, long reserveMillis) {
        return new RunBudget(System::currentTimeMillis, System.currentTimeMillis(), limitMillis, reserveMillis);
    }

    static Loaded load(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file);
        String[] head = lines.get(0).trim().split("\\s+");
        int nOrders = Integer.parseInt(head[0]);
        int nItems = Integer.parseInt(head[1]);
        int nAisles = Integer.parseInt(head[2]);
        List<Map<Integer, Integer>> orders = new ArrayList<>();
        List<Map<Integer, Integer>> aisles = new ArrayList<>();
        for (int i = 0; i < nOrders; i++) {
            orders.add(parseRow(lines.get(1 + i)));
        }
        for (int i = 0; i < nAisles; i++) {
            aisles.add(parseRow(lines.get(1 + nOrders + i)));
        }
        String[] bounds = lines.get(1 + nOrders + nAisles).trim().split("\\s+");
        return new Loaded(orders, aisles, nItems, Integer.parseInt(bounds[0]), Integer.parseInt(bounds[1]));
    }

    private static Map<Integer, Integer> parseRow(String line) {
        String[] tokens = line.trim().split("\\s+");
        int count = Integer.parseInt(tokens[0]);
        Map<Integer, Integer> map = new HashMap<>();
        for (int k = 0; k < count; k++) {
            map.put(Integer.parseInt(tokens[2 * k + 1]), Integer.parseInt(tokens[2 * k + 2]));
        }
        return map;
    }

    static List<Path> officialInstances() throws IOException {
        List<Path> files = new ArrayList<>();
        for (String set : new String[] {"a", "b", "x"}) {
            try (Stream<Path> stream = Files.list(Path.of("datasets", set))) {
                stream.filter(p -> p.getFileName().toString().endsWith(".txt")).sorted().forEach(files::add);
            }
        }
        return files;
    }
}
