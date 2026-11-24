package org.sbpo2025.challenge;

import com.google.ortools.Loader;
import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverSolutionCallback;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Phase two: Dinkelbach's method over CP-SAT. Runs only inside the child process
 * ({@link PhaseTwoWorker}), which is the only place that loads the OR-Tools native library.
 *
 * <p>The ratio units / aisles is maximized through a sequence of linear problems. For a fixed
 * λ = p/q (the ratio of the best wave so far), the model maximizes {@code q·units − p·aisles}
 * (λ multiplied by q to keep integer coefficients). A positive optimum is a wave whose ratio
 * beats λ; it becomes the new λ. When the optimum is zero, λ is optimal. The best wave is the
 * hint of every call.
 *
 * <p>Every solution CP-SAT finds during a call is checked as it arrives; one whose ratio beats the
 * best so far is written at once and becomes the next λ (which converges no slower than using
 * only the end-of-call optimum).
 *
 * <p>Each call gets a share of the time left before the deadline; a call that stops on the time
 * limit without improving (including one that finds no solution at all) gets one retry with all
 * of the remaining time.
 */
final class DinkelbachSolver {
    /** Share of the remaining time given to each call (to be calibrated in issue #11). */
    static final double CALL_SHARE = 0.5;
    /** Time kept before the deadline, for writing the solution and exiting. */
    static final long SAFETY_MILLIS = 1_000L;
    /** A call shorter than this is not started. */
    static final long MIN_CALL_MILLIS = 500L;
    static final int WORKERS = 8;

    /** Receives every improving wave, so it survives the child being killed. */
    @FunctionalInterface
    interface Sink {
        void accept(ChallengeSolution solution) throws IOException;
    }

    private final Instance instance;
    private final long seed;
    private final long deadline;
    private final Sink sink;

    private CpModel model;
    /** Decision of each order; null for orders that can never be in a feasible wave. */
    private BoolVar[] orderVar;
    /** Visit of each aisle; null for aisles that hold no item any order needs. */
    private BoolVar[] aisleVar;

    /**
     * @param instance the instance being solved
     * @param seed CP-SAT random seed
     * @param deadline absolute deadline, epoch milliseconds
     * @param sink receives each improving wave
     */
    DinkelbachSolver(Instance instance, long seed, long deadline, Sink sink) {
        this.instance = instance;
        this.seed = seed;
        this.deadline = deadline;
        this.sink = sink;
    }

    /**
     * Runs Dinkelbach from the phase one wave until λ is proven optimal, a call finds nothing
     * better or the time runs out.
     *
     * @param start the phase one solution (feasible)
     * @return the best wave found, {@code start} if none beats it
     * @throws IOException if the sink fails to record an improvement
     */
    ChallengeSolution solve(ChallengeSolution start) throws IOException {
        long buildStart = System.currentTimeMillis();
        Loader.loadNativeLibraries();
        buildModel();
        report("model built in " + (System.currentTimeMillis() - buildStart) + " ms; CP-SAT seed " + cpSatSeed(seed));

        Incumbent incumbent = new Incumbent(new SolutionEvaluator(instance), start);
        boolean retrying = false;
        for (int iteration = 1; ; iteration++) {
            long remaining = deadline - SAFETY_MILLIS - System.currentTimeMillis();
            if (remaining < MIN_CALL_MILLIS) {
                report("stop: time");
                break;
            }
            long limit = retrying ? remaining : Math.max(MIN_CALL_MILLIS, (long) (remaining * CALL_SHARE));
            Fraction lambda = incumbent.ratio;

            CpSolver solver = new CpSolver();
            solver.getParameters()
                    .setMaxTimeInSeconds(limit / 1000.0)
                    .setNumWorkers(WORKERS)
                    .setRandomSeed(cpSatSeed(seed))
                    .setLogSearchProgress(false);
            setObjectiveAndHint(lambda, incumbent.best);
            // CP-SAT can overrun its own time limit on large models; stop it explicitly as well.
            Thread stopper = stopAt(solver, System.currentTimeMillis() + limit);
            CpSolverStatus status;
            try {
                status = solver.solve(model, new Recorder(incumbent));
            } finally {
                stopper.interrupt();
            }
            if (incumbent.failure != null) {
                throw incumbent.failure;
            }
            report("iteration " + iteration + ": lambda " + lambda.numerator() + "/" + lambda.denominator()
                    + ", " + status + " in " + Math.round(solver.wallTime() * 1000) + " ms of " + limit);

            if (incumbent.ratio.compareTo(lambda) > 0) {
                retrying = false;
            } else if (status == CpSolverStatus.OPTIMAL) {
                report("stop: lambda is optimal");
                break;
            } else if (status != CpSolverStatus.FEASIBLE && status != CpSolverStatus.UNKNOWN) {
                report("stop: solver status " + status);
                break;
            } else if (!retrying) {
                // Ran out of time (with or without a solution) and found nothing better: one retry.
                retrying = true;
            } else {
                report("stop: no improvement within the time left");
                break;
            }
        }
        return incumbent.best;
    }

