package org.sbpo2025.challenge;

import org.apache.commons.lang3.time.StopWatch;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class ChallengeSolver {
    private final long MAX_RUNTIME = 600000; // milliseconds; 10 minutes

    protected List<Map<Integer, Integer>> orders;
    protected List<Map<Integer, Integer>> aisles;
    protected int nItems;
    protected int waveSizeLB;
    protected int waveSizeUB;
    private final WaveConfig config;
    private final RunBudget budget;
    private final RunLog log;
    private Consumer<ChallengeSolution> checkpoint = solution -> { };

    public ChallengeSolver(
            List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int nItems, int waveSizeLB, int waveSizeUB) {
        this(orders, aisles, nItems, waveSizeLB, waveSizeUB, WaveConfig.fromProperties(System.getProperties()));
    }

    private ChallengeSolver(
            List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int nItems, int waveSizeLB, int waveSizeUB,
            WaveConfig config) {
        this(orders, aisles, nItems, waveSizeLB, waveSizeUB, config, RunBudget.forProcess(config), RunLog.toStandardOutput());
    }

    public ChallengeSolver(
            List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int nItems, int waveSizeLB, int waveSizeUB,
            WaveConfig config, RunBudget budget, RunLog log) {
        this.config = config;
        this.budget = budget;
        this.log = log;
        this.orders = orders;
        this.aisles = aisles;
        this.nItems = nItems;
        this.waveSizeLB = waveSizeLB;
        this.waveSizeUB = waveSizeUB;
    }

    public void onImprovement(Consumer<ChallengeSolution> checkpoint) {
        this.checkpoint = checkpoint;
    }

    public ChallengeSolution solve(StopWatch stopWatch) {
        Instance instance = Instance.of(orders, aisles, nItems, waveSizeLB, waveSizeUB);
        log.start(config);
        long phaseStart = System.currentTimeMillis();
        long phaseStartElapsed = budget.elapsedMillis();
        long phaseLimit = config.timeLimitMillis() / 4;
        // The greedy floor always runs: it is the guaranteed valid output.
        ChallengeSolution solution = new GreedySolver(instance).solve();
        if (solution != null) {
            checkpoint.accept(solution);
            if (config.phaseOne() == WaveConfig.PhaseOne.ORDERS) {
                solution = new OrderPhaseOne(instance).improve(solution, config,
                        () -> budget.canStartNew() && budget.elapsedMillis() - phaseStartElapsed < phaseLimit,
                        checkpoint);
            }
            log.phase("phase_one", System.currentTimeMillis() - phaseStart, new SolutionEvaluator(instance).objective(solution));
        }
        log.finish(budget.canStartNew() ? "completed" : "budget_exhausted");
        return solution;
    }

    /*
     * Get the remaining time in seconds
     */
    protected long getRemainingTime(StopWatch stopWatch) {
        return Math.max(
                TimeUnit.SECONDS.convert(MAX_RUNTIME - stopWatch.getTime(TimeUnit.MILLISECONDS), TimeUnit.MILLISECONDS),
                0);
    }

    protected boolean isSolutionFeasible(ChallengeSolution challengeSolution) {
        Set<Integer> selectedOrders = challengeSolution.orders();
        Set<Integer> visitedAisles = challengeSolution.aisles();
        if (selectedOrders == null || visitedAisles == null || selectedOrders.isEmpty() || visitedAisles.isEmpty()) {
            return false;
        }

        int[] totalUnitsPicked = new int[nItems];
        int[] totalUnitsAvailable = new int[nItems];

        // Calculate total units picked
        for (int order : selectedOrders) {
            for (Map.Entry<Integer, Integer> entry : orders.get(order).entrySet()) {
                totalUnitsPicked[entry.getKey()] += entry.getValue();
            }
        }

        // Calculate total units available
        for (int aisle : visitedAisles) {
            for (Map.Entry<Integer, Integer> entry : aisles.get(aisle).entrySet()) {
                totalUnitsAvailable[entry.getKey()] += entry.getValue();
            }
        }

        // Check if the total units picked are within bounds
        int totalUnits = Arrays.stream(totalUnitsPicked).sum();
        if (totalUnits < waveSizeLB || totalUnits > waveSizeUB) {
            return false;
        }

        // Check if the units picked do not exceed the units available
        for (int i = 0; i < nItems; i++) {
            if (totalUnitsPicked[i] > totalUnitsAvailable[i]) {
                return false;
            }
        }

        return true;
    }

    protected double computeObjectiveFunction(ChallengeSolution challengeSolution) {
        Set<Integer> selectedOrders = challengeSolution.orders();
        Set<Integer> visitedAisles = challengeSolution.aisles();
        if (selectedOrders == null || visitedAisles == null || selectedOrders.isEmpty() || visitedAisles.isEmpty()) {
            return 0.0;
        }
        int totalUnitsPicked = 0;

        // Calculate total units picked
        for (int order : selectedOrders) {
            totalUnitsPicked += orders.get(order).values().stream()
                    .mapToInt(Integer::intValue)
                    .sum();
        }

        // Calculate the number of visited aisles
        int numVisitedAisles = visitedAisles.size();

        // Objective function: total units picked / number of visited aisles
        return (double) totalUnitsPicked / numVisitedAisles;
    }
}
