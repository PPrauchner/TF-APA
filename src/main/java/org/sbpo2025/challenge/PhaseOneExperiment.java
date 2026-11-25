package org.sbpo2025.challenge;

import org.apache.commons.lang3.time.StopWatch;
import org.sbpo2025.challenge.PhaseOneComparison.Row;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Experiment (a) x (b) of phase one: runs the aisle-driven and the order-driven representation
 * on the same instances, with the same seed and the same iteration budget, and compares them
 * with {@link PhaseOneComparison}. Phase two is off, so only phase one is measured.
 *
 * <p>Usage: {@code PhaseOneExperiment <datasetsFolder> <bestObjectivesCsv> <iterations> <outputCsv>
 * [stagnation]}
 */
public final class PhaseOneExperiment {

    private static final long NO_TIME_LIMIT_MILLIS = 3_600_000L;

    /** Instances compared: all of {@code a}, and the three largest of {@code b} and of {@code x}. */
    private static final Map<String, List<Integer>> SAMPLE = Map.of(
            "b", List.of(11, 13, 14),
            "x", List.of(12, 13, 14));

    private PhaseOneExperiment() {
    }

    /**
     * An instance to run.
     *
     * @param label dataset and file name, as in the best known objectives file ({@code a/instance_0001.txt})
     * @param file path of the instance file
     */
    public record Target(String label, Path file) { }

    /**
     * Runs both representations on every target.
     *
     * @param targets instances to run
     * @param best best known objective by instance label
     * @param iterations phase one iteration budget, equal for both representations
     * @return one row per target, in order
     * @throws IOException if an instance file cannot be read
     */
    public static List<Row> run(List<Target> targets, Map<String, Double> best, long iterations) throws IOException {
        return run(targets, best, iterations, iterations);
    }

    /** Runs both representations with the supplied iteration and stagnation caps. */
    public static List<Row> run(List<Target> targets, Map<String, Double> best, long iterations, long stagnation)
            throws IOException {
        List<Row> rows = new ArrayList<>();
        for (Target target : targets) {
            double aisles = objective(target.file(), WaveConfig.PhaseOne.AISLES, iterations, stagnation);
            double orders = objective(target.file(), WaveConfig.PhaseOne.ORDERS, iterations, stagnation);
            rows.add(new Row(target.label(), bestOf(best, target.label()), aisles, orders));
            System.err.println(target.label() + ": aisles " + aisles + ", orders " + orders);
        }
        return rows;
    }

    private static double bestOf(Map<String, Double> best, String label) {
        Double value = best.get(label);
        if (value == null) {
            throw new IllegalArgumentException("No best known objective for instance " + label);
        }
        return value;
    }

