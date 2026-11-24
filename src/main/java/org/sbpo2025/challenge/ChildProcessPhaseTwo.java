package org.sbpo2025.challenge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Runs phase two (Dinkelbach over CP-SAT, see {@link PhaseTwoWorker}) in a child JVM.
 *
 * <p>The CP-SAT native memory lives outside the Java heap, and running out of it kills the
 * process without a catchable error. Running the solver in a child keeps that failure away
 * from the main JVM: if the child dies, is killed at the deadline or never loads the native
 * library, the main JVM still holds the phase one solution and exits normally. The child
 * writes every improvement to a file, so even a killed child leaves its best solution behind.
 *
 * <p>The numbers below are first estimates, to be calibrated in issue #11.
 */
public final class ChildProcessPhaseTwo implements PhaseTwo {
    /**
     * Above this many order and aisle terms, phase two is skipped. The largest official
     * instance (x-0014) has about 350 thousand terms, so this only guards against inputs far
     * outside the official set.
     */
    static final long MAX_MODEL_TERMS = 5_000_000L;
    /** Java heap of the child; CP-SAT native memory comes on top of it. */
    static final String CHILD_HEAP = "-Xmx4g";
    /** Below this much usable time, starting a JVM and a solver is not worth it. */
    static final long MIN_USABLE_MILLIS = 5_000L;
    /**
     * How long past the deadline the parent waits before killing the child; capped at half the
     * reserve so the kill always happens inside it.
     */
    static final long KILL_GRACE_MILLIS = 3_000L;

    private final String javaExecutable;
    private final String classPath;

    /** Child that runs on the same Java and class path as the current JVM. */
    public ChildProcessPhaseTwo() {
        this(Path.of(System.getProperty("java.home"), "bin", "java").toString(), System.getProperty("java.class.path"));
    }

    /**
     * @param javaExecutable the {@code java} binary that runs the child
     * @param classPath class path of the child; tests pass one without OR-Tools to simulate
     *     a missing native library
     */
    ChildProcessPhaseTwo(String javaExecutable, String classPath) {
        this.javaExecutable = javaExecutable;
        this.classPath = classPath;
    }

    @Override
    public Outcome improve(Instance instance, ChallengeSolution start, RunBudget budget, WaveConfig config)
            throws IOException, InterruptedException {
        long terms = (long) instance.orderItem.length + instance.aisleItem.length;
        if (terms > MAX_MODEL_TERMS) {
            return new Outcome(null, "skipped: model too large (" + terms + " terms > " + MAX_MODEL_TERMS + ")");
        }
        if (budget.usableMillis() < MIN_USABLE_MILLIS) {
            return new Outcome(null, "skipped: " + budget.usableMillis() + " ms usable");
        }

        Path directory = Files.createTempDirectory("wave-phase-two");
        try {
            Path problem = directory.resolve("problem.bin");
            Path output = directory.resolve("solution.txt");
            new PhaseTwoProblem(instance, start).write(problem);
            long deadline = System.currentTimeMillis() + budget.usableMillis();

            String status = run(List.of(
                    javaExecutable,
                    CHILD_HEAP,
                    "-Djava.library.path=" + System.getProperty("java.library.path", ""),
                    "-cp", classPath,
                    PhaseTwoWorker.class.getName(),
                    problem.toString(),
                    output.toString(),
                    Long.toString(deadline),
                    Long.toString(config.seed()),
                    config.phaseTwo() == WaveConfig.PhaseTwo.FAIL ? PhaseTwoWorker.MODE_FAIL : PhaseTwoWorker.MODE_SOLVE),
                    deadline + Math.min(KILL_GRACE_MILLIS, config.reserveMillis() / 2));

            if (!Files.exists(output)) {
                return new Outcome(null, status + ", no solution written");
            }
            try {
                return new Outcome(SolutionReader.read(output), status);
            } catch (IOException e) {
                return new Outcome(null, status + ", unreadable solution: " + e.getMessage());
            }
        } finally {
            deleteRecursively(directory);
        }
    }

    /** Starts the child and waits for it until {@code killAt}; kills it after that. */
    private static String run(List<String> command, long killAt) throws IOException, InterruptedException {
        Process child = new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        // If the main JVM is stopped (e.g. by timeout), the child must not outlive it.
        Thread killer = new Thread(child::destroyForcibly);
        Runtime.getRuntime().addShutdownHook(killer);
        try {
            long wait = Math.max(0, killAt - System.currentTimeMillis());
            if (child.waitFor(wait, TimeUnit.MILLISECONDS)) {
                return "child exit " + child.exitValue();
            }
            child.destroyForcibly();
            child.waitFor(2, TimeUnit.SECONDS);
            return "child killed at the deadline";
        } catch (InterruptedException e) {
            child.destroyForcibly();
            throw e;
        } finally {
            try {
                Runtime.getRuntime().removeShutdownHook(killer);
            } catch (IllegalStateException e) {
                // Already shutting down: the hook runs and kills the child.
            }
        }
    }

    private static void deleteRecursively(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException e) {
            // A leftover temporary directory does not affect the solution.
        }
    }
}
