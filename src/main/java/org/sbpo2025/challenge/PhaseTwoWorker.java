package org.sbpo2025.challenge;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Entry point of the phase two child process, launched by {@link ChildProcessPhaseTwo}.
 *
 * <p>Arguments: problem file, solutions directory, absolute deadline (epoch milliseconds), seed
 * and mode. It writes every improvement to a new numbered file in the solutions directory
 * ({@link ChildProcessPhaseTwo#solutionFile}), never replacing one the parent may be reading,
 * and stops by the deadline; a watchdog halts it shortly after, whatever the solver is doing.
 *
 * <p>This class must not reference OR-Tools types directly: when the library is missing,
 * the failure has to happen inside {@code main}'s try block, not while loading this class.
 */
public final class PhaseTwoWorker {
    static final String MODE_SOLVE = "solve";
    /** Injected failure: write an infeasible solution that looks better, then die abruptly. */
    static final String MODE_FAIL = "fail";

    static final int EXIT_FAILED = 1;
    static final int EXIT_INJECTED_FAILURE = 3;
    static final int EXIT_WATCHDOG = 4;
    private static final long WATCHDOG_GRACE_MILLIS = 1_000L;

    private PhaseTwoWorker() {
    }

    public static void main(String[] args) {
        try {
            Path problemFile = Path.of(args[0]);
            Path solutions = Path.of(args[1]);
            long deadline = Long.parseLong(args[2]);
            long seed = Long.parseLong(args[3]);
            String mode = args[4];
            startWatchdog(deadline + WATCHDOG_GRACE_MILLIS);

            PhaseTwoProblem problem = PhaseTwoProblem.read(problemFile);
            if (MODE_FAIL.equals(mode)) {
                injectFailure(problem.instance(), ChildProcessPhaseTwo.solutionFile(solutions, 1));
            }
            AtomicInteger written = new AtomicInteger();
            new DinkelbachSolver(problem.instance(), seed, deadline, solution -> AtomicSolutionWriter.write(
                    solution, ChildProcessPhaseTwo.solutionFile(solutions, written.incrementAndGet())))
                    .solve(problem.start());
            System.out.flush();
            System.exit(0);
        } catch (Throwable t) {
            System.err.println("phase_two_child: failed: " + t);
            t.printStackTrace();
            System.exit(EXIT_FAILED);
        }
    }

    /**
     * Writes every order with a single aisle (a higher objective than any real wave on the
     * test instances, and infeasible) and halts without cleanup, like a crash.
     */
    private static void injectFailure(Instance instance, Path output) throws IOException {
        Set<Integer> orders = IntStream.range(0, instance.orderCount).boxed().collect(Collectors.toCollection(TreeSet::new));
        AtomicSolutionWriter.write(new ChallengeSolution(orders, new TreeSet<>(Set.of(0))), output);
        System.out.println("phase_two_child: injected failure");
        System.out.flush();
        Runtime.getRuntime().halt(EXIT_INJECTED_FAILURE);
    }

    private static void startWatchdog(long haltAt) {
        Thread watchdog = new Thread(() -> {
            try {
                long wait = haltAt - System.currentTimeMillis();
                if (wait > 0) {
                    Thread.sleep(wait);
                }
            } catch (InterruptedException e) {
                return;
            }
            System.out.println("phase_two_child: watchdog halt past the deadline");
            System.out.flush();
            Runtime.getRuntime().halt(EXIT_WATCHDOG);
        }, "phase-two-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }
}