    /**
     * Formats the per-instance results and the verdict as CSV, ready for the final table.
     *
     * @param rows per-instance results
     * @param comparison sums and verdict computed from {@code rows}
     * @return the CSV text: header, one line per instance, then a {@code #} summary line
     */
    public static String toCsv(List<Row> rows, PhaseOneComparison comparison) {
        StringBuilder csv = new StringBuilder("instance,best,aisles,orders,aisles_ratio,orders_ratio\n");
        for (Row row : rows) {
            csv.append(String.join(",", row.instance(), String.valueOf(row.best()), String.valueOf(row.aisles()),
                    String.valueOf(row.orders()), String.valueOf(row.aisles() / row.best()),
                    String.valueOf(row.orders() / row.best()))).append('\n');
        }
        csv.append(String.format(Locale.ROOT,
                "# normalized_aisles=%s normalized_orders=%s raw_aisles=%s raw_orders=%s verdict=%s raw_regression=%s\n",
                comparison.normalizedAisles(), comparison.normalizedOrders(), comparison.rawAisles(),
                comparison.rawOrders(), comparison.verdict(), comparison.rawRegression()));
        return csv.toString();
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 4 && args.length != 5) {
            throw new IllegalArgumentException(
                    "Usage: PhaseOneExperiment <datasetsFolder> <bestObjectivesCsv> <iterations> <outputCsv> [stagnation]");
        }
        Path datasets = Path.of(args[0]);
        List<Target> targets = new ArrayList<>();
        for (int number = 1; number <= 20; number++) {
            targets.add(target(datasets, "a", number));
        }
        SAMPLE.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                entry.getValue().forEach(number -> targets.add(target(datasets, entry.getKey(), number))));

        long iterations = Long.parseLong(args[2]);
        long stagnation = args.length == 5 ? Long.parseLong(args[4]) : iterations;
        List<Row> rows = run(targets, readBest(Path.of(args[1])), iterations, stagnation);
        Files.writeString(Path.of(args[3]), toCsv(rows, PhaseOneComparison.of(rows)));
    }

    private static Target target(Path datasets, String dataset, int number) {
        String name = String.format("instance_%04d.txt", number);
        return new Target(dataset + "/" + name, datasets.resolve(dataset).resolve(name));
    }

    static Map<String, Double> readBest(Path csv) throws IOException {
        Map<String, Double> best = new HashMap<>();
        List<String> lines = Files.readAllLines(csv);
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            String[] cells = line.split(",");
            best.put(cells[0] + "/" + cells[1], Double.parseDouble(cells[2]));
        }
        return best;
    }

    private static double objective(Path file, WaveConfig.PhaseOne representation, long iterations, long stagnation)
            throws IOException {
        List<String> lines = Files.readAllLines(file);
        String[] header = lines.get(0).split(" ");
        int orderCount = Integer.parseInt(header[0]);
        int itemCount = Integer.parseInt(header[1]);
        int aisleCount = Integer.parseInt(header[2]);
        List<Map<Integer, Integer>> orders = parseRows(lines, 1, orderCount);
        List<Map<Integer, Integer>> aisles = parseRows(lines, 1 + orderCount, aisleCount);
        String[] bounds = lines.get(1 + orderCount + aisleCount).split(" ");
        int lower = Integer.parseInt(bounds[0]);
        int upper = Integer.parseInt(bounds[1]);

        WaveConfig config = new WaveConfig(NO_TIME_LIMIT_MILLIS, 0, WaveConfig.DEFAULT_SEED, representation,
                WaveConfig.PhaseTwo.OFF, iterations, stagnation);
        long start = System.currentTimeMillis();
        RunBudget budget = new RunBudget(System::currentTimeMillis, start, NO_TIME_LIMIT_MILLIS, 0);
        RunLog log = new RunLog(new PrintStream(OutputStream.nullOutputStream()), "experiment");
        ChallengeSolver solver = new ChallengeSolver(orders, aisles, itemCount, lower, upper, config, budget, log);
        ChallengeSolution solution = solver.solve(StopWatch.createStarted());
        SolutionEvaluator evaluator = new SolutionEvaluator(Instance.of(orders, aisles, itemCount, lower, upper));
        // An infeasible solution is worth zero, as in the official checker.
        if (solution == null || !evaluator.isFeasible(solution)) {
            return 0;
        }
        Fraction value = evaluator.objective(solution);
        return (double) value.numerator() / value.denominator();
    }

    private static List<Map<Integer, Integer>> parseRows(List<String> lines, int from, int count) {
        List<Map<Integer, Integer>> rows = new ArrayList<>(count);
        for (int index = from; index < from + count; index++) {
            String[] cells = lines.get(index).trim().split(" ");
            Map<Integer, Integer> row = new HashMap<>();
            int pairs = Integer.parseInt(cells[0]);
            for (int pair = 0; pair < pairs; pair++) {
                row.put(Integer.parseInt(cells[2 * pair + 1]), Integer.parseInt(cells[2 * pair + 2]));
            }
            rows.add(row);
        }
        return rows;
    }
}
