package org.sbpo2025.challenge;

import org.apache.commons.lang3.time.StopWatch;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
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
    private final PhaseTwo phaseTwo;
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
        this(orders, aisles, nItems, waveSizeLB, waveSizeUB, config, budget, log, new ChildProcessPhaseTwo());
    }

    /**
     * @param phaseTwo the phase two step; tests inject one that fails or returns bad candidates
     */
    ChallengeSolver(
            List<Map<Integer, Integer>> orders, List<Map<Integer, Integer>> aisles, int nItems, int waveSizeLB, int waveSizeUB,
            WaveConfig config, RunBudget budget, RunLog log, PhaseTwo phaseTwo) {
        this.config = config;
        this.budget = budget;
        this.log = log;
        this.phaseTwo = phaseTwo;
        this.orders = orders;
        this.aisles = aisles;
        this.nItems = nItems;
        this.waveSizeLB = waveSizeLB;
        this.waveSizeUB = waveSizeUB;
    }

    /**
     * Registers who receives every new best solution as soon as it exists (the entry point
     * writes it to the output file), so a solution is on disk before phase two starts.
     *
     * @param checkpoint receives each improving solution
     */
    public void onImprovement(Consumer<ChallengeSolution> checkpoint) {
        this.checkpoint = checkpoint;
    }

    public ChallengeSolution solve(StopWatch stopWatch) {
        Instance instance = Instance.of(orders, aisles, nItems, waveSizeLB, waveSizeUB);
        SolutionEvaluator evaluator = new SolutionEvaluator(instance);
        log.start(config);
        Termination termination = new Termination(budget);
        long floorStart = System.currentTimeMillis();
        // The greedy floor always runs: it is the guaranteed valid output.
        ChallengeSolution solution = new GreedySolver(instance).solve();
        if (solution != null) {
            checkpoint.accept(solution);
            log.phase("greedy_floor", System.currentTimeMillis() - floorStart, evaluator.objective(solution));
            solution = runPhaseOne(instance, evaluator, solution, termination);
            solution = runPhaseTwo(instance, evaluator, solution, termination);
        }
        log.finish(termination.reason());
        return solution;
    }

    /**
     * Runs the phase one heuristic on top of the greedy floor, within a quarter of the time
     * limit. Its own time ceiling ending the phase is not a budget cut; the run budget being
     * spent is, and {@code termination} is told at the point where the phase stops asking for
     * more time. The restarts share one deadline, so they also share this gate.
     */
    private ChallengeSolution runPhaseOne(Instance instance, SolutionEvaluator evaluator, ChallengeSolution floor,
            Termination termination) {
        long phaseStart = System.currentTimeMillis();
        long phaseStartElapsed = budget.elapsedMillis();
        long phaseLimit = config.timeLimitMillis() / 4;
        BooleanSupplier hasPhaseOneTime = () -> termination.checkBudget()
                && budget.elapsedMillis() - phaseStartElapsed < phaseLimit;
        ChallengeSolution solution =
                new ParallelPhaseOne(instance, log).improve(floor, config, hasPhaseOneTime, checkpoint);
        log.phase("phase_one", System.currentTimeMillis() - phaseStart, evaluator.objective(solution));
        return solution;
    }

    /**
     * Runs phase two. Each candidate it hands over, while it runs or at the end, is taken only
     * if it is feasible and strictly better than the best so far, and is then written at once
     * through the checkpoint. Any failure (exception, error, dead child, missing native library)
     * keeps the best solution taken so far, which is {@code current} if none was.
     */
    private ChallengeSolution runPhaseTwo(Instance instance, SolutionEvaluator evaluator, ChallengeSolution current,
            Termination termination) {
        if (config.phaseTwo() == WaveConfig.PhaseTwo.OFF) {
            log.detail("phase_two_status", "skipped: wave.phaseTwo=off");
            return current;
        }
        if (!termination.checkBudget()) {
            log.detail("phase_two_status", "skipped: budget exhausted");
            return current;
        }
        long phaseStart = System.currentTimeMillis();
        Best best = new Best(evaluator, current);
        String status;
        try {
            PhaseTwo.Outcome outcome = phaseTwo.improve(instance, current, budget, config, best::offer);
            best.offer(outcome.candidate());
            status = best.verdict() + " (" + outcome.status() + ")";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            status = best.verdict() + " (interrupted)";
        } catch (Throwable t) {
            status = best.verdict() + " (failed: " + t + ")";
        }
        // Phase two takes the whole usable budget as its deadline and stops one safety margin
        // before it, so what is left here is what tells a deadline from an early finish.
        termination.recordIfBudgetSpent(DinkelbachSolver.SAFETY_MILLIS);
        log.detail("phase_two_status", status);
        log.phase("phase_two", System.currentTimeMillis() - phaseStart, evaluator.objective(best.solution));
        return best.solution;
    }

    /**
     * Why the run ended. Every step asks here before starting or continuing work, and phase
     * two reports what the budget had left where it gave up, so a step held back or cut short
     * by the budget is recorded where the cut happens, and not guessed once the work is done.
     */
    private static final class Termination {
        private final RunBudget budget;
        /** Written by the phase one restarts, read by the thread that ends the run. */
        private volatile boolean cutByBudget;

        Termination(RunBudget budget) {
            this.budget = budget;
        }

        /**
         * Asks the budget whether work may start or go on, and records the cut when it may
         * not. Not a pure query: a false answer is what makes the run end as
         * {@code budget_exhausted}, so call it where the decision is taken, not to peek.
         *
         * @return true while there is budget outside the reserve
         */
        boolean checkBudget() {
            if (budget.canStartNew()) {
                return true;
            }
            cutByBudget = true;
            return false;
        }

        /**
         * Records the cut when the budget has no more than {@code slackMillis} left: the state a
         * step that gave up at its own deadline leaves behind. {@link DinkelbachSolver} stops a
         * safety margin before the deadline it took from the budget, so {@link #checkBudget()}
         * would still answer true there and a run cut by time would call itself completed.
         *
         * @param slackMillis budget a step may leave behind and still count as cut short
         */
        void recordIfBudgetSpent(long slackMillis) {
            if (budget.usableMillis() <= slackMillis) {
                cutByBudget = true;
            }
        }

        /** @return {@code budget_exhausted} if the budget held a step back, else {@code completed} */
        String reason() {
            return cutByBudget ? "budget_exhausted" : "completed";
        }
    }

    /** Best solution during phase two; takes only feasible, strictly better candidates. */
    private final class Best {
        private final SolutionEvaluator evaluator;
        ChallengeSolution solution;
        private Fraction objective;
        private boolean improved;
        private String lastRejection;

        Best(SolutionEvaluator evaluator, ChallengeSolution start) {
            this.evaluator = evaluator;
            this.solution = start;
            this.objective = evaluator.objective(start);
        }

        void offer(ChallengeSolution candidate) {
            if (candidate == null) {
                return;
            }
            if (!evaluator.isFeasible(candidate)) {
                lastRejection = "rejected infeasible candidate";
                return;
            }
            Fraction value = evaluator.objective(candidate);
            if (value.compareTo(objective) <= 0) {
                if (!improved) {
                    lastRejection = "kept phase one, no strict improvement";
                }
                return;
            }
            solution = candidate;
            objective = value;
            improved = true;
            checkpoint.accept(candidate);
        }

        String verdict() {
            if (improved) {
                return "improved";
            }
            return lastRejection != null ? lastRejection : "kept phase one";
        }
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