    /**
     * CP-SAT takes a 32-bit seed. Folding both halves of the group's 64-bit seed (as
     * {@link Long#hashCode(long)} does) keeps every bit relevant, unlike a plain cast that drops
     * the high half; non-negative seeds below 2^31, like the default, map to themselves. Distinct
     * 64-bit seeds can still share a CP-SAT seed, which is unavoidable with 32 bits; the same
     * seed always gives the same CP-SAT seed.
     *
     * @param seed the group's seed ({@code wave.seed})
     * @return the seed passed to CP-SAT
     */
    static int cpSatSeed(long seed) {
        return Long.hashCode(seed);
    }

    /** Best wave so far, shared with the solution callback. */
    private static final class Incumbent {
        final SolutionEvaluator evaluator;
        ChallengeSolution best;
        Fraction ratio;
        IOException failure;

        Incumbent(SolutionEvaluator evaluator, ChallengeSolution start) {
            this.evaluator = evaluator;
            this.best = start;
            this.ratio = evaluator.objective(start);
        }
    }

    /**
     * Records every solution CP-SAT finds whose ratio beats the incumbent, as soon as it is
     * found, so a call that is stopped or killed does not lose it.
     */
    private final class Recorder extends CpSolverSolutionCallback {
        private final Incumbent incumbent;

        Recorder(Incumbent incumbent) {
            this.incumbent = incumbent;
        }

        @Override
        public void onSolutionCallback() {
            ChallengeSolution candidate = extract(this::booleanValue);
            Fraction ratio = incumbent.evaluator.objective(candidate);
            if (ratio.compareTo(incumbent.ratio) <= 0 || !incumbent.evaluator.isFeasible(candidate)) {
                return;
            }
            try {
                sink.accept(candidate);
            } catch (IOException e) {
                incumbent.failure = e;
                stopSearch();
                return;
            }
            incumbent.best = candidate;
            incumbent.ratio = ratio;
            report("improved to " + ratio.numerator() + "/" + ratio.denominator()
                    + " (" + (double) ratio.numerator() / ratio.denominator() + ")");
        }
    }

    /** Daemon thread that asks the solver to stop at {@code when} (or at the deadline, if earlier). */
    private Thread stopAt(CpSolver solver, long when) {
        long stopTime = Math.min(when, deadline - SAFETY_MILLIS);
        Thread stopper = new Thread(() -> {
            try {
                long wait = stopTime - System.currentTimeMillis();
                if (wait > 0) {
                    Thread.sleep(wait);
                }
                solver.stopSearch();
            } catch (InterruptedException e) {
                // The call ended first.
            }
        }, "phase-two-stopper");
        stopper.setDaemon(true);
        stopper.start();
        return stopper;
    }

    /**
     * Builds the constraints, which do not depend on λ: units within the wave bounds, at least
     * one aisle, and for every needed item, units picked at most the units in the visited aisles.
     */
    private void buildModel() {
        long[] stock = new long[instance.itemCount];
        for (int k = 0; k < instance.aisleItem.length; k++) {
            stock[instance.aisleItem[k]] += instance.aisleQuantity[k];
        }

        model = new CpModel();
        orderVar = new BoolVar[instance.orderCount];
        boolean[] needed = new boolean[instance.itemCount];
        LinearExprBuilder units = LinearExpr.newBuilder();
        for (int order = 0; order < instance.orderCount; order++) {
            if (!canEverFit(order, stock)) {
                continue;
            }
            orderVar[order] = model.newBoolVar("o" + order);
            units.addTerm(orderVar[order], instance.orderUnits[order]);
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                needed[instance.orderItem[k]] = true;
            }
        }
        model.addLinearConstraint(units, Math.max(1, instance.waveLowerBound), instance.waveUpperBound);

