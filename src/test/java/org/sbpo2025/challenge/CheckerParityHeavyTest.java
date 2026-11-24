package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The internal evaluator must agree with the official {@code checker.py} on feasibility and
 * objective value. Needs Python with numpy, so it only runs with {@code mvn test -Pheavy-tests}.
 */
@Tag("heavy")
class CheckerParityHeavyTest {
    private static final long SEED = 20250;
    private static final int SOLUTIONS_PER_INSTANCE = 40;

    @Test
    void agreesWithTheCheckerOnGeneratedSolutions(@TempDir Path dir) throws IOException, InterruptedException {
        Random random = new Random(SEED);
        List<Path> instances = TestInstances.officialInstances().stream()
                .filter(p -> p.getParent().getFileName().toString().equals("a"))
                .limit(5)
                .toList();
        int feasibleSeen = 0;
        int infeasibleSeen = 0;
        for (Path instancePath : instances) {
            TestInstances.Loaded loaded = TestInstances.load(instancePath);
            SolutionEvaluator evaluator = loaded.evaluator();
            Instance instance = Instance.of(
                    loaded.orders(), loaded.aisles(), loaded.nItems(), loaded.lowerBound(), loaded.upperBound());
            ChallengeSolution floor = new GreedySolver(instance).solve();
            for (int n = 0; n < SOLUTIONS_PER_INSTANCE; n++) {
                ChallengeSolution solution = generate(random, instance, floor, n);
                Path output = dir.resolve("solution.txt");
                AtomicSolutionWriter.write(solution, output);
                CheckerResult checker = runChecker(instancePath, output);

                boolean feasible = evaluator.isFeasible(solution);
                assertEquals(checker.feasible(), feasible, instancePath + " solution " + n);
                if (feasible) {
                    feasibleSeen++;
                    assertEquals(
                            checker.objective(),
                            evaluator.objective(solution).numerator()
                                    / (double) evaluator.objective(solution).denominator(),
                            1e-9,
                            instancePath + " solution " + n);
                } else {
                    infeasibleSeen++;
                }
            }
        }
        assertTrue(feasibleSeen > 0 && infeasibleSeen > 0, "generator must cover both outcomes");
    }

    /** Alternates the greedy floor, mutations of it (which break feasibility) and random sets. */
    private static ChallengeSolution generate(Random random, Instance instance, ChallengeSolution floor, int n) {
        Set<Integer> orders = new TreeSet<>(floor.orders());
        Set<Integer> aisles = new TreeSet<>(floor.aisles());
        switch (n % 4) {
            case 0 -> {
            }
            case 1 -> aisles.remove(aisles.iterator().next());
            case 2 -> orders.add(random.nextInt(instance.orderCount));
            default -> {
                orders = randomSet(random, instance.orderCount, 1 + random.nextInt(4));
                aisles = randomSet(random, instance.aisleCount, 1 + random.nextInt(instance.aisleCount));
            }
        }
        if (aisles.isEmpty()) {
            aisles.add(0);
        }
        return new ChallengeSolution(orders, aisles);
    }

    private static Set<Integer> randomSet(Random random, int bound, int size) {
        Set<Integer> set = new TreeSet<>();
        while (set.size() < Math.min(size, bound)) {
            set.add(random.nextInt(bound));
        }
        return set;
    }

    record CheckerResult(boolean feasible, double objective) {
    }

    static CheckerResult runChecker(Path instance, Path output) throws IOException, InterruptedException {
        Process process = new ProcessBuilder("python", "checker.py", instance.toString(), output.toString())
                .redirectErrorStream(true)
                .start();
        String report = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), report);
        boolean feasible = report.contains("Is solution feasible: True");
        double objective = Double.NaN;
        for (String line : report.split("\\R")) {
            if (line.startsWith("Objective function value:")) {
                objective = Double.parseDouble(line.substring(line.indexOf(':') + 1).trim());
            }
        }
        return new CheckerResult(feasible, objective);
    }
}
