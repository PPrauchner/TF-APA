package org.sbpo2025.challenge;

import org.apache.commons.lang3.time.StopWatch;
import org.sbpo2025.challenge.PhaseOneExperiment.Target;
import org.sbpo2025.challenge.PhaseTwoComparison.Row;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Experiment phase one x phase two: runs each instance twice with the same seed and the same
 * time budget, once with phase two off and once with it on, and compares them with
 * {@link PhaseTwoComparison}. Phase one is the decided representation (aisle-driven, ADR 0002).
 *
 * <p>Usage: {@code PhaseTwoExperiment <datasetsFolder> <bestObjectivesCsv> <timeLimitSeconds> <outputCsv>}
 */
public final class PhaseTwoExperiment {

    private static final long RESERVE_MILLIS = 15_000L;

    private PhaseTwoExperiment() {
    }

    /**
     * Runs phase one alone and then phase one plus phase two on every target.
     *
     * @param targets instances to run
     * @param best best known objective by instance label
     * @param timeLimitSeconds total time budget of each run, as in the official 600 s
     * @param phaseTwo the phase two step; production passes {@link ChildProcessPhaseTwo}
     * @return one row per target, in order
     * @throws IOException if an instance file cannot be read
     */
    public static List<Row> run(List<Target> targets, Map<String, Double> best, long timeLimitSeconds,
            PhaseTwo phaseTwo) throws IOException {
        List<Row> rows = new ArrayList<>();
        for (Target target : targets) {
            double only = objective(target.file(), WaveConfig.PhaseTwo.OFF, timeLimitSeconds, phaseTwo);
            double both = objective(target.file(), WaveConfig.PhaseTwo.ON, timeLimitSeconds, phaseTwo);
            rows.add(new Row(target.label(), PhaseOneExperiment.bestOf(best, target.label()), only, both));
            System.err.println(target.label() + ": phase one " + only + ", phase two " + both);
        }
        return rows;
    }

    /**
     * Formats the per-instance results and the verdict as CSV.
     *
     * @param rows per-instance results
     * @param comparison gate result computed from {@code rows}
     * @return the CSV text: header, one line per instance, then a {@code #} summary line
     */
    public static String toCsv(List<Row> rows, PhaseTwoComparison comparison) {
        StringBuilder csv = new StringBuilder("instance,best,phase_one,phase_two,phase_one_ratio,phase_two_ratio\n");
        for (Row row : rows) {
            csv.append(String.join(",", row.instance(), String.valueOf(row.best()), String.valueOf(row.phaseOne()),
                    String.valueOf(row.phaseTwo()), String.valueOf(row.phaseOne() / row.best()),
                    String.valueOf(row.phaseTwo() / row.best()))).append('\n');
        }
        csv.append(String.format(Locale.ROOT, "# normalized_gain=%s improved=%d regression=%s verdict=%s\n",
                comparison.normalizedGain(), comparison.improved(), comparison.regression(), comparison.verdict()));
        return csv.toString();
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 4) {
            throw new IllegalArgumentException(
                    "Usage: PhaseTwoExperiment <datasetsFolder> <bestObjectivesCsv> <timeLimitSeconds> <outputCsv>");
        }
        Path datasets = Path.of(args[0]);
        List<Target> targets = new ArrayList<>();
        for (int number = 1; number <= 20; number++) {
            targets.add(PhaseOneExperiment.target(datasets, "a", number));
        }
        PhaseOneExperiment.SAMPLE.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                entry.getValue().forEach(number ->
                        targets.add(PhaseOneExperiment.target(datasets, entry.getKey(), number))));

        List<Row> rows = run(targets, PhaseOneExperiment.readBest(Path.of(args[1])), Long.parseLong(args[2]),
                new ChildProcessPhaseTwo());
        Files.writeString(Path.of(args[3]), toCsv(rows, PhaseTwoComparison.of(rows)));
    }

    private static double objective(Path file, WaveConfig.PhaseTwo state, long timeLimitSeconds, PhaseTwo phaseTwo)
            throws IOException {
        List<String> lines = Files.readAllLines(file);
        String[] header = lines.get(0).split(" ");
        int orderCount = Integer.parseInt(header[0]);
        int itemCount = Integer.parseInt(header[1]);
        int aisleCount = Integer.parseInt(header[2]);
        List<Map<Integer, Integer>> orders = PhaseOneExperiment.parseRows(lines, 1, orderCount);
        List<Map<Integer, Integer>> aisles = PhaseOneExperiment.parseRows(lines, 1 + orderCount, aisleCount);
        String[] bounds = lines.get(1 + orderCount + aisleCount).split(" ");
        int lower = Integer.parseInt(bounds[0]);
        int upper = Integer.parseInt(bounds[1]);

        long limitMillis = timeLimitSeconds * 1000;
        WaveConfig config = new WaveConfig(limitMillis, RESERVE_MILLIS, WaveConfig.DEFAULT_SEED,
                WaveConfig.PhaseOne.AISLES, state);
        RunBudget budget = new RunBudget(System::currentTimeMillis, System.currentTimeMillis(), limitMillis,
                RESERVE_MILLIS);
        RunLog log = new RunLog(new PrintStream(OutputStream.nullOutputStream()), "experiment");
        ChallengeSolver solver = new ChallengeSolver(orders, aisles, itemCount, lower, upper, config, budget, log,
                phaseTwo);
        ChallengeSolution solution = solver.solve(StopWatch.createStarted());
        SolutionEvaluator evaluator = new SolutionEvaluator(Instance.of(orders, aisles, itemCount, lower, upper));
        // An infeasible solution is worth zero, as in the official checker.
        if (solution == null || !evaluator.isFeasible(solution)) {
            return 0;
        }
        Fraction value = evaluator.objective(solution);
        return (double) value.numerator() / value.denominator();
    }
}