        aisleVar = new BoolVar[instance.aisleCount];
        LinearExprBuilder visited = LinearExpr.newBuilder();
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                if (needed[instance.aisleItem[k]]) {
                    aisleVar[aisle] = model.newBoolVar("a" + aisle);
                    visited.addTerm(aisleVar[aisle], 1);
                    break;
                }
            }
        }
        model.addGreaterOrEqual(visited, 1);

        // One builder per needed item: units picked minus units available must be <= 0.
        LinearExprBuilder[] balance = new LinearExprBuilder[instance.itemCount];
        for (int order = 0; order < instance.orderCount; order++) {
            if (orderVar[order] == null) {
                continue;
            }
            for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
                int item = instance.orderItem[k];
                if (balance[item] == null) {
                    balance[item] = LinearExpr.newBuilder();
                }
                balance[item].addTerm(orderVar[order], instance.orderQuantity[k]);
            }
        }
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (aisleVar[aisle] == null) {
                continue;
            }
            for (int k = instance.aisleStart[aisle]; k < instance.aisleStart[aisle + 1]; k++) {
                LinearExprBuilder row = balance[instance.aisleItem[k]];
                if (row != null) {
                    row.addTerm(aisleVar[aisle], -instance.aisleQuantity[k]);
                }
            }
        }
        for (LinearExprBuilder row : balance) {
            if (row != null) {
                model.addLessOrEqual(row, 0);
            }
        }
    }

    /** An order that exceeds the upper bound or the total stock of an item is never in a wave. */
    private boolean canEverFit(int order, long[] stock) {
        if (instance.orderUnits[order] > instance.waveUpperBound) {
            return false;
        }
        for (int k = instance.orderStart[order]; k < instance.orderStart[order + 1]; k++) {
            if (instance.orderQuantity[k] > stock[instance.orderItem[k]]) {
                return false;
            }
        }
        return true;
    }

    /** Objective {@code q·units − p·aisles} for λ = p/q, with the best wave as the hint. */
    private void setObjectiveAndHint(Fraction lambda, ChallengeSolution best) {
        LinearExprBuilder objective = LinearExpr.newBuilder();
        for (int order = 0; order < instance.orderCount; order++) {
            if (orderVar[order] != null) {
                objective.addTerm(orderVar[order], lambda.denominator() * instance.orderUnits[order]);
            }
        }
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (aisleVar[aisle] != null) {
                objective.addTerm(aisleVar[aisle], -lambda.numerator());
            }
        }
        model.maximize(objective);

        model.clearHints();
        for (int order = 0; order < instance.orderCount; order++) {
            if (orderVar[order] != null) {
                model.addHint(orderVar[order], best.orders().contains(order) ? 1 : 0);
            }
        }
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (aisleVar[aisle] != null) {
                model.addHint(aisleVar[aisle], best.aisles().contains(aisle) ? 1 : 0);
            }
        }
    }

    /** Reads the wave out of a solution, given the value of each variable. */
    private ChallengeSolution extract(Predicate<BoolVar> value) {
        Set<Integer> orders = new TreeSet<>();
        for (int order = 0; order < instance.orderCount; order++) {
            if (orderVar[order] != null && value.test(orderVar[order])) {
                orders.add(order);
            }
        }
        Set<Integer> aisles = new TreeSet<>();
        for (int aisle = 0; aisle < instance.aisleCount; aisle++) {
            if (aisleVar[aisle] != null && value.test(aisleVar[aisle])) {
                aisles.add(aisle);
            }
        }
        return new ChallengeSolution(orders, aisles);
    }

    private static void report(String message) {
        System.out.println("phase_two_child: " + message);
    }
}
